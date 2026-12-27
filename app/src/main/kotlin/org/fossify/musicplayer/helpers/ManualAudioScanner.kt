package org.fossify.musicplayer.helpers

import android.media.MediaMetadataRetriever
import android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM
import android.media.MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST
import android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST
import android.media.MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER
import android.media.MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER
import android.media.MediaMetadataRetriever.METADATA_KEY_DURATION
import android.media.MediaMetadataRetriever.METADATA_KEY_GENRE
import android.media.MediaMetadataRetriever.METADATA_KEY_TITLE
import android.media.MediaMetadataRetriever.METADATA_KEY_YEAR
import android.provider.MediaStore
import org.fossify.commons.extensions.containsNoMedia
import org.fossify.commons.extensions.getFilenameFromPath
import org.fossify.commons.extensions.getParentPath
import org.fossify.commons.extensions.isAudioFast
import org.fossify.musicplayer.models.Album
import org.fossify.musicplayer.models.Artist
import org.fossify.musicplayer.models.Genre
import org.fossify.musicplayer.models.Track
import java.io.File
import java.io.FileInputStream

/**
 * Helper for manual filesystem audio discovery and metadata extraction.
 */
object ManualAudioScanner {
    private const val MS_PER_SECOND = 1000L

    fun findAudioFiles(
        file: File,
        destination: ArrayList<String>,
        excludedPaths: Set<String>,
        skipNoisyDirs: Boolean
    ) {
        if (file.isHidden) return
        val path = file.absolutePath
        if (path in excludedPaths || path.getParentPath() in excludedPaths) return

        if (file.isFile) {
            if (path.isAudioFast()) destination.add(path)
        } else if ((!skipNoisyDirs || !MusicFolderHelper.shouldSkipBroadDirectory(file)) && !file.containsNoMedia()) {
            file.listFiles().orEmpty().forEach { child ->
                findAudioFiles(child, destination, excludedPaths, skipNoisyDirs)
            }
        }
    }

    fun readManualTrack(path: String): Track? {
        val retriever = MediaMetadataRetriever()
        var inputStream: FileInputStream? = null

        return try {
            try {
                retriever.setDataSource(path)
            } catch (ignored: Exception) {
                inputStream = FileInputStream(path)
                retriever.setDataSource(inputStream.fd)
            }

            val title = retriever.extractMetadata(METADATA_KEY_TITLE) ?: path.getFilenameFromPath()
            if (title.isEmpty()) return null
            val artist = retriever.extractMetadata(METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(METADATA_KEY_ALBUMARTIST)
                ?: MediaStore.UNKNOWN_STRING
            val duration = retriever.extractMetadata(METADATA_KEY_DURATION)
                ?.toLongOrNull()?.div(MS_PER_SECOND)?.toInt() ?: 0
            val folderName = path.getParentPath().getFilenameFromPath()
            val album = retriever.extractMetadata(METADATA_KEY_ALBUM) ?: folderName
            val trackId = retriever.extractMetadata(METADATA_KEY_CD_TRACK_NUMBER)?.firstNumber()
            val discNumber = retriever.extractMetadata(METADATA_KEY_DISC_NUMBER)?.firstNumber()
            val year = retriever.extractMetadata(METADATA_KEY_YEAR)?.toIntOrNull() ?: 0
            val dateAdded = try {
                (File(path).lastModified() / MS_PER_SECOND).toInt()
            } catch (ignored: Exception) {
                0
            }
            val genre = retriever.extractMetadata(METADATA_KEY_GENRE).orEmpty()
            val track = Track(
                id = 0, mediaStoreId = 0, title = title, artist = artist, path = path, duration = duration,
                album = album, genre = genre, coverArt = "", playListId = 0, trackId = trackId,
                discNumber = discNumber, folderName = folderName, albumId = 0, artistId = 0,
                genreId = 0, year = year, dateAdded = dateAdded, orderInPlaylist = 0, flags = FLAG_MANUAL_CACHE
            )
            track.mediaStoreId = track.hashCode().toLong()
            track
        } catch (ignored: Exception) {
            null
        } finally {
            try {
                inputStream?.close()
                retriever.release()
            } catch (ignored: Exception) {
            }
        }
    }

    fun splitIntoArtists(tracks: ArrayList<Track>): ArrayList<Artist> {
        val artists = arrayListOf<Artist>()
        val tracksGroupedByArtist = tracks.groupBy { it.artist }
        for ((artistName, tracksByArtist) in tracksGroupedByArtist) {
            val trackCnt = tracksByArtist.size
            if (trackCnt > 0) {
                val albumCnt = tracksByArtist.groupBy { it.album }.size
                val artist = Artist(0, artistName, albumCnt, trackCnt, "")
                val artistId = artist.hashCode().toLong()
                artist.id = artistId
                tracksByArtist.onEach { it.artistId = artistId }
                artists.add(artist)
            }
        }
        return artists
    }

    fun splitIntoAlbums(tracks: ArrayList<Track>): ArrayList<Album> {
        val albums = arrayListOf<Album>()
        val tracksGroupedByAlbums = tracks.groupBy { it.album }
        for ((albumName, tracksInAlbum) in tracksGroupedByAlbums) {
            val trackCnt = tracksInAlbum.size
            if (trackCnt > 0) {
                val track = tracksInAlbum.first()
                val album = Album(0, track.artist, albumName, "", track.year, trackCnt, track.artistId, track.dateAdded)
                val albumId = album.hashCode().toLong()
                album.id = albumId
                tracksInAlbum.onEach { it.albumId = albumId }
                albums.add(album)
            }
        }
        return albums
    }

    fun splitIntoGenres(tracks: ArrayList<Track>): ArrayList<Genre> {
        val genres = arrayListOf<Genre>()
        val tracksGroupedByGenres = tracks.groupBy { it.genre }
        for ((title, tracksInGenre) in tracksGroupedByGenres) {
            val trackCnt = tracksInGenre.size
            if (trackCnt > 0 && title.isNotEmpty()) {
                val genre = Genre(id = 0, title = title, trackCnt = trackCnt, albumArt = "")
                val genreId = genre.hashCode().toLong()
                genre.id = genreId
                tracksInGenre.onEach { it.genreId = genreId }
                genres.add(genre)
            }
        }
        return genres
    }

    private fun String?.firstNumber(): Int? =
        this?.trim()
            ?.substringBefore('/')
            ?.takeWhile { it.isDigit() }
            ?.toIntOrNull()
            ?.takeIf { it > 0 }
}
