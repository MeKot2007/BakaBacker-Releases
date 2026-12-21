package com.myplayer.app.system

import android.content.Context
import android.net.Uri
import com.myplayer.app.AppearanceSettings
import com.myplayer.app.PlayerTransport
import com.myplayer.app.TransportItem
import com.myplayer.app.WidgetColorExtractor
import com.myplayer.app.WidgetPalette
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Системная оболочка Desktop без настоящих окон, трея и записей в системе: тексты записей
 * автозапуска и юнитов systemd, протокол единственного экземпляра, меню трея, палитра
 * виджета, пауза музыки на время звонка и настройки, которые хранятся в файле.
 */
class DesktopSystemTest {
    /** Каталоги, созданные проверкой: убираются в конце. */
    private val created = ArrayList<File>()

    @AfterTest
    fun tearDown() {
        created.forEach { it.deleteRecursively() }
    }

    private fun temp(name: String): File = Files.createTempDirectory("baka-system-$name").toFile().also { created += it }

    // ---- автозапуск ------------------------------------------------------------------------------------------------

    @Test
    fun `autostart entry starts the app hidden in tray`() {
        val entry = DesktopAutostart.linuxDesktopEntry("\"/opt/bakabacker/bin/bakabacker\" --tray")
        assertTrue(entry.contains("Type=Application\n"))
        assertTrue(entry.contains("Exec=\"/opt/bakabacker/bin/bakabacker\" --tray\n"))
        assertTrue(entry.contains("Name=BakaBacker\n"))
        assertTrue(entry.contains("X-GNOME-Autostart-enabled=true\n"))
    }

    @Test
    fun `tray command quotes the app path and adds the tray argument`() {
        assertEquals("\"/opt/Baka Backer/bakabacker\" --tray", DesktopAutostart.trayCommand("/opt/Baka Backer/bakabacker"))
        assertNull(DesktopAutostart.trayCommand("  "), "без установленного приложения команды нет")
    }

    @Test
    fun `config home follows XDG_CONFIG_HOME`() {
        val home = temp("home")
        assertEquals(File(home, ".config"), DesktopAutostart.configHome(emptyMap(), home))
        assertEquals(File("/xdg"), DesktopAutostart.configHome(mapOf("XDG_CONFIG_HOME" to "/xdg"), home))
        assertEquals(File(home, ".config"), DesktopAutostart.configHome(mapOf("XDG_CONFIG_HOME" to ""), home))
    }

    @Test
    fun `linux autostart is written and removed`() {
        val config = temp("config")
        val file = DesktopAutostart.linuxEntryFile(config)
        assertNull(DesktopAutostart.linuxEntryExec(file.takeIf { it.isFile }?.readText().orEmpty()), "записи нет")

        DesktopAutostart.setLinuxEntry(config, "\"/opt/app\" --tray")
        assertEquals("\"/opt/app\" --tray", DesktopAutostart.linuxEntryExec(file.readText()))

        DesktopAutostart.setLinuxEntry(config, null)
        assertFalse(file.exists())
    }

    @Test
    fun `hidden autostart entry does not count as enabled`() {
        assertNull(DesktopAutostart.linuxEntryExec("[Desktop Entry]\nHidden=true\nExec=/opt/app\n"))
        assertEquals("/opt/app", DesktopAutostart.linuxEntryExec("[Desktop Entry]\nExec=/opt/app\n"))
    }

    @Test
    fun `system changes are forbidden in the test JVM`() {
        // проверки никогда не пишут в автозагрузку, реестр или systemd владельца машины
        assertFalse(DesktopAutostart.systemChangesAllowed)
        assertFalse(DesktopAutostart.setEnabled(AndroidCompatEnv.appContext ?: Context(), true))
        assertFalse(DesktopWakeTimer.available())
    }

    // ---- таймер systemd -------------------------------------------------------------------------------------------

