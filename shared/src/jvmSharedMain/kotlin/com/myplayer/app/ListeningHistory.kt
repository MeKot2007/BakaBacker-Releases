package com.myplayer.app

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import java.util.UUID
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

internal object ListeningHistory {
    const val LIMIT = 8000
    fun key() = UUID.randomUUID().toString().replace("-", "")
    fun legacyKey(id: Long, ts: Long, ms: Long) =
        UUID.nameUUIDFromBytes("baka:$id:$ts:$ms".toByteArray()).toString().replace("-", "")

    fun owner(ctx: Context): String {
        val auth = GlobalLeaderboardManager.authState
        return if (auth.isLoggedIn && auth.userId > 0) "${OnlineServerConfig.getServerAddress(ctx)}/${auth.userId}" else ""
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("listening_sync", Context.MODE_PRIVATE)
    fun enabled(ctx: Context, owner: String) = owner.isNotEmpty() && prefs(ctx).getBoolean("enabled:$owner", false)
    fun cutoff(ctx: Context, owner: String) = prefs(ctx).getLong("reset:$owner", 0)
    fun reset(ctx: Context, owner: String, time: Long) {
        prefs(ctx).edit().putLong("reset:$owner", time).apply()
        request.value++
    }

    val request = MutableStateFlow(0)
    val status = MutableStateFlow("" to "")
    fun setEnabled(ctx: Context, owner: String, enabled: Boolean) {
        prefs(ctx).edit().putBoolean("enabled:$owner", enabled).apply()
        status.value = owner to ""
        request.value++
    }

    fun encode(e: ListeningEvent) = JSONObject().apply {
        put("key", e.key)
        put("ts", e.timestampMs)
        put("ms", e.listenedMs)
        put("dur", e.durationMs)
        put("title", e.title.take(160))
        put("ar", e.artist.take(160))
        put("al", e.album.take(160))
        put("c", e.completed)
        put("sk", e.skipped)
    }

    fun decode(o: JSONObject, owner: String): ListeningEvent {
        val key = o.getString("key")
        require(key.length == 32 && key.all { it in 'a'..'f' || it in '0'..'9' })
        return ListeningEvent(0, o.getLong("ts"), o.getLong("ms"), o.getLong("dur"),
            o.optBoolean("c"), o.optBoolean("sk"), o.optString("ar"), o.optString("al"),
            o.optString("title"), key, owner, synced = true, remote = true)
    }

    fun merge(local: List<ListeningEvent>, page: List<ListeningEvent>, sent: Set<String>,
              owner: String, reset: Long): List<ListeningEvent> {
        val ours = local.filter { it.owner == owner && it.timestampMs > reset }
            .map { if (!it.synced && it.key in sent) it.copy(synced = true) else it }
        return local.filterNot { it.owner == owner } + (ours + page.filter { it.owner == owner && it.timestampMs > reset })
            .distinctBy { it.key }.sortedWith(compareBy<ListeningEvent> { it.timestampMs }.thenBy { it.key })
            .takeLast(LIMIT)
    }

    // Never use a foreign device's MediaStore ID. Prefer the locally playable copy.
    fun resolve(events: List<ListeningEvent>, tracks: List<AudioTrack>): List<ListeningEvent> {
        if (events.none { it.remote }) return events
        fun signature(title: String, artist: String) =
            title.trim().lowercase(Locale.ROOT) + "\u0000" + artist.trim().lowercase(Locale.ROOT)
        val index = tracks.groupBy { signature(it.title, it.artist) }
        val fallback = mutableMapOf<String, Long>()
        val used = tracks.mapTo(hashSetOf()) { it.id }
        events.filterNot { it.remote }.forEach {
            used.add(it.trackId)
            if (it.title.isNotBlank()) fallback[signature(it.title, it.artist)] = it.trackId
        }
        var next = Long.MIN_VALUE
        return events.map { e ->
            if (!e.remote) return@map e
            val sig = signature(e.title, e.artist)
            val match = index[sig]?.minByOrNull { kotlin.math.abs(it.durationMs - e.durationMs) }
                ?.takeIf { e.title.isNotBlank() && kotlin.math.abs(it.durationMs - e.durationMs) <= 3000 }
            val id = match?.id ?: fallback.getOrPut(if (e.title.isBlank()) e.key else sig) {
                while (next in used) next++
                next++
            }
            e.copy(trackId = id)
        }
    }

    data class Page(val cursor: Long, val reset: Long, val more: Boolean, val events: List<ListeningEvent>)
    fun exchange(server: String, auth: LeaderboardAuthState, owner: String, cursor: Long,
                 reset: Long, batch: List<ListeningEvent>): Page? {
        val payload = JSONObject().put("cursor", cursor).put("reset", reset)
            .put("events", JSONArray().apply { batch.forEach { put(encode(it)) } })
        val response = RawSocketHttp.request(server, "POST", "/api/account/listening/sync", auth.token, payload)
        if (response.statusCode == 404) return null
        val body = requireNotNull(response.json)
        require(response.statusCode == 200 && body.getBoolean("ok") && body.getInt("userId") == auth.userId)
        val array = body.getJSONArray("events")
        require(array.length() <= 200 && body.getLong("cursor") >= cursor)
        require(!body.getBoolean("more") || body.getLong("cursor") > cursor)
        return Page(body.getLong("cursor"), body.getLong("reset"), body.getBoolean("more"),
            List(array.length()) { decode(array.getJSONObject(it), owner) })
    }
}

@Composable
internal fun ListeningSyncRow() {
    val context = LocalContext.current
    val owner = ListeningHistory.owner(context)
    if (owner.isEmpty()) return
    val request = ListeningHistory.request.collectAsState().value
    val status = ListeningHistory.status.collectAsState().value
    val enabled = remember(request, owner) { ListeningHistory.enabled(context, owner) }
    val confirm = remember(owner) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = {
            if (enabled) ListeningHistory.request.value++ else confirm.value = true
        }) {
            Text(if (!enabled) "Синхронизировать историю" else
                status.takeIf { it.first == owner }?.second?.ifBlank { "Обновить историю" } ?: "Обновить историю")
        }
        if (enabled) TextButton(onClick = {
            ListeningHistory.setEnabled(context, owner, false)
        }) { Text("Отключить") }
    }
    if (confirm.value) AlertDialog(
        onDismissRequest = { confirm.value = false },
        title = { Text("Общая история прослушиваний") },
        text = { Text(
            "Последние 8 000 прослушиваний, включая старую историю этого устройства без привязки к профилю, будут объединены с аккаунтом. " +
            "На сервер ${OnlineServerConfig.getServerAddress(context)} передаются названия, исполнители, альбомы и время прослушивания. " +
            "Соединение HTTP без шифрования. Сброс статистики при включённой синхронизации очистит историю и на других устройствах."
        ) },
        confirmButton = { TextButton(onClick = {
            confirm.value = false
            ListeningHistory.setEnabled(context, owner, true)
        }) { Text("Включить") } },
        dismissButton = { TextButton(onClick = {
            confirm.value = false
        }) { Text("Отмена") } }
    )
}
