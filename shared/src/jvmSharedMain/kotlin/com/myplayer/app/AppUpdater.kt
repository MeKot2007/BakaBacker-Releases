package com.myplayer.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private const val GITHUB_LATEST_RELEASE_API =
    "https://api.github.com/repos/MeKot2007/BakaBacker-Releases/releases/latest"
const val GITHUB_RELEASES_WEB_URL =
    "https://github.com/MeKot2007/BakaBacker-Releases/releases"

/** Файл релиза на GitHub: установщик, образ, контрольная сумма. */
data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    /** Контрольная сумма от GitHub API (`sha256:<hex>`), если релиз её публикует. */
    val digest: String = ""
)

/** Пакет обновления для платформы: Desktop выбирает его под свою систему и архитектуру. */
data class UpdatePackage(
    val fileName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    /** Ожидаемая SHA-256 (шестнадцатичная строка); null — сумму нужно взять из [checksumsUrl]. */
    val sha256: String?,
    /** Файл релиза с суммами (`SHA256SUMS`), если сумма пакета не указана в самом релизе. */
    val checksumsUrl: String? = null
)

/** Итог запуска скачанного пакета обновления. */
enum class UpdateLaunch {
    LAUNCHED,
    /** Файл не совпал с контрольной суммой: обновление не запускается. */
    CHECKSUM_MISMATCH,
    /** В релизе нет контрольной суммы: пакет не проверен и не запускается. */
    NO_CHECKSUM,
    FAILED
}

data class AppReleaseInfo(
    val versionName: String,
    val releaseTitle: String,
    val changelog: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val releasePageUrl: String,
    /** Все файлы релиза: Desktop выбирает из них установщик под свою систему. */
    val assets: List<ReleaseAsset> = emptyList()
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String, val latestVersion: String) : UpdateCheckResult
    data object NoReleasesYet : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

enum class InstallLaunchResult {
    LAUNCHED,
    NEEDS_UNKNOWN_SOURCES_PERMISSION,
    FAILED
}

object AppUpdateVersionUtils {

    private val VERSION_REGEX = Regex("""\d+(?:\.\d+)*""")

    fun normalizeVersion(raw: String): String {
        val found = VERSION_REGEX.find(raw.trim())?.value
        return found ?: raw.trim().removePrefix("v").removePrefix("V")
    }

    fun isNewerVersion(remoteRaw: String, currentRaw: String): Boolean {
        val remoteParts = normalizeVersion(remoteRaw)
            .split('.')
            .mapNotNull { it.toIntOrNull() }
        val currentParts = normalizeVersion(currentRaw)
            .split('.')
            .mapNotNull { it.toIntOrNull() }
        if (remoteParts.isEmpty() || currentParts.isEmpty()) return false

        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    fun formatFileSizeMb(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f МБ", mb)
    }

    /**
     * Разбирает JSON ответа `/releases/latest` от GitHub API на чистом Kotlin
     * (без зависимости от Android `org.json`, чтобы корректно тестироваться на JVM).
     */
    fun parseGithubLatestRelease(jsonRaw: String): AppReleaseInfo? {
        val trimmed = jsonRaw.trim()
        if (!trimmed.startsWith("{")) return null

        val rootFields = parseFlatObjectFields(trimmed) ?: return null
        val tagName = rootFields["tag_name"]?.trim().orEmpty()
        if (tagName.isBlank()) return null

        val versionName = normalizeVersion(tagName).ifBlank { tagName }
        val releaseTitle = rootFields["name"]?.trim()?.takeIf { it.isNotBlank() } ?: "v$versionName"
        val changelog = rootFields["body"]?.trim().orEmpty()
        val releasePageUrl = rootFields["html_url"]?.trim()?.takeIf { it.isNotBlank() }
            ?: GITHUB_RELEASES_WEB_URL

        val assets = ArrayList<ReleaseAsset>()
        val assetsArraySlice = rootFields["assets"]
        if (assetsArraySlice != null && assetsArraySlice.startsWith("[")) {
            for (assetObjSlice in splitTopLevelArrayObjects(assetsArraySlice)) {
                val assetFields = parseFlatObjectFields(assetObjSlice) ?: continue
                val assetName = assetFields["name"]?.trim().orEmpty()
                val downloadUrl = assetFields["browser_download_url"]?.trim().orEmpty()
                if (assetName.isBlank() || downloadUrl.isBlank()) continue
                assets += ReleaseAsset(
                    name = assetName,
                    downloadUrl = downloadUrl,
                    sizeBytes = assetFields["size"]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                    // у старых релизов поле отсутствует или равно null
                    digest = assetFields["digest"]?.trim()?.takeUnless { it == "null" }.orEmpty()
                )
            }
        }
        // Android ставит APK: первый файл релиза с таким расширением
        val apk = assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }

        return AppReleaseInfo(
            versionName = versionName,
            releaseTitle = releaseTitle,
            changelog = changelog,
            apkDownloadUrl = apk?.downloadUrl.orEmpty(),
            apkFileName = apk?.name.orEmpty(),
            apkSizeBytes = apk?.sizeBytes ?: 0L,
            releasePageUrl = releasePageUrl,
            assets = assets
        )
    }

