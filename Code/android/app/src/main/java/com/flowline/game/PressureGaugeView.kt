package com.flowline.game

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Port of PressureGauge.tsx — brass bezel, pressure arc, animated needle and PSI readout. */
class PressureGaugeView(context: Context) : View(context) {

    private var percent = 0f
    private var targetPercent = 0f
    private var hasLeaks = false
    private var isWon = false

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG)
    private var animator: ValueAnimator? = null

    private val density = resources.displayMetrics.density

    init {
        p.style = Paint.Style.FILL
    }

    fun set(newPercent: Int, hasLeaks: Boolean, isWon: Boolean) {
        val clamped = newPercent.coerceIn(0, 100).toFloat()
        this.hasLeaks = hasLeaks
        this.isWon = isWon
        if (clamped == targetPercent && animator == null) {
            percent = clamped
            invalidate()
            return
        }
        targetPercent = clamped
        animator?.cancel()
        animator = ValueAnimator.ofFloat(percent, clamped).apply {
            duration = 280
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                this@PressureGaugeView.percent = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val h = height.toFloat()
        val scale = h / (72f * density)
        canvas.save()
        canvas.scale(scale, scale)

        val clamped = percent.coerceIn(0f, 100f)
        val angle = -125f + (clamped / 100f) * 250f
        val psi = Math.round(clamped * 1.2f)
        val accent = when {
            isWon -> 0xFF10B981.toInt()
            hasLeaks -> 0xFFF43F5E.toInt()
            else -> 0xFFF59E0B.toInt()
        }

        // bezel
        val brass = LinearGradient(
            10f, 10f, 78f, 74f,
            intArrayOf(0xFFFDE68A.toInt(), 0xFFD97706.toInt(), 0xFF78350F.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        p.shader = brass
        canvas.drawCircle(44f, 42f, 34f, p)
        p.shader = null
        p.color = 0xFF071221.toInt()
        canvas.drawCircle(44f, 42f, 32f, p)

        sp.shader = null
        sp.color = Color.argb(41, 148, 184, 224)
        sp.strokeWidth = 1f
        canvas.drawCircle(44f, 42f, 29f, sp)

        // arc geometry
        val rect = RectF(16f, 14f, 72f, 70f)
        val startAngle = 146.9f
        val sweep = 246.2f

        sp.color = Color.argb(56, 148, 163, 184)
        sp.strokeWidth = 4.5f
        sp.strokeCap = Paint.Cap.ROUND
        canvas.drawArc(rect, startAngle, sweep, false, sp)

        // active pressure arc (dash of 124 like the SVG's strokeDasharray)
        val offset = 124f - (124f * clamped / 100f)
        sp.color = accent
        sp.strokeWidth = 4.5f
        sp.pathEffect = android.graphics.DashPathEffect(floatArrayOf(124f, 200f), offset)
        canvas.drawArc(rect, startAngle, sweep, false, sp)
        sp.pathEffect = null

        // dial ticks
        sp.color = Color.argb(140, 226, 232, 240)
        sp.strokeWidth = 1.5f
        sp.strokeCap = Paint.Cap.BUTT
        for (deg in intArrayOf(-125, -75, -25, 25, 75, 125)) {
            canvas.save()
            canvas.rotate(deg.toFloat(), 44f, 42f)
            canvas.drawLine(44f, 17f, 44f, 21.5f, sp)
            canvas.restore()
        }

        // needle
        canvas.save()
        canvas.rotate(angle, 44f, 42f)
        sp.color = 0xFFFEF3C7.toInt()
        sp.strokeWidth = 2.4f
        sp.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(44f, 45f, 44f, 20f, sp)
        sp.color = accent
        sp.strokeWidth = 1.2f
        canvas.drawLine(44f, 42f, 44f, 24f, sp)
        canvas.restore()

        // center cap
        p.shader = brass
        canvas.drawCircle(44f, 42f, 4.5f, p)
        p.shader = null
        p.color = 0xFF071221.toInt()
        canvas.drawCircle(44f, 42f, 1.8f, p)

        // readout
        tp.typeface = Fonts.mono(context)
        tp.textAlign = Paint.Align.LEFT
        tp.color = 0xFFF1F5F9.toInt()
        tp.textSize = 22f
        canvas.drawText(psi.toString(), 100f, 44f, tp)
        tp.textSize = 11f
        tp.color = 0xFF94A3B8.toInt()
        canvas.drawText("PSI", 100f + tp.measureText(psi.toString()) * 0f + 6f + measureMono(psi.toString(), 22f), 44f, tp)
        tp.textSize = 11f
        tp.color = 0xFF94A3B8.toInt()
        val status = when {
            isWon -> "Sealed"
            hasLeaks -> "Pressure leak"
            clamped == 0f -> "Standby"
            else -> "${clamped.toInt()}% charged"
        }
        canvas.drawText(status, 100f, 62f, tp)

        canvas.restore()
    }

    private fun measureMono(text: String, size: Float): Float {
        val probe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Fonts.mono(context)
            textSize = size
        }
        return probe.measureText(text)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val wantedW = (240f * density).toInt()
        val wantedH = (72f * density).toInt()
        val w = if (View.MeasureSpec.getMode(widthMeasureSpec) == View.MeasureSpec.UNSPECIFIED) wantedW
        else View.MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, wantedH)
    }
}
