package org.fossify.musicplayer.helpers

import android.content.Context
import android.provider.MediaStore
import org.fossify.musicplayer.R
import org.fossify.musicplayer.models.Track
import kotlin.random.Random

data class RecommendedTrack(
    val track: Track,
    val reasonRes: Int
)

object RecommendationHelper {
    private const val DEFAULT_LIMIT = 12
    private const val MAX_PER_ARTIST = 2
    private const val PLAY_AGAIN_SLOTS = 4
    private const val RECENTLY_ADDED_SLOTS = 4
    private const val VIBE_SLOTS = 2

    fun buildRecommendations(
        context: Context,
        allTracks: List<Track>,
        currentMediaStoreId: Long? = null,
        shuffleSeed: Int = 0,
        limit: Int = DEFAULT_LIMIT
    ): List<RecommendedTrack> {
        if (allTracks.isEmpty()) return emptyList()

        val candidates = if (allTracks.size > 1 && currentMediaStoreId != null) {
            allTracks.filter { it.mediaStoreId != currentMediaStoreId }
        } else {
            allTracks
        }

        val stats = PlaybackHistoryHelper.getAllStats(context)
        val pickedIds = HashSet<Long>()
        val artistCounts = HashMap<String, Int>()
        val result = ArrayList<RecommendedTrack>()

        val playAgainCandidates = candidates
            .filter { (stats[it.mediaStoreId]?.playCount ?: 0) > 0 }
            .sortedWith(
                compareByDescending<Track> { stats[it.mediaStoreId]?.playCount ?: 0 }
                    .thenByDescending { stats[it.mediaStoreId]?.lastPlayedMs ?: 0L }
            )
        addDiverseTracks(
            source = playAgainCandidates,
            reasonRes = R.string.rec_play_again,
            maxToAdd = PLAY_AGAIN_SLOTS,
            totalLimit = limit,
            pickedIds = pickedIds,
            artistCounts = artistCounts,
            result = result
        )

        val topArtist = playAgainCandidates
            .firstOrNull { it.artist.isNotBlank() && it.artist != MediaStore.UNKNOWN_STRING }
            ?.artist
        if (topArtist != null) {
            val vibeCandidates = candidates
                .filter { it.artist.equals(topArtist, ignoreCase = true) }
                .shuffled(Random(shuffleSeed + 1))
            addDiverseTracks(
                source = vibeCandidates,
                reasonRes = R.string.rec_for_you,
                maxToAdd = VIBE_SLOTS,
                totalLimit = limit,
                pickedIds = pickedIds,
                artistCounts = artistCounts,
                result = result
            )
        }

        val newestCandidates = candidates.sortedByDescending { it.dateAdded }
        addDiverseTracks(
            source = newestCandidates,
            reasonRes = R.string.rec_recently_added,
            maxToAdd = RECENTLY_ADDED_SLOTS,
            totalLimit = limit,
            pickedIds = pickedIds,
            artistCounts = artistCounts,
            result = result
        )

        val rediscoverPool = candidates
            .sortedBy { stats[it.mediaStoreId]?.lastPlayedMs ?: 0L }
            .shuffled(Random(shuffleSeed + result.size))
        addDiverseTracks(
            source = rediscoverPool,
            reasonRes = R.string.rec_rediscover,
            maxToAdd = limit,
            totalLimit = limit,
            pickedIds = pickedIds,
            artistCounts = artistCounts,
            result = result
        )

        fillRemainingTracks(candidates.shuffled(Random(shuffleSeed)), limit, pickedIds, result)
        return result
    }

    private fun addDiverseTracks(
        source: List<Track>,
        reasonRes: Int,
        maxToAdd: Int,
        totalLimit: Int,
        pickedIds: HashSet<Long>,
        artistCounts: HashMap<String, Int>,
        result: ArrayList<RecommendedTrack>
    ) {
        var added = 0
        for (track in source) {
            if (added >= maxToAdd || result.size >= totalLimit) break
            val artistKey = track.artist.lowercase().trim()
            val count = artistCounts[artistKey] ?: 0
            val knownArtist = artistKey.isNotEmpty() && artistKey != MediaStore.UNKNOWN_STRING.lowercase()
            val allowedByArtist = !knownArtist || count < MAX_PER_ARTIST
            if (!pickedIds.contains(track.mediaStoreId) && allowedByArtist) {
                pickedIds.add(track.mediaStoreId)
                artistCounts[artistKey] = count + 1
                result.add(RecommendedTrack(track, reasonRes))
                added++
            }
        }
    }

    private fun fillRemainingTracks(
        source: List<Track>,
        totalLimit: Int,
        pickedIds: HashSet<Long>,
        result: ArrayList<RecommendedTrack>
    ) {
        for (track in source) {
            if (result.size >= totalLimit) break
            if (!pickedIds.contains(track.mediaStoreId)) {
                pickedIds.add(track.mediaStoreId)
                result.add(RecommendedTrack(track, R.string.rec_rediscover))
            }
        }
    }
}
