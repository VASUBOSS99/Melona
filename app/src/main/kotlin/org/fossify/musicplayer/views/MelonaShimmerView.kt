package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.Choreographer
import android.view.View
import androidx.core.graphics.ColorUtils
import org.fossify.musicplayer.helpers.LiquidGlassHelper

/**
 * Sleek zero-allocation animated skeleton loader for TracksFragment while scanning local audio.
 */
class MelonaShimmerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), Choreographer.FrameCallback {

    companion object {
        private const val ROW_COUNT = 6
        private const val CYCLE_MS = 1200f
        private const val NANOS_PER_MS = 1_000_000f
        private const val H_PAD_DP = 20f
        private const val ART_SIZE_DP = 46f
        private const val ART_RADIUS_DP = 12f
        private const val ROW_HEIGHT_DP = 64f
        private const val TITLE_HEIGHT_DP = 12f
        private const val SUB_HEIGHT_DP = 9f
        private const val LINE_GAP_DP = 8f
        private const val TEXT_LEFT_GAP_DP = 14f
        private const val TITLE_WIDTH_RATIO = 0.58f
        private const val SUB_WIDTH_RATIO = 0.36f
        private const val BAR_RADIUS_DP = 6f
        private const val HEADER_H_DP = 56f
        private const val HEADER_RADIUS_DP = 22f
        private const val HEADER_GAP_DP = 16f
        private const val BASE_ALPHA_DARK = 54
        private const val BASE_ALPHA_LIGHT = 32
        private const val HIGHLIGHT_ALPHA_DARK = 148
        private const val HIGHLIGHT_ALPHA_LIGHT = 132
        private const val SHIMMER_BAND_WIDTH_RATIO = 0.54f
        private const val HALF = 0.5f
        private const val ACCENT_BLEND_RATIO = 0.52f
        private const val CYAN_BLEND_RATIO = 0.36f
        private const val CYAN_HIGHLIGHT = 0xFF56E1FF.toInt()
        private const val BASE_TINT_DARK = 0.22f
        private const val BASE_TINT_LIGHT = 0.14f
        private const val SHEAR_RATIO = 0.25f
        private const val WIDTH_VARIATION_STEP = 0.08f
        private const val VARIATION_MOD = 3
        private const val TWO = 2f
    }

    private val density = resources.displayMetrics.density
    private val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shimmerMatrix = Matrix()
    private val rect = RectF()
    private var shimmerShader: LinearGradient? = null
    private var cachedAccent = 0
    private var cachedIsDark = true
    private var cachedSweepW = 0f
    private var cachedHeight = 0f
    private var startNanos = 0L
    private var phase = 0f
    private var isDarkTheme = true
    private var running = false

    fun configureTheme(isDark: Boolean) {
        isDarkTheme = isDark
        invalidate()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) {
            startLoop()
        } else {
            stopLoop()
        }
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
        val elapsedMs = (frameTimeNanos - startNanos) / NANOS_PER_MS
        phase = (elapsedMs % CYCLE_MS) / CYCLE_MS
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val pad = H_PAD_DP * density
        val contentW = (width - pad * TWO).coerceAtLeast(1f)
        val baseColor = if (isDarkTheme) Color.WHITE else Color.BLACK
        val baseAlpha = if (isDarkTheme) BASE_ALPHA_DARK else BASE_ALPHA_LIGHT
        val hiAlpha = if (isDarkTheme) HIGHLIGHT_ALPHA_DARK else HIGHLIGHT_ALPHA_LIGHT
        val accent = LiquidGlassHelper.resolveAccentColor(context, 0)
        val tintedBase = ColorUtils.blendARGB(baseColor, accent, if (isDarkTheme) BASE_TINT_DARK else BASE_TINT_LIGHT)
        val hiAccent = ColorUtils.blendARGB(Color.WHITE, accent, ACCENT_BLEND_RATIO)
        val hiCyan = ColorUtils.blendARGB(hiAccent, CYAN_HIGHLIGHT, CYAN_BLEND_RATIO)

