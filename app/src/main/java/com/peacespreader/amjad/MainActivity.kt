package com.peacespreader.amjad

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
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
    private lateinit var swFloatingDrawer: Switch
    private lateinit var btnPermNotif: Button
    private lateinit var btnPermHelper: Button
    private lateinit var drawerScrim: View
    private lateinit var drawerPanel: View

    private var updatingSwitch = false
    private var notifAskedOnce = false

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
        swFloatingDrawer = findViewById(R.id.swFloatingDrawer)
        btnPermNotif = findViewById(R.id.btnPermNotif)
        btnPermHelper = findViewById(R.id.btnPermHelper)
        drawerScrim = findViewById(R.id.drawerScrim)
        drawerPanel = findViewById(R.id.drawerPanel)

        findViewById<TextView>(R.id.tvVersion).text = "AK v${BuildConfig.VERSION_NAME}"
        etApiUrl.setText(Prefs.getApiBaseUrl(this))
        etApiKey.setText(Prefs.getApiKey(this))

        findViewById<View>(R.id.btnOpenDrawer).setOnClickListener { openDrawer() }
        findViewById<View>(R.id.btnCloseDrawer).setOnClickListener { closeDrawer() }
        drawerScrim.setOnClickListener { closeDrawer() }

        findViewById<View>(R.id.devFooter).setOnClickListener {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://instagram.com/ans_afroz_khan")))
            }
        }

        findViewById<Button>(R.id.btnDownloadNow).setOnClickListener {
            val url = LinkExtractor.extractFacebookUrl(etReelLink.text.toString())
            if (url == null) {
                Toast.makeText(this, "Paste a valid link first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            startWithDuplicateCheck(url)
            etReelLink.text.clear()
        }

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

        findViewById<Button>(R.id.btnResetStats).setOnClickListener {
            Prefs.resetAllStats(this)
            refreshAllLiveViews()
            Toast.makeText(this, "Stats & history cleared", Toast.LENGTH_SHORT).show()
        }

        btnPermNotif.setOnClickListener { requestMandatoryNotifications(fromButton = true) }
        btnPermHelper.setOnClickListener {
            Toast.makeText(this, "Open Installed Apps → AK → Turn ON", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        swFloatingDrawer.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSwitch) return@setOnCheckedChangeListener
            if (isChecked && !isAccessibilityEnabled()) {
                syncDrawerSwitch(false)
                btnPermHelper.performClick()
                return@setOnCheckedChangeListener
            }
            Prefs.setFloatingEnabled(this, isChecked)
        }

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

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshPermissionsAndVisibility()
    }

    private fun hasNotificationsEnabled(): Boolean {
        val nm = getSystemService(NotificationManager::class.java)
        val channelOk = nm.areNotificationsEnabled()
        val runtimeOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return channelOk && runtimeOk
    }

    private fun isAccessibilityEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.contains("$packageName/${SonuAccessibilityService::class.java.name}") ||
            enabled.contains("$packageName/.SonuAccessibilityService")
    }

    private fun requestMandatoryNotifications(fromButton: Boolean) {
        if (hasNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            (!notifAskedOnce || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
        ) {
            notifAskedOnce = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        } else if (fromButton) {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            }
            startActivity(intent)
        }
    }

    private fun refreshPermissionsAndVisibility() {
        val hasNotif = hasNotificationsEnabled()
        val hasHelper = isAccessibilityEnabled()

        btnPermNotif.text = if (hasNotif) "✓ Notify" else "Notify"
        btnPermHelper.text = if (hasHelper) "✓ Helper" else "Enable Helper"

        syncDrawerSwitch(hasHelper && Prefs.isFloatingEnabled(this))
        cardSetupPermissions.visibility = if (hasNotif && hasHelper) View.GONE else View.VISIBLE
    }

    private fun syncDrawerSwitch(checked: Boolean) {
        updatingSwitch = true
        swFloatingDrawer.isChecked = checked
        updatingSwitch = false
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
                    if (!hasNotificationsEnabled()) {
                        requestMandatoryNotifications(fromButton = false)
                    }
                }
                .start()
        }
        overlay.setOnClickListener {
            overlay.removeCallbacks(dismiss)
            dismiss.run()
        }
        overlay.postDelayed(dismiss, 2200)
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
