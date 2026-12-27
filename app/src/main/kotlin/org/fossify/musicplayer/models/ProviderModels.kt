package org.fossify.musicplayer.models

enum class ProviderType(val badge: String, val defaultName: String) {
    LOCAL("LOCAL", "Local Library"),
    NAVIDROME("NAVIDROME", "Subsonic / Navidrome"),
    WEBDAV("WEBDAV", "WebDAV Server"),
    JAMENDO("JAMENDO", "Jamendo API"),
    CUSTOM("CUSTOM", "Custom Extension")
}

data class ProviderConfig(
    val id: String,
    val type: ProviderType,
    val name: String,
    val enabled: Boolean,
    val priority: Int,
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val apiKey: String = "",
    val searchRoute: String = "",
    val streamRoute: String = "",
    val metadataRoute: String = ""
)

data class RemoteTrackResult(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
    val coverUrl: String?,
    val streamUrl: String,
    val sourceBadge: String,
    val providerId: String,
    val mimeType: String = "audio/mpeg",
    var selected: Boolean = false
) {
    fun toDownloadPreview(quality: AudioQuality): DownloadPreview = DownloadPreview(
        sourceUrl = streamUrl,
        canonicalUrl = streamUrl,
        kind = MediaLinkKind.DIRECT_AUDIO,
        title = title,
        artist = artist,
        album = album.ifBlank { sourceBadge },
        durationMs = durationSec * MS_PER_SEC_LOCAL,
        coverUrl = coverUrl,
        directAudioUrl = streamUrl,
        mimeType = mimeType,
        quality = quality,
        requiresApi = false
    )

    companion object {
        private const val MS_PER_SEC_LOCAL = 1000L
    }
}
