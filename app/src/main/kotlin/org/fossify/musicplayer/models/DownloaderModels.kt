package org.fossify.musicplayer.models

import android.net.Uri

enum class AudioQuality(val label: String, val param: String, val extension: String, val mimeType: String) {
    MP3_320("MP3 320 kbps", "320", "mp3", "audio/mpeg"),
    MP3_128("MP3 128 kbps", "128", "mp3", "audio/mpeg"),
    M4A("M4A", "m4a", "m4a", "audio/mp4")
}

enum class MediaLinkKind {
    SPOTIFY_TRACK,
    SPOTIFY_ALBUM,
    SPOTIFY_PLAYLIST,
    DIRECT_AUDIO,
    UNSUPPORTED
}

enum class DownloadStatus {
    FETCHING_METADATA,
    FINDING_AUDIO,
    DOWNLOADING,
    COMPLETED,
    NEEDS_API,
    FAILED
}

data class DownloadPreview(
    val sourceUrl: String,
    val canonicalUrl: String,
    val kind: MediaLinkKind,
    val title: String,
    val artist: String,
    val album: String = "Downloads",
    val durationMs: Long = 0L,
    val coverUrl: String? = null,
    val directAudioUrl: String? = null,
    val mimeType: String = "audio/mpeg",
    val quality: AudioQuality = AudioQuality.MP3_320,
    val requiresApi: Boolean = false
)

data class DownloadQueueItem(
    val id: String,
    val title: String,
    val artist: String,
    val coverUrl: String?,
    val sourceUrl: String,
    val quality: AudioQuality,
    var status: DownloadStatus,
    var progressPercent: Int = 0,
    var statusNote: String = "",
    var savedPath: String? = null,
    var savedUri: Uri? = null,
    var savedTrack: Track? = null,
    var mimeType: String = quality.mimeType
)
