package com.myplayer.app.audio

import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CancellationException
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.TimeUnit

/**
 * Источник байтов по HTTP(S) — прямая ссылка стримингового сервиса (Яндекс Музыка, SoundCloud,
 * YouTube). Читает последовательными запросами диапазонов; при перемотке открывает запрос
 * с новой позиции, поэтому любая перемотка доступна сразу. [headers] — заголовки, которых
 * требует сервис (User-Agent, Origin, Referer): уходят на сервер как есть. Обрыв связи
 * повторяется с текущей позиции; молчание сервера дольше [readTimeoutMs] — ошибка чтения.
 *
 * Длина источника известна, когда сервер отвечает на диапазон кодом 206 с Content-Range.
 */
class HttpMediaInput(
    private val url: String,
    private val headers: Map<String, String> = emptyMap(),
    private val connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
    private val readTimeoutMs: Int = READ_TIMEOUT_MS
) : MediaInput {
    @Volatile private var body: InputStream? = null
    @Volatile private var connecting: CompletableFuture<HttpResponse<InputStream>>? = null
    private var position = 0L
    private var knownSize = -1L

    /** Байт, оставшихся в текущем ответе; -1 — длина ответа неизвестна. */
    private var remaining = -1L

    /** Сервер отвечает на запрос диапазона кодом 206. */
    private var ranges = true
    @Volatile private var closed = false

    /** Длина источника; пока ни одного ответа не было, спрашивается у сервера (запрос с текущей позиции). */
    override val size: Long
        get() {
            if (knownSize < 0 && body == null && !closed) runCatching { openAt(position) }
            return knownSize
        }

    override val seekable: Boolean get() = size >= 0

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (closed) throw IOException("Источник закрыт")
        if (length == 0) return 0
        var attempt = 0
        while (true) {
            if (closed) throw IOException("Источник закрыт")
            if (knownSize in 0..position) return 0
            try {
                val current = body ?: openAt(position) ?: return 0
                val count = current.read(buffer, offset, length)
                if (count > 0) {
                    position += count
                    if (remaining > 0) remaining -= count
                    return count
                }
                // ответ дочитан; у потока без объявленной длины это конец данных
                if (knownSize < 0) return 0
                if (remaining != 0L) throw IOException("Сервер преждевременно завершил ответ")
                closeResponse()
            } catch (e: IOException) {
                if (closed || Thread.currentThread().isInterrupted || e is ExpiredLinkException) throw e
                // обрыв связи или оборванный ответ: читаем дальше с текущей позиции, пока не исчерпаны попытки
                closeResponse()
                if (++attempt >= MAX_RETRIES) throw e
            }
        }
    }

    override fun seek(offset: Long, whence: Int): Long {
        if (closed) return -1
        val target = when (whence) {
            MediaInput.SEEK_SET -> offset
            MediaInput.SEEK_CUR -> position + offset
            MediaInput.SEEK_END -> if (knownSize < 0) return -1 else knownSize + offset
            else -> return -1
        }
        if (target < 0 || (knownSize >= 0 && target > knownSize)) return -1
        if (target == position) return position
        val ahead = target - position
        val current = body
        val withinResponse = current != null && ahead > 0 && (remaining < 0 || ahead <= remaining) &&
            (!ranges || ahead <= RESYNC_BYTES)
        if (withinResponse) {
            // небольшой шаг вперёд по уже открытому ответу — дочитываем без нового запроса
            return try {
                skipFully(current, ahead)
                position
            } catch (e: IOException) {
                closeResponse()
                -1
            }
        }
        closeResponse()
        position = target
        return position
    }

    override fun close() {
        closed = true
        connecting?.cancel(true)
        closeResponse()
    }

    /** Открывает ответ с позиции [start]; null, если позиция за концом данных. */
    private fun openAt(start: Long): InputStream? {
        if (knownSize in 0..start) return null
        val request = try {
            HttpRequest.newBuilder(URI(url))
                // срок на подключение, обмен запросом и получение заголовков ответа
                .timeout(Duration.ofMillis((connectTimeoutMs + readTimeoutMs).toLong()))
                .GET()
                .apply {
                    // сжатый ответ ломает диапазоны: просим байты как есть
                    header("Accept-Encoding", "identity")
                    headers.forEach { (name, value) -> header(name, value) }
                    if (ranges) header("Range", "bytes=$start-")
                }
                .build()
        } catch (e: IllegalArgumentException) {
            throw IOException("Некорректный запрос к $url: ${e.message}", e)
        }
        if (closed) throw IOException("Источник закрыт")
        val pending = client(connectTimeoutMs).sendAsync(request, HttpResponse.BodyHandlers.ofInputStream())
        connecting = pending
        if (closed) pending.cancel(true)
        val response = try {
            pending.get()
        } catch (e: CancellationException) {
            throw InterruptedIOException("Запрос остановлен")
        } catch (e: ExecutionException) {
            throw (e.cause as? IOException) ?: IOException("Ошибка сетевого запроса", e.cause)
        } catch (e: InterruptedException) {
            if (!pending.cancel(true)) pending.thenAccept { runCatching { it.body().close() } }
            Thread.currentThread().interrupt()
            throw InterruptedIOException("Ожидание ответа прервано")
        } finally {
            connecting = null
        }
        val code = response.statusCode()
        if (code != HTTP_PARTIAL && code !in 200..299) {
            // тело не будет читаться: его закрывают, иначе соединение занято до таймаута
            runCatching { response.body()?.close() }
            if (code == 404 || code == 410) throw ExpiredLinkException("Ссылка на поток больше не действует (HTTP $code)")
            throw IOException("Сервер не отдал поток (HTTP $code)")
        }
        val stream = TimedBody(response.body() ?: InputStream.nullInputStream(), readTimeoutMs.toLong())
        if (code == HTTP_PARTIAL) {
            val range = response.headers().firstValue("Content-Range").orElse(null)?.let { CONTENT_RANGE.find(it) }
            val total = range?.groupValues?.get(3)?.takeIf { it != "*" }?.toLongOrNull() ?: -1L
            if (total >= 0) knownSize = total
            val end = range?.groupValues?.get(2)?.toLongOrNull() ?: -1L
            remaining = if (end >= start) end - start + 1 else response.headers().firstValueAsLong("Content-Length").orElse(-1L)
        } else {
            remaining = response.headers().firstValueAsLong("Content-Length").orElse(-1L)
            if (knownSize < 0) knownSize = remaining
            if (start > 0) {
                // сервер игнорирует диапазоны: читаем с начала и пропускаем начало
                runCatching { stream.close() }
                ranges = false
                val fromStart = openAt(0) ?: return null
                skipFully(fromStart, start)
                position = start
                return fromStart
            }
        }
        body = stream
        if (closed) {
            closeResponse()
            throw IOException("Источник закрыт")
        }
        return stream
    }

    private fun closeResponse() {
        body?.let { runCatching { it.close() } }
        body = null
        remaining = -1L
    }

    private fun skipFully(source: InputStream, count: Long) {
        var left = count
        val scratch = SKIP_BUFFER
        while (left > 0) {
            val skipped = source.read(scratch, 0, (minOf(left, scratch.size.toLong())).toInt())
            if (skipped < 0) throw IOException("Поток закончился раньше перемотки")
            position += skipped
            if (remaining > 0) remaining -= skipped
            left -= skipped
        }
    }

    /** Ссылка истекла (404/410): повторять запрос бессмысленно — сервис должен выдать новую. */
    class ExpiredLinkException(message: String) : IOException(message)

    private companion object {
        /** Таймауты — как у источников плеера Android. */
        const val CONNECT_TIMEOUT_MS = 12_000
        const val READ_TIMEOUT_MS = 18_000
        const val MAX_RETRIES = 3

        /** Код 206 Partial Content — ответ на запрос диапазона. */
        const val HTTP_PARTIAL = 206

        /**
         * Шаг вперёд не больше этого читается из уже открытого ответа; больший — новым запросом
         * с нужной позиции: одно обращение к серверу быстрее дочитывания далёкого куска.
         */
        const val RESYNC_BYTES = 64L * 1024

        val CONTENT_RANGE = Regex("""bytes (\d+)-(\d+)/(\d+|\*)""")
        val SKIP_BUFFER = ByteArray(64 * 1024)

        /** Клиенты по таймауту подключения: у клиента свой пул соединений и потоки, поэтому один на все источники. */
        val clients = ConcurrentHashMap<Int, HttpClient>()

        /** Один таймер вместо переключения потока при каждом чтении FFmpeg. */
        val timeouts = ScheduledThreadPoolExecutor(1) { task ->
            Thread(task, "baka-http-timeout").apply { isDaemon = true }
        }.apply { removeOnCancelPolicy = true }

        fun client(connectTimeoutMs: Int): HttpClient = clients.getOrPut(connectTimeoutMs) {
            HttpClient.newBuilder()
                // перенаправления следуются и при смене протокола, как у источников Android
                .followRedirects(HttpClient.Redirect.ALWAYS)
                // как у Android-плеера (HttpURLConnection): без согласования HTTP/2 через Upgrade
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofMillis(connectTimeoutMs.toLong()))
                .build()
        }
    }

    /**
     * Тело ответа с таймаутом чтения: HttpClient ограничивает только время до заголовков,
     * а тело отдаёт без срока. Чтение идёт в потоке декодера. Если ответ не пришёл за
     * [timeoutMs], тело закрывается — соединение освобождается, а читатель получает ошибку.
     */
    private class TimedBody(private val stream: InputStream, private val timeoutMs: Long) : InputStream() {
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            val done = AtomicBoolean()
            val timeout = timeouts.schedule({
                if (done.compareAndSet(false, true)) runCatching { stream.close() }
            }, timeoutMs, TimeUnit.MILLISECONDS)
            try {
                return stream.read(buffer, offset, length)
            } finally {
                val timedOut = !done.compareAndSet(false, true)
                timeout.cancel(false)
                if (timedOut) throw SocketTimeoutException("Сервер не отдаёт данные ${timeoutMs} мс")
            }
        }

        override fun read(): Int {
            val one = ByteArray(1)
            val count = read(one, 0, 1)
            return if (count <= 0) -1 else one[0].toInt() and 0xFF
        }

        override fun close() = stream.close()
    }
}

/**
 * Адрес, который открывает сам FFmpeg: HLS-плейлист, где демуксер читает и плейлист, и сегменты.
 * Байты через [MediaInput] не идут — методы чтения и перемотки не вызываются.
 */
class UrlMediaInput(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val userAgent: String? = null,
    val timeoutMs: Int = 15_000
) : MediaInput {
    override val size: Long get() = -1
    override val seekable: Boolean get() = true

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        throw UnsupportedOperationException("UrlMediaInput читается самим FFmpeg")

    override fun seek(offset: Long, whence: Int): Long =
        throw UnsupportedOperationException("UrlMediaInput читается самим FFmpeg")

    override fun close() = Unit
}
