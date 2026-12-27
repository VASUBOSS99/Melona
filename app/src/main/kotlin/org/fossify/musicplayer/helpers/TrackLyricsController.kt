package org.fossify.musicplayer.helpers

import android.app.Activity
import android.net.Uri
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.adapters.LyricsAdapter
import org.fossify.musicplayer.databinding.ActivityTrackBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.ensureActivityNotDestroyed
import org.fossify.musicplayer.models.Track

/**
 * Manages the toggleable Liquid Glass synced lyrics deck inside TrackActivity.
 */
class TrackLyricsController(
    private val activity: Activity,
    private val binding: ActivityTrackBinding,
    private val onSeekToMs: (Long) -> Unit,
    private val onPickLrcFile: () -> Unit
) {
    companion object {
        private const val AUTO_SCROLL_PAUSE_MS = 3000L
        private const val PANEL_CORNER_DP = 24f
        private const val FADE_MS = 180L
        private const val HALF = 2
    }

    private val adapter = LyricsAdapter { line -> onSeekToMs(line.timeMs) }
    private var currentTrack: Track? = null
    private var currentDoc: LyricsDocument? = null
    private var userScrollingUntilMs = 0L
    private var lastLoadedTrackKey = ""
    var isVisible: Boolean = false
        private set

    init {
        val layoutManager = LinearLayoutManager(activity)
        binding.activityTrackLyricsList.layoutManager = layoutManager
        binding.activityTrackLyricsList.adapter = adapter
        binding.activityTrackLyricsList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    userScrollingUntilMs = System.currentTimeMillis() + AUTO_SCROLL_PAUSE_MS
                }
            }
        })
        binding.activityTrackLyricsClose.setOnClickListener { setVisible(false) }
        binding.activityTrackLyricsSearch.setOnClickListener { showSearchDialog() }
        binding.activityTrackLyricsEmptyAction.setOnClickListener { showSearchDialog() }
        binding.activityTrackLyricsImport.setOnClickListener { onPickLrcFile() }
        binding.activityTrackLyricsClear.setOnClickListener {
            val track = currentTrack ?: return@setOnClickListener
            LyricsRepository.clearCachedLyrics(activity, track)
            currentDoc = null
            renderDocument(null, isLoading = false)
        }
    }

    fun bindTrack(track: Track?) {
        currentTrack = track
        if (track == null) {
            lastLoadedTrackKey = ""
            currentDoc = null
            renderDocument(null, isLoading = false)
            return
        }
        val key = "${track.mediaStoreId}_${track.path}"
        if (key == lastLoadedTrackKey) return
        lastLoadedTrackKey = key
        loadLyricsFor(track)
    }

    fun toggle() {
        setVisible(!isVisible)
        if (isVisible && currentDoc == null) {
            currentTrack?.let { loadLyricsFor(it) }
        }
    }

    fun applyTheme(backdrop: LiquidGlassBackdrop?, accentColor: Int, isDark: Boolean) {
        val textColor = activity.getProperTextColor()
        binding.activityTrackLyricsCard.viscousPressEnabled = false
        binding.activityTrackLyricsCard.configureGlass(backdrop, accentColor, isDark, PANEL_CORNER_DP)
        binding.activityTrackLyricsStatus.setTextColor(accentColor)
        binding.activityTrackLyricsEmptyText.setTextColor(textColor)
        binding.activityTrackLyricsEmptyAction.setTextColor(accentColor)
        binding.activityTrackLyricsSearch.applyColorFilter(textColor)
        binding.activityTrackLyricsImport.applyColorFilter(textColor)
        binding.activityTrackLyricsClear.applyColorFilter(textColor)
        binding.activityTrackLyricsClose.applyColorFilter(textColor)
        adapter.updateStyle(textColor, accentColor, activity.config.lyricsTextScale)
    }

    fun updatePlaybackPosition(positionMs: Long) {
        if (!isVisible) return
        val doc = currentDoc ?: return
        if (!doc.isSynced || doc.lines.isEmpty()) return
        val index = LrcParser.findActiveIndex(doc.lines, positionMs)
        if (index < 0) return
        adapter.updateActiveIndex(index)
        if (System.currentTimeMillis() >= userScrollingUntilMs) {
            val lm = binding.activityTrackLyricsList.layoutManager as? LinearLayoutManager ?: return
            val offset = binding.activityTrackLyricsList.height / HALF
            lm.scrollToPositionWithOffset(index, offset)
        }
    }

    fun importFromUri(uri: Uri) {
        val track = currentTrack ?: return
        try {
            val text = activity.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (text.isBlank()) {
                activity.toast(R.string.lyrics_no_results)
                return
            }
            val doc = LyricsRepository.saveLyricsForTrack(activity, track, text, ".lrc")
            currentDoc = doc
            renderDocument(doc, isLoading = false)
            activity.toast(R.string.lyrics_saved)
        } catch (ignored: Exception) {
            activity.toast(R.string.lyrics_error)
        }
    }

    private fun setVisible(visible: Boolean) {
        isVisible = visible
        binding.activityTrackLyricsCard.animate().cancel()
        binding.activityTrackArtCard.animate().cancel()
        if (visible) {
            binding.activityTrackLyricsCard.alpha = 0f
            binding.activityTrackLyricsCard.beVisible()
            binding.activityTrackLyricsCard.animate().alpha(1f).setDuration(FADE_MS).start()
            binding.activityTrackArtCard.animate().alpha(0f).setDuration(FADE_MS).withEndAction {
                if (isVisible) binding.activityTrackArtCard.beGone()
            }.start()
        } else {
            binding.activityTrackArtCard.alpha = 0f
            binding.activityTrackArtCard.beVisible()
            binding.activityTrackArtCard.animate().alpha(1f).setDuration(FADE_MS).start()
            binding.activityTrackLyricsCard.animate().alpha(0f).setDuration(FADE_MS).withEndAction {
                if (!isVisible) binding.activityTrackLyricsCard.beGone()
            }.start()
        }
    }

    private fun loadLyricsFor(track: Track) {
        renderDocument(null, isLoading = true)
        ensureBackgroundThread {
            val local = LyricsRepository.loadLocalOrCached(activity, track)
            val resolved = local ?: if (activity.config.autoFetchLyrics) {
                LyricsRepository.fetchFromLrclib(activity, track)
            } else {
                null
            }
            activity.runOnUiThread {
                activity.ensureActivityNotDestroyed {
                    if (currentTrack?.mediaStoreId == track.mediaStoreId) {
                        currentDoc = resolved
                        renderDocument(resolved, isLoading = false)
                    }
                }
            }
        }
    }

    private fun renderDocument(doc: LyricsDocument?, isLoading: Boolean) {
        if (isLoading) {
            binding.activityTrackLyricsStatus.text = activity.getString(R.string.lyrics)
            binding.activityTrackLyricsEmptyText.text = activity.getString(R.string.lyrics_loading)
            binding.activityTrackLyricsEmpty.beVisible()
            binding.activityTrackLyricsEmptyAction.beGone()
            binding.activityTrackLyricsList.beGone()
            binding.activityTrackLyricsClear.beGone()
            return
        }
        if (doc == null || doc.lines.isEmpty()) {
            binding.activityTrackLyricsStatus.text = activity.getString(R.string.lyrics)
            binding.activityTrackLyricsEmptyText.text = activity.getString(R.string.lyrics_empty)
            binding.activityTrackLyricsEmpty.beVisible()
            binding.activityTrackLyricsEmptyAction.beVisible()
            binding.activityTrackLyricsList.beGone()
            binding.activityTrackLyricsClear.beGone()
            return
        }
        val tag = activity.getString(if (doc.isSynced) R.string.lyrics_synced else R.string.lyrics_plain)
        binding.activityTrackLyricsStatus.text = if (doc.sourceLabel.isNotBlank()) {
            "$tag · ${doc.sourceLabel}"
        } else {
            tag
        }
        adapter.submitLines(doc.lines, doc.isSynced)
        binding.activityTrackLyricsEmpty.beGone()
        binding.activityTrackLyricsList.beVisible()
        binding.activityTrackLyricsClear.beVisibleIf(doc.sourceLabel == "Offline" || doc.sourceLabel == "LRCLIB")
    }

    private fun showSearchDialog() {
        val track = currentTrack ?: return
        val initial = "${track.title} ${track.artist}".trim()
        val input = EditText(activity).apply {
            hint = activity.getString(R.string.lyrics_search_hint)
            setText(initial)
            setTextColor(activity.getProperTextColor())
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.lyrics_search_online)
            .setView(input)
            .setPositiveButton(org.fossify.commons.R.string.search) { _, _ ->
                val query = input.text?.toString()?.trim().orEmpty()
                if (query.isNotEmpty()) performOnlineSearch(track, query)
            }
            .setNegativeButton(org.fossify.commons.R.string.cancel, null)
            .create()
        dialog.setOnShowListener { LiquidGlassDialogHelper.applyGlassToAlertDialog(activity, dialog) }
        dialog.show()
    }

    private fun performOnlineSearch(track: Track, query: String) {
        renderDocument(null, isLoading = true)
        ensureBackgroundThread {
            val results = LyricsRepository.searchLrclib(query)
            activity.runOnUiThread {
                activity.ensureActivityNotDestroyed {
                    if (results.isEmpty()) {
                        renderDocument(currentDoc, isLoading = false)
                        activity.toast(R.string.lyrics_no_results)
                        return@ensureActivityNotDestroyed
                    }
                    val labels = results.map { item ->
                        val syncTag = if (!item.syncedLyrics.isNullOrBlank()) {
                            activity.getString(R.string.lyrics_synced)
                        } else {
                            activity.getString(R.string.lyrics_plain)
                        }
                        val dur = LrcParser.formatDurationTag(item.durationSec.toFloat())
                        "${item.trackName} · ${item.artistName} ($dur · $syncTag)"
                    }.toTypedArray()

                    val dialog = AlertDialog.Builder(activity)
                        .setTitle(R.string.lyrics_search_online)
                        .setItems(labels) { _, which ->
                            val picked = results[which]
                            val raw = picked.syncedLyrics ?: picked.plainLyrics ?: return@setItems
                            val saved = LyricsRepository.saveLyricsForTrack(activity, track, raw, "LRCLIB")
                            currentDoc = saved
                            renderDocument(saved, isLoading = false)
                            activity.toast(R.string.lyrics_saved)
                        }
                        .setOnCancelListener { renderDocument(currentDoc, isLoading = false) }
                        .create()
                    dialog.setOnShowListener { LiquidGlassDialogHelper.applyGlassToAlertDialog(activity, dialog) }
                    dialog.show()
                }
            }
        }
    }
}