        val sweepW = width * SHIMMER_BAND_WIDTH_RATIO
        val sweepStart = -sweepW + (width + sweepW * TWO) * phase
        shapePaint.color = ColorUtils.setAlphaComponent(tintedBase, baseAlpha)
        shimmerPaint.shader = ensureShimmerShader(accent, sweepW, hiCyan, hiAlpha, sweepStart)

        val headerH = HEADER_H_DP * density
        val headerR = HEADER_RADIUS_DP * density
        rect.set(pad, pad * HALF, pad + contentW, pad * HALF + headerH)
        canvas.drawRoundRect(rect, headerR, headerR, shapePaint)
        canvas.drawRoundRect(rect, headerR, headerR, shimmerPaint)

        var rowTop = rect.bottom + HEADER_GAP_DP * density
        val artSize = ART_SIZE_DP * density
        val artR = ART_RADIUS_DP * density
        val rowH = ROW_HEIGHT_DP * density
        val titleH = TITLE_HEIGHT_DP * density
        val subH = SUB_HEIGHT_DP * density
        val textGap = TEXT_LEFT_GAP_DP * density
        val barR = BAR_RADIUS_DP * density
        val textLeft = pad + artSize + textGap
        val availableTextW = (width - pad - textLeft).coerceAtLeast(1f)

        for (i in 0 until ROW_COUNT) {
            if (rowTop > height) break
            val artTop = rowTop + (rowH - artSize) * HALF
            rect.set(pad, artTop, pad + artSize, artTop + artSize)
            canvas.drawRoundRect(rect, artR, artR, shapePaint)
            canvas.drawRoundRect(rect, artR, artR, shimmerPaint)

            val titleTop = rowTop + (rowH - (titleH + LINE_GAP_DP * density + subH)) * HALF
            val vary = 1f - ((i % VARIATION_MOD) * WIDTH_VARIATION_STEP)
            rect.set(textLeft, titleTop, textLeft + availableTextW * TITLE_WIDTH_RATIO * vary, titleTop + titleH)
            canvas.drawRoundRect(rect, barR, barR, shapePaint)
            canvas.drawRoundRect(rect, barR, barR, shimmerPaint)

            val subTop = titleTop + titleH + LINE_GAP_DP * density
            rect.set(textLeft, subTop, textLeft + availableTextW * SUB_WIDTH_RATIO * vary, subTop + subH)
            canvas.drawRoundRect(rect, barR, barR, shapePaint)
            canvas.drawRoundRect(rect, barR, barR, shimmerPaint)
            rowTop += rowH
        }
        shimmerPaint.shader = null
    }

    private fun ensureShimmerShader(
        accent: Int,
        sweepW: Float,
        hiCyan: Int,
        hiAlpha: Int,
        sweepStart: Float
    ): LinearGradient {
        val needRebuild = shimmerShader == null ||
            cachedAccent != accent ||
            cachedIsDark != isDarkTheme ||
            cachedSweepW != sweepW ||
            cachedHeight != height.toFloat()
        if (needRebuild) {
            cachedAccent = accent
            cachedIsDark = isDarkTheme
            cachedSweepW = sweepW
            cachedHeight = height.toFloat()
            shimmerShader = LinearGradient(
                0f,
                0f,
                sweepW,
                height * SHEAR_RATIO,
                intArrayOf(
                    Color.TRANSPARENT,
                    ColorUtils.setAlphaComponent(hiCyan, hiAlpha),
                    ColorUtils.setAlphaComponent(Color.WHITE, hiAlpha),
                    Color.TRANSPARENT
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        val shader = shimmerShader!!
        shimmerMatrix.setTranslate(sweepStart, 0f)
        shader.setLocalMatrix(shimmerMatrix)
        return shader
    }
}
