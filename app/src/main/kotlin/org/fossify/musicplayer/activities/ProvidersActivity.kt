package org.fossify.musicplayer.activities

import android.graphics.Color
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.recyclerview.widget.LinearLayoutManager
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.adapters.ProvidersAdapter
import org.fossify.musicplayer.databinding.ActivityProvidersBinding
import android.util.Size
import com.bumptech.glide.request.RequestOptions
import org.fossify.musicplayer.extensions.getTrackCoverArt
import org.fossify.musicplayer.extensions.loadGlideResource
import org.fossify.musicplayer.extensions.toTrack
import org.fossify.musicplayer.helpers.LiquidGlassBitmapHelper
import org.fossify.musicplayer.playback.PlaybackService
import org.fossify.musicplayer.helpers.GlassTier
import org.fossify.musicplayer.helpers.GlassToastType
import org.fossify.musicplayer.helpers.LiquidGlassBackdrop
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.helpers.LiquidGlassToast
import org.fossify.musicplayer.helpers.LocalBulkImporter
import org.fossify.musicplayer.helpers.MicroSpringHelper
import org.fossify.musicplayer.helpers.ProviderDialogsHelper
import org.fossify.musicplayer.helpers.ProviderRegistry
import org.fossify.musicplayer.helpers.ProviderRouter
import org.fossify.musicplayer.models.ProviderConfig

/**
 * One-time setup hub for modular audio providers, priority fallback order, and bulk local music imports.
 */
class ProvidersActivity : SimpleActivity() {
    companion object {
        private const val CARD_CORNER_DP = 22f
        private const val PILL_CORNER_DP = 999f
        private const val BG_BLUR_RADIUS = 64f
        private const val AMBIENT_SAMPLE_SIZE = 256
    }

    private val binding by viewBinding(ActivityProvidersBinding::inflate)
    private lateinit var adapter: ProvidersAdapter
    private var currentBackdrop: LiquidGlassBackdrop? = null
    private var currentAccent: Int = LiquidGlassHelper.DEFAULT_MELONA_ACCENT
    private var hasArtworkBackdrop = false

