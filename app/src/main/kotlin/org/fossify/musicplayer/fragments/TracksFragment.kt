package org.fossify.musicplayer.fragments

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import androidx.core.graphics.ColorUtils
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.dialogs.PermissionRequiredDialog
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.activities.MainActivity
import org.fossify.musicplayer.activities.SimpleActivity
import org.fossify.musicplayer.adapters.RecommendedTracksAdapter
import org.fossify.musicplayer.adapters.TracksAdapter
import org.fossify.musicplayer.databinding.FragmentTracksBinding
import org.fossify.musicplayer.dialogs.ChangeSortingDialog
import org.fossify.musicplayer.extensions.audioHelper
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.mediaScanner
import org.fossify.musicplayer.extensions.viewBinding
import org.fossify.musicplayer.helpers.LiquidGlassBackdrop
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.helpers.MusicFolderHelper
import org.fossify.musicplayer.helpers.RecommendationHelper
import org.fossify.musicplayer.helpers.RecommendedTrack
import org.fossify.musicplayer.helpers.TAB_TRACKS
import org.fossify.musicplayer.models.Track
import org.fossify.musicplayer.models.sortSafely
import org.fossify.musicplayer.playback.PlaybackService
import kotlin.random.Random

// Artists -> Albums -> Tracks
class TracksFragment(context: Context, attributeSet: AttributeSet) : MyViewPagerFragment(context, attributeSet) {
    companion object {
        private const val COLLAPSED_CHEVRON_ROTATION = 180f
        private const val EXPANDED_CHEVRON_ROTATION = 0f
        private const val SUMMARY_CORNER_DP = 24f
        private const val STATUS_CORNER_DP = 26f
        private const val BUTTON_CORNER_DP = 20f
    }

    private var tracks = ArrayList<Track>()
    private var recommendedItems = ArrayList<RecommendedTrack>()
    private var recommendationsAdapter: RecommendedTracksAdapter? = null
    private var shuffleSeed = 0
    private var isSearchActive = false
    private var currentBackdrop: LiquidGlassBackdrop? = null
    private var currentGlassAccent = context.getProperPrimaryColor()
    private val binding by viewBinding(FragmentTracksBinding::bind)

    override fun setupFragment(activity: BaseSimpleActivity) {
        binding.tracksPlayAllBtn.setOnClickListener {
            if (tracks.isNotEmpty()) playTracksAt(activity, tracks, 0)
        }
        binding.tracksShuffleAllBtn.setOnClickListener {
            if (tracks.isNotEmpty()) {
                context.config.isShuffleEnabled = true
                playTracksAt(activity, tracks, Random.nextInt(tracks.size))
            }
        }
        listOf(
            binding.tracksPlayAllBtn,
            binding.tracksShuffleAllBtn,
            binding.tracksUseFolderBtn
        ).forEach { org.fossify.musicplayer.helpers.MicroSpringHelper.attachSpringPress(it) }
        binding.tracksFolderChip.setOnClickListener {
            (activity as? MainActivity)?.showMusicFolderOptions()
        }
        binding.tracksUseFolderBtn.setOnClickListener {
            (activity as? MainActivity)?.openMusicFolderPicker()
        }
        binding.tracksRecommendationsRefresh.setOnClickListener {
            shuffleSeed++
            refreshRecommendationsOnly(activity)
        }
        binding.tracksRecommendationsToggle.setOnClickListener {
            val expanded = !context.config.recommendationsExpanded
            context.config.recommendationsExpanded = expanded
            binding.tracksRecommendationsList.beVisibleIf(expanded)
            binding.tracksRecommendationsToggle.rotation =
                if (expanded) EXPANDED_CHEVRON_ROTATION else COLLAPSED_CHEVRON_ROTATION
        }

        ensureBackgroundThread {
            tracks = context.audioHelper.getAllTracks()
            val selectedFolder = MusicFolderHelper.currentFolder(context)
            val excludedFolders = context.config.excludedFolders
            tracks = tracks.filter {
                if (selectedFolder != null && selectedFolder.path.isNotEmpty()) {
                    MusicFolderHelper.isPathInsideFolder(it.path, selectedFolder.path)
                } else {
                    !excludedFolders.contains(it.path.getParentPath())
                }
            }.toMutableList() as ArrayList<Track>

            val currentTrackId = PlaybackService.currentMediaItem?.mediaId?.toLongOrNull()
            val recommendations = if (context.config.showRecommendations && tracks.isNotEmpty()) {
                RecommendationHelper.buildRecommendations(
                    context = context,
                    allTracks = tracks,
                    currentMediaStoreId = currentTrackId,
                    shuffleSeed = shuffleSeed
                )
            } else {
                emptyList()
            }

            activity.runOnUiThread {
                bindTracksUi(activity, recommendations)
            }
        }
    }

