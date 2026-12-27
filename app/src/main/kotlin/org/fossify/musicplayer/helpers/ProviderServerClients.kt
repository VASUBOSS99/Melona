package org.fossify.musicplayer.helpers

import android.util.Base64
import org.fossify.musicplayer.models.ProviderConfig
import org.fossify.musicplayer.models.RemoteTrackResult
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID

private const val SERVER_CONNECT_MS = 8_000
private const val SERVER_READ_MS = 14_000
private const val HTTP_OK = 200
private const val HTTP_MULTI_STATUS = 207
private const val SALT_LEN = 8
private const val SUBSONIC_VER = "1.16.1"
private const val MAX_RESULTS = 20
private const val USER_AGENT = "Melona/3.0 (https://github.com/VASUBOSS99/Melona)"
private val WEBDAV_AUDIO_REGEX = Regex("\\.(mp3|flac|wav|m4a|ogg|opus)$", RegexOption.IGNORE_CASE)
private val HREF_REGEX = Regex("<(?:[a-zA-Z0-9]+:)?href>([^<]+)</(?:[a-zA-Z0-9]+:)?href>")

/**
 * Self-hosted server connectors: Subsonic / Navidrome (MD5 token auth) and WebDAV (Basic Auth PROPFIND).
 */
object ProviderServerClients {
    fun searchNavidrome(cfg: ProviderConfig, query: String): List<RemoteTrackResult> {
        val base = cfg.serverUrl.trim().trimEnd('/')
        if (base.isEmpty()) return emptyList()
        val auth = subsonicAuthQuery(cfg.username, cfg.password)
        val encoded = URLEncoder.encode(query, "UTF-8")
        val body = httpGetText("$base/rest/search3.view?$auth&query=$encoded&songCount=$MAX_RESULTS", null)
        val root = JSONObject(body).optJSONObject("subsonic-response")
        val songs = if (root?.optString("status") == "ok") {
            root.optJSONObject("searchResult3")?.optJSONArray("song")
        } else {
            null
        } ?: return emptyList()
        return (0 until songs.length()).mapNotNull { idx ->
            parseNavidromeSong(cfg, base, auth, songs.optJSONObject(idx))
        }
    }

    fun pingNavidrome(cfg: ProviderConfig): Result<String> {
        val base = cfg.serverUrl.trim().trimEnd('/')
        if (base.isEmpty()) return Result.failure(IllegalArgumentException("Server URL is required"))
        return try {
            val body = httpGetText("$base/rest/ping.view?${subsonicAuthQuery(cfg.username, cfg.password)}", null)
            val status = JSONObject(body).optJSONObject("subsonic-response")?.optString("status")
            if (status == "ok") {
                Result.success("Connected to ${cfg.name}")
            } else {
                Result.failure(IOException("Invalid credentials or response"))
            }
        } catch (ex: IOException) {
            Result.failure(ex)
        } catch (ex: JSONException) {
            Result.failure(ex)
        }
    }

    fun searchWebDav(cfg: ProviderConfig, query: String): List<RemoteTrackResult> {
        val base = cfg.serverUrl.trim().trimEnd('/')
        if (base.isEmpty()) return emptyList()
        val xml = httpPropfind("$base/", basicAuthHeader(cfg.username, cfg.password))
        val needle = query.trim().lowercase()
        val baseHost = URL(base).let { "${it.protocol}://${it.authority}" }
        return HREF_REGEX.findAll(xml)
            .mapNotNull { match -> parseWebDavMatch(cfg, baseHost, needle, match.groupValues[1].trim()) }
            .take(MAX_RESULTS)
            .toList()
    }

    fun pingWebDav(cfg: ProviderConfig): Result<String> {
        val base = cfg.serverUrl.trim().trimEnd('/')
        if (base.isEmpty()) return Result.failure(IllegalArgumentException("WebDAV URL is required"))
        return try {
            httpPropfind("$base/", basicAuthHeader(cfg.username, cfg.password))
            Result.success("WebDAV reachable")
        } catch (ex: IOException) {
            Result.failure(ex)
        }
    }

    private fun parseNavidromeSong(
        cfg: ProviderConfig,
        base: String,
        auth: String,
        song: JSONObject?
    ): RemoteTrackResult? {
        val id = song?.optString("id").orEmpty()
        if (song == null || id.isEmpty()) return null
        val coverId = song.optString("coverArt")
        val cover = if (coverId.isNotEmpty()) "$base/rest/getCoverArt.view?$auth&id=$coverId" else null
        return RemoteTrackResult(
            id = "${cfg.id}_$id",
            title = song.optString("title", "Unknown"),
            artist = song.optString("artist", "Unknown Artist"),
            album = song.optString("album"),
            durationSec = song.optInt("duration", 0),
            coverUrl = cover,
            streamUrl = "$base/rest/stream.view?$auth&id=$id",
            sourceBadge = cfg.type.badge,
            providerId = cfg.id,
            mimeType = song.optString("contentType", "audio/mpeg")
        )
    }

    private fun parseWebDavMatch(
        cfg: ProviderConfig,
        baseHost: String,
        needle: String,
        href: String
    ): RemoteTrackResult? {
        val fileName = URLDecoder.decode(href.substringAfterLast('/'), "UTF-8")
        if (!WEBDAV_AUDIO_REGEX.containsMatchIn(fileName)) return null
        if (needle.isNotEmpty() && !fileName.lowercase().contains(needle)) return null
        val fullUrl = if (href.startsWith("http")) href else "$baseHost$href"
        return RemoteTrackResult(
            id = "${cfg.id}_${fullUrl.hashCode()}",
            title = fileName.substringBeforeLast('.'),
            artist = cfg.name,
            album = "WebDAV",
            durationSec = 0,
            coverUrl = null,
            streamUrl = fullUrl,
            sourceBadge = cfg.type.badge,
            providerId = cfg.id
        )
    }

    private fun subsonicAuthQuery(user: String, pass: String): String {
        val salt = UUID.randomUUID().toString().replace("-", "").take(SALT_LEN)
        val digest = MessageDigest.getInstance("MD5").digest((pass + salt).toByteArray())
        val token = digest.joinToString("") { "%02x".format(it) }
        val encUser = URLEncoder.encode(user, "UTF-8")
        return "u=$encUser&t=$token&s=$salt&v=$SUBSONIC_VER&c=Melona&f=json"
    }

    private fun basicAuthHeader(user: String, pass: String): String? {
        if (user.isEmpty() && pass.isEmpty()) return null
        val encoded = Base64.encodeToString("$user:$pass".toByteArray(), Base64.NO_WRAP)
        return "Basic $encoded"
    }

    private fun httpGetText(targetUrl: String, authHeader: String?): String {
        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = SERVER_CONNECT_MS
            readTimeout = SERVER_READ_MS
            setRequestProperty("User-Agent", USER_AGENT)
            if (authHeader != null) setRequestProperty("Authorization", authHeader)
        }
        return try {
            if (conn.responseCode != HTTP_OK) throw IOException("HTTP ${conn.responseCode}")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun httpPropfind(targetUrl: String, authHeader: String?): String {
        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "PROPFIND"
            connectTimeout = SERVER_CONNECT_MS
            readTimeout = SERVER_READ_MS
            setRequestProperty("Depth", "1")
            setRequestProperty("User-Agent", USER_AGENT)
            if (authHeader != null) setRequestProperty("Authorization", authHeader)
        }
        return try {
            val code = conn.responseCode
            if (code != HTTP_OK && code != HTTP_MULTI_STATUS) throw IOException("HTTP $code")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
