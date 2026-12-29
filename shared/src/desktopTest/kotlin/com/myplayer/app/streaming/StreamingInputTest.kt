package com.myplayer.app.streaming

import android.net.Uri
import com.myplayer.app.audio.FfmpegDecoder
import com.myplayer.app.audio.FileMediaInput
import com.myplayer.app.audio.HttpMediaInput
import com.myplayer.app.audio.MediaInput
import com.myplayer.app.audio.NumericLocale
import com.myplayer.app.audio.UrlMediaInput
import com.myplayer.app.compat.AndroidCompatEnv
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.io.use
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/**
 * Потоки стримингов в движке: источник по HTTP (запросы диапазонов, перемотка, заголовки),
 * открытие адреса силами FFmpeg (HLS-плейлист читает и плейлист, и сегменты) и разбор URI
 * треков сервисов. Всё подаётся локальным сервером на 127.0.0.1 — сеть не нужна.
 */
class StreamingInputTest {
    private companion object {
        /** Обращение к серверу: путь, диапазон и заголовки (имена в нижнем регистре). */
        class Recorded(val path: String, val range: String?, private val headers: Map<String, String>) {
            fun header(name: String): String? = headers[name]
        }

        /** Плейлисты с сегментами из ресурсов теста: каталог → файл плейлиста. */
        val HLS_FIXTURES = listOf("hls" to "index.m3u8", "hls-fmp4" to "index.m3u8")
    }

    private lateinit var server: HttpServer
    private lateinit var dir: File
    private val served = HashMap<String, ByteArray>()
    private val requests = CopyOnWriteArrayList<Recorded>()

