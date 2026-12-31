package com.peacespreader.amjad

import android.content.Context

object Prefs {
    private const val FILE = "amjad_prefs"
    private const val KEY_URL = "api_base_url"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_FLOATING = "floating_enabled"
    private const val KEY_SAVED = "saved_count"
    private const val KEY_FAILED = "failed_count"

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

    fun resetStats(ctx: Context) {
        sp(ctx).edit().putInt(KEY_SAVED, 0).putInt(KEY_FAILED, 0).apply()
    }
}
