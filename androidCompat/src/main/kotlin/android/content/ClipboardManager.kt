package android.content

import android.net.Uri
import com.myplayer.app.compat.AndroidCompatEnv
import java.awt.Toolkit
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

/**
 * Desktop-реализация android.content.ClipboardManager поверх системного буфера обмена
 * (Wayland/X11 — через JDK, Windows — Win32 clipboard).
 */
class ClipboardManager internal constructor() {
    fun interface OnPrimaryClipChangedListener {
        fun onPrimaryClipChanged()
    }

    private val listeners = CopyOnWriteArrayList<OnPrimaryClipChangedListener>()

    private val systemClipboard: Clipboard
        get() = Toolkit.getDefaultToolkit().systemClipboard

    /** Операции с буфером обмена выполняются на UI-потоке — как и на Android в главном потоке. */
    private fun <T> onEdt(block: () -> T): T {
        if (SwingUtilities.isEventDispatchThread()) return block()
        var result: Any? = null
        var failure: Throwable? = null
        try {
            SwingUtilities.invokeAndWait {
                try {
                    result = block()
                } catch (t: Throwable) {
                    failure = t
                }
            }
        } catch (e: Exception) {
            throw java.io.IOException("Clipboard operation interrupted", e)
        }
        failure?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    fun setPrimaryClip(clip: ClipData?) {
        val data = clip ?: throw IllegalArgumentException("clip is null")
        onEdt {
            systemClipboard.setContents(data.toTransferable(), null)
            notifyChanged()
        }
    }

    fun clearPrimaryClip() {
        onEdt {
            systemClipboard.setContents(StringSelection(""), null)
            notifyChanged()
        }
    }

    fun getPrimaryClip(): ClipData? = onEdt { readSystemClipboard() }

    fun getPrimaryClipDescription(): ClipDescription? = getPrimaryClip()?.let { ClipDescription(it.label, mimeTypesOf(it)) }

    fun hasPrimaryClip(): Boolean = onEdt {
        systemClipboard.isDataFlavorAvailable(DataFlavor.stringFlavor) ||
            systemClipboard.isDataFlavorAvailable(DataFlavor.imageFlavor) ||
            systemClipboard.isDataFlavorAvailable(DataFlavor.javaFileListFlavor)
    }

    fun hasPrimaryClip(mimeTypes: Array<String>): Boolean {
        val clip = getPrimaryClip() ?: return false
        val actual = mimeTypesOf(clip)
        return mimeTypes.any { wanted -> actual.any { it.equals(wanted, ignoreCase = true) } }
    }

    fun getText(): CharSequence? = getPrimaryClip()?.getItemAt(0)?.coerceToText(null)

    fun setText(text: CharSequence?) = setPrimaryClip(ClipData.newPlainText("", text))

    fun addPrimaryClipChangedListener(listener: OnPrimaryClipChangedListener?) {
        listener?.let { if (it !in listeners) listeners.add(it) }
    }

    fun removePrimaryClipChangedListener(listener: OnPrimaryClipChangedListener?) {
        listeners.remove(listener)
    }

    private fun notifyChanged() {
        val snapshot = listeners.toList()
        if (snapshot.isNotEmpty()) AndroidCompatEnv.runOnMain { snapshot.forEach { it.onPrimaryClipChanged() } }
    }

    private fun mimeTypesOf(clip: ClipData): Array<String> = Array(clip.getItemCount()) { i ->
        val item = clip.getItemAt(i)
        when {
            item.getText() != null -> ClipDescription.MIMETYPE_TEXT_PLAIN
            item.getUri() != null -> Uris.mimeTypeOf(item.getUri()?.lastPathSegment ?: "") ?: "application/octet-stream"
            else -> ClipDescription.MIMETYPE_TEXT_INTENT
        }
    }.distinct().toTypedArray()

    /** Читает содержимое системного буфера: текст, список файлов или изображение (сохраняется в кэш). */
    private fun readSystemClipboard(): ClipData? {
        val cb = systemClipboard
        try {
            if (cb.isDataFlavorAvailable(DataFlavor.javaFileListFlavor)) {
                @Suppress("UNCHECKED_CAST")
                val files = cb.getData(DataFlavor.javaFileListFlavor) as? List<File> ?: return null
                if (files.isEmpty()) return null
                return ClipData.of(
                    files.first().name,
                    ClipDescription("", arrayOf(ClipDescription.MIMETYPE_TEXT_URILIST)),
                    files.map { ClipData.Item(Uri.fromFile(it)) }.toMutableList()
                )
            }
            if (cb.isDataFlavorAvailable(DataFlavor.stringFlavor)) {
                val text = cb.getData(DataFlavor.stringFlavor) as? String ?: return null
                return ClipData.newPlainText("", text)
            }
            if (cb.isDataFlavorAvailable(DataFlavor.imageFlavor)) {
                val image = cb.getData(DataFlavor.imageFlavor) as? BufferedImage ?: return null
                val out = File(AndroidCompatEnv.cacheDir, "clipboard_${System.currentTimeMillis()}.png")
                ImageIO.write(image, "png", out)
                return ClipData.newUri(Context.getApplication(), "image", Uri.fromFile(out))
            }
        } catch (e: Exception) {
            android.util.Log.w("ClipboardManager", "Cannot read system clipboard", e)
        }
        return null
    }

    private fun ClipData.toTransferable(): Transferable {
        val first = getItemAt(0)
        val flavors: List<DataFlavor> = when {
            first.getUri() != null -> listOf(DataFlavor.javaFileListFlavor, DataFlavor.stringFlavor)
            else -> listOf(DataFlavor.stringFlavor)
        }
        return object : Transferable {
            override fun getTransferDataFlavors(): Array<DataFlavor> = flavors.toTypedArray()
            override fun isDataFlavorSupported(flavor: DataFlavor?): Boolean = flavor in flavors

            @Throws(java.io.IOException::class, java.awt.datatransfer.UnsupportedFlavorException::class)
            override fun getTransferData(flavor: DataFlavor?): Any {
                if (!isDataFlavorSupported(flavor)) throw java.awt.datatransfer.UnsupportedFlavorException(flavor)
                return when (flavor) {
                    DataFlavor.javaFileListFlavor -> (0 until getItemCount()).mapNotNull { getItemAt(it).getUri()?.let { u -> Uris.toFileOrNull(u) } }
                    else -> (0 until getItemCount()).joinToString("\n") { getItemAt(it).coerceToText(null).toString() }
                }
            }
        }
    }
}
