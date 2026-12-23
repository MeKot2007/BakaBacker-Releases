package com.myplayer.app

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

// ==================== Диагностика YouTube Music ====================

/**
 * Самопроверка интеграции YouTube Music на устройстве пользователя: сеть → visitor-id →
 * поиск → player-запрос всеми клиентами → проверка ссылки полным запросом → скорость потока →
 * настоящее воспроизведение ExoPlayer. Каждый шаг пишет строку отчёта (и в logcat, тег YouTubeMusic).
 * Отчёт можно скопировать/отправить — по нему видно, на каком этапе обрывается воспроизведение.
 */
@OptIn(UnstableApi::class)
object YouTubeDiagnostics {
    private const val TAG = "YouTubeMusic"
    private const val SEARCH_QUERY = "kasane teto"

    class Result(val text: String, val ok: Boolean, val verdict: String)

    suspend fun run(context: Context, cookie: String?, onLine: (String) -> Unit): Result =
        withContext(Dispatchers.IO) {
            val lines = ArrayList<String>()
            fun line(s: String) {
                lines += s
                Log.i(TAG, "diag: $s")
                onLine(s)
            }

            val appVersion = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
                .getOrNull() ?: "?"
            line("Baka Backer ${appVersion} • диагностика YouTube Music")
            line("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MODEL}")
            line("Время: ${SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.US).format(Date())} • вход в Google: ${if (cookie.isNullOrBlank()) "нет" else "есть"}")

            // 1. Сеть
            line(describeNetwork(context))
            for (host in listOf("www.youtube.com", "music.youtube.com")) {
                val (okMs, family) = tcpConnect(host)
                line(
                    if (okMs >= 0) "✓ $host:443 — соединение за ${ms(okMs.toLong())} ($family)"
                    else "✗ $host:443 — соединиться не удалось (${family})"
                )
            }

            // 2. visitor-id
            val (vdFull, vdLen, vdSource) = YouTubeMusicApi.refreshVisitorData()
            line(
                when {
                    vdFull -> "✓ visitor-id: полный из ytcfg ($vdSource, $vdLen симв.)"
                    vdLen > 0 -> "⚠ visitor-id: только короткий из ответа API ($vdLen симв.) — ссылки на поток могут получать 403"
                    else -> "✗ visitor-id получить не удалось"
                }
            )

            // 3. Поиск
            val searchStarted = SystemClock.elapsedRealtime()
            val search = YouTubeMusicApi.searchSongs(cookie, SEARCH_QUERY)
            val searchMs = SystemClock.elapsedRealtime() - searchStarted
            val tracks = search.getOrNull().orEmpty()
            line(
                if (search.isSuccess) "✓ Поиск «$SEARCH_QUERY»: ${tracks.size} треков за ${ms(searchMs)}"
                else "✗ Поиск «$SEARCH_QUERY»: ${search.exceptionOrNull()?.message} за ${ms(searchMs)}"
            )
            val testVideo = tracks.firstOrNull()?.remoteTrackId
                ?: YouTubeMusicApi.lastResolveTrace?.videoId
                ?: "dQw4w9WgXcQ"

            // 4. Player-запрос всеми клиентами
            line("Ссылка на поток (видео $testVideo):")
            val attempts = YouTubeMusicApi.tryAllClients(testVideo)
            attempts.forEachIndexed { i, a -> line(attemptLine(a, i)) }
            val winner = attempts.firstOrNull { it.audio != null && it.fullProbeCode in 200..299 }?.audio

            var throughputOk = true
            var playbackOk = false
            var playbackLine = "— воспроизведение не проверялось: рабочей ссылки нет"
            if (winner != null) {
                // 5. Скорость потока
                val speed = measureThroughput(winner)
                throughputOk = speed >= 40
                val speedLine = when {
                    speed < 0 -> "✗ Скорость потока: измерить не удалось"
                    throughputOk -> "✓ Скорость потока: ≈ ${speed} КБ/с (для 160 kbps нужно ≥ 25)"
                    else -> "✗ Скорость потока: ≈ ${speed} КБ/с (для 160 kbps нужно ≥ 25) — трек будет постоянно буферизоваться"
                }
                line(speedLine)
                // 6. Настоящее воспроизведение ExoPlayer (без звука, ~4 с)
                playbackLine = testPlayback(context.applicationContext, winner)
                playbackOk = playbackLine.startsWith("✓")
                line(playbackLine)
            } else {
                val last = YouTubeMusicApi.lastResolveTrace
                line(
                    if (last != null) "Резерв (скрытый WebView) не помог — см. «Последняя попытка воспроизведения» ниже"
                    else "Резерв (скрытый WebView) на этом устройстве не проверялся"
                )
            }

            // 7. Что было в последней настоящей попытке воспроизведения
            val last = YouTubeMusicApi.lastResolveTrace
            if (last != null) {
                line("Последняя попытка воспроизведения (${timeOfDay(last.wallTimeMs)}, видео ${last.videoId}) → ${last.via ?: "не удалось"}:")
                if (last.attempts.isEmpty()) line("  клиенты не запрашивались (все заблокированы после 403)")
                last.attempts.forEachIndexed { i, a -> line("  " + attemptLine(a, i).substringAfter(". ")) }
            }

            val botChecked = attempts.any { it.status == "LOGIN_REQUIRED" }
            val allRejected = attempts.isNotEmpty() && attempts.all {
                it.audio == null || it.fullProbeCode !in 200..299
            }
            val verdict = when {
                winner != null && playbackOk && throughputOk ->
                    "✅ Всё работает: поиск, ссылка на поток и воспроизведение на этом устройстве успешны."
                winner == null && botChecked ->
                    "❌ YouTube требует подтвердить, что вы не бот (бот-проверка для этой сети/устройства). " +
                        "Помогают: войти в Google-аккаунт в приложении, другая сеть (Wi-Fi ↔ мобильный интернет) или VPN."
                winner == null && allRejected ->
                    "❌ YouTube выдаёт ссылки на поток, но отклоняет сам запрос потока (HTTP 403: нужен PO-токен). " +
                        "Отправьте этот отчёт разработчику."
                winner != null && !playbackOk ->
                    "⚠ Ссылка на поток рабочая, но плеер устройства её не проиграл. Отправьте этот отчёт разработчику."
                winner != null && !throughputOk ->
                    "⚠ Поток качается слишком медленно — трек будет буферизоваться. Попробуйте другую сеть."
                !search.isSuccess || tracks.isEmpty() ->
                    "❌ Поиск YouTube Music не работает (сеть или бот-проверка). Отправьте этот отчёт разработчику."
                else -> "⚠ Не удалось получить рабочую ссылку. Отправьте этот отчёт разработчику."
            }
            line("")
            line("ИТОГ: $verdict")
            Result(lines.joinToString("\n"), verdict.startsWith("✅"), verdict)
        }

