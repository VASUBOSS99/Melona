package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.musicplayer.helpers.GlassDrawSpec
import org.fossify.musicplayer.helpers.LiquidGlassBackdrop
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.helpers.LiquidGlassOpticalRenderer
import org.fossify.musicplayer.helpers.ViscousSpring
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class LiquidTabItem(
    val tabId: Int,
    val icon: Drawable,
    val label: String
)

/**
 * Floating Liquid Glass capsule navigation bar featuring a viscous refracting droplet lens
 * that elongates with velocity and attracts nearby tab icons on glide or finger scrub.
 */
class LiquidGlassTabBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), Choreographer.FrameCallback {

    companion object {
        private const val HALF = 0.5f
        private const val TWO = 2f
        private const val CAPSULE_ELEVATION_DP = 8f
        private const val CAPSULE_PADDING_DP = 6f
        private const val LENS_PADDING_DP = 4f
        private const val ICON_SIZE_DP = 20f
        private const val LABEL_SIZE_SP = 11f
        private const val LABEL_GAP_DP = 3f
        private const val LABEL_BASELINE_SCALE = 0.85f
        private const val INACTIVE_ALPHA = 178
        private const val FULL_ALPHA = 255
        private const val VELOCITY_STRETCH_NORM = 3800f
        private const val MAX_VELOCITY_STRETCH = 0.28f
        private const val PRESS_LENS_GROWTH = 0.06f
        private const val MAGNET_LIFT_DP = 2.5f
        private const val MAGNET_PULL_DP = 2.2f
        private const val NANOS_PER_SECOND = 1_000_000_000f
        private const val MAX_DT_SECONDS = 0.032f
        private const val PILL_CORNER_DP = 999f
    }

    private val renderer = LiquidGlassOpticalRenderer(context)
    private val glassSpec = GlassDrawSpec()
    private val density = resources.displayMetrics.density

