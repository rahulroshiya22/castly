package com.rahulop.tvremote

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.speech.RecognizerIntent
import android.view.View
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL

class PhoneMainActivity : AppCompatActivity() {

    companion object {
        private const val REQ_FILE_PICKER = 2001
        private const val REQ_MIRROR = 2002
        private const val REQ_VOICE = 2003
        private const val REQ_AUDIO_PERM = 2004
    }

    private lateinit var tvConnStatus: TextView
    private lateinit var btnMirrorPhone: Button
    private lateinit var btnVoiceCmd: Button
    private lateinit var btnScanTv: Button
    private lateinit var layoutSearching: LinearLayout
    private lateinit var progressSearch: ProgressBar
    private lateinit var tvSearchMsg: TextView
    private lateinit var btnRetryScan: Button
    private lateinit var btnManualIp: Button
    private lateinit var webRemote: WebView

    private var currentTvIp: String? = null
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private var pendingShareUris: List<Uri> = emptyList()

    private val mirrorStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateMirrorButton(intent?.getBooleanExtra("active", false) == true)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_phone_main)

        tvConnStatus = findViewById(R.id.tvConnStatus)
        btnMirrorPhone = findViewById(R.id.btnMirrorPhone)
        btnVoiceCmd = findViewById(R.id.btnVoiceCmd)
        btnScanTv = findViewById(R.id.btnScanTv)
        layoutSearching = findViewById(R.id.layoutSearching)
        progressSearch = findViewById(R.id.progressSearch)
        tvSearchMsg = findViewById(R.id.tvSearchMsg)
        btnRetryScan = findViewById(R.id.btnRetryScan)
        btnManualIp = findViewById(R.id.btnManualIp)
        webRemote = findViewById(R.id.webRemote)

        setupWebView()
        setupButtons()
        extractShareIntent(intent)
        registerReceiver(mirrorStatusReceiver, IntentFilter(ScreenMirrorService.ACTION_STATUS))
        startAutoDiscovery()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) {
            extractShareIntent(intent)
            val ip = currentTvIp
            if (ip != null && pendingShareUris.isNotEmpty()) {
                uploadSharedUris(ip, pendingShareUris)
                pendingShareUris = emptyList()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(mirrorStatusReceiver)
        } catch (_: Exception) {
        }
        webRemote.destroy()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webRemote.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
        }
        webRemote.webViewClient = object : WebViewClient() {}
        webRemote.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                fileUploadCallback?.onReceiveValue(null)
                fileUploadCallback = filePathCallback
                return try {
                    startActivityForResult(params.createIntent(), REQ_FILE_PICKER)
                    true
                } catch (_: Exception) {
                    fileUploadCallback = null
                    false
                }
            }
        }
    }

    private fun setupButtons() {
        btnScanTv.setOnClickListener { startAutoDiscovery() }
        btnRetryScan.setOnClickListener { startAutoDiscovery() }
        btnManualIp.setOnClickListener { promptManualIp() }

        btnMirrorPhone.setOnClickListener {
            if (ScreenMirrorService.isRunning) {
                startService(Intent(this, ScreenMirrorService::class.java).apply {
                    action = ScreenMirrorService.ACTION_STOP
                })
                return@setOnClickListener
            }
            if (currentTvIp == null) {
                Toast.makeText(this, "Connect to TV first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), REQ_AUDIO_PERM)
                return@setOnClickListener
            }
            launchMirrorCapture()
        }

        btnVoiceCmd.setOnClickListener {
            if (currentTvIp == null) {
                Toast.makeText(this, "Connect to TV first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            try {
                val voiceIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak text to type on TV...")
                }
                @Suppress("DEPRECATION")
                startActivityForResult(voiceIntent, REQ_VOICE)
            } catch (_: Exception) {
                Toast.makeText(this, "Voice input unavailable on phone", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun launchMirrorCapture() {
        webRemote.evaluateJavascript("sendCmd({type:'start_mirror'})", null)
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_MIRROR)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_AUDIO_PERM) {
            launchMirrorCapture()
        }
    }

    private fun startAutoDiscovery() {
        layoutSearching.visibility = View.VISIBLE
        webRemote.visibility = View.GONE
        progressSearch.visibility = View.VISIBLE
        tvConnStatus.text = "Scanning hotspot for TV..."
        tvSearchMsg.text = "Finding your TV on Wi-Fi / Hotspot...\nNo IP typing needed!"

        TvDiscovery.discoverTv(this) { ip ->
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                progressSearch.visibility = View.GONE
                if (ip != null) {
                    connectToIp(ip)
                } else {
                    tvConnStatus.text = "TV not found"
                    tvSearchMsg.text = "Could not find TV Launcher automatically.\nMake sure TV is on your hotspot, then tap Scan Again or Enter IP."
                }
            }
        }
    }

    private fun connectToIp(ip: String) {
        currentTvIp = ip
        TvDiscovery.saveLastIp(this, ip)
        tvConnStatus.text = "Connected: $ip"
        layoutSearching.visibility = View.GONE
        webRemote.visibility = View.VISIBLE
        webRemote.loadUrl("http://$ip:${TvDiscovery.HTTP_PORT}/")

        if (pendingShareUris.isNotEmpty()) {
            uploadSharedUris(ip, pendingShareUris)
            pendingShareUris = emptyList()
        }
    }

    private fun promptManualIp() {
        val input = EditText(this).apply {
            hint = "e.g. 192.168.43.100"
            setText(TvDiscovery.getLastIp(this@PhoneMainActivity) ?: "")
        }
        AlertDialog.Builder(this)
            .setTitle("Enter TV IP Address")
            .setMessage("Check the top status bar on your TV screen")
            .setView(input)
            .setPositiveButton("Connect") { _, _ ->
                val ip = input.text.toString().trim()
                if (ip.isNotEmpty()) connectToIp(ip)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun updateMirrorButton(active: Boolean) {
        btnMirrorPhone.text = if (active) "Stop Mirror" else "Mirror"
    }

    private fun extractShareIntent(intent: Intent) {
        val uris = mutableListOf<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val u = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                if (u != null) uris.add(u)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val list = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                if (list != null) uris.addAll(list)
            }
        }
        if (uris.isNotEmpty()) {
            pendingShareUris = uris
        }
    }

    private fun uploadSharedUris(ip: String, uris: List<Uri>) {
        Toast.makeText(this, "Sending ${uris.size} file(s) to TV...", Toast.LENGTH_SHORT).show()
        Thread {
            var okCount = 0
            for (uri in uris) {
                try {
                    val name = queryFileName(uri)
                    val boundary = "----TVBoundary${System.currentTimeMillis()}"
                    val url = URL("http://$ip:${TvDiscovery.HTTP_PORT}/upload?filename=${Uri.encode(name)}")
                    val conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        doOutput = true
                        setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                        setRequestProperty("X-File-Name", name)
                    }
                    DataOutputStream(conn.outputStream).use { dos ->
                        dos.writeBytes("--$boundary\r\n")
                        dos.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\n")
                        dos.writeBytes("Content-Type: application/octet-stream\r\n\r\n")
                        contentResolver.openInputStream(uri)?.use { input ->
                            input.copyTo(dos, 8192)
                        }
                        dos.writeBytes("\r\n--$boundary--\r\n")
                        dos.flush()
                    }
                    if (conn.responseCode == 200) okCount++
                    conn.disconnect()
                } catch (_: Exception) {
                }
            }
            runOnUiThread {
                Toast.makeText(this, "Sent $okCount/${uris.size} file(s) to TV!", Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun queryFileName(uri: Uri): String {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "shared_${System.currentTimeMillis()}"
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_FILE_PICKER -> {
                val results = WebChromeClient.FileChooserParams.parseResult(resultCode, data)
                fileUploadCallback?.onReceiveValue(results)
                fileUploadCallback = null
            }
            REQ_MIRROR -> {
                val ip = currentTvIp
                if (resultCode == Activity.RESULT_OK && data != null && ip != null) {
                    val svc = Intent(this, ScreenMirrorService::class.java).apply {
                        putExtra(ScreenMirrorService.EXTRA_RESULT_CODE, resultCode)
                        putExtra(ScreenMirrorService.EXTRA_DATA, data)
                        putExtra(ScreenMirrorService.EXTRA_TV_IP, ip)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        startForegroundService(svc)
                    } else {
                        startService(svc)
                    }
                    updateMirrorButton(true)
                }
            }
            REQ_VOICE -> {
                if (resultCode == Activity.RESULT_OK && data != null) {
                    val matches = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                    val spoken = matches?.firstOrNull()?.replace("'", "\\'") ?: ""
                    if (spoken.isNotEmpty()) {
                        webRemote.evaluateJavascript("sendCmd({type:'text',value:'$spoken'})", null)
                        Toast.makeText(this, "Typed on TV: $spoken", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    override fun onBackPressed() {
        if (webRemote.visibility == View.VISIBLE && webRemote.canGoBack()) {
            webRemote.goBack()
        } else {
            super.onBackPressed()
        }
    }
}
