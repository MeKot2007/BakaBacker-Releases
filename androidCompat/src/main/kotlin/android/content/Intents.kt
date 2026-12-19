package android.content

import android.net.Uri
import android.os.Bundle
import com.myplayer.app.compat.AndroidCompatEnv
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage
import java.io.IOException
import java.net.URI
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

/**
 * Исполнение Intent'ов на Desktop.
 *
 *  - ACTION_VIEW / ACTION_EDIT открывают ссылки и файлы системными приложениями;
 *  - ACTION_SEND копирует текст, изображение или путь к файлу в буфер обмена — настольный аналог «поделиться»;
 *  - экраны системных настроек Android на ПК не существуют — такие Intent'ы просто фиксируются в логе.
 */
internal object Intents {
    fun startActivity(context: Context, intent: Intent, options: Bundle?) {
        AndroidCompatEnv.intentHandler?.let { handler ->
            if (runCatching { handler(intent) }.getOrDefault(false)) return
        }
        when (intent.action) {
            Intent.ACTION_CHOOSER ->
                intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let { startActivity(context, it, null) }
            Intent.ACTION_VIEW, Intent.ACTION_EDIT -> openUri(intent.data)
            Intent.ACTION_SEND -> share(intent)
            Intent.ACTION_SEND_MULTIPLE -> shareMultiple(intent)
            Intent.ACTION_SENDTO, Intent.ACTION_MAIN, Intent.ACTION_GET_CONTENT, Intent.ACTION_PICK -> openUri(intent.data)
            else -> android.util.Log.i("Intent", "Intent not applicable on desktop: ${intent.action} ${intent.data ?: ""}")
        }
    }

    private fun desktop(): Desktop {
        check(Desktop.isDesktopSupported()) { "java.awt.Desktop is not supported on this system" }
        return Desktop.getDesktop()
    }

    private fun openUri(uri: Uri?) {
        if (uri == null) return
        val url = Uris.toHttpUrlOrNull(uri)
        val file = Uris.toFileOrNull(uri)
        AndroidCompatEnv.ioExecutor.execute {
            try {
                when {
                    url != null -> desktop().browse(URI(url))
                    file != null -> {
                        if (file.exists()) desktop().open(file.canonicalFile)
                        else android.util.Log.w("Intent", "Cannot open, file not found: $file")
                    }
                    else -> android.util.Log.w("Intent", "Cannot open uri: $uri")
                }
            } catch (t: Throwable) {
                android.util.Log.w("Intent", "Failed to open $uri", t)
            }
        }
    }

    private fun share(intent: Intent) {
        val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        when {
            stream != null -> shareStream(stream, intent.type)
            text != null -> copyTextToClipboard(
                listOfNotNull(intent.getStringExtra(Intent.EXTRA_SUBJECT), text).joinToString("\n")
            )
            else -> android.util.Log.i("Intent", "Nothing to share in $intent")
        }
    }

    private fun shareMultiple(intent: Intent) {
        val streams = intent.getParcelableExtra<ArrayList<Uri>>(Intent.EXTRA_STREAM) ?: return
        for (stream in streams) shareStream(stream, intent.type)
    }

    private fun shareStream(stream: Uri, type: String?) {
        val file = Uris.toFileOrNull(stream)
        if (file == null || !file.isFile) {
            android.util.Log.w("Intent", "Cannot share non-file uri on desktop: $stream")
            return
        }
        val looksLikeImage = Uris.isImageMime(type) ||
            file.extension.lowercase() in setOf("png", "jpg", "jpeg", "gif", "bmp", "webp")
        if (looksLikeImage) {
            val image = try {
                ImageIO.read(file)
            } catch (e: IOException) {
                null
            }
            if (image != null) {
                copyImageToClipboard(image)
                return
            }
        }
        copyTextToClipboard(file.absolutePath)
    }

    private fun copyTextToClipboard(text: String) {
        AndroidCompatEnv.runOnMain {
            try {
                Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
                android.widget.Toast.makeText(null, "Скопировано в буфер обмена", android.widget.Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                android.util.Log.w("Intent", "System clipboard unavailable", e)
            }
        }
    }

    private fun copyImageToClipboard(image: BufferedImage) {
        try {
            SwingUtilities.invokeAndWait {
                try {
                    val transferable = object : Transferable {
                        override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(DataFlavor.imageFlavor)
                        override fun isDataFlavorSupported(flavor: DataFlavor?): Boolean = DataFlavor.imageFlavor.equals(flavor)
                        @Throws(UnsupportedFlavorException::class, IOException::class)
                        override fun getTransferData(flavor: DataFlavor?): Any {
                            if (!isDataFlavorSupported(flavor)) throw UnsupportedFlavorException(flavor)
                            return image
                        }
                    }
                    Toolkit.getDefaultToolkit().systemClipboard.setContents(transferable, null)
                    android.widget.Toast.makeText(null, "Изображение скопировано в буфер обмена", android.widget.Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    android.util.Log.w("Intent", "System clipboard unavailable", e)
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("Intent", "Failed to copy image to clipboard", e)
        }
    }
}
