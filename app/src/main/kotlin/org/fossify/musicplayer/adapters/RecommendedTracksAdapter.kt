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
        val isDark = LiquidGlassHelper.isDarkThemeColor(baseBgColor)
        val badgeColor = LiquidGlassHelper.readableAccent(accentColor, isDark)

        holder.binding.apply {
            recTrackCard.background = LiquidGlassHelper.createTrackRowGlass(
                context = activity,
                baseBackgroundColor = baseBgColor,
                accentColor = badgeColor,
                isSelected = false,
                cornerRadiusDp = CARD_CORNER_DP
            )
            recTrackCard.clipToOutline = true

            recTrackTitle.text = track.title
            recTrackTitle.setTextColor(textColor)
            recTrackArtist.text = track.artist
            recTrackArtist.setTextColor(textColor)
            recTrackBadge.text = activity.getString(item.reasonRes)
            recTrackBadge.setTextColor(badgeColor)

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

            org.fossify.musicplayer.helpers.MicroSpringHelper.attachSpringPress(
                recTrackCard,
                org.fossify.musicplayer.helpers.MicroSpringHelper.SCALE_CARD
            )
            recTrackCard.setOnClickListener {
                val adapterPos = holder.bindingAdapterPosition
                if (adapterPos != RecyclerView.NO_POSITION) {
                    onTrackClick(adapterPos)
                }
            }
        }
    }

    fun updateTheme(newTextColor: Int, newAccentColor: Int, newBaseBgColor: Int) {
        textColor = newTextColor
        accentColor = newAccentColor
        baseBgColor = newBaseBgColor
        notifyDataSetChanged()
    }
}
