package coil.decode

import android.content.res.DesktopResources
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import coil.ImageLoader
import coil.request.ImageRequest
import org.jetbrains.skia.Image
import java.io.EOFException
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Загруженное значение: результат, признак даунсэмплинга и источник данных. */
internal class LoadedValue(val value: Any, val isSampled: Boolean, val dataSource: DataSource)

/** Общий HTTP-клиент загрузчика: редиректы включены, таймаут соединения 15 секунд. */
internal val coilHttpClient: HttpClient by lazy {
    HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.ALWAYS)
        .connectTimeout(Duration.ofSeconds(15))
        .build()
}

/** User-Agent обычного браузера — многие сервера отдают картинки только таким клиентам. */
private const val COIL_USER_AGENT =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

/** Полный таймаут запроса (до получения ответа с телом). */
private const val COIL_REQUEST_TIMEOUT_SECONDS = 15L

/**
 * Загружает значение для запроса: раздаёт источники по типу данных.
 * Выполняется в Dispatchers.IO (вызывается из ImageLoader.execute).
 */
internal suspend fun loadRequestValue(request: ImageRequest, loader: ImageLoader): LoadedValue =
    when (val data = request.data) {
        null -> throw IllegalArgumentException("data == null")
        is Int -> loadResource(data, request)
        is File -> loadFile(data, request)
        is String -> loadString(data, request, loader)
        is Uri -> loadUri(data, request, loader)
        is ImageBitmap -> LoadedValue(data, false, DataSource.MEMORY)
        is Image -> LoadedValue(data.toComposeImageBitmap(), false, DataSource.MEMORY)
        else -> throw IllegalArgumentException("Неподдерживаемый тип данных: ${data.javaClass.name}")
    }

/** Drawable-ресурс: xml — вектор (превращается в painter только в композиции), иначе растр. */
private fun loadResource(resourceId: Int, request: ImageRequest): LoadedValue {
    val entry = DesktopResources.entry(resourceId)
        ?: throw FileNotFoundException("Drawable-ресурс $resourceId не найден")
    if (entry.isXml) {
        val vector = DesktopResources.imageVector(resourceId)
            ?: throw IOException("Не удалось разобрать vector drawable $resourceId")
        return LoadedValue(vector, false, DataSource.DISK)
    }
    val bytes = DesktopResources.openBytes(resourceId)
        ?: throw FileNotFoundException("Drawable-ресурс $resourceId не найден")
    return decodeLoaded(bytes, DataSource.DISK, request)
}

/** Локальный файл. */
private fun loadFile(file: File, request: ImageRequest): LoadedValue {
    if (!file.isFile) throw FileNotFoundException(file.path)
    val bytes = try {
        file.readBytes()
    } catch (t: IOException) {
        throw IOException("Не удалось прочитать ${file.path}", t)
    }
    if (bytes.isEmpty()) throw EOFException(file.path)
    return decodeLoaded(bytes, DataSource.DISK, request)
}

/** Строка: http(s)-URL, file:///…, content://… или абсолютный путь. */
private fun loadString(data: String, request: ImageRequest, loader: ImageLoader): LoadedValue {
    val lower = data.lowercase()
    return when {
        lower.startsWith("http://") || lower.startsWith("https://") -> loadHttp(data, request, loader)
        lower.startsWith("file://") -> {
            val path = Uri.parse(data).path ?: throw FileNotFoundException(data)
            loadFile(File(path), request)
        }
        lower.startsWith("content://") -> loadContentUri(Uri.parse(data), request)
        else -> loadFile(File(data), request)
    }
}

/** android.net.Uri: по схеме — как URL, файл, content-URI или путь. */
private fun loadUri(uri: Uri, request: ImageRequest, loader: ImageLoader): LoadedValue =
    when (val scheme = uri.scheme?.lowercase()) {
        "http", "https" -> loadHttp(uri.toString(), request, loader)
        "file" -> loadFile(File(uri.path ?: throw FileNotFoundException(uri.toString())), request)
        "content" -> loadContentUri(uri, request)
        null -> loadFile(File(uri.path ?: uri.toString()), request)
        else -> throw IllegalArgumentException("Схема «$scheme» не поддерживается: $uri")
    }

/** content://… — через ContentResolver приложения. */
private fun loadContentUri(uri: Uri, request: ImageRequest): LoadedValue {
    val bytes = request.context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw FileNotFoundException(uri.toString())
    if (bytes.isEmpty()) throw EOFException(uri.toString())
    return decodeLoaded(bytes, DataSource.DISK, request)
}

/**
 * http(s)-загрузка: дисковый кэш → GET c редиректами и таймаутами 15 с → кэширование ответа.
 */
private fun loadHttp(url: String, request: ImageRequest, loader: ImageLoader): LoadedValue {
    val diskCache = loader.diskCache
    if (request.diskCachePolicy.readEnabled && diskCache != null) {
        val cached = diskCache.get(url)
        if (cached != null) return decodeLoaded(cached, DataSource.DISK, request)
    }

    val httpRequest = HttpRequest.newBuilder(URI.create(url))
        .timeout(Duration.ofSeconds(COIL_REQUEST_TIMEOUT_SECONDS))
        .header("User-Agent", COIL_USER_AGENT)
        .header("Accept", "image/avif,image/webp,image/png,image/jpeg,image/*,*/*;q=0.8")
        .GET()
        .build()
    val response = try {
        coilHttpClient.send(httpRequest, HttpResponse.BodyHandlers.ofByteArray())
    } catch (t: IOException) {
        throw IOException("Не удалось скачать $url", t)
    } catch (t: InterruptedException) {
        throw IOException("Загрузка $url прервана", t)
    }
    if (response.statusCode() != 200) throw IOException("HTTP ${response.statusCode()} для $url")
    val body = response.body()
    if (body.isEmpty()) throw EOFException(url)

    if (request.diskCachePolicy.writeEnabled && diskCache != null && isCacheableResponse(response, loader.respectCacheHeaders)) {
        diskCache.put(url, body)
    }
    return decodeLoaded(body, DataSource.NETWORK, request)
}

/**
 * Ответ можно кэшировать, если respectCacheHeaders выключен (как в приложении)
 * либо Cache-Control не запрещает кэширование.
 */
private fun isCacheableResponse(response: HttpResponse<*>, respectCacheHeaders: Boolean): Boolean {
    if (!respectCacheHeaders) return true
    val cacheControl = response.headers().firstValue("cache-control").orElse("").lowercase()
    return !cacheControl.contains("no-store") && !cacheControl.contains("no-cache")
}

/** Декодирование байтов в готовый результат. */
private fun decodeLoaded(bytes: ByteArray, dataSource: DataSource, request: ImageRequest): LoadedValue {
    val decoded = decodeImageBytes(bytes, request.size, request.scale)
    return LoadedValue(decoded.value, decoded.isSampled, dataSource)
}
