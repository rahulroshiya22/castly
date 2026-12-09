package com.aura.mirror.phone

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject

/**
 * Universal Video & Player Stream Detector:
 * - Recognizes direct streams (.mp4, .m3u8, .mpd, .webm, .mkv, .ts, .mov)
 * - Sniffs embedded players (JWPlayer, LuluVideo/LuluStream, Video.js, Plyr, Filemoon, HTML5 <video>, nested <iframe>)
 *   using network request interception + JS hooks + Cookie/Referer header capture.
 */
object VideoStreamSniffer {

    data class SniffedStream(
        val url: String,
        val title: String,
        val headers: Map<String, String> = emptyMap()
    ) {
        fun headersJson(): String {
            val obj = JSONObject()
            headers.forEach { (k, v) -> if (v.isNotBlank()) obj.put(k, v) }
            return obj.toString()
        }
    }

    private val DIRECT_MEDIA_EXTS = listOf(
        ".mp4", ".m3u8", ".mpd", ".webm", ".mkv", ".mov", ".m4v", ".ts", ".flv"
    )

    private val STREAM_URL_HINTS = listOf(
        ".m3u8", ".mpd", ".mp4", ".webm", "/master.txt", "/index.m3u8", "/playlist.m3u8", "/hls/"
    )

    private val CHROME_UA =
        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    fun normalizeSocialOrShareUrl(rawInput: String): String {
        val trimmed = rawInput.trim()
        // Extract first http(s) URL from shared text (YouTube/Instagram Share Sheet often includes title + URL)
        val urlMatch = Regex("""https?://[^\s]+""").find(trimmed)?.value ?: trimmed
        return try {
            val uri = Uri.parse(urlMatch)
            val host = uri.host?.lowercase().orEmpty()
            when {
                host.contains("youtu.be") -> {
                    val id = uri.lastPathSegment.orEmpty()
                    if (id.isNotBlank()) "https://www.youtube.com/watch?v=$id" else urlMatch
                }
                host.contains("youtube.com") && uri.path?.startsWith("/shorts/") == true -> {
                    val id = uri.pathSegments.getOrNull(1).orEmpty()
                    if (id.isNotBlank()) "https://www.youtube.com/watch?v=$id" else urlMatch
                }
                host.contains("instagram.com") -> {
                    // Strip tracking query params like ?igsh=... for clean Reel/Video extraction
                    "${uri.scheme}://${uri.host}${uri.path}"
                }
                else -> urlMatch
            }
        } catch (_: Exception) {
            urlMatch
        }
    }

    fun isDirectMediaUrl(url: String): Boolean {
        val path = runCatching { Uri.parse(url).path?.lowercase().orEmpty() }.getOrDefault(url.lowercase())
        if (DIRECT_MEDIA_EXTS.any { path.endsWith(it) }) return true
        val lower = url.lowercase()
        return lower.contains(".m3u8?") || lower.contains(".mpd?") || lower.contains(".mp4?")
    }

