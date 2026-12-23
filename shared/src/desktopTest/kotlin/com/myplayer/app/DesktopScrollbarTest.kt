package com.myplayer.app

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import com.myplayer.app.desktopScene
import com.myplayer.app.system.scrollMetrics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Единая полоса прокрутки в сцене без настоящего окна: список и колонка с содержимым, которое
 * не помещается. Движок не создаётся — звучать здесь нечему.
 */
@OptIn(ExperimentalTestApi::class)
class DesktopScrollbarTest {
    private companion object {
        const val ITEMS = 100
        val ITEM = 40.dp
        val WIDTH = 200.dp
        val HEIGHT = 400.dp

        /** Отступы списка: входят в предел прокрутки, но в начале первая строка прижата к краю. */
        val PADDING = PaddingValues(top = 10.dp, bottom = 12.dp)
    }

    /** Список сцены; [itemPx] — высота строки в пикселях (плотность сцены тесту неизвестна). */
    private class Fixture(val state: LazyListState, val itemPx: Float)

    private fun LazyListScope.rows() {
        items(ITEMS) { Box(Modifier.fillMaxWidth().height(ITEM).testTag("item-$it")) }
    }

    private fun DesktopComposeUiTest.list(reverse: Boolean = false, padding: PaddingValues = PaddingValues(0.dp)): Fixture {
        lateinit var fixture: Fixture
        setContent {
            val density = LocalDensity.current
            val state = LazyListState()
            fixture = Fixture(state, with(density) { ITEM.toPx() })
            LazyColumn(Modifier.size(WIDTH, HEIGHT).testTag("list"), state = state, reverseLayout = reverse, contentPadding = padding) { rows() }
        }
        waitForIdle()
        return fixture
    }

    private fun Fixture.metrics() = scrollMetrics(state.layoutInfo) ?: error("список должен прокручиваться")

    /** Колесо и плавная прокрутка: часы сцены идут вперёд, пока список не остановится. */
    private fun DesktopComposeUiTest.wheel(tag: String, at: Offset) {
        onNodeWithTag(tag).performMouseInput { moveTo(at); scroll(Offset(0f, 3f)) }
        mainClock.advanceTimeBy(3_000)
        waitForIdle()
    }

    @Test
    fun `forward list offset and thumb`() { desktopScene("BakaScrollbarTest") {
        val f = list(padding = PADDING)
        val px = f.itemPx
        assertEquals(0f, f.metrics().offset, 0.5f, "в начале списка")
        assertEquals(0f, f.metrics().thumbFraction, 0.001f)
        onNodeWithTag("list").performScrollToIndex(50)
        val metrics = f.metrics()
        assertEquals(90 * px + 22, metrics.maxOffset, 0.5f, "предел: сто строк и оба отступа минус окно")
        assertEquals(50 * px, metrics.offset, 0.5f)
        assertEquals(50 * px / (90 * px + 22), metrics.fraction, 0.001f)
        // ползунок — десятая часть дорожки
        val (start, length) = metrics.thumb(400f, 24f)
        assertEquals(400f * (10 * px) / (100 * px + 22), length, 0.5f)
        assertEquals((400f - length) * metrics.fraction, start, 0.5f)
        assertEquals(start / (400f - length), metrics.thumbFraction, 0.001f)
        onNodeWithTag("list").performScrollToIndex(ITEMS - 1)
        assertEquals(1f, f.metrics().fraction, 0.001f, "в конце списка")
    } }

    @Test
    fun `reverse list counts from the newest and puts the thumb at the bottom`() { desktopScene("BakaScrollbarTest") {
        val f = list(reverse = true, padding = PADDING)
        val px = f.itemPx
        assertEquals(0f, f.metrics().offset, 0.5f, "новые сообщения внизу — это начало прокрутки")
        assertTrue(f.metrics().reverse)
        assertEquals(1f, f.metrics().thumbFraction, 0.001f, "ползунок внизу")
        onNodeWithTag("list").performScrollToIndex(50)
        assertEquals(50 * px, f.metrics().offset, 0.5f)
        assertEquals(1f - 50 * px / (90 * px + 22), f.metrics().thumbFraction, 0.001f)
        onNodeWithTag("list").performScrollToIndex(ITEMS - 1)
        assertEquals(1f, f.metrics().fraction, 0.001f, "самое старое — в конце прокрутки")
        assertEquals(0f, f.metrics().thumbFraction, 0.001f, "ползунок вверху")
    } }

