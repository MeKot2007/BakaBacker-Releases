package com.myplayer.app

import com.myplayer.app.audio.TestMedia
import com.myplayer.app.audio.awaitPlayer
import com.myplayer.app.audio.chirpWav
import com.myplayer.app.library.DesktopLibrary
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import java.awt.Component
import java.awt.Container
import java.awt.Dimension
import java.awt.Frame
import java.awt.Window
import java.awt.event.KeyEvent
import java.io.File
import java.nio.file.Files
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Дым настоящего окна Desktop — только по требованию (BAKA_UI_SMOKE=true): открывает главный экран,
 * как при запуске приложения, в настоящем окне хоста совместимого слоя и проверяет параметры окна,
 * перезапуск и путь клавиши Esc настоящего окна (событие AWT → диспетчер «назад»). Картинки экрана
 * здесь не проверяются: снимок захватывает чужие окна, поэтому вид интерфейса проверяет офскрин-стенд
 * (DesktopUiTest). Звук — беззвучный: колонки владельца машины тесты не трогают.
 */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopUiSmokeTest {
    @Test
    fun `main window opens with onboarding and reopens with the library`() {
        if (System.getenv("BAKA_UI_SMOKE") != "true") return
        val dataDir = Files.createTempDirectory("baka-ui-smoke-data").toFile()
        SilentAudio.install()
        startDesktopPlatform(appName = APP_NAME, dataDir = dataDir)
        try {
            val started = System.nanoTime()
            startDesktopMainActivity()
            val first = awaitWindow()
            println("PERF mainWindowMs=${(System.nanoTime() - started) / 1_000_000}")
            Thread.sleep(2_000)
            checkWindow(first)
            close(first)

            val context = AppPlatform.current.appContext()
            val music = File(dataDir, "music").apply { mkdirs() }
            repeat(3) { index ->
                File(music, "0${index + 1} Track ${index + 1}.wav").writeBytes(
                    TestMedia.wavWithChunks(
                        chirpWav(6, 44_100),
                        "id3 " to TestMedia.id3v23(
                            mapOf("TIT2" to "Трек ${index + 1}", "TPE1" to "Дымовой тест", "TALB" to "Альбом"),
                            TestMedia.PNG
                        )
                    )
                )
            }
            DesktopLibrary.library.setFolders(listOf(music.absolutePath))
            OnboardingPrefs.markCompleted(context)
            assertTrue(OnboardingPrefs.isCompleted(context), "онбординг должен считаться пройденным")

            // после закрытия окна Activity создаётся заново
            startDesktopMainActivity()
            val second = awaitWindow()
            Thread.sleep(4_000)
            checkWindow(second)
            val icons = mutableSetOf<Int>()
            val shellState = com.myplayer.app.system.DesktopShell
            val tick = shellState.iconTick.value
            for (key in listOf("DJ_TETO", "CHIBI_TETO", "DEFAULT")) {
                SwingUtilities.invokeAndWait {
                    assertTrue(applyLauncherIcon(context, key))
                    assertEquals(key, currentLauncherIcon(context))
                    val img = (second as Frame).iconImage as java.awt.image.BufferedImage
                    icons.add(img.getRGB(0, 0, img.width, img.height, null, 0, img.width).contentHashCode())
                    assertTrue(!applyLauncherIcon(context, key))
                }
            }
            assertEquals(3, icons.size)
            assertEquals(tick + 3, shellState.iconTick.value)
            checkEscape(second)
            for (size in listOf(Dimension(780, 620), Dimension(1180, 760))) {
                SwingUtilities.invokeAndWait { second.size = size }
                assertTrue(awaitPlayer { second.size == size })
                Thread.sleep(400)
                awaitFound(second, "Треки потерялись после изменения размера", "Трек 1", present = true)
            }
            val shell = com.myplayer.app.system.DesktopShell
            val wasAvailable = shell.trayAvailable
            try {
                shell.trayAvailable = true
                SwingUtilities.invokeAndWait {
                    second.dispatchEvent(java.awt.event.WindowEvent(second, java.awt.event.WindowEvent.WINDOW_CLOSING))
                }
                assertTrue(awaitPlayer { !second.isVisible && second.isDisplayable })
                assertTrue(awaitPlayer { !com.myplayer.app.system.DesktopPerformance.state.value.visible })
                shell.showMainWindow()
                assertTrue(awaitPlayer { second.isShowing })
            } finally {
                shell.trayAvailable = wasAvailable
            }
            assertTrue(awaitPlayer { com.myplayer.app.system.DesktopPerformance.state.value.visible })
            awaitFound(second, "После возврата не видно треков", "Трек 1", present = true)
            close(second)
        } finally {
            dataDir.deleteRecursively()
        }
    }

    private fun awaitWindow(): Window {
        var found: Window? = null
        assertTrue(
            awaitPlayer(timeoutMs = 30_000) { Window.getWindows().firstOrNull { it.isShowing }?.also { found = it } != null },
            "окно приложения не открылось"
        )
        return found!!
    }

    private fun close(window: Window) = SwingUtilities.invokeAndWait { window.dispose() }

    /**
     * Esc идёт тем же путём, что и при работе пользователя: событие клавиатуры принимает
     * ComposeSceneMediator и передаёт диспетчеру «назад». Диалог тем закрывается им сам,
     * меню Тето — через мост стека BackHandler.
     */
    private fun checkEscape(window: Window) {
        click(window, "Темы и оформление")
        awaitFound(window, "диалог тем не открылся", "Готово", present = true)
        pressEscape(window)
        awaitFound(window, "Esc не закрыл диалог тем", "Готово", present = false)

        click(window, "Открыть меню игр и чата")
        awaitFound(window, "меню Тето не раскрылось", "Свернуть меню", present = true)
        // SideEffect активирует BackHandler, затем мост подписывается в следующем кадре.
        assertTrue(awaitPlayer { com.myplayer.app.compat.DesktopBackDispatcher.hasEnabledCallbacks() })
        Thread.sleep(250)
        pressEscape(window)
        awaitFound(window, "Esc не свернул меню Тето", "Свернуть меню", present = false)
        awaitFound(window, "после Esc кнопка Тето снова закрыта", "Открыть меню игр и чата", present = true)
    }

    /** Нажать на элемент с таким текстом или описанием (действие семантики, без курсора на экране). */
    private fun click(window: Window, text: String) {
        val node = find(window, text) ?: throw AssertionError("элемент «$text» не найден")
        SwingUtilities.invokeAndWait { node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() }
    }

    /** Настоящее событие клавиатуры: его получает тот же компонент, что слушает клавиши пользователя. */
    private fun pressEscape(window: Window) = SwingUtilities.invokeAndWait {
        // На Windows Skia использует также heavyweight Canvas. Отправляем событие
        // только компоненту тестового окна, даже если пользователь переключил фокус.
        val target = keyTarget(window) ?: window.focusOwner ?: window.mostRecentFocusOwner
            ?: throw AssertionError("компонент сцены без слушателя клавиш")
        val manager = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager()
        val now = System.currentTimeMillis()
        manager.redispatchEvent(target, KeyEvent(target, KeyEvent.KEY_PRESSED, now, 0, KeyEvent.VK_ESCAPE, KeyEvent.CHAR_UNDEFINED))
        manager.redispatchEvent(target, KeyEvent(target, KeyEvent.KEY_RELEASED, now, 0, KeyEvent.VK_ESCAPE, KeyEvent.CHAR_UNDEFINED))
    }

    /** Ждёт, пока элемент с таким текстом или описанием появится (или исчезнет). */
    private fun awaitFound(window: Window, what: String, text: String, present: Boolean) {
        assertTrue(awaitPlayer(timeoutMs = 15_000) { (find(window, text) != null) == present }, what)
    }

    /** Элемент с текстом или описанием во всех корнях окна (читается на EDT). */
    private fun find(window: Window, text: String): SemanticsNode? {
        var found: SemanticsNode? = null
        SwingUtilities.invokeAndWait {
            fun walk(node: SemanticsNode): SemanticsNode? {
                val config = node.config
                val labels = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                    config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                if (labels.any { it.contains(text) }) return node
                return node.children.firstNotNullOfOrNull { walk(it) }
            }
            found = (window as? ComposeWindow)?.semanticsOwners?.firstNotNullOfOrNull { walk(it.rootSemanticsNode) }
        }
        return found
    }

    /** Компонент, на который сцена повесила слушателя клавиш. */
    private fun keyTarget(component: Component): Component? {
        if (component.keyListeners.any { it.javaClass.name.startsWith("androidx.compose.ui.scene") }) {
            return component
        }
        if (component is Container) {
            component.components.forEach { child -> keyTarget(child)?.let { return it } }
        }
        return null
    }

    private fun checkWindow(window: Window) = SwingUtilities.invokeAndWait {
        assertEquals(APP_NAME, (window as? Frame)?.title, "заголовок окна")
        assertEquals(Dimension(1180, 760), window.size, "размер окна главного экрана")
        assertTrue(window.minimumSize.width >= 480 && window.minimumSize.height >= 480, "минимальный размер окна")
    }

    private companion object {
        const val APP_NAME = "BakaBackerSmoke"
    }
}
