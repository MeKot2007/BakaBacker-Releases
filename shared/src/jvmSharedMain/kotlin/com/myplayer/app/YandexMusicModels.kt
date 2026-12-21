package com.myplayer.app

import android.net.Uri
import androidx.compose.runtime.Immutable

// ==================== Модели Яндекс Музыки ====================


@Immutable
data class YandexAccountInfo(
    val uid: Long,
    val login: String,
    val displayName: String,
    val hasPlus: Boolean
)

@Immutable
data class YandexPlaylistSummary(
    val kind: Int,
    val ownerUid: Long,
    val title: String,
    val trackCount: Int,
    val coverUri: Uri?
)

data class YandexRotorBatch(
    val batchId: String?,
    val tracks: List<AudioTrack>
)

@Immutable
data class YandexAccountState(
    val isInitialized: Boolean = false,
    val isLoggedIn: Boolean = false,
    val isLoadingAuth: Boolean = false,
    val authError: String? = null,
    val account: YandexAccountInfo? = null,
    val lastAccount: YandexAccountInfo? = null,
    val likedTracks: List<AudioTrack> = emptyList(),
    val likedTrackIds: Set<String> = emptySet(),
    val playlists: List<YandexPlaylistSummary> = emptyList(),
    val isLoadingLibrary: Boolean = false,
    val libraryError: String? = null,
    val openedPlaylist: YandexPlaylistSummary? = null,
    val openedPlaylistTracks: List<AudioTrack> = emptyList(),
    val isLoadingPlaylistTracks: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<AudioTrack> = emptyList(),
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val isWaveLoading: Boolean = false
)

/** Страница авторизации OAuth Яндекс Музыки: после входа браузер показывает адрес с access_token. */
const val YANDEX_OAUTH_AUTHORIZE_URL = "https://oauth.yandex.ru/authorize?response_type=token&client_id=23cabbbdc6cd418abb4b39c32c41195d"
