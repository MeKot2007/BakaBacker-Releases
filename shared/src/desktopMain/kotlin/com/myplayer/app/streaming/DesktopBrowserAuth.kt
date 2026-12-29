package com.myplayer.app.streaming

import android.util.Log
import com.myplayer.app.SOUNDCLOUD_SIGNIN_URL
import com.myplayer.app.YANDEX_OAUTH_AUTHORIZE_URL
import com.myplayer.app.YOUTUBE_MUSIC_SIGNIN_URL
import com.myplayer.app.YouTubeMusicApi
import com.myplayer.app.compat.AndroidCompatEnv
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.URI
import java.net.URLDecoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.time.Duration
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

internal enum class BrowserAuthService(
    val id: String,
    val title: String,
    val startUrl: String
) {
    YANDEX("yandex", "Яндекс Музыка", YANDEX_OAUTH_AUTHORIZE_URL),
    SOUNDCLOUD("soundcloud", "SoundCloud", SOUNDCLOUD_SIGNIN_URL),
    YOUTUBE("youtube", "YouTube Music", YOUTUBE_MUSIC_SIGNIN_URL)
}

internal enum class AuthCredentialCheck {
    VALID,
    EXPIRED,
    SKIP_VALIDATION
}

internal sealed interface BrowserAuthOutcome {
    data class Captured(val credential: String) : BrowserAuthOutcome
    data object Cancelled : BrowserAuthOutcome
    data object TimedOut : BrowserAuthOutcome
    data object NoBrowser : BrowserAuthOutcome
    data class Failed(val message: String) : BrowserAuthOutcome
}

internal data class BrowserCookie(
    val name: String,
    val value: String,
    val domain: String,
    val path: String = "/"
)

internal enum class ExternalBrowserKind { CHROMIUM, FIREFOX }

internal data class ExternalBrowserCandidate(
    val kind: ExternalBrowserKind,
    val path: String,
    val displayName: String
)

/**
 * Автоматический вход в Яндекс Музыку, SoundCloud и YouTube Music на Desktop (Windows и Linux).
 *
 * Поддерживает три движка с изолированными профилями внутри каталога данных Baka Backer
 * (личный профиль браузера пользователя никогда не читается и не изменяется):
 * 1. Windows WebView2 (`BakaBacker.Auth.exe`) — встроенное окно с иконкой Baka Backer;
 * 2. Chromium CDP (Chrome, Edge, Brave, Chromium, Opera, Vivaldi) — окно `--app=<url>`;
 * 3. Firefox WebDriver BiDi (Firefox 129+) — изолированный профиль с автозахватом токена и cookie.
 */
internal object DesktopBrowserAuth {
    private const val TAG = "DesktopBrowserAuth"
    private const val DEFAULT_TIMEOUT_MS = 5 * 60_000L
    private const val PORT_WAIT_MS = 14_000L
    private const val POLL_INTERVAL_MS = 450L
    private const val RESET_MARKER = ".reset-pending"

    private val VALID_CLIENT_ID_REGEX = Regex("""^[a-zA-Z0-9]{20,48}$""")
    private val activeHandles = ConcurrentHashMap<BrowserAuthService, Process>()
    private val activeClosers = ConcurrentHashMap<BrowserAuthService, () -> Unit>()

    @Volatile
    private var shutdownHookRegistered = false

    private val windowsChromiumCandidates = listOf(
        "%ProgramFiles%\\Google\\Chrome\\Application\\chrome.exe" to "Chrome",
        "%ProgramFiles(x86)%\\Google\\Chrome\\Application\\chrome.exe" to "Chrome",
        "%LOCALAPPDATA%\\Google\\Chrome\\Application\\chrome.exe" to "Chrome",
        "%ProgramFiles%\\BraveSoftware\\Brave-Browser\\Application\\brave.exe" to "Brave",
        "%ProgramFiles(x86)%\\BraveSoftware\\Brave-Browser\\Application\\brave.exe" to "Brave",
        "%ProgramFiles(x86)%\\Microsoft\\Edge\\Application\\msedge.exe" to "Edge",
        "%ProgramFiles%\\Microsoft\\Edge\\Application\\msedge.exe" to "Edge",
        "%LOCALAPPDATA%\\Microsoft\\Edge\\Application\\msedge.exe" to "Edge",
        "%LOCALAPPDATA%\\Programs\\Opera\\opera.exe" to "Opera",
        "%ProgramFiles%\\Opera\\opera.exe" to "Opera",
        "%LOCALAPPDATA%\\Vivaldi\\Application\\vivaldi.exe" to "Vivaldi",
        "%ProgramFiles%\\Vivaldi\\Application\\vivaldi.exe" to "Vivaldi"
    )

    private val linuxChromiumCandidates = listOf(
        "google-chrome-stable" to "Chrome",
        "google-chrome" to "Chrome",
        "chromium" to "Chromium",
        "chromium-browser" to "Chromium",
        "/usr/lib/chromium/chromium" to "Chromium",
        "brave-browser" to "Brave",
        "brave" to "Brave",
        "microsoft-edge-stable" to "Edge",
        "microsoft-edge" to "Edge",
        "opera" to "Opera",
        "vivaldi-stable" to "Vivaldi",
        "vivaldi" to "Vivaldi"
    )

    private val windowsFirefoxCandidates = listOf(
        "%ProgramFiles%\\Mozilla Firefox\\firefox.exe",
        "%ProgramFiles(x86)%\\Mozilla Firefox\\firefox.exe",
        "%LOCALAPPDATA%\\Mozilla Firefox\\firefox.exe"
    )

    private val linuxFirefoxCandidates = listOf(
        "firefox",
        "firefox-esr",
        "/usr/bin/firefox",
        "/usr/lib/firefox/firefox"
    )

    /** Поиск нативного WebView2-хоста авторизации `BakaBacker.Auth.exe` (Windows x64). */
    internal fun findWebView2AuthHost(): File? {
        if (!AndroidCompatEnv.isWindows) return null
        System.getProperty("baka.authHost.path")
            ?.takeIf { it.isNotBlank() }
            ?.let { File(it) }
            ?.takeIf { it.isFile }
            ?.let { return it }

        System.getProperty("compose.application.resources.dir")
            ?.takeIf { it.isNotBlank() }
            ?.let { File(it, "streaming/BakaBacker.Auth.exe") }
            ?.takeIf { it.isAbsolute && it.isFile }
            ?.let { return it }

        // Резервный поиск для локального запуска (`:desktopApp:run` и тестов)
        val devCandidates = listOf(
            File("desktopApp/build/web-resources/windows/streaming/BakaBacker.Auth.exe"),
            File("../desktopApp/build/web-resources/windows/streaming/BakaBacker.Auth.exe")
        )
        return devCandidates.firstOrNull { it.isFile }?.canonicalFile
    }

