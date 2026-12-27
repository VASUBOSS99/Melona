package org.fossify.musicplayer.fragments

import android.content.Context
import android.content.Intent
import android.util.AttributeSet
import android.view.inputmethod.EditorInfo
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.musicplayer.R
import org.fossify.musicplayer.activities.MainActivity
import org.fossify.musicplayer.activities.ProvidersActivity
import org.fossify.musicplayer.activities.SimpleActivity
import org.fossify.musicplayer.adapters.DownloaderQueueAdapter
import org.fossify.musicplayer.adapters.RemoteTrackAdapter
import org.fossify.musicplayer.databinding.FragmentDownloaderBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.viewBinding
import org.fossify.musicplayer.helpers.BatchDownloadManager
import org.fossify.musicplayer.helpers.DownloaderFragmentActions
import org.fossify.musicplayer.helpers.DownloaderUiHelper
import org.fossify.musicplayer.helpers.GlassToastType
import org.fossify.musicplayer.helpers.LiquidGlassBackdrop
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.helpers.LiquidGlassToast
import org.fossify.musicplayer.helpers.MicroSpringHelper
import org.fossify.musicplayer.models.AudioQuality
import org.fossify.musicplayer.models.DownloadQueueItem
import org.fossify.musicplayer.models.RemoteTrackResult

