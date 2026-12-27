package org.fossify.musicplayer.helpers

import android.app.Activity
import android.graphics.Color
import android.util.Size
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import com.bumptech.glide.request.RequestOptions
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.MaterialToolbar
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.musicplayer.extensions.getTrackCoverArt
import org.fossify.musicplayer.extensions.loadGlideResource
import org.fossify.musicplayer.extensions.toTrack
import org.fossify.musicplayer.playback.PlaybackService
import org.fossify.musicplayer.views.MelonaAmbientMeshView

private data class SecondaryBackdropViews(
    val artView: ImageView,
    val meshView: MelonaAmbientMeshView,
    val scrimView: View,
    val appBar: AppBarLayout,
    val toolbar: MaterialToolbar
)

/**
 * Installs dynamic album-art ambient lighting and a BASE-tier translucent glass app bar
 * onto secondary Activities (Albums, Tracks, Queue, ExcludedFolders).
 */
object LiquidGlassAmbientInstaller {
    private const val ART_ALPHA = 0.60f
    private const val BLUR_RADIUS = 52f
    private const val SAMPLE_SIZE = 128
    private const val BAR_CORNER_DP = 0f
    private const val BACKDROP_CHILD_COUNT = 3
    private const val BACKDROP_TAG = "melona_secondary_backdrop"

    fun apply(
        activity: Activity,
        rootContainer: ViewGroup,
        appBar: AppBarLayout,
        toolbar: MaterialToolbar,
        onBackdropReady: ((LiquidGlassBackdrop, Int) -> Unit)? = null
    ) {
        val bgColor = activity.getProperBackgroundColor()
        val fallbackAccent = activity.getProperPrimaryColor()
        val textColor = activity.getProperTextColor()
        val isDark = LiquidGlassHelper.isDarkThemeColor(bgColor)

        val views = ensureBackdropViews(activity, rootContainer, appBar, toolbar)
        val initialBackdrop = LiquidGlassBackdrop.fromArtwork(null, bgColor, fallbackAccent)
        val resolvedAccent = LiquidGlassHelper.resolveAccentColor(activity, fallbackAccent)
        val readableAccent = LiquidGlassHelper.readableAccent(resolvedAccent, isDark)
        applyBackdrop(activity, views, initialBackdrop, bgColor, resolvedAccent, textColor, hasArt = false)
        onBackdropReady?.invoke(initialBackdrop, readableAccent)

        val mediaItem = PlaybackService.currentMediaItem ?: return
        activity.getTrackCoverArt(mediaItem.toTrack()) { coverArt ->
            if (coverArt == null) return@getTrackCoverArt
            activity.loadGlideResource(
                model = coverArt,
                options = RequestOptions().centerCrop(),
                size = Size(SAMPLE_SIZE, SAMPLE_SIZE),
                onLoadFailed = {},
                onResourceReady = { drawable ->
                    val bmp = LiquidGlassBitmapHelper.extractBitmapFromDrawable(drawable)
                    val backdrop = LiquidGlassBackdrop.fromArtwork(bmp, bgColor, fallbackAccent)
                    val accent = LiquidGlassHelper.resolveAccentColor(activity, backdrop.accentColor)
                    val readable = LiquidGlassHelper.readableAccent(accent, backdrop.isDark)
                    activity.runOnUiThread {
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            applyBackdrop(activity, views, backdrop, bgColor, accent, textColor, hasArt = bmp != null)
                            onBackdropReady?.invoke(backdrop, readable)
                        }
                    }
                }
            )
        }
    }

    private fun ensureBackdropViews(
        activity: Activity,
        rootContainer: ViewGroup,
        appBar: AppBarLayout,
        toolbar: MaterialToolbar
    ): SecondaryBackdropViews {
        val existing = rootContainer.findViewWithTag<View>(BACKDROP_TAG)
        if (existing is ViewGroup && existing.childCount >= BACKDROP_CHILD_COUNT) {
            return SecondaryBackdropViews(
                existing.getChildAt(0) as ImageView,
                existing.getChildAt(1) as MelonaAmbientMeshView,
                existing.getChildAt(2),
                appBar,
                toolbar
            )
        }
        val frame = android.widget.FrameLayout(activity).apply { tag = BACKDROP_TAG }
        val match = android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        val artView = ImageView(activity).apply {
            alpha = ART_ALPHA
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        LiquidGlassBitmapHelper.applyNativeBlur(artView, BLUR_RADIUS)
        val meshView = MelonaAmbientMeshView(activity)
        val scrimView = View(activity)
        frame.addView(artView, match)
        frame.addView(meshView, match)
        frame.addView(scrimView, match)
        rootContainer.addView(
            frame,
            0,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        return SecondaryBackdropViews(artView, meshView, scrimView, appBar, toolbar)
    }

    private fun applyBackdrop(
        activity: Activity,
        views: SecondaryBackdropViews,
        backdrop: LiquidGlassBackdrop,
        bgColor: Int,
        accentColor: Int,
        textColor: Int,
        hasArt: Boolean
    ) {
        views.artView.setImageBitmap(backdrop.blurredBitmap)
        views.meshView.updatePalette(backdrop.palette, backdrop.isDark)
        views.scrimView.background = LiquidGlassHelper.createAmbientScrimDrawable(bgColor, accentColor, hasArt)
        views.appBar.setBackgroundColor(Color.TRANSPARENT)
        views.appBar.elevation = 0f
        views.toolbar.background = LiquidGlassHelper.createLayeredGlass(
            activity, bgColor, accentColor, GlassTier.BASE, false, BAR_CORNER_DP
        )
        views.toolbar.setTitleTextColor(textColor)
        views.toolbar.navigationIcon?.setTint(textColor)
    }
}
