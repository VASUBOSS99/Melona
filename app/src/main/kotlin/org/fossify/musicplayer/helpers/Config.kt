package org.fossify.musicplayer.helpers

import android.content.Context
import androidx.core.content.edit
import org.fossify.commons.helpers.BaseConfig

class Config(context: Context) : BaseConfig(context) {
    companion object {
        fun newInstance(context: Context) = Config(context)
    }

    var isShuffleEnabled: Boolean
        get() = prefs.getBoolean(SHUFFLE, false)
        set(shuffle) = prefs.edit().putBoolean(SHUFFLE, shuffle).apply()

    var playbackSetting: PlaybackSetting
        get() = PlaybackSetting.values()[prefs.getInt(PLAYBACK_SETTING, PlaybackSetting.REPEAT_OFF.ordinal)]
        set(playbackSetting) = prefs.edit().putInt(PLAYBACK_SETTING, playbackSetting.ordinal).apply()

    var autoplay: Boolean
        get() = prefs.getBoolean(AUTOPLAY, true)
        set(autoplay) = prefs.edit().putBoolean(AUTOPLAY, autoplay).apply()

    var showFilename: Int
        get() = prefs.getInt(SHOW_FILENAME, SHOW_FILENAME_IF_UNAVAILABLE)
        set(showFilename) = prefs.edit().putInt(SHOW_FILENAME, showFilename).apply()

    var swapPrevNext: Boolean
        get() = prefs.getBoolean(SWAP_PREV_NEXT, false)
        set(swapPrevNext) = prefs.edit().putBoolean(SWAP_PREV_NEXT, swapPrevNext).apply()

    var lastSleepTimerSeconds: Int
        get() = prefs.getInt(LAST_SLEEP_TIMER_SECONDS, 30 * 60)
        set(lastSleepTimerSeconds) = prefs.edit().putInt(LAST_SLEEP_TIMER_SECONDS, lastSleepTimerSeconds).apply()

    var sleepInTS: Long
        get() = prefs.getLong(SLEEP_IN_TS, 0)
        set(sleepInTS) = prefs.edit().putLong(SLEEP_IN_TS, sleepInTS).apply()

    var playlistSorting: Int
        get() = prefs.getInt(PLAYLIST_SORTING, PLAYER_SORT_BY_TITLE)
        set(playlistSorting) = prefs.edit().putInt(PLAYLIST_SORTING, playlistSorting).apply()

    var playlistTracksSorting: Int
        get() = prefs.getInt(PLAYLIST_TRACKS_SORTING, PLAYER_SORT_BY_TITLE)
        set(playlistTracksSorting) = prefs.edit().putInt(PLAYLIST_TRACKS_SORTING, playlistTracksSorting).apply()

    fun saveCustomPlaylistSorting(playlistId: Int, value: Int) {
        prefs.edit().putInt(SORT_PLAYLIST_PREFIX + playlistId, value).apply()
    }

    fun getCustomPlaylistSorting(playlistId: Int) = prefs.getInt(SORT_PLAYLIST_PREFIX + playlistId, sorting)

    fun removeCustomPlaylistSorting(playlistId: Int) {
        prefs.edit().remove(SORT_PLAYLIST_PREFIX + playlistId).apply()
    }

    fun hasCustomPlaylistSorting(playlistId: Int) = prefs.contains(SORT_PLAYLIST_PREFIX + playlistId)

    fun getProperPlaylistSorting(playlistId: Int) = if (hasCustomPlaylistSorting(playlistId)) {
        getCustomPlaylistSorting(playlistId)
    } else {
        playlistTracksSorting
    }

    fun getProperFolderSorting(path: String) = if (hasCustomSorting(path)) {
        getFolderSorting(path)
    } else {
        playlistTracksSorting
    }

    var folderSorting: Int
        get() = prefs.getInt(FOLDER_SORTING, PLAYER_SORT_BY_TITLE)
        set(folderSorting) = prefs.edit().putInt(FOLDER_SORTING, folderSorting).apply()

    var artistSorting: Int
        get() = prefs.getInt(ARTIST_SORTING, PLAYER_SORT_BY_TITLE)
        set(artistSorting) = prefs.edit().putInt(ARTIST_SORTING, artistSorting).apply()

