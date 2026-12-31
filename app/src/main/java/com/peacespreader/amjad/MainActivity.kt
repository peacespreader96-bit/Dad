package com.peacespreader.amjad

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.Activity
import android.app.AlertDialog
import android.app.AppOpsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
    private lateinit var tvSavedCount: TextView
    private lateinit var tvFailedCount: TextView
    private lateinit var cardSetupPermissions: View
    private lateinit var swFloatingMain: Switch
    private lateinit var swFloatingDrawer: Switch
    private lateinit var btnPermOverlay: Button
    private lateinit var btnPermUsage: Button
    private lateinit var btnPermNotif: Button
    private lateinit var drawerScrim: View
    private lateinit var drawerPanel: View

    private var updatingSwitch = false

    private val statsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshStats()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        val mainContent = findViewById<View>(R.id.mainContent)
        val drawerContent = findViewById<View>(R.id.drawerContent)
        ViewCompat.setOnApplyWindowInsetsListener(mainContent) { v, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(v.paddingLeft, sys.top + 8, v.paddingRight, sys.bottom + 12)
            drawerContent.setPadding(
                drawerContent.paddingLeft, sys.top + 24,
                drawerContent.paddingRight, sys.bottom + 24
            )
            insets
        }

        etReelLink = findViewById(R.id.etReelLink)
        etApiUrl = findViewById(R.id.etApiUrl)
        etApiKey = findViewById(R.id.etApiKey)
        tvApiStatus = findViewById(R.id.tvApiStatus)
        tvUpdateStatus = findViewById(R.id.tvUpdateStatus)
        tvSavedCount = findViewById(R.id.tvSavedCount)
        tvFailedCount = findViewById(R.id.tvFailedCount)
        cardSetupPermissions = findViewById(R.id.cardSetupPermissions)
        swFloatingMain = findViewById(R.id.swFloatingMain)
        swFloatingDrawer = findViewById(R.id.swFloatingDrawer)
        btnPermOverlay = findViewById(R.id.btnPermOverlay)
        btnPermUsage = findViewById(R.id.btnPermUsage)
        btnPermNotif = findViewById(R.id.btnPermNotif)
        drawerScrim = findViewById(R.id.drawerScrim)
        drawerPanel = findViewById(R.id.drawerPanel)

        findViewById<TextView>(R.id.tvVersion).text = "AMJAD v${BuildConfig.VERSION_NAME}"
        etApiUrl.setText(Prefs.getApiBaseUrl(this))
        etApiKey.setText(Prefs.getApiKey(this))

        // Slide-out sidebar controls
        findViewById<View>(R.id.btnOpenDrawer).setOnClickListener { openDrawer() }
        findViewById<View>(R.id.btnCloseDrawer).setOnClickListener { closeDrawer() }
        drawerScrim.setOnClickListener { closeDrawer() }

        // Big Paste & Save button
        findViewById<Button>(R.id.btnDownloadNow).setOnClickListener {
            val url = LinkExtractor.extractFacebookUrl(etReelLink.text.toString())
            if (url == null) {
                Toast.makeText(this, "Paste a valid link first", Toast.LENGTH_SHORT).show()
            } else {
                DownloadService.start(this, url)
                etReelLink.text.clear()
                Toast.makeText(this, "Saving...", Toast.LENGTH_SHORT).show()
            }
        }

        // API Setup inside sidebar
        findViewById<Button>(R.id.btnSaveApi).setOnClickListener {
            val url = etApiUrl.text.toString().trim()
            val key = etApiKey.text.toString().trim()
            if (url.isBlank() || key.isBlank()) {
                tvApiStatus.text = "Fill both Server URL and API Key."
                return@setOnClickListener
            }
            Prefs.saveApi(this, url, key)
            testServerConnection(Prefs.getApiBaseUrl(this))
        }

        // Reset stats inside sidebar
        findViewById<Button>(R.id.btnResetStats).setOnClickListener {
            Prefs.resetStats(this)
            refreshStats()
            Toast.makeText(this, "Counts reset", Toast.LENGTH_SHORT).show()
        }

        // Permission buttons
        btnPermOverlay.setOnClickListener {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        btnPermUsage.setOnClickListener {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        btnPermNotif.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
            }
        }

        val toggleListener = CompoundButton.OnCheckedChangeListener { _, isChecked ->
            if (updatingSwitch) return@OnCheckedChangeListener
            handleFloatingToggle(isChecked)
        }
        swFloatingMain.setOnCheckedChangeListener(toggleListener)
        swFloatingDrawer.setOnCheckedChangeListener(toggleListener)

        findViewById<Button>(R.id.btnCheckUpdate).setOnClickListener {
            checkGitHubUpdate(silent = false)
        }

        refreshStats()
        runSonsGiftSplash()
        checkGitHubUpdate(silent = true)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(DownloadService.ACTION_STATS_UPDATED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(statsReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(statsReceiver, filter)
        }
    }

    override fun onStop() {
        runCatching { unregisterReceiver(statsReceiver) }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshStats()
        refreshPermissionsAndVisibility()
    }

    private fun handleFloatingToggle(isChecked: Boolean) {
        if (isChecked) {
            if (!Settings.canDrawOverlays(this)) {
                syncSwitches(false)
                Toast.makeText(this, "Grant Overlay permission first", Toast.LENGTH_SHORT).show()
                btnPermOverlay.performClick()
                return
            }
            if (!hasUsageAccess()) {
                syncSwitches(false)
                Toast.makeText(this, "Grant Usage Access first", Toast.LENGTH_SHORT).show()
                btnPermUsage.performClick()
                return
            }
            Prefs.setFloatingEnabled(this, true)
            FloatingBubbleService.start(this)
            Toast.makeText(this, "SONU button active for Facebook", Toast.LENGTH_SHORT).show()
        } else {
            Prefs.setFloatingEnabled(this, false)
            FloatingBubbleService.stop(this)
        }
        refreshPermissionsAndVisibility()
    }

    private fun syncSwitches(checked: Boolean) {
        updatingSwitch = true
        swFloatingMain.isChecked = checked
        swFloatingDrawer.isChecked = checked
        updatingSwitch = false
    }

    private fun refreshStats() {
        tvSavedCount.text = Prefs.getSavedCount(this).toString()
        tvFailedCount.text = Prefs.getFailedCount(this).toString()
    }

    private fun refreshPermissionsAndVisibility() {
        val hasOverlay = Settings.canDrawOverlays(this)
        val hasUsage = hasUsageAccess()
        val hasNotif = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        btnPermOverlay.text = if (hasOverlay) "✓ Overlay" else "Overlay"
        btnPermUsage.text = if (hasUsage) "✓ Usage" else "Usage"
        btnPermNotif.text = if (hasNotif) "✓ Alerts" else "Alerts"

        val floatingActive = Prefs.isFloatingEnabled(this) && hasOverlay && hasUsage
        syncSwitches(floatingActive)
        if (floatingActive) FloatingBubbleService.start(this)

        // Hide permissions card from main UI once all permissions are granted & SONU bubble is enabled
        val allDone = hasOverlay && hasUsage && hasNotif && floatingActive
        cardSetupPermissions.visibility = if (allDone) View.GONE else View.VISIBLE
    }

    private fun openDrawer() {
        drawerScrim.visibility = View.VISIBLE
        drawerScrim.alpha = 0f
        drawerScrim.animate().alpha(1f).setDuration(220).start()

        drawerPanel.visibility = View.VISIBLE
        drawerPanel.post {
            drawerPanel.translationX = -drawerPanel.width.toFloat()
            drawerPanel.animate()
                .translationX(0f)
                .setDuration(240)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private fun closeDrawer() {
        drawerScrim.animate().alpha(0f).setDuration(200)
            .withEndAction { drawerScrim.visibility = View.GONE }.start()
        drawerPanel.animate().translationX(-drawerPanel.width.toFloat()).setDuration(200)
            .withEndAction { drawerPanel.visibility = View.GONE }.start()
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
                .setDuration(450)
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
        overlay.postDelayed(dismiss, 2200)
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
                tvApiStatus.text = if (ok) "✓ Saved & Connected!" else "Saved, but /health did not respond."
            }
        }
    }

    private fun checkGitHubUpdate(silent: Boolean) {
        if (!silent) {
            tvUpdateStatus.visibility = View.VISIBLE
            tvUpdateStatus.text = "Checking for updates..."
        }
        bgExecutor.execute {
            val release = runCatching { GitHubUpdater.checkForUpdate(BuildConfig.VERSION_NAME) }.getOrNull()
            runOnUiThread {
                if (release != null) {
                    tvUpdateStatus.visibility = View.VISIBLE
                    tvUpdateStatus.text = "Update v${release.versionName} available!"
                    showUpdateDialog(release)
                } else if (!silent) {
                    tvUpdateStatus.visibility = View.VISIBLE
                    tvUpdateStatus.text = "Latest version installed (v${BuildConfig.VERSION_NAME})"
                }
            }
        }
    }

    private fun showUpdateDialog(release: ReleaseInfo) {
        if (isFinishing) return
        AlertDialog.Builder(this)
            .setTitle("AMJAD Update v${release.versionName}")
            .setMessage(release.notes.ifBlank { "A new version of AMJAD is ready." })
            .setPositiveButton("Download & Install") { _, _ ->
                tvUpdateStatus.visibility = View.VISIBLE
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
