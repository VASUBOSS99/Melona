package org.fossify.musicplayer.helpers

import android.net.Uri
import org.fossify.musicplayer.models.AudioQuality
import org.fossify.musicplayer.models.DownloadPreview
import org.fossify.musicplayer.models.MediaLinkKind
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

private const val SPOTIFY_OEMBED = "https://open.spotify.com/oembed?url="
private const val USER_AGENT = "Melona/2.2 (https://github.com/VASUBOSS99/Melona)"
private const val CONNECT_TIMEOUT_MS = 10_000
private const val HTTP_OK = 200
private const val HTTP_PARTIAL = 206

/**
 * Resolves metadata previews from Spotify's public oEmbed endpoint, a user-configured
 * authorized REST API, or direct audio URL probes.
 */
internal object DownloaderMetadataHelper {
    fun fetchSpotifyOEmbed(
        sourceUrl: String,
        canonicalUrl: String,
        kind: MediaLinkKind,
        quality: AudioQuality
    ): Result<List<DownloadPreview>> {
        val body = httpGetString(SPOTIFY_OEMBED + encode(canonicalUrl))
            ?: return Result.failure(IllegalStateException("Could not fetch Spotify metadata"))
        return try {
            val json = JSONObject(body)
            val label = kindLabel(kind)
            val preview = DownloadPreview(
                sourceUrl = sourceUrl,
                canonicalUrl = canonicalUrl,
                kind = kind,
                title = json.optString("title").ifBlank { "Spotify $label" },
                artist = json.optString("author_name").ifBlank { label },
                album = label,
                coverUrl = json.optString("thumbnail_url").ifBlank { null },
                mimeType = quality.mimeType,
                quality = quality,
                requiresApi = true
            )
            Result.success(listOf(preview))
        } catch (ex: JSONException) {
            Result.failure(ex)
        }
    }

    fun fetchFromConfiguredApi(
        apiBase: String,
        canonicalUrl: String,
        kind: MediaLinkKind,
        quality: AudioQuality
    ): Result<List<DownloadPreview>> {
        val endpoint = "$apiBase/resolve?url=${encode(canonicalUrl)}&quality=${encode(quality.param)}"
        val body = httpGetString(endpoint)
            ?: return Result.failure(IllegalStateException("Configured API did not respond"))
        return try {
            val list = parseApiResponseList(JSONObject(body), canonicalUrl, kind, quality)
            if (list.isEmpty()) {
                Result.failure(IllegalStateException("Configured API returned no audio URL"))
            } else {
                Result.success(list)
            }
        } catch (ex: JSONException) {
            Result.failure(ex)
        }
    }

    fun probeDirectAudio(urlString: String, quality: AudioQuality): Result<List<DownloadPreview>> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = CONNECT_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val contentType = conn.contentType.orEmpty().lowercase(Locale.ROOT)
            if (conn.responseCode in HTTP_OK..HTTP_PARTIAL && contentType.startsWith("audio/")) {
                Result.success(listOf(buildDirectPreview(urlString, urlString, quality, contentType)))
            } else {
                Result.failure(IllegalArgumentException("Unsupported link or non-audio URL"))
            }
        } catch (ex: IOException) {
            Result.failure(ex)
        } finally {
            conn?.disconnect()
        }
    }

    fun buildDirectPreview(
        sourceUrl: String,
        canonicalUrl: String,
        quality: AudioQuality,
        mimeType: String
    ): DownloadPreview {
        val fileName = Uri.parse(canonicalUrl).lastPathSegment.orEmpty()
            .substringBefore('?')
            .substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .ifBlank { "Downloaded Audio" }
        return DownloadPreview(
            sourceUrl = sourceUrl,
            canonicalUrl = canonicalUrl,
            kind = MediaLinkKind.DIRECT_AUDIO,
            title = fileName,
            artist = Uri.parse(canonicalUrl).host.orEmpty().ifBlank { "Direct Audio" },
            album = DOWNLOADS_PLAYLIST_TITLE,
            directAudioUrl = canonicalUrl,
            mimeType = mimeType,
            quality = quality,
            requiresApi = false
        )
    }

    private fun parseApiResponseList(
        root: JSONObject,
        canonicalUrl: String,
        kind: MediaLinkKind,
        quality: AudioQuality
    ): List<DownloadPreview> {
        val array = root.optJSONArray("tracks") ?: return listOfNotNull(
            parseApiItem(root, canonicalUrl, kind, quality)
        )
        return (0 until array.length()).mapNotNull { i ->
            array.optJSONObject(i)?.let { parseApiItem(it, canonicalUrl, kind, quality) }
        }
    }

    private fun parseApiItem(
        obj: JSONObject,
        canonicalUrl: String,
        kind: MediaLinkKind,
        quality: AudioQuality
    ): DownloadPreview? {
        val downloadUrl = obj.optString("downloadUrl").ifBlank { obj.optString("audioUrl") }
        if (downloadUrl.isBlank()) return null
        return DownloadPreview(
            sourceUrl = canonicalUrl,
            canonicalUrl = canonicalUrl,
            kind = kind,
            title = obj.optString("title").ifBlank { "Untitled Track" },
            artist = obj.optString("artist").ifBlank { "Unknown Artist" },
            album = obj.optString("album").ifBlank { DOWNLOADS_PLAYLIST_TITLE },
            durationMs = obj.optLong("durationMs", 0L),
            coverUrl = obj.optString("coverUrl").ifBlank { null },
            directAudioUrl = downloadUrl,
            mimeType = obj.optString("mimeType").ifBlank { quality.mimeType },
            quality = quality,
            requiresApi = false
        )
    }

    private fun kindLabel(kind: MediaLinkKind): String = when (kind) {
        MediaLinkKind.SPOTIFY_TRACK -> "Spotify Track"
        MediaLinkKind.SPOTIFY_ALBUM -> "Spotify Album"
        MediaLinkKind.SPOTIFY_PLAYLIST -> "Spotify Playlist"
        MediaLinkKind.DIRECT_AUDIO -> "Direct Audio"
        MediaLinkKind.UNSUPPORTED -> "Link"
    }

    private fun httpGetString(urlString: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = CONNECT_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (conn.responseCode == HTTP_OK) {
                conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            } else {
                null
            }
        } catch (ignored: IOException) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
}
