package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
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
 * Uses cached unit RadialGradients transformed by Matrix for zero-allocation 60fps rendering.
 */
class MelonaAmbientMeshView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), Choreographer.FrameCallback {

    companion object {
        private const val ORB_COUNT = 3
        private const val MAX_FRAME_DT_MS = 64f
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
        private const val ALPHA_DARK_ONE = 148
        private const val ALPHA_DARK_TWO = 118
        private const val ALPHA_DARK_THREE = 128
        private const val ALPHA_LIGHT_ONE = 86
        private const val ALPHA_LIGHT_TWO = 66
        private const val ALPHA_LIGHT_THREE = 72
        private const val DEFAULT_PRIMARY = 0xFF3B9EFF.toInt()
        private const val DEFAULT_SECONDARY = 0xFF28D7F7.toInt()
        private const val DEFAULT_TERTIARY = 0xFF8C62FF.toInt()
    }

    private val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbMatrix = Matrix()
    private val orbShaders = arrayOfNulls<RadialGradient>(ORB_COUNT)
    private var currentColors = intArrayOf(DEFAULT_PRIMARY, DEFAULT_SECONDARY, DEFAULT_TERTIARY)
    private var targetColors = intArrayOf(DEFAULT_PRIMARY, DEFAULT_SECONDARY, DEFAULT_TERTIARY)
    private var isDarkMode = true
    private var lastFrameNanos = 0L
    private var elapsedMs = 0f
    private var running = false
    private var shaderDirty = true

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
        shaderDirty = true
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
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun stopLoop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (lastFrameNanos != 0L) {
            elapsedMs += ((frameTimeNanos - lastFrameNanos) / NANOS_PER_MS).coerceAtMost(MAX_FRAME_DT_MS)
        }
        lastFrameNanos = frameTimeNanos
        var changed = false
        for (i in currentColors.indices) {
            val blended = ColorUtils.blendARGB(currentColors[i], targetColors[i], COLOR_LERP_RATE)
            if (blended != currentColors[i]) {
                currentColors[i] = blended
                changed = true
            }
        }
        if (changed) shaderDirty = true
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        if (shaderDirty) {
            rebuildShaders()
            shaderDirty = false
        }
        val w = width.toFloat()
        val h = height.toFloat()
        val maxDim = maxOf(w, h)
        val t1 = (elapsedMs / CYCLE_MS_PRIMARY) * TWO_PI
        val t2 = (elapsedMs / CYCLE_MS_SECONDARY) * TWO_PI
        val t3 = (elapsedMs / CYCLE_MS_TERTIARY) * TWO_PI

        drawOrb(
            canvas, 0,
            w * (ORB_ONE_BASE_X + ORB_ONE_SWAY_X * sin(t1)),
            h * (ORB_ONE_BASE_Y + ORB_ONE_SWAY_Y * cos(t1)),
            maxDim * ORB_ONE_RADIUS
        )
        drawOrb(
            canvas, 1,
            w * (ORB_TWO_BASE_X + ORB_TWO_SWAY_X * cos(t2)),
            h * (ORB_TWO_BASE_Y + ORB_TWO_SWAY_Y * sin(t2)),
            maxDim * ORB_TWO_RADIUS
        )
        drawOrb(
            canvas, 2,
            w * (ORB_THREE_BASE_X + ORB_THREE_SWAY_X * sin(t3)),
            h * (ORB_THREE_BASE_Y + ORB_THREE_SWAY_Y * cos(t3)),
            maxDim * ORB_THREE_RADIUS
        )
    }

    private fun rebuildShaders() {
        val alphas = if (isDarkMode) {
            intArrayOf(ALPHA_DARK_ONE, ALPHA_DARK_TWO, ALPHA_DARK_THREE)
        } else {
            intArrayOf(ALPHA_LIGHT_ONE, ALPHA_LIGHT_TWO, ALPHA_LIGHT_THREE)
        }
        for (i in 0 until ORB_COUNT) {
            orbShaders[i] = RadialGradient(
                0f,
                0f,
                1f,
                ColorUtils.setAlphaComponent(currentColors[i], alphas[i]),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
    }

    private fun drawOrb(canvas: Canvas, index: Int, cx: Float, cy: Float, radius: Float) {
        val shader = orbShaders[index] ?: return
        orbMatrix.reset()
        orbMatrix.setScale(radius, radius)
        orbMatrix.postTranslate(cx, cy)
        shader.setLocalMatrix(orbMatrix)
        orbPaint.shader = shader
        canvas.drawCircle(cx, cy, radius, orbPaint)
    }
}
