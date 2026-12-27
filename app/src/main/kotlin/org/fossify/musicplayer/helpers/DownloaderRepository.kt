package org.fossify.musicplayer.helpers

import android.content.Context
import android.net.Uri
import org.fossify.musicplayer.extensions.audioHelper
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.getMediaStoreIdFromPath
import org.fossify.musicplayer.extensions.playlistDAO
import org.fossify.musicplayer.models.AudioQuality
import org.fossify.musicplayer.models.DownloadPreview
import org.fossify.musicplayer.models.Events
import org.fossify.musicplayer.models.MediaLinkKind
import org.fossify.musicplayer.models.Playlist
import org.fossify.musicplayer.models.Track
import org.greenrobot.eventbus.EventBus
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class SavedDownloadResult(
    val path: String,
    val contentUri: Uri,
    val mediaStoreId: Long,
    val mimeType: String,
    val durationSec: Int
)

private const val USER_AGENT = "Melona/2.2 (https://github.com/VASUBOSS99/Melona)"
private const val CONNECT_TIMEOUT_MS = 10_000
private const val READ_TIMEOUT_MS = 30_000
private const val HTTP_OK = 200
private const val HTTP_PARTIAL = 206

private val SPOTIFY_URI_REGEX = Regex("^spotify:(track|album|playlist):([A-Za-z0-9]+)$")
private val SPOTIFY_WEB_REGEX = Regex(
    "^https?://open\\.spotify\\.com/(?:intl-[a-z]{2}/)?(track|album|playlist)/([A-Za-z0-9]+)"
)
private val AUDIO_EXT_REGEX = Regex(
    "\\.(mp3|m4a|flac|ogg|wav|aac|opus)(\\?.*)?$",
    RegexOption.IGNORE_CASE
)

/**
 * Facade for link classification, metadata preview resolution, authorized streaming downloads,
 * MediaStore indexing, and automatic insertion into Melona's "Downloads" playlist.
 * Does not bundle yt-dlp, spotdl, or DRM-bypassing scrapers.
 */
object DownloaderRepository {
    fun normalizeAndClassify(rawInput: String): Pair<MediaLinkKind, String> {
        val trimmed = rawInput.trim()
        val spotifyMatch = SPOTIFY_URI_REGEX.matchEntire(trimmed) ?: SPOTIFY_WEB_REGEX.find(trimmed)
        return when {
            trimmed.isEmpty() -> MediaLinkKind.UNSUPPORTED to ""
            spotifyMatch != null -> {
                val type = spotifyMatch.groupValues[1]
                val id = spotifyMatch.groupValues[2]
                val kind = when (type) {
                    "album" -> MediaLinkKind.SPOTIFY_ALBUM
                    "playlist" -> MediaLinkKind.SPOTIFY_PLAYLIST
                    else -> MediaLinkKind.SPOTIFY_TRACK
                }
                kind to "https://open.spotify.com/$type/$id"
            }
            (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) &&
                AUDIO_EXT_REGEX.containsMatchIn(trimmed) -> MediaLinkKind.DIRECT_AUDIO to trimmed
            else -> MediaLinkKind.UNSUPPORTED to trimmed
        }
    }

    fun fetchPreviews(
        context: Context,
        rawInput: String,
        quality: AudioQuality
    ): Result<List<DownloadPreview>> {
        val (kind, canonicalUrl) = normalizeAndClassify(rawInput)
        val trimmed = rawInput.trim()
        if (kind == MediaLinkKind.UNSUPPORTED) {
            return if (trimmed.startsWith("http", true)) {
                DownloaderMetadataHelper.probeDirectAudio(trimmed, quality)
            } else {
                Result.failure(IllegalArgumentException("Paste a valid Spotify link or direct audio URL"))
            }
        }
        if (kind == MediaLinkKind.DIRECT_AUDIO) {
            val direct = DownloaderMetadataHelper.buildDirectPreview(trimmed, canonicalUrl, quality, quality.mimeType)
            return Result.success(listOf(direct))
        }
        val apiBase = context.config.downloaderApiUrl.trim().trimEnd('/')
        if (apiBase.isNotEmpty()) {
            val apiResult = DownloaderMetadataHelper.fetchFromConfiguredApi(apiBase, canonicalUrl, kind, quality)
            if (apiResult.isSuccess) return apiResult
        }
        return DownloaderMetadataHelper.fetchSpotifyOEmbed(trimmed, canonicalUrl, kind, quality)
    }

