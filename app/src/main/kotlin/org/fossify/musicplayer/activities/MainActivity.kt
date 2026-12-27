package org.fossify.musicplayer.activities

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.util.Size
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.media3.common.MediaItem
import androidx.viewpager.widget.ViewPager
import com.bumptech.glide.request.RequestOptions
import org.fossify.musicplayer.BuildConfig
import org.fossify.commons.dialogs.FilePickerDialog
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.*
import org.fossify.commons.models.RadioItem
import org.fossify.commons.models.Release
import org.fossify.musicplayer.R
import org.fossify.musicplayer.adapters.ViewPagerAdapter
import org.fossify.musicplayer.databinding.ActivityMainBinding
import org.fossify.musicplayer.dialogs.NewPlaylistDialog
import org.fossify.musicplayer.dialogs.SelectPlaylistDialog
import org.fossify.musicplayer.extensions.*
import org.fossify.musicplayer.fragments.TracksFragment
import org.fossify.musicplayer.helpers.*
import org.fossify.musicplayer.helpers.M3uImporter.ImportResult
import org.fossify.musicplayer.models.Events
import org.fossify.musicplayer.playback.CustomCommands
import org.fossify.musicplayer.playback.PlaybackService
import org.fossify.musicplayer.views.LiquidTabItem
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode
import java.io.FileOutputStream

class MainActivity : SimpleMusicActivity() {
    companion object {
        private const val SLEEP_CARD_CORNER_DP = 18f
        private const val SEARCH_CORNER_DP = 27f
        private const val HINT_ALPHA = 158
        private const val AMBIENT_BLUR_RADIUS = 48f
        private const val AMBIENT_SAMPLE_SIZE = 128
        private const val FOLDER_ACTION_PICK = 1
        private const val FOLDER_ACTION_ALL = 2
    }

    private val PICK_IMPORT_SOURCE_INTENT = 1

    private var bus: EventBus? = null
    private var storedShowTabs = 0
    private var storedExcludedFolders = 0
    private var storedMusicFolder = ""
    private var storedShowRecommendations = true
    private var unifiedSearchHelper: UnifiedSearchHelper? = null

    override var isSearchBarEnabled = false

