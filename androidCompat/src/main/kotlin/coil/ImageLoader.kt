package coil

import android.content.Context
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import coil.decode.DataSource
import coil.decode.LoadedValue
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import coil.decode.loadRequestValue
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.Disposable
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.ImageResult
import coil.request.SuccessResult
import com.myplayer.app.compat.AndroidCompatEnv
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Загрузчик изображений (аналог coil.ImageLoader из Coil 2).
 *
 * Асинхронно загружает данные ([execute]/[enqueue]), кэширует декодированные растры в памяти
 * ([memoryCache]) и закодированные http(s)-ответы на диске ([diskCache]). Все загрузки идут
 * в Dispatchers.IO; [enqueue] можно отменить через Disposable.
 */
class ImageLoader private constructor(private val settings: Settings) {

    /** Кэш декодированных изображений в памяти. */
    val memoryCache: MemoryCache
        get() = settings.memoryCache

    /** Дисковый кэш закодированных http(s)-ответов. */
    val diskCache: DiskCache?
        get() = settings.diskCache

    /** Длительность кроссфейда по умолчанию для запросов без собственной настройки, мс. */
    internal val crossfadeMillis: Int
        get() = settings.crossfadeMillis

    /** Учитывать ли Cache-Control при кэшировании http-ответов. */
    internal val respectCacheHeaders: Boolean
        get() = settings.respectCacheHeaders

    /** Разрешены ли «аппаратные» растры (на Desktop не влияет на результат). */
    internal val allowHardware: Boolean
        get() = settings.allowHardware

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // На быстрой прокрутке сотни ячеек могут одновременно запросить обложки.
    // Отдельные лимиты не позволяют медленному серверу остановить локальные файлы.
    private val localLoads = Semaphore(3)
    private val remoteLoads = Semaphore(4)
    private val loadLocks = Array(128) { Mutex() }

    private suspend fun load(request: ImageRequest, key: String?): LoadedValue {
        val data = request.data
        val url = when (data) {
            is String -> data
            is android.net.Uri -> data.toString()
            else -> ""
        }
        val slots = if (url.startsWith("http://", true) || url.startsWith("https://", true)) remoteLoads else localLoads
        return slots.withPermit {
            val result = runInterruptible { loadRequestValue(request, this) }
            currentCoroutineContext().ensureActive()
            if (request.memoryCachePolicy.writeEnabled && key != null &&
                (result.value is ImageBitmap || result.value is ImageVector)
            ) {
                memoryCache.setValue(key, MemoryCache.Value(result.value, result.isSampled))
            }
            result
        }
    }

    private suspend fun loadOrReuse(request: ImageRequest, key: String?): LoadedValue {
        if (key == null || !request.memoryCachePolicy.readEnabled) return load(request, key)
        fun cached() = memoryCache.getValue(key)?.let { LoadedValue(it.value, it.isSampled, DataSource.MEMORY_CACHE) }
        cached()?.let { return it }
        // Ограниченная таблица блокировок не удерживает ключи после запроса.
        return loadLocks[key.hashCode() and (loadLocks.size - 1)].withLock {
            cached() ?: load(request, key)
        }
    }

    /**
     * Загружает изображение и возвращает результат; никогда не выбрасывает исключений
     * (ошибки превращаются в [ErrorResult]).
     */
    suspend fun execute(request: ImageRequest): ImageResult = withContext(Dispatchers.IO) {
        executeInternal(request)
    }

    /**
     * Запускает загрузку в фоне (например, предзагрузка соседних обложек).
     * [Disposable.dispose] отменяет её.
     */
    fun enqueue(request: ImageRequest): Disposable {
        val job: Job = scope.launch { executeInternal(request) }
        return Disposable(job)
    }

    /** Останавливает фоновые загрузки и очищает кэш в памяти. */
    fun shutdown() {
        scope.cancel()
        memoryCache.clear()
    }

