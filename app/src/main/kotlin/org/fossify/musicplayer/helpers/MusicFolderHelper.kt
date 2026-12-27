package org.fossify.musicplayer.helpers

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import org.fossify.commons.extensions.getParentPath
import org.fossify.commons.extensions.internalStoragePath
import org.fossify.commons.extensions.sdCardPath
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.models.Track
import java.io.File
import java.util.Locale

data class SelectedMusicFolder(
    val uriString: String,
    val path: String,
    val label: String
)

/**
 * Maps Android's native "Use this folder" SAF tree URI to a fast local path and display label,
 * and skips heavy non-music system/messenger directories during broad scans.
 */
object MusicFolderHelper {
    private const val PRIMARY_VOLUME = "primary"
    private const val HOME_VOLUME = "home"
    private const val STORAGE_ROOT = "/storage"

    private val SKIPPED_BROAD_SEGMENTS = hashSetOf(
        "whatsapp",
        "telegram",
        "signal",
        "viber",
        "recordings",
        "call",
        "call recordings",
        "notifications",
        "alarms",
        "ringtones",
        ".thumbnails"
    )

    fun currentFolder(context: Context): SelectedMusicFolder? {
        val cfg = context.config
        val uri = cfg.selectedMusicFolderUri
        val path = cfg.selectedMusicFolderPath
        val label = cfg.selectedMusicFolderLabel
        if (uri.isEmpty() && path.isEmpty()) return null
        return SelectedMusicFolder(uriString = uri, path = path, label = label.ifEmpty { path.substringAfterLast('/') })
    }

    fun persistSelectedFolder(context: Context, treeUri: Uri): SelectedMusicFolder {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        } catch (ignored: SecurityException) {
            // Device/provider refused persistent grant; still keep resolved path if available
        }

        val resolvedPath = resolveTreePath(context, treeUri)
        val label = resolveLabel(treeUri, resolvedPath)
        val folder = SelectedMusicFolder(
            uriString = treeUri.toString(),
            path = resolvedPath,
            label = label
        )
        context.config.selectedMusicFolderUri = folder.uriString
        context.config.selectedMusicFolderPath = folder.path
        context.config.selectedMusicFolderLabel = folder.label
        return folder
    }

    fun clearSelectedFolder(context: Context) {
        val previous = context.config.selectedMusicFolderUri
        if (previous.isNotEmpty()) {
            try {
                context.contentResolver.releasePersistableUriPermission(
                    previous.toUri(),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (ignored: Exception) {
                // Safe to ignore if permission was already revoked
            }
        }
        context.config.selectedMusicFolderUri = ""
        context.config.selectedMusicFolderPath = ""
        context.config.selectedMusicFolderLabel = ""
    }

    fun resolveTreePath(context: Context, treeUri: Uri): String {
        val docId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (ignored: IllegalArgumentException) {
            return ""
        }
        val colonIndex = docId.indexOf(':')
        val volumeId = if (colonIndex >= 0) docId.substring(0, colonIndex) else docId
        val relativePath = if (colonIndex >= 0) docId.substring(colonIndex + 1).trim('/') else ""
        val internalRoot = context.internalStoragePath.trimEnd('/')

        val volumeRoot = when {
            volumeId.equals(PRIMARY_VOLUME, ignoreCase = true) -> internalRoot
            volumeId.equals(HOME_VOLUME, ignoreCase = true) -> "$internalRoot/Documents"
            context.sdCardPath.isNotEmpty() && context.sdCardPath.endsWith(volumeId, ignoreCase = true) ->
                context.sdCardPath.trimEnd('/')
            else -> "$STORAGE_ROOT/$volumeId"
        }
        return if (relativePath.isEmpty()) volumeRoot else "$volumeRoot/$relativePath"
    }

    private fun resolveLabel(treeUri: Uri, resolvedPath: String): String {
        if (resolvedPath.isNotEmpty()) {
            return resolvedPath.trimEnd('/').substringAfterLast('/').ifEmpty { resolvedPath }
        }
        val docId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (ignored: IllegalArgumentException) {
            return treeUri.lastPathSegment.orEmpty()
        }
        val relative = docId.substringAfter(':', docId).trim('/')
        return relative.substringAfterLast('/').ifEmpty { docId }
    }

    fun isPathInsideFolder(filePath: String, folderPath: String): Boolean {
        if (folderPath.isEmpty()) return true
        val normalizedFolder = folderPath.trimEnd('/')
        if (filePath.equals(normalizedFolder, ignoreCase = true)) return true
        return filePath.startsWith("$normalizedFolder/", ignoreCase = true)
    }

    fun shouldSkipBroadDirectory(dir: File): Boolean {
        val name = dir.name.lowercase(Locale.ROOT)
        if (name in SKIPPED_BROAD_SEGMENTS) return true
        val lowerPath = dir.absolutePath.lowercase(Locale.ROOT)
        return lowerPath.contains("/android/data") ||
            lowerPath.contains("/android/obb") ||
            lowerPath.contains("/android/media")
    }

    fun formatScanStatus(
        context: Context,
        selectedFolder: SelectedMusicFolder?,
        foundCount: Int
    ): String {
        return when {
            selectedFolder != null && foundCount > 0 -> context.getString(
                org.fossify.musicplayer.R.string.scanning_folder_count,
                selectedFolder.label,
                foundCount
            )
            selectedFolder != null -> context.getString(
                org.fossify.musicplayer.R.string.scanning_folder,
                selectedFolder.label
            )
            foundCount > 0 -> context.getString(
                org.fossify.musicplayer.R.string.scanning_music_count,
                foundCount
            )
            else -> context.getString(org.fossify.musicplayer.R.string.scanning_music)
        }
    }

    fun isTrackEligible(
        track: Track,
        selectedFolder: SelectedMusicFolder?,
        excludedFolders: Set<String>,
        albumIds: Set<Long>,
        artistIds: Set<Long>
    ): Boolean {
        if (selectedFolder != null && selectedFolder.path.isNotEmpty()) {
            if (!isPathInsideFolder(track.path, selectedFolder.path)) return false
        } else if (track.path.getParentPath() in excludedFolders) {
            return false
        }
        return track.albumId in albumIds && track.artistId in artistIds
    }

    fun buildTracksSelection(selectedFolder: SelectedMusicFolder?): Pair<String?, Array<String>?> {
        val folderPath = selectedFolder?.path?.trimEnd('/').orEmpty()
        if (folderPath.isEmpty()) return null to null
        val selection = "${android.provider.MediaStore.Audio.Media.DATA} LIKE ? ESCAPE '\\'"
        return selection to arrayOf("${escapeLikeSql(folderPath)}/%")
    }
}

private fun escapeLikeSql(raw: String): String {
    return raw.replace("\\", "\\\\")
        .replace("%", "\\%")
        .replace("_", "\\_")
}