    fun updateScanStatus(message: String) {
        if (tracks.isEmpty() && message.isNotEmpty()) {
            binding.tracksPlaceholder.text = message
            binding.tracksStatusCard.beVisible()
            binding.tracksUseFolderBtn.beVisible()
        }
    }

    private fun bindTracksUi(activity: BaseSimpleActivity, recommendations: List<RecommendedTrack>) {
        val scanning = activity.mediaScanner.isScanning()
        val isDark = LiquidGlassHelper.isDarkThemeColor(context.getProperBackgroundColor())
        val selectedFolder = MusicFolderHelper.currentFolder(context)
        binding.tracksFolderChipLabel.text = selectedFolder?.label ?: context.getString(R.string.all_folders)
        binding.tracksShimmerLoader.configureTheme(isDark)
        binding.tracksShimmerLoader.beVisibleIf(tracks.isEmpty() && scanning)
        binding.updateTracksStatusCard(
            tracksEmpty = tracks.isEmpty(),
            isSearchActive = isSearchActive,
            scanning = scanning,
            scanMessage = activity.mediaScanner.lastStatusMessage
        )
        binding.updateTracksSummary(tracks, isSearchActive)

        val adapter = binding.tracksList.adapter
        if (adapter == null) {
            TracksAdapter(
                activity = activity,
                recyclerView = binding.tracksList,
                sourceType = TracksAdapter.TYPE_TRACKS,
                items = tracks
            ) {
                playTracksAt(activity, tracks, tracks.indexOf(it as Track).coerceAtLeast(0))
            }.apply {
                binding.tracksList.adapter = this
            }

            if (context.areSystemAnimationsEnabled) {
                binding.tracksList.scheduleLayoutAnimation()
            }
        } else {
            (adapter as TracksAdapter).updateItems(tracks)
        }

        recommendedItems.clear()
        recommendedItems.addAll(recommendations)
        if (recommendationsAdapter == null) {
            recommendationsAdapter = RecommendedTracksAdapter(activity, recommendedItems) { index ->
                val recTracks = recommendedItems.map { it.track }
                if (index in recTracks.indices) {
                    playTracksAt(activity, recTracks, index)
                }
            }
            binding.tracksRecommendationsList.adapter = recommendationsAdapter
        } else {
            recommendationsAdapter?.notifyDataSetChanged()
        }

        val shouldShowRecs = context.config.showRecommendations &&
            tracks.isNotEmpty() &&
            recommendedItems.isNotEmpty() &&
            !isSearchActive
        binding.tracksRecommendationsCard.beVisibleIf(shouldShowRecs)
        val expanded = context.config.recommendationsExpanded
        binding.tracksRecommendationsList.beVisibleIf(expanded)
        binding.tracksRecommendationsToggle.rotation =
            if (expanded) EXPANDED_CHEVRON_ROTATION else COLLAPSED_CHEVRON_ROTATION

        setupGlassBackdrop(currentBackdrop, currentGlassAccent)
    }

    fun refreshRecommendationsOnly(activity: BaseSimpleActivity) {
        if (!context.config.showRecommendations || tracks.isEmpty()) {
            binding.tracksRecommendationsCard.beGone()
            return
        }

        ensureBackgroundThread {
            val currentTrackId = PlaybackService.currentMediaItem?.mediaId?.toLongOrNull()
            val recommendations = RecommendationHelper.buildRecommendations(
                context = context,
                allTracks = tracks,
                currentMediaStoreId = currentTrackId,
                shuffleSeed = shuffleSeed
            )
            activity.runOnUiThread {
                recommendedItems.clear()
                recommendedItems.addAll(recommendations)
                recommendationsAdapter?.notifyDataSetChanged()
                binding.tracksRecommendationsCard.beVisibleIf(recommendedItems.isNotEmpty() && !isSearchActive)
            }
        }
    }

