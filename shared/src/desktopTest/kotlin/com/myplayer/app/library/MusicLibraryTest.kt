package com.myplayer.app.library

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.myplayer.app.audio.TestMedia
import com.myplayer.app.audio.chirpWav
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertSame

/** Библиотека папок: теги, устойчивые идентификаторы, кэш, обложки и наблюдение за папками. */
class MusicLibraryTest {
    private companion object {
        val sequence = AtomicInteger()
        const val BASE_TIME = 1_700_000_000_000L
    }

    private lateinit var dataDir: File
    private lateinit var music: File
    private lateinit var context: Context
    private val libraries = ArrayList<MusicLibrary>()

    @BeforeTest
    fun setUp() {
        dataDir = Files.createTempDirectory("baka-library-test").toFile()
        AndroidCompatEnv.init(dataDir = dataDir)
        music = File(dataDir, "music").apply { mkdirs() }
        context = Context()
    }

    @AfterTest
    fun tearDown() {
        libraries.forEach { it.close() }
        dataDir.deleteRecursively()
    }

    private fun library(vararg roots: File, prefsName: String = "baka-library-test-${sequence.incrementAndGet()}"): MusicLibrary =
        MusicLibrary(context, prefsName).also { libraries += it }
            .apply { setFolders(roots.map { it.absolutePath }) }

    private fun write(file: File, bytes: ByteArray): File {
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        return file
    }

    /** На Windows файл мгновение после закрытия может держать антивирус — удаление повторяется. */
    private fun delete(file: File): Boolean {
        repeat(50) {
            if (file.delete() && !file.exists()) return true
            Thread.sleep(20)
        }
        return false
    }

    /** WAV на 6 секунд (8000 Гц) с тегами ID3v2 и необязательной обложкой. */
    private fun taggedWav(title: String, artist: String, album: String, picture: ByteArray? = null): ByteArray =
        TestMedia.wavWithChunks(
            chirpWav(6, 8_000),
            "id3 " to TestMedia.id3v23(linkedMapOf("TIT2" to title, "TPE1" to artist, "TALB" to album), picture)
        )

    @Test
    fun `tracks are read from the folders with tags and stable ids`() {
        val rock = File(music, "Rock").apply { mkdirs() }
        val first = write(File(rock, "01 first.wav"), taggedWav("Песня первая", "Группа", "Альбом", TestMedia.PNG))
        val second = write(File(rock, "02 second.wav"), TestMedia.wavWithChunks(chirpWav(6, 8_000), TestMedia.riffInfo(mapOf("INAM" to "Song Two", "IART" to "Artist Two", "IPRD" to "Disc Two"))))
        val plain = write(File(music, "03 plain.wav"), chirpWav(7, 8_000))
        first.setLastModified(BASE_TIME + 3_000)
        second.setLastModified(BASE_TIME + 2_000)
        plain.setLastModified(BASE_TIME + 1_000)
        // в библиотеку не попадают: звук короче 5 секунд, битый файл, скрытая папка,
        // папка с .nomedia, скрытый файл, не аудио
        write(File(music, "short.mp3"), TestMedia.id3v23(mapOf("TIT2" to "Short"), null) + TestMedia.fixture("tone_cbr.mp3"))
        write(File(music, "broken.flac"), byteArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15))
        write(File(music, ".hidden/secret.wav"), chirpWav(6, 8_000))
        write(File(music, "ignored/.nomedia"), byteArrayOf(0))
        write(File(music, "ignored/song.wav"), chirpWav(6, 8_000))
        write(File(music, ".cover.wav"), chirpWav(6, 8_000))
        write(File(music, "notes.txt"), "не аудио".toByteArray())

        val tracks = library(music).tracks()
        assertEquals(3, tracks.size)

        val a = tracks[0]
        assertEquals("Песня первая", a.title)
        assertEquals("Группа", a.artist)
        assertEquals("Альбом", a.album)
        assertEquals(6_000L, a.durationMs)
        assertEquals(first.absolutePath, a.filePath)
        assertEquals("01 first.wav", a.fileName)
        assertEquals("Rock", a.folderName)
        assertEquals(rock.absolutePath, a.folderPath)
        assertEquals(Uri.fromFile(first), a.uri)
        assertEquals((BASE_TIME + 3_000) / 1000, a.dateAdded)
        assertEquals(StableIds.of(first.absolutePath), a.id)
        val albumId = StableIds.of("группа\u0001альбом")
        assertEquals("content://media/external/audio/albumart/$albumId", a.albumArtUri.toString())
        assertEquals(albumId, ContentUris.parseId(a.albumArtUri))