    private val AD_HOSTS = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "popads.net", "popcash.net", "propellerads.com", "adsterra.com",
        "exoclick.com", "hilltopads.net", "monetag.com", "acscdn.com", "tsyndicate.com"
    )

    private fun isBlockedHostOrScheme(url: String): Boolean {
        val lower = url.lowercase().trim()
        if (lower.startsWith("intent://") || lower.startsWith("market://")) return true
        val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull() ?: return false
        return AD_HOSTS.any { host == it || host.endsWith(".$it") }
    }

    fun isCandidateStreamUrl(url: String): Boolean {
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        if (isBlockedHostOrScheme(url)) return false
        if (lower.endsWith(".ts") || lower.contains("seg-") || lower.contains("chunk")) {
            // Prefer master/playlist manifests over individual TS segments
            return false
        }
        return isDirectMediaUrl(url) || STREAM_URL_HINTS.any { lower.contains(it) }
    }

    fun playerDetectorJs(): String = """
        (function(){
            try {
                function report(u, t){
                    if(!u || typeof u !== 'string') return;
                    if(u.indexOf('blob:') === 0) return;
                    if(window.__mirrorReportStream) window.__mirrorReportStream.onFound(u, t || document.title || '');
                }
                if (!window.__mirrorHooked) {
                    window.__mirrorHooked = true;
                    var origFetch = window.fetch;
                    if (origFetch) {
                        window.fetch = function(input, init){
                            try {
                                var reqUrl = (typeof input === 'string') ? input : (input && input.url ? input.url : '');
                                if (reqUrl && (reqUrl.indexOf('.m3u8') !== -1 || reqUrl.indexOf('.mpd') !== -1 || reqUrl.indexOf('.mp4') !== -1)) {
                                    report(reqUrl, document.title);
                                }
                            } catch(e){}
                            return origFetch.apply(this, arguments);
                        };
                    }
                    var origOpen = XMLHttpRequest.prototype.open;
                    XMLHttpRequest.prototype.open = function(method, url){
                        try {
                            if (url && (url.indexOf('.m3u8') !== -1 || url.indexOf('.mpd') !== -1 || url.indexOf('.mp4') !== -1)) {
                                report(url, document.title);
                            }
                        } catch(e){}
                        return origOpen.apply(this, arguments);
                    };
                }
                if (typeof jwplayer === 'function') {
                    try {
                        var jp = jwplayer();
                        if (jp && typeof jp.getPlaylist === 'function') {
                            var pl = jp.getPlaylist();
                            if (pl && pl.length) {
                                for (var i = 0; i < pl.length; i++) {
                                    if (pl[i].file) report(pl[i].file, pl[i].title || document.title);
                                    if (pl[i].sources) {
                                        for (var j = 0; j < pl[i].sources.length; j++) {
                                            if (pl[i].sources[j].file) report(pl[i].sources[j].file, document.title);
                                        }
                                    }
                                }
                            }
                        }
                    } catch(e){}
                }
                if (typeof videojs === 'function' && videojs.getAllPlayers) {
                    try {
                        videojs.getAllPlayers().forEach(function(p){
                            if (p && p.currentSrc && p.currentSrc()) report(p.currentSrc(), document.title);
                        });
                    } catch(e){}
                }
                var vids = document.querySelectorAll('video, video source');
                for (var k = 0; k < vids.length; k++) {
                    var s = vids[k].currentSrc || vids[k].src || vids[k].getAttribute('src');
                    if (s) report(s, document.title);
                }
                var playSelectors = ['.jw-icon-display', '.plyr__control--overlaid', '.vjs-big-play-button', '#play', '.play-button', '[aria-label="Play"]'];
                for (var pIdx = 0; pIdx < playSelectors.length; pIdx++) {
                    var btn = document.querySelector(playSelectors[pIdx]);
                    if (btn && !btn.dataset.mirrorClicked) {
                        btn.dataset.mirrorClicked = '1';
                        try { btn.click(); } catch(e){}
                    }
                }
            } catch(e){}
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    fun sniffVideoFromPage(
        context: Context,
        pageUrl: String,
        onStatus: (String) -> Unit,
        onResult: (SniffedStream?) -> Unit
    ) {
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            onStatus("Scanning player & stream links…")
            var finished = false
            var currentPageTitle = "Web Video"
            var webView: WebView? = null

            fun complete(found: SniffedStream?) {
                if (finished) return
                finished = true
                mainHandler.post {
                    try {
                        webView?.stopLoading()
                        webView?.destroy()
                    } catch (_: Exception) {
                    }
                    webView = null
                    onResult(found)
                }
            }

            fun buildHeaders(targetUrl: String, referer: String): Map<String, String> {
                val map = HashMap<String, String>()
                map["User-Agent"] = CHROME_UA
                if (referer.isNotBlank()) {
                    map["Referer"] = referer
                    runCatching {
                        val u = Uri.parse(referer)
                        if (!u.scheme.isNullOrBlank() && !u.host.isNullOrBlank()) {
                            map["Origin"] = "${u.scheme}://${u.host}"
                        }
                    }
                }
                runCatching { CookieManager.getInstance().getCookie(targetUrl) }
                    .getOrNull()?.takeIf { it.isNotBlank() }?.let { map["Cookie"] = it }
                return map
            }

            val timeoutRunnable = Runnable { complete(null) }
            mainHandler.postDelayed(timeoutRunnable, 14000L)

            val wv = WebView(context.applicationContext)
            webView = wv
            wv.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                userAgentString = CHROME_UA
            }
            wv.addJavascriptInterface(object {
                @JavascriptInterface
                fun onFound(streamUrl: String, title: String) {
                    if (finished) return
                    if (isCandidateStreamUrl(streamUrl)) {
                        mainHandler.removeCallbacks(timeoutRunnable)
                        val t = title.trim().ifBlank { currentPageTitle }
                        complete(SniffedStream(streamUrl, t, buildHeaders(streamUrl, pageUrl)))
                    }
                }
            }, "__mirrorReportStream")

            val pollRunnable = object : Runnable {
                override fun run() {
                    if (finished) return
                    wv.evaluateJavascript(playerDetectorJs(), null)
                    mainHandler.postDelayed(this, 850L)
                }
            }

            wv.webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) currentPageTitle = title.trim()
                }
            }

            wv.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val reqUrl = request?.url?.toString() ?: return null
                    if (!request.isForMainFrame && isBlockedHostOrScheme(reqUrl)) {
                        return WebResourceResponse("text/plain", "UTF-8", java.io.ByteArrayInputStream(ByteArray(0)))
                    }
                    if (!finished && isCandidateStreamUrl(reqUrl)) {
                        mainHandler.removeCallbacks(timeoutRunnable)
                        val ref = request.requestHeaders?.get("Referer") ?: pageUrl
                        complete(SniffedStream(reqUrl, currentPageTitle, buildHeaders(reqUrl, ref)))
                    }
                    return null
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val target = request?.url?.toString() ?: return false
                    return isBlockedHostOrScheme(target)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (finished) return
                    view?.evaluateJavascript("window.open=function(){return null;};", null)
                    view?.evaluateJavascript(playerDetectorJs(), null)
                    mainHandler.removeCallbacks(pollRunnable)
                    mainHandler.postDelayed(pollRunnable, 700L)
                }
            }

            wv.loadUrl(pageUrl)
        }
    }
}
