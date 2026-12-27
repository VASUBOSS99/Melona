package org.fossify.musicplayer.helpers

import android.content.Context
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.models.ProviderConfig
import org.fossify.musicplayer.models.ProviderType
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Persistent registry for modular music source providers, credentials, enable toggles, and priority order.
 */
object ProviderRegistry {
    const val ID_LOCAL = "builtin_local"
    const val ID_NAVIDROME = "builtin_navidrome"
    const val ID_WEBDAV = "builtin_webdav"
    const val ID_JAMENDO = "builtin_jamendo"
    private const val ID_MIGRATED_API = "custom_migrated_api"
    private const val PRIORITY_JAMENDO = 3

    fun loadProviders(context: Context): MutableList<ProviderConfig> {
        val raw = context.config.providersConfigJson
        val parsed = if (raw.isNotBlank()) parseJsonList(raw) else mutableListOf()
        if (parsed.isEmpty()) {
            parsed.addAll(defaultProviders(context))
            saveProviders(context, parsed)
        } else {
            ensureBuiltinsPresent(parsed)
        }
        return parsed.sortedBy { it.priority }.toMutableList()
    }

    fun saveProviders(context: Context, list: List<ProviderConfig>) {
        val array = JSONArray()
        list.forEachIndexed { index, cfg ->
            val obj = JSONObject()
                .put("id", cfg.id)
                .put("type", cfg.type.name)
                .put("name", cfg.name)
                .put("enabled", cfg.enabled)
                .put("priority", index)
                .put("serverUrl", cfg.serverUrl)
                .put("username", cfg.username)
                .put("password", cfg.password)
                .put("apiKey", cfg.apiKey)
                .put("searchRoute", cfg.searchRoute)
                .put("streamRoute", cfg.streamRoute)
                .put("metadataRoute", cfg.metadataRoute)
            array.put(obj)
        }
        context.config.providersConfigJson = array.toString()
    }

    fun enabledRemoteProviders(context: Context): List<ProviderConfig> {
        return loadProviders(context).filter { it.enabled && it.type != ProviderType.LOCAL }
    }

    fun moveProvider(context: Context, id: String, delta: Int): MutableList<ProviderConfig> {
        val list = loadProviders(context)
        val idx = list.indexOfFirst { it.id == id }
        val target = idx + delta
        if (idx in list.indices && target in list.indices) {
            val item = list.removeAt(idx)
            list.add(target, item)
            saveProviders(context, list)
        }
        return list
    }

    fun upsertProvider(context: Context, updated: ProviderConfig): MutableList<ProviderConfig> {
        val list = loadProviders(context)
        val idx = list.indexOfFirst { it.id == updated.id }
        if (idx >= 0) {
            list[idx] = updated
        } else {
            list.add(updated.copy(priority = list.size))
        }
        saveProviders(context, list)
        return list
    }

    fun removeCustomProvider(context: Context, id: String): MutableList<ProviderConfig> {
        val list = loadProviders(context)
        list.removeAll { it.id == id && it.type == ProviderType.CUSTOM }
        saveProviders(context, list)
        return list
    }

    private fun defaultProviders(context: Context): List<ProviderConfig> {
        val defaults = mutableListOf(
            ProviderConfig(ID_LOCAL, ProviderType.LOCAL, ProviderType.LOCAL.defaultName, true, 0),
            ProviderConfig(ID_NAVIDROME, ProviderType.NAVIDROME, ProviderType.NAVIDROME.defaultName, false, 1),
            ProviderConfig(ID_WEBDAV, ProviderType.WEBDAV, ProviderType.WEBDAV.defaultName, false, 2),
            ProviderConfig(ID_JAMENDO, ProviderType.JAMENDO, ProviderType.JAMENDO.defaultName, false, PRIORITY_JAMENDO)
        )
        val legacyUrl = context.config.downloaderApiUrl.trim()
        if (legacyUrl.isNotEmpty()) {
            defaults.add(
                ProviderConfig(
                    id = ID_MIGRATED_API,
                    type = ProviderType.CUSTOM,
                    name = "Authorized REST API",
                    enabled = true,
                    priority = defaults.size,
                    serverUrl = legacyUrl,
                    searchRoute = "/resolve?url={query}"
                )
            )
        }
        return defaults
    }

    private fun ensureBuiltinsPresent(list: MutableList<ProviderConfig>) {
        val required = listOf(
            ProviderConfig(ID_LOCAL, ProviderType.LOCAL, ProviderType.LOCAL.defaultName, true, list.size),
            ProviderConfig(ID_NAVIDROME, ProviderType.NAVIDROME, ProviderType.NAVIDROME.defaultName, false, list.size),
            ProviderConfig(ID_WEBDAV, ProviderType.WEBDAV, ProviderType.WEBDAV.defaultName, false, list.size),
            ProviderConfig(ID_JAMENDO, ProviderType.JAMENDO, ProviderType.JAMENDO.defaultName, false, list.size)
        )
        required.forEach { builtin ->
            if (list.none { it.id == builtin.id }) list.add(builtin)
        }
    }

    private fun parseJsonList(raw: String): MutableList<ProviderConfig> {
        val out = mutableListOf<ProviderConfig>()
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val type = runCatching { ProviderType.valueOf(obj.optString("type")) }
                    .getOrDefault(ProviderType.CUSTOM)
                out.add(
                    ProviderConfig(
                        id = obj.optString("id"),
                        type = type,
                        name = obj.optString("name", type.defaultName),
                        enabled = obj.optBoolean("enabled", false),
                        priority = obj.optInt("priority", i),
                        serverUrl = obj.optString("serverUrl"),
                        username = obj.optString("username"),
                        password = obj.optString("password"),
                        apiKey = obj.optString("apiKey"),
                        searchRoute = obj.optString("searchRoute"),
                        streamRoute = obj.optString("streamRoute"),
                        metadataRoute = obj.optString("metadataRoute")
                    )
                )
            }
        } catch (ignored: JSONException) {
            return mutableListOf()
        }
        return out
    }
}
