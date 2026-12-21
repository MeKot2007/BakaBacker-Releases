package com.myplayer.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities
import kotlin.test.Test

/** Плашка состояния сервера в диалоге аккаунта: проверка при показе и повторная по клику. */
@OptIn(ExperimentalTestApi::class)
class ServerStatusUiTest {
    @Test
    fun `status bar shows the ping and rechecks on click`() {
        lateinit var server: LocalBakaServer
        desktopScene("BakaBackerStatusTest", onServer = { server = it }) {
            setContent { ServerStatusBar(accent = Color.Magenta, textPrimary = Color.White, textMuted = Color.Gray) }

            // проверка соединения при показе: тот же GET /health, что и с телефона
            server.awaitRequest("/health")
            awaitText("Сервер Baka Backer • в сети (")

            // сервер лёг: по клику плашка перепроверяет и объясняет, что случилось
            server.respond = { StubResponse(503, "down") }
            onNodeWithContentDescription("Проверить соединение").performClick()
            // повторная проверка — эффект композиции: он запускается, когда сцена прокручивает кадры
            val deadline = System.currentTimeMillis() + 8_000
            while (server.requests.poll(50, TimeUnit.MILLISECONDS) == null) {
                check(System.currentTimeMillis() < deadline) { "повторный запрос /health не пришёл" }
                mainClock.advanceTimeByFrame()
                waitForIdle()
                SwingUtilities.invokeAndWait { }
            }
            awaitText("Нет соединения с сервером")
            onNodeWithText("Возможно, сервер лёг, либо у вас нет соединения с интернетом").assertExists()
        }
    }

    /**
     * Ответ сервера приходит в главный поток (AWT EDT), а сцена теста живёт в потоке проверки:
     * ждём текст, прокручивая главный поток и кадры сцены.
     */
    private fun DesktopComposeUiTest.awaitText(text: String) {
        val deadline = System.currentTimeMillis() + 8_000
        while (onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty()) {
            if (System.currentTimeMillis() > deadline) error("текст «$text» не появился:\n" + onRoot().printToString())
            mainClock.advanceTimeByFrame()
            waitForIdle()
            SwingUtilities.invokeAndWait { }
            Thread.sleep(20)
        }
    }
}