    private val lensXSpring = ViscousSpring(0f, ViscousSpring.STIFFNESS_LENS, ViscousSpring.DAMPING_LENS)
    private val pressSpring = ViscousSpring(0f, ViscousSpring.STIFFNESS_SQUISH, ViscousSpring.DAMPING_SQUISH)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            LABEL_SIZE_SP,
            resources.displayMetrics
        )
    }

    private val items = ArrayList<LiquidTabItem>()
    private var selectedIndex = 0
    private var backdrop: LiquidGlassBackdrop? = null
    private var accentColor: Int = context.getProperPrimaryColor()
    private var textColor: Int = context.getProperTextColor()
    private var isDarkTheme: Boolean = LiquidGlassHelper.isDarkThemeColor(context.getProperBackgroundColor())
    private var touchX = 0f
    private var touchY = 0f
    private var lastFrameNanos = 0L
    private var animating = false

    var onTabSelected: ((Int) -> Unit)? = null

    init {
        elevation = CAPSULE_ELEVATION_DP * density
        isClickable = true
    }

    fun setTabs(tabItems: List<LiquidTabItem>, initialIndex: Int = 0) {
        items.clear()
        items.addAll(tabItems)
        selectedIndex = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        if (width > 0 && items.isNotEmpty()) {
            val pad = CAPSULE_PADDING_DP * density
            val tabW = (width - pad * TWO) / items.size.toFloat()
            lensXSpring.snapTo(pad + tabW * (selectedIndex + HALF))
        }
        invalidate()
    }

    fun selectTab(index: Int, animate: Boolean = true) {
        if (items.isEmpty()) return
        val clamped = index.coerceIn(0, items.lastIndex)
        selectedIndex = clamped
        val pad = CAPSULE_PADDING_DP * density
        val tabW = if (width > 0) (width - pad * TWO) / items.size.toFloat() else 0f
        val targetX = pad + tabW * (clamped + HALF)
        if (animate && width > 0) {
            lensXSpring.target = targetX
            if (!animating) {
                animating = true
                lastFrameNanos = 0L
                Choreographer.getInstance().postFrameCallback(this)
            }
        } else {
            lensXSpring.snapTo(targetX)
            invalidate()
        }
    }

    fun updateTheme(
        backdrop: LiquidGlassBackdrop?,
        textColor: Int,
        accentColor: Int,
        isDark: Boolean
    ) {
        this.backdrop = backdrop
        this.textColor = textColor
        this.accentColor = accentColor
        this.isDarkTheme = isDark
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (items.isNotEmpty() && w > 0) {
            val pad = CAPSULE_PADDING_DP * density
            val tabW = (w - pad * TWO) / items.size.toFloat()
            lensXSpring.snapTo(pad + tabW * (selectedIndex + HALF))
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (items.isEmpty() || width <= 0) return false

        touchX = event.x
        touchY = event.y
        val pad = CAPSULE_PADDING_DP * density
        val tabW = ((width - pad * TWO) / items.size.toFloat()).coerceAtLeast(1f)
        val tabIndex = ((event.x - pad) / tabW).toInt().coerceIn(0, items.lastIndex)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressSpring.target = 1f
                lensXSpring.target = pad + tabW * (tabIndex + HALF)
            }
            MotionEvent.ACTION_MOVE -> {
                lensXSpring.target = event.x.coerceIn(pad + tabW * HALF, width - pad - tabW * HALF)
            }
            MotionEvent.ACTION_UP -> {
                pressSpring.target = 0f
                val changed = tabIndex != selectedIndex
                selectedIndex = tabIndex
                lensXSpring.target = pad + tabW * (tabIndex + HALF)
                if (changed) onTabSelected?.invoke(tabIndex)
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> {
                pressSpring.target = 0f
                lensXSpring.target = pad + tabW * (selectedIndex + HALF)
            }
        }
        if (!animating) {
            animating = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    override fun doFrame(frameTimeNanos: Long) {
        val dt = if (lastFrameNanos == 0L) {
            MAX_DT_SECONDS
        } else {
            ((frameTimeNanos - lastFrameNanos) / NANOS_PER_SECOND).coerceAtMost(MAX_DT_SECONDS)
        }
        lastFrameNanos = frameTimeNanos

        val running = lensXSpring.step(dt) or pressSpring.step(dt)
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

        val outerRadius = height * HALF
        glassSpec.left = 0f
        glassSpec.top = 0f
        glassSpec.right = width.toFloat()
        glassSpec.bottom = height.toFloat()
        glassSpec.cornerRadiusPx = outerRadius
        glassSpec.backdrop = backdrop
        glassSpec.accentColor = accentColor
        glassSpec.isDark = isDarkTheme
        glassSpec.touchX = if (touchX == 0f) lensXSpring.value else touchX
        glassSpec.touchY = if (touchY == 0f) height * HALF else touchY
        glassSpec.touchStrength = pressSpring.value * HALF
        glassSpec.velocityX = 0f
        glassSpec.velocityY = 0f
        renderer.drawGlassRoundedRect(canvas, this, glassSpec)
        if (items.isEmpty()) return

        val pad = CAPSULE_PADDING_DP * density
        val lensPad = LENS_PADDING_DP * density
        val tabW = (width - pad * TWO) / items.size.toFloat()
        val velocityStretch = (abs(lensXSpring.velocity) / VELOCITY_STRETCH_NORM).coerceAtMost(MAX_VELOCITY_STRETCH)
        val sx = 1f + velocityStretch + pressSpring.value * PRESS_LENS_GROWTH
        val sy = if (sx > 0f) 1f / sqrt(sx) else 1f
        val lensHalfW = (tabW * HALF - lensPad) * sx
        val lensHalfH = ((height - pad * TWO) * HALF) * sy
        val lensCenterX = if (lensXSpring.value == 0f) pad + tabW * (selectedIndex + HALF) else lensXSpring.value
        val lensCenterY = height * HALF

        glassSpec.left = lensCenterX - lensHalfW
        glassSpec.top = lensCenterY - lensHalfH
        glassSpec.right = lensCenterX + lensHalfW
        glassSpec.bottom = lensCenterY + lensHalfH
        glassSpec.cornerRadiusPx = PILL_CORNER_DP * density
        glassSpec.touchX = lensCenterX
        glassSpec.touchY = lensCenterY
        glassSpec.touchStrength = HALF + pressSpring.value * HALF
        glassSpec.velocityX = lensXSpring.velocity
        renderer.drawGlassRoundedRect(canvas, this, glassSpec)
        drawTabItems(canvas, tabW, pad, lensCenterX)
    }

    private fun drawTabItems(canvas: Canvas, tabW: Float, pad: Float, lensCenterX: Float) {
        val iconSize = (ICON_SIZE_DP * density).roundToInt()
        val labelGap = LABEL_GAP_DP * density
        val totalContentH = iconSize + labelGap + textPaint.textSize
        val baseTop = (height - totalContentH) * HALF

        for (i in items.indices) {
            val item = items[i]
            val itemCx = pad + tabW * (i + HALF)
            val dist = abs(itemCx - lensCenterX)
            val proximity = (1f - (dist / tabW)).coerceIn(0f, 1f)
            val pullDir = if (itemCx < lensCenterX) 1f else -1f
            val pullX = pullDir * proximity * (1f - proximity) * (MAGNET_PULL_DP * density * TWO)
            val liftY = -proximity * MAGNET_LIFT_DP * density

            val itemColor = ColorUtils.blendARGB(
                ColorUtils.setAlphaComponent(textColor, INACTIVE_ALPHA),
                accentColor,
                proximity
            )
            val iconCx = (itemCx + pullX).roundToInt()
            val iconTop = (baseTop + liftY).roundToInt()

            item.icon.mutate().apply {
                setTint(itemColor)
                setBounds(iconCx - iconSize / 2, iconTop, iconCx + iconSize / 2, iconTop + iconSize)
                draw(canvas)
            }

            textPaint.color = ColorUtils.setAlphaComponent(
                itemColor,
                (INACTIVE_ALPHA + ((FULL_ALPHA - INACTIVE_ALPHA) * proximity)).roundToInt()
            )
            val labelText = TextUtils.ellipsize(
                item.label,
                textPaint,
                tabW - pad,
                TextUtils.TruncateAt.END
            ).toString()
            val textY = iconTop + iconSize + labelGap + textPaint.textSize * LABEL_BASELINE_SCALE
            canvas.drawText(labelText, itemCx + pullX, textY, textPaint)
        }
    }
}
