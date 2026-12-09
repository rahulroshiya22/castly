package com.auraweb.tv.shield

import android.webkit.WebResourceResponse
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URI

/**
 * High-speed ad, popunder, tracker, and redirect blocker for Android TV WebView.
 * Preserves initial page redirects, companion auth domains, and streaming media chunks.
 */
object AdShieldEngine {

    private val EMPTY_JS_BYTES = "/* blocked */".toByteArray(Charsets.UTF_8)
    private val EMPTY_TEXT_BYTES = ByteArray(0)

    private val MEDIA_EXTENSIONS = listOf(
        ".m3u8", ".mpd", ".ts", ".m4s", ".mp4", ".webm", ".mkv", ".aac", ".mp3", ".vtt", ".srt", ".key"
    )

    private val ALLOWED_NON_HTTP_SCHEMES = setOf("blob", "data", "javascript")

    private val BLOCKED_SCHEMES = setOf(
        "intent", "market", "tel", "sms", "mailto", "tg", "whatsapp", "fb", "line", "weixin", "itms-apps", "about"
    )

    private val COMPANION_GROUPS = listOf(
        setOf("youtube.com", "youtu.be", "google.com", "google.co.in")
    )

    private val AD_DOMAINS = hashSetOf(
        "doubleclick.net", "2mdn.net", "googlesyndication.com", "googleadservices.com",
        "adservice.google.com", "pagead2.googlesyndication.com",
        "adnxs.com", "taboola.com", "outbrain.com", "criteo.com", "criteo.net",
        "pubmatic.com", "rubiconproject.com", "openx.net", "amazon-adsystem.com",
        "media.net", "bidswitch.net", "casalemedia.com", "smartadserver.com",
        "sharethrough.com", "triplelift.com", "indexww.com", "33across.com",
        "yieldmo.com", "spotxchange.com", "moatads.com", "doubleverify.com",
        "adsafeprotected.com", "serving-sys.com", "flashtalking.com", "mathtag.com",
        "adform.net", "adroll.com", "adsrvr.org", "mgid.com", "revcontent.com",
        "zergnet.com", "undertone.com", "vibrantmedia.com", "zedo.com", "adblade.com",
        "tribalfusion.com", "smaato.net", "inmobi.com", "applovin.com", "adcolony.com",
        "chartboost.com", "ironsrc.com", "vungle.com", "pangle.io", "tapjoy.com",
        "startappservice.com", "fyber.com", "mbridge.com", "unityads.unity3d.com",
        "popads.net", "popcash.net", "propellerads.com", "propellerclick.com", "propu.sh",
        "onclickalgo.com", "onclickmax.com", "onclicksuper.com", "onclickperformance.com",
        "hilltopads.net", "hilltopads.com", "exoclick.com", "exosrv.com", "realsrv.com",
        "tsyndicate.com", "juicyads.com", "adsterra.com", "adsterratools.com",
        "effectivegatecpm.com", "highperformanceformat.com", "profitablegatetocontent.com",
        "acscdn.com", "alwingulla.com", "pushame.com", "pushwhy.com", "notix.io",
        "monetag.com", "a-ads.com", "coinzilla.com", "bitmedia.io", "trafficjunky.net",
        "trafficfactory.biz", "ero-advertising.com", "plugrush.com", "admaven.com",
        "ad-maven.com", "clickadu.com", "clksite.com", "clkmon.com", "richpush.co",
        "richads.com", "galaksion.com", "evadav.com", "adcash.com", "adcash.net",
        "zeroredirect1.com", "zeroredirect2.com", "rtmark.net", "bm-ads.com",
        "betterbannerscloud.com", "topcreativeformat.com", "displayvertising.com",
        "google-analytics.com", "googletagmanager.com", "googletagservices.com",
        "scorecardresearch.com", "quantserve.com", "quantcast.com", "chartbeat.com",
        "hotjar.com", "clarity.ms", "mc.yandex.ru", "connect.facebook.net",
        "analytics.tiktok.com", "ads.twitter.com", "krxd.net", "bluekai.com",
        "demdex.net", "omtrdc.net", "everesttech.net", "rlcdn.com", "tapad.com",
        "imrworldwide.com", "alexametrics.com", "addthis.com", "sharethis.com",
        "adjust.com", "adj.st", "appsflyer.com", "branch.io", "kochava.com",
        "singular.net", "amplitude.com", "mixpanel.com", "segment.io",
        "histats.com", "whos.amung.us", "statcounter.com"
    )

    private val AD_URL_TOKENS = listOf(
        "/pagead/", "/popunder", "/clickunder", "/adserver/", "/adservice/",
        "/vast?", "/vmap?", "/banner_ads", "pop_under", "propellerads", "adsterra", "exoclick", "popads"
    )

    data class ParsedUrl(val scheme: String, val host: String, val path: String)

