package com.peacespreader.amjad

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

class SplashSparkleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private data class Sparkle(var x: Float, var y: Float, val r: Float, val speed: Float, val phase: Float)

    private val sparkles = List(28) {
        Sparkle(
            x = Random.nextFloat(),
            y = Random.nextFloat(),
            r = 2.5f + Random.nextFloat() * 5.5f,
            speed = 0.0025f + Random.nextFloat() * 0.0045f,
            phase = Random.nextFloat() * 6.28f
        )
    }

    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var tick = 0f
    private var running = true

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            glowPaint.shader = RadialGradient(
                w * 0.5f, h * 0.42f, w * 0.65f,
                intArrayOf(Color.parseColor("#44F5D576"), Color.parseColor("#00090B12")),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glowPaint)

        tick += 0.08f
        for (s in sparkles) {
            s.y -= s.speed
            if (s.y < -0.05f) s.y = 1.05f
            val alpha = (90 + 150 * ((sin(tick + s.phase) + 1f) * 0.5f)).toInt().coerceIn(20, 240)
            particlePaint.color = Color.argb(alpha, 245, 213, 118)
            canvas.drawCircle(s.x * width, s.y * height, s.r, particlePaint)
        }
        if (running) postInvalidateOnAnimation()
    }

    fun stop() {
        running = false
    }
}
