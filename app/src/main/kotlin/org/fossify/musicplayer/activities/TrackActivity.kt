package org.fossify.musicplayer.activities

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Size
import android.view.MotionEvent
import android.view.animation.DecelerateInterpolator
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.scale
import androidx.core.os.postDelayed
import androidx.media3.common.MediaItem
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.request.RequestOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.copyToClipboard
import org.fossify.commons.extensions.getColoredDrawableWithColor
import org.fossify.commons.extensions.getFormattedDuration
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.realScreenSize
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.value
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.MEDIUM_ALPHA
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivityTrackBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.ensureActivityNotDestroyed
import org.fossify.musicplayer.extensions.getCoverArtHeight
import org.fossify.musicplayer.extensions.getPlaybackSetting
import org.fossify.musicplayer.extensions.getTrackCoverArt
import org.fossify.musicplayer.extensions.getTrackFromUri
import org.fossify.musicplayer.extensions.isReallyPlaying
import org.fossify.musicplayer.extensions.loadGlideResource
import org.fossify.musicplayer.extensions.maybeRestartOnPrevious
import org.fossify.musicplayer.extensions.nextMediaItem
import org.fossify.musicplayer.extensions.sendCommand
import org.fossify.musicplayer.extensions.setRepeatMode
import org.fossify.musicplayer.extensions.shuffledMediaItemsIndices
import org.fossify.musicplayer.extensions.toMediaItem
import org.fossify.musicplayer.extensions.toTrack
import org.fossify.musicplayer.extensions.updatePlayPauseIcon
import org.fossify.musicplayer.fragments.PlaybackSpeedFragment
import org.fossify.musicplayer.helpers.AudioTelemetryHelper
import org.fossify.musicplayer.helpers.AudioVisualizerHelper
import org.fossify.musicplayer.helpers.LiquidGlassBackdrop
import org.fossify.musicplayer.helpers.LiquidGlassBitmapHelper
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.helpers.PlaybackSetting
import org.fossify.musicplayer.helpers.QuickEqualizerDrawerHelper
import org.fossify.musicplayer.helpers.SEEK_INTERVAL_S
import org.fossify.musicplayer.helpers.TrackLyricsController
import org.fossify.musicplayer.helpers.TrackVisualEffectsHelper
import org.fossify.musicplayer.interfaces.PlaybackSpeedListener
import org.fossify.musicplayer.models.Track
import org.fossify.musicplayer.playback.CustomCommands
import org.fossify.musicplayer.playback.PlaybackService
import org.fossify.musicplayer.playback.SimpleEqualizer
import org.fossify.musicplayer.views.LiquidSeekBar
import java.text.DecimalFormat
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds

class TrackActivity : SimpleControllerActivity(), PlaybackSpeedListener {
    companion object {
        private const val DISMISS_THRESHOLD_DP = 110f
        private const val VISCOUS_PULL_FACTOR = 0.56f
        private const val DISMISS_SCALE_DELTA = 0.07f
        private const val DISMISS_DISTANCE_DIVISOR = 320f
        private const val ART_BLOOM_START_SCALE = 0.94f
        private const val ART_BLOOM_DURATION_MS = 260L
        private const val REBOUND_DURATION_MS = 280L
        private const val SEEK_COALESCE_INTERVAL_MS = 150L
        private const val UPDATE_INTERVAL_MS = 150L
        private const val ART_CARD_CORNER_DP = 24f
        private const val ART_CORNER_DP = 26f
        private const val ART_GLOW_RADIUS_DP = 210f
        private const val ART_GLOW_ALPHA = 178
        private const val CONTROLS_CORNER_DP = 26f
        private const val UP_NEXT_CORNER_DP = 20f
        private const val ART_MAX_HEIGHT_RATIO = 0.35f
        private const val BG_BLUR_RADIUS = 64f
        private const val PLAY_HOLDER_TINT_ALPHA = 128
    }

    private var isThirdPartyIntent = false
    private var currentAccentColor = 0
    private var currentBackdrop: LiquidGlassBackdrop? = null
    private lateinit var nextTrackPlaceholder: Drawable
    private lateinit var lyricsController: TrackLyricsController
    private lateinit var eqDrawerHelper: QuickEqualizerDrawerHelper
    private var visualizerHelper: AudioVisualizerHelper? = null
    private var activeTrackKey: String = ""

