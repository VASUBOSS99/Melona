package org.fossify.musicplayer.helpers

import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.models.ProviderConfig
import org.fossify.musicplayer.models.ProviderType
import java.util.UUID

private const val DIALOG_PAD_DP = 16
private const val FIELD_CORNER_DP = 12f
private const val HINT_ALPHA = 148
private const val DESC_TEXT_SP = 12.5f
private const val CUSTOM_DEFAULT_PRIORITY = 99
private const val ID_SUFFIX_LEN = 8

/**
 * Glass credential editor and Custom JSON manifest / REST endpoint loader modals for ProvidersActivity.
 */
object ProviderDialogsHelper {
    fun showEditProviderModal(
        activity: BaseSimpleActivity,
        cfg: ProviderConfig,
        accent: Int,
        onSave: (ProviderConfig) -> Unit
    ) {
        val pad = (DIALOG_PAD_DP * activity.resources.displayMetrics.density).toInt()
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad / 2)
        }
        val urlInput = buildField(activity, "Server / Base URL", cfg.serverUrl, accent)
        val userInput = buildField(activity, "Username", cfg.username, accent)
        val passInput = buildField(activity, "Password", cfg.password, accent, isPassword = true)
        val keyInput = buildField(activity, "Jamendo Client ID / API Key", cfg.apiKey, accent)
        val searchInput = buildField(activity, "Search route (e.g. /search?q={query})", cfg.searchRoute, accent)

        when (cfg.type) {
            ProviderType.NAVIDROME, ProviderType.WEBDAV -> {
                addFieldWithGap(box, urlInput, pad / 2)
                addFieldWithGap(box, userInput, pad / 2)
                addFieldWithGap(box, passInput, pad / 2)
            }
            ProviderType.JAMENDO -> addFieldWithGap(box, keyInput, pad / 2)
            ProviderType.CUSTOM -> {
                addFieldWithGap(box, urlInput, pad / 2)
                addFieldWithGap(box, searchInput, pad / 2)
                addFieldWithGap(box, keyInput, pad / 2)
            }
            ProviderType.LOCAL -> return
        }

        activity.getAlertDialogBuilder()
            .setPositiveButton(org.fossify.commons.R.string.save) { _, _ ->
                val updated = cfg.copy(
                    enabled = true,
                    serverUrl = urlInput.text?.toString()?.trim().orEmpty(),
                    username = userInput.text?.toString()?.trim().orEmpty(),
                    password = passInput.text?.toString().orEmpty(),
                    apiKey = keyInput.text?.toString()?.trim().orEmpty(),
                    searchRoute = searchInput.text?.toString()?.trim().orEmpty()
                )
                onSave(updated)
            }
            .setNegativeButton(org.fossify.commons.R.string.cancel, null)
            .apply {
                activity.setupDialogStuff(box, this, R.string.provider_configure) { dialog ->
                    LiquidGlassDialogHelper.applyGlassToAlertDialog(activity, dialog)
                }
            }
    }

    fun showAddCustomProviderModal(
        activity: BaseSimpleActivity,
        accent: Int,
        backdrop: LiquidGlassBackdrop?,
        onAdded: (ProviderConfig) -> Unit
    ) {
        val pad = (DIALOG_PAD_DP * activity.resources.displayMetrics.density).toInt()
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad / 2)
        }
        box.addView(
            TextView(activity).apply {
                text = activity.getString(R.string.custom_provider_hint)
                setTextColor(activity.getProperTextColor())
                textSize = DESC_TEXT_SP
            }
        )
        val manifestInput = buildField(activity, "JSON Manifest URL (optional)", "", accent)
        val nameInput = buildField(activity, "Provider name", "", accent)
        val baseInput = buildField(activity, "REST Base URL", "", accent)
        val routeInput = buildField(activity, "Search route (/search?q={query})", "", accent)
        addFieldWithGap(box, manifestInput, pad / 2)
        addFieldWithGap(box, nameInput, pad / 2)
        addFieldWithGap(box, baseInput, pad / 2)
        addFieldWithGap(box, routeInput, pad / 2)

        activity.getAlertDialogBuilder()
            .setPositiveButton(org.fossify.commons.R.string.save) { _, _ ->
                val manifest = manifestInput.text?.toString()?.trim().orEmpty()
                if (manifest.startsWith("http", ignoreCase = true)) {
                    ensureBackgroundThread {
                        val res = ProviderApiClients.fetchCustomManifest(manifest)
                        activity.runOnUiThread {
                            res.onSuccess { onAdded(it) }.onFailure { err ->
                                LiquidGlassToast.show(
                                    activity, err.message ?: "Invalid manifest", GlassToastType.ERROR, backdrop
                                )
                            }
                        }
                    }
                } else {
                    val base = baseInput.text?.toString()?.trim().orEmpty()
                    val name = nameInput.text?.toString()?.trim().orEmpty().ifBlank { "Custom API" }
                    if (base.isNotEmpty()) {
                        onAdded(
                            ProviderConfig(
                                id = "custom_${UUID.randomUUID().toString().take(ID_SUFFIX_LEN)}",
                                type = ProviderType.CUSTOM,
                                name = name,
                                enabled = true,
                                priority = CUSTOM_DEFAULT_PRIORITY,
                                serverUrl = base,
                                searchRoute = routeInput.text?.toString()?.trim().orEmpty()
                            )
                        )
                    }
                }
            }
            .setNegativeButton(org.fossify.commons.R.string.cancel, null)
            .apply {
                activity.setupDialogStuff(box, this, R.string.add_custom_provider) { dialog ->
                    LiquidGlassDialogHelper.applyGlassToAlertDialog(activity, dialog)
                }
            }
    }

    private fun buildField(
        activity: BaseSimpleActivity,
        hintText: String,
        value: String,
        accent: Int,
        isPassword: Boolean = false
    ): EditText {
        val pad = (DIALOG_PAD_DP * activity.resources.displayMetrics.density).toInt() / 2
        val textColor = activity.getProperTextColor()
        return EditText(activity).apply {
            hint = hintText
            setText(value)
            setTextColor(textColor)
            setHintTextColor(ColorUtils.setAlphaComponent(textColor, HINT_ALPHA))
            isSingleLine = true
            inputType = if (isPassword) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            }
            background = LiquidGlassHelper.createLayeredGlass(
                activity, activity.getProperBackgroundColor(), accent, GlassTier.BASE, false, FIELD_CORNER_DP
            )
            setPadding(pad, pad, pad, pad)
        }
    }

    private fun addFieldWithGap(parent: LinearLayout, view: EditText, gapPx: Int) {
        parent.addView(
            view,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = gapPx }
        )
    }
}
