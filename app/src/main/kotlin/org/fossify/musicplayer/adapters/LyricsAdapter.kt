package org.fossify.musicplayer.adapters

import android.graphics.Typeface
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import org.fossify.musicplayer.databinding.ItemLyricLineBinding
import org.fossify.musicplayer.helpers.LyricLine

class LyricsAdapter(
    private val onLineClick: (LyricLine) -> Unit
) : RecyclerView.Adapter<LyricsAdapter.ViewHolder>() {

    companion object {
        private const val ACTIVE_ALPHA = 1.0f
        private const val INACTIVE_ALPHA = 0.42f
        private const val ACTIVE_SCALE = 1.04f
        private const val INACTIVE_SCALE = 0.96f
        private const val SIZE_COMPACT_SP = 14f
        private const val SIZE_NORMAL_SP = 17f
        private const val SIZE_LARGE_SP = 20f
        private const val SCALE_COMPACT = 0
        private const val SCALE_LARGE = 2
    }

    private val lines = ArrayList<LyricLine>()
    private var activeIndex = -1
    private var isSynced = false
    private var textColor = 0xFFFFFFFF.toInt()
    private var accentColor = 0xFF64B5F6.toInt()
    private var textSizeSp = SIZE_NORMAL_SP

    inner class ViewHolder(val binding: ItemLyricLineBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemLyricLineBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun getItemCount(): Int = lines.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val line = lines[position]
        val isActive = isSynced && position == activeIndex
        holder.binding.lyricLineText.apply {
            text = line.text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
            setTextColor(if (isActive) accentColor else textColor)
            typeface = if (isActive) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            alpha = if (!isSynced || isActive) ACTIVE_ALPHA else INACTIVE_ALPHA
            scaleX = if (isActive) ACTIVE_SCALE else INACTIVE_SCALE
            scaleY = if (isActive) ACTIVE_SCALE else INACTIVE_SCALE
            setOnClickListener {
                if (isSynced) onLineClick(line)
            }
        }
    }

    fun submitLines(newLines: List<LyricLine>, synced: Boolean) {
        val prevCount = lines.size
        lines.clear()
        if (prevCount > 0) notifyItemRangeRemoved(0, prevCount)
        lines.addAll(newLines)
        isSynced = synced
        activeIndex = -1
        if (lines.isNotEmpty()) notifyItemRangeInserted(0, lines.size)
    }

    fun updateActiveIndex(newIndex: Int) {
        if (!isSynced || newIndex == activeIndex) return
        val oldIndex = activeIndex
        activeIndex = newIndex
        if (oldIndex in lines.indices) notifyItemChanged(oldIndex)
        if (newIndex in lines.indices) notifyItemChanged(newIndex)
    }

    fun updateStyle(newTextColor: Int, newAccentColor: Int, scalePref: Int) {
        textColor = newTextColor
        accentColor = newAccentColor
        textSizeSp = when (scalePref) {
            SCALE_COMPACT -> SIZE_COMPACT_SP
            SCALE_LARGE -> SIZE_LARGE_SP
            else -> SIZE_NORMAL_SP
        }
        if (lines.isNotEmpty()) notifyItemRangeChanged(0, lines.size)
    }
}
