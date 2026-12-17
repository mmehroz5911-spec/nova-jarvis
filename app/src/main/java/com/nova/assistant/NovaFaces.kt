package com.nova.assistant

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.sin

data class ThemePalette(val name: String, val bg: Int, val primary: Int, val secondary: Int)

object NovaThemes {
    val list = listOf(
        ThemePalette("Cyber NOVA (Cyan & Pink)", Color.parseColor("#0A0A1A"), Color.parseColor("#00F5FF"), Color.parseColor("#FF2EC4")),
        ThemePalette("Iron JARVIS (Gold & Red)", Color.parseColor("#120905"), Color.parseColor("#FFB300"), Color.parseColor("#FF3D00")),
        ThemePalette("Royal Neon (Purple & Mint)", Color.parseColor("#0E061A"), Color.parseColor("#B967FF"), Color.parseColor("#05FFA1")),
        ThemePalette("Matrix Hacker (Green & Cyan)", Color.parseColor("#041208"), Color.parseColor("#00FF66"), Color.parseColor("#00E5FF")),
        ThemePalette("Pink Glow (Hot Pink & Ice)", Color.parseColor("#1A0714"), Color.parseColor("#FF4DD2"), Color.parseColor("#7DF9FF")),
        ThemePalette("Electric Ice (Blue & Violet)", Color.parseColor("#050E1C"), Color.parseColor("#38BDF8"), Color.parseColor("#A855F7"))
    )
}

class OrbView(context: Context) : View(context) {
    var color: Int = Color.parseColor("#00F5FF")
        set(value) {
            field = value
            invalidate()
        }
    var busy: Boolean = false
    private var phase = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2400
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!anim.isStarted) anim.start()
    }

    override fun onDetachedFromWindow() {
        anim.cancel()
        super.onDetachedFromWindow()
    }

    private fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a shl 24)

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val base = minOf(width, height) / 2f
        val speed = if (busy) 2.5f else 1f
        val pulse = 1f + 0.06f * speed * sin(phase * 2f * Math.PI.toFloat())
        paint.shader = RadialGradient(
            cx, cy, base * pulse,
            intArrayOf(withAlpha(color, 230), withAlpha(color, 90), Color.TRANSPARENT),
            floatArrayOf(0.2f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, base * pulse, paint)
        paint.shader = RadialGradient(
            cx - base * 0.1f, cy - base * 0.1f, base * 0.4f,
            intArrayOf(Color.WHITE, color),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, base * 0.38f, paint)
    }
}

class HumanFaceView(context: Context) : View(context) {
    var primaryColor: Int = Color.parseColor("#00F5FF")
        set(value) { field = value; invalidate() }
    var secondaryColor: Int = Color.parseColor("#FF2EC4")
        set(value) { field = value; invalidate() }
    var isFemale: Boolean = true
        set(value) { field = value; invalidate() }
    var speaking: Boolean = false
    var listening: Boolean = false
    var mood: String = "shaant"
        set(value) { field = value; invalidate() }