    /** Все установленные внешние браузеры с поддержкой автозахвата (Chromium CDP и Firefox BiDi). */
    internal fun findExternalBrowsers(): List<ExternalBrowserCandidate> {
        val result = ArrayList<ExternalBrowserCandidate>()
        val seen = HashSet<String>()

        fun addCandidate(kind: ExternalBrowserKind, rawPath: String?, label: String) {
            if (rawPath.isNullOrBlank()) return
            val file = File(rawPath)
            if (!file.isFile) return
            val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            if (seen.add(canonical.lowercase())) {
                result += ExternalBrowserCandidate(kind, canonical, label)
            }
        }

        System.getenv("BAKA_AUTH_BROWSER")?.takeIf { it.isNotBlank() }?.let { path ->
            val kind = if (File(path).name.contains("firefox", ignoreCase = true)) {
                ExternalBrowserKind.FIREFOX
            } else {
                ExternalBrowserKind.CHROMIUM
            }
            addCandidate(kind, path, File(path).nameWithoutExtension)
        }
        System.getenv("BAKA_PAGE_BROWSER")?.takeIf { it.isNotBlank() }?.let {
            addCandidate(ExternalBrowserKind.CHROMIUM, it, "Chromium")
        }

        if (AndroidCompatEnv.isWindows) {
            for ((template, label) in windowsChromiumCandidates) {
                addCandidate(ExternalBrowserKind.CHROMIUM, expandWindowsPath(template), label)
            }
            System.getenv("BAKA_FIREFOX_BROWSER")?.let { addCandidate(ExternalBrowserKind.FIREFOX, it, "Firefox") }
            for (template in windowsFirefoxCandidates) {
                addCandidate(ExternalBrowserKind.FIREFOX, expandWindowsPath(template), "Firefox")
            }
        } else {
            val pathDirs = (System.getenv("PATH") ?: "").split(File.pathSeparator).filter { it.isNotBlank() }
            fun resolveExecutable(name: String): String? {
                if (name.startsWith("/")) return name.takeIf { File(it).canExecute() }
                return pathDirs.firstOrNull { File(it, name).canExecute() }?.let { File(it, name).absolutePath }
            }
            for ((name, label) in linuxChromiumCandidates) {
                addCandidate(ExternalBrowserKind.CHROMIUM, resolveExecutable(name), label)
            }
            System.getenv("BAKA_FIREFOX_BROWSER")?.let { addCandidate(ExternalBrowserKind.FIREFOX, it, "Firefox") }
            for (name in linuxFirefoxCandidates) {
                addCandidate(ExternalBrowserKind.FIREFOX, resolveExecutable(name), "Firefox")
            }
        }
        return result
    }

    /** Первый доступный внешний браузер (для совместимости и отображения подписи кнопки). */
    fun findBrowser(): String? = findExternalBrowsers().firstOrNull()?.path

    /** Доступен ли хоть один автоматический способ входа (WebView2, Chromium или Firefox). */
    fun hasAnyAutoLoginBackend(): Boolean = findWebView2AuthHost() != null || findExternalBrowsers().isNotEmpty()

    /** Название предпочтительного внешнего браузера для запасной кнопки (например, Firefox или Chrome). */
    fun preferredExternalBrowserName(): String? {
        val list = findExternalBrowsers()
        // Если на Windows есть Chrome/Brave/Firefox — предпочитаем их в подписи (системный Edge иногда сломан)
        return list.firstOrNull { it.displayName != "Edge" }?.displayName ?: list.firstOrNull()?.displayName
    }

    /** Изолированный каталог профиля для конкретного сервиса (отдельно от браузера пользователя). */
    internal fun profileDir(service: BrowserAuthService): File =
        File(File(AndroidCompatEnv.filesDir, "auth-browser"), service.id)

    internal fun webView2ProfileDir(service: BrowserAuthService): File =
        File(File(AndroidCompatEnv.filesDir, "auth-webview2"), service.id)

    internal fun firefoxProfileDir(service: BrowserAuthService): File =
        File(File(AndroidCompatEnv.filesDir, "auth-firefox"), service.id)

    /**
     * Очищает изолированные профили только тех сервисов, чьи домены переданы при смене аккаунта
     * (`clearDomainCookiesOnly`), не затрагивая остальные сервисы.
     */
    fun clearProfilesForOrigins(origins: List<String>) {
        val targets = servicesForOrigins(origins)
        for (service in targets) {
            terminateActive(service)
            for (dir in listOf(profileDir(service), webView2ProfileDir(service), firefoxProfileDir(service))) {
                if (!dir.exists()) continue
                if (!dir.deleteRecursively() && dir.exists()) {
                    runCatching { File(dir, RESET_MARKER).writeText("1") }
                }
            }
        }
    }

    internal fun servicesForOrigins(origins: List<String>): Set<BrowserAuthService> {
        val out = LinkedHashSet<BrowserAuthService>()
        for (origin in origins) {
            val lower = origin.lowercase()
            when {
                lower.contains("yandex.") || lower.contains("ya.ru") -> out += BrowserAuthService.YANDEX
                lower.contains("soundcloud.com") -> out += BrowserAuthService.SOUNDCLOUD
                lower.contains("youtube.com") -> out += BrowserAuthService.YOUTUBE
            }
        }
        return out
    }

    /** Завершает открытое окно входа для сервиса (например, при отмене или смене аккаунта). */
    fun terminateActive(service: BrowserAuthService) {
        activeClosers.remove(service)?.let { closer -> runCatching { closer() } }
        val proc = activeHandles.remove(service) ?: return
        destroyProcessTree(proc)
    }

    fun terminateAll() {
        for (service in BrowserAuthService.entries) {
            terminateActive(service)
        }
    }

