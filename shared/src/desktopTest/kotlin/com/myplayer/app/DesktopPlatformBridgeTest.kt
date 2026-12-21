package com.myplayer.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.myplayer.app.audio.PlayerTestHarness
import com.myplayer.app.audio.TestMedia
import com.myplayer.app.audio.chirpWav
import com.myplayer.app.library.MusicLibrary
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Мост Desktop: транспорт, папки как медиатека, качество, декодирование для анализа, внешний вид. */
class DesktopPlatformBridgeTest {
    private companion object {
        const val RATE = 8_000

        /** Кадров в одной порции декодера для анализа. */
        const val DECODER_CHUNK = 4_096
    }

    /** Приёмник PCM, запоминающий всё полученное. */
    private class RecordingSink(private val stopAfter: Int = Int.MAX_VALUE) : PcmSink {
        var chunks = 0
        var frames = 0L
        var firstPts = -1L
        var lastPts = -1L
        var lastProgress = -1f
        var rate = 0
        var channels = 0
        var encoding = 0

        override fun onChunk(chunk: PcmChunk): Boolean {
            if (chunks == 0) firstPts = chunk.presentationTimeUs
            chunks++
            frames += chunk.length / (2 * chunk.channels)
            lastPts = chunk.presentationTimeUs
            lastProgress = chunk.progress
            rate = chunk.sampleRate
            channels = chunk.channels
            encoding = chunk.encoding
            return chunks < stopAfter
        }
    }

    private lateinit var dataDir: File
    private lateinit var context: Context
    private val harnesses = ArrayList<PlayerTestHarness>()
    private val libraries = ArrayList<MusicLibrary>()

    @BeforeTest
    fun setUp() {
        dataDir = Files.createTempDirectory("baka-bridge-test").toFile()
        AndroidCompatEnv.init(dataDir = dataDir)
        context = Context()
    }

    @AfterTest
    fun tearDown() {
        harnesses.forEach { it.release() }
        libraries.forEach { it.close() }
        dataDir.deleteRecursively()
    }

    private fun harness(): PlayerTestHarness = PlayerTestHarness().also { harnesses += it }

    private fun bridge(
        transport: () -> PlayerTransport,
        preview: () -> PlayerTransport = transport,
        library: MusicLibrary? = null
    ): DesktopPlatformBridge = DesktopPlatformBridge(
        appContext = context,
        library = library ?: MusicLibrary(context, "baka-bridge-test-${libraries.size}").also { libraries += it },
        transport = transport,
        previewTransport = preview
    )

    private fun write(name: String, bytes: ByteArray): File =
        File(dataDir, "music/$name").apply { parentFile!!.mkdirs(); writeBytes(bytes) }

    @Test
    fun `transport connects at once`() {
        val player = harness()
        val preview = harness()
        var seen: PlayerTransport? = null
        val connection = bridge(transport = { player.player }, preview = { preview.player })
            .connectPlaybackTransport(context) { seen = it }
        assertSame(player.player, seen)
        assertSame(preview.player, bridge(transport = { player.player }, preview = { preview.player }).createInProcessPlayer(context))
        connection.close()

        // плеер недоступен: null, без исключения
        var failed: PlayerTransport? = player.player
        bridge(transport = { error("движок не запущен") }).connectPlaybackTransport(context) { failed = it }
        assertNull(failed)
    }

