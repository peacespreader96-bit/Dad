package com.peacespreader.amjad

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.Activity
import android.app.AlertDialog
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Outline
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private val bgExecutor = Executors.newSingleThreadExecutor()

    private lateinit var etReelLink: EditText
    private lateinit var etApiUrl: EditText
    private lateinit var etApiKey: EditText
    private lateinit var tvApiStatus: TextView
    private lateinit var tvUpdateStatus: TextView
    private lateinit var swFloating: Switch
    private lateinit var btnPermOverlay: Button
    private lateinit var btnPermUsage: Button
    private lateinit var btnPermNotif: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        val contentColumn = findViewById<View>(R.id.contentColumn)
        ViewCompat.setOnApplyWindowInsetsListener(contentColumn) { v, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(v.paddingLeft, sys.top + 24, v.paddingRight, sys.bottom + 32)
            insets
        }

        etReelLink = findViewById(R.id.etReelLink)
        etApiUrl = findViewById(R.id.etApiUrl)
        etApiKey = findViewById(R.id.etApiKey)
        tvApiStatus = findViewById(R.id.tvApiStatus)
        tvUpdateStatus = findViewById(R.id.tvUpdateStatus)
        swFloating = findViewById(R.id.swFloating)
        btnPermOverlay = findViewById(R.id.btnPermOverlay)
        btnPermUsage = findViewById(R.id.btnPermUsage)
        btnPermNotif = findViewById(R.id.btnPermNotif)

        findViewById<TextView>(R.id.tvVersion).text = "AMJAD v${BuildConfig.VERSION_NAME}"
        etApiUrl.setText(Prefs.getApiBaseUrl(this))
        etApiKey.setText(Prefs.getApiKey(this))

        // Quick Paste & Download
        findViewById<Button>(R.id.btnDownloadNow).setOnClickListener {
            val url = LinkExtractor.extractFacebookUrl(etReelLink.text.toString())
            if (url == null) {
                Toast.makeText(this, "Paste a valid Facebook Reel link", Toast.LENGTH_SHORT).show()
            } else {
                DownloadService.start(this, url)
                etReelLink.text.clear()
                Toast.makeText(this, "Downloading Reel...", Toast.LENGTH_SHORT).show()
            }
        }

        // Save & Test API Server
        findViewById<Button>(R.id.btnSaveApi).setOnClickListener {
            val url = etApiUrl.text.toString().trim()
            val key = etApiKey.text.toString().trim()
            if (url.isBlank() || key.isBlank()) {
                tvApiStatus.text = "Please fill both Server URL and API Key."
                return@setOnClickListener
            }
            Prefs.saveApi(this, url, key)
            testServerConnection(Prefs.getApiBaseUrl(this))
        }

        // Permissions for Facebook-only Floating Bubble
        btnPermOverlay.setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }
        btnPermUsage.setOnClickListener {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        btnPermNotif.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
            }
        }

        swFloating.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                if (!Settings.canDrawOverlays(this)) {
                    swFloating.isChecked = false
                    Toast.makeText(this, "Grant Overlay permission first", Toast.LENGTH_SHORT).show()
                    btnPermOverlay.performClick()
                    return@setOnCheckedChangeListener
                }
                if (!hasUsageAccess()) {
                    swFloating.isChecked = false
                    Toast.makeText(this, "Grant Usage Access so bubble shows only in Facebook", Toast.LENGTH_LONG).show()
                    btnPermUsage.performClick()
                    return@setOnCheckedChangeListener
                }
                Prefs.setFloatingEnabled(this, true)
                FloatingBubbleService.start(this)
                Toast.makeText(this, "AMJAD bubble active for Facebook & FB Lite", Toast.LENGTH_SHORT).show()
            } else {
                Prefs.setFloatingEnabled(this, false)
                FloatingBubbleService.stop(this)
            }
        }

        findViewById<Button>(R.id.btnCheckUpdate).setOnClickListener {
            checkGitHubUpdate(silent = false)
        }

        runSonsGiftSplash()
        checkGitHubUpdate(silent = true)
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionBadges()
        val enabled = Prefs.isFloatingEnabled(this) && Settings.canDrawOverlays(this) && hasUsageAccess()
        swFloating.isChecked = enabled
        if (enabled) FloatingBubbleService.start(this)
    }

    private fun runSonsGiftSplash() {
        val overlay = findViewById<View>(R.id.splashOverlay)
        val sparkles = findViewById<SplashSparkleView>(R.id.splashSparkles)
        val card = findViewById<View>(R.id.splashCard)
        val avatar = findViewById<ImageView>(R.id.splashAvatar)

        avatar.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        avatar.clipToOutline = true

        card.alpha = 0f
        card.scaleX = 0.86f
        card.scaleY = 0.86f

        AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(card, View.ALPHA, 0f, 1f),
                ObjectAnimator.ofFloat(card, View.SCALE_X, 0.86f, 1f),
                ObjectAnimator.ofFloat(card, View.SCALE_Y, 0.86f, 1f)
            )
            duration = 850
            interpolator = DecelerateInterpolator()
            start()
        }

        val dismiss = Runnable {
            overlay.animate()
                .alpha(0f)
                .setDuration(480)
                .withEndAction {
                    sparkles.stop()
                    overlay.visibility = View.GONE
                }
                .start()
        }
        overlay.setOnClickListener {
            overlay.removeCallbacks(dismiss)
            dismiss.run()
        }
        overlay.postDelayed(dismiss, 2300)
    }

    private fun refreshPermissionBadges() {
        val hasOverlay = Settings.canDrawOverlays(this)
        val hasUsage = hasUsageAccess()
        val hasNotif = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        btnPermOverlay.text = if (hasOverlay) "✓ Overlay" else "Overlay"
        btnPermUsage.text = if (hasUsage) "✓ Usage" else "Usage Access"
        btnPermNotif.text = if (hasNotif) "✓ Alerts" else "Alerts"
    }

    private fun hasUsageAccess(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun testServerConnection(baseUrl: String) {
        tvApiStatus.text = "Testing $baseUrl/health ..."
        bgExecutor.execute {
            val ok = try {
                val conn = (URL("$baseUrl/health").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 8_000
                }
                val code = conn.responseCode
                conn.disconnect()
                code == 200
            } catch (_: Exception) {
                false
            }
            runOnUiThread {
                tvApiStatus.text = if (ok) {
                    "✓ Saved & Connected! Ready to save Reels."
                } else {
                    "Saved, but server did not respond on /health."
                }
            }
        }
    }

    private fun checkGitHubUpdate(silent: Boolean) {
        if (!silent) tvUpdateStatus.text = "Checking GitHub releases..."
        bgExecutor.execute {
            val release = runCatching { GitHubUpdater.checkForUpdate(BuildConfig.VERSION_NAME) }.getOrNull()
            runOnUiThread {
                if (release != null) {
                    tvUpdateStatus.text = "Update v${release.versionName} available!"
                    showUpdateDialog(release)
                } else if (!silent) {
                    tvUpdateStatus.text = "You are on the latest version (v${BuildConfig.VERSION_NAME})."
                }
            }
        }
    }

    private fun showUpdateDialog(release: ReleaseInfo) {
        if (isFinishing) return
        AlertDialog.Builder(this)
            .setTitle("AMJAD Update v${release.versionName}")
            .setMessage(release.notes.ifBlank { "A new version of AMJAD is ready to install." })
            .setPositiveButton("Download & Install") { _, _ ->
                tvUpdateStatus.text = "Downloading update..."
                bgExecutor.execute {
                    try {
                        GitHubUpdater.downloadAndInstall(this, release.apkUrl) { pct ->
                            runOnUiThread { tvUpdateStatus.text = "Downloading update: $pct%" }
                        }
                    } catch (e: Exception) {
                        runOnUiThread { tvUpdateStatus.text = "Update failed: ${e.message}" }
                    }
                }
            }
            .setNegativeButton("Later", null)
            .show()
    }
}
