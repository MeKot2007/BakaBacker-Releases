package com.myplayer.app

import android.net.Uri
import androidx.compose.runtime.Immutable

// ==================== Модели SoundCloud ====================


@Immutable
data class SoundCloudAccountInfo(
    val id: Long,
    val username: String,
    val permalink: String,
    val avatarUri: Uri?
)

@Immutable
data class SoundCloudPlaylistSummary(
    val id: Long,
    val title: String,
    val trackCount: Int,
    val coverUri: Uri?
)

data class SoundCloudStreamInfo(
    val url: String,
    val isHls: Boolean,
    val qualityLabel: String
)

data class SoundCloudHlsSegment(
    val url: String,
    val byteStart: Long = -1L,
    val byteEnd: Long = -1L
)

data class SoundCloudHlsPlaylist(
    val segments: List<SoundCloudHlsSegment>,
    val hasContiguousRanges: Boolean,
    val isInclusiveRange: Boolean
)

@Immutable
data class SoundCloudAccountState(
    val isInitialized: Boolean = false,
    val isLoggedIn: Boolean = false,
    val isLoadingAuth: Boolean = false,
    val isSessionExpired: Boolean = false,
    val authError: String? = null,
    val account: SoundCloudAccountInfo? = null,
    val lastAccount: SoundCloudAccountInfo? = null,
    val likedTracks: List<AudioTrack> = emptyList(),
    val likedTrackIds: Set<String> = emptySet(),
    val playlists: List<SoundCloudPlaylistSummary> = emptyList(),
    val feedTracks: List<AudioTrack> = emptyList(),
    val isLoadingLibrary: Boolean = false,
    val libraryError: String? = null,
    val openedPlaylist: SoundCloudPlaylistSummary? = null,
    val openedPlaylistTracks: List<AudioTrack> = emptyList(),
    val isLoadingPlaylistTracks: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<AudioTrack> = emptyList(),
    val isSearching: Boolean = false,
    val searchError: String? = null
)

/** Страница входа SoundCloud. */
const val SOUNDCLOUD_SIGNIN_URL = "https://soundcloud.com/signin"