    var albumSorting: Int
        get() = prefs.getInt(ALBUM_SORTING, PLAYER_SORT_BY_TITLE)
        set(albumSorting) = prefs.edit().putInt(ALBUM_SORTING, albumSorting).apply()

    var trackSorting: Int
        get() = prefs.getInt(TRACK_SORTING, PLAYER_SORT_BY_TITLE)
        set(trackSorting) = prefs.edit().putInt(TRACK_SORTING, trackSorting).apply()

    var genreSorting: Int
        get() = prefs.getInt(GENRE_SORTING, PLAYER_SORT_BY_TITLE)
        set(genreSorting) = prefs.edit().putInt(GENRE_SORTING, genreSorting).apply()

    var equalizerPreset: Int
        get() = prefs.getInt(EQUALIZER_PRESET, 0)
        set(equalizerPreset) = prefs.edit().putInt(EQUALIZER_PRESET, equalizerPreset).apply()

    var equalizerBands: String
        get() = prefs.getString(EQUALIZER_BANDS, "")!!
        set(equalizerBands) = prefs.edit().putString(EQUALIZER_BANDS, equalizerBands).apply()

    var equalizerBassStrength: Int
        get() = prefs.getInt(EQUALIZER_BASS_STRENGTH, 0)
        set(strength) = prefs.edit { putInt(EQUALIZER_BASS_STRENGTH, strength) }

    var equalizerTrebleTilt: Int
        get() = prefs.getInt(EQUALIZER_TREBLE_TILT, 0)
        set(tilt) = prefs.edit { putInt(EQUALIZER_TREBLE_TILT, tilt) }

    var equalizerCustomPresetsJson: String
        get() = prefs.getString(EQUALIZER_CUSTOM_PRESETS, "[]") ?: "[]"
        set(json) = prefs.edit { putString(EQUALIZER_CUSTOM_PRESETS, json) }

    var equalizerActiveCustomId: String
        get() = prefs.getString(EQUALIZER_ACTIVE_CUSTOM_ID, "") ?: ""
        set(id) = prefs.edit { putString(EQUALIZER_ACTIVE_CUSTOM_ID, id) }

    var autoFetchLyrics: Boolean
        get() = prefs.getBoolean(AUTO_FETCH_LYRICS, true)
        set(enabled) = prefs.edit { putBoolean(AUTO_FETCH_LYRICS, enabled) }

    var lyricsTextScale: Int
        get() = prefs.getInt(LYRICS_TEXT_SCALE, 1)
        set(scale) = prefs.edit { putInt(LYRICS_TEXT_SCALE, scale) }

    var glassStyle: Int
        get() = prefs.getInt(GLASS_STYLE, GLASS_STYLE_OBSIDIAN)
        set(style) = prefs.edit { putInt(GLASS_STYLE, style) }

    var accentColorMode: Int
        get() = prefs.getInt(ACCENT_COLOR_MODE, ACCENT_MODE_DEFAULT)
        set(mode) = prefs.edit { putInt(ACCENT_COLOR_MODE, mode) }

    var selectedMusicFolderUri: String
        get() = prefs.getString(SELECTED_MUSIC_FOLDER_URI, "") ?: ""
        set(uri) = prefs.edit { putString(SELECTED_MUSIC_FOLDER_URI, uri) }

    var selectedMusicFolderPath: String
        get() = prefs.getString(SELECTED_MUSIC_FOLDER_PATH, "") ?: ""
        set(path) = prefs.edit { putString(SELECTED_MUSIC_FOLDER_PATH, path) }

    var selectedMusicFolderLabel: String
        get() = prefs.getString(SELECTED_MUSIC_FOLDER_LABEL, "") ?: ""
        set(label) = prefs.edit { putString(SELECTED_MUSIC_FOLDER_LABEL, label) }

    var downloaderApiUrl: String
        get() = prefs.getString(DOWNLOADER_API_URL, "") ?: ""
        set(url) = prefs.edit { putString(DOWNLOADER_API_URL, url.trim()) }

