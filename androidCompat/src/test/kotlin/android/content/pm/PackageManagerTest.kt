package android.content.pm

import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Сведения о «пакете» на Desktop: общему коду нужны времена установки и обновления. */
class PackageManagerTest {
    private lateinit var dir: File

    @BeforeTest
    fun setUp() {
        dir = File.createTempFile("package-manager-test", "").let { it.delete(); it.mkdirs(); it }
        AndroidCompatEnv.init(dataDir = dir)
    }

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `install time is real and stable`() {
        val info = PackageManager.instance.getPackageInfo(AndroidCompatEnv.packageName, 0)
        assertEquals(AndroidCompatEnv.packageName, info.packageName)
        // нулевое время общий код отбрасывает: отметка о прохождении онбординга никогда не сработала бы
        assertTrue(info.firstInstallTime > 0L, "firstInstallTime должен быть настоящим временем")
        assertTrue(info.lastUpdateTime > 0L)
        // одно и то же значение при повторных обращениях и в следующем запуске: время хранится в каталоге данных
        assertEquals(info.firstInstallTime, PackageManager.instance.getPackageInfo(AndroidCompatEnv.packageName, 0).firstInstallTime)
        val marker = File(AndroidCompatEnv.appDir, ".installed")
        assertTrue(marker.isFile)
        assertEquals(info.firstInstallTime, marker.readText().trim().toLong())
    }

    @Test
    fun `application info points to the data directory`() {
        val info = PackageManager.instance.getApplicationInfo(AndroidCompatEnv.packageName, 0)
        assertEquals(AndroidCompatEnv.packageName, info.packageName)
        assertEquals(AndroidCompatEnv.appDir.absolutePath, info.dataDir)
    }
}
