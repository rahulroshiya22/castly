package com.ultratv.launcher.services

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.view.KeyEvent
import android.widget.EditText
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.ultratv.launcher.R
import com.ultratv.launcher.activities.BrowserActivity
import com.ultratv.launcher.activities.MirrorActivity
import com.ultratv.launcher.utils.Constants
import com.ultratv.launcher.utils.SleepTimerManager
import com.ultratv.launcher.utils.SystemUtils
import com.ultratv.launcher.utils.TvInputHelper
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoWSD
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class KeyboardBridgeService : Service() {

    companion object {
        private const val TAG = "KeyboardBridgeService"
        private const val CHANNEL_ID = "tv_launcher_ws"
        private const val NOTIFICATION_ID = 1002
        const val ACTION_WS_STATUS = "com.ultratv.launcher.WS_STATUS"
        const val ACTION_SWITCH_INPUT = "com.ultratv.launcher.SWITCH_INPUT"
        const val ACTION_OPEN_URL = "com.ultratv.launcher.OPEN_URL"

        private val activeSockets = CopyOnWriteArraySet<RemoteWebSocket>()
        @Volatile
        private var lastClientIp: String = "Phone"

        @Volatile
        private var currentActivityRef: WeakReference<Activity>? = null

        fun isClientConnected(): Boolean = activeSockets.isNotEmpty()
        fun getClientCount(): Int = activeSockets.size
        fun getLastClientIp(): String = lastClientIp
        fun getCurrentActivity(): Activity? = currentActivityRef?.get()
    }

    private var wsServer: BridgeWebSocketServer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val commandExecutor = Executors.newSingleThreadExecutor()
    private val instrumentation by lazy { Instrumentation() }

    private var touchAccumX = 0f
    private var touchAccumY = 0f
    private val touchThreshold = 30f

    private var lifecycleRegistered = false
    private val lifecycleCallbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(activity: Activity) {
            currentActivityRef = WeakReference(activity)
        }
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            currentActivityRef = WeakReference(activity)
        }
        override fun onActivityStarted(activity: Activity) {
            currentActivityRef = WeakReference(activity)
        }
        override fun onActivityStopped(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {
            if (currentActivityRef?.get() === activity) {
                currentActivityRef = null
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        if (!lifecycleRegistered) {
            application.registerActivityLifecycleCallbacks(lifecycleCallbacks)
            lifecycleRegistered = true
        }
        startWebSocketServer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_keyboard)
            .setContentTitle("TV Launcher Remote Bridge")
            .setContentText("WebSocket listening on port ${Constants.WEBSOCKET_PORT}")
            .setOngoing(true)
            .build()
        startForeground(NOTIFICATION_ID, notification)
        if (wsServer == null || wsServer?.isAlive != true) {
            startWebSocketServer()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        if (lifecycleRegistered) {
            application.unregisterActivityLifecycleCallbacks(lifecycleCallbacks)
            lifecycleRegistered = false
        }
        try {
            wsServer?.stop()
        } catch (_: Exception) {
        }
        wsServer = null
        activeSockets.clear()
        commandExecutor.shutdownNow()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startWebSocketServer() {
        try {
            wsServer?.stop()
            val server = BridgeWebSocketServer(Constants.WEBSOCKET_PORT)
            // Timeout 0 prevents NanoHTTPD's 5s socket read timeout from disconnecting idle WebSockets
            server.start(0, false)
            wsServer = server
            Log.i(TAG, "WebSocket server started on port ${Constants.WEBSOCKET_PORT}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start WebSocket server", e)
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "TV Launcher Remote Bridge",
                        NotificationManager.IMPORTANCE_LOW
                    )
                )
            }
        }
    }

    private fun broadcastWsStatus() {
        sendBroadcast(Intent(ACTION_WS_STATUS).apply {
            putExtra("connected", activeSockets.isNotEmpty())
            putExtra("clientCount", activeSockets.size)
            putExtra("clientIp", lastClientIp)
        })
    }

    private inner class BridgeWebSocketServer(port: Int) : NanoWSD(port) {
        override fun openWebSocket(handshake: IHTTPSession): WebSocket {
            val remoteIp = handshake.remoteIpAddress ?: "Phone"
            return RemoteWebSocket(handshake, remoteIp)
        }
    }

    private inner class RemoteWebSocket(
        handshake: NanoHTTPD.IHTTPSession,
        private val clientIp: String
    ) : NanoWSD.WebSocket(handshake) {

        override fun onOpen() {
            lastClientIp = clientIp
            activeSockets.add(this)
            broadcastWsStatus()
            Log.i(TAG, "Phone connected: $clientIp (total=${activeSockets.size})")
            try {
                val info = JSONObject().apply {
                    put("type", "welcome")
                    put("app", "TV Launcher")
                    put("developer", "Rahul OP")
                }
                send(info.toString())
            } catch (_: Exception) {
            }
        }

        override fun onClose(
            code: NanoWSD.WebSocketFrame.CloseCode?,
            reason: String?,
            initiatedByRemote: Boolean
        ) {
            activeSockets.remove(this)
            broadcastWsStatus()
            Log.i(TAG, "Phone disconnected: $clientIp")
        }

        override fun onMessage(message: NanoWSD.WebSocketFrame) {
            val payload = message.textPayload ?: return
            commandExecutor.execute {
                handleCommand(this, payload)
            }
        }

        override fun onPong(pong: NanoWSD.WebSocketFrame?) {}

        override fun onException(exception: IOException?) {
            activeSockets.remove(this)
            broadcastWsStatus()
        }
    }

    private fun handleCommand(socket: RemoteWebSocket, rawJson: String) {
        try {
            val json = JSONObject(rawJson)
            when (json.optString("type")) {
                "ping" -> {
                    safeSend(socket, JSONObject().put("type", "pong").toString())
                }
                "key" -> {
                    val code = json.optInt("code", -1)
                    if (code > 0) injectKeyEvent(code)
                }
                "text" -> {
                    val text = json.optString("value", "")
                    if (text.isNotEmpty()) injectText(text)
                }
                "launch" -> {
                    val pkg = json.optString("package", "")
                    if (pkg.isNotEmpty()) launchPackage(pkg)
                }
                "input" -> {
                    val source = json.optString("source", "")
                    if (source.isNotEmpty()) switchInputSource(source)
                }
                "setting" -> {
                    val action = json.optString("action", "")
                    if (action.isNotEmpty()) SystemUtils.openHiddenSetting(this, action)
                }
                "volume" -> {
                    val dir = json.optString("direction", "")
                    handleVolume(dir)
                }
                "file" -> {
                    val name = json.optString("name", "upload.bin")
                    val data = json.optString("data", "")
                    if (data.isNotEmpty()) {
                        val saved = FileTransferService.saveBase64File(this, name, data)
                        val ack = JSONObject().apply {
                            put("type", "file_ack")
                            put("ok", saved != null)
                            put("name", saved?.name ?: name)
                        }
                        safeSend(socket, ack.toString())
                    }
                }
                "clean" -> {
                    val (beforeUsed, _) = SystemUtils.getMemoryInfo(this)
                    val killed = SystemUtils.killBackgroundProcesses(this)
                    val (afterUsed, totalMB) = SystemUtils.getMemoryInfo(this)
                    val freed = (beforeUsed - afterUsed).coerceAtLeast(0L)
                    mainHandler.post {
                        Toast.makeText(
                            this,
                            "TV Launcher: Cleaned $killed apps (freed $freed MB)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    val ack = JSONObject().apply {
                        put("type", "clean_ack")
                        put("killed", killed)
                        put("freedMB", freed)
                        put("usedMB", afterUsed)
                        put("totalMB", totalMB)
                    }
                    safeSend(socket, ack.toString())
                }
                "clipboard" -> {
                    val text = json.optString("text", "")
                    setClipboardText(text)
                    safeSend(socket, JSONObject().put("type", "clipboard_ack").put("ok", true).toString())
                }
                "url" -> {
                    val url = json.optString("url", "")
                    if (url.isNotEmpty()) openUrlInBrowser(url)
                }
                "touchpad" -> {
                    val tap = json.optBoolean("tap", false)
                    if (tap) {
                        injectKeyEvent(KeyEvent.KEYCODE_DPAD_CENTER)
                    } else {
                        val dx = json.optDouble("dx", 0.0).toFloat()
                        val dy = json.optDouble("dy", 0.0).toFloat()
                        handleTouchpadMove(dx, dy)
                    }
                }
                "power" -> {
                    handlePower()
                }
                "start_mirror" -> {
                    val intent = Intent(this, MirrorActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                    startActivity(intent)
                    safeSend(socket, JSONObject().put("type", "mirror_ready").put("port", DiscoveryHelper.MIRROR_PORT).toString())
                }
                "sleep" -> {
                    val mins = json.optInt("minutes", 0)
                    mainHandler.post {
                        if (mins > 0) SleepTimerManager.startTimer(this, mins)
                        else SleepTimerManager.cancelTimer(false, this)
                    }
                    safeSend(socket, JSONObject().put("type", "sleep_ack").put("minutes", mins).toString())
                }
                "tv_settings" -> {
                    TvInputHelper.openNativeTvSettings(this)
                }
                "screenshot" -> {
                    val base64Img = captureScreenshotBase64()
                    val resp = JSONObject().apply {
                        put("type", "screenshot")
                        put("data", base64Img ?: "")
                    }
                    safeSend(socket, resp.toString())
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error handling WS command: $rawJson", e)
        }
    }

    private fun safeSend(socket: RemoteWebSocket, text: String) {
        try {
            socket.send(text)
        } catch (_: Exception) {
        }
    }

    private fun injectKeyEvent(keyCode: Int) {
        // 1. If our IME is currently active, let it dispatch key directly
        if (RemoteKeyboardService.instance?.sendRemoteKey(keyCode) == true) {
            // For navigation keys when inside another app without IME focus, also try Accessibility
            if (keyCode !in listOf(KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_SPACE)) {
                RemoteAccessibilityService.instance?.performKey(keyCode)
            }
            return
        }

        // 2. System-wide AccessibilityService (works across YouTube, Netflix, Settings, etc.)
        if (RemoteAccessibilityService.instance?.performKey(keyCode) == true) {
            return
        }

        // 3. Try dispatching directly into current Activity if it's ours
        val act = getCurrentActivity()
        if (act != null && !act.isFinishing) {
            mainHandler.post {
                val now = SystemClock.uptimeMillis()
                act.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
                act.dispatchKeyEvent(KeyEvent(now, now + 20, KeyEvent.ACTION_UP, keyCode, 0))
            }
            return
        }

        // 4. Instrumentation fallback (works for own app / granted UID)
        try {
            instrumentation.sendKeyDownUpSync(keyCode)
            return
        } catch (_: Exception) {
        }

        // 5. Fallback shell input command
        try {
            Runtime.getRuntime().exec(arrayOf("input", "keyevent", keyCode.toString()))
        } catch (_: Exception) {
        }
    }

    private fun injectText(text: String) {
        // 1. If our Phone Keyboard IME is active, commit text directly into ANY TV app!
        if (RemoteKeyboardService.instance?.commitRemoteText(text) == true) {
            return
        }

        // 2. If user is inside our own launcher Activity EditText
        val act = getCurrentActivity()
        if (act != null && !act.isFinishing) {
            val handledInEditText = BooleanArray(1)
            val latch = CountDownLatch(1)
            mainHandler.post {
                val focus = act.currentFocus
                if (focus is EditText) {
                    if (text == "\b") {
                        val start = focus.selectionStart.coerceAtLeast(0)
                        val end = focus.selectionEnd.coerceAtLeast(0)
                        if (end > start) {
                            focus.text.delete(start, end)
                        } else if (start > 0) {
                            focus.text.delete(start - 1, start)
                        }
                    } else if (text == "\n") {
                        val now = SystemClock.uptimeMillis()
                        focus.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0))
                        focus.dispatchKeyEvent(KeyEvent(now, now + 10, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0))
                    } else {
                        val start = focus.selectionStart.coerceAtLeast(0)
                        val end = focus.selectionEnd.coerceAtLeast(0)
                        focus.text.replace(minOf(start, end), maxOf(start, end), text)
                    }
                    handledInEditText[0] = true
                }
                latch.countDown()
            }
            try {
                latch.await(300, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
            }
            if (handledInEditText[0]) return
        }

        // 3. System-wide Accessibility ACTION_SET_TEXT fallback
        if (RemoteAccessibilityService.instance?.injectTextToFocusedField(text) == true) {
            return
        }

        if (text == "\b") {
            injectKeyEvent(KeyEvent.KEYCODE_DEL)
            return
        }
        if (text == "\n") {
            injectKeyEvent(KeyEvent.KEYCODE_ENTER)
            return
        }

        try {
            instrumentation.sendStringSync(text)
            return
        } catch (_: Exception) {
        }

        try {
            val escaped = text.replace(" ", "%s")
            Runtime.getRuntime().exec(arrayOf("input", "text", escaped))
        } catch (_: Exception) {
        }
    }

    private fun handleTouchpadMove(dx: Float, dy: Float) {
        touchAccumX += dx
        touchAccumY += dy
        while (touchAccumX >= touchThreshold) {
            touchAccumX -= touchThreshold
            injectKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT)
        }
        while (touchAccumX <= -touchThreshold) {
            touchAccumX += touchThreshold
            injectKeyEvent(KeyEvent.KEYCODE_DPAD_LEFT)
        }
        while (touchAccumY >= touchThreshold) {
            touchAccumY -= touchThreshold
            injectKeyEvent(KeyEvent.KEYCODE_DPAD_DOWN)
        }
        while (touchAccumY <= -touchThreshold) {
            touchAccumY += touchThreshold
            injectKeyEvent(KeyEvent.KEYCODE_DPAD_UP)
        }
    }

    private fun launchPackage(pkg: String) {
        try {
            val pm = packageManager
            val intent = pm.getLeanbackLaunchIntentForPackage(pkg)
                ?: pm.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed launching $pkg", e)
        }
    }

    private fun switchInputSource(source: String) {
        val normalized = source.uppercase()
        sendBroadcast(Intent("com.ultratv.SWITCH_INPUT").apply {
            putExtra("inputSource", normalized)
        })
        mainHandler.post {
            Toast.makeText(this, "TV Launcher: Switching input to $normalized", Toast.LENGTH_SHORT).show()
        }
        TvInputHelper.switchInput(this, normalized)
    }

    private fun handleVolume(direction: String) {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        when (direction.lowercase()) {
            "up" -> am.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_RAISE,
                AudioManager.FLAG_SHOW_UI
            )
            "down" -> am.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI
            )
            "mute" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_TOGGLE_MUTE,
                        AudioManager.FLAG_SHOW_UI
                    )
                } else {
                    @Suppress("DEPRECATION")
                    am.setStreamMute(AudioManager.STREAM_MUSIC, true)
                }
            }
        }
    }

    private fun handlePower() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isInteractive) {
            @Suppress("DEPRECATION")
            val wl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "TVLauncher:RemoteWake"
            )
            wl.acquire(3000L)
        }
        injectKeyEvent(KeyEvent.KEYCODE_POWER)
    }

    private fun setClipboardText(text: String) {
        mainHandler.post {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("TV Launcher", text))
            Toast.makeText(this, "Clipboard synced from phone", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openUrlInBrowser(url: String) {
        val intent = Intent(this, BrowserActivity::class.java).apply {
            putExtra(BrowserActivity.EXTRA_URL, url)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
        sendBroadcast(Intent(ACTION_OPEN_URL).apply {
            putExtra(BrowserActivity.EXTRA_URL, url)
        })
    }

    private fun captureScreenshotBase64(): String? {
        // 1. Try system screencap if allowed
        try {
            val proc = Runtime.getRuntime().exec(arrayOf("screencap", "-p"))
            val rawBytes = proc.inputStream.readBytes()
            if (rawBytes.size > 200) {
                val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                if (decoded != null) {
                    val scaled = Bitmap.createScaledBitmap(decoded, 640, 360, true)
                    decoded.recycle()
                    return encodeBitmapJpegDataUri(scaled)
                }
            }
        } catch (_: Exception) {
        }

        // 2. Fallback: capture current Activity window view
        val act = getCurrentActivity() ?: return null
        if (act.isFinishing) return null
        var result: String? = null
        val latch = CountDownLatch(1)
        mainHandler.post {
            try {
                val root = act.window.decorView
                if (root.width > 0 && root.height > 0) {
                    val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.RGB_565)
                    val canvas = Canvas(bmp)
                    root.draw(canvas)
                    val scaled = Bitmap.createScaledBitmap(bmp, 640, 360, true)
                    if (scaled !== bmp) bmp.recycle()
                    result = encodeBitmapJpegDataUri(scaled)
                }
            } catch (_: Exception) {
            } finally {
                latch.countDown()
            }
        }
        try {
            latch.await(1500, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
        }
        return result
    }

    private fun encodeBitmapJpegDataUri(bitmap: Bitmap): String {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
        bitmap.recycle()
        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        return "data:image/jpeg;base64,$b64"
    }
}
