package android.net

import android.provider.DocumentsContract
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Сборка URI: сегменты пути отделяются от авторитета, дерево документов превращается в файл и обратно. */
class UriBuilderTest {
    @Test
    fun `a path appended to an authority is separated by a slash`() {
        val uri = Uri.Builder().scheme("content").authority("com.android.externalstorage.documents")
            .appendPath("tree").appendPath("abc").build()
        assertEquals("content://com.android.externalstorage.documents/tree/abc", uri.toString())
        assertEquals("com.android.externalstorage.documents", uri.authority)
        assertEquals(listOf("tree", "abc"), uri.pathSegments)
    }

    @Test
    fun `a path without an authority still starts with a slash`() {
        val uri = Uri.Builder().scheme("content").appendPath("tree").appendPath("abc").build()
        assertEquals("content:/tree/abc", uri.toString())
        assertEquals(listOf("tree", "abc"), uri.pathSegments)
    }

    @Test
    fun `appending to an existing path keeps it`() {
        assertEquals(
            "content://authority/x/y",
            Uri.parse("content://authority/x").buildUpon().appendPath("y").build().toString()
        )
        assertEquals(
            "content://authority/x/y",
            Uri.Builder().scheme("content").authority("authority").encodedPath("/x").appendPath("y").build().toString()
        )
    }

    @Test
    fun `a folder turns into a tree URI and back`() {
        for (dir in listOf(File("/home/Музыка на диске"), File("/tmp/a b c"), File("/root"))) {
            val tree = DocumentsContract.buildTreeUri(dir)
            assertEquals(dir.absoluteFile, DocumentsContract.fileFor(tree)?.absoluteFile, "файл для $dir")
            assertEquals("com.android.externalstorage.documents", tree.authority)
        }
        // чужой URI файлом не является
        assertNull(DocumentsContract.fileFor(Uri.parse("content://other.provider/tree/abc")))
        assertNull(DocumentsContract.fileFor(Uri.parse("file:///tmp/x")))
    }
}
