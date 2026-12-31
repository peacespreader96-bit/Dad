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
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.text.format.DateUtils
import android.view.Gravity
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
    private lateinit var cardActiveDownloads: View
    private lateinit var tvActiveHeader: TextView
    private lateinit var activeDownloadsContainer: LinearLayout
    private lateinit var cardRecentHistory: View
    private lateinit var recentHistoryContainer: LinearLayout
    private lateinit var cardSetupPermissions: View
    private lateinit var swFloatingMain: Switch
    private lateinit var swFloatingDrawer: Switch
    private lateinit var btnPermOverlay: Button
    private lateinit var btnPermUsage: Button
    private lateinit var btnPermNotif: Button
    private lateinit var drawerScrim: View
    private lateinit var drawerPanel: View

    private var updatingSwitch = false

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshAllLiveViews()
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
            v.setPadding(v.paddingLeft, sys.top + 8, v.paddingRight, sys.bottom + 8)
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
        cardActiveDownloads = findViewById(R.id.cardActiveDownloads)
        tvActiveHeader = findViewById(R.id.tvActiveHeader)
        activeDownloadsContainer = findViewById(R.id.activeDownloadsContainer)
        cardRecentHistory = findViewById(R.id.cardRecentHistory)
        recentHistoryContainer = findViewById(R.id.recentHistoryContainer)
        cardSetupPermissions = findViewById(R.id.cardSetupPermissions)
        swFloatingMain = findViewById(R.id.swFloatingMain)
        swFloatingDrawer = findViewById(R.id.swFloatingDrawer)
        btnPermOverlay = findViewById(R.id.btnPermOverlay)
        btnPermUsage = findViewById(R.id.btnPermUsage)
        btnPermNotif = findViewById(R.id.btnPermNotif)
        drawerScrim = findViewById(R.id.drawerScrim)
        drawerPanel = findViewById(R.id.drawerPanel)

        findViewById<TextView>(R.id.tvVersion).text = "AK v${BuildConfig.VERSION_NAME}"
        etApiUrl.setText(Prefs.getApiBaseUrl(this))
        etApiKey.setText(Prefs.getApiKey(this))

        // Slide-out sidebar
        findViewById<View>(R.id.btnOpenDrawer).setOnClickListener { openDrawer() }
        findViewById<View>(R.id.btnCloseDrawer).setOnClickListener { closeDrawer() }
        drawerScrim.setOnClickListener { closeDrawer() }

        // Developer Instagram footer tap
        findViewById<View>(R.id.devFooter).setOnClickListener {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://instagram.com/ans_afroz_khan")))
            }
        }

        // Big Paste & Save button (with duplicate check)
        findViewById<Button>(R.id.btnDownloadNow).setOnClickListener {
            val url = LinkExtractor.extractFacebookUrl(etReelLink.text.toString())
            if (url == null) {
                Toast.makeText(this, "Paste a valid link first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            startWithDuplicateCheck(url)
            etReelLink.text.clear()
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

        // Reset stats & history
        findViewById<Button>(R.id.btnResetStats).setOnClickListener {
            Prefs.resetAllStats(this)
            refreshAllLiveViews()
            Toast.makeText(this, "Stats & history cleared", Toast.LENGTH_SHORT).show()
        }

        // Permissions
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

        refreshAllLiveViews()
        runSonsGiftSplash()
        checkGitHubUpdate(silent = true)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(DownloadService.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(stateReceiver, filter)
        }
    }

    override fun onStop() {
        runCatching { unregisterReceiver(stateReceiver) }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshAllLiveViews()
        refreshPermissionsAndVisibility()
    }

    private fun startWithDuplicateCheck(url: String) {
        if (DownloadTracker.isUrlActive(url)) {
            Toast.makeText(this, "Already downloading this video!", Toast.LENGTH_SHORT).show()
            return
        }
        if (Prefs.isAlreadyDownloaded(this, url)) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Already Saved")
                .setMessage("This video is already in your Gallery. Download it again?")
                .setPositiveButton("Download Again") { _, _ ->
                    DownloadService.start(this, url)
                    Toast.makeText(this, "Saving...", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancel", null)
                .show()
        } else {
            DownloadService.start(this, url)
            Toast.makeText(this, "Saving...", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshAllLiveViews() {
        tvSavedCount.text = Prefs.getSavedCount(this).toString()
        tvFailedCount.text = Prefs.getFailedCount(this).toString()
        renderActiveDownloads()
        renderRecentHistory()
    }

    private fun renderActiveDownloads() {
        val list = DownloadTracker.activeList()
        if (list.isEmpty()) {
            cardActiveDownloads.visibility = View.GONE
            return
        }
        cardActiveDownloads.visibility = View.VISIBLE
        tvActiveHeader.text = "⏳ Downloading Now (${list.size})"
        activeDownloadsContainer.removeAllViews()

        val dp = resources.displayMetrics.density
        for (task in list) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_history_row)
                setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (12 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * dp).toInt() }
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val tvTitle = TextView(this).apply {
                text = task.label
                setTextColor(Color.WHITE)
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvStat = TextView(this).apply {
                text = task.status
                setTextColor(Color.parseColor("#F8DE86"))
                textSize = 12f
            }
            topRow.addView(tvTitle)
            topRow.addView(tvStat)

            val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (10 * dp).toInt()
                ).apply { topMargin = (8 * dp).toInt() }
                progressTintList = ColorStateList.valueOf(Color.parseColor("#F8DE86"))
                indeterminateTintList = ColorStateList.valueOf(Color.parseColor("#F8DE86"))
                if (task.progress in 0..100) {
                    isIndeterminate = false
                    max = 100
                    progress = task.progress
                } else {
                    isIndeterminate = true
                }
            }

            row.addView(topRow)
            row.addView(pb)
            activeDownloadsContainer.addView(row)
        }
    }

    private fun renderRecentHistory() {
        val history = Prefs.getHistory(this)
        if (history.isEmpty()) {
            cardRecentHistory.visibility = View.GONE
            return
        }
        cardRecentHistory.visibility = View.VISIBLE
        recentHistoryContainer.removeAllViews()

        val dp = resources.displayMetrics.density
        for (item in history.take(5)) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_history_row)
                setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * dp).toInt() }
            }

            val icon = TextView(this).apply {
                text = if (item.success) "✓" else "✕"
                setTextColor(if (item.success) Color.parseColor("#4ADE80") else Color.parseColor("#F87171"))
                textSize = 18f
                paint.isFakeBoldText = true
                setPadding(0, 0, (12 * dp).toInt(), 0)
            }

            val infoCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val relTime = if (item.timestamp > 0) {
                DateUtils.getRelativeTimeSpanString(item.timestamp, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
            } else ""

            infoCol.addView(TextView(this).apply {
                text = item.title
                setTextColor(Color.WHITE)
                textSize = 13f
                maxLines = 1
            })
            infoCol.addView(TextView(this).apply {
                text = if (relTime.isNotBlank()) "${item.detail} • $relTime" else item.detail
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 11f
                maxLines = 1
            })

            row.addView(icon)
            row.addView(infoCol)

            if (!item.success && item.url.isNotBlank()) {
                val retryBtn = Button(this).apply {
                    text = "Retry"
                    isAllCaps = false
                    setTextColor(Color.parseColor("#F8DE86"))
                    textSize = 11f
                    setBackgroundResource(R.drawable.bg_pill_outline)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        (34 * dp).toInt()
                    ).apply { leftMargin = (8 * dp).toInt() }
                    setPadding((12 * dp).toInt(), 0, (12 * dp).toInt(), 0)
                    setOnClickListener {
                        DownloadService.start(this@MainActivity, item.url)
                        Toast.makeText(this@MainActivity, "Retrying...", Toast.LENGTH_SHORT).show()
                    }
                }
                row.addView(retryBtn)
            }

            recentHistoryContainer.addView(row)
        }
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
            .setTitle("AK Update v${release.versionName}")
            .setMessage(release.notes.ifBlank { "A new version of AK is ready." })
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
