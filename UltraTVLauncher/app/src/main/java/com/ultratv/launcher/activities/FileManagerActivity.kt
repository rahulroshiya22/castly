package com.ultratv.launcher.activities

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StrictMode
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.ultratv.launcher.R
import com.ultratv.launcher.services.WebServerService
import com.ultratv.launcher.utils.ApkInstallHelper
import com.ultratv.launcher.utils.Constants
import com.ultratv.launcher.utils.QrCodeGenerator
import com.ultratv.launcher.utils.SystemUtils
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class FileManagerActivity : AppCompatActivity() {

    private lateinit var btnBack: Button
    private lateinit var tvCurrentPath: TextView
    private lateinit var btnShowQr: Button
    private lateinit var btnSdcard: Button
    private lateinit var btnStorage: Button
    private lateinit var btnDownloads: Button
    private lateinit var lvFiles: ListView
    private lateinit var layoutTransferStatus: LinearLayout
    private lateinit var tvTransferStatus: TextView
    private lateinit var progressTransfer: ProgressBar
    private lateinit var layoutQrOverlay: FrameLayout
    private lateinit var ivQrCode: ImageView
    private lateinit var tvQrUrl: TextView
    private lateinit var btnCloseQr: Button

    private var currentDir: File = resolveSdcardDir()
    private val fileItems = mutableListOf<FileEntry>()
    private lateinit var adapter: FileListAdapter
    private val executor = Executors.newSingleThreadExecutor()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

    private var pendingClipboardFile: File? = null
    private var pendingIsMove: Boolean = false

    private data class FileEntry(
        val file: File,
        val isParent: Boolean = false
    )

    private val transferReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                "com.ultratv.launcher.FILE_PROGRESS" -> {
                    val fileName = intent.getStringExtra("fileName") ?: "file"
                    val progress = intent.getIntExtra("progress", 0)
                    layoutTransferStatus.visibility = View.VISIBLE
                    tvTransferStatus.text = "Transferring $fileName ($progress%)"
                    progressTransfer.progress = progress
                }
                "com.ultratv.launcher.FILE_RECEIVED" -> {
                    val fileName = intent.getStringExtra("fileName") ?: "file"
                    layoutTransferStatus.visibility = View.GONE
                    Toast.makeText(
                        this@FileManagerActivity,
                        "Received: $fileName in /sdcard/TVLauncher/",
                        Toast.LENGTH_LONG
                    ).show()
                    loadDirectory(currentDir)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_file_manager)
        title = "TV Launcher — File Manager"

        btnBack = findViewById(R.id.btnBack)
        tvCurrentPath = findViewById(R.id.tvCurrentPath)
        btnShowQr = findViewById(R.id.btnShowQr)
        btnSdcard = findViewById(R.id.btnSdcard)
        btnStorage = findViewById(R.id.btnStorage)
        btnDownloads = findViewById(R.id.btnDownloads)
        lvFiles = findViewById(R.id.lvFiles)
        layoutTransferStatus = findViewById(R.id.layoutTransferStatus)
        tvTransferStatus = findViewById(R.id.tvTransferStatus)
        progressTransfer = findViewById(R.id.progressTransfer)
        layoutQrOverlay = findViewById(R.id.layoutQrOverlay)
        ivQrCode = findViewById(R.id.ivQrCode)
        tvQrUrl = findViewById(R.id.tvQrUrl)
        btnCloseQr = findViewById(R.id.btnCloseQr)

        adapter = FileListAdapter()
        lvFiles.adapter = adapter

        startWebServerIfNeeded()
        setupListeners()
        loadDirectory(currentDir)

        val filter = IntentFilter().apply {
            addAction("com.ultratv.launcher.FILE_PROGRESS")
            addAction("com.ultratv.launcher.FILE_RECEIVED")
        }
        registerReceiver(transferReceiver, filter)
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(transferReceiver)
        } catch (_: Exception) {
        }
        executor.shutdownNow()
    }

    private fun startWebServerIfNeeded() {
        try {
            val intent = Intent(this, WebServerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (_: Exception) {
        }
    }

    private fun resolveSdcardDir(): File {
        val sdcard = File("/sdcard")
        return if (sdcard.exists() && sdcard.canRead()) sdcard
        else Environment.getExternalStorageDirectory()
    }

    private fun setupListeners() {
        btnBack.setOnClickListener { navigateUpOrFinish() }
        btnSdcard.setOnClickListener { loadDirectory(resolveSdcardDir()) }
        btnStorage.setOnClickListener { loadDirectory(File("/storage")) }
        btnDownloads.setOnClickListener {
            val tvFolder = File("/sdcard/TVLauncher")
            if (!tvFolder.exists()) tvFolder.mkdirs()
            val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (tvFolder.exists() && tvFolder.canRead()) {
                loadDirectory(tvFolder)
            } else {
                loadDirectory(dl)
            }
        }

        btnShowQr.setOnClickListener { showQrOverlay() }
        btnCloseQr.setOnClickListener {
            layoutQrOverlay.visibility = View.GONE
            btnShowQr.requestFocus()
        }

        lvFiles.setOnItemClickListener { _, _, position, _ ->
            val entry = fileItems.getOrNull(position) ?: return@setOnItemClickListener
            if (entry.isParent) {
                navigateUpOrFinish()
            } else if (entry.file.isDirectory) {
                loadDirectory(entry.file)
            } else {
                openFile(entry.file)
            }
        }

        lvFiles.setOnItemLongClickListener { _, _, position, _ ->
            val entry = fileItems.getOrNull(position) ?: return@setOnItemLongClickListener true
            if (!entry.isParent) {
                showFileOptionsDialog(entry.file)
            }
            true
        }
    }

    private fun showQrOverlay() {
        val ip = SystemUtils.getDeviceIpAddress(this)
        val url = "http://$ip:${Constants.WEB_SERVER_PORT}"
        tvQrUrl.text = url
        ivQrCode.setImageBitmap(QrCodeGenerator.generate(url, 400))
        layoutQrOverlay.visibility = View.VISIBLE
        btnCloseQr.requestFocus()
    }

    private fun loadDirectory(dir: File) {
        if (!dir.exists() || !dir.canRead()) {
            // Try /data fallback check or report permission issue
            Toast.makeText(this, "Cannot read ${dir.absolutePath}", Toast.LENGTH_SHORT).show()
            return
        }
        currentDir = dir
        tvCurrentPath.text = dir.absolutePath +
            (pendingClipboardFile?.let { "  [Clipboard: ${if (pendingIsMove) "Move" else "Copy"} ${it.name}]" } ?: "")

        val list = mutableListOf<FileEntry>()
        dir.parentFile?.let { parent ->
            list.add(FileEntry(parent, isParent = true))
        }

        // Also provide quick access to /data from root if viewing /
        val children = dir.listFiles()?.sortedWith(
            compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() }
        ) ?: emptyList()

        for (child in children) {
            list.add(FileEntry(child, isParent = false))
        }

        fileItems.clear()
        fileItems.addAll(list)
        adapter.notifyDataSetChanged()
    }

    private fun navigateUpOrFinish() {
        val parent = currentDir.parentFile
        if (parent != null && parent.canRead()) {
            loadDirectory(parent)
        } else {
            finish()
        }
    }

    private fun showFileOptionsDialog(file: File) {
        val options = mutableListOf("Open", "Delete", "Copy", "Move", "Share")
        if (file.name.endsWith(".apk", ignoreCase = true)) {
            options.add("Install APK")
        }
        if (pendingClipboardFile != null) {
            options.add("Paste '${pendingClipboardFile!!.name}' Here")
        }
        if (!file.isDirectory && file.parentFile?.absolutePath != "/data") {
            // Offer quick jump to /data if user wants to inspect
        }

        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(file.name)
            .setItems(options.toTypedArray()) { _, which ->
                when (options[which]) {
                    "Open" -> {
                        if (file.isDirectory) loadDirectory(file) else openFile(file)
                    }
                    "Delete" -> confirmDelete(file)
                    "Copy" -> {
                        pendingClipboardFile = file
                        pendingIsMove = false
                        Toast.makeText(this, "Copied ${file.name}. Navigate and Paste.", Toast.LENGTH_SHORT).show()
                        loadDirectory(currentDir)
                    }
                    "Move" -> {
                        pendingClipboardFile = file
                        pendingIsMove = true
                        Toast.makeText(this, "Cut ${file.name}. Navigate and Paste.", Toast.LENGTH_SHORT).show()
                        loadDirectory(currentDir)
                    }
                    "Share" -> shareFile(file)
                    "Install APK" -> installApk(file)
                    else -> {
                        if (options[which].startsWith("Paste")) {
                            pastePendingFile()
                        }
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDelete(file: File) {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Delete")
            .setMessage("Delete ${file.name}?")
            .setPositiveButton("Delete") { _, _ ->
                val ok = if (file.isDirectory) file.deleteRecursively() else file.delete()
                Toast.makeText(this, if (ok) "Deleted" else "Delete failed", Toast.LENGTH_SHORT).show()
                loadDirectory(currentDir)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pastePendingFile() {
        val src = pendingClipboardFile ?: return
        val dest = File(currentDir, src.name)
        if (src.absolutePath == dest.absolutePath) {
            Toast.makeText(this, "Source and destination are the same", Toast.LENGTH_SHORT).show()
            return
        }
        layoutTransferStatus.visibility = View.VISIBLE
        tvTransferStatus.text = "${if (pendingIsMove) "Moving" else "Copying"} ${src.name}..."
        progressTransfer.isIndeterminate = true

        executor.execute {
            val ok = try {
                if (pendingIsMove && src.renameTo(dest)) {
                    true
                } else {
                    src.copyRecursively(dest, overwrite = true)
                    if (pendingIsMove) src.deleteRecursively()
                    true
                }
            } catch (_: Exception) {
                false
            }
            runOnUiThread {
                progressTransfer.isIndeterminate = false
                layoutTransferStatus.visibility = View.GONE
                if (ok) {
                    pendingClipboardFile = null
                    Toast.makeText(this, "Operation complete", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Operation failed", Toast.LENGTH_SHORT).show()
                }
                loadDirectory(currentDir)
            }
        }
    }

    private fun openFile(file: File) {
        ApkInstallHelper.openFile(this, file)
    }

    private fun shareFile(file: File) {
        if (file.isDirectory) {
            Toast.makeText(this, "Cannot share a folder", Toast.LENGTH_SHORT).show()
            return
        }
        ApkInstallHelper.shareFile(this, file)
    }

    private fun installApk(file: File) {
        ApkInstallHelper.installApk(this, file)
    }

    private fun getMimeType(file: File): String {
        val ext = file.extension.lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }

    private fun formatSize(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format("%.1f KB", bytes / 1024.0)
            bytes < 1024L * 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
            else -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }

    override fun onBackPressed() {
        if (layoutQrOverlay.visibility == View.VISIBLE) {
            layoutQrOverlay.visibility = View.GONE
            return
        }
        super.onBackPressed()
    }

    private inner class FileListAdapter : BaseAdapter() {
        override fun getCount(): Int = fileItems.size
        override fun getItem(position: Int): FileEntry = fileItems[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: LayoutInflater.from(this@FileManagerActivity)
                .inflate(R.layout.item_file, parent, false)
            val entry = fileItems[position]
            val iconTv = view.findViewById<TextView>(R.id.tvFileIcon)
            val nameTv = view.findViewById<TextView>(R.id.tvFileName)
            val metaTv = view.findViewById<TextView>(R.id.tvFileMeta)

            if (entry.isParent) {
                iconTv.text = "⬆"
                nameTv.text = ".. (Parent Folder)"
                metaTv.text = entry.file.absolutePath
            } else {
                val f = entry.file
                iconTv.text = when {
                    f.isDirectory -> "📁"
                    f.name.endsWith(".apk", true) -> "📦"
                    f.name.endsWith(".mp4", true) || f.name.endsWith(".mkv", true) -> "🎬"
                    f.name.endsWith(".mp3", true) || f.name.endsWith(".wav", true) -> "🎵"
                    f.name.endsWith(".jpg", true) || f.name.endsWith(".png", true) -> "🖼"
                    else -> "📄"
                }
                nameTv.text = f.name
                val dateStr = dateFormat.format(Date(f.lastModified()))
                metaTv.text = if (f.isDirectory) {
                    "Folder • $dateStr"
                } else {
                    "${formatSize(f.length())} • $dateStr"
                }
            }
            return view
        }
    }
}
