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
import java.util.concurrent.atomic.AtomicInteger

class DownloadService : Service() {

    // 2 concurrent workers so multiple taps download smoothly without overloading server
    private val executor = Executors.newFixedThreadPool(2)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val batchSaved = AtomicInteger(0)
    private val batchFailed = AtomicInteger(0)
    private var foregroundStarted = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val reelUrl = intent?.getStringExtra(EXTRA_URL)
        if (reelUrl.isNullOrBlank()) {
            if (DownloadTracker.activeCount() == 0) stopSelf(startId)
            return START_NOT_STICKY
        }

        if (DownloadTracker.isUrlActive(reelUrl)) {
            toast("Already downloading this video!")
            return START_NOT_STICKY
        }

        createChannel()
        val task = DownloadTracker.enqueue(reelUrl)
        ensureForeground()
        updateProgressNotification()
        notifyStateChanged()

        executor.execute {
            val (ok, info) = downloadAndSave(task)
            if (ok) {
                Prefs.incrementSaved(this)
                Prefs.markDownloaded(this, reelUrl)
                batchSaved.incrementAndGet()
                Prefs.addHistory(this, HistoryItem(reelUrl, info, true, "Saved to Gallery", System.currentTimeMillis()))
                toast("Saved to Gallery!")
            } else {
                Prefs.incrementFailed(this)
                batchFailed.incrementAndGet()
                Prefs.addHistory(this, HistoryItem(reelUrl, task.label, false, info, System.currentTimeMillis()))
                toast("Failed: $info")
            }

            DownloadTracker.finish(task.id, ok)
            notifyStateChanged()

            if (DownloadTracker.activeCount() == 0) {
                val saved = batchSaved.getAndSet(0)
                val failed = batchFailed.getAndSet(0)
                val summary = when {
                    failed == 0 && saved == 1 -> "✓ Saved to Gallery!"
                    failed == 0 -> "✓ $saved videos saved to Gallery!"
                    saved == 0 -> "✕ $failed download(s) failed"
                    else -> "✓ $saved saved • ✕ $failed failed"
                }
                val nm = getSystemService(NotificationManager::class.java)
                nm.notify(NOTIF_RESULT, buildResultNotification(summary))
                stopForeground(STOP_FOREGROUND_REMOVE)
                foregroundStarted = false
                stopSelf()
            } else {
                updateProgressNotification()
            }
        }
        return START_NOT_STICKY
    }

    private fun ensureForeground() {
        if (foregroundStarted) return
        val notif = buildProgressNotification("Preparing download...", -1)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_PROGRESS, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_PROGRESS, notif)
        }
        foregroundStarted = true
    }

    private fun updateProgressNotification() {
        val active = DownloadTracker.activeList()
        if (active.isEmpty()) return
        val first = active.first()
        val count = active.size
        val title = if (count == 1) first.status else "Saving $count videos • ${first.status}"
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_PROGRESS, buildProgressNotification(title, first.progress))
    }

    private fun downloadAndSave(task: ActiveDownload): Pair<Boolean, String> {
        val baseUrl = Prefs.getApiBaseUrl(this)
        val apiKey = Prefs.getApiKey(this)
        if (baseUrl.isBlank() || apiKey.isBlank()) {
            return false to "Open menu (☰) and set Server URL & Key"
        }

        DownloadTracker.update(task.id, "Preparing video on server...", -1)
        updateProgressNotification()
        notifyStateChanged()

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

            val payload = JSONObject().put("url", task.url).toString()
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code != 200) {
                val errBody = conn.errorStream?.bufferedReader()?.readText().orEmpty()
                val detail = runCatching { JSONObject(errBody).optString("detail") }.getOrNull()
                return false to (detail?.takeIf { it.isNotBlank() } ?: "Server error ($code)")
            }

            val fileName = parseFilename(conn.getHeaderField("Content-Disposition"))
                ?: "AK_${System.currentTimeMillis()}.mp4"
            val totalBytes = conn.contentLengthLong

            DownloadTracker.update(task.id, "Downloading...", if (totalBytes > 0) 0 else -1)
            updateProgressNotification()
            notifyStateChanged()

            val saved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveViaMediaStore(task, fileName, conn, totalBytes)
            } else {
                saveLegacy(task, fileName, conn, totalBytes)
            }

            if (saved) true to fileName else false to "Could not save file"
        } catch (e: Exception) {
            false to (e.message ?: "Network error")
        } finally {
            conn?.disconnect()
        }
    }

    private fun saveViaMediaStore(
        task: ActiveDownload,
        fileName: String,
        conn: HttpURLConnection,
        totalBytes: Long
    ): Boolean {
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
                streamWithProgress(task, conn, out, totalBytes)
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
    private fun saveLegacy(
        task: ActiveDownload,
        fileName: String,
        conn: HttpURLConnection,
        totalBytes: Long
    ): Boolean {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "AMJAD")
        dir.mkdirs()
        val outFile = File(dir, fileName)
        FileOutputStream(outFile).use { out ->
            streamWithProgress(task, conn, out, totalBytes)
        }
        MediaScannerConnection.scanFile(this, arrayOf(outFile.absolutePath), arrayOf("video/mp4"), null)
        return true
    }

    private fun streamWithProgress(
        task: ActiveDownload,
        conn: HttpURLConnection,
        out: java.io.OutputStream,
        totalBytes: Long
    ) {
        val buf = ByteArray(16_384)
        var copied = 0L
        var lastPct = -1
        var lastBroadcast = 0L
        conn.inputStream.use { input ->
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                out.write(buf, 0, read)
                copied += read
                val now = System.currentTimeMillis()
                if (totalBytes > 0) {
                    val pct = ((copied * 100) / totalBytes).toInt().coerceIn(0, 100)
                    if (pct != lastPct && (now - lastBroadcast > 250 || pct == 100)) {
                        lastPct = pct
                        lastBroadcast = now
                        DownloadTracker.update(task.id, "Downloading $pct%", pct)
                        updateProgressNotification()
                        notifyStateChanged()
                    }
                } else if (now - lastBroadcast > 400) {
                    lastBroadcast = now
                    val kb = copied / 1024
                    DownloadTracker.update(task.id, "Downloading (${kb} KB)...", -1)
                    notifyStateChanged()
                }
            }
        }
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

    private fun buildProgressNotification(text: String, progress: Int): Notification {
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("AMJAD KHAN")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
        if (progress in 0..100) {
            builder.setProgress(100, progress, false)
        } else {
            builder.setProgress(0, 0, true)
        }
        return builder.build()
    }

    private fun buildResultNotification(text: String): Notification {
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("AMJAD KHAN")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setAutoCancel(true)
            .build()
    }

    private fun notifyStateChanged() {
        sendBroadcast(Intent(ACTION_STATE_CHANGED).setPackage(packageName))
    }

    private fun toast(msg: String) {
        mainHandler.post { Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val EXTRA_URL = "reel_url"
        const val ACTION_STATE_CHANGED = "com.peacespreader.amjad.STATE_CHANGED"
        private const val CHANNEL_ID = "amjad_downloads"
        private const val NOTIF_PROGRESS = 101
        private const val NOTIF_RESULT = 102

        fun start(ctx: Context, url: String) {
            val intent = Intent(ctx, DownloadService::class.java).putExtra(EXTRA_URL, url)
            ctx.startForegroundService(intent)
        }
    }
}
