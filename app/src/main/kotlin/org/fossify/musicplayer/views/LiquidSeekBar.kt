package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.musicplayer.helpers.GlassDrawSpec
import org.fossify.musicplayer.helpers.LiquidGlassBackdrop
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.helpers.LiquidGlassOpticalRenderer
import org.fossify.musicplayer.helpers.ViscousSpring
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Viscous Liquid Glass audio scrubber with track expansion and velocity-reactive refracting droplet thumb.
 */
class LiquidSeekBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), Choreographer.FrameCallback {

    interface OnSeekChangeListener {
        fun onProgressChanged(seekBar: LiquidSeekBar, progress: Int, fromUser: Boolean)
        fun onStartTrackingTouch(seekBar: LiquidSeekBar)
        fun onStopTrackingTouch(seekBar: LiquidSeekBar)
    }

    companion object {
        private const val HALF = 0.5f
        private const val HORIZONTAL_PAD_DP = 14f
        private const val TRACK_HEIGHT_REST_DP = 4f
        private const val TRACK_HEIGHT_ACTIVE_DP = 8.5f
        private const val THUMB_RADIUS_REST_DP = 8.5f
        private const val THUMB_RADIUS_ACTIVE_DP = 13.5f
        private const val TRACK_GLOW_ALPHA_REST = 58
        private const val TRACK_GLOW_ALPHA_ACTIVE = 128
        private const val GLOW_PAD_DP = 3.5f
        private const val TRACK_BG_ALPHA_DARK = 64
        private const val TRACK_BG_ALPHA_LIGHT = 44
        private const val VELOCITY_NORM = 2400f
        private const val MAX_STRETCH = 0.34f
        private const val NANOS_PER_SECOND = 1_000_000_000f
        private const val MAX_DT_SECONDS = 0.032f
        private const val PILL_CORNER_DP = 999f
        private const val DEFAULT_MAX = 100
        private const val TWO = 2f
    }

    private val density = resources.displayMetrics.density
    private val renderer = LiquidGlassOpticalRenderer(context)
    private val glassSpec = GlassDrawSpec()
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackRect = RectF()
    private val glowRect = RectF()
    private val fillRect = RectF()

    private val pressSpring = ViscousSpring(0f, ViscousSpring.STIFFNESS_SQUISH, ViscousSpring.DAMPING_SQUISH)
    private val thumbXSpring = ViscousSpring(0f, ViscousSpring.STIFFNESS_LENS, ViscousSpring.DAMPING_LENS)

    private var backdrop: LiquidGlassBackdrop? = null
    private var accentColor: Int = context.getProperPrimaryColor()
    private var isDarkTheme: Boolean = LiquidGlassHelper.isDarkThemeColor(context.getProperBackgroundColor())
    private var isDragging = false
    private var lastFrameNanos = 0L
    private var animating = false

    var max: Int = DEFAULT_MAX
        set(value) {
            field = value.coerceAtLeast(1)
            progress = progress.coerceIn(0, field)
            syncThumbToProgress(animate = false)
        }

    var progress: Int = 0
        set(value) {
            val clamped = value.coerceIn(0, max)
            if (field != clamped) {
                field = clamped
                if (!isDragging) {
                    syncThumbToProgress(animate = false)
                }
            }
        }

    var listener: OnSeekChangeListener? = null

    fun configureGlass(backdrop: LiquidGlassBackdrop?, accentColor: Int, isDark: Boolean) {
        this.backdrop = backdrop
        this.accentColor = accentColor
        this.isDarkTheme = isDark
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        syncThumbToProgress(animate = false)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || width <= 0) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                isDragging = true
                pressSpring.target = 1f
                listener?.onStartTrackingTouch(this)
                updateProgressFromTouch(event.x)
                startSpringLoop()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                updateProgressFromTouch(event.x)
                startSpringLoop()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                isDragging = false
                pressSpring.target = 0f
                listener?.onStopTrackingTouch(this)
                startSpringLoop()
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    private fun updateProgressFromTouch(x: Float) {
        val pad = HORIZONTAL_PAD_DP * density
        val usableW = (width - pad * TWO).coerceAtLeast(1f)
        val ratio = ((x - pad) / usableW).coerceIn(0f, 1f)
        val newProgress = (ratio * max).toInt()
        if (newProgress != progress) {
            progress = newProgress
            listener?.onProgressChanged(this, newProgress, true)
        }
        thumbXSpring.target = pad + usableW * ratio
    }

