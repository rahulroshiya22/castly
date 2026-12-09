package com.aura.mirror.tv

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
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
import java.io.File
import java.util.concurrent.Executors

/**
 * TV-native Obsidian & Gold hub for:
 * 1. Smart Storage & Leftover APK Cleaner + Low-RAM Boost
 * 2. Downloads & Mounted USB File Vault
 * 3. Installed Apps Size & Cache/Uninstall Manager
 * 4. Phone-pushed Clipboard History Vault
 */
class TvVaultActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_INITIAL_TAB = "initial_tab"
    }

    private val bgExec = Executors.newSingleThreadExecutor()
    private var activeTab = 0

    private lateinit var btnTabCleaner: Button
    private lateinit var btnTabFiles: Button
    private lateinit var btnTabApps: Button
    private lateinit var btnTabClip: Button
    private lateinit var tvHeaderSummary: TextView
    private lateinit var contentContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeTab = intent?.getIntExtra(EXTRA_INITIAL_TAB, 0)?.coerceIn(0, 3) ?: 0

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#050507"))
            setPadding(36, 24, 36, 24)
        }

        // Header Row
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "TV Storage Cleaner, Apps & Vault"
            setTextColor(Color.parseColor("#F5F2EB"))
            textSize = 20f
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        tvHeaderSummary = TextView(this).apply {
            text = formatStatsLine()
            setTextColor(Color.parseColor("#DFBA62"))
            textSize = 13f
            setPadding(0, 4, 0, 0)
        }
        titleCol.addView(tvHeaderSummary)

        val btnClose = makeButton("Close", "#E05260") { finish() }
        header.addView(titleCol)
        header.addView(btnClose)
        root.addView(header)

        // Tab Row
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 16, 0, 14)
        }
        btnTabCleaner = makeTabButton("Cleaner & RAM") { selectTab(0) }
        btnTabFiles = makeTabButton("Downloads & USB") { selectTab(1) }
        btnTabApps = makeTabButton("Apps Manager") { selectTab(2) }
        btnTabClip = makeTabButton("Clipboard (10)") { selectTab(3) }

        listOf(btnTabCleaner, btnTabFiles, btnTabApps, btnTabClip).forEachIndexed { idx, btn ->
            val lp = LinearLayout.LayoutParams(0, dp(44), 1f)
            if (idx > 0) lp.marginStart = dp(10)
            btn.layoutParams = lp
            tabs.addView(btn)
        }
        root.addView(tabs)

        // Scrollable Body
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(contentContainer)
        root.addView(scroll)

        setContentView(root)
        selectTab(activeTab)
    }

    override fun onDestroy() {
        super.onDestroy()
        bgExec.shutdownNow()
    }

    private fun selectTab(tab: Int) {
        activeTab = tab
        tvHeaderSummary.text = formatStatsLine()
        val tabBtns = listOf(btnTabCleaner, btnTabFiles, btnTabApps, btnTabClip)
        tabBtns.forEachIndexed { i, b ->
            val sel = i == tab
            b.setBackgroundColor(Color.parseColor(if (sel) "#E5B95C" else "#151114"))
            b.setTextColor(Color.parseColor(if (sel) "#060506" else "#F8F4EE"))
        }
        when (tab) {
            0 -> renderCleanerTab()
            1 -> renderFilesTab()
            2 -> renderAppsTab()
            3 -> renderClipboardTab()
        }
    }

    private fun renderCleanerTab() {
        contentContainer.removeAllViews()
        val stats = TvDeviceStats.readStats(this)
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val apks = downloads?.listFiles { f -> f.isFile && f.name.endsWith(".apk", true) }?.toList().orEmpty()
        val apkBytes = apks.sumOf { it.length() }
        val cacheBytes = dirSize(cacheDir) + (externalCacheDir?.let { dirSize(it) } ?: 0L)

        contentContainer.addView(makeCard(
            title = "TV Health Snapshot",
            subtitle = "Storage: ${stats.freeMb} MB free / ${stats.totalMb} MB total  •  RAM: ${stats.freeRamMb} MB free / ${stats.totalRamMb} MB total",
            actions = listOf(
                makeButton("Boost TV RAM Now", "#DFBA62") {
                    val res = TvMemoryGuard.boostMemory(this)
                    Toast.makeText(
                        this,
                        "RAM Boosted: ${res.afterFreeMb} MB free (+${res.reclaimedMb} MB)",
                        Toast.LENGTH_SHORT
                    ).show()
                    selectTab(0)
                }
            )
        ))

        contentContainer.addView(makeCard(
            title = "Leftover APKs & App Temp Cache",
            subtitle = "Found ${apks.size} APK installer(s) in Downloads (${formatSize(apkBytes)}) + Temp Cache (${formatSize(cacheBytes)})",
            actions = listOf(
                makeButton("Clean Cache & Leftover APKs", "#2ECC8F") {
                    var deleted = 0
                    apks.forEach { if (it.delete()) deleted++ }
                    clearDirContents(cacheDir)
                    externalCacheDir?.let { clearDirContents(it) }
                    Toast.makeText(this, "Cleaned $deleted APK(s) & temp cache", Toast.LENGTH_SHORT).show()
                    selectTab(0)
                }
            )
        ))

        if (apks.isNotEmpty()) {
            apks.forEach { apk ->
                contentContainer.addView(makeCard(
                    title = apk.name,
                    subtitle = "APK Installer • ${formatSize(apk.length())}",
                    actions = listOf(
                        makeButton("Install", "#DFBA62") { installApkFile(apk) },
                        makeButton("Delete", "#E05260") {
                            apk.delete()
                            selectTab(0)
                        }
                    )
                ))
            }
        }
    }

    private fun renderFilesTab() {
        contentContainer.removeAllViews()
        val dirs = discoverStorageDirs()
        val allFiles = mutableListOf<Pair<String, File>>()
        for ((label, dir) in dirs) {
            dir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }?.take(30)?.forEach {
                allFiles.add(label to it)
            }
        }

        if (allFiles.isEmpty()) {
            contentContainer.addView(makeCard(
                title = "No Files Found",
                subtitle = "Downloads and USB storage are empty (or grant Storage permission on TV)."
            ))
            return
        }

        for ((label, file) in allFiles) {
            val lower = file.name.lowercase()
            val actions = mutableListOf<Button>()
            when {
                lower.endsWith(".apk") -> actions.add(makeButton("Install", "#DFBA62") { installApkFile(file) })
                lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") ->
                    actions.add(makeButton("View", "#DFBA62") { openFileWithIntent(file, "image/*") })
                lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".webm") ->
                    actions.add(makeButton("Play", "#DFBA62") { openFileWithIntent(file, "video/*") })
            }
            actions.add(makeButton("Delete", "#E05260") {
                file.delete()
                selectTab(1)
            })
            contentContainer.addView(makeCard(
                title = file.name,
                subtitle = "$label • ${formatSize(file.length())}",
                actions = actions
            ))
        }
    }

    private fun renderAppsTab() {
        contentContainer.removeAllViews()
        contentContainer.addView(makeCard("Loading Installed Apps…", "Scanning TV packages by size"))
        bgExec.execute {
            val pm = packageManager
            val apps = pm.getInstalledApplications(0)
                .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != packageName }
                .map { app ->
                    val label = pm.getApplicationLabel(app)?.toString() ?: app.packageName
                    val size = runCatching { File(app.sourceDir).length() }.getOrDefault(0L)
                    Triple(label, app.packageName, size)
                }
                .sortedByDescending { it.third }

            runOnUiThread {
                if (activeTab != 2 || isFinishing || isDestroyed) return@runOnUiThread
                contentContainer.removeAllViews()
                if (apps.isEmpty()) {
                    contentContainer.addView(makeCard("No User Apps Found", "Only system apps installed."))
                    return@runOnUiThread
                }
                for ((name, pkg, size) in apps) {
                    contentContainer.addView(makeCard(
                        title = name,
                        subtitle = "$pkg • APK ${formatSize(size)}",
                        actions = listOf(
                            makeButton("Open", "#DFBA62") {
                                packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) }
                            },
                            makeButton("Clear Cache / Info", "#F5F2EB") {
                                startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                                )
                            },
                            makeButton("Uninstall", "#E05260") {
                                startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
                            }
                        )
                    ))
                }
            }
        }
    }

    private fun renderClipboardTab() {
        contentContainer.removeAllViews()
        val entries = TvClipboardVault.getEntries(this)
        if (entries.isEmpty()) {
            contentContainer.addView(makeCard(
                title = "Clipboard Vault Empty",
                subtitle = "Any text, password, or URL you send from Phone Keyboard appears here automatically."
            ))
            return
        }

        contentContainer.addView(makeCard(
            title = "Saved Phone Clipboard (${entries.size}/10)",
            subtitle = "Quickly re-copy pushed links, passwords, or notes",
            actions = listOf(
                makeButton("Clear History", "#FF4D2E") {
                    TvClipboardVault.clearAll(this)
                    selectTab(3)
                }
            )
        ))

        for (item in entries) {
            val actions = listOf(
                makeButton("Copy", "#E5B95C") {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("CastlyVault", item.text))
                    Toast.makeText(this, "Copied to TV Clipboard", Toast.LENGTH_SHORT).show()
                }
            )
            contentContainer.addView(makeCard(
                title = item.text,
                subtitle = "Saved from Phone",
                actions = actions
            ))
        }
    }

    private fun discoverStorageDirs(): List<Pair<String, File>> {
        val list = mutableListOf<Pair<String, File>>()
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)?.let {
            if (it.exists() && it.canRead()) list.add("TV Downloads" to it)
        }
        val usbRoots = listOf(File("/storage"), File("/mnt"))
        usbRoots.forEach { root ->
            root.listFiles()?.forEach { child ->
                if (child.isDirectory && child.canRead() &&
                    child.name != "emulated" && child.name != "self" && child.name != "obb"
                ) {
                    list.add("USB (${child.name})" to child)
                }
            }
        }
        return list
    }

    private fun installApkFile(file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            Toast.makeText(this, "Allow APK Installs for Mirror BY RAHUL", Toast.LENGTH_LONG).show()
            return
        }
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot open APK: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openFileWithIntent(file: File, mime: String) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        } catch (_: Exception) {
            Toast.makeText(this, "No TV viewer app for ${file.name}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun makeTabButton(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 13f
            minHeight = 0
            setPadding(dp(10), dp(4), dp(10), dp(4))
            isFocusable = true
            isFocusableInTouchMode = true
            setOnFocusChangeListener { v, hasFocus ->
                v.animate().cancel()
                v.animate().scaleX(if (hasFocus) 1.04f else 1.0f).scaleY(if (hasFocus) 1.04f else 1.0f).setDuration(110L).start()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeButton(label: String, hexColor: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12f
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
            setBackgroundColor(Color.parseColor("#11131B"))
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
            setTextColor(Color.parseColor("#F5F2EB"))
            textSize = 14.5f
            setTypeface(null, android.graphics.Typeface.BOLD)
            maxLines = 2
        })
        txtCol.addView(TextView(this).apply {
            text = subtitle
            setTextColor(Color.parseColor("#ADA89E"))
            textSize = 12f
            setPadding(0, 4, 0, 0)
        })
        card.addView(txtCol)

        if (actions.isNotEmpty()) {
            val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.forEachIndexed { idx, b ->
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(38))
                if (idx > 0) lp.marginStart = dp(8)
                b.layoutParams = lp
                btnRow.addView(b)
            }
            card.addView(btnRow)
        }
        return card
    }

    private fun formatStatsLine(): String {
        val s = TvDeviceStats.readStats(this)
        return "Storage Free: ${s.freeMb} / ${s.totalMb} MB   •   RAM Free: ${s.freeRamMb} / ${s.totalRamMb} MB"
    }

    private fun formatSize(bytes: Long): String {
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1.0) String.format("%.1f MB", mb) else String.format("%.0f KB", kb)
    }

    private fun dirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        dir.listFiles()?.forEach { f ->
            total += if (f.isDirectory) dirSize(f) else f.length()
        }
        return total
    }

    private fun clearDirContents(dir: File?) {
        if (dir == null || !dir.exists()) return
        dir.listFiles()?.forEach { f ->
            if (f.isDirectory) clearDirContents(f)
            f.delete()
        }
    }
}
