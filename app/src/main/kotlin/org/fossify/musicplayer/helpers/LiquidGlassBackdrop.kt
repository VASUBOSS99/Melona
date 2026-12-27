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
    val isDark: Boolean,
    val palette: IntArray
) {
    companion object {
        private const val DARK_OBSIDIAN_BG = 0xFF0C1222.toInt()
        private const val DARK_FROST_BG = 0xFF1A2540.toInt()
        private const val LIGHT_DEFAULT_BG = 0xFFEEF4FC.toInt()
        private const val AURORA_CYAN = 0xFF28D7F7.toInt()
        private const val AURORA_VIOLET = 0xFF8C62FF.toInt()
        private const val FALLBACK_BMP_SIZE = 64
        private const val ORB_ONE_X = 0.22f
        private const val ORB_ONE_Y = 0.16f
        private const val ORB_ONE_RADIUS = 0.72f
        private const val ORB_TWO_X = 0.84f
        private const val ORB_TWO_Y = 0.48f
        private const val ORB_TWO_RADIUS = 0.66f
        private const val ORB_THREE_X = 0.28f
        private const val ORB_THREE_Y = 0.86f
        private const val ORB_THREE_RADIUS = 0.70f
        private const val ORB_ONE_ALPHA_DARK = 160
        private const val ORB_ONE_ALPHA_LIGHT = 110
        private const val ORB_TWO_ALPHA_DARK = 112
        private const val ORB_TWO_ALPHA_LIGHT = 88
        private const val ORB_THREE_ALPHA_DARK = 122
        private const val ORB_THREE_ALPHA_LIGHT = 94
        private const val COLOR_CHANNEL_MAX = 255f

        fun fromArtwork(
            sourceBitmap: Bitmap?,
            baseBackgroundColor: Int,
            fallbackAccentColor: Int
        ): LiquidGlassBackdrop {
            val isDark = LiquidGlassHelper.isDarkThemeColor(baseBackgroundColor)
            val palette = LiquidGlassBitmapHelper.extractPalette(sourceBitmap, fallbackAccentColor)
            val accent = palette.firstOrNull() ?: fallbackAccentColor
            val blurred = if (sourceBitmap != null && !sourceBitmap.isRecycled) {
                LiquidGlassBitmapHelper.createBlurredBackdrop(sourceBitmap)
            } else {
                createNeutralBackdrop(isDark, accent)
            }
            val shader = BitmapShader(blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            return LiquidGlassBackdrop(blurred, shader, accent, isDark, palette)
        }

        private fun createNeutralBackdrop(isDark: Boolean, accentColor: Int): Bitmap {
            val base = when {
                isDark && LiquidGlassHelper.isObsidian() -> DARK_OBSIDIAN_BG
                isDark -> DARK_FROST_BG
                else -> LIGHT_DEFAULT_BG
            }
            val size = FALLBACK_BMP_SIZE
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            canvas.drawColor(base)

            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            drawAuroraOrb(
                canvas, paint, size.toFloat(), ORB_ONE_X, ORB_ONE_Y, ORB_ONE_RADIUS,
                ColorUtils.setAlphaComponent(accentColor, if (isDark) ORB_ONE_ALPHA_DARK else ORB_ONE_ALPHA_LIGHT)
            )
            drawAuroraOrb(
                canvas, paint, size.toFloat(), ORB_TWO_X, ORB_TWO_Y, ORB_TWO_RADIUS,
                ColorUtils.setAlphaComponent(AURORA_CYAN, if (isDark) ORB_TWO_ALPHA_DARK else ORB_TWO_ALPHA_LIGHT)
            )
            drawAuroraOrb(
                canvas, paint, size.toFloat(), ORB_THREE_X, ORB_THREE_Y, ORB_THREE_RADIUS,
                ColorUtils.setAlphaComponent(AURORA_VIOLET, if (isDark) ORB_THREE_ALPHA_DARK else ORB_THREE_ALPHA_LIGHT)
            )
            return bmp
        }

        private fun drawAuroraOrb(
            canvas: android.graphics.Canvas,
            paint: android.graphics.Paint,
            size: Float,
            cxRatio: Float,
            cyRatio: Float,
            radiusRatio: Float,
            centerColor: Int
        ) {
            val cx = size * cxRatio
            val cy = size * cyRatio
            val radius = size * radiusRatio
            paint.shader = android.graphics.RadialGradient(
                cx,
                cy,
                radius,
                centerColor,
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius, paint)
            paint.shader = null
        }
    }

    val bitmapWidth: Float get() = blurredBitmap.width.toFloat().coerceAtLeast(1f)
    val bitmapHeight: Float get() = blurredBitmap.height.toFloat().coerceAtLeast(1f)

    fun tintRed(): Float = Color.red(accentColor) / COLOR_CHANNEL_MAX
    fun tintGreen(): Float = Color.green(accentColor) / COLOR_CHANNEL_MAX
    fun tintBlue(): Float = Color.blue(accentColor) / COLOR_CHANNEL_MAX
}