    private fun ms(value: Long): String =
        if (value < 1000) "$value мс" else String.format(Locale.US, "%.1f с", value / 1000.0)

    private fun timeOfDay(wallTimeMs: Long): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(wallTimeMs))

    private fun describeNetwork(context: Context): String = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            ?: return "Сеть: нет активного подключения"
        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "мобильные данные"
            else -> "другая"
        }
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        "Сеть: $transport, доступ в интернет ${if (validated) "есть" else "НЕ подтверждён системой"}"
    }.getOrElse { "Сеть: определить не удалось (${it.message})" }

    /** TCP-соединение с host:443 → (мс или -1, семейство адреса / текст ошибки). */
    private fun tcpConnect(host: String): Pair<Int, String> = runCatching {
        val started = SystemClock.elapsedRealtime()
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, 443), 6_000)
            val family = if (socket.localAddress is java.net.Inet6Address) "IPv6" else "IPv4"
            (SystemClock.elapsedRealtime() - started).toInt() to family
        }
    }.getOrElse { -1 to (it.message ?: it::class.java.simpleName) }

    private fun attemptLine(a: PlayerAttempt, index: Int): String {
        val head = "${index + 1}. [${a.client}] HTTP ${a.httpCode} за ${ms(a.ms)}"
        if (a.error != null) return "$head — исключение: ${a.error}"
        if (a.httpCode !in 200..299) return head
        val status = buildString {
            append("status=${a.status.ifBlank { "?" }}")
            if (a.reason.isNotBlank() && a.status != "OK") append(" «${a.reason.take(90)}»")
        }
        if (a.audio == null) {
            return "$head, $status, аудиоформатов ${a.audioFormats}, прямых ссылок ${a.directUrls}"
        }
        return "$head, $status, прямых ссылок ${a.directUrls}, itag ${a.itag}; " +
            "проверка ссылки: короткий=${if (a.smallProbeCode == 0) "—" else "HTTP ${a.smallProbeCode}"}, " +
            "полный=HTTP ${a.fullProbeCode}"
    }

    /** Скорость загрузки потока в КБ/с (читаем до 1 МБ, но не дольше 8 с); -1 — ошибка. */
    private fun measureThroughput(audio: YouTubeResolvedAudio): Int = runCatching {
        val conn = (URL(audio.url).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", audio.userAgent)
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty("Range", "bytes=0-")
            for ((k, v) in audio.extraHeaders) setRequestProperty(k, v)
        }
        val started = SystemClock.elapsedRealtime()
        try {
            if (conn.responseCode !in 200..299) return -1
            var bytes = 0L
            val buffer = ByteArray(64 * 1024)
            val deadline = started + 8_000
            conn.inputStream.use { input ->
                while (bytes < 1_048_576L && SystemClock.elapsedRealtime() < deadline) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    bytes += n
                }
            }
            val elapsed = (SystemClock.elapsedRealtime() - started).coerceAtLeast(1)
            (bytes / elapsed).toInt()
        } finally {
            conn.disconnect()
        }
    }.getOrElse { -1 }

    /** Играет [audio] отдельным беззвучным ExoPlayer ~3 с; строка начинается с ✓/✗. */
    private suspend fun testPlayback(context: Context, audio: YouTubeResolvedAudio): String =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine<String> { cont ->
                val headers = HashMap<String, String>()
                headers["User-Agent"] = audio.userAgent
                headers.putAll(audio.extraHeaders)
                val httpFactory = DefaultHttpDataSource.Factory()
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(12_000)
                    .setReadTimeoutMs(18_000)
                    .setDefaultRequestProperties(headers)
                val player = ExoPlayer.Builder(context)
                    .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory, DefaultExtractorsFactory()))
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(C.USAGE_MEDIA)
                            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                            .build(),
                        /* handleAudioFocus= */ false
                    )
                    .build()
                player.volume = 0f
                val handler = Handler(Looper.getMainLooper())
                val startedAt = SystemClock.elapsedRealtime()
                var readyMs = -1L
                var finished = false

                fun done(line: String) {
                    if (finished) return
                    finished = true
                    handler.removeCallbacksAndMessages(null)
                    runCatching { player.release() }
                    if (cont.isActive) cont.resume(line)
                }

                val timeout = Runnable {
                    done("✗ ExoPlayer: таймаут — state=${player.playbackState}, позиция ${player.currentPosition} мс")
                }
                player.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_READY && readyMs < 0) {
                            readyMs = SystemClock.elapsedRealtime() - startedAt
                            handler.postDelayed({
                                val pos = player.currentPosition
                                done(
                                    if (pos >= 1500) {
                                        "✓ ExoPlayer: готов за ${ms(readyMs)}, играет (позиция ${pos} мс), ${describeFormat(player)}"
                                    } else {
                                        "✗ ExoPlayer: готов за ${ms(readyMs)}, но позиция не растёт ($pos мс)"
                                    }
                                )
                            }, 3000)
                        }
                        if (playbackState == Player.STATE_ENDED) {
                            done("✗ ExoPlayer: трек сразу закончился (позиция ${player.currentPosition} мс)")
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        done("✗ ExoPlayer: ошибка ${error.errorCodeName} — ${describeCauses(error)}")
                    }
                })
                cont.invokeOnCancellation {
                    finished = true
                    handler.removeCallbacksAndMessages(null)
                    handler.post { runCatching { player.release() } }
                }
                handler.postDelayed(timeout, TimeUnit.SECONDS.toMillis(25))
                player.setMediaItem(MediaItem.fromUri(android.net.Uri.parse(audio.url)))
                player.prepare()
                player.play()
            }
        }

    private fun describeFormat(player: Player): String = runCatching {
        val group = player.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO }
        val format = group?.getTrackFormat(0)
        when {
            format == null -> "формат неизвестен"
            else -> buildString {
                append(format.sampleMimeType?.substringAfter('/') ?: "audio")
                format.sampleRate.takeIf { it > 0 }?.let { append(" ${it} Гц") }
                format.channelCount.takeIf { it > 0 }?.let { append(", ${if (it == 1) "моно" else "$it кан."}") }
            }
        }
    }.getOrDefault("формат неизвестен")

    /** Цепочка причин ошибки плеера до корня (для HTTP — код и тело ответа). */
    private fun describeCauses(error: Throwable): String {
        val parts = ArrayList<String>()
        var cur: Throwable? = error
        var depth = 0
        while (cur != null && depth < 6) {
            val text = when (cur) {
                is HttpDataSource.InvalidResponseCodeException -> {
                    val body = runCatching { String(cur.responseBody, Charsets.UTF_8) }
                        .getOrNull()
                        ?.replace(Regex("<[^>]+>"), " ")
                        ?.replace(Regex("\\s+"), " ")
                        ?.trim()
                        .orEmpty()
                        .take(140)
                    "HTTP ${cur.responseCode}${if (body.isBlank()) "" else " «$body»"} (${cur.dataSpec.uri.host})"
                }
                is IOException -> cur.message ?: cur::class.java.simpleName
                else -> cur::class.java.simpleName + (cur.message?.let { ": $it" } ?: "")
            }
            if (parts.lastOrNull() != text) parts += text.take(220)
            cur = cur.cause
            depth++
        }
        return parts.joinToString(" ← ")
    }
}

