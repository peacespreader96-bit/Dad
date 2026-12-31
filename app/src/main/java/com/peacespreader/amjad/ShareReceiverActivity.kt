package com.peacespreader.amjad

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

class ShareReceiverActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (intent?.action == ACTION_FROM_BUBBLE) {
            window.decorView.postDelayed({
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clipText = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
                val url = LinkExtractor.extractFacebookUrl(clipText)
                if (url != null) {
                    handleUrlWithDuplicateCheck(url)
                } else {
                    Toast.makeText(this, "Copy a Facebook link first, or tap Share → AK", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }, 120)
            return
        }

        val url = LinkExtractor.fromIntent(intent)
        if (url != null) {
            handleUrlWithDuplicateCheck(url)
        } else {
            Toast.makeText(this, "No Facebook link found", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun handleUrlWithDuplicateCheck(url: String) {
        if (DownloadTracker.isUrlActive(url)) {
            Toast.makeText(this, "Already downloading this video!", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        if (Prefs.isAlreadyDownloaded(this, url)) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Already Saved")
                .setMessage("This video is already in your Gallery. Download it again?")
                .setPositiveButton("Download Again") { _, _ ->
                    DownloadService.start(this, url)
                    Toast.makeText(this, "SONU: Saving...", Toast.LENGTH_SHORT).show()
                    finish()
                }
                .setNegativeButton("Cancel") { _, _ -> finish() }
                .setOnCancelListener { finish() }
                .show()
        } else {
            DownloadService.start(this, url)
            Toast.makeText(this, "SONU: Saving...", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    companion object {
        const val ACTION_FROM_BUBBLE = "com.peacespreader.amjad.ACTION_FROM_BUBBLE"
    }
}