    fun parseUrl(rawUrl: String): ParsedUrl? {
        return try {
            val u = URI(rawUrl.trim())
            val scheme = u.scheme?.lowercase() ?: ""
            val host = u.host?.lowercase() ?: ""
            val path = u.path?.lowercase() ?: ""
            ParsedUrl(scheme, host, path)
        } catch (_: Exception) {
            val schemeIdx = rawUrl.indexOf("://")
            if (schemeIdx > 0) {
                val scheme = rawUrl.substring(0, schemeIdx).lowercase()
                val rest = rawUrl.substring(schemeIdx + 3)
                val slashIdx = rest.indexOf('/')
                val authority = (if (slashIdx >= 0) rest.substring(0, slashIdx) else rest)
                    .substringAfter('@').substringBefore(':').lowercase()
                val path = (if (slashIdx >= 0) rest.substring(slashIdx) else "").substringBefore('?').lowercase()
                ParsedUrl(scheme, authority, path)
            } else {
                val colonIdx = rawUrl.indexOf(':')
                val scheme = if (colonIdx > 0) rawUrl.substring(0, colonIdx).lowercase() else ""
                ParsedUrl(scheme, "", "")
            }
        }
    }

    fun isAdDomain(rawHost: String?): Boolean {
        val host = rawHost?.lowercase()?.trim('.') ?: return false
        var candidate = host
        while (candidate.isNotEmpty()) {
            if (AD_DOMAINS.contains(candidate)) return true
            val dot = candidate.indexOf('.')
            if (dot < 0 || dot == candidate.lastIndex) break
            candidate = candidate.substring(dot + 1)
        }
        return false
    }

    fun shouldBlockResource(
        urlStr: String,
        adShieldEnabled: Boolean,
        liteMediaMode: Boolean,
        isMainFrame: Boolean
    ): Boolean {
        if (!adShieldEnabled || isMainFrame) return false
        val parsed = parseUrl(urlStr) ?: return false
        if (parsed.host.isEmpty()) return false
        if (MEDIA_EXTENSIONS.any { parsed.path.endsWith(it) }) {
            return false
        }
        if (isAdDomain(parsed.host)) return true

        val lowerUrl = urlStr.lowercase()
        if (AD_URL_TOKENS.any { lowerUrl.contains(it) }) {
            return true
        }
        if (liteMediaMode && (parsed.host.contains("fonts.googleapis") || parsed.host.contains("fonts.gstatic"))) {
            return true
        }
        return false
    }

