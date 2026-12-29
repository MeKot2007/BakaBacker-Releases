package com.myplayer.app.streaming

import android.net.Uri
import android.util.Log
import com.myplayer.app.YouTubeMusicApi
import com.myplayer.app.YouTubeResolvedAudio
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.nio.file.Files
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Резолвер ссылки на аудио YouTube через страницу самого сервиса в скрытом системном браузере
 * (Chrome, Chromium, Edge, Brave, Opera — всё на Chromium) — тот же приём, что скрытый WebView
 * на Android. Страница YouTube загружается с сессией аккаунта и отключённым MediaSource, чтобы
 * плеер запросил прямой поток `googlevideo.com`, а не SABR; запрос перехватывается по протоколу
 * отладки (CDP), и страница его не скачивает.
 *
 * Команды идут в страницу напрямую по её адресу отладки (как это делает DevTools). Браузер
 * запускается без окна (`--headless`), без звука и с одноразовым профилем: профиль пользователя,
 * его cookie и история не читаются и не меняются. Путь к браузеру можно задать переменной
 * окружения BAKA_PAGE_BROWSER.
 *
 * Не всякий браузер на Chromium обслуживает отладку страниц в скрытом режиме (Vivaldi, например,
 * держит вкладки внутри собственного интерфейса и на команды странице не отвечает): такой браузер
 * распознаётся за несколько секунд и до [SILEN_RETRY_MS] больше не запускается.
 */
internal object HeadlessPageResolver {

    /** Чем закончился последний запуск резолвера — для диагностики и проверок. */
    enum class Outcome { OK, NO_BROWSER, PAGE_SILENT, NO_LINK, BROWSER_FAILED }

    @Volatile
    var lastOutcome: Outcome? = null
        private set

    /** Момент (мс), до которого браузер не запускается: он не отвечает на команды странице. */
    @Volatile
    private var silentUntilMs = 0L