    @Test
    fun `local tracks and quality come from the folder library`() {
        val song = write("song.wav", TestMedia.wavWithChunks(chirpWav(6, RATE), "id3 " to TestMedia.id3v23(mapOf("TIT2" to "Песня из папки"), null)))
        write("short.mp3", TestMedia.id3v23(mapOf("TIT2" to "Short"), null) + TestMedia.fixture("tone_cbr.mp3"))
        val library = MusicLibrary(context, "baka-bridge-test-lib").also { libraries += it }
        library.setFolders(listOf(song.parentFile!!.absolutePath))
        val bridge = bridge(transport = { harness().player }, library = library)

        val tracks = bridge.queryLocalAudioTracks(context)
        assertEquals(listOf("Песня из папки"), tracks.map { it.title })
        assertEquals(song.absolutePath, tracks.single().filePath)
        assertTrue(bridge.probeAudioQualityLabel(context, tracks.single())!!.startsWith("WAV  ·  16-bit  ·  8 kHz"))
        // расширение неизвестно — остаётся кодек декодера
        assertTrue(bridge.probeAudioQualityLabel(context, tracks.single().copy(fileName = "song"))!!.startsWith("WAV"))
    }

    @Test
    fun `decodes audio to pcm from a local file`() {
        val wav = write("tone.wav", chirpWav(2, RATE))
        val bridge = bridge(transport = { harness().player })
        val sink = RecordingSink()
        assertTrue(bridge.decodeAudioToPcm(context, Uri.fromFile(wav), 0f, 2_000L, sink))
        assertEquals(16_000L, sink.frames)
        assertEquals(0L, sink.firstPts)
        assertEquals(RATE, sink.rate)
        assertEquals(1, sink.channels)
        assertEquals(PcmEncodings.PCM_16BIT, sink.encoding)
        assertTrue(sink.lastProgress in 0.99f..1f)
        assertEquals((16_000L + DECODER_CHUNK - 1) / DECODER_CHUNK, sink.chunks.toLong())
    }

    @Test
    fun `seek fraction starts decoding at that position`() {
        val wav = write("tone.wav", chirpWav(2, RATE))
        val bridge = bridge(transport = { harness().player })
        val half = RecordingSink()
        assertTrue(bridge.decodeAudioToPcm(context, Uri.fromFile(wav), 0.5f, 2_000L, half))
        assertEquals(8_000L, half.frames)
        assertTrue(Math.abs(half.firstPts - 1_000_000L) < 20_000L, "старт с ${half.firstPts} мкс")
        assertTrue(half.lastProgress in 0.99f..1f)
    }

    @Test
    fun `the sink may stop decoding early`() {
        val wav = write("tone.wav", chirpWav(2, RATE))
        val bridge = bridge(transport = { harness().player })
        val stopper = RecordingSink(stopAfter = 1)
        assertTrue(bridge.decodeAudioToPcm(context, Uri.fromFile(wav), 0f, 2_000L, stopper))
        assertEquals(1, stopper.chunks)
        // длительность неизвестна (пустой файл) и файл отсутствует — false, без исключения
        val empty = write("empty.wav", ByteArray(0))
        assertFalse(bridge.decodeAudioToPcm(context, Uri.fromFile(empty), 0f, 0L, RecordingSink()))
        val missing = Uri.fromFile(File(dataDir, "missing.wav"))
        assertFalse(bridge.decodeAudioToPcm(context, missing, 0f, 0L, RecordingSink()))
    }

    @Test
    fun `appearance reaches listeners outside compose`() {
        val received = ArrayList<AppearanceSettings>()
        val listener: (AppearanceSettings) -> Unit = { received += it }
        DesktopAppearance.addListener(listener)
        try {
            assertEquals(listOf(DesktopAppearance.current), received)
            val settings = AppearanceSettings(amoledBlack = true, vividTheme = true)
            bridge(transport = { harness().player }).onAppearanceChanged(context, settings)
            assertEquals(settings, DesktopAppearance.current)
            assertEquals(settings, received.last())
        } finally {
            DesktopAppearance.removeListener(listener)
        }
    }

    @Test
    fun `main intent opens the application screen`() {
        val bridge = bridge(transport = { harness().player })
        val intent = bridge.mainActivityIntent(context)
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertEquals(setOf(Intent.CATEGORY_LAUNCHER), intent.categories?.toSet())
        assertSame(context, bridge.appContext())
        bridge.setSystemBarsAppearance(context, lightBars = true)
    }
}
