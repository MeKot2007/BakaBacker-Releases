package android.content.res

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorDrawableLoader
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.renderComposeScene
import androidx.compose.ui.unit.Density
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.shared.DesktopResourceTable
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import javax.imageio.ImageIO
import kotlin.math.roundToInt

/**
 * Ресурсы приложения на Desktop.
 *
 * Таблица «id → файл» генерируется задачей generateDesktopR из shared/src/androidMain/res,
 * а сами файлы (drawable, raw, mipmap) лежат в classpath рядом с этим классом: тот же R-класс
 * и те же картинки, что и на Android. Цвета — из каталога values.
 */
internal object DesktopResources {
    private const val TAG = "Resources"

    /** Размер, в котором адаптивный значок собирается для окна (с запасом под крупные значки ОС). */
    private const val WINDOW_ICON_SIZE = 256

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

    /** Цвет из каталога values (ARGB); null — такого цвета нет. */
    fun color(name: String): Int? = DesktopResourceTable.colors[name]

    /**
     * Адаптивный значок (mipmap-anydpi-v26), собранный в растр [size]×[size] пикселей так, как его
     * показывает лаунчер: фон и передний план занимают в 1.5 раза большую площадь, чем видимая
     * часть, — остаётся середина. null — ресурс не адаптивный значок либо его не удалось собрать.
     */
    fun adaptiveIcon(id: Int, size: Int): ImageBitmap? {
        val entry = entry(id) ?: return null
        if (!entry.isXml) return null
        val xml = openBytes(id)?.decodeToString() ?: return null
        if (!xml.contains("<adaptive-icon")) return null
        val background = layerOf(xml, "background")
        val foreground = layerOf(xml, "foreground")
        if (background == null || foreground == null) {
            Log.w(TAG, "Adaptive icon ${entry.name} has no background or foreground layer")
            return null
        }
        val layerSize = (size * 108f / 72f).roundToInt()
        val inset = (layerSize - size) / 2
        val canvasSize = size + 2 * inset
        val layer = Surface.makeRasterN32Premul(canvasSize, canvasSize) ?: return null
        val bounds = Rect.makeXYWH(0f, 0f, canvasSize.toFloat(), canvasSize.toFloat())
        if (background.type == "color") {
            val paint = Paint()
            paint.color = color(background.name) ?: run {
                Log.w(TAG, "Adaptive icon ${entry.name}: color ${background.name} is not found")
                return null
            }
            layer.canvas.drawRect(bounds, paint)
        } else if (!drawLayer(layer.canvas, entry, background, bounds)) {
            return null
        }
        if (!drawLayer(layer.canvas, entry, foreground, bounds)) return null
        val visible = Surface.makeRasterN32Premul(size, size) ?: return null
        visible.canvas.drawImageRect(
            layer.makeImageSnapshot(),
            Rect.makeXYWH(inset.toFloat(), inset.toFloat(), size.toFloat(), size.toFloat()),
            Rect.makeXYWH(0f, 0f, size.toFloat(), size.toFloat()),
            SamplingMode.MITCHELL,
            Paint(),
            false
        )
        return visible.makeImageSnapshot().toComposeImageBitmap()
    }

    /** Ссылка на слой адаптивного значка: тип и имя ресурса из android:drawable. */
    private class LayerReference(val type: String, val name: String)

    private val layerPattern = Regex("<(background|foreground)\\s+android:drawable=\"@([a-z]+)/([A-Za-z0-9_.]+)\"")

    private fun layerOf(xml: String, tag: String): LayerReference? =
        layerPattern.findAll(xml).firstOrNull { it.groupValues[1] == tag }
            ?.let { LayerReference(it.groupValues[2], it.groupValues[3]) }