    private val lrcPickerLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && ::lyricsController.isInitialized) {
            lyricsController.importFromUri(uri)
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Default)
    private var seekJob: Job? = null
    private var seekCount = 0
    private var dragStartY = 0f
    private var dragStartX = 0f
    private var isPullingDismiss = false

    private val binding by viewBinding(ActivityTrackBinding::inflate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupEdgeToEdge(padBottomSystem = listOf(binding.nextTrackHolder))
        currentAccentColor = getProperPrimaryColor()
        nextTrackPlaceholder =
            resources.getColoredDrawableWithColor(R.drawable.ic_headset, getProperTextColor())
        LiquidGlassBitmapHelper.applyNativeBlur(binding.activityTrackBgArt, BG_BLUR_RADIUS)
        lyricsController = TrackLyricsController(
            activity = this,
            binding = binding,
            onSeekToMs = { ms -> withPlayer { seekTo(ms) } },
            onPickLrcFile = { lrcPickerLauncher.launch(arrayOf("text/*", "*/*")) }
        )
        eqDrawerHelper = QuickEqualizerDrawerHelper(this, binding)
        visualizerHelper = AudioVisualizerHelper { bars, beat ->
            binding.activityTrackProgressbar.setWaveform(bars, beat)
            TrackVisualEffectsHelper.applyBeatPulse(binding.activityTrackArtGlow, beat)
        }
        setupArtCardFrame()
        TrackVisualEffectsHelper.attachArtTiltParallax(binding.activityTrackArtCard)
        setupButtons()
        setupViscousDismiss()

        binding.apply {
            activityTrackControlsCard.viscousPressEnabled = false
            activityTrackToolbar.setNavigationOnClickListener { finish() }
            nextTrackHolder.setOnClickListener {
                startActivity(Intent(applicationContext, QueueActivity::class.java))
            }

            isThirdPartyIntent = intent.action == Intent.ACTION_VIEW
            if (isThirdPartyIntent && (savedInstanceState == null || PlaybackService.currentMediaItem == null)) {
                initThirdPartyIntent()
                return
            }

            setupTrackInfo(PlaybackService.currentMediaItem)
            setupNextTrackInfo(PlaybackService.nextMediaItem)
            applyGlassTheme(null, currentAccentColor, hasArt = false)
            updatePlayerState()
        }
    }

    private fun setupArtCardFrame() {
        val cornerPx = ART_CARD_CORNER_DP * resources.displayMetrics.density
        binding.activityTrackArtCard.background = GradientDrawable().apply {
            cornerRadius = cornerPx
        }
        binding.activityTrackArtCard.clipToOutline = true
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onResume() {
        super.onResume()
        LiquidGlassHelper.syncPreferences(this)
        updateTextColors(binding.activityTrackHolder)
        val textColor = getProperTextColor()
        binding.activityTrackTitle.setTextColor(textColor)
        binding.activityTrackArtist.setTextColor(textColor)
        binding.activityTrackToolbar.navigationIcon?.applyColorFilter(textColor)
        applyGlassTheme(currentBackdrop, currentAccentColor, hasArt = binding.activityTrackBgArt.drawable != null)
        visualizerHelper?.start(SimpleEqualizer.activeAudioSessionId, PlaybackService.isPlaying)
        updatePlayerState()
        updateTrackInfo()
    }

    override fun onPause() {
        super.onPause()
        visualizerHelper?.stop()
        cancelProgressUpdate()
    }

    override fun onStop() {
        super.onStop()
        visualizerHelper?.stop()
        cancelProgressUpdate()
    }

    override fun onDestroy() {
        super.onDestroy()
        visualizerHelper?.stop()
        cancelProgressUpdate()
        seekJob?.cancel()
        scope.cancel()
        if (isThirdPartyIntent && !isChangingConfigurations) {
            withPlayer {
                if (!isReallyPlaying) {
                    sendCommand(CustomCommands.CLOSE_PLAYER)
                }
            }
        }
    }

    private fun setupTrackInfo(item: MediaItem?) {
        val track = item?.toTrack() ?: return

        val key = "${track.mediaStoreId}|${track.path}"
        activeTrackKey = key
        setupTopArt(track)
        if (::lyricsController.isInitialized) {
            lyricsController.bindTrack(track)
        }
        binding.apply {
            activityTrackTitle.text = track.title
            activityTrackArtist.text = track.artist
            activityTrackFormatBadge.text = AudioTelemetryHelper.getCachedOrQuickLabel(track)
            ensureBackgroundThread {
                val badge = AudioTelemetryHelper.inspectTrack(track)
                runOnUiThread {
                    ensureActivityNotDestroyed {
                        if (activeTrackKey == key) {
                            activityTrackFormatBadge.text = badge
                        }
                    }
                }
            }
            activityTrackTitle.setOnLongClickListener {
                copyToClipboard(activityTrackTitle.value)
                true
            }

            activityTrackArtist.setOnLongClickListener {
                copyToClipboard(activityTrackArtist.value)
                true
            }

            activityTrackProgressbar.max = track.duration
            activityTrackProgressMax.text = track.duration.getFormattedDuration()
        }
    }

    private fun initThirdPartyIntent() {
        getTrackFromUri(intent.data) { track ->
            runOnUiThread {
                if (track != null) {
                    prepareAndPlay(listOf(track), startActivity = false)
                } else {
                    toast(org.fossify.commons.R.string.unknown_error_occurred)
                    finish()
                }
            }
        }
    }

    private fun setupButtons() = binding.apply {
        activityTrackToggleShuffle.setOnClickListener { withPlayer { toggleShuffle() } }
        activityTrackPrevious.setOnClickListener { seekToPrevious() }
        activityTrackPlayPauseHolder.setOnClickListener { togglePlayback() }
        activityTrackPlayPause.setOnClickListener { togglePlayback() }
        activityTrackNext.setOnClickListener { seekToNext() }
        activityTrackProgressCurrent.setOnClickListener { seekBack() }
        activityTrackProgressMax.setOnClickListener { seekForward() }
        activityTrackPlaybackSetting.setOnClickListener { togglePlaybackSetting() }
        activityTrackSpeedClickArea.setOnClickListener { showPlaybackSpeedPicker() }
        activityTrackQueuePill.setOnClickListener {
            startActivity(Intent(applicationContext, QueueActivity::class.java))
        }
        activityTrackLyricsPill.setOnClickListener {
            if (::lyricsController.isInitialized) lyricsController.toggle()
        }
        activityTrackEqualizerPill.setOnClickListener {
            if (::eqDrawerHelper.isInitialized) eqDrawerHelper.toggle()
        }
        setupShuffleButton()
        setupPlaybackSettingButton()
        setupSeekbar()

        val textColor = getProperTextColor()
        activityTrackPrevious.applyColorFilter(textColor)
        activityTrackNext.applyColorFilter(textColor)
    }

    private fun applyGlassTheme(
        readyBackdrop: LiquidGlassBackdrop?,
        fallbackAccent: Int,
        hasArt: Boolean
    ) {
        val bgColor = getProperBackgroundColor()
        val backdrop = readyBackdrop ?: LiquidGlassBackdrop.fromArtwork(null, bgColor, fallbackAccent)
        val resolvedAccent = LiquidGlassHelper.resolveAccentColor(this, backdrop.accentColor)
        currentBackdrop = backdrop
        currentAccentColor = resolvedAccent

        val textColor = getProperTextColor()
        val isDark = backdrop.isDark

        binding.activityTrackBgArt.setImageBitmap(backdrop.blurredBitmap)
        binding.activityTrackAmbientMesh.updatePalette(backdrop.palette, backdrop.isDark)
        binding.activityTrackBgScrim.background =
            LiquidGlassHelper.createAmbientScrimDrawable(bgColor, resolvedAccent, hasArt)
        binding.activityTrackArtGlow.background = GradientDrawable().apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = ART_GLOW_RADIUS_DP * resources.displayMetrics.density
            colors = intArrayOf(
                ColorUtils.setAlphaComponent(backdrop.accentColor, ART_GLOW_ALPHA),
                Color.TRANSPARENT
            )
        }
        binding.activityTrackArtCard.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: android.view.View, outline: android.graphics.Outline) {
                val radius = ART_CORNER_DP * resources.displayMetrics.density
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        binding.activityTrackArtCard.clipToOutline = true

        binding.activityTrackControlsCard.configureGlass(
            backdrop = backdrop,
            accentColor = resolvedAccent,
            isDark = isDark,
            cornerRadiusDp = CONTROLS_CORNER_DP,
            tier = org.fossify.musicplayer.helpers.GlassTier.FLOATING
        )
        binding.nextTrackHolder.configureGlass(
            backdrop = backdrop,
            accentColor = resolvedAccent,
            isDark = isDark,
            cornerRadiusDp = UP_NEXT_CORNER_DP,
            tier = org.fossify.musicplayer.helpers.GlassTier.FLOATING
        )
        binding.activityTrackSpeedClickArea.configureGlass(
            backdrop = backdrop,
            accentColor = resolvedAccent,
            isDark = isDark,
            isPill = true,
            tier = org.fossify.musicplayer.helpers.GlassTier.ELEVATED
        )
        binding.activityTrackProgressbar.configureGlass(backdrop, resolvedAccent, isDark)
        binding.activityTrackTransportCluster.configureGlass(backdrop, resolvedAccent, isDark)
        binding.activityTrackActionsCluster.configureGlass(backdrop, resolvedAccent, isDark)
        if (::lyricsController.isInitialized) {
            lyricsController.applyTheme(backdrop, resolvedAccent, isDark)
        }
        if (::eqDrawerHelper.isInitialized) {
            eqDrawerHelper.applyTheme(backdrop, resolvedAccent, isDark)
        }

        val playCircleBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(ColorUtils.setAlphaComponent(resolvedAccent, PLAY_HOLDER_TINT_ALPHA))
        }
        binding.activityTrackPlayPauseHolder.background = playCircleBg
        listOf(
            binding.activityTrackPlayPauseHolder,
            binding.activityTrackPrevious,
            binding.activityTrackNext,
            binding.activityTrackQueuePill,
            binding.activityTrackLyricsPill,
            binding.activityTrackEqualizerPill
        ).forEach { org.fossify.musicplayer.helpers.MicroSpringHelper.attachSpringPress(it) }

        binding.activityTrackFormatBadge.setTextColor(textColor)
        binding.activityTrackSpeed.setTextColor(textColor)
        binding.activityTrackSpeedIcon.applyColorFilter(textColor)
        binding.activityTrackQueueLabel.setTextColor(textColor)
        binding.activityTrackQueueIcon.applyColorFilter(textColor)
        binding.activityTrackLyricsLabel.setTextColor(textColor)
        binding.activityTrackLyricsIcon.applyColorFilter(textColor)
        binding.activityTrackEqualizerLabel.setTextColor(textColor)
        binding.activityTrackEqualizerIcon.applyColorFilter(textColor)
        binding.activityTrackProgressCurrent.setTextColor(textColor)
        binding.activityTrackProgressMax.setTextColor(textColor)
        binding.nextTrackLabel.setTextColor(textColor)
        binding.activityTrackPrevious.applyColorFilter(textColor)
        binding.activityTrackNext.applyColorFilter(textColor)
        binding.activityTrackPlayPause.updatePlayPauseIcon(PlaybackService.isPlaying, Color.WHITE)
        setupShuffleButton()
        setupPlaybackSettingButton()
    }

    private fun setupNextTrackInfo(item: MediaItem?) {
        val track = item?.toTrack()
        if (track == null) {
            binding.nextTrackHolder.beGone()
            return
        }

        binding.nextTrackHolder.beVisible()
        val artist =
            if (track.artist.trim().isNotEmpty() && track.artist != MediaStore.UNKNOWN_STRING) {
                " · ${track.artist}"
            } else {
                ""
            }

        @SuppressLint("SetTextI18n")
        binding.nextTrackLabel.text = "${getString(R.string.next_track)} ${track.title}$artist"

        getTrackCoverArt(track) { coverArt ->
            val cornerRadius =
                resources.getDimension(org.fossify.commons.R.dimen.rounded_corner_radius_small).toInt()
            val wantedSize = resources.getDimension(R.dimen.song_image_size).toInt()

            loadGlideResource(
                model = coverArt,
                options = RequestOptions().transform(CenterCrop(), RoundedCorners(cornerRadius)),
                size = Size(wantedSize, wantedSize),
                onLoadFailed = {
                    runOnUiThread {
                        binding.nextTrackImage.setImageDrawable(nextTrackPlaceholder)
                    }
                },
                onResourceReady = {
                    runOnUiThread {
                        binding.nextTrackImage.setImageDrawable(it)
                    }
                }
            )
        }
    }

    private fun setupTopArt(track: Track) {
        val fallbackAccent = getProperPrimaryColor()
        getTrackCoverArt(track) { coverArt ->
            val wantedHeight = min(
                resources.getCoverArtHeight(),
                (realScreenSize.y * ART_MAX_HEIGHT_RATIO).toInt()
            )
            val cornerPx = (ART_CARD_CORNER_DP * resources.displayMetrics.density).toInt()

            loadGlideResource(
                model = coverArt,
                options = RequestOptions().transform(CenterCrop(), RoundedCorners(cornerPx)),
                size = Size(wantedHeight, wantedHeight),
                onLoadFailed = {
                    val drawable = resources.getDrawable(R.drawable.ic_headset)
                    val placeholder = getResizedDrawable(drawable, wantedHeight)
                    placeholder.applyColorFilter(getProperTextColor())

                    runOnUiThread {
                        ensureActivityNotDestroyed {
                            binding.activityTrackImage.layoutParams.height = wantedHeight
                            binding.activityTrackImage.setImageDrawable(placeholder)
                            applyGlassTheme(null, fallbackAccent, hasArt = false)
                        }
                    }
                },
                onResourceReady = { drawable ->
                    val bitmap = LiquidGlassBitmapHelper.extractBitmapFromDrawable(drawable)
                    val bgColor = getProperBackgroundColor()
                    val backdrop = LiquidGlassBackdrop.fromArtwork(bitmap, bgColor, fallbackAccent)

                    runOnUiThread {
                        ensureActivityNotDestroyed {
                            binding.activityTrackImage.layoutParams.height = wantedHeight
                            binding.activityTrackImage.setImageDrawable(drawable)
                            binding.activityTrackArtCard.scaleX = ART_BLOOM_START_SCALE
                            binding.activityTrackArtCard.scaleY = ART_BLOOM_START_SCALE
                            binding.activityTrackArtCard.animate()
                                .scaleX(1f)
                                .scaleY(1f)
                                .setDuration(ART_BLOOM_DURATION_MS)
                                .setInterpolator(DecelerateInterpolator())
                                .start()
                            applyGlassTheme(backdrop, fallbackAccent, hasArt = bitmap != null)
                        }
                    }
                }
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupViscousDismiss() {
        val thresholdPx = DISMISS_THRESHOLD_DP * resources.displayMetrics.density
        val divisorPx = DISMISS_DISTANCE_DIVISOR * resources.displayMetrics.density
        val interpolator = DecelerateInterpolator()

        binding.activityTrackHolder.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragStartY = event.rawY
                    dragStartX = event.rawX
                    isPullingDismiss = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - dragStartY
                    val dx = kotlin.math.abs(event.rawX - dragStartX)
                    if (dy > 0f && (isPullingDismiss || dy > dx * 2f)) {
                        isPullingDismiss = true
                        val viscousOffset = dy * VISCOUS_PULL_FACTOR
                        val progress = (viscousOffset / divisorPx).coerceIn(0f, 1f)
                        val scale = 1f - progress * DISMISS_SCALE_DELTA
                        binding.activityTrackScrollview.translationY = viscousOffset
                        binding.activityTrackScrollview.scaleX = scale
                        binding.activityTrackScrollview.scaleY = scale
                        binding.activityTrackScrollview.alpha = 1f - progress * DISMISS_SCALE_DELTA
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (isPullingDismiss) {
                        val currentPull = binding.activityTrackScrollview.translationY
                        isPullingDismiss = false
                        if (currentPull >= thresholdPx && event.actionMasked == MotionEvent.ACTION_UP) {
                            finish()
                            overridePendingTransition(0, org.fossify.commons.R.anim.slide_down)
                        } else {
                            binding.activityTrackScrollview.animate()
                                .translationY(0f)
                                .scaleX(1f)
                                .scaleY(1f)
                                .alpha(1f)
                                .setDuration(REBOUND_DURATION_MS)
                                .setInterpolator(interpolator)
                                .start()
                        }
                    }
                }
            }
            true
        }
    }

    private fun toggleShuffle() {
        val isShuffleEnabled = !config.isShuffleEnabled
        config.isShuffleEnabled = isShuffleEnabled
        toast(if (isShuffleEnabled) R.string.shuffle_enabled else R.string.shuffle_disabled)
        setupShuffleButton()
        withPlayer {
            shuffleModeEnabled = config.isShuffleEnabled
            setupNextTrackInfo(nextMediaItem)
        }
    }

    private fun setupShuffleButton(isShuffleEnabled: Boolean = config.isShuffleEnabled) {
        val activeColor = if (currentAccentColor != 0) currentAccentColor else getProperPrimaryColor()
        binding.activityTrackToggleShuffle.apply {
            applyColorFilter(if (isShuffleEnabled) activeColor else getProperTextColor())
            alpha = if (isShuffleEnabled) 1f else MEDIUM_ALPHA
            contentDescription =
                getString(if (isShuffleEnabled) R.string.disable_shuffle else R.string.enable_shuffle)
        }
    }

    private fun seekBack() {
        binding.activityTrackProgressbar.progress += -SEEK_INTERVAL_S
        withPlayer { seekBack() }
    }

    private fun seekForward() {
        binding.activityTrackProgressbar.progress += SEEK_INTERVAL_S
        withPlayer { seekForward() }
    }

    private fun togglePlaybackSetting() {
        val newPlaybackSetting = config.playbackSetting.nextPlaybackOption
        config.playbackSetting = newPlaybackSetting
        toast(newPlaybackSetting.descriptionStringRes)
        setupPlaybackSettingButton()
        withPlayer {
            setRepeatMode(newPlaybackSetting)
        }
    }

    private fun maybeUpdatePlaybackSettingButton(playbackSetting: PlaybackSetting) {
        if (config.playbackSetting != PlaybackSetting.STOP_AFTER_CURRENT_TRACK) {
            setupPlaybackSettingButton(playbackSetting)
        }
    }

    private fun setupPlaybackSettingButton(playbackSetting: PlaybackSetting = config.playbackSetting) {
        val activeColor = if (currentAccentColor != 0) currentAccentColor else getProperPrimaryColor()
        binding.activityTrackPlaybackSetting.apply {
            contentDescription = getString(playbackSetting.contentDescriptionStringRes)
            setImageResource(playbackSetting.iconRes)

            val isRepeatOff = playbackSetting == PlaybackSetting.REPEAT_OFF
            alpha = if (isRepeatOff) MEDIUM_ALPHA else 1f
            applyColorFilter(if (isRepeatOff) getProperTextColor() else activeColor)
        }
    }

    private fun setupSeekbar() {
        binding.activityTrackSpeedIcon.applyColorFilter(getProperTextColor())
        updatePlaybackSpeed(config.playbackSpeed)

        binding.activityTrackProgressbar.listener = object : LiquidSeekBar.OnSeekChangeListener {
            override fun onProgressChanged(seekBar: LiquidSeekBar, progress: Int, fromUser: Boolean) {
                binding.activityTrackProgressCurrent.text = progress.getFormattedDuration()
            }

            override fun onStartTrackingTouch(seekBar: LiquidSeekBar) {}

            override fun onStopTrackingTouch(seekBar: LiquidSeekBar) = withPlayer {
                seekTo(seekBar.progress * 1000L)
            }
        }
    }

    private fun showPlaybackSpeedPicker() {
        val fragment = PlaybackSpeedFragment()
        fragment.show(supportFragmentManager, PlaybackSpeedFragment::class.java.simpleName)
        fragment.setListener(this)
    }

    override fun updatePlaybackSpeed(speed: Float) {
        val isSlow = speed < 1f
        if (isSlow != binding.activityTrackSpeed.tag as? Boolean) {
            binding.activityTrackSpeed.tag = isSlow

            val drawableId =
                if (isSlow) R.drawable.ic_playback_speed_slow_vector else R.drawable.ic_playback_speed_vector
            binding.activityTrackSpeedIcon.setImageDrawable(resources.getDrawable(drawableId))
            binding.activityTrackSpeedIcon.applyColorFilter(getProperTextColor())
        }

        @SuppressLint("SetTextI18n")
        binding.activityTrackSpeed.text = "${DecimalFormat("#.##").format(speed)}x"
        withPlayer {
            setPlaybackSpeed(speed)
        }
    }

    private fun getResizedDrawable(drawable: Drawable, wantedHeight: Int): Drawable {
        val bitmap = (drawable as BitmapDrawable).bitmap
        val bitmapResized = bitmap.scale(wantedHeight, wantedHeight, false)
        return bitmapResized.toDrawable(resources)
    }

    override fun onPlaybackStateChanged(playbackState: Int) = updatePlayerState()

    override fun onIsPlayingChanged(isPlaying: Boolean) = updatePlayerState()

    override fun onRepeatModeChanged(repeatMode: Int) {
        maybeUpdatePlaybackSettingButton(getPlaybackSetting(repeatMode))
    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        setupShuffleButton(shuffleModeEnabled)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        super.onMediaItemTransition(mediaItem, reason)
        if (mediaItem == null) {
            finish()
        } else {
            binding.activityTrackProgressbar.progress = 0
            updateTrackInfo()
        }
    }

    private fun updateTrackInfo() {
        withPlayer {
            setupTrackInfo(currentMediaItem)
            setupNextTrackInfo(nextMediaItem)
        }
    }

    private fun updatePlayerState() {
        withPlayer {
            val isPlaying = isReallyPlaying
            if (isPlaying) {
                scheduleProgressUpdate()
            } else {
                cancelProgressUpdate()
            }
            visualizerHelper?.setPlaying(isPlaying)

            updateProgress(currentPosition)
            updatePlayPause(isPlaying)
            setupShuffleButton(shuffleModeEnabled)
            maybeUpdatePlaybackSettingButton(getPlaybackSetting(repeatMode))
        }
    }

    private fun scheduleProgressUpdate() {
        cancelProgressUpdate()
        withPlayer {
            val delayInMillis = (UPDATE_INTERVAL_MS / config.playbackSpeed).toLong()
            handler.postDelayed(delayInMillis = delayInMillis) {
                updateProgress(currentPosition)
                scheduleProgressUpdate()
            }
        }
    }

    private fun cancelProgressUpdate() {
        handler.removeCallbacksAndMessages(null)
    }

    private fun updateProgress(currentPosition: Long) {
        binding.activityTrackProgressbar.progress =
            currentPosition.milliseconds.inWholeSeconds.toInt()
        if (::lyricsController.isInitialized) {
            lyricsController.updatePlaybackPosition(currentPosition)
        }
    }

    private fun updatePlayPause(isPlaying: Boolean) {
        binding.activityTrackPlayPause.updatePlayPauseIcon(isPlaying, Color.WHITE)
    }

    private fun seekToNext() {
        seekCount += 1
        seekWithDelay()
    }

    private fun seekToPrevious() {
        withPlayer {
            if (maybeRestartOnPrevious()) return@withPlayer
            seekCount -= 1
            seekWithDelay()
        }
    }

    private fun seekWithDelay() {
        seekJob?.cancel()
        seekJob = scope.launch {
            delay(timeMillis = SEEK_COALESCE_INTERVAL_MS)
            if (seekCount != 0) {
                seekByCount(seekCount)
            }
        }
    }

    private fun seekByCount(count: Int) {
        withPlayer {
            if (currentMediaItem == null) {
                return@withPlayer
            }

            val currentIndex = currentMediaItemIndex
            val mediaItemCount = mediaItemCount
            val seekIndex = if (shuffleModeEnabled) {
                val shuffledIndex = shuffledMediaItemsIndices.indexOf(currentIndex)
                val seekIndex = rotateIndex(mediaItemCount, shuffledIndex + count)
                shuffledMediaItemsIndices.getOrNull(seekIndex) ?: return@withPlayer
            } else {
                rotateIndex(mediaItemCount, currentIndex + count)
            }

            play()
            seekTo(seekIndex, 0)
            seekCount = 0
        }
    }

    private fun rotateIndex(total: Int, index: Int): Int {
        return (index % total + total) % total
    }
}
