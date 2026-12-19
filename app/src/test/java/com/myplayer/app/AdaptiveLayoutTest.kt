package com.myplayer.app

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Проверка единой системы брейкпоинтов и расчётов адаптивной вёрстки.
 * Тесты чистые (без Android): проверяют классификацию размеров окна и расчёт
 * колонок сеток, обложки плеера, пузырей чата, игровых полей и карт Дурака.
 */
class AdaptiveLayoutTest {

    // ===================== Классификация брейкпоинтов =====================

    @Test
    fun `phone 360x800 is compact portrait with modal drawer`() {
        val info = AdaptiveLayoutInfo(360.dp, 800.dp)
        assertEquals(AdaptiveWidthClass.COMPACT, info.widthClass)
        assertEquals(AdaptiveHeightClass.MEDIUM, info.heightClass)
        assertFalse(info.isLandscape)
        assertFalse(info.isTabletLayout)
        assertFalse(info.useTwoPane)
        assertEquals(AdaptiveNavMode.MODAL_DRAWER, info.navMode)
        assertEquals(16.dp, info.horizontalPadding)
    }

    @Test
    fun `small tablet 600x960 is medium portrait with navigation rail`() {
        val info = AdaptiveLayoutInfo(600.dp, 960.dp)
        assertEquals(AdaptiveWidthClass.MEDIUM, info.widthClass)
        assertEquals(AdaptiveHeightClass.EXPANDED, info.heightClass)
        assertFalse(info.isLandscape)
        assertTrue(info.isTabletLayout)
        // Портрет малого планшета: одной колонки в 600 dp ещё мало для двухпанельной вёрстки
        assertFalse(info.useTwoPane)
        assertEquals(AdaptiveNavMode.NAVIGATION_RAIL, info.navMode)
        assertEquals(24.dp, info.horizontalPadding)
    }

    @Test
    fun `small tablet in landscape 800x600 uses two pane`() {
        val info = AdaptiveLayoutInfo(800.dp, 600.dp)
        assertEquals(AdaptiveWidthClass.MEDIUM, info.widthClass)
        assertTrue(info.isLandscape)
        assertTrue(info.useTwoPane)
        assertEquals(AdaptiveNavMode.NAVIGATION_RAIL, info.navMode)
    }

    @Test
    fun `landscape tablet 1280x800 is expanded two pane with permanent drawer`() {
        val info = AdaptiveLayoutInfo(1280.dp, 800.dp)
        assertEquals(AdaptiveWidthClass.EXPANDED, info.widthClass)
        assertEquals(AdaptiveHeightClass.MEDIUM, info.heightClass)
        assertTrue(info.isLandscape)
        assertTrue(info.isTabletLayout)
        assertTrue(info.useTwoPane)
        assertEquals(AdaptiveNavMode.PERMANENT_DRAWER, info.navMode)
        assertEquals(32.dp, info.horizontalPadding)
        assertEquals(880.dp, info.contentMaxWidth)
    }

    @Test
    fun `landscape tablet 1024x768 is expanded two pane`() {
        val info = AdaptiveLayoutInfo(1024.dp, 768.dp)
        assertEquals(AdaptiveWidthClass.EXPANDED, info.widthClass)
        assertEquals(AdaptiveHeightClass.MEDIUM, info.heightClass)
        assertTrue(info.isLandscape)
        assertTrue(info.useTwoPane)
        assertEquals(AdaptiveNavMode.PERMANENT_DRAWER, info.navMode)
    }

    @Test
    fun `portrait tablet 800x1280 is medium and stays single column for navigation`() {
        val info = AdaptiveLayoutInfo(800.dp, 1280.dp)
        assertEquals(AdaptiveWidthClass.MEDIUM, info.widthClass)
        assertEquals(AdaptiveHeightClass.EXPANDED, info.heightClass)
        assertFalse(info.isLandscape)
        assertFalse(info.useTwoPane)
        assertEquals(AdaptiveNavMode.NAVIGATION_RAIL, info.navMode)
    }

    @Test
    fun `split screen 420x800 behaves like a phone`() {
        val info = AdaptiveLayoutInfo(420.dp, 800.dp)
        assertEquals(AdaptiveWidthClass.COMPACT, info.widthClass)
        assertEquals(AdaptiveHeightClass.MEDIUM, info.heightClass)
        assertFalse(info.isTabletLayout)
        assertFalse(info.useTwoPane)
        assertEquals(AdaptiveNavMode.MODAL_DRAWER, info.navMode)
    }

