package coil.request

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import coil.decode.DataSource
import coil.memory.MemoryCache

/**
 * Результат загрузки изображения (аналог coil.request.ImageResult из Coil 2).
 */
sealed class ImageResult {

    /** Запрос, к которому относится результат. */
    abstract val request: ImageRequest

    /** Метаданные результата. */
    abstract val metadata: Metadata
}

/**
 * Успешная загрузка.
 *
 * [drawable] на Desktop содержит результат загрузки: [ImageBitmap], ImageVector или Painter
 * (это не android.graphics.drawable.Drawable — см. отчёт по интеграции). Для типового доступа
 * используйте [imageBitmap] и [painter].
 */
class SuccessResult(
    override val request: ImageRequest,
    val drawable: Any?,
    val memoryCacheKey: MemoryCache.Key?,
    val dataSource: DataSource,
    val isPlaceholderMemoryCacheKeySet: Boolean,
    val isSampled: Boolean
) : ImageResult() {

    /** Результат как растровое изображение, если он им является. */
    val imageBitmap: ImageBitmap?
        get() = drawable as? ImageBitmap

    /** Результат как painter, если он им является. */
    val painter: Painter?
        get() = drawable as? Painter

    override val metadata: Metadata =
        Metadata(memoryCacheKey, isSampled, dataSource, isPlaceholderMemoryCacheKeySet)
}

/**
 * Неудачная загрузка (нет данных, не удалось скачать или декодировать).
 * Исключение не выбрасывается — вызывающий код показывает error/fallback painter.
 */
class ErrorResult(
    override val request: ImageRequest,
    val throwable: Throwable
) : ImageResult() {

    override val metadata: Metadata =
        Metadata(null, false, null, false)
}

/** Псевдоним для читаемости: неуспешный результат == failure. */
typealias FailureResult = ErrorResult

/**
 * Метаданные результата загрузки (аналог coil.request.Metadata).
 */
data class Metadata(
    val memoryCacheKey: MemoryCache.Key?,
    val isSampled: Boolean,
    val dataSource: DataSource?,
    val isPlaceholderMemoryCacheKeySet: Boolean
)
