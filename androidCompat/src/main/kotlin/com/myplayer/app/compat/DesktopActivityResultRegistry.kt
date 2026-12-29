package com.myplayer.app.compat

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.Intents
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.activity.result.ActivityResultContract
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.contract.ActivityResultContracts
import javax.swing.JFileChooser
import javax.swing.filechooser.FileFilter

/**
 * Реестр результатов на Desktop: исполняет контракты общего кода.
 *
 *  - разрешения всегда предоставлены (синхронный результат, сюда не попадает);
 *  - выбор файла и папки открывает диалог Swing и возвращает file:// или tree content:// URI;
 *  - прочие Intent'ы исполняются общей механикой [Intents] (открыть ссылку, настройки и т.п.)
 *    и сразу возвращают RESULT_CANCELED — «активити для результата» на ПК нет.
 */
object DesktopActivityResultRegistry : ActivityResultRegistry() {

    private const val TAG = "ActivityResult"

    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "flac", "ogg", "oga", "opus", "m4a", "aac", "wav", "wv", "ape", "aiff", "alac"
    )
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "avif")
    private val TEXT_EXTENSIONS = setOf("txt", "lrc", "m3u", "m3u8", "json", "xml", "csv")
    private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "mov", "avi")

    override fun onLaunch(key: String, contract: ActivityResultContract<*, *>, input: Any?, options: Any?) {
        // Диалог Swing показывается только в UI-потоке (AWT EDT); туда же приходит и результат
        AndroidCompatEnv.runOnMain {
            val (resultCode, intent) = try {
                resolve(contract, input)
            } catch (t: Throwable) {
                Log.w(TAG, "Не удалось исполнить контракт ${contract.javaClass.simpleName}", t)
                Activity.RESULT_CANCELED to null
            }
            dispatchResult(key, resultCode, intent)
        }
    }

    private fun resolve(contract: ActivityResultContract<*, *>, input: Any?): Pair<Int, Intent?> = when {
        contract is ActivityResultContracts.GetContent -> chooseFile(input as? String)
        contract is ActivityResultContracts.OpenDocumentTree -> chooseDirectory()
        contract is ActivityResultContracts.StartActivityForResult && input is Intent -> startActivity(input)
        else -> {
            Log.w(TAG, "Контракт ${contract.javaClass.simpleName} на Desktop не поддерживается")
            Activity.RESULT_CANCELED to null
        }
    }

    private fun startActivity(intent: Intent): Pair<Int, Intent?> = when (intent.action) {
        Intent.ACTION_OPEN_DOCUMENT_TREE -> chooseDirectory()
        Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_GET_CONTENT, Intent.ACTION_PICK -> chooseFile(intent.type)
        else -> {
            Intents.startActivity(Context.getApplication(), intent, null)
            Activity.RESULT_CANCELED to null
        }
    }

    private fun chooseFile(mime: String?): Pair<Int, Intent?> {
        val chooser = JFileChooser()
        chooser.dialogTitle = "Выберите файл"
        chooser.isMultiSelectionEnabled = false
        chooser.isFileHidingEnabled = false
        chooser.fileFilter = MimeFileFilter(mime)
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return Activity.RESULT_CANCELED to null
        val file = chooser.selectedFile ?: return Activity.RESULT_CANCELED to null
        return Activity.RESULT_OK to Intent().setData(Uri.fromFile(file))
    }

    private fun chooseDirectory(): Pair<Int, Intent?> {
        val chooser = JFileChooser()
        chooser.dialogTitle = "Выберите папку"
        chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        chooser.isFileHidingEnabled = false
        chooser.isAcceptAllFileFilterUsed = false
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return Activity.RESULT_CANCELED to null
        val dir = chooser.selectedFile ?: return Activity.RESULT_CANCELED to null
        return Activity.RESULT_OK to Intent().setData(DocumentsContract.buildTreeUri(dir))
    }

    /** Фильтр диалога по mime-типу контракта: «audio» любого подтипа, «image», любой тип либо конкретный. */
    private class MimeFileFilter(private val mime: String?) : FileFilter() {
        private val accepted: Set<String> = when (mime?.lowercase()) {
            null, "", "*/*", "application/*", "application/octet-stream" -> emptySet()
            "audio/*" -> AUDIO_EXTENSIONS
            "image/*" -> IMAGE_EXTENSIONS
            "text/*", "text/plain" -> TEXT_EXTENSIONS
            "video/*" -> VIDEO_EXTENSIONS
            else -> setOf(mime.substringAfter('/'))
        }

        override fun accept(file: java.io.File): Boolean =
            file.isDirectory || accepted.isEmpty() ||
                file.name.lowercase().substringAfterLast('.', "") in accepted

        override fun getDescription(): String = mime ?: "*/*"
    }
}
