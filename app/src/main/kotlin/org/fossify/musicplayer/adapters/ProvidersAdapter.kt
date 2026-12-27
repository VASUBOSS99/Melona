package org.fossify.musicplayer.adapters

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.musicplayer.databinding.ItemProviderCardBinding
import org.fossify.musicplayer.helpers.GlassTier
import org.fossify.musicplayer.helpers.LiquidGlassHelper
import org.fossify.musicplayer.helpers.MicroSpringHelper
import org.fossify.musicplayer.models.ProviderConfig
import org.fossify.musicplayer.models.ProviderType

class ProvidersAdapter(
    private val items: MutableList<ProviderConfig>,
    private val onToggle: (ProviderConfig, Boolean) -> Unit,
    private val onMoveUp: (ProviderConfig) -> Unit,
    private val onMoveDown: (ProviderConfig) -> Unit,
    private val onTest: (ProviderConfig) -> Unit,
    private val onEdit: (ProviderConfig) -> Unit,
    private val onRemove: (ProviderConfig) -> Unit
) : RecyclerView.Adapter<ProvidersAdapter.ViewHolder>() {

    companion object {
        private const val CARD_CORNER_DP = 20f
        private const val PILL_CORNER_DP = 999f
        private const val ERROR_COLOR = 0xFFFF5C77.toInt()
        private const val DISABLED_ALPHA = 0.4f
        private const val KEY_PREVIEW_LEN = 6
    }

    private var accentColor: Int = LiquidGlassHelper.DEFAULT_MELONA_ACCENT

    fun replaceItems(newItems: List<ProviderConfig>) {
        val oldSize = items.size
        items.clear()
        if (oldSize > 0) notifyItemRangeRemoved(0, oldSize)
        items.addAll(newItems)
        if (items.isNotEmpty()) notifyItemRangeInserted(0, items.size)
    }

    fun updateAccent(accent: Int) {
        accentColor = accent
        if (items.isNotEmpty()) notifyItemRangeChanged(0, items.size)
    }

    inner class ViewHolder(val binding: ItemProviderCardBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemProviderCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val cfg = items.getOrNull(position) ?: return
        val ctx = holder.itemView.context
        val bgColor = ctx.getProperBackgroundColor()
        val textColor = ctx.getProperTextColor()
        val isDark = LiquidGlassHelper.isDarkThemeColor(bgColor)
        val readable = LiquidGlassHelper.readableAccent(accentColor, isDark)
        val pillBg = LiquidGlassHelper.createLayeredGlass(
            ctx, bgColor, accentColor, GlassTier.BASE, false, PILL_CORNER_DP
        )

        holder.binding.apply {
            providerCardRoot.background = LiquidGlassHelper.createLayeredGlass(
                ctx, bgColor, readable, GlassTier.ELEVATED, cfg.enabled, CARD_CORNER_DP
            )
            providerCardRoot.clipToOutline = true
            providerCardBadge.text = cfg.type.badge
            providerCardBadge.setTextColor(readable)
            providerCardPriority.text = "#${position + 1}"
            providerCardPriority.setTextColor(textColor)
            providerCardName.text = cfg.name
            providerCardName.setTextColor(textColor)
            providerCardEndpoint.text = describeEndpoint(cfg)
            providerCardEndpoint.setTextColor(textColor)

            providerCardToggle.setOnCheckedChangeListener(null)
            providerCardToggle.isChecked = cfg.enabled
            providerCardToggle.setOnCheckedChangeListener { _, checked -> onToggle(cfg, checked) }

            listOf(providerBtnUp, providerBtnDown, providerBtnTest, providerBtnEdit, providerBtnDelete).forEach {
                it.background = pillBg.constantState?.newDrawable()?.mutate() ?: pillBg
                MicroSpringHelper.attachSpringPress(it, MicroSpringHelper.SCALE_BUTTON)
            }
            providerBtnUp.setTextColor(textColor)
            providerBtnDown.setTextColor(textColor)
            providerBtnTest.setTextColor(readable)
            providerBtnEdit.setTextColor(if (isDark) Color.WHITE else textColor)
            providerBtnDelete.setTextColor(ERROR_COLOR)

            providerBtnUp.isEnabled = position > 0
            providerBtnUp.alpha = if (position > 0) 1f else DISABLED_ALPHA
            providerBtnDown.isEnabled = position < items.lastIndex
            providerBtnDown.alpha = if (position < items.lastIndex) 1f else DISABLED_ALPHA
            providerBtnEdit.isVisible = cfg.type != ProviderType.LOCAL
            providerBtnDelete.isVisible = cfg.type == ProviderType.CUSTOM

            providerBtnUp.setOnClickListener { onMoveUp(cfg) }
            providerBtnDown.setOnClickListener { onMoveDown(cfg) }
            providerBtnTest.setOnClickListener { onTest(cfg) }
            providerBtnEdit.setOnClickListener { onEdit(cfg) }
            providerBtnDelete.setOnClickListener { onRemove(cfg) }
        }
    }

    private fun describeEndpoint(cfg: ProviderConfig): String = when {
        cfg.type == ProviderType.LOCAL -> "On-device MediaStore & Melona Imports"
        cfg.type == ProviderType.JAMENDO && cfg.apiKey.isNotBlank() ->
            "Client ID saved (${cfg.apiKey.take(KEY_PREVIEW_LEN)}…)"
        cfg.serverUrl.isNotBlank() -> cfg.serverUrl
        else -> "Tap Configure for one-time setup"
    }
}