    @Test
    fun `timer unit wakes the system at the local alarm time`() {
        val zone = ZoneId.of("Europe/Berlin")
        // 2026-12-21 07:30 по Берлину
        val trigger = java.time.ZonedDateTime.of(2026, 12, 21, 7, 30, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("2026-12-21 07:30:00", DesktopWakeTimer.onCalendar(trigger, zone))

        val timer = DesktopWakeTimer.timerUnit("2026-12-21 07:30:00")
        assertTrue(timer.contains("OnCalendar=2026-12-21 07:30:00\n"))
        assertTrue(timer.contains("WakeSystem=true\n"))
        assertTrue(timer.contains("WantedBy=timers.target\n"))

        val service = DesktopWakeTimer.serviceUnit("\"/opt/app\"")
        assertTrue(service.contains("ExecStart=\"/opt/app\" --alarm\n"))
        val config = temp("cfg")
        assertEquals(File(config, "systemd/user"), DesktopWakeTimer.unitDirectory(config))
    }

    // ---- единственный экземпляр -----------------------------------------------------------------------------------

    @Test
    fun `second instance cannot lock and leaves a command`() {
        val cache = temp("cache")
        val first = DesktopInstance(cache)
        assertTrue(first.acquire(), "первый экземпляр захватывает блокировку")

        val second = DesktopInstance(cache)
        assertFalse(second.acquire(), "второй экземпляр того же каталога блокировку не получает")
        second.close()

        DesktopInstance.writeCommand(cache, DesktopInstance.COMMAND_ALARM)
        assertEquals("alarm", DesktopInstance.readCommand(cache))
        assertNull(DesktopInstance.readCommand(cache), "команда доставляется один раз")

        first.close()
        val third = DesktopInstance(cache)
        assertTrue(third.acquire(), "после освобождения каталог снова свободен")
        third.close()
    }

    @Test
    fun `commands overwrite each other and last one wins`() {
        val cache = temp("cache")
        DesktopInstance.writeCommand(cache, DesktopInstance.COMMAND_SHOW)
        DesktopInstance.writeCommand(cache, DesktopInstance.COMMAND_ALARM)
        assertEquals("alarm", DesktopInstance.readCommand(cache))
        assertFalse(DesktopInstance.commandFile(cache).exists(), "файл команды убран")
        assertNull(DesktopInstance.readCommand(cache))
    }

    @Test
    fun `singleton is re-entrant for the same directory`() {
        val cache = temp("cache")
        assertTrue(DesktopShell.acquireSingleton(cache, emptyList()))
        // повторный старт платформы в том же процессе не считается второй копией
        assertTrue(DesktopShell.acquireSingleton(cache, emptyList()))
        DesktopShell.releaseSingleton()
    }

    // ---- значок ярлыка --------------------------------------------------------------------------------------------

    @Test
    fun `desktop entry replaces only the icon line of the system entry`() {
        val system = "[Desktop Entry]\nType=Application\nName=BakaBacker\nIcon=bakabacker\nCategories=Audio;\n"
        val entry = DesktopShortcuts.desktopEntry(system, "/home/u/.local/share/bakabacker/icons/DJ_TETO.png", "\"/opt/app\"")
        assertEquals(
            "[Desktop Entry]\nType=Application\nName=BakaBacker\nIcon=/home/u/.local/share/bakabacker/icons/DJ_TETO.png\nCategories=Audio;\n",
            entry
        )
    }

    @Test
    fun `desktop entry is created when the system one is missing`() {
        val entry = DesktopShortcuts.desktopEntry(null, "bakabacker", "\"/opt/app\"")
        assertTrue(entry.startsWith("[Desktop Entry]\n"))
        assertTrue(entry.contains("Exec=\"/opt/app\"\n"))
        assertTrue(entry.contains("Icon=bakabacker\n"))
    }

    @Test
    fun `ico file wraps the png with matching dimensions`() {
        // заголовок PNG: 8 байт подписи + IHDR (длина, тип, ширина 16, высота 16)
        val png = ByteBuffer.allocate(24).order(ByteOrder.BIG_ENDIAN)
            .put(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
            .putInt(13).put("IHDR".toByteArray()).putInt(16).putInt(16).array()
        val ico = DesktopShortcuts.icoWithPng(png)
        val header = ByteBuffer.wrap(ico).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0, header.short.toInt(), "зарезервировано")
        assertEquals(1, header.short.toInt(), "тип — значок")
        assertEquals(1, header.short.toInt(), "один образ")
        assertEquals(16, ico[6].toInt() and 0xFF, "ширина из PNG")
        assertEquals(16, ico[7].toInt() and 0xFF, "высота из PNG")
        assertEquals(png.size, header.getInt(14), "размер образа")
        assertEquals(22, header.getInt(18), "смещение образа")
        assertTrue(ico.copyOfRange(22, ico.size).contentEquals(png))
    }

    // ---- трей ------------------------------------------------------------------------------------------------------

    @Test
    fun `tray menu follows the player state`() {
        val idle = trayMenu(NowPlaying())
        assertEquals(listOf(TrayActionId.PlayPause, TrayActionId.Next, TrayActionId.Previous, TrayActionId.Widget, TrayActionId.Alarms, TrayActionId.Open, TrayActionId.Exit), idle.map { it.id })
        assertEquals("Воспроизвести", idle[0].label)
        assertFalse(idle[0].enabled, "без трека воспроизведение недоступно")
        assertFalse(idle[1].enabled)

        val playing = trayMenu(NowPlaying(title = "T", hasTrack = true, isPlaying = true, canNext = true))
        assertEquals("Пауза", playing[0].label)
        assertTrue(playing[0].enabled)
        assertTrue(playing[1].enabled)
        assertFalse(playing[2].enabled)
        assertTrue(playing[3].separatorBefore && playing[6].separatorBefore, "группы разделены")
    }

    @Test
    fun `tray tooltip names the track and the pause`() {
        assertEquals("BakaBacker", trayTooltip(NowPlaying()))
        assertEquals("Teto — Song", trayTooltip(NowPlaying(title = "Song", artist = "Teto", isPlaying = true)))
        assertEquals("Song (пауза)", trayTooltip(NowPlaying(title = "Song", artist = " ")))
    }

    // ---- будильник -------------------------------------------------------------------------------------------------

    @Test
    fun `music pauses for the alarm and resumes only if it played`() {
        val transport = RecordingTransport()
        val ducking = AlarmDucking()
        transport.playing = true
        ducking.onRinging(true, transport)
        assertEquals(listOf("pause"), transport.calls)
        assertFalse(transport.playing)
        ducking.onRinging(false, transport)
        assertEquals(listOf("pause", "play"), transport.calls, "после звонка музыка продолжается")

        // музыка уже стояла на паузе: звонок не включает её
        transport.calls.clear()
        transport.playing = false
        ducking.onRinging(true, transport)
        ducking.onRinging(false, transport)
        assertEquals(listOf("pause"), transport.calls, "после звонка музыка остаётся на паузе")
    }

    @Test
    fun `external alarm start inside the window is the same ring`() {
        assertFalse(isSameAlarm(lastStartedAt = 0L, now = 60_000L))
        assertFalse(isSameAlarm(lastStartedAt = 100_000L, now = 110_001L), "окно истекло — новый звонок")
        assertTrue(isSameAlarm(lastStartedAt = 100_000L, now = 100_500L), "свой планировщик и системный таймер звонят один раз")
        // граница окна: ровно через SAME_ALARM_WINDOW_MS после начала звонка — уже новый звонок
        assertTrue(isSameAlarm(lastStartedAt = 100_000L, now = 109_999L), "за миллисекунду до границы — то же срабатывание")
        assertFalse(isSameAlarm(lastStartedAt = 100_000L, now = 110_000L), "ровно на границе — новый звонок")
    }

    // ---- настройки и виджет ---------------------------------------------------------------------------------------

    @Test
    fun `only the main window hides to tray and only when the tray exists and the setting is on`() {
        assertTrue(hidesToTray(isMainWindow = true, trayAvailable = true, closeToTray = true), "главное окно с треем прячется")
        // без трея закрывать некуда, чужое окно (виджет, будильник) закрывается всегда, настройка выключена
        assertFalse(hidesToTray(isMainWindow = true, trayAvailable = false, closeToTray = true), "без трея окно закрывается")
        assertFalse(hidesToTray(isMainWindow = false, trayAvailable = true, closeToTray = true), "прочее окно закрывается")
        assertFalse(hidesToTray(isMainWindow = true, trayAvailable = true, closeToTray = false), "настройка выключена")
    }

    @Test
    fun `desktop settings persist in the data directory`() {
        AndroidCompatEnv.init(appName = "BakaBackerSystemTest", dataDir = temp("data"))
        val context: Context = AndroidCompatEnv.appContext ?: Context().also { AndroidCompatEnv.appContext = it }
        assertTrue(DesktopSettings.closeToTray(context), "по умолчанию крестик сворачивает в трей")
        DesktopSettings.setCloseToTray(context, false)
        assertFalse(DesktopSettings.closeToTray(context))

        assertEquals(DesktopSettings.WidgetSize.EXTENDED, DesktopSettings.widgetSize(context))
        assertEquals(DesktopSettings.WidgetMode.ALWAYS_ON_TOP, DesktopSettings.widgetMode(context))
        assertNull(DesktopSettings.widgetPosition(context))
        DesktopSettings.setWidgetSize(context, DesktopSettings.WidgetSize.COMPACT)
        DesktopSettings.setWidgetMode(context, DesktopSettings.WidgetMode.DESKTOP)
        DesktopSettings.setWidgetPosition(context, DesktopSettings.WidgetPosition(40, 60))
        assertEquals(DesktopSettings.WidgetSize.COMPACT, DesktopSettings.widgetSize(context))
        assertEquals(DesktopSettings.WidgetMode.DESKTOP, DesktopSettings.widgetMode(context))
        assertEquals(DesktopSettings.WidgetPosition(40, 60), DesktopSettings.widgetPosition(context))
    }

    @Test
    fun `widget palette keeps WCAG AA contrast for the text`() {
        val appearance = AppearanceSettings()
        val samples = listOf(
            IntArray(1024) { 0xFFFFFFFF.toInt() },   // белая обложка
            IntArray(1024) { 0xFF000000.toInt() },   // чёрная
            IntArray(1024) { if (it % 2 == 0) 0xFF102030.toInt() else 0xFFE07020.toInt() }, // тёмно-синяя и оранжевая
            IntArray(1024) { if (it % 2 == 0) 0xFF777777.toInt() else 0xFF888888.toInt() }  // почти одноцветный серый
        )
        for (autoColor in listOf(true, false)) {
            for (pixels in samples) {
                val palette = widgetPalette(autoColor, coverPaletteFrom(pixels), appearance)
                val primary = WidgetColorExtractor.contrastRatio(palette.cardBg, palette.fgPrimary)
                assertTrue(primary >= 4.5f, "контраст основного текста $primary (auto=$autoColor, sample=${pixels[0]})")
            }
        }

        // обложка подобрала текст, сливающийся с карточкой: палитра виджета обязана это исправить,
        // не меняя цвет самой карточки
        val unreadable = WidgetPalette(
            cardBg = 0xFF101010.toInt(), fgPrimary = 0xFF141414.toInt(), fgSecondary = 0xFF141414.toInt(),
            fgInactive = 0xFF141414.toInt(), coverPlaceholderBg = 0xFF202020.toInt()
        )
        assertTrue(WidgetColorExtractor.contrastRatio(unreadable.cardBg, unreadable.fgPrimary) < 1.5f, "исходный текст действительно не читается")
        val fixed = widgetPalette(autoColor = true, coverPalette = unreadable, appearance = appearance)
        assertEquals(unreadable.cardBg, fixed.cardBg, "фон карточки остаётся цветом обложки")
        assertTrue(WidgetColorExtractor.contrastRatio(fixed.cardBg, fixed.fgPrimary) >= 4.5f, "текст обложки заменён на читаемый")
        assertEquals(0xD9, (fixed.fgSecondary ushr 24) and 0xFF, "вторичный текст — тот же цвет с прозрачностью")
        assertEquals(fixed.fgPrimary and 0x00FFFFFF, fixed.fgSecondary and 0x00FFFFFF, "вторичный текст того же цвета, что основной")
    }

    @Test
    fun `widget palette follows the setting`() {
        val appearance = AppearanceSettings()
        val cover = coverPaletteFrom(IntArray(1024) { 0xFFFF4020.toInt() })
        assertNotNull(cover)
        val theme = widgetPalette(false, cover, appearance)
        val auto = widgetPalette(true, cover, appearance)
        assertEquals(WidgetColorExtractor.paletteFromTheme(appearance.appTheme, appearance.amoledBlack, appearance.vividTheme).cardBg, theme.cardBg)
        assertEquals(cover.cardBg, auto.cardBg)
    }

    @Test
    fun `widget progress and repeat cycle`() {
        assertEquals(0f, playbackProgress(NowPlaying()))
        assertEquals(0.25f, playbackProgress(NowPlaying(positionMs = 25_000, durationMs = 100_000)))
        assertEquals(1f, playbackProgress(NowPlaying(positionMs = 150_000, durationMs = 100_000)))

        assertEquals(PlayerTransport.REPEAT_MODE_ALL, nextRepeatMode(PlayerTransport.REPEAT_MODE_OFF))
        assertEquals(PlayerTransport.REPEAT_MODE_ONE, nextRepeatMode(PlayerTransport.REPEAT_MODE_ALL))
        assertEquals(PlayerTransport.REPEAT_MODE_OFF, nextRepeatMode(PlayerTransport.REPEAT_MODE_ONE))
    }

    @Test
    fun `widget window grows for settings`() {
        assertEquals(300, widgetWindowSize(DesktopSettings.WidgetSize.COMPACT).width)
        assertEquals(widgetWindowSize(DesktopSettings.WidgetSize.EXTENDED), widgetFrameSize(DesktopSettings.WidgetSize.EXTENDED, settingsOpen = false))
        assertEquals(WIDGET_SETTINGS_SIZE, widgetFrameSize(DesktopSettings.WidgetSize.COMPACT, settingsOpen = true))
    }

    /** Транспорт, который только запоминает вызовы. */
    private class RecordingTransport : PlayerTransport {
        val calls = ArrayList<String>()
        var playing = false

        override val mediaItemCount: Int get() = if (currentMediaItem == null) 0 else 1
        override val currentMediaItemIndex: Int get() = 0
        override var currentMediaItem: TransportItem? = TransportItem(uri = Uri.parse("file:///a.wav"), title = "A", artist = "B")
        override val duration: Long get() = 100_000L
        override val currentPosition: Long get() = 0L
        override val isPlaying: Boolean get() = playing
        override var playWhenReady: Boolean
            get() = playing
            set(value) { playing = value }
        override val playbackState: Int get() = 3
        override var repeatMode: Int = PlayerTransport.REPEAT_MODE_OFF
        override var shuffleModeEnabled: Boolean = false

        override fun play() { calls += "play"; playing = true }
        override fun pause() { calls += "pause"; playing = false }
        override fun stop() { calls += "stop" }
        override fun prepare() { calls += "prepare" }
        override fun release() { calls += "release" }
        override fun setMediaItems(items: List<TransportItem>, startIndex: Int, startPositionMs: Long) { calls += "set" }
        override fun addMediaItems(items: List<TransportItem>) { calls += "add" }
        override fun addMediaItems(index: Int, items: List<TransportItem>) { calls += "add" }
        override fun removeMediaItem(index: Int) { calls += "remove" }
        override fun getMediaItemAt(index: Int): TransportItem = currentMediaItem!!
        override fun seekTo(positionMs: Long) { calls += "seek" }
        override fun seekTo(mediaItemIndex: Int, positionMs: Long) { calls += "seek" }
        override fun seekToNextMediaItem() { calls += "next" }
        override fun seekToPreviousMediaItem() { calls += "prev" }
        override fun hasNextMediaItem(): Boolean = true
        override fun hasPreviousMediaItem(): Boolean = false
        override fun getPlaybackOrder(): List<Int> = listOf(0)
        override fun addListener(listener: PlayerTransport.Listener) { calls += "listen" }
        override fun removeListener(listener: PlayerTransport.Listener) { calls += "unlisten" }
    }

}
