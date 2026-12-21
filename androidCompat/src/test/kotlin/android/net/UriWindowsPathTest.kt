package android.net

import android.content.Uris
import org.junit.Assume.assumeTrue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Пути Windows в URI. На Windows буква диска в начале пути выглядит как схема, а без ведущего
 * слэша она попадает в authority — поэтому URI хранит `file:///D:/dir/file`, а [Uri.path]
 * отдаёт путь файловой системы. Преобразования проверяются как чистые функции на любой системе.
 */
class UriWindowsPathTest {
    @Test
    fun `a drive path goes into the uri with a leading slash and slashes`() {
        assertEquals("/D:/Music/a b.mp3", fileUriPath("D:\\Music\\a b.mp3", windows = true))
        assertEquals("/C:/x.mp3", fileUriPath("C:/x.mp3", windows = true))
        // повторное применение (fromFile и encodedPath зовут её обе) ничего не меняет
        assertEquals("/D:/Music/a b.mp3", fileUriPath(fileUriPath("D:\\Music\\a b.mp3", windows = true), windows = true))
        assertEquals("//server/share/a.mp3", fileUriPath("\\\\server\\share\\a.mp3", windows = true))
    }

    @Test
    fun `paths without a drive letter or outside windows stay as they are`() {
        assertEquals("/home/u/a.mp3", fileUriPath("/home/u/a.mp3", windows = true))
        assertEquals("D:\\Music\\a.mp3", fileUriPath("D:\\Music\\a.mp3", windows = false))
        assertEquals("/home/u/a.mp3", fileUriPath("/home/u/a.mp3", windows = false))
    }

    @Test
    fun `the path of a file uri comes back as a file system path`() {
        assertEquals("D:\\Music\\a b.mp3", nativeFilePath("/D:/Music/a b.mp3", windows = true))
        assertEquals("\\\\server\\share\\a.mp3", nativeFilePath("//server/share/a.mp3", windows = true))
        assertEquals("/home/u/a.mp3", nativeFilePath("/home/u/a.mp3", windows = true))
        assertEquals("/D:/Music/a.mp3", nativeFilePath("/D:/Music/a.mp3", windows = false))
    }

    @Test
    fun `the uri text keeps the drive in the path and not in the authority`() {
        val uri = Uri.Builder().scheme("file").authority("")
            .encodedPath(UriCodec.encode(fileUriPath("D:\\Music\\a b.mp3", windows = true), "/:"))
            .build()
        assertEquals("file:///D:/Music/a%20b.mp3", uri.toString())
        assertEquals("", uri.authority)
        assertEquals("/D:/Music/a%20b.mp3", uri.getEncodedPath())
        assertEquals(listOf("D:", "Music", "a b.mp3"), uri.pathSegments)
        assertEquals("a b.mp3", uri.lastPathSegment)
    }

    @Test
    fun `a windows file survives the round trip through a uri`() {
        assumeTrue("настоящую букву диска даёт только Windows", File.separatorChar == '\\')
        val file = File("D:\\Music\\a b.mp3")
        val uri = Uri.fromFile(file)
        assertEquals("file:///D:/Music/a%20b.mp3", uri.toString())
        assertEquals("file", uri.scheme)
        assertEquals(file.absolutePath, uri.path)
        assertEquals(file, Uris.toFileOrNull(uri))
        assertEquals(file.absolutePath, Uris.toFileOrNull(Uri.parse("file:///D:/Music/a%20b.mp3"))?.absolutePath)
        assertEquals(file.absolutePath, Uri.Builder().scheme("file").authority("").path("D:\\Music\\a b.mp3").build().path)
    }

    @Test
    fun `a drive path without a scheme is still a file address`() {
        assumeTrue("настоящую букву диска даёт только Windows", File.separatorChar == '\\')
        assertEquals(File("D:\\a\\b.mp3").absolutePath, Uris.toFileOrNull(Uri.parse("D:\\a\\b.mp3"))?.absolutePath)
        assertNull(Uris.toFileOrNull(Uri.parse("ym://track/7")))
    }
}
