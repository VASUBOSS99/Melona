package org.fossify.musicplayer.helpers

import kotlin.math.roundToLong

data class LyricLine(
    val timeMs: Long,
    val text: String
)

data class LyricsDocument(
    val lines: List<LyricLine>,
    val isSynced: Boolean,
    val sourceLabel: String,
    val rawText: String
)

/**
 * Lightweight parser for time-synced LRC files and plain-text lyrics.
 */
object LrcParser {
    private const val MS_PER_SECOND = 1000L
    private const val SECONDS_PER_MINUTE = 60L
    private const val FRACTION_PAD = 3
    private const val GROUP_FRACTION = 3

    private val timestampRegex = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?]""")
    private val offsetRegex = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

    fun parse(raw: String, sourceLabel: String = ""): LyricsDocument {
        val normalized = raw.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (normalized.isEmpty()) {
            return LyricsDocument(emptyList(), isSynced = false, sourceLabel = sourceLabel, rawText = "")
        }

        val offsetMs = offsetRegex.find(normalized)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val timedLines = ArrayList<LyricLine>()
        val plainLines = ArrayList<LyricLine>()

        normalized.lineSequence().forEach { line ->
            val matches = timestampRegex.findAll(line).toList()
            if (matches.isNotEmpty()) {
                appendTimedMatches(line, matches, offsetMs, timedLines)
            } else {
                val clean = line.trim()
                if (clean.isNotEmpty() && !clean.matches(Regex("""^\[[a-zA-Z]+:.*]$"""))) {
                    plainLines.add(LyricLine(0L, clean))
                }
            }
        }

        return if (timedLines.isNotEmpty()) {
            timedLines.sortBy { it.timeMs }
            LyricsDocument(timedLines, isSynced = true, sourceLabel = sourceLabel, rawText = normalized)
        } else {
            LyricsDocument(plainLines, isSynced = false, sourceLabel = sourceLabel, rawText = normalized)
        }
    }

    private fun appendTimedMatches(
        line: String,
        matches: List<MatchResult>,
        offsetMs: Long,
        out: MutableList<LyricLine>
    ) {
        val lyricText = line.replace(timestampRegex, "").trim()
        if (lyricText.isEmpty()) return
        matches.forEach { match ->
            val min = match.groupValues[1].toLongOrNull() ?: 0L
            val sec = match.groupValues[2].toLongOrNull() ?: 0L
            val fracRaw = match.groupValues[GROUP_FRACTION]
            val ms = if (fracRaw.isEmpty()) {
                0L
            } else {
                fracRaw.padEnd(FRACTION_PAD, '0').take(FRACTION_PAD).toLongOrNull() ?: 0L
            }
            val timeMs = (min * SECONDS_PER_MINUTE * MS_PER_SECOND + sec * MS_PER_SECOND + ms + offsetMs)
                .coerceAtLeast(0L)
            out.add(LyricLine(timeMs, lyricText))
        }
    }

    fun findActiveIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var low = 0
        var high = lines.lastIndex
        var result = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }

    fun formatDurationTag(seconds: Float): String {
        val totalSec = seconds.roundToLong().coerceAtLeast(0L)
        val min = totalSec / SECONDS_PER_MINUTE
        val sec = totalSec % SECONDS_PER_MINUTE
        return "%d:%02d".format(min, sec)
    }
}
