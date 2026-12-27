package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.Choreographer
import android.view.View
import androidx.core.graphics.ColorUtils
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.helpers.LiquidGlassOpticalRenderer

/**
 * Animated frosted-glass progress bar with fine micro-grain, directional bevel border,
 * glowing accent fill, and moving specular shimmer while indeterminate or active.
 */
class GlassProgressBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), Choreographer.FrameCallback {

    companion object {
        private const val HALF = 0.5f
        private const val MAX_PROGRESS = 100f
        private const val LERP_RATE = 0.16f
        private const val SHIMMER_SPEED = 0.65f
        private const val NANOS_PER_SEC = 1_000_000_000f
        private const val BORDER_ALPHA_DARK = 86
        private const val BORDER_ALPHA_LIGHT = 172
        private const val TRACK_ALPHA_DARK = 68
        private const val TRACK_ALPHA_LIGHT = 54
        private const val SHIMMER_ALPHA = 110
        private const val INDETERMINATE_RATIO = 0.34f
        private const val STROKE_DP = 1f
        private const val MIN_FILL_RATIO = 0.02f
        private const val DEFAULT_DT_SEC = 0.016f
        private const val MAX_DT_SEC = 0.05f
        private const val SETTLE_EPSILON = 0.25f
        private const val END_TINT_BLEND = 0.28f
        private const val SHIMMER_BAND_RATIO = 0.25f
    }

    private val density = resources.displayMetrics.density
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LiquidGlassOpticalRenderer.getGrainShader()
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = STROKE_DP * density
    }
    private val trackRect = RectF()
    private val fillRect = RectF()
    private val shaderMatrix = android.graphics.Matrix()
    private var fillShader: LinearGradient? = null
    private var shimmerShader: LinearGradient? = null
    private var lastShaderAccent = 0
    private var lastShaderWidth = -1f

    private var accentColor: Int = LiquidGlassHelper.DEFAULT_MELONA_ACCENT
    private var isDark: Boolean = true
    private var targetProgress: Float = 0f
    private var displayProgress: Float = 0f
    private var indeterminate: Boolean = false
    private var active: Boolean = false
    private var shimmerPhase: Float = 0f
    private var lastNanos: Long = 0L
    private var animating: Boolean = false

    fun updateStyle(accent: Int, dark: Boolean) {
        accentColor = accent
        isDark = dark
        lastShaderAccent = 0
        invalidate()
    }

    fun setState(progressPercent: Int, isIndeterminate: Boolean, isActive: Boolean) {
        targetProgress = progressPercent.toFloat().coerceIn(0f, MAX_PROGRESS)
        indeterminate = isIndeterminate
        active = isActive
        if (!active && !indeterminate && kotlin.math.abs(targetProgress - displayProgress) < 1f) {
            displayProgress = targetProgress
        }
        startLoopIfNeeded()
        invalidate()
    }

    private fun shouldKeepAnimating(settling: Boolean): Boolean {
        return isAttachedToWindow && (active || indeterminate || settling)
    }

    private fun startLoopIfNeeded() {
        val needsLoop = shouldKeepAnimating(displayProgress != targetProgress)
        if (!animating && needsLoop) {
            animating = true
            lastNanos = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        val dt = if (lastNanos == 0L) {
            DEFAULT_DT_SEC
        } else {
            ((frameTimeNanos - lastNanos) / NANOS_PER_SEC).coerceAtMost(MAX_DT_SEC)
        }
        lastNanos = frameTimeNanos
        displayProgress += (targetProgress - displayProgress) * LERP_RATE
        shimmerPhase = (shimmerPhase + dt * SHIMMER_SPEED) % 1f
        invalidate()
        val settling = kotlin.math.abs(targetProgress - displayProgress) > SETTLE_EPSILON
        if (shouldKeepAnimating(settling)) {
            Choreographer.getInstance().postFrameCallback(this)
        } else {
            displayProgress = targetProgress
            animating = false
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startLoopIfNeeded()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        Choreographer.getInstance().removeFrameCallback(this)
        animating = false
    }

    private fun ensureShaders(widthPx: Float) {
        if (fillShader != null && lastShaderAccent == accentColor && lastShaderWidth == widthPx) return
        lastShaderAccent = accentColor
        lastShaderWidth = widthPx
        val endTint = ColorUtils.blendARGB(accentColor, Color.WHITE, END_TINT_BLEND)
        fillShader = LinearGradient(0f, 0f, widthPx, 0f, accentColor, endTint, Shader.TileMode.CLAMP)
        val band = (widthPx * SHIMMER_BAND_RATIO).coerceAtLeast(1f)
        shimmerShader = LinearGradient(
            -band, 0f, band, 0f,
            intArrayOf(
                Color.TRANSPARENT,
                ColorUtils.setAlphaComponent(Color.WHITE, SHIMMER_ALPHA),
                Color.TRANSPARENT
            ),
            null,
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 2f || h <= 2f) return
        ensureShaders(w)
        val r = h * HALF
        trackRect.set(0f, 0f, w, h)

        val base = if (isDark) Color.WHITE else Color.BLACK
        trackPaint.color = ColorUtils.setAlphaComponent(base, if (isDark) TRACK_ALPHA_DARK else TRACK_ALPHA_LIGHT)
        canvas.drawRoundRect(trackRect, r, r, trackPaint)
        canvas.drawRoundRect(trackRect, r, r, grainPaint)

        if (indeterminate) {
            val segW = w * INDETERMINATE_RATIO
            val startX = (w + segW) * shimmerPhase - segW
            fillRect.set(startX.coerceAtLeast(0f), 0f, (startX + segW).coerceAtMost(w), h)
        } else {
            val ratio = (displayProgress / MAX_PROGRESS).coerceIn(0f, 1f)
            val fillW = if (ratio > 0f) maxOf(h, w * ratio.coerceAtLeast(MIN_FILL_RATIO)) else 0f
            fillRect.set(0f, 0f, fillW.coerceAtMost(w), h)
        }

        if (fillRect.width() > 1f) {
            fillPaint.shader = fillShader
            canvas.drawRoundRect(fillRect, r, r, fillPaint)
            if (active && !indeterminate) {
                val bandX = fillRect.left + (fillRect.width() * shimmerPhase)
                shaderMatrix.setTranslate(bandX, 0f)
                shimmerShader?.setLocalMatrix(shaderMatrix)
                shimmerPaint.shader = shimmerShader
                canvas.drawRoundRect(fillRect, r, r, shimmerPaint)
            }
        }

        val inset = borderPaint.strokeWidth * HALF
        trackRect.set(inset, inset, w - inset, h - inset)
        borderPaint.color = ColorUtils.setAlphaComponent(
            Color.WHITE,
            if (isDark) BORDER_ALPHA_DARK else BORDER_ALPHA_LIGHT
        )
        canvas.drawRoundRect(trackRect, r - inset, r - inset, borderPaint)
    }
}
