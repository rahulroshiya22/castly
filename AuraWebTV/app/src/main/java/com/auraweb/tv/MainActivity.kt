package com.auraweb.tv

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.auraweb.tv.data.AppPrefs
import com.auraweb.tv.data.BookmarkItem
import com.auraweb.tv.shield.AdShieldEngine
import com.auraweb.tv.sync.PhoneSyncServer
import com.auraweb.tv.ui.BookmarkAdapter
import com.auraweb.tv.utils.QrGenerator
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : AppCompatActivity(), PhoneSyncServer.Listener {

    companion object {
        private const val UA_DESKTOP =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        private const val UA_SMART_TV =
            "Mozilla/5.0 (SMART-TV; Linux; Tizen 6.0) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 TV Safari/537.36"
        private const val UA_ANDROID_TV =
            "Mozilla/5.0 (Linux; Android 11; Shield Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        private const val UA_MOBILE =
            "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

        private val SPEED_STEPS = floatArrayOf(18f, 30f, 48f)
        private val ZOOM_STEPS = intArrayOf(75, 85, 100, 115, 130)
        private val DIM_ALPHAS = intArrayOf(0x00, 0x26, 0x4D, 0x73)
        private val DIM_LABELS = arrayOf("100%", "85%", "70%", "55%")
        private val UA_LABELS = arrayOf("Auto (Desktop/TV)", "Smart TV", "Android TV", "Mobile")
        private val SPEED_LABELS = arrayOf("Slow", "Normal", "Fast")
    }

    private lateinit var prefs: AppPrefs
    private lateinit var phoneServer: PhoneSyncServer
    private val mainHandler = Handler(Looper.getMainLooper())
    private val bgExecutor = Executors.newSingleThreadExecutor()

    // Core containers
    private lateinit var webContainer: FrameLayout
    private lateinit var webView: WebView
    private lateinit var fullscreenVideoContainer: FrameLayout
    private lateinit var dimOverlay: View
    private lateinit var airCursor: View
    private lateinit var webProgressBar: ProgressBar
    private lateinit var webLoadingPill: LinearLayout
    private lateinit var tvWebLoadingText: TextView
    private lateinit var webErrorOverlay: LinearLayout
    private lateinit var tvWebErrorTitle: TextView
    private lateinit var tvWebErrorDetail: TextView
    private lateinit var btnErrorRetry: Button
    private lateinit var btnErrorEditUrl: Button
    private lateinit var btnErrorHome: Button
    private lateinit var tvSubtleToast: TextView

    // Top Floating HUD
    private lateinit var floatingTopBar: LinearLayout
    private lateinit var btnHudHome: Button
    private lateinit var btnHudBack: Button
    private lateinit var btnHudReload: Button
    private lateinit var tvHudTitle: TextView
    private lateinit var tvShieldBadge: TextView
    private lateinit var btnHudAllowOnce: Button
    private lateinit var btnHudCursor: Button
    private lateinit var btnHudCustomize: Button

    // Home Hub
    private lateinit var homeHubOverlay: LinearLayout
    private lateinit var btnHomeAddUrl: Button
    private lateinit var btnHomeResume: Button
    private lateinit var btnHomeCustomize: Button
    private lateinit var heroStartupCard: LinearLayout
    private lateinit var tvHeroEyebrow: TextView
    private lateinit var tvHeroTitle: TextView
    private lateinit var tvHeroSub: TextView
    private lateinit var tvHeroActionBadge: TextView
    private lateinit var rvBookmarks: RecyclerView
    private lateinit var ivQrCode: ImageView
    private lateinit var tvPhoneUrl: TextView
    private lateinit var tvHubActiveProfile: TextView
    private lateinit var bookmarkAdapter: BookmarkAdapter

    // Studio Drawer
    private lateinit var studioDrawerBackdrop: FrameLayout
    private lateinit var studioDrawerPanel: LinearLayout
    private lateinit var btnStudioClose: Button
    private lateinit var tvStudioShieldStats: TextView
    private lateinit var rowStudioStartupUrl: LinearLayout
    private lateinit var tvStudioStartupValue: TextView
    private lateinit var rowStudioAutoLaunch: LinearLayout
    private lateinit var tvStudioAutoLaunchVal: TextView
    private lateinit var rowStudioAutoCategory: LinearLayout
    private lateinit var tvStudioAutoCatVal: TextView
    private lateinit var rowStudioCategoryKeyword: LinearLayout
    private lateinit var tvStudioCatKeywordVal: TextView
    private lateinit var rowStudioStrictRedirect: LinearLayout
    private lateinit var tvStudioStrictVal: TextView
    private lateinit var rowStudioAdShield: LinearLayout
    private lateinit var tvStudioAdShieldVal: TextView
    private lateinit var rowStudioCosmetic: LinearLayout
    private lateinit var tvStudioCosmeticVal: TextView
    private lateinit var rowStudioAutoFs: LinearLayout
    private lateinit var tvStudioAutoFsVal: TextView
    private lateinit var rowStudioCursorMode: LinearLayout
    private lateinit var tvStudioCursorModeVal: TextView
    private lateinit var rowStudioCursorSpeed: LinearLayout
    private lateinit var tvStudioCursorSpeedVal: TextView
    private lateinit var rowStudioUa: LinearLayout
    private lateinit var tvStudioUaVal: TextView
    private lateinit var rowStudioZoom: LinearLayout
    private lateinit var tvStudioZoomVal: TextView
    private lateinit var rowStudioDimmer: LinearLayout
    private lateinit var tvStudioDimmerVal: TextView
    private lateinit var rowStudioLite: LinearLayout
    private lateinit var tvStudioLiteVal: TextView
    private lateinit var btnStudioPinCurrent: Button
    private lateinit var btnStudioClearData: Button

    // Runtime state
    private val blockedCounter = AtomicInteger(0)
    @Volatile
    private var activeRootDomain: String? = null
    private var activeCategoryOverride: String? = null
    private var currentLoadedUrl: String = ""
    private var lastBlockedRedirectUrl: String? = null
    @Volatile
    private var temporarilyAllowedHost: String? = null
    @Volatile
    private var awaitingInitialLand = false
    private var pageHasMainError = false
    private var customVideoView: View? = null
    private var customVideoCallback: WebChromeClient.CustomViewCallback? = null

    private var cursorX = 500f
    private var cursorY = 320f
    private var lastBackPressMs = 0L
    private var backLongPressHandled = false

    private val hideHudRunnable = Runnable { hideFloatingHud() }
    private val hideToastRunnable = Runnable { tvSubtleToast.visibility = View.GONE }
    private val settleInitialLandRunnable = Runnable { awaitingInitialLand = false }

    inner class AuraJsBridge {
        @JavascriptInterface
        fun onBlocked(@Suppress("UNUSED_PARAMETER") kind: String) {
            mainHandler.post {
                if (!isFinishing && !isDestroyed) incrementShieldCount()
            }
        }

        @JavascriptInterface
        fun onCategoryMatched(keyword: String) {
            mainHandler.post {
                if (!isFinishing && !isDestroyed) showSubtleToast("Category selected: $keyword")
            }
        }

        @JavascriptInterface
        fun onTopEdgeReached() {
            mainHandler.post {
                if (!isFinishing && !isDestroyed) showFloatingHud(autoHide = true)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyImmersiveMode()
        setContentView(R.layout.activity_main)

        prefs = AppPrefs(this)
        phoneServer = PhoneSyncServer(this, this)

        bindViews()
        setupWebView()
        setupFloatingHud()
        setupErrorOverlay()
        setupHomeHub()
        setupStudioDrawer()
        applyVisualPreferences()

        handleIncomingOrStartupIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) {
            handleIncomingOrStartupIntent(intent)
        }
    }

    override fun onStart() {
        super.onStart()
        bgExecutor.execute {
            val syncUrl = phoneServer.start()
            mainHandler.post {
                if (!syncUrl.isNullOrBlank()) {
                    tvPhoneUrl.text = syncUrl
                    bgExecutor.execute {
                        val bmp = QrGenerator.generate(syncUrl, 280)
                        if (bmp != null) {
                            mainHandler.post { ivQrCode.setImageBitmap(bmp) }
                        }
                    }
                } else {
                    tvPhoneUrl.text = "Connect TV to Wi-Fi"
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        phoneServer.stop()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveMode()
        webView.onResume()
    }

    override fun onPause() {
        super.onPause()
        webView.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
        phoneServer.stop()
        bgExecutor.shutdownNow()
        try {
            webView.stopLoading()
            webContainer.removeAllViews()
            webView.destroy()
        } catch (_: Exception) {
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveMode()
    }

    private fun applyImmersiveMode() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
    }

    private fun bindViews() {
        webContainer = findViewById(R.id.webContainer)
        webView = findViewById(R.id.webView)
        fullscreenVideoContainer = findViewById(R.id.fullscreenVideoContainer)
        dimOverlay = findViewById(R.id.dimOverlay)
        airCursor = findViewById(R.id.airCursor)
        webProgressBar = findViewById(R.id.webProgressBar)
        webLoadingPill = findViewById(R.id.webLoadingPill)
        tvWebLoadingText = findViewById(R.id.tvWebLoadingText)
        webErrorOverlay = findViewById(R.id.webErrorOverlay)
        tvWebErrorTitle = findViewById(R.id.tvWebErrorTitle)
        tvWebErrorDetail = findViewById(R.id.tvWebErrorDetail)
        btnErrorRetry = findViewById(R.id.btnErrorRetry)
        btnErrorEditUrl = findViewById(R.id.btnErrorEditUrl)
        btnErrorHome = findViewById(R.id.btnErrorHome)
        tvSubtleToast = findViewById(R.id.tvSubtleToast)

        floatingTopBar = findViewById(R.id.floatingTopBar)
        btnHudHome = findViewById(R.id.btnHudHome)
        btnHudBack = findViewById(R.id.btnHudBack)
        btnHudReload = findViewById(R.id.btnHudReload)
        tvHudTitle = findViewById(R.id.tvHudTitle)
        tvShieldBadge = findViewById(R.id.tvShieldBadge)
        btnHudAllowOnce = findViewById(R.id.btnHudAllowOnce)
        btnHudCursor = findViewById(R.id.btnHudCursor)
        btnHudCustomize = findViewById(R.id.btnHudCustomize)

        homeHubOverlay = findViewById(R.id.homeHubOverlay)
        btnHomeAddUrl = findViewById(R.id.btnHomeAddUrl)
        btnHomeResume = findViewById(R.id.btnHomeResume)
        btnHomeCustomize = findViewById(R.id.btnHomeCustomize)
        heroStartupCard = findViewById(R.id.heroStartupCard)
        tvHeroEyebrow = findViewById(R.id.tvHeroEyebrow)
        tvHeroTitle = findViewById(R.id.tvHeroTitle)
        tvHeroSub = findViewById(R.id.tvHeroSub)
        tvHeroActionBadge = findViewById(R.id.tvHeroActionBadge)
        rvBookmarks = findViewById(R.id.rvBookmarks)
        ivQrCode = findViewById(R.id.ivQrCode)
        tvPhoneUrl = findViewById(R.id.tvPhoneUrl)
        tvHubActiveProfile = findViewById(R.id.tvHubActiveProfile)

        studioDrawerBackdrop = findViewById(R.id.studioDrawerBackdrop)
        studioDrawerPanel = findViewById(R.id.studioDrawerPanel)
        btnStudioClose = findViewById(R.id.btnStudioClose)
        tvStudioShieldStats = findViewById(R.id.tvStudioShieldStats)
        rowStudioStartupUrl = findViewById(R.id.rowStudioStartupUrl)
        tvStudioStartupValue = findViewById(R.id.tvStudioStartupValue)
        rowStudioAutoLaunch = findViewById(R.id.rowStudioAutoLaunch)
        tvStudioAutoLaunchVal = findViewById(R.id.tvStudioAutoLaunchVal)
        rowStudioAutoCategory = findViewById(R.id.rowStudioAutoCategory)
        tvStudioAutoCatVal = findViewById(R.id.tvStudioAutoCatVal)
        rowStudioCategoryKeyword = findViewById(R.id.rowStudioCategoryKeyword)
        tvStudioCatKeywordVal = findViewById(R.id.tvStudioCatKeywordVal)
        rowStudioStrictRedirect = findViewById(R.id.rowStudioStrictRedirect)
        tvStudioStrictVal = findViewById(R.id.tvStudioStrictVal)
        rowStudioAdShield = findViewById(R.id.rowStudioAdShield)
        tvStudioAdShieldVal = findViewById(R.id.tvStudioAdShieldVal)
        rowStudioCosmetic = findViewById(R.id.rowStudioCosmetic)
        tvStudioCosmeticVal = findViewById(R.id.tvStudioCosmeticVal)
        rowStudioAutoFs = findViewById(R.id.rowStudioAutoFs)
        tvStudioAutoFsVal = findViewById(R.id.tvStudioAutoFsVal)
        rowStudioCursorMode = findViewById(R.id.rowStudioCursorMode)
        tvStudioCursorModeVal = findViewById(R.id.tvStudioCursorModeVal)
        rowStudioCursorSpeed = findViewById(R.id.rowStudioCursorSpeed)
        tvStudioCursorSpeedVal = findViewById(R.id.tvStudioCursorSpeedVal)
        rowStudioUa = findViewById(R.id.rowStudioUa)
        tvStudioUaVal = findViewById(R.id.tvStudioUaVal)
        rowStudioZoom = findViewById(R.id.rowStudioZoom)
        tvStudioZoomVal = findViewById(R.id.tvStudioZoomVal)
        rowStudioDimmer = findViewById(R.id.rowStudioDimmer)
        tvStudioDimmerVal = findViewById(R.id.tvStudioDimmerVal)
        rowStudioLite = findViewById(R.id.rowStudioLite)
        tvStudioLiteVal = findViewById(R.id.tvStudioLiteVal)
        btnStudioPinCurrent = findViewById(R.id.btnStudioPinCurrent)
        btnStudioClearData = findViewById(R.id.btnStudioClearData)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        webView.setBackgroundColor(Color.parseColor("#06090F"))
        webView.isVerticalScrollBarEnabled = false
        webView.isHorizontalScrollBarEnabled = false
        webView.isFocusable = true
        webView.isFocusableInTouchMode = true

        val s = webView.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.allowFileAccess = true
        s.allowContentAccess = true
        s.cacheMode = WebSettings.LOAD_DEFAULT
        s.loadWithOverviewMode = true
        s.useWideViewPort = true
        s.builtInZoomControls = true
        s.displayZoomControls = false
        s.mediaPlaybackRequiresUserGesture = false
        s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        s.setSupportMultipleWindows(true)
        s.javaScriptCanOpenWindowsAutomatically = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            s.safeBrowsingEnabled = false
        }

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.addJavascriptInterface(AuraJsBridge(), "AuraBridge")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val reqUrl = request?.url?.toString() ?: return null
                val blocked = AdShieldEngine.shouldBlockResource(
                    urlStr = reqUrl,
                    adShieldEnabled = prefs.adNetworkShield,
                    liteMediaMode = prefs.liteMediaMode,
                    isMainFrame = request.isForMainFrame
                )
                if (blocked) {
                    mainHandler.post { incrementShieldCount() }
                    return AdShieldEngine.emptyBlockedResponse(reqUrl)
                }
                return null
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val targetUrl = request?.url?.toString() ?: return false
                return handleOverrideNavigation(targetUrl, request.isForMainFrame)
            }

            @Suppress("DEPRECATION")
            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                if (url.isNullOrBlank()) return false
                return handleOverrideNavigation(url, true)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (!url.isNullOrBlank() && url != "about:blank") {
                    hideWebErrorScreen()
                    currentLoadedUrl = url
                    val host = safeHost(url)?.removePrefix("www.") ?: url
                    tvHudTitle.text = host
                    tvWebLoadingText.text = "Loading $host..."
                    if (homeHubOverlay.visibility != View.VISIBLE) {
                        webLoadingPill.visibility = View.VISIBLE
                    }
                }
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                if (!pageHasMainError) {
                    injectEnhancementScript(view, includeCategoryAndFs = false)
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                webLoadingPill.visibility = View.GONE
                webProgressBar.visibility = View.GONE
                if (pageHasMainError) return

                if (!url.isNullOrBlank() && url != "about:blank") {
                    currentLoadedUrl = url
                    if (awaitingInitialLand) {
                        val landedHost = Uri.parse(url).host
                        if (!landedHost.isNullOrBlank()) {
                            activeRootDomain = AdShieldEngine.extractRootDomain(landedHost)
                        }
                        mainHandler.removeCallbacks(settleInitialLandRunnable)
                        mainHandler.postDelayed(settleInitialLandRunnable, 2200)
                    }
                }
                injectEnhancementScript(view, includeCategoryAndFs = true)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) error?.errorCode ?: -1 else -1
                    val desc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        error?.description?.toString() ?: "Connection failed"
                    } else {
                        "Connection failed"
                    }
                    if (isAbortedOrStaleError(request.url?.toString(), code, desc)) return
                    showWebErrorScreen(request.url?.toString() ?: currentLoadedUrl, code, desc)
                }
            }

            @Suppress("DEPRECATION")
            @Deprecated("Deprecated in Java")
            override fun onReceivedError(
                view: WebView?,
                errorCode: Int,
                description: String?,
                failingUrl: String?
            ) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                    val desc = description ?: "Connection failed"
                    if (isAbortedOrStaleError(failingUrl, errorCode, desc)) return
                    showWebErrorScreen(failingUrl ?: currentLoadedUrl, errorCode, desc)
                }
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?
            ) {
                handler?.cancel()
                val errUrl = error?.url ?: ""
                val errRoot = AdShieldEngine.extractRootDomain(safeHost(errUrl))
                if (errRoot.isNotEmpty() && errRoot != activeRootDomain) {
                    return
                }
                showWebErrorScreen(
                    errUrl.ifBlank { currentLoadedUrl },
                    -11,
                    "SSL certificate verification failed"
                )
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                incrementShieldCount()
                return false
            }

            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (homeHubOverlay.visibility == View.VISIBLE) {
                    webProgressBar.visibility = View.GONE
                    webLoadingPill.visibility = View.GONE
                    return
                }
                if (newProgress in 1..99) {
                    webProgressBar.visibility = View.VISIBLE
                    webProgressBar.progress = newProgress
                    if (newProgress >= 85) {
                        webLoadingPill.visibility = View.GONE
                    }
                } else {
                    webProgressBar.visibility = View.GONE
                    webLoadingPill.visibility = View.GONE
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                    tvHudTitle.text = title
                }
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null) {
                    callback?.onCustomViewHidden()
                    return
                }
                if (customVideoView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customVideoView = view
                customVideoCallback = callback
                fullscreenVideoContainer.removeAllViews()
                fullscreenVideoContainer.addView(view)
                fullscreenVideoContainer.visibility = View.VISIBLE
                airCursor.visibility = View.GONE
                hideFloatingHud()
                applyImmersiveMode()
            }

            override fun onHideCustomView() {
                exitCustomVideoFullscreen()
            }
        }

        webContainer.post {
            cursorX = (webContainer.width / 2f).coerceAtLeast(160f)
            cursorY = (webContainer.height / 2f).coerceAtLeast(120f)
            updateCursorPosition()
        }
    }

    private fun injectEnhancementScript(view: WebView?, includeCategoryAndFs: Boolean) {
        val kw = activeCategoryOverride?.takeIf { it.isNotBlank() } ?: prefs.categoryKeyword
        val js = AdShieldEngine.buildPageScript(
            strictRedirect = prefs.strictRedirectShield,
            cosmeticCleaner = prefs.cosmeticCleaner,
            autoSelectCategory = includeCategoryAndFs && prefs.autoSelectCategory && kw.isNotBlank(),
            categoryKeyword = kw,
            autoFullscreenVideo = includeCategoryAndFs && prefs.autoFullscreenVideo
        )
        view?.evaluateJavascript(js, null)
    }

    private fun handleOverrideNavigation(targetUrl: String, isMainFrame: Boolean): Boolean {
        val decision = AdShieldEngine.evaluateNavigation(
            targetUrl = targetUrl,
            activeRootDomain = activeRootDomain,
            isForMainFrame = isMainFrame,
            awaitingInitialLand = awaitingInitialLand,
            strictRedirectShield = prefs.strictRedirectShield,
            adShieldEnabled = prefs.adNetworkShield,
            temporarilyAllowedHost = temporarilyAllowedHost
        )
        return when (decision) {
            AdShieldEngine.NavDecision.ALLOW -> false
            AdShieldEngine.NavDecision.ALLOW_AND_UPDATE_ROOT -> {
                val host = Uri.parse(targetUrl).host
                if (!host.isNullOrBlank()) {
                    activeRootDomain = AdShieldEngine.extractRootDomain(host)
                    applyUserAgentForUrl(targetUrl)
                }
                false
            }
            AdShieldEngine.NavDecision.BLOCK_AD_OR_SCHEME -> {
                incrementShieldCount()
                true
            }
            AdShieldEngine.NavDecision.BLOCK_EXTERNAL_REDIRECT -> {
                incrementShieldCount()
                lastBlockedRedirectUrl = targetUrl
                val blockedHost = Uri.parse(targetUrl).host ?: "external site"
                btnHudAllowOnce.visibility = View.VISIBLE
                showSubtleToast("Blocked redirect -> $blockedHost (Press MENU to allow)")
                true
            }
        }
    }

    private fun safeHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return try {
            Uri.parse(url).host
        } catch (_: Exception) {
            null
        }
    }

    private fun isAbortedOrStaleError(failingUrl: String?, errorCode: Int, desc: String): Boolean {
        if (errorCode == -3 || desc.contains("ERR_ABORTED", ignoreCase = true)) return true
        val failingHost = safeHost(failingUrl)
        val currentHost = safeHost(currentLoadedUrl)
        if (!awaitingInitialLand && !failingHost.isNullOrBlank() && !currentHost.isNullOrBlank() &&
            !failingHost.equals(currentHost, ignoreCase = true)
        ) {
            return true
        }
        return false
    }

    private fun showWebErrorScreen(failingUrl: String, errorCode: Int, rawDesc: String) {
        pageHasMainError = true
        webLoadingPill.visibility = View.GONE
        webProgressBar.visibility = View.GONE
        if (homeHubOverlay.visibility == View.VISIBLE) return

        val host = safeHost(failingUrl) ?: failingUrl
        tvWebErrorTitle.text = "Could not open $host"
        val hint = when {
            rawDesc.contains("TIMED_OUT", ignoreCase = true) || errorCode == -8 ->
                "Connection timed out ($rawDesc). The server is unreachable or blocked by your network/ISP DNS."
            rawDesc.contains("NAME_NOT_RESOLVED", ignoreCase = true) || errorCode == -2 ->
                "Domain not found ($rawDesc). Check the URL spelling or Wi-Fi connection."
            errorCode == -11 ->
                "SSL certificate error ($rawDesc). The site's HTTPS certificate could not be verified."
            else ->
                "Load failed ($rawDesc, code $errorCode)."
        }
        tvWebErrorDetail.text = hint
        webErrorOverlay.visibility = View.VISIBLE
        airCursor.visibility = View.GONE
        btnErrorRetry.post { btnErrorRetry.requestFocus() }
    }

    private fun hideWebErrorScreen() {
        pageHasMainError = false
        webErrorOverlay.visibility = View.GONE
    }

    private fun setupErrorOverlay() {
        btnErrorRetry.setOnClickListener {
            val target = currentLoadedUrl.ifBlank { prefs.startupUrl }
            if (target.isNotBlank()) loadWebUrl(target) else showHomeHub()
        }
        btnErrorEditUrl.setOnClickListener {
            showUrlEditorDialog(
                BookmarkItem("edit", "", currentLoadedUrl, "#22D3EE", prefs.categoryKeyword)
            )
        }
        btnErrorHome.setOnClickListener { showHomeHub() }
    }

    private fun setupFloatingHud() {
        btnHudHome.setOnClickListener {
            hideFloatingHud()
            showHomeHub()
        }
        btnHudBack.setOnClickListener {
            if (webView.canGoBack()) {
                hideWebErrorScreen()
                webView.goBack()
            } else {
                showHomeHub()
            }
            scheduleHudHide()
        }
        btnHudReload.setOnClickListener {
            hideWebErrorScreen()
            awaitingInitialLand = true
            webView.reload()
            hideFloatingHud()
        }
        tvShieldBadge.setOnClickListener { openStudioDrawer() }
        btnHudAllowOnce.setOnClickListener {
            val url = lastBlockedRedirectUrl ?: return@setOnClickListener
            temporarilyAllowedHost = Uri.parse(url).host
            btnHudAllowOnce.visibility = View.GONE
            lastBlockedRedirectUrl = null
            loadWebUrl(url)
        }
        btnHudCursor.setOnClickListener {
            prefs.cursorMode = !prefs.cursorMode
            applyVisualPreferences()
            scheduleHudHide()
        }
        btnHudCustomize.setOnClickListener {
            openStudioDrawer()
        }

        val hudButtons = listOf(btnHudHome, btnHudBack, btnHudReload, tvShieldBadge, btnHudAllowOnce, btnHudCursor, btnHudCustomize)
        hudButtons.forEach { v ->
            v.setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) scheduleHudHide()
            }
            v.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    hideFloatingHud()
                    true
                } else {
                    false
                }
            }
        }
    }

    private fun setupHomeHub() {
        bookmarkAdapter = BookmarkAdapter(
            items = prefs.getBookmarks(),
            startupUrl = prefs.startupUrl,
            onClick = { item ->
                activeCategoryOverride = item.autoCategory.takeIf { it.isNotBlank() }
                loadWebUrl(item.url)
            },
            onLongClick = { item ->
                showBookmarkActionsDialog(item)
            }
        )
        rvBookmarks.layoutManager = GridLayoutManager(this, 2)
        rvBookmarks.adapter = bookmarkAdapter

        btnHomeAddUrl.setOnClickListener { showUrlEditorDialog(null) }
        btnHomeResume.setOnClickListener {
            if (currentLoadedUrl.isNotBlank()) {
                hideHomeHub(immediate = false)
            }
        }
        btnHomeCustomize.setOnClickListener { openStudioDrawer() }

        heroStartupCard.setOnClickListener {
            val startup = prefs.startupUrl
            if (startup.isNotBlank()) {
                activeCategoryOverride = null
                loadWebUrl(startup)
            } else {
                showUrlEditorDialog(null, forceStartup = true)
            }
        }
        heroStartupCard.setOnLongClickListener {
            showUrlEditorDialog(
                BookmarkItem(
                    id = "startup",
                    title = "Startup Web App",
                    url = prefs.startupUrl,
                    accentHex = "#F59E0B",
                    autoCategory = prefs.categoryKeyword
                ),
                forceStartup = true
            )
            true
        }

        attachFocusScale(heroStartupCard, 1.02f)
        attachFocusScale(btnHomeAddUrl, 1.05f)
        attachFocusScale(btnHomeResume, 1.05f)
        attachFocusScale(btnHomeCustomize, 1.05f)

        refreshHomeHub()
    }

    private fun setupStudioDrawer() {
        studioDrawerBackdrop.setOnClickListener { closeStudioDrawer() }
        btnStudioClose.setOnClickListener { closeStudioDrawer() }

        rowStudioStartupUrl.setOnClickListener {
            showSingleInputDialog(
                title = "Startup Web URL",
                hint = "https://...",
                initialValue = prefs.startupUrl
            ) { input ->
                prefs.startupUrl = if (input.isBlank()) "" else prefs.normalizeUrl(input)
                refreshHomeHub()
                refreshStudioRows()
            }
        }

        rowStudioAutoLaunch.setOnClickListener {
            prefs.autoOpenStartup = !prefs.autoOpenStartup
            refreshHomeHub()
            refreshStudioRows()
        }

        rowStudioAutoCategory.setOnClickListener {
            prefs.autoSelectCategory = !prefs.autoSelectCategory
            refreshHomeHub()
            refreshStudioRows()
        }

        rowStudioCategoryKeyword.setOnClickListener {
            showSingleInputDialog(
                title = "Target Category Keyword",
                hint = "e.g. India",
                initialValue = prefs.categoryKeyword
            ) { input ->
                prefs.categoryKeyword = input
                refreshHomeHub()
                refreshStudioRows()
            }
        }

        rowStudioStrictRedirect.setOnClickListener {
            prefs.strictRedirectShield = !prefs.strictRedirectShield
            refreshStudioRows()
        }

        rowStudioAdShield.setOnClickListener {
            prefs.adNetworkShield = !prefs.adNetworkShield
            refreshStudioRows()
        }

        rowStudioCosmetic.setOnClickListener {
            prefs.cosmeticCleaner = !prefs.cosmeticCleaner
            refreshStudioRows()
        }

        rowStudioAutoFs.setOnClickListener {
            prefs.autoFullscreenVideo = !prefs.autoFullscreenVideo
            refreshStudioRows()
        }

        rowStudioCursorMode.setOnClickListener {
            prefs.cursorMode = !prefs.cursorMode
            applyVisualPreferences()
            refreshStudioRows()
        }

        rowStudioCursorSpeed.setOnClickListener {
            prefs.cursorSpeed = (prefs.cursorSpeed + 1) % 3
            refreshStudioRows()
        }

        rowStudioUa.setOnClickListener {
            prefs.userAgentMode = (prefs.userAgentMode + 1) % UA_LABELS.size
            applyUserAgentForUrl(currentLoadedUrl)
            applyVisualPreferences()
            refreshStudioRows()
            if (currentLoadedUrl.isNotBlank()) {
                awaitingInitialLand = true
                webView.reload()
            }
        }

        rowStudioZoom.setOnClickListener {
            val idx = ZOOM_STEPS.indexOf(prefs.zoomPercent).let { if (it < 0) 2 else it }
            prefs.zoomPercent = ZOOM_STEPS[(idx + 1) % ZOOM_STEPS.size]
            applyVisualPreferences()
            refreshStudioRows()
        }

        rowStudioDimmer.setOnClickListener {
            prefs.dimLevel = (prefs.dimLevel + 1) % DIM_ALPHAS.size
            applyVisualPreferences()
            refreshStudioRows()
        }

        rowStudioLite.setOnClickListener {
            prefs.liteMediaMode = !prefs.liteMediaMode
            refreshStudioRows()
        }

        btnStudioPinCurrent.setOnClickListener {
            val url = currentLoadedUrl.ifBlank { prefs.startupUrl }
            if (url.isBlank()) {
                showUrlEditorDialog(null)
            } else {
                val title = webView.title?.takeIf { it.isNotBlank() } ?: ""
                showUrlEditorDialog(BookmarkItem("new", title, url, "#22D3EE", prefs.categoryKeyword))
            }
        }

        btnStudioClearData.setOnClickListener {
            webView.clearCache(true)
            webView.clearHistory()
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            showSubtleToast("Cache & site data cleared")
            if (currentLoadedUrl.isNotBlank()) {
                hideWebErrorScreen()
                awaitingInitialLand = true
                webView.reload()
            }
        }
    }

    private fun handleIncomingOrStartupIntent(intent: Intent) {
        val dataUrl = intent.dataString
        if (!dataUrl.isNullOrBlank() && (dataUrl.startsWith("http://") || dataUrl.startsWith("https://"))) {
            loadWebUrl(dataUrl, immediateHideHub = true)
            return
        }
        val extraUrl = intent.getStringExtra("url")
        if (!extraUrl.isNullOrBlank()) {
            loadWebUrl(extraUrl, immediateHideHub = true)
            return
        }
        val startup = prefs.startupUrl
        if (prefs.autoOpenStartup && startup.isNotBlank()) {
            loadWebUrl(startup, immediateHideHub = true)
        } else {
            showHomeHub()
        }
    }

    private fun loadWebUrl(rawUrl: String, immediateHideHub: Boolean = false) {
        val normalized = prefs.normalizeUrl(rawUrl)
        if (normalized.isBlank()) return
        val host = Uri.parse(normalized).host
        activeRootDomain = AdShieldEngine.extractRootDomain(host)
        temporarilyAllowedHost = null
        lastBlockedRedirectUrl = null
        awaitingInitialLand = true
        mainHandler.removeCallbacks(settleInitialLandRunnable)
        mainHandler.postDelayed(settleInitialLandRunnable, 12000)

        hideWebErrorScreen()
        btnHudAllowOnce.visibility = View.GONE
        currentLoadedUrl = normalized
        val cleanHost = host?.removePrefix("www.") ?: normalized
        tvHudTitle.text = cleanHost
        tvWebLoadingText.text = "Loading $cleanHost..."
        webLoadingPill.visibility = View.VISIBLE

        hideHomeHub(immediate = immediateHideHub)
        closeStudioDrawer()
        hideFloatingHud()
        applyUserAgentForUrl(normalized)
        applyVisualPreferences()
        webView.loadUrl(normalized)
        showSubtleToast("Opening $cleanHost • Press MENU or hold BACK for options")
    }

    private fun showHomeHub() {
        exitCustomVideoFullscreen()
        hideFloatingHud()
        closeStudioDrawer()
        hideWebErrorScreen()
        webLoadingPill.visibility = View.GONE
        webProgressBar.visibility = View.GONE
        refreshHomeHub()
        webContainer.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        homeHubOverlay.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        homeHubOverlay.animate().cancel()
        homeHubOverlay.visibility = View.VISIBLE
        homeHubOverlay.alpha = 1f
        btnHomeResume.visibility = if (currentLoadedUrl.isNotBlank()) View.VISIBLE else View.GONE
        airCursor.visibility = View.GONE
        heroStartupCard.post { heroStartupCard.requestFocus() }
    }

    private fun hideHomeHub(immediate: Boolean) {
        webContainer.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        homeHubOverlay.animate().cancel()
        if (immediate || homeHubOverlay.visibility != View.VISIBLE) {
            homeHubOverlay.visibility = View.GONE
            applyVisualPreferences()
            webContainer.requestFocus()
        } else {
            homeHubOverlay.animate()
                .alpha(0f)
                .setDuration(130)
                .withEndAction {
                    homeHubOverlay.visibility = View.GONE
                    applyVisualPreferences()
                    if (floatingTopBar.visibility != View.VISIBLE) {
                        webContainer.requestFocus()
                    }
                }
                .start()
        }
    }

    private fun showFloatingHud(autoHide: Boolean) {
        if (homeHubOverlay.visibility == View.VISIBLE || customVideoView != null) return
        floatingTopBar.visibility = View.VISIBLE
        btnHudCustomize.post { btnHudCustomize.requestFocus() }
        if (autoHide) {
            scheduleHudHide()
        } else {
            mainHandler.removeCallbacks(hideHudRunnable)
        }
    }

    private fun scheduleHudHide() {
        mainHandler.removeCallbacks(hideHudRunnable)
        mainHandler.postDelayed(hideHudRunnable, 3800)
    }

    private fun hideFloatingHud() {
        mainHandler.removeCallbacks(hideHudRunnable)
        if (floatingTopBar.visibility == View.VISIBLE) {
            floatingTopBar.visibility = View.GONE
            if (homeHubOverlay.visibility != View.VISIBLE &&
                studioDrawerBackdrop.visibility != View.VISIBLE &&
                webErrorOverlay.visibility != View.VISIBLE
            ) {
                if (prefs.cursorMode) webContainer.requestFocus() else webView.requestFocus()
            }
        }
    }

    private fun openStudioDrawer() {
        mainHandler.removeCallbacks(hideHudRunnable)
        refreshStudioRows()
        webContainer.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        homeHubOverlay.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        studioDrawerBackdrop.visibility = View.VISIBLE
        studioDrawerPanel.translationX = 430f
        studioDrawerPanel.animate()
            .translationX(0f)
            .setDuration(190)
            .setInterpolator(DecelerateInterpolator())
            .start()
        rowStudioStartupUrl.post { rowStudioStartupUrl.requestFocus() }
    }

    private fun closeStudioDrawer() {
        if (studioDrawerBackdrop.visibility != View.VISIBLE) return
        studioDrawerPanel.animate()
            .translationX(430f)
            .setDuration(150)
            .withEndAction {
                studioDrawerBackdrop.visibility = View.GONE
                homeHubOverlay.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
                if (homeHubOverlay.visibility == View.VISIBLE) {
                    heroStartupCard.requestFocus()
                } else {
                    webContainer.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
                    if (prefs.cursorMode) webContainer.requestFocus() else webView.requestFocus()
                }
            }
            .start()
    }

    private fun refreshHomeHub() {
        val startup = prefs.startupUrl
        val cat = prefs.categoryKeyword
        val autoCatTag = if (prefs.autoSelectCategory && cat.isNotBlank()) "AUTO-CATEGORY: ${cat.uppercase()}" else "AUTO-CATEGORY: OFF"
        val autoLaunchTag = if (prefs.autoOpenStartup) "AUTO-OPEN: ON" else "AUTO-OPEN: OFF"
        tvHeroEyebrow.text = "STARTUP WEB APP • $autoLaunchTag • $autoCatTag"

        if (startup.isNotBlank()) {
            val host = Uri.parse(startup).host?.removePrefix("www.") ?: startup
            tvHeroTitle.text = host
            tvHeroSub.text = "$startup  (Long-press OK to edit)"
            tvHeroActionBadge.text = "Launch Now"
        } else {
            tvHeroTitle.text = "Set Your Web App URL"
            tvHeroSub.text = "Press OK to add a Live TV or web URL — or push it from your phone"
            tvHeroActionBadge.text = "Enter URL"
        }

        bookmarkAdapter.submitList(prefs.getBookmarks(), startup)
        val cursorText = if (prefs.cursorMode) "Cursor: ON" else "D-Pad Mode"
        tvHubActiveProfile.text = "$cursorText • ${UA_LABELS[prefs.userAgentMode]} • ${prefs.zoomPercent}%"
    }

    private fun refreshStudioRows() {
        val blocked = blockedCounter.get()
        tvStudioShieldStats.text = "Shield blocked $blocked ads/redirects this session"
        tvStudioStartupValue.text = prefs.startupUrl.ifBlank { "Not set (tap to enter URL)" }
        tvStudioAutoLaunchVal.text = if (prefs.autoOpenStartup) "ON" else "OFF"
        tvStudioAutoCatVal.text = if (prefs.autoSelectCategory) "ON" else "OFF"
        tvStudioCatKeywordVal.text = prefs.categoryKeyword.ifBlank { "(none)" }
        tvStudioStrictVal.text = if (prefs.strictRedirectShield) "ON" else "OFF"
        tvStudioAdShieldVal.text = if (prefs.adNetworkShield) "ON" else "OFF"
        tvStudioCosmeticVal.text = if (prefs.cosmeticCleaner) "ON" else "OFF"
        tvStudioAutoFsVal.text = if (prefs.autoFullscreenVideo) "ON" else "OFF"
        tvStudioCursorModeVal.text = if (prefs.cursorMode) "Air Cursor" else "D-Pad Focus"
        tvStudioCursorSpeedVal.text = SPEED_LABELS[prefs.cursorSpeed]
        tvStudioUaVal.text = UA_LABELS[prefs.userAgentMode]
        tvStudioZoomVal.text = "${prefs.zoomPercent}%"
        tvStudioDimmerVal.text = DIM_LABELS[prefs.dimLevel]
        tvStudioLiteVal.text = if (prefs.liteMediaMode) "ON" else "OFF"
    }

    private fun applyUserAgentForUrl(url: String) {
        val isYouTubeTv = url.contains("youtube.com/tv", ignoreCase = true)
        val targetUa = when (prefs.userAgentMode) {
            AppPrefs.UA_MODE_SMART_TV -> UA_SMART_TV
            AppPrefs.UA_MODE_ANDROID_TV -> UA_ANDROID_TV
            AppPrefs.UA_MODE_MOBILE -> UA_MOBILE
            else -> if (isYouTubeTv) UA_SMART_TV else UA_DESKTOP
        }
        if (webView.settings.userAgentString != targetUa) {
            webView.settings.userAgentString = targetUa
        }
    }

    private fun applyVisualPreferences() {
        applyUserAgentForUrl(currentLoadedUrl)
        webView.settings.textZoom = prefs.zoomPercent

        val dimAlpha = DIM_ALPHAS[prefs.dimLevel]
        dimOverlay.setBackgroundColor(Color.argb(dimAlpha, 0, 0, 0))

        val showCursor = prefs.cursorMode &&
            homeHubOverlay.visibility != View.VISIBLE &&
            webErrorOverlay.visibility != View.VISIBLE &&
            customVideoView == null
        airCursor.visibility = if (showCursor) View.VISIBLE else View.GONE
        btnHudCursor.text = if (prefs.cursorMode) "Cursor: ON" else "D-Pad"

        // Keep WebView focusable in touch mode so HTML <input> boxes receive focus when tapped
        webView.isFocusable = true
        webView.isFocusableInTouchMode = true

        val cursorText = if (prefs.cursorMode) "Cursor: ON" else "D-Pad Mode"
        tvHubActiveProfile.text = "$cursorText • ${UA_LABELS[prefs.userAgentMode]} • ${prefs.zoomPercent}%"
    }

    private fun incrementShieldCount() {
        val count = blockedCounter.incrementAndGet()
        tvShieldBadge.text = "Shield: $count"
        if (studioDrawerBackdrop.visibility == View.VISIBLE) {
            tvStudioShieldStats.text = "Shield blocked $count ads/redirects this session"
        }
    }

    private fun showSubtleToast(message: String) {
        mainHandler.removeCallbacks(hideToastRunnable)
        tvSubtleToast.text = message
        tvSubtleToast.visibility = View.VISIBLE
        mainHandler.postDelayed(hideToastRunnable, 2800)
    }

    private fun exitCustomVideoFullscreen() {
        if (customVideoView == null) return
        fullscreenVideoContainer.removeAllViews()
        fullscreenVideoContainer.visibility = View.GONE
        customVideoView = null
        try {
            customVideoCallback?.onCustomViewHidden()
        } catch (_: Exception) {
        }
        customVideoCallback = null
        applyVisualPreferences()
        applyImmersiveMode()
    }

    private fun updateCursorPosition() {
        airCursor.x = cursorX
        airCursor.y = cursorY
    }

    private fun scrollPageBy(dy: Int, notifyTopIfUnscrolled: Boolean = false) {
        webView.scrollBy(0, dy)
        val cx = cursorX + airCursor.width / 2f
        val cy = cursorY + airCursor.height / 2f
        val jsScroll = """
            (function(){
              try{
                var moved = false;
                var prevWinY = window.scrollY || window.pageYOffset || 0;
                window.scrollBy(0, $dy);
                if ((window.scrollY || window.pageYOffset || 0) !== prevWinY) moved = true;
                var dpr = window.devicePixelRatio || 1;
                var px = Math.min(Math.max(0, $cx / dpr), Math.max(0, (window.innerWidth || 1280) - 1));
                var py = Math.min(Math.max(0, $cy / dpr), Math.max(0, (window.innerHeight || 720) - 1));
                var el = document.elementFromPoint(px, py);
                while (el && el !== document.body && el !== document.documentElement) {
                  var st = window.getComputedStyle(el);
                  if ((st.overflowY === 'auto' || st.overflowY === 'scroll') && el.scrollHeight > el.clientHeight) {
                    var prevTop = el.scrollTop;
                    el.scrollTop += $dy;
                    if (el.scrollTop !== prevTop) moved = true;
                    break;
                  }
                  el = el.parentElement;
                }
                if ($notifyTopIfUnscrolled && !moved && $dy < 0) {
                  if (window.AuraBridge) window.AuraBridge.onTopEdgeReached();
                }
              }catch(e){}
            })();
        """.trimIndent()
        webView.evaluateJavascript(jsScroll, null)
    }

    private fun simulateTapAtCursor() {
        awaitingInitialLand = false
        mainHandler.removeCallbacks(settleInitialLandRunnable)
        val clickX = cursorX + airCursor.width / 2f
        val clickY = cursorY + airCursor.height / 2f
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, clickX, clickY, 0)
        webView.dispatchTouchEvent(down)
        down.recycle()

        mainHandler.postDelayed({
            val upTime = SystemClock.uptimeMillis()
            val up = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, clickX, clickY, 0)
            webView.dispatchTouchEvent(up)
            up.recycle()
        }, 45L)

        airCursor.animate().scaleX(0.75f).scaleY(0.75f).setDuration(70).withEndAction {
            airCursor.animate().scaleX(1f).scaleY(1f).setDuration(90).start()
        }.start()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val action = event.action

        // Long-press BACK opens HUD or Studio (reliable on 5-button TV remotes without MENU)
        if (code == KeyEvent.KEYCODE_BACK) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (event.repeatCount == 0) backLongPressHandled = false
                if (event.repeatCount == 5) {
                    backLongPressHandled = true
                    when {
                        studioDrawerBackdrop.visibility == View.VISIBLE -> closeStudioDrawer()
                        homeHubOverlay.visibility == View.VISIBLE -> openStudioDrawer()
                        else -> showFloatingHud(autoHide = false)
                    }
                    return true
                }
            } else if (action == KeyEvent.ACTION_UP && backLongPressHandled) {
                backLongPressHandled = false
                return true
            }
        }

        // Global Menu / Info shortcut to toggle HUD or Customize Studio
        if (action == KeyEvent.ACTION_DOWN &&
            (code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_INFO || code == KeyEvent.KEYCODE_BOOKMARK)
        ) {
            when {
                studioDrawerBackdrop.visibility == View.VISIBLE -> closeStudioDrawer()
                homeHubOverlay.visibility == View.VISIBLE -> openStudioDrawer()
                floatingTopBar.visibility == View.VISIBLE -> hideFloatingHud()
                else -> showFloatingHud(autoHide = false)
            }
            return true
        }

        // Fast channel/page scroll keys even while watching
        if (action == KeyEvent.ACTION_DOWN &&
            homeHubOverlay.visibility != View.VISIBLE &&
            studioDrawerBackdrop.visibility != View.VISIBLE &&
            webErrorOverlay.visibility != View.VISIBLE
        ) {
            if (code == KeyEvent.KEYCODE_CHANNEL_UP || code == KeyEvent.KEYCODE_PAGE_UP) {
                scrollPageBy(-320)
                return true
            }
            if (code == KeyEvent.KEYCODE_CHANNEL_DOWN || code == KeyEvent.KEYCODE_PAGE_DOWN) {
                scrollPageBy(320)
                return true
            }
        }

        // Handle Air Cursor movement when watching webpage
        val inWebMode = homeHubOverlay.visibility != View.VISIBLE &&
            studioDrawerBackdrop.visibility != View.VISIBLE &&
            floatingTopBar.visibility != View.VISIBLE &&
            webErrorOverlay.visibility != View.VISIBLE &&
            customVideoView == null &&
            prefs.cursorMode

        if (inWebMode && action == KeyEvent.ACTION_DOWN) {
            val base = SPEED_STEPS[prefs.cursorSpeed]
            val accel = (1f + (event.repeatCount.coerceAtMost(8) * 0.16f))
            val step = base * accel
            val maxX = (webContainer.width - airCursor.width - 8).toFloat().coerceAtLeast(8f)
            val maxY = (webContainer.height - airCursor.height - 8).toFloat().coerceAtLeast(8f)

            when (code) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (cursorY <= 14f) {
                        if (webView.scrollY > 0) {
                            scrollPageBy(-120, notifyTopIfUnscrolled = false)
                        } else {
                            scrollPageBy(-120, notifyTopIfUnscrolled = event.repeatCount == 0)
                        }
                    } else {
                        cursorY = (cursorY - step).coerceAtLeast(8f)
                        updateCursorPosition()
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (cursorY >= maxY - 14f) {
                        scrollPageBy(120)
                    } else {
                        cursorY = (cursorY + step).coerceAtMost(maxY)
                        updateCursorPosition()
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    cursorX = (cursorX - step).coerceAtLeast(8f)
                    updateCursorPosition()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    cursorX = (cursorX + step).coerceAtMost(maxX)
                    updateCursorPosition()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    simulateTapAtCursor()
                    return true
                }
            }
        }

        return super.dispatchKeyEvent(event)
    }

    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            studioDrawerBackdrop.visibility == View.VISIBLE -> closeStudioDrawer()
            customVideoView != null -> exitCustomVideoFullscreen()
            webErrorOverlay.visibility == View.VISIBLE -> showHomeHub()
            floatingTopBar.visibility == View.VISIBLE -> hideFloatingHud()
            homeHubOverlay.visibility != View.VISIBLE -> {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastBackPressMs < 1800) {
                        showHomeHub()
                    } else {
                        lastBackPressMs = now
                        showFloatingHud(autoHide = true)
                        showSubtleToast("Press BACK again for Home Hub")
                    }
                }
            }
            else -> {
                val now = SystemClock.uptimeMillis()
                if (now - lastBackPressMs < 1800) {
                    super.onBackPressed()
                } else {
                    lastBackPressMs = now
                    showSubtleToast("Press BACK again to exit AuraWebTV")
                }
            }
        }
    }

    // --- Dialog Helpers ---

    private fun showUrlEditorDialog(existing: BookmarkItem?, forceStartup: Boolean = false) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_url_editor, null)
        val etTitle = view.findViewById<EditText>(R.id.etBookmarkTitle)
        val etUrl = view.findViewById<EditText>(R.id.etBookmarkUrl)
        val etCat = view.findViewById<EditText>(R.id.etBookmarkCategory)
        val cbStartup = view.findViewById<CheckBox>(R.id.cbSetStartup)

        if (existing != null) {
            etTitle.setText(existing.title)
            etUrl.setText(existing.url)
            etCat.setText(existing.autoCategory.ifBlank { prefs.categoryKeyword })
            cbStartup.isChecked = forceStartup || prefs.startupUrl.equals(existing.url, ignoreCase = true)
        } else {
            etCat.setText(prefs.categoryKeyword)
            cbStartup.isChecked = forceStartup || prefs.startupUrl.isBlank()
        }

        AlertDialog.Builder(this, R.style.AuraDialogTheme)
            .setTitle(if (existing == null) "Open / Save Web URL" else "Edit Web App")
            .setView(view)
            .setPositiveButton("Open Now") { _, _ ->
                val rawUrl = etUrl.text.toString().trim()
                if (rawUrl.isBlank()) return@setPositiveButton
                val normalized = prefs.normalizeUrl(rawUrl)
                val cat = etCat.text.toString().trim()
                if (cat.isNotBlank()) prefs.categoryKeyword = cat
                if (cbStartup.isChecked) {
                    prefs.startupUrl = normalized
                    prefs.autoOpenStartup = true
                }
                prefs.addOrUpdateBookmark(etTitle.text.toString(), normalized, cat)
                refreshHomeHub()
                activeCategoryOverride = cat.takeIf { it.isNotBlank() }
                loadWebUrl(normalized)
            }
            .setNeutralButton("Save Only") { _, _ ->
                val rawUrl = etUrl.text.toString().trim()
                if (rawUrl.isBlank()) return@setNeutralButton
                val normalized = prefs.normalizeUrl(rawUrl)
                val cat = etCat.text.toString().trim()
                if (cat.isNotBlank()) prefs.categoryKeyword = cat
                if (cbStartup.isChecked) {
                    prefs.startupUrl = normalized
                }
                prefs.addOrUpdateBookmark(etTitle.text.toString(), normalized, cat)
                refreshHomeHub()
                refreshStudioRows()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showBookmarkActionsDialog(item: BookmarkItem) {
        val actions = arrayOf(
            "Open Now",
            "Set as Auto-Launch Startup URL",
            "Edit Bookmark & Category",
            "Delete Bookmark"
        )
        AlertDialog.Builder(this, R.style.AuraDialogTheme)
            .setTitle(item.title)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> {
                        activeCategoryOverride = item.autoCategory.takeIf { it.isNotBlank() }
                        loadWebUrl(item.url)
                    }
                    1 -> {
                        prefs.startupUrl = item.url
                        prefs.autoOpenStartup = true
                        if (item.autoCategory.isNotBlank()) {
                            prefs.categoryKeyword = item.autoCategory
                        }
                        refreshHomeHub()
                        showSubtleToast("Startup set to ${item.title}")
                    }
                    2 -> showUrlEditorDialog(item)
                    3 -> {
                        prefs.removeBookmark(item.id)
                        if (prefs.startupUrl.equals(item.url, ignoreCase = true)) {
                            prefs.startupUrl = ""
                        }
                        refreshHomeHub()
                    }
                }
            }
            .show()
    }

    private fun showSingleInputDialog(
        title: String,
        hint: String,
        initialValue: String,
        onSave: (String) -> Unit
    ) {
        val edit = EditText(this).apply {
            setText(initialValue)
            this.hint = hint
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            setBackgroundResource(R.drawable.bg_studio_row)
            setSingleLine(true)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            setPadding(36, 28, 36, 28)
        }
        val dlg = AlertDialog.Builder(this, R.style.AuraDialogTheme)
            .setTitle(title)
            .setView(edit)
            .setPositiveButton("Save") { _, _ ->
                onSave(edit.text.toString().trim())
            }
            .setNegativeButton("Cancel", null)
            .create()
        edit.setOnEditorActionListener { _, actionId, event ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) {
                onSave(edit.text.toString().trim())
                dlg.dismiss()
                true
            } else {
                false
            }
        }
        dlg.show()
    }

    private fun attachFocusScale(view: View, scale: Float) {
        view.setOnFocusChangeListener { v, hasFocus ->
            val target = if (hasFocus) scale else 1.0f
            v.animate()
                .scaleX(target)
                .scaleY(target)
                .setDuration(130)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    // --- PhoneSyncServer.Listener ---

    override fun onOpenUrlFromPhone(
        url: String,
        setAsStartup: Boolean,
        saveBookmark: Boolean,
        category: String
    ) {
        val normalized = prefs.normalizeUrl(url)
        if (normalized.isBlank()) return
        if (category.isNotBlank()) {
            prefs.categoryKeyword = category
            prefs.autoSelectCategory = true
        }
        if (setAsStartup) {
            prefs.startupUrl = normalized
            prefs.autoOpenStartup = true
        }
        if (saveBookmark) {
            prefs.addOrUpdateBookmark("", normalized, category)
        }
        refreshHomeHub()
        activeCategoryOverride = category.takeIf { it.isNotBlank() }
        loadWebUrl(normalized)
        showSubtleToast("Opened from phone!")
    }

    override fun onRemoteKeyFromPhone(action: String) {
        when (action) {
            "home" -> showHomeHub()
            "menu" -> {
                if (studioDrawerBackdrop.visibility == View.VISIBLE) closeStudioDrawer()
                else if (homeHubOverlay.visibility == View.VISIBLE) openStudioDrawer()
                else if (floatingTopBar.visibility == View.VISIBLE) hideFloatingHud()
                else showFloatingHud(autoHide = false)
            }
            "cursor" -> {
                prefs.cursorMode = !prefs.cursorMode
                applyVisualPreferences()
            }
            "up" -> dispatchSyntheticKey(KeyEvent.KEYCODE_DPAD_UP)
            "down" -> dispatchSyntheticKey(KeyEvent.KEYCODE_DPAD_DOWN)
            "left" -> dispatchSyntheticKey(KeyEvent.KEYCODE_DPAD_LEFT)
            "right" -> dispatchSyntheticKey(KeyEvent.KEYCODE_DPAD_RIGHT)
            "ok" -> dispatchSyntheticKey(KeyEvent.KEYCODE_DPAD_CENTER)
            "back" -> {
                @Suppress("DEPRECATION")
                onBackPressed()
            }
        }
    }

    private fun dispatchSyntheticKey(keyCode: Int) {
        val down = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
        val up = KeyEvent(KeyEvent.ACTION_UP, keyCode)
        dispatchKeyEvent(down)
        dispatchKeyEvent(up)
    }
}