    /** Рисует слой (растр либо VectorDrawable) на всю область [dst]; false — ресурс слоя не читается. */
    private fun drawLayer(canvas: org.jetbrains.skia.Canvas, owner: Entry, layer: LayerReference, dst: Rect): Boolean {
        val layerId = identifier(layer.name, layer.type)
        val layerEntry = entry(layerId)
        if (layerEntry == null) {
            Log.w(TAG, "Adaptive icon ${owner.name}: layer ${layer.type}/${layer.name} is not found")
            return false
        }
        val image = if (layerEntry.isXml) {
            imageVector(layerId)
                ?.let { vector -> vectorBitmap(vector, dst.width.roundToInt(), dst.height.roundToInt()) }
                ?.let { Image.makeFromBitmap(it.asSkiaBitmap()) }
        } else {
            openBytes(layerId)?.let { runCatching { Image.makeFromEncoded(it) }.getOrNull() }
        }
        if (image == null) {
            Log.w(TAG, "Adaptive icon ${owner.name}: cannot decode layer ${layer.type}/${layer.name}")
            return false
        }
        canvas.drawImageRect(
            image,
            Rect.makeXYWH(0f, 0f, image.width.toFloat(), image.height.toFloat()),
            dst,
            SamplingMode.MITCHELL,
            Paint(),
            false
        )
        return true
    }

    /**
     * Рисует VectorDrawable в прозрачный растр [width]×[height] (с сохранением пропорций) настоящим
     * композиционным конвейером — вне композиции вызывающего кода; null — нарисовать не удалось.
     */
    fun vectorBitmap(vector: ImageVector, width: Int, height: Int): ImageBitmap? = runCatching {
        renderComposeScene(width = width.coerceAtLeast(1), height = height.coerceAtLeast(1), density = Density(1f)) {
            Image(painter = rememberVectorPainter(vector), contentDescription = null, modifier = Modifier.fillMaxSize())
        }.toComposeImageBitmap()
    }.onFailure { Log.w(TAG, "Cannot render vector ${vector.name}", it) }.getOrNull()

    /**
     * Значок окна для ресурса [resourceId]: адаптивный собирается из слоёв, растр берётся в его
     * размере (крупнее [WINDOW_ICON_SIZE] уменьшается). null — ресурс не читается.
     */
    fun windowIcon(resourceId: Int): BufferedImage? = iconPng(resourceId)?.let { ImageIO.read(ByteArrayInputStream(it)) }

    /** Значок приложения в PNG — для трея, уведомлений ОС и ярлыков. */
    fun iconPng(resourceId: Int): ByteArray? = iconBitmap(resourceId)?.let { bitmap ->
        Image.makeFromBitmap(bitmap.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)?.bytes
    }

    /** Растр значка не крупнее [WINDOW_ICON_SIZE]: адаптивный значок по слоям либо обычная картинка. */
    private fun iconBitmap(resourceId: Int): ImageBitmap? = runCatching {
        val source = adaptiveIcon(resourceId, WINDOW_ICON_SIZE) ?: imageBitmap(resourceId) ?: return null
        val largest = maxOf(source.width, source.height)
        val bitmap = if (largest <= WINDOW_ICON_SIZE) source else {
            val scale = WINDOW_ICON_SIZE.toFloat() / largest
            val width = (source.width * scale).roundToInt().coerceAtLeast(1)
            val height = (source.height * scale).roundToInt().coerceAtLeast(1)
            val surface = Surface.makeRasterN32Premul(width, height) ?: return null
            surface.canvas.drawImageRect(
                Image.makeFromBitmap(source.asSkiaBitmap()),
                Rect.makeXYWH(0f, 0f, source.width.toFloat(), source.height.toFloat()),
                Rect.makeXYWH(0f, 0f, width.toFloat(), height.toFloat()),
                SamplingMode.MITCHELL,
                Paint(),
                false
            )
            surface.makeImageSnapshot().toComposeImageBitmap()
        }
        bitmap
    }.onFailure { Log.w(TAG, "Cannot make window icon from resource #${Integer.toHexString(resourceId)}", it) }
        .getOrNull()

    private fun classLoader(): ClassLoader =
        Thread.currentThread().contextClassLoader ?: DesktopResources::class.java.classLoader
}
