package org.fossify.musicplayer.helpers

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import androidx.core.graphics.ColorUtils
import org.fossify.musicplayer.extensions.config
import kotlin.math.max

object LiquidGlassHelper {
    const val DEFAULT_MELONA_ACCENT = 0xFF3B9EFF.toInt()
    private const val ACCENT_CRIMSON = 0xFFFF4D6D.toInt()
    private const val ACCENT_EMERALD = 0xFF2EDB9B.toInt()
    private const val ACCENT_AMETHYST = 0xFF9B72FF.toInt()
    private const val ACCENT_AMBER = 0xFFFFB547.toInt()
    private const val ACCENT_ICE = 0xFFE8EEF5.toInt()

    private const val DARK_LUMINANCE_THRESHOLD = 0.5
    private const val READABLE_DARK_MIN_LUM = 0.38
    private const val READABLE_LIGHT_MAX_LUM = 0.45
    private const val LIFT_TO_WHITE = 0.52f
    private const val DROP_TO_BLACK = 0.38f
    private const val ROW_CORNER_DP = 14f
    private const val BORDER_WIDTH_DP = 1f

    // Luminous Obsidian & cool slate Frosted bases (avoids gloomy pitch-black wash)
    private const val OBSIDIAN_DARK_BASE = 0xFF0A0F1D.toInt()
    private const val FROST_DARK_BASE = 0xFF1A2438.toInt()
    private const val LIGHT_BASE_COLOR = 0xFFF3F6FC.toInt()

    private const val DARK_GLASS_ACCENT_BLEND = 0.18f
    private const val LIGHT_GLASS_ACCENT_BLEND = 0.12f
    private const val DARK_GLASS_ALPHA_CARD = 128
    private const val LIGHT_GLASS_ALPHA_CARD = 166
    private const val ACCENT_BORDER_ALPHA = 185
    private const val AMBIENT_TOP_TINT_DARK = 0.28f
    private const val AMBIENT_TOP_TINT_LIGHT = 0.22f
    private const val AMBIENT_MID_ALPHA_DARK = 152
    private const val AMBIENT_MID_ALPHA_LIGHT = 178
    private const val AMBIENT_BOTTOM_ALPHA_DARK = 176
    private const val AMBIENT_BOTTOM_ALPHA_LIGHT = 196
    private const val AMBIENT_NO_ART_ALPHA = 156
    private const val TRACK_ROW_ALPHA_DARK = 104
    private const val TRACK_ROW_ALPHA_LIGHT = 168
    private const val TRACK_ROW_SELECTED_ALPHA = 176
    private const val TRACK_ROW_BORDER_ALPHA_DARK = 64
    private const val TRACK_ROW_BORDER_ALPHA_LIGHT = 156
    private const val SELECTED_BLEND_MULTIPLIER = 2f
    private const val UNSELECTED_BLEND_DIVISOR = 2f

    @Volatile
    var activeGlassStyle: Int = GLASS_STYLE_OBSIDIAN

    @Volatile
    var activeAccentMode: Int = ACCENT_MODE_DEFAULT

    fun syncPreferences(context: Context) {
        activeGlassStyle = context.config.glassStyle
        activeAccentMode = context.config.accentColorMode
    }

    fun isObsidian(): Boolean = activeGlassStyle == GLASS_STYLE_OBSIDIAN

    fun resolveAccentColor(context: Context, artworkAccent: Int): Int {
        return when (context.config.accentColorMode) {
            ACCENT_MODE_ADAPTIVE -> if (artworkAccent != 0) artworkAccent else DEFAULT_MELONA_ACCENT
            ACCENT_MODE_CRIMSON -> ACCENT_CRIMSON
            ACCENT_MODE_EMERALD -> ACCENT_EMERALD
            ACCENT_MODE_AMETHYST -> ACCENT_AMETHYST
            ACCENT_MODE_AMBER -> ACCENT_AMBER
            ACCENT_MODE_ICE -> ACCENT_ICE
            else -> DEFAULT_MELONA_ACCENT
        }
    }

    fun readableAccent(accentColor: Int, isDark: Boolean): Int {
        val luminance = ColorUtils.calculateLuminance(accentColor)
        return when {
            isDark && luminance < READABLE_DARK_MIN_LUM ->
                ColorUtils.blendARGB(accentColor, Color.WHITE, LIFT_TO_WHITE)
            !isDark && luminance > READABLE_LIGHT_MAX_LUM ->
                ColorUtils.blendARGB(accentColor, Color.BLACK, DROP_TO_BLACK)
            else -> accentColor
        }
    }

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
        val surface = when {
            isDark && isObsidian() -> OBSIDIAN_DARK_BASE
            isDark -> FROST_DARK_BASE
            else -> LIGHT_BASE_COLOR
        }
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
        val anchor = when {
            isDark && isObsidian() -> OBSIDIAN_DARK_BASE
            isDark -> FROST_DARK_BASE
            else -> LIGHT_BASE_COLOR
        }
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
