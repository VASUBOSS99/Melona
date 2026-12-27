package org.fossify.musicplayer.activities

import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.annotation.CallSuper
import androidx.core.os.postDelayed
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import org.fossify.commons.dialogs.PermissionRequiredDialog
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.hideKeyboard
import org.fossify.commons.extensions.openNotificationSettings
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.isReallyPlaying
import org.fossify.musicplayer.extensions.maybeForceNext
import org.fossify.musicplayer.extensions.maybeForcePrevious
import org.fossify.musicplayer.extensions.maybeRestartOnPrevious
import org.fossify.musicplayer.helpers.LiquidGlassBackdrop
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.views.CurrentTrackBar

/**
 * Base class for activities that want to control the player and display a [CurrentTrackBar] at the bottom.
 */
abstract class SimpleMusicActivity : SimpleControllerActivity(), Player.Listener {
    companion object {
        private const val PROGRESS_UPDATE_MS = 500L
        private const val MIN_PROGRESS_DELAY_MS = 100L
    }

    private var trackBarView: CurrentTrackBar? = null
    private val progressHandler = Handler(Looper.getMainLooper())
    protected var currentAccentColor: Int = 0
    protected var currentGlassBackdrop: LiquidGlassBackdrop? = null

    override fun onResume() {
        super.onResume()
        if (currentAccentColor == 0) {
            currentAccentColor = getProperPrimaryColor()
        }
        updateCurrentTrackBar()
    }

    override fun onPause() {
        super.onPause()
        progressHandler.removeCallbacksAndMessages(null)
    }

    fun setupCurrentTrackBar(trackBar: CurrentTrackBar) {
        trackBarView = trackBar
        trackBarView?.initialize(
            togglePlayback = ::togglePlayback,
            skipPrevious = {
                withPlayer {
                    if (!maybeRestartOnPrevious() && !maybeForcePrevious()) {
                        seekToPrevious()
                    }
                }
            },
            skipNext = {
                withPlayer {
                    if (!maybeForceNext()) {
                        seekToNext()
                    }
                }
            }
        )
        trackBarView?.setOnClickListener {
            hideKeyboard()
            handleNotificationPermission { granted ->
                if (granted) {
                    Intent(this, TrackActivity::class.java).apply {
                        startActivity(this)
                    }
                } else {
                    PermissionRequiredDialog(
                        activity = this,
                        textId = org.fossify.commons.R.string.allow_notifications_music_player,
                        positiveActionCallback = { openNotificationSettings() }
                    )
                }
            }
        }
    }

    private fun updateCurrentTrackBar() {
        trackBarView?.apply {
            withPlayer {
                val accent = if (currentAccentColor != 0) currentAccentColor else getProperPrimaryColor()
                val isDark = LiquidGlassHelper.isDarkThemeColor(getProperBackgroundColor())
                updateGlass(currentGlassBackdrop, accent, isDark)
                updateCurrentTrack(currentMediaItem)
                updateTrackState(isReallyPlaying)
                updateProgress(currentPosition, duration)
                if (isReallyPlaying) {
                    scheduleBarProgress()
                } else {
                    progressHandler.removeCallbacksAndMessages(null)
                }
            }
        }
    }

    private fun scheduleBarProgress() {
        progressHandler.removeCallbacksAndMessages(null)
        val delayMs = (PROGRESS_UPDATE_MS / config.playbackSpeed).toLong().coerceAtLeast(MIN_PROGRESS_DELAY_MS)
        progressHandler.postDelayed(delayInMillis = delayMs) {
            withPlayer {
                trackBarView?.updateProgress(currentPosition, duration)
                if (isReallyPlaying) {
                    scheduleBarProgress()
                }
            }
        }
    }

    override fun onPlayerPrepared(success: Boolean) = updateCurrentTrackBar()

    @CallSuper
    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        trackBarView?.updateCurrentTrack(mediaItem)
        trackBarView?.updateProgress(0L, 0L)
    }

    @CallSuper
    override fun onPlaybackStateChanged(playbackState: Int) = withPlayer {
        trackBarView?.updateTrackState(isReallyPlaying)
        trackBarView?.updateProgress(currentPosition, duration)
    }

    @CallSuper
    override fun onIsPlayingChanged(isPlaying: Boolean) {
        trackBarView?.updateTrackState(isPlaying)
        if (isPlaying) {
            scheduleBarProgress()
        } else {
            progressHandler.removeCallbacksAndMessages(null)
        }
    }
}
