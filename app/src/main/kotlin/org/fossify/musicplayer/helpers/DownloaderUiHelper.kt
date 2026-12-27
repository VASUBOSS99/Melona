package org.fossify.musicplayer.helpers

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.request.RequestOptions
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.getFormattedDuration
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.adapters.DownloaderQueueAdapter
import org.fossify.musicplayer.databinding.FragmentDownloaderBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.models.AudioQuality
import org.fossify.musicplayer.models.DownloadPreview
import org.fossify.musicplayer.models.DownloadQueueItem
import org.fossify.musicplayer.models.DownloadStatus

private const val CARD_CORNER_DP = 22f
private const val FIELD_CORNER_DP = 14f
private const val PILL_CORNER_DP = 999f
private const val COVER_CORNER_DP = 14f
private const val HINT_ALPHA = 150
private const val DIALOG_PAD_DP = 18
private const val PREVIEW_MAX_CHARS = 48
private const val API_INFO_TEXT_SP = 13.5f

/**
 * UI theming, preview binding, API config modal, and queue worker helpers for DownloaderFragment.
 */
internal object DownloaderUiHelper {
    fun applyTheme(
        binding: FragmentDownloaderBinding,
        context: Context,
        backdrop: LiquidGlassBackdrop?,
        accent: Int,
        quality: AudioQuality
    ) {
        val bgColor = context.getProperBackgroundColor()
        val textColor = context.getProperTextColor()
        val isDark = LiquidGlassHelper.isDarkThemeColor(bgColor)
        val readable = LiquidGlassHelper.readableAccent(accent, isDark)
        val primaryBtnText = if (isDark) Color.WHITE else textColor

        binding.downloaderTitle.setTextColor(textColor)
        binding.downloaderSubtitle.setTextColor(textColor)
        binding.downloaderApiLabel.setTextColor(readable)
        binding.downloaderApiIcon.setColorFilter(readable)
        binding.downloaderApiBtn.background = LiquidGlassHelper.createLayeredGlass(
            context, bgColor, accent, GlassTier.ELEVATED, false, PILL_CORNER_DP
        )
        binding.downloaderInputCard.viscousPressEnabled = false
        binding.downloaderInputCard.configureGlass(backdrop, accent, isDark, CARD_CORNER_DP, false, GlassTier.ELEVATED)
        binding.downloaderUrlInput.background = LiquidGlassHelper.createLayeredGlass(
            context, bgColor, accent, GlassTier.BASE, false, FIELD_CORNER_DP
        )
        binding.downloaderUrlInput.setTextColor(textColor)
        binding.downloaderUrlInput.setHintTextColor(ColorUtils.setAlphaComponent(textColor, HINT_ALPHA))
        binding.downloaderPasteBtn.background = LiquidGlassHelper.createLayeredGlass(
            context, bgColor, accent, GlassTier.ELEVATED, false, PILL_CORNER_DP
        )
        binding.downloaderPasteLabel.setTextColor(textColor)
        binding.downloaderFetchBtn.background = LiquidGlassHelper.createLayeredGlass(
            context, bgColor, readable, GlassTier.ELEVATED, true, PILL_CORNER_DP
        )
        binding.downloaderFetchLabel.setTextColor(primaryBtnText)
        binding.downloaderFetchIcon.setColorFilter(primaryBtnText)
        binding.downloaderPreviewCard.viscousPressEnabled = false
        binding.downloaderPreviewCard.configureGlass(
            backdrop, accent, isDark, CARD_CORNER_DP, false, GlassTier.ELEVATED
        )
        binding.downloaderPreviewBadge.setTextColor(readable)
        binding.downloaderPreviewTitle.setTextColor(textColor)
        binding.downloaderPreviewArtist.setTextColor(textColor)
        binding.downloaderPreviewNote.setTextColor(textColor)
        styleQualityChips(binding, context, accent, quality)
        binding.downloaderPrimaryAction.background = LiquidGlassHelper.createLayeredGlass(
            context, bgColor, readable, GlassTier.ELEVATED, true, PILL_CORNER_DP
        )
        binding.downloaderPrimaryAction.setTextColor(primaryBtnText)
        binding.downloaderSecondaryAction.background = LiquidGlassHelper.createLayeredGlass(
            context, bgColor, accent, GlassTier.ELEVATED, false, PILL_CORNER_DP
        )
        binding.downloaderSecondaryAction.setTextColor(textColor)
        binding.downloaderQueueCard.viscousPressEnabled = false
        binding.downloaderQueueCard.configureGlass(backdrop, accent, isDark, CARD_CORNER_DP, false, GlassTier.BASE)
        binding.downloaderQueueTitle.setTextColor(textColor)
        binding.downloaderQueueCount.setTextColor(textColor)
        binding.downloaderQueueEmpty.setTextColor(textColor)
        binding.downloaderResultsCard.viscousPressEnabled = false
        binding.downloaderResultsCard.configureGlass(
            backdrop, accent, isDark, CARD_CORNER_DP, false, GlassTier.ELEVATED
        )
        binding.downloaderResultsTitle.setTextColor(textColor)
        binding.downloaderSelectAllBtn.background = LiquidGlassHelper.createLayeredGlass(
            context, bgColor, accent, GlassTier.BASE, false, PILL_CORNER_DP
        )
        binding.downloaderSelectAllBtn.setTextColor(textColor)
        binding.downloaderDownloadSelectedBtn.background = LiquidGlassHelper.createLayeredGlass(
            context, bgColor, readable, GlassTier.ELEVATED, true, PILL_CORNER_DP
        )
        binding.downloaderDownloadSelectedBtn.setTextColor(if (isDark) Color.WHITE else textColor)
        binding.downloaderCancelAllBtn.background = LiquidGlassHelper.createLayeredGlass(
            context, bgColor, accent, GlassTier.BASE, false, PILL_CORNER_DP
        )
        binding.downloaderCancelAllBtn.setTextColor(textColor)
        binding.downloaderBatchProgress.updateStyle(readable, isDark)
    }

