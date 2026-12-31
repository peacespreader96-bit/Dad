package com.peacespreader.amjad

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.abs

class FloatingBubbleService : Service() {

    private lateinit var wm: WindowManager
    private var bubbleView: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private var lastKnownPkg: String = ""

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshBubbleLabel()
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            updateBubbleVisibility()
            refreshBubbleLabel()
            handler.postDelayed(this, 800L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val filter = IntentFilter(DownloadService.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(stateReceiver, filter)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        createChannel()
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        if (bubbleView == null) {
            setupBubble()
        }
        handler.removeCallbacks(pollRunnable)
        handler.post(pollRunnable)
        return START_STICKY
    }

    private fun setupBubble() {
        val density = resources.displayMetrics.density
        val padH = (16 * density).toInt()
        val padV = (11 * density).toInt()

        val pill = TextView(this).apply {
            text = "⬇ SONU"
            setTextColor(Color.parseColor("#10131C"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            paint.isFakeBoldText = true
            setPadding(padH, padV, padH, padV)
            setBackgroundResource(R.drawable.bg_floating_bubble)
            elevation = 12f
            visibility = View.GONE
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (16 * density).toInt()
            y = (280 * density).toInt()
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        pill.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = lp.x
                    initialY = lp.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (touchX - event.rawX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    lp.x = initialX + dx
                    lp.y = initialY + dy
                    wm.updateViewLayout(pill, lp)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val trigger = Intent(this, ShareReceiverActivity::class.java).apply {
                            action = ShareReceiverActivity.ACTION_FROM_BUBBLE
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(trigger)
                    }
                    true
                }
                else -> false
            }
        }

        bubbleView = pill
        wm.addView(pill, lp)
    }

    private fun refreshBubbleLabel() {
        val v = bubbleView ?: return
        val count = DownloadTracker.activeCount()
        val recentMs = System.currentTimeMillis() - DownloadTracker.lastEventTime

        when {
            count > 0 -> {
                v.text = "⏳ SONU ($count)"
                v.setTextColor(Color.parseColor("#10131C"))
                v.setBackgroundResource(R.drawable.bg_floating_bubble)
            }
            recentMs < 2400L && DownloadTracker.lastEventType == "saved" -> {
                v.text = "✓ Saved"
                v.setTextColor(Color.WHITE)
                v.setBackgroundResource(R.drawable.bg_floating_success)
            }
            recentMs < 2400L && DownloadTracker.lastEventType == "failed" -> {
                v.text = "✕ Failed"
                v.setTextColor(Color.WHITE)
                v.setBackgroundResource(R.drawable.bg_floating_fail)
            }
            else -> {
                v.text = "⬇ SONU"
                v.setTextColor(Color.parseColor("#10131C"))
                v.setBackgroundResource(R.drawable.bg_floating_bubble)
            }
        }
    }

    private fun shouldIgnorePackage(pkg: String): Boolean {
        val p = pkg.lowercase()
        return p == packageName ||
            p == "com.android.systemui" ||
            p == "android" ||
            p.contains("inputmethod") ||
            p.contains("keyboard") ||
            p.contains("gboard")
    }

    private fun isFacebookPackage(pkg: String): Boolean {
        val p = pkg.lowercase()
        return p == "com.facebook.katana" ||
            p == "com.facebook.lite" ||
            p.startsWith("com.facebook.katana") ||
            p.startsWith("com.facebook.lite") ||
            p == "com.facebook.wakizashi"
    }

    private fun updateBubbleVisibility() {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()

        var detected: String? = null
        runCatching {
            val events = usm.queryEvents(now - 60_000L, now)
            val ev = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(ev)
                @Suppress("DEPRECATION")
                val isForeground = ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                    ev.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
                val pkg = ev.packageName
                if (isForeground && !pkg.isNullOrBlank() && !shouldIgnorePackage(pkg)) {
                    detected = pkg
                }
            }
        }

        if (detected == null && lastKnownPkg.isBlank()) {
            runCatching {
                val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 600_000L, now)
                detected = stats
                    ?.filter { !it.packageName.isNullOrBlank() && !shouldIgnorePackage(it.packageName) }
                    ?.maxByOrNull { it.lastTimeUsed }
                    ?.packageName
            }
        }

        if (!detected.isNullOrBlank()) {
            lastKnownPkg = detected!!
        }

        val show = isFacebookPackage(lastKnownPkg)
        bubbleView?.let { v ->
            val target = if (show) View.VISIBLE else View.GONE
            if (v.visibility != target) v.visibility = target
        }
    }

    private fun createChannel() {
        val ch = NotificationChannel(CHANNEL_ID, "SONU Floating Button", NotificationManager.IMPORTANCE_MIN)
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("SONU Ready")
            .setContentText("Shows only when Facebook is open")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(stateReceiver) }
        handler.removeCallbacks(pollRunnable)
        bubbleView?.let { runCatching { wm.removeView(it) } }
        bubbleView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "sonu_floating"
        private const val NOTIF_ID = 201

        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, FloatingBubbleService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, FloatingBubbleService::class.java))
        }
    }
}
