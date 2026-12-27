package org.fossify.musicplayer.views

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.provider.MediaStore
import android.util.AttributeSet
import android.widget.RelativeLayout
import androidx.core.graphics.ColorUtils
import androidx.media3.common.MediaItem
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.request.RequestOptions
import org.fossify.commons.extensions.*
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ViewCurrentTrackBarBinding
import org.fossify.musicplayer.extensions.*
import org.fossify.musicplayer.helpers.LiquidGlassBackdrop
import org.fossify.musicplayer.helpers.LiquidGlassHelper

class CurrentTrackBar(context: Context, attributeSet: AttributeSet) : RelativeLayout(context, attributeSet) {
    companion object {
        private const val PROGRESS_MAX = 1000
        private const val TRACK_BG_ALPHA_DARK = 48
        private const val TRACK_BG_ALPHA_LIGHT = 36
        private const val ART_CORNER_DP = 10f
    }

    private val binding by viewBinding(ViewCurrentTrackBarBinding::bind)

    fun initialize(
        togglePlayback: () -> Unit,
        skipPrevious: () -> Unit = {},
        skipNext: () -> Unit = {}
    ) {
        binding.currentTrackPlayPause.setOnClickListener {
            togglePlayback()
        }
        binding.currentTrackPrev.setOnClickListener {
            skipPrevious()
        }
        binding.currentTrackNext.setOnClickListener {
            skipNext()
        }
        listOf(
            binding.currentTrackPrev,
            binding.currentTrackPlayPause,
            binding.currentTrackNext
        ).forEach { org.fossify.musicplayer.helpers.MicroSpringHelper.attachSpringPress(it) }
    }

    fun updateGlass(
        backdrop: LiquidGlassBackdrop?,
        accentColor: Int = context.getProperPrimaryColor(),
        isDark: Boolean = LiquidGlassHelper.isDarkThemeColor(context.getProperBackgroundColor())
    ) {
        val bgColor = context.getProperBackgroundColor()
        val textColor = context.getProperTextColor()

        binding.currentTrackGlass.configureGlass(
            backdrop = backdrop,
            accentColor = accentColor,
            isDark = isDark,
            isPill = true,
            tier = org.fossify.musicplayer.helpers.GlassTier.FLOATING
        )
        binding.currentTrackControlsCluster.configureGlass(backdrop, accentColor, isDark)
        binding.currentTrackLabel.setTextColor(textColor)
        binding.currentTrackArtist.setTextColor(textColor)
        binding.currentTrackPrev.applyColorFilter(textColor)
        binding.currentTrackNext.applyColorFilter(textColor)
        binding.currentTrackPlayPause.applyColorFilter(textColor)

        val darkSurface = LiquidGlassHelper.isDarkThemeColor(bgColor)
        val trackBg = ColorUtils.setAlphaComponent(
            if (darkSurface) Color.WHITE else Color.BLACK,
            if (darkSurface) TRACK_BG_ALPHA_DARK else TRACK_BG_ALPHA_LIGHT
        )
        binding.currentTrackProgress.progressTintList = ColorStateList.valueOf(accentColor)
        binding.currentTrackProgress.progressBackgroundTintList = ColorStateList.valueOf(trackBg)
    }

    fun updateCurrentTrack(mediaItem: MediaItem?) {
        val track = mediaItem?.toTrack()
        if (track == null) {
            fadeOut()
            return
        } else {
            fadeIn()
        }

        val artist = if (track.artist.trim().isNotEmpty() && track.artist != MediaStore.UNKNOWN_STRING) {
            track.artist
        } else {
            ""
        }

        binding.currentTrackLabel.text = track.title
        binding.currentTrackArtist.text = artist
        binding.currentTrackArtist.beVisibleIf(artist.isNotEmpty())
        val cornerRadius = (ART_CORNER_DP * resources.displayMetrics.density).toInt()
        val currentTrackPlaceholder =
            resources.getColoredDrawableWithColor(R.drawable.ic_headset, context.getProperTextColor())
        val options = RequestOptions()
            .error(currentTrackPlaceholder)
            .transform(CenterCrop(), RoundedCorners(cornerRadius))

        context.getTrackCoverArt(track) { coverArt ->
            (context as? Activity)?.ensureActivityNotDestroyed {
                Glide.with(this)
                    .load(coverArt)
                    .apply(options)
                    .into(findViewById(R.id.current_track_image))
            }
        }
    }

    fun updateTrackState(isPlaying: Boolean) {
        binding.currentTrackPlayPause.updatePlayPauseIcon(isPlaying, context.getProperTextColor())
    }

    fun updateProgress(positionMs: Long, durationMs: Long) {
        if (durationMs <= 0L) {
            binding.currentTrackProgress.progress = 0
            return
        }
        val ratio = (positionMs.toDouble() / durationMs.toDouble()).coerceIn(0.0, 1.0)
        binding.currentTrackProgress.progress = (ratio * PROGRESS_MAX).toInt()
    }
}
