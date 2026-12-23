package android.content.res

import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import com.myplayer.app.shared.R as SharedR
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Значки приложения на Desktop: адаптивные значки (mipmap-anydpi-v26) собираются из фона
 * и переднего плана так, как их показывает лаунчер, и годятся для окна.
 */
class LauncherIconResourcesTest {

    @Test
    fun `track rows share the vinyl bitmap even when there are hundreds of slots`() {
        val id = SharedR.drawable.art_cover_vinyl_placeholder
        val first = assertNotNull(DesktopResources.imageBitmap(id))
        repeat(250) { kotlin.test.assertSame(first, DesktopResources.imageBitmap(id)) }
        assertTrue(first.width > 0 && first.height > 0)
        first.toPixelMap()
    }

    @Test
    fun `colors come from the values directory`() {
        assertEquals(0xFFAD0624.toInt(), DesktopResources.color("ic_launcher_chibi_teto_bg"))
        assertEquals(0xFFE3E3E3.toInt(), DesktopResources.color("ic_launcher_background"))
        assertNull(DesktopResources.color("no_such_color"))
    }

    @Test
    fun `adaptive icon shows the middle of the layers`() {
        // «Чиби-Тето»: растр этого значка существует только в виде XML (красный фон и передний план 512×512)
        val icon = assertNotNull(DesktopResources.adaptiveIcon(SharedR.mipmap.ic_launcher_chibi_teto, 96))
        assertEquals(96, icon.width)
        assertEquals(96, icon.height)
        val pixels = icon.toPixelMap()
        // слой в 1.5 раза больше видимой части: левый край значка — не левый край переднего плана,
        // а его точка (87, 258) из 512; правый верх — точка (372, 123)
        assertClose(0xFFFFDF1547.toInt(), pixels[0, 48].toArgb(), "левый край")
        assertClose(0xFFFFE11548.toInt(), pixels[80, 10].toArgb(), "правый верх")
        dump("adaptive-chibi-teto", icon)
    }

    @Test
    fun `every launcher icon is an adaptive icon and makes a window icon`() {
        // как на Android 26+: значок из mipmap-anydpi-v26 важнее готового растра
        val icons = listOf(
            SharedR.mipmap.ic_launcher,
            SharedR.mipmap.ic_launcher_dj_teto,
            SharedR.mipmap.ic_launcher_chibi_teto
        )
        for (id in icons) {
            val name = "значок #${Integer.toHexString(id)}"
            val icon = assertNotNull(DesktopResources.adaptiveIcon(id, 192), "адаптивный $name")
            assertEquals(192, icon.width, name)
            assertEquals(192, icon.height, name)
            val window = assertNotNull(DesktopResources.windowIcon(id), "значок окна для $name")
            assertEquals(256, window.width, name)
            assertEquals(256, window.height, name)
        }
    }

    @Test
    fun `resources that are not adaptive icons give no adaptive icon`() {
        // растр-слой, вектор и несуществующий id
        assertNull(DesktopResources.adaptiveIcon(SharedR.mipmap.ic_launcher_foreground, 96))
        assertNull(DesktopResources.adaptiveIcon(SharedR.drawable.ic_game_chess, 96))
        assertNull(DesktopResources.adaptiveIcon(0, 96))
        assertNull(DesktopResources.windowIcon(0))
    }

    @Test
    fun `vector drawable is rendered to a transparent raster outside composition`() {
        val vector = assertNotNull(DesktopResources.imageVector(SharedR.drawable.ic_game_chess))
        val bitmap = assertNotNull(DesktopResources.vectorBitmap(vector, 72, 72))
        assertEquals(72, bitmap.width)
        assertEquals(72, bitmap.height)
        val pixels = bitmap.toPixelMap()
        assertTrue((0 until 72).any { y -> (0 until 72).any { x -> pixels[x, y].alpha > 0.5f } }, "значок должен быть нарисован")
        assertEquals(0f, pixels[0, 0].alpha, "фон растра должен остаться прозрачным")
    }

    private fun assertClose(expected: Int, actual: Int, what: String) {
        val channels = listOf(16, 8, 0)
        for (shift in channels) {
            val difference = abs(((expected shr shift) and 0xFF) - ((actual shr shift) and 0xFF))
            assertTrue(difference <= 12, "$what: ожидается ${Integer.toHexString(expected)}, получилось ${Integer.toHexString(actual)}")
        }
    }

    /** По требованию (BAKA_ICON_DUMP=каталог) складывает собранные картинки для просмотра. */
    private fun dump(name: String, bitmap: androidx.compose.ui.graphics.ImageBitmap) {
        val dir = System.getenv("BAKA_ICON_DUMP")?.let { File(it).apply { mkdirs() } } ?: return
        org.jetbrains.skia.Image.makeFromBitmap(bitmap.asSkiaBitmap()).use { image ->
            File(dir, "$name.png").writeBytes(image.encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes)
        }
        for (id in listOf(SharedR.mipmap.ic_launcher, SharedR.mipmap.ic_launcher_dj_teto, SharedR.mipmap.ic_launcher_chibi_teto)) {
            val window = DesktopResources.windowIcon(id) ?: continue
            ImageIO.write(window, "png", File(dir, "window-${Integer.toHexString(id)}.png"))
        }
    }
}
