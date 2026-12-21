package com.myplayer.app

import android.net.Uri
import androidx.compose.runtime.Immutable

// ==================== Модели YouTube Music ====================


@Immutable
data class YouTubeAccountInfo(
    val name: String,
    val handle: String,
    val avatarUri: Uri?
)

@Immutable
data class YouTubePlaylistSummary(
    val browseId: String,
    val title: String,
    val subtitle: String,
    val coverUri: Uri?
)

data class YouTubeResolvedAudio(
    val url: String,
    val userAgent: String,
    val qualityLabel: String,
    val extraHeaders: Map<String, String> = emptyMap()
)

@Immutable
data class YouTubeAccountState(
    val isInitialized: Boolean = false,
    val isLoggedIn: Boolean = false,
    val isLoadingAuth: Boolean = false,
    val isSessionExpired: Boolean = false,
    val authError: String? = null,
    val account: YouTubeAccountInfo? = null,
    val lastAccount: YouTubeAccountInfo? = null,
    val likedTracks: List<AudioTrack> = emptyList(),
    val likedVideoIds: Set<String> = emptySet(),
    val playlists: List<YouTubePlaylistSummary> = emptyList(),
    val homeTracks: List<AudioTrack> = emptyList(),
    val isLoadingLibrary: Boolean = false,
    val libraryError: String? = null,
    val openedPlaylist: YouTubePlaylistSummary? = null,
    val openedPlaylistTracks: List<AudioTrack> = emptyList(),
    val isLoadingPlaylistTracks: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<AudioTrack> = emptyList(),
    val isSearching: Boolean = false,
    val searchError: String? = null
)

/** Страница входа в Google для YouTube Music. */
const val YOUTUBE_MUSIC_SIGNIN_URL = "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fmusic.youtube.com%2F"