    var downloaderQuality: Int
        get() = prefs.getInt(DOWNLOADER_QUALITY, 0)
        set(index) = prefs.edit { putInt(DOWNLOADER_QUALITY, index) }

    var providersConfigJson: String
        get() = prefs.getString(PROVIDERS_CONFIG_JSON, "") ?: ""
        set(json) = prefs.edit { putString(PROVIDERS_CONFIG_JSON, json) }

    var customProvidersJson: String
        get() = prefs.getString(CUSTOM_PROVIDERS_JSON, "[]") ?: "[]"
        set(json) = prefs.edit { putString(CUSTOM_PROVIDERS_JSON, json) }

    var playbackSpeed: Float
        get() = prefs.getFloat(PLAYBACK_SPEED, 1f)
        set(playbackSpeed) = prefs.edit().putFloat(PLAYBACK_SPEED, playbackSpeed).apply()

    var playbackSpeedProgress: Int
        get() = prefs.getInt(PLAYBACK_SPEED_PROGRESS, -1)
        set(playbackSpeedProgress) = prefs.edit().putInt(PLAYBACK_SPEED_PROGRESS, playbackSpeedProgress).apply()

    var wasAllTracksPlaylistCreated: Boolean
        get() = prefs.getBoolean(WAS_ALL_TRACKS_PLAYLIST_CREATED, false)
        set(wasAllTracksPlaylistCreated) = prefs.edit().putBoolean(WAS_ALL_TRACKS_PLAYLIST_CREATED, wasAllTracksPlaylistCreated).apply()

    var tracksRemovedFromAllTracksPlaylist: MutableSet<String>
        get() = prefs.getStringSet(TRACKS_REMOVED_FROM_ALL_TRACKS_PLAYLIST, HashSet())!!
        set(tracksRemovedFromAllTracksPlaylist) = prefs.edit().remove(TRACKS_REMOVED_FROM_ALL_TRACKS_PLAYLIST)
            .putStringSet(TRACKS_REMOVED_FROM_ALL_TRACKS_PLAYLIST, tracksRemovedFromAllTracksPlaylist)
            .apply()

    var showTabs: Int
        get() {
            val raw = prefs.getInt(SHOW_TABS, ALL_TABS_MASK)
            if (!prefs.getBoolean(DOWNLOADER_TAB_MIGRATED, false)) {
                val migrated = raw or TAB_DOWNLOADER
                prefs.edit {
                    putInt(SHOW_TABS, migrated)
                    putBoolean(DOWNLOADER_TAB_MIGRATED, true)
                }
                return migrated
            }
            return raw
        }
        set(showTabs) = prefs.edit().putInt(SHOW_TABS, showTabs).putBoolean(DOWNLOADER_TAB_MIGRATED, true).apply()

    var showRecommendations: Boolean
        get() = prefs.getBoolean(SHOW_RECOMMENDATIONS, true)
        set(showRecommendations) = prefs.edit().putBoolean(SHOW_RECOMMENDATIONS, showRecommendations).apply()

    var recommendationsExpanded: Boolean
        get() = prefs.getBoolean(RECOMMENDATIONS_EXPANDED, true)
        set(expanded) = prefs.edit().putBoolean(RECOMMENDATIONS_EXPANDED, expanded).apply()

    var excludedFolders: MutableSet<String>
        get() = prefs.getStringSet(EXCLUDED_FOLDERS, HashSet())!!
        set(excludedFolders) = prefs.edit().remove(EXCLUDED_FOLDERS).putStringSet(EXCLUDED_FOLDERS, excludedFolders).apply()

    fun addExcludedFolder(path: String) {
        addExcludedFolders(HashSet(listOf(path)))
    }

    fun addExcludedFolders(paths: Set<String>) {
        val currExcludedFolders = HashSet(excludedFolders)
        currExcludedFolders.addAll(paths.map { it.removeSuffix("/") })
        excludedFolders = currExcludedFolders.filter { it.isNotEmpty() }.toHashSet()
    }

    fun removeExcludedFolder(path: String) {
        val currExcludedFolders = HashSet(excludedFolders)
        currExcludedFolders.remove(path)
        excludedFolders = currExcludedFolders
    }
}
