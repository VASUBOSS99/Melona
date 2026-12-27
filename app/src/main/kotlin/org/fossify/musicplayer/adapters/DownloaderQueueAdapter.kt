package org.fossify.musicplayer.adapters

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.request.RequestOptions
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ItemDownloadQueueBinding
import org.fossify.musicplayer.helpers.GlassTier
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.helpers.MicroSpringHelper
import org.fossify.musicplayer.models.DownloadQueueItem
import org.fossify.musicplayer.models.DownloadStatus

class DownloaderQueueAdapter(
    private val items: MutableList<DownloadQueueItem>,
    private val onPlayClick: (DownloadQueueItem) -> Unit,
    private val onSaveClick: (DownloadQueueItem) -> Unit
) : RecyclerView.Adapter<DownloaderQueueAdapter.ViewHolder>() {

    companion object {
        private const val CARD_CORNER_DP = 16f
        private const val COVER_CORNER_DP = 10f
        private const val PILL_CORNER_DP = 999f
        private const val COLOR_SUCCESS = 0xFF2EDB9B.toInt()
        private const val COLOR_ERROR = 0xFFFF5C77.toInt()
        private const val COLOR_WARN = 0xFFFFB547.toInt()
        private const val PERCENT_DONE = 100
    }

    private var accentColor: Int = LiquidGlassHelper.DEFAULT_MELONA_ACCENT

    fun updateAccent(accent: Int) {
        accentColor = accent
        notifyDataSetChanged()
    }

    inner class ViewHolder(val binding: ItemDownloadQueueBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemDownloadQueueBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items.getOrNull(position) ?: return
        val ctx = holder.itemView.context
        val bgColor = ctx.getProperBackgroundColor()
        val textColor = ctx.getProperTextColor()
        val isDark = LiquidGlassHelper.isDarkThemeColor(bgColor)
        val density = ctx.resources.displayMetrics.density
        val readableAccent = LiquidGlassHelper.readableAccent(accentColor, isDark)
        val statusColor = statusColorFor(item.status, readableAccent)

        holder.binding.apply {
            queueItemCard.background = LiquidGlassHelper.createLayeredGlass(
                context = ctx,
                baseBackgroundColor = bgColor,
                accentColor = statusColor,
                tier = GlassTier.ELEVATED,
                isSelected = item.status == DownloadStatus.DOWNLOADING,
                cornerRadiusDp = CARD_CORNER_DP
            )
            queueItemCard.clipToOutline = true
            queueItemTitle.text = item.title
            queueItemTitle.setTextColor(textColor)
            queueItemArtist.text = "${item.artist} · ${item.quality.label}"
            queueItemArtist.setTextColor(textColor)
            queueItemStatus.text = statusLabelFor(item)
            queueItemStatus.setTextColor(statusColor)

            queueItemProgress.updateStyle(statusColor, isDark)
            val isIndeterminate = item.status == DownloadStatus.FETCHING_METADATA ||
                item.status == DownloadStatus.FINDING_AUDIO
            val isActive = isIndeterminate || item.status == DownloadStatus.DOWNLOADING
            val displayPct = if (item.status == DownloadStatus.COMPLETED) PERCENT_DONE else item.progressPercent
            queueItemProgress.setState(displayPct, isIndeterminate, isActive)

            queueItemNote.isVisible = item.statusNote.isNotBlank()
            queueItemNote.text = item.statusNote
            queueItemNote.setTextColor(textColor)

            val done = item.status == DownloadStatus.COMPLETED && item.savedUri != null
            queueItemActions.isVisible = done
            if (done) {
                queueItemSaveBtn.background = LiquidGlassHelper.createLayeredGlass(
                    context = ctx,
                    baseBackgroundColor = bgColor,
                    accentColor = readableAccent,
                    tier = GlassTier.ELEVATED,
                    isSelected = false,
                    cornerRadiusDp = PILL_CORNER_DP
                )
                queueItemSaveBtn.setTextColor(textColor)
                MicroSpringHelper.attachSpringPress(queueItemSaveBtn, MicroSpringHelper.SCALE_BUTTON)
                queueItemSaveBtn.setOnClickListener { onSaveClick(item) }

                queueItemPlayBtn.background = LiquidGlassHelper.createLayeredGlass(
                    context = ctx,
                    baseBackgroundColor = bgColor,
                    accentColor = readableAccent,
                    tier = GlassTier.ELEVATED,
                    isSelected = true,
                    cornerRadiusDp = PILL_CORNER_DP
                )
                queueItemPlayBtn.setTextColor(if (isDark) Color.WHITE else textColor)
                MicroSpringHelper.attachSpringPress(queueItemPlayBtn, MicroSpringHelper.SCALE_BUTTON)
                queueItemPlayBtn.setOnClickListener { onPlayClick(item) }
            }

            val options = RequestOptions()
                .placeholder(R.drawable.ic_music_note_vector)
                .error(R.drawable.ic_music_note_vector)
                .transform(CenterCrop(), RoundedCorners((COVER_CORNER_DP * density).toInt()))
            Glide.with(queueItemCover)
                .load(item.coverUrl)
                .apply(options)
                .into(queueItemCover)
        }
    }

    private fun statusLabelFor(item: DownloadQueueItem): String = when (item.status) {
        DownloadStatus.FETCHING_METADATA -> "Fetching metadata"
        DownloadStatus.FINDING_AUDIO -> "Finding audio"
        DownloadStatus.DOWNLOADING -> if (item.progressPercent > 0) "${item.progressPercent}%" else "Downloading"
        DownloadStatus.COMPLETED -> "Completed"
        DownloadStatus.NEEDS_API -> "Preview only"
        DownloadStatus.FAILED -> "Failed"
    }

    private fun statusColorFor(status: DownloadStatus, accent: Int): Int = when (status) {
        DownloadStatus.COMPLETED -> COLOR_SUCCESS
        DownloadStatus.FAILED -> COLOR_ERROR
        DownloadStatus.NEEDS_API -> COLOR_WARN
        else -> accent
    }
}
