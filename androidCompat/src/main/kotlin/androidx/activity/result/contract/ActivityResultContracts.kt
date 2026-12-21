package androidx.activity.result.contract

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultContract

/**
 * Desktop-реализация androidx.activity.result.contract.ActivityResultContracts — контракты,
 * которыми пользуется общий код.
 *
 * Разрешения на ПК не запрашиваются: результат приходит синхронно («все предоставлены»).
 * Выбор файла и папки открывает настольный диалог (см. com.myplayer.app.compat.DesktopActivityResultRegistry).
 */
object ActivityResultContracts {

    /** Запрос одного разрешения; на Desktop всегда granted. */
    class RequestPermission : ActivityResultContract<String, Boolean>() {
        override fun createIntent(context: Context, input: String): Intent =
            Intent(Intent.ACTION_REQUEST_PERMISSIONS).putExtra(Intent.EXTRA_PERMISSIONS, arrayOf(input))

        override fun getSynchronousResult(context: Context, input: String): SynchronousResult<Boolean> =
            SynchronousResult(true)

        override fun parseResult(resultCode: Int, intent: Intent?): Boolean = resultCode == Activity.RESULT_OK
    }

    /** Запрос нескольких разрешений; на Desktop все granted. */
    class RequestMultiplePermissions : ActivityResultContract<Array<String>, Map<String, Boolean>>() {
        override fun createIntent(context: Context, input: Array<String>): Intent =
            Intent(Intent.ACTION_REQUEST_PERMISSIONS).putExtra(Intent.EXTRA_PERMISSIONS, input)

        override fun getSynchronousResult(
            context: Context,
            input: Array<String>
        ): SynchronousResult<Map<String, Boolean>> =
            SynchronousResult(input.associateWith { true })

        override fun parseResult(resultCode: Int, intent: Intent?): Map<String, Boolean> {
            val permissions = intent?.getStringArrayExtra(Intent.EXTRA_PERMISSIONS) ?: return emptyMap()
            return permissions.associateWith { intent.getBooleanExtra(it, false) }
        }
    }

    /** Выбор одного файла: mime-тип («audio» любого подтипа либо конкретный, например «audio/flac»). */
    class GetContent : ActivityResultContract<String, Uri?>() {
        override fun createIntent(context: Context, input: String): Intent =
            Intent(Intent.ACTION_GET_CONTENT).setType(input)

        override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
            if (resultCode == Activity.RESULT_OK) intent?.data else null
    }

    /** Выбор папки (SAF «дерево документов»): результат — tree-URI выбранного каталога. */
    class OpenDocumentTree : ActivityResultContract<Uri?, Uri?>() {
        override fun createIntent(context: Context, input: Uri?): Intent {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            if (input != null) intent.putExtra(Intent.EXTRA_INITIAL_URI, input)
            return intent
        }

        override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
            if (resultCode == Activity.RESULT_OK) intent?.data else null
    }

    /**
     * Выбор одного документа по списку mime-типов (например, аудио вместе с текстом).
     * На Desktop фильтр диалога строится по типам: один тип — как у GetContent, несколько — любой файл.
     */
    class OpenDocument : ActivityResultContract<Array<String>, Uri?>() {
        override fun createIntent(context: Context, input: Array<String>): Intent =
            Intent(Intent.ACTION_OPEN_DOCUMENT)
                .setType(input.singleOrNull() ?: "*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, input)

        override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
            if (resultCode == Activity.RESULT_OK) intent?.data else null
    }

    /**
     * «Сохранить как» (SAF): вход — подсказанное имя файла, результат — URI созданного документа.
     * На Desktop открывает диалог записи (см. com.myplayer.app.compat.DesktopActivityResultRegistry).
     */
    class CreateDocument(private val mimeType: String) : ActivityResultContract<String, Uri?>() {
        override fun createIntent(context: Context, input: String): Intent =
            Intent(Intent.ACTION_CREATE_DOCUMENT)
                .setType(mimeType)
                .putExtra(Intent.EXTRA_TITLE, input)

        override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
            if (resultCode == Activity.RESULT_OK) intent?.data else null
    }

    /** Запуск произвольного Intent'а за результатом: результат — ActivityResult(resultCode, intent). */
    class StartActivityForResult : ActivityResultContract<Intent, ActivityResult>() {
        override fun createIntent(context: Context, input: Intent): Intent = input

        override fun parseResult(resultCode: Int, intent: Intent?): ActivityResult =
            ActivityResult(resultCode, intent)
    }
}
