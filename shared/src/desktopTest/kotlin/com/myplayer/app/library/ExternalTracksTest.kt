package com.myplayer.app.library

import android.content.Context
import android.content.Uris
import android.net.Uri
import com.myplayer.app.DesktopPlatformBridge
import com.myplayer.app.audio.TestMedia
import com.myplayer.app.audio.chirpWav
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Треки по адресам извне: перетаскивание на окно, «открыть с помощью», команда системы. */
class ExternalTracksTest {
    private lateinit var dataDir: File
    private val libraries = ArrayList<MusicLibrary>()

    @BeforeTest
    fun setUp() {
        dataDir = Files.createTempDirectory("baka-external-test").toFile()
        AndroidCompatEnv.init(dataDir = dataDir)
    }

    @AfterTest
    fun tearDown() {
        libraries.forEach { it.close() }
        dataDir.deleteRecursively()
    }

    /** Файл с тегом, рядом не-звук, подпапка с двумя треками и скрытым файлом. */
    private fun writeFiles(): Pair<File, File> {
        val song = File(dataDir, "Песня.wav").apply {
            writeBytes(
                TestMedia.wavWithChunks(chirpWav(2, 8_000), "id3 " to TestMedia.id3v23(mapOf("TIT2" to "Брошенная песня", "TPE1" to "Кто-то"), null))
            )
        }
        File(dataDir, "notes.txt").writeText("не звук")
        val folder = File(dataDir, "folder").apply { mkdirs() }
        File(folder, "b.mp3").writeBytes(TestMedia.id3v23(mapOf("TIT2" to "Вторая"), null) + TestMedia.fixture("tone_cbr.mp3"))
        File(folder, "a.wav").writeBytes(chirpWav(1, 8_000))
        File(folder, ".hidden.wav").writeBytes(chirpWav(1, 8_000))
        return song to folder
    }

    @Test
    fun `files folders and links become tracks`() {
        val (song, folder) = writeFiles()
        val stream = Uri.parse("https://x.test/stream.mp3?token=1")
        val tracks = externalTracks(listOf(Uri.fromFile(song), Uri.fromFile(File(dataDir, "notes.txt")), Uri.fromFile(folder), stream))
        // файл — с тегами; не-звук пропущен; папка — её аудиофайлы по имени, без скрытых; ссылка — без метаданных
        assertEquals(listOf("Брошенная песня", "a", "Вторая", "stream.mp3"), tracks.map { it.title })
        val dropped = tracks[0]
        assertEquals("Кто-то", dropped.artist)
        assertEquals(song.absolutePath, Uris.toFileOrNull(dropped.uri)?.absolutePath)
        assertEquals(dataDir.name, dropped.folderName)
        assertTrue(dropped.durationMs in 1_500L..2_500L, "длительность читается из файла: ${dropped.durationMs}")
        assertEquals("a.wav", tracks[1].fileName)
        assertEquals(folder.absolutePath, tracks[1].folderPath)
        assertEquals(4, tracks.map { it.id }.distinct().size, "у каждого трека свой идентификатор")
        assertEquals(stream.toString(), tracks[3].uri.toString())
        assertEquals(0L, tracks[3].durationMs)
        // отсутствующий файл и чужая схема не дают треков
        assertTrue(externalTracks(listOf(Uri.fromFile(File(dataDir, "missing.wav")), Uri.parse("content://x/1"))).isEmpty())
        assertTrue(externalTracks(emptyList()).isEmpty())
    }

    @Test
    fun `platform bridge resolves dropped addresses`() {
        val (song, _) = writeFiles()
        val context = Context()
        val library = MusicLibrary(context, "baka-external-bridge").also { libraries += it }
        val bridge = DesktopPlatformBridge(
            appContext = context, library = library,
            transport = { error("движок для адресов не нужен") }, previewTransport = { error("движок для адресов не нужен") }
        )
        assertEquals(listOf("Брошенная песня"), bridge.externalTracks(context, listOf(Uri.fromFile(song))).map { it.title })
        assertTrue(bridge.externalTracks(context, emptyList()).isEmpty())
    }
}
