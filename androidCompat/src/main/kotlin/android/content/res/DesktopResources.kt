package android.content.res

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorDrawableLoader
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.shared.DesktopResourceTable
import org.jetbrains.skia.Image
import java.io.File
import java.io.InputStream

/**
 * Ресурсы приложения на Desktop.
 *
 * Таблица «id → файл» генерируется задачей generateDesktopR из shared/src/androidMain/res,
 * а сами файлы (drawable, raw, mipmap) лежат в classpath рядом с этим классом: тот же R-класс
 * и те же картинки, что и на Android.
 */
internal object DesktopResources {
    class Entry(val id: Int, val type: String, val name: String, val path: String) {
        val isXml: Boolean get() = path.endsWith(".xml", ignoreCase = true)
    }

    private val entries: List<Entry> by lazy {
        DesktopResourceTable.entries.map { Entry(it.id, it.type, it.name, it.path) }
    }
    private val byId: Map<Int, Entry> by lazy { entries.associateBy { it.id } }
    private val byName: Map<String, Entry> by lazy { entries.associateBy { "${it.type}/${it.name}" } }

    fun entry(id: Int): Entry? = byId[id]

    /** Аналог Resources.getIdentifier(name, defType, defPackage): 0, если ресурса нет. */
    fun identifier(name: String?, type: String?): Int =
        if (name == null || type == null) 0 else byName["$type/$name"]?.id ?: 0

    fun open(id: Int): InputStream? = entry(id)?.let { open(it) }

    private fun open(entry: Entry): InputStream? = classLoader().getResourceAsStream(entry.path)

    fun openBytes(id: Int): ByteArray? = open(id)?.use { it.readBytes() }

    /**
     * Открывает ресурс как файловый дескриптор: ресурс извлекается в кэш (и переиспользуется,
     * пока размер совпадает) — так же, как raw-ресурсы отдают через AssetFileDescriptor.
     */
    fun openFd(id: Int): AssetFileDescriptor? {
        val entry = entry(id) ?: return null
        val bytes = openBytes(id) ?: return null
        val cacheDir = File(AndroidCompatEnv.cacheDir, "res").apply { mkdirs() }
        val extension = entry.path.substringAfterLast('.', "bin")
        val file = File(cacheDir, "${entry.type}_${entry.name}.$extension")
        if (!file.isFile || file.length() != bytes.size.toLong()) file.writeBytes(bytes)
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return AssetFileDescriptor(pfd, 0, file.length())
    }

    /** Декодированный растр (PNG/JPG/WebP); null для xml и неизвестных ресурсов. */
    fun imageBitmap(id: Int): ImageBitmap? {
        val entry = entry(id) ?: return null
        if (entry.isXml) return null
        val bytes = openBytes(id) ?: return null
        return runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }
            .onFailure { Log.w("Resources", "Cannot decode drawable ${entry.name}", it) }
            .getOrNull()
    }

    /** VectorDrawable → ImageVector; null, если ресурс — не вектор или его не удалось разобрать. */
    fun imageVector(id: Int): ImageVector? {
        val entry = entry(id) ?: return null
        if (!entry.isXml) return null
        return open(entry)?.use { stream ->
            runCatching { VectorDrawableLoader.load(stream, entry.name) }
                .onFailure { Log.w("Resources", "Cannot parse vector drawable ${entry.name}", it) }
                .getOrNull()
        }
    }

    private fun classLoader(): ClassLoader =
        Thread.currentThread().contextClassLoader ?: DesktopResources::class.java.classLoader
}