    @Test
    fun `player side panel for lyrics and queue only opens on wide screens`() {
        // 1280 dp: три колонки помещаются
        assertTrue(AdaptiveLayoutInfo(1280.dp, 800.dp).usePlayerSidePanel)
        // 1024 dp: две колонки помещаются, три — уже нет
        assertFalse(AdaptiveLayoutInfo(1024.dp, 768.dp).usePlayerSidePanel)
        // Телефон и малый планшет — только две колонки или одна
        assertFalse(AdaptiveLayoutInfo(360.dp, 800.dp).usePlayerSidePanel)
        assertFalse(AdaptiveLayoutInfo(800.dp, 600.dp).usePlayerSidePanel)
        // Телефонный альбом: двухпанельный плеер есть, боковой колонки нет
        assertTrue(AdaptiveLayoutInfo(800.dp, 360.dp).useTwoPane)
        assertFalse(AdaptiveLayoutInfo(800.dp, 360.dp).usePlayerSidePanel)
    }

    @Test
    fun `phone in landscape 800x360 is compact height and uses two pane`() {
        val info = AdaptiveLayoutInfo(800.dp, 360.dp)
        assertEquals(AdaptiveWidthClass.MEDIUM, info.widthClass)
        assertEquals(AdaptiveHeightClass.COMPACT, info.heightClass)
        assertTrue(info.isLandscape)
        assertTrue(info.useTwoPane)
    }

    @Test
    fun `breakpoint boundaries are exact`() {
        assertEquals(AdaptiveWidthClass.COMPACT, AdaptiveLayoutMath.widthClass(599.9f))
        assertEquals(AdaptiveWidthClass.MEDIUM, AdaptiveLayoutMath.widthClass(600f))
        assertEquals(AdaptiveWidthClass.MEDIUM, AdaptiveLayoutMath.widthClass(839.9f))
        assertEquals(AdaptiveWidthClass.EXPANDED, AdaptiveLayoutMath.widthClass(840f))
        assertEquals(AdaptiveHeightClass.COMPACT, AdaptiveLayoutMath.heightClass(479.9f))
        assertEquals(AdaptiveHeightClass.MEDIUM, AdaptiveLayoutMath.heightClass(480f))
        assertEquals(AdaptiveHeightClass.MEDIUM, AdaptiveLayoutMath.heightClass(899.9f))
        assertEquals(AdaptiveHeightClass.EXPANDED, AdaptiveLayoutMath.heightClass(900f))
    }

    @Test
    fun `unknown and unbounded sizes fall back safely`() {
        // NaN — считаем телефонной вёрсткой по умолчанию
        assertEquals(AdaptiveWidthClass.COMPACT, AdaptiveLayoutMath.widthClass(Float.NaN))
        assertEquals(AdaptiveHeightClass.MEDIUM, AdaptiveLayoutMath.heightClass(Float.NaN))
        val unknown = AdaptiveLayoutInfo(Float.NaN.dp, Float.NaN.dp)
        assertEquals(AdaptiveLayoutInfo.CompactDefault.widthClass, unknown.widthClass)
        assertEquals(AdaptiveLayoutInfo.CompactDefault.heightClass, unknown.heightClass)
        // Неограниченная ширина (например, внутри прокрутки) — EXPANDED
        assertEquals(AdaptiveWidthClass.EXPANDED, AdaptiveLayoutMath.widthClass(Float.POSITIVE_INFINITY))
    }

    @Test
    fun `equal window sizes produce equal info to avoid recomposition`() {
        assertEquals(AdaptiveLayoutInfo(1280.dp, 800.dp), AdaptiveLayoutInfo(1280.dp, 800.dp))
        assertEquals(560.dp, AdaptiveLayoutInfo(360.dp, 800.dp).dialogMaxWidth)
        assertEquals(640.dp, AdaptiveLayoutInfo(360.dp, 800.dp).sheetMaxWidth)
        assertEquals(760.dp, AdaptiveLayoutInfo(600.dp, 960.dp).contentMaxWidth)
    }

    // ===================== Колонки сеток =====================

    @Test
    fun `grids keep phone density on phones and split screen`() {
        val phone = AdaptiveLayoutInfo(360.dp, 800.dp)
        assertEquals(2, phone.adaptiveGridColumns(preferredPhoneColumns = 2, minItemWidthDp = 180f))
        assertEquals(3, phone.adaptiveGridColumns(preferredPhoneColumns = 3, minItemWidthDp = 140f))

        val split = AdaptiveLayoutInfo(420.dp, 800.dp)
        assertEquals(2, split.adaptiveGridColumns(preferredPhoneColumns = 2, minItemWidthDp = 180f))
        assertEquals(3, split.adaptiveGridColumns(preferredPhoneColumns = 3, minItemWidthDp = 140f))
    }

