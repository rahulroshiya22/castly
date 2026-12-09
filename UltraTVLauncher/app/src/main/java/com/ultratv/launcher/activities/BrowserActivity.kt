package com.ultratv.launcher.activities

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.StrictMode
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.ultratv.launcher.R
import com.ultratv.launcher.utils.ApkInstallHelper
import com.ultratv.launcher.utils.SystemUtils
import com.ultratv.launcher.utils.TvInputHelper
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class BrowserActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_URL = "url"
        private const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 9; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/83.0.4103.106 Safari/537.36"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/96.0.4664.110 Safari/537.36"
        private val AD_HOSTS = setOf(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "adservice.google.com", "pagead2.googlesyndication.com", "adnxs.com",
            "taboola.com", "outbrain.com", "criteo.com", "ads.yahoo.com", "pubmatic.com"
        )
    }

    private lateinit var etUrl: EditText
    private lateinit var btnGo: Button
    private lateinit var btnDesktopMode: Button
    private lateinit var btnCursorMode: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var btnBookmarkGoogle: Button
    private lateinit var btnBookmarkYouTube: Button
    private lateinit var btnBookmarkSettings: Button
    private lateinit var tvBrowserTitle: TextView
    private lateinit var webContainer: FrameLayout
    private lateinit var webView: WebView
    private lateinit var virtualCursor: View

    private var desktopMode = false
    private var cursorMode = true
    private var cursorX = 400f
    private var cursorY = 240f
    private val cursorStep = 28f
    private val executor = Executors.newSingleThreadExecutor()

    private val remoteUrlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val url = intent?.getStringExtra(EXTRA_URL) ?: return
            loadUrl(url)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_browser)
        title = "TV Launcher — Browser"

        etUrl = findViewById(R.id.etUrl)
        btnGo = findViewById(R.id.btnGo)
        btnDesktopMode = findViewById(R.id.btnDesktopMode)
        btnCursorMode = findViewById(R.id.btnCursorMode)
        progressBar = findViewById(R.id.progressBar)
        btnBookmarkGoogle = findViewById(R.id.btnBookmarkGoogle)
        btnBookmarkYouTube = findViewById(R.id.btnBookmarkYouTube)
        btnBookmarkSettings = findViewById(R.id.btnBookmarkSettings)
        tvBrowserTitle = findViewById(R.id.tvBrowserTitle)
        webContainer = findViewById(R.id.webContainer)
        webView = findViewById(R.id.webView)
        virtualCursor = findViewById(R.id.virtualCursor)

        setupWebView()
        setupControls()
        setupVirtualCursor()

        registerReceiver(remoteUrlReceiver, IntentFilter("com.ultratv.launcher.OPEN_URL"))

        val initialUrl = intent?.getStringExtra(EXTRA_URL) ?: "https://www.google.com"
        loadUrl(initialUrl)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        val newUrl = intent?.getStringExtra(EXTRA_URL)
        if (!newUrl.isNullOrBlank()) {
            loadUrl(newUrl)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(remoteUrlReceiver)
        } catch (_: Exception) {
        }
        webView.destroy()
        executor.shutdownNow()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.mediaPlaybackRequiresUserGesture = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        settings.userAgentString = MOBILE_UA

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val host = request?.url?.host?.lowercase() ?: return null
                if (AD_HOSTS.any { host == it || host.endsWith(".$it") }) {
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return null
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                return handleCustomUrl(url)
            }

            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                return if (url != null) handleCustomUrl(url) else false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url != null) etUrl.setText(url)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress in 1..99) {
                    progressBar.visibility = View.VISIBLE
                    progressBar.progress = newProgress
                } else {
                    progressBar.visibility = View.GONE
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                    tvBrowserTitle.text = "TV Launcher • $title"
                }
            }
        }

        webView.setDownloadListener(DownloadListener { url, _, contentDisposition, mimeType, _ ->
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
            if (fileName.endsWith(".apk", ignoreCase = true) ||
                mimeType.equals("application/vnd.android.package-archive", ignoreCase = true)
            ) {
                promptAndDownloadApk(url, fileName)
            } else {
                downloadFileToFolder(url, fileName, isApk = false)
            }
        })
    }

    private fun setupControls() {
        btnGo.setOnClickListener {
            loadUrl(etUrl.text.toString().trim())
        }

        etUrl.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_GO ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) {
                loadUrl(etUrl.text.toString().trim())
                true
            } else {
                false
            }
        }

        btnDesktopMode.setOnClickListener {
            desktopMode = !desktopMode
            webView.settings.userAgentString = if (desktopMode) DESKTOP_UA else MOBILE_UA
            btnDesktopMode.setTextColor(if (desktopMode) Color.parseColor("#00d2ff") else Color.parseColor("#80FFFFFF"))
            webView.reload()
            Toast.makeText(
                this,
                if (desktopMode) "Desktop mode ON" else "Desktop mode OFF",
                Toast.LENGTH_SHORT
            ).show()
        }

        btnCursorMode.setOnClickListener {
            cursorMode = !cursorMode
            virtualCursor.visibility = if (cursorMode) View.VISIBLE else View.GONE
            btnCursorMode.text = if (cursorMode) "Cursor: ON" else "Cursor: OFF"
            btnCursorMode.setTextColor(
                if (cursorMode) Color.parseColor("#00d2ff") else Color.parseColor("#80FFFFFF")
            )
            webView.isFocusable = !cursorMode
        }

        btnBookmarkGoogle.setOnClickListener { loadUrl("https://www.google.com") }
        btnBookmarkYouTube.setOnClickListener { loadUrl("https://www.youtube.com") }
        btnBookmarkSettings.setOnClickListener { loadUrl("ultra://settings") }
    }

    private fun setupVirtualCursor() {
        webContainer.post {
            cursorX = (webContainer.width / 2f).coerceAtLeast(100f)
            cursorY = (webContainer.height / 2f).coerceAtLeast(100f)
            updateCursorPosition()
        }

        webContainer.setOnKeyListener { _, keyCode, event ->
            if (!cursorMode || event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (cursorY <= 24f) {
                        webView.scrollBy(0, -80)
                    } else {
                        cursorY = (cursorY - cursorStep).coerceAtLeast(8f)
                        updateCursorPosition()
                    }
                    true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    val maxY = (webContainer.height - virtualCursor.height - 8).toFloat().coerceAtLeast(8f)
                    if (cursorY >= maxY - 12f) {
                        webView.scrollBy(0, 80)
                    } else {
                        cursorY = (cursorY + cursorStep).coerceAtMost(maxY)
                        updateCursorPosition()
                    }
                    true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    cursorX = (cursorX - cursorStep).coerceAtLeast(8f)
                    updateCursorPosition()
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val maxX = (webContainer.width - virtualCursor.width - 8).toFloat().coerceAtLeast(8f)
                    cursorX = (cursorX + cursorStep).coerceAtMost(maxX)
                    updateCursorPosition()
                    true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    simulateClickAtCursor()
                    true
                }
                else -> false
            }
        }
    }

    private fun updateCursorPosition() {
        virtualCursor.x = cursorX
        virtualCursor.y = cursorY
    }

    private fun simulateClickAtCursor() {
        val clickX = cursorX + virtualCursor.width / 2f
        val clickY = cursorY + virtualCursor.height / 2f
        val downTime = SystemClock.uptimeMillis()
        val downEvent = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, clickX, clickY, 0)
        val upEvent = MotionEvent.obtain(downTime, downTime + 40, MotionEvent.ACTION_UP, clickX, clickY, 0)
        webView.dispatchTouchEvent(downEvent)
        webView.dispatchTouchEvent(upEvent)
        downEvent.recycle()
        upEvent.recycle()
    }

    private fun handleCustomUrl(rawUrl: String): Boolean {
        val lower = rawUrl.trim().lowercase()
        return when {
            lower == "ultra://settings" -> {
                startActivity(Intent(this, SettingsExplorerActivity::class.java))
                true
            }
            lower == "ultra://androidsettings" -> {
                SystemUtils.openHiddenSetting(this, android.provider.Settings.ACTION_SETTINGS)
                true
            }
            lower == "ultra://dev" -> {
                SystemUtils.openHiddenSetting(this, android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                true
            }
            lower == "ultra://wifi" -> {
                SystemUtils.openHiddenSetting(this, android.provider.Settings.ACTION_WIFI_SETTINGS)
                true
            }
            lower == "ultra://tvsettings" -> {
                TvInputHelper.openNativeTvSettings(this)
                true
            }
            lower == "ultra://apps" -> {
                startActivity(Intent(this, AppDrawerActivity::class.java))
                true
            }
            lower == "ultra://files" -> {
                startActivity(Intent(this, FileManagerActivity::class.java))
                true
            }
            lower == "ultra://mirror" -> {
                startActivity(Intent(this, MirrorActivity::class.java))
                true
            }
            lower == "ultra://miracast" -> {
                SystemUtils.launchActivity(this, "com.hisilicon.miracast", "com.hisilicon.miracast.activity.WelcomeActivity")
                true
            }
            lower == "ultra://info" -> {
                startActivity(Intent(this, SystemInfoActivity::class.java))
                true
            }
            lower == "ultra://av" || lower == "ultra://hdmi1" || lower == "ultra://hdmi2" || lower == "ultra://hdmi3" -> {
                val src = lower.removePrefix("ultra://")
                TvInputHelper.switchInput(this, src)
                true
            }
            lower == "ultra://clean" -> {
                val (beforeUsed, _) = SystemUtils.getMemoryInfo(this)
                val killed = SystemUtils.killBackgroundProcesses(this)
                val (afterUsed, _) = SystemUtils.getMemoryInfo(this)
                val freed = (beforeUsed - afterUsed).coerceAtLeast(0L)
                Toast.makeText(
                    this,
                    "TV Launcher RAM Cleaner: killed $killed processes, freed $freed MB",
                    Toast.LENGTH_LONG
                ).show()
                true
            }
            else -> false
        }
    }

    fun loadUrl(input: String) {
        if (input.isEmpty()) return
        if (handleCustomUrl(input)) return

        val resolved = when {
            input.startsWith("http://", ignoreCase = true) ||
                input.startsWith("https://", ignoreCase = true) -> input
            input.contains(".") && !input.contains(" ") -> "https://$input"
            else -> "https://www.google.com/search?q=${Uri.encode(input)}"
        }
        etUrl.setText(resolved)
        webView.loadUrl(resolved)
    }

    private fun promptAndDownloadApk(url: String, fileName: String) {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Download APK")
            .setMessage("Download and install $fileName?")
            .setPositiveButton("Download & Install") { _, _ ->
                downloadFileToFolder(url, fileName, isApk = true)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun downloadFileToFolder(urlStr: String, fileName: String, isApk: Boolean) {
        Toast.makeText(this, "Downloading $fileName...", Toast.LENGTH_SHORT).show()
        executor.execute {
            try {
                val dir = getTransferFolder()
                val outFile = File(dir, fileName)
                val conn = URL(urlStr).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                conn.instanceFollowRedirects = true
                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                    }
                }
                runOnUiThread {
                    if (isApk) {
                        promptInstallApk(outFile)
                    } else {
                        Toast.makeText(this, "Saved to ${outFile.absolutePath}", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Download failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun promptInstallApk(apkFile: File) {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Install APK")
            .setMessage("Install ${apkFile.name}?")
            .setPositiveButton("Install") { _, _ ->
                ApkInstallHelper.installApk(this, apkFile)
            }
            .setNegativeButton("Later", null)
            .show()
    }

    private fun getTransferFolder(): File {
        val preferred = File("/sdcard/TVLauncher")
        if ((preferred.exists() || preferred.mkdirs()) && preferred.canWrite()) return preferred
        val fallback = File(Environment.getExternalStorageDirectory(), "TVLauncher")
        if (!fallback.exists()) fallback.mkdirs()
        return fallback
    }

    override fun onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }
}
