package com.myplayer.app

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest

// ==================== Вкладка «YouTube Music» (слева от «Моей волны») ====================

@Composable
fun YouTubeMusicTabContent(
    state: YouTubeAccountState,
    currentTrackId: Long?,
    isPlaying: Boolean,
    onPlayTracks: (List<AudioTrack>, Int) -> Unit,
    onToggleLike: (AudioTrack) -> Unit,
    onRefreshLibrary: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onOpenPlaylist: (YouTubePlaylistSummary) -> Unit,
    onClosePlaylist: () -> Unit,
    onRelogin: () -> Unit = {},
    onRunDiagnostics: () -> Unit = {}
) {
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val ytRed = Color(0xFFFF0033)

    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Понравившиеся, 1 = Плейлисты, 2 = Главная

    val openedPlaylist = state.openedPlaylist
    if (openedPlaylist != null) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClosePlaylist) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = openedPlaylist.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = openedPlaylist.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.openedPlaylistTracks.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = { onPlayTracks(state.openedPlaylistTracks, 0) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Играть", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (state.isLoadingPlaylistTracks) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ytRed)
                }
            } else if (state.openedPlaylistTracks.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("В плейлисте нет доступных треков", color = muted)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    itemsIndexed(state.openedPlaylistTracks, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                        YouTubeTrackRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isPlaying = isPlaying && track.id == currentTrackId,
                            isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedVideoIds,
                            accent = ytRed,
                            onClick = { onPlayTracks(state.openedPlaylistTracks, idx) },
                            onToggleLike = { onToggleLike(track) }
                        )
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (state.isSessionExpired) {
            item(key = "yt_session_expired") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ytRed.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, ytRed.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Сессия YouTube Music истекла",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = onSurface
                            )
                            Text(
                                text = "Обновите вход для доступа к лайкам и плейлистам",
                                style = MaterialTheme.typography.labelSmall,
                                color = muted
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = onRelogin,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Обновить", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Поиск по YouTube Music
        item(key = "yt_search") {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Поиск треков в YouTube Music…") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Rounded.Close, "Очистить")
                        }
                    } else {
                        IconButton(onClick = onRefreshLibrary) {
                            Icon(Icons.Rounded.Refresh, "Обновить")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Самопроверка интеграции: сеть → visitor-id → поиск → ссылка на поток → воспроизведение
        item(key = "yt_diag") {
            Text(
                text = "Не играет? Диагностика YouTube Music",
                style = MaterialTheme.typography.labelMedium,
                color = muted,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onRunDiagnostics)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        if (state.searchQuery.isNotBlank()) {
            if (state.isSearching) {
                item(key = "yt_searching") {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = ytRed)
                    }
                }
            } else if (!state.searchError.isNullOrBlank()) {
                item(key = "yt_search_err") {
                    Text(state.searchError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            } else if (state.searchResults.isEmpty()) {
                item(key = "yt_search_empty") {
                    Text("Ничего не найдено в YouTube Music", color = muted, style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                itemsIndexed(state.searchResults, key = { idx, t -> "yt_sr_${t.id}_$idx" }) { idx, track ->
                    YouTubeTrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isPlaying = isPlaying && track.id == currentTrackId,
                        isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedVideoIds,
                        accent = ytRed,
                        onClick = { onPlayTracks(state.searchResults, idx) },
                        onToggleLike = { onToggleLike(track) }
                    )
                }
            }
            return@LazyColumn
        }

        // Переключатель разделов: Понравившиеся / Плейлисты / Главная
        item(key = "yt_sections") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "Лайки (${state.likedTracks.size})",
                    "Плейлисты (${state.playlists.size})",
                    "Главная"
                ).forEachIndexed { idx, label ->
                    val active = selectedSection == idx
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (active) ytRed else surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .clickable { selectedSection = idx }
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) Color.White else onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (state.isLoadingLibrary && state.likedTracks.isEmpty() && state.playlists.isEmpty() && state.homeTracks.isEmpty()) {
            item(key = "yt_loading_lib") {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ytRed)
                }
            }
        } else {
            when (selectedSection) {
                0 -> {
                    if (state.likedTracks.isEmpty()) {
                        item(key = "yt_likes_empty") {
                            Text(
                                text = state.libraryError ?: "Понравившиеся треки пока не загружены. Потяните или нажмите обновить.",
                                color = muted,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(vertical = 18.dp)
                            )
                        }
                    } else {
                        itemsIndexed(state.likedTracks, key = { idx, t -> "yt_lk_${t.id}_$idx" }) { idx, track ->
                            YouTubeTrackRow(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                isPlaying = isPlaying && track.id == currentTrackId,
                                isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedVideoIds,
                                accent = ytRed,
                                onClick = { onPlayTracks(state.likedTracks, idx) },
                                onToggleLike = { onToggleLike(track) }
                            )
                        }
                    }
                }

                1 -> {
                    if (state.playlists.isEmpty()) {
                        item(key = "yt_pl_empty") {
                            Text("Плейлисты YouTube Music не найдены", color = muted, modifier = Modifier.padding(vertical = 18.dp))
                        }
                    } else {
                        itemsIndexed(state.playlists, key = { idx, pl -> "yt_pl_${pl.browseId}_$idx" }) { _, pl ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onOpenPlaylist(pl) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(ytRed.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (pl.coverUri != null) {
                                            val ctx = LocalContext.current
                                            val req = remember(pl.coverUri) {
                                                ImageRequest.Builder(ctx)
                                                    .data(pl.coverUri)
                                                    .size(160)
                                                    .allowHardware(true)
                                                    .build()
                                            }
                                            AsyncImage(req, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        } else {
                                            Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = ytRed)
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pl.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = pl.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = muted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(Icons.Rounded.PlayArrow, null, tint = ytRed)
                                }
                            }
                        }
                    }
                }

                else -> {
                    if (state.homeTracks.isEmpty()) {
                        item(key = "yt_home_empty") {
                            Text("Подборка рекомендаций пока пуста", color = muted, modifier = Modifier.padding(vertical = 18.dp))
                        }
                    } else {
                        itemsIndexed(state.homeTracks, key = { idx, t -> "yt_hm_${t.id}_$idx" }) { idx, track ->
                            YouTubeTrackRow(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                isPlaying = isPlaying && track.id == currentTrackId,
                                isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedVideoIds,
                                accent = ytRed,
                                onClick = { onPlayTracks(state.homeTracks, idx) },
                                onToggleLike = { onToggleLike(track) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YouTubeTrackRow(
    track: AudioTrack,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLiked: Boolean,
    accent: Color,
    onClick: () -> Unit,
    onToggleLike: () -> Unit
) {
    val ctx = LocalContext.current
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isCurrent) accent.copy(alpha = 0.14f) else surfaceVariant.copy(alpha = 0.42f),
        border = if (isCurrent) BorderStroke(1.dp, accent.copy(alpha = 0.55f)) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                if (track.albumArtUri != Uri.EMPTY) {
                    val req = remember(track.albumArtUri) {
                        ImageRequest.Builder(ctx)
                            .data(track.albumArtUri)
                            .size(160)
                            .memoryCacheKey("art_${track.albumArtUri}_160")
                            .allowHardware(true)
                            .build()
                    }
                    AsyncImage(req, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(Icons.Rounded.MusicNote, null, tint = accent)
                }
                if (isPlaying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.42f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.GraphicEq, null, tint = accent, modifier = Modifier.size(22.dp))
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isCurrent) accent else onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onToggleLike, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Нравится",
                    tint = if (isLiked) accent else muted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