    private var phase = 0f
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()
    private val rect = RectF()

    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 3200
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!anim.isStarted) anim.start()
    }

    override fun onDetachedFromWindow() {
        anim.cancel()
        super.onDetachedFromWindow()
    }

    private fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a shl 24)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val r = minOf(w, h) * 0.42f
        val activeColor = if (listening) secondaryColor else primaryColor
        val wave = sin(phase * 2f * Math.PI.toFloat())
        val fastWave = abs(sin(phase * 14f * Math.PI.toFloat()))

        // Ambient Aura Glow
        val glowR = r * (1.25f + (if (speaking || listening) 0.12f * fastWave else 0.04f * wave))
        fillPaint.shader = RadialGradient(
            cx, cy, glowR,
            intArrayOf(withAlpha(activeColor, if (speaking || listening) 120 else 65), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, glowR, fillPaint)
        fillPaint.shader = null

        // Outer Claude-style Energy Rings
        strokePaint.color = withAlpha(activeColor, 160)
        strokePaint.strokeWidth = r * 0.025f
        canvas.drawCircle(cx, cy, r * (1.06f + if (speaking) 0.05f * fastWave else 0.02f * wave), strokePaint)
        strokePaint.color = withAlpha(secondaryColor, 95)
        strokePaint.strokeWidth = r * 0.015f
        rect.set(cx - r * 1.15f, cy - r * 1.15f, cx + r * 1.15f, cy + r * 1.15f)
        canvas.drawArc(rect, phase * 360f, 110f, false, strokePaint)
        canvas.drawArc(rect, phase * 360f + 180f, 110f, false, strokePaint)

        // Hair / Head Silhouette
        fillPaint.color = withAlpha(activeColor, 38)
        if (isFemale) {
            canvas.drawCircle(cx, cy - r * 0.08f, r * 0.88f, fillPaint)
            rect.set(cx - r * 0.84f, cy - r * 0.25f, cx + r * 0.84f, cy + r * 0.92f)
            canvas.drawRoundRect(rect, r * 0.45f, r * 0.45f, fillPaint)
        }

        // Face Shape
        val faceW = if (isFemale) r * 0.64f else r * 0.68f
        val faceH = r * 0.78f
        fillPaint.color = Color.parseColor("#111428")
        rect.set(cx - faceW, cy - faceH * 0.92f, cx + faceW, cy + faceH * 0.92f)
        canvas.drawOval(rect, fillPaint)

        strokePaint.color = activeColor
        strokePaint.strokeWidth = r * 0.032f
        canvas.drawOval(rect, strokePaint)

        // Blinking Eyes
        val blink = if (phase > 0.92f) abs(phase - 0.96f) / 0.04f else 1f
        val eyeY = cy - r * 0.14f
        val eyeDx = faceW * 0.42f
        val eyeR = r * 0.11f
        val eyeH = (eyeR * 0.85f * blink).coerceAtLeast(r * 0.015f)

        // Eyebrows based on mood
        strokePaint.color = activeColor
        strokePaint.strokeWidth = r * 0.028f
        strokePaint.strokeCap = Paint.Cap.ROUND
        val browLift = when (mood) {
            "khush", "josh" -> -r * 0.04f
            "udaas", "pareshan" -> r * 0.03f
            else -> 0f
        }
        canvas.drawLine(cx - eyeDx - eyeR, eyeY - eyeR * 1.4f + browLift, cx - eyeDx + eyeR, eyeY - eyeR * 1.6f, strokePaint)
        canvas.drawLine(cx + eyeDx - eyeR, eyeY - eyeR * 1.6f, cx + eyeDx + eyeR, eyeY - eyeR * 1.4f + browLift, strokePaint)

        // Draw Eyes + Pupils
        fillPaint.color = activeColor
        rect.set(cx - eyeDx - eyeR, eyeY - eyeH, cx - eyeDx + eyeR, eyeY + eyeH)
        canvas.drawOval(rect, fillPaint)
        rect.set(cx + eyeDx - eyeR, eyeY - eyeH, cx + eyeDx + eyeR, eyeY + eyeH)
        canvas.drawOval(rect, fillPaint)

        if (blink > 0.4f) {
            fillPaint.color = Color.WHITE
            canvas.drawCircle(cx - eyeDx + wave * r * 0.015f, eyeY, eyeR * 0.36f, fillPaint)
            canvas.drawCircle(cx + eyeDx + wave * r * 0.015f, eyeY, eyeR * 0.36f, fillPaint)
        }

        // Nose subtle highlight
        strokePaint.color = withAlpha(activeColor, 130)
        strokePaint.strokeWidth = r * 0.02f
        canvas.drawLine(cx, cy - r * 0.02f, cx - r * 0.03f, cy + r * 0.16f, strokePaint)

        // Expressive / Lip-sync Mouth
        val mouthY = cy + r * 0.36f
        val mouthW = r * 0.25f
        if (speaking) {
            val open = r * (0.04f + 0.11f * fastWave)
            fillPaint.color = secondaryColor
            rect.set(cx - mouthW, mouthY - open, cx + mouthW, mouthY + open)
            canvas.drawOval(rect, fillPaint)
            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = r * 0.02f
            canvas.drawOval(rect, strokePaint)
        } else {
            strokePaint.color = secondaryColor
            strokePaint.strokeWidth = r * 0.04f
            path.reset()
            val curve = when (mood) {
                "khush", "josh" -> r * 0.12f
                "udaas", "pareshan" -> -r * 0.06f
                else -> r * 0.05f
            }
            path.moveTo(cx - mouthW, mouthY)
            path.quadTo(cx, mouthY + curve, cx + mouthW, mouthY)
            canvas.drawPath(path, strokePaint)
        }
    }
}