    fun emptyBlockedResponse(urlStr: String): WebResourceResponse {
        val isJs = urlStr.contains(".js", ignoreCase = true)
        return if (isJs) {
            WebResourceResponse("application/javascript", "utf-8", ByteArrayInputStream(EMPTY_JS_BYTES))
        } else {
            WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(EMPTY_TEXT_BYTES))
        }
    }

    enum class NavDecision {
        ALLOW,
        ALLOW_AND_UPDATE_ROOT,
        BLOCK_AD_OR_SCHEME,
        BLOCK_EXTERNAL_REDIRECT
    }

    fun evaluateNavigation(
        targetUrl: String,
        activeRootDomain: String?,
        isForMainFrame: Boolean,
        awaitingInitialLand: Boolean,
        strictRedirectShield: Boolean,
        adShieldEnabled: Boolean,
        temporarilyAllowedHost: String?
    ): NavDecision {
        val parsed = parseUrl(targetUrl) ?: return NavDecision.BLOCK_AD_OR_SCHEME
        val scheme = parsed.scheme
        if (scheme.isNotEmpty() && scheme != "http" && scheme != "https") {
            if (ALLOWED_NON_HTTP_SCHEMES.contains(scheme)) {
                return NavDecision.ALLOW
            }
            return if (BLOCKED_SCHEMES.contains(scheme)) {
                NavDecision.BLOCK_AD_OR_SCHEME
            } else {
                NavDecision.BLOCK_AD_OR_SCHEME
            }
        }

        val host = parsed.host
        if (host.isEmpty()) return NavDecision.ALLOW
        if (adShieldEnabled && isAdDomain(host)) {
            return NavDecision.BLOCK_AD_OR_SCHEME
        }

        if (!isForMainFrame) {
            return NavDecision.ALLOW
        }

        if (awaitingInitialLand) {
            return NavDecision.ALLOW_AND_UPDATE_ROOT
        }

        if (strictRedirectShield && !activeRootDomain.isNullOrBlank()) {
            val targetRoot = extractRootDomain(host)
            if (targetRoot != activeRootDomain &&
                !isCompanionDomain(activeRootDomain, targetRoot) &&
                !host.equals(temporarilyAllowedHost, ignoreCase = true)
            ) {
                return NavDecision.BLOCK_EXTERNAL_REDIRECT
            }
        }
        return NavDecision.ALLOW
    }

    private fun isCompanionDomain(rootA: String, rootB: String): Boolean {
        return COMPANION_GROUPS.any { group -> rootA in group && rootB in group }
    }

    fun extractRootDomain(rawHost: String?): String {
        val host = rawHost?.lowercase()?.trim('.') ?: return ""
        val parts = host.split('.')
        if (parts.size <= 2) return host
        val last = parts.last()
        val secondLast = parts[parts.size - 2]
        return if (last.length == 2 && secondLast in setOf("co", "com", "org", "net", "gov", "edu", "ac") && parts.size >= 3) {
            parts.takeLast(3).joinToString(".")
        } else {
            parts.takeLast(2).joinToString(".")
        }
    }

    fun buildPageScript(
        strictRedirect: Boolean,
        cosmeticCleaner: Boolean,
        autoSelectCategory: Boolean,
        categoryKeyword: String,
        autoFullscreenVideo: Boolean
    ): String {
        val safeKeyword = JSONObject.quote(categoryKeyword.trim())
        return """
            (function() {
              try {
                if (!window.__auraShieldInstalled) {
                  window.__auraShieldInstalled = true;
                  if ($strictRedirect) {
                    window.open = function() {
                      try { if (window.AuraBridge) window.AuraBridge.onBlocked('popup'); } catch(e) {}
                      return null;
                    };
                    window.alert = function() {};
                    window.confirm = function() { return false; };
                    window.onbeforeunload = null;
                    document.addEventListener('click', function(ev) {
                      var el = ev.target;
                      while (el && el.tagName && el.tagName.toLowerCase() !== 'a') {
                        el = el.parentElement;
                      }
                      if (el && el.tagName && el.tagName.toLowerCase() === 'a') {
                        var t = (el.getAttribute('target') || '').toLowerCase();
                        if (t === '_blank') {
                          el.removeAttribute('target');
                        }
                      }
                    }, true);
                  }
                }

                if ($cosmeticCleaner) {
                  if (!document.getElementById('aura-cosmetic-css')) {
                    var st = document.createElement('style');
                    st.id = 'aura-cosmetic-css';
                    st.textContent = [
                      'ins.adsbygoogle, [id^="google_ads"], [id^="div-gpt-ad"],',
                      '.popunder, .ad-banner, .ads-overlay, .floating-ad, .sticky-ad { display: none !important; }'
                    ].join(' ');
                    (document.head || document.documentElement).appendChild(st);
                  }
                }

                if ($autoSelectCategory) {
                  var kw = ($safeKeyword || '').trim().toLowerCase();
                  var curKey = location.href;
                  if (kw.length > 0 && window.__auraCatDoneUrl !== curKey && location.hostname.indexOf('youtube.com') === -1) {
                    var tries = 0;
                    var tryPick = function() {
                      if (window.__auraCatDoneUrl === curKey) return;
                      tries++;
                      var nodes = document.querySelectorAll('a, button, [role="tab"], [role="button"], li, span, option');
                      var best = null;
                      var partial = null;
                      for (var j = 0; j < nodes.length && j < 600; j++) {
                        var n = nodes[j];
                        var rect = n.getBoundingClientRect();
                        if (rect.width <= 0 || rect.height <= 0) continue;
                        var txt = (n.innerText || n.textContent || '').replace(/\s+/g, ' ').trim();
                        if (!txt || txt.length > 42) continue;
                        var low = txt.toLowerCase();
                        if (low === kw) { best = n; break; }
                        if (!partial && (low.indexOf(kw + ' ') === 0 || low.indexOf(' ' + kw) >= 0 || low === kw + 's')) {
                          partial = n;
                        }
                      }
                      var target = best || partial;
                      if (target) {
                        window.__auraCatDoneUrl = curKey;
                        try { target.scrollIntoView({ behavior: 'smooth', block: 'center' }); } catch(e) {}
                        if (target.tagName && target.tagName.toLowerCase() === 'option' && target.parentElement) {
                          target.selected = true;
                          target.parentElement.dispatchEvent(new Event('change', { bubbles: true }));
                        } else {
                          target.click();
                        }
                        try { if (window.AuraBridge) window.AuraBridge.onCategoryMatched(kw); } catch(e) {}
                      } else if (tries < 6) {
                        setTimeout(tryPick, 700);
                      }
                    };
                    setTimeout(tryPick, 450);
                  }
                }

                if ($autoFullscreenVideo && !window.__auraAutoFsHooked) {
                  window.__auraAutoFsHooked = true;
                  document.addEventListener('playing', function(ev) {
                    var v = ev.target;
                    if (v && v.tagName && v.tagName.toLowerCase() === 'video') {
                      if (!document.fullscreenElement && !document.webkitFullscreenElement && window.__auraFsDoneFor !== location.href) {
                        window.__auraFsDoneFor = location.href;
                        try {
                          if (v.requestFullscreen) v.requestFullscreen();
                          else if (v.webkitRequestFullscreen) v.webkitRequestFullscreen();
                        } catch(e) {}
                      }
                    }
                  }, true);
                }
              } catch(err) {}
            })();
        """.trimIndent()
    }
}
