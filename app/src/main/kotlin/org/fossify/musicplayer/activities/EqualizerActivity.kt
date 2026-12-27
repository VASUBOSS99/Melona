package org.fossify.musicplayer.activities

import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Bundle
import android.util.Size
import android.widget.SeekBar
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.util.UnstableApi
import com.bumptech.glide.request.RequestOptions
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.showErrorToast
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.views.MySeekBar
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivityEqualizerBinding
import org.fossify.musicplayer.databinding.EqualizerBandBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.ensureActivityNotDestroyed
import org.fossify.musicplayer.extensions.getTrackCoverArt
import org.fossify.musicplayer.extensions.loadGlideResource
import org.fossify.musicplayer.extensions.toTrack
import org.fossify.musicplayer.helpers.CustomEqPreset
import org.fossify.musicplayer.helpers.EQUALIZER_PRESET_CUSTOM
import org.fossify.musicplayer.helpers.EqualizerPresetHelper
import org.fossify.musicplayer.helpers.EqualizerUiHelper
import org.fossify.musicplayer.helpers.LiquidGlassBackdrop
import org.fossify.musicplayer.helpers.LiquidGlassBitmapHelper
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.playback.PlaybackService
import org.fossify.musicplayer.playback.SimpleEqualizer
import kotlin.math.roundToInt

@androidx.annotation.OptIn(UnstableApi::class)
class EqualizerActivity : SimpleActivity() {
    companion object {
        private const val CARD_CORNER_DP = 26f
        private const val CLOSE_CORNER_DP = 22f
        private const val PILL_CORNER_DP = 21f
        private const val PILL_FILL_ALPHA = 54
        private const val PILL_STROKE_ALPHA = 112
        private const val BG_BLUR_RADIUS = 64f
        private const val AMBIENT_SAMPLE_SIZE = 256
        private const val MAX_BASS_STRENGTH = 1000
        private const val MAX_TREBLE_TILT = 100
        private const val PERCENT_SCALE = 100
        private const val MILLIBEL_PER_DB = 100.0
        private const val HALF = 0.5f
        private const val CUSTOM_PRESET_ID = -2
        private const val KHZ_BASE = 1000
    }

    private var bands = HashMap<Short, Int>()
    private var baseBandOffsets = ArrayList<Int>()
    private var bandSeekBars = ArrayList<MySeekBar>()
    private var customPresets = mutableListOf<CustomEqPreset>()
    private var pendingExportJson: String = ""
    private var currentBackdrop: LiquidGlassBackdrop? = null
    private var hasArtworkBackdrop = false

