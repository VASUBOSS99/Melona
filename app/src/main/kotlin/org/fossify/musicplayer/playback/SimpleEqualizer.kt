package org.fossify.musicplayer.playback

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import androidx.media3.common.util.UnstableApi
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.fossify.commons.extensions.toast
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.EQUALIZER_PRESET_CUSTOM
import org.fossify.musicplayer.playback.player.SimpleMusicPlayer

@UnstableApi
object SimpleEqualizer {
    private const val MAX_BASS_STRENGTH = 1000
    private const val MAX_TREBLE_TILT = 100
    private const val TREBLE_RANGE_RATIO = 0.45f
    private const val HALF = 0.5f

    lateinit var instance: Equalizer
        internal set

    var bassBoost: BassBoost? = null
        internal set

    @Volatile
    var activeAudioSessionId: Int = 0
        private set

    fun isReady(): Boolean = ::instance.isInitialized

    fun setupEqualizer(context: Context, player: SimpleMusicPlayer) {
        try {
            release()
            val audioSessionId = player.getAudioSessionId()
            activeAudioSessionId = audioSessionId
            val preset = context.config.equalizerPreset
            instance = Equalizer(0, audioSessionId)
            if (!instance.enabled) {
                instance.enabled = true
            }

            setupBassBoost(audioSessionId, context.config.equalizerBassStrength)

            val presetCount = instance.numberOfPresets.toInt()
            if (preset != EQUALIZER_PRESET_CUSTOM && preset in 0 until presetCount) {
                instance.usePreset(preset.toShort())
            } else {
                val minValue = instance.bandLevelRange[0]
                val bandType = object : TypeToken<HashMap<Short, Int>>() {}.type
                val equalizerBands =
                    Gson().fromJson<HashMap<Short, Int>>(context.config.equalizerBands, bandType) ?: HashMap()

                for ((key, value) in equalizerBands) {
                    if (key in 0 until instance.numberOfBands) {
                        val maxLevel = instance.bandLevelRange[1].toInt()
                        val newValue = (value + minValue).coerceIn(minValue.toInt(), maxLevel)
                        if (instance.getBandLevel(key) != newValue.toShort()) {
                            instance.setBandLevel(key, newValue.toShort())
                        }
                    }
                }
            }
            applyTrebleTiltOnCurrent(context.config.equalizerTrebleTilt)
        } catch (ignored: RuntimeException) {
            context.toast(org.fossify.commons.R.string.unknown_error_occurred)
        }
    }

    private fun setupBassBoost(audioSessionId: Int, strength: Int) {
        try {
            bassBoost?.release()
            bassBoost = BassBoost(0, audioSessionId).apply {
                enabled = true
                if (strengthSupported) {
                    setStrength(strength.coerceIn(0, MAX_BASS_STRENGTH).toShort())
                }
            }
        } catch (ignored: Exception) {
            bassBoost = null
        }
    }

    fun setBassStrength(strength: Int): Boolean {
        val clamped = strength.coerceIn(0, MAX_BASS_STRENGTH)
        return try {
            val boost = bassBoost ?: return false
            if (!boost.strengthSupported) return false
            if (!boost.enabled) boost.enabled = true
            boost.setStrength(clamped.toShort())
            true
        } catch (ignored: Exception) {
            false
        }
    }

    fun computeBandWithTreble(
        baseOffset: Int,
        bandIndex: Int,
        totalBands: Int,
        minLevel: Int,
        maxLevel: Int,
        trebleTilt: Int
    ): Int {
        if (totalBands <= 1 || trebleTilt == 0) {
            return (minLevel + baseOffset).coerceIn(minLevel, maxLevel)
        }
        val normalizedPos = bandIndex.toFloat() / (totalBands - 1).toFloat()
        val weight = ((normalizedPos - HALF) * 2f).coerceIn(0f, 1f)
        val halfRange = (maxLevel - minLevel) * HALF
        val delta = (halfRange * TREBLE_RANGE_RATIO * weight * (trebleTilt / MAX_TREBLE_TILT.toFloat())).toInt()
        return (minLevel + baseOffset + delta).coerceIn(minLevel, maxLevel)
    }

    private fun applyTrebleTiltOnCurrent(trebleTilt: Int) {
        if (trebleTilt == 0 || !::instance.isInitialized) return
        val minLevel = instance.bandLevelRange[0].toInt()
        val maxLevel = instance.bandLevelRange[1].toInt()
        val total = instance.numberOfBands.toInt()
        for (i in 0 until total) {
            val band = i.toShort()
            val baseOffset = instance.getBandLevel(band) - minLevel
            val tilted = computeBandWithTreble(baseOffset, i, total, minLevel, maxLevel, trebleTilt)
            instance.setBandLevel(band, tilted.toShort())
        }
    }

    fun release() {
        if (::instance.isInitialized) {
            try {
                instance.release()
            } catch (ignored: RuntimeException) {
                // Safe to ignore if Equalizer was already released
            }
        }
        try {
            bassBoost?.release()
        } catch (ignored: RuntimeException) {
            // Safe to ignore if BassBoost was already released
        }
        bassBoost = null
    }
}