    override fun finishActMode() {
        (binding.tracksList.adapter as? TracksAdapter)?.finishActMode()
    }

    override fun onSearchQueryChanged(text: String) {
        isSearchActive = text.isNotEmpty()
        binding.tracksSummaryCard.beVisibleIf(tracks.isNotEmpty() && !isSearchActive)
        binding.tracksRecommendationsCard.beVisibleIf(
            context.config.showRecommendations && tracks.isNotEmpty() &&
                recommendedItems.isNotEmpty() && !isSearchActive
        )

        val normalizedText = text.normalizeString()
        val filtered = ArrayList(
            tracks.filter { track ->
                val title = track.title.normalizeString()
                val artistAlbum = "${track.artist} - ${track.album}".normalizeString()
                title.contains(normalizedText, ignoreCase = true) ||
                    artistAlbum.contains(normalizedText, ignoreCase = true)
            }
        )
        (binding.tracksList.adapter as? TracksAdapter)?.updateItems(filtered, text)
        val noSearchMatch = filtered.isEmpty()
        binding.tracksPlaceholder.text = context.getString(org.fossify.commons.R.string.no_items_found)
        binding.tracksStatusSubtitle.beGoneIf(noSearchMatch)
        binding.tracksUseFolderBtn.beGoneIf(noSearchMatch)
        binding.tracksStatusCard.beVisibleIf(noSearchMatch)
    }

    override fun onSearchClosed() {
        isSearchActive = false
        binding.tracksSummaryCard.beVisibleIf(tracks.isNotEmpty())
        binding.tracksRecommendationsCard.beVisibleIf(
            context.config.showRecommendations && tracks.isNotEmpty() && recommendedItems.isNotEmpty()
        )
        (binding.tracksList.adapter as? TracksAdapter)?.updateItems(tracks)
        binding.tracksStatusSubtitle.beVisible()
        binding.tracksUseFolderBtn.beVisible()
        binding.tracksStatusCard.beGoneIf(tracks.isNotEmpty())
    }

    override fun onSortOpen(activity: SimpleActivity) {
        ChangeSortingDialog(activity, TAB_TRACKS) {
            val adapter = binding.tracksList.adapter as? TracksAdapter ?: return@ChangeSortingDialog
            tracks.sortSafely(activity.config.trackSorting)
            adapter.updateItems(tracks, forceUpdate = true)
        }
    }

    override fun setupColors(textColor: Int, adjustedPrimaryColor: Int) {
        if (currentGlassAccent == 0) {
            currentGlassAccent = adjustedPrimaryColor
        }
        binding.tracksPlaceholder.setTextColor(textColor)
        binding.tracksStatusSubtitle.setTextColor(textColor)
        binding.tracksFastscroller.updateColors(adjustedPrimaryColor)
        (binding.tracksList.adapter as? TracksAdapter)?.updateColors(textColor)
        setupGlassBackdrop(currentBackdrop, currentGlassAccent)
    }

