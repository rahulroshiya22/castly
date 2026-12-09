package com.aura.mirror.tv

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.aura.mirror.protocol.AuraProtocol
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Phone-as-TV-Drive Explorer:
 * Browses Phone's shared videos, photos, and APKs over local HTTP (port 8925)
 * and streams or opens them on TV using zero permanent TV storage.
 */
class TvPhoneDriveActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_DRIVE_URL = "drive_base_url"
        const val EXTRA_TV_IP = "tv_ip"
    }

    private val bgExec = Executors.newSingleThreadExecutor()
    private lateinit var tvHeader: TextView
    private lateinit var listContainer: LinearLayout
    private var driveBaseUrl: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        driveBaseUrl = intent?.getStringExtra(EXTRA_DRIVE_URL)?.trimEnd('/').orEmpty()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#060506"))
            setPadding(36, 24, 36, 24)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "Phone-as-TV-Drive (Zero TV Storage)"
            setTextColor(Color.parseColor("#F8F4EE"))
            textSize = 20f
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        tvHeader = TextView(this).apply {
            text = if (driveBaseUrl.isNotBlank()) "Connected to $driveBaseUrl" else "Open Castly Phone Drive on your phone first"
            setTextColor(Color.parseColor("#E5B95C"))
            textSize = 13f
            setPadding(0, 4, 0, 0)
        }
        titleCol.addView(tvHeader)

        val btnRefresh = makeButton("Refresh", "#E5B95C") { loadDriveItems() }
        val btnClose = makeButton("Close", "#FF4D2E") { finish() }
        header.addView(titleCol)
        header.addView(btnRefresh, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)))
        header.addView(btnClose, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)).apply {
            marginStart = dp(10)
        })
        root.addView(header)
        btnRefresh.post { btnRefresh.requestFocus() }

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            setPadding(0, 16, 0, 0)
        }
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listContainer)
        root.addView(scroll)

        setContentView(root)
        loadDriveItems()
    }

    override fun onDestroy() {
        super.onDestroy()
        bgExec.shutdownNow()
    }

    private fun loadDriveItems() {
        listContainer.removeAllViews()
        if (driveBaseUrl.isBlank()) {
            listContainer.addView(makeCard("Phone Drive Not Linked", "Connect Phone first and tap 'Open Drive on TV' from the Drive & Send tab."))
            return
        }
        listContainer.addView(makeCard("Loading Phone Drive…", "Fetching shared files from $driveBaseUrl"))
        bgExec.execute {
            try {
                val conn = (URL("$driveBaseUrl/drive/list").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 3000
                    readTimeout = 5000
                }
                val jsonText = conn.inputStream.bufferedReader().readText()
                conn.disconnect()
                val arr = JSONObject(jsonText).optJSONArray("files")
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    listContainer.removeAllViews()
                    if (arr == null || arr.length() == 0) {
                        listContainer.addView(makeCard("Phone Drive Empty", "Add videos, photos, or APKs in Castly Phone -> Drive & Send."))
                        return@runOnUiThread
                    }
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id")
                        val name = obj.optString("name")
                        val mime = obj.optString("mime")
                        val sizeMb = String.format("%.1f MB", obj.optLong("size", 0L) / (1024.0 * 1024.0))
                        val streamUrl = "$driveBaseUrl/drive/file?id=$id"

                        val actionBtn = when {
                            mime.startsWith("video/", true) || name.endsWith(".mp4", true) || name.endsWith(".mkv", true) ->
                                makeButton("Stream on TV", "#E5B95C") {
                                    TvMainActivity.activeInstance?.onCastPlay(streamUrl, name, AuraProtocol.AUDIO_ROUTE_TV, 0L)
                                    finish()
                                }
                            name.endsWith(".apk", true) ->
                                makeButton("Install APK", "#FF4D2E") { downloadAndInstallTempApk(streamUrl, name) }
                            else ->
                                makeButton("Open", "#2ECC8F") {
                                    runCatching {
                                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(streamUrl)).setDataAndType(Uri.parse(streamUrl), mime))
                                    }.onFailure {
                                        Toast.makeText(this, "No TV viewer for $name", Toast.LENGTH_SHORT).show()
                                    }
                                }
                        }
                        listContainer.addView(makeCard(name, "$mime • $sizeMb", listOf(actionBtn)))
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    listContainer.removeAllViews()
                    listContainer.addView(makeCard("Unable to Reach Phone Drive", e.message ?: "Make sure Phone Castly app is open."))
                }
            }
        }
    }

    private fun downloadAndInstallTempApk(url: String, name: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            Toast.makeText(this, "Allow APK Installs for Castly", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "Fetching $name…", Toast.LENGTH_SHORT).show()
        bgExec.execute {
            try {
                val outFile = File(cacheDir, name)
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 20000
                }
                conn.inputStream.use { inp ->
                    FileOutputStream(outFile).use { out -> inp.copyTo(out, 16384) }
                }
                conn.disconnect()
                runOnUiThread {
                    val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", outFile)
                    startActivity(
                        Intent(Intent.ACTION_VIEW)
                            .setDataAndType(uri, "application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    )
                }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "APK fetch failed: ${e.message}", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun makeButton(label: String, hexColor: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12.5f
            minHeight = 0
            isFocusable = true
            isFocusableInTouchMode = true
            setTextColor(Color.parseColor(hexColor))
            setBackgroundResource(R.drawable.bg_pill_btn)
            setPadding(dp(16), dp(6), dp(16), dp(6))
            setOnFocusChangeListener { v, hasFocus ->
                (v as Button).setTextColor(if (hasFocus) Color.parseColor("#060506") else Color.parseColor(hexColor))
                v.animate().cancel()
                v.animate().scaleX(if (hasFocus) 1.05f else 1.0f).scaleY(if (hasFocus) 1.05f else 1.0f).setDuration(110L).start()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeCard(title: String, subtitle: String, actions: List<Button> = emptyList()): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#151114"))
            setPadding(22, 16, 22, 16)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
        }
        val txtCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        txtCol.addView(TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#F8F4EE"))
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        txtCol.addView(TextView(this).apply {
            text = subtitle
            setTextColor(Color.parseColor("#B8AFA8"))
            textSize = 12f
            setPadding(0, 4, 0, 0)
        })
        card.addView(txtCol)
        actions.forEachIndexed { idx, b ->
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(38))
            if (idx > 0) lp.marginStart = dp(8)
            b.layoutParams = lp
            card.addView(b)
        }
        return card
    }
}
