package org.fossify.musicplayer.helpers

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

/**
 * Adds gentle spring-like micro-interaction scaling on press/release without intercepting click listeners.
 */
object MicroSpringHelper {
    private const val PRESS_DURATION_MS = 110L
    private const val RELEASE_DURATION_MS = 280L
    private const val RELEASE_OVERSHOOT = 1.6f
    const val SCALE_ROW = 0.982f
    const val SCALE_CARD = 0.955f
    const val SCALE_BUTTON = 0.92f

    private val pressInterpolator = DecelerateInterpolator()
    private val releaseInterpolator = OvershootInterpolator(RELEASE_OVERSHOOT)

    @SuppressLint("ClickableViewAccessibility")
    fun attachSpringPress(view: View, pressedScale: Float = SCALE_BUTTON) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate()
                    .scaleX(pressedScale)
                    .scaleY(pressedScale)
                    .setDuration(PRESS_DURATION_MS)
                    .setInterpolator(pressInterpolator)
                    .start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(RELEASE_DURATION_MS)
                    .setInterpolator(releaseInterpolator)
                    .start()
            }
            false
        }
    }
}