class DownloaderFragment(context: Context, attributeSet: AttributeSet) :
    MyViewPagerFragment(context, attributeSet) {

    private val binding by viewBinding(FragmentDownloaderBinding::bind)
    private val queueItems = ArrayList<DownloadQueueItem>()
    private val searchResults = ArrayList<RemoteTrackResult>()
    private var queueAdapter: DownloaderQueueAdapter? = null
    private var resultsAdapter: RemoteTrackAdapter? = null
    private var hostActivity: BaseSimpleActivity? = null
    private var currentBackdrop: LiquidGlassBackdrop? = null
    private var currentAccent: Int = LiquidGlassHelper.DEFAULT_MELONA_ACCENT
    private var selectedQuality: AudioQuality = AudioQuality.MP3_320
    private var allSelected = false
    private var initialized = false

    override fun setupFragment(activity: BaseSimpleActivity) {
        hostActivity = activity
        if (!initialized) {
            initialized = true
            selectedQuality = AudioQuality.values().getOrElse(activity.config.downloaderQuality) {
                AudioQuality.MP3_320
            }
            setupQueueAndControls()
        }
        setupGlassBackdrop(currentBackdrop, currentAccent)
    }

    override fun finishActMode() {
        // No contextual action mode on Downloader tab
    }

    override fun onSearchQueryChanged(text: String) {
        if (text.isNotBlank() && binding.downloaderUrlInput.text.isNullOrBlank()) {
            binding.downloaderUrlInput.setText(text)
        }
    }

    override fun onSearchClosed() {
        // Search bar does not filter the download queue
    }

    override fun onSortOpen(activity: SimpleActivity) {
        activity.startActivity(Intent(activity, ProvidersActivity::class.java))
    }

    override fun setupColors(textColor: Int, adjustedPrimaryColor: Int) {
        currentAccent = adjustedPrimaryColor
        setupGlassBackdrop(currentBackdrop, adjustedPrimaryColor)
    }

    override fun setupGlassBackdrop(backdrop: LiquidGlassBackdrop?, accentColor: Int) {
        currentBackdrop = backdrop
        currentAccent = if (accentColor != 0) accentColor else context.getProperPrimaryColor()
        DownloaderUiHelper.applyTheme(binding, context, backdrop, currentAccent, selectedQuality)
        queueAdapter?.updateAccent(currentAccent)
        resultsAdapter?.updateAccent(currentAccent)
    }

    private fun setupQueueAndControls() {
        val onBatchProgress: (Int, Boolean) -> Unit = { percent, active ->
            binding.downloaderBatchProgress.isVisible = active || percent > 0
            binding.downloaderBatchProgress.setState(percent, isIndeterminate = false, isActive = active)
            binding.downloaderCancelAllBtn.isVisible = active
        }
        val onSelectionChanged: (Int) -> Unit = { count ->
            binding.downloaderDownloadSelectedBtn.text = if (count > 0) "Download ($count)" else "Download All"
        }
        queueAdapter = DownloaderQueueAdapter(
            items = queueItems,
            onPlayClick = { item ->
                val track = item.savedTrack ?: return@DownloaderQueueAdapter
                prepareAndPlay(listOf(track), 0, startActivity = true)
            },
            onSaveClick = { item ->
                val uri = item.savedUri ?: return@DownloaderQueueAdapter
                val name = "${item.artist} - ${item.title}.${item.quality.extension}"
                    .replace(Regex("[^A-Za-z0-9._ -]+"), "_")
                (hostActivity as? MainActivity)?.exportDownloadedAudio(uri, name)
            }
        )
        resultsAdapter = RemoteTrackAdapter(
            items = searchResults,
            onRowClick = { item ->
                item.selected = !item.selected
                val idx = searchResults.indexOf(item)
                if (idx >= 0) resultsAdapter?.notifyItemChanged(idx)
                onSelectionChanged(resultsAdapter?.selectedCount() ?: 0)
            },
            onSelectionChanged = onSelectionChanged
        )
        binding.downloaderQueueList.layoutManager = LinearLayoutManager(context)
        binding.downloaderQueueList.adapter = queueAdapter
        binding.downloaderResultsList.layoutManager = LinearLayoutManager(context)
        binding.downloaderResultsList.adapter = resultsAdapter
        DownloaderUiHelper.syncQueueHeader(binding, queueItems.size)
        attachButtonListeners(onBatchProgress)
    }

    private fun attachButtonListeners(onBatchProgress: (Int, Boolean) -> Unit) {
        val buildCtx: (BaseSimpleActivity) -> org.fossify.musicplayer.helpers.DownloaderActionContext = { host ->
            org.fossify.musicplayer.helpers.DownloaderActionContext(
                host, context, binding, queueItems, queueAdapter, searchResults,
                resultsAdapter, selectedQuality, currentBackdrop, onBatchProgress
            )
        }
        val submit = { hostActivity?.let { DownloaderFragmentActions.submitQueryOrLink(buildCtx(it)) } }
        listOf(
            binding.downloaderApiBtn, binding.downloaderPasteBtn, binding.downloaderFetchBtn,
            binding.downloaderSelectAllBtn, binding.downloaderDownloadSelectedBtn, binding.downloaderCancelAllBtn,
            binding.qualityMp3320, binding.qualityMp3128, binding.qualityM4a,
            binding.downloaderPrimaryAction, binding.downloaderSecondaryAction
        ).forEach { MicroSpringHelper.attachSpringPress(it, MicroSpringHelper.SCALE_BUTTON) }

        binding.downloaderApiBtn.setOnClickListener {
            hostActivity?.startActivity(Intent(hostActivity, ProvidersActivity::class.java))
        }
        binding.downloaderPasteBtn.setOnClickListener {
            val pasted = DownloaderUiHelper.readClipboardText(context)
            if (pasted.isEmpty()) {
                hostActivity?.let {
                    LiquidGlassToast.show(
                        it, context.getString(R.string.downloader_clipboard_empty), GlassToastType.INFO, currentBackdrop
                    )
                }
            } else {
                binding.downloaderUrlInput.setText(pasted)
                binding.downloaderUrlInput.setSelection(pasted.length)
                submit()
            }
        }
        binding.downloaderFetchBtn.setOnClickListener { submit() }
        binding.downloaderSelectAllBtn.setOnClickListener {
            allSelected = !allSelected
            resultsAdapter?.selectAll(allSelected)
            binding.downloaderSelectAllBtn.text = if (allSelected) "Clear" else "Select All"
        }
        binding.downloaderDownloadSelectedBtn.setOnClickListener {
            hostActivity?.let { DownloaderFragmentActions.enqueueSelected(buildCtx(it)) }
        }
        binding.downloaderCancelAllBtn.setOnClickListener {
            hostActivity?.let { host ->
                BatchDownloadManager.cancelAll(host, queueItems, queueAdapter, onBatchProgress, currentBackdrop)
            }
        }
        binding.downloaderUrlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                submit()
                true
            } else {
                false
            }
        }
        listOf(
            binding.qualityMp3320 to AudioQuality.MP3_320,
            binding.qualityMp3128 to AudioQuality.MP3_128,
            binding.qualityM4a to AudioQuality.M4A
        ).forEach { (chip, q) ->
            chip.setOnClickListener {
                selectedQuality = q
                context.config.downloaderQuality = q.ordinal
                DownloaderUiHelper.styleQualityChips(binding, context, currentAccent, selectedQuality)
            }
        }
    }
}
