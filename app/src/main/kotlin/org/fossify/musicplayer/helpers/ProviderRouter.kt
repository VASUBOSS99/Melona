package org.fossify.musicplayer.helpers

import android.content.Context
import org.fossify.musicplayer.models.ProviderConfig
import org.fossify.musicplayer.models.ProviderType
import org.fossify.musicplayer.models.RemoteTrackResult
import org.json.JSONException
import java.io.IOException

/**
 * Coordinates enabled providers in priority order with automatic fallback.
 */
object ProviderRouter {
    fun searchAllActive(context: Context, query: String): List<RemoteTrackResult> {
        val clean = query.trim()
        if (clean.length < 2) return emptyList()
        val combined = ArrayList<RemoteTrackResult>()
        ProviderRegistry.enabledRemoteProviders(context).forEach { cfg ->
            combined.addAll(runCatchingSearch(cfg, clean))
        }
        return combined
    }

    fun searchFirstMatch(context: Context, query: String): List<RemoteTrackResult> {
        val clean = query.trim()
        if (clean.length < 2) return emptyList()
        for (cfg in ProviderRegistry.enabledRemoteProviders(context)) {
            val hits = runCatchingSearch(cfg, clean)
            if (hits.isNotEmpty()) return hits
        }
        return emptyList()
    }

    fun testProvider(cfg: ProviderConfig): Result<String> = when (cfg.type) {
        ProviderType.LOCAL -> Result.success("Local storage ready")
        ProviderType.NAVIDROME -> ProviderServerClients.pingNavidrome(cfg)
        ProviderType.WEBDAV -> ProviderServerClients.pingWebDav(cfg)
        ProviderType.JAMENDO -> ProviderApiClients.pingJamendo(cfg)
        ProviderType.CUSTOM -> ProviderApiClients.pingCustom(cfg)
    }

    private fun runCatchingSearch(cfg: ProviderConfig, query: String): List<RemoteTrackResult> = try {
        when (cfg.type) {
            ProviderType.NAVIDROME -> ProviderServerClients.searchNavidrome(cfg, query)
            ProviderType.WEBDAV -> ProviderServerClients.searchWebDav(cfg, query)
            ProviderType.JAMENDO -> ProviderApiClients.searchJamendo(cfg, query)
            ProviderType.CUSTOM -> ProviderApiClients.searchCustom(cfg, query)
            ProviderType.LOCAL -> emptyList()
        }
    } catch (ignored: IOException) {
        emptyList()
    } catch (ignored: JSONException) {
        emptyList()
    } catch (ignored: IllegalArgumentException) {
        emptyList()
    }
}
