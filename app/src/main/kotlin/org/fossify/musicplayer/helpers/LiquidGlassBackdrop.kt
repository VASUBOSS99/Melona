package org.fossify.musicplayer.helpers

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.Shader
import androidx.core.graphics.ColorUtils

/**
 * Shared immutable blurred album-art backdrop and optical tint metadata for an Activity.
 * Created once per track/theme change and reused across all floating Liquid Glass lenses.
 */
class LiquidGlassBackdrop private constructor(
    val blurredBitmap: Bitmap,
    val shader: BitmapShader,
    val accentColor: Int,
    val isDark: Boolean
) {
    companion object {
        private const val DARK_DEFAULT_BG = 0xFF0B0D14.toInt()
        private const val LIGHT_DEFAULT_BG = 0xFFF5F7FA.toInt()
        private const val FALLBACK_BMP_SIZE = 16
        private const val TOP_GLOW_ALPHA_DARK = 0.28f
        private const val TOP_GLOW_ALPHA_LIGHT = 0.20f
        private const val COLOR_CHANNEL_MAX = 255f

        fun fromArtwork(
            sourceBitmap: Bitmap?,
            baseBackgroundColor: Int,
            fallbackAccentColor: Int
        ): LiquidGlassBackdrop {
            val isDark = LiquidGlassHelper.isDarkThemeColor(baseBackgroundColor)
            val accent = LiquidGlassBitmapHelper.extractAccentColor(sourceBitmap, fallbackAccentColor)
            val blurred = if (sourceBitmap != null && !sourceBitmap.isRecycled) {
                LiquidGlassBitmapHelper.createBlurredBackdrop(sourceBitmap)
            } else {
                createNeutralBackdrop(isDark, accent)
            }
            val shader = BitmapShader(blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            return LiquidGlassBackdrop(blurred, shader, accent, isDark)
        }

        private fun createNeutralBackdrop(isDark: Boolean, accentColor: Int): Bitmap {
            val base = if (isDark) DARK_DEFAULT_BG else LIGHT_DEFAULT_BG
            val tintRatio = if (isDark) TOP_GLOW_ALPHA_DARK else TOP_GLOW_ALPHA_LIGHT
            val topColor = ColorUtils.blendARGB(base, accentColor, tintRatio)
            val bmp = Bitmap.createBitmap(FALLBACK_BMP_SIZE, FALLBACK_BMP_SIZE, Bitmap.Config.ARGB_8888)
            for (y in 0 until FALLBACK_BMP_SIZE) {
                val t = y.toFloat() / (FALLBACK_BMP_SIZE - 1).toFloat()
                val rowColor = ColorUtils.blendARGB(topColor, base, t)
                for (x in 0 until FALLBACK_BMP_SIZE) {
                    bmp.setPixel(x, y, rowColor)
                }
            }
            return bmp
        }
    }

    val bitmapWidth: Float get() = blurredBitmap.width.toFloat().coerceAtLeast(1f)
    val bitmapHeight: Float get() = blurredBitmap.height.toFloat().coerceAtLeast(1f)

    fun tintRed(): Float = Color.red(accentColor) / COLOR_CHANNEL_MAX
    fun tintGreen(): Float = Color.green(accentColor) / COLOR_CHANNEL_MAX
    fun tintBlue(): Float = Color.blue(accentColor) / COLOR_CHANNEL_MAX
}
