package com.myplayer.app

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip

private data class Publication(val id: Long, val owner: Int, val author: String, val song: AudioTrack)
private data class Draft(val uri: Uri, val mime: String, val file: String, val size: Long,
                         val title: String, val artist: String, val duration: Long)

private fun inspect(context: Context, uri: Uri): Draft {
    val cr = context.contentResolver
    val (name, bytes) = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
        null, null, null)?.use { c ->
        check(c.moveToFirst())
        c.getString(0).orEmpty() to c.getLong(1)
    } ?: error("No metadata")
    val ext = name.substringAfterLast('.').lowercase()
    require(ext in setOf("mp3","m4a","flac","aac","wav","ogg","opus") && bytes in 1..157286400L)
    val reader = MediaMetadataRetriever()
    try {
        reader.setDataSource(context, uri)
        check(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
        val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        require(duration in 1..604800000L)
        return Draft(uri, "application/octet-stream", "track.$ext", bytes,
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().ifBlank { name.substringBeforeLast('.') }.take(128),
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().take(128), duration)
    } finally { reader.release() }
}

private fun page(server: String, before: Long): Pair<List<Publication>, Boolean> {
    val response = RawSocketHttp.request(server, "GET", "/api/music?before=$before")
    if (response.statusCode == 404) throw UnsupportedOperationException()
    val body = requireNotNull(response.json)
    check(response.statusCode == 200 && body.getBoolean("ok"))
    val rows = body.getJSONArray("tracks")
    val result = List(rows.length()) { n ->
        val item = rows.getJSONObject(n)
        val media = item.getString("mediaId")
        require(media.matches(Regex("m_[0-9a-f]{24}")))
        val id = item.getLong("id")
        require(id in 1..Long.MAX_VALUE / 8)
        val song = AudioTrack(Long.MIN_VALUE / 2 + id, item.getString("title"),
            item.optString("artist").ifBlank { "Неизвестный исполнитель" }, "Сервер",
            item.getLong("durationMs"), 0L, Uri.parse("http://$server/api/media/$media"),
            Uri.EMPTY, "", null, "", "", TrackSource.SERVER, media)
        Publication(id, item.getInt("ownerId"), item.getString("author"), song)
    }
    return result to (result.isNotEmpty() && body.optBoolean("more"))
}

