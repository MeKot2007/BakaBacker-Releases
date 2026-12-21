package android.provider

import android.content.Context
import android.net.Uri
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.compat.MediaAudioRow
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Медиастор Desktop: библиотека через hook приложения и обложки альбомов. */
class MediaAlbumArtTest {
    private lateinit var dir: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("media-store-test").toFile()
        AndroidCompatEnv.init(dataDir = dir)
    }

    @AfterTest
    fun tearDown() {
        AndroidCompatEnv.mediaAudioLibrary = null
        AndroidCompatEnv.mediaAlbumArt = null
        dir.deleteRecursively()
    }

    @Test
    fun `album art uri resolves to the file given by the application`() {
        val art = File(dir, "art-7.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        AndroidCompatEnv.mediaAlbumArt = { albumId -> if (albumId == 7L) art else null }
        val resolver = Context().contentResolver
        val bytes = resolver.openInputStream(Uri.parse("content://media/external/audio/albumart/7"))?.use { it.readBytes() }
        assertContentEquals(byteArrayOf(1, 2, 3, 4), bytes)
        // альбома нет — потока нет; hook, бросающий исключение, не роняет загрузку
        assertNull(resolver.openInputStream(Uri.parse("content://media/external/audio/albumart/8")))
        AndroidCompatEnv.mediaAlbumArt = { error("диск отстутствует") }
        assertNull(resolver.openInputStream(Uri.parse("content://media/external/audio/albumart/7")))
        // путь к обложке через общий резолвер
        AndroidCompatEnv.mediaAlbumArt = { albumId -> if (albumId == 7L) art else null }
        assertEquals(art, android.content.Uris.toFileOrNull(Uri.parse("content://media/external/audio/albumart/7")))
    }

    @Test
    fun `library rows are served like MediaStore audio`() {
        val track = File(dir, "a.mp3").apply { writeBytes(byteArrayOf(9, 9)) }
        AndroidCompatEnv.mediaAudioLibrary = {
            listOf(MediaAudioRow(42L, "Песня", "Певец", 7L, track.absolutePath, 180_000L, album = "Альбом", dateAdded = 1_700_000_000L))
        }
        val resolver = Context().contentResolver
        val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.DATE_ADDED)
        val cursor = resolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, columns, null, null, null)!!
        assertEquals(1, cursor.getCount())
        cursor.moveToFirst()
        assertEquals(42L, cursor.getLong(0))
        assertEquals("Песня", cursor.getString(1))
        assertEquals("Певец", cursor.getString(2))
        assertEquals("Альбом", cursor.getString(3))
        assertEquals(7L, cursor.getLong(4))
        assertEquals(track.absolutePath, cursor.getString(5))
        assertEquals(1_700_000_000L, cursor.getLong(6))
        cursor.close()
        // content://media/external/audio/media/42 открывается как файл трека
        assertContentEquals(byteArrayOf(9, 9), resolver.openInputStream(Uri.parse("content://media/external/audio/media/42"))?.use { it.readBytes() })
    }
}
