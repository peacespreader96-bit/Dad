package com.peacespreader.amjad

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import kotlin.math.abs

class SonuAccessibilityService : AccessibilityService() {

    private lateinit var wm: WindowManager
    private var bubbleView: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private var inFacebook = false

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshBubbleLabel()
            if (DownloadTracker.activeCount() == 0) {
                handler.postDelayed({ refreshBubbleLabel() }, 2500L)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val filter = IntentFilter(DownloadService.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(stateReceiver, filter)
        }
        setupBubble()
    }

    private fun setupBubble() {
        if (bubbleView != null) return
        val density = resources.displayMetrics.density
        val size = (44 * density).toInt()

        val circle = TextView(this).apply {
            text = "⬇\nSONU"
            gravity = Gravity.CENTER
            includeFontPadding = false
            setLineSpacing(0f, 0.85f)
            setTextColor(Color.parseColor("#10131C"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            paint.isFakeBoldText = true
            setPadding(0, 0, 0, 0)
            setBackgroundResource(R.drawable.bg_floating_bubble)
            elevation = 10f
            visibility = View.GONE
        }

        val lp = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (12 * density).toInt()
            y = (260 * density).toInt()
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        circle.setOnTouchListener { _, event ->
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
                    runCatching { wm.updateViewLayout(circle, lp) }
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

        bubbleView = circle
        runCatching { wm.addView(circle, lp) }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString()?.lowercase() ?: return
        if (shouldIgnorePackage(pkg)) return

        inFacebook = isFacebookPackage(pkg)
        val shouldShow = inFacebook && Prefs.isFloatingEnabled(this)
        handler.post {
            bubbleView?.let { v ->
                val target = if (shouldShow) View.VISIBLE else View.GONE
                if (v.visibility != target) v.visibility = target
            }
            refreshBubbleLabel()
        }
    }

    override fun onInterrupt() {}

    private fun refreshBubbleLabel() {
        val v = bubbleView ?: return
        val count = DownloadTracker.activeCount()
        val recentMs = System.currentTimeMillis() - DownloadTracker.lastEventTime

        when {
            count > 0 -> {
                v.text = "⏳\n$count"
                v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                v.setTextColor(Color.parseColor("#10131C"))
                v.setBackgroundResource(R.drawable.bg_floating_bubble)
            }
            recentMs < 2400L && DownloadTracker.lastEventType == "saved" -> {
                v.text = "✓"
                v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                v.setTextColor(Color.WHITE)
                v.setBackgroundResource(R.drawable.bg_floating_success)
            }
            recentMs < 2400L && DownloadTracker.lastEventType == "failed" -> {
                v.text = "✕"
                v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                v.setTextColor(Color.WHITE)
                v.setBackgroundResource(R.drawable.bg_floating_fail)
            }
            else -> {
                v.text = "⬇\nSONU"
                v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                v.setTextColor(Color.parseColor("#10131C"))
                v.setBackgroundResource(R.drawable.bg_floating_bubble)
            }
        }
    }

    private fun shouldIgnorePackage(p: String): Boolean {
        return p == packageName ||
            p == "com.android.systemui" ||
            p == "android" ||
            p.contains("inputmethod") ||
            p.contains("keyboard") ||
            p.contains("honeyboard") ||
            p.contains("gboard")
    }

    private fun isFacebookPackage(p: String): Boolean {
        return p == "com.facebook.katana" ||
            p == "com.facebook.lite" ||
            p.startsWith("com.facebook.katana") ||
            p.startsWith("com.facebook.lite") ||
            p == "com.facebook.wakizashi"
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(stateReceiver) }
        handler.removeCallbacksAndMessages(null)
        bubbleView?.let { runCatching { wm.removeView(it) } }
        bubbleView = null
        super.onDestroy()
    }
}
