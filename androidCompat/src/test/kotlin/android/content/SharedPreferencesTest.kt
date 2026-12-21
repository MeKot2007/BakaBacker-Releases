package android.content

import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Настройки: один экземпляр на файл; при смене каталога данных то же имя открывает другой файл. */
class SharedPreferencesTest {
    private val dirs = ArrayList<File>()

    @AfterTest
    fun tearDown() {
        dirs.forEach { it.deleteRecursively() }
    }

    /** Новый каталог данных приложения (как другое устройство или другая установка). */
    private fun useDirectory(): File = Files.createTempDirectory("prefs-test").toFile().also {
        dirs += it
        AndroidCompatEnv.init(appName = "PrefsTest", dataDir = it)
    }

    @Test
    fun `edits are visible through any context of the same file`() {
        useDirectory()
        val first = Context()
        val second = Context()
        first.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit().putInt("count", 7).commit()
        assertEquals(7, second.getSharedPreferences("prefs", Context.MODE_PRIVATE).getInt("count", 0))
        assertTrue(File(AndroidCompatEnv.sharedPrefsDir, "prefs.xml").isFile)
    }

    @Test
    fun `another data directory means another file even under the same name`() {
        val dirA = useDirectory()
        Context().getSharedPreferences("prefs", Context.MODE_PRIVATE).edit().putString("who", "A").commit()

        val dirB = useDirectory()
        val inB = Context().getSharedPreferences("prefs", Context.MODE_PRIVATE)
        assertFalse(inB.contains("who"), "новый каталог данных начинается с чистыми настройками")
        inB.edit().putString("who", "B").commit()
        assertTrue(File(dirB, "shared_prefs/prefs.xml").isFile)

        // назад в первый каталог — там осталось своё значение
        AndroidCompatEnv.init(appName = "PrefsTest", dataDir = dirA)
        assertEquals("A", Context().getSharedPreferences("prefs", Context.MODE_PRIVATE).getString("who", null))
    }
}