    @Test
    fun `grids grow on tablets while keeping chosen density`() {
        // 1280 dp: (1280 - 2*32) = 1216 usable
        val expanded = AdaptiveLayoutInfo(1280.dp, 800.dp)
        assertEquals(6, expanded.adaptiveGridColumns(preferredPhoneColumns = 2, minItemWidthDp = 180f))
        assertEquals(8, expanded.adaptiveGridColumns(preferredPhoneColumns = 3, minItemWidthDp = 140f))

        // 600 dp: (600 - 2*24) = 552 usable
        val medium = AdaptiveLayoutInfo(600.dp, 960.dp)
        assertEquals(3, medium.adaptiveGridColumns(preferredPhoneColumns = 2, minItemWidthDp = 180f))
        assertEquals(3, medium.adaptiveGridColumns(preferredPhoneColumns = 3, minItemWidthDp = 140f))
    }

    @Test
    fun `grid columns respect max columns cap`() {
        val info = AdaptiveLayoutInfo(1280.dp, 800.dp)
        // Коллекция гачи: 3–5 карточек в ряд
        assertEquals(5, info.adaptiveGridColumns(preferredPhoneColumns = 2, minItemWidthDp = 150f, maxColumns = 5))
        assertEquals(2, info.adaptiveGridColumns(preferredPhoneColumns = 2, minItemWidthDp = 150f, maxColumns = 2))
        assertEquals(3, info.adaptiveGridColumns(preferredPhoneColumns = 3, minItemWidthDp = 150f, maxColumns = 2))
    }

    @Test
    fun `grid columns use explicit available width for two pane layouts`() {
        val expanded = AdaptiveLayoutInfo(1280.dp, 800.dp)
        // В двухпанельном режиме сетка шириной 520 dp: (520 - 2*32) = 456 usable
        assertEquals(2, expanded.adaptiveGridColumns(preferredPhoneColumns = 2, minItemWidthDp = 180f, availableWidth = 520.dp))
        // Очень широкая доступная ширина не даёт ноль колонок и не теряет плотность
        assertEquals(2, expanded.adaptiveGridColumns(preferredPhoneColumns = 2, minItemWidthDp = 0f, availableWidth = 2000.dp))
    }

    // ===================== Обложка плеера =====================

    @Test
    fun `player cover is capped at 440 dp on large tablets`() {
        val side = AdaptiveLayoutMath.playerCoverSideDp(availableWidthDp = 601f, availableHeightDp = 800f)
        assertEquals(440f, side, 0.01f)
    }

    @Test
    fun `player cover is limited by pane width and never clipped`() {
        // Портрет планшета: левая колонка 400 из 800 dp
        assertEquals(340f, AdaptiveLayoutMath.playerCoverSideDp(400f, 1280f), 0.01f)
        // Узкий альбом: ограничена высотой (360 * 0.72 = 259.2)
        assertEquals(259.2f, AdaptiveLayoutMath.playerCoverSideDp(400f, 360f), 0.01f)
    }

    @Test
    fun `player cover ignores unbounded dimensions and keeps sane minimum`() {
        assertEquals(440f, AdaptiveLayoutMath.playerCoverSideDp(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY), 0.01f)
        assertEquals(440f, AdaptiveLayoutMath.playerCoverSideDp(2000f, Float.NaN), 0.01f)
        assertEquals(120f, AdaptiveLayoutMath.playerCoverSideDp(20f, 20f), 0.01f)
    }

    // ===================== Пузыри чата =====================

    @Test
    fun `chat bubbles stay phone sized on phone and are capped at 500 dp on tablets`() {
        assertEquals(290f, AdaptiveLayoutMath.chatBubbleMaxWidthDp(360f), 0.01f)
        assertEquals(480f, AdaptiveLayoutMath.chatBubbleMaxWidthDp(600f), 0.01f)
        assertEquals(500f, AdaptiveLayoutMath.chatBubbleMaxWidthDp(1280f), 0.01f)
        assertEquals(500f, AdaptiveLayoutMath.chatBubbleMaxWidthDp(4000f), 0.01f)
    }

    // ===================== Игровые поля и доски =====================

