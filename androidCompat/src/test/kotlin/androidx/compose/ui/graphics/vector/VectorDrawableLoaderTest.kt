package androidx.compose.ui.graphics.vector

import com.myplayer.app.shared.DesktopResourceTable
import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Все vector-drawable общего кода (shared/src/androidMain/res) должны разбираться
 * загрузчиком Desktop — иначе на ПК вместо иконки будет пустое место.
 */
class VectorDrawableLoaderTest {

    private val vectorRoot = Regex("<vector[\\s>]")

    /** xml-ресурсы общего кода с корневым элементом <vector> (остальные — shape/clip для RemoteViews). */
    private fun vectorResources(): List<Pair<String, ByteArray>> =
        DesktopResourceTable.entries.asSequence()
            .filter { it.path.endsWith(".xml", ignoreCase = true) }
            .mapNotNull { entry ->
                val loader = Thread.currentThread().contextClassLoader ?: return@mapNotNull null
                loader.getResourceAsStream(entry.path)?.use { it.readBytes() }?.let { entry.name to it }
            }
            .filter { (_, bytes) -> vectorRoot.containsMatchIn(bytes.decodeToString()) }
            .toList()

    @Test
    fun everySharedVectorDrawableParses() {
        val failures = ArrayList<String>()
        val vectors = vectorResources()
        for ((name, bytes) in vectors) {
            try {
                VectorDrawableLoader.load(ByteArrayInputStream(bytes), name)
            } catch (t: Throwable) {
                failures.add("$name: $t")
            }
        }
        assertTrue(vectors.size >= 20, "в таблице ресурсов слишком мало vector-drawable: ${vectors.size}")
        assertTrue(failures.isEmpty(), "не разобрались векторы (${failures.size}):\n" + failures.joinToString("\n"))
    }

    @Test
    fun compactPathNumbersSplitIntoSeparateCoordinates() {
        // «4.4.1» — два числа без разделителя: 4.4 и .1; «-3.7.5» — -3.7 и .5
        val nodes = PathDataParser.parse("M1 2L4.4.1-3.7.5z")
        val points = nodes.filterIsInstance<PathNode.LineTo>()
        assertTrue(points.size == 2, "ожидалось 2 отрезка, получено ${points.size}")
        val (first, second) = points
        assertTrue(first.x == 4.4f && first.y == 0.1f, "первая точка: ${first.x}, ${first.y}")
        assertTrue(second.x == -3.7f && second.y == 0.5f, "вторая точка: ${second.x}, ${second.y}")
    }
}
