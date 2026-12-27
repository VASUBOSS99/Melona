package org.fossify.musicplayer.helpers

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object LiquidGlassBitmapHelper {
    private const val SAMPLE_SIZE = 24
    private const val BACKDROP_SAMPLE_SIZE = 72
    private const val BLUR_RADIUS = 8
    private const val BLUR_PASSES = 2
    private const val NATIVE_BLUR_RADIUS = 56f

    private const val HSV_ARRAY_SIZE = 3
    private const val MIN_SATURATION = 0.24f
    private const val MIN_VALUE = 0.20f
    private const val MAX_VALUE = 0.96f
    private const val HUE_BUCKETS = 12
    private const val HUE_DEGREES = 360f
    private const val SATURATION_WEIGHT = 2.0f
    private const val MIN_ALPHA_VISIBLE = 128

    private const val FULL_BYTE_MASK = 0xFF
    private const val SHIFT_RED = 16
    private const val SHIFT_GREEN = 8

    fun extractBitmapFromDrawable(drawable: Drawable?): Bitmap? {
        if (drawable == null) return null
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }

        val width = max(1, min(SAMPLE_SIZE, drawable.intrinsicWidth))
        val height = max(1, min(SAMPLE_SIZE, drawable.intrinsicHeight))
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(canvas)
        return bitmap
    }

    fun extractAccentColor(bitmap: Bitmap?, fallbackColor: Int): Int {
        if (bitmap == null || bitmap.isRecycled) return fallbackColor

        val scaled = Bitmap.createScaledBitmap(bitmap, SAMPLE_SIZE, SAMPLE_SIZE, true)
        val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
        scaled.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
        if (scaled != bitmap) {
            scaled.recycle()
        }

        val scores = FloatArray(HUE_BUCKETS)
        val redSums = FloatArray(HUE_BUCKETS)
        val greenSums = FloatArray(HUE_BUCKETS)
        val blueSums = FloatArray(HUE_BUCKETS)
        val weightSums = FloatArray(HUE_BUCKETS)
        val hsv = FloatArray(HSV_ARRAY_SIZE)

        for (pixel in pixels) {
            if (Color.alpha(pixel) >= MIN_ALPHA_VISIBLE) {
                Color.colorToHSV(pixel, hsv)
                val saturation = hsv[1]
                val value = hsv[2]
                if (saturation >= MIN_SATURATION && value in MIN_VALUE..MAX_VALUE) {
                    val bucket = ((hsv[0] / HUE_DEGREES) * HUE_BUCKETS).toInt().coerceIn(0, HUE_BUCKETS - 1)
                    val weight = saturation * SATURATION_WEIGHT + value
                    scores[bucket] += weight
                    redSums[bucket] += Color.red(pixel) * weight
                    greenSums[bucket] += Color.green(pixel) * weight
                    blueSums[bucket] += Color.blue(pixel) * weight
                    weightSums[bucket] += weight
                }
            }
        }

        val bestBucket = findBestBucket(scores)
        if (bestBucket == -1 || weightSums[bestBucket] <= 0f) {
            return fallbackColor
        }

        val totalWeight = weightSums[bestBucket]
        return Color.rgb(
            (redSums[bestBucket] / totalWeight).roundToInt().coerceIn(0, FULL_BYTE_MASK),
            (greenSums[bestBucket] / totalWeight).roundToInt().coerceIn(0, FULL_BYTE_MASK),
            (blueSums[bestBucket] / totalWeight).roundToInt().coerceIn(0, FULL_BYTE_MASK)
        )
    }

    private fun findBestBucket(scores: FloatArray): Int {
        var bestBucket = -1
        var bestScore = 0f
        for (i in 0 until HUE_BUCKETS) {
            if (scores[i] > bestScore) {
                bestScore = scores[i]
                bestBucket = i
            }
        }
        return bestBucket
    }

    fun createBlurredBackdrop(source: Bitmap): Bitmap {
        val scaled = Bitmap.createScaledBitmap(source, BACKDROP_SAMPLE_SIZE, BACKDROP_SAMPLE_SIZE, true)
        val width = scaled.width
        val height = scaled.height
        val input = IntArray(width * height)
        val output = IntArray(width * height)
        scaled.getPixels(input, 0, width, 0, 0, width, height)
        if (scaled != source) {
            scaled.recycle()
        }

        repeat(BLUR_PASSES) {
            boxBlurHorizontal(input, output, width, height, BLUR_RADIUS)
            boxBlurVertical(output, input, width, height, BLUR_RADIUS)
        }

        return Bitmap.createBitmap(input, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun boxBlurHorizontal(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int) {
        val windowSize = radius * 2 + 1
        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (dx in -radius..radius) {
                    val sampleX = (x + dx).coerceIn(0, width - 1)
                    val color = src[rowOffset + sampleX]
                    rSum += (color shr SHIFT_RED) and FULL_BYTE_MASK
                    gSum += (color shr SHIFT_GREEN) and FULL_BYTE_MASK
                    bSum += color and FULL_BYTE_MASK
                }
                dst[rowOffset + x] = Color.rgb(rSum / windowSize, gSum / windowSize, bSum / windowSize)
            }
        }
    }

    private fun boxBlurVertical(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int) {
        val windowSize = radius * 2 + 1
        for (x in 0 until width) {
            for (y in 0 until height) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (dy in -radius..radius) {
                    val sampleY = (y + dy).coerceIn(0, height - 1)
                    val color = src[sampleY * width + x]
                    rSum += (color shr SHIFT_RED) and FULL_BYTE_MASK
                    gSum += (color shr SHIFT_GREEN) and FULL_BYTE_MASK
                    bSum += color and FULL_BYTE_MASK
                }
                dst[y * width + x] = Color.rgb(rSum / windowSize, gSum / windowSize, bSum / windowSize)
            }
        }
    }

    fun applyNativeBlur(view: View, radiusPx: Float = NATIVE_BLUR_RADIUS) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            view.setRenderEffect(RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP))
        }
    }
}
