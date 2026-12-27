package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.Choreographer
import android.view.MotionEvent
import android.widget.LinearLayout
import androidx.core.view.isVisible
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.musicplayer.helpers.DropletBounds
import org.fossify.musicplayer.helpers.LiquidGlassBackdrop
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.helpers.LiquidMetaballRenderer
import org.fossify.musicplayer.helpers.MetaballDrawSpec
import org.fossify.musicplayer.helpers.ViscousSpring
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Interactive cluster of up to 3 glass droplet buttons that react to touch and each other
 * like viscous water droplets: compressing, pulling neighbors via surface tension, and
 * fusing with a refracting metaball meniscus bridge.
 */
class LiquidDropletCluster @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr), Choreographer.FrameCallback {

    companion object {
        private const val MAX_DROPLETS = 3
        private const val HALF = 0.5f
        private const val PRESS_SQUASH = 0.10f
        private const val NEIGHBOR_PULL_DP = 5.5f
        private const val NEIGHBOR_STRETCH = 0.05f
        private const val NANOS_PER_SECOND = 1_000_000_000f
        private const val MAX_DT_SECONDS = 0.032f
        private const val DROPLET_INSET_DP = 2f
    }

    private class DropletPhysics {
        val press = ViscousSpring(0f, ViscousSpring.STIFFNESS_SQUISH, ViscousSpring.DAMPING_SQUISH)
        val pullX = ViscousSpring(0f, ViscousSpring.STIFFNESS_ATTRACT, ViscousSpring.DAMPING_ATTRACT)
        val stretch = ViscousSpring(1f, ViscousSpring.STIFFNESS_SQUISH, ViscousSpring.DAMPING_SQUISH)
    }

    private val renderer = LiquidMetaballRenderer(context)
    private val physics = Array(MAX_DROPLETS) { DropletPhysics() }
    private val dropletBounds = Array(MAX_DROPLETS) { DropletBounds() }
    private val metaballSpec = MetaballDrawSpec(dropletBounds)
    private val mergeSpring = ViscousSpring(0f, ViscousSpring.STIFFNESS_LENS, ViscousSpring.DAMPING_LENS)
    private val touchStrengthSpring = ViscousSpring(0f, ViscousSpring.STIFFNESS_LENS, ViscousSpring.DAMPING_LENS)

    private var backdrop: LiquidGlassBackdrop? = null
    private var accentColor: Int = context.getProperPrimaryColor()
    private var isDarkTheme: Boolean = LiquidGlassHelper.isDarkThemeColor(context.getProperBackgroundColor())
    private var activeIndex: Int = -1
    private var touchX: Float = 0f
    private var touchY: Float = 0f
    private var lastFrameNanos: Long = 0L
    private var animating: Boolean = false

