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
import androidx.compose.runtime.mutableStateOf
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

// ==================== Вкладка «SoundCloud» (слева от «Моей волны») ====================

@Composable
fun SoundCloudTabContent(
    state: SoundCloudAccountState,
    currentTrackId: Long?,
    isPlaying: Boolean,
    onPlayTracks: (List<AudioTrack>, Int) -> Unit,
    onToggleLike: (AudioTrack) -> Unit,
    onRefreshLibrary: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onOpenPlaylist: (SoundCloudPlaylistSummary) -> Unit,
    onClosePlaylist: () -> Unit,
    onRelogin: () -> Unit = {}
) {
    val context = LocalContext.current
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val scOrange = Color(0xFFFF5500)

    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Мне нравится, 1 = Плейлисты, 2 = Лента

    // Отдельный поисковый запрос вкладки «Лайки»: локальная фильтрация уже загруженных лайков
    // по названию/исполнителю. Полностью независим от глобального поиска по SoundCloud
    // (state.searchQuery), поэтому переключение вкладок не переносит запрос между ними.
    var likeQuery by remember { mutableStateOf("") }
    val filteredLikedTracks = remember(state.likedTracks, likeQuery) {
        val q = likeQuery.trim()
        if (q.isEmpty()) {
            state.likedTracks
        } else {
            state.likedTracks.filter { track ->
                track.title.contains(q, ignoreCase = true) || track.artist.contains(q, ignoreCase = true)
            }
        }
    }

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
                        text = "${openedPlaylist.trackCount} треков • SoundCloud",
                        style = MaterialTheme.typography.labelSmall,
                        color = muted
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
                    CircularProgressIndicator(color = scOrange)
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
                        SoundCloudTrackRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isPlaying = isPlaying && track.id == currentTrackId,
                            isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedTrackIds,
                            accent = scOrange,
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
            item(key = "sc_session_expired") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = scOrange.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, scOrange.copy(alpha = 0.45f)),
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
                                text = "Сессия SoundCloud истекла",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = onSurface
                            )
                            Text(
                                text = "Поиск и музыка работают; обновите вход для лайков и плейлистов",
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

        // Глобальный поиск по всему каталогу SoundCloud (API /search/tracks?q=…),
        // не зависит от поиска по лайкам и показывает результаты только здесь
        item(key = "sc_search") {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Поиск по SoundCloud...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = muted) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Очистить")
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

        if (state.searchQuery.isNotBlank()) {
            if (state.isSearching) {
                item(key = "sc_search_loading") {
                    Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = scOrange)
                    }
                }
            } else if (!state.searchError.isNullOrBlank()) {
                item(key = "sc_search_err") {
                    Text(state.searchError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            } else if (state.searchResults.isEmpty()) {
                item(key = "sc_search_empty") {
                    Text("Ничего не найдено по запросу «${state.searchQuery}»", color = muted, style = MaterialTheme.typography.bodySmall)
                }
            } else {
                itemsIndexed(state.searchResults, key = { idx, t -> "scs_${t.id}_$idx" }) { idx, track ->
                    SoundCloudTrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isPlaying = isPlaying && track.id == currentTrackId,
                        isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedTrackIds,
                        accent = scOrange,
                        onClick = { onPlayTracks(state.searchResults, idx) },
                        onToggleLike = { onToggleLike(track) }
                    )
                }
            }
            return@LazyColumn
        }

        // Чипы разделов: Мне нравится / Плейлисты / Лента
        item(key = "sc_chips") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val labels = listOf(
                    if (state.likedTracks.isNotEmpty()) "Лайки (${state.likedTracks.size})" else "Лайки",
                    if (state.playlists.isNotEmpty()) "Плейлисты (${state.playlists.size})" else "Плейлисты",
                    "Лента"
                )
                labels.forEachIndexed { idx, label ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selectedSection == idx) primary else surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { selectedSection = idx }
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selectedSection == idx) onPrimary else onSurface,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onRefreshLibrary, modifier = Modifier.size(34.dp)) {
                    if (state.isLoadingLibrary) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Обновить", tint = muted, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        if (!state.libraryError.isNullOrBlank()) {
            item(key = "sc_lib_err") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(state.libraryError, style = MaterialTheme.typography.bodySmall, color = onSurface, modifier = Modifier.padding(12.dp))
                }
            }
        }

        when (selectedSection) {
            0 -> {
                // Поиск ТОЛЬКО внутри лайков: фильтруется уже загруженная часть likedTracks.
                // Лайки грузятся постранично (до 40 страниц по 200 треков) с промежуточным
                // обновлением через onPageLoaded, поэтому поиск покрывает всё, что успело загрузиться.
                item(key = "sc_likes_search") {
                    OutlinedTextField(
                        value = likeQuery,
                        onValueChange = { likeQuery = it },
                        placeholder = { Text("Поиск в лайках...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = muted) },
                        trailingIcon = {
                            if (likeQuery.isNotEmpty()) {
                                IconButton(onClick = { likeQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Очистить")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (state.isLoadingLibrary && state.likedTracks.isEmpty()) {
                    item(key = "sc_likes_loading") {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = scOrange)
                        }
                    }
                } else if (state.likedTracks.isEmpty()) {
                    item(key = "sc_likes_empty") {
                        Text("В лайках SoundCloud пока пусто.", style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                } else if (filteredLikedTracks.isEmpty()) {
                    item(key = "sc_likes_filter_empty") {
                        Text(
                            "В лайках ничего не найдено по запросу «$likeQuery»",
                            style = MaterialTheme.typography.bodySmall,
                            color = muted
                        )
                    }
                } else {
                    // Подпись явно показывает, что результаты отфильтрованы внутри лайков
                    if (likeQuery.isNotBlank()) {
                        item(key = "sc_likes_found") {
                            Text(
                                "Найдено в лайках: ${filteredLikedTracks.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = muted
                            )
                        }
                    }
                    itemsIndexed(filteredLikedTracks, key = { idx, t -> "scl_${t.id}_$idx" }) { idx, track ->
                        SoundCloudTrackRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isPlaying = isPlaying && track.id == currentTrackId,
                            isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedTrackIds,
                            accent = scOrange,
                            onClick = { onPlayTracks(filteredLikedTracks, idx) },
                            onToggleLike = { onToggleLike(track) }
                        )
                    }
                }
            }
            1 -> {
                if (state.isLoadingLibrary && state.playlists.isEmpty()) {
                    item(key = "sc_pl_loading") {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = scOrange)
                        }
                    }
                } else if (state.playlists.isEmpty()) {
                    item(key = "sc_pl_empty") {
                        Text("Плейлисты SoundCloud не найдены.", style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                } else {
                    itemsIndexed(state.playlists, key = { _, p -> "scpl_${p.id}" }) { _, pl ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = surfaceVariant.copy(alpha = 0.42f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenPlaylist(pl) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = muted, modifier = Modifier.size(24.dp))
                                    if (pl.coverUri != null) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data(pl.coverUri)
                                                .size(160)
                                                .allowHardware(true)
                                                .crossfade(false)
                                                .build(),
                                            contentDescription = pl.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pl.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${pl.trackCount} треков",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = muted
                                    )
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                if (state.feedTracks.isEmpty()) {
                    item(key = "sc_feed_empty") {
                        Text("В ленте подписок SoundCloud пока нет треков.", style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                } else {
                    itemsIndexed(state.feedTracks, key = { idx, t -> "scf_${t.id}_$idx" }) { idx, track ->
                        SoundCloudTrackRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isPlaying = isPlaying && track.id == currentTrackId,
                            isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedTrackIds,
                            accent = scOrange,
                            onClick = { onPlayTracks(state.feedTracks, idx) },
                            onToggleLike = { onToggleLike(track) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SoundCloudTrackRow(
    track: AudioTrack,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLiked: Boolean,
    accent: Color,
    onClick: () -> Unit,
    onToggleLike: () -> Unit
) {
    val context = LocalContext.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isCurrent) accent.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.MusicNote, null, tint = muted, modifier = Modifier.size(22.dp))
            if (track.albumArtUri != Uri.EMPTY) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(track.albumArtUri)
                        .size(160)
                        .memoryCacheKey("art_${track.albumArtUri}_160")
                        .allowHardware(true)
                        .crossfade(false)
                        .build(),
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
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
                contentDescription = "Лайк",
                tint = if (isLiked) accent else muted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