    /** Ссылка на аудио либо null (браузера нет, страница не дала поток, истекло время). */
    fun resolve(videoId: String, targetUrl: String, disableMse: Boolean, timeoutSec: Long): YouTubeResolvedAudio? {
        val started = System.nanoTime()
        val executable = findBrowser() ?: run {
            Log.w(TAG, "Браузер на Chromium не найден: резолвер через страницу недоступен")
            return null.also { lastOutcome = Outcome.NO_BROWSER }
        }
        if (System.currentTimeMillis() < silentUntilMs) return null.also { lastOutcome = Outcome.PAGE_SILENT }
        val profile = try {
            Files.createTempDirectory("baka-page-resolver-").toFile()
        } catch (e: IOException) {
            return null.also { lastOutcome = Outcome.BROWSER_FAILED }
        }
        var browser: Process? = null
        var cdp: CdpClient? = null
        try {
            browser = ProcessBuilder(
                executable,
                "--headless=new",
                "--remote-debugging-port=0",
                "--user-data-dir=${profile.absolutePath}",
                "--no-first-run",
                "--no-default-browser-check",
                "--disable-gpu",
                "--mute-audio",
                "--autoplay-policy=no-user-gesture-required",
                "--disable-extensions",
                "--disable-sync",
                "--window-size=640,360",
                "about:blank"
            ).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()

            // порт отладки браузер выбирает сам и пишет в файл профиля
            val portFile = File(profile, "DevToolsActivePort")
            if (!awaitSeconds(10L) { portFile.isFile && portFile.length() > 0 }) throw PageSilentException("браузер не открыл порт отладки")
            val port = portFile.useLines { lines -> lines.firstOrNull() }?.trim()?.toIntOrNull()
                ?: throw PageSilentException("порт отладки не прочитан")
            val pages = JSONArray(
                HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/json/list")).timeout(Duration.ofSeconds(5)).GET().build(),
                    HttpResponse.BodyHandlers.ofString()
                ).body()
            )
            val pageSocket = (0 until pages.length()).map(pages::getJSONObject)
                .firstOrNull { it.optString("type") == "page" }?.optString("webSocketDebuggerUrl")
                ?.takeIf { it.isNotBlank() } ?: throw PageSilentException("у браузера нет страницы для отладки")
            cdp = CdpClient(URI.create(pageSocket))
            val leftSeconds = timeoutSec - (System.nanoTime() - started) / 1_000_000_000
            if (leftSeconds <= 0) return null.also { lastOutcome = Outcome.NO_LINK }
            val audio = PageSession(cdp, targetUrl, disableMse, leftSeconds).run()
            lastOutcome = if (audio != null) Outcome.OK else Outcome.NO_LINK
            return audio
        } catch (t: PageSilentException) {
            // браузер есть, но отладка страниц в скрытом режиме не работает: этот браузер не годится
            silentUntilMs = System.currentTimeMillis() + SILEN_RETRY_MS
            lastOutcome = Outcome.PAGE_SILENT
            Log.w(TAG, "Браузер не обслуживает отладку страниц в скрытом режиме ($executable): ${t.message}")
            return null
        } catch (t: Throwable) {
            if (t is InterruptedException) Thread.currentThread().interrupt()
            lastOutcome = Outcome.BROWSER_FAILED
            Log.w(TAG, "Резолвер через страницу не удался: ${t.message}")
            return null
        } finally {
            runCatching { cdp?.close() }
            browser?.let { process ->
                process.destroy()
                if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly()
            }
            profile.deleteRecursively()
        }
    }

    private const val TAG = "HeadlessPage"

    /** Повторно запускать браузер, не отвечающий на команды странице, не чаще, чем раз в 10 минут. */
    private const val SILEN_RETRY_MS = 10L * 60_000L

    /** Время на команды настройки страницы: браузер, который не отвечает, определяется быстро. */
    private const val SETUP_TIMEOUT_SEC = 5L

    private fun awaitSeconds(timeoutSec: Long, condition: () -> Boolean): Boolean {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSec)
        while (System.nanoTime() < deadline) {
            if (condition()) return true
            try {
                Thread.sleep(50L)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }
        return condition()
    }

    /** Пути и имена браузеров на Chromium; переменная BAKA_PAGE_BROWSER имеет приоритет. */
    private val linuxBrowsers = listOf(
        "/usr/lib/chromium/chromium", "chromium", "chromium-browser", "google-chrome", "google-chrome-stable",
        "brave-browser", "brave", "microsoft-edge", "microsoft-edge-stable", "vivaldi-stable", "vivaldi", "opera"
    )
    private val windowsBrowsers = listOf(
        "%ProgramFiles%\\Google\\Chrome\\Application\\chrome.exe",
        "%ProgramFiles(x86)%\\Google\\Chrome\\Application\\chrome.exe",
        "%LOCALAPPDATA%\\Google\\Chrome\\Application\\chrome.exe",
        "%ProgramFiles(x86)%\\Microsoft\\Edge\\Application\\msedge.exe",
        "%ProgramFiles%\\Microsoft\\Edge\\Application\\msedge.exe",
        "%ProgramFiles%\\BraveSoftware\\Brave-Browser\\Application\\brave.exe",
        "%ProgramFiles(x86)%\\BraveSoftware\\Brave-Browser\\Application\\brave.exe",
        "%LOCALAPPDATA%\\Vivaldi\\Application\\vivaldi.exe",
        "%ProgramFiles%\\Vivaldi\\Application\\vivaldi.exe",
        "%LOCALAPPDATA%\\Programs\\Opera\\opera.exe",
        "%ProgramFiles%\\Opera\\opera.exe"
    )

    internal fun findBrowser(): String? {
        System.getenv("BAKA_PAGE_BROWSER")?.takeIf { it.isNotBlank() && File(it).isFile }?.let { return it }
        if (System.getProperty("os.name", "").startsWith("Windows")) {
            return windowsBrowsers.firstOrNull { File(expandWindowsPath(it)).isFile }?.let { expandWindowsPath(it) }
        }
        val pathDirs = (System.getenv("PATH") ?: "").split(File.pathSeparator).filter { it.isNotBlank() }
        return linuxBrowsers.firstOrNull { candidate ->
            if (candidate.startsWith("/")) File(candidate).canExecute()
            else pathDirs.any { dir -> File(dir, candidate).canExecute() }
        }?.let { candidate ->
            if (candidate.startsWith("/")) candidate
            else File(pathDirs.first { dir -> File(dir, candidate).canExecute() }, candidate).absolutePath
        }
    }

    private fun expandWindowsPath(template: String): String {
        var result = template
        for ((key, value) in System.getenv()) {
            result = result.replace("%$key%", value)
        }
        return result
    }

    // ---- страница ----------------------------------------------------------------------------------------------

    /** Аудиопотоки и прогрессивный MP4 (itag 18) — как в резолвере Android. */
    private val audioItags = setOf("140", "141", "249", "250", "251", "233", "234", "256", "258")

    /** Статике страницы проходить не нужно: она только замедляет запуск плеера. */
    private val blockedPatterns = listOf("*.jpg", "*.jpeg", "*.png", "*.webp", "*.woff2", "*.svg")

    private const val DISABLE_MSE_SCRIPT = "(function(){try{" +
        "Object.defineProperty(window,'MediaSource',{value:undefined,configurable:true});" +
        "Object.defineProperty(window,'ManagedMediaSource',{value:undefined,configurable:true});" +
        "}catch(e){}})();"

    private const val START_PLAYBACK_SCRIPT = "(function(){try{" +
        "var v=document.querySelector('video')||document.querySelector('audio');" +
        "if(v){v.muted=true;v.volume=0;v.play().catch(function(){});}" +
        "var btn=document.querySelector('button[aria-label*=\"Play\"],button[aria-label*=\"Воспроизвести\"],.play-pause-button,.ytp-large-play-button');" +
        "if(btn&&(!v||v.paused)){btn.click();}" +
        "}catch(e){}})();"

    private const val CURRENT_SRC_SCRIPT = "(function(){var v=document.querySelector('video')||document.querySelector('audio');" +
        "return v?(v.currentSrc||v.src||''):'';})()"

    private class PageSession(
        private val cdp: CdpClient,
        private val targetUrl: String,
        private val disableMse: Boolean,
        private val timeoutSec: Long
    ) {
        private val result = AtomicReference<YouTubeResolvedAudio?>(null)
        private val done = CountDownLatch(1)
        private val mobile = targetUrl.contains("m.youtube.com")
        private val originHeader = if (mobile) "https://m.youtube.com" else YouTubeMusicApi.MUSIC_URL
        private var effectiveUa = ""
        private var commandTimeoutSec = SETUP_TIMEOUT_SEC

        fun run(): YouTubeResolvedAudio? {
            effectiveUa = if (mobile) YouTubeMusicApi.MOBILE_CHROME_UA else browserUserAgent()
            cdp.onEvent { method, params -> onEvent(method, params) }

            command("Network.enable")
            injectCookies()
            command("Network.setBlockedURLs", JSONObject().put("urls", JSONArray(blockedPatterns)))
            if (mobile) command("Emulation.setUserAgentOverride", JSONObject().put("userAgent", effectiveUa))
            if (disableMse) command("Page.addScriptToEvaluateOnNewDocument", JSONObject().put("source", DISABLE_MSE_SCRIPT))
            command("Page.enable")
            command(
                "Fetch.enable",
                JSONObject().put(
                    "patterns",
                    JSONArray().put(JSONObject().put("urlPattern", "*googlevideo.com/videoplayback*").put("requestStage", "Request"))
                )
            )
            command("Page.navigate", JSONObject().put("url", targetUrl))
            commandTimeoutSec = 30L
            try {
                done.await(timeoutSec, TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            runCatching { command("Fetch.disable") }
            return result.get()
        }

        private fun browserUserAgent(): String =
            runCatching { command("Browser.getVersion").getJSONObject("result").getString("userAgent") }.getOrDefault("")

        /** Сессия аккаунта приложения — те же cookie, что видит встроенный браузер Android. */
        private fun injectCookies() {
            val header = YouTubeMusicApi.pageCookiesHeader() ?: return
            for (part in header.split(';')) {
                val eq = part.indexOf('=')
                if (eq <= 0) continue
                val name = part.substring(0, eq).trim()
                val value = part.substring(eq + 1).trim()
                if (name.isEmpty() || value.isEmpty()) continue
                val cookie = JSONObject().put("name", name).put("value", value).put("secure", true)
                if (name.startsWith("__Host-")) {
                    // __Host- не может иметь атрибут Domain: адрес вместо него задаёт хост
                    cookie.put("url", "https://www.youtube.com/")
                } else {
                    cookie.put("domain", ".youtube.com").put("path", "/")
                }
                runCatching { command("Network.setCookie", cookie) }
            }
        }

        private fun onEvent(method: String, params: JSONObject) {
            when (method) {
                "Fetch.requestPaused" -> onRequestPaused(params)
                "Page.loadEventFired" -> onPageLoaded()
            }
        }

        private fun onRequestPaused(params: JSONObject) {
            val request = params.optJSONObject("request") ?: return
            val uri = Uri.parse(request.optString("url"))
            val host = uri.host?.lowercase().orEmpty()
            val path = uri.path?.lowercase().orEmpty()
            if (!host.endsWith("googlevideo.com") || !path.contains("videoplayback")) return
            val full = uri.toString()
            val mime = runCatching { uri.getQueryParameter("mime") }.getOrNull().orEmpty().lowercase()
            val itag = runCatching { uri.getQueryParameter("itag") }.getOrNull().orEmpty()
            val isAudioItag = itag in audioItags
            val isProgressiveMp4 = itag == "18" || mime.startsWith("video/mp4")
            val isSabr = full.contains("sabr=1") || full.contains("ump=1")
            // страница не должна качать поток: ссылка уже у нас
            runCatching {
                command("Fetch.failRequest", JSONObject().put("requestId", params.optString("requestId")).put("errorReason", "Aborted"))
            }
            if (isSabr || !(mime.startsWith("audio/") || isAudioItag || isProgressiveMp4)) return
            val label = when {
                itag == "141" -> "HQ 256 kbps • YT Music"
                mime.contains("opus") || mime.contains("webm") || itag == "251" -> "OPUS • YT Music"
                isProgressiveMp4 && !isAudioItag -> "AAC • YT Music"
                else -> "AAC • YT Music"
            }
            val requestUa = request.optJSONObject("headers")?.optString("User-Agent")?.takeIf { it.isNotBlank() }
            finish(
                YouTubeResolvedAudio(
                    url = YouTubeMusicApi.cleanGooglevideoAudioUrl(uri),
                    userAgent = requestUa ?: effectiveUa,
                    qualityLabel = label,
                    extraHeaders = mapOf("Origin" to originHeader, "Referer" to "$originHeader/")
                )
            )
        }

        /** Плеер страницы запускается без звука; чуть позже у элемента читается прямая ссылка. */
        private fun onPageLoaded() {
            runCatching { command("Runtime.evaluate", JSONObject().put("expression", START_PLAYBACK_SCRIPT)) }
            scheduler.schedule(
                {
                    if (result.get() != null) return@schedule
                    runCatching {
                        val raw = command(
                            "Runtime.evaluate",
                            JSONObject().put("expression", CURRENT_SRC_SCRIPT).put("returnByValue", true)
                        ).getJSONObject("result").optString("value")
                        val source = raw.trim().replace("\\u0026", "&")
                        if (source.startsWith("https://") && source.contains("googlevideo.com") && !source.contains("sabr=1")) {
                            finish(
                                YouTubeResolvedAudio(
                                    url = YouTubeMusicApi.cleanGooglevideoAudioUrl(Uri.parse(source)),
                                    userAgent = effectiveUa,
                                    qualityLabel = "AAC • YT Music",
                                    extraHeaders = mapOf("Origin" to originHeader, "Referer" to "$originHeader/")
                                )
                            )
                        }
                    }
                },
                2_200L,
                TimeUnit.MILLISECONDS
            )
        }

        private fun finish(audio: YouTubeResolvedAudio) {
            if (result.compareAndSet(null, audio)) done.countDown()
        }

        private fun command(method: String, params: JSONObject = JSONObject()): JSONObject =
            cdp.send(method, params, timeoutSec = commandTimeoutSec)
    }

    private val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "BakaPageResolver").apply { isDaemon = true }
    }

    /** Браузер принял соединение, но команда странице не выполняется. */
    private class PageSilentException(message: String) : IOException(message)

    // ---- клиент протокола отладки ------------------------------------------------------------------------------

    /** Минимальный клиент CDP: команды с идентификатором и события. */
    private class CdpClient(uri: URI) : AutoCloseable {
        private val nextId = AtomicLong()
        private val pending = ConcurrentHashMap<Long, CompletableFuture<JSONObject>>()
        private val listeners = CopyOnWriteArrayList<(method: String, params: JSONObject) -> Unit>()
        private val fragments = StringBuilder()
        private val socket: WebSocket = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build()
            .newWebSocketBuilder()
            .buildAsync(
                uri,
                object : WebSocket.Listener {
                    override fun onOpen(webSocket: WebSocket) {
                        webSocket.request(1)
                    }

                    override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletableFuture<*>? {
                        val message = synchronized(fragments) {
                            fragments.append(data)
                            if (!last) null else fragments.toString().also { fragments.setLength(0) }
                        }
                        if (message != null) receive(JSONObject(message))
                        webSocket.request(1)
                        return null
                    }

                    override fun onError(webSocket: WebSocket, error: Throwable) {
                        failPending(error)
                    }

                    override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String): CompletableFuture<*>? {
                        failPending(IOException("Соединение с браузером закрыто: $statusCode"))
                        return null
                    }
                }
            ).get(15, TimeUnit.SECONDS)

        fun send(method: String, params: JSONObject = JSONObject(), timeoutSec: Long = 30L): JSONObject {
            val id = nextId.incrementAndGet()
            val future = CompletableFuture<JSONObject>()
            pending[id] = future
            socket.sendText(JSONObject().put("id", id).put("method", method).put("params", params).toString(), true)
            val reply = try {
                future.get(timeoutSec, TimeUnit.SECONDS)
            } catch (e: TimeoutException) {
                pending.remove(id)
                throw PageSilentException("$method без ответа ${timeoutSec} с")
            } catch (e: Exception) {
                pending.remove(id)
                throw IOException("CDP $method: ${e.message}", e)
            }
            reply.optJSONObject("error")?.let { throw IOException("CDP $method: ${it.optString("message")}") }
            return reply
        }

        fun onEvent(listener: (method: String, params: JSONObject) -> Unit) {
            listeners += listener
        }

        private fun receive(message: JSONObject) {
            val id = message.optLong("id", -1L)
            if (id >= 0) {
                pending.remove(id)?.complete(message)
                return
            }
            val method = message.optString("method")
            val params = message.optJSONObject("params") ?: JSONObject()
            listeners.forEach { runCatching { it(method, params) } }
        }

        private fun failPending(error: Throwable) {
            pending.values.forEach { it.completeExceptionally(error) }
            pending.clear()
        }

        override fun close() {
            runCatching { socket.sendClose(WebSocket.NORMAL_CLOSURE, "done") }
            runCatching { socket.abort() }
        }
    }
}
