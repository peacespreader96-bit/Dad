package com.peacespreader.amjad

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

data class ActiveDownload(
    val id: Int,
    val url: String,
    val label: String,
    @Volatile var status: String = "Waiting in queue...",
    @Volatile var progress: Int = -1 // -1 = indeterminate, 0..100 = streaming progress
)

object DownloadTracker {
    private val idGen = AtomicInteger(1)
    private val tasks = CopyOnWriteArrayList<ActiveDownload>()

    @Volatile
    var lastEventType: String = "" // "saved" | "failed" | ""
    @Volatile
    var lastEventTime: Long = 0L

    fun isUrlActive(url: String): Boolean {
        val norm = Prefs.normalizeUrl(url)
        return tasks.any { Prefs.normalizeUrl(it.url) == norm }
    }

    fun enqueue(url: String): ActiveDownload {
        val id = idGen.getAndIncrement()
        val shortId = url.trimEnd('/').substringAfterLast('/').take(20).ifBlank { "Reel #$id" }
        val task = ActiveDownload(id = id, url = url, label = "Video • $shortId")
        tasks.add(task)
        return task
    }

    fun update(id: Int, status: String, progress: Int) {
        tasks.find { it.id == id }?.let {
            it.status = status
            it.progress = progress
        }
    }

    fun finish(id: Int, success: Boolean) {
        tasks.removeAll { it.id == id }
        lastEventType = if (success) "saved" else "failed"
        lastEventTime = System.currentTimeMillis()
    }

    fun activeList(): List<ActiveDownload> = tasks.toList()
    fun activeCount(): Int = tasks.size
}
