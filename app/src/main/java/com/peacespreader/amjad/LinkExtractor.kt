package com.peacespreader.amjad

import android.content.Intent
import android.net.Uri
import java.net.URLDecoder

object LinkExtractor {
    private val URL_REGEX = Regex("""https?://[^\s"'<>]+""")

    private val VALID_HOSTS = setOf(
        "facebook.com", "www.facebook.com", "m.facebook.com",
        "mbasic.facebook.com", "web.facebook.com", "fb.watch", "fb.me"
    )

    fun fromIntent(intent: Intent?): String? {
        if (intent == null) return null
        val candidates = mutableListOf<String>()
        intent.getStringExtra(Intent.EXTRA_TEXT)?.let { candidates.add(it) }
        intent.getStringExtra(Intent.EXTRA_SUBJECT)?.let { candidates.add(it) }
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i).text?.toString()?.let { candidates.add(it) }
            }
        }
        for (raw in candidates) {
            extractFacebookUrl(raw)?.let { return it }
        }
        return null
    }

    fun extractFacebookUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val match = URL_REGEX.find(raw)?.value ?: return null
        var url = match.trimEnd('.', ',', ')', ']', ';', '!')

        // Unwrap Facebook Lite redirect links: l.facebook.com/l.php?u=...
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase().orEmpty()
        if (host == "l.facebook.com" || host == "lm.facebook.com") {
            val wrapped = uri.getQueryParameter("u")
            if (!wrapped.isNullOrBlank()) {
                url = runCatching { URLDecoder.decode(wrapped, "UTF-8") }.getOrDefault(wrapped)
            }
        }

        val finalHost = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull().orEmpty()
        return if (finalHost in VALID_HOSTS || finalHost.endsWith(".facebook.com")) url else null
    }
}
