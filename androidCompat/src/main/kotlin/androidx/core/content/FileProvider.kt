package androidx.core.content

import android.content.Context
import android.net.Uri
import java.io.File

/**
 * Desktop-реализация androidx.core.content.FileProvider.
 *
 * На Android FileProvider отдаёт чужим приложениям файл через content://-URI. На ПК приложения
 * обмениваются файлами напрямую, поэтому URI файла — обычный file://.
 */
class FileProvider private constructor() {
    companion object {
        fun getUriForFile(context: Context, authority: String, file: File): Uri = Uri.fromFile(file)
    }
}
