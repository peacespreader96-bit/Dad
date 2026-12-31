package com.peacespreader.amjad

import android.content.Context

object Prefs {
    private const val FILE = "amjad_prefs"
    private const val KEY_URL = "api_base_url"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_FLOATING = "floating_enabled"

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
}
