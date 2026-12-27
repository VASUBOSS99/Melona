package org.fossify.musicplayer.activities

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.util.Size
import androidx.activity.result.contract.ActivityResultContracts
import com.bumptech.glide.request.RequestOptions
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.IS_CUSTOMIZING_COLORS
import org.fossify.commons.helpers.isTiramisuPlus
import org.fossify.commons.models.RadioItem
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivitySettingsBinding
import org.fossify.musicplayer.dialogs.ManageVisibleTabsDialog
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.ensureActivityNotDestroyed
import org.fossify.musicplayer.extensions.getTrackCoverArt
import org.fossify.musicplayer.extensions.loadGlideResource
import org.fossify.musicplayer.extensions.sendCommand
import org.fossify.musicplayer.extensions.toTrack
import org.fossify.musicplayer.helpers.ACCENT_MODE_ADAPTIVE
import org.fossify.musicplayer.helpers.ACCENT_MODE_AMBER
import org.fossify.musicplayer.helpers.ACCENT_MODE_AMETHYST
import org.fossify.musicplayer.helpers.ACCENT_MODE_CRIMSON
import org.fossify.musicplayer.helpers.ACCENT_MODE_DEFAULT
import org.fossify.musicplayer.helpers.ACCENT_MODE_EMERALD
import org.fossify.musicplayer.helpers.ACCENT_MODE_ICE
import org.fossify.musicplayer.helpers.GLASS_STYLE_FROSTED
import org.fossify.musicplayer.helpers.GLASS_STYLE_OBSIDIAN
import org.fossify.musicplayer.helpers.LiquidGlassBackdrop
import org.fossify.musicplayer.helpers.LiquidGlassBitmapHelper
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.helpers.MusicFolderHelper
import org.fossify.musicplayer.helpers.SHOW_FILENAME_ALWAYS
import org.fossify.musicplayer.helpers.SHOW_FILENAME_IF_UNAVAILABLE
import org.fossify.musicplayer.helpers.SHOW_FILENAME_NEVER
import org.fossify.musicplayer.playback.CustomCommands
import org.fossify.musicplayer.playback.PlaybackService
import java.util.Locale
import kotlin.system.exitProcess

class SettingsActivity : SimpleControllerActivity() {
    companion object {
        private const val CARD_CORNER_DP = 26f
        private const val CLOSE_CORNER_DP = 22f
        private const val BG_BLUR_RADIUS = 64f
        private const val AMBIENT_SAMPLE_SIZE = 256
        private const val LYRICS_SCALE_COMPACT = 0
        private const val LYRICS_SCALE_NORMAL = 1
        private const val LYRICS_SCALE_LARGE = 2
        private const val FOLDER_ACTION_PICK = 1
        private const val FOLDER_ACTION_ALL = 2
    }

