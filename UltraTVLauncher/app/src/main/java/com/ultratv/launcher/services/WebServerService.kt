package com.ultratv.launcher.services

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import android.util.Base64
import android.util.Log
import androidx.core.app.NotificationCompat
import com.ultratv.launcher.R
import com.ultratv.launcher.activities.MainActivity
import com.ultratv.launcher.utils.Constants
import com.ultratv.launcher.utils.SystemUtils
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream

class WebServerService : Service() {

    companion object {
        private const val TAG = "WebServerService"
        private const val CHANNEL_ID = "tv_launcher_web"
        private const val NOTIFICATION_ID = 1001
    }

    private var httpServer: CompanionHttpServer? = null
    private var discoveryHelper: DiscoveryHelper? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        startHttpServer()
        startDiscovery()
        registerNetworkWatcher()
        ensureWebSocketServiceRunning()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ip = SystemUtils.getDeviceIpAddress(this)
        val openIntent = Intent(this, MainActivity::class.java)
        val pFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val pending = PendingIntent.getActivity(this, 0, openIntent, pFlags)

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mirror)
            .setContentTitle("TV Launcher Remote Active")
            .setContentText("Phone remote: http://$ip:${Constants.WEB_SERVER_PORT}")
            .setContentIntent(pending)
            .setOngoing(true)
            .build()
        startForeground(NOTIFICATION_ID, notification)

        if (httpServer == null || httpServer?.isAlive != true) {
            startHttpServer()
        }
        ensureWebSocketServiceRunning()
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterNetworkWatcher()
        try {
            discoveryHelper?.stop()
        } catch (_: Exception) {
        }
        discoveryHelper = null
        try {
            httpServer?.stop()
        } catch (_: Exception) {
        }
        httpServer = null
    }

    private fun startDiscovery() {
        try {
            discoveryHelper = DiscoveryHelper(this).also { it.start() }
        } catch (e: Exception) {
            Log.w(TAG, "DiscoveryHelper failed: ${e.message}")
        }
    }

    private fun registerNetworkWatcher() {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    discoveryHelper?.refreshNetwork()
                    updateNotificationIp()
                }
                override fun onLinkPropertiesChanged(network: Network, lp: android.net.LinkProperties) {
                    discoveryHelper?.refreshNetwork()
                    updateNotificationIp()
                }
            }
            networkCallback = cb
            cm.registerNetworkCallback(NetworkRequest.Builder().build(), cb)
        } catch (_: Exception) {
        }
    }

    private fun unregisterNetworkWatcher() {
        try {
            val cb = networkCallback ?: return
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.unregisterNetworkCallback(cb)
        } catch (_: Exception) {
        }
        networkCallback = null
    }

    private fun updateNotificationIp() {
        try {
            val ip = SystemUtils.getDeviceIpAddress(this)
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val openIntent = Intent(this, MainActivity::class.java)
            val pFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            val pending = PendingIntent.getActivity(this, 0, openIntent, pFlags)
            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_mirror)
                .setContentTitle("TV Launcher Remote Active")
                .setContentText("Phone remote: http://$ip:${Constants.WEB_SERVER_PORT}")
                .setContentIntent(pending)
                .setOngoing(true)
                .build()
            nm.notify(NOTIFICATION_ID, notification)
        } catch (_: Exception) {
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startHttpServer() {
        try {
            httpServer?.stop()
            val server = CompanionHttpServer(Constants.WEB_SERVER_PORT)
            server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            httpServer = server
            Log.i(TAG, "HTTP companion server started on port ${Constants.WEB_SERVER_PORT}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start HTTP server", e)
        }
    }

    private fun ensureWebSocketServiceRunning() {
        try {
            val wsIntent = Intent(this, KeyboardBridgeService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(wsIntent)
            } else {
                startService(wsIntent)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not start KeyboardBridgeService", e)
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "TV Launcher Web Remote",
                        NotificationManager.IMPORTANCE_LOW
                    )
                )
            }
        }
    }

    private inner class CompanionHttpServer(port: Int) : NanoHTTPD(port) {

        override fun serve(session: IHTTPSession): Response {
            val uri = session.uri ?: "/"
            val method = session.method

            return when {
                method == Method.GET && uri == "/" -> {
                    newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", buildCompanionHtml())
                }
                method == Method.GET && uri == "/api/apps" -> {
                    newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", buildAppsJson())
                }
                method == Method.GET && uri == "/api/files" -> {
                    newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", buildFilesJson())
                }
                method == Method.GET && uri == "/api/info" -> {
                    newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", buildInfoJson())
                }
                method == Method.GET && uri == "/api/ping" -> {
                    newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", buildInfoJson())
                }
                method == Method.POST && uri == "/upload" -> {
                    handleFileUpload(session)
                }
                else -> {
                    newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not Found")
                }
            }
        }

        private fun handleFileUpload(session: IHTTPSession): Response {
            return try {
                val files = HashMap<String, String>()
                session.parseBody(files)

                val tempPath = files["file"] ?: files.values.firstOrNull()
                if (tempPath.isNullOrEmpty()) {
                    return jsonResponse(Response.Status.BAD_REQUEST, false, "No file uploaded")
                }

                @Suppress("DEPRECATION")
                val rawName = session.headers["x-file-name"]
                    ?: session.parameters["filename"]?.firstOrNull()
                    ?: session.parameters["file"]?.firstOrNull()
                    ?: session.parms["file"]
                    ?: "upload_${System.currentTimeMillis()}"

                val tempFile = File(tempPath)
                val saved = FileInputStream(tempFile).use { fis ->
                    FileTransferService.saveUploadedStream(
                        this@WebServerService,
                        rawName,
                        fis,
                        tempFile.length()
                    )
                }

                if (saved != null) {
                    val obj = JSONObject().apply {
                        put("ok", true)
                        put("name", saved.name)
                        put("path", saved.absolutePath)
                        put("isApk", saved.name.endsWith(".apk", ignoreCase = true))
                    }
                    newFixedLengthResponse(Response.Status.OK, "application/json", obj.toString())
                } else {
                    jsonResponse(Response.Status.INTERNAL_ERROR, false, "Failed to save file")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Upload error", e)
                jsonResponse(Response.Status.INTERNAL_ERROR, false, e.message ?: "Upload error")
            }
        }

        private fun jsonResponse(status: Response.Status, ok: Boolean, msg: String): Response {
            val obj = JSONObject().apply {
                put("ok", ok)
                put("message", msg)
            }
            return newFixedLengthResponse(status, "application/json", obj.toString())
        }
    }

    private fun buildAppsJson(): String {
        val pm = packageManager
        val arr = JSONArray()
        val packages = pm.getInstalledApplications(0)
        val launchable = mutableListOf<ApplicationInfo>()

        for (ai in packages) {
            val intent = pm.getLeanbackLaunchIntentForPackage(ai.packageName)
                ?: pm.getLaunchIntentForPackage(ai.packageName)
            if (intent != null) {
                launchable.add(ai)
            }
        }

        launchable.sortBy { pm.getApplicationLabel(it).toString().lowercase() }

        for (ai in launchable) {
            val name = try {
                pm.getApplicationLabel(ai).toString()
            } catch (_: Exception) {
                ai.packageName
            }
            val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val iconB64 = try {
                drawableToSmallBase64(pm.getApplicationIcon(ai))
            } catch (_: Exception) {
                ""
            }
            val obj = JSONObject().apply {
                put("package", ai.packageName)
                put("name", name)
                put("system", isSystem)
                put("icon", iconB64)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun drawableToSmallBase64(drawable: Drawable): String {
        val size = 48
        val bmp = if (drawable is BitmapDrawable && drawable.bitmap != null) {
            Bitmap.createScaledBitmap(drawable.bitmap, size, size, true)
        } else {
            val created = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(created)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            created
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 80, out)
        return "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun buildFilesJson(): String {
        val dir = FileTransferService.getTransferDirectory()
        val arr = JSONArray()
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
        for (f in files) {
            val obj = JSONObject().apply {
                put("name", f.name)
                put("size", f.length())
                put("modified", f.lastModified())
                put("isApk", f.name.endsWith(".apk", ignoreCase = true))
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun buildInfoJson(): String {
        val (ramUsed, ramTotal) = SystemUtils.getMemoryInfo(this)
        val (storUsed, storTotal) = SystemUtils.getStorageInfo()
        val ip = SystemUtils.getDeviceIpAddress(this)
        return JSONObject().apply {
            put("app", "TV Launcher")
            put("developer", "Rahul OP")
            put("ip", ip)
            put("ramUsedMB", ramUsed)
            put("ramTotalMB", ramTotal)
            put("storageUsedMB", storUsed)
            put("storageTotalMB", storTotal)
        }.toString()
    }

    private fun buildCompanionHtml(): String {
        val wsPort = Constants.WEBSOCKET_PORT
        return """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
<title>TV Launcher by Rahul OP</title>
<style>
  :root{--bg:#070B14;--bg2:#0F172A;--card:rgba(22,32,54,.85);--cyan:#00E5FF;--txt:#F8FAFC;--muted:#94A3B8;--green:#34D399;--red:#FB7185}
  *{box-sizing:border-box;-webkit-tap-highlight-color:transparent;user-select:none}
  body{margin:0;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;background:radial-gradient(circle at top,#142342,#070B14 65%);color:var(--txt);padding-bottom:76px;min-height:100vh}
  header{position:sticky;top:0;z-index:20;background:rgba(15,23,42,.88);backdrop-filter:blur(12px);padding:12px 16px;border-bottom:1px solid rgba(255,255,255,.08);display:flex;align-items:center;justify-content:space-between}
  .brand{font-size:15px;font-weight:800;letter-spacing:.4px;color:var(--cyan)}
  .sub{font-size:11px;color:var(--muted)}
  .status{font-size:11px;font-weight:600;padding:5px 11px;border-radius:99px;background:rgba(255,255,255,.06);border:1px solid rgba(255,255,255,.1);display:flex;align-items:center;gap:6px}
  .dot{width:8px;height:8px;border-radius:50%;background:var(--red);box-shadow:0 0 8px var(--red)}
  .dot.ok{background:var(--green);box-shadow:0 0 8px var(--green)}
  main{padding:12px;max-width:560px;margin:0 auto}
  .tab-panel{display:none}
  .tab-panel.active{display:block}
  .card{background:var(--card);border:1px solid rgba(255,255,255,.08);border-radius:20px;padding:15px;margin-bottom:12px;box-shadow:0 10px 28px rgba(0,0,0,.35)}
  .card h3{margin:0 0 11px;font-size:11px;color:var(--muted);text-transform:uppercase;letter-spacing:1.1px}
  .row{display:flex;gap:8px;align-items:center;flex-wrap:wrap}
  button{background:rgba(255,255,255,.07);color:var(--txt);border:1px solid rgba(255,255,255,.11);border-radius:14px;padding:12px 14px;font-size:13px;font-weight:600;cursor:pointer;transition:transform .08s,background .15s}
  button:active{transform:scale(.94);background:rgba(0,229,255,.18)}
  button.primary{background:linear-gradient(135deg,#00B4D8,#00E5FF);color:#06101C;border:none;font-weight:700;box-shadow:0 4px 14px rgba(0,229,255,.25)}
  button.danger{background:rgba(251,113,133,.16);border-color:rgba(251,113,133,.45);color:#FECDD3}
  .flex1{flex:1}
  .dpad-ring{width:236px;height:236px;margin:10px auto;border-radius:50%;background:radial-gradient(circle,#172542,#0E172B);border:1px solid rgba(0,229,255,.22);box-shadow:inset 0 0 24px rgba(0,0,0,.55),0 8px 24px rgba(0,0,0,.4);display:grid;grid-template-columns:repeat(3,1fr);grid-template-rows:repeat(3,1fr);padding:12px;gap:8px;align-items:center;justify-items:center}
  .dpad-btn{width:62px;height:62px;font-size:18px;border-radius:50%;display:flex;align-items:center;justify-content:center;background:rgba(255,255,255,.05);border:1px solid rgba(255,255,255,.1)}
  .dpad-ok{width:70px;height:70px;background:linear-gradient(135deg,#00B4D8,#00E5FF);color:#06101C;font-weight:800;font-size:16px;border:none;box-shadow:0 0 18px rgba(0,229,255,.45)}
  .touchpad{height:236px;background:#0B1222;border:1.5px dashed rgba(0,229,255,.35);border-radius:20px;display:flex;align-items:center;justify-content:center;color:var(--muted);font-size:13px;touch-action:none;text-align:center;padding:16px}
  .mode-switch{display:flex;background:#0B1222;border-radius:12px;padding:4px;margin-bottom:12px;border:1px solid rgba(255,255,255,.06)}
  .mode-switch button{flex:1;padding:8px;border:none;background:transparent;color:var(--muted);border-radius:9px}
  .mode-switch button.active{background:linear-gradient(135deg,#00B4D8,#00E5FF);color:#06101C;font-weight:700}
  input[type=text],input[type=url],textarea{width:100%;background:#0B1222;color:#fff;border:1px solid rgba(255,255,255,.12);border-radius:12px;padding:12px;font-size:14px;user-select:text;outline:none}
  input:focus,textarea:focus{border-color:var(--cyan)}
  .apps-grid{display:grid;grid-template-columns:repeat(3,1fr);gap:10px}
  .app-tile{background:rgba(255,255,255,.04);border:1px solid rgba(255,255,255,.08);border-radius:16px;padding:12px 6px;display:flex;flex-direction:column;align-items:center;text-align:center;gap:7px;cursor:pointer}
  .app-tile:active{transform:scale(.95);border-color:var(--cyan);background:rgba(0,229,255,.12)}
  .app-tile img{width:46px;height:46px;border-radius:12px;object-fit:contain;background:#0F172A;padding:3px}
  .app-tile span{font-size:11.5px;font-weight:600;line-height:1.2;max-height:2.4em;overflow:hidden}
  .file-item{display:flex;justify-content:space-between;align-items:center;padding:9px 0;border-bottom:1px solid rgba(255,255,255,.08);font-size:13px}
  .progress{height:8px;background:#0B1222;border-radius:99px;overflow:hidden;margin-top:8px;display:none}
  .progress>div{height:100%;width:0;background:var(--cyan);transition:width .15s}
  #shotImg{width:100%;border-radius:12px;margin-top:10px;display:none;border:1px solid rgba(0,229,255,.35)}
  nav{position:fixed;bottom:0;left:0;right:0;height:64px;background:rgba(15,23,42,.94);backdrop-filter:blur(12px);border-top:1px solid rgba(255,255,255,.08);display:flex;z-index:25}
  nav button{flex:1;border:none;background:transparent;border-radius:0;padding:6px 2px;font-size:11px;color:var(--muted);display:flex;flex-direction:column;align-items:center;justify-content:center;gap:2px}
  nav button.active{color:var(--cyan)}
  nav button span.ic{font-size:18px}
  .toast{position:fixed;top:64px;left:50%;transform:translateX(-50%);background:var(--cyan);color:#06101C;padding:8px 18px;border-radius:99px;font-size:12.5px;font-weight:700;z-index:40;display:none;box-shadow:0 4px 16px rgba(0,229,255,.35)}
</style>
</head>
<body>
<header>
  <div>
    <div class="brand">TV Launcher by Rahul OP</div>
    <div class="sub">Phone Companion Remote</div>
  </div>
  <div class="status"><span class="dot" id="wsDot"></span><span id="wsLabel">Connecting</span></div>
</header>

<div class="toast" id="toast"></div>

<main>
  <!-- REMOTE TAB -->
  <section id="tab-remote" class="tab-panel active">
    <div class="card">
      <div class="row" style="justify-content:space-between;margin-bottom:10px">
        <button class="danger" onclick="sendCmd({type:'power'})">⏻ Power</button>
        <div class="row">
          <button onclick="sendCmd({type:'volume',direction:'down'})">🔉 -</button>
          <button onclick="sendCmd({type:'volume',direction:'mute'})">🔇</button>
          <button onclick="sendCmd({type:'volume',direction:'up'})">🔊 +</button>
        </div>
      </div>

      <div class="mode-switch">
        <button id="btnModeDpad" class="active" onclick="setNavMode('dpad')">D-Pad</button>
        <button id="btnModeTouch" onclick="setNavMode('touch')">Touchpad</button>
      </div>

      <div id="dpadBox">
        <div class="dpad-ring">
          <div></div>
          <button class="dpad-btn" onclick="sendKey(19)">▲</button>
          <div></div>
          <button class="dpad-btn" onclick="sendKey(21)">◀</button>
          <button class="dpad-btn dpad-ok" onclick="sendKey(23)">OK</button>
          <button class="dpad-btn" onclick="sendKey(22)">▶</button>
          <div></div>
          <button class="dpad-btn" onclick="sendKey(20)">▼</button>
          <div></div>
        </div>
      </div>

      <div id="touchBox" style="display:none">
        <div class="touchpad" id="touchArea">
          Drag finger to navigate TV focus<br>Tap anywhere to select (OK)
        </div>
      </div>

      <div class="row" style="margin-top:12px">
        <button class="flex1" onclick="sendKey(4)">↩ Back</button>
        <button class="flex1 primary" onclick="sendKey(3)">⌂ Home</button>
        <button class="flex1" onclick="sendKey(82)">☰ Menu</button>
      </div>
    </div>

    <div class="card">
      <h3>TV Input Switcher</h3>
      <div class="row">
        <button class="flex1" onclick="sendCmd({type:'input',source:'av'})">AV</button>
        <button class="flex1" onclick="sendCmd({type:'input',source:'hdmi1'})">HDMI 1</button>
        <button class="flex1" onclick="sendCmd({type:'input',source:'hdmi2'})">HDMI 2</button>
        <button class="flex1" onclick="sendCmd({type:'input',source:'hdmi3'})">HDMI 3</button>
        <button class="flex1" onclick="sendCmd({type:'input',source:'usb'})">USB</button>
      </div>
    </div>
  </section>

  <!-- KEYBOARD TAB -->
  <section id="tab-keyboard" class="tab-panel">
    <div class="card">
      <h3>Real-Time TV Keyboard</h3>
      <input type="text" id="liveInput" placeholder="Type here — streams straight to TV..." autocomplete="off">
      <div class="row" style="margin-top:10px">
        <button class="flex1" onclick="sendCmd({type:'text',value:'\b'})">⌫ Backspace</button>
        <button class="flex1" onclick="sendKey(62)">Space</button>
        <button class="flex1 primary" onclick="sendCmd({type:'text',value:'\n'})">↵ Enter</button>
      </div>
      <div class="row" style="margin-top:8px">
        <button class="flex1" onclick="sendPhrase()">Send Full Input</button>
        <button class="flex1" id="voiceBtn" onclick="startVoice()">🎤 Voice Input</button>
      </div>
      <div id="voiceStatus" style="font-size:12px;color:var(--muted);margin-top:6px"></div>
    </div>

    <div class="card">
      <h3>Clipboard &amp; Open URL on TV</h3>
      <input type="url" id="clipInput" placeholder="Paste text or https://... URL">
      <div class="row" style="margin-top:10px">
        <button class="flex1" onclick="syncClipboard()">📋 Sync Clipboard</button>
        <button class="flex1 primary" onclick="openUrlOnTv()">🌐 Open in TV Browser</button>
      </div>
    </div>
  </section>

  <!-- APPS TAB -->
  <section id="tab-apps" class="tab-panel">
    <div class="card">
      <h3>Quick Launcher</h3>
      <div class="row">
        <button class="flex1" onclick="sendCmd({type:'launch',package:'com.ultratv.launcher'})">Home</button>
        <button class="flex1" onclick="sendCmd({type:'url',url:'ultra://apps'})">App Drawer</button>
        <button class="flex1" onclick="sendCmd({type:'url',url:'ultra://settings'})">Settings</button>
      </div>
    </div>
    <div class="card">
      <div class="row" style="justify-content:space-between;margin-bottom:10px">
        <h3 style="margin:0">Installed TV Apps</h3>
        <button style="padding:6px 10px;font-size:12px" onclick="loadApps()">↻ Refresh</button>
      </div>
      <input type="text" id="appSearch" placeholder="Filter apps..." oninput="renderApps()" style="margin-bottom:10px">
      <div class="apps-grid" id="appsGrid">Loading apps...</div>
    </div>
  </section>

  <!-- FILES TAB -->
  <section id="tab-files" class="tab-panel">
    <div class="card">
      <h3>Send File or APK to TV</h3>
      <p style="font-size:12px;color:var(--muted);margin-top:0">Saved to /sdcard/TVLauncher/. APKs auto-prompt install on TV.</p>
      <input type="file" id="filePicker" multiple style="width:100%;margin-bottom:10px;color:#fff">
      <button class="primary" style="width:100%" onclick="uploadFiles()">⬆ Upload to TV</button>
      <div class="progress" id="uploadProg"><div id="uploadBar"></div></div>
      <div id="uploadMsg" style="font-size:12px;color:var(--cyan);margin-top:6px"></div>
    </div>

    <div class="card">
      <div class="row" style="justify-content:space-between;margin-bottom:8px">
        <h3 style="margin:0">/sdcard/TVLauncher/</h3>
        <button style="padding:6px 10px;font-size:12px" onclick="loadFiles()">↻</button>
      </div>
      <div id="filesList">Loading...</div>
    </div>
  </section>

  <!-- TOOLS TAB -->
  <section id="tab-tools" class="tab-panel">
    <div class="card">
      <h3>TV System &amp; RAM Cleaner</h3>
      <div id="sysStats" style="font-size:13px;color:var(--muted);margin-bottom:10px">Loading stats...</div>
      <div class="row">
        <button class="primary flex1" onclick="sendCmd({type:'clean'})">🧹 Clean RAM</button>
        <button class="flex1" onclick="requestScreenshot()">📸 Screenshot</button>
      </div>
      <img id="shotImg" alt="TV Screenshot">
    </div>

    <div class="card">
      <h3>Hidden Settings Shortcuts</h3>
      <div class="row">
        <button class="flex1" onclick="openSetting('android.settings.WIFI_SETTINGS')">Wi-Fi</button>
        <button class="flex1" onclick="openSetting('android.settings.DISPLAY_SETTINGS')">Display</button>
        <button class="flex1" onclick="openSetting('android.settings.SOUND_SETTINGS')">Sound</button>
      </div>
      <div class="row" style="margin-top:8px">
        <button class="flex1" onclick="openSetting('android.settings.APPLICATION_SETTINGS')">Apps</button>
        <button class="flex1" onclick="openSetting('android.settings.INTERNAL_STORAGE_SETTINGS')">Storage</button>
        <button class="flex1" onclick="openSetting('android.settings.APPLICATION_DEVELOPMENT_SETTINGS')">Developer</button>
      </div>
      <div class="row" style="margin-top:8px">
        <button class="flex1" onclick="openSetting('android.settings.ACCESSIBILITY_SETTINGS')">Accessibility</button>
        <button class="flex1" onclick="openSetting('android.settings.DEVICE_INFO_SETTINGS')">About TV</button>
        <button class="flex1" onclick="openSetting('android.settings.SETTINGS')">All Settings</button>
      </div>
      <div class="row" style="margin-top:8px">
        <button class="flex1" onclick="sendCmd({type:'tv_settings'})">📺 TV Menu</button>
        <button class="flex1" onclick="sendCmd({type:'url',url:'ultra://files'})">📂 File Mgr</button>
        <button class="flex1" onclick="sendCmd({type:'start_mirror'})">🪞 Mirror Hub</button>
      </div>
    </div>

    <div class="card">
      <h3>Sleep Timer</h3>
      <div class="row">
        <button class="flex1" onclick="sendCmd({type:'sleep',minutes:15});toast('Sleep timer: 15m')">15m</button>
        <button class="flex1" onclick="sendCmd({type:'sleep',minutes:30});toast('Sleep timer: 30m')">30m</button>
        <button class="flex1" onclick="sendCmd({type:'sleep',minutes:60});toast('Sleep timer: 60m')">60m</button>
        <button class="flex1 danger" onclick="sendCmd({type:'sleep',minutes:0});toast('Sleep timer off')">Off</button>
      </div>
    </div>
  </section>
</main>

<nav>
  <button class="active" onclick="switchTab('remote',this)"><span class="ic">🎮</span>Remote</button>
  <button onclick="switchTab('keyboard',this)"><span class="ic">⌨️</span>Keyboard</button>
  <button onclick="switchTab('apps',this)"><span class="ic">📱</span>Apps</button>
  <button onclick="switchTab('files',this)"><span class="ic">📁</span>Files</button>
  <button onclick="switchTab('tools',this)"><span class="ic">🛠</span>Tools</button>
</nav>

<script>
const wsHost = location.hostname || '127.0.0.1';
const wsUrl = 'ws://' + wsHost + ':$wsPort';
let ws = null;
let allApps = [];
let prevInput = '';

function connectWs() {
  try {
    ws = new WebSocket(wsUrl);
    ws.onopen = () => {
      document.getElementById('wsDot').classList.add('ok');
      document.getElementById('wsLabel').textContent = 'Connected';
    };
    ws.onclose = () => {
      document.getElementById('wsDot').classList.remove('ok');
      document.getElementById('wsLabel').textContent = 'Reconnecting';
      setTimeout(connectWs, 2000);
    };
    ws.onerror = () => { try { ws.close(); } catch(e){} };
    ws.onmessage = (ev) => {
      try {
        const msg = JSON.parse(ev.data);
        if (msg.type === 'clean_ack') {
          toast('Cleaned ' + msg.killed + ' apps • Freed ' + msg.freedMB + ' MB');
          loadInfo();
        } else if (msg.type === 'screenshot') {
          if (msg.data) {
            const img = document.getElementById('shotImg');
            img.src = msg.data;
            img.style.display = 'block';
            toast('Screenshot captured');
          } else {
            toast('Screenshot unavailable on this screen');
          }
        } else if (msg.type === 'clipboard_ack') {
          toast('Clipboard synced to TV');
        }
      } catch(e){}
    };
  } catch(e) {
    setTimeout(connectWs, 2500);
  }
}
connectWs();
setInterval(() => { if (ws && ws.readyState === 1) sendCmd({type:'ping'}); }, 15000);

function sendCmd(obj) {
  if (ws && ws.readyState === 1) {
    ws.send(JSON.stringify(obj));
  } else {
    toast('Reconnecting to TV...');
  }
}
function sendKey(code) { sendCmd({type:'key',code}); }
function openSetting(action) { sendCmd({type:'setting',action}); toast('Opening setting on TV'); }

function toast(txt) {
  const el = document.getElementById('toast');
  el.textContent = txt;
  el.style.display = 'block';
  clearTimeout(window._t);
  window._t = setTimeout(() => el.style.display = 'none', 2500);
}

function switchTab(id, btn) {
  document.querySelectorAll('.tab-panel').forEach(p => p.classList.remove('active'));
  document.getElementById('tab-' + id).classList.add('active');
  document.querySelectorAll('nav button').forEach(b => b.classList.remove('active'));
  btn.classList.add('active');
  if (id === 'apps' && allApps.length === 0) loadApps();
  if (id === 'files') loadFiles();
  if (id === 'tools') loadInfo();
}

function setNavMode(mode) {
  document.getElementById('dpadBox').style.display = mode === 'dpad' ? 'block' : 'none';
  document.getElementById('touchBox').style.display = mode === 'touch' ? 'block' : 'none';
  document.getElementById('btnModeDpad').classList.toggle('active', mode === 'dpad');
  document.getElementById('btnModeTouch').classList.toggle('active', mode === 'touch');
}

// Touchpad handling
(function(){
  const pad = document.getElementById('touchArea');
  let lx = 0, ly = 0, moved = false;
  pad.addEventListener('touchstart', e => {
    const t = e.touches[0];
    lx = t.clientX; ly = t.clientY; moved = false;
  }, {passive:true});
  pad.addEventListener('touchmove', e => {
    const t = e.touches[0];
    const dx = t.clientX - lx;
    const dy = t.clientY - ly;
    lx = t.clientX; ly = t.clientY;
    if (Math.abs(dx) > 2 || Math.abs(dy) > 2) moved = true;
    sendCmd({type:'touchpad', dx, dy});
  }, {passive:true});
  pad.addEventListener('touchend', () => {
    if (!moved) sendCmd({type:'touchpad', tap:true});
  });
})();

// Real-time keyboard input
const liveInput = document.getElementById('liveInput');
liveInput.addEventListener('input', () => {
  const cur = liveInput.value;
  if (cur.length > prevInput.length && cur.startsWith(prevInput)) {
    const diff = cur.slice(prevInput.length);
    sendCmd({type:'text', value:diff});
  } else if (cur.length < prevInput.length && prevInput.startsWith(cur)) {
    const delCount = prevInput.length - cur.length;
    for (let i = 0; i < delCount; i++) sendCmd({type:'text', value:'\b'});
  } else if (cur.length > 0) {
    sendCmd({type:'text', value:cur});
  }
  prevInput = cur;
});
function sendPhrase() {
  if (liveInput.value) {
    sendCmd({type:'text', value:liveInput.value});
    liveInput.value = '';
    prevInput = '';
    toast('Sent text to TV');
  }
}

function startVoice() {
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  const st = document.getElementById('voiceStatus');
  if (!SR) {
    st.textContent = 'Voice recognition is not supported by this browser. Use phone keyboard mic instead.';
    return;
  }
  const rec = new SR();
  rec.lang = 'en-US';
  rec.interimResults = false;
  st.textContent = 'Listening...';
  rec.onresult = (ev) => {
    const txt = ev.results[0][0].transcript;
    st.textContent = 'Heard: "' + txt + '"';
    sendCmd({type:'text', value:txt});
  };
  rec.onerror = (ev) => { st.textContent = 'Voice error: ' + ev.error; };
  rec.start();
}

function syncClipboard() {
  const val = document.getElementById('clipInput').value.trim();
  if (!val) return toast('Enter text or URL first');
  sendCmd({type:'clipboard', text:val});
}
function openUrlOnTv() {
  const val = document.getElementById('clipInput').value.trim();
  if (!val) return toast('Enter a URL first');
  sendCmd({type:'url', url:val});
  toast('Opening URL on TV');
}

function loadApps() {
  fetch('/api/apps').then(r => r.json()).then(list => {
    allApps = list;
    renderApps();
  }).catch(() => {
    document.getElementById('appsGrid').textContent = 'Failed to load apps';
  });
}

function renderApps() {
  const q = (document.getElementById('appSearch').value || '').toLowerCase();
  const grid = document.getElementById('appsGrid');
  const filtered = allApps.filter(a => a.name.toLowerCase().includes(q) || a.package.toLowerCase().includes(q));
  grid.innerHTML = '';
  for (const app of filtered) {
    const div = document.createElement('div');
    div.className = 'app-tile';
    div.onclick = () => { sendCmd({type:'launch', package:app.package}); toast('Launching ' + app.name); };
    const img = document.createElement('img');
    img.src = app.icon || '';
    const span = document.createElement('span');
    span.textContent = app.name;
    div.appendChild(img);
    div.appendChild(span);
    grid.appendChild(div);
  }
}

function uploadFiles() {
  const picker = document.getElementById('filePicker');
  if (!picker.files || picker.files.length === 0) return toast('Select a file first');
  const prog = document.getElementById('uploadProg');
  const bar = document.getElementById('uploadBar');
  const msg = document.getElementById('uploadMsg');
  prog.style.display = 'block';
  let idx = 0;

  function next() {
    if (idx >= picker.files.length) {
      bar.style.width = '100%';
      msg.textContent = 'Upload complete!';
      picker.value = '';
      loadFiles();
      return;
    }
    const f = picker.files[idx++];
    const fd = new FormData();
    fd.append('file', f, f.name);
    const xhr = new XMLHttpRequest();
    xhr.open('POST', '/upload?filename=' + encodeURIComponent(f.name));
    xhr.setRequestHeader('X-File-Name', f.name);
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable) bar.style.width = Math.round((e.loaded / e.total) * 100) + '%';
    };
    xhr.onload = () => {
      msg.textContent = 'Sent ' + f.name;
      next();
    };
    xhr.onerror = () => {
      msg.textContent = 'Error sending ' + f.name;
    };
    xhr.send(fd);
  }
  next();
}

function loadFiles() {
  fetch('/api/files').then(r => r.json()).then(list => {
    const el = document.getElementById('filesList');
    if (!list.length) { el.innerHTML = '<span style="color:var(--muted)">No files yet</span>'; return; }
    el.innerHTML = list.map(f =>
      '<div class="file-item"><span>' + (f.isApk ? '📦 ' : '📄 ') + f.name + '</span><span style="color:var(--cyan)">' + Math.round(f.size/1024) + ' KB</span></div>'
    ).join('');
  }).catch(()=>{});
}

function loadInfo() {
  fetch('/api/info').then(r => r.json()).then(d => {
    document.getElementById('sysStats').textContent =
      'IP: ' + d.ip + ' • RAM: ' + d.ramUsedMB + '/' + d.ramTotalMB + ' MB • Storage: ' + d.storageUsedMB + '/' + d.storageTotalMB + ' MB';
  }).catch(()=>{});
}

function requestScreenshot() {
  toast('Capturing TV screen...');
  sendCmd({type:'screenshot'});
}
</script>
</body>
</html>"""
    }
}