    @Test
    fun `playfield keeps aspect ratio and is limited by the constraining side`() {
        // Тетрис 10x20: на планшете в альбоме поле 400x800, а не 1280x640
        assertEquals(400f to 800f, AdaptiveLayoutMath.fitPlayfieldDp(1280f, 800f, 0.5f))
        // Квадратная доска ограничена высотой
        assertEquals(800f to 800f, AdaptiveLayoutMath.fitPlayfieldDp(1280f, 800f, 1f))
        // Широкое поле (Дино 600 / (220 * 1.35)) ограничено шириной
        assertEquals(1280f to (1280f / (600f / 297f)), AdaptiveLayoutMath.fitPlayfieldDp(1280f, 800f, 600f / 297f))
        // Потолок ширины поля: высота 900 не мешает, ширину ограничивает maxWidth (500)
        val cappedNarrow = AdaptiveLayoutMath.fitPlayfieldDp(1280f, 800f, 0.6f, maxWidthDp = 480f)
        assertEquals(480f, cappedNarrow.first, 0.01f)
        assertEquals(800f, cappedNarrow.second, 0.01f)
        val cappedWide = AdaptiveLayoutMath.fitPlayfieldDp(1280f, 900f, 0.6f, maxWidthDp = 500f)
        assertEquals(500f, cappedWide.first, 0.01f)
        assertEquals(500f / 0.6f, cappedWide.second, 0.01f)
    }

    @Test
    fun `square board never exceeds the smaller side`() {
        assertEquals(800f, AdaptiveLayoutMath.squareBoardSideDp(1280f, 800f), 0.01f)
        assertEquals(420f, AdaptiveLayoutMath.squareBoardSideDp(420f, 800f), 0.01f)
        assertEquals(560f, AdaptiveLayoutMath.squareBoardSideDp(1280f, 800f, maxSideDp = 560f), 0.01f)
    }

    @Test
    fun `playfield falls back for unbounded input`() {
        assertEquals(300f to 600f, AdaptiveLayoutMath.fitPlayfieldDp(300f, Float.POSITIVE_INFINITY, 0.5f))
        assertEquals(400f to 800f, AdaptiveLayoutMath.fitPlayfieldDp(Float.POSITIVE_INFINITY, 800f, 0.5f))
        assertEquals(0.5f, AdaptiveLayoutMath.fitPlayfieldDp(300f, 600f, 0.5f).first / AdaptiveLayoutMath.fitPlayfieldDp(300f, 600f, 0.5f).second, 0.0001f)
    }

    // ===================== Карты Дурака =====================

    @Test
    fun `durak cards keep phone size on phones`() {
        val (w, h) = AdaptiveLayoutMath.durakHandCardSizeDp(336f, 560f)
        assertEquals(66f, w, 0.01f)
        assertEquals(96f, h, 0.01f)
        assertEquals(1f, AdaptiveLayoutMath.durakCardScale(360f, 640f), 0.0001f)
    }

    @Test
    fun `durak cards grow on tablets but never exceed max card size`() {
        // Большой стол: масштаб упирается в потолок
        val (w, h) = AdaptiveLayoutMath.durakHandCardSizeDp(940f, 780f)
        assertTrue("width $w must not exceed max", w <= AdaptiveLayoutMath.DURAK_MAX_CARD_WIDTH_DP + 0.0001f)
        assertTrue("height $h must not exceed max", h <= AdaptiveLayoutMath.DURAK_MAX_CARD_HEIGHT_DP + 0.0001f)
        assertTrue("cards must grow on a tablet", w > AdaptiveLayoutMath.DURAK_HAND_CARD_WIDTH_DP)
        assertTrue("cards must keep their aspect ratio", kotlin.math.abs(w / h - 66f / 96f) < 0.01f)

        // Гигантский стол: масштаб упирается в потолок по ширине (84/66), высота сохраняет пропорцию
        val huge = AdaptiveLayoutMath.durakHandCardSizeDp(4000f, 4000f)
        assertEquals(AdaptiveLayoutMath.DURAK_MAX_CARD_WIDTH_DP, huge.first, 0.0001f)
        assertTrue("height ${huge.second} must not exceed max", huge.second <= AdaptiveLayoutMath.DURAK_MAX_CARD_HEIGHT_DP)
        assertTrue("cards must keep their aspect ratio", kotlin.math.abs(huge.first / huge.second - 66f / 96f) < 0.0001f)
    }

    @Test
    fun `durak card scale is limited by the smaller table side`() {
        // Широкий, но низкий стол (альбом без боковой панели) растёт только по высоте
        val byHeight = AdaptiveLayoutMath.durakCardScale(1280f, 640f)
        assertEquals(1f, byHeight, 0.0001f)
        // Узкий и высокий стол растёт только по ширине (ниже потолка 84/66)
        val byWidth = AdaptiveLayoutMath.durakCardScale(450f, 4000f)
        assertEquals(450f / 360f, byWidth, 0.0001f)
    }
}
