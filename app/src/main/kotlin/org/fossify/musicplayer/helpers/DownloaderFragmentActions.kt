package org.fossify.musicplayer.helpers

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.view.isVisible
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.activities.ProvidersActivity
import org.fossify.musicplayer.adapters.DownloaderQueueAdapter
import org.fossify.musicplayer.adapters.RemoteTrackAdapter
import org.fossify.musicplayer.databinding.FragmentDownloaderBinding
import org.fossify.musicplayer.models.AudioQuality
import org.fossify.musicplayer.models.DownloadPreview
import org.fossify.musicplayer.models.DownloadQueueItem
import org.fossify.musicplayer.models.DownloadStatus
import org.fossify.musicplayer.models.RemoteTrackResult
import java.util.UUID

internal data class DownloaderActionContext(
    val activity: BaseSimpleActivity,
    val context: Context,
    val binding: FragmentDownloaderBinding,
    val queueItems: MutableList<DownloadQueueItem>,
    val queueAdapter: DownloaderQueueAdapter?,
    val searchResults: List<RemoteTrackResult>,
    val resultsAdapter: RemoteTrackAdapter?,
    val quality: AudioQuality,
    val backdrop: LiquidGlassBackdrop?,
    val onBatchProgress: (Int, Boolean) -> Unit
)

/**
 * Coordinates link resolution, provider search, preview actions, and batch progress for DownloaderFragment.
 */
internal object DownloaderFragmentActions {
    fun submitQueryOrLink(ctx: DownloaderActionContext) {
        val raw = ctx.binding.downloaderUrlInput.text?.toString()?.trim().orEmpty()
        if (raw.isEmpty()) {
            LiquidGlassToast.show(
                ctx.activity, ctx.context.getString(R.string.downloader_invalid_link),
                GlassToastType.ERROR, ctx.backdrop
            )
            return
        }
        val isUrl = raw.startsWith("http://", true) ||
            raw.startsWith("https://", true) ||
            raw.startsWith("spotify:", true)
        if (isUrl) fetchEnteredLink(ctx, raw) else searchProviders(ctx, raw)
    }

    fun enqueueSelected(ctx: DownloaderActionContext) {
        val picked = ctx.resultsAdapter?.getSelected().orEmpty().ifEmpty { ctx.searchResults.toList() }
        if (picked.isEmpty()) return
        val previews = picked.map { it.toDownloadPreview(ctx.quality) }
        BatchDownloadManager.enqueueBatch(
            ctx.activity, ctx.context, previews, ctx.queueItems, ctx.queueAdapter,
            { DownloaderUiHelper.syncQueueHeader(ctx.binding, ctx.queueItems.size) },
            ctx.onBatchProgress, ctx.backdrop
        )
    }

    private fun searchProviders(ctx: DownloaderActionContext, query: String) {
        LiquidGlassToast.show(ctx.activity, "Searching active providers…", GlassToastType.INFO, ctx.backdrop)
        ensureBackgroundThread {
            val hits = ProviderRouter.searchAllActive(ctx.context, query)
            ctx.activity.runOnUiThread {
                if (hits.isEmpty()) {
                    ctx.binding.downloaderResultsCard.isVisible = false
                    LiquidGlassToast.show(
                        ctx.activity, "No results — configure a provider in Settings",
                        GlassToastType.INFO, ctx.backdrop
                    )
                    return@runOnUiThread
                }
                ctx.binding.downloaderSelectAllBtn.text = ctx.context.getString(R.string.select_all_short)
                ctx.binding.downloaderResultsTitle.text = "RESULTS (${hits.size})"
                ctx.resultsAdapter?.replaceItems(hits)
                ctx.binding.downloaderResultsCard.isVisible = true
            }
        }
    }

    private fun fetchEnteredLink(ctx: DownloaderActionContext, raw: String) {
        val tempId = UUID.randomUUID().toString()
        ctx.queueItems.add(0, DownloaderUiHelper.buildPendingItem(tempId, raw, ctx.quality))
        ctx.queueAdapter?.notifyItemInserted(0)
        DownloaderUiHelper.syncQueueHeader(ctx.binding, ctx.queueItems.size)
        ensureBackgroundThread {
            val result = DownloaderRepository.fetchPreviews(ctx.context, raw, ctx.quality)
            ctx.activity.runOnUiThread {
                result.onSuccess { previews ->
                    DownloaderUiHelper.removeQueueById(ctx.queueItems, ctx.queueAdapter, ctx.binding, tempId)
                    bindPreviewCard(ctx, previews)
                    val first = previews.first()
                    val msg = if (!first.requiresApi) {
                        "Ready (${previews.size} item${if (previews.size > 1) "s" else ""})"
                    } else {
                        "Spotify preview loaded"
                    }
                    val toastType = if (!first.requiresApi) GlassToastType.SUCCESS else GlassToastType.INFO
                    LiquidGlassToast.show(ctx.activity, msg, toastType, ctx.backdrop)
                }.onFailure { err ->
                    DownloaderUiHelper.updateQueueById(ctx.queueItems, ctx.queueAdapter, tempId) { item ->
                        item.status = DownloadStatus.FAILED
                        item.statusNote = err.message ?: "Unable to resolve link"
                    }
                    LiquidGlassToast.show(
                        ctx.activity, err.message ?: "Network error", GlassToastType.ERROR, ctx.backdrop
                    )
                }
            }
        }
    }

    private fun bindPreviewCard(ctx: DownloaderActionContext, previews: List<DownloadPreview>) {
        val preview = previews.first()
        DownloaderUiHelper.bindPreview(ctx.binding, preview, previews.size)
        if (preview.requiresApi) {
            ctx.binding.downloaderPrimaryAction.setOnClickListener {
                ctx.activity.startActivity(Intent(ctx.activity, ProvidersActivity::class.java))
            }
            ctx.binding.downloaderSecondaryAction.setOnClickListener {
                try {
                    ctx.activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(preview.canonicalUrl)))
                } catch (ignored: ActivityNotFoundException) {
                    LiquidGlassToast.show(
                        ctx.activity, "No app available to open link", GlassToastType.ERROR, ctx.backdrop
                    )
                }
            }
        } else {
            ctx.binding.downloaderPrimaryAction.setOnClickListener {
                val batch = previews.map { it.copy(quality = ctx.quality) }
                BatchDownloadManager.enqueueBatch(
                    ctx.activity, ctx.context, batch, ctx.queueItems, ctx.queueAdapter,
                    { DownloaderUiHelper.syncQueueHeader(ctx.binding, ctx.queueItems.size) },
                    ctx.onBatchProgress, ctx.backdrop
                )
            }
        }
    }
}