    /**
     * Запускает автоматический вход для сервиса.
     *
     * По умолчанию на Windows сначала используется встроенное окно WebView2 (`BakaBacker.Auth.exe`);
     * при его недоступности (или если [preferExternalBrowser] == true, либо на Linux) автоматически
     * перебираются установленные браузеры Chromium (CDP) и Firefox (WebDriver BiDi).
     */
    suspend fun authenticate(
        service: BrowserAuthService,
        startUrl: String = service.startUrl,
        profileOverride: File? = null,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        preferExternalBrowser: Boolean = false,
        browserPath: String? = null,
        onClientId: (String) -> Unit = {},
        validateCredential: suspend (String) -> AuthCredentialCheck = { AuthCredentialCheck.SKIP_VALIDATION }
    ): BrowserAuthOutcome {
        if (browserPath != null) {
            val kind = if (File(browserPath).name.contains("firefox", ignoreCase = true)) {
                ExternalBrowserKind.FIREFOX
            } else {
                ExternalBrowserKind.CHROMIUM
            }
            return when (kind) {
                ExternalBrowserKind.CHROMIUM -> authenticateViaChromiumCdp(
                    service, browserPath, startUrl, profileOverride, timeoutMs, onClientId, validateCredential
                ).outcome
                ExternalBrowserKind.FIREFOX -> authenticateViaFirefoxBiDi(
                    service, browserPath, startUrl, profileOverride, timeoutMs, onClientId, validateCredential
                ).outcome
            }
        }

        if (!preferExternalBrowser) {
            val webViewHost = findWebView2AuthHost()
            if (webViewHost != null) {
                val wv = authenticateViaWebView2(
                    service = service,
                    hostExe = webViewHost,
                    startUrl = startUrl,
                    profileOverride = profileOverride,
                    timeoutMs = timeoutMs,
                    onClientId = onClientId,
                    validateCredential = validateCredential
                )
                if (!wv.retryableStartupFailure) {
                    return wv.outcome
                }
                Log.w(TAG, "WebView2 auth host failed to start for ${service.id}, trying external browser fallback")
            }
        }

        val candidates = findExternalBrowsers()
        if (candidates.isEmpty()) {
            return BrowserAuthOutcome.NoBrowser
        }

        var lastFailure: BrowserAuthOutcome = BrowserAuthOutcome.NoBrowser
        for (candidate in candidates) {
            val attempt = when (candidate.kind) {
                ExternalBrowserKind.CHROMIUM -> authenticateViaChromiumCdp(
                    service, candidate.path, startUrl, profileOverride, timeoutMs, onClientId, validateCredential
                )
                ExternalBrowserKind.FIREFOX -> authenticateViaFirefoxBiDi(
                    service, candidate.path, startUrl, profileOverride, timeoutMs, onClientId, validateCredential
                )
            }
            if (!attempt.retryableStartupFailure) {
                return attempt.outcome
            }
            Log.w(TAG, "Browser ${candidate.displayName} (${candidate.path}) failed before debug port opened; trying next browser")
            lastFailure = attempt.outcome
        }
        return lastFailure
    }

    internal data class BackendAttempt(
        val outcome: BrowserAuthOutcome,
        val retryableStartupFailure: Boolean = false
    )

    // ==================== 1. Windows WebView2 Auth Host ====================

    internal suspend fun authenticateViaWebView2(
        service: BrowserAuthService,
        hostExe: File,
        startUrl: String = service.startUrl,
        profileOverride: File? = null,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        onClientId: (String) -> Unit = {},
        validateCredential: suspend (String) -> AuthCredentialCheck = { AuthCredentialCheck.SKIP_VALIDATION }
    ): BackendAttempt = withContext(Dispatchers.IO) {
        ensureShutdownHook()
        terminateActive(service)

        val profile = prepareProfileDir(profileOverride ?: webView2ProfileDir(service))
            ?: return@withContext BackendAttempt(
                BrowserAuthOutcome.Failed("Не удалось подготовить каталог профиля для входа."),
                retryableStartupFailure = true
            )

        var process: Process? = null
        val lines = LinkedBlockingQueue<String>()
        val eof = AtomicBoolean(false)
        try {
            process = ProcessBuilder(hostExe.absolutePath, service.id, profile.absolutePath, startUrl)
                .directory(hostExe.parentFile)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            activeHandles[service] = process

            val procRef = process
            thread(isDaemon = true, name = "wv2-auth-reader-${service.id}") {
                try {
                    BufferedReader(InputStreamReader(procRef.inputStream, Charsets.UTF_8)).use { reader ->
                        while (true) {
                            val line = reader.readLine() ?: break
                            lines.put(line)
                        }
                    }
                } catch (_: IOException) {
                } finally {
                    eof.set(true)
                    lines.put("__EOF__")
                }
            }

            fun sendCommand(cmd: String) {
                runCatching {
                    procRef.outputStream.write("$cmd\n".toByteArray(Charsets.UTF_8))
                    procRef.outputStream.flush()
                }
            }

            var ready = false
            val deadlineMs = System.currentTimeMillis() + timeoutMs
            val readyDeadlineMs = System.currentTimeMillis() + 20_000L

            while (currentCoroutineContext().isActive) {
                val now = System.currentTimeMillis()
                if (now >= deadlineMs) {
                    sendCommand("CLOSE")
                    return@withContext BackendAttempt(BrowserAuthOutcome.TimedOut)
                }
                if (!ready && now >= readyDeadlineMs) {
                    sendCommand("CLOSE")
                    return@withContext BackendAttempt(
                        BrowserAuthOutcome.Failed("Окно WebView2 не успело запуститься."),
                        retryableStartupFailure = true
                    )
                }

                val line = lines.poll(250L, TimeUnit.MILLISECONDS)
                if (line == null) {
                    if (eof.get() && !procRef.isAlive) {
                        return@withContext if (ready) {
                            BackendAttempt(BrowserAuthOutcome.Cancelled)
                        } else {
                            BackendAttempt(
                                BrowserAuthOutcome.Failed("Не удалось запустить WebView2 Runtime."),
                                retryableStartupFailure = true
                            )
                        }
                    }
                    continue
                }

                if (line == "__EOF__") {
                    return@withContext if (ready) {
                        BackendAttempt(BrowserAuthOutcome.Cancelled)
                    } else {
                        BackendAttempt(
                            BrowserAuthOutcome.Failed("Не удалось запустить WebView2 Runtime."),
                            retryableStartupFailure = true
                        )
                    }
                }

                when {
                    line == "READY" -> ready = true

                    line.startsWith("CLIENT_ID ") -> {
                        val cid = line.removePrefix("CLIENT_ID ").trim()
                        if (VALID_CLIENT_ID_REGEX.matches(cid)) onClientId(cid)
                    }

                    line.startsWith("ERROR ") -> {
                        val msg = decodeBase64Utf8(line.removePrefix("ERROR ").trim())
                            ?: "Ошибка инициализации WebView2"
                        return@withContext BackendAttempt(
                            BrowserAuthOutcome.Failed(msg),
                            retryableStartupFailure = !ready
                        )
                    }

                    line.startsWith("CREDENTIAL ") -> {
                        val cred = decodeBase64Utf8(line.removePrefix("CREDENTIAL ").trim())
                        if (cred.isNullOrBlank()) continue
                        when (validateCredential(cred)) {
                            AuthCredentialCheck.VALID, AuthCredentialCheck.SKIP_VALIDATION -> {
                                sendCommand("ACCEPT")
                                return@withContext BackendAttempt(BrowserAuthOutcome.Captured(cred))
                            }
                            AuthCredentialCheck.EXPIRED -> {
                                sendCommand("REJECT_EXPIRED")
                            }
                        }
                    }
                }
            }
            sendCommand("CLOSE")
            BackendAttempt(BrowserAuthOutcome.Cancelled)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Сбой WebView2-окна входа для ${service.id}: ${t.message}")
            BackendAttempt(
                BrowserAuthOutcome.Failed("Не удалось запустить встроенное окно входа: ${t.message ?: t.javaClass.simpleName}"),
                retryableStartupFailure = true
            )
        } finally {
            process?.let { proc ->
                activeHandles.remove(service, proc)
                runCatching {
                    proc.outputStream.write("CLOSE\n".toByteArray(Charsets.UTF_8))
                    proc.outputStream.flush()
                    proc.outputStream.close()
                }
                if (proc.isAlive && !proc.waitFor(1_500L, TimeUnit.MILLISECONDS)) {
                    destroyProcessTree(proc)
                }
            }
        }
    }