    private suspend fun executeInternal(request: ImageRequest): ImageResult {
        val listener = request.listener
        listener?.onStart?.let { dispatchMain(it) }
        try {
            val keyString = request.effectiveMemoryCacheKey()
            val key = keyString?.let { MemoryCache.Key(it) }

            val loaded = loadOrReuse(request, keyString)
            val result = SuccessResult(
                request = request,
                drawable = loaded.value,
                memoryCacheKey = key,
                dataSource = loaded.dataSource,
                isPlaceholderMemoryCacheKeySet = request.placeholderMemoryCacheKey != null,
                isSampled = loaded.isSampled
            )
            listener?.onSuccess?.let { dispatchMain { it(request, result.metadata) } }
            return result
        } catch (t: CancellationException) {
            listener?.onCancel?.let { dispatchMain(it) }
            throw t
        } catch (t: Throwable) {
            listener?.onError?.let { dispatchMain { it(request, t) } }
            return ErrorResult(request, t)
        }
    }

    private suspend fun dispatchMain(block: () -> Unit) {
        withContext(Dispatchers.Main.immediate) { block() }
    }

    /** Настройки, зафиксированные билдером. */
    private class Settings(
        val memoryCache: MemoryCache,
        val diskCache: DiskCache?,
        val crossfadeMillis: Int,
        val respectCacheHeaders: Boolean,
        val allowHardware: Boolean
    )

    /**
     * Построитель загрузчика (аналог ImageLoader.Builder из Coil 2).
     * Если кэши не заданы явно, используется до 64 МиБ памяти и дисковый кэш
     * в cacheDir/coil_disk_cache.
     */
    class Builder(private val context: Context) {

        private var memoryCacheFactory: (() -> MemoryCache)? = null
        private var diskCacheFactory: (() -> DiskCache)? = null
        private var crossfadeMillis = 0
        private var allowHardware = true
        private var respectCacheHeaders = true

        /** Задаёт кэш в памяти, собирая его во вложенном билдере. */
        fun memoryCache(configure: MemoryCache.Builder.() -> MemoryCache): Builder {
            memoryCacheFactory = { MemoryCache.Builder(context).configure() }
            return this
        }

        /** Задаёт дисковый кэш, собирая его во вложенном билдере. */
        fun diskCache(configure: DiskCache.Builder.() -> DiskCache): Builder {
            diskCacheFactory = { DiskCache.Builder().configure() }
            return this
        }

        /** Разрешает «аппаратные» растры (на Desktop — просто принимается). */
        fun allowHardware(enable: Boolean): Builder {
            allowHardware = enable
            return this
        }

        /** Учитывать ли Cache-Control при кэшировании http-ответов (приложение выключает). */
        fun respectCacheHeaders(enable: Boolean): Builder {
            respectCacheHeaders = enable
            return this
        }

        /** Кроссфейд по умолчанию для запросов без собственной настройки. */
        fun crossfade(enable: Boolean): Builder = crossfade(if (enable) 100 else 0)

        /** Кроссфейд по умолчанию с длительностью в мс. */
        fun crossfade(durationMillis: Int): Builder {
            crossfadeMillis = durationMillis.coerceAtLeast(0)
            return this
        }

        fun build(): ImageLoader {
            val memoryCache = memoryCacheFactory?.invoke()
                ?: MemoryCache.Builder(context).maxSizeBytes(DEFAULT_MEMORY_CACHE_BYTES).build()
            val diskCache = diskCacheFactory?.invoke() ?: defaultDiskCache()
            return ImageLoader(
                Settings(
                    memoryCache = memoryCache,
                    diskCache = diskCache,
                    crossfadeMillis = crossfadeMillis,
                    respectCacheHeaders = respectCacheHeaders,
                    allowHardware = allowHardware
                )
            )
        }

        /** Дисковый кэш по умолчанию: cacheDir/coil_disk_cache, 128 МБ. */
        private fun defaultDiskCache(): DiskCache =
            DiskCache.Builder()
                .directory(File(AndroidCompatEnv.cacheDir, "coil_disk_cache"))
                .maxSizeBytes(DEFAULT_DISK_CACHE_BYTES)
                .build()
    }

    companion object {
        /** Лимит памяти по умолчанию. */
        private val DEFAULT_MEMORY_CACHE_BYTES =
            (Runtime.getRuntime().maxMemory() / 16).coerceIn(8L * 1024 * 1024, 64L * 1024 * 1024)

        /** Лимит дискового кэша по умолчанию. */
        private const val DEFAULT_DISK_CACHE_BYTES = 128L * 1024L * 1024L
    }
}
