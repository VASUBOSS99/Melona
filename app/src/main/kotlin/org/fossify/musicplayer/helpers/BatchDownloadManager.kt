package org.fossify.musicplayer.helpers

import android.content.Context
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.musicplayer.R
import org.fossify.musicplayer.adapters.DownloaderQueueAdapter
import org.fossify.musicplayer.models.DownloadPreview
import org.fossify.musicplayer.models.DownloadQueueItem
import org.fossify.musicplayer.models.DownloadStatus
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private const val MAX_CONCURRENT_DOWNLOADS = 3
private const val PERCENT_DONE = 100

/**
 * Processes batch downloads concurrently (up to 3 workers) with overall progress tracking and Cancel All.
 */
object BatchDownloadManager {
    private val executor = Executors.newFixedThreadPool(MAX_CONCURRENT_DOWNLOADS)
    private val cancelled = AtomicBoolean(false)
    private val activeCount = AtomicInteger(0)
    private val totalCount = AtomicInteger(0)
    private val completedCount = AtomicInteger(0)

    fun cancelAll(
        activity: BaseSimpleActivity,
        queueItems: MutableList<DownloadQueueItem>,
        adapter: DownloaderQueueAdapter?,
        onBatchProgress: (percent: Int, active: Boolean) -> Unit,
        backdrop: LiquidGlassBackdrop?
    ) {
        cancelled.set(true)
        activeCount.set(0)
        activity.runOnUiThread {
            queueItems.forEachIndexed { idx, item ->
                if (item.status == DownloadStatus.FINDING_AUDIO ||
                    item.status == DownloadStatus.DOWNLOADING ||
                    item.status == DownloadStatus.FETCHING_METADATA
                ) {
                    item.status = DownloadStatus.FAILED
                    item.statusNote = "Cancelled"
                    adapter?.notifyItemChanged(idx)
                }
            }
            onBatchProgress(0, false)
            LiquidGlassToast.show(activity, "Cancelled active downloads", GlassToastType.INFO, backdrop)
        }
    }

    fun enqueueBatch(
        activity: BaseSimpleActivity,
        context: Context,
        previews: List<DownloadPreview>,
        queueItems: MutableList<DownloadQueueItem>,
        adapter: DownloaderQueueAdapter?,
        onQueueChanged: () -> Unit,
        onBatchProgress: (percent: Int, active: Boolean) -> Unit,
        backdrop: LiquidGlassBackdrop?
    ) {
        if (previews.isEmpty()) return
        cancelled.set(false)
        if (activeCount.get() == 0) {
            totalCount.set(0)
            completedCount.set(0)
        }
        totalCount.addAndGet(previews.size)
        previews.forEach { preview ->
            val id = UUID.randomUUID().toString()
            val item = DownloadQueueItem(
                id = id,
                title = preview.title,
                artist = preview.artist,
                coverUrl = preview.coverUrl,
                sourceUrl = preview.sourceUrl,
                quality = preview.quality,
                status = DownloadStatus.FINDING_AUDIO
            )
            queueItems.add(0, item)
            adapter?.notifyItemInserted(0)
            activeCount.incrementAndGet()
            submitWorker(activity, context, id, preview, queueItems, adapter, onBatchProgress, backdrop)
        }
        onQueueChanged()
        onBatchProgress(currentOverallPercent(), true)
    }

    private fun submitWorker(
        activity: BaseSimpleActivity,
        context: Context,
        id: String,
        preview: DownloadPreview,
        queueItems: MutableList<DownloadQueueItem>,
        adapter: DownloaderQueueAdapter?,
        onBatchProgress: (percent: Int, active: Boolean) -> Unit,
        backdrop: LiquidGlassBackdrop?
    ) {
        executor.execute {
            if (cancelled.get()) {
                finishWorker(activity, onBatchProgress)
                return@execute
            }
            activity.runOnUiThread {
                DownloaderUiHelper.updateQueueById(queueItems, adapter, id) {
                    it.status = DownloadStatus.DOWNLOADING
                    it.progressPercent = 0
                }
            }
            val result = DownloaderRepository.downloadToLibrary(context, preview) { pct ->
                if (!cancelled.get()) {
                    activity.runOnUiThread {
                        DownloaderUiHelper.updateQueueById(queueItems, adapter, id) {
                            it.status = DownloadStatus.DOWNLOADING
                            it.progressPercent = pct
                        }
                    }
                }
            }
            if (cancelled.get()) {
                finishWorker(activity, onBatchProgress)
                return@execute
            }
            handleResult(activity, context, id, preview, result, queueItems, adapter, backdrop)
            finishWorker(activity, onBatchProgress)
        }
    }

    private fun handleResult(
        activity: BaseSimpleActivity,
        context: Context,
        id: String,
        preview: DownloadPreview,
        result: Result<SavedDownloadResult>,
        queueItems: MutableList<DownloadQueueItem>,
        adapter: DownloaderQueueAdapter?,
        backdrop: LiquidGlassBackdrop?
    ) {
        result.onSuccess { saved ->
            val track = DownloaderRepository.addTrackToDownloadsPlaylist(context, preview, saved)
            activity.runOnUiThread {
                DownloaderUiHelper.updateQueueById(queueItems, adapter, id) {
                    it.status = DownloadStatus.COMPLETED
                    it.progressPercent = PERCENT_DONE
                    it.savedPath = saved.path
                    it.savedUri = saved.contentUri
                    it.savedTrack = track
                    it.mimeType = saved.mimeType
                    it.statusNote = context.getString(R.string.downloader_saved_note)
                }
                LiquidGlassToast.show(
                    activity, "Saved \"${preview.title}\" to Downloads", GlassToastType.SUCCESS, backdrop
                )
            }
        }.onFailure { err ->
            activity.runOnUiThread {
                DownloaderUiHelper.updateQueueById(queueItems, adapter, id) {
                    it.status = DownloadStatus.FAILED
                    it.statusNote = err.message ?: "Download failed"
                }
                LiquidGlassToast.show(activity, err.message ?: "Download failed", GlassToastType.ERROR, backdrop)
            }
        }
    }

    private fun finishWorker(
        activity: BaseSimpleActivity,
        onBatchProgress: (percent: Int, active: Boolean) -> Unit
    ) {
        completedCount.incrementAndGet()
        val remaining = activeCount.decrementAndGet().coerceAtLeast(0)
        val pct = currentOverallPercent()
        activity.runOnUiThread {
            onBatchProgress(if (remaining == 0) PERCENT_DONE else pct, remaining > 0)
        }
    }

    private fun currentOverallPercent(): Int {
        val total = totalCount.get().coerceAtLeast(1)
        return ((completedCount.get().toFloat() / total.toFloat()) * PERCENT_DONE).toInt().coerceIn(0, PERCENT_DONE)
    }
}
