package org.fossify.musicplayer.helpers

import android.app.Activity
import android.media.audiofx.Equalizer
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.media3.common.util.UnstableApi
import com.google.gson.Gson
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.commons.extensions.toast
import org.fossify.commons.models.RadioItem
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.playback.SimpleEqualizer
import java.text.DecimalFormat
import java.util.UUID
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Helper handling equalizer preset dialogs, custom preset application, snapshot/reset, and frequency formatting.
 */
@androidx.annotation.OptIn(UnstableApi::class)
object EqualizerUiHelper {
    private const val CUSTOM_ID_OFFSET = 1000
    private const val CUSTOM_PRESET_ID = -2
    private const val PERCENT_SCALE = 100
    private const val KHZ_BASE = 1000.0

    fun formatFrequency(valueHz: Double): String {
        if (valueHz <= 0) return "0 Hz"
        val units = arrayOf("Hz", "kHz", "gHz")
        val digitGroups = (log10(valueHz) / log10(KHZ_BASE)).toInt().coerceIn(0, units.lastIndex)
        val scaled = valueHz / KHZ_BASE.pow(digitGroups.toDouble())
        return "${DecimalFormat("#,##0.#").format(scaled)} ${units[digitGroups]}"
    }

    fun showPresetDialog(
        activity: Activity,
        equalizer: Equalizer,
        customPresets: List<CustomEqPreset>,
        onApplied: (CustomEqPreset?) -> Unit
    ) {
        val items = ArrayList<RadioItem>()
        for (i in 0 until equalizer.numberOfPresets) {
            items.add(RadioItem(i, equalizer.getPresetName(i.toShort())))
        }
        val activeCustomIdx = customPresets.indexOfFirst { it.id == activity.config.equalizerActiveCustomId }
        customPresets.forEachIndexed { idx, preset ->
            val label = "${activity.getString(R.string.eq_custom_imported_prefix)}: ${preset.name}"
            items.add(RadioItem(CUSTOM_ID_OFFSET + idx, label))
        }
        items.add(RadioItem(EQUALIZER_PRESET_CUSTOM, activity.getString(org.fossify.commons.R.string.custom)))

        val checkedId = if (activeCustomIdx >= 0) {
            CUSTOM_ID_OFFSET + activeCustomIdx
        } else {
            activity.config.equalizerPreset
        }
        RadioGroupDialog(activity, items, checkedId) { selected ->
            val id = selected as Int
            when {
                id >= CUSTOM_ID_OFFSET -> {
                    val custom = customPresets.getOrNull(id - CUSTOM_ID_OFFSET) ?: return@RadioGroupDialog
                    activity.config.equalizerPreset = CUSTOM_PRESET_ID
                    activity.config.equalizerActiveCustomId = custom.id
                    onApplied(custom)
                }
                else -> {
                    activity.config.equalizerPreset = id
                    activity.config.equalizerActiveCustomId = ""
                    onApplied(null)
                }
            }
        }
    }

    fun promptSavePreset(
        activity: Activity,
        equalizer: Equalizer,
        baseBandOffsets: List<Int>,
        customPresets: MutableList<CustomEqPreset>,
        onSaved: (CustomEqPreset) -> Unit
    ) {
        val input = EditText(activity).apply { hint = activity.getString(R.string.eq_preset_name_hint) }
        AlertDialog.Builder(activity)
            .setTitle(R.string.eq_save_preset)
            .setView(input)
            .setPositiveButton(org.fossify.commons.R.string.ok) { _, _ ->
                val name = input.text?.toString()?.trim().orEmpty()
                    .ifBlank { activity.getString(org.fossify.commons.R.string.custom) }
                val preset = snapshotCurrent(activity, equalizer, baseBandOffsets, name)
                customPresets.add(preset)
                EqualizerPresetHelper.saveCustomPresets(activity.config, customPresets)
                activity.config.equalizerActiveCustomId = preset.id
                activity.toast(R.string.eq_preset_saved)
                onSaved(preset)
            }
            .setNegativeButton(org.fossify.commons.R.string.cancel, null)
            .show()
    }

    fun snapshotCurrent(
        activity: Activity,
        equalizer: Equalizer,
        baseBandOffsets: List<Int>,
        name: String
    ): CustomEqPreset {
        val minVal = equalizer.bandLevelRange[0].toInt()
        val maxVal = equalizer.bandLevelRange[1].toInt()
        val midOffset = (maxVal - minVal) / 2
        val freqMap = LinkedHashMap<Int, Float>()
        for (band in 0 until equalizer.numberOfBands) {
            val freqHz = (equalizer.getCenterFreq(band.toShort()) / KHZ_BASE).toInt().coerceAtLeast(1)
            val offset = baseBandOffsets.getOrElse(band) { midOffset }
            freqMap[freqHz] = (offset - midOffset) / PERCENT_SCALE.toFloat()
        }
        return CustomEqPreset(
            id = UUID.randomUUID().toString(),
            name = name,
            bandsHzToDb = freqMap,
            bassStrength = activity.config.equalizerBassStrength,
            trebleTilt = activity.config.equalizerTrebleTilt
        )
    }

    fun applyBandsToEqualizer(
        equalizer: Equalizer,
        offsets: List<Int>,
        trebleTilt: Int
    ) {
        val minVal = equalizer.bandLevelRange[0].toInt()
        val maxVal = equalizer.bandLevelRange[1].toInt()
        val count = equalizer.numberOfBands.toInt()
        for (i in 0 until count) {
            val baseOffset = offsets.getOrElse(i) { (maxVal - minVal) / 2 }
            val adjusted = SimpleEqualizer.computeBandWithTreble(baseOffset, i, count, minVal, maxVal, trebleTilt)
            try {
                equalizer.setBandLevel(i.toShort(), adjusted.toShort())
            } catch (ignored: Exception) {
            }
        }
    }

    fun persistFlat(activity: Activity, equalizer: Equalizer): Pair<HashMap<Short, Int>, ArrayList<Int>> {
        val minVal = equalizer.bandLevelRange[0].toInt()
        val maxVal = equalizer.bandLevelRange[1].toInt()
        val midOffset = (maxVal - minVal) / 2
        val bandsMap = HashMap<Short, Int>()
        val offsets = ArrayList<Int>()
        for (band in 0 until equalizer.numberOfBands) {
            bandsMap[band.toShort()] = midOffset
            offsets.add(midOffset)
            try {
                equalizer.setBandLevel(band.toShort(), (minVal + midOffset).toShort())
            } catch (ignored: Exception) {
            }
        }
        activity.config.equalizerBands = Gson().toJson(bandsMap)
        activity.config.equalizerPreset = EQUALIZER_PRESET_CUSTOM
        activity.config.equalizerActiveCustomId = ""
        activity.config.equalizerBassStrength = 0
        activity.config.equalizerTrebleTilt = 0
        SimpleEqualizer.setBassStrength(0)
        return bandsMap to offsets
    }
}
