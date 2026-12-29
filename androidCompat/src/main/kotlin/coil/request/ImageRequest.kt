package coil.request

import android.content.Context
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import coil.memory.MemoryCache
import coil.size.Scale
import coil.size.Size
import java.io.File

/**
 * Описание загрузки изображения (аналог coil.request.ImageRequest из Coil 2):
 * источник [data], целевой размер, кроссфейд, ключи и политики кэшей, колбэки состояний.
 * Создаётся через [Builder]; после [Builder.build] неизменяем.
 */
class ImageRequest internal constructor(builder: Builder) {

    /** Контекст, для которого создан запрос. */
    val context: Context = builder.context

    /** Источник данных: String (URL/путь/file://…), android.net.Uri, java.io.File, Int (id drawable), ImageBitmap, skia Image, null. */
    val data: Any? = builder.data

    /** Явно заданный ключ кэша в памяти (без учёта размера). */
    val memoryCacheKey: String? = builder.memoryCacheKey

    /** Ключ «мгновенной» подсказки из кэша: показывается, пока полноразмерная версия загружается. */
    val placeholderMemoryCacheKey: String? = builder.placeholderMemoryCacheKey

    /** Целевой размер декодирования (Size.ORIGINAL — исходный размер). */
    val size: Size = builder.size

    /** Правило вписывания в целевой размер. */
    val scale: Scale = builder.scale

    /** Длительность кроссфейда в мс; 0 — без анимации. */
    val crossfadeMillis: Int = builder.crossfadeMillis

    /** Разрешены ли «аппаратные» растры; на Desktop параметр принимается, но роли не играет. */
    val allowHardware: Boolean = builder.allowHardware

    /** Разрешён ли RGB565; на Desktop все растры N32 — параметр принимается, но роли не играет. */
    val allowRgb565: Boolean = builder.allowRgb565

    /** Политика кэша в памяти. */
    val memoryCachePolicy: CachePolicy = builder.memoryCachePolicy

    /** Политика дискового кэша. */
    val diskCachePolicy: CachePolicy = builder.diskCachePolicy

    internal val placeholder: Painter? = builder.placeholder
    internal val error: Painter? = builder.error
    internal val fallback: Painter? = builder.fallback
    internal val listener: Listener? = builder.listener

    /**
     * Эффективный ключ кэша в памяти: [memoryCacheKey], если задан, иначе «данные + размер».
     */
    internal fun effectiveMemoryCacheKey(): String? {
        val explicit = memoryCacheKey
        if (explicit != null) return explicit
        val dataKey = dataKeyFor(data) ?: return null
        val w = size.width
        val h = size.height
        return if (w > 0 || h > 0) "$dataKey|$w|$h" else "$dataKey|original"
    }

