package org.fossify.musicplayer.helpers

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import androidx.core.graphics.ColorUtils
import kotlin.math.max

object LiquidGlassHelper {
    private const val DARK_LUMINANCE_THRESHOLD = 0.5
    private const val ROW_CORNER_DP = 14f
    private const val BORDER_WIDTH_DP = 1f

    private const val DARK_BASE_COLOR = 0xFF0B0D14.toInt()
    private const val LIGHT_BASE_COLOR = 0xFFF5F7FA.toInt()

    private const val DARK_GLASS_ACCENT_BLEND = 0.18f
    private const val LIGHT_GLASS_ACCENT_BLEND = 0.12f
    private const val DARK_GLASS_ALPHA_CARD = 178
    private const val LIGHT_GLASS_ALPHA_CARD = 212
    private const val ACCENT_BORDER_ALPHA = 155
    private const val AMBIENT_TOP_TINT_DARK = 0.30f
    private const val AMBIENT_TOP_TINT_LIGHT = 0.20f
    private const val AMBIENT_MID_ALPHA_DARK = 224
    private const val AMBIENT_MID_ALPHA_LIGHT = 222
    private const val AMBIENT_BOTTOM_ALPHA_DARK = 244
    private const val AMBIENT_BOTTOM_ALPHA_LIGHT = 242
    private const val AMBIENT_NO_ART_ALPHA = 255
    private const val TRACK_ROW_ALPHA_DARK = 112
    private const val TRACK_ROW_ALPHA_LIGHT = 178
    private const val TRACK_ROW_SELECTED_ALPHA = 176
    private const val TRACK_ROW_BORDER_ALPHA_DARK = 38
    private const val TRACK_ROW_BORDER_ALPHA_LIGHT = 150
    private const val SELECTED_BLEND_MULTIPLIER = 2f
    private const val UNSELECTED_BLEND_DIVISOR = 2f

    fun isDarkThemeColor(backgroundColor: Int): Boolean {
        return ColorUtils.calculateLuminance(backgroundColor) < DARK_LUMINANCE_THRESHOLD
    }

    fun createTrackRowGlass(
        context: Context,
        baseBackgroundColor: Int,
        accentColor: Int,
        isSelected: Boolean,
        cornerRadiusDp: Float = ROW_CORNER_DP
    ): Drawable {
        val isDark = isDarkThemeColor(baseBackgroundColor)
        val surface = if (isDark) DARK_BASE_COLOR else LIGHT_BASE_COLOR
        val blendRatio = if (isSelected) {
            DARK_GLASS_ACCENT_BLEND * SELECTED_BLEND_MULTIPLIER
        } else {
            LIGHT_GLASS_ACCENT_BLEND / UNSELECTED_BLEND_DIVISOR
        }
        val tinted = ColorUtils.blendARGB(surface, accentColor, blendRatio)
        val alpha = when {
            isSelected -> TRACK_ROW_SELECTED_ALPHA
            isDark -> TRACK_ROW_ALPHA_DARK
            else -> TRACK_ROW_ALPHA_LIGHT
        }
        val borderAlpha = if (isSelected) {
            ACCENT_BORDER_ALPHA
        } else if (isDark) {
            TRACK_ROW_BORDER_ALPHA_DARK
        } else {
            TRACK_ROW_BORDER_ALPHA_LIGHT
        }
        val borderColor = ColorUtils.setAlphaComponent(if (isSelected) accentColor else Color.WHITE, borderAlpha)
        return GradientDrawable().apply {
            setColor(ColorUtils.setAlphaComponent(tinted, alpha))
            cornerRadius = dpToPx(context, cornerRadiusDp)
            setStroke(max(1, dpToPx(context, BORDER_WIDTH_DP).toInt()), borderColor)
        }
    }

    fun createAmbientScrimDrawable(
        baseBackgroundColor: Int,
        accentColor: Int,
        hasArtwork: Boolean
    ): Drawable {
        val isDark = isDarkThemeColor(baseBackgroundColor)
        val anchor = if (isDark) DARK_BASE_COLOR else LIGHT_BASE_COLOR
        val topMix = ColorUtils.blendARGB(
            anchor,
            accentColor,
            if (isDark) AMBIENT_TOP_TINT_DARK else AMBIENT_TOP_TINT_LIGHT
        )
        val midMix = ColorUtils.blendARGB(
            anchor,
            accentColor,
            if (isDark) DARK_GLASS_ACCENT_BLEND else LIGHT_GLASS_ACCENT_BLEND
        )

        val colors = if (hasArtwork) {
            val topAlpha = if (isDark) DARK_GLASS_ALPHA_CARD else LIGHT_GLASS_ALPHA_CARD
            val midAlpha = if (isDark) AMBIENT_MID_ALPHA_DARK else AMBIENT_MID_ALPHA_LIGHT
            val bottomAlpha = if (isDark) AMBIENT_BOTTOM_ALPHA_DARK else AMBIENT_BOTTOM_ALPHA_LIGHT
            intArrayOf(
                ColorUtils.setAlphaComponent(topMix, topAlpha),
                ColorUtils.setAlphaComponent(midMix, midAlpha),
                ColorUtils.setAlphaComponent(anchor, bottomAlpha)
            )
        } else {
            intArrayOf(
                ColorUtils.setAlphaComponent(topMix, AMBIENT_NO_ART_ALPHA),
                ColorUtils.setAlphaComponent(midMix, AMBIENT_NO_ART_ALPHA),
                ColorUtils.setAlphaComponent(anchor, AMBIENT_NO_ART_ALPHA)
            )
        }
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors)
    }

    private fun dpToPx(context: Context, dp: Float): Float {
        return dp * context.resources.displayMetrics.density
    }
}
