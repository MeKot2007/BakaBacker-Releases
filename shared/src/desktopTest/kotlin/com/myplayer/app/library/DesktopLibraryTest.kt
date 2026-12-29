package com.myplayer.app.library

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.content.Uris
import com.myplayer.app.audio.FfmpegProbe
import com.myplayer.app.audio.TestMedia
import com.myplayer.app.audio.chirpWav
import com.myplayer.app.audio.localMediaInput
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import java.nio.file.Files
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** Библиотека приложения: общий код видит папки и обложки через MediaStore, движок — по URI трека. */
class DesktopLibraryTest {
    private lateinit var dataDir: File
    private lateinit var context: Context
    private lateinit var file: File

    @BeforeTest
    fun setUp() {
        dataDir = Files.createTempDirectory("baka-desktop-library-test").toFile()
        AndroidCompatEnv.init(dataDir = dataDir)
        context = Context()
        val music = File(dataDir, "music").apply { mkdirs() }
        file = File(music, "song.wav").apply {
            writeBytes(
                TestMedia.wavWithChunks(
                    chirpWav(6, 8_000),
                    "id3 " to TestMedia.id3v23(mapOf("TIT2" to "Строчная песня", "TPE1" to "Певец", "TALB" to "Пластинка"), TestMedia.PNG)
                )
            )
        }
    }

    @Test
    fun `application library feeds the media store and the player input`() {
        val library = DesktopLibrary.ensureInitialized(context)
        library.setFolders(listOf(file.parentFile!!.absolutePath))
        assertSame(library, DesktopLibrary.library)
        assertSame(library, DesktopLibrary.ensureInitialized(context))
        val track = library.tracks().single()

        val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.ALBUM_ID)
        val cursor = context.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, columns, null, null, null)!!
        assertEquals(1, cursor.getCount())
        cursor.moveToFirst()
        assertEquals(track.id, cursor.getLong(0))
        assertEquals("Строчная песня", cursor.getString(1))
        assertEquals(file.absolutePath, cursor.getString(2))
        assertEquals(ContentUris.parseId(track.albumArtUri), cursor.getLong(3))
        cursor.close()

        // content://media/external/audio/media/<id> открывается как файл трека
        val mediaUri = Uri.parse("content://media/external/audio/media/${track.id}")
        assertEquals(file, Uris.toFileOrNull(mediaUri))
        // обложка альбома — по тому же адресу, что на Android
        val art = Uris.toFileOrNull(track.albumArtUri)!!
        assertContentEquals(TestMedia.PNG, art.readBytes())

        // источник движка открывается по URI из библиотеки и по content-URI
        for (uri in listOf(track.uri, mediaUri)) {
            localMediaInput(uri).use { input ->
                val info = FfmpegProbe.read(input)
                assertEquals("Строчная песня", info.tag("title"))
                assertEquals(6_000_000L, info.durationUs)
            }
        }
    }
}
