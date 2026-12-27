package org.fossify.musicplayer.helpers

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils

/**
 * Lightweight, zero-overhead layered glass surface drawable featuring translucent depth tinting,
 * shared tiled 64x64 micro-grain noise, subtle inner top glow, and a crisp 1px directional
 * top-left specular bevel border. Safe to apply across hundreds of list rows, cards, and inputs.
 */
class GlassSurfaceDrawable(
    private val cornerRadiusPx: Float,
    private val fillColor: Int,
    private val borderStartColor: Int,
    private val borderEndColor: Int,
    private val strokeWidthPx: Float,
    private val innerGlowAlpha: Int,
    private val accentRimColor: Int = Color.TRANSPARENT
) : Drawable() {

    companion object {
        private const val INNER_GLOW_HEIGHT_RATIO = 0.45f
        private const val HALF = 0.5f
        private const val QUARTER = 0.25f
        private const val FULL_ALPHA = 255
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LiquidGlassOpticalRenderer.getGrainShader()
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokeWidthPx
    }
    private val drawRect = RectF()
    private val borderRect = RectF()

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val inset = strokeWidthPx * HALF
        drawRect.set(bounds)
        borderRect.set(
            bounds.left + inset,
            bounds.top + inset,
            bounds.right - inset,
            bounds.bottom - inset
        )
        if (bounds.height() > 0) {
            glowPaint.shader = LinearGradient(
                bounds.left.toFloat(),
                bounds.top.toFloat(),
                bounds.left.toFloat(),
                bounds.top + bounds.height() * INNER_GLOW_HEIGHT_RATIO,
                ColorUtils.setAlphaComponent(Color.WHITE, innerGlowAlpha),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        if (bounds.width() > 0 && bounds.height() > 0) {
            val midColor = if (accentRimColor != Color.TRANSPARENT) {
                accentRimColor
            } else {
                ColorUtils.blendARGB(borderStartColor, borderEndColor, QUARTER)
            }
            borderPaint.shader = LinearGradient(
                bounds.left.toFloat(),
                bounds.top.toFloat(),
                bounds.right.toFloat(),
                bounds.bottom.toFloat(),
                intArrayOf(borderStartColor, midColor, borderEndColor),
                null,
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun draw(canvas: Canvas) {
        val maxR = minOf(drawRect.width(), drawRect.height()) * HALF
        val radius = cornerRadiusPx.coerceIn(0f, maxR)
        canvas.drawRoundRect(drawRect, radius, radius, fillPaint)
        if (innerGlowAlpha > 0) {
            canvas.drawRoundRect(drawRect, radius, radius, glowPaint)
        }
        canvas.drawRoundRect(drawRect, radius, radius, grainPaint)
        val br = (radius - strokeWidthPx * HALF).coerceAtLeast(0f)
        canvas.drawRoundRect(borderRect, br, br, borderPaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = (Color.alpha(fillColor) * alpha) / FULL_ALPHA
        grainPaint.alpha = alpha
        borderPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
