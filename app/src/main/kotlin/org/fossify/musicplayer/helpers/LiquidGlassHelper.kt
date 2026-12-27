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

    private const val BASE_GLOW_ALPHA = 18
    private const val ELEV_GLOW_ALPHA = 32
    private const val FLOAT_GLOW_ALPHA = 54
    private const val ACCENT_RIM_ALPHA = 128

    fun createLayeredGlass(
        context: Context,
        baseBackgroundColor: Int,
        accentColor: Int,
        tier: GlassTier = GlassTier.ELEVATED,
        isSelected: Boolean = false,
        cornerRadiusDp: Float = ROW_CORNER_DP
    ): Drawable {
        val isDark = isDarkThemeColor(baseBackgroundColor)
        val surface = if (isDark && isObsidian()) {
            OBSIDIAN_DARK_BASE
        } else if (isDark) {
            FROST_DARK_BASE
        } else {
            LIGHT_BASE_COLOR
        }
        val tinted = ColorUtils.blendARGB(surface, accentColor, resolveTierBlend(tier, isSelected))
        val alpha = resolveTierAlpha(tier, isDark, isSelected)
        val (startColor, endColor) = resolveBorderPair(tier, isDark, isSelected, accentColor)
        val glowAlpha = intArrayOf(BASE_GLOW_ALPHA, ELEV_GLOW_ALPHA, FLOAT_GLOW_ALPHA)[tier.ordinal]
        val accentMid = if (isSelected) {
            ColorUtils.setAlphaComponent(accentColor, ACCENT_BORDER_ALPHA)
        } else if (tier == GlassTier.FLOATING) {
            ColorUtils.setAlphaComponent(accentColor, ACCENT_RIM_ALPHA / 2)
        } else {
            Color.TRANSPARENT
        }
        return GlassSurfaceDrawable(
            cornerRadiusPx = dpToPx(context, cornerRadiusDp),
            fillColor = ColorUtils.setAlphaComponent(tinted, alpha),
            borderStartColor = startColor,
            borderEndColor = endColor,
            strokeWidthPx = max(1f, dpToPx(context, BORDER_WIDTH_DP)),
            innerGlowAlpha = glowAlpha,
            accentRimColor = accentMid
        )
    }

    fun createTrackRowGlass(
        context: Context,
        baseBackgroundColor: Int,
        accentColor: Int,
        isSelected: Boolean,
        cornerRadiusDp: Float = ROW_CORNER_DP
    ): Drawable = createLayeredGlass(
        context = context,
        baseBackgroundColor = baseBackgroundColor,
        accentColor = accentColor,
        tier = GlassTier.ELEVATED,
        isSelected = isSelected,
        cornerRadiusDp = cornerRadiusDp
    )

    fun applyElevatedGlassRow(
        view: android.view.View,
        accentColor: Int,
        isSelected: Boolean,
        cornerRadiusDp: Float = ROW_CORNER_DP,
        scale: Float = MicroSpringHelper.SCALE_ROW
    ) {
        val ctx = view.context
        val bg = Color.parseColor("#0A0F1D")
        val properBg = try {
            val method = ctx.javaClass.getMethod("getProperBackgroundColor")
            method.invoke(ctx) as? Int ?: bg
        } catch (ignored: Exception) {
            bg
        }
        view.background = createLayeredGlass(
            context = ctx,
            baseBackgroundColor = properBg,
            accentColor = accentColor,
            tier = GlassTier.ELEVATED,
            isSelected = isSelected,
            cornerRadiusDp = cornerRadiusDp
        )
        view.clipToOutline = true
        MicroSpringHelper.attachSpringPress(view, scale)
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

private const val TOP_SELECTED_ALPHA = 176
private const val TOP_BASE_ALPHA_DARK = 68
private const val TOP_ELEV_ALPHA_DARK = 96
private const val TOP_FLOAT_ALPHA_DARK = 186
private const val TOP_BASE_ALPHA_LIGHT = 116
private const val TOP_ELEV_ALPHA_LIGHT = 158
private const val TOP_FLOAT_ALPHA_LIGHT = 214
private const val TOP_DARK_BLEND = 0.18f
private const val TOP_LIGHT_BLEND = 0.12f
private const val TOP_BORDER_ACCENT_ALPHA = 185
private const val TOP_BORDER_RIM_ALPHA = 128
private const val TOP_BORDER_HIGH_LIGHT = 216
private const val TOP_BORDER_LOW_LIGHT = 76
private const val TOP_BORDER_HIGH_DARK = 92
private const val TOP_BORDER_LOW_DARK = 22
private const val TOP_FLOAT_HIGH_DARK = 178
private const val TOP_FLOAT_LOW_DARK = 48

private fun resolveTierAlpha(tier: GlassTier, isDark: Boolean, isSelected: Boolean): Int {
    if (isSelected) return TOP_SELECTED_ALPHA
    val table = if (isDark) {
        intArrayOf(TOP_BASE_ALPHA_DARK, TOP_ELEV_ALPHA_DARK, TOP_FLOAT_ALPHA_DARK)
    } else {
        intArrayOf(TOP_BASE_ALPHA_LIGHT, TOP_ELEV_ALPHA_LIGHT, TOP_FLOAT_ALPHA_LIGHT)
    }
    return table[tier.ordinal]
}

private fun resolveTierBlend(tier: GlassTier, isSelected: Boolean): Float {
    if (isSelected) return TOP_DARK_BLEND * 2f
    return when (tier) {
        GlassTier.BASE -> TOP_LIGHT_BLEND / 2f
        GlassTier.ELEVATED -> TOP_LIGHT_BLEND
        GlassTier.FLOATING -> TOP_DARK_BLEND
    }
}

private fun resolveBorderPair(
    tier: GlassTier,
    isDark: Boolean,
    isSelected: Boolean,
    accentColor: Int
): Pair<Int, Int> {
    if (isSelected) {
        return ColorUtils.setAlphaComponent(accentColor, TOP_BORDER_ACCENT_ALPHA) to
            ColorUtils.setAlphaComponent(accentColor, TOP_BORDER_RIM_ALPHA)
    }
    val high = when {
        !isDark -> TOP_BORDER_HIGH_LIGHT
        tier == GlassTier.FLOATING -> TOP_FLOAT_HIGH_DARK
        else -> TOP_BORDER_HIGH_DARK
    }
    val low = when {
        !isDark -> TOP_BORDER_LOW_LIGHT
        tier == GlassTier.FLOATING -> TOP_FLOAT_LOW_DARK
        else -> TOP_BORDER_LOW_DARK
    }
    return ColorUtils.setAlphaComponent(Color.WHITE, high) to ColorUtils.setAlphaComponent(Color.WHITE, low)
}
