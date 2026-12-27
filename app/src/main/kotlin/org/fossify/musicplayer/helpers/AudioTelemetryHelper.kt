package org.fossify.musicplayer.helpers

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.util.LruCache
import org.fossify.musicplayer.models.Track
import java.io.IOException
import java.util.Locale

/**
 * Extracts and caches audiophile telemetry badges (codec, bit depth, sample rate, bitrate)
 * such as "FLAC · 24-BIT / 96kHz" or "MP3 · 320 KBPS" without blocking the UI thread.
 */
object AudioTelemetryHelper {
    private const val CACHE_SIZE = 160
    private const val KBPS_DIVISOR = 1000
    private const val KHZ_DIVISOR = 1000.0
    private const val DEFAULT_BITS = 16
    private const val PCM_24 = 24
    private const val PCM_32 = 32
    private const val MAX_EXT_LEN = 4

    private val cache = LruCache<String, String>(CACHE_SIZE)

    fun getCachedOrQuickLabel(track: Track): String {
        val key = "${track.path}|${track.mediaStoreId}"
        cache.get(key)?.let { return it }
        val ext = track.path.substringAfterLast('.', "").uppercase(Locale.ROOT)
        return if (ext.length in 2..MAX_EXT_LEN) ext else "AUDIO"
    }

    fun inspectTrack(track: Track): String {
        val key = "${track.path}|${track.mediaStoreId}"
        cache.get(key)?.let { return it }
        val result = if (track.path.startsWith("http", ignoreCase = true)) {
            "STREAM · HI-FI"
        } else {
            extractLocalTelemetry(track.path)
        }
        cache.put(key, result)
        return result
    }

    private fun extractLocalTelemetry(path: String): String {
        val ext = path.substringAfterLast('.', "").uppercase(Locale.ROOT)
            .takeIf { it.length in 2..MAX_EXT_LEN } ?: "AUDIO"
        val sampleRate = readSampleRate(path)
        val bitrateKbps = readBitrateKbps(path)
        val bitDepth = readBitDepth(path, ext)
        return formatBadge(ext, bitDepth, sampleRate, bitrateKbps)
    }

    private fun readSampleRate(path: String): Int {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(path)
            if (extractor.trackCount <= 0) return 0
            val fmt = extractor.getTrackFormat(0)
            if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                0
            }
        } catch (ignored: IOException) {
            0
        } catch (ignored: RuntimeException) {
            0
        } finally {
            try {
                extractor.release()
            } catch (ignored: RuntimeException) {
            }
        }
    }

    private fun readBitrateKbps(path: String): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            val bps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
            (bps / KBPS_DIVISOR).toInt()
        } catch (ignored: RuntimeException) {
            0
        } finally {
            try {
                retriever.release()
            } catch (ignored: IOException) {
            }
        }
    }

    private fun readBitDepth(path: String, ext: String): Int {
        if (ext != "FLAC" && ext != "WAV" && ext != "ALAC") return 0
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(path)
            if (extractor.trackCount <= 0) return DEFAULT_BITS
            val fmt = extractor.getTrackFormat(0)
            when {
                fmt.containsKey("bits-per-sample") -> fmt.getInteger("bits-per-sample")
                fmt.containsKey(MediaFormat.KEY_PCM_ENCODING) -> pcmEncodingToBits(
                    fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                )
                else -> DEFAULT_BITS
            }
        } catch (ignored: IOException) {
            DEFAULT_BITS
        } catch (ignored: RuntimeException) {
            DEFAULT_BITS
        } finally {
            try {
                extractor.release()
            } catch (ignored: RuntimeException) {
            }
        }
    }

    private fun pcmEncodingToBits(encoding: Int): Int = when (encoding) {
        android.media.AudioFormat.ENCODING_PCM_FLOAT -> PCM_32
        android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED -> PCM_24
        android.media.AudioFormat.ENCODING_PCM_32BIT -> PCM_32
        else -> DEFAULT_BITS
    }

    private fun formatBadge(ext: String, bitDepth: Int, sampleRateHz: Int, bitrateKbps: Int): String {
        val khz = if (sampleRateHz > 0) {
            val v = sampleRateHz / KHZ_DIVISOR
            if (v % 1.0 == 0.0) "${v.toInt()}kHz" else String.format(Locale.US, "%.1fkHz", v)
        } else {
            ""
        }
        return when {
            bitDepth > 0 && khz.isNotEmpty() -> "$ext • $bitDepth-BIT / $khz"
            bitrateKbps > 0 && khz.isNotEmpty() -> "$ext • $bitrateKbps KBPS"
            bitrateKbps > 0 -> "$ext • $bitrateKbps KBPS"
            khz.isNotEmpty() -> "$ext • $khz"
            else -> ext
        }
    }
}