        val b = tracks[1]
        assertEquals("Song Two", b.title)
        assertEquals("Artist Two", b.artist)
        assertEquals("Disc Two", b.album)
        assertEquals(6_000L, b.durationMs)
        assertNotEquals(a.albumArtUri, b.albumArtUri)

        // без тегов: название из имени файла, исполнитель и альбом — заглушки медиастора
        val c = tracks[2]
        assertEquals("03 plain", c.title)
        assertEquals(MusicLibrary.UNKNOWN_ARTIST, c.artist)
        assertEquals(MusicLibrary.NO_ALBUM, c.album)
        assertEquals(7_000L, c.durationMs)
        assertEquals(music.absolutePath, c.folderPath)
    }

    @Test
    fun `album art is extracted from the file picture and cached`() {
        val file = write(File(music, "art.wav"), taggedWav("С обложкой", "Кто-то", "Диск", TestMedia.PNG))
        val library = library(music)
        val track = library.tracks().single()
        val albumId = ContentUris.parseId(track.albumArtUri)
        assertNull(library.albumArt(albumId + 1))

        val art = library.albumArt(albumId)!!
        assertContentEquals(TestMedia.PNG, art.readBytes())
        assertEquals(File(context.cacheDir, "albumart"), art.parentFile)
        assertEquals(art, library.albumArt(albumId))

        // без обложки в файле её нет и после повторного чтения
        val bare = write(File(music, "bare.wav"), taggedWav("Без обложки", "Кто-то", "Диск без обложки"))
        val bareAlbum = ContentUris.parseId(library.tracks().first { it.filePath == bare.absolutePath }.albumArtUri)
        assertNull(library.albumArt(bareAlbum))

        // альбом исчез из библиотеки — кэш обложки удалён
        assertTrue(delete(file), "прочитанный файл должен удаляться сразу, а не после сборки мусора")
        library.tracks()
        assertFalse(art.exists())
    }

    @Test
    fun `changed and deleted files are picked up by the next scan`() {
        val file = write(File(music, "song.wav"), taggedWav("Версия 1", "Исполнитель", "Диск"))
        val other = write(File(music, "other.wav"), chirpWav(6, 8_000))
        file.setLastModified(BASE_TIME)
        other.setLastModified(BASE_TIME)
        val library = library(music)
        assertEquals("Версия 1", library.tracks().first { it.filePath == file.absolutePath }.title)

        write(file, taggedWav("Версия 2", "Исполнитель", "Диск"))
        file.setLastModified(BASE_TIME + 60_000)
        assertEquals("Версия 2", library.tracks().first { it.filePath == file.absolutePath }.title)
        assertEquals(2, library.tracks().size)

        assertTrue(delete(other), "прочитанный файл должен удаляться сразу, а не после сборки мусора")
        assertEquals(listOf(file.absolutePath), library.tracks().map { it.filePath })
    }

    @Test
    fun `library restarts from the cache without reading the files again`() {
        val prefsName = "baka-library-test-${sequence.incrementAndGet()}"
        val file = write(File(music, "song.wav"), taggedWav("Из кэша", "Исполнитель", "Диск"))
        file.setLastModified(BASE_TIME)
        val first = library(music, prefsName = prefsName)
        val before = first.tracks()
        assertEquals("Из кэша", before.single().title)
        assertTrue(File(context.filesDir, "music_library_cache.json").isFile)
        first.close()

        // содержимое подменено при прежних размере и дате: читается кэш, а не файл
        file.writeBytes(ByteArray(file.length().toInt()))
        file.setLastModified(BASE_TIME)
        val second = library(music, prefsName = prefsName)
        assertEquals(before, second.tracks())

        // файл и правда изменился (другой размер): перечитан и отброшен как битый
        file.appendBytes(byteArrayOf(0, 0))
        assertTrue(second.tracks().isEmpty())
    }

    @Test
    fun `watched snapshots share rows and manual refresh forces discovery`() {
        val file = write(File(music, "a.wav"), taggedWav("A", "A", "A"))
        val library = library(music)
        library.startWatching()
        val before = library.tracks()
        assertSame(before, library.tracks())
        assertSame(library.mediaRows(), library.mediaRows())
        write(File(music, "b.wav"), taggedWav("B", "B", "B"))
        val after = library.tracks(forceRescan = true)
        assertEquals(2, after.size)
        assertSame(before.single(), after.first { it.filePath == file.absolutePath })
        assertEquals(2, library.mediaRows().size)
        library.stopWatching()
        assertTrue(delete(file))
        assertEquals("B", library.tracks().single().title)
    }

    @Test
    fun `watch updates only changed entries and respects nomedia`() {
        val first = write(File(music, "stable.wav"), taggedWav("A", "A", "A"))
        val file = write(File(music, "disc/b.wav"), taggedWav("B", "B", "B"))
        val library = library(music)
        library.startWatching()
        val stable = library.tracks().single { it.filePath == first.absolutePath }
        val events = java.util.concurrent.LinkedBlockingQueue<Unit>()
        library.addListener { events.offer(Unit) }
        fun awaitChange() = assertTrue(events.poll(12, TimeUnit.SECONDS) != null)
        write(file, taggedWav("New title", "B", "B"))
        awaitChange()
        assertSame(stable, library.tracks().single { it.filePath == first.absolutePath })
        assertTrue(library.mediaRows().any { it.title == "New title" })
        val marker = write(File(file.parentFile, ".nomedia"), byteArrayOf())
        awaitChange()
        assertEquals(listOf(stable), library.tracks())
        assertTrue(delete(marker))
        awaitChange()
        assertEquals(2, library.tracks().size)
        assertTrue(delete(file))
        awaitChange()
        assertEquals(listOf(stable), library.tracks())
    }

    @Test
    fun `listeners learn about changes in the folders`() {
        val library = library(music)
        assertTrue(library.tracks().isEmpty())
        library.startWatching()
        val fired = CountDownLatch(1)
        library.addListener { fired.countDown() }
        write(File(music, "late.wav"), taggedWav("Поздняя", "Исполнитель", "Диск"))
        assertTrue(fired.await(20, TimeUnit.SECONDS), "наблюдение за папкой не сработало")
        assertEquals("Поздняя", library.tracks().single().title)
    }

    @Test
    fun `listeners learn about tracks copied into a new subfolder`() {
        val library = library(music)
        library.startWatching()
        val fired = CountDownLatch(1)
        library.addListener { fired.countDown() }
        write(File(music, "Новая папка/song.wav"), taggedWav("Из подпапки", "Исполнитель", "Диск"))
        assertTrue(fired.await(20, TimeUnit.SECONDS), "новая подпапка не замечена")
        assertEquals("Из подпапки", library.tracks().single().title)
    }

    @Test
    fun `folders are stored and default to the music directory`() {
        val defaults = library()
        assertEquals(listOf(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)), defaults.folders())
        val extra = File(dataDir, "extra").apply { mkdirs() }
        val library = library(music)
        library.setFolders(listOf(extra.absolutePath, music.absolutePath, music.absolutePath))
        assertEquals(listOf(extra.absolutePath, music.absolutePath), library.folders().map { it.absolutePath })
    }

    @Test
    fun `media rows mirror the library for the media store`() {
        val file = write(File(music, "row.wav"), taggedWav("Строка", "Исполнитель", "Диск"))
        val track = library(music).tracks().single()
        val row = libraries.last().mediaRows().single()
        assertEquals(track.id, row.id)
        assertEquals("Строка", row.title)
        assertEquals("Исполнитель", row.artist)
        assertEquals(ContentUris.parseId(track.albumArtUri), row.albumId)
        assertEquals(file.absolutePath, row.path)
        assertEquals(6_000L, row.durationMs)
        assertEquals("Диск", row.album)
        assertEquals(track.dateAdded, row.dateAdded)
    }

    @Test
    fun `an unreadable file does not hide its neighbours`() {
        // пустой файл не читается и не показывается, но и не мешает остальным
        write(File(music, "empty.wav"), ByteArray(0))
        write(File(music, "song.wav"), taggedWav("Рядом с битым", "Исполнитель", "Диск"))
        assertEquals(listOf("song.wav"), library(music).tracks().map { it.fileName })
    }
}