    @Test
    fun `wheel scrolls the list smoothly over content and over the bar`() { desktopScene("BakaScrollbarTest") {
        val f = list()
        fun travelled() = f.state.firstVisibleItemScrollOffset + f.state.firstVisibleItemIndex * f.itemPx
        assertEquals(0f, travelled(), 0.01f)
        // прокрутка плавная: вскоре после колеса список прошёл только часть пути
        mainClock.autoAdvance = false
        onNodeWithTag("list").performMouseInput { moveTo(Offset(80f, 200f)); scroll(Offset(0f, 3f)) }
        mainClock.advanceTimeBy(48)
        val early = travelled()
        mainClock.advanceTimeBy(3_000)
        waitForIdle()
        mainClock.autoAdvance = true
        val after = f.state.firstVisibleItemIndex
        assertTrue(after in 1..10, "колесо над содержимым прокручивает список (строка $after)")
        assertTrue(early > 0f && early < after * f.itemPx, "плавная прокрутка: через 48 мс пройдено $early из ${after * f.itemPx}")
        // полоса — часть списка (отступ содержимого): колесо над ней прокручивает тот же список
        val bounds = onNodeWithTag("list").fetchSemanticsNode().boundsInRoot
        wheel("list", Offset(bounds.width - 2, bounds.height / 2))
        assertTrue(f.state.firstVisibleItemIndex > after, "колесо над полосой продолжает прокрутку (${f.state.firstVisibleItemIndex})")
        // смещение совпадает с тем, что знает сам список
        val info = f.state.layoutInfo
        assertEquals(info.visibleItemsInfo.first().index * f.itemPx - info.visibleItemsInfo.first().offset, f.metrics().offset, 0.5f)
    } }

    @Test
    fun `dragging the thumb scrolls and a track click jumps`() { desktopScene("BakaScrollbarTest") {
        val f = list()
        // дорожка — высота списка без двухпиксельных отступов; ползунок — десятая её часть
        val length = 0.1f * 396f
        // ползунок вверху: тащим его на 100 пикселей вниз — это 100 из его пути
        onNodeWithTag("list").performMouseInput {
            moveTo(Offset(width - 2f, 2f + length / 2))
            press(MouseButton.Primary)
            moveTo(Offset(width - 2f, 2f + length / 2 + 100f))
            release(MouseButton.Primary)
        }
        waitForIdle()
        assertEquals(25, f.state.firstVisibleItemIndex, "ползунок протащен на сотую часть пути")
        // щелчок по дорожке ниже ползунка переносит ползунок к указателю (список выравнивает по строкам)
        onNodeWithTag("list").performMouseInput { moveTo(Offset(width - 2f, 300f)); press(MouseButton.Primary); release(MouseButton.Primary) }
        waitForIdle()
        assertEquals((300f - 2f - length / 2) / (396f - length), f.metrics().thumbFraction, 0.012f, "середина ползунка — под указателем")
    } }

    @Test
    fun `reverse list thumb moves toward newer messages when dragged down`() { desktopScene("BakaScrollbarTest") {
        val f = list(reverse = true)
        onNodeWithTag("list").performScrollToIndex(60)
        // после шестидесятой строки ползунок на трети пути от верха: тащим его на 100 пикселей вниз
        val length = 0.1f * 396f
        val top = 2f + (396f - length) * f.metrics().thumbFraction
        onNodeWithTag("list").performMouseInput {
            moveTo(Offset(width - 2f, top + length / 2))
            press(MouseButton.Primary)
            moveTo(Offset(width - 2f, top + length / 2 + 100f))
            release(MouseButton.Primary)
        }
        waitForIdle()
        assertTrue(f.state.firstVisibleItemIndex in 33..35, "вниз по полосе — к новым (строка ${f.state.firstVisibleItemIndex})")
    } }

    @Test
    fun `column reserves the bar width only while scrollable`() { desktopScene("BakaScrollbarTest") {
        lateinit var short: ScrollState
        setContent {
            short = rememberScrollState()
            Column(Modifier.size(WIDTH, HEIGHT).verticalScroll(short).testTag("column")) {
                Box(Modifier.fillMaxWidth().height(100.dp).testTag("content"))
            }
        }
        waitForIdle()
        assertEquals(0, short.maxValue, "содержимое помещается — прокрутки нет")
        assertNull(scrollMetrics(short))
        onNodeWithTag("content").assertWidthIsEqualTo(WIDTH)

        lateinit var tall: ScrollState
        setContent {
            tall = rememberScrollState()
            Column(Modifier.size(WIDTH, HEIGHT).verticalScroll(tall).testTag("column")) {
                Box(Modifier.fillMaxWidth().height(1000.dp).testTag("content"))
            }
        }
        waitForIdle()
        assertTrue(tall.maxValue > 0)
        onNodeWithTag("content").assertWidthIsEqualTo(WIDTH - 8.dp)
        assertEquals(0f, scrollMetrics(tall)!!.fraction, 0.001f)
        // колесо над колонкой (и над её полосой) прокручивает её
        val bounds = onNodeWithTag("column").fetchSemanticsNode().boundsInRoot
        wheel("column", Offset(bounds.width - 2, bounds.height / 2))
        assertTrue(tall.value > 0, "колесо над полосой прокручивает колонку (${tall.value})")
        assertEquals(scrollMetrics(tall)!!.fraction, tall.value.toFloat() / tall.maxValue, 0.001f)
    } }

    @Test
    fun `short list has no bar and keeps full width`() { desktopScene("BakaScrollbarTest") {
        setContent {
            LazyColumn(Modifier.size(WIDTH, HEIGHT)) { items(3) { Box(Modifier.fillMaxWidth().height(ITEM).testTag("item-$it")) } }
        }
        waitForIdle()
        onNodeWithTag("item-0").assertWidthIsEqualTo(WIDTH)
    } }
}
