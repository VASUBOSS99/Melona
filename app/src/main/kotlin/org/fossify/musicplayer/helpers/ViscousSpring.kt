package org.fossify.musicplayer.helpers

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Lightweight zero-allocation damped spring tuned for viscous liquid inertia.
 */
class ViscousSpring(
    initialValue: Float = 0f,
    var stiffness: Float = STIFFNESS_LENS,
    var dampingRatio: Float = DAMPING_LENS
) {
    companion object {
        const val STIFFNESS_LENS = 240f
        const val DAMPING_LENS = 0.80f
        const val STIFFNESS_SQUISH = 340f
        const val DAMPING_SQUISH = 0.74f
        const val STIFFNESS_ATTRACT = 290f
        const val DAMPING_ATTRACT = 0.86f
        private const val MAX_DT_SECONDS = 0.032f
        private const val VALUE_EPSILON = 0.002f
        private const val VELOCITY_EPSILON = 0.01f
    }

    var value: Float = initialValue
    var target: Float = initialValue
    var velocity: Float = 0f

    fun step(dtSeconds: Float): Boolean {
        val dt = dtSeconds.coerceIn(0f, MAX_DT_SECONDS)
        if (dt <= 0f) return !isSettled()

        val displacement = value - target
        val damping = 2f * dampingRatio * sqrt(stiffness)
        val acceleration = -stiffness * displacement - damping * velocity
        velocity += acceleration * dt
        value += velocity * dt

        if (isSettled()) {
            value = target
            velocity = 0f
            return false
        }
        return true
    }

    fun snapTo(newValue: Float) {
        value = newValue
        target = newValue
        velocity = 0f
    }

    fun isSettled(): Boolean {
        return abs(target - value) < VALUE_EPSILON && abs(velocity) < VELOCITY_EPSILON
    }
}
