package coil

import android.content.res.DesktopResources
import com.myplayer.app.compat.AndroidCompatEnv
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import coil.decode.DataSource
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import java.io.FileNotFoundException
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Тесты загрузчика изображений на реальных PNG-файлах (генерируются программно через Skia):
 * размеры, даунсэмплинг, кэш в памяти, поведение при ошибках.
 */
class ImageLoaderTest {

    private val testColor = 0xFFCC6633.toInt()

    /** Изолируем каталоги приложения (в т.ч. диск кэша по умолчанию) во временном каталоге. */
    @BeforeTest
    fun isolateAppDirs() {
        AndroidCompatEnv.init(dataDir = java.nio.file.Files.createTempDirectory("coil_env_test").toFile())
    }

    /** Создаёт PNG-файл размером width × height, залитый сплошным цветом. */
    private fun makePngFile(directory: File, name: String, width: Int, height: Int): File {
        val bitmap = Bitmap().apply {
            allocN32Pixels(width, height)
            erase(testColor)
        }
        val data = assertNotNull(Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG))
        val file = File(directory, name)
        file.writeBytes(data.bytes)
        return file
    }

    private fun newLoader(): ImageLoader = ImageLoader.Builder(android.content.Context()).build()

    private fun tempDir(): File = java.nio.file.Files.createTempDirectory("coil_test").toFile()

    @Test
    fun concurrentRequestsDecodeOnceAndSharePixels() = runBlocking {
        val loader = newLoader()
        val file = makePngFile(tempDir(), "shared.png", 1024, 1024)
        val request = ImageRequest.Builder(android.content.Context()).data(file).size(128).build()
        val results = List(24) { async { assertIs<SuccessResult>(loader.execute(request)) } }.awaitAll()
        assertEquals(1, results.count { it.dataSource == DataSource.DISK })
        assertEquals(23, results.count { it.dataSource == DataSource.MEMORY_CACHE })
        assertTrue(results.all { it.drawable === results.first().drawable })
        assertTrue(loader.memoryCache.maxSize <= 64L * 1024 * 1024)
        assertEquals(128 * 128 * 4L, loader.memoryCache.size)
        loader.shutdown()
    }

    @Test
    fun loadsPngFileAtOriginalSize() = runBlocking {
        val dir = tempDir()
        val file = makePngFile(dir, "cover_128x96.png", 128, 96)
        val loader = newLoader()
        val request = ImageRequest.Builder(android.content.Context())
            .data(file.absolutePath)
            .build()

        val result = loader.execute(request)

        val success = assertIs<SuccessResult>(result)
        val bitmap = assertNotNull(success.imageBitmap)
        assertEquals(128, bitmap.width)
        assertEquals(96, bitmap.height)
        assertEquals(DataSource.DISK, success.dataSource)
        assertFalse(success.isSampled)
        assertEquals(testColor, bitmap.asSkiaBitmap().getColor(5, 5))
        loader.shutdown()
    }

    @Test
    fun downsamplesBySize64() = runBlocking {
        val dir = tempDir()
        val file = makePngFile(dir, "cover_big.png", 128, 96)
        val loader = newLoader()
        val request = ImageRequest.Builder(android.content.Context())
            .data(file)
            .size(64)
            .build()

        val success = assertIs<SuccessResult>(loader.execute(request))
        val bitmap = assertNotNull(success.imageBitmap)
        // FIT: вписать 128x96 в 64x64 с сохранением пропорций -> 64x48
        assertEquals(64, bitmap.width)
        assertEquals(48, bitmap.height)
        assertTrue(success.isSampled)
        loader.shutdown()
    }

    @Test
    fun downsampleFillsBoundsWhenScaleFill() = runBlocking {
        val dir = tempDir()
        val file = makePngFile(dir, "cover_fill.png", 128, 96)
        val loader = newLoader()
        val request = ImageRequest.Builder(android.content.Context())
            .data(file)
            .size(64, 64)
            .scale(coil.size.Scale.FILL)
            .build()

        val success = assertIs<SuccessResult>(loader.execute(request))
        val bitmap = assertNotNull(success.imageBitmap)
        // FILL: фактор = max(64/128, 64/96) = 2/3 -> 85x64
        assertEquals(85, bitmap.width)
        assertEquals(64, bitmap.height)
        loader.shutdown()
    }

    @Test
    fun memoryCacheServesSecondRequestAfterFileDeleted() = runBlocking {
        val dir = tempDir()
        val file = makePngFile(dir, "cached.png", 64, 64)
        val loader = newLoader()
        val buildRequest: () -> ImageRequest = {
            ImageRequest.Builder(android.content.Context())
                .data(file)
                .size(64)
                .memoryCacheKey("art_test_64")
                .build()
        }

        val first = assertIs<SuccessResult>(loader.execute(buildRequest()))
        assertEquals(DataSource.DISK, first.dataSource)

        file.delete()

        val second = assertIs<SuccessResult>(loader.execute(buildRequest()))
        assertEquals(DataSource.MEMORY_CACHE, second.dataSource)
        assertEquals(64, assertNotNull(second.imageBitmap).width)
        assertEquals(first.memoryCacheKey, second.memoryCacheKey)
        loader.shutdown()
    }

    @Test
    fun derivedCacheKeyIsDataPlusSize() = runBlocking {
        val dir = tempDir()
        val file = makePngFile(dir, "keyed.png", 48, 48)
        val loader = newLoader()
        val request = ImageRequest.Builder(android.content.Context())
            .data(file)
            .size(48)
            .build()

        assertIs<SuccessResult>(loader.execute(request))
        val expectedKey = request.effectiveMemoryCacheKey()
        assertTrue(expectedKey!!.contains(file.absolutePath))
        assertTrue(expectedKey.endsWith("|48|48"))
        assertNotNull(loader.memoryCache.getValue(expectedKey))
        // Тот же файл без размера — другой ключ кэша.
        val originalKey = ImageRequest.Builder(android.content.Context())
            .data(file)
            .build()
            .effectiveMemoryCacheKey()
        assertTrue(originalKey!!.endsWith("|original"))
        assertNotEquals(expectedKey, originalKey)
        loader.shutdown()
    }

    @Test
    fun explicitMemoryCacheKeyWinsOverDerived() = runBlocking {
        val dir = tempDir()
        val file = makePngFile(dir, "explicit.png", 32, 32)
        val loader = newLoader()
        val request = ImageRequest.Builder(android.content.Context())
            .data(file)
            .memoryCacheKey("custom_key")
            .build()

        assertIs<SuccessResult>(loader.execute(request))
        assertEquals("custom_key", request.effectiveMemoryCacheKey())
        assertNotNull(loader.memoryCache.getValue("custom_key"))
        loader.shutdown()
    }

    @Test
    fun missingFileReturnsErrorResultInsteadOfThrowing() = runBlocking {
        val loader = newLoader()
        val request = ImageRequest.Builder(android.content.Context())
            .data("/nonexistent/path/cover.png")
            .build()

        val result = loader.execute(request)
        val error = assertIs<ErrorResult>(result)
        assertIs<FileNotFoundException>(error.throwable)
        loader.shutdown()
    }

    @Test
    fun nullDataReturnsErrorResult() = runBlocking {
        val loader = newLoader()
        val request = ImageRequest.Builder(android.content.Context())
            .data(null)
            .build()

        val error = assertIs<ErrorResult>(loader.execute(request))
        assertIs<IllegalArgumentException>(error.throwable)
        loader.shutdown()
    }

    @Test
    fun unsupportedDataTypeReturnsErrorResult() = runBlocking {
        val loader = newLoader()
        val request = ImageRequest.Builder(android.content.Context())
            .data(listOf(1, 2, 3))
            .build()

        val error = assertIs<ErrorResult>(loader.execute(request))
        assertIs<IllegalArgumentException>(error.throwable)
        loader.shutdown()
    }

    @Test
    fun imageBitmapDataPassesThroughWithoutDecoding() = runBlocking {
        val bitmap = Bitmap().apply {
            allocN32Pixels(10, 6)
            erase(testColor)
        }
        val imageBitmap: ImageBitmap = bitmap.asComposeImageBitmap()
        val loader = newLoader()
        val request = ImageRequest.Builder(android.content.Context())
            .data(imageBitmap)
            .build()

        val success = assertIs<SuccessResult>(loader.execute(request))
        assertEquals(DataSource.MEMORY, success.dataSource)
        assertEquals(imageBitmap, success.imageBitmap)
        loader.shutdown()
    }

    @Test
    fun drawableResourceIntIdLoadsRaster() = runBlocking {
        val resId = DesktopResources.identifier("coin_texture", "drawable")
        assertNotEquals(0, resId, "Ресурс coin_texture должен быть в таблице desktop-ресурсов")
        val loader = newLoader()
        val request = ImageRequest.Builder(android.content.Context())
            .data(resId)
            .build()

        val success = assertIs<SuccessResult>(loader.execute(request))
        val bitmap = assertNotNull(success.imageBitmap)
        assertTrue(bitmap.width > 0 && bitmap.height > 0)
        loader.shutdown()
    }

    @Test
    fun drawableResourceXmlStaysVector() = runBlocking {
        val resId = DesktopResources.identifier("gacha_frame_3", "drawable")
        assertNotEquals(0, resId, "Ресурс gacha_frame_3 должен быть в таблице desktop-ресурсов")
        val loader = newLoader()
        val request = ImageRequest.Builder(android.content.Context())
            .data(resId)
            .build()

        val success = assertIs<SuccessResult>(loader.execute(request))
        // Вектор не превращается в ImageBitmap — остаётся ImageVector, painter строится в композиции.
        assertNull(success.imageBitmap)
        assertTrue(success.drawable is androidx.compose.ui.graphics.vector.ImageVector)
        loader.shutdown()
    }

    @Test
    fun builderCrossfadeVariants() {
        val context = android.content.Context()
        assertEquals(0, ImageRequest.Builder(context).crossfade(false).build().crossfadeMillis)
        assertEquals(100, ImageRequest.Builder(context).crossfade(true).build().crossfadeMillis)
        assertEquals(280, ImageRequest.Builder(context).crossfade(280).build().crossfadeMillis)
        assertEquals(0, ImageLoader.Builder(context).crossfade(false).build().crossfadeMillis)
        assertEquals(100, ImageLoader.Builder(context).crossfade(true).build().crossfadeMillis)
    }

    @Test
    fun builderSizeVariants() {
        val context = android.content.Context()
        assertEquals(coil.size.Size(64, 64), ImageRequest.Builder(context).size(64).build().size)
        assertEquals(coil.size.Size(48, 32), ImageRequest.Builder(context).size(48, 32).build().size)
        assertEquals(coil.size.Size.ORIGINAL, ImageRequest.Builder(context).build().size)
    }

    @Test
    fun requestBuilderFlagsAreStored() {
        val request = ImageRequest.Builder(android.content.Context())
            .data("x")
            .allowHardware(false)
            .allowRgb565(true)
            .memoryCachePolicy(coil.request.CachePolicy.DISABLED)
            .diskCachePolicy(coil.request.CachePolicy.READ_ONLY)
            .placeholderMemoryCacheKey("hint")
            .build()
        assertEquals(false, request.allowHardware)
        assertEquals(true, request.allowRgb565)
        assertEquals(coil.request.CachePolicy.DISABLED, request.memoryCachePolicy)
        assertEquals(coil.request.CachePolicy.READ_ONLY, request.diskCachePolicy)
        assertEquals("hint", request.placeholderMemoryCacheKey)
    }

    @Test
    fun imageRequestStructuralEqualityMatchesCoilSemantics() {
        val context = android.content.Context()
        val first = ImageRequest.Builder(context)
            .data("https://example.test/cover.jpg")
            .crossfade(180)
            .size(128, 128)
            .build()
        val same = ImageRequest.Builder(context)
            .data("https://example.test/cover.jpg")
            .crossfade(180)
            .size(128, 128)
            .build()
        val diffUrl = ImageRequest.Builder(context)
            .data("https://example.test/other.jpg")
            .crossfade(180)
            .size(128, 128)
            .build()
        val diffCrossfade = ImageRequest.Builder(context)
            .data("https://example.test/cover.jpg")
            .crossfade(0)
            .size(128, 128)
            .build()
        val diffPolicy = ImageRequest.Builder(context)
            .data("https://example.test/cover.jpg")
            .crossfade(180)
            .size(128, 128)
            .memoryCachePolicy(coil.request.CachePolicy.DISABLED)
            .build()

        assertEquals(first, same)
        assertEquals(first.hashCode(), same.hashCode())
        assertNotEquals(first, diffUrl)
        assertNotEquals(first, diffCrossfade)
        assertNotEquals(first, diffPolicy)
    }
}
