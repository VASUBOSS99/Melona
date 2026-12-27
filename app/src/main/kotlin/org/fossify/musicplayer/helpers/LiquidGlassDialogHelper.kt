package org.fossify.musicplayer.helpers

import android.app.Activity
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.musicplayer.views.LiquidGlassFrame

data class GlassMenuItem(
    val id: Int,
    val title: String,
    val iconRes: Int? = null
)

/**
 * Shared helper for floating frosted-glass modals (AlertDialogs) and popup dropdown menus.
 */
object LiquidGlassDialogHelper {
    private const val DIALOG_CORNER_DP = 26f
    private const val MENU_CORNER_DP = 20f
    private const val MENU_MIN_WIDTH_DP = 216
    private const val MENU_PAD_V_DP = 6
    private const val ITEM_PAD_H_DP = 16
    private const val ITEM_PAD_V_DP = 13
    private const val ICON_SIZE_DP = 20
    private const val ICON_GAP_DP = 12
    private const val TEXT_SIZE_SP = 15f
    private const val DIVIDER_ALPHA_DARK = 28
    private const val DIVIDER_ALPHA_LIGHT = 24
    private const val DIM_AMOUNT = 0.42f
    private const val POPUP_Y_OFFSET_DP = 8
    private const val POPUP_ELEVATION_DP = 18f
    private const val DEFAULT_INSET_DP = 18f

    fun applyGlassToAlertDialog(
        activity: Activity,
        dialog: AlertDialog,
        accentOverride: Int = 0
    ) {
        val bgColor = activity.getProperBackgroundColor()
        val isDark = LiquidGlassHelper.isDarkThemeColor(bgColor)
        val rawAccent = if (accentOverride != 0) accentOverride else activity.getProperPrimaryColor()
        val accent = LiquidGlassHelper.resolveAccentColor(activity, rawAccent)
        val readableAccent = LiquidGlassHelper.readableAccent(accent, isDark)
        val glassDrawable = LiquidGlassHelper.createLayeredGlass(
            context = activity,
            baseBackgroundColor = bgColor,
            accentColor = accent,
            tier = GlassTier.FLOATING,
            isSelected = false,
            cornerRadiusDp = DIALOG_CORNER_DP
        )
        dialog.window?.apply {
            setBackgroundDrawable(glassDrawable)
            setDimAmount(DIM_AMOUNT)
            decorView.setPadding(
                (DEFAULT_INSET_DP * activity.resources.displayMetrics.density).toInt(),
                (DEFAULT_INSET_DP * activity.resources.displayMetrics.density).toInt(),
                (DEFAULT_INSET_DP * activity.resources.displayMetrics.density).toInt(),
                (DEFAULT_INSET_DP * activity.resources.displayMetrics.density).toInt()
            )
        }
        val textColor = activity.getProperTextColor()
        dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.setTextColor(textColor)
        dialog.findViewById<TextView>(android.R.id.message)?.setTextColor(textColor)
        dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.setTextColor(readableAccent)
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE)?.setTextColor(textColor)
        dialog.getButton(DialogInterface.BUTTON_NEUTRAL)?.setTextColor(readableAccent)
    }

    fun showGlassDropdown(
        activity: Activity,
        anchor: View,
        items: List<GlassMenuItem>,
        backdrop: LiquidGlassBackdrop?,
        accentColor: Int,
        onItemSelected: (Int) -> Unit
    ) {
        val density = activity.resources.displayMetrics.density
        val bgColor = activity.getProperBackgroundColor()
        val isDark = LiquidGlassHelper.isDarkThemeColor(bgColor)
        val textColor = activity.getProperTextColor()
        val container = LiquidGlassFrame(activity).apply {
            viscousPressEnabled = false
            configureGlass(
                backdrop = backdrop,
                accentColor = accentColor,
                isDark = isDark,
                cornerRadiusDp = MENU_CORNER_DP,
                tier = GlassTier.FLOATING
            )
            background = LiquidGlassHelper.createLayeredGlass(
                context = activity,
                baseBackgroundColor = bgColor,
                accentColor = accentColor,
                tier = GlassTier.FLOATING,
                isSelected = false,
                cornerRadiusDp = MENU_CORNER_DP
            )
            elevation = POPUP_ELEVATION_DP * density
        }

        val list = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            minimumWidth = (MENU_MIN_WIDTH_DP * density).toInt()
            setPadding(0, (MENU_PAD_V_DP * density).toInt(), 0, (MENU_PAD_V_DP * density).toInt())
        }
        container.addView(list)

        val popup = PopupWindow(
            container,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            elevation = POPUP_ELEVATION_DP * density
        }

        val dividerColor = ColorUtils.setAlphaComponent(
            if (isDark) Color.WHITE else Color.BLACK,
            if (isDark) DIVIDER_ALPHA_DARK else DIVIDER_ALPHA_LIGHT
        )
        items.forEachIndexed { index, item ->
            val row = buildDropdownRow(activity, item, textColor, density) {
                popup.dismiss()
                onItemSelected(item.id)
            }
            list.addView(row)
            if (index < items.lastIndex) {
                val divider = View(activity).apply { setBackgroundColor(dividerColor) }
                list.addView(
                    divider,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
                        marginStart = (ITEM_PAD_H_DP * density).toInt()
                        marginEnd = (ITEM_PAD_H_DP * density).toInt()
                    }
                )
            }
        }

        container.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val xOff = anchor.width - container.measuredWidth
        val yOff = -(container.measuredHeight + anchor.height + (POPUP_Y_OFFSET_DP * density).toInt())
        popup.showAsDropDown(anchor, xOff, yOff)
    }

    private fun buildDropdownRow(
        activity: Activity,
        item: GlassMenuItem,
        textColor: Int,
        density: Float,
        onClick: () -> Unit
    ): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(
                (ITEM_PAD_H_DP * density).toInt(),
                (ITEM_PAD_V_DP * density).toInt(),
                (ITEM_PAD_H_DP * density).toInt(),
                (ITEM_PAD_V_DP * density).toInt()
            )
            setOnClickListener { onClick() }
        }
        MicroSpringHelper.attachSpringPress(row, MicroSpringHelper.SCALE_ROW)
        if (item.iconRes != null) {
            val icon = ImageView(activity).apply {
                setImageResource(item.iconRes)
                setColorFilter(textColor)
            }
            val size = (ICON_SIZE_DP * density).toInt()
            row.addView(
                icon,
                LinearLayout.LayoutParams(size, size).apply {
                    marginEnd = (ICON_GAP_DP * density).toInt()
                }
            )
        }
        val label = TextView(activity).apply {
            text = item.title
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SIZE_SP)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        row.addView(label)
        return row
    }
}
