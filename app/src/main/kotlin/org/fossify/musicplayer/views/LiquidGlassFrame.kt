package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.Choreographer
import android.view.MotionEvent
import android.widget.FrameLayout
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.musicplayer.helpers.GlassDrawSpec
import org.fossify.musicplayer.helpers.LiquidGlassBackdrop
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.helpers.LiquidGlassOpticalRenderer
import org.fossify.musicplayer.helpers.ViscousSpring

/**
 * Optical Liquid Glass container with viscous press compression and moving touch caustics.
 */
open class LiquidGlassFrame @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr), Choreographer.FrameCallback {

    companion object {
        private const val DEFAULT_CORNER_DP = 20f
        private const val PILL_CORNER_DP = 999f
        private const val PRESS_SCALE_DELTA = 0.025f
        private const val NANOS_PER_SECOND = 1_000_000_000f
        private const val MAX_DT_SECONDS = 0.032f
        private const val DEFAULT_ELEVATION_DP = 10f
        private const val HALF = 0.5f
        private const val SHADOW_DARK_ALPHA = 0xCC
        private const val SHADOW_LIGHT_ALPHA = 0x44
        private const val SHADOW_TINT_BLEND = 0.25f
    }

    private val renderer = LiquidGlassOpticalRenderer(context)
    private val glassSpec = GlassDrawSpec()
    private val pressSpring = ViscousSpring(0f, ViscousSpring.STIFFNESS_SQUISH, ViscousSpring.DAMPING_SQUISH)
    private val touchStrengthSpring = ViscousSpring(0f, ViscousSpring.STIFFNESS_LENS, ViscousSpring.DAMPING_LENS)

    private var backdrop: LiquidGlassBackdrop? = null
    private var accentColor: Int = context.getProperPrimaryColor()
    private var isDarkTheme: Boolean = LiquidGlassHelper.isDarkThemeColor(context.getProperBackgroundColor())
    private var cornerRadiusDp: Float = DEFAULT_CORNER_DP
    private var glassTier: org.fossify.musicplayer.helpers.GlassTier =
        org.fossify.musicplayer.helpers.GlassTier.ELEVATED
    private var touchX: Float = 0f
    private var touchY: Float = 0f
    private var lastFrameNanos: Long = 0L
    private var animating: Boolean = false

    var viscousPressEnabled: Boolean = true

    init {
        setWillNotDraw(false)
        elevation = DEFAULT_ELEVATION_DP * resources.displayMetrics.density
    }

    fun configureGlass(
        backdrop: LiquidGlassBackdrop?,
        accentColor: Int,
        isDark: Boolean,
        cornerRadiusDp: Float = this.cornerRadiusDp,
        isPill: Boolean = false,
        tier: org.fossify.musicplayer.helpers.GlassTier = this.glassTier
    ) {
        this.backdrop = backdrop
        this.accentColor = accentColor
        this.isDarkTheme = isDark
        this.cornerRadiusDp = if (isPill) PILL_CORNER_DP else cornerRadiusDp
        this.glassTier = tier
        elevation = tier.elevationDp * resources.displayMetrics.density
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            val shadowAlpha = if (isDark) SHADOW_DARK_ALPHA else SHADOW_LIGHT_ALPHA
            val baseShadow = androidx.core.graphics.ColorUtils.setAlphaComponent(
                android.graphics.Color.BLACK,
                shadowAlpha
            )
            outlineAmbientShadowColor = baseShadow
            outlineSpotShadowColor = androidx.core.graphics.ColorUtils.blendARGB(
                baseShadow,
                accentColor,
                SHADOW_TINT_BLEND
            )
        }
        invalidate()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (viscousPressEnabled) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchX = ev.x
                    touchY = ev.y
                    pressSpring.target = 1f
                    touchStrengthSpring.target = 1f
                    startSpringLoop()
                }
                MotionEvent.ACTION_MOVE -> {
                    touchX = ev.x
                    touchY = ev.y
                    invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    pressSpring.target = 0f
                    touchStrengthSpring.target = 0f
                    startSpringLoop()
                }
            }
        }
        return super.dispatchTouchEvent(ev)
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

        val activePress = pressSpring.step(dt)
        val activeCaustic = touchStrengthSpring.step(dt)

        val s = 1f - pressSpring.value * PRESS_SCALE_DELTA
        scaleX = s
        scaleY = s
        invalidate()

        if (activePress || activeCaustic) {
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
        glassSpec.left = 0f
        glassSpec.top = 0f
        glassSpec.right = width.toFloat()
        glassSpec.bottom = height.toFloat()
        glassSpec.cornerRadiusPx = cornerRadiusDp * resources.displayMetrics.density
        glassSpec.backdrop = backdrop
        glassSpec.accentColor = accentColor
        glassSpec.isDark = isDarkTheme
        glassSpec.tier = glassTier
        glassSpec.touchX = if (touchX == 0f) width * HALF else touchX
        glassSpec.touchY = if (touchY == 0f) height * HALF else touchY
        glassSpec.touchStrength = touchStrengthSpring.value
        glassSpec.velocityX = 0f
        glassSpec.velocityY = 0f
        renderer.drawGlassRoundedRect(canvas, this, glassSpec)
        super.onDraw(canvas)
    }
}
