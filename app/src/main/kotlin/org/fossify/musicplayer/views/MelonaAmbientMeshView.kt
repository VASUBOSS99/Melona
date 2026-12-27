package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.Choreographer
import android.view.View
import androidx.core.graphics.ColorUtils
import kotlin.math.cos
import kotlin.math.sin

/**
 * Slow-moving ambient mesh gradient view driven by up to 3 dominant colors extracted from album art.
 * Smoothly cross-fades lighting hues on track changes and pauses automatically when hidden or detached.
 */
class MelonaAmbientMeshView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), Choreographer.FrameCallback {

    companion object {
        private const val CYCLE_MS_PRIMARY = 18_000f
        private const val CYCLE_MS_SECONDARY = 23_000f
        private const val CYCLE_MS_TERTIARY = 29_000f
        private const val NANOS_PER_MS = 1_000_000f
        private const val TWO_PI = (Math.PI * 2.0).toFloat()
        private const val COLOR_LERP_RATE = 0.045f
        private const val ORB_ONE_BASE_X = 0.24f
        private const val ORB_ONE_BASE_Y = 0.20f
        private const val ORB_ONE_SWAY_X = 0.14f
        private const val ORB_ONE_SWAY_Y = 0.10f
        private const val ORB_ONE_RADIUS = 0.72f
        private const val ORB_TWO_BASE_X = 0.80f
        private const val ORB_TWO_BASE_Y = 0.44f
        private const val ORB_TWO_SWAY_X = 0.14f
        private const val ORB_TWO_SWAY_Y = 0.16f
        private const val ORB_TWO_RADIUS = 0.68f
        private const val ORB_THREE_BASE_X = 0.30f
        private const val ORB_THREE_BASE_Y = 0.82f
        private const val ORB_THREE_SWAY_X = 0.18f
        private const val ORB_THREE_SWAY_Y = 0.12f
        private const val ORB_THREE_RADIUS = 0.70f
        private const val ALPHA_DARK_ONE = 132
        private const val ALPHA_DARK_TWO = 104
        private const val ALPHA_DARK_THREE = 112
        private const val ALPHA_LIGHT_ONE = 86
        private const val ALPHA_LIGHT_TWO = 66
        private const val ALPHA_LIGHT_THREE = 72
        private const val DEFAULT_PRIMARY = 0xFF3B9EFF.toInt()
        private const val DEFAULT_SECONDARY = 0xFF28D7F7.toInt()
        private const val DEFAULT_TERTIARY = 0xFF8C62FF.toInt()
    }

    private val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var currentColors = intArrayOf(DEFAULT_PRIMARY, DEFAULT_SECONDARY, DEFAULT_TERTIARY)
    private var targetColors = intArrayOf(DEFAULT_PRIMARY, DEFAULT_SECONDARY, DEFAULT_TERTIARY)
    private var isDarkMode = true
    private var startNanos = 0L
    private var elapsedMs = 0f
    private var running = false

    fun updatePalette(palette: IntArray, isDark: Boolean) {
        isDarkMode = isDark
        if (palette.isNotEmpty()) {
            targetColors[0] = palette[0]
            targetColors[1] = palette.getOrElse(1) { palette[0] }
            targetColors[2] = palette.getOrElse(2) { palette[0] }
        }
        if (!isAttachedToWindow) {
            currentColors[0] = targetColors[0]
            currentColors[1] = targetColors[1]
            currentColors[2] = targetColors[2]
        }
        invalidate()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) startLoop() else stopLoop()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (visibility == VISIBLE) startLoop()
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        super.onDetachedFromWindow()
    }

    private fun startLoop() {
        if (!running && isAttachedToWindow) {
            running = true
            startNanos = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun stopLoop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (startNanos == 0L) startNanos = frameTimeNanos
        elapsedMs = (frameTimeNanos - startNanos) / NANOS_PER_MS
        for (i in currentColors.indices) {
            currentColors[i] = ColorUtils.blendARGB(currentColors[i], targetColors[i], COLOR_LERP_RATE)
        }
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val w = width.toFloat()
        val h = height.toFloat()
        val minDim = maxOf(w, h)
        val t1 = (elapsedMs / CYCLE_MS_PRIMARY) * TWO_PI
        val t2 = (elapsedMs / CYCLE_MS_SECONDARY) * TWO_PI
        val t3 = (elapsedMs / CYCLE_MS_TERTIARY) * TWO_PI

        drawOrb(
            canvas = canvas,
            cx = w * (ORB_ONE_BASE_X + ORB_ONE_SWAY_X * sin(t1)),
            cy = h * (ORB_ONE_BASE_Y + ORB_ONE_SWAY_Y * cos(t1)),
            radius = minDim * ORB_ONE_RADIUS,
            color = currentColors[0],
            alpha = if (isDarkMode) ALPHA_DARK_ONE else ALPHA_LIGHT_ONE
        )
        drawOrb(
            canvas = canvas,
            cx = w * (ORB_TWO_BASE_X + ORB_TWO_SWAY_X * cos(t2)),
            cy = h * (ORB_TWO_BASE_Y + ORB_TWO_SWAY_Y * sin(t2)),
            radius = minDim * ORB_TWO_RADIUS,
            color = currentColors[1],
            alpha = if (isDarkMode) ALPHA_DARK_TWO else ALPHA_LIGHT_TWO
        )
        drawOrb(
            canvas = canvas,
            cx = w * (ORB_THREE_BASE_X + ORB_THREE_SWAY_X * sin(t3)),
            cy = h * (ORB_THREE_BASE_Y + ORB_THREE_SWAY_Y * cos(t3)),
            radius = minDim * ORB_THREE_RADIUS,
            color = currentColors[2],
            alpha = if (isDarkMode) ALPHA_DARK_THREE else ALPHA_LIGHT_THREE
        )
    }

    private fun drawOrb(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int, alpha: Int) {
        orbPaint.shader = RadialGradient(
            cx,
            cy,
            radius,
            ColorUtils.setAlphaComponent(color, alpha),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius, orbPaint)
        orbPaint.shader = null
    }
}