    private var pendingSaveSourceUri: Uri? = null
    private val saveDownloadedAudioLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("audio/*")
    ) { targetUri ->
        val source = pendingSaveSourceUri
        pendingSaveSourceUri = null
        if (targetUri != null && source != null) {
            ensureBackgroundThread {
                MainActivityActions.handleSaveDownloadResult(this, source, targetUri, currentGlassBackdrop)
            }
        }
    }

    fun exportDownloadedAudio(sourceUri: Uri, suggestedName: String) {
        pendingSaveSourceUri = sourceUri
        try {
            saveDownloadedAudioLauncher.launch(suggestedName)
        } catch (ignored: ActivityNotFoundException) {
            pendingSaveSourceUri = null
            LiquidGlassToast.show(this, "No file saver available", GlassToastType.ERROR, currentGlassBackdrop)
        }
    }

    private val binding by viewBinding(ActivityMainBinding::inflate)
    private val pickMusicFolderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val selected = MusicFolderHelper.persistSelectedFolder(this, uri)
            storedMusicFolder = selected.uriString
            toast(getString(R.string.folder_selected, selected.label))
            refreshAllFragments(showProgress = true, forceDeepScan = true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        appLaunched(BuildConfig.APPLICATION_ID)
        setupGlassSearchBar()
        setupEdgeToEdge(padBottomImeAndSystem = listOf(binding.mainBottomDockStack))
        ViewCompat.setOnApplyWindowInsetsListener(binding.viewPager) { view, insets ->
            val topInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            view.updatePadding(top = topInset)
            insets
        }
        storeStateVariables()
        setupTabs()
        setupCurrentTrackBar(binding.currentTrackBar.root)
        LiquidGlassBitmapHelper.applyNativeBlur(binding.mainAmbientArt, AMBIENT_BLUR_RADIUS)

        handlePermission(getPermissionToRequest()) {
            if (it) {
                initActivity()
            } else {
                toast(org.fossify.commons.R.string.no_storage_permissions)
                finish()
            }
        }

        volumeControlStream = AudioManager.STREAM_MUSIC
        checkWhatsNewDialog()
        checkAppOnSDCard()
    }

    override fun onResume() {
        super.onResume()
        handleNotificationIntent(intent)
        if (storedShowTabs != config.showTabs) {
            config.lastUsedViewPagerPage = 0
            System.exit(0)
            return
        }

        LiquidGlassHelper.syncPreferences(this)
        updateTextColors(binding.mainHolder)
        val properTextColor = getProperTextColor()
        val properPrimaryColor = getProperPrimaryColor()
        val accent = LiquidGlassHelper.resolveAccentColor(this, properPrimaryColor)
        val isDark = LiquidGlassHelper.isDarkThemeColor(getProperBackgroundColor())
        val readableAccent = LiquidGlassHelper.readableAccent(accent, isDark)

        binding.mainTabsHolder.updateTheme(currentGlassBackdrop, properTextColor, readableAccent, isDark)
        binding.sleepTimerHolder.configureGlass(
            currentGlassBackdrop, accent, isDark, SLEEP_CARD_CORNER_DP, tier = GlassTier.FLOATING
        )
        binding.sleepTimerStop.applyColorFilter(properTextColor)
        styleGlassSearchBar(currentGlassBackdrop, properTextColor, accent, isDark)
        unifiedSearchHelper?.applyTheme(currentGlassBackdrop, accent, isDark)
        binding.loadingProgressBar.setIndicatorColor(readableAccent)
        binding.loadingProgressBar.trackColor = readableAccent.adjustAlpha(LOWER_ALPHA)

        getAllFragments().forEach {
            it.setupColors(properTextColor, readableAccent)
        }

        if (storedExcludedFolders != config.excludedFolders.hashCode() ||
            storedMusicFolder != config.selectedMusicFolderUri
        ) {
            storedExcludedFolders = config.excludedFolders.hashCode()
            storedMusicFolder = config.selectedMusicFolderUri
            refreshAllFragments(showProgress = true, forceDeepScan = storedMusicFolder.isNotEmpty())
        }

        if (storedShowRecommendations != config.showRecommendations) {
            storedShowRecommendations = config.showRecommendations
            (getAdapter()?.getTracksFragment() as? TracksFragment)?.refreshRecommendationsOnly(this)
        }

        updateAmbientLiquidGlass()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    override fun onPause() {
        super.onPause()
        storeStateVariables()
        config.lastUsedViewPagerPage = binding.viewPager.currentItem
    }

    override fun onDestroy() {
        super.onDestroy()
        unifiedSearchHelper?.release()
        mediaScanner.setStatusListener(null)
        bus?.unregister(this)
    }

    override fun onBackPressedCompat(): Boolean {
        return if (binding.mainSearchInput.text?.isNotEmpty() == true) {
            binding.mainSearchInput.setText("")
            unifiedSearchHelper?.hide()
            hideKeyboard()
            true
        } else {
            false
        }
    }

    private fun setupGlassSearchBar() {
        binding.mainGlassSearchBar.viscousPressEnabled = false
        unifiedSearchHelper = UnifiedSearchHelper(this, binding)
        binding.mainSearchInput.doAfterTextChanged { editable ->
            val text = editable?.toString().orEmpty()
            binding.mainSearchClear.beVisibleIf(text.isNotEmpty())
            if (text.isEmpty()) {
                unifiedSearchHelper?.hide()
                getAllFragments().forEach { it.onSearchClosed() }
            } else {
                getCurrentFragment()?.onSearchQueryChanged(text)
                unifiedSearchHelper?.onQueryChanged(text)
            }
        }
        binding.mainSearchClear.setOnClickListener {
            binding.mainSearchInput.setText("")
            unifiedSearchHelper?.hide()
            hideKeyboard()
        }
        binding.mainActionSort.setOnClickListener { showSortingDialog() }
        binding.mainActionEqualizer.setOnClickListener { launchEqualizer() }
        binding.mainActionMore.setOnClickListener { showOverflowMenu() }
    }

    private fun showOverflowMenu() {
        val isPlaylistTab = getVisibleTabs()[binding.viewPager.currentItem] == TAB_PLAYLISTS
        MainActivityActions.showOverflowMenu(
            this, binding.mainActionMore, isPlaylistTab, currentGlassBackdrop, currentAccentColor, ::handleMenuSelection
        )
    }

    private fun handleMenuSelection(itemId: Int): Boolean {
        when (itemId) {
            R.id.sort -> showSortingDialog()
            R.id.rescan_media -> refreshAllFragments(showProgress = true, forceDeepScan = true)
            R.id.sleep_timer -> showSleepTimer()
            R.id.create_new_playlist -> createNewPlaylist()
            R.id.create_playlist_from_folder -> createPlaylistFromFolder()
            R.id.import_playlist -> tryImportPlaylist()
            R.id.equalizer -> launchEqualizer()
            R.id.more_apps_from_us -> launchMoreAppsFromUsIntent()
            R.id.settings -> launchSettings()
            R.id.about -> launchAbout()
            else -> return false
        }
        return true
    }

    private fun styleGlassSearchBar(
        backdrop: LiquidGlassBackdrop?,
        textColor: Int,
        accentColor: Int,
        isDark: Boolean
    ) {
        binding.mainGlassSearchBar.configureGlass(
            backdrop = backdrop,
            accentColor = accentColor,
            isDark = isDark,
            cornerRadiusDp = SEARCH_CORNER_DP,
            tier = GlassTier.FLOATING
        )
        binding.mainSearchInput.setTextColor(textColor)
        binding.mainSearchInput.setHintTextColor(ColorUtils.setAlphaComponent(textColor, HINT_ALPHA))
        binding.mainSearchIcon.applyColorFilter(textColor)
        binding.mainSearchClear.applyColorFilter(textColor)
        binding.mainActionSort.applyColorFilter(textColor)
        binding.mainActionEqualizer.applyColorFilter(textColor)
        binding.mainActionMore.applyColorFilter(textColor)
    }

    private fun getCurrentSearchQuery(): String = binding.mainSearchInput.text?.toString().orEmpty()

    private fun storeStateVariables() {
        config.apply {
            storedShowTabs = showTabs
            storedExcludedFolders = config.excludedFolders.hashCode()
            storedMusicFolder = selectedMusicFolderUri
            storedShowRecommendations = showRecommendations
        }
    }

    private fun initActivity() {
        bus = EventBus.getDefault()
        bus!!.register(this)
        LiquidGlassHelper.syncPreferences(this)
        initFragments()
        binding.sleepTimerStop.setOnClickListener { stopSleepTimer() }
        mediaScanner.setStatusListener { msg, _ ->
            runOnUiThread {
                (getAdapter()?.getTracksFragment() as? TracksFragment)?.updateScanStatus(msg)
            }
        }
        // Paint cached songs immediately so startup feels instant before scanning finishes
        getAllFragments().forEach {
            it.setupFragment(this)
        }
        refreshAllFragments()
    }

    fun showMusicFolderOptions() {
        val current = MusicFolderHelper.currentFolder(this)
        if (current == null) {
            openMusicFolderPicker()
            return
        }
        val items = arrayListOf(
            RadioItem(FOLDER_ACTION_PICK, getString(R.string.use_this_folder)),
            RadioItem(FOLDER_ACTION_ALL, getString(R.string.all_folders))
        )
        RadioGroupDialog(this, items, FOLDER_ACTION_PICK) { selected ->
            when (selected as Int) {
                FOLDER_ACTION_PICK -> openMusicFolderPicker()
                FOLDER_ACTION_ALL -> {
                    MusicFolderHelper.clearSelectedFolder(this)
                    storedMusicFolder = ""
                    toast(R.string.folder_reset_all)
                    refreshAllFragments(showProgress = true, forceDeepScan = false)
                }
            }
        }
    }

    fun openMusicFolderPicker() {
        try {
            pickMusicFolderLauncher.launch(null)
        } catch (ignored: ActivityNotFoundException) {
            toast(R.string.folder_picker_unavailable)
        }
    }

    private fun refreshAllFragments(
        showProgress: Boolean = config.appRunCount == 1,
        forceDeepScan: Boolean = false
    ) {
        if (showProgress) {
            binding.loadingProgressBar.show()
        }

        handleNotificationPermission { granted ->
            mediaScanner.scan(progress = showProgress && granted, forceDeepScan = forceDeepScan) { complete ->
                runOnUiThread {
                    getAllFragments().forEach {
                        it.setupFragment(this)
                    }

                    if (complete) {
                        binding.loadingProgressBar.hide()
                        withPlayer {
                            if (currentMediaItem == null) {
                                maybePreparePlayer()
                            } else {
                                sendCommand(CustomCommands.RELOAD_CONTENT)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun initFragments() {
        binding.viewPager.adapter = ViewPagerAdapter(this)
        binding.viewPager.offscreenPageLimit = tabsList.size - 1
        binding.viewPager.addOnPageChangeListener(object : ViewPager.OnPageChangeListener {
            override fun onPageScrollStateChanged(state: Int) {}

            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {}

            override fun onPageSelected(position: Int) {
                binding.mainTabsHolder.selectTab(position, animate = true)
                getAllFragments().forEach {
                    it.finishActMode()
                }
            }
        })
        val startPage = config.lastUsedViewPagerPage.coerceIn(0, (getVisibleTabs().size - 1).coerceAtLeast(0))
        binding.viewPager.currentItem = startPage
        binding.mainTabsHolder.selectTab(startPage, animate = false)
    }

    private fun setupTabs() {
        val visibleTabs = getVisibleTabs()
        val tabItems = visibleTabs.map { value ->
            LiquidTabItem(tabId = value, icon = getTabIcon(value), label = getTabLabel(value))
        }.toMutableList()
        tabItems.add(
            LiquidTabItem(
                tabId = TAB_SETTINGS,
                icon = resources.getColoredDrawableWithColor(
                    org.fossify.commons.R.drawable.ic_settings_cog_vector,
                    getProperTextColor()
                ),
                label = getString(org.fossify.commons.R.string.settings),
                isAction = true
            )
        )
        val initialTab = config.lastUsedViewPagerPage.coerceIn(0, (visibleTabs.size - 1).coerceAtLeast(0))
        binding.mainTabsHolder.setTabs(tabItems, initialTab)
        binding.mainTabsHolder.onTabSelected = { position ->
            if (position in visibleTabs.indices) {
                binding.viewPager.currentItem = position
                binding.viewPager.post {
                    getAdapter()?.getFragmentAt(position)?.onSearchQueryChanged(
                        text = getCurrentSearchQuery()
                    )
                }
            }
        }
        binding.mainTabsHolder.onActionClicked = { actionId ->
            if (actionId == TAB_SETTINGS) {
                launchSettings()
            }
        }
        binding.mainTabsContainer.beVisible()
    }

    private fun getTabIcon(position: Int): Drawable {
        val drawableId = when (position) {
            TAB_PLAYLISTS -> R.drawable.ic_playlist_vector
            TAB_FOLDERS -> R.drawable.ic_folders_vector
            TAB_ARTISTS -> org.fossify.commons.R.drawable.ic_person_vector
            TAB_ALBUMS -> R.drawable.ic_album_vector
            TAB_GENRES -> R.drawable.ic_genre_vector
            TAB_DOWNLOADER -> R.drawable.ic_download_vector
            else -> R.drawable.ic_music_note_vector
        }

        return resources.getColoredDrawableWithColor(drawableId, getProperTextColor())
    }

    private fun getTabLabel(position: Int): String {
        val stringId = when (position) {
            TAB_PLAYLISTS -> R.string.playlists
            TAB_FOLDERS -> R.string.folders
            TAB_ARTISTS -> R.string.artists
            TAB_ALBUMS -> R.string.albums
            TAB_GENRES -> R.string.genres
            TAB_DOWNLOADER -> R.string.downloader
            else -> R.string.tracks
        }

        return resources.getString(stringId)
    }

    private fun showSortingDialog() {
        getCurrentFragment()?.onSortOpen(this)
    }

    private fun createNewPlaylist() {
        NewPlaylistDialog(this) {
            EventBus.getDefault().post(Events.PlaylistsUpdated())
        }
    }

    private fun createPlaylistFromFolder() {
        FilePickerDialog(this, pickFile = false, enforceStorageRestrictions = false) {
            createPlaylistFrom(it)
        }
    }

    private fun createPlaylistFrom(path: String) {
        ensureBackgroundThread {
            getFolderTracks(path, true) { tracks ->
                runOnUiThread {
                    NewPlaylistDialog(this) { playlistId ->
                        tracks.forEach {
                            it.playListId = playlistId
                        }

                        ensureBackgroundThread {
                            audioHelper.insertTracks(tracks)
                            EventBus.getDefault().post(Events.PlaylistsUpdated())
                        }
                    }
                }
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, resultData: Intent?) {
        super.onActivityResult(requestCode, resultCode, resultData)
        if (requestCode == PICK_IMPORT_SOURCE_INTENT && resultCode == RESULT_OK && resultData?.data != null) {
            tryImportPlaylistFromFile(resultData.data!!)
        }
    }

    private fun tryImportPlaylistFromFile(uri: Uri) {
        when {
            uri.scheme == "file" -> showImportPlaylistDialog(uri.path!!)
            uri.scheme == "content" -> {
                val tempFile = getTempFile("imports", uri.path!!.getFilenameFromPath())
                if (tempFile == null) {
                    toast(org.fossify.commons.R.string.unknown_error_occurred)
                    return
                }

                try {
                    val inputStream = contentResolver.openInputStream(uri)
                    val out = FileOutputStream(tempFile)
                    inputStream!!.copyTo(out)

                    showImportPlaylistDialog(tempFile.absolutePath)
                } catch (e: Exception) {
                    showErrorToast(e)
                }
            }

            else -> toast(org.fossify.commons.R.string.invalid_file_format)
        }
    }

    private fun tryImportPlaylist() {
        if (isQPlus()) {
            hideKeyboard()
            Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = MIME_TYPE_M3U

                try {
                    startActivityForResult(this, PICK_IMPORT_SOURCE_INTENT)
                } catch (e: ActivityNotFoundException) {
                    toast(org.fossify.commons.R.string.system_service_disabled, Toast.LENGTH_LONG)
                } catch (e: Exception) {
                    showErrorToast(e)
                }
            }
        } else {
            handlePermission(PERMISSION_READ_STORAGE) { granted ->
                if (granted) {
                    showFilePickerDialog()
                }
            }
        }
    }

    private fun showFilePickerDialog() {
        FilePickerDialog(this, enforceStorageRestrictions = false) { path ->
            SelectPlaylistDialog(this) { id ->
                importPlaylist(path, id)
            }
        }
    }

    private fun showImportPlaylistDialog(path: String) {
        SelectPlaylistDialog(this) { id ->
            importPlaylist(path, id)
        }
    }

    private fun importPlaylist(path: String, id: Int) {
        ensureBackgroundThread {
            M3uImporter(this) { result ->
                runOnUiThread {
                    toast(
                        when (result) {
                            ImportResult.IMPORT_OK -> org.fossify.commons.R.string.importing_successful
                            ImportResult.IMPORT_PARTIAL -> org.fossify.commons.R.string.importing_some_entries_failed
                            else -> org.fossify.commons.R.string.importing_failed
                        }
                    )

                    getAdapter()?.getPlaylistsFragment()?.setupFragment(this)
                }
            }.importPlaylist(path, id)
        }
    }

    private fun showSleepTimer() {
        MainActivityActions.showSleepTimer(this, ::pickedSleepTimer)
    }

    private fun pickedSleepTimer(seconds: Int) {
        config.lastSleepTimerSeconds = seconds
        config.sleepInTS = System.currentTimeMillis() + seconds * 1000
        startSleepTimer()
    }

    private fun startSleepTimer() {
        binding.sleepTimerHolder.fadeIn()
        withPlayer {
            sendCommand(CustomCommands.TOGGLE_SLEEP_TIMER)
        }
    }

    private fun stopSleepTimer() {
        binding.sleepTimerHolder.fadeOut()
        withPlayer {
            sendCommand(CustomCommands.TOGGLE_SLEEP_TIMER)
        }
    }

    private fun getAdapter() = binding.viewPager.adapter as? ViewPagerAdapter

    private fun getAllFragments() = getAdapter()?.getAllFragments().orEmpty()

    private fun getCurrentFragment() = getAdapter()?.getCurrentFragment()

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun sleepTimerChanged(event: Events.SleepTimerChanged) {
        binding.sleepTimerValue.text = event.seconds.getFormattedDuration()
        binding.sleepTimerHolder.beVisible()

        if (event.seconds == 0) {
            finish()
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun playlistsUpdated(event: Events.PlaylistsUpdated) {
        getAdapter()?.getPlaylistsFragment()?.setupFragment(this)
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun tracksUpdated(event: Events.RefreshTracks) {
        getAdapter()?.getTracksFragment()?.setupFragment(this)
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun shouldRefreshFragments(event: Events.RefreshFragments) {
        refreshAllFragments()
    }

    private fun launchEqualizer() {
        hideKeyboard()
        startActivity(Intent(applicationContext, EqualizerActivity::class.java))
    }

    private fun launchSettings() {
        hideKeyboard()
        startActivity(Intent(applicationContext, SettingsActivity::class.java))
    }

    private fun launchAbout() {
        MainActivityActions.launchAbout(this)
    }

    private fun checkWhatsNewDialog() {
        arrayListOf<Release>().apply {
            checkWhatsNew(this, BuildConfig.VERSION_CODE)
        }
    }

    private fun handleNotificationIntent(intent: Intent) {
        val shouldOpenPlayer = intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)

        if (shouldOpenPlayer) {
            intent.removeExtra(EXTRA_OPEN_PLAYER)
            Intent(this, TrackActivity::class.java).apply {
                startActivity(this)
            }
        }
    }

    override fun onPlayerPrepared(success: Boolean) {
        super.onPlayerPrepared(success)
        updateAmbientLiquidGlass()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        super.onMediaItemTransition(mediaItem, reason)
        updateAmbientLiquidGlass(mediaItem)
        (getAdapter()?.getTracksFragment() as? TracksFragment)?.refreshRecommendationsOnly(this)
    }

    private fun updateAmbientLiquidGlass(mediaItem: MediaItem? = PlaybackService.currentMediaItem) {
        val track = mediaItem?.toTrack()
        val fallbackAccent = getProperPrimaryColor()
        if (track == null) {
            applyAmbientTheme(null, fallbackAccent)
            return
        }

        getTrackCoverArt(track) { coverArt ->
            if (coverArt == null) {
                runOnUiThread { applyAmbientTheme(null, fallbackAccent) }
                return@getTrackCoverArt
            }

            loadGlideResource(
                model = coverArt,
                options = RequestOptions().centerCrop(),
                size = Size(AMBIENT_SAMPLE_SIZE, AMBIENT_SAMPLE_SIZE),
                onLoadFailed = {
                    runOnUiThread { applyAmbientTheme(null, fallbackAccent) }
                },
                onResourceReady = { drawable ->
                    val bitmap = LiquidGlassBitmapHelper.extractBitmapFromDrawable(drawable)
                    val bgColor = getProperBackgroundColor()
                    val backdrop = LiquidGlassBackdrop.fromArtwork(bitmap, bgColor, fallbackAccent)
                    runOnUiThread {
                        ensureActivityNotDestroyed {
                            applyAmbientTheme(backdrop, fallbackAccent, hasArt = bitmap != null)
                        }
                    }
                }
            )
        }
    }

    private fun applyAmbientTheme(
        readyBackdrop: LiquidGlassBackdrop?,
        fallbackAccent: Int,
        hasArt: Boolean = false
    ) {
        val bgColor = getProperBackgroundColor()
        val backdrop = readyBackdrop ?: LiquidGlassBackdrop.fromArtwork(null, bgColor, fallbackAccent)
        val resolvedAccent = LiquidGlassHelper.resolveAccentColor(this, backdrop.accentColor)
        val readableAccent = LiquidGlassHelper.readableAccent(resolvedAccent, backdrop.isDark)
        currentGlassBackdrop = backdrop
        currentAccentColor = readableAccent

        binding.mainAmbientArt.setImageBitmap(backdrop.blurredBitmap)
        binding.mainAmbientMesh.updatePalette(backdrop.palette, backdrop.isDark)
        binding.mainAmbientScrim.background = LiquidGlassHelper.createAmbientScrimDrawable(
            baseBackgroundColor = bgColor,
            accentColor = resolvedAccent,
            hasArtwork = hasArt
        )

        binding.currentTrackBar.root.updateGlass(backdrop, readableAccent, backdrop.isDark)
        binding.mainTabsHolder.updateTheme(backdrop, getProperTextColor(), readableAccent, backdrop.isDark)
        binding.sleepTimerHolder.configureGlass(
            backdrop, resolvedAccent, backdrop.isDark, SLEEP_CARD_CORNER_DP, tier = GlassTier.FLOATING
        )
        styleGlassSearchBar(backdrop, getProperTextColor(), resolvedAccent, backdrop.isDark)
        unifiedSearchHelper?.applyTheme(backdrop, resolvedAccent, backdrop.isDark)
        getAllFragments().forEach {
            it.setupGlassBackdrop(backdrop, readableAccent)
        }
    }
}

