package coil

import android.content.Context
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import coil.disk.DiskCache
import coil.memory.MemoryCache
import org.jetbrains.skia.Bitmap
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Тесты кэшей: дискового (файлы, вытеснение по лимиту) и в памяти (вес в байтах). */
class CacheTest {

    private fun tempDir(): File = java.nio.file.Files.createTempDirectory("coil_cache_test").toFile()

    private fun memoryValue(weightBytes: Long): MemoryCache.Value {
        // 1 пиксель N32 = 4 байта, поэтому сторона = sqrt(weight / 4)
        val side = Math.sqrt(weightBytes / 4.0).toInt()
        val bitmap = Bitmap().apply {
            allocN32Pixels(side, side)
            erase(0xFF4477AA.toInt())
        }
        val bitmapValue: ImageBitmap = bitmap.asComposeImageBitmap()
        return MemoryCache.Value(bitmapValue, isSampled = true)
    }

    @Test
    fun diskCachePutGetRemoveClear() {
        val cache = DiskCache.Builder()
            .directory(tempDir())
            .maxSizeBytes(1024L * 1024L)
            .build()
        val data = ByteArray(256) { it.toByte() }

        assertTrue(cache.put("https://example.com/a.png", data))
        assertEquals(data.toList(), assertNotNull(cache.get("https://example.com/a.png")).toList())
        assertEquals(256L, cache.size)

        assertTrue(cache.remove("https://example.com/a.png"))
        assertNull(cache.get("https://example.com/a.png"))

        assertTrue(cache.put("https://example.com/b.png", data))
        cache.clear()
        assertEquals(0L, cache.size)
        assertNull(cache.get("https://example.com/b.png"))
    }

    @Test
    fun diskCacheEvictsOldestEntriesOverBudget() {
        val cache = DiskCache.Builder()
            .directory(tempDir())
            .maxSizeBytes(120L)
            .build()
        val data = ByteArray(100)
        // Лимит 120 при записях по 100 байт: каждая новая запись вытесняет все предыдущие
        // (100 -> 200 > 120 -> остаётся 100), порядок вытеснения — от самой старой записи.
        cache.put("k1", data)
        cache.put("k2", data)
        cache.put("k3", data)

        assertNull(cache.get("k1"))
        assertNull(cache.get("k2"))
        assertNotNull(cache.get("k3"))
        assertEquals(100L, cache.size)
    }

    @Test
    fun diskCacheKeepsWriteOrderWithinOneMillisecond() {
        val cache = DiskCache.Builder()
            .directory(tempDir())
            .maxSizeBytes(1_000_000L)
            .build()
        val keys = (1..50).map { "k$it" }
        keys.forEach { cache.put(it, ByteArray(100)) }
        // имя файла кэша — SHA-256 ключа
        val stamps = keys.map { key ->
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
            File(cache.directory, digest.joinToString("") { "%02x".format(it) }).lastModified()
        }
        assertEquals(stamps.size, stamps.toSet().size, "метки времени разных записей не совпадают")
        assertEquals(stamps.sorted(), stamps, "метки растут в порядке записи")
    }

    @Test
    fun diskCacheRejectsEmptyData() {
        val cache = DiskCache.Builder()
            .directory(tempDir())
            .maxSizeBytes(1024L)
            .build()
        assertFalse(cache.put("empty", ByteArray(0)))
        assertNull(cache.get("empty"))
    }

    @Test
    fun oversizedCoverDoesNotEvictThumbnails() {
        val cache = MemoryCache.Builder(Context()).maxSizeBytes(160L).build()
        cache.setValue("thumb", memoryValue(64L))
        cache.setValue("large", memoryValue(1024L))
        assertNotNull(cache.getValue("thumb"))
        assertNull(cache.getValue("large"))
        assertEquals(64L, cache.size)
    }

    @Test
    fun memoryCacheEvictsByWeightInBytes() {
        val cache = MemoryCache.Builder(Context())
            .maxSizeBytes(160L)
            .build()
        // 4x4 N32 = 64 байта: три элемента по 64 > лимита 160 -> вытесняется самый давний.
        cache.setValue("k1", memoryValue(64L))
        cache.setValue("k2", memoryValue(64L))
        cache.setValue("k3", memoryValue(64L))

        assertNull(cache.get(MemoryCache.Key("k1")))
        assertNotNull(cache.get(MemoryCache.Key("k2")))
        assertNotNull(cache.get(MemoryCache.Key("k3")))
        assertEquals(128L, cache.size)
    }

    @Test
    fun memoryCacheGetRefreshesRecency() {
        val cache = MemoryCache.Builder(Context())
            .maxSizeBytes(160L)
            .build()
        cache.setValue("k1", memoryValue(64L))
        cache.setValue("k2", memoryValue(64L))
        // Обращение делает k1 самым свежим: теперь вытеснится k2.
        assertNotNull(cache.get(MemoryCache.Key("k1")))
        cache.setValue("k3", memoryValue(64L))

        assertNotNull(cache.get(MemoryCache.Key("k1")))
        assertNull(cache.get(MemoryCache.Key("k2")))
        assertNotNull(cache.get(MemoryCache.Key("k3")))
    }

    @Test
    fun memoryCacheRemoveAndClear() {
        val cache = MemoryCache.Builder(Context()).maxSizeBytes(1024L).build()
        cache.setValue("k", memoryValue(64L))
        assertTrue(cache.remove(MemoryCache.Key("k")))
        assertFalse(cache.remove(MemoryCache.Key("k")))
        assertEquals(0L, cache.size)
        cache.setValue("k2", memoryValue(64L))
        cache.clear()
        assertEquals(0L, cache.size)
    }

    @Test
    fun memoryCacheMaxSizePercentUsesMaxHeap() {
        val cache = MemoryCache.Builder(Context()).maxSizePercent(0.25).build()
        val maxHeap = Runtime.getRuntime().maxMemory()
        assertTrue(cache.maxSize in 1L..maxHeap)
    }

    @Test
    fun memoryCacheValueWeightMatchesBitmapArea() {
        val value = memoryValue(64L)
        val bitmap = assertNotNull(value.value as? ImageBitmap)
        assertEquals(bitmap.width.toLong() * bitmap.height * 4L, value.sizeBytes)
        assertTrue(value.isSampled)
    }
}
