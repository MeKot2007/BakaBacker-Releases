package com.myplayer.app

import android.content.Context
import android.net.Uri
import com.myplayer.app.audio.Deck
import com.myplayer.app.audio.DeckRequest
import com.myplayer.app.audio.OutputFormat
import com.myplayer.app.audio.PcmRing
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.library.MusicLibrary
import java.io.File
import java.lang.management.ManagementFactory
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import org.json.JSONObject

/** Отдельный замер BAKA_PERF=true. Время и выделения потока не являются порогами CI. */
class DesktopPerformanceTest {
    private val allocations = (ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean)
        ?.takeIf { it.isThreadAllocatedMemorySupported && it.isThreadAllocatedMemoryEnabled }

    private fun measure(label: String, run: () -> Unit) {
        val samples = List(7) {
            val before = allocations?.currentThreadAllocatedBytes ?: 0L
            val start = System.nanoTime()
            run()
            val micros = (System.nanoTime() - start) / 1000
            micros to ((allocations?.currentThreadAllocatedBytes ?: 0L) - before)
        }
        println("PERF $label medianUs=${samples.map { it.first }.sorted()[3]} medianAllocatedBytes=${samples.map { it.second }.sorted()[3]}")
    }

    @Test
    fun libraryAndDecks() {
        if (System.getenv("BAKA_PERF") != "true") return
        val dataDir = Files.createTempDirectory("baka-perf").toFile()
        AndroidCompatEnv.init(dataDir = dataDir)
        try {
            val context = Context()
            val music = File(dataDir, "music").apply { mkdirs() }
            // Теги уже в кэше. Проверяем реальные операции файловой системы без 10 000 вызовов FFmpeg.
            File(context.filesDir, "music_library_cache.json").bufferedWriter().use { out ->
                out.write("""{"version":1,"files":[""")
                repeat(10_000) { i ->
                    val file = File(music, "track-$i.mp3")
                    file.createNewFile()
                    if (i != 0) out.write(",")
                    out.write(JSONObject().put("p", file.absolutePath).put("m", file.lastModified())
                        .put("s", 0).put("t", "Песня ${(i * 1777) % 10000}").put("a", "Артист ${i % 80}")
                        .put("b", "Альбом ${i % 400}").put("d", 180000).toString())
                }
                out.write("]}")
            }
            MusicLibrary(context).use { library ->
                library.setFolders(listOf(music.path))
                val start = System.nanoTime()
                library.startWatching()
                val tracks = library.tracks()
                println("PERF cachedFirstScanMs=${(System.nanoTime() - start) / 1_000_000}")
                assertEquals(10_000, tracks.size)
                val ui = PlayerUiState(tracks = tracks, sortOption = TrackSortOption.NAME)
                measure("library") { assertEquals(10_000, library.tracks().size) }
                measure("mediaRows") { assertEquals(10_000, library.mediaRows().size) }
                measure("sort") { assertEquals(10_000, ui.filteredTracks.size) }
                val sorted = ui.filteredTracks
                val search = {
                    assertEquals(111, sorted.count {
                        it.title.contains("Песня 55", true) || it.artist.contains("Песня 55", true) || it.album.contains("Песня 55", true)
                    })
                }
                measure("search", search)
                repeat(15) { search() }
                measure("searchWarm", search)
                val query = "Песня 55"
                measure("filterWarm") {
                    assertEquals(111, sorted.filter { track ->
                        track.title.contains(query, true) || track.artist.contains(query, true) ||
                            track.album.contains(query, true)
                    }.size)
                }
                val event = java.util.concurrent.CountDownLatch(1)
                library.addListener { event.countDown() }
                val changed = System.nanoTime()
                Files.delete(File(music, "track-1200.mp3").toPath())
                check(event.await(20, java.util.concurrent.TimeUnit.SECONDS))
                val updated = library.tracks()
                assertEquals(9_999, updated.size)
                assertEquals(10_000, tracks.size)
                println("PERF removeOneIncludingDebounceMs=${(System.nanoTime() - changed) / 1_000_000}")
            }
            val request = DeckRequest(0, Uri.parse("mem://perf"), 0, OutputFormat.FLOAT, 0, { 0 }, 5000, 10000, 60)
            val rings = List(2) { PcmRing() }
            for (rate in listOf(192000, 44100)) {
                val chunk = DoubleArray(8192)
                for (ring in rings) {
                    ring.configure(2, Deck.capacityFramesFor(rate, 2, request))
                    repeat((rate * 5 + 4095) / 4096) { ring.write(chunk, 0, 4096) }
                }
                println("PERF stereo rate=$rate primedBytes=${rings.sumOf { it.allocatedBytes() }}")
                for (ring in rings) while (ring.write(chunk, 0, 4096) > 0) Unit
                println("PERF stereo rate=$rate retainedBytes=${rings.sumOf { it.allocatedBytes() }}")
            }
        } finally {
            dataDir.deleteRecursively()
        }
    }
}