    private fun parseFlatObjectFields(objJson: String): Map<String, String>? {
        val n = objJson.length
        var idx = skipWs(objJson, 0)
        if (idx >= n || objJson[idx] != '{') return null
        idx = skipWs(objJson, idx + 1)

        val result = LinkedHashMap<String, String>()
        if (idx < n && objJson[idx] == '}') return result

        while (idx < n) {
            idx = skipWs(objJson, idx)
            if (idx >= n || objJson[idx] != '"') break
            val (key, afterKey) = readJsonString(objJson, idx) ?: break
            idx = skipWs(objJson, afterKey)
            if (idx >= n || objJson[idx] != ':') break
            idx = skipWs(objJson, idx + 1)
            if (idx >= n) break

            when (objJson[idx]) {
                '"' -> {
                    val (strVal, afterVal) = readJsonString(objJson, idx) ?: break
                    result[key] = strVal
                    idx = afterVal
                }
                '{', '[' -> {
                    val endVal = findMatchingBracketEnd(objJson, idx) ?: break
                    result[key] = objJson.substring(idx, endVal + 1)
                    idx = endVal + 1
                }
                else -> {
                    var end = idx
                    while (end < n && objJson[end] != ',' && objJson[end] != '}' && !objJson[end].isWhitespace()) {
                        end++
                    }
                    val token = objJson.substring(idx, end)
                    if (token != "null") {
                        result[key] = token
                    }
                    idx = end
                }
            }

            idx = skipWs(objJson, idx)
            if (idx < n && objJson[idx] == ',') {
                idx++
                continue
            }
            if (idx < n && objJson[idx] == '}') break
        }
        return result
    }

    private fun splitTopLevelArrayObjects(arrayJson: String): List<String> {
        val n = arrayJson.length
        var idx = skipWs(arrayJson, 0)
        if (idx >= n || arrayJson[idx] != '[') return emptyList()
        idx = skipWs(arrayJson, idx + 1)

        val items = ArrayList<String>()
        while (idx < n) {
            idx = skipWs(arrayJson, idx)
            if (idx >= n || arrayJson[idx] == ']') break
            when (arrayJson[idx]) {
                '{' -> {
                    val endObj = findMatchingBracketEnd(arrayJson, idx) ?: break
                    items.add(arrayJson.substring(idx, endObj + 1))
                    idx = endObj + 1
                }
                '"' -> {
                    val (_, afterStr) = readJsonString(arrayJson, idx) ?: break
                    idx = afterStr
                }
                else -> {
                    while (idx < n && arrayJson[idx] != ',' && arrayJson[idx] != ']') idx++
                }
            }
            idx = skipWs(arrayJson, idx)
            if (idx < n && arrayJson[idx] == ',') idx++
        }
        return items
    }

    private fun skipWs(s: String, start: Int): Int {
        var i = start
        while (i < s.length && s[i].isWhitespace()) i++
        return i
    }

    private fun readJsonString(s: String, startQuoteIdx: Int): Pair<String, Int>? {
        val n = s.length
        if (startQuoteIdx >= n || s[startQuoteIdx] != '"') return null
        val sb = StringBuilder()
        var i = startQuoteIdx + 1
        while (i < n) {
            val ch = s[i]
            if (ch == '"') {
                return sb.toString() to (i + 1)
            }
            if (ch == '\\' && i + 1 < n) {
                i++
                when (val esc = s[i]) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        if (i + 4 < n) {
                            val code = s.substring(i + 1, i + 5).toIntOrNull(16)
                            if (code != null) {
                                sb.append(code.toChar())
                                i += 4
                            }
                        }
                    }
                    else -> sb.append(esc)
                }
            } else {
                sb.append(ch)
            }
            i++
        }
        return null
    }

    private fun findMatchingBracketEnd(s: String, startIdx: Int): Int? {
        val n = s.length
        if (startIdx >= n) return null
        val openCh = s[startIdx]
        val closeCh = if (openCh == '{') '}' else if (openCh == '[') ']' else return null
        var depth = 0
        var inString = false
        var escaped = false
        var i = startIdx
        while (i < n) {
            val ch = s[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    openCh -> depth++
                    closeCh -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
            i++
        }
        return null
    }
}