    /**
     * Структурное сравнение запросов (как в Coil 2): без него пересозданный на рекомпозиции
     * `ImageRequest.Builder(context).data(url)...build()` всегда считается новым объектом,
     * сбрасывает `remember(request)` в `AsyncImage` в Loading и вызывает непрерывное моргание.
     */
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ImageRequest) return false
        return context == other.context &&
            data == other.data &&
            memoryCacheKey == other.memoryCacheKey &&
            placeholderMemoryCacheKey == other.placeholderMemoryCacheKey &&
            size == other.size &&
            scale == other.scale &&
            crossfadeMillis == other.crossfadeMillis &&
            allowHardware == other.allowHardware &&
            allowRgb565 == other.allowRgb565 &&
            memoryCachePolicy == other.memoryCachePolicy &&
            diskCachePolicy == other.diskCachePolicy &&
            placeholder == other.placeholder &&
            error == other.error &&
            fallback == other.fallback &&
            listener == other.listener
    }

    override fun hashCode(): Int {
        var result = context.hashCode()
        result = 31 * result + (data?.hashCode() ?: 0)
        result = 31 * result + (memoryCacheKey?.hashCode() ?: 0)
        result = 31 * result + (placeholderMemoryCacheKey?.hashCode() ?: 0)
        result = 31 * result + size.hashCode()
        result = 31 * result + scale.hashCode()
        result = 31 * result + crossfadeMillis
        result = 31 * result + allowHardware.hashCode()
        result = 31 * result + allowRgb565.hashCode()
        result = 31 * result + memoryCachePolicy.hashCode()
        result = 31 * result + diskCachePolicy.hashCode()
        result = 31 * result + (placeholder?.hashCode() ?: 0)
        result = 31 * result + (error?.hashCode() ?: 0)
        result = 31 * result + (fallback?.hashCode() ?: 0)
        result = 31 * result + (listener?.hashCode() ?: 0)
        return result
    }

    /** Колбэки состояний загрузки (аналог coil.request.Listener). */
    internal class Listener(
        val onStart: (() -> Unit)?,
        val onCancel: (() -> Unit)?,
        val onError: ((ImageRequest, Throwable) -> Unit)?,
        val onSuccess: ((ImageRequest, Metadata) -> Unit)?
    )

    class Builder(val context: Context) {

        internal var data: Any? = null
        internal var memoryCacheKey: String? = null
        internal var placeholderMemoryCacheKey: String? = null
        internal var size: Size = Size.ORIGINAL
        internal var scale: Scale = Scale.FIT
        internal var crossfadeMillis = 0
        internal var allowHardware = true
        internal var allowRgb565 = false
        internal var memoryCachePolicy = CachePolicy.ENABLED
        internal var diskCachePolicy = CachePolicy.ENABLED
        internal var placeholder: Painter? = null
        internal var error: Painter? = null
        internal var fallback: Painter? = null
        internal var listener: Listener? = null

        /** Задаёт источник данных. */
        fun data(data: Any?): Builder {
            this.data = data
            return this
        }

        /** Задаёт квадратный целевой размер: даунсэмплинг до вписывания в size × size. */
        fun size(size: Int): Builder {
            require(size > 0) { "size должен быть положительным" }
            this.size = Size(size, size)
            return this
        }

        /** Задаёт целевой размер по ширине и высоте (0/отрицательное — сторона не задана). */
        fun size(width: Int, height: Int): Builder {
            this.size = if (width <= 0 && height <= 0) Size.ORIGINAL else Size(width, height)
            return this
        }

        /** Задаёт целевой размер. */
        fun size(size: Size): Builder {
            this.size = size
            return this
        }

        /** Задаёт правило вписывания ([Scale.FIT] по умолчанию). */
        fun scale(scale: Scale): Builder {
            this.scale = scale
            return this
        }

        /** Задаёт явный ключ кэша в памяти (null — вычислять из данных и размера). */
        fun memoryCacheKey(key: String?): Builder {
            this.memoryCacheKey = key
            return this
        }

        /** Задаёт явный ключ кэша в памяти. */
        fun memoryCacheKey(key: MemoryCache.Key?): Builder = memoryCacheKey(key?.key)

        /** Задаёт ключ «мгновенной» подсказки из кэша. */
        fun placeholderMemoryCacheKey(key: String?): Builder {
            this.placeholderMemoryCacheKey = key
            return this
        }

        /** Задаёт ключ «мгновенной» подсказки из кэша. */
        fun placeholderMemoryCacheKey(key: MemoryCache.Key?): Builder =
            placeholderMemoryCacheKey(key?.key)

        /** Включает кроссфейд со стандартной длительностью (100 мс). */
        fun crossfade(enable: Boolean): Builder = crossfade(if (enable) DEFAULT_CROSSFADE_MILLIS else 0)

        /** Задаёт длительность кроссфейда в мс (0 — выключен). */
        fun crossfade(durationMillis: Int): Builder {
            this.crossfadeMillis = durationMillis.coerceAtLeast(0)
            return this
        }

        /** Разрешает «аппаратные» растры (на Desktop — просто принимается). */
        fun allowHardware(enable: Boolean): Builder {
            this.allowHardware = enable
            return this
        }

        /** Разрешает RGB565 (на Desktop — просто принимается). */
        fun allowRgb565(enable: Boolean): Builder {
            this.allowRgb565 = enable
            return this
        }

        /** Задаёт политику кэша в памяти. */
        fun memoryCachePolicy(policy: CachePolicy): Builder {
            this.memoryCachePolicy = policy
            return this
        }

        /** Задаёт политику дискового кэша. */
        fun diskCachePolicy(policy: CachePolicy): Builder {
            this.diskCachePolicy = policy
            return this
        }

        /** Painter, который рисуется во время загрузки. */
        fun placeholder(painter: Painter?): Builder {
            this.placeholder = painter
            return this
        }

        /** Painter, который рисуется при ошибке загрузки. */
        fun error(painter: Painter?): Builder {
            this.error = painter
            return this
        }

        /** Painter «последней инстанции»: рисуется, когда placeholder/error не заданы. */
        fun fallback(painter: Painter?): Builder {
            this.fallback = painter
            return this
        }

        /**
         * Задаёт колбэки состояний: старт, отмена, ошибка и успех загрузки.
         * Колбэки вызываются в главном потоке.
         */
        fun listener(
            onStart: (() -> Unit)? = null,
            onCancel: (() -> Unit)? = null,
            onError: ((ImageRequest, Throwable) -> Unit)? = null,
            onSuccess: ((ImageRequest, Metadata) -> Unit)? = null
        ): Builder {
            this.listener = Listener(onStart, onCancel, onError, onSuccess)
            return this
        }

        /** Создаёт неизменяемый запрос. */
        fun build(): ImageRequest = ImageRequest(this)
    }

    companion object {
        /** Стандартная длительность кроссфейда для crossfade(true). */
        private const val DEFAULT_CROSSFADE_MILLIS = 100
    }
}

/** Стабильный строковый ключ для источника данных; null — кэшировать нельзя. */
internal fun dataKeyFor(data: Any?): String? = when (data) {
    null -> null
    is Int -> "res/$data"
    is File -> "file:${data.absolutePath}"
    is String -> data
    is Uri -> data.toString()
    is ImageBitmap -> "bitmap:${System.identityHashCode(data)}"
    else -> "obj:${data.javaClass.name}:${System.identityHashCode(data)}"
}
