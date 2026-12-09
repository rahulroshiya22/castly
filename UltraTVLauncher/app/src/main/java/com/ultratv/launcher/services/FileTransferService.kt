package com.ultratv.launcher.services

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.util.Base64
import android.util.Log
import androidx.core.app.NotificationCompat
import com.ultratv.launcher.R
import com.ultratv.launcher.activities.FileManagerActivity
import com.ultratv.launcher.utils.ApkInstallHelper
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

class FileTransferService : Service() {

    companion object {
        private const val TAG = "FileTransferService"
        const val CHANNEL_ID = "tv_launcher_file_transfer"
        private const val NOTIFICATION_ID_PROGRESS = 2001
        private const val NOTIFICATION_ID_DONE = 2002

        const val ACTION_FILE_RECEIVED = "com.ultratv.launcher.FILE_RECEIVED"
        const val ACTION_FILE_PROGRESS = "com.ultratv.launcher.FILE_PROGRESS"

        fun getTransferDirectory(): File {
            val preferred = File("/sdcard/TVLauncher")
            if ((preferred.exists() || preferred.mkdirs()) && preferred.canWrite()) {
                return preferred
            }
            val fallback = File(Environment.getExternalStorageDirectory(), "TVLauncher")
            if (!fallback.exists()) {
                fallback.mkdirs()
            }
            return fallback
        }

        fun sanitizeFileName(rawName: String): String {
            val base = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
            val cleaned = base.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            return if (cleaned.isEmpty()) "upload_${System.currentTimeMillis()}" else cleaned
        }

        fun saveBase64File(context: Context, fileName: String, base64Data: String): File? {
            val pureBase64 = if (base64Data.contains(",")) {
                base64Data.substringAfter(",")
            } else {
                base64Data
            }
            val bytes = Base64.decode(pureBase64, Base64.DEFAULT)
            return saveUploadedStream(context, fileName, ByteArrayInputStream(bytes), bytes.size.toLong())
        }

        fun saveUploadedStream(
            context: Context,
            rawFileName: String,
            input: InputStream,
            totalBytes: Long = -1L
        ): File? {
            val safeName = sanitizeFileName(rawFileName)
            val dir = getTransferDirectory()
            val destFile = resolveUniqueFile(dir, safeName)

            ensureNotificationChannel(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            return try {
                var copied = 0L
                var lastPct = -1
                val buffer = ByteArray(8192)

                FileOutputStream(destFile).use { out ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        copied += read

                        val pct = if (totalBytes > 0L) {
                            ((copied * 100L) / totalBytes).toInt().coerceIn(0, 100)
                        } else {
                            50
                        }
                        if (pct != lastPct) {
                            lastPct = pct
                            notifyProgress(context, nm, safeName, pct, totalBytes <= 0L)
                            context.sendBroadcast(Intent(ACTION_FILE_PROGRESS).apply {
                                putExtra("fileName", safeName)
                                putExtra("progress", pct)
                            })
                        }
                    }
                    out.flush()
                }

                nm.cancel(NOTIFICATION_ID_PROGRESS)
                val isApk = safeName.endsWith(".apk", ignoreCase = true)
                notifyComplete(context, nm, destFile, isApk)

                context.sendBroadcast(Intent(ACTION_FILE_RECEIVED).apply {
                    putExtra("fileName", destFile.name)
                    putExtra("filePath", destFile.absolutePath)
                    putExtra("isApk", isApk)
                })

                if (isApk) {
                    promptApkInstall(context, destFile)
                }

                destFile
            } catch (e: Exception) {
                Log.e(TAG, "Failed saving uploaded file $safeName", e)
                nm.cancel(NOTIFICATION_ID_PROGRESS)
                null
            }
        }

        private fun resolveUniqueFile(dir: File, name: String): File {
            var candidate = File(dir, name)
            if (!candidate.exists()) return candidate
            val dot = name.lastIndexOf('.')
            val base = if (dot > 0) name.substring(0, dot) else name
            val ext = if (dot > 0) name.substring(dot) else ""
            var idx = 1
            while (candidate.exists()) {
                candidate = File(dir, "${base}_$idx$ext")
                idx++
            }
            return candidate
        }

        private fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "TV Launcher File Transfers",
                        NotificationManager.IMPORTANCE_LOW
                    )
                    nm.createNotificationChannel(channel)
                }
            }
        }

        private fun notifyProgress(
            context: Context,
            nm: NotificationManager,
            fileName: String,
            progress: Int,
            indeterminate: Boolean
        ) {
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_files)
                .setContentTitle("TV Launcher • Receiving File")
                .setContentText(fileName)
                .setProgress(100, progress, indeterminate)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
            nm.notify(NOTIFICATION_ID_PROGRESS, builder.build())
        }

        private fun notifyComplete(
            context: Context,
            nm: NotificationManager,
            file: File,
            isApk: Boolean
        ) {
            val openIntent = if (isApk) {
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(
                        ApkInstallHelper.getUriForFile(context, file),
                        "application/vnd.android.package-archive"
                    )
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } else {
                Intent(context, FileManagerActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }

            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            val pending = PendingIntent.getActivity(context, 0, openIntent, flags)

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_files)
                .setContentTitle("TV Launcher • Transfer Complete")
                .setContentText(
                    if (isApk) "Tap to install ${file.name}"
                    else "Saved ${file.name} to /sdcard/TVLauncher/"
                )
                .setContentIntent(pending)
                .setAutoCancel(true)
            nm.notify(NOTIFICATION_ID_DONE, builder.build())
        }

        fun promptApkInstall(context: Context, apkFile: File) {
            ApkInstallHelper.installApk(context, apkFile)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel(this)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_files)
            .setContentTitle("TV Launcher File Transfer")
            .setContentText("Ready to receive files in /sdcard/TVLauncher/")
            .build()
        startForeground(NOTIFICATION_ID_PROGRESS, notification)
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
