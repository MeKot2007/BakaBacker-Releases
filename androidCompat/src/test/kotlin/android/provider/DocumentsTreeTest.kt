package android.provider

import android.content.Context
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Дерево документов Desktop: выбранная папка превращается в URI дерева, и через него общий код
 * перечисляет файлы — так ищется .lrc в привязанной папке с текстами.
 */
class DocumentsTreeTest {
    private lateinit var dir: File
    private lateinit var music: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("docs-tree-test").toFile()
        AndroidCompatEnv.init(dataDir = dir)
        music = File(dir, "Музыка").apply { mkdirs() }
        File(music, "Song.lrc").writeText("[00:00.00] слова")
        File(music, "notes.txt").writeText("заметки")
        File(music, "cover.png").writeBytes(byteArrayOf(1))
        File(music, "subs").mkdirs()
    }

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    private data class Row(val id: String, val name: String, val mime: String)

    private fun children(uri: android.net.Uri): List<Row> {
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val cursor = Context().contentResolver.query(uri, projection, null, null, null) ?: return emptyList()
        return cursor.use { c ->
            val id = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val name = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mime = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            buildList { while (c.moveToNext()) Row(c.getString(id) ?: "", c.getString(name) ?: "", c.getString(mime) ?: "").let(::add) }
        }
    }

    @Test
    fun `files of a chosen folder are listed through its tree URI`() {
        val tree = DocumentsContract.buildTreeUri(music)
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val rows = children(DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId))
        assertEquals(setOf("Song.lrc", "notes.txt", "cover.png", "subs"), rows.map { it.name }.toSet())
        assertEquals(
            DocumentsContract.Document.MIME_TYPE_DIR,
            rows.first { it.name == "subs" }.mime,
            "вложенная папка отмечена как каталог"
        )
        // каждый документ дерева указывает на свой файл
        for (row in rows) {
            val document = DocumentsContract.buildDocumentUriUsingTree(tree, row.id)
            assertEquals(File(music, row.name).absoluteFile, DocumentsContract.fileFor(document)?.absoluteFile, "файл для ${row.name}")
        }
        // вложенная папка перечисляется так же
        val subsId = rows.first { it.name == "subs" }.id
        File(music, "subs/Inner.lrc").writeText("[00:01.00] ещё")
        assertEquals(listOf("Inner.lrc"), children(DocumentsContract.buildChildDocumentsUriUsingTree(tree, subsId)).map { it.name })
    }
}
