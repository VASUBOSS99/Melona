package org.fossify.musicplayer.helpers

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import androidx.core.graphics.ColorUtils
import kotlin.math.max

object LiquidGlassHelper {
    private const val DARK_LUMINANCE_THRESHOLD = 0.5
    private const val CARD_CORNER_DP = 20f
    private const val ROW_CORNER_DP = 16f
    private const val PILL_CORNER_DP = 999f
    private const val BORDER_WIDTH_DP = 1f
    private const val CARD_ELEVATION_DP = 3f
    private const val PILL_ELEVATION_DP = 8f

    private const val DARK_BASE_COLOR = 0xFF0C0F17.toInt()
    private const val LIGHT_BASE_COLOR = 0xFFF4F6FB.toInt()

    private const val DARK_GLASS_ACCENT_BLEND = 0.20f
    private const val LIGHT_GLASS_ACCENT_BLEND = 0.14f
    private const val DARK_GLASS_TOP_HIGHLIGHT = 0.13f
    private const val LIGHT_GLASS_TOP_HIGHLIGHT = 0.34f
    private const val DARK_GLASS_ALPHA_CARD = 186
    private const val LIGHT_GLASS_ALPHA_CARD = 212
    private const val DARK_GLASS_ALPHA_PILL = 210
    private const val LIGHT_GLASS_ALPHA_PILL = 230
    private const val DARK_BORDER_ALPHA = 74
    private const val LIGHT_BORDER_ALPHA = 195
    private const val ACCENT_BORDER_ALPHA = 155
    private const val ACCENT_BUTTON_ALPHA_TOP = 168
    private const val ACCENT_BUTTON_ALPHA_BOTTOM = 124

    private const val AMBIENT_TOP_TINT_DARK = 0.34f
    private const val AMBIENT_TOP_TINT_LIGHT = 0.22f
    private const val AMBIENT_MID_ALPHA_DARK = 220
    private const val AMBIENT_MID_ALPHA_LIGHT = 218
    private const val AMBIENT_BOTTOM_ALPHA_DARK = 242
    private const val AMBIENT_BOTTOM_ALPHA_LIGHT = 240
    private const val AMBIENT_NO_ART_ALPHA = 255
    private const val TRACK_ROW_ALPHA_DARK = 112
    private const val TRACK_ROW_ALPHA_LIGHT = 178
    private const val TRACK_ROW_SELECTED_ALPHA = 185
    private const val TRACK_ROW_BORDER_ALPHA_DARK = 42
    private const val TRACK_ROW_BORDER_ALPHA_LIGHT = 160
    private const val SELECTED_BLEND_MULTIPLIER = 2f
    private const val UNSELECTED_BLEND_DIVISOR = 2f

    fun isDarkThemeColor(backgroundColor: Int): Boolean {
        return ColorUtils.calculateLuminance(backgroundColor) < DARK_LUMINANCE_THRESHOLD
    }

    fun applyGlassCard(
        view: View,
        baseBackgroundColor: Int,
        accentColor: Int,
        cornerRadiusDp: Float = CARD_CORNER_DP
    ) {
        view.background = createGlassDrawable(
            context = view.context,
            baseBackgroundColor = baseBackgroundColor,
            accentColor = accentColor,
            cornerRadiusDp = cornerRadiusDp,
            isPill = false
        )
        view.clipToOutline = true
        view.elevation = dpToPx(view.context, CARD_ELEVATION_DP)
    }

    fun applyGlassPill(
        view: View,
        baseBackgroundColor: Int,
        accentColor: Int,
        elevationDp: Float = PILL_ELEVATION_DP
    ) {
        view.background = createGlassDrawable(
            context = view.context,
            baseBackgroundColor = baseBackgroundColor,
            accentColor = accentColor,
            cornerRadiusDp = PILL_CORNER_DP,
            isPill = true
        )
        view.clipToOutline = true
        view.elevation = dpToPx(view.context, elevationDp)
    }

    fun applyGlassAccentButton(view: View, baseBackgroundColor: Int, accentColor: Int) {
        val isDark = isDarkThemeColor(baseBackgroundColor)
        val highlightRatio = if (isDark) DARK_GLASS_TOP_HIGHLIGHT else LIGHT_GLASS_TOP_HIGHLIGHT
        val topTint = ColorUtils.blendARGB(accentColor, Color.WHITE, highlightRatio)
        val topColor = ColorUtils.setAlphaComponent(topTint, ACCENT_BUTTON_ALPHA_TOP)
        val bottomColor = ColorUtils.setAlphaComponent(accentColor, ACCENT_BUTTON_ALPHA_BOTTOM)
        val borderAlpha = if (isDark) ACCENT_BORDER_ALPHA else LIGHT_BORDER_ALPHA
        val borderColor = ColorUtils.setAlphaComponent(Color.WHITE, borderAlpha)

        val colors = intArrayOf(topColor, bottomColor)
        val drawable = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors).apply {
            cornerRadius = dpToPx(view.context, PILL_CORNER_DP)
            setStroke(max(1, dpToPx(view.context, BORDER_WIDTH_DP).toInt()), borderColor)
        }
        view.background = drawable
        view.clipToOutline = true
        view.elevation = dpToPx(view.context, CARD_ELEVATION_DP)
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

    private fun createGlassDrawable(
        context: Context,
        baseBackgroundColor: Int,
        accentColor: Int,
        cornerRadiusDp: Float,
        isPill: Boolean
    ): Drawable {
        val isDark = isDarkThemeColor(baseBackgroundColor)
        val neutralBase = if (isDark) DARK_BASE_COLOR else LIGHT_BASE_COLOR
        val blendRatio = if (isDark) DARK_GLASS_ACCENT_BLEND else LIGHT_GLASS_ACCENT_BLEND
        val tintedBase = ColorUtils.blendARGB(neutralBase, accentColor, blendRatio)
        val specularTint = ColorUtils.blendARGB(
            tintedBase,
            Color.WHITE,
            if (isDark) DARK_GLASS_TOP_HIGHLIGHT else LIGHT_GLASS_TOP_HIGHLIGHT
        )

        val alpha = when {
            isPill && isDark -> DARK_GLASS_ALPHA_PILL
            isPill && !isDark -> LIGHT_GLASS_ALPHA_PILL
            isDark -> DARK_GLASS_ALPHA_CARD
            else -> LIGHT_GLASS_ALPHA_CARD
        }

        val topColor = ColorUtils.setAlphaComponent(specularTint, alpha)
        val bottomColor = ColorUtils.setAlphaComponent(tintedBase, alpha)
        val borderColor = ColorUtils.setAlphaComponent(
            ColorUtils.blendARGB(Color.WHITE, accentColor, blendRatio),
            if (isDark) DARK_BORDER_ALPHA else LIGHT_BORDER_ALPHA
        )

        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(topColor, bottomColor)).apply {
            cornerRadius = dpToPx(context, cornerRadiusDp)
            setStroke(max(1, dpToPx(context, BORDER_WIDTH_DP).toInt()), borderColor)
        }
    }

    private fun dpToPx(context: Context, dp: Float): Float {
        return dp * context.resources.displayMetrics.density
    }
}