    private val binding by viewBinding(ActivityEqualizerBinding::inflate)
    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) handleImportUri(uri)
    }
    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null && pendingExportJson.isNotEmpty()) {
                try {
                    contentResolver.openOutputStream(uri)?.use { it.write(pendingExportJson.toByteArray()) }
                    toast(R.string.eq_exported)
                } catch (e: Exception) {
                    showErrorToast(e)
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        LiquidGlassHelper.syncPreferences(this)
        setupEdgeToEdge(padBottomSystem = listOf(binding.equalizerNestedScrollview))
        setupMaterialScrollListener(binding.equalizerNestedScrollview, binding.equalizerAppbar)
        LiquidGlassBitmapHelper.applyNativeBlur(binding.equalizerBgArt, BG_BLUR_RADIUS)
        binding.equalizerCloseBtn.setOnClickListener { finish() }
        customPresets = EqualizerPresetHelper.loadCustomPresets(config)
        if (!SimpleEqualizer.isReady()) {
            toast(org.fossify.commons.R.string.unknown_error_occurred)
            finish()
            return
        }
        initEqualizer(SimpleEqualizer.instance)
        loadAmbientBackdrop()
    }

    override fun onResume() {
        super.onResume()
        LiquidGlassHelper.syncPreferences(this)
        applyGlassTheme(if (hasArtworkBackdrop) currentBackdrop else null)
    }

    private fun initEqualizer(equalizer: Equalizer) {
        try {
            if (!equalizer.enabled) equalizer.enabled = true
        } catch (ignored: IllegalStateException) {
        }
        val bassSupported = SimpleEqualizer.bassBoost?.strengthSupported == true
        binding.equalizerBassDisk.apply {
            title = getString(R.string.bass)
            bipolar = false
            valueFormatter = { "${(it * PERCENT_SCALE).roundToInt()}%" }
            snapNormalizedValue(config.equalizerBassStrength / MAX_BASS_STRENGTH.toFloat())
            onValueChanged = { norm, fromUser ->
                if (fromUser && !SimpleEqualizer.setBassStrength((norm * MAX_BASS_STRENGTH).roundToInt())) {
                    if (!bassSupported) toast(R.string.eq_bass_not_supported)
                }
            }
            onValueReleased = { norm -> config.equalizerBassStrength = (norm * MAX_BASS_STRENGTH).roundToInt() }
        }
        binding.equalizerTrebleDisk.apply {
            title = getString(R.string.treble)
            bipolar = true
            valueFormatter = { norm ->
                val pct = ((norm - HALF) * 2f * MAX_TREBLE_TILT).roundToInt()
                if (pct > 0) "+$pct%" else "$pct%"
            }
            snapNormalizedValue(HALF + config.equalizerTrebleTilt / (MAX_TREBLE_TILT * 2f))
            onValueChanged = { norm, fromUser ->
                if (fromUser) {
                    val tilt = ((norm - HALF) * 2f * MAX_TREBLE_TILT).roundToInt()
                    EqualizerUiHelper.applyBandsToEqualizer(equalizer, baseBandOffsets, tilt)
                    syncSeekBarsFromEqualizer(equalizer)
                }
            }
            onValueReleased = { norm ->
                config.equalizerTrebleTilt = ((norm - HALF) * 2f * MAX_TREBLE_TILT).roundToInt()
            }
        }
        setupBands(equalizer)
        applyPresetState(equalizer, customPresets.find { it.id == config.equalizerActiveCustomId })
        binding.equalizerPresetRow.setOnClickListener {
            EqualizerUiHelper.showPresetDialog(this, equalizer, customPresets) { picked ->
                applyPresetState(equalizer, picked)
            }
        }
        binding.equalizerImportBtn.setOnClickListener {
            importLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
        }
        binding.equalizerSaveBtn.setOnClickListener {
            EqualizerUiHelper.promptSavePreset(this, equalizer, baseBandOffsets, customPresets) { saved ->
                binding.equalizerPreset.text = saved.name
            }
        }
        binding.equalizerExportBtn.setOnClickListener {
            val label = binding.equalizerPreset.text.toString()
            val preset = EqualizerUiHelper.snapshotCurrent(this, equalizer, baseBandOffsets, label)
            pendingExportJson = EqualizerPresetHelper.toJson(preset)
            exportLauncher.launch("${preset.name.replace(" ", "_").lowercase()}.json")
        }
        binding.equalizerResetBtn.setOnClickListener {
            val (flatMap, flatOffsets) = EqualizerUiHelper.persistFlat(this, equalizer)
            bands = flatMap
            baseBandOffsets = flatOffsets
            flatOffsets.forEachIndexed { idx, value -> bandSeekBars.getOrNull(idx)?.progress = value }
            binding.equalizerBassDisk.snapNormalizedValue(0f)
            binding.equalizerTrebleDisk.snapNormalizedValue(HALF)
            binding.equalizerPreset.text = getString(R.string.eq_flat_name)
        }
        updateTextColors(binding.equalizerHolder)
        applyGlassTheme(null)
    }

    private fun setupBands(equalizer: Equalizer) {
        val minValue = equalizer.bandLevelRange[0].toInt()
        val maxValue = equalizer.bandLevelRange[1].toInt()
        binding.equalizerLabelLeft.text = getString(R.string.eq_db_format, "${minValue / PERCENT_SCALE}")
        binding.equalizerLabel0.text = getString(R.string.eq_db_format, "0")
        binding.equalizerLabelRight.text = getString(R.string.eq_db_format, "+${maxValue / PERCENT_SCALE}")
        bandSeekBars.clear()
        baseBandOffsets.clear()
        binding.equalizerBandsHolder.removeAllViews()
        val bandType = object : TypeToken<HashMap<Short, Int>>() {}.type
        bands = Gson().fromJson<HashMap<Short, Int>>(config.equalizerBands, bandType) ?: HashMap()

        for (band in 0 until equalizer.numberOfBands) {
            val frequency = equalizer.getCenterFreq(band.toShort()) / KHZ_BASE.toDouble()
            baseBandOffsets.add((maxValue - minValue) / 2)
            EqualizerBandBinding.inflate(layoutInflater, binding.equalizerBandsHolder, false).apply {
                binding.equalizerBandsHolder.addView(root)
                bandSeekBars.add(equalizerBandSeekBar)
                equalizerBandLabel.text = EqualizerUiHelper.formatFrequency(frequency)
                equalizerBandSeekBar.max = maxValue - minValue
                equalizerBandSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        val snapped = (progress / MILLIBEL_PER_DB).roundToInt() * PERCENT_SCALE
                        equalizerBandSeekBar.progress = snapped
                        baseBandOffsets[band] = snapped
                        bands[band.toShort()] = snapped
                        try {
                            val level = (snapped + minValue).coerceIn(minValue, maxValue).toShort()
                            equalizer.setBandLevel(band.toShort(), level)
                        } catch (ignored: Exception) {
                        }
                    }

                    override fun onStartTrackingTouch(seekBar: SeekBar) {
                        config.equalizerPreset = EQUALIZER_PRESET_CUSTOM
                        config.equalizerActiveCustomId = ""
                        binding.equalizerPreset.text = getString(org.fossify.commons.R.string.custom)
                    }

                    override fun onStopTrackingTouch(seekBar: SeekBar) {
                        bands[band.toShort()] = equalizerBandSeekBar.progress
                        baseBandOffsets[band] = equalizerBandSeekBar.progress
                        config.equalizerBands = Gson().toJson(bands)
                    }
                })
            }
        }
    }

    private fun applyPresetState(equalizer: Equalizer, customPreset: CustomEqPreset?) {
        val minVal = equalizer.bandLevelRange[0].toInt()
        val maxVal = equalizer.bandLevelRange[1].toInt()
        val midOffset = (maxVal - minVal) / 2
        if (customPreset != null) {
            binding.equalizerPreset.text = customPreset.name
            for (band in 0 until equalizer.numberOfBands) {
                val freqHz = (equalizer.getCenterFreq(band.toShort()) / KHZ_BASE).coerceAtLeast(1)
                val db = EqualizerPresetHelper.interpolateBandDb(customPreset, freqHz)
                val offset = (midOffset + (db * PERCENT_SCALE).roundToInt()).coerceIn(0, maxVal - minVal)
                baseBandOffsets[band] = offset
                bands[band.toShort()] = offset
            }
            config.equalizerBands = Gson().toJson(bands)
            config.equalizerBassStrength = customPreset.bassStrength
            config.equalizerTrebleTilt = customPreset.trebleTilt
            binding.equalizerBassDisk.snapNormalizedValue(customPreset.bassStrength / MAX_BASS_STRENGTH.toFloat())
            binding.equalizerTrebleDisk.snapNormalizedValue(HALF + customPreset.trebleTilt / (MAX_TREBLE_TILT * 2f))
            SimpleEqualizer.setBassStrength(customPreset.bassStrength)
        } else if (config.equalizerPreset == EQUALIZER_PRESET_CUSTOM) {
            binding.equalizerPreset.text = getString(org.fossify.commons.R.string.custom)
            for (band in 0 until equalizer.numberOfBands) {
                baseBandOffsets[band] = bands[band.toShort()] ?: midOffset
            }
        } else {
            val id = config.equalizerPreset.coerceIn(0, (equalizer.numberOfPresets - 1).coerceAtLeast(0))
            try {
                binding.equalizerPreset.text = equalizer.getPresetName(id.toShort())
                equalizer.usePreset(id.toShort())
                for (band in 0 until equalizer.numberOfBands) {
                    baseBandOffsets[band] = equalizer.getBandLevel(band.toShort()).toInt() - minVal
                }
            } catch (e: Exception) {
                showErrorToast(e)
            }
        }
        EqualizerUiHelper.applyBandsToEqualizer(equalizer, baseBandOffsets, config.equalizerTrebleTilt)
        syncSeekBarsFromEqualizer(equalizer)
    }

    private fun syncSeekBarsFromEqualizer(equalizer: Equalizer) {
        val minVal = equalizer.bandLevelRange[0].toInt()
        for (band in 0 until equalizer.numberOfBands) {
            try {
                bandSeekBars.getOrNull(band)?.progress = equalizer.getBandLevel(band.toShort()).toInt() - minVal
            } catch (ignored: Exception) {
            }
        }
    }

    private fun handleImportUri(uri: Uri) {
        try {
            val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val fallbackName = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
                ?.ifBlank { getString(org.fossify.commons.R.string.custom) }
                ?: getString(org.fossify.commons.R.string.custom)
            val parsed = EqualizerPresetHelper.parsePresetFile(fallbackName, text)
            if (parsed == null) {
                toast(R.string.eq_import_failed)
                return
            }
            customPresets.add(parsed)
            EqualizerPresetHelper.saveCustomPresets(config, customPresets)
            config.equalizerActiveCustomId = parsed.id
            config.equalizerPreset = CUSTOM_PRESET_ID
            applyPresetState(SimpleEqualizer.instance, parsed)
            toast(R.string.eq_imported)
        } catch (ignored: Exception) {
            toast(R.string.eq_import_failed)
        }
    }

    private fun loadAmbientBackdrop() {
        val track = PlaybackService.currentMediaItem?.toTrack()
        val fallbackAccent = getProperPrimaryColor()
        if (track == null) {
            hasArtworkBackdrop = false
            applyGlassTheme(null)
            return
        }
        getTrackCoverArt(track) { coverArt ->
            if (coverArt == null) {
                hasArtworkBackdrop = false
                runOnUiThread { applyGlassTheme(null) }
                return@getTrackCoverArt
            }
            loadGlideResource(
                model = coverArt,
                options = RequestOptions().centerCrop(),
                size = Size(AMBIENT_SAMPLE_SIZE, AMBIENT_SAMPLE_SIZE),
                onLoadFailed = {
                    hasArtworkBackdrop = false
                    runOnUiThread { applyGlassTheme(null) }
                },
                onResourceReady = { drawable ->
                    val bmp = LiquidGlassBitmapHelper.extractBitmapFromDrawable(drawable)
                    val backdrop = LiquidGlassBackdrop.fromArtwork(bmp, getProperBackgroundColor(), fallbackAccent)
                    runOnUiThread {
                        ensureActivityNotDestroyed {
                            hasArtworkBackdrop = bmp != null
                            applyGlassTheme(backdrop)
                        }
                    }
                }
            )
        }
    }

    private fun applyGlassTheme(readyBackdrop: LiquidGlassBackdrop?) {
        val bgColor = getProperBackgroundColor()
        val backdrop = readyBackdrop ?: LiquidGlassBackdrop.fromArtwork(null, bgColor, getProperPrimaryColor())
        currentBackdrop = backdrop
        val accent = LiquidGlassHelper.resolveAccentColor(this, backdrop.accentColor)
        val readableAccent = LiquidGlassHelper.readableAccent(accent, backdrop.isDark)
        val textColor = getProperTextColor()
        binding.equalizerBgArt.setImageBitmap(backdrop.blurredBitmap)
        binding.equalizerAmbientMesh.updatePalette(backdrop.palette, backdrop.isDark)
        binding.equalizerBgScrim.background = LiquidGlassHelper.createAmbientScrimDrawable(
            bgColor,
            accent,
            hasArtwork = hasArtworkBackdrop
        )
        binding.equalizerHeaderTitle.setTextColor(textColor)
        binding.equalizerCloseIcon.applyColorFilter(textColor)
        binding.equalizerCloseBtn.configureGlass(
            backdrop, accent, backdrop.isDark, CLOSE_CORNER_DP,
            tier = org.fossify.musicplayer.helpers.GlassTier.ELEVATED
        )
        listOf(binding.equalizerToneCard, binding.equalizerPresetCard, binding.equalizerBandsCard).forEach {
            it.viscousPressEnabled = false
            it.configureGlass(
                backdrop, accent, backdrop.isDark, CARD_CORNER_DP,
                tier = org.fossify.musicplayer.helpers.GlassTier.BASE
            )
        }
        binding.equalizerBassDisk.configureTheme(readableAccent, textColor, backdrop.isDark)
        binding.equalizerTrebleDisk.configureTheme(readableAccent, textColor, backdrop.isDark)
        listOf(binding.equalizerToneTitle, binding.equalizerBandsTitle).forEach { it.setTextColor(readableAccent) }
        binding.equalizerPreset.setTextColor(textColor)
        binding.equalizerPresetChevron.applyColorFilter(textColor)
        val pillRadius = PILL_CORNER_DP * resources.displayMetrics.density
        val pillFill = androidx.core.graphics.ColorUtils.setAlphaComponent(readableAccent, PILL_FILL_ALPHA)
        val pillStroke = androidx.core.graphics.ColorUtils.setAlphaComponent(readableAccent, PILL_STROKE_ALPHA)
        listOf(
            binding.equalizerImportBtn,
            binding.equalizerSaveBtn,
            binding.equalizerExportBtn,
            binding.equalizerResetBtn
        ).forEach { btn ->
            btn.setTextColor(textColor)
            btn.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(pillFill)
                cornerRadius = pillRadius
                setStroke(1, pillStroke)
            }
            org.fossify.musicplayer.helpers.MicroSpringHelper.attachSpringPress(btn)
        }
    }
}
