package org.fossify.musicplayer.adapters

import android.graphics.BlurMaskFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import org.fossify.musicplayer.databinding.ItemLyricLineBinding
import org.fossify.musicplayer.helpers.LyricLine

class LyricsAdapter(
    private val onLineClick: (LyricLine) -> Unit
) : RecyclerView.Adapter<LyricsAdapter.ViewHolder>() {

    companion object {
        private const val ACTIVE_ALPHA = 1.0f
        private const val INACTIVE_ALPHA = 0.36f
        private const val ACTIVE_SCALE = 1.06f
        private const val INACTIVE_SCALE = 0.94f
        private const val SIZE_COMPACT_SP = 18f
        private const val SIZE_NORMAL_SP = 22f
        private const val SIZE_LARGE_SP = 26f
        private const val INACTIVE_SIZE_DELTA_SP = 3f
        private const val INACTIVE_BLUR_RADIUS_PX = 2.8f
        private const val INACTIVE_RENDER_BLUR_PX = 3.2f
        private const val ACTIVE_GLOW_RADIUS_PX = 18f
        private const val ACTIVE_GLOW_ALPHA = 160
        private const val SCALE_ANIM_MS = 240L
        private const val OVERSHOOT_TENSION = 1.4f
        private const val SCALE_COMPACT = 0
        private const val SCALE_LARGE = 2
    }

    private val lines = ArrayList<LyricLine>()
    private var activeIndex = -1
    private var isSynced = false
    private var textColor = 0xFFFFFFFF.toInt()
    private var accentColor = 0xFF3B9EFF.toInt()
    private var activeTextSizeSp = SIZE_NORMAL_SP
    private val inactiveBlurFilter = BlurMaskFilter(INACTIVE_BLUR_RADIUS_PX, BlurMaskFilter.Blur.NORMAL)
    private val scaleInterpolator = OvershootInterpolator(OVERSHOOT_TENSION)

    inner class ViewHolder(val binding: ItemLyricLineBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemLyricLineBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun getItemCount(): Int = lines.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val line = lines[position]
        val isActive = isSynced && position == activeIndex
        val shouldBlur = isSynced && !isActive
        holder.binding.lyricLineText.apply {
            animate().cancel()
            text = line.text
            val targetSize = if (!isSynced || isActive) {
                activeTextSizeSp
            } else {
                (activeTextSizeSp - INACTIVE_SIZE_DELTA_SP).coerceAtLeast(SIZE_COMPACT_SP - INACTIVE_SIZE_DELTA_SP)
            }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, targetSize)
            setTextColor(if (isActive) accentColor else textColor)
            typeface = Typeface.DEFAULT_BOLD
            val targetAlpha = if (!isSynced || isActive) ACTIVE_ALPHA else INACTIVE_ALPHA
            val targetScale = if (isActive) ACTIVE_SCALE else INACTIVE_SCALE
            pivotX = 0f
            applyDepthEffect(this, isActive, shouldBlur)
            animate()
                .alpha(targetAlpha)
                .scaleX(targetScale)
                .scaleY(targetScale)
                .setDuration(SCALE_ANIM_MS)
                .setInterpolator(scaleInterpolator)
                .start()
            setOnClickListener {
                if (isSynced) onLineClick(line)
            }
        }
    }

    private fun applyDepthEffect(textView: android.widget.TextView, isActive: Boolean, shouldBlur: Boolean) {
        if (isActive) {
            textView.setShadowLayer(
                ACTIVE_GLOW_RADIUS_PX,
                0f,
                0f,
                ColorUtils.setAlphaComponent(accentColor, ACTIVE_GLOW_ALPHA)
            )
        } else {
            textView.setShadowLayer(0f, 0f, 0f, 0)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            textView.paint.maskFilter = null
            val blur = if (shouldBlur) {
                RenderEffect.createBlurEffect(
                    INACTIVE_RENDER_BLUR_PX,
                    INACTIVE_RENDER_BLUR_PX,
                    Shader.TileMode.CLAMP
                )
            } else {
                null
            }
            textView.setRenderEffect(blur)
        } else {
            textView.paint.maskFilter = if (shouldBlur) inactiveBlurFilter else null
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
        activeTextSizeSp = when (scalePref) {
            SCALE_COMPACT -> SIZE_COMPACT_SP
            SCALE_LARGE -> SIZE_LARGE_SP
            else -> SIZE_NORMAL_SP
        }
        if (lines.isNotEmpty()) notifyItemRangeChanged(0, lines.size)
    }
}
