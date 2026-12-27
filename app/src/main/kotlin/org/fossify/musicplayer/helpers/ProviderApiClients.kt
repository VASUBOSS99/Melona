package org.fossify.musicplayer.helpers

import org.fossify.musicplayer.models.ProviderConfig
import org.fossify.musicplayer.models.ProviderType
import org.fossify.musicplayer.models.RemoteTrackResult
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

private const val API_CONNECT_MS = 8_000
private const val API_READ_MS = 14_000
private const val HTTP_OK = 200
private const val JAMENDO_LIMIT = 15
private const val DEFAULT_CUSTOM_PRIORITY = 99
private const val BADGE_MAX_LEN = 8
private const val ID_SUFFIX_LEN = 8
private const val USER_AGENT = "Melona/3.0 (https://github.com/VASUBOSS99/Melona)"

/**
 * API connectors: Jamendo v3.0 (royalty-free music) and Custom JSON manifest / REST endpoint extensions.
 */
object ProviderApiClients {
    fun searchJamendo(cfg: ProviderConfig, query: String): List<RemoteTrackResult> {
        val clientId = cfg.apiKey.trim()
        if (clientId.isEmpty()) return emptyList()
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://api.jamendo.com/v3.0/tracks/?client_id=$clientId&format=json" +
            "&limit=$JAMENDO_LIMIT&search=$encoded"
        val results = JSONObject(httpGet(url)).optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { idx ->
            parseJamendoItem(cfg, results.optJSONObject(idx))
        }
    }

    fun pingJamendo(cfg: ProviderConfig): Result<String> {
        if (cfg.apiKey.isBlank()) return Result.failure(IllegalArgumentException("Jamendo Client ID is required"))
        return try {
            val url = "https://api.jamendo.com/v3.0/tracks/?client_id=${cfg.apiKey.trim()}&format=json&limit=1"
            val root = JSONObject(httpGet(url))
            val status = root.optJSONObject("headers")?.optString("status")
            if (status == "success") {
                Result.success("Jamendo API connected")
            } else {
                Result.failure(IOException(root.optJSONObject("headers")?.optString("error_message") ?: "Auth failed"))
            }
        } catch (ex: IOException) {
            Result.failure(ex)
        } catch (ex: JSONException) {
            Result.failure(ex)
        }
    }

    fun searchCustom(cfg: ProviderConfig, query: String): List<RemoteTrackResult> {
        val base = cfg.serverUrl.trim().trimEnd('/')
        val route = cfg.searchRoute.trim()
        if (base.isEmpty() || route.isEmpty()) return emptyList()
        val enc = URLEncoder.encode(query, "UTF-8")
        val target = if (route.startsWith("http")) {
            route.replace("{query}", enc)
        } else {
            "$base/${route.trimStart('/')}".replace("{query}", enc)
        }
        return parseGenericTracks(cfg, httpGet(target))
    }

    fun fetchCustomManifest(manifestUrl: String): Result<ProviderConfig> {
        return try {
            val obj = JSONObject(httpGet(manifestUrl.trim()))
            val name = obj.optString("name", "Custom Extension")
            val base = obj.optString("baseUrl").ifBlank { obj.optString("serverUrl") }
            val searchRoute = obj.optString("searchRoute").ifBlank { obj.optString("searchUrl") }
            if (base.isBlank() && !searchRoute.startsWith("http")) {
                return Result.failure(IllegalArgumentException("Manifest needs baseUrl or searchUrl"))
            }
            Result.success(
                ProviderConfig(
                    id = "custom_${UUID.randomUUID().toString().take(ID_SUFFIX_LEN)}",
                    type = ProviderType.CUSTOM,
                    name = name,
                    enabled = true,
                    priority = DEFAULT_CUSTOM_PRIORITY,
                    serverUrl = base,
                    searchRoute = searchRoute,
                    streamRoute = obj.optString("streamRoute").ifBlank { obj.optString("streamUrl") },
                    metadataRoute = obj.optString("metadataRoute").ifBlank { obj.optString("metadataUrl") }
                )
            )
        } catch (ex: IOException) {
            Result.failure(ex)
        } catch (ex: JSONException) {
            Result.failure(ex)
        }
    }

    fun pingCustom(cfg: ProviderConfig): Result<String> {
        val target = cfg.serverUrl.trim()
        if (target.isEmpty()) return Result.failure(IllegalArgumentException("Endpoint URL is required"))
        return try {
            httpGet(target)
            Result.success("Endpoint reachable")
        } catch (ex: IOException) {
            Result.failure(ex)
        }
    }

    private fun parseJamendoItem(cfg: ProviderConfig, item: JSONObject?): RemoteTrackResult? {
        if (item == null) return null
        val audio = item.optString("audiodownload").ifBlank { item.optString("audio") }
        if (audio.isBlank()) return null
        return RemoteTrackResult(
            id = "${cfg.id}_${item.optString("id")}",
            title = item.optString("name", "Untitled"),
            artist = item.optString("artist_name", "Jamendo Artist"),
            album = item.optString("album_name", "Jamendo"),
            durationSec = item.optInt("duration", 0),
            coverUrl = item.optString("album_image").ifBlank { item.optString("image") }.ifBlank { null },
            streamUrl = audio,
            sourceBadge = cfg.type.badge,
            providerId = cfg.id
        )
    }

    private fun parseGenericTracks(cfg: ProviderConfig, rawBody: String): List<RemoteTrackResult> {
        val trimmed = rawBody.trim()
        val array = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val obj = JSONObject(trimmed)
            obj.optJSONArray("tracks") ?: obj.optJSONArray("results") ?: obj.optJSONArray("items") ?: JSONArray()
        }
        return (0 until array.length()).mapNotNull { idx ->
            parseGenericItem(cfg, idx, array.optJSONObject(idx))
        }
    }

    private fun parseGenericItem(cfg: ProviderConfig, idx: Int, obj: JSONObject?): RemoteTrackResult? {
        if (obj == null) return null
        val stream = obj.optString("streamUrl").ifBlank { obj.optString("audioUrl") }
            .ifBlank { obj.optString("url") }
        if (stream.isBlank()) return null
        return RemoteTrackResult(
            id = "${cfg.id}_${obj.optString("id", idx.toString())}",
            title = obj.optString("title", obj.optString("name", "Track")),
            artist = obj.optString("artist", cfg.name),
            album = obj.optString("album"),
            durationSec = obj.optInt("duration", 0),
            coverUrl = obj.optString("coverUrl").ifBlank { obj.optString("cover") }.ifBlank { null },
            streamUrl = stream,
            sourceBadge = cfg.name.uppercase().take(BADGE_MAX_LEN).ifBlank { cfg.type.badge },
            providerId = cfg.id
        )
    }

    private fun httpGet(targetUrl: String): String {
        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = API_CONNECT_MS
            readTimeout = API_READ_MS
            setRequestProperty("User-Agent", USER_AGENT)
        }
        return try {
            if (conn.responseCode != HTTP_OK) throw IOException("HTTP ${conn.responseCode}")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