    // ==================== 2. Chromium CDP (--app=<url>) ====================

    private suspend fun authenticateViaChromiumCdp(
        service: BrowserAuthService,
        executable: String,
        startUrl: String,
        profileOverride: File?,
        timeoutMs: Long,
        onClientId: (String) -> Unit,
        validateCredential: suspend (String) -> AuthCredentialCheck
    ): BackendAttempt = withContext(Dispatchers.IO) {
        ensureShutdownHook()
        terminateActive(service)

        val profile = prepareProfileDir(profileOverride ?: profileDir(service))
            ?: return@withContext BackendAttempt(
                BrowserAuthOutcome.Failed("Не удалось подготовить каталог профиля для входа."),
                retryableStartupFailure = true
            )
        val portFile = File(profile, "DevToolsActivePort")
        runCatching { portFile.delete() }

        var process: Process? = null
        var browserCdp: JsonRpcWebSocket? = null
        val pageClients = ConcurrentHashMap<String, JsonRpcWebSocket>()
        try {
            process = ProcessBuilder(buildLaunchArgs(executable, startUrl, profile))
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            activeHandles[service] = process

            val debugTarget = awaitDebugEndpoint(portFile, process, PORT_WAIT_MS)
                ?: return@withContext BackendAttempt(
                    BrowserAuthOutcome.Failed("Браузер не открыл локальный канал отладки."),
                    retryableStartupFailure = true
                )

            val browserClosed = AtomicBoolean(false)
            browserCdp = runCatching {
                JsonRpcWebSocket(debugTarget.browserWsUri) { browserClosed.set(true) }
            }.getOrNull()

            val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()
            val capturedYandex = AtomicReference<String?>(null)
            val rejectedCredentials = HashSet<String>()
            var clearedStaleOnce = false
            var youtubeLandedAtMs = 0L
            var hadPageTarget = false
            var emptyTargetPolls = 0
            val deadlineMs = System.currentTimeMillis() + timeoutMs

            fun handleObservedUrl(url: String?) {
                if (url.isNullOrBlank()) return
                when (service) {
                    BrowserAuthService.YANDEX -> extractYandexAccessToken(url)?.let { capturedYandex.compareAndSet(null, it) }
                    BrowserAuthService.SOUNDCLOUD -> extractSoundCloudClientId(url)?.let(onClientId)
                    BrowserAuthService.YOUTUBE -> Unit
                }
            }

            fun attachNewPages(targets: List<PageTarget>) {
                val activeIds = targets.mapTo(HashSet()) { it.id }
                for (id in pageClients.keys.toList()) {
                    if (id !in activeIds) pageClients.remove(id)?.close()
                }
                for (target in targets) {
                    handleObservedUrl(target.url)
                    val wsUrl = target.webSocketUrl ?: continue
                    if (pageClients.containsKey(target.id)) continue
                    val client = runCatching { JsonRpcWebSocket(URI.create(wsUrl)) }.getOrNull() ?: continue
                    client.onEvent { method, params ->
                        when (method) {
                            "Network.requestWillBeSent" -> {
                                handleObservedUrl(params.optJSONObject("request")?.optString("url"))
                                val redirectHeaders = params.optJSONObject("redirectResponse")?.optJSONObject("headers")
                                if (redirectHeaders != null) {
                                    handleObservedUrl(
                                        redirectHeaders.optString("Location")
                                            .ifBlank { redirectHeaders.optString("location") }
                                    )
                                }
                            }
                            "Page.frameNavigated" -> {
                                val frame = params.optJSONObject("frame")
                                val base = frame?.optString("url").orEmpty()
                                val fragment = frame?.optString("urlFragment").orEmpty()
                                handleObservedUrl(if (fragment.isNotEmpty() && !base.contains('#')) "$base$fragment" else base)
                            }
                            "Page.navigatedWithinDocument" -> handleObservedUrl(params.optString("url"))
                        }
                    }
                    if (service != BrowserAuthService.YOUTUBE) {
                        runCatching { client.send("Network.enable", timeoutSec = 4) }
                    }
                    if (service == BrowserAuthService.YANDEX) {
                        runCatching { client.send("Page.enable", timeoutSec = 4) }
                    }
                    pageClients[target.id] = client
                }
            }

            while (currentCoroutineContext().isActive && System.currentTimeMillis() < deadlineMs) {
                if (browserClosed.get() || !process.isAlive) {
                    return@withContext BackendAttempt(BrowserAuthOutcome.Cancelled)
                }

                val targets = listPageTargets(http, debugTarget.port)
                if (targets == null) {
                    if (!process.isAlive || browserClosed.get()) {
                        return@withContext BackendAttempt(BrowserAuthOutcome.Cancelled)
                    }
                    delay(POLL_INTERVAL_MS)
                    continue
                }
                if (targets.isEmpty()) {
                    if (!process.isAlive || (hadPageTarget && ++emptyTargetPolls >= 2)) {
                        return@withContext BackendAttempt(BrowserAuthOutcome.Cancelled)
                    }
                    delay(POLL_INTERVAL_MS)
                    continue
                }
                hadPageTarget = true
                emptyTargetPolls = 0

                attachNewPages(targets)

                when (service) {
                    BrowserAuthService.YANDEX -> {
                        var token = capturedYandex.get()
                        if (token == null) {
                            for (client in pageClients.values) {
                                val href = runCatching {
                                    client.send(
                                        "Runtime.evaluate",
                                        JSONObject().put("expression", "window.location.href").put("returnByValue", true),
                                        timeoutSec = 2
                                    ).optJSONObject("result")?.optJSONObject("result")?.optString("value")
                                }.getOrNull()
                                val found = extractYandexAccessToken(href)
                                if (found != null) {
                                    token = found
                                    break
                                }
                            }
                        }
                        if (token != null && token !in rejectedCredentials) {
                            when (validateCredential(token)) {
                                AuthCredentialCheck.VALID, AuthCredentialCheck.SKIP_VALIDATION ->
                                    return@withContext BackendAttempt(BrowserAuthOutcome.Captured(token))
                                AuthCredentialCheck.EXPIRED -> {
                                    rejectedCredentials += token
                                    capturedYandex.compareAndSet(token, null)
                                }
                            }
                        }
                    }

                    BrowserAuthService.SOUNDCLOUD -> {
                        val cookies = fetchCdpCookies(
                            browserCdp = browserCdp,
                            pageClients = pageClients.values,
                            urls = listOf("https://soundcloud.com", "https://m.soundcloud.com", "https://secure.soundcloud.com")
                        )
                        val token = extractSoundCloudOAuthToken(cookies)
                        if (token != null && token !in rejectedCredentials) {
                            when (validateCredential(token)) {
                                AuthCredentialCheck.VALID, AuthCredentialCheck.SKIP_VALIDATION ->
                                    return@withContext BackendAttempt(BrowserAuthOutcome.Captured(token))
                                AuthCredentialCheck.EXPIRED -> {
                                    rejectedCredentials += token
                                    if (!clearedStaleOnce) {
                                        clearedStaleOnce = true
                                        clearCdpSessionAndReload(
                                            browserCdp, pageClients.values,
                                            listOf("oauth_token"),
                                            listOf(".soundcloud.com", "soundcloud.com", "secure.soundcloud.com"),
                                            startUrl
                                        )
                                    }
                                }
                            }
                        }
                    }

                    BrowserAuthService.YOUTUBE -> {
                        val onMusicHost = targets.any { isYouTubeMusicHost(it.url) }
                        if (onMusicHost) {
                            val now = System.currentTimeMillis()
                            if (youtubeLandedAtMs == 0L) youtubeLandedAtMs = now
                            if (now - youtubeLandedAtMs >= 500L) {
                                val cookies = fetchCdpCookies(
                                    browserCdp = browserCdp,
                                    pageClients = pageClients.values,
                                    urls = listOf("https://www.youtube.com", "https://music.youtube.com")
                                )
                                val header = buildYouTubeCookieHeader(cookies)
                                val sapisid = YouTubeMusicApi.extractSapisid(header)
                                if (header != null && sapisid != null && sapisid !in rejectedCredentials) {
                                    when (validateCredential(header)) {
                                        AuthCredentialCheck.VALID, AuthCredentialCheck.SKIP_VALIDATION ->
                                            return@withContext BackendAttempt(BrowserAuthOutcome.Captured(header))
                                        AuthCredentialCheck.EXPIRED -> {
                                            rejectedCredentials += sapisid
                                            if (!clearedStaleOnce) {
                                                clearedStaleOnce = true
                                                youtubeLandedAtMs = 0L
                                                clearCdpSessionAndReload(
                                                    browserCdp, pageClients.values,
                                                    emptyList(),
                                                    listOf(".youtube.com", "music.youtube.com", "www.youtube.com"),
                                                    startUrl
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            youtubeLandedAtMs = 0L
                        }
                    }
                }

                delay(POLL_INTERVAL_MS)
            }

            BackendAttempt(
                if (!currentCoroutineContext().isActive) BrowserAuthOutcome.Cancelled else BrowserAuthOutcome.TimedOut
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Сбой Chromium CDP для ${service.id}: ${t.message}")
            BackendAttempt(
                BrowserAuthOutcome.Failed("Не удалось запустить браузер: ${t.message ?: t.javaClass.simpleName}"),
                retryableStartupFailure = true
            )
        } finally {
            runCatching { browserCdp?.send("Browser.close", timeoutSec = 2) }
            pageClients.values.forEach { runCatching { it.close() } }
            pageClients.clear()
            runCatching { browserCdp?.close() }
            process?.let { proc ->
                activeHandles.remove(service, proc)
                if (proc.isAlive && !proc.waitFor(1_500L, TimeUnit.MILLISECONDS)) {
                    destroyProcessTree(proc)
                }
            }
        }
    }

    // ==================== 3. Firefox WebDriver BiDi ====================

    internal suspend fun authenticateViaFirefoxBiDi(
        service: BrowserAuthService,
        executable: String,
        startUrl: String = service.startUrl,
        profileOverride: File? = null,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        onClientId: (String) -> Unit = {},
        validateCredential: suspend (String) -> AuthCredentialCheck = { AuthCredentialCheck.SKIP_VALIDATION }
    ): BackendAttempt = withContext(Dispatchers.IO) {
        ensureShutdownHook()
        terminateActive(service)

        val profile = prepareProfileDir(profileOverride ?: firefoxProfileDir(service))
            ?: return@withContext BackendAttempt(
                BrowserAuthOutcome.Failed("Не удалось подготовить профиль Firefox для входа."),
                retryableStartupFailure = true
            )
        val serverFile = File(profile, "WebDriverBiDiServer.json")
        runCatching { serverFile.delete() }

        var process: Process? = null
        var bidi: JsonRpcWebSocket? = null
        try {
            process = ProcessBuilder(buildFirefoxLaunchArgs(executable, startUrl, profile))
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            activeHandles[service] = process

            val wsUri = awaitFirefoxBiDiEndpoint(serverFile, process, PORT_WAIT_MS)
                ?: return@withContext BackendAttempt(
                    BrowserAuthOutcome.Failed("Firefox не открыл локальный канал WebDriver BiDi."),
                    retryableStartupFailure = true
                )

            val closed = AtomicBoolean(false)
            val client = JsonRpcWebSocket(wsUri) { closed.set(true) }
            bidi = client
            val closer: () -> Unit = {
                runCatching { client.send("browser.close", JSONObject(), timeoutSec = 2) }
                runCatching { client.close() }
            }
            activeClosers[service] = closer

            client.send("session.new", JSONObject().put("capabilities", JSONObject()), timeoutSec = 8)

            val capturedYandex = AtomicReference<String?>(null)
            val rejectedCredentials = HashSet<String>()
            var clearedStaleOnce = false
            var youtubeLandedAtMs = 0L
            var hadContext = false
            var emptyContextPolls = 0

            fun handleObservedUrl(url: String?) {
                if (url.isNullOrBlank()) return
                when (service) {
                    BrowserAuthService.YANDEX -> extractYandexAccessToken(url)?.let { capturedYandex.compareAndSet(null, it) }
                    BrowserAuthService.SOUNDCLOUD -> extractSoundCloudClientId(url)?.let(onClientId)
                    BrowserAuthService.YOUTUBE -> Unit
                }
            }

            client.onEvent { method, params ->
                when (method) {
                    "browsingContext.navigationStarted",
                    "browsingContext.fragmentNavigated",
                    "browsingContext.domContentLoaded",
                    "browsingContext.load" -> handleObservedUrl(params.optString("url"))
                    "network.beforeRequestSent" -> {
                        handleObservedUrl(params.optJSONObject("request")?.optString("url"))
                    }
                }
            }

            val events = JSONArray().apply {
                put("browsingContext.navigationStarted")
                put("browsingContext.fragmentNavigated")
                if (service == BrowserAuthService.SOUNDCLOUD || service == BrowserAuthService.YANDEX) {
                    put("network.beforeRequestSent")
                }
            }
            runCatching { client.send("session.subscribe", JSONObject().put("events", events), timeoutSec = 5) }

            val deadlineMs = System.currentTimeMillis() + timeoutMs
            while (currentCoroutineContext().isActive && System.currentTimeMillis() < deadlineMs) {
                if (closed.get()) {
                    return@withContext BackendAttempt(BrowserAuthOutcome.Cancelled)
                }

                val tree = runCatching {
                    client.send("browsingContext.getTree", JSONObject(), timeoutSec = 4)
                }.getOrNull()
                if (tree == null) {
                    if (closed.get()) {
                        return@withContext BackendAttempt(BrowserAuthOutcome.Cancelled)
                    }
                    delay(POLL_INTERVAL_MS)
                    continue
                }

                val contexts = collectBiDiContexts(tree.optJSONObject("result")?.optJSONArray("contexts"))
                if (contexts.isEmpty()) {
                    if (closed.get() || (hadContext && ++emptyContextPolls >= 2)) {
                        return@withContext BackendAttempt(BrowserAuthOutcome.Cancelled)
                    }
                    delay(POLL_INTERVAL_MS)
                    continue
                }
                hadContext = true
                emptyContextPolls = 0

                for ((_, url) in contexts) {
                    handleObservedUrl(url)
                }

                when (service) {
                    BrowserAuthService.YANDEX -> {
                        val token = capturedYandex.get()
                        if (token != null && token !in rejectedCredentials) {
                            when (validateCredential(token)) {
                                AuthCredentialCheck.VALID, AuthCredentialCheck.SKIP_VALIDATION ->
                                    return@withContext BackendAttempt(BrowserAuthOutcome.Captured(token))
                                AuthCredentialCheck.EXPIRED -> {
                                    rejectedCredentials += token
                                    capturedYandex.compareAndSet(token, null)
                                }
                            }
                        }
                    }

                    BrowserAuthService.SOUNDCLOUD -> {
                        val cookies = fetchBiDiCookies(client)
                        val token = extractSoundCloudOAuthToken(cookies)
                        if (token != null && token !in rejectedCredentials) {
                            when (validateCredential(token)) {
                                AuthCredentialCheck.VALID, AuthCredentialCheck.SKIP_VALIDATION ->
                                    return@withContext BackendAttempt(BrowserAuthOutcome.Captured(token))
                                AuthCredentialCheck.EXPIRED -> {
                                    rejectedCredentials += token
                                    if (!clearedStaleOnce) {
                                        clearedStaleOnce = true
                                        runCatching {
                                            client.send(
                                                "storage.deleteCookies",
                                                JSONObject().put("filter", JSONObject().put("name", "oauth_token")),
                                                timeoutSec = 4
                                            )
                                        }
                                        contexts.firstOrNull()?.first?.let { ctxId ->
                                            runCatching {
                                                client.send(
                                                    "browsingContext.navigate",
                                                    JSONObject().put("context", ctxId).put("url", startUrl),
                                                    timeoutSec = 5
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    BrowserAuthService.YOUTUBE -> {
                        val onMusicHost = contexts.any { isYouTubeMusicHost(it.second) }
                        if (onMusicHost) {
                            val now = System.currentTimeMillis()
                            if (youtubeLandedAtMs == 0L) youtubeLandedAtMs = now
                            if (now - youtubeLandedAtMs >= 500L) {
                                val cookies = fetchBiDiCookies(client)
                                val header = buildYouTubeCookieHeader(cookies)
                                val sapisid = YouTubeMusicApi.extractSapisid(header)
                                if (header != null && sapisid != null && sapisid !in rejectedCredentials) {
                                    when (validateCredential(header)) {
                                        AuthCredentialCheck.VALID, AuthCredentialCheck.SKIP_VALIDATION ->
                                            return@withContext BackendAttempt(BrowserAuthOutcome.Captured(header))
                                        AuthCredentialCheck.EXPIRED -> {
                                            rejectedCredentials += sapisid
                                            if (!clearedStaleOnce) {
                                                clearedStaleOnce = true
                                                youtubeLandedAtMs = 0L
                                                runCatching {
                                                    client.send("storage.deleteCookies", JSONObject(), timeoutSec = 4)
                                                }
                                                contexts.firstOrNull()?.first?.let { ctxId ->
                                                    runCatching {
                                                        client.send(
                                                            "browsingContext.navigate",
                                                            JSONObject().put("context", ctxId).put("url", startUrl),
                                                            timeoutSec = 5
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            youtubeLandedAtMs = 0L
                        }
                    }
                }

                delay(POLL_INTERVAL_MS)
            }

            BackendAttempt(
                if (!currentCoroutineContext().isActive) BrowserAuthOutcome.Cancelled else BrowserAuthOutcome.TimedOut
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Сбой Firefox BiDi для ${service.id}: ${t.message}")
            BackendAttempt(
                BrowserAuthOutcome.Failed("Не удалось запустить Firefox для входа: ${t.message ?: t.javaClass.simpleName}"),
                retryableStartupFailure = true
            )
        } finally {
            activeClosers.remove(service)
            runCatching { bidi?.send("browser.close", JSONObject(), timeoutSec = 2) }
            runCatching { bidi?.close() }
            process?.let { proc ->
                activeHandles.remove(service, proc)
                if (proc.isAlive && !proc.waitFor(1_500L, TimeUnit.MILLISECONDS)) {
                    destroyProcessTree(proc)
                }
            }
        }
    }

    // ==================== Парсинг и вспомогательные функции ====================

    internal fun buildLaunchArgs(executable: String, startUrl: String, profile: File): List<String> = listOf(
        executable,
        "--app=$startUrl",
        "--user-data-dir=${profile.absolutePath}",
        "--remote-debugging-port=0",
        "--no-first-run",
        "--no-default-browser-check",
        "--disable-sync",
        "--disable-extensions",
        "--disable-default-apps",
        "--window-size=580,760",
        "--new-window"
    )

    internal fun buildFirefoxLaunchArgs(executable: String, startUrl: String, profile: File): List<String> = listOf(
        executable,
        "--no-remote",
        "-profile",
        profile.absolutePath,
        "--remote-debugging-port=0",
        "-new-window",
        startUrl
    )

    internal fun extractYandexAccessToken(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val marker = "access_token="
        val idx = url.indexOf(marker)
        if (idx < 0) return null
        val raw = url.substring(idx + marker.length)
            .substringBefore('&')
            .substringBefore('#')
            .trim()
        val decoded = runCatching { URLDecoder.decode(raw, Charsets.UTF_8) }.getOrDefault(raw).trim()
        return decoded.takeIf { it.length >= 16 }
    }

    internal fun extractSoundCloudClientId(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase().orEmpty()
        if (!host.endsWith("soundcloud.com") && !host.endsWith("sndcdn.com")) return null
        val query = uri.rawQuery ?: return null
        for (pair in query.split('&')) {
            if (!pair.startsWith("client_id=")) continue
            val value = runCatching {
                URLDecoder.decode(pair.substringAfter('='), Charsets.UTF_8)
            }.getOrDefault(pair.substringAfter('=')).trim()
            if (VALID_CLIENT_ID_REGEX.matches(value)) return value
        }
        return null
    }

    internal fun extractSoundCloudOAuthToken(cookies: List<BrowserCookie>): String? {
        for (cookie in cookies) {
            val domain = cookie.domain.lowercase().trimStart('.')
            if (domain != "soundcloud.com" && !domain.endsWith(".soundcloud.com")) continue
            if (cookie.name != "oauth_token") continue
            val value = cookie.value.trim().trim('"')
            if (value.length >= 12) return value
        }
        return null
    }

    internal fun isYouTubeMusicHost(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = runCatching { URI(url).host?.lowercase() }.getOrNull() ?: return false
        return host == "music.youtube.com"
    }

    internal fun buildYouTubeCookieHeader(cookies: List<BrowserCookie>): String? {
        val merged = LinkedHashMap<String, String>()
        val prioritized = cookies.sortedBy { cookie ->
            val domain = cookie.domain.lowercase().trimStart('.')
            when {
                domain == "music.youtube.com" -> 2
                domain == "www.youtube.com" -> 1
                else -> 0
            }
        }
        for (cookie in prioritized) {
            val domain = cookie.domain.lowercase().trimStart('.')
            if (domain != "youtube.com" && !domain.endsWith(".youtube.com")) continue
            val name = cookie.name.trim()
            val value = cookie.value.trim()
            if (name.isEmpty() || value.isEmpty()) continue
            merged[name] = value
        }
        if (merged.isEmpty()) return null
        val header = merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
        return if (YouTubeMusicApi.extractSapisid(header) != null) header else null
    }

    internal fun parseBiDiCookie(obj: JSONObject): BrowserCookie? {
        val name = obj.optString("name").trim()
        val domain = obj.optString("domain").trim()
        if (name.isEmpty() || domain.isEmpty()) return null
        val valueObj = obj.optJSONObject("value")
        val value = if (valueObj != null) {
            val raw = valueObj.optString("value")
            if (valueObj.optString("type") == "base64") {
                decodeBase64Utf8(raw).orEmpty()
            } else {
                raw
            }
        } else {
            obj.optString("value")
        }
        if (value.isBlank()) return null
        return BrowserCookie(name = name, value = value, domain = domain, path = obj.optString("path", "/"))
    }

    private fun decodeBase64Utf8(encoded: String): String? =
        runCatching { String(Base64.getDecoder().decode(encoded), Charsets.UTF_8) }.getOrNull()

    private fun expandWindowsPath(template: String): String {
        var result = template
        for ((key, value) in System.getenv()) {
            result = result.replace("%$key%", value)
        }
        return result
    }

    private fun prepareProfileDir(dir: File): File? = runCatching {
        val marker = File(dir, RESET_MARKER)
        if (marker.exists()) {
            dir.deleteRecursively()
        }
        dir.mkdirs()
        dir
    }.getOrNull()

    private fun ensureShutdownHook() {
        if (shutdownHookRegistered) return
        synchronized(this) {
            if (shutdownHookRegistered) return
            shutdownHookRegistered = true
            runCatching {
                Runtime.getRuntime().addShutdownHook(Thread({ terminateAll() }, "baka-auth-browser-shutdown"))
            }
        }
    }

    private fun destroyProcessTree(process: Process) {
        runCatching {
            process.toHandle().descendants().forEach { child ->
                runCatching { child.destroy() }
            }
        }
        runCatching { process.destroy() }
        runCatching {
            if (!process.waitFor(1_200L, TimeUnit.MILLISECONDS)) {
                process.toHandle().descendants().forEach { child ->
                    runCatching { child.destroyForcibly() }
                }
                process.destroyForcibly()
            }
        }
    }

    private data class DebugEndpoint(val port: Int, val browserWsUri: URI)

    private suspend fun awaitDebugEndpoint(portFile: File, process: Process, timeoutMs: Long): DebugEndpoint? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (currentCoroutineContext().isActive && System.currentTimeMillis() < deadline) {
            if (!process.isAlive) return null
            if (portFile.isFile && portFile.length() > 0L) {
                val lines = runCatching { portFile.readLines(Charsets.UTF_8) }.getOrNull().orEmpty()
                val port = lines.getOrNull(0)?.trim()?.toIntOrNull()
                val wsPath = lines.getOrNull(1)?.trim()?.takeIf { it.startsWith("/") }
                if (port != null && port > 0 && wsPath != null) {
                    return DebugEndpoint(port, URI.create("ws://127.0.0.1:$port$wsPath"))
                }
            }
            delay(80L)
        }
        return null
    }

    private suspend fun awaitFirefoxBiDiEndpoint(serverFile: File, process: Process, timeoutMs: Long): URI? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (currentCoroutineContext().isActive && System.currentTimeMillis() < deadline) {
            if (serverFile.isFile && serverFile.length() > 0L) {
                val parsed = runCatching { JSONObject(serverFile.readText(Charsets.UTF_8)) }.getOrNull()
                val host = parsed?.optString("ws_host")?.ifBlank { "127.0.0.1" }
                val port = parsed?.optInt("ws_port", 0) ?: 0
                if (!host.isNullOrBlank() && port > 0) {
                    return URI.create("ws://$host:$port/session")
                }
            }
            // На Windows Firefox запускается через launcher-процесс, который сразу выходит с кодом 0,
            // оставляя основной процесс браузера — поэтому прерываем ожидание только при ненулевом коде.
            if (!process.isAlive && runCatching { process.exitValue() }.getOrDefault(0) != 0) return null
            delay(80L)
        }
        return null
    }

    private data class PageTarget(val id: String, val url: String, val webSocketUrl: String?)

    private fun listPageTargets(http: HttpClient, port: Int): List<PageTarget>? = runCatching {
        val response = http.send(
            HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/json/list"))
                .timeout(Duration.ofSeconds(3))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString()
        )
        if (response.statusCode() !in 200..299) return null
        val arr = JSONArray(response.body())
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("type") != "page") continue
                val id = obj.optString("id").ifBlank { continue }
                val url = obj.optString("url")
                val ws = obj.optString("webSocketDebuggerUrl").takeIf { it.isNotBlank() }
                add(PageTarget(id = id, url = url, webSocketUrl = ws))
            }
        }
    }.getOrNull()

    private fun collectBiDiContexts(arr: JSONArray?): List<Pair<String, String>> {
        if (arr == null) return emptyList()
        val out = ArrayList<Pair<String, String>>()
        fun walk(list: JSONArray?) {
            if (list == null) return
            for (i in 0 until list.length()) {
                val obj = list.optJSONObject(i) ?: continue
                val id = obj.optString("context")
                val url = obj.optString("url")
                if (id.isNotBlank()) out += id to url
                walk(obj.optJSONArray("children"))
            }
        }
        walk(arr)
        return out
    }

    private fun fetchBiDiCookies(client: JsonRpcWebSocket): List<BrowserCookie> {
        val raw = runCatching {
            client.send("storage.getCookies", JSONObject(), timeoutSec = 4)
                .optJSONObject("result")?.optJSONArray("cookies")
        }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until raw.length()) {
                val obj = raw.optJSONObject(i) ?: continue
                parseBiDiCookie(obj)?.let(::add)
            }
        }
    }

    private fun fetchCdpCookies(
        browserCdp: JsonRpcWebSocket?,
        pageClients: Collection<JsonRpcWebSocket>,
        urls: List<String>
    ): List<BrowserCookie> {
        val raw = browserCdp?.let { cdp ->
            runCatching {
                cdp.send("Storage.getCookies", timeoutSec = 4)
                    .optJSONObject("result")?.optJSONArray("cookies")
            }.getOrNull()
        } ?: pageClients.firstOrNull()?.let { page ->
            runCatching {
                page.send("Network.getCookies", JSONObject().put("urls", JSONArray(urls)), timeoutSec = 4)
                    .optJSONObject("result")?.optJSONArray("cookies")
            }.getOrNull()
        } ?: return emptyList()

        return buildList {
            for (i in 0 until raw.length()) {
                val obj = raw.optJSONObject(i) ?: continue
                val name = obj.optString("name")
                val value = obj.optString("value")
                val domain = obj.optString("domain")
                if (name.isBlank() || value.isBlank()) continue
                add(BrowserCookie(name = name, value = value, domain = domain, path = obj.optString("path", "/")))
            }
        }
    }

    private fun clearCdpSessionAndReload(
        browserCdp: JsonRpcWebSocket?,
        pageClients: Collection<JsonRpcWebSocket>,
        cookieNamesToDelete: List<String>,
        cookieDomains: List<String>,
        reloadUrl: String
    ) {
        if (cookieNamesToDelete.isEmpty()) {
            runCatching { browserCdp?.send("Storage.clearCookies", timeoutSec = 4) }
        } else {
            val page = pageClients.firstOrNull()
            if (page != null) {
                for (name in cookieNamesToDelete) {
                    for (domain in cookieDomains) {
                        runCatching {
                            page.send(
                                "Network.deleteCookies",
                                JSONObject().put("name", name).put("domain", domain),
                                timeoutSec = 3
                            )
                        }
                    }
                }
            } else {
                runCatching { browserCdp?.send("Storage.clearCookies", timeoutSec = 4) }
            }
        }
        pageClients.firstOrNull()?.let { page ->
            runCatching { page.send("Page.navigate", JSONObject().put("url", reloadUrl), timeoutSec = 4) }
        }
    }

    /** Общий локальный JSON-RPC WebSocket-клиент для CDP и W3C WebDriver BiDi на 127.0.0.1. */
    private class JsonRpcWebSocket(
        uri: URI,
        private val onClosed: () -> Unit = {}
    ) : AutoCloseable {
        private val nextId = AtomicLong()
        private val pending = ConcurrentHashMap<Long, CompletableFuture<JSONObject>>()
        private val listeners = CopyOnWriteArrayList<(method: String, params: JSONObject) -> Unit>()
        private val fragments = StringBuilder()

        private val socket: WebSocket = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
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
                        onClosed()
                    }

                    override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String): CompletableFuture<*>? {
                        failPending(IOException("Socket closed: $statusCode"))
                        onClosed()
                        return null
                    }
                }
            ).get(8, TimeUnit.SECONDS)

        fun send(method: String, params: JSONObject = JSONObject(), timeoutSec: Long = 8L): JSONObject {
            val id = nextId.incrementAndGet()
            val future = CompletableFuture<JSONObject>()
            pending[id] = future
            socket.sendText(JSONObject().put("id", id).put("method", method).put("params", params).toString(), true)
            val reply = try {
                future.get(timeoutSec, TimeUnit.SECONDS)
            } catch (e: TimeoutException) {
                pending.remove(id)
                throw IOException("RPC timeout: $method")
            } catch (e: Exception) {
                pending.remove(id)
                throw IOException("RPC $method: ${e.message}", e)
            }
            if (reply.optString("type") == "error") {
                throw IOException("BiDi $method: ${reply.optString("message").ifBlank { reply.optString("error") }}")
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
            if (method.isBlank()) return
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
