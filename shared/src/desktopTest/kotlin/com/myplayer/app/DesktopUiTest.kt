package com.myplayer.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.LocalCompatNavigationEventDispatcherOwner
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.click
import coil.imageLoader
import coil.memory.MemoryCache
import com.sun.net.httpserver.HttpServer
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.navigationevent.NavigationEventInput
import com.myplayer.app.audio.DesktopAudioEngine
import com.myplayer.app.audio.TestMedia
import com.myplayer.app.audio.awaitPlayer
import com.myplayer.app.AlarmConfig
import com.myplayer.app.AlarmRingService
import com.myplayer.app.AlarmRingingActivity
import com.myplayer.app.AlarmScheduler
import com.myplayer.app.AlarmStorage
import com.myplayer.app.audio.chirpWav
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.compat.DesktopActivityResultRegistry
import com.myplayer.app.compat.Hotkeys
import com.myplayer.app.compat.hasFocusedTextInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import com.myplayer.app.ThemeStorage
import com.myplayer.app.AppTheme
import com.myplayer.app.library.DesktopLibrary
import com.myplayer.app.system.DesktopSettings
import com.myplayer.app.system.DesktopShell
import com.myplayer.app.system.DesktopVolume
import com.myplayer.app.system.HotkeyBindings
import com.myplayer.app.system.HotkeySettings
import com.myplayer.app.system.NowPlaying
import com.myplayer.app.system.WidgetBody
import com.myplayer.app.system.WidgetCommand
import com.myplayer.app.system.widgetPalette
import com.myplayer.app.AppearanceSettings
import com.myplayer.app.TransportItem
import com.myplayer.app.AppPlatform
import com.myplayer.app.DesktopPlatformBridge
import com.myplayer.app.library.MusicLibrary
import com.myplayer.app.system.ScriptedTransport
import com.myplayer.app.PlayerTransport
import com.myplayer.app.WidgetConfig
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.json.JSONObject
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

/**
 * Общий интерфейс на Desktop без настоящего окна: MainActivity общего кода создаётся хостом
 * совместимого слоя как при запуске приложения (жизненный цикл, ViewModel), а её интерфейс
 * показывается в сцене теста размером с окно приложения. Звук беззвучный (см. [SilentAudio]).
 * Картинки снимаются в BAKA_UI_SNAPSHOT_DIR, если каталог задан; дерево элементов печатается
 * при BAKA_UI_DUMP=true.
 */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
class DesktopUiTest {
    private companion object {
        const val APP = "BakaBackerUiTest"

        /** Размер окна главного экрана. */
        const val WIDTH = 1180
        const val HEIGHT = 760

        /** Одно окружение на виртуальную машину: движок и библиотека папок — одиночки процесса. */
        val dataDir: File = Files.createTempDirectory("baka-ui-test").toFile()
        val music = File(dataDir, "music")
        var platformStarted = false

        /** Три коротких трека с тегами и обложкой — как после выбора папки с музыкой. */
        val trackTitles = listOf("Трек 1", "Трек 2", "Трек 3")

        /** Точка пустого места списка: по ней видно цвет фона темы. */
        const val BACKGROUND_X = 900
        const val BACKGROUND_Y = 500
    }

    private val activities = ArrayList<MainActivity>()

    /** Экраны, открытые поверх главного (звонящий будильник); закрываются вместе с ним. */
    private val overlays = CopyOnWriteArrayList<Activity>()

    /** Содержимое последнего экрана поверх главного: показывается в сцене над главным экраном. */
    private val overlay = mutableStateOf<(@Composable () -> Unit)?>(null)

    /** Дополнительное содержимое сцены поверх главного экрана (виджет рабочего стола). */
    private val sceneExtra = mutableStateOf<(@Composable () -> Unit)?>(null)

    /** Навигационный вход сцены теста: в него уходит Esc, не поглощённый элементами интерфейса. */
    @Volatile
    private var backInput: EscapeBackInput? = null

    /** Сеть главного экрана (счётчик игроков в диалоге игр, проверка сервера) идёт только сюда. */
    private var server: LocalBakaServer? = null
    private var realServerAddress: String? = null

    @BeforeTest
    fun setUp() {
        // другие тесты этого процесса могли переключить каталог данных
        AndroidCompatEnv.init(appName = APP, dataDir = dataDir)
        // настоящий сервер проверки не трогают: его роль играет заглушка на 127.0.0.1
        realServerAddress = OnlineServerConfig.serverAddress
        server = LocalBakaServer().also { OnlineServerConfig.serverAddress = it.address }
        // проверка нажимает на треки и пасхалки: звук уходит в подставное устройство, а не на колонки
        val outputChanged = SilentAudio.install()
        if (!platformStarted || outputChanged) {
            startDesktopPlatform(appName = APP, dataDir = dataDir)
            platformStarted = true
        }
        music.mkdirs()
    }

    @AfterTest
    fun tearDown() {
        AndroidCompatEnv.activityHost = null
        finishAll()
        // будильник, оставшийся от проверки, не должен зазвенеть в следующей
        AndroidCompatEnv.appContext?.let { context -> runCatching { context.stopService(Intent(context, AlarmRingService::class.java)) } }
        sceneExtra.value = null
        // беззвучный вывод действует только внутри этих проверок: остальные тесты движка видят настоящий выбор моста
        DesktopAudioEngine.useTestBridge(null)
        platformStarted = false
        server?.close()
        server = null
        realServerAddress?.let { OnlineServerConfig.serverAddress = it }
    }

