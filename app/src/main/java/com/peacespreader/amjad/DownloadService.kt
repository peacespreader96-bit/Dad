package com.peacespreader.amjad

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class DownloadService : Service() {

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val reelUrl = intent?.getStringExtra(EXTRA_URL)
        if (reelUrl.isNullOrBlank()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        createChannel()
        val notif = buildNotification("Saving video...", ongoing = true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_PROGRESS, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_PROGRESS, notif)
        }

        executor.execute {
            val result = downloadAndSave(reelUrl)
            val nm = getSystemService(NotificationManager::class.java)
            if (result.first) {
                Prefs.incrementSaved(this)
                nm.notify(NOTIF_RESULT, buildNotification("Saved to Gallery!", ongoing = false))
                toast("Saved to Gallery!")
            } else {
                Prefs.incrementFailed(this)
                nm.notify(NOTIF_RESULT, buildNotification("Failed: ${result.second}", ongoing = false))
                toast("Failed: ${result.second}")
            }
            sendBroadcast(Intent(ACTION_STATS_UPDATED).setPackage(packageName))
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun downloadAndSave(reelUrl: String): Pair<Boolean, String> {
        val baseUrl = Prefs.getApiBaseUrl(this)
        val apiKey = Prefs.getApiKey(this)
        if (baseUrl.isBlank() || apiKey.isBlank()) {
            return false to "Open menu (☰) and set Server URL & Key"
        }

        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("$baseUrl/download").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 95_000
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "video/mp4, application/octet-stream")
            }

            val payload = JSONObject().put("url", reelUrl).toString()
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code != 200) {
                val errBody = conn.errorStream?.bufferedReader()?.readText().orEmpty()
                val detail = runCatching { JSONObject(errBody).optString("detail") }.getOrNull()
                return false to (detail?.takeIf { it.isNotBlank() } ?: "Server error ($code)")
            }

            val fileName = parseFilename(conn.getHeaderField("Content-Disposition"))
                ?: "AMJAD_${System.currentTimeMillis()}.mp4"

            val saved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveViaMediaStore(fileName, conn)
            } else {
                saveLegacy(fileName, conn)
            }

            if (saved) true to fileName else false to "Could not save file"
        } catch (e: Exception) {
            false to (e.message ?: "Network error")
        } finally {
            conn?.disconnect()
        }
    }

    private fun saveViaMediaStore(fileName: String, conn: HttpURLConnection): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/AMJAD")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val resolver = contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                conn.inputStream.use { input -> input.copyTo(out, 16_384) }
            } ?: return false
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun saveLegacy(fileName: String, conn: HttpURLConnection): Boolean {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "AMJAD")
        dir.mkdirs()
        val outFile = File(dir, fileName)
        FileOutputStream(outFile).use { out ->
            conn.inputStream.use { input -> input.copyTo(out, 16_384) }
        }
        MediaScannerConnection.scanFile(this, arrayOf(outFile.absolutePath), arrayOf("video/mp4"), null)
        return true
    }

    private fun parseFilename(disposition: String?): String? {
        if (disposition.isNullOrBlank()) return null
        val match = Regex("""filename="?([^";]+)"?""").find(disposition)?.groupValues?.getOrNull(1)
        val clean = match?.replace(Regex("[^a-zA-Z0-9._-]"), "_")?.take(80)
        return clean?.takeIf { it.endsWith(".mp4", ignoreCase = true) }
    }

    private fun createChannel() {
        val ch = NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun buildNotification(text: String, ongoing: Boolean): Notification {
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("AMJAD")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .build()
    }

    private fun toast(msg: String) {
        mainHandler.post { Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val EXTRA_URL = "reel_url"
        const val ACTION_STATS_UPDATED = "com.peacespreader.amjad.STATS_UPDATED"
        private const val CHANNEL_ID = "amjad_downloads"
        private const val NOTIF_PROGRESS = 101
        private const val NOTIF_RESULT = 102

        fun start(ctx: Context, url: String) {
            val intent = Intent(ctx, DownloadService::class.java).putExtra(EXTRA_URL, url)
            ctx.startForegroundService(intent)
        }
    }
}
