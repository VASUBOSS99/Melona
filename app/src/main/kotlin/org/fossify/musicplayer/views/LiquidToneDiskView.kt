package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.musicplayer.helpers.ViscousSpring
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Tactile analog-inspired Liquid Glass rotary tone disk for Bass and Treble adjustments.
 * Supports smooth thumb dragging up/down with viscous spring inertia and double-tap reset.
 */
class LiquidToneDiskView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), Choreographer.FrameCallback {

    companion object {
        private const val START_ANGLE_DEG = 135f
        private const val SWEEP_ANGLE_DEG = 270f
        private const val TICK_COUNT = 25
        private const val HALF = 0.5f
        private const val RING_WIDTH_DP = 6.5f
        private const val TICK_LEN_DP = 6f
        private const val OUTER_PAD_DP = 8f
        private const val GROOVE_RATIO_1 = 0.70f
        private const val GROOVE_RATIO_2 = 0.56f
        private const val PLATTER_RATIO = 0.80f
        private const val INDICATOR_RATIO = 0.62f
        private const val INDICATOR_DOT_DP = 5.5f
        private const val LABEL_TEXT_SP = 13.5f
        private const val VALUE_TEXT_SP = 18f
        private const val PRESS_SCALE_DELTA = 0.045f
        private const val DRAG_RANGE_DP = 140f
        private const val DOUBLE_TAP_WINDOW_MS = 280L
        private const val TRACK_ALPHA_DARK = 64
        private const val TRACK_ALPHA_LIGHT = 42
        private const val GROOVE_ALPHA_DARK = 52
        private const val GROOVE_ALPHA_LIGHT = 32
        private const val RIM_HIGH_DARK = 165
        private const val RIM_HIGH_LIGHT = 225
        private const val RIM_LOW_ALPHA = 32
        private const val PLATTER_DARK_TOP = 0xFF222D45.toInt()
        private const val PLATTER_DARK_BOT = 0xFF0C1220.toInt()
        private const val PLATTER_LIGHT_TOP = 0xFFFFFFFF.toInt()
        private const val PLATTER_LIGHT_BOT = 0xFFE3E8F0.toInt()
        private const val NANOS_PER_SECOND = 1_000_000_000f
        private const val MAX_DT_SECONDS = 0.032f
        private const val VALUE_OFFSET_DP = 6f
        private const val LABEL_OFFSET_DP = 18f
        private const val SUB_ALPHA = 196
        private const val ARC_STROKE_ALPHA = 248
        private const val GLOW_ALPHA = 104
        private const val FULL_ANGLE_CIRCLE = 180.0
        private const val TICK_STROKE_DP = 1.6f
        private const val RIM_STROKE_DP = 1.4f
        private const val PERCENT_SCALE = 100
    }

