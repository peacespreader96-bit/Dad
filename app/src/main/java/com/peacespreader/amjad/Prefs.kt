package com.peacespreader.amjad

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class HistoryItem(
    val url: String,
    val title: String,
    val success: Boolean,
    val detail: String,
    val timestamp: Long
)

object Prefs {
    private const val FILE = "amjad_prefs"
    private const val KEY_URL = "api_base_url"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_FLOATING = "floating_enabled"
    private const val KEY_SAVED = "saved_count"
    private const val KEY_FAILED = "failed_count"
    private const val KEY_DOWNLOADED_URLS = "downloaded_urls_json"
    private const val KEY_HISTORY = "recent_history_json"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getApiBaseUrl(ctx: Context): String =
        sp(ctx).getString(KEY_URL, "")?.trim()?.trimEnd('/') ?: ""

    fun getApiKey(ctx: Context): String =
        sp(ctx).getString(KEY_API_KEY, "")?.trim() ?: ""

    fun saveApi(ctx: Context, baseUrl: String, apiKey: String) {
        val cleanUrl = baseUrl.trim()
            .removeSuffix("/download")
            .removeSuffix("/health")
            .trimEnd('/')
        sp(ctx).edit()
            .putString(KEY_URL, cleanUrl)
            .putString(KEY_API_KEY, apiKey.trim())
            .apply()
    }

    fun isFloatingEnabled(ctx: Context): Boolean =
        sp(ctx).getBoolean(KEY_FLOATING, false)

    fun setFloatingEnabled(ctx: Context, enabled: Boolean) {
        sp(ctx).edit().putBoolean(KEY_FLOATING, enabled).apply()
    }

    fun getSavedCount(ctx: Context): Int = sp(ctx).getInt(KEY_SAVED, 0)
    fun getFailedCount(ctx: Context): Int = sp(ctx).getInt(KEY_FAILED, 0)

    fun incrementSaved(ctx: Context) {
        sp(ctx).edit().putInt(KEY_SAVED, getSavedCount(ctx) + 1).apply()
    }

    fun incrementFailed(ctx: Context) {
        sp(ctx).edit().putInt(KEY_FAILED, getFailedCount(ctx) + 1).apply()
    }

    fun normalizeUrl(url: String): String =
        url.trim().substringBefore("#").trimEnd('/').lowercase()

    fun isAlreadyDownloaded(ctx: Context, url: String): Boolean {
        val norm = normalizeUrl(url)
        val arr = runCatching { JSONArray(sp(ctx).getString(KEY_DOWNLOADED_URLS, "[]")) }.getOrNull() ?: return false
        for (i in 0 until arr.length()) {
            if (arr.optString(i) == norm) return true
        }
        return false
    }

    fun markDownloaded(ctx: Context, url: String) {
        val norm = normalizeUrl(url)
        val list = mutableListOf<String>()
        val arr = runCatching { JSONArray(sp(ctx).getString(KEY_DOWNLOADED_URLS, "[]")) }.getOrNull()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optString(i)
                if (item.isNotBlank() && item != norm) list.add(item)
            }
        }
        list.add(0, norm)
        val out = JSONArray()
        list.take(200).forEach { out.put(it) }
        sp(ctx).edit().putString(KEY_DOWNLOADED_URLS, out.toString()).apply()
    }

    fun addHistory(ctx: Context, item: HistoryItem) {
        val list = getHistory(ctx).toMutableList()
        list.add(0, item)
        val out = JSONArray()
        list.take(6).forEach { h ->
            out.put(JSONObject().apply {
                put("url", h.url)
                put("title", h.title)
                put("success", h.success)
                put("detail", h.detail)
                put("ts", h.timestamp)
            })
        }
        sp(ctx).edit().putString(KEY_HISTORY, out.toString()).apply()
    }

    fun getHistory(ctx: Context): List<HistoryItem> {
        val arr = runCatching { JSONArray(sp(ctx).getString(KEY_HISTORY, "[]")) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<HistoryItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                HistoryItem(
                    url = o.optString("url"),
                    title = o.optString("title", "Video"),
                    success = o.optBoolean("success", false),
                    detail = o.optString("detail", ""),
                    timestamp = o.optLong("ts", 0L)
                )
            )
        }
        return out
    }

    fun resetAllStats(ctx: Context) {
        sp(ctx).edit()
            .putInt(KEY_SAVED, 0)
            .putInt(KEY_FAILED, 0)
            .putString(KEY_HISTORY, "[]")
            .putString(KEY_DOWNLOADED_URLS, "[]")
            .apply()
    }
}
