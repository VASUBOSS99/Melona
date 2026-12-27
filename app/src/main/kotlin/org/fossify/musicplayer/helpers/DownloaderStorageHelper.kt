package org.fossify.musicplayer.helpers

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import org.fossify.musicplayer.models.AudioQuality
import org.fossify.musicplayer.models.DownloadPreview
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale

internal const val DOWNLOADS_PLAYLIST_TITLE = "Downloads"
internal const val DOWNLOADS_SUBFOLDER = "Melona Downloads"
internal const val BUFFER_BYTES = 16 * 1024
internal const val MS_PER_SEC = 1000L
internal const val PERCENT_MAX = 100

private val SAFE_NAME_REGEX = Regex("[^A-Za-z0-9._ -]+")

/**
 * Handles writing downloaded audio streams to MediaStore (API 29+) or legacy Music storage,
 * computing media duration metadata, and normalizing output file names.
 */
internal object DownloaderStorageHelper {
    fun writeAudioToDevice(
        context: Context,
        input: InputStream,
        displayName: String,
        mimeType: String,
        totalBytes: Long,
        preview: DownloadPreview,
        onProgress: (Int) -> Unit
    ): SavedDownloadResult = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        writeViaMediaStore(context, input, displayName, mimeType, totalBytes, preview, onProgress)
    } else {
        writeLegacyMusicFile(context, input, displayName, mimeType, totalBytes, onProgress)
    }

    fun resolveExtension(url: String, contentType: String?, quality: AudioQuality): String {
        val fromUrl = Uri.parse(url).lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (fromUrl in setOf("mp3", "m4a", "flac", "ogg", "wav", "aac", "opus")) return fromUrl
        val ct = contentType.orEmpty().lowercase(Locale.ROOT)
        return when {
            ct.contains("mp4") || ct.contains("m4a") -> "m4a"
            ct.contains("flac") -> "flac"
            ct.contains("ogg") -> "ogg"
            ct.contains("wav") -> "wav"
            else -> quality.extension
        }
    }

    fun sanitizeFileName(raw: String): String =
        raw.replace(SAFE_NAME_REGEX, "_").trim().ifBlank { "melona_track_${System.currentTimeMillis()}" }

    private fun writeViaMediaStore(
        context: Context,
        input: InputStream,
        displayName: String,
        mimeType: String,
        totalBytes: Long,
        preview: DownloadPreview,
        onProgress: (Int) -> Unit
    ): SavedDownloadResult {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.TITLE, preview.title)
            put(MediaStore.Audio.Media.ARTIST, preview.artist)
            put(MediaStore.Audio.Media.ALBUM, preview.album)
            put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
            put(MediaStore.Audio.Media.IS_MUSIC, 1)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$DOWNLOADS_SUBFOLDER")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Unable to create MediaStore entry")
        try {
            val out = resolver.openOutputStream(uri) ?: error("Unable to open output stream")
            out.use { streamWithProgress(input, it, totalBytes, onProgress) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            val dataPath = queryMediaPath(context, uri, displayName)
            val durationSec = extractDurationSec(context, uri, null)
            return SavedDownloadResult(dataPath, uri, ContentUris.parseId(uri), mimeType, durationSec)
        } catch (ex: IOException) {
            resolver.delete(uri, null, null)
            throw ex
        }
    }

    private fun queryMediaPath(context: Context, uri: Uri, displayName: String): String {
        val fallback = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            "$DOWNLOADS_SUBFOLDER/$displayName"
        ).absolutePath
        context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val found = cursor.getString(0)
                if (!found.isNullOrBlank()) return found
            }
        }
        return fallback
    }

    @Suppress("DEPRECATION")
    private fun writeLegacyMusicFile(
        context: Context,
        input: InputStream,
        displayName: String,
        mimeType: String,
        totalBytes: Long,
        onProgress: (Int) -> Unit
    ): SavedDownloadResult {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            DOWNLOADS_SUBFOLDER
        ).apply { mkdirs() }
        val file = File(dir, displayName)
        FileOutputStream(file).use { streamWithProgress(input, it, totalBytes, onProgress) }
        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mimeType), null)
        val durationSec = extractDurationSec(context, null, file.absolutePath)
        return SavedDownloadResult(file.absolutePath, Uri.fromFile(file), 0L, mimeType, durationSec)
    }

    private fun streamWithProgress(
        input: InputStream,
        output: OutputStream,
        totalBytes: Long,
        onProgress: (Int) -> Unit
    ) {
        val buffer = ByteArray(BUFFER_BYTES)
        var downloaded = 0L
        var lastPercent = -1
        input.use { src ->
            var count = src.read(buffer)
            while (count >= 0) {
                output.write(buffer, 0, count)
                downloaded += count
                lastPercent = reportDownloadProgress(downloaded, totalBytes, lastPercent, onProgress)
                count = src.read(buffer)
            }
        }
        onProgress(PERCENT_MAX)
    }

    private fun reportDownloadProgress(
        downloaded: Long,
        totalBytes: Long,
        lastPercent: Int,
        onProgress: (Int) -> Unit
    ): Int {
        if (totalBytes <= 0L) return lastPercent
        val pct = ((downloaded * PERCENT_MAX) / totalBytes).toInt().coerceIn(0, PERCENT_MAX)
        if (pct != lastPercent) onProgress(pct)
        return pct
    }

    private fun extractDurationSec(context: Context, uri: Uri?, path: String?): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            when {
                uri != null -> retriever.setDataSource(context, uri)
                path != null -> retriever.setDataSource(path)
                else -> return 0
            }
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            (ms / MS_PER_SEC).toInt()
        } catch (ignored: RuntimeException) {
            0
        } finally {
            try {
                retriever.release()
            } catch (ignored: IOException) {
            }
        }
    }
}