    @Test
    fun `first launch goes through onboarding to the player`() {
        context().getSharedPreferences("baka_backer_onboarding_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        assertFalse(OnboardingPrefs.isCompleted(context()))
        GachaManager.resetToDefaultState(context())
        writeTracks()
        runBlocking { ThemeStorage.saveTheme(context(), AppTheme.DARK) }
        try {
            launch {
                waitForText("Добро пожаловать в Baka Backer!")
                waitForText("Начать настройку")
                snapshot("onboarding-welcome")
                waitForText("Начать настройку").performClick()

                // вместо разрешений Android — настройка плеера: папки, тема, устройство вывода, аккаунт
                waitForText("Папки с музыкой")
                waitForText(music.absolutePath)
                snapshot("onboarding-setup")
                // тема применяется сразу и запоминается
                waitForText("Оформление")
                onNodeWithText("Светлая").performClick()
                assertEquals(AppTheme.LIGHT, runBlocking { ThemeStorage.getAppearanceFlow(context()).first() }.appTheme)
                // устройства вывода: список, если движок их уже нашёл, иначе подсказка
                waitForText("Устройство вывода")
                assertTrue(
                    onAllNodesWithText("Авто (приоритет ЦАП)", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                        onAllNodesWithText("Устройства появятся", substring = true).fetchSemanticsNodes().isNotEmpty()
                )
                // вход по желанию
                onNodeWithText("Войти в аккаунт")
                waitForText("Далее").performClick()

                waitForText("Приятного пользования!")
                snapshot("onboarding-finale")
                waitForText("Открыть плеер").performClick()
                waitForText("Трек 1")
            }
            assertTrue(OnboardingPrefs.isCompleted(context()), "после онбординга он считается пройденным")
        } finally {
            runBlocking { ThemeStorage.saveTheme(context(), AppTheme.DARK) }
        }
    }

    @Test
    fun `desktop settings omit profile file transfer and library volume controls the player`() {
        prepareLibrary()
        val previous = DesktopVolume.appVolume.value
        try {
            launch {
                waitForText("Трек 1")
                waitForText("Обновления и информация")
                onNodeWithText("Резервная копия").assertDoesNotExist()
                val volume = onNodeWithContentDescription("Громкость плеера")
                volume.assertIsDisplayed().performMouseInput { click(center) }
                waitUntil(timeoutMillis = 5_000) { DesktopVolume.appVolume.value.percent in 48..52 }
                val selected = DesktopVolume.appVolume.value
                onNodeWithContentDescription("Выключить звук").performClick()
                assertTrue(DesktopVolume.appVolume.value.muted)
                onNodeWithContentDescription("Включить звук").performClick()
                DesktopVolume.restoreAppVolume(context())
                assertEquals(selected, DesktopVolume.appVolume.value)
                snapshot("volume-library")
                // Exercise each full-player control style independently of the animated sheet.
                val sliders = onAllNodesWithContentDescription("Громкость плеера")
                for (layout in ControlsLayout.entries) {
                    sceneExtra.value = {
                        Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                            DesktopPlayerControls(layout, gradient = false) {}
                        }
                    }
                    waitForIdle()
                    val nodes = sliders.fetchSemanticsNodes()
                    assertEquals(2, nodes.size, layout.name)
                    val index = nodes.withIndex().maxBy { it.value.boundsInRoot.center.y }.index
                    sliders[index].assertIsDisplayed()
                    if (layout == ControlsLayout.SALT_PLAYER) {
                        sliders[index].performMouseInput { click(center.copy(x = center.x / 2)) }
                        waitForIdle()
                    }
                }
                sceneExtra.value = null
                assertTrue(DesktopVolume.appVolume.value.percent in 18..28)
            }
        } finally {
            DesktopVolume.preview(previous.percent)
            DesktopVolume.savePreview(context())
            if (previous.muted) DesktopVolume.toggleAppMute(context())
        }
    }

    /** Выбранная в диалоге папка с одним треком «Фолд-трек»; диалог выбора подменён ответом на неё. */
    private fun extraFolder(): File {
        val extra = Files.createTempDirectory("baka-onboarding-extra").toFile()
        File(extra, "01 Folder track.wav").writeBytes(
            TestMedia.wavWithChunks(
                chirpWav(6, 44_100),
                "id3 " to TestMedia.id3v23(mapOf("TIT2" to "Фолд-трек", "TPE1" to "Дымовой тест", "TALB" to "Альбом"), TestMedia.PNG)
            )
        )
        DesktopActivityResultRegistry.scripted = { contract, _ ->
            if (contract is androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree) {
                Activity.RESULT_OK to Intent().setData(DocumentsContract.buildTreeUri(extra))
            } else null
        }
        return extra
    }

    @Test
    fun `a folder chosen during onboarding joins the library`() {
        context().getSharedPreferences("baka_backer_onboarding_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        GachaManager.resetToDefaultState(context())
        writeTracks()
        val extra = extraFolder()
        try {
            launch {
                waitForText("Начать настройку").performClick()
                waitForText("Папки с музыкой")
                waitForText(music.absolutePath)
                // системный диалог выбора папки заменён ответом
                waitForText("Добавить папку…").performClick()
                waitForText(extra.absolutePath)
                assertEquals(
                    listOf(music.absoluteFile, extra.absoluteFile),
                    DesktopLibrary.library.folders().map { it.absoluteFile }
                )
                // прежнюю папку убрали: осталась только выбранная
                onAllNodesWithContentDescription("Убрать папку").onFirst().performClick()
                waitForGone(music.absolutePath)
                assertEquals(listOf(extra.absoluteFile), DesktopLibrary.library.folders().map { it.absoluteFile })
                waitForText("Далее").performClick()
                waitForText("Открыть плеер").performClick()
                waitForText("Фолд-трек")
                waitForGone("Трек 1")
            }
        } finally {
            DesktopActivityResultRegistry.scripted = null
            extra.deleteRecursively()
        }
    }

    @Test
    fun `music folders can be changed from the settings`() {
        prepareLibrary()
        val extra = extraFolder()
        try {
            launch {
                waitForText("Трек 1")
                fun openFolders() {
                    // пункт в конце прокручиваемого меню: сначала он появляется в поле зрения
                    val rows = onAllNodesWithText("Папки с музыкой", substring = true)
                    waitUntil(timeoutMillis = 15_000) { rows.fetchSemanticsNodes().isNotEmpty() }
                    rows.onFirst().performScrollTo()
                    rows.onFirst().performClick()
                    waitForText("Добавить папку…")
                }
                openFolders()
                waitForText("Добавить папку…").performClick()
                waitForText(extra.absolutePath)
                click("Готово")
                // библиотека перечитана: трек из новой папки виден в списке
                waitForText("Фолд-трек")
                // убрали папку — трек из неё исчез
                openFolders()
                onAllNodesWithContentDescription("Убрать папку").onLast().performClick()
                waitForGone(extra.absolutePath)
                click("Готово")
                waitForGone("Фолд-трек")
                assertEquals(listOf(music.absoluteFile), DesktopLibrary.library.folders().map { it.absoluteFile })
            }
        } finally {
            DesktopActivityResultRegistry.scripted = null
            extra.deleteRecursively()
        }
    }

    @Test
    fun `public catalog plays without a streaming account`() {
        prepareLibrary()
        val http = HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 4)
        val audio = chirpWav(6, 44_100)
        val media = "m_" + "a".repeat(24)
        http.createContext("/api/music") { exchange ->
            val bytes = """{"ok":true,"tracks":[{"id":1,"title":"PublicTest","artist":"Example","author":"Test","durationMs":6000,"ownerId":2,"mediaId":"$media"}]}""".toByteArray()
            exchange.responseHeaders.add("Content-Type","application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        http.createContext("/api/media/$media") { exchange ->
            val from = exchange.requestHeaders.getFirst("Range")?.substringAfter("=")?.substringBefore("-")?.toIntOrNull()
            val offset = from ?: 0
            val count = audio.size - offset
            exchange.responseHeaders.add("Content-Type","audio/wav")
            if (from != null) exchange.responseHeaders.add("Content-Range","bytes $offset-${audio.lastIndex}/${audio.size}")
            exchange.sendResponseHeaders(if (from == null) 200 else 206, count.toLong())
            exchange.responseBody.use { it.write(audio, offset, count) }
        }
        val saved = OnlineServerConfig.serverAddress
        http.start()
        try {
            OnlineServerConfig.serverAddress = "127.0.0.1:${http.address.port}"
            launch {
                waitForText("Трек 1")
                onNodeWithText("Сервер").performClick()
                val before = SilentAudio.streams
                waitForText("PublicTest").performClick()
                assertTrue(SilentAudio.awaitNewStream(before, frames = 22_050))
            }
        } finally {
            OnlineServerConfig.serverAddress = saved
            http.stop(0)
        }
    }

    @Test
    fun `a track from the library plays through the engine`() {
        prepareLibrary()
        launch {
            waitForText("Трек 1")
            val streamsBefore = SilentAudio.streams
            waitForText("Трек 1").performClick()
            // мини-плеер раскрылся, и звук трека пошёл в подставное устройство через движок приложения
            assertTrue(SilentAudio.awaitNewStream(streamsBefore, frames = 22_050), "звук трека не пошёл через движок")
            onAllNodesWithText("Трек 1", substring = true).onFirst().assertExists()
        }
    }

    @Test
    fun `themes recolor the player`() {
        prepareLibrary()
        launch {
            waitForText("Трек 1")
            val dark = background()
            assertTrue(luminance(dark) < 70f, "тёмная тема должна быть тёмной: ${hex(dark)}")

            openThemes()
            clickRow("Светлая")
            closeThemes()
            val light = background()
            assertTrue(luminance(light) > 200f, "светлая тема должна быть светлой: ${hex(light)}")

            openThemes()
            clickRow("Тёплая бумага")
            closeThemes()
            val sepia = background()
            assertTrue(
                luminance(sepia) in 180f..250f && red(sepia) > blue(sepia) + 8,
                "тёплая бумага должна быть бежевой: ${hex(sepia)}"
            )

            openThemes()
            clickRow("Тёмная")
            onAllNodes(isToggleable()).onFirst().performClick()
            closeThemes()
            val amoled = background()
            assertEquals(0xFF000000.toInt(), amoled, "AMOLED — чистый чёрный поверх любой темы")
        }
    }

    @Test
    fun `gacha pull gives a card that tilts after the mouse`() {
        prepareLibrary()
        launch {
            waitForText("Гача и коллекция").performClick()
            waitForText("Крутить ×1").performClick()
            waitForText("ПОЛУЧЕНО!")
            snapshot("gacha-pull")
            waitForText("Продолжить").performClick()
            waitForText("Коллекция").performClick()
            waitForIdle()
            snapshot("gacha-collection")

            val card = GachaManager.state.value.ownedItemIds.first { GachaCatalog.find(it)?.category == GachaCategory.CARD }
            val name = GachaCatalog.find(card)!!.name
            clickVisible(name)
            waitForText("Применить в плеере")
            // арт карточки в диалоге осмотра: последний корень — диалог, плитки вкладок остаются позади
            val art = onAllNodesWithContentDescription(name).onLast()
            val bounds = art.fetchSemanticsNode().boundsInRoot
            // точки у правого края в верхней трети карточки: в покое там рисунок,
            // при наклоне за курсором верхний правый угол уходит и проглядывает фон диалога
            val nearTopRightEdge = listOf(
                Offset(bounds.right - 14f, bounds.top + 30f),
                Offset(bounds.right - 22f, bounds.top + 45f),
                Offset(bounds.right - 30f, bounds.top + 60f)
            )
            val container = Offset(bounds.right + 14f, bounds.center.y)
            val rest = captureScene()
            snapshot("gacha-card-rest")
            val background = rest.toPixelMap()[container.x.toInt(), container.y.toInt()]
            fun artPixels(image: ImageBitmap) = nearTopRightEdge.count { differs(image, it, background) }
            assertEquals(3, artPixels(rest), "в покое карточка занимает место до правого края")

            art.performMouseInput {
                enter(center)
                moveTo(Offset(center.x + width * 0.42f, center.y - height * 0.42f))
            }
            waitForIdle()
            snapshot("gacha-card-hover")
            assertTrue(artPixels(captureScene()) <= 1, "при наведении в правый верхний угол карточка наклоняется и край уходит")

            art.performMouseInput { exit() }
            waitForIdle()
            assertEquals(3, artPixels(captureScene()), "без курсора карточка возвращается в покой")
        }
    }

    @Test
    fun `Teto button opens games and chat and Escape folds them`() {
        prepareLibrary()
        launch {
            waitForText("Трек 1")
            onNodeWithContentDescription("Открыть меню игр и чата").performClick()
            waitForText("Игры")
            waitForText("Чат")
            snapshot("teto-menu")

            click("Игры")
            waitForText("Одиночные")
            snapshot("games-dialog")
            // список игр — диалог Compose: Esc закрывает его и возвращает в плеер
            goBack()
            waitForGone("Одиночные")
            waitForText("Трек 1")
            // меню Тето свернулось ещё при открытии списка игр, как и на Android
            onNodeWithContentDescription("Открыть меню игр и чата").assertExists()

            // раскрытое меню Тето сворачивается по Esc
            onNodeWithContentDescription("Открыть меню игр и чата").performClick()
            waitForText("Чат")
            goBack()
            waitForGone("Чат")
            onNodeWithContentDescription("Открыть меню игр и чата").assertExists()
        }
    }

    @Test
    fun `zombie combat keeps Space and movement after mouse launch through player hotkeys`() {
        prepareLibrary()
        ZombieSession.reset()
        try {
            launch {
                waitForText("Трек 1")
                val player = ScriptedTransport()
                withTransport(player) {
                    press(Key.Spacebar)
                    assertEquals(listOf("play"), player.calls, "Пробел в плеере должен запускать воспроизведение")
                    onNodeWithContentDescription("Открыть меню игр и чата").performClick()
                    click("Игры")
                    waitForText("Одиночные")
                    assertEquals(
                        1,
                        onAllNodesWithText("Зомби-шутер").fetchSemanticsNodes().size,
                        "Зомби-шутер должен остаться только во вкладке «Мультиплеер»"
                    )
                    click("Мультиплеер")
                    waitUntil(timeoutMillis = 5_000) {
                        runCatching { onNodeWithText("Зомби-шутер").assertIsDisplayed(); true }.getOrDefault(false)
                    }
                    click("Зомби-шутер")
                    val start = waitForText("В бой!")
                    mainClock.autoAdvance = false
                    try {
                        start.performMouseInput { click(center) }
                        mainClock.advanceTimeBy(128)
                        val engine = ZombieSession.getOrCreate(context())
                        assertEquals(ZombieGameStatus.RUNNING, engine.status)
                        press(Key.P)
                        assertEquals(ZombieGameStatus.PAUSED, engine.status)
                        mainClock.advanceTimeBy(64)
                        press(Key.P)
                        mainClock.advanceTimeBy(64)
                        val origin = engine.playerX
                        checkNotNull(scene).sendKeyEvent(KeyEvent(Key.D, KeyEventType.KeyDown))
                        press(Key.Spacebar)
                        mainClock.advanceTimeBy(192)
                        assertTrue(engine.playerX > origin + 80f, "Пробел после клика должен сдвинуть героя")
                        assertEquals(listOf("play"), player.calls, "Пробел в бою не должен ставить музыку плеера на паузу")
                        val afterDash = engine.playerX
                        mainClock.advanceTimeBy(80)
                        assertTrue(engine.playerX > afterDash, "Движение продолжается после рывка")
                        checkNotNull(scene).sendKeyEvent(KeyEvent(Key.D, KeyEventType.KeyUp))
                        assertEquals(0f, engine.moveInputX)
                        // Стрелки в бою также не утекают в перемотку плеера
                        checkNotNull(scene).sendKeyEvent(KeyEvent(Key.DirectionRight, KeyEventType.KeyDown))
                        mainClock.advanceTimeBy(64)
                        assertTrue(engine.moveInputX > 0.5f)
                        checkNotNull(scene).sendKeyEvent(KeyEvent(Key.DirectionRight, KeyEventType.KeyUp))
                        assertEquals(listOf("play"), player.calls, "Стрелки в бою не должны перематывать трек")
                        // Выход в плеер возвращает глобальный Пробел плееру
                        engine.applyClientSnapshot(1, 0f, engine.status, 0) {}
                        engine.localPlayer.kills = 0
                        engine.localPlayer.xpEarned = 0
                        engine.localPlayer.creditsEarned = 0
                        onNodeWithContentDescription("Закрыть").performClick()
                        mainClock.advanceTimeBy(500)
                        waitForIdle()
                        assertFalse(ZombieSession.combatKeysActive, "После выхода combatKeysActive должен сброситься")
                        press(Key.Spacebar)
                        assertEquals(listOf("play", "pause"), player.calls, "После выхода Пробел снова ставит музыку на паузу")
                    } finally {
                        mainClock.autoAdvance = true
                    }
                }
            }
        } finally {
            ZombieSession.reset()
        }
    }

    @Test
    fun `novel fades both portraits out and back in`() {
        val script = context().resources.openRawResource(com.myplayer.app.shared.R.raw.baka_backer_vn_alpha)
            .bufferedReader(Charsets.UTF_8).use { VnScriptParser.parse(it.readText()) }
        var node by mutableStateOf(script.getValue("d1_a1_01"))
        runDesktopComposeUiTest(width = WIDTH, height = HEIGHT) {
            setContent { NovelCharacters(node, VnScene.Morning, compact = false, effects = true) }
            waitUntil(timeoutMillis = 15_000) {
                onAllNodesWithContentDescription("Касане Тето").fetchSemanticsNodes().isNotEmpty() &&
                    onAllNodesWithContentDescription("Мику").fetchSemanticsNodes().isNotEmpty()
            }
            waitForIdle()
            // Sample the two halves separately so a suddenly removed second layer cannot hide in the sum.
            fun coverage(): List<Float> {
                val bitmap = ImageBitmap(WIDTH, HEIGHT)
                checkNotNull(scene).render(Canvas(bitmap), mainClock.currentTime * 1_000_000L)
                val pixels = bitmap.toPixelMap()
                return listOf(0, WIDTH / 2).map { start ->
                    var total = 0f
                    for (x in start until start + WIDTH / 2 step 8) {
                        for (y in 0 until HEIGHT step 8) total += pixels[x, y].alpha
                    }
                    total
                }
            }
            val full = coverage()
            mainClock.autoAdvance = false
            try {
                node = script.getValue("start")
                mainClock.advanceTimeBy(128)
                val halfway = coverage()
                mainClock.advanceTimeBy(400)
                val gone = coverage()
                for (i in full.indices) {
                    assertTrue(full[i] > 0f)
                    assertTrue(halfway[i] > 0f && halfway[i] < full[i], "Layer $i jumped: $full → $halfway → $gone")
                    assertEquals(0f, gone[i])
                }
                node = script.getValue("d1_a1_01")
                waitUntil(timeoutMillis = 15_000) {
                    mainClock.advanceTimeByFrame()
                    onAllNodesWithContentDescription("Касане Тето").fetchSemanticsNodes().isNotEmpty()
                }
                mainClock.advanceTimeBy(96)
                val entering = coverage()
                mainClock.advanceTimeBy(400)
                val back = coverage()
                for (i in full.indices) {
                    assertTrue(entering[i] > 0f && entering[i] < back[i], "Layer $i jumped: $gone → $entering → $back")
                    assertEquals(full[i], back[i], 0.1f)
                }
            } finally {
                mainClock.autoAdvance = true
            }
        }
    }

    @Test
    fun `novel loads a sprite and restores its place after leaving the arcade`() {
        prepareLibrary()
        context().getSharedPreferences("baka_vn_state_v1", Context.MODE_PRIVATE).edit().clear().commit()
        VnSaveStore.setFastText(context(), false)
        launch {
            waitForText("Трек 1")
            repeat(2) { visit ->
                onNodeWithContentDescription("Открыть меню игр и чата").performClick()
                click("Игры")
                waitForText("Одиночные")
                val soloItem = onAllNodesWithText("Сапёр").onFirst()
                repeat(5) {
                    soloItem.performMouseInput { moveTo(center); scroll(Offset(0f, -3f)) }
                    mainClock.advanceTimeBy(2_000)
                    waitForIdle()
                }
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithText("Визуальная новелла").fetchSemanticsNodes().isNotEmpty()
                }
                click("Визуальная новелла")
                if (visit == 0) {
                    waitForText("убрать руку с экрана.")
                    press(Key.Spacebar)
                    waitForText("у меня вопрос к твоей подборке")
                    press(Key.DirectionLeft)
                    waitForText("убрать руку с экрана.")
                    press(Key.Enter)
                } else {
                    click("Продолжить · День 1")
                }
                waitForText("у меня вопрос к твоей подборке")
                waitUntil(timeoutMillis = 15_000) {
                    onAllNodesWithContentDescription("Касане Тето").fetchSemanticsNodes().isNotEmpty()
                }
                assertTrue(com.myplayer.app.system.DesktopPerformance.state.value.playingGame)
                onNodeWithContentDescription("Выйти").performClick()
                waitForGone("у меня вопрос к твоей подборке")
                waitUntil(timeoutMillis = 15_000) {
                    !com.myplayer.app.system.DesktopPerformance.state.value.playingGame
                }
                waitForText("Трек 1")
            }
        }
        assertTrue(VnSaveStore.load(context()) != null)
    }

    @Test
    fun `performance mode switches from settings and survives reload`() {
        prepareLibrary()
        launch {
            val performance = com.myplayer.app.system.DesktopPerformance
            val context = context()
            try {
                waitForText("Производительность").performScrollTo().performClick()
                clickRow("Игровой")
                waitForText("Режим «Игровой»")
                performance.load(context, visible = true)
                assertFalse(performance.state.value.canAnalyze)
                click("Производительность")
                clickRow("Экономный")
                waitForText("Режим «Экономный»")
                assertTrue(performance.state.value.canAnalyze)
            } finally {
                performance.select(context, com.myplayer.app.system.PerformanceMode.NORMAL)
            }
        }
    }

    @Test
    fun `streaming auth dialogs support automatic browser login and manual token fallback`() {
        runDesktopComposeUiTest(width = WIDTH, height = HEIGHT) {
            var active by mutableStateOf("yandex")
            var capturedYandex by mutableStateOf<String?>(null)
            var dismissed by mutableStateOf(false)
            setContent {
                if (!dismissed) {
                    when (active) {
                        "yandex" -> YandexAuthDialog(false, null, onTokenCaptured = { capturedYandex = it }, onDismiss = { dismissed = true })
                        "soundcloud" -> SoundCloudAuthDialog(false, null, onTokenCaptured = {}, onDismiss = { dismissed = true })
                        "youtube" -> YouTubeMusicAuthDialog(false, null, onCookiesCaptured = {}, onDismiss = { dismissed = true })
                        "spotify" -> PlatformSpotifyAuthDialog(SpotifyAccountState(), onStartOAuth = {}, onDismiss = { dismissed = true })
                    }
                }
            }

            waitForText("Вход в Яндекс Музыку")
            onNodeWithText("Войти через браузер").assertIsDisplayed()
            onNodeWithText("По токену").performClick()
            waitForIdle()
            onNode(hasSetTextAction()).performTextInput("https://music.yandex.ru/#access_token=y0_UiTestCapturedToken999&token_type=bearer")
            onNodeWithText("Войти").performClick()
            waitForIdle()
            assertEquals("y0_UiTestCapturedToken999", capturedYandex)

            active = "soundcloud"
            waitForText("Вход в SoundCloud")
            onNodeWithText("Войти через браузер").assertIsDisplayed()
            onNodeWithText("По токену").assertIsDisplayed()

            active = "youtube"
            waitForText("Вход в YouTube Music")
            onNodeWithText("Войти через браузер").assertIsDisplayed()
            onNodeWithText("Ввести Cookie").assertIsDisplayed()

            active = "spotify"
            waitForText("Вход в Spotify")
            onNodeWithText(SPOTIFY_DESKTOP_REDIRECT).assertIsDisplayed()
            onNodeWithText("Отмена").performClick()
            waitForIdle()
            assertTrue(dismissed)
        }
    }

    @Test
    fun `wheel at the top offers a real refresh button and click reloads once`() {
        prepareLibrary()
        launch {
            waitForText("Трек 1")
            val previous = AndroidCompatEnv.toastSink
            val completions = java.util.concurrent.atomic.AtomicInteger()
            AndroidCompatEnv.toastSink = { text, _ ->
                if (text.startsWith("Медиатека обновлена")) completions.incrementAndGet()
            }
            try {
                val refresh = onNodeWithContentDescription("Обновить текущую страницу")
                refresh.assertDoesNotExist()
                onAllNodesWithText("Трек 1").onFirst().performMouseInput {
                    moveTo(center)
                    scroll(Offset(0f, -3f))
                }
                mainClock.advanceTimeBy(300)
                refresh.assertIsDisplayed()
                assertEquals(0, completions.get())
                refresh.performMouseInput { click(center) }
                waitUntil(timeoutMillis = 10_000) { completions.get() == 1 }
                refresh.assertDoesNotExist()
                assertEquals(1, completions.get())
            } finally {
                AndroidCompatEnv.toastSink = previous
            }
        }
    }

    @Test
    fun `streaming refresh targets the visible playlist search or library`() {
        val calls = mutableListOf<String>()
        fun target(playlist: String?, query: String) = streamingRefresh(
            playlist, false, { calls.add(it) }, query, false, { calls.add("search") }, true, { calls.add("library") }
        )
        target("playlist", "track").run()
        target(null, "track").run()
        val library = target(null, "")
        assertTrue(library.isRefreshing)
        library.run()
        assertEquals(listOf("playlist", "search", "library"), calls)
    }

    @Test
    fun `avatar stays visible through chat updates on first load and changes with URL`() {
        val http = HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 4)
        val hits = java.util.concurrent.atomic.AtomicInteger()
        http.createContext("/") { exchange ->
            hits.incrementAndGet()
            val rgb = if (exchange.requestURI.path == "/one") 0xff0000 else 0x0000ff
            val img = java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB)
            img.setRGB(0, 0, rgb)
            exchange.responseHeaders.add("Cache-Control", "no-store")
            exchange.sendResponseHeaders(200, 0)
            exchange.responseBody.use { javax.imageio.ImageIO.write(img, "png", it) }
        }
        http.start()
        val base = "http://127.0.0.1:${http.address.port}"
        val cache = context().imageLoader.memoryCache
        fun forget(path: String) = cache.remove(MemoryCache.Key("$base/$path|30|30"))
        try {
            runDesktopComposeUiTest(width = 80, height = 80) {
                var name by mutableStateOf("A")
                var path by mutableStateOf("one")
                setContent {
                    Box(Modifier.fillMaxSize()) {
                        MessengerAvatar(name, "$base/$path", "#00ff00", sizeDp = 30.dp)
                    }
                }
                @OptIn(InternalComposeUiApi::class)
                fun pixel(): Int {
                    val bitmap = ImageBitmap(80, 80)
                    scene!!.render(Canvas(bitmap), System.nanoTime())
                    return bitmap.toPixelMap()[15, 15].toArgb() and 0xffffff
                }
                waitUntil(timeoutMillis = 5_000) { pixel() == 0xff0000 }
                // Уже нарисованная фотография должна остаться даже при вытеснении из кэша.
                assertTrue(forget("one"))
                repeat(12) {
                    name = "User $it"
                    waitForIdle()
                    assertEquals(0xff0000, pixel())
                }
                path = "two"
                waitUntil(timeoutMillis = 5_000) { pixel() == 0x0000ff }
                assertEquals(2, hits.get())
            }
        } finally {
            http.stop(0)
            forget("one")
            forget("two")
        }
    }

    @Test
    fun `unremembered ImageRequest stays visible through rapid recompositions without flickering`() {
        val http = HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 4)
        val hits = java.util.concurrent.atomic.AtomicInteger()
        http.createContext("/") { exchange ->
            hits.incrementAndGet()
            val rgb = if (exchange.requestURI.path == "/cover-a") 0xff0000 else 0x0000ff
            val img = java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB)
            img.setRGB(0, 0, rgb)
            exchange.responseHeaders.add("Cache-Control", "no-store")
            exchange.sendResponseHeaders(200, 0)
            exchange.responseBody.use { javax.imageio.ImageIO.write(img, "png", it) }
        }
        http.start()
        val base = "http://127.0.0.1:${http.address.port}"
        val ctx = context()
        val cache = ctx.imageLoader.memoryCache
        fun forget(path: String) = cache.remove(MemoryCache.Key("$base/$path|original"))
        try {
            runDesktopComposeUiTest(width = 80, height = 80) {
                var tick by mutableStateOf(0)
                var path by mutableStateOf("cover-a")
                setContent {
                    // Читаем tick, чтобы имитировать 250-мс рекомпозиции чата во время игры трека,
                    // и намеренно передаём новый ImageRequest.Builder(...) без remember.
                    val activeTick = tick
                    Box(Modifier.fillMaxSize()) {
                        coil.compose.AsyncImage(
                            model = coil.request.ImageRequest.Builder(ctx)
                                .data("$base/$path")
                                .crossfade(180)
                                .build(),
                            contentDescription = "tick-$activeTick",
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                @OptIn(InternalComposeUiApi::class)
                fun pixel(): Int {
                    val bitmap = ImageBitmap(80, 80)
                    scene!!.render(Canvas(bitmap), System.nanoTime())
                    return bitmap.toPixelMap()[40, 40].toArgb() and 0xffffff
                }
                waitUntil(timeoutMillis = 5_000) { pixel() == 0xff0000 }
                repeat(16) {
                    tick++
                    waitForIdle()
                    assertEquals(0xff0000, pixel(), "Изображение моргнуло на рекомпозиции #$tick")
                }
                assertEquals(1, hits.get(), "Не должно быть повторных сетевых запросов при неизменном URL")
                path = "cover-b"
                waitUntil(timeoutMillis = 5_000) { pixel() == 0x0000ff }
                assertEquals(2, hits.get())
            }
        } finally {
            http.stop(0)
            forget("cover-a")
            forget("cover-b")
        }
    }

    @Test
    fun `chat auto scrolls to incoming messages only when near bottom`() {
        val chatId = 1
        val chat = MessengerChatSummary(
            id = chatId,
            type = MessengerChatType.GLOBAL,
            title = "Общий чат"
        )
        fun msg(id: Int) = MessengerMessage(
            id = id,
            chatId = chatId,
            senderId = 77,
            senderUsername = "Fergerdeter",
            text = "Сообщение #$id — проверка умной прокрутки ленты",
            createdAt = 1_700_000_000_000L + id * 60_000L
        )
        runDesktopComposeUiTest(width = 480, height = 520) {
            var uiState by mutableStateOf(
                MessengerUiState(
                    isGuest = true,
                    chats = listOf(chat),
                    activeChatId = chatId,
                    messagesByChat = mapOf(chatId to (25 downTo 1).map(::msg))
                )
            )
            setContent {
                androidx.compose.material3.MaterialTheme {
                    MessengerConversationScreen(
                        chatId = chatId,
                        state = uiState,
                        currentTrack = null,
                        isPlaying = false,
                        localLibraryTracks = emptyList(),
                        useBgCover = false,
                        gachaState = GachaState(),
                        onBack = {},
                        onOpenLogin = {},
                        onPlayMessengerTracks = { _, _ -> },
                        onPlayMetadataTrack = { _, _ -> },
                        onOpenGameFromInvite = { _, _ -> }
                    )
                }
            }
            waitForIdle()
            onNodeWithText("Сообщение #25 — проверка умной прокрутки ленты", substring = true).assertIsDisplayed()

            // 1. Пользователь у низа ленты: входящее сообщение должно автоматически появиться внизу.
            uiState = uiState.copy(messagesByChat = mapOf(chatId to (26 downTo 1).map(::msg)))
            waitUntil(timeoutMillis = 3_000) {
                onAllNodesWithText("Сообщение #26 — проверка умной прокрутки ленты", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Сообщение #26 — проверка умной прокрутки ленты", substring = true).assertIsDisplayed()

            // 2. Прокручиваем ленту вверх к истории и убеждаемся, что появилась кнопка «Вниз».
            repeat(18) {
                scene!!.sendPointerEvent(
                    PointerEventType.Scroll,
                    Offset(240f, 260f),
                    scrollDelta = Offset(0f, -6f)
                )
                waitForIdle()
            }
            waitUntil(timeoutMillis = 3_000) {
                onAllNodesWithContentDescription("Вниз").fetchSemanticsNodes().isNotEmpty()
            }

            // 3. Пока пользователь читает историю, приходят 2 новых сообщения — автоскролл НЕ дёргает вверх/вниз,
            //    а на кнопке «Вниз» появляется бейдж с числом «2».
            uiState = uiState.copy(messagesByChat = mapOf(chatId to (28 downTo 1).map(::msg)))
            waitUntil(timeoutMillis = 3_000) {
                onAllNodesWithText("2").fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(
                onAllNodesWithText("Сообщение #28 — проверка умной прокрутки ленты", substring = true)
                    .fetchSemanticsNodes().isEmpty(),
                "Не должно скроллить вниз, пока пользователь читает историю"
            )

            // 4. Клик по кнопке «Вниз» возвращает к самому свежему сообщению.
            onNodeWithContentDescription("Вниз").performClick()
            waitUntil(timeoutMillis = 3_000) {
                onAllNodesWithText("Сообщение #28 — проверка умной прокрутки ленты", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Сообщение #28 — проверка умной прокрутки ленты", substring = true).assertIsDisplayed()
        }
    }

    @Test
    fun `five wheel notches at the bottom of the solo list reveal the secret boss`() {
        prepareLibrary()
        launch {
            waitForText("Трек 1")
            onNodeWithContentDescription("Открыть меню игр и чата").performClick()
            waitForText("Игры")
            click("Игры")
            waitForText("Одиночные")
            val boss = onAllNodesWithText("Безымянное Б▓ж░ство").onFirst()
            boss.assertDoesNotExist()
            // колесо над списком вниз у нижней границы — тот же «рывок», что свайп вверх на телефоне:
            // четыре щелчка ничего не дают, пятый открывает босса
            val list = onAllNodesWithText("Сапёр").onFirst()
            fun notch() {
                list.performMouseInput { moveTo(center); scroll(Offset(0f, 3f)) }
                mainClock.advanceTimeBy(2_000)
                waitForIdle()
            }
            repeat(4) { notch() }
            assertTrue(onAllNodesWithText("Безымянное Б▓ж░ство").fetchSemanticsNodes().isEmpty(), "четырёх щелчков мало")
            notch()
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("Безымянное Б▓ж░ство").fetchSemanticsNodes().isNotEmpty()
            }
            snapshot("secret-boss")
        }
    }

    @Test
    fun `five wheel notches at the top of the solo list reveal the visual novel and zombie shooter is only in multiplayer`() {
        prepareLibrary()
        launch {
            waitForText("Трек 1")
            onNodeWithContentDescription("Открыть меню игр и чата").performClick()
            waitForText("Игры")
            click("Игры")
            waitForText("Одиночные")
            // На старте новелла и босс спрятаны, а Зомби-шутер есть только один раз (во вкладке «Мультиплеер»)
            assertTrue(onAllNodesWithText("Визуальная новелла").fetchSemanticsNodes().isEmpty(), "новелла должна быть скрыта")
            assertTrue(onAllNodesWithText("Безымянное Б▓ж░ство").fetchSemanticsNodes().isEmpty(), "босс должен быть скрыт")
            assertEquals(
                1,
                onAllNodesWithText("Зомби-шутер").fetchSemanticsNodes().size,
                "в списке одиночных игр Зомби-шутера быть не должно"
            )
            // колесо вверх у верхней границы: четыре щелчка мало, пятый открывает новеллу сверху списка
            val list = onAllNodesWithText("Сапёр").onFirst()
            fun notchUp() {
                list.performMouseInput { moveTo(center); scroll(Offset(0f, -3f)) }
                mainClock.advanceTimeBy(2_000)
                waitForIdle()
            }
            repeat(4) { notchUp() }
            assertTrue(onAllNodesWithText("Визуальная новелла").fetchSemanticsNodes().isEmpty(), "четырёх щелчков вверх мало")
            notchUp()
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("Визуальная новелла").fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(onAllNodesWithText("Безымянное Б▓ж░ство").fetchSemanticsNodes().isEmpty(), "щёлкание вверх не должно открывать босса")
            val novelTop = onAllNodesWithText("Визуальная новелла").onFirst().fetchSemanticsNode().boundsInRoot.top
            val sekaiTop = onAllNodesWithText("Baka Sekai (4K)").onFirst().fetchSemanticsNode().boundsInRoot.top
            assertTrue(novelTop < sekaiTop, "Визуальная новелла должна появляться сверху списка одиночных игр")
            // Во вкладке «Мультиплеер» Зомби-шутер виден и доступен
            click("Мультиплеер")
            waitUntil(timeoutMillis = 5_000) {
                runCatching { onNodeWithText("Зомби-шутер").assertIsDisplayed(); true }.getOrDefault(false)
            }
        }
    }

    @Test
    fun `Escape closes the themes dialog and leaves the player`() {
        prepareLibrary()
        launch {
            waitForText("Трек 1")
            openThemes()
            snapshot("themes-dialog")
            goBack()
            waitForGone("Готово")
            waitForText("Трек 1")
        }
    }

    @Test
    fun `Escape closes the menu above search first and only then the search itself`() {
        prepareLibrary()
        launch {
            waitForText("Трек 1")
            // поиск закрывается через BackHandler — так же, как подсценарии и игры
            onNodeWithContentDescription("Поиск").performClick()
            waitForText("Поиск трека или артиста...")
            // меню сортировки открыто позже поиска: оно стоит «выше», как диалог поверх экрана
            onNodeWithContentDescription("Сортировка").performClick()
            waitForText("По длительности")
            goBack()
            waitForGone("По длительности")
            waitForText("Поиск трека или артиста...")

            goBack()
            waitForGone("Поиск трека или артиста...")
            waitForText("Трек 1")
        }
    }

    @Test
    fun `Escape returns from the Gacha screen to the library`() {
        prepareLibrary()
        launch {
            waitForText("Гача и коллекция").performClick()
            waitForText("Крутить ×1")
            goBack()
            waitForGone("Крутить ×1")
            waitForText("Трек 1")
        }
    }

    @Test
    fun `refusing to leave the Teto theme shows a shutdown screen and Escape returns to the player`() {
        prepareLibrary()
        // карточка Касане Тето открывает её тему
        GachaManager.importStateFromCloudJson(context(), JSONObject("""{"crystals":300,"owned":["card_crimson_chimera"]}"""))
        val style = fakeShutdownStyle()
        assertFalse(style.closesApplication, "на Desktop розыгрыш не закрывает приложение")
        launch {
            waitForText("Трек 1")
            openThemes()
            clickRow("Kasane Teto")
            closeThemes()
            waitForText("Трек 1")

            openThemes()
            clickRow("Тёмная")
            waitForText("Вы любите Касане Тето?")
            click("Нет")
            waitForText(style.caption)
            waitForText("Касане Тето запомнит это.")
            snapshot("fake-shutdown")
            val shownAt = mainClock.currentTime

            // первые две секунды Esc не действует: экран должен успеть показаться
            goBack()
            onAllNodesWithText(style.caption, substring = true).onFirst().assertExists()
            mainClock.advanceTimeBy(2_100)
            waitForIdle()
            // сам экран ушёл бы только через 3,3 с после появления, а часы почти стоят: его закрыл Esc
            mainClock.autoAdvance = false
            goBack()
            mainClock.advanceTimeByFrame()
            mainClock.autoAdvance = true
            onAllNodesWithText(style.caption, substring = true).onFirst().assertDoesNotExist()
            assertTrue(mainClock.currentTime < shownAt + 3_000, "экран закрылся сам в ${mainClock.currentTime - shownAt} мс")
            waitForText("Трек 1")
        }
    }

    @Test
    fun `thirty clicks on the logo start the video screamer`() {
        prepareLibrary()
        launch {
            waitForText("Трек 1")
            val streamsBefore = SilentAudio.streams
            repeat(29) {
                onNodeWithText("Baka Backer").performClick()
                onNodeWithContentDescription("Видео").assertDoesNotExist()
            }
            // мемный звук кликов пошёл в подставное устройство через движок приложения
            assertTrue(SilentAudio.awaitNewStream(streamsBefore), "звук кликов должен пройти через движок")

            onNodeWithText("Baka Backer").performClick()
            waitUntil(timeoutMillis = 15_000) {
                onAllNodesWithContentDescription("Видео").fetchSemanticsNodes().isNotEmpty()
            }
            // видео доигрывать нельзя: по его окончании пасхалка закрывает приложение —
            // сцена сразу разбирается, воспроизведение останавливается вместе с ней
        }
    }

    @Test
    fun `test alarm from the dialog rings above the window without music`() {
        prepareLibrary()
        alarmOnTestTrack()
        val original = DesktopSettings.closeToTray(context())
        try {
            DesktopSettings.setCloseToTray(context(), true)
            launch {
                waitForText("Трек 1")
                onNodeWithContentDescription("Будильник").performClick()
                waitForText("Проверить будильник сейчас")
                // карточка разрешений Android заменена настройками компьютера
                waitForGone("Поверх других окон")
                waitForText("Работа на этом компьютере").performScrollTo()
                snapshot("alarm-dialog-desktop")

                // переключатели диалога: будильник, плавная громкость, вибрация, автозапуск, трей
                val toggles = onAllNodes(
                    isToggleable() and hasAnyAncestor(hasAnyDescendant(hasText("Нажмите на время для выбора на циферблате")))
                )
                assertEquals(5, toggles.fetchSemanticsNodes().size, "число переключателей в диалоге изменилось")
                // автозапуск меняет систему: без установленного приложения переключатель недоступен
                toggles[3].performScrollTo().assertIsNotEnabled()
                toggles[4].performScrollTo().assertIsOn().performClick().assertIsOff()
                assertFalse(DesktopSettings.closeToTray(context()), "крестик больше не сворачивает в трей")
                toggles[4].performClick().assertIsOn()
                assertTrue(DesktopSettings.closeToTray(context()), "настройка сохранена обратно")

                // «Проверить будильник сейчас»: звонок открывается поверх главного окна и выключается кнопкой
                waitForText("Проверить будильник сейчас").performScrollTo().performClick()
                assertTrue(awaitPlayer(timeoutMs = 15_000) { overlays.any { it is AlarmRingingActivity } }, "экран звонящего будильника не открыт")
                val ringingWindow = overlays.filterIsInstance<AlarmRingingActivity>().last()
                assertTrue(ringingWindow.desktopWindowFullScreen, "окно будильника должно быть полным экраном поверх остальных окон")
                waitForText("Отложить на 5 минут")
                waitForGone("Проверить будильник сейчас")
                snapshot("alarm-ringing")
                click("Выключить")
                assertTrue(awaitPlayer { !AlarmRingService.ringingState.value.isRinging }, "будильник не выключился")
                assertTrue(awaitPlayer { (ringingWindow as LifecycleOwner).lifecycle.currentState == Lifecycle.State.DESTROYED }, "экран будильника не закрылся")
                // окно закрылось — его содержимое уходит из сцены
                overlay.value = null
                waitForGone("Отложить на 5 минут")
                waitForText("Трек 1")
            }
        } finally {
            DesktopSettings.setCloseToTray(context(), original)
            stopAlarm()
        }
    }

    @Test
    fun `alarm pauses the music and resumes after dismiss and after snooze`() {
        prepareLibrary()
        alarmOnTestTrack()
        // что «Отложить» переставил звонок, видно по оповещениям планировщика
        val scheduled = CopyOnWriteArrayList<Long?>()
        val previousListener = AlarmScheduler.scheduleListener
        AlarmScheduler.scheduleListener = { trigger -> scheduled += trigger; previousListener?.invoke(trigger) }
        // музыка запускается без главного экрана: его плавный ход прогресса не даёт тестовой сцене простаивать,
        // а здесь в сцене показан только экран будильника
        AndroidCompatEnv.activityHost = { owner, content ->
            overlays += owner
            overlay.value = content
        }
        val transport = DesktopShell.transport()!!
        try {
            // очередь из трёх треков тестовой папки (18 с): музыки хватает на оба звонка
            transport.setMediaItems(
                trackTitles.mapIndexed { index, title ->
                    TransportItem(mediaId = "alarm-$index", uri = Uri.fromFile(File(music, "0${index + 1} Track.wav")), title = title, artist = "Дымовой тест")
                },
                0, 0L
            )
            transport.prepare()
            transport.play()
            assertTrue(awaitPlayer { transport.isPlaying }, "музыка не запустилась")
            val streamsBefore = SilentAudio.streams

            // первый звонок и «Выключить»
            AlarmScheduler.triggerTestNow(context())
            assertTrue(awaitPlayer(timeoutMs = 15_000) { overlays.any { it is AlarmRingingActivity } }, "экран звонящего будильника не открыт")
            val firstWindow = overlays.filterIsInstance<AlarmRingingActivity>().last()
            assertTrue(awaitPlayer { !transport.isPlaying }, "музыка не встала на паузу на время звонка")
            // звук будильника идёт через движок приложения — в проверке в беззвучный мост
            assertTrue(SilentAudio.awaitNewStream(streamsBefore), "звук будильника не пошёл через движок")
            assertTrue(awaitPlayer { AlarmRingService.ringingState.value.title == "Трек 1" }, "звучит не выбранный трек")
            runDesktopComposeUiTest(width = WIDTH, height = HEIGHT) {
                setContent { overlay.value?.invoke() }
                waitForText("Отложить на 5 минут")
                click("Выключить")
                assertTrue(awaitPlayer { !AlarmRingService.ringingState.value.isRinging }, "будильник не выключился")
                assertTrue(awaitPlayer { (firstWindow as LifecycleOwner).lifecycle.currentState == Lifecycle.State.DESTROYED }, "экран будильника не закрылся")
                overlay.value = null
                waitForGone("Отложить на 5 минут")
            }
            assertTrue(awaitPlayer { transport.isPlaying }, "музыка не продолжилась после звонка")

            // второй звонок: «Отложить» останавливает звонок и переставляет будильник на пять минут
            overlays.clear()
            AlarmScheduler.triggerTestNow(context())
            assertTrue(awaitPlayer(timeoutMs = 15_000) { overlays.any { it is AlarmRingingActivity } }, "второй звонок не открыт")
            assertTrue(awaitPlayer { !transport.isPlaying }, "музыка не встала на паузу при втором звонке")
            runDesktopComposeUiTest(width = WIDTH, height = HEIGHT) {
                setContent { overlay.value?.invoke() }
                waitForText("Отложить на 5 минут").performClick()
                assertTrue(awaitPlayer { !AlarmRingService.ringingState.value.isRinging }, "после «Отложить» звонок не остановился")
                overlay.value = null
                waitForGone("Отложить на 5 минут")
            }
            assertTrue(awaitPlayer { scheduled.isNotEmpty() }, "отложенный звонок не запланирован")
            val inMinutes = (scheduled.last()!! - System.currentTimeMillis()) / 60_000.0
            assertTrue(inMinutes > 4.5 && inMinutes <= 5.0, "отложенный звонок стоит через $inMinutes мин, а не через 5")
            assertTrue(awaitPlayer { transport.isPlaying }, "музыка не продолжилась после «Отложить»")
        } finally {
            AlarmScheduler.scheduleListener = previousListener
            stopAlarm()
            runCatching { transport.pause() }
        }
    }

    @Test
    fun `desktop widget shows the track and its buttons drive the player`() {
        prepareLibrary()
        launch {
            /** Число элементов с таким текстом в сцене. */
            fun count(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().size
            waitForText("Трек 1")
            val artistNodes = count("Дымовой тест")
            val titleNodes = count("Трек 1")
            var config by mutableStateOf(WidgetConfig())
            var settingsOpen by mutableStateOf(false)
            val commands = CopyOnWriteArrayList<WidgetCommand>()
            val palette = widgetPalette(autoColor = false, coverPalette = null, appearance = AppearanceSettings())
            // виджет без собственного состояния: играющий трек задан здесь же, музыка не запускается
            val nowPlaying = NowPlaying(
                title = "Трек 1", artist = "Дымовой тест", hasTrack = true, isPlaying = true, durationMs = 6_000L, positionMs = 3_000L
            )
            sceneExtra.value = {
                // как окно виджета: с настройками оно выше
                Box(Modifier.size(320.dp, if (settingsOpen) 400.dp else 172.dp)) {
                    WidgetBody(
                        nowPlaying = nowPlaying,
                        config = config,
                        size = DesktopSettings.WidgetSize.EXTENDED,
                        mode = DesktopSettings.WidgetMode.ALWAYS_ON_TOP,
                        palette = palette,
                        shuffleEnabled = false,
                        repeatMode = PlayerTransport.REPEAT_MODE_OFF,
                        settingsOpen = settingsOpen,
                        dragModifier = Modifier,
                        onCommand = { commands += it },
                        onToggleSettings = { settingsOpen = !settingsOpen },
                        onConfigChange = { config = it },
                        onSizeChange = {},
                        onModeChange = {},
                        onOpenApp = {}
                    )
                }
            }
            // расширенный виджет (левый верхний угол сцены): трек, исполнитель и фон цвета палитры
            waitUntil(timeoutMillis = 15_000) { count("Дымовой тест") > artistNodes && count("Трек 1") > titleNodes }
            onNodeWithContentDescription("Настройки виджета").assertExists()
            // точка — в левой отбивке карточки, мимо скруглённого угла и обложки
            assertEquals(palette.cardBg, captureScene().toPixelMap()[4, 40].toArgb(), "фон виджета — цвет палитры")
            // кнопки виджета: в сцене они последние — нарисованы поверх главного экрана
            onAllNodesWithContentDescription("Пауза").onLast().performClick()
            waitForIdle()
            assertEquals(listOf(WidgetCommand.PlayPause), commands.toList())
            onAllNodesWithContentDescription("Следующий трек").onLast().performClick()
            waitForIdle()
            assertEquals(listOf(WidgetCommand.PlayPause, WidgetCommand.Next), commands.toList())

            // настройки (шестерёнка): кнопка повтора появляется, исполнитель скрывается
            onNodeWithContentDescription("Настройки виджета").performClick()
            waitForText("Настройка виджета")
            snapshot("desktop-widget-settings")
            // переключатели внутри виджета (левый верхний угол сцены): автопалитра, исполнитель,
            // четыре кнопки, повтор, поверх всех окон, расширенный размер
            val toggles = onAllNodes(isToggleable()).fetchSemanticsNodes()
                .withIndex().filter { (_, node) -> node.boundsInRoot.left < 330f && node.boundsInRoot.top < 410f }
                .map { it.index }
            assertEquals(9, toggles.size, "переключатели настроек виджета")
            onAllNodes(isToggleable())[toggles[6]].performClick()
            onAllNodes(isToggleable())[toggles[1]].performClick()
            assertTrue(config.showRepeat, "кнопка повтора включена")
            assertFalse(config.showArtist, "исполнитель выключен")
            onNodeWithContentDescription("Закрыть настройки").performClick()
            waitUntil(timeoutMillis = 15_000) { count("Дымовой тест") == artistNodes }
            onAllNodesWithContentDescription("Повтор").onLast().performClick()
            waitForIdle()
            assertEquals(listOf(WidgetCommand.PlayPause, WidgetCommand.Next, WidgetCommand.Repeat), commands.toList())
            snapshot("desktop-widget")
        }
    }

    @Test
    fun `hotkeys reach the player when no field has focus`() {
        prepareLibrary()
        launch {
            waitForText("Трек 1")
            // на подменном плеере: проверяются клавиши, а не звук
            val player = ScriptedTransport()
            withTransport(player) {
                press(Key.Spacebar)
                press(Key.Spacebar)
                press(Key.DirectionRight, ctrl = true)
                press(Key.DirectionLeft, ctrl = true)
                press(Key.DirectionRight)
                press(Key.DirectionLeft)
                assertEquals(listOf("play", "pause", "next", "prev", "seek:5000", "seek:0"), player.calls, "клавиши должны дойти до плеера\n${describeTextFields()}")
                // после клика по кнопке и закрытия открытого ею поиска клавиши работают дальше
                onNodeWithContentDescription("Поиск").performClick()
                waitForText("Поиск трека или артиста...")
                goBack()
                waitForGone("Поиск трека или артиста...")
                press(Key.Spacebar)
                assertEquals("play", player.calls.last(), "после закрытия поиска клавиша должна дойти до плеера")
            }
        }
    }

    @Test
    fun `a focused text field keeps its keys`() {
        prepareLibrary()
        launch {
            waitForText("Трек 1")
            val player = ScriptedTransport()
            withTransport(player) {
                onNodeWithContentDescription("Поиск").performClick()
                waitForText("Поиск трека или артиста...")
                onNode(hasSetTextAction()).performClick().assertIsFocused()
                val level = DesktopVolume.percent(context())
                // ввод в поле: пробел, буквы и стрелки — не горячие клавиши
                press(Key.Spacebar)
                press(Key.M)
                press(Key.DirectionUp)
                press(Key.DirectionRight, ctrl = true)
                assertTrue(player.calls.isEmpty(), "поле в фокусе, а плеер получил ${player.calls}")
                assertEquals(level, DesktopVolume.percent(context()), "стрелка в поле не должна менять громкость")
                assertNull(DesktopShell.volumeHudState.value, "индикатор громкости не должен появляться при вводе")

                goBack()
                waitForGone("Поиск трека или артиста...")
                // поле ушло с экрана: клавиши снова управляют плеером
                press(Key.Spacebar)
                assertEquals(listOf("play"), player.calls, "после закрытия поиска клавиши должны снова работать")
            }
        }
    }

    @Test
    fun `volume indicator shows the level and fades`() {
        prepareLibrary()
        launch {
            waitForText("Трек 1")
            DesktopShell.showVolumeHud(55, muted = false)
            waitForIdle()
            onNodeWithText("55%").assertIsDisplayed()
            // гаснет сам через отведённое время
            waitUntil(timeoutMillis = 5_000) { DesktopShell.volumeHudState.value == null }
            onNodeWithText("55%").assertDoesNotExist()
            DesktopShell.showVolumeHud(40, muted = true)
            waitForIdle()
            onNodeWithText("40%").assertIsDisplayed()
            waitUntil(timeoutMillis = 5_000) { DesktopShell.volumeHudState.value == null }
        }
    }

    @Test
    fun `ctrl and shift select visible rows without starting playback`() {
        prepareLibrary()
        launch {
            waitForText("Трек 1")
            val streams = SilentAudio.streams
            fun position(title: String) = onAllNodesWithText(title, substring = true, useUnmergedTree = true)
                .onLast().fetchSemanticsNode().boundsInRoot.center
            fun select(title: String, shift: Boolean = false) {
                val point = position(title)
                val modifiers = PointerKeyboardModifiers(isCtrlPressed = !shift, isShiftPressed = shift)
                scene.sendPointerEvent(PointerEventType.Press, point, button = PointerButton.Primary,
                    buttons = PointerButtons(isPrimaryPressed = true), keyboardModifiers = modifiers)
                scene.sendPointerEvent(PointerEventType.Release, point, button = PointerButton.Primary,
                    buttons = PointerButtons(), keyboardModifiers = modifiers)
                waitForIdle()
            }
            val rows = trackTitles.sortedBy { position(it).y }
            select(rows.first())
            waitForText("Выбрано: 1")
            select(rows.last(), shift = true)
            waitForText("Выбрано: 3")
            select(rows[1])
            waitForText("Выбрано: 2")
            goBack()
            waitForGone("Выбрано:")
            assertEquals(streams, SilentAudio.streams)
        }
    }

    @Test
    fun `right click selects a track like a long press`() {
        prepareLibrary()
        launch {
            waitForText("Трек 1")
            val streams = SilentAudio.streams
            // строка трека в списке (не карточка карусели): у неё есть действие долгого нажатия
            fun row(title: String) = onAllNodesWithText(title, substring = true, useUnmergedTree = true).onLast()
            // правая кнопка на треке — то же, что долгое нажатие на Android: режим выделения
            row("Трек 1").rightClick()
            waitForText("Выбрано: 1")
            row("Трек 2").rightClick()
            waitForText("Выбрано: 2")
            // обычный клик в режиме выделения переключает отметку, а не запускает музыку
            row("Трек 1").performClick()
            waitForText("Выбрано: 1")
            goBack()
            waitForGone("Выбрано:")
            assertEquals(streams, SilentAudio.streams, "правая кнопка не должна запускать воспроизведение")
        }
    }

    @Test
    fun `hotkeys can be reassigned in settings`() {
        prepareLibrary()
        launch {
            val context = context()
            try {
                // пункт в конце прокручиваемого меню: сначала он появляется в поле зрения
                val rows = onAllNodesWithText("Горячие клавиши", substring = true)
                waitUntil(timeoutMillis = 15_000) { rows.fetchSemanticsNodes().isNotEmpty() }
                rows.onFirst().performScrollTo()
                rows.onFirst().performClick()
                waitForText("Щёлкните по сочетанию")
                // кнопка «Без звука» показывает M
                onAllNodesWithText("M").onLast().performClick()
                waitForText("Нажмите клавишу…")
                // Esc отменяет назначение: окно остаётся, сочетание прежнее
                press(Key.Escape)
                waitForGone("Нажмите клавишу…")
                waitForText("Горячие клавиши")
                onAllNodesWithText("M").onLast().assertExists()
                // сочетание, занятое другим действием, не назначается; пока ждём клавишу,
                // глобальная клавиша Пробел не запускает воспроизведение
                val streams = SilentAudio.streams
                onAllNodesWithText("M").onLast().performClick()
                waitForText("Нажмите клавишу…")
                press(Key.Spacebar)
                waitForText("Уже используется: «Пауза / воспроизведение»")
                assertEquals(streams, SilentAudio.streams, "во время назначения глобальные клавиши молчат")
                // свободная клавиша назначается
                press(Key.K)
                waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("K").fetchSemanticsNodes().isNotEmpty() }
                waitForGone("Нажмите клавишу…")
                click("Готово")
                waitForGone("Щёлкните по сочетанию")
                // теперь K — без звука, а M ничего не делает
                val mutedBefore = DesktopVolume.muted(context)
                press(Key.K)
                assertTrue(DesktopVolume.muted(context) != mutedBefore, "новая клавиша действует")
                val hud = DesktopShell.volumeHudState.value
                press(Key.M)
                assertEquals(!mutedBefore, DesktopVolume.muted(context), "прежняя клавиша больше не назначена")
                assertEquals(hud, DesktopShell.volumeHudState.value)
            } finally {
                HotkeySettings.save(context, HotkeyBindings.DEFAULT)
            }
        }
    }

    // ---- helpers ------------------------------------------------------------------------------------------------
    /** Нажатие и отпускание правой кнопки мыши на элементе. */
    private fun SemanticsNodeInteraction.rightClick() = performMouseInput { rightClick(center) }

    /** В фокусе ли поле ввода: так корень окна спрашивает семантику перед клавишей. */
    private var textInputFocused = false

    /** Все поля ввода семантического дерева и их фокус — для сообщений проверок. */
    private fun DesktopComposeUiTest.describeTextFields(): String {
        val out = ArrayList<String>()
        fun walk(node: SemanticsNode, depth: Int) {
            if (node.config.contains(SemanticsActions.SetText)) {
                val focused = node.config.contains(SemanticsProperties.Focused) && node.config[SemanticsProperties.Focused] == true
                out += "${"  ".repeat(depth)}set text focused=$focused bounds=${node.boundsInRoot} query=${hasFocusedTextInput(node)}"
            }
            node.children.forEach { walk(it, depth + 1) }
        }
        onAllNodes(isRoot()).fetchSemanticsNodes().forEach { walk(it, 0) }
        return out.joinToString("\n")
    }

    /** Нажатие и отпускание клавиши в сцене, как их получает настоящее окно. */
    private fun DesktopComposeUiTest.press(key: Key, ctrl: Boolean = false) {
        // как окно хоста: вопрос семантике перед клавишей
        textInputFocused = onAllNodes(isRoot()).fetchSemanticsNodes().any { hasFocusedTextInput(it) }
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown, isCtrlPressed = ctrl))
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp, isCtrlPressed = ctrl))
        waitForIdle()
    }

    /** Подаёт оболочке [player] вместо движка на время [block] и возвращает настоящий плеер. */
    private fun <T> withTransport(player: ScriptedTransport, block: () -> T): T {
        val context = context()
        val library = MusicLibrary(context, "baka-ui-hotkeys")
        val real = AppPlatform.bridge
        AppPlatform.bridge = DesktopPlatformBridge(
            appContext = context, library = library, transport = { player }, previewTransport = { player }
        )
        try {
            DesktopShell.transport()
            return block()
        } finally {
            AppPlatform.bridge = real
            DesktopShell.transport()
            library.close()
        }
    }


    private fun context(): Context = AndroidCompatEnv.appContext!!

    /** Онбординг пройден, коллекция Гачи свежая, в выбранной папке лежат три трека. */
    private fun prepareLibrary() {
        OnboardingPrefs.markCompleted(context())
        GachaManager.resetToDefaultState(context())
        writeTracks()
    }

    /** Три трека в выбранной папке (6 секунд: более короткие библиотека не замечает). */
    private fun writeTracks() {
        music.deleteRecursively()
        music.mkdirs()
        trackTitles.forEachIndexed { index, title ->
            File(music, "0${index + 1} Track.wav").writeBytes(
                TestMedia.wavWithChunks(
                    chirpWav(6, 44_100),
                    "id3 " to TestMedia.id3v23(
                        mapOf("TIT2" to title, "TPE1" to "Дымовой тест", "TALB" to "Альбом"),
                        TestMedia.PNG
                    )
                )
            )
        }
        DesktopLibrary.library.setFolders(listOf(music.absolutePath))
    }

    /** Будильник настроен на первый трек тестовой папки: без плавной громкости и вибрации. */
    private fun alarmOnTestTrack() {
        AlarmStorage.save(
            context(),
            AlarmConfig(
                trackTitle = "Трек 1", trackArtist = "Дымовой тест",
                trackUri = Uri.fromFile(File(music, "01 Track.wav")).toString(), fadeIn = false, vibrate = false
            )
        )
    }

    /** После проверки будильника не остаётся ни звонка, ни назначенного срабатывания. */
    private fun stopAlarm() {
        AndroidCompatEnv.appContext?.let { context -> runCatching { context.stopService(Intent(context, AlarmRingService::class.java)) } }
        AlarmStorage.save(context(), AlarmConfig())
        AlarmScheduler.cancel(context())
    }

    /** Открывает главный экран, как при запуске приложения, и показывает его в сцене теста. */
    private fun launch(block: suspend DesktopComposeUiTest.() -> Unit) {
        assertSame(SilentAudio.bridge, DesktopAudioEngine.bridge, "проверки интерфейса не должны звучать")
        var hosted: (@Composable () -> Unit)? = null
        var activity: MainActivity? = null
        overlay.value = null
        // семантику читаем между нажатиями: внутри обработки клавиши дерево недоступно
        textInputFocused = false
        AndroidCompatEnv.focusedTextInput = { textInputFocused }
        AndroidCompatEnv.activityHost = { owner, content ->
            if (owner is MainActivity) {
                activity = owner
                hosted = content
            } else {
                // звонящий будильник открывается поверх главного окна — так же он показан и в сцене
                overlays += owner
                overlay.value = content
            }
        }
        try {
            startDesktopMainActivity()
            val content = run {
                assertTrue(awaitPlayer(timeoutMs = 30_000) { hosted != null }, "главный экран не создан")
                hosted!!
            }
            activities += activity!!
            runDesktopComposeUiTest(width = WIDTH, height = HEIGHT) {
                setContent {
                    Box(Modifier.fillMaxSize()) {
                        // как в настоящем окне: навигационный вход подписан на диспетчер сцены,
                        // через него Esc доходит до диалогов, меню и моста стека BackHandler
                        val owner = checkNotNull(LocalCompatNavigationEventDispatcherOwner.current) {
                            "сцена теста не предоставила диспетчер «назад»"
                        }
                        SideEffect {
                            if (backInput == null) {
                                backInput = EscapeBackInput().also { owner.navigationEventDispatcher.addInput(it) }
                            }
                        }
                        content()
                        overlay.value?.invoke()
                        sceneExtra.value?.invoke()
                    }
                }
                waitForIdle()
                // как настоящее окно при показе: фокус получает первый доступный элемент
                (scene ?: error("сцена не создана")).focusManager.takeFocus(FocusDirection.Enter)
                // есть ли у чего-то в сцене фокус — так видит его окно хоста через семантику
                AndroidCompatEnv.sceneHasFocus = { scene.focusManager.hasFocus }
                // и как настоящее окно: корень горячего окна забирает фокус у первой кнопки
                Hotkeys.windowFocusGained()
                block()
            }
        } finally {
            backInput = null
            finishAll()
        }
    }

    private fun finishAll() {
        val opened = activities.toList()
        val above = overlays.toList()
        activities.clear()
        overlays.clear()
        overlay.value = null
        if (opened.isEmpty() && above.isEmpty()) return
        above.reversed().forEach { it.finish() }
        opened.forEach { it.finish() }
        assertTrue(
            awaitPlayer(timeoutMs = 10_000) {
                (above + opened).all { (it as LifecycleOwner).lifecycle.currentState == Lifecycle.State.DESTROYED }
            },
            "экраны не закрылись"
        )
    }

    /**
     * Клавиша Esc в окне приложения. Так её обрабатывает ComposeSceneMediator настоящего окна:
     * событие уходит в сцену, а не поглощённое сценой нажатие — в навигационный вход диспетчера.
     */
    private fun DesktopComposeUiTest.goBack() {
        waitForIdle()
        val input = backInput ?: error("навигационный вход сцены не подключён")
        val escape = KeyEvent(Key.Escape, KeyEventType.KeyDown)
        if (!(scene?.sendKeyEvent(escape) ?: false)) input.onKeyEvent(escape)
        waitForIdle()
    }

    /** Ждёт появления текста: данные часто приходят из фоновых потоков уже после первого кадра. */
    private fun DesktopComposeUiTest.waitForText(text: String): SemanticsNodeInteraction {
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        return onAllNodesWithText(text, substring = true).onFirst()
    }

    private fun DesktopComposeUiTest.waitForGone(text: String) {
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty() }
    }

    /** Клик по первому элементу с таким текстом. */
    private fun DesktopComposeUiTest.click(text: String) {
        waitForText(text).performClick()
    }

    /**
     * Клик по элементу с текстом, который виден в окне: соседние вкладки пейджера тоже входят
     * в состав сцены, но лежат за краем экрана.
     */
    private fun DesktopComposeUiTest.clickVisible(text: String) {
        val visibleIndex = {
            onAllNodesWithText(text, substring = true).fetchSemanticsNodes()
                .indexOfFirst { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
        }
        waitUntil(timeoutMillis = 15_000, condition = { visibleIndex() >= 0 })
        onAllNodesWithText(text, substring = true)[visibleIndex()].performClick()
    }

    private fun DesktopComposeUiTest.openThemes() {
        waitForText("Темы и оформление").performClick()
        waitForText("Готово")
    }

    /** Строка темы в диалоге (последний корень — диалог; в шторке та же тема упомянута в подписи). */
    private fun DesktopComposeUiTest.clickRow(title: String) {
        waitForText(title)
        onAllNodesWithText(title, substring = true).onLast().performClick()
    }

    private fun DesktopComposeUiTest.closeThemes() {
        onNodeWithText("Готово").performClick()
        waitForGone("Готово")
    }

    /** Цвет фона в пустом месте списка. */
    private fun DesktopComposeUiTest.background(): Int = captureScene().toPixelMap()[BACKGROUND_X, BACKGROUND_Y].toArgb()

    /**
     * Снимок всей сцены: у диалогов свой корень, поэтому снимается сама сцена,
     * а не корневой узел.
     */
    @OptIn(InternalComposeUiApi::class)
    private fun DesktopComposeUiTest.captureScene(): ImageBitmap {
        waitForIdle()
        val bitmap = ImageBitmap(WIDTH, HEIGHT)
        (scene ?: error("сцена не создана")).render(Canvas(bitmap), System.nanoTime())
        return bitmap
    }

    /** Снимок сцены и (по BAKA_UI_DUMP) дерево элементов по каждому корню. */
    private fun DesktopComposeUiTest.snapshot(name: String) {
        waitForIdle()
        System.getenv("BAKA_UI_SNAPSHOT_DIR")?.let { dir ->
            val file = File(dir, "$name.png").apply { parentFile?.mkdirs() }
            val bitmap = ImageBitmap(WIDTH, HEIGHT)
            (scene ?: error("сцена не создана")).render(Canvas(bitmap), System.nanoTime())
            file.writeBytes(encode(bitmap))
            println("снимок: $file")
        }
        if (System.getenv("BAKA_UI_DUMP") == "true") {
            val roots = onAllNodes(isRoot()).fetchSemanticsNodes().size
            println("--- дерево $name (корней: $roots)")
            repeat(roots) { index -> println(onAllNodes(isRoot())[index].printToString()) }
        }
    }

    private fun encode(bitmap: ImageBitmap): ByteArray =
        Image.makeFromBitmap(bitmap.asSkiaBitmap()).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)!!.bytes
        }

    /**
     * Навигационный вход по клавише Esc — копия внутреннего для Compose
     * androidx.compose.ui.navigationevent.BackNavigationEventInput: нажатие Esc сразу завершает
     * «назад» (без прогнозируемого жеста, которого на клавиатуре нет).
     */
    private class EscapeBackInput : NavigationEventInput() {
        fun onKeyEvent(event: KeyEvent): Boolean {
            if (event.type != KeyEventType.KeyDown || event.key != Key.Escape) return false
            dispatchOnBackCompleted()
            return true
        }
    }

    /** Заметно ли цвет пикселя снимка в точке [point] отличается от цвета [background]. */
    private fun differs(image: ImageBitmap, point: Offset, background: androidx.compose.ui.graphics.Color): Boolean {
        val color = image.toPixelMap()[point.x.toInt(), point.y.toInt()]
        return max(abs(color.red - background.red), max(abs(color.green - background.green), abs(color.blue - background.blue))) > 0.12f
    }

    /** Яркость цвета от 0 до 255. */
    private fun luminance(argb: Int): Float = 0.299f * red(argb) + 0.587f * green(argb) + 0.114f * blue(argb)

    private fun red(argb: Int) = (argb shr 16) and 0xFF

    private fun green(argb: Int) = (argb shr 8) and 0xFF

    private fun blue(argb: Int) = argb and 0xFF

    private fun hex(argb: Int): String = "#${Integer.toHexString(argb).uppercase()}"
}