    private val multiAudioLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            ensureBackgroundThread {
                val count = LocalBulkImporter.importUris(this, uris)
                runOnUiThread {
                    val msg = getString(R.string.bulk_import_done, count)
                    LiquidGlassToast.show(this, msg, GlassToastType.SUCCESS, currentBackdrop)
                }
            }
        }
    }

    private val folderImportLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            ensureBackgroundThread {
                val count = LocalBulkImporter.importFolderTree(this, treeUri)
                runOnUiThread {
                    val msg = getString(R.string.bulk_import_done, count)
                    LiquidGlassToast.show(this, msg, GlassToastType.SUCCESS, currentBackdrop)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupEdgeToEdge(padBottomSystem = listOf(binding.providersScroll))
        LiquidGlassHelper.syncPreferences(this)
        LiquidGlassBitmapHelper.applyNativeBlur(binding.providersBgArt, BG_BLUR_RADIUS)
        currentAccent = LiquidGlassHelper.resolveAccentColor(this, getProperPrimaryColor())
        setupListAndButtons()
        loadAmbientBackdrop()
    }

    override fun onResume() {
        super.onResume()
        LiquidGlassHelper.syncPreferences(this)
        adapter.replaceItems(ProviderRegistry.loadProviders(this))
        applyTheme(currentBackdrop, currentAccent)
    }

    private fun loadAmbientBackdrop() {
        val bgColor = getProperBackgroundColor()
        val fallbackAccent = LiquidGlassHelper.resolveAccentColor(this, getProperPrimaryColor())
        val track = PlaybackService.currentMediaItem?.toTrack()
        if (track == null) {
            hasArtworkBackdrop = false
            applyTheme(LiquidGlassBackdrop.fromArtwork(null, bgColor, fallbackAccent), fallbackAccent)
            return
        }
        getTrackCoverArt(track) { coverArt ->
            if (coverArt == null) {
                runOnUiThread {
                    hasArtworkBackdrop = false
                    applyTheme(LiquidGlassBackdrop.fromArtwork(null, bgColor, fallbackAccent), fallbackAccent)
                }
                return@getTrackCoverArt
            }
            loadGlideResource(
                model = coverArt,
                options = RequestOptions().centerCrop(),
                size = Size(AMBIENT_SAMPLE_SIZE, AMBIENT_SAMPLE_SIZE),
                onLoadFailed = {
                    runOnUiThread {
                        hasArtworkBackdrop = false
                        applyTheme(LiquidGlassBackdrop.fromArtwork(null, bgColor, fallbackAccent), fallbackAccent)
                    }
                },
                onResourceReady = { drawable ->
                    val bmp = LiquidGlassBitmapHelper.extractBitmapFromDrawable(drawable)
                    val backdrop = LiquidGlassBackdrop.fromArtwork(bmp, bgColor, fallbackAccent)
                    val resolved = LiquidGlassHelper.resolveAccentColor(this, backdrop.accentColor)
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            hasArtworkBackdrop = bmp != null
                            applyTheme(backdrop, resolved)
                        }
                    }
                }
            )
        }
    }

    private fun setupListAndButtons() {
        adapter = ProvidersAdapter(
            items = ProviderRegistry.loadProviders(this),
            onToggle = { cfg, enabled ->
                val updated = ProviderRegistry.upsertProvider(this, cfg.copy(enabled = enabled))
                adapter.replaceItems(updated)
            },
            onMoveUp = { cfg -> adapter.replaceItems(ProviderRegistry.moveProvider(this, cfg.id, -1)) },
            onMoveDown = { cfg -> adapter.replaceItems(ProviderRegistry.moveProvider(this, cfg.id, 1)) },
            onTest = ::runConnectionTest,
            onEdit = { cfg ->
                ProviderDialogsHelper.showEditProviderModal(this, cfg, currentAccent) { updated ->
                    adapter.replaceItems(ProviderRegistry.upsertProvider(this, updated))
                    LiquidGlassToast.show(
                        this, getString(R.string.provider_saved, updated.name), GlassToastType.SUCCESS, currentBackdrop
                    )
                }
            },
            onRemove = { cfg ->
                adapter.replaceItems(ProviderRegistry.removeCustomProvider(this, cfg.id))
                LiquidGlassToast.show(this, "Removed ${cfg.name}", GlassToastType.INFO, currentBackdrop)
            }
        )
        binding.providersList.layoutManager = LinearLayoutManager(this)
        binding.providersList.adapter = adapter
        binding.providersCloseBtn.setOnClickListener { finish() }
        binding.providersImportFilesBtn.setOnClickListener {
            multiAudioLauncher.launch(arrayOf("audio/*"))
        }
        binding.providersImportFolderBtn.setOnClickListener {
            folderImportLauncher.launch(null)
        }
        binding.providersAddCustomBtn.setOnClickListener {
            ProviderDialogsHelper.showAddCustomProviderModal(this, currentAccent, currentBackdrop) { created ->
                adapter.replaceItems(ProviderRegistry.upsertProvider(this, created))
                LiquidGlassToast.show(
                    this, getString(R.string.provider_saved, created.name), GlassToastType.SUCCESS, currentBackdrop
                )
            }
        }
        listOf(
            binding.providersCloseBtn,
            binding.providersImportFilesBtn,
            binding.providersImportFolderBtn,
            binding.providersAddCustomBtn
        ).forEach { MicroSpringHelper.attachSpringPress(it, MicroSpringHelper.SCALE_BUTTON) }
    }

    private fun runConnectionTest(cfg: ProviderConfig) {
        LiquidGlassToast.show(this, "Testing ${cfg.name}…", GlassToastType.INFO, currentBackdrop)
        ensureBackgroundThread {
            val result = ProviderRouter.testProvider(cfg)
            runOnUiThread {
                result.onSuccess { msg ->
                    LiquidGlassToast.show(this, msg, GlassToastType.SUCCESS, currentBackdrop)
                }.onFailure { err ->
                    LiquidGlassToast.show(
                        this, err.message ?: "Connection failed", GlassToastType.ERROR, currentBackdrop
                    )
                }
            }
        }
    }

    private fun applyTheme(backdrop: LiquidGlassBackdrop?, accent: Int) {
        val bgColor = getProperBackgroundColor()
        val effective = backdrop ?: LiquidGlassBackdrop.fromArtwork(null, bgColor, accent)
        currentBackdrop = effective
        currentAccent = accent
        binding.providersBgArt.setImageBitmap(effective.blurredBitmap)
        binding.providersAmbientMesh.updatePalette(effective.palette, effective.isDark)
        binding.providersBgScrim.background = LiquidGlassHelper.createAmbientScrimDrawable(
            bgColor, accent, hasArtworkBackdrop
        )
        val textColor = getProperTextColor()
        val isDark = LiquidGlassHelper.isDarkThemeColor(bgColor)
        val readable = LiquidGlassHelper.readableAccent(accent, isDark)
        binding.providersTitle.setTextColor(textColor)
        binding.providersCloseIcon.applyColorFilter(textColor)
        binding.providersCloseBtn.configureGlass(
            effective, accent, isDark, PILL_CORNER_DP, false, GlassTier.ELEVATED
        )
        binding.providersActionsCard.viscousPressEnabled = false
        binding.providersActionsCard.configureGlass(
            effective, accent, isDark, CARD_CORNER_DP, false, GlassTier.ELEVATED
        )
        binding.providersIntro.setTextColor(textColor)
        binding.providersPriorityHeader.setTextColor(textColor)
        val secondaryBg = LiquidGlassHelper.createLayeredGlass(
            this, bgColor, accent, GlassTier.BASE, false, PILL_CORNER_DP
        )
        binding.providersImportFilesBtn.background = secondaryBg
        binding.providersImportFilesBtn.setTextColor(textColor)
        binding.providersImportFolderBtn.background = secondaryBg.constantState?.newDrawable()?.mutate() ?: secondaryBg
        binding.providersImportFolderBtn.setTextColor(textColor)
        binding.providersAddCustomBtn.background = LiquidGlassHelper.createLayeredGlass(
            this, bgColor, readable, GlassTier.ELEVATED, true, PILL_CORNER_DP
        )
        binding.providersAddCustomBtn.setTextColor(if (isDark) Color.WHITE else textColor)
        adapter.updateAccent(readable)
    }
}