object AppUpdater {

    suspend fun checkLatestRelease(currentVersion: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(GITHUB_LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "BakaBacker-Android/$currentVersion")
            }

            when (val code = conn.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val release = AppUpdateVersionUtils.parseGithubLatestRelease(body)
                        ?: return@withContext UpdateCheckResult.Error("Не удалось разобрать ответ сервера обновлений.")
                    // Android нужен APK, Desktop — пакет под свою систему
                    if (release.apkDownloadUrl.isBlank() && AppPlatform.current.updatePackageFor(release) == null) {
                        return@withContext UpdateCheckResult.Error(AppPlatform.current.missingUpdatePackageMessage(release))
                    }
                    if (AppUpdateVersionUtils.isNewerVersion(release.versionName, currentVersion)) {
                        UpdateCheckResult.UpdateAvailable(release)
                    } else {
                        UpdateCheckResult.UpToDate(
                            currentVersion = AppUpdateVersionUtils.normalizeVersion(currentVersion),
                            latestVersion = release.versionName
                        )
                    }
                }
                HttpURLConnection.HTTP_NOT_FOUND -> UpdateCheckResult.NoReleasesYet
                HttpURLConnection.HTTP_FORBIDDEN, 429 -> UpdateCheckResult.Error(
                    "GitHub временно ограничил запросы. Попробуйте чуть позже."
                )
                else -> UpdateCheckResult.Error("Сервер обновлений вернул код $code.")
            }
        } catch (_: Exception) {
            UpdateCheckResult.Error("Не удалось подключиться к GitHub. Проверьте интернет.")
        } finally {
            conn?.disconnect()
        }
    }

    /** Скачивает APK релиза (Android). */
    suspend fun downloadApk(
        context: Context,
        release: AppReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): File = downloadPackage(
        context = context,
        targetName = "BakaBacker-${release.versionName}.apk",
        downloadUrl = release.apkDownloadUrl,
        knownSizeBytes = release.apkSizeBytes,
        onProgress = onProgress
    )

    /** Скачивает файл обновления в каталог обновлений, следуя перенаправлениям GitHub. */
    suspend fun downloadPackage(
        context: Context,
        targetName: String,
        downloadUrl: String,
        knownSizeBytes: Long,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply {
            if (exists()) {
                listFiles()?.forEach { runCatching { it.delete() } }
            } else {
                mkdirs()
            }
        }

        // имя файла берётся как есть: без каталогов
        val partFile = File(updatesDir, "BakaBacker-update.part")
        val targetFile = File(updatesDir, targetName.substringAfterLast('/').substringAfterLast('\\'))

        var currentUrl = downloadUrl
        var activeConn: HttpURLConnection? = null
        try {
            var redirectCount = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("Accept", "application/octet-stream")
                    setRequestProperty("User-Agent", "BakaBacker-Android")
                }
                val status = conn.responseCode
                if (status == HttpURLConnection.HTTP_MOVED_PERM ||
                    status == HttpURLConnection.HTTP_MOVED_TEMP ||
                    status == HttpURLConnection.HTTP_SEE_OTHER ||
                    status == 307 ||
                    status == 308
                ) {
                    val location = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (location.isNullOrBlank() || redirectCount >= 5) {
                        error("Слишком много перенаправлений при загрузке файла обновления.")
                    }
                    currentUrl = URL(URL(currentUrl), location).toString()
                    redirectCount++
                    continue
                }
                if (status != HttpURLConnection.HTTP_OK) {
                    conn.disconnect()
                    error("Ошибка загрузки файла обновления (HTTP $status).")
                }
                activeConn = conn
                break
            }

            val conn = activeConn
            val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: knownSizeBytes
            var downloaded = 0L
            var lastReported = 0L
            onProgress(0L, totalBytes)

            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (downloaded - lastReported >= 64 * 1024) {
                            lastReported = downloaded
                            onProgress(downloaded, totalBytes)
                        }
                    }
                    output.flush()
                }
            }
            onProgress(downloaded, totalBytes)

            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            targetFile
        } catch (ce: CancellationException) {
            runCatching { partFile.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { partFile.delete() }
            throw t
        } finally {
            activeConn?.disconnect()
        }
    }

    fun installApk(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.exists()) return InstallLaunchResult.FAILED
        return runCatching {
            if (!context.packageManager.canRequestPackageInstalls()) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(permIntent)
                return InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION
            }

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            InstallLaunchResult.LAUNCHED
        }.getOrDefault(InstallLaunchResult.FAILED)
    }
}