@Composable
internal fun PublicMusicTab(query: String, current: Long?, playing: Boolean, revision: Int,
                           onPlay: (AudioTrack, List<AudioTrack>) -> Unit, toggle: () -> Unit) {
    val ctx = LocalContext.current
    val server = OnlineServerConfig.getServerAddress(ctx)
    val auth = GlobalLeaderboardManager.authState
    val scope = rememberCoroutineScope()
    var entries by remember(server) { mutableStateOf(emptyList<Publication>()) }
    var cursor by remember { mutableLongStateOf(0L) }
    var reload by remember { mutableIntStateOf(0) }
    var more by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var draft by remember(auth.userId) { mutableStateOf<Draft?>(null) }
    var remove by remember(auth.userId) { mutableStateOf<Publication?>(null) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    fun notifyUser(message: String) = Toast.makeText(ctx, message, Toast.LENGTH_LONG).show()
    fun refresh() { cursor = 0; reload++ }
    var previousRevision by remember { mutableIntStateOf(revision) }
    LaunchedEffect(revision) {
        if (previousRevision != revision) { previousRevision = revision; refresh() }
    }
    LaunchedEffect(server, reload, cursor) {
        loading = true
        error = ""
        val start = cursor
        try {
            val (items, next) = withContext(Dispatchers.IO) { page(server, start) }
            entries = if (start == 0L) items else (entries + items).distinctBy { it.id }
            more = next
        } catch (e: CancellationException) { throw e }
        catch (_: UnsupportedOperationException) { error = "На сервере пока нет каталога. Требуется обновление сервера." }
        catch (_: Exception) { error = "Не удалось загрузить музыку. Проверьте соединение." }
        finally { loading = false }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try { draft = withContext(Dispatchers.IO) { inspect(ctx, uri) } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { notifyUser("Выберите аудиофайл до 150 МБ с известной длительностью") }
        }
    }
    fun edit(upload: Draft?, deleting: Publication?) {
        if (busy || !auth.isLoggedIn) return
        busy = true
        progress = 0f
        scope.launch {
            try {
                val body = JSONObject()
                if (upload != null) {
                    check(GlobalLeaderboardManager.authState.token == auth.token)
                    val result = MessengerClient(server).uploadMediaStream(auth.token, "music", upload.file,
                        upload.mime, upload.size, { ctx.contentResolver.openInputStream(upload.uri) },
                        onProgress = { progress = it })
                    check(result.ok && result.mediaId.isNotBlank())
                    body.put("mediaId", result.mediaId).put("title", upload.title.trim())
                        .put("artist", upload.artist.trim()).put("durationMs", upload.duration)
                        .put("publishForEveryone", true)
                } else body.put("mediaId", requireNotNull(deleting).song.remoteTrackId)
                check(GlobalLeaderboardManager.authState.token == auth.token)
                val path = if (upload != null) "/api/music/publish" else "/api/music/remove"
                val response = withContext(Dispatchers.IO) {
                    RawSocketHttp.request(server, "POST", path, auth.token, body)
                }
                check(response.statusCode == 200 && response.json?.optBoolean("ok") == true)
                notifyUser(if (upload != null) "Трек опубликован" else "Трек удалён из каталога")
                refresh()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { notifyUser("Не удалось изменить каталог. Проверьте соединение и вход в аккаунт.") }
            finally { busy = false }
        }
    }
    val tagSlots = remember { Semaphore(2) }
    val tags = remember(server) { mutableStateMapOf<String, PublicTags?>() }
    var download by remember { mutableStateOf<Pair<AudioTrack,String>?>(null) }
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pending = download
        download = null
        if (uri == null || pending == null) {
            busy = false
        } else scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    saveOriginal(ctx, pending.first, pending.second, uri) { progress = it }
                }
                notifyUser("Оригинал сохранён")
            } catch (e: CancellationException) { throw e }
            catch (_: java.nio.file.FileAlreadyExistsException) { notifyUser("Файл уже существует. Выберите другое имя") }
            catch (_: Exception) { notifyUser("Не удалось сохранить файл. Проверьте соединение и место на диске") }
            finally { busy = false }
        }
    }
    fun downloadOriginal(song: AudioTrack) {
        if (busy) return
        busy = true
        progress = 0f
        scope.launch {
            try {
                val name = withContext(Dispatchers.IO) { downloadName(song) }
                download = song to name
                destination.launch(name)
            } catch (e: CancellationException) { busy = false; throw e }
            catch (_: Exception) { download = null; busy = false; notifyUser("Не удалось открыть оригинал") }
        }
    }
    val shown = remember(entries, query, tags.size) {
        val text = query.trim()
        if (text.isBlank()) entries else entries.filter {
            val t = it.song.withPublicTags(tags[it.song.remoteTrackId.orEmpty()])
            t.title.contains(text,true) || t.artist.contains(text,true) || t.album.contains(text,true) || it.author.contains(text,true)
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp, 6.dp, 12.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Музыка сообщества", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = ::refresh, enabled = !loading) { Icon(Icons.Rounded.Refresh,"Обновить каталог") }
                FilledTonalButton(enabled = !busy && (error.isBlank() || entries.isNotEmpty()), onClick = {
                    if (auth.isLoggedIn) picker.launch(arrayOf("audio/*"))
                    else notifyUser("Для публикации войдите в аккаунт Baka Backer")
                }) { Text("Опубликовать") }
            }
            if (busy) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            else if (!loading && shown.isEmpty()) Text(if (query.isBlank()) "Здесь появятся треки, опубликованные для всех." else "В загруженных треках совпадений нет.")
        }
        items(shown, key = { it.id }) { row ->
            val key = row.song.remoteTrackId.orEmpty()
            LaunchedEffect(key, reload) {
                if (tags[key] == null) {
                    val result = tagSlots.withPermit {
                        withContext(Dispatchers.IO) {
                            try { readPublicTags(ctx, row.song) }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { null }
                        }
                    }
                    tags[key] = result
                }
            }
            val metadata = tags[key]
            val t = row.song.withPublicTags(metadata)
            val selected = current == t.id
            Surface(shape = MaterialTheme.shapes.medium, color = if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)) {
                Row(Modifier.fillMaxWidth().clickable { if (selected) toggle() else onPlay(t, shown.map { it.song.withPublicTags(tags[it.song.remoteTrackId.orEmpty()]) }) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (t.albumArtUri != Uri.EMPTY) AsyncImage(
                        model = t.albumArtUri, contentDescription = "Обложка",
                        modifier = Modifier.size(46.dp).clip(MaterialTheme.shapes.small), contentScale = ContentScale.Crop
                    )
                    Icon(if (selected && playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (selected && playing) "Пауза" else "Слушать")
                    Column(Modifier.weight(1f)) {
                        Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        val details = listOfNotNull(metadata?.album, metadata?.year, metadata?.genre,
                            metadata?.number?.let { "№ $it" }).filter { it.isNotBlank() }.joinToString(" · ")
                        if (details.isNotBlank()) Text(details, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        Text(t.artist + " · @" + row.author, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    }
                    Text("%d:%02d".format(t.durationMs/60000, t.durationMs/1000%60), style = MaterialTheme.typography.labelSmall)
                    IconButton(enabled = !busy, onClick = { downloadOriginal(t) }) {
                        Icon(Icons.Rounded.Download, "Скачать оригинал")
                    }
                    if (auth.isLoggedIn && auth.userId == row.owner) IconButton(enabled = !busy, onClick = { remove = row }) {
                        Icon(Icons.Rounded.DeleteOutline,"Снять с публикации")
                    }
                }
            }
        }
        if (more && !loading) item {
            TextButton(onClick = { cursor = entries.last().id; reload++ }) { Text("Загрузить ещё") }
        }
    }
    draft?.let { song ->
        var agreed by remember(song.uri) { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { draft = null }, title = { Text("Опубликовать для всех?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(song.title,{ draft = song.copy(title = it.take(128)) },label = { Text("Название") },singleLine = true)
                    OutlinedTextField(song.artist,{ draft = song.copy(artist = it.take(128)) },label = { Text("Исполнитель") },singleLine = true)
                    Text("Оригинал файла вместе с его тегами и вашим ником будет доступен всем. Передача по HTTP без шифрования.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(agreed,{ agreed = it })
                        Text("У меня есть право распространять эту запись.")
                    }
                }
            },
            confirmButton = { TextButton(enabled = agreed && song.title.isNotBlank(), onClick = { draft = null; edit(song,null) }) { Text("Опубликовать") } },
            dismissButton = { TextButton(onClick = { draft = null }) { Text("Отмена") } })
    }
    remove?.let { row ->
        AlertDialog(onDismissRequest = { remove = null }, title = { Text("Снять с публикации?") },
            text = { Text("«${row.song.title}» будет удалён с сервера. Файл на компьютере останется.") },
            confirmButton = { TextButton(onClick = { remove = null; edit(null,row) }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { remove = null }) { Text("Отмена") } })
    }
}