    fun styleQualityChips(
        binding: FragmentDownloaderBinding,
        context: Context,
        accent: Int,
        active: AudioQuality
    ) {
        val bgColor = context.getProperBackgroundColor()
        val textColor = context.getProperTextColor()
        val isDark = LiquidGlassHelper.isDarkThemeColor(bgColor)
        val readable = LiquidGlassHelper.readableAccent(accent, isDark)
        listOf(
            binding.qualityMp3320 to AudioQuality.MP3_320,
            binding.qualityMp3128 to AudioQuality.MP3_128,
            binding.qualityM4a to AudioQuality.M4A
        ).forEach { (view, q) ->
            val selected = q == active
            view.background = LiquidGlassHelper.createLayeredGlass(
                context, bgColor, if (selected) readable else accent, GlassTier.ELEVATED, selected, PILL_CORNER_DP
            )
            view.setTextColor(if (selected && isDark) Color.WHITE else textColor)
        }
    }

    fun bindPreview(binding: FragmentDownloaderBinding, preview: DownloadPreview, totalCount: Int) {
        val ctx = binding.root.context
        val density = ctx.resources.displayMetrics.density
        binding.downloaderPreviewCard.isVisible = true
        binding.downloaderPreviewBadge.text = if (totalCount > 1) {
            "${preview.kind.name.replace('_', ' ')} · $totalCount TRACKS"
        } else {
            preview.kind.name.replace('_', ' ')
        }
        binding.downloaderPreviewTitle.text = preview.title
        val dur = if (preview.durationMs > 0L) {
            " · ${(preview.durationMs / MS_PER_SEC).toInt().getFormattedDuration()}"
        } else {
            ""
        }
        binding.downloaderPreviewArtist.text = "${preview.artist}$dur"
        val opts = RequestOptions()
            .placeholder(R.drawable.ic_music_note_vector)
            .error(R.drawable.ic_music_note_vector)
            .transform(CenterCrop(), RoundedCorners((COVER_CORNER_DP * density).toInt()))
        Glide.with(binding.downloaderPreviewCover).load(preview.coverUrl).apply(opts)
            .into(binding.downloaderPreviewCover)
        binding.downloaderPreviewNote.isVisible = preview.requiresApi
        binding.downloaderSecondaryAction.isVisible = preview.requiresApi
        if (preview.requiresApi) {
            binding.downloaderPreviewNote.text = ctx.getString(R.string.downloader_spotify_api_note)
            binding.downloaderPrimaryAction.text = ctx.getString(R.string.downloader_configure_api)
            binding.downloaderSecondaryAction.text = ctx.getString(R.string.downloader_open_spotify)
        } else {
            binding.downloaderPrimaryAction.text = if (totalCount > 1) {
                "Download all ($totalCount)"
            } else {
                ctx.getString(R.string.downloader_start_download)
            }
        }
    }

