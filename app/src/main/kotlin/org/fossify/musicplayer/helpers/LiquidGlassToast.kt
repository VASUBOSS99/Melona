package org.fossify.musicplayer.helpers

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.musicplayer.R
import org.fossify.musicplayer.views.LiquidGlassFrame

enum class GlassToastType {
    INFO,
    SUCCESS,
    ERROR
}

private data class ToastStyle(
    val accent: Int,
    val iconRes: Int,
    val isDark: Boolean,
    val bgColor: Int,
    val textColor: Int
)

/**
 * Floating glass notification pill rendered inside an Activity's content overlay.
 */
object LiquidGlassToast {
    private const val COLOR_SUCCESS = 0xFF2EDB9B.toInt()
    private const val COLOR_ERROR = 0xFFFF5C77.toInt()
    private const val CORNER_DP = 24f
    private const val PAD_H_DP = 16
    private const val PAD_V_DP = 12
    private const val ICON_SIZE_DP = 20
    private const val ICON_GAP_DP = 10
    private const val MARGIN_H_DP = 20
    private const val MARGIN_BOTTOM_DP = 148
    private const val TEXT_SIZE_SP = 14f
    private const val SLIDE_OFFSET_DP = 28f
    private const val ENTER_DURATION_MS = 280L
    private const val EXIT_DURATION_MS = 220L
    private const val SHORT_HOLD_MS = 2600L
    private const val ERROR_HOLD_MS = 3800L
    private const val OVERSHOOT = 1.4f
    private const val TOAST_TAG = "melona_glass_toast"

    fun show(
        activity: Activity,
        message: String,
        type: GlassToastType = GlassToastType.INFO,
        backdrop: LiquidGlassBackdrop? = null
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        contentRoot.findViewWithTag<LiquidGlassFrame>(TOAST_TAG)?.let(contentRoot::removeView)

        val density = activity.resources.displayMetrics.density
        val style = resolveStyle(activity, type)
        val frame = buildToastFrame(activity, message, type, style, backdrop, density)
        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply {
            val hMargin = (MARGIN_H_DP * density).toInt()
            setMargins(hMargin, 0, hMargin, (MARGIN_BOTTOM_DP * density).toInt())
        }
        contentRoot.addView(frame, params)
        animateToast(frame, type, density)
    }

    private fun resolveStyle(activity: Activity, type: GlassToastType): ToastStyle {
        val bgColor = activity.getProperBackgroundColor()
        val isDark = LiquidGlassHelper.isDarkThemeColor(bgColor)
        val accent = when (type) {
            GlassToastType.SUCCESS -> COLOR_SUCCESS
            GlassToastType.ERROR -> COLOR_ERROR
            GlassToastType.INFO -> LiquidGlassHelper.resolveAccentColor(activity, activity.getProperPrimaryColor())
        }
        val iconRes = when (type) {
            GlassToastType.SUCCESS -> org.fossify.commons.R.drawable.ic_check_vector
            GlassToastType.ERROR -> org.fossify.commons.R.drawable.ic_cross_vector
            GlassToastType.INFO -> R.drawable.ic_music_note_vector
        }
        return ToastStyle(accent, iconRes, isDark, bgColor, activity.getProperTextColor())
    }

    private fun buildToastFrame(
        activity: Activity,
        message: String,
        type: GlassToastType,
        style: ToastStyle,
        backdrop: LiquidGlassBackdrop?,
        density: Float
    ): LiquidGlassFrame {
        val frame = LiquidGlassFrame(activity).apply {
            tag = TOAST_TAG
            viscousPressEnabled = false
            configureGlass(backdrop, style.accent, style.isDark, CORNER_DP, false, GlassTier.FLOATING)
            background = LiquidGlassHelper.createLayeredGlass(
                activity, style.bgColor, style.accent, GlassTier.FLOATING, type != GlassToastType.INFO, CORNER_DP
            )
        }
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val ph = (PAD_H_DP * density).toInt()
            val pv = (PAD_V_DP * density).toInt()
            setPadding(ph, pv, ph, pv)
        }
        val iconSize = (ICON_SIZE_DP * density).toInt()
        row.addView(
            ImageView(activity).apply {
                setImageResource(style.iconRes)
                setColorFilter(LiquidGlassHelper.readableAccent(style.accent, style.isDark))
            },
            LinearLayout.LayoutParams(iconSize, iconSize).apply { marginEnd = (ICON_GAP_DP * density).toInt() }
        )
        row.addView(
            TextView(activity).apply {
                text = message
                setTextColor(if (style.isDark) Color.WHITE else style.textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SIZE_SP)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
        )
        frame.addView(row)
        return frame
    }

    private fun animateToast(frame: LiquidGlassFrame, type: GlassToastType, density: Float) {
        val offset = SLIDE_OFFSET_DP * density
        frame.alpha = 0f
        frame.translationY = offset
        frame.animate().alpha(1f).translationY(0f)
            .setDuration(ENTER_DURATION_MS)
            .setInterpolator(OvershootInterpolator(OVERSHOOT))
            .start()
        val holdMs = if (type == GlassToastType.ERROR) ERROR_HOLD_MS else SHORT_HOLD_MS
        frame.postDelayed({
            if (frame.parent != null) {
                frame.animate().alpha(0f).translationY(offset)
                    .setDuration(EXIT_DURATION_MS)
                    .withEndAction { (frame.parent as? ViewGroup)?.removeView(frame) }
                    .start()
            }
        }, holdMs)
    }
}