    fun downloadToLibrary(
        context: Context,
        preview: DownloadPreview,
        onProgress: (Int) -> Unit
    ): Result<SavedDownloadResult> {
        val targetUrl = preview.directAudioUrl
            ?: return Result.failure(IllegalStateException("No direct audio stream available"))
        var conn: HttpURLConnection? = null
        return try {
            conn = openAudioConnection(targetUrl)
            val ext = DownloaderStorageHelper.resolveExtension(targetUrl, conn.contentType, preview.quality)
            val mime = conn.contentType?.substringBefore(';')?.takeIf { it.startsWith("audio/") }
                ?: preview.quality.mimeType
            val fileName = "${DownloaderStorageHelper.sanitizeFileName("${preview.artist} - ${preview.title}")}.$ext"
            val result = DownloaderStorageHelper.writeAudioToDevice(
                context, conn.inputStream, fileName, mime, conn.contentLengthLong, preview, onProgress
            )
            Result.success(result)
        } catch (ex: IOException) {
            Result.failure(ex)
        } catch (ex: IllegalStateException) {
            Result.failure(ex)
        } catch (ex: SecurityException) {
            Result.failure(ex)
        } finally {
            conn?.disconnect()
        }
    }

    fun addTrackToDownloadsPlaylist(
        context: Context,
        preview: DownloadPreview,
        saved: SavedDownloadResult
    ): Track {
        val existingPlaylist = context.playlistDAO.getPlaylistWithTitle(DOWNLOADS_PLAYLIST_TITLE)
        val playlistId = existingPlaylist?.id ?: context.playlistDAO.insert(
            Playlist(0, DOWNLOADS_PLAYLIST_TITLE)
        ).toInt()
        val realId = if (saved.mediaStoreId != 0L) saved.mediaStoreId else context.getMediaStoreIdFromPath(saved.path)
        val effectiveId = if (realId != 0L) realId else System.currentTimeMillis()
        val durationSec = if (saved.durationSec > 0) saved.durationSec else (preview.durationMs / MS_PER_SEC).toInt()
        val track = Track(
            id = 0,
            mediaStoreId = effectiveId,
            title = preview.title,
            artist = preview.artist,
            path = saved.path,
            duration = durationSec,
            album = preview.album.ifBlank { DOWNLOADS_PLAYLIST_TITLE },
            genre = "",
            coverArt = preview.coverUrl.orEmpty(),
            playListId = playlistId,
            trackId = null,
            discNumber = null,
            folderName = DOWNLOADS_SUBFOLDER,
            albumId = 0L,
            artistId = 0L,
            genreId = 0L,
            year = 0,
            dateAdded = (System.currentTimeMillis() / MS_PER_SEC).toInt(),
            orderInPlaylist = 0
        )
        context.audioHelper.insertTracks(listOf(track.copy(id = 0, playListId = ALL_TRACKS_PLAYLIST_ID), track))
        EventBus.getDefault().post(Events.RefreshTracks())
        EventBus.getDefault().post(Events.PlaylistsUpdated())
        return track
    }

    fun copySavedAudioToUri(context: Context, sourceUri: Uri, targetUri: Uri): Result<Unit> {
        return try {
            val input = context.contentResolver.openInputStream(sourceUri)
                ?: return Result.failure(IllegalStateException("Source file unreadable"))
            val output = context.contentResolver.openOutputStream(targetUri)
                ?: return Result.failure(IllegalStateException("Destination not writable"))
            input.use { src -> output.use { dst -> src.copyTo(dst) } }
            Result.success(Unit)
        } catch (ex: IOException) {
            Result.failure(ex)
        } catch (ex: SecurityException) {
            Result.failure(ex)
        }
    }

    private fun openAudioConnection(targetUrl: String): HttpURLConnection {
        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("User-Agent", USER_AGENT)
        }
        val code = conn.responseCode
        check(code == HTTP_OK || code == HTTP_PARTIAL) { "Server returned HTTP $code" }
        return conn
    }
}
