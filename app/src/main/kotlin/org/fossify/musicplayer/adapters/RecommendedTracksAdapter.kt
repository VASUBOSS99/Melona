package org.fossify.musicplayer.adapters

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.request.RequestOptions
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.musicplayer.databinding.ItemRecommendedTrackBinding
import org.fossify.musicplayer.extensions.ensureActivityNotDestroyed
import org.fossify.musicplayer.extensions.getBiggerPlaceholder
import org.fossify.musicplayer.extensions.getTrackCoverArt
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.helpers.RecommendedTrack

class RecommendedTracksAdapter(
    private val activity: BaseSimpleActivity,
    private val items: ArrayList<RecommendedTrack>,
    private val onTrackClick: (Int) -> Unit
) : RecyclerView.Adapter<RecommendedTracksAdapter.ViewHolder>() {

    companion object {
        private const val CARD_CORNER_DP = 16f
        private const val ART_CORNER_DP = 10f
        private const val BADGE_CORNER_DP = 999f
        private const val BADGE_BG_ALPHA = 54
    }

    private var textColor = activity.getProperTextColor()
    private var accentColor = activity.getProperPrimaryColor()
    private var baseBgColor = activity.getProperBackgroundColor()

    inner class ViewHolder(val binding: ItemRecommendedTrackBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemRecommendedTrackBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items.getOrNull(position) ?: return
        val track = item.track
        val density = holder.itemView.resources.displayMetrics.density

        holder.binding.apply {
            LiquidGlassHelper.applyGlassCard(
                view = recTrackCard,
                baseBackgroundColor = baseBgColor,
                accentColor = accentColor,
                cornerRadiusDp = CARD_CORNER_DP
            )

            recTrackTitle.text = track.title
            recTrackTitle.setTextColor(textColor)

            recTrackArtist.text = track.artist
            recTrackArtist.setTextColor(textColor)

            recTrackBadge.text = activity.getString(item.reasonRes)
            recTrackBadge.setTextColor(
                if (LiquidGlassHelper.isDarkThemeColor(baseBgColor)) Color.WHITE else accentColor
            )
            recTrackBadge.background = GradientDrawable().apply {
                setColor(ColorUtils.setAlphaComponent(accentColor, BADGE_BG_ALPHA))
                cornerRadius = BADGE_CORNER_DP * density
            }

            val placeholder = activity.resources.getBiggerPlaceholder(textColor)
            val options = RequestOptions()
                .error(placeholder)
                .transform(CenterCrop(), RoundedCorners((ART_CORNER_DP * density).toInt()))

            activity.getTrackCoverArt(track) { coverArt ->
                activity.ensureActivityNotDestroyed {
                    Glide.with(activity)
                        .load(coverArt)
                        .apply(options)
                        .into(recTrackImage)
                }
            }

            recTrackCard.setOnClickListener {
                val adapterPos = holder.bindingAdapterPosition
                if (adapterPos != RecyclerView.NO_POSITION) {
                    onTrackClick(adapterPos)
                }
            }
        }
    }

    fun updateItems(newItems: List<RecommendedTrack>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    fun updateTheme(newTextColor: Int, newAccentColor: Int, newBaseBgColor: Int) {
        textColor = newTextColor
        accentColor = newAccentColor
        baseBgColor = newBaseBgColor
        notifyDataSetChanged()
    }
}
