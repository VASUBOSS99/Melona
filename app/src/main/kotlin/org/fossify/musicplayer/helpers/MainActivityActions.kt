package org.fossify.musicplayer.helpers

import android.net.Uri
import android.view.View
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.helpers.LICENSE_AUTOFITTEXTVIEW
import org.fossify.commons.helpers.LICENSE_EVENT_BUS
import org.fossify.commons.helpers.LICENSE_GLIDE
import org.fossify.commons.helpers.LICENSE_M3U_PARSER
import org.fossify.commons.models.FAQItem
import org.fossify.commons.models.RadioItem
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.musicplayer.BuildConfig
import org.fossify.musicplayer.R
import org.fossify.musicplayer.activities.MainActivity
import org.fossify.musicplayer.dialogs.SleepTimerCustomDialog
import org.fossify.musicplayer.extensions.config

/**
 * Extracted secondary UI menus and dialogs for [MainActivity] to keep the activity class compact.
 */
object MainActivityActions {
    fun showOverflowMenu(
        activity: MainActivity,
        anchor: View,
        isPlaylistTab: Boolean,
        backdrop: LiquidGlassBackdrop?,
        accentColor: Int,
        onSelected: (Int) -> Unit
    ) {
        val menuItems = ArrayList<GlassMenuItem>().apply {
            add(GlassMenuItem(R.id.rescan_media, activity.getString(R.string.rescan_media)))
            add(GlassMenuItem(R.id.sleep_timer, activity.getString(org.fossify.commons.R.string.sleep_timer)))
            if (isPlaylistTab) {
                add(GlassMenuItem(R.id.create_new_playlist, activity.getString(R.string.create_new_playlist)))
                add(
                    GlassMenuItem(
                        R.id.create_playlist_from_folder,
                        activity.getString(R.string.create_playlist_from_folder)
                    )
                )
                add(GlassMenuItem(R.id.import_playlist, activity.getString(R.string.import_playlist)))
            }
            add(GlassMenuItem(R.id.settings, activity.getString(org.fossify.commons.R.string.settings)))
            add(GlassMenuItem(R.id.about, activity.getString(org.fossify.commons.R.string.about)))
        }
        val accent = if (accentColor != 0) accentColor else activity.getProperPrimaryColor()
        LiquidGlassDialogHelper.showGlassDropdown(activity, anchor, menuItems, backdrop, accent, onSelected)
    }

    private const val SECONDS_PER_MINUTE = 60
    private const val SLEEP_5_MIN = 5
    private const val SLEEP_10_MIN = 10
    private const val SLEEP_20_MIN = 20
    private const val SLEEP_30_MIN = 30
    private const val SLEEP_60_MIN = 60

    fun showSleepTimer(activity: MainActivity, onPickedSeconds: (Int) -> Unit) {
        val minutes = activity.getString(org.fossify.commons.R.string.minutes_raw)
        val hour = activity.resources.getQuantityString(org.fossify.commons.R.plurals.hours, 1, 1)
        val items = arrayListOf(
            RadioItem(SLEEP_5_MIN * SECONDS_PER_MINUTE, "$SLEEP_5_MIN $minutes"),
            RadioItem(SLEEP_10_MIN * SECONDS_PER_MINUTE, "$SLEEP_10_MIN $minutes"),
            RadioItem(SLEEP_20_MIN * SECONDS_PER_MINUTE, "$SLEEP_20_MIN $minutes"),
            RadioItem(SLEEP_30_MIN * SECONDS_PER_MINUTE, "$SLEEP_30_MIN $minutes"),
            RadioItem(SLEEP_60_MIN * SECONDS_PER_MINUTE, hour)
        )
        val last = activity.config.lastSleepTimerSeconds
        if (items.none { it.id == last }) {
            val lastMin = last / SECONDS_PER_MINUTE
            val text = activity.resources.getQuantityString(org.fossify.commons.R.plurals.minutes, lastMin, lastMin)
            items.add(RadioItem(last, text))
        }
        items.sortBy { it.id }
        items.add(RadioItem(-1, activity.getString(org.fossify.commons.R.string.custom)))
        RadioGroupDialog(activity, items, last) { selected ->
            if (selected as Int == -1) {
                SleepTimerCustomDialog(activity) { customSec ->
                    if (customSec > 0) onPickedSeconds(customSec)
                }
            } else if (selected > 0) {
                onPickedSeconds(selected)
            }
        }
    }

    fun launchAbout(activity: MainActivity) {
        val licenses = LICENSE_EVENT_BUS or LICENSE_GLIDE or LICENSE_M3U_PARSER or LICENSE_AUTOFITTEXTVIEW
        val faqItems = arrayListOf(
            FAQItem(R.string.faq_1_title, R.string.faq_1_text),
            FAQItem(
                org.fossify.commons.R.string.faq_1_title_commons,
                org.fossify.commons.R.string.faq_1_text_commons
            ),
            FAQItem(
                org.fossify.commons.R.string.faq_4_title_commons,
                org.fossify.commons.R.string.faq_4_text_commons
            ),
            FAQItem(
                org.fossify.commons.R.string.faq_9_title_commons,
                org.fossify.commons.R.string.faq_9_text_commons
            )
        )
        if (activity.resources.getBoolean(org.fossify.commons.R.bool.is_google_play_build)) {
            faqItems.add(
                FAQItem(
                    org.fossify.commons.R.string.faq_2_title_commons,
                    org.fossify.commons.R.string.faq_2_text_commons
                )
            )
            faqItems.add(
                FAQItem(
                    org.fossify.commons.R.string.faq_6_title_commons,
                    org.fossify.commons.R.string.faq_6_text_commons
                )
            )
        }
        activity.startAboutActivity(R.string.app_name, licenses, BuildConfig.VERSION_NAME, faqItems, true)
    }

    fun handleSaveDownloadResult(
        activity: MainActivity,
        source: Uri,
        target: Uri,
        backdrop: LiquidGlassBackdrop?
    ) {
        val res = DownloaderRepository.copySavedAudioToUri(activity, source, target)
        activity.runOnUiThread {
            res.onSuccess {
                LiquidGlassToast.show(activity, "Saved file to device", GlassToastType.SUCCESS, backdrop)
            }.onFailure { err ->
                LiquidGlassToast.show(activity, err.message ?: "Save failed", GlassToastType.ERROR, backdrop)
            }
        }
    }
}
