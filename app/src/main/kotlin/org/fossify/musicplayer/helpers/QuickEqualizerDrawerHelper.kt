package org.fossify.musicplayer.helpers

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.musicplayer.R
import org.fossify.musicplayer.activities.EqualizerActivity
import org.fossify.musicplayer.databinding.ActivityTrackBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.playback.SimpleEqualizer
import java.util.Locale

/**
 * Compact slide-over AMOLED Liquid Glass multiband equalizer drawer inside TrackActivity.
 */
class QuickEqualizerDrawerHelper(
    private val activity: Activity,
    private val binding: ActivityTrackBinding
) {
    companion object {
        private const val DRAWER_CORNER_DP = 26f
        private const val PILL_CORNER_DP = 999f
        private const val ANIM_MS = 220L
        private const val SLIDE_FALLBACK_DP = 300f
        private const val PRESET_PAD_H_DP = 12
        private const val PRESET_PAD_V_DP = 7
        private const val PRESET_GAP_DP = 8
        private const val BAND_GAP_DP = 12
        private const val LABEL_TEXT_SP = 12f
        private const val VALUE_TEXT_SP = 11f
        private const val HZ_TO_KHZ = 1000
        private const val MHZ_TO_HZ = 1000
        private const val MB_TO_DB = 100f
        private const val MAX_DISPLAY_PRESETS = 6
        private const val SCRIM_ALPHA = 136
        private const val OFF_WHITE_ALPHA = 200
    }

    private var accentColor: Int = LiquidGlassHelper.DEFAULT_MELONA_ACCENT
    private var currentBackdrop: LiquidGlassBackdrop? = null
    private var isDarkTheme = true
    var isOpen: Boolean = false
        private set

    init {
        binding.activityTrackEqDrawer.viscousPressEnabled = false
        binding.activityTrackEqClose.setOnClickListener { setOpen(false) }
        binding.activityTrackEqScrim.setOnClickListener { setOpen(false) }
        binding.activityTrackEqFullBtn.setOnClickListener {
            setOpen(false)
            activity.startActivity(Intent(activity, EqualizerActivity::class.java))
        }
    }

    fun toggle() {
        setOpen(!isOpen)
    }

    fun applyTheme(backdrop: LiquidGlassBackdrop?, accent: Int, isDark: Boolean) {
        currentBackdrop = backdrop
        accentColor = accent
        isDarkTheme = isDark
        val textColor = activity.getProperTextColor()
        val bgColor = activity.getProperBackgroundColor()
        val readable = LiquidGlassHelper.readableAccent(accent, isDark)
        binding.activityTrackEqScrim.setBackgroundColor(ColorUtils.setAlphaComponent(Color.BLACK, SCRIM_ALPHA))
        binding.activityTrackEqDrawer.configureGlass(
            backdrop = backdrop,
            accentColor = accent,
            isDark = isDark,
            cornerRadiusDp = DRAWER_CORNER_DP,
            tier = GlassTier.FLOATING
        )
        binding.activityTrackEqTitle.setTextColor(textColor)
        binding.activityTrackEqSubtitle.setTextColor(ColorUtils.setAlphaComponent(textColor, OFF_WHITE_ALPHA))
        binding.activityTrackEqClose.applyColorFilter(textColor)
        binding.activityTrackEqFullBtn.background = LiquidGlassHelper.createLayeredGlass(
            activity, bgColor, readable, GlassTier.ELEVATED, isSelected = true, cornerRadiusDp = PILL_CORNER_DP
        )
        binding.activityTrackEqFullBtn.setTextColor(if (isDark) Color.WHITE else textColor)
        if (isOpen) populateControls()
    }

    private fun setOpen(open: Boolean) {
        isOpen = open
        val drawer = binding.activityTrackEqDrawer
        val scrim = binding.activityTrackEqScrim
        drawer.animate().cancel()
        scrim.animate().cancel()
        val offset = if (drawer.width > 0) {
            drawer.width.toFloat()
        } else {
            SLIDE_FALLBACK_DP * activity.resources.displayMetrics.density
        }
        if (open) {
            populateControls()
            scrim.alpha = 0f
            scrim.isVisible = true
            drawer.translationX = offset
            drawer.isVisible = true
            scrim.animate().alpha(1f).setDuration(ANIM_MS).start()
            drawer.animate().translationX(0f).setDuration(ANIM_MS).setInterpolator(DecelerateInterpolator()).start()
        } else {
            scrim.animate().alpha(0f).setDuration(ANIM_MS).withEndAction {
                if (!isOpen) scrim.isVisible = false
            }.start()
            drawer.animate().translationX(offset).setDuration(ANIM_MS).withEndAction {
                if (!isOpen) drawer.isVisible = false
            }.start()
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun populateControls() {
        binding.activityTrackEqPresets.removeAllViews()
        binding.activityTrackEqBands.removeAllViews()
        val textColor = activity.getProperTextColor()
        val ready = SimpleEqualizer.isReady()
        binding.activityTrackEqSubtitle.text = activity.getString(
            if (ready) R.string.eq_drawer_live else R.string.eq_drawer_offline
        )
        if (!ready) return
        try {
            val eq = SimpleEqualizer.instance
            buildPresetChips(eq, textColor)
            buildBandSliders(eq, textColor)
        } catch (ignored: RuntimeException) {
            binding.activityTrackEqSubtitle.text = activity.getString(R.string.eq_drawer_offline)
        }
    }

    private fun buildPresetChips(eq: android.media.audiofx.Equalizer, textColor: Int) {
        val density = activity.resources.displayMetrics.density
        val bgColor = activity.getProperBackgroundColor()
        val readable = LiquidGlassHelper.readableAccent(accentColor, isDarkTheme)
        val count = eq.numberOfPresets.toInt().coerceAtMost(MAX_DISPLAY_PRESETS)
        val currentPreset = activity.config.equalizerPreset

        for (i in 0 until count) {
            val selected = i == currentPreset
            val chip = TextView(activity).apply {
                text = eq.getPresetName(i.toShort())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, LABEL_TEXT_SP)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(if (selected && isDarkTheme) Color.WHITE else textColor)
                setPadding(
                    (PRESET_PAD_H_DP * density).toInt(),
                    (PRESET_PAD_V_DP * density).toInt(),
                    (PRESET_PAD_H_DP * density).toInt(),
                    (PRESET_PAD_V_DP * density).toInt()
                )
                background = LiquidGlassHelper.createLayeredGlass(
                    activity, bgColor, if (selected) readable else accentColor,
                    GlassTier.ELEVATED, selected, PILL_CORNER_DP
                )
                setOnClickListener {
                    try {
                        eq.usePreset(i.toShort())
                        activity.config.equalizerPreset = i
                        populateControls()
                    } catch (ignored: RuntimeException) {
                        // Audio session may be released during preset switch
                    }
                }
            }
            MicroSpringHelper.attachSpringPress(chip, MicroSpringHelper.SCALE_BUTTON)
            binding.activityTrackEqPresets.addView(
                chip,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (PRESET_GAP_DP * density).toInt() }
            )
        }
    }

    private fun buildBandSliders(eq: android.media.audiofx.Equalizer, textColor: Int) {
        val density = activity.resources.displayMetrics.density
        val minLevel = eq.bandLevelRange[0].toInt()
        val maxLevel = eq.bandLevelRange[1].toInt()
        val span = (maxLevel - minLevel).coerceAtLeast(1)
        val readable = LiquidGlassHelper.readableAccent(accentColor, isDarkTheme)
        val bands = eq.numberOfBands.toInt()

        for (i in 0 until bands) {
            val band = i.toShort()
            val freqHz = eq.getCenterFreq(band) / MHZ_TO_HZ
            val freqLabel = if (freqHz >= HZ_TO_KHZ) {
                "${freqHz / HZ_TO_KHZ} kHz"
            } else {
                "$freqHz Hz"
            }
            val currentLevel = eq.getBandLevel(band).toInt()
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
            }
            val header = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val nameView = TextView(activity).apply {
                text = freqLabel
                setTextColor(textColor)
                typeface = Typeface.MONOSPACE
                setTextSize(TypedValue.COMPLEX_UNIT_SP, VALUE_TEXT_SP)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val dbView = TextView(activity).apply {
                text = formatDb(currentLevel)
                setTextColor(readable)
                typeface = Typeface.MONOSPACE
                setTextSize(TypedValue.COMPLEX_UNIT_SP, VALUE_TEXT_SP)
            }
            header.addView(nameView)
            header.addView(dbView)
            row.addView(header)

            val slider = SeekBar(activity).apply {
                max = span
                progress = (currentLevel - minLevel).coerceIn(0, span)
                progressTintList = android.content.res.ColorStateList.valueOf(readable)
                thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        val target = (minLevel + value).coerceIn(minLevel, maxLevel)
                        try {
                            eq.setBandLevel(band, target.toShort())
                            dbView.text = formatDb(target)
                            activity.config.equalizerPreset = EQUALIZER_PRESET_CUSTOM
                        } catch (ignored: RuntimeException) {
                            // Ignore transient audiofx errors while sliding
                        }
                    }

                    override fun onStartTrackingTouch(sb: SeekBar?) {
                        // No extra start action required
                    }

                    override fun onStopTrackingTouch(sb: SeekBar?) {
                        // Persist band change immediately on release
                    }
                })
            }
            row.addView(slider)
            binding.activityTrackEqBands.addView(
                row,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (BAND_GAP_DP * density).toInt() }
            )
        }
    }

    private fun formatDb(milliBels: Int): String {
        val db = milliBels / MB_TO_DB
        return if (db >= 0f) {
            String.format(Locale.US, "+%.1f dB", db)
        } else {
            String.format(Locale.US, "%.1f dB", db)
        }
    }
}
