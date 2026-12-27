package org.fossify.musicplayer.helpers

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator

/**
 * Spatial 3D album-art tilt parallax and beat-reactive glow pulse helpers for TrackActivity.
 */
object TrackVisualEffectsHelper {
    private const val CAMERA_DISTANCE_SCALE = 8000f
    private const val MAX_TILT_DEG = 8.5f
    private const val TILT_PRESS_SCALE = 1.02f
    private const val RETURN_MS = 320L
    private const val OVERSHOOT = 1.25f
    private const val HALF = 0.5f
    private const val GLOW_BASE_ALPHA = 0.58f
    private const val GLOW_BEAT_ALPHA = 0.36f
    private const val GLOW_BEAT_SCALE = 0.12f

    @SuppressLint("ClickableViewAccessibility")
    fun attachArtTiltParallax(artCard: View) {
        artCard.cameraDistance = CAMERA_DISTANCE_SCALE * artCard.resources.displayMetrics.density
        val returnInterpolator = OvershootInterpolator(OVERSHOOT)
        artCard.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    val w = view.width.toFloat().coerceAtLeast(1f)
                    val h = view.height.toFloat().coerceAtLeast(1f)
                    val nx = ((event.x / w) - HALF) * 2f
                    val ny = ((event.y / h) - HALF) * 2f
                    view.animate().cancel()
                    view.rotationY = (nx * MAX_TILT_DEG).coerceIn(-MAX_TILT_DEG, MAX_TILT_DEG)
                    view.rotationX = (-ny * MAX_TILT_DEG).coerceIn(-MAX_TILT_DEG, MAX_TILT_DEG)
                    view.scaleX = TILT_PRESS_SCALE
                    view.scaleY = TILT_PRESS_SCALE
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.animate()
                        .rotationX(0f)
                        .rotationY(0f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(RETURN_MS)
                        .setInterpolator(returnInterpolator)
                        .start()
                }
            }
            true
        }
    }

    fun applyBeatPulse(glowView: View, beatEnergy: Float) {
        val b = beatEnergy.coerceIn(0f, 1f)
        glowView.alpha = (GLOW_BASE_ALPHA + b * GLOW_BEAT_ALPHA).coerceIn(0f, 1f)
        val scale = 1f + b * GLOW_BEAT_SCALE
        glowView.scaleX = scale
        glowView.scaleY = scale
    }
}
