package coil

import android.content.Context
import com.myplayer.app.compat.AndroidCompatEnv

/**
 * Интерфейс Application-класса, создающего загрузчик со своими настройками
 * (аналог coil.ImageLoaderFactory из Coil 2).
 */
interface ImageLoaderFactory {

    /** Создаёт загрузчик приложения; вызывается один раз при первом обращении к [imageLoader]. */
    fun newImageLoader(): ImageLoader
}

/**
 * Загрузчик-синглтон приложения (аналог свойства Context.imageLoader из Coil 2):
 * создаётся при первом обращении и переиспользуется всеми контекстами.
 * Если контекст приложения реализует [ImageLoaderFactory], загрузчик строится им,
 * иначе — со стандартными настройками (память до 64 МиБ, диск в cacheDir/coil_disk_cache).
 */
val Context.imageLoader: ImageLoader
    get() = ImageLoaderHolder.obtain(this)

/** При сворачивании не создаём загрузчик, если им ещё не пользовались. */
fun trimDesktopImages(bytes: Long) = ImageLoaderHolder.trim(bytes)

/** Хранилище синглтона загрузчика. */
internal object ImageLoaderHolder {

    @Volatile
    private var singleton: ImageLoader? = null

    fun trim(bytes: Long) {
        singleton?.memoryCache?.trimToSize(bytes)
    }

    fun obtain(context: Context): ImageLoader = singleton ?: synchronized(this) {
        singleton ?: create(context).also { singleton = it }
    }

    private fun create(context: Context): ImageLoader {
        val appContext = context.applicationContext
        val factory = appContext as? ImageLoaderFactory
            ?: AndroidCompatEnv.appContext as? ImageLoaderFactory
        return factory?.newImageLoader() ?: ImageLoader.Builder(appContext).build()
    }
}
