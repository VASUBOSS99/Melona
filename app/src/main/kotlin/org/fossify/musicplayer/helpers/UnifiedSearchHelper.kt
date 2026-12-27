package org.fossify.musicplayer.helpers

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.activities.MainActivity
import org.fossify.musicplayer.adapters.RemoteTrackAdapter
import org.fossify.musicplayer.databinding.ActivityMainBinding
import org.fossify.musicplayer.models.AudioQuality
import org.fossify.musicplayer.models.RemoteTrackResult
import org.fossify.musicplayer.models.Track

private const val SEARCH_DEBOUNCE_MS = 380L
private const val CARD_CORNER_DP = 22f
private const val PILL_CORNER_DP = 999f
private const val MS_PER_SEC_SEARCH = 1000L

/**
 * Handles debounced unified remote search directly from MainActivity's bottom search bar,
 * displaying results with monospace provider badges and click-to-stream / Cache All actions.
 */
class UnifiedSearchHelper(
    private val activity: MainActivity,
    private val binding: ActivityMainBinding
) {
    private val handler = Handler(Looper.getMainLooper())
    private val results = ArrayList<RemoteTrackResult>()
    private var pendingRunnable: Runnable? = null
    private var lastQuery = ""
    private var currentBackdrop: LiquidGlassBackdrop? = null
    private var currentAccent: Int = LiquidGlassHelper.DEFAULT_MELONA_ACCENT

    private val adapter = RemoteTrackAdapter(
        items = results,
        onRowClick = ::streamTrack,
        onSelectionChanged = { count ->
            binding.mainUnifiedCacheBtn.text = if (count > 0) "Cache ($count)" else "Cache All"
        }
    )

    init {
        binding.mainUnifiedSearchList.layoutManager = LinearLayoutManager(activity)
        binding.mainUnifiedSearchList.adapter = adapter
        binding.mainUnifiedSearchCard.viscousPressEnabled = false
        binding.mainUnifiedCloseBtn.setOnClickListener { hide() }
        binding.mainUnifiedCacheBtn.setOnClickListener { cacheSelectedOrAll() }
    }

    fun onQueryChanged(query: String) {
        val clean = query.trim()
        pendingRunnable?.let { handler.removeCallbacks(it) }
        if (clean.length < 2 || ProviderRegistry.enabledRemoteProviders(activity).isEmpty()) {
            hide()
            return
        }
        lastQuery = clean
        val task = Runnable { runRemoteSearch(clean) }
        pendingRunnable = task
        handler.postDelayed(task, SEARCH_DEBOUNCE_MS)
    }

    fun hide() {
        pendingRunnable?.let { handler.removeCallbacks(it) }
        lastQuery = ""
        binding.mainUnifiedSearchCard.isVisible = false
    }

    fun release() {
        pendingRunnable?.let { handler.removeCallbacks(it) }
    }

    fun applyTheme(backdrop: LiquidGlassBackdrop?, accent: Int, isDark: Boolean) {
        currentBackdrop = backdrop
        currentAccent = accent
        val bgColor = activity.getProperBackgroundColor()
        val textColor = activity.getProperTextColor()
        val readable = LiquidGlassHelper.readableAccent(accent, isDark)
        binding.mainUnifiedSearchCard.configureGlass(
            backdrop, accent, isDark, CARD_CORNER_DP, false, GlassTier.FLOATING
        )
        binding.mainUnifiedSearchTitle.setTextColor(textColor)
        binding.mainUnifiedCloseBtn.setTextColor(textColor)
        binding.mainUnifiedCloseBtn.background = LiquidGlassHelper.createLayeredGlass(
            activity, bgColor, accent, GlassTier.BASE, false, PILL_CORNER_DP
        )
        binding.mainUnifiedCacheBtn.setTextColor(if (isDark) Color.WHITE else textColor)
        binding.mainUnifiedCacheBtn.background = LiquidGlassHelper.createLayeredGlass(
            activity, bgColor, readable, GlassTier.ELEVATED, true, PILL_CORNER_DP
        )
        adapter.updateAccent(readable)
    }

    private fun runRemoteSearch(query: String) {
        ensureBackgroundThread {
            val hits = ProviderRouter.searchAllActive(activity, query)
            activity.runOnUiThread {
                if (lastQuery != query || hits.isEmpty()) {
                    binding.mainUnifiedSearchCard.isVisible = false
                    return@runOnUiThread
                }
                binding.mainUnifiedSearchTitle.text = "Cloud Results (${hits.size})"
                adapter.replaceItems(hits)
                binding.mainUnifiedSearchCard.isVisible = true
            }
        }
    }

    private fun streamTrack(item: RemoteTrackResult) {
        val streamTrack = Track(
            id = 0,
            mediaStoreId = item.id.hashCode().toLong(),
            title = item.title,
            artist = item.artist,
            path = item.streamUrl,
            duration = item.durationSec,
            album = item.album.ifBlank { item.sourceBadge },
            genre = "",
            coverArt = item.coverUrl.orEmpty(),
            playListId = 0,
            trackId = null,
            discNumber = null,
            folderName = item.sourceBadge,
            albumId = 0L,
            artistId = 0L,
            genreId = 0L,
            year = 0,
            dateAdded = (System.currentTimeMillis() / MS_PER_SEC_SEARCH).toInt(),
            orderInPlaylist = 0
        )
        hide()
        activity.prepareAndPlay(listOf(streamTrack), startIndex = 0, startActivity = true)
    }

    private fun cacheSelectedOrAll() {
        val chosen = adapter.getSelected().ifEmpty { results.toList() }
        if (chosen.isEmpty()) return
        val quality = AudioQuality.MP3_320
        LiquidGlassToast.show(activity, "Caching ${chosen.size} track(s)…", GlassToastType.INFO, currentBackdrop)
        ensureBackgroundThread {
            var ok = 0
            chosen.forEach { hit ->
                val preview = hit.toDownloadPreview(quality)
                DownloaderRepository.downloadToLibrary(activity, preview) { }.onSuccess { saved ->
                    DownloaderRepository.addTrackToDownloadsPlaylist(activity, preview, saved)
                    ok++
                }
            }
            activity.runOnUiThread {
                LiquidGlassToast.show(
                    activity,
                    "Cached $ok/${chosen.size} track(s) to Downloads",
                    if (ok > 0) GlassToastType.SUCCESS else GlassToastType.ERROR,
                    currentBackdrop
                )
            }
        }
    }
}
