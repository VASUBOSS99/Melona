package org.fossify.musicplayer.helpers

import android.content.Context
import android.provider.MediaStore
import org.fossify.musicplayer.models.Track
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class LrcSearchResult(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSec: Int,
    val syncedLyrics: String?,
    val plainLyrics: String?
)

/**
 * Local-first lyrics store with optional LRCLIB (https://lrclib.net) download and search.
 * Downloaded lyrics are cached locally under filesDir/lyrics for offline playback.
 */
object LyricsRepository {
    private const val LRCLIB_BASE = "https://lrclib.net/api"
    private const val USER_AGENT = "Melona/1.0 (https://github.com/VASUBOSS99/Melona)"
    private const val CONNECT_TIMEOUT_MS = 8000
    private const val READ_TIMEOUT_MS = 8000
    private const val HTTP_OK = 200
    private const val LYRICS_DIR_NAME = "lyrics"

    fun loadLocalOrCached(context: Context, track: Track): LyricsDocument? {
        val sidecar = findSidecarLrc(track.path)
        if (sidecar != null && sidecar.canRead()) {
            val text = tryReadText(sidecar)
            if (text.isNotBlank()) return LrcParser.parse(text, sidecar.name)
        }

        val cached = cacheFileFor(context, track)
        if (cached.exists() && cached.canRead()) {
            val text = tryReadText(cached)
            if (text.isNotBlank()) return LrcParser.parse(text, "Offline")
        }
        return null
    }

    fun fetchFromLrclib(context: Context, track: Track): LyricsDocument? {
        val title = track.title.trim()
        val artist = track.artist.takeIf { it != MediaStore.UNKNOWN_STRING }?.trim().orEmpty()
        if (title.isEmpty()) return null

        val queryParams = buildString {
            append("track_name=").append(encode(title))
            if (artist.isNotEmpty()) append("&artist_name=").append(encode(artist))
            if (track.album.isNotBlank() && track.album != MediaStore.UNKNOWN_STRING) {
                append("&album_name=").append(encode(track.album.trim()))
            }
            if (track.duration > 0) append("&duration=").append(track.duration)
        }
        val body = httpGet("$LRCLIB_BASE/get?$queryParams") ?: return null
        return try {
            val obj = JSONObject(body)
            val raw = obj.optString("syncedLyrics").ifBlank { obj.optString("plainLyrics") }
            if (raw.isBlank()) null else saveLyricsForTrack(context, track, raw, "LRCLIB")
        } catch (ignored: Exception) {
            null
        }
    }

    fun searchLrclib(query: String): List<LrcSearchResult> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val body = httpGet("$LRCLIB_BASE/search?q=${encode(trimmed)}") ?: return emptyList()
        return try {
            val array = JSONArray(body)
            val results = ArrayList<LrcSearchResult>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i)
                val synced = obj?.optString("syncedLyrics")?.ifBlank { null }
                val plain = obj?.optString("plainLyrics")?.ifBlank { null }
                if (obj != null && (synced != null || plain != null)) {
                    results.add(
                        LrcSearchResult(
                            id = obj.optLong("id"),
                            trackName = obj.optString("trackName"),
                            artistName = obj.optString("artistName"),
                            albumName = obj.optString("albumName"),
                            durationSec = obj.optDouble("duration", 0.0).toInt(),
                            syncedLyrics = synced,
                            plainLyrics = plain
                        )
                    )
                }
            }
            results
        } catch (ignored: Exception) {
            emptyList()
        }
    }

    fun saveLyricsForTrack(
        context: Context,
        track: Track,
        rawText: String,
        sourceLabel: String = "Offline"
    ): LyricsDocument {
        val file = cacheFileFor(context, track)
        file.parentFile?.mkdirs()
        file.writeText(rawText, StandardCharsets.UTF_8)
        return LrcParser.parse(rawText, sourceLabel)
    }

    fun clearCachedLyrics(context: Context, track: Track) {
        val file = cacheFileFor(context, track)
        if (file.exists()) file.delete()
    }

    private fun findSidecarLrc(trackPath: String): File? {
        if (trackPath.isBlank()) return null
        val dotIndex = trackPath.lastIndexOf('.')
        val base = if (dotIndex > 0) trackPath.substring(0, dotIndex) else trackPath
        val candidate = File("$base.lrc")
        return if (candidate.exists()) candidate else null
    }

    private fun cacheFileFor(context: Context, track: Track): File {
        val rawKey = "${track.artist}_${track.title}_${track.duration}"
        val safeKey = rawKey.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank {
            "track_${track.mediaStoreId}"
        }
        return File(File(context.filesDir, LYRICS_DIR_NAME), "$safeKey.lrc")
    }

    private fun httpGet(urlString: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (connection.responseCode == HTTP_OK) {
                connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            } else {
                null
            }
        } catch (ignored: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun tryReadText(file: File): String {
        return try {
            file.readText(StandardCharsets.UTF_8)
        } catch (ignored: Exception) {
            ""
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
}