// ==================== Экран диагностики ====================

/** Окно самопроверки YouTube Music: отчёт построчно, кнопки «Повторить», «Поделиться», «Копировать». */
@Composable
fun YouTubeDiagnosticsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val lines = remember { mutableStateListOf<String>() }
    var running by remember { mutableStateOf(true) }
    var result by remember { mutableStateOf<YouTubeDiagnostics.Result?>(null) }
    var runId by remember { mutableIntStateOf(0) }
    val scroll = rememberScrollState()

    fun start() {
        running = true
        result = null
        lines.clear()
        val id = ++runId
        scope.launch {
            val cookie = YouTubeMusicManager.activeCookieForDiagnostics()
            val r = YouTubeDiagnostics.run(context.applicationContext, cookie) { l ->
                if (id == runId) lines += l
            }
            if (id == runId) {
                result = r
                running = false
            }
        }
    }

    LaunchedEffect(Unit) { start() }
    LaunchedEffect(lines.size) { scroll.animateScrollTo(scroll.maxValue) }

    val report = result?.text ?: lines.joinToString("\n")
    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text("Диагностика YouTube Music", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                if (running) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 10.dp))
                }
                Text(
                    text = report.ifBlank { "Запуск…" },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(scroll)
                )
            }
        },
        confirmButton = {
            // Две строки: в одну четыре кнопки на телефоне не помещаются
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { start() }, enabled = !running) { Text("Повторить") }
                    IconButton(
                        onClick = { shareText(context, report) },
                        enabled = !running && report.isNotBlank()
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = "Поделиться", modifier = Modifier.size(20.dp))
                    }
                    TextButton(
                        onClick = { clipboard.setText(AnnotatedString(report)) },
                        enabled = !running && report.isNotBlank()
                    ) { Text("Копировать") }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss, enabled = !running) { Text("Закрыть") }
                }
            }
        }
    )
}

private fun shareText(context: Context, text: String) {
    runCatching {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(
            Intent.createChooser(send, "Диагностика YouTube Music").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