private sealed interface UpdateDialogPhase {
    data object Checking : UpdateDialogPhase
    data class UpToDate(val currentVersion: String, val latestVersion: String) : UpdateDialogPhase
    data object NoReleasesYet : UpdateDialogPhase
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateDialogPhase
    data class Downloading(
        val release: AppReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateDialogPhase
    data class ReadyToInstall(
        val release: AppReleaseInfo,
        val apkFile: File,
        val needsUnknownSourcesHint: Boolean
    ) : UpdateDialogPhase
    data class Error(val message: String) : UpdateDialogPhase
}

@Composable
fun AppUpdateDialog(
    currentVersion: String,
    onOpenTelegram: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checkNonce by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf<UpdateDialogPhase>(UpdateDialogPhase.Checking) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(checkNonce) {
        phase = UpdateDialogPhase.Checking
        phase = when (val result = AppUpdater.checkLatestRelease(currentVersion)) {
            is UpdateCheckResult.UpdateAvailable -> UpdateDialogPhase.UpdateAvailable(result.release)
            is UpdateCheckResult.UpToDate -> UpdateDialogPhase.UpToDate(result.currentVersion, result.latestVersion)
            UpdateCheckResult.NoReleasesYet -> UpdateDialogPhase.NoReleasesYet
            is UpdateCheckResult.Error -> UpdateDialogPhase.Error(result.message)
        }
    }

    fun startDownload(release: AppReleaseInfo) {
        if (downloadJob?.isActive == true) return
        // Desktop ставит пакет под свою систему, Android — APK
        val pkg = AppPlatform.current.updatePackageFor(release)
        phase = UpdateDialogPhase.Downloading(release, 0L, pkg?.sizeBytes ?: release.apkSizeBytes)
        downloadJob = scope.launch {
            try {
                var lastUiDownloaded = 0L
                val onProgress: (Long, Long) -> Unit = { done, total ->
                    if (done == 0L || done - lastUiDownloaded >= 64 * 1024 || (total > 0L && done >= total)) {
                        lastUiDownloaded = done
                        phase = UpdateDialogPhase.Downloading(release, done, total)
                    }
                }
                if (pkg != null) {
                    // пакет скачан: платформа сверяет контрольную сумму и запускает установщик
                    val file = AppUpdater.downloadPackage(context, pkg.fileName, pkg.downloadUrl, pkg.sizeBytes, onProgress)
                    phase = when (AppPlatform.current.launchUpdate(context, file, pkg)) {
                        UpdateLaunch.LAUNCHED -> UpdateDialogPhase.ReadyToInstall(release, file, needsUnknownSourcesHint = false)
                        UpdateLaunch.CHECKSUM_MISMATCH -> UpdateDialogPhase.Error(
                            "Скачанный файл не совпал с контрольной суммой SHA-256. Обновление не запускается."
                        )
                        UpdateLaunch.NO_CHECKSUM -> UpdateDialogPhase.Error(
                            "В релизе нет контрольной суммы SHA-256. Обновление не запускается."
                        )
                        UpdateLaunch.FAILED -> UpdateDialogPhase.Error("Не удалось запустить установщик обновления.")
                    }
                    return@launch
                }
                val downloadedFile = AppUpdater.downloadApk(context, release, onProgress)
                when (AppUpdater.installApk(context, downloadedFile)) {
                    InstallLaunchResult.LAUNCHED -> {
                        phase = UpdateDialogPhase.ReadyToInstall(
                            release = release,
                            apkFile = downloadedFile,
                            needsUnknownSourcesHint = false
                        )
                    }
                    InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION -> {
                        phase = UpdateDialogPhase.ReadyToInstall(
                            release = release,
                            apkFile = downloadedFile,
                            needsUnknownSourcesHint = true
                        )
                    }
                    InstallLaunchResult.FAILED -> {
                        phase = UpdateDialogPhase.Error("Не удалось открыть установщик Android.")
                    }
                }
            } catch (_: CancellationException) {
                phase = UpdateDialogPhase.UpdateAvailable(release)
            } catch (t: Throwable) {
                phase = UpdateDialogPhase.Error(t.message ?: "Ошибка загрузки обновления.")
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (phase !is UpdateDialogPhase.Downloading) {
                onDismiss()
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text("Обновления")
            }
        },
        text = {
            when (val cur = phase) {
                UpdateDialogPhase.Checking -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                        Column {
                            Text("Проверяем обновления...", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Текущая версия: v$currentVersion", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                is UpdateDialogPhase.UpToDate -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = "У вас последняя версия (v${cur.currentVersion})",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = "Как только в репозитории выйдет новый релиз, здесь сразу появится кнопка обновления.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                UpdateDialogPhase.NoReleasesYet -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Пока нет опубликованных релизов",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Текущая версия: v$currentVersion. Вы также можете следить за выходом сборок в Telegram-канале.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                is UpdateDialogPhase.UpdateAvailable -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "v$currentVersion → v${cur.release.versionName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            val packageSize = AppPlatform.current.updatePackageFor(cur.release)?.sizeBytes ?: cur.release.apkSizeBytes
                            val sizeLabel = AppUpdateVersionUtils.formatFileSizeMb(packageSize)
                            if (sizeLabel.isNotBlank()) {
                                Text(
                                    text = sizeLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                )
                            }
                        }

                        val notes = cur.release.changelog.ifBlank { "Улучшения и исправления ошибок." }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = "Что нового:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                is UpdateDialogPhase.Downloading -> {
                    val total = cur.totalBytes
                    val done = cur.downloadedBytes
                    val frac = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else -1f
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Скачиваем v${cur.release.versionName}...",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (frac >= 0f) {
                            LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                            val pct = (frac * 100f).toInt().coerceIn(0, 100)
                            Text(
                                text = "${AppUpdateVersionUtils.formatFileSizeMb(done)} / ${AppUpdateVersionUtils.formatFileSizeMb(total)} ($pct%)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = if (done > 0L) "Загружено: ${AppUpdateVersionUtils.formatFileSizeMb(done)}" else "Подключение...",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                is UpdateDialogPhase.ReadyToInstall -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Обновление v${cur.release.versionName} загружено",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (cur.needsUnknownSourcesHint) {
                                "Включите разрешение «Установка неизвестных приложений» для BakaBacker, затем нажмите «Установить»."
                            } else {
                                "Если окно установщика не открылось автоматически, нажмите «Установить» ниже."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                is UpdateDialogPhase.Error -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(cur.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {
            when (val cur = phase) {
                is UpdateDialogPhase.UpdateAvailable -> {
                    Button(onClick = { startDownload(cur.release) }) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Обновить")
                    }
                }
                is UpdateDialogPhase.ReadyToInstall -> {
                    Button(onClick = {
                        when (AppUpdater.installApk(context, cur.apkFile)) {
                            InstallLaunchResult.LAUNCHED -> {
                                phase = cur.copy(needsUnknownSourcesHint = false)
                            }
                            InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION -> {
                                phase = cur.copy(needsUnknownSourcesHint = true)
                            }
                            InstallLaunchResult.FAILED -> {
                                phase = UpdateDialogPhase.Error("Не удалось запустить установщик.")
                            }
                        }
                    }) {
                        Text("Установить")
                    }
                }
                is UpdateDialogPhase.Downloading -> {
                    TextButton(onClick = { downloadJob?.cancel() }) {
                        Text("Отмена")
                    }
                }
                is UpdateDialogPhase.UpToDate,
                UpdateDialogPhase.NoReleasesYet,
                is UpdateDialogPhase.Error -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { checkNonce++ }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Повторить")
                        }
                        TextButton(onClick = onDismiss) {
                            Text("Закрыть")
                        }
                    }
                }
                UpdateDialogPhase.Checking -> {
                    TextButton(onClick = onDismiss) {
                        Text("Закрыть")
                    }
                }
            }
        },
        dismissButton = {
            if (phase !is UpdateDialogPhase.Downloading) {
                TextButton(onClick = {
                    onDismiss()
                    onOpenTelegram()
                }) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Telegram")
                }
            }
        }
    )
}
