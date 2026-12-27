package org.fossify.musicplayer.fragments

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.AttributeSet
import android.view.inputmethod.EditorInfo
import androidx.recyclerview.widget.LinearLayoutManager
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.musicplayer.extensions.viewBinding
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.activities.MainActivity
import org.fossify.musicplayer.activities.SimpleActivity
import org.fossify.musicplayer.adapters.DownloaderQueueAdapter
import org.fossify.musicplayer.databinding.FragmentDownloaderBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.DownloaderRepository
import org.fossify.musicplayer.helpers.DownloaderUiHelper
import org.fossify.musicplayer.helpers.GlassToastType
import org.fossify.musicplayer.helpers.LiquidGlassBackdrop
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.helpers.LiquidGlassToast
import org.fossify.musicplayer.helpers.MicroSpringHelper
import org.fossify.musicplayer.models.AudioQuality
import org.fossify.musicplayer.models.DownloadPreview
import org.fossify.musicplayer.models.DownloadQueueItem
import org.fossify.musicplayer.models.DownloadStatus
import java.util.UUID

class DownloaderFragment(context: Context, attributeSet: AttributeSet) :
    MyViewPagerFragment(context, attributeSet) {

    private val binding by viewBinding(FragmentDownloaderBinding::bind)
    private val queueItems = ArrayList<DownloadQueueItem>()
    private var queueAdapter: DownloaderQueueAdapter? = null
    private var hostActivity: BaseSimpleActivity? = null
    private var currentBackdrop: LiquidGlassBackdrop? = null
    private var currentAccent: Int = LiquidGlassHelper.DEFAULT_MELONA_ACCENT
    private var currentPreviews: List<DownloadPreview> = emptyList()
    private var selectedQuality: AudioQuality = AudioQuality.MP3_320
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
        val host = hostActivity ?: return
        DownloaderUiHelper.openApiConfigModal(host, currentAccent) { saved ->
            LiquidGlassToast.show(
                host,
                if (saved) context.getString(R.string.downloader_api_saved) else "API URL cleared",
                if (saved) GlassToastType.SUCCESS else GlassToastType.INFO,
                currentBackdrop
            )
            if (saved && binding.downloaderUrlInput.text?.isNotBlank() == true) {
                fetchEnteredLink()
            }
        }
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
    }

    private fun setupQueueAndControls() {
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
        binding.downloaderQueueList.layoutManager = LinearLayoutManager(context)
        binding.downloaderQueueList.adapter = queueAdapter
        DownloaderUiHelper.syncQueueHeader(binding, queueItems.size)

        listOf(
            binding.downloaderApiBtn,
            binding.downloaderPasteBtn,
            binding.downloaderFetchBtn,
            binding.qualityMp3320,
            binding.qualityMp3128,
            binding.qualityM4a,
            binding.downloaderPrimaryAction,
            binding.downloaderSecondaryAction
        ).forEach { MicroSpringHelper.attachSpringPress(it, MicroSpringHelper.SCALE_BUTTON) }

        binding.downloaderApiBtn.setOnClickListener {
            (hostActivity as? SimpleActivity)?.let(::onSortOpen)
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
                fetchEnteredLink()
            }
        }
        binding.downloaderFetchBtn.setOnClickListener { fetchEnteredLink() }
        binding.downloaderUrlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                fetchEnteredLink()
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

    private fun fetchEnteredLink() {
        val raw = binding.downloaderUrlInput.text?.toString()?.trim().orEmpty()
        val activity = hostActivity ?: return
        if (raw.isEmpty()) {
            LiquidGlassToast.show(
                activity, context.getString(R.string.downloader_invalid_link), GlassToastType.ERROR, currentBackdrop
            )
            return
        }
        val tempId = UUID.randomUUID().toString()
        queueItems.add(0, DownloaderUiHelper.buildPendingItem(tempId, raw, selectedQuality))
        queueAdapter?.notifyItemInserted(0)
        DownloaderUiHelper.syncQueueHeader(binding, queueItems.size)

        ensureBackgroundThread {
            val result = DownloaderRepository.fetchPreviews(context, raw, selectedQuality)
            activity.runOnUiThread {
                result.onSuccess { previews ->
                    DownloaderUiHelper.removeQueueById(queueItems, queueAdapter, binding, tempId)
                    currentPreviews = previews
                    bindPreviewCard(previews.first(), previews.size)
                    val first = previews.first()
                    val msg = if (!first.requiresApi) {
                        "Ready (${previews.size} item${if (previews.size > 1) "s" else ""})"
                    } else {
                        "Spotify preview loaded"
                    }
                    val type = if (!first.requiresApi) GlassToastType.SUCCESS else GlassToastType.INFO
                    LiquidGlassToast.show(activity, msg, type, currentBackdrop)
                }.onFailure { err ->
                    DownloaderUiHelper.updateQueueById(queueItems, queueAdapter, tempId) { item ->
                        item.status = DownloadStatus.FAILED
                        item.statusNote = err.message ?: "Unable to resolve link"
                    }
                    LiquidGlassToast.show(
                        activity, err.message ?: "Network error", GlassToastType.ERROR, currentBackdrop
                    )
                }
            }
        }
    }

    private fun bindPreviewCard(preview: DownloadPreview, totalCount: Int) {
        DownloaderUiHelper.bindPreview(binding, preview, totalCount)
        if (preview.requiresApi) {
            binding.downloaderPrimaryAction.setOnClickListener {
                (hostActivity as? SimpleActivity)?.let(::onSortOpen)
            }
            binding.downloaderSecondaryAction.setOnClickListener {
                try {
                    hostActivity?.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(preview.canonicalUrl)))
                } catch (ignored: ActivityNotFoundException) {
                    hostActivity?.let {
                        LiquidGlassToast.show(
                            it, "No app available to open link", GlassToastType.ERROR, currentBackdrop
                        )
                    }
                }
            }
        } else {
            binding.downloaderPrimaryAction.setOnClickListener {
                val activity = hostActivity ?: return@setOnClickListener
                currentPreviews.forEach { itemPreview ->
                    val withQuality = itemPreview.copy(quality = selectedQuality)
                    val id = UUID.randomUUID().toString()
                    queueItems.add(
                        0,
                        DownloadQueueItem(
                            id, withQuality.title, withQuality.artist, withQuality.coverUrl,
                            withQuality.sourceUrl, withQuality.quality, DownloadStatus.FINDING_AUDIO
                        )
                    )
                    queueAdapter?.notifyItemInserted(0)
                    DownloaderUiHelper.syncQueueHeader(binding, queueItems.size)
                    DownloaderUiHelper.executeDownloadJob(
                        activity, context, queueItems, queueAdapter, id, withQuality, currentBackdrop
                    )
                }
            }
        }
    }
}
