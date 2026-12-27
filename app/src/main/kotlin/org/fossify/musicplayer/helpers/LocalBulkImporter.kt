package org.fossify.musicplayer.helpers

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import org.fossify.musicplayer.extensions.audioHelper
import org.fossify.musicplayer.models.Events
import org.fossify.musicplayer.models.Track
import org.greenrobot.eventbus.EventBus
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

private const val IMPORTS_SUBFOLDER = "Melona Imports"
private const val MS_PER_SEC_IMPORT = 1000L
private val SUPPORTED_EXTS = setOf("mp3", "flac", "wav", "m4a", "ogg", "opus", "aac")

/**
 * Bulk local audio importer supporting multi-file and folder selection via built-in DocumentsContract
 * with ID3 tag and embedded cover art extraction.
 */
object LocalBulkImporter {
    fun importUris(context: Context, uris: List<Uri>): Int {
        val imported = ArrayList<Track>()
        uris.forEach { uri ->
            importSingleUri(context, uri)?.let { imported.add(it) }
        }
        if (imported.isNotEmpty()) {
            context.audioHelper.insertTracks(imported)
            EventBus.getDefault().post(Events.RefreshTracks())
        }
        return imported.size
    }

    fun importFolderTree(context: Context, treeUri: Uri): Int {
        val rootId = DocumentsContract.getTreeDocumentId(treeUri) ?: return 0
        val audioUris = ArrayList<Uri>()
        collectAudioFiles(context, treeUri, rootId, audioUris)
        return importUris(context, audioUris)
    }

    private fun collectAudioFiles(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        out: MutableList<Uri>
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val docId = cursor.getString(0) ?: continue
                val name = cursor.getString(1).orEmpty()
                val mime = cursor.getString(2).orEmpty()
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    collectAudioFiles(context, treeUri, docId, out)
                } else if (name.substringAfterLast('.', "").lowercase() in SUPPORTED_EXTS) {
                    out.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, docId))
                }
            }
        }
    }

    private fun importSingleUri(context: Context, uri: Uri): Track? {
        return try {
            val meta = extractMetadata(context, uri, MediaMetadataRetriever())
            val displayName = resolveFileName(context, uri, meta.title)
            val ext = displayName.substringAfterLast('.', "mp3").lowercase()
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "audio/mpeg"
            val savedPath = copyIntoMusicImports(context, uri, displayName, mime) ?: return null
            Track(
                id = 0,
                mediaStoreId = System.currentTimeMillis() + savedPath.hashCode(),
                title = meta.title.ifBlank { displayName.substringBeforeLast('.') },
                artist = meta.artist.ifBlank { MediaStore.UNKNOWN_STRING },
                path = savedPath,
                duration = meta.durationSec,
                album = meta.album.ifBlank { IMPORTS_SUBFOLDER },
                genre = "",
                coverArt = meta.coverPath,
                playListId = ALL_TRACKS_PLAYLIST_ID,
                trackId = null,
                discNumber = null,
                folderName = IMPORTS_SUBFOLDER,
                albumId = 0L,
                artistId = 0L,
                genreId = 0L,
                year = 0,
                dateAdded = (System.currentTimeMillis() / MS_PER_SEC_IMPORT).toInt(),
                orderInPlaylist = 0
            )
        } catch (ignored: IOException) {
            null
        } catch (ignored: SecurityException) {
            null
        } catch (ignored: RuntimeException) {
            null
        }
    }

    private data class ExtractedMeta(
        val title: String,
        val artist: String,
        val album: String,
        val durationSec: Int,
        val coverPath: String
    )

    private fun extractMetadata(context: Context, uri: Uri, retriever: MediaMetadataRetriever): ExtractedMeta {
        return try {
            retriever.setDataSource(context, uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty()
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val artBytes = retriever.embeddedPicture
            val coverPath = if (artBytes != null && artBytes.isNotEmpty()) {
                val artDir = File(context.cacheDir, "imported_art").apply { mkdirs() }
                val file = File(artDir, "art_${uri.toString().hashCode()}.jpg")
                FileOutputStream(file).use { it.write(artBytes) }
                file.absolutePath
            } else {
                ""
            }
            ExtractedMeta(title, artist, album, (ms / MS_PER_SEC_IMPORT).toInt(), coverPath)
        } finally {
            try {
                retriever.release()
            } catch (ignored: IOException) {
                // Safe to ignore on close
            }
        }
    }

    private fun resolveFileName(context: Context, uri: Uri, fallbackTitle: String): String {
        val queried = context.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        if (!queried.isNullOrBlank()) return queried
        val cleaned = fallbackTitle.replace(Regex("[^A-Za-z0-9._ -]+"), "_")
        val safe = cleaned.ifBlank { "track_${System.currentTimeMillis()}" }
        return "$safe.mp3"
    }

    private fun copyIntoMusicImports(context: Context, sourceUri: Uri, fileName: String, mime: String): String? {
        val input = context.contentResolver.openInputStream(sourceUri) ?: return null
        input.use { src ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.MIME_TYPE, mime)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$IMPORTS_SUBFOLDER")
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                }
                val destUri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return null
                context.contentResolver.openOutputStream(destUri)?.use { dst -> src.copyTo(dst) } ?: return null
                return destUri.toString()
            }
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                IMPORTS_SUBFOLDER
            ).apply { mkdirs() }
            val outFile = File(dir, fileName)
            FileOutputStream(outFile).use { dst -> src.copyTo(dst) }
            return outFile.absolutePath
        }
    }
}
