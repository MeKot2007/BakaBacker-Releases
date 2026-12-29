package com.myplayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetColorExtractorTest {

    @Test
    fun `extracts two dominant colors for light sage and cobalt cover`() {
        val pixels = IntArray(100) { idx ->
            if (idx < 70) 0xFFD8DFB8.toInt() else 0xFF1A00D8.toInt()
        }

        val palette = WidgetColorExtractor.paletteFromArgbSamples(pixels)
        assertNotNull(palette)
        palette!!

        val bgR = (palette.cardBg ushr 16) and 0xFF
        val bgG = (palette.cardBg ushr 8) and 0xFF
        val bgB = palette.cardBg and 0xFF
        assertTrue("Background should remain pale creamy sage", bgR > 190 && bgG > 200 && bgB > 160)

        val fgR = (palette.fgPrimary ushr 16) and 0xFF
        val fgG = (palette.fgPrimary ushr 8) and 0xFF
        val fgB = palette.fgPrimary and 0xFF
        assertTrue("Foreground should remain blue", fgB > fgR && fgB > fgG)

        val contrast = WidgetColorExtractor.contrastRatio(palette.cardBg, palette.fgPrimary)
        assertTrue("Contrast ratio should be readable (>= 4.5), was $contrast", contrast >= 4.5f)
    }

    @Test
    fun `extracts two dominant colors for dark and teal cover`() {
        val pixels = IntArray(100) { idx ->
            if (idx < 75) 0xFF1A1D24.toInt() else 0xFF39C5BB.toInt()
        }

        val palette = WidgetColorExtractor.paletteFromArgbSamples(pixels)
        assertNotNull(palette)
        palette!!

        val bgR = (palette.cardBg ushr 16) and 0xFF
        val bgG = (palette.cardBg ushr 8) and 0xFF
        val bgB = palette.cardBg and 0xFF
        assertTrue("Background should remain dark", bgR < 50 && bgG < 50 && bgB < 60)

        val fgG = (palette.fgPrimary ushr 8) and 0xFF
        val fgB = palette.fgPrimary and 0xFF
        val fgR = (palette.fgPrimary ushr 16) and 0xFF
        assertTrue("Foreground should remain teal", fgG > fgR && fgB > fgR)

        val contrast = WidgetColorExtractor.contrastRatio(palette.cardBg, palette.fgPrimary)
        assertTrue("Contrast ratio should be readable (>= 4.5), was $contrast", contrast >= 4.5f)
    }

    @Test
    fun `adjusts low-contrast foreground while keeping dominant background intact`() {
        val pixels = IntArray(100) { idx ->
            if (idx < 70) 0xFFF4F1C9.toInt() else 0xFFD6E870.toInt()
        }

        val palette = WidgetColorExtractor.paletteFromArgbSamples(pixels)
        assertNotNull(palette)
        palette!!

        val bgR = (palette.cardBg ushr 16) and 0xFF
        val bgG = (palette.cardBg ushr 8) and 0xFF
        val bgB = palette.cardBg and 0xFF
        assertTrue("Background should stay light intact", bgR > 220 && bgG > 220 && bgB > 180)

        val contrast = WidgetColorExtractor.contrastRatio(palette.cardBg, palette.fgPrimary)
        assertTrue("Adjusted foreground contrast must reach >= 4.5, was $contrast", contrast >= 4.5f)
    }

    @Test
    fun `handles solid gray cover with readable fallback foreground`() {
        val pixels = IntArray(64) { 0xFF808080.toInt() }

        val palette = WidgetColorExtractor.paletteFromArgbSamples(pixels)
        assertNotNull(palette)
        palette!!

        val contrast = WidgetColorExtractor.contrastRatio(palette.cardBg, palette.fgPrimary)
        assertTrue("Contrast ratio should be readable (>= 4.5), was $contrast", contrast >= 4.5f)
    }

    @Test
    fun `theme palette supports contrastBlack and guarantees readability`() {
        val palette = WidgetColorExtractor.paletteFromTheme(AppTheme.MIKU, contrastBlack = true)
        assertEquals(0xFF000000.toInt(), palette.cardBg)

        val contrast = WidgetColorExtractor.contrastRatio(palette.cardBg, palette.fgPrimary)
        assertTrue("Theme contrast must be >= 4.5, was $contrast", contrast >= 4.5f)
    }
}