    override fun setupGlassBackdrop(backdrop: LiquidGlassBackdrop?, accentColor: Int) {
        currentBackdrop = backdrop
        currentGlassAccent = accentColor
        val bgColor = context.getProperBackgroundColor()
        val textColor = context.getProperTextColor()
        val accent = if (currentGlassAccent != 0) currentGlassAccent else context.getProperPrimaryColor()
        val isDark = LiquidGlassHelper.isDarkThemeColor(bgColor)

        binding.tracksSummaryCard.viscousPressEnabled = false
        binding.tracksSummaryCard.configureGlass(
            backdrop, accent, isDark, SUMMARY_CORNER_DP, tier = org.fossify.musicplayer.helpers.GlassTier.BASE
        )
        binding.tracksActionsCluster.configureGlass(backdrop, accent, isDark)
        binding.tracksStatusCard.viscousPressEnabled = false
        binding.tracksStatusCard.configureGlass(
            backdrop, accent, isDark, STATUS_CORNER_DP, tier = org.fossify.musicplayer.helpers.GlassTier.BASE
        )

        val readableAccent = LiquidGlassHelper.readableAccent(accent, isDark)
        val buttonTextColor = if (LiquidGlassHelper.isDarkThemeColor(accent)) Color.WHITE else Color.BLACK
        binding.tracksUseFolderBtn.background = LiquidGlassHelper.createLayeredGlass(
            context = context,
            baseBackgroundColor = bgColor,
            accentColor = accent,
            tier = org.fossify.musicplayer.helpers.GlassTier.ELEVATED,
            isSelected = true,
            cornerRadiusDp = BUTTON_CORNER_DP
        )
        binding.tracksUseFolderLabel.setTextColor(buttonTextColor)
        binding.tracksUseFolderIcon.applyColorFilter(buttonTextColor)
        binding.tracksFolderChipLabel.setTextColor(readableAccent)
        binding.tracksFolderChipIcon.applyColorFilter(readableAccent)
        binding.tracksPlaceholder.setTextColor(textColor)
        binding.tracksStatusSubtitle.setTextColor(textColor)

        binding.tracksSummaryTitle.setTextColor(textColor)
        binding.tracksSummarySubtitle.setTextColor(textColor)
        binding.tracksPlayAllLabel.setTextColor(textColor)
        binding.tracksPlayAllIcon.applyColorFilter(textColor)
        binding.tracksShuffleAllLabel.setTextColor(readableAccent)
        binding.tracksShuffleAllIcon.applyColorFilter(readableAccent)

        binding.tracksRecommendationsCard.viscousPressEnabled = false
        binding.tracksRecommendationsCard.configureGlass(
            backdrop, accent, isDark, SUMMARY_CORNER_DP, tier = org.fossify.musicplayer.helpers.GlassTier.BASE
        )
        binding.tracksRecommendationsTitle.setTextColor(textColor)
        binding.tracksRecommendationsRefresh.applyColorFilter(textColor)
        binding.tracksRecommendationsToggle.applyColorFilter(textColor)

        recommendationsAdapter?.updateTheme(textColor, accent, bgColor)
    }
}

private fun TracksFragment.playTracksAt(activity: BaseSimpleActivity, list: List<Track>, startIndex: Int) {
    activity.hideKeyboard()
    activity.handleNotificationPermission { granted ->
        if (granted) {
            prepareAndPlay(list, startIndex)
        } else if (context is Activity) {
            PermissionRequiredDialog(
                activity,
                org.fossify.commons.R.string.allow_notifications_music_player,
                { activity.openNotificationSettings() }
            )
        }
    }
}

private fun FragmentTracksBinding.updateTracksStatusCard(
    tracksEmpty: Boolean,
    isSearchActive: Boolean,
    scanning: Boolean,
    scanMessage: String
) {
    val ctx = root.context
    if (tracksEmpty && !isSearchActive) {
        tracksPlaceholder.text = when {
            scanning && scanMessage.isNotEmpty() -> scanMessage
            scanning -> ctx.getString(R.string.scanning_music)
            else -> ctx.getString(org.fossify.commons.R.string.no_items_found)
        }
        tracksStatusSubtitle.text = ctx.getString(R.string.folder_picker_hint)
        tracksUseFolderBtn.beVisible()
        tracksStatusCard.beVisible()
    } else if (!tracksEmpty) {
        tracksStatusCard.beGone()
    }
}

private fun FragmentTracksBinding.updateTracksSummary(
    tracks: List<Track>,
    isSearchActive: Boolean
) {
    val shouldShowSummary = tracks.isNotEmpty() && !isSearchActive
    tracksSummaryCard.beVisibleIf(shouldShowSummary)
    if (!shouldShowSummary) return
    val ctx = root.context
    val trackCount = tracks.size
    val albumCount = tracks.map { it.albumId }.distinct().size
    val tracksLabel = ctx.resources.getQuantityString(R.plurals.tracks_plural, trackCount, trackCount)
    val albumsLabel = ctx.resources.getQuantityString(R.plurals.albums_plural, albumCount, albumCount)
    tracksSummarySubtitle.text = "$tracksLabel · $albumsLabel"
}
