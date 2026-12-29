package coil.compose

import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import coil.ImageLoader
import coil.decode.DataSource
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.launch

/**
 * Загрузка и показ изображения (аналог coil.compose.AsyncImage из Coil 2).
 *
 * Простая перегрузка использует загрузчик-синглтон приложения (Context.imageLoader);
 * запрос создаётся из [model], если это не готовый ImageRequest.
 */
@Composable
fun AsyncImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    placeholder: Painter? = null,
    error: Painter? = null,
    fallback: Painter? = null,
    onLoading: ((AsyncImagePainter.State.Loading) -> Unit)? = null,
    onSuccess: ((AsyncImagePainter.State.Success) -> Unit)? = null,
    onError: ((AsyncImagePainter.State.Error) -> Unit)? = null,
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = DefaultAlpha,
    colorFilter: ColorFilter? = null,
    filterQuality: FilterQuality = DefaultFilterQuality
) {
    val imageLoader = android.content.Context.getApplication().imageLoader
    AsyncImage(
        model = model,
        contentDescription = contentDescription,
        imageLoader = imageLoader,
        transform = { state ->
            when (state) {
                is AsyncImagePainter.State.Loading -> onLoading?.invoke(state)
                is AsyncImagePainter.State.Success -> onSuccess?.invoke(state)
                is AsyncImagePainter.State.Error -> onError?.invoke(state)
                AsyncImagePainter.State.Empty -> Unit
            }
            state
        },
        onState = null,
        modifier = modifier,
        placeholder = placeholder,
        error = error,
        fallback = fallback,
        alignment = alignment,
        contentScale = contentScale,
        alpha = alpha,
        colorFilter = colorFilter,
        filterQuality = filterQuality
    )
}

/**
 * Полная перегрузка с явным загрузчиком, преобразованием состояния ([transform])
 * и наблюдателем состояния ([onState]).
 */
@Composable
fun AsyncImage(
    model: Any?,
    contentDescription: String?,
    imageLoader: ImageLoader,
    transform: (AsyncImagePainter.State) -> AsyncImagePainter.State = AsyncImagePainter.DefaultTransform,
    onState: ((AsyncImagePainter.State) -> Unit)? = null,
    modifier: Modifier = Modifier,
    placeholder: Painter? = null,
    error: Painter? = null,
    fallback: Painter? = null,
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = DefaultAlpha,
    colorFilter: ColorFilter? = null,
    filterQuality: FilterQuality = DefaultFilterQuality
) {
    // Готовый ImageRequest используется как есть; остальные модели превращаются в запрос.
    val request = remember(model) {
        (model as? ImageRequest)
            ?: ImageRequest.Builder(android.content.Context.getApplication())
                .data(model)
                .crossfade(imageLoader.crossfadeMillis)
                .build()
    }
    val painterHolder = remember(request) { AsyncImagePainter() }

    // «Мгновенная» подсказка из кэша по placeholderMemoryCacheKey — видна, пока грузится полная версия.
    val placeholderCachedPainter: Painter? = remember(request, imageLoader) {
        val key = request.placeholderMemoryCacheKey ?: return@remember null
        val cached = imageLoader.memoryCache.getValue(key) ?: return@remember null
        staticPainter(cached.value, filterQuality)
    }
    // Синхронное попадание в кэш памяти (как в Coil 2): картинка доступна с первого кадра
    // без вспышки Loading и без лишнего перезапуска корутины.
    val memoryCachedSuccess: AsyncImagePainter.State.Success? = remember(request, imageLoader) {
        if (!request.memoryCachePolicy.readEnabled) return@remember null
        val key = request.effectiveMemoryCacheKey() ?: return@remember null
        val cached = imageLoader.memoryCache.getValue(key) ?: return@remember null
        val result = SuccessResult(
            request = request,
            drawable = cached.value,
            memoryCacheKey = MemoryCache.Key(key),
            dataSource = DataSource.MEMORY_CACHE,
            isPlaceholderMemoryCacheKeySet = request.placeholderMemoryCacheKey != null,
            isSampled = false
        )
        AsyncImagePainter.State.Success(result, staticPainter(cached.value, filterQuality))
    }
    var state by remember(request, imageLoader) {
        mutableStateOf<AsyncImagePainter.State>(
            memoryCachedSuccess ?: AsyncImagePainter.State.Loading(placeholderCachedPainter ?: placeholder)
        )
    }
    SideEffect { painterHolder.state = state }

    val scope = rememberCoroutineScope()
    DisposableEffect(request, imageLoader) {
        if (memoryCachedSuccess != null && request.listener == null) {
            onState?.invoke(memoryCachedSuccess)
            onDispose { }
        } else {
            val job = scope.launch {
                val result = imageLoader.execute(request)
                state = when (result) {
                    is SuccessResult -> AsyncImagePainter.State.Success(
                        result,
                        staticPainter(result.drawable, filterQuality)
                    )
                    is ErrorResult -> AsyncImagePainter.State.Error(result, error ?: fallback)
                }
                onState?.invoke(state)
            }
            onDispose { job.cancel() }
        }
    }

    val transformed = transform(state)
    val resolvedPainter = resolvePainter(transformed, error, fallback, placeholder, filterQuality)
    val loadingPainter = placeholderCachedPainter ?: placeholder

    // Кроссфейд: плавное появление загруженного изображения поверх предыдущего состояния.
    val crossfadeMillis = request.crossfadeMillis
    val fadeFraction = remember(request) { mutableFloatStateOf(1f) }
    LaunchedEffect(transformed, crossfadeMillis) {
        if (transformed is AsyncImagePainter.State.Success && crossfadeMillis > 0) {
            var startNanos = 0L
            while (fadeFraction.floatValue < 1f) {
                withFrameNanos { now ->
                    if (startNanos == 0L) startNanos = now
                    fadeFraction.floatValue =
                        ((now - startNanos) / (crossfadeMillis * 1_000_000f)).coerceAtMost(1f)
                }
            }
        } else {
            fadeFraction.floatValue = 1f
        }
    }

    val painter = if (transformed is AsyncImagePainter.State.Success && fadeFraction.floatValue < 1f) {
        remember(resolvedPainter, loadingPainter) { CrossfadePainter(resolvedPainter, loadingPainter) { fadeFraction.floatValue } }
    } else {
        resolvedPainter
    }
    Image(
        painter = painter,
        contentDescription = contentDescription,
        modifier = modifier,
        alignment = alignment,
        contentScale = contentScale,
        alpha = alpha,
        colorFilter = colorFilter
    )
}