    private fun syncThumbToProgress(animate: Boolean) {
        if (width <= 0) return
        val pad = HORIZONTAL_PAD_DP * density
        val usableW = (width - pad * TWO).coerceAtLeast(1f)
        val ratio = progress.toFloat() / max.toFloat().coerceAtLeast(1f)
        val targetX = pad + usableW * ratio
        if (animate) {
            thumbXSpring.target = targetX
            startSpringLoop()
        } else {
            thumbXSpring.snapTo(targetX)
            invalidate()
        }
    }

    private fun startSpringLoop() {
        if (!animating) {
            animating = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        val dt = if (lastFrameNanos == 0L) {
            MAX_DT_SECONDS
        } else {
            ((frameTimeNanos - lastFrameNanos) / NANOS_PER_SECOND).coerceAtMost(MAX_DT_SECONDS)
        }
        lastFrameNanos = frameTimeNanos

        val running = pressSpring.step(dt) or thumbXSpring.step(dt)
        invalidate()
        if (running) {
            Choreographer.getInstance().postFrameCallback(this)
        } else {
            animating = false
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        Choreographer.getInstance().removeFrameCallback(this)
        animating = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val pad = HORIZONTAL_PAD_DP * density
        val centerY = height * HALF
        val pVal = pressSpring.value
        val trackH = (TRACK_HEIGHT_REST_DP + (TRACK_HEIGHT_ACTIVE_DP - TRACK_HEIGHT_REST_DP) * pVal) * density
        val trackRadius = trackH * HALF

        trackRect.set(pad, centerY - trackRadius, width - pad, centerY + trackRadius)
        trackPaint.color = ColorUtils.setAlphaComponent(
            if (isDarkTheme) Color.WHITE else Color.BLACK,
            if (isDarkTheme) TRACK_BG_ALPHA_DARK else TRACK_BG_ALPHA_LIGHT
        )
        canvas.drawRoundRect(trackRect, trackRadius, trackRadius, trackPaint)

        val thumbCx = thumbXSpring.value.coerceIn(pad, width - pad)
        val glowPad = GLOW_PAD_DP * density * (HALF + pVal * HALF)
        val glowAlpha = (TRACK_GLOW_ALPHA_REST + (TRACK_GLOW_ALPHA_ACTIVE - TRACK_GLOW_ALPHA_REST) * pVal).toInt()
        glowRect.set(pad, centerY - trackRadius - glowPad, thumbCx + glowPad, centerY + trackRadius + glowPad)
        glowPaint.color = ColorUtils.setAlphaComponent(accentColor, glowAlpha)
        canvas.drawRoundRect(glowRect, trackRadius + glowPad, trackRadius + glowPad, glowPaint)

        fillRect.set(pad, centerY - trackRadius, thumbCx, centerY + trackRadius)
        fillPaint.color = accentColor
        canvas.drawRoundRect(fillRect, trackRadius, trackRadius, fillPaint)

        val baseRadius = (THUMB_RADIUS_REST_DP + (THUMB_RADIUS_ACTIVE_DP - THUMB_RADIUS_REST_DP) * pVal) * density
        val stretch = 1f + (abs(thumbXSpring.velocity) / VELOCITY_NORM).coerceAtMost(MAX_STRETCH)
        val rx = baseRadius * stretch
        val ry = baseRadius / sqrt(stretch)

        glassSpec.left = thumbCx - rx
        glassSpec.top = centerY - ry
        glassSpec.right = thumbCx + rx
        glassSpec.bottom = centerY + ry
        glassSpec.cornerRadiusPx = PILL_CORNER_DP * density
        glassSpec.backdrop = backdrop
        glassSpec.accentColor = accentColor
        glassSpec.isDark = isDarkTheme
        glassSpec.touchX = thumbCx
        glassSpec.touchY = centerY
        glassSpec.touchStrength = HALF + pVal * HALF
        glassSpec.velocityX = thumbXSpring.velocity
        glassSpec.velocityY = 0f
        renderer.drawGlassRoundedRect(canvas, this, glassSpec)
    }
}
