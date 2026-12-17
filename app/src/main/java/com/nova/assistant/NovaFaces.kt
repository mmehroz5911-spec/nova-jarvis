package com.nova.assistant

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.sin

data class ThemePalette(
    val name: String,
    val bgTop: Int,
    val bgBot: Int,
    val cardBg: Int,
    val primary: Int,
    val secondary: Int
)

object NovaThemes {
    val list = listOf(
        ThemePalette("Claude & Google AI", Color.parseColor("#182042"), Color.parseColor("#252B57"), Color.parseColor("#2D3568"), Color.parseColor("#38BDF8"), Color.parseColor("#F59E0B")),
        ThemePalette("Google Gemini Glow", Color.parseColor("#15253E"), Color.parseColor("#1F3B63"), Color.parseColor("#274775"), Color.parseColor("#60A5FA"), Color.parseColor("#C084FC")),
        ThemePalette("Claude Warm Amber", Color.parseColor("#291F1B"), Color.parseColor("#3D2B24"), Color.parseColor("#4A352C"), Color.parseColor("#F4A261"), Color.parseColor("#E76F51")),
        ThemePalette("Royal Emerald AI", Color.parseColor("#122B26"), Color.parseColor("#1A423A"), Color.parseColor("#215248"), Color.parseColor("#34D399"), Color.parseColor("#FBBF24")),
        ThemePalette("Rose Neon Glow", Color.parseColor("#2B1730"), Color.parseColor("#45214D"), Color.parseColor("#54295E"), Color.parseColor("#F472B6"), Color.parseColor("#67E8F9")),
        ThemePalette("Iron JARVIS Gold", Color.parseColor("#26170E"), Color.parseColor("#3D2314"), Color.parseColor("#4D2D1A"), Color.parseColor("#FFB300"), Color.parseColor("#FF5252"))
    )
}

class OrbView(context: Context) : View(context) {
    var color: Int = Color.parseColor("#38BDF8")
        set(value) { field = value; invalidate() }
    var busy: Boolean = false
    private var phase = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2200
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (!anim.isStarted) anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
    private fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a shl 24)

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val base = minOf(width, height) / 2f
        val pulse = 1f + 0.06f * (if (busy) 2.5f else 1f) * sin(phase * 2f * Math.PI.toFloat())
        paint.shader = RadialGradient(cx, cy, base * pulse, intArrayOf(withAlpha(color, 230), withAlpha(color, 90), Color.TRANSPARENT), floatArrayOf(0.2f, 0.55f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, base * pulse, paint)
        paint.shader = RadialGradient(cx - base * 0.1f, cy - base * 0.1f, base * 0.4f, intArrayOf(Color.WHITE, color), null, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, base * 0.38f, paint)
    }
}

class ClaudeStageView(context: Context) : View(context) {
    var primaryColor: Int = Color.parseColor("#38BDF8")
        set(value) { field = value; invalidate() }
    var secondaryColor: Int = Color.parseColor("#F59E0B")
        set(value) { field = value; invalidate() }
    var avatarBitmap: Bitmap? = null
        set(value) { field = value; invalidate() }
    var speaking: Boolean = false
    var listening: Boolean = false
    var voiceLevel: Float = 0f
    var mood: String = "shaant"

    private var phase = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val clipPath = Path()
    private val rect = RectF()
    private val srcRect = Rect()

    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2800
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (!anim.isStarted) anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
    private fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a shl 24)

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = minOf(width, height) * 0.36f
        val active = if (listening) secondaryColor else primaryColor
        val energy = when {
            listening -> (0.25f + voiceLevel * 0.75f).coerceIn(0.2f, 1f)
            speaking -> 0.4f + 0.5f * abs(sin(phase * 12f * Math.PI.toFloat()))
            else -> 0.12f + 0.08f * sin(phase * 2f * Math.PI.toFloat())
        }

        // Cosmic Halo Glow
        val glowR = r * (1.38f + 0.25f * energy)
        paint.shader = RadialGradient(cx, cy, glowR, intArrayOf(withAlpha(active, (140 * energy + 55).toInt()), withAlpha(secondaryColor, 45), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, glowR, paint)
        paint.shader = null

        // Outer Claude Rotating Arcs & Voice Rings
        stroke.color = withAlpha(active, 190)
        stroke.strokeWidth = r * 0.032f
        canvas.drawCircle(cx, cy, r * (1.06f + 0.12f * energy), stroke)

        stroke.color = withAlpha(secondaryColor, 150)
        stroke.strokeWidth = r * 0.02f
        val arcR = r * (1.16f + 0.16f * energy)
        rect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
        canvas.drawArc(rect, phase * 360f, 100f, false, stroke)
        canvas.drawArc(rect, phase * 360f + 180f, 100f, false, stroke)

        val bmp = avatarBitmap
        if (bmp != null) {
            // Draw Uploaded Real Girl / PUBG Portrait inside glowing circular frame
            canvas.save()
            clipPath.reset()
            clipPath.addCircle(cx, cy, r * 0.96f, Path.Direction.CW)
            canvas.clipPath(clipPath)
            val size = minOf(bmp.width, bmp.height)
            val x0 = (bmp.width - size) / 2
            val y0 = (bmp.height - size) / 2
            srcRect.set(x0, y0, x0 + size, y0 + size)
            rect.set(cx - r * 0.96f, cy - r * 0.96f, cx + r * 0.96f, cy + r * 0.96f)
            canvas.drawBitmap(bmp, srcRect, rect, paint)
            canvas.restore()
            stroke.color = active
            stroke.strokeWidth = r * 0.035f
            canvas.drawCircle(cx, cy, r * 0.96f, stroke)
        } else {
            // Pure Claude / Google Gemini Animated Core + Sound Equalizer Bars
            paint.shader = RadialGradient(cx - r * 0.2f, cy - r * 0.2f, r * 1.1f, intArrayOf(Color.WHITE, active, withAlpha(secondaryColor, 220)), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, r * (0.85f + 0.08f * energy), paint)
            paint.shader = null

            // Equalizer Bars inside Core
            paint.color = Color.WHITE
            val barW = r * 0.09f
            val bars = 5
            for (i in 0 until bars) {
                val offset = (i - 2) * r * 0.22f
                val wave = abs(sin((phase * 10f + i * 0.7f) * Math.PI.toFloat()))
                val barH = r * (0.14f + 0.42f * energy * wave)
                rect.set(cx + offset - barW / 2, cy - barH, cx + offset + barW / 2, cy + barH)
                canvas.drawRoundRect(rect, barW / 2, barW / 2, paint)
            }
        }
    }
}

internal fun Context.loadAvatarBitmap(uriStr: String): Bitmap? {
    if (uriStr.isBlank()) return null
    return try {
        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
        contentResolver.openInputStream(Uri.parse(uriStr))?.use { BitmapFactory.decodeStream(it, null, opts) }
    } catch (_: Exception) {
        null
    }
}
