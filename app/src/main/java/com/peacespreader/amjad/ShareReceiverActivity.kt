package com.peacespreader.amjad

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

class ShareReceiverActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (intent?.action == ACTION_FROM_BUBBLE) {
            // Wait for brief transparent window focus so Android 10+ allows reading clipboard
            window.decorView.postDelayed({
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clipText = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
                val url = LinkExtractor.extractFacebookUrl(clipText)
                if (url != null) {
                    DownloadService.start(this, url)
                    Toast.makeText(this, "AMJAD: Saving Reel...", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        this,
                        "Copy Reel link first, or tap Share → AMJAD",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                finish()
            }, 120)
            return
        }

        val url = LinkExtractor.fromIntent(intent)
        if (url != null) {
            DownloadService.start(this, url)
            Toast.makeText(this, "AMJAD: Saving Reel...", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "No Facebook Reel link found", Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    companion object {
        const val ACTION_FROM_BUBBLE = "com.peacespreader.amjad.ACTION_FROM_BUBBLE"
    }
}