    private val density = resources.displayMetrics.density
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = RING_WIDTH_DP * density
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = TICK_STROKE_DP * density
    }
    private val platterPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = RIM_STROKE_DP * density
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowMatrix = android.graphics.Matrix()
    private var glowShader: RadialGradient? = null
    private var lastGlowAccent: Int = 0
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, VALUE_TEXT_SP, resources.displayMetrics)
        isFakeBoldText = true
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, LABEL_TEXT_SP, resources.displayMetrics)
    }
    private val arcRect = RectF()

    private val normSpring = ViscousSpring(0f, ViscousSpring.STIFFNESS_LENS, ViscousSpring.DAMPING_LENS)
    private val pressSpring = ViscousSpring(0f, ViscousSpring.STIFFNESS_SQUISH, ViscousSpring.DAMPING_SQUISH)

    private var accentColor: Int = context.getProperPrimaryColor()
    private var textColor: Int = context.getProperTextColor()
    private var isDarkTheme: Boolean = true
    private var startDragY = 0f
    private var startDragNorm = 0f
    private var lastTapMs = 0L
    private var lastFrameNanos = 0L
    private var animating = false

    var title: String = ""
    var bipolar: Boolean = false
    var valueFormatter: (Float) -> String = { "${(it * PERCENT_SCALE).roundToInt()}%" }
    var onValueChanged: ((Float, Boolean) -> Unit)? = null
    var onValueReleased: ((Float) -> Unit)? = null

    var normalizedValue: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            field = clamped
            normSpring.target = clamped
            startSpringLoop()
        }

    init {
        isClickable = true
    }

    fun configureTheme(accent: Int, text: Int, isDark: Boolean) {
        accentColor = accent
        textColor = text
        isDarkTheme = isDark
        invalidate()
    }

    fun snapNormalizedValue(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        normalizedValue = clamped
        normSpring.snapTo(clamped)
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val now = System.currentTimeMillis()
                if (now - lastTapMs <= DOUBLE_TAP_WINDOW_MS) {
                    val resetVal = if (bipolar) HALF else 0f
                    normalizedValue = resetVal
                    onValueChanged?.invoke(resetVal, true)
                    onValueReleased?.invoke(resetVal)
                    lastTapMs = 0L
                    return true
                }
                lastTapMs = now
                startDragY = event.y
                startDragNorm = normalizedValue
                pressSpring.target = 1f
                startSpringLoop()
            }
            MotionEvent.ACTION_MOVE -> {
                val deltaY = startDragY - event.y
                val rangePx = DRAG_RANGE_DP * density
                val nextNorm = (startDragNorm + deltaY / rangePx).coerceIn(0f, 1f)
                if (nextNorm != normalizedValue) {
                    normalizedValue = nextNorm
                    onValueChanged?.invoke(nextNorm, true)
                }
            }
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                pressSpring.target = 0f
                startSpringLoop()
                onValueReleased?.invoke(normalizedValue)
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                pressSpring.target = 0f
                startSpringLoop()
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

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

        val running = normSpring.step(dt) or pressSpring.step(dt)
        val scale = 1f - pressSpring.value * PRESS_SCALE_DELTA
        scaleX = scale
        scaleY = scale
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
        val size = minOf(width, height).toFloat()
        if (size <= 0f) return

        val cx = width * HALF
        val cy = height * HALF
        val outerR = size * HALF - OUTER_PAD_DP * density
        val platterR = outerR * PLATTER_RATIO
        val displayedNorm = normSpring.value.coerceIn(0f, 1f)

        if (glowShader == null || lastGlowAccent != accentColor) {
            lastGlowAccent = accentColor
            glowShader = RadialGradient(
                0f, 0f, 1f, accentColor, Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
        }
        glowMatrix.reset()
        glowMatrix.setScale(outerR, outerR)
        glowMatrix.postTranslate(cx, cy)
        glowShader?.setLocalMatrix(glowMatrix)
        glowPaint.shader = glowShader
        glowPaint.alpha = (GLOW_ALPHA * displayedNorm).roundToInt()
        canvas.drawCircle(cx, cy, outerR, glowPaint)

        arcRect.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
        val trackColor = if (isDarkTheme) Color.WHITE else Color.BLACK
        arcPaint.color = ColorUtils.setAlphaComponent(
            trackColor,
            if (isDarkTheme) TRACK_ALPHA_DARK else TRACK_ALPHA_LIGHT
        )
        canvas.drawArc(arcRect, START_ANGLE_DEG, SWEEP_ANGLE_DEG, false, arcPaint)

        arcPaint.color = ColorUtils.setAlphaComponent(accentColor, ARC_STROKE_ALPHA)
        if (bipolar) {
            val midAngle = START_ANGLE_DEG + SWEEP_ANGLE_DEG * HALF
            val sweep = (displayedNorm - HALF) * SWEEP_ANGLE_DEG
            canvas.drawArc(arcRect, midAngle, sweep, false, arcPaint)
        } else {
            canvas.drawArc(arcRect, START_ANGLE_DEG, displayedNorm * SWEEP_ANGLE_DEG, false, arcPaint)
        }

        drawTicks(canvas, cx, cy, outerR + RING_WIDTH_DP * HALF * density, displayedNorm)
        drawPlatterAndIndicator(canvas, cx, cy, platterR, displayedNorm)

        valuePaint.color = textColor
        canvas.drawText(valueFormatter(displayedNorm), cx, cy + VALUE_OFFSET_DP * density, valuePaint)

        labelPaint.color = ColorUtils.setAlphaComponent(textColor, SUB_ALPHA)
        canvas.drawText(title, cx, cy + platterR + LABEL_OFFSET_DP * density * HALF, labelPaint)
    }

    private fun drawTicks(canvas: Canvas, cx: Float, cy: Float, radius: Float, norm: Float) {
        val tickLen = TICK_LEN_DP * density
        val baseTick = ColorUtils.setAlphaComponent(
            if (isDarkTheme) Color.WHITE else Color.BLACK,
            if (isDarkTheme) GROOVE_ALPHA_DARK else GROOVE_ALPHA_LIGHT
        )
        for (i in 0 until TICK_COUNT) {
            val t = i.toFloat() / (TICK_COUNT - 1).toFloat()
            val angleRad = (START_ANGLE_DEG + t * SWEEP_ANGLE_DEG) * Math.PI / FULL_ANGLE_CIRCLE
            val cosA = cos(angleRad).toFloat()
            val sinA = sin(angleRad).toFloat()
            val isActive = if (bipolar) {
                (t in HALF..norm) || (t in norm..HALF)
            } else {
                t <= norm
            }
            tickPaint.color = if (isActive) accentColor else baseTick
            canvas.drawLine(
                cx + cosA * (radius - tickLen),
                cy + sinA * (radius - tickLen),
                cx + cosA * radius,
                cy + sinA * radius,
                tickPaint
            )
        }
    }

    private fun drawPlatterAndIndicator(canvas: Canvas, cx: Float, cy: Float, platterR: Float, norm: Float) {
        platterPaint.shader = LinearGradient(
            cx - platterR,
            cy - platterR,
            cx + platterR,
            cy + platterR,
            if (isDarkTheme) PLATTER_DARK_TOP else PLATTER_LIGHT_TOP,
            if (isDarkTheme) PLATTER_DARK_BOT else PLATTER_LIGHT_BOT,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, platterR, platterPaint)
        platterPaint.shader = null

        val grooveColor = ColorUtils.setAlphaComponent(
            if (isDarkTheme) Color.WHITE else Color.BLACK,
            if (isDarkTheme) GROOVE_ALPHA_DARK else GROOVE_ALPHA_LIGHT
        )
        rimPaint.shader = null
        rimPaint.color = grooveColor
        canvas.drawCircle(cx, cy, platterR * GROOVE_RATIO_1, rimPaint)
        canvas.drawCircle(cx, cy, platterR * GROOVE_RATIO_2, rimPaint)

        rimPaint.shader = LinearGradient(
            cx - platterR,
            cy - platterR,
            cx + platterR,
            cy + platterR,
            ColorUtils.setAlphaComponent(Color.WHITE, if (isDarkTheme) RIM_HIGH_DARK else RIM_HIGH_LIGHT),
            ColorUtils.setAlphaComponent(accentColor, RIM_LOW_ALPHA),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, platterR, rimPaint)
        rimPaint.shader = null

        val indicatorAngle = (START_ANGLE_DEG + norm * SWEEP_ANGLE_DEG) * Math.PI / FULL_ANGLE_CIRCLE
        val dotR = platterR * INDICATOR_RATIO
        val dotX = cx + cos(indicatorAngle).toFloat() * dotR
        val dotY = cy + sin(indicatorAngle).toFloat() * dotR
        dotPaint.color = accentColor
        canvas.drawCircle(dotX, dotY, INDICATOR_DOT_DP * density, dotPaint)
    }
}