/**
 * Painter для состояния: Success — по значению результата, иначе цепочка error → fallback → placeholder.
 */
@Composable
private fun resolvePainter(
    state: AsyncImagePainter.State,
    error: Painter?,
    fallback: Painter?,
    placeholder: Painter?,
    filterQuality: FilterQuality
): Painter = when (state) {
    is AsyncImagePainter.State.Success -> when (val value = state.result.drawable) {
        is Painter -> value
        is ImageVector -> rememberVectorPainter(value)
        is ImageBitmap -> remember(value, filterQuality) {
            BitmapPainter(value, filterQuality = filterQuality)
        }
        else -> remember { ColorPainter(Color.Transparent) }
    }
    is AsyncImagePainter.State.Error -> state.painter ?: error ?: fallback
        ?: remember { ColorPainter(Color.Transparent) }
    is AsyncImagePainter.State.Loading -> state.painter ?: placeholder ?: fallback
        ?: remember { ColorPainter(Color.Transparent) }
    AsyncImagePainter.State.Empty -> fallback ?: remember { ColorPainter(Color.Transparent) }
}

/** Painter, который можно создать вне композиции; для вектора вернёт null — его рисует композиция. */
private fun staticPainter(value: Any?, filterQuality: FilterQuality): Painter? = when (value) {
    is Painter -> value
    is ImageBitmap -> BitmapPainter(value, filterQuality = filterQuality)
    else -> null
}

/**
 * Painter кроссфейда: рисует загруженное изображение с нарастающей прозрачностью,
 * а под ним — предыдущее состояние (placeholder), пока fade не завершится.
 */
private class CrossfadePainter(
    private val top: Painter,
    private val underlay: Painter?,
    private val fade: () -> Float
) : Painter() {

    override val intrinsicSize: Size
        get() = top.intrinsicSize

    override fun DrawScope.onDraw() {
        val fraction = fade()
        if (underlay != null && fraction < 1f) {
            with(underlay) { draw(size) }
            with(top) { draw(size, alpha = fraction) }
        } else {
            with(top) { draw(size) }
        }
    }
}