    fun openApiConfigModal(activity: BaseSimpleActivity, accent: Int, onChanged: (Boolean) -> Unit) {
        val pad = (DIALOG_PAD_DP * activity.resources.displayMetrics.density).toInt()
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad / 2)
        }
        container.addView(
            TextView(activity).apply {
                text = activity.getString(R.string.downloader_api_dialog_desc)
                setTextColor(activity.getProperTextColor())
                textSize = API_INFO_TEXT_SP
            }
        )
        val input = EditText(activity).apply {
            hint = activity.getString(R.string.downloader_api_hint)
            setText(activity.config.downloaderApiUrl)
            setTextColor(activity.getProperTextColor())
            setHintTextColor(ColorUtils.setAlphaComponent(activity.getProperTextColor(), HINT_ALPHA))
            isSingleLine = true
            background = LiquidGlassHelper.createLayeredGlass(
                activity, activity.getProperBackgroundColor(), accent, GlassTier.BASE, false, FIELD_CORNER_DP
            )
            setPadding(pad / 2, pad / 2, pad / 2, pad / 2)
        }
        container.addView(
            input,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = pad / 2 }
        )
        activity.getAlertDialogBuilder()
            .setPositiveButton(org.fossify.commons.R.string.save) { _, _ ->
                activity.config.downloaderApiUrl = input.text?.toString()?.trim().orEmpty()
                onChanged(true)
            }
            .setNeutralButton(R.string.downloader_clear) { _, _ ->
                activity.config.downloaderApiUrl = ""
                onChanged(false)
            }
            .setNegativeButton(org.fossify.commons.R.string.cancel, null)
            .apply {
                activity.setupDialogStuff(container, this, R.string.downloader_api_dialog_title) { alertDialog ->
                    LiquidGlassDialogHelper.applyGlassToAlertDialog(activity, alertDialog)
                }
            }
    }

    fun syncQueueHeader(binding: FragmentDownloaderBinding, count: Int) {
        binding.downloaderQueueEmpty.isVisible = count == 0
        binding.downloaderQueueCount.text = if (count == 1) "1 item" else "$count items"
    }

    fun removeQueueById(
        queueItems: MutableList<DownloadQueueItem>,
        adapter: DownloaderQueueAdapter?,
        binding: FragmentDownloaderBinding,
        id: String
    ) {
        val idx = queueItems.indexOfFirst { it.id == id }
        if (idx >= 0) {
            queueItems.removeAt(idx)
            adapter?.notifyItemRemoved(idx)
            syncQueueHeader(binding, queueItems.size)
        }
    }

    fun updateQueueById(
        queueItems: MutableList<DownloadQueueItem>,
        adapter: DownloaderQueueAdapter?,
        id: String,
        mutator: (DownloadQueueItem) -> Unit
    ) {
        val idx = queueItems.indexOfFirst { it.id == id }
        if (idx >= 0) {
            mutator(queueItems[idx])
            adapter?.notifyItemChanged(idx)
        }
    }

    fun executeDownloadJob(
        activity: BaseSimpleActivity,
        context: Context,
        queueItems: MutableList<DownloadQueueItem>,
        adapter: DownloaderQueueAdapter?,
        id: String,
        preview: DownloadPreview,
        backdrop: LiquidGlassBackdrop?
    ) {
        ensureBackgroundThread {
            activity.runOnUiThread {
                updateQueueById(queueItems, adapter, id) {
                    it.status = DownloadStatus.DOWNLOADING
                    it.progressPercent = 0
                }
            }
            val dlResult = DownloaderRepository.downloadToLibrary(context, preview) { pct ->
                activity.runOnUiThread {
                    updateQueueById(queueItems, adapter, id) {
                        it.status = DownloadStatus.DOWNLOADING
                        it.progressPercent = pct
                    }
                }
            }
            dlResult.onSuccess { saved ->
                val track = DownloaderRepository.addTrackToDownloadsPlaylist(context, preview, saved)
                activity.runOnUiThread {
                    updateQueueById(queueItems, adapter, id) {
                        it.status = DownloadStatus.COMPLETED
                        it.progressPercent = PERCENT_MAX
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
                    updateQueueById(queueItems, adapter, id) {
                        it.status = DownloadStatus.FAILED
                        it.statusNote = err.message ?: "Download failed"
                    }
                    LiquidGlassToast.show(activity, err.message ?: "Download failed", GlassToastType.ERROR, backdrop)
                }
            }
        }
    }

    fun readClipboardText(context: Context): String {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        return clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
    }

    fun buildPendingItem(id: String, raw: String, quality: AudioQuality) = DownloadQueueItem(
        id = id,
        title = raw.take(PREVIEW_MAX_CHARS),
        artist = "Resolving link…",
        coverUrl = null,
        sourceUrl = raw,
        quality = quality,
        status = DownloadStatus.FETCHING_METADATA
    )
}