    private var currentBackdrop: LiquidGlassBackdrop? = null
    private var hasArtworkBackdrop = false
    private val binding by viewBinding(ActivitySettingsBinding::inflate)
    private val pickMusicFolderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val selected = MusicFolderHelper.persistSelectedFolder(this, uri)
            binding.settingsMusicFolder.text = selected.label
            toast(getString(R.string.folder_selected, selected.label))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        LiquidGlassHelper.syncPreferences(this)
        setupEdgeToEdge(padBottomSystem = listOf(binding.settingsNestedScrollview))
        setupMaterialScrollListener(binding.settingsNestedScrollview, binding.settingsAppbar)
        LiquidGlassBitmapHelper.applyNativeBlur(binding.settingsBgArt, BG_BLUR_RADIUS)
        binding.settingsCloseBtn.setOnClickListener { finish() }
        binding.settingsHeroCard.setOnClickListener { showMusicFolderOptions() }
        org.fossify.musicplayer.helpers.MicroSpringHelper.attachSpringPress(binding.settingsCloseBtn)
        org.fossify.musicplayer.helpers.MicroSpringHelper.attachSpringPress(
            binding.settingsHeroCard,
            org.fossify.musicplayer.helpers.MicroSpringHelper.SCALE_CARD
        )
        loadAmbientBackdrop()
    }

    override fun onResume() {
        super.onResume()
        LiquidGlassHelper.syncPreferences(this)
        val textColor = getProperTextColor()
        binding.settingsHeaderTitle.setTextColor(textColor)
        binding.settingsCloseIcon.applyColorFilter(textColor)
        bindControls()
        updateTextColors(binding.settingsNestedScrollview)
        applyGlassTheme(if (hasArtworkBackdrop) currentBackdrop else null)
    }

    private fun bindControls() = binding.apply {
        settingsOpenEqualizerHolder.setOnClickListener {
            startActivity(Intent(this@SettingsActivity, EqualizerActivity::class.java))
        }
        settingsGlassStyle.text = if (config.glassStyle == GLASS_STYLE_FROSTED) {
            getString(R.string.glass_style_frosted)
        } else {
            getString(R.string.glass_style_obsidian)
        }
        settingsGlassStyleHolder.setOnClickListener {
            val items = arrayListOf(
                RadioItem(GLASS_STYLE_OBSIDIAN, getString(R.string.glass_style_obsidian)),
                RadioItem(GLASS_STYLE_FROSTED, getString(R.string.glass_style_frosted))
            )
            RadioGroupDialog(this@SettingsActivity, items, config.glassStyle) { selected ->
                config.glassStyle = selected as Int
                LiquidGlassHelper.syncPreferences(this@SettingsActivity)
                settingsGlassStyle.text = if (config.glassStyle == GLASS_STYLE_FROSTED) {
                    getString(R.string.glass_style_frosted)
                } else {
                    getString(R.string.glass_style_obsidian)
                }
                applyGlassTheme(if (hasArtworkBackdrop) currentBackdrop else null)
            }
        }
        settingsAccentColor.text = accentModeLabel(config.accentColorMode)
        settingsAccentColorHolder.setOnClickListener { showAccentPicker() }
        settingsColorCustomizationHolder.setOnClickListener { startCustomizationActivity() }
        settingsWidgetColorCustomizationHolder.setOnClickListener {
            Intent(this@SettingsActivity, WidgetConfigureActivity::class.java).apply {
                putExtra(IS_CUSTOMIZING_COLORS, true)
                startActivity(this)
            }
        }
        settingsUseEnglishHolder.beVisibleIf(
            (config.wasUseEnglishToggled || Locale.getDefault().language != "en") && !isTiramisuPlus()
        )
        settingsUseEnglish.isChecked = config.useEnglish
        settingsUseEnglishHolder.setOnClickListener {
            settingsUseEnglish.toggle()
            config.useEnglish = settingsUseEnglish.isChecked
            exitProcess(0)
        }
        settingsLanguage.text = Locale.getDefault().displayLanguage
        settingsLanguageHolder.beVisibleIf(isTiramisuPlus())
        settingsLanguageHolder.setOnClickListener { launchChangeAppLanguageIntent() }
        settingsSwapPrevNext.isChecked = config.swapPrevNext
        settingsSwapPrevNextHolder.setOnClickListener {
            settingsSwapPrevNext.toggle()
            config.swapPrevNext = settingsSwapPrevNext.isChecked
        }
        settingsShowRecommendations.isChecked = config.showRecommendations
        settingsShowRecommendationsHolder.setOnClickListener {
            settingsShowRecommendations.toggle()
            config.showRecommendations = settingsShowRecommendations.isChecked
        }
        settingsAutoFetchLyrics.isChecked = config.autoFetchLyrics
        settingsAutoFetchLyricsHolder.setOnClickListener {
            settingsAutoFetchLyrics.toggle()
            config.autoFetchLyrics = settingsAutoFetchLyrics.isChecked
        }
        settingsLyricsSize.text = lyricsSizeLabel(config.lyricsTextScale)
        settingsLyricsSizeHolder.setOnClickListener { showLyricsSizePicker() }
        settingsShowFilename.text = replaceTitleText()
        settingsShowFilenameHolder.setOnClickListener { showReplaceTitlePicker() }
        settingsManageShownTabsHolder.setOnClickListener {
            ManageVisibleTabsDialog(this@SettingsActivity) { result ->
                if (config.showTabs != result) {
                    config.showTabs = result
                    withPlayer { sendCommand(CustomCommands.RELOAD_CONTENT) }
                }
            }
        }
        settingsMusicFolder.text = MusicFolderHelper.currentFolder(this@SettingsActivity)?.label
            ?: getString(R.string.all_folders)
        settingsMusicFolderHolder.setOnClickListener { showMusicFolderOptions() }
        val activeProviders = org.fossify.musicplayer.helpers.ProviderRegistry.loadProviders(this@SettingsActivity)
            .count { it.enabled }
        settingsProvidersSummary.text = getString(R.string.providers_active_count, activeProviders)
        settingsProvidersHolder.setOnClickListener {
            startActivity(Intent(this@SettingsActivity, ProvidersActivity::class.java))
        }
        settingsManageExcludedFoldersHolder.setOnClickListener {
            startActivity(Intent(this@SettingsActivity, ExcludedFoldersActivity::class.java))
        }
    }

    private fun showMusicFolderOptions() {
        val current = MusicFolderHelper.currentFolder(this)
        if (current == null) {
            launchMusicFolderPicker()
            return
        }
        val items = arrayListOf(
            RadioItem(FOLDER_ACTION_PICK, getString(R.string.use_this_folder)),
            RadioItem(FOLDER_ACTION_ALL, getString(R.string.all_folders))
        )
        RadioGroupDialog(this, items, FOLDER_ACTION_PICK) { selected ->
            when (selected as Int) {
                FOLDER_ACTION_PICK -> launchMusicFolderPicker()
                FOLDER_ACTION_ALL -> {
                    MusicFolderHelper.clearSelectedFolder(this)
                    binding.settingsMusicFolder.text = getString(R.string.all_folders)
                    toast(R.string.folder_reset_all)
                }
            }
        }
    }

    private fun launchMusicFolderPicker() {
        try {
            pickMusicFolderLauncher.launch(null)
        } catch (ignored: ActivityNotFoundException) {
            toast(R.string.folder_picker_unavailable)
        }
    }

    private fun showAccentPicker() {
        val items = arrayListOf(
            RadioItem(ACCENT_MODE_DEFAULT, getString(R.string.accent_default_sky)),
            RadioItem(ACCENT_MODE_ADAPTIVE, getString(R.string.accent_adaptive)),
            RadioItem(ACCENT_MODE_CRIMSON, getString(R.string.accent_crimson)),
            RadioItem(ACCENT_MODE_EMERALD, getString(R.string.accent_emerald)),
            RadioItem(ACCENT_MODE_AMETHYST, getString(R.string.accent_amethyst)),
            RadioItem(ACCENT_MODE_AMBER, getString(R.string.accent_amber)),
            RadioItem(ACCENT_MODE_ICE, getString(R.string.accent_ice))
        )
        RadioGroupDialog(this, items, config.accentColorMode) { selected ->
            config.accentColorMode = selected as Int
            LiquidGlassHelper.syncPreferences(this)
            binding.settingsAccentColor.text = accentModeLabel(config.accentColorMode)
            applyGlassTheme(currentBackdrop)
        }
    }

    private fun accentModeLabel(mode: Int) = getString(
        when (mode) {
            ACCENT_MODE_ADAPTIVE -> R.string.accent_adaptive
            ACCENT_MODE_CRIMSON -> R.string.accent_crimson
            ACCENT_MODE_EMERALD -> R.string.accent_emerald
            ACCENT_MODE_AMETHYST -> R.string.accent_amethyst
            ACCENT_MODE_AMBER -> R.string.accent_amber
            ACCENT_MODE_ICE -> R.string.accent_ice
            else -> R.string.accent_default_sky
        }
    )

    private fun showLyricsSizePicker() {
        val items = arrayListOf(
            RadioItem(LYRICS_SCALE_COMPACT, getString(R.string.lyrics_size_compact)),
            RadioItem(LYRICS_SCALE_NORMAL, getString(R.string.lyrics_size_normal)),
            RadioItem(LYRICS_SCALE_LARGE, getString(R.string.lyrics_size_large))
        )
        RadioGroupDialog(this, items, config.lyricsTextScale) { selected ->
            config.lyricsTextScale = selected as Int
            binding.settingsLyricsSize.text = lyricsSizeLabel(config.lyricsTextScale)
        }
    }

    private fun showReplaceTitlePicker() {
        val items = arrayListOf(
            RadioItem(SHOW_FILENAME_NEVER, getString(org.fossify.commons.R.string.never)),
            RadioItem(SHOW_FILENAME_IF_UNAVAILABLE, getString(R.string.title_is_not_available)),
            RadioItem(SHOW_FILENAME_ALWAYS, getString(org.fossify.commons.R.string.always))
        )
        RadioGroupDialog(this, items, config.showFilename) { selected ->
            config.showFilename = selected as Int
            binding.settingsShowFilename.text = replaceTitleText()
            refreshQueueAndTracks()
        }
    }

    private fun lyricsSizeLabel(scale: Int) = getString(
        when (scale) {
            LYRICS_SCALE_COMPACT -> R.string.lyrics_size_compact
            LYRICS_SCALE_LARGE -> R.string.lyrics_size_large
            else -> R.string.lyrics_size_normal
        }
    )

    private fun replaceTitleText() = getString(
        when (config.showFilename) {
            SHOW_FILENAME_NEVER -> org.fossify.commons.R.string.never
            SHOW_FILENAME_IF_UNAVAILABLE -> R.string.title_is_not_available
            else -> org.fossify.commons.R.string.always
        }
    )

    private fun loadAmbientBackdrop() {
        val track = PlaybackService.currentMediaItem?.toTrack()
        val fallbackAccent = LiquidGlassHelper.resolveAccentColor(this, getProperPrimaryColor())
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
        val textColor = getProperTextColor()
        binding.settingsBgArt.setImageBitmap(backdrop.blurredBitmap)
        binding.settingsAmbientMesh.updatePalette(backdrop.palette, backdrop.isDark)
        binding.settingsBgScrim.background = LiquidGlassHelper.createAmbientScrimDrawable(
            bgColor,
            accent,
            hasArtwork = hasArtworkBackdrop
        )
        binding.settingsHeaderTitle.setTextColor(textColor)
        binding.settingsCloseIcon.applyColorFilter(textColor)
        binding.settingsCloseBtn.configureGlass(
            backdrop, accent, backdrop.isDark, CLOSE_CORNER_DP,
            tier = org.fossify.musicplayer.helpers.GlassTier.ELEVATED
        )
        binding.settingsHeroCard.viscousPressEnabled = false
        binding.settingsHeroCard.configureGlass(
            backdrop, accent, backdrop.isDark, CARD_CORNER_DP,
            tier = org.fossify.musicplayer.helpers.GlassTier.ELEVATED
        )
        listOf(
            binding.settingsAudioCard,
            binding.settingsAppearanceCard,
            binding.settingsLyricsCard,
            binding.settingsGeneralCard
        ).forEach {
            it.viscousPressEnabled = false
            it.configureGlass(
                backdrop, accent, backdrop.isDark, CARD_CORNER_DP,
                tier = org.fossify.musicplayer.helpers.GlassTier.BASE
            )
        }
    }
}