    @BeforeTest
    fun setUp() {
        AndroidCompatEnv.init(appName = "BakaBackerStreamTest", dataDir = Files.createTempDirectory("baka-stream-test").toFile())
        dir = AndroidCompatEnv.filesDir
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange -> handle(exchange) }
        server.executor = Executors.newCachedThreadPool { runnable -> Thread(runnable, "baka-stream-test").apply { isDaemon = true } }
        server.start()
    }

    @AfterTest
    fun tearDown() {
        server.stop(0)
        StreamingSources.resolver = null
        dir.deleteRecursively()
    }

    // ---- локальный сервер --------------------------------------------------------------------------------------

    private fun url(path: String): String = "http://127.0.0.1:${server.address.port}$path"

    /** Отдаёт байты по пути `/range/<имя>` (с диапазонами) и `/plain/<имя>` (без диапазонов). */
    private fun serve(name: String, bytes: ByteArray) {
        served[name] = bytes
    }

    private fun fixture(path: String): ByteArray =
        javaClass.classLoader!!.getResourceAsStream(path)?.use { it.readBytes() } ?: error("нет ресурса $path")

    private fun handle(exchange: HttpExchange) {
        val headers = exchange.requestHeaders
        val path = exchange.requestURI.path
        val recorded = HashMap<String, String>()
        headers.forEach { (name, values) -> recorded[name.lowercase()] = values.joinToString(",") }
        requests += Recorded(path, headers.getFirst("Range"), recorded)
        val send: (Int, ByteArray, Map<String, String>) -> Unit = { code, body, extra ->
            exchange.responseHeaders.add("Accept-Ranges", "bytes")
            extra.forEach { (name, value) -> exchange.responseHeaders.add(name, value) }
            exchange.sendResponseHeaders(code, if (body.isEmpty()) -1 else body.size.toLong())
            if (body.isNotEmpty()) exchange.responseBody.use { it.write(body) }
        }
        try {
            val hls = HLS_FIXTURES.firstOrNull { path.startsWith("/${it.first}/") }
            when {
                path == "/headers" -> Thread.sleep(5_000)
                path == "/gone" -> send(410, ByteArray(0), emptyMap())

                // обещает длинный ответ, но не отдаёт ни байта, пока клиент не закроет соединение
                path == "/stall" -> {
                    exchange.sendResponseHeaders(200, 10_000L)
                    exchange.responseBody.flush()
                    try {
                        Thread.sleep(5_000)
                    } catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                    }
                }

                // HLS-фикстуры из ресурсов теста: плейлист, инициализация и сегменты
                hls != null -> {
                    val name = path.removePrefix("/${hls.first}/")
                    val bytes = javaClass.classLoader!!.getResourceAsStream("audio/${hls.first}/$name")?.use { it.readBytes() }
                    if (bytes == null) send(404, ByteArray(0), emptyMap()) else sendRange(bytes, headers.getFirst("Range"), send)
                }

                else -> {
                    val ranged = path.startsWith("/range/")
                    val bytes = served[path.removePrefix("/range/").removePrefix("/plain/")]
                    when {
                        bytes == null -> send(404, ByteArray(0), emptyMap())
                        ranged -> sendRange(bytes, headers.getFirst("Range"), send)
                        else -> send(200, bytes, emptyMap())
                    }
                }
            }
        } finally {
            exchange.close()
        }
    }

    /** Ответ на запрос диапазона: 206 с Content-Range, без диапазона — файл целиком. */
    private fun sendRange(
        bytes: ByteArray,
        range: String?,
        send: (Int, ByteArray, Map<String, String>) -> Unit
    ) {
        val match = range?.let { Regex("""bytes=(\d+)-(\d*)""").find(it) }
        if (match == null) {
            send(200, bytes, emptyMap())
            return
        }
        val start = match.groupValues[1].toLong()
        val requestedEnd = match.groupValues[2].toLongOrNull() ?: (bytes.size - 1L)
        if (start >= bytes.size) {
            send(416, ByteArray(0), mapOf("Content-Range" to "bytes */${bytes.size}"))
            return
        }
        val end = minOf(requestedEnd, bytes.size - 1L)
        send(206, bytes.copyOfRange(start.toInt(), end.toInt() + 1), mapOf("Content-Range" to "bytes $start-$end/${bytes.size}"))
    }

    private fun requestsTo(path: String): List<Recorded> = requests.filter { it.path == path }

    /** Декодирует источник до конца и возвращает PCM одним массивом. */
    private fun decodeAll(input: MediaInput): ByteArray {
        FfmpegDecoder.open(input).use { decoder -> return decodeAll(decoder) }
    }

    private fun decodeAll(decoder: FfmpegDecoder): ByteArray {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(4096 * decoder.frameBytes)
        while (true) {
            val frames = decoder.decodeInto(chunk, 0, 4096)
            if (frames <= 0) break
            out.write(chunk, 0, frames * decoder.frameBytes)
        }
        return out.toByteArray()
    }

    private fun readExactly(input: MediaInput, count: Int): ByteArray {
        val out = ByteArray(count)
        var done = 0
        while (done < count) {
            val read = input.read(out, done, count - done)
            if (read <= 0) return out.copyOf(done)
            done += read
        }
        return out
    }

    /**
     * Проверяет, что звук после перемотки — точный хвост звука без перемотки (те же отсчёты,
     * что шли бы с начала). Метки времени кадров округляются до микросекунд, поэтому начало
     * хвоста ищется в пределах ±[window] отсчётов.
     */
    private fun assertTailOf(full: ByteArray, tail: ByteArray, frameBytes: Int, window: Int = 64, message: String = ""): Int {
        val fullFrames = full.size / frameBytes
        val tailFrames = tail.size / frameBytes
        for (delta in 0..window) {
            for (sign in intArrayOf(1, -1)) {
                val start = fullFrames - tailFrames + sign * delta
                if (start < 0) continue
                val offset = start * frameBytes
                if (full.size - offset < tail.size) continue
                if (tail.contentEquals(full.copyOfRange(offset, offset + tail.size))) return start
            }
        }
        throw AssertionError("звук после перемотки не совпадает с хвостом исходного: $message")
    }

    // ---- источник HTTP ------------------------------------------------------------------------------------------

    @Test
    fun `http input reads by ranges and seeks to a new request`() {
        val data = ByteArray(300_000) { (it * 7).toByte() }
        serve("data.bin", data)

        HttpMediaInput(url("/range/data.bin")).use { input ->
            assertEquals(300_000L, input.size, "длина узнаётся у сервера")
            assertTrue(input.seekable)
            val all = readExactly(input, data.size)
            assertContentEquals(data, all)
            assertEquals(0, input.read(ByteArray(16), 0, 16), "за концом данных")
        }
        assertEquals(1, requestsTo("/range/data.bin").size, "весь файл читается одним ответом")
        assertEquals("bytes=0-", requestsTo("/range/data.bin").single().range)

        requests.clear()
        HttpMediaInput(url("/range/data.bin")).use { input ->
            assertEquals(250_000L, input.seek(250_000L, MediaInput.SEEK_SET))
            assertContentEquals(data.copyOfRange(250_000, 251_000), readExactly(input, 1_000))

            // небольшой шаг вперёд читается из открытого ответа — без нового обращения к серверу
            assertEquals(251_900L, input.seek(900L, MediaInput.SEEK_CUR))
            assertContentEquals(data.copyOfRange(251_900, 252_000), readExactly(input, 100))

            assertEquals(100L, input.seek(100L, MediaInput.SEEK_SET), "назад")
            assertContentEquals(data.copyOfRange(100, 150), readExactly(input, 50))
            assertEquals(299_000L, input.seek(-1_000L, MediaInput.SEEK_END))
            assertContentEquals(data.copyOfRange(299_000, 300_000), readExactly(input, 5_000))
            assertEquals(-1L, input.seek(300_001L, MediaInput.SEEK_SET), "за концом")
        }
        assertEquals(
            listOf("bytes=250000-", "bytes=100-", "bytes=299000-"),
            requestsTo("/range/data.bin").map { it.range },
            "каждая большая перемотка — запрос с новой позиции, без дочитывания"
        )
    }

    @Test
    fun `server without ranges is read from the start and skipped`() {
        val data = ByteArray(200_000) { (it * 13).toByte() }
        serve("data.bin", data)
        HttpMediaInput(url("/plain/data.bin")).use { input ->
            assertEquals(200_000L, input.size)
            assertContentEquals(data.copyOfRange(0, 100), readExactly(input, 100))
            assertEquals(150_000L, input.seek(150_000L, MediaInput.SEEK_SET))
            assertContentEquals(data.copyOfRange(150_000, 150_200), readExactly(input, 200))
            assertContentEquals(data.copyOfRange(150_200, 150_500), readExactly(input, 300), "позиция после пропуска — на месте")
        }
        assertEquals(
            listOf("bytes=0-", "bytes=150000-", null),
            requestsTo("/plain/data.bin").map { it.range },
            "сервер, не отдавший диапазон, перечитывается с начала уже без запроса диапазона"
        )
    }

    @Test
    fun `request headers of the service reach the server`() {
        serve("data.bin", ByteArray(10_000))
        HttpMediaInput(
            url("/range/data.bin"),
            mapOf(
                "User-Agent" to "ServiceClient/1",
                "Origin" to "https://service.example",
                "Referer" to "https://service.example/",
                "X-Client-Note" to "desktop"
            )
        ).use { readExactly(it, 100) }
        val request = requestsTo("/range/data.bin").single()
        assertEquals("ServiceClient/1", request.header("user-agent"), "User-Agent")
        assertEquals("https://service.example", request.header("origin"), "Origin нельзя заменять на заголовки по умолчанию")
        assertEquals("https://service.example/", request.header("referer"), "Referer")
        assertEquals("desktop", request.header("x-client-note"), "произвольный заголовок")
        assertEquals("identity", request.header("accept-encoding"), "сжатые ответы ломают диапазоны")
    }

    @Test
    fun `close stops a pending request and does not reconnect`() {
        for (path in listOf("/headers", "/stall")) {
            val input = HttpMediaInput(url(path))
            val pool = Executors.newSingleThreadExecutor()
            try {
                val read = pool.submit<Boolean> {
                    try {
                        input.read(ByteArray(8), 0, 8)
                        false
                    } catch (_: IOException) { true }
                }
                val start = System.nanoTime()
                while (requestsTo(path).isEmpty() && System.nanoTime() - start < 3_000_000_000L) Thread.sleep(5)
                if (path == "/stall") Thread.sleep(100)
                input.close()
                assertTrue(read.get(2, java.util.concurrent.TimeUnit.SECONDS))
                assertEquals(1, requestsTo(path).size)
            } finally {
                input.close()
                pool.shutdownNow()
            }
        }
    }

    @Test
    fun `zero read and seek to current position preserve the response`() {
        serve("seek.bin", ByteArray(100) { it.toByte() })
        HttpMediaInput(url("/range/seek.bin")).use { input ->
            assertEquals(0, input.read(ByteArray(0), 0, 0))
            assertEquals(0, requestsTo("/range/seek.bin").size)
            readExactly(input, 20)
            assertEquals(20L, input.seek(0, MediaInput.SEEK_CUR))
            assertContentEquals(byteArrayOf(20, 21), readExactly(input, 2))
            assertEquals(1, requestsTo("/range/seek.bin").size)
        }
    }

    @Test
    fun `expired link is reported without retries`() {
        HttpMediaInput(url("/gone")).use { input ->
            assertFailsWith<HttpMediaInput.ExpiredLinkException>("ссылка больше не действует") { readExactly(input, 10) }
        }
        assertEquals(1, requestsTo("/gone").size)
    }

    @Test
    fun `server that stalls while sending is a read error, not a hang`() {
        val started = System.nanoTime()
        val error = assertFailsWith<SocketTimeoutException> {
            HttpMediaInput(url("/stall"), readTimeoutMs = 300).use { input -> readExactly(input, 10) }
        }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertTrue(elapsedMs < 4_000, "таймаут чтения соблюдён, прошло $elapsedMs мс")
        assertEquals(3, requestsTo("/stall").size, "каждая попытка — новый запрос")
        assertTrue(error.message.orEmpty().contains("300"), error.message)
    }

    @Test
    fun `file over http decodes exactly like the local file`() {
        val mp3 = fixture("audio/tone_cbr.mp3")
        serve("tone.mp3", mp3)
        val local = File(dir, "tone.mp3").apply { writeBytes(mp3) }
        val expected = decodeAll(FileMediaInput(local))
        val overHttp = decodeAll(HttpMediaInput(url("/range/tone.mp3")))
        assertTrue(expected.isNotEmpty())
        assertContentEquals(expected, overHttp, "тот же PCM, что из файла")
    }

    // ---- адрес, открываемый FFmpeg -----------------------------------------------------------------------------

    private fun hlsUrl(fixture: String): String = url("/$fixture/index.m3u8")

    @Test
    fun `hls playlist with ts segments decodes everything with the service headers`() {
        val serviceHeaders = mapOf("User-Agent" to "ServiceHLS/2", "Origin" to "https://soundcloud.example", "Referer" to "https://soundcloud.example/")
        val pcm = FfmpegDecoder.open(UrlMediaInput(hlsUrl("hls"), serviceHeaders)).use { decoder ->
            assertEquals(44_100, decoder.sampleRate)
            assertEquals(2, decoder.channels)
            assertEquals(6_037_188L, decoder.info.durationUs, "длительность — сумма дробных #EXTINF")
            decodeAll(decoder)
        }
        assertEquals(266_240, pcm.size / 8, "260 кадров AAC по 1024 отсчёта")
        val segments = requests.filter { it.path.endsWith(".ts") }.map { it.path }.distinct()
        assertEquals(
            listOf("/hls/seg000.ts", "/hls/seg001.ts", "/hls/seg002.ts", "/hls/seg003.ts"),
            segments,
            "все четыре сегмента прочитаны по одному разу"
        )
        val playlistRequests = requestsTo("/hls/index.m3u8")
        assertTrue(playlistRequests.isNotEmpty(), "плейлист запрошен")
        (playlistRequests + segments.map { path -> requestsTo(path) }.flatten()).forEach { request ->
            assertEquals("ServiceHLS/2", request.header("user-agent"), "User-Agent уходит и в плейлист, и в сегменты")
            assertEquals("https://soundcloud.example", request.header("origin"), "Origin уходит и в плейлист, и в сегменты")
        }
    }

    @Test
    fun `hls with fmp4 segments reads the init section and keeps exact duration`() {
        val pcm = FfmpegDecoder.open(UrlMediaInput(hlsUrl("hls-fmp4"))).use { decoder ->
            assertEquals(48_000, decoder.sampleRate)
            assertEquals(1, decoder.channels)
            assertEquals(9_237_334L, decoder.info.durationUs, "длительность — сумма дробных #EXTINF")
            decodeAll(decoder)
        }
        assertEquals(443_392, pcm.size / 4, "432 кадра AAC по 1024 отсчёта")
        val paths = requests.map { it.path }.distinct()
        assertTrue("/hls-fmp4/init.mp4" in paths, "секция инициализации (#EXT-X-MAP) прочитана")
        assertEquals(4, paths.count { it.endsWith(".m4s") }, "четыре сегмента")
    }

    @Test
    fun `hls seek lands exactly on the target and plays the same samples`() {
        // сегменты MPEG-TS: FFmpeg отматывает к началу сегмента, кадры до цели отбрасываются
        val full = decodeAll(UrlMediaInput(hlsUrl("hls")))
        FfmpegDecoder.open(UrlMediaInput(hlsUrl("hls"))).use { decoder ->
            decoder.seekTo(3_000_000)
            val first = decoder.decodeInto(ByteArray(4096 * decoder.frameBytes), 0, 4096)
            assertTrue(first > 0)
            assertTrue(decoder.chunkStartUs in 2_999_000..3_000_500, "первый кадр на цели: ${decoder.chunkStartUs} мкс")
        }
        val tail = FfmpegDecoder.open(UrlMediaInput(hlsUrl("hls"))).use { decoder ->
            decoder.seekTo(3_000_000)
            decodeAll(decoder)
        }
        assertEquals(133_940L, tail.size / 8L, "остаток от 3 с до конца")
        assertTailOf(full, tail, frameBytes = 8, message = "TS после перемотки на 3 с")
    }

    @Test
    fun `hls seek back during playback starts exactly at the target`() {
        val full = decodeAll(UrlMediaInput(hlsUrl("hls")))
        FfmpegDecoder.open(UrlMediaInput(hlsUrl("hls"))).use { decoder ->
            // пять секунд звука уже сыграны, перемотка — назад: метки времени декодера дальше цели
            val chunk = ByteArray(4096 * decoder.frameBytes)
            var played = 0
            while (played < 220_500) {
                val frames = decoder.decodeInto(chunk, 0, 4096)
                assertTrue(frames > 0)
                played += frames
            }
            decoder.seekTo(3_000_000)
            val first = decoder.decodeInto(chunk, 0, 4096)
            assertTrue(first > 0)
            assertTrue(decoder.chunkStartUs in 2_999_000..3_000_500, "первый кадр на цели: ${decoder.chunkStartUs} мкс")
            val tail = chunk.copyOf(first * decoder.frameBytes) + decodeAll(decoder)
            assertTailOf(full, tail, frameBytes = 8, message = "TS после перемотки назад во время воспроизведения")
        }
    }

    @Test
    fun `hls fmp4 seek lands exactly on the target`() {
        val full = decodeAll(UrlMediaInput(hlsUrl("hls-fmp4")))
        FfmpegDecoder.open(UrlMediaInput(hlsUrl("hls-fmp4"))).use { decoder ->
            decoder.seekTo(4_000_000)
            val first = decoder.decodeInto(ByteArray(4096 * decoder.frameBytes), 0, 4096)
            assertTrue(first > 0)
            assertTrue(decoder.chunkStartUs in 3_999_000..4_000_500, "первый кадр на цели: ${decoder.chunkStartUs} мкс")
        }
        val tail = FfmpegDecoder.open(UrlMediaInput(hlsUrl("hls-fmp4"))).use { decoder ->
            decoder.seekTo(4_000_000)
            decodeAll(decoder)
        }
        assertEquals(251_392L, tail.size / 4L, "остаток от 4 с до конца")
        assertTailOf(full, tail, frameBytes = 4, message = "fMP4 после перемотки на 4 с")
    }

    @Test
    fun `decimal separator of the system locale does not break hls durations`() {
        // локаль с запятой в дробях; если она не установлена в системе — проверка пропускается
        val forced = NumericLocale.binding().setlocale(NumericLocale.numericCategory(), "ru_RU.UTF-8")
        // подпись JUnit: сообщение первым
        assumeTrue("локаль ru_RU.UTF-8 не установлена", forced != null)
        FfmpegDecoder.open(UrlMediaInput(hlsUrl("hls"))).use { decoder ->
            assertEquals(6_037_188L, decoder.info.durationUs, "при запятой в дробях длительность не должна превращаться в 4 с")
        }
    }

    @Test
    fun `unreachable address fails instead of hanging`() {
        val closedPort = ServerSocket(0).use { it.localPort }
        val started = System.nanoTime()
        assertFailsWith<IOException> {
            FfmpegDecoder.open(UrlMediaInput("http://127.0.0.1:$closedPort/index.m3u8")).use { decodeAll(it) }
        }
        assertTrue(System.nanoTime() - started < 20_000_000_000L, "не дольше таймаута обмена")
    }

    @Test
    fun `playlist that is gone is an error, not a silent empty stream`() {
        val error = assertFailsWith<IOException> {
            FfmpegDecoder.open(UrlMediaInput(url("/hls/missing.m3u8"))).use { decodeAll(it) }
        }
        assertEquals(1, requestsTo("/hls/missing.m3u8").size)
    }

    // ---- URI треков сервисов ------------------------------------------------------------------------------------

    @Test
    fun `service tracks resolve into stream inputs`() {
        serve("tone.mp3", fixture("audio/tone_cbr.mp3"))
        StreamingSources.resolver = StreamResolver { uri ->
            when (uri.toString()) {
                "ym://track/7" -> ResolvedStream(url("/range/tone.mp3"), mapOf("User-Agent" to "ServiceYM/3"))
                "sc://hls/9" -> ResolvedStream(url("/hls/index.m3u8"), mapOf("User-Agent" to "ServiceSC/4"), hls = true)
                else -> null
            }
        }
        val yandex = StreamingSources.input(Uri.parse("ym://track/7"))
        assertIs<HttpMediaInput>(yandex, "прямая ссылка читается источником HTTP")
        assertTrue(decodeAll(yandex).isNotEmpty())
        assertEquals("ServiceYM/3", requestsTo("/range/tone.mp3").single().header("user-agent"))

        val hls = StreamingSources.input(Uri.parse("sc://hls/9"))
        assertIs<UrlMediaInput>(hls, "HLS открывает FFmpeg")
        assertTrue(decodeAll(hls).isNotEmpty())

        val local = File(dir, "local.wav").apply { writeBytes(fixture("audio/tone_s16.wav")) }
        assertIs<FileMediaInput>(StreamingSources.input(Uri.fromFile(local)), "локальный файл остаётся файлом")

        val error = assertFailsWith<IOException> { StreamingSources.input(Uri.parse("yt://track/none")) }
        assertTrue(error.message.orEmpty().contains("не выдал ссылку"), error.message)
    }

    @Test
    fun `soundcloud streams carry the headers of the android player`() {
        // заголовки SoundCloud — те, с которыми источник плеера Android читает и progressive-ссылку, и сегменты HLS
        assertEquals(
            mapOf("User-Agent" to com.myplayer.app.SoundCloudApi.DESKTOP_UA, "Origin" to "https://soundcloud.com", "Referer" to "https://soundcloud.com/"),
            SOUNDCLOUD_HEADERS
        )
        serve("tone.mp3", fixture("audio/tone_cbr.mp3"))
        StreamingSources.resolver = StreamResolver { uri -> if (uri.scheme == "sc") ResolvedStream(url("/range/tone.mp3"), SOUNDCLOUD_HEADERS) else null }
        decodeAll(StreamingSources.input(Uri.parse("sc://prog/5")))
        val request = requestsTo("/range/tone.mp3").single()
        assertEquals("https://soundcloud.com", request.header("origin"))
        assertEquals("https://soundcloud.com/", request.header("referer"))
        assertEquals(com.myplayer.app.SoundCloudApi.DESKTOP_UA, request.header("user-agent"))
    }

    @Test
    fun `direct http flac track from messenger opens and decodes via HttpMediaInput`() {
        serve("chat_track.flac", fixture("audio/tone16.flac"))
        val uri = Uri.parse(url("/range/chat_track.flac"))
        val input = StreamingSources.input(uri)
        assertIs<HttpMediaInput>(input, "прямая HTTP-ссылка трека из чата должна открываться через HttpMediaInput")
        val decoded = decodeAll(input)
        assertTrue(decoded.isNotEmpty(), "FLAC-трек из чата должен декодироваться без ошибок")
        assertTrue(requestsTo("/range/chat_track.flac").isNotEmpty())
    }

    @Test
    fun `only service schemes are streams`() {
        listOf("ym://track/1", "sc://prog/2", "sc://hls/3", "yt://track/4").forEach { assertTrue(StreamingSources.isStream(Uri.parse(it)), it) }
        listOf("file:///a.mp3", "content://media/external/audio/media/5", "/music/a.mp3").forEach {
            assertFalse(StreamingSources.isStream(Uri.parse(it)), it)
        }
    }
}
