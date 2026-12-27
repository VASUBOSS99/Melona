package org.fossify.musicplayer.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import org.fossify.commons.extensions.getFormattedDuration
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.musicplayer.databinding.ItemRemoteTrackBinding
import org.fossify.musicplayer.helpers.GlassTier
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.helpers.MicroSpringHelper
import org.fossify.musicplayer.models.RemoteTrackResult

class RemoteTrackAdapter(
    private val items: MutableList<RemoteTrackResult>,
    private val onRowClick: (RemoteTrackResult) -> Unit,
    private val onSelectionChanged: (Int) -> Unit
) : RecyclerView.Adapter<RemoteTrackAdapter.ViewHolder>() {

    companion object {
        private const val ROW_CORNER_DP = 14f
        private const val PILL_CORNER_DP = 999f
    }

    private var accentColor: Int = LiquidGlassHelper.DEFAULT_MELONA_ACCENT

    fun replaceItems(newItems: List<RemoteTrackResult>) {
        val oldCount = items.size
        items.clear()
        if (oldCount > 0) notifyItemRangeRemoved(0, oldCount)
        items.addAll(newItems)
        if (items.isNotEmpty()) notifyItemRangeInserted(0, items.size)
        onSelectionChanged(selectedCount())
    }

    fun selectAll(select: Boolean) {
        items.forEach { it.selected = select }
        if (items.isNotEmpty()) notifyItemRangeChanged(0, items.size)
        onSelectionChanged(selectedCount())
    }

    fun getSelected(): List<RemoteTrackResult> = items.filter { it.selected }

    fun selectedCount(): Int = items.count { it.selected }

    fun updateAccent(accent: Int) {
        accentColor = accent
        if (items.isNotEmpty()) notifyItemRangeChanged(0, items.size)
    }

    inner class ViewHolder(val binding: ItemRemoteTrackBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemRemoteTrackBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items.getOrNull(position) ?: return
        val ctx = holder.itemView.context
        val bgColor = ctx.getProperBackgroundColor()
        val textColor = ctx.getProperTextColor()
        val isDark = LiquidGlassHelper.isDarkThemeColor(bgColor)
        val readable = LiquidGlassHelper.readableAccent(accentColor, isDark)

        holder.binding.apply {
            remoteTrackRow.background = LiquidGlassHelper.createLayeredGlass(
                ctx, bgColor, readable, GlassTier.ELEVATED, item.selected, ROW_CORNER_DP
            )
            remoteTrackRow.clipToOutline = true
            MicroSpringHelper.attachSpringPress(remoteTrackRow, MicroSpringHelper.SCALE_ROW)
            remoteTrackTitle.text = item.title
            remoteTrackTitle.setTextColor(textColor)
            val dur = if (item.durationSec > 0) " · ${item.durationSec.getFormattedDuration()}" else ""
            remoteTrackArtist.text = "${item.artist}$dur"
            remoteTrackArtist.setTextColor(textColor)
            remoteTrackBadge.text = item.sourceBadge
            remoteTrackBadge.setTextColor(readable)
            remoteTrackBadge.background = LiquidGlassHelper.createLayeredGlass(
                ctx, bgColor, readable, GlassTier.BASE, false, PILL_CORNER_DP
            )
            remoteTrackCheck.setOnCheckedChangeListener(null)
            remoteTrackCheck.isChecked = item.selected
            remoteTrackCheck.setOnCheckedChangeListener { _, checked ->
                item.selected = checked
                onSelectionChanged(selectedCount())
            }
            remoteTrackRow.setOnClickListener { onRowClick(item) }
        }
    }
}