    init {
        orientation = HORIZONTAL
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    fun configureGlass(backdrop: LiquidGlassBackdrop?, accentColor: Int, isDark: Boolean) {
        this.backdrop = backdrop
        this.accentColor = accentColor
        this.isDarkTheme = isDark
        invalidate()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        return ev.actionMasked == MotionEvent.ACTION_DOWN || super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val count = minOf(childCount, MAX_DROPLETS)
        if (count == 0) return false

        touchX = event.x
        touchY = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val nearest = findNearestChildIndex(event.x, count)
                updateAttractionTargets(nearest, count, active = true)
                startSpringLoop()
            }
            MotionEvent.ACTION_UP -> {
                val targetIndex = if (activeIndex in 0 until count) {
                    activeIndex
                } else {
                    findNearestChildIndex(event.x, count)
                }
                activeIndex = targetIndex
                performClick()
                updateAttractionTargets(-1, count, active = false)
                startSpringLoop()
            }
            MotionEvent.ACTION_CANCEL -> {
                updateAttractionTargets(-1, count, active = false)
                startSpringLoop()
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        val handledBySuper = super.performClick()
        val count = minOf(childCount, MAX_DROPLETS)
        if (activeIndex in 0 until count) {
            val child = getChildAt(activeIndex)
            if (child.isEnabled && child.isVisible) {
                child.performClick()
                return true
            }
        }
        return handledBySuper
    }

    private fun findNearestChildIndex(x: Float, count: Int): Int {
        var bestIdx = 0
        var bestDist = Float.MAX_VALUE
        for (i in 0 until count) {
            val child = getChildAt(i)
            if (!child.isVisible) continue
            val center = (child.left + child.right) * HALF
            val dist = abs(x - center)
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun updateAttractionTargets(selectedIndex: Int, count: Int, active: Boolean) {
        activeIndex = selectedIndex
        val pullPx = NEIGHBOR_PULL_DP * resources.displayMetrics.density
        mergeSpring.target = if (active) 1f else 0f
        touchStrengthSpring.target = if (active) 1f else 0f

        for (i in 0 until count) {
            val p = physics[i]
            if (active && i == selectedIndex) {
                p.press.target = 1f
                p.pullX.target = 0f
                p.stretch.target = 1f - PRESS_SQUASH
            } else if (active && selectedIndex >= 0) {
                val direction = if (i < selectedIndex) 1f else -1f
                val distance = abs(i - selectedIndex)
                val falloff = if (distance == 1) 1f else HALF
                p.press.target = 0f
                p.pullX.target = direction * pullPx * falloff
                p.stretch.target = 1f + NEIGHBOR_STRETCH * falloff
            } else {
                p.press.target = 0f
                p.pullX.target = 0f
                p.stretch.target = 1f
            }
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

        var anyRunning = mergeSpring.step(dt) or touchStrengthSpring.step(dt)
        val count = minOf(childCount, MAX_DROPLETS)

        for (i in 0 until count) {
            val p = physics[i]
            val stepRunning = p.press.step(dt) or p.pullX.step(dt) or p.stretch.step(dt)
            anyRunning = anyRunning or stepRunning

            val child = getChildAt(i)
            val sx = p.stretch.value
            val sy = if (sx > 0f) 1f / sqrt(sx) else 1f
            child.translationX = p.pullX.value
            child.scaleX = sx
            child.scaleY = sy
        }

        invalidate()
        if (anyRunning) {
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
        val count = minOf(childCount, MAX_DROPLETS)
        if (count == 0) {
            super.onDraw(canvas)
            return
        }

        val inset = DROPLET_INSET_DP * resources.displayMetrics.density
        var visibleCount = 0
        for (i in 0 until count) {
            val child = getChildAt(i)
            if (!child.isVisible) continue

            val p = physics[i]
            val sx = p.stretch.value
            val sy = if (sx > 0f) 1f / sqrt(sx) else 1f
            val baseHalfW = ((child.right - child.left) * HALF - inset).coerceAtLeast(1f)
            val baseHalfH = ((child.bottom - child.top) * HALF - inset).coerceAtLeast(1f)
            val bounds = dropletBounds[visibleCount]
            bounds.centerX = (child.left + child.right) * HALF + p.pullX.value
            bounds.centerY = (child.top + child.bottom) * HALF
            bounds.halfW = baseHalfW * sx
            bounds.halfH = baseHalfH * sy
            bounds.radius = minOf(bounds.halfW, bounds.halfH)
            visibleCount++
        }

        metaballSpec.count = visibleCount
        metaballSpec.mergeStrength = mergeSpring.value
        metaballSpec.backdrop = backdrop
        metaballSpec.accentColor = accentColor
        metaballSpec.isDark = isDarkTheme
        metaballSpec.touchX = if (touchX == 0f) width * HALF else touchX
        metaballSpec.touchY = if (touchY == 0f) height * HALF else touchY
        metaballSpec.touchStrength = touchStrengthSpring.value
        renderer.drawDroplets(canvas, this, metaballSpec)
        super.onDraw(canvas)
    }
}
