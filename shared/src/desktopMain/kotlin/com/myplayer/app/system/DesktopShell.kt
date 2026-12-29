package com.myplayer.app.system

import android.app.Activity
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.util.Log
import androidx.compose.ui.window.Notification as TrayNotification
import androidx.compose.ui.window.TrayState
import com.myplayer.app.AlarmRingService
import com.myplayer.app.AlarmReceiver
import com.myplayer.app.AlarmScheduler
import com.myplayer.app.AppCommand
import com.myplayer.app.AppCommands
import com.myplayer.app.AppPlatform
import com.myplayer.app.audio.SeamlessDualDeckPlayer
import com.myplayer.app.system.mpris.DesktopMediaSession
import com.myplayer.app.system.mpris.MediaControls
import com.myplayer.app.system.mpris.MediaLoopStatus
import com.myplayer.app.system.mpris.MediaPlaybackStatus
import com.myplayer.app.system.mpris.MediaSessionState
import com.myplayer.app.MainActivity
import com.myplayer.app.PlayerTransport
import com.myplayer.app.TransportItem
import com.myplayer.app.compat.AndroidCompatEnv
import android.os.PreventSleep
import java.io.File
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Что играет сейчас — для трея, виджета и уведомлений. */
data class NowPlaying(
    val title: String? = null,
    val artist: String? = null,
    val hasTrack: Boolean = false,
    val isPlaying: Boolean = false,
    val canNext: Boolean = false,
    val canPrevious: Boolean = false,
    val artworkUri: Uri? = null,
    /** Позиция и длительность для индикатора виджета (обновляются раз в секунду). */
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    /** Альбом, идентификатор элемента и режимы очереди — для системной медиасессии. */
    val album: String? = null,
    val mediaId: String? = null,
    val shuffle: Boolean = false,
    val repeatMode: Int = PlayerTransport.REPEAT_MODE_OFF
)

/** Индикатор громкости: что показать; [token] отличает одно показывание от следующего. */
data class VolumeHud(val percent: Int, val muted: Boolean, val token: Long) {
    companion object {
        /** Сколько индикатор держится на экране. */
        const val DISPLAY_MS = 1_500L
    }
}

/** Действие в меню трея. */
enum class TrayActionId { PlayPause, Next, Previous, Widget, Alarms, Open, Exit }

/** Пункт меню трея: подпись, доступность и признак разделителя перед ним. */
data class TrayItem(val id: TrayActionId, val label: String, val enabled: Boolean, val separatorBefore: Boolean = false)

/**
 * Меню трея по состоянию плеера: воспроизведение/пауза, соседние треки, виджет, будильники,
 * открытие окна и выход. Чистая функция — текст и доступность проверяются без трея.
 */
internal fun trayMenu(nowPlaying: NowPlaying): List<TrayItem> = listOf(
    TrayItem(TrayActionId.PlayPause, if (nowPlaying.isPlaying) "Пауза" else "Воспроизвести", nowPlaying.hasTrack),
    TrayItem(TrayActionId.Next, "Следующий", nowPlaying.canNext),
    TrayItem(TrayActionId.Previous, "Предыдущий", nowPlaying.canPrevious),
    TrayItem(TrayActionId.Widget, "Показать виджет", true, separatorBefore = true),
    TrayItem(TrayActionId.Alarms, "Будильники", true),
    TrayItem(TrayActionId.Open, "Открыть BakaBacker", true),
    TrayItem(TrayActionId.Exit, "Выход", true, separatorBefore = true)
)

/** Подсказка значка в трее: какой трек звучит. */
internal fun trayTooltip(nowPlaying: NowPlaying): String {
    val title = nowPlaying.title?.takeIf { it.isNotBlank() } ?: return "BakaBacker"
    val artist = nowPlaying.artist?.takeIf { it.isNotBlank() }
    val text = if (artist != null) "$artist — $title" else title
    return if (nowPlaying.isPlaying) text else "$text (пауза)"
}

/**
 * «Системная оболочка» Desktop-приложения: единственный экземпляр, сворачивание в трей, выход,
 * уведомления, будильник (восстановление расписания, системный таймер, пауза музыки на время
 * звонка) и запрет сна системы на время воспроизведения. Устанавливается один раз при старте.
 */
internal object DesktopShell {
    private const val TAG = "DesktopShell"
    private const val COMMAND_POLL_MS = 500L

    /** Повторный запуск будильника в этот срок после начала звонка — то же срабатывание. */
    const val SAME_ALARM_WINDOW_MS = 10_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val playing = MutableStateFlow(NowPlaying())

    /** Текущий трек и состояние плеера. */
    val nowPlaying: StateFlow<NowPlaying> = playing.asStateFlow()

    /** Счётчик смен значка приложения: по нему трей перечитывает значок. */
    val iconTick = MutableStateFlow(0)

    private val volumeHud = MutableStateFlow<VolumeHud?>(null)
    private var hudToken = 0L

    /** Индикатор громкости, показанный сейчас (null — скрыт). */
    val volumeHudState: StateFlow<VolumeHud?> = volumeHud.asStateFlow()

    /** Есть ли в системе трей и создан ли значок в нём. */
    @Volatile
    var trayAvailable: Boolean = false
        internal set

    @Volatile
    var trayState: TrayState? = null

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var instance: DesktopInstance? = null

    @Volatile
    private var player: PlayerTransport? = null

    private var playerListener: PlayerTransport.Listener? = null

    /** WakeLock воспроизведения: держит систему от сна, пока играет музыка. */
    private var playbackLock: PowerManager.WakeLock? = null

    @Volatile
    private var exitAfterMainClosed = false

    /** Пауза музыки на время звонка будильника и продолжение после него. */
    private val ducking = AlarmDucking()

    /** Момент последнего начала звонка (мс). */
    @Volatile
    private var lastAlarmStartedAt = 0L

    private var inhibitor: Process? = null

    @Volatile
    private var commandThread: Thread? = null

    /** Фоновые подписки заведены один раз на процесс. */
    private var observing = false

    // ---- единственный экземпляр -------------------------------------------------------------------------------

    /**
     * Захватывает право быть единственным экземпляром. false — приложение уже запущено: команда
     * из аргументов передана работающей копии, и эта копия должна завершиться.
     */
    fun acquireSingleton(cacheDir: File, args: List<String>): Boolean {
        // этот процесс уже владеет блокировкой этого каталога (повторный вызов старта платформы)
        instance?.let { held ->
            if (held.directory == cacheDir) return true
            held.close()
            instance = null
        }
        val single = DesktopInstance(cacheDir)
        if (single.acquire()) {
            instance = single
            return true
        }
        single.close()
        val command = if (args.contains("--alarm")) DesktopInstance.COMMAND_ALARM else DesktopInstance.COMMAND_SHOW
        runCatching { DesktopInstance.writeCommand(cacheDir, command) }
            .onFailure { Log.w(TAG, "Работающей копии не передана команда $command", it) }
        return false
    }

    /** Подключает обработчики к compat-слою и движку; один раз после [acquireSingleton]. */
    fun install(context: Context) {
        appContext = context
        AndroidCompatEnv.windowCloseHandler = ::onWindowClose
        AndroidCompatEnv.activityFinishHandler = { if (exitAfterMainClosed) exit() }
        NotificationManager.sink = ::onNotification
        PreventSleep.listener = ::updateSleepInhibitor
        AlarmScheduler.scheduleListener = ::onAlarmScheduled
        // горячие клавиши: корень интерфейса отдаёт сюда то, что не поглотили поля и кнопки
        AndroidCompatEnv.keyEventHandler = DesktopHotkeys::onKeyEvent
        HotkeySettings.load(context)
        // без микшера системы громкость регулируется самим плеером
        DesktopVolume.appLevelSink = { level -> (player as? SeamlessDualDeckPlayer)?.setVolume(level) }
        transport()
        startMediaSession()
        // расписание будильника восстанавливается при каждом старте платформы, подписки — один раз
        restoreAlarmSchedule()
        synchronized(this) {
            if (observing) return
            observing = true
            observeAlarm()
            startCommandPolling()
        }
    }

    /**
     * Замена плеера идёт под отдельной блокировкой: монитор самого объекта занят запретом сна системы,
     * который вызывается из событий плеера, — общая блокировка давала бы встречный порядок захвата.
     */
    private val transportLock = Any()

    /**
     * Плеер приложения (живёт в том же процессе); null — платформа ещё не подключила транспорт.
     * Подключение мгновенное, поэтому плеер спрашивается каждый раз, а не запоминается:
     * пересозданный плеер (повторный старт платформы) сразу заменяет прежний вместе с подпиской.
     */
    fun transport(): PlayerTransport? {
        val context = appContext ?: return null
        var found: PlayerTransport? = null
        runCatching { AppPlatform.current.connectPlaybackTransport(context) { found = it } }
        val transport = found ?: return null
        synchronized(transportLock) {
            if (transport !== player) {
                playerListener?.let { previous -> player?.removeListener(previous) }
                val listener = object : PlayerTransport.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) = refreshNowPlaying()

                    override fun onIsPlayingChanged(isPlaying: Boolean) = refreshNowPlaying()

                    override fun onTimelineChanged(reason: Int) = refreshNowPlaying()

                    override fun onMediaItemTransition(mediaItem: TransportItem?, reason: Int) = refreshNowPlaying()

                    override fun onRepeatModeChanged(repeatMode: Int) = refreshNowPlaying()

                    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = refreshNowPlaying()

                    // перемотка: системе нужна новая позиция сразу, а не со следующим обновлением
                    override fun onPositionDiscontinuity(oldPosition: PlayerTransport.PositionInfo, newPosition: PlayerTransport.PositionInfo, reason: Int) {
                        mediaSession?.seeked(newPosition.positionMs * 1000L)
                        refreshNowPlaying()
                    }
                }
                playerListener = listener
                player = transport
                DesktopVolume.restoreAppVolume(context)
                transport.addListener(listener)
            }
            startPositionTicker()
        }
        refreshNowPlaying()
        return transport
    }

    private var tickerStarted = false

    /**
     * Позиция воспроизведения не приходит событиями: виджету нужен ход времени.
     * Один цикл на процесс: читает текущий плеер, а не захваченный при запуске.
     */
    private fun startPositionTicker() {
        if (tickerStarted) return
        tickerStarted = true
        var ticks = 0
        scope.launch {
            while (true) {
                kotlinx.coroutines.delay(1000L)
                val transport = player ?: continue
                if (playing.value.isPlaying) playing.value = playing.value.copy(positionMs = transport.currentPosition, durationMs = transport.duration)
                // раз в 5 секунд медиасессия сверяется с системой: громкость могли изменить извне
                if (++ticks % 5 == 0) mediaSession?.update(mediaState(transport, playing.value))
            }
        }
    }

    private fun refreshNowPlaying() {
        val transport = player ?: return
        val item = transport.currentMediaItem
        val wasPlaying = playing.value.isPlaying
        val isPlaying = transport.isPlaying
        val current = NowPlaying(
            title = item?.title,
            artist = item?.artist,
            hasTrack = item != null,
            isPlaying = isPlaying,
            canNext = transport.hasNextMediaItem(),
            canPrevious = transport.hasPreviousMediaItem(),
            artworkUri = item?.artworkUri,
            positionMs = transport.currentPosition,
            durationMs = transport.duration,
            album = item?.albumTitle,
            mediaId = item?.mediaId?.takeIf { it.isNotBlank() },
            shuffle = transport.shuffleModeEnabled,
            repeatMode = transport.repeatMode
        )
        playing.value = current
        mediaSession?.update(mediaState(transport, current))
        // пока играет музыка, система не засыпает — как частичный WakeLock плеера на Android
        if (isPlaying != wasPlaying) {
            if (isPlaying) {
                playbackLock?.release()
                playbackLock = powerManager()?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BakaBacker:Playback")?.also { it.acquire() }
            } else {
                playbackLock?.release()
                playbackLock = null
            }
        }
    }

    // ---- управление плеером для системы и клавиш ----------------------------------------------------------------------------

    /** Play/Pause: как клавиша Space и одноимённая системная кнопка. */
    fun togglePlayback() {
        val transport = transport() ?: return
        if (transport.isPlaying) transport.pause() else transport.play()
    }

    fun skipNext() {
        transport()?.seekToNextMediaItem()
    }

    fun skipPrevious() {
        transport()?.seekToPreviousMediaItem()
    }

    /** Перемотка на [deltaMs] относительно текущей позиции. */
    fun seekRelative(deltaMs: Long) {
        transport()?.let { it.seekTo((it.currentPosition + deltaMs).coerceAtLeast(0L)) }
    }

    /** Показывает индикатор громкости; [percent] < 0 — уровень неизвестен, показывается только «без звука». */
    fun showVolumeHud(percent: Int, muted: Boolean) {
        val token = ++hudToken
        volumeHud.value = VolumeHud(percent.coerceAtLeast(0), muted, token)
        // гаснет сам, даже если окно спрятано в трей и индикатор никто не рисует
        scope.launch {
            kotlinx.coroutines.delay(VolumeHud.DISPLAY_MS)
            dismissVolumeHud(token)
        }
    }

    fun dismissVolumeHud(token: Long) {
        if (volumeHud.value?.token == token) volumeHud.value = null
    }

    // ---- медиасессия (MPRIS / SMTC) -------------------------------------------------------------------------------------------

    @Volatile
    private var mediaSession: DesktopMediaSession? = null

    private var mediaSessionStarted = false

    /** Подключает медиасессию, когда известен плеер; null остаётся, если система не даёт способа. */
    private fun startMediaSession() {
        val context = appContext ?: return
        if (mediaSession != null || mediaSessionStarted) return
        mediaSessionStarted = true
        mediaSession = DesktopMediaSession.install(context, PlayerMediaControls(), { player?.let { mediaState(it, playing.value) } ?: MediaSessionState() }) {
            (player?.currentPosition ?: 0L) * 1000L
        }
    }

    /**
     * Состояние плеера глазами системы: трек, режимы очереди, громкость. Каталог кэша и уровень
     * громкости берутся из окружения, если не заданы; громкость null — системе она неизвестна.
     */
    internal fun mediaState(
        transport: PlayerTransport,
        now: NowPlaying,
        artworkDirectory: File? = appContext?.cacheDir,
        volume: Double? = appContext?.let { runCatching { DesktopVolume.level(it) }.getOrNull() }
    ): MediaSessionState {
        val hasTrack = now.hasTrack
        val state = transport.playbackState
        return MediaSessionState(
            playbackStatus = when {
                // как у ViewModel: буферизация при включённом воспроизведении — тоже «играет»
                transport.isPlaying || (transport.playWhenReady && state == PlayerTransport.STATE_BUFFERING) -> MediaPlaybackStatus.PLAYING
                hasTrack && state != PlayerTransport.STATE_ENDED && state != PlayerTransport.STATE_IDLE -> MediaPlaybackStatus.PAUSED
                else -> MediaPlaybackStatus.STOPPED
            },
            trackId = if (hasTrack) trackObjectPath(now.mediaId, now.title) else MediaSessionState.NO_TRACK,
            title = now.title,
            artist = now.artist,
            album = now.album,
            artworkUrl = now.artworkUri?.let { artworkUrl(artworkDirectory, it) },
            lengthUs = now.durationMs * 1000L,
            positionUs = transport.currentPosition * 1000L,
            loopStatus = when (transport.repeatMode) {
                PlayerTransport.REPEAT_MODE_ONE -> MediaLoopStatus.TRACK
                PlayerTransport.REPEAT_MODE_ALL -> MediaLoopStatus.PLAYLIST
                else -> MediaLoopStatus.NONE
            },
            shuffle = transport.shuffleModeEnabled,
            volume = volume ?: -1.0,
            canGoNext = transport.hasNextMediaItem(),
            canGoPrevious = transport.hasPreviousMediaItem(),
            canPlay = hasTrack,
            canPause = hasTrack,
            canSeek = hasTrack
        )
    }

    /** Системные команды идут прямо к плееру: работают и когда главный экран не создан. */
    private class PlayerMediaControls : MediaControls {
        override fun play() { DesktopShell.transport()?.play() }
        override fun pause() { DesktopShell.transport()?.pause() }
        override fun playPause() { DesktopShell.transport()?.let { if (it.isPlaying) it.pause() else it.play() } }
        override fun stop() { DesktopShell.transport()?.stop() }
        override fun next() { DesktopShell.transport()?.seekToNextMediaItem() }
        override fun previous() { DesktopShell.transport()?.seekToPreviousMediaItem() }

        override fun seekTo(positionUs: Long) { DesktopShell.transport()?.seekTo(positionUs / 1000L) }

        override fun setLoop(status: MediaLoopStatus) {
            DesktopShell.transport()?.repeatMode = when (status) {
                MediaLoopStatus.NONE -> PlayerTransport.REPEAT_MODE_OFF
                MediaLoopStatus.TRACK -> PlayerTransport.REPEAT_MODE_ONE
                MediaLoopStatus.PLAYLIST -> PlayerTransport.REPEAT_MODE_ALL
            }
        }

        override fun setShuffle(enabled: Boolean) { DesktopShell.transport()?.shuffleModeEnabled = enabled }

        override fun setVolume(volume: Double) {
            val context = appContext ?: return
            DesktopVolume.setLevel(context, volume)
            showVolumeHud(DesktopVolume.percent(context), DesktopVolume.muted(context))
        }

        // адрес играется через экран: у него есть ViewModel и очередь с метаданными
        override fun openUri(uri: String): Boolean = AppCommands.send(AppCommand.OpenUris(listOf(Uri.parse(uri)))).also { if (it) showMainWindow() }

        override fun raise() = showMainWindow()

        override fun quit() = exit()
    }

    private fun powerManager(): PowerManager? = appContext?.getSystemService(Context.POWER_SERVICE) as? PowerManager

    // ---- окно и выход ---------------------------------------------------------------------------------------------

    /** Показывает главное окно (оно могло быть скрыто в трей). */
    fun showMainWindow() {
        val context = appContext ?: return
        AndroidCompatEnv.runOnMain {
            runCatching { context.startActivity(Intent().setClassName(context.packageName, MainActivity::class.java.name)) }
                .onFailure { Log.w(TAG, "Главное окно не открыто", it) }
        }
    }

    /** Завершает приложение. */
    fun exit() {
        synchronized(this) { stopInhibitor() }
        commandThread?.interrupt()
        runCatching { mediaSession?.close() }
        instance?.close()
        instance = null
        exitProcess(0)
    }

    /** Отпускает блокировку единственного экземпляра (после exitProcess процесс уже ничего не держит). */
    internal fun releaseSingleton() {
        instance?.close()
        instance = null
    }

    /**
     * Крестик окна: главное окно при наличии трея только скрывается (приложение и планировщик
     * будильника продолжают работать); иначе Activity завершается, а приложение — выходит.
     */
    private fun onWindowClose(activity: Activity): Boolean {
        val context = appContext
        val main = activity is MainActivity
        if (hidesToTray(main, trayAvailable, context != null && DesktopSettings.closeToTray(context))) return true
        if (main) exitAfterMainClosed = true
        return false
    }

    // ---- команды второй копии -------------------------------------------------------------------------------------

    private fun startCommandPolling() {
        val directory = instance?.directory ?: return
        val thread = Thread(::commandLoop, "baka-instance-commands").apply { isDaemon = true }
        commandThread = thread
        thread.start()
    }

    private fun commandLoop() {
        val directory = instance?.directory ?: return
        while (true) {
            try {
                DesktopInstance.readCommand(directory)?.let { command ->
                    Log.i(TAG, "Команда второй копии: $command")
                    handleCommand(command)
                }
                Thread.sleep(COMMAND_POLL_MS)
            } catch (e: InterruptedException) {
                return
            } catch (t: Throwable) {
                Log.w(TAG, "Просмотр команд остановлен", t)
                return
            }
        }
    }

    /** Команда из командного файла: `show` — показать окно, `alarm` — звонить. */
    fun handleCommand(command: String) {
        when (command) {
            DesktopInstance.COMMAND_SHOW -> showMainWindow()
            DesktopInstance.COMMAND_ALARM -> startRinging()
            else -> Log.w(TAG, "Неизвестная команда второй копии: $command")
        }
    }

    /**
     * Запускает звонок будильника по внешнему сигналу (таймер systemd, аргумент `--alarm`).
     * Собственный планировщик и системный таймер срабатывают одновременно, поэтому повторный
     * запуск в пределах [SAME_ALARM_WINDOW_MS] после начала звонка — то же срабатывание.
     */
    fun startRinging() {
        val context = appContext ?: return
        if (!isSameAlarm(lastAlarmStartedAt, System.currentTimeMillis())) return
        lastAlarmStartedAt = System.currentTimeMillis()
        AndroidCompatEnv.runOnMain {
            runCatching {
                context.startForegroundService(
                    Intent(context, AlarmRingService::class.java).apply { action = AlarmRingService.ACTION_START_RING }
                )
            }.onFailure { Log.w(TAG, "Будильник по внешнему сигналу не запущен", it) }
        }
    }

    // ---- будильник ------------------------------------------------------------------------------------------------

    /** После старта приложения расписание будильника восстанавливается — как по BOOT_COMPLETED на Android. */
    fun restoreAlarmSchedule() {
        val context = appContext ?: return
        AndroidCompatEnv.runOnMain {
            runCatching {
                context.sendBroadcast(Intent(Intent.ACTION_BOOT_COMPLETED).setClassName(context.packageName, AlarmReceiver::class.java.name))
            }.onFailure { Log.w(TAG, "Расписание будильника не восстановлено", it) }
        }
    }

    /** На время звонка музыка ставится на паузу и затем продолжает — как потеря аудиофокуса на Android. */
    private fun observeAlarm() {
        scope.launch {
            AlarmRingService.ringingState.map { it.isRinging }.distinctUntilChanged().collect { ringing ->
                if (ringing) lastAlarmStartedAt = System.currentTimeMillis()
                ducking.onRinging(ringing, player)
            }
        }
    }

    /** Будильник поставлен или снят: системный таймер заводится так, чтобы компьютер проснулся к срабатыванию. */
    private fun onAlarmScheduled(triggerAtMs: Long?) {
        scope.launch {
            if (triggerAtMs == null) DesktopWakeTimer.cancel() else DesktopWakeTimer.schedule(triggerAtMs)
        }
    }

    // ---- виджет ---------------------------------------------------------------------------------------------------

    /** Виджет рабочего стола показан. */
    private val widget = MutableStateFlow(false)

    /** Виден ли виджет рабочего стола (окно-виджет показывается интерфейсом приложения). */
    val widgetVisible: StateFlow<Boolean> = widget.asStateFlow()

    /** Показывает или прячет виджет рабочего стола. */
    fun toggleWidget() {
        widget.value = !widget.value
    }

    fun hideWidget() {
        widget.value = false
    }

    // ---- уведомления ----------------------------------------------------------------------------------------------

    private fun onNotification(id: Int, notification: Notification?) {
        if (notification == null) return
        val title = notification.contentTitle?.toString().orEmpty()
        val text = notification.contentText?.toString().orEmpty()
        if (title.isNotEmpty() || text.isNotEmpty()) showNotification(title, text)
    }

    /** Системное уведомление: на Linux — libnotify (`notify-send`), иначе — всплывающая подсказка значка в трее. */
    fun showNotification(title: String, text: String) {
        if (!DesktopAutostart.systemChangesAllowed) return
        val context = appContext
        if (!AndroidCompatEnv.isWindows && context != null && DesktopNotifications.sendViaNotifySend(context, title, text)) return
        val state = trayState ?: return
        AndroidCompatEnv.runOnMain { state.sendNotification(TrayNotification(title, text, TrayNotification.Type.Info)) }
    }

    // ---- запрет сна системы ---------------------------------------------------------------------------------------

    /**
     * Пока есть активные WakeLock'и (играет музыка, звонит будильник), системе запрещено засыпать:
     * Linux — `systemd-inhibit`, Windows — `SetThreadExecutionState`.
     */
    @Synchronized
    private fun updateSleepInhibitor() {
        val active = PreventSleep.isActive()
        if (AndroidCompatEnv.isWindows) {
            runCatching {
                com.sun.jna.platform.win32.Kernel32.INSTANCE.SetThreadExecutionState(
                    if (active) com.sun.jna.platform.win32.WinBase.ES_CONTINUOUS or com.sun.jna.platform.win32.WinBase.ES_SYSTEM_REQUIRED
                    else com.sun.jna.platform.win32.WinBase.ES_CONTINUOUS
                )
            }
            return
        }
        val running = inhibitor
        if (active && running == null && DesktopAutostart.systemChangesAllowed && DesktopNotifications.hasCommand("systemd-inhibit")) {
            inhibitor = runCatching {
                ProcessBuilder(
                    "systemd-inhibit", "--what=sleep", "--who=BakaBacker", "--why=Воспроизведение", "--mode=block", "sleep", "infinity"
                ).redirectErrorStream(true).start()
            }.onFailure { Log.w(TAG, "Системе не запрещён сон", it) }.getOrNull()
        } else if (!active && running != null) {
            stopInhibitor()
        }
    }

    @Synchronized
    private fun stopInhibitor() {
        inhibitor?.destroy()
        inhibitor = null
    }
}

/**
 * Решение по крестику окна: только главное окно, и лишь когда в системе есть трей и включена
 * настройка «сворачиваться в трей», — прячется; любое другое окно закрывается как обычно.
 */
internal fun hidesToTray(isMainWindow: Boolean, trayAvailable: Boolean, closeToTray: Boolean): Boolean =
    isMainWindow && trayAvailable && closeToTray

/**
 * Системная громкость: шаг клавишами ↑/↓. Показ индикатора — [DesktopShell.showVolumeHud].
 */
internal const val VOLUME_STEP_PERCENT = 5

/** Объектный путь трека для MPRIS: годится только [A-Za-z0-9_], поэтому идентификатор кодируется. */
internal fun trackObjectPath(mediaId: String?, title: String?): String {
    val source = mediaId ?: title.orEmpty()
    val safe = source.map { if (it.isLetterOrDigit() && it.code < 128) it else '_' }.joinToString("").take(48)
    return "/org/mpris/MediaPlayer2/TrackList/" + (safe.ifEmpty { "track" }) + "_" + (source.hashCode().toUInt()).toString(16)
}

/** Обложка для системы: `file://` и сетевые адреса уходят как есть, кэш медиатеки превращается в файл. */
internal fun artworkUrl(cacheDirectory: File?, artworkUri: Uri?): String? {
    val text = artworkUri?.toString() ?: return null
    val scheme = artworkUri.scheme
    if (scheme == "file" || scheme == "http" || scheme == "https") return text
    // content://media/external/audio/albumart/<id> — файл в каталоге кэша медиатеки
    if (cacheDirectory != null && text.startsWith("content://media/external/audio/albumart/")) {
        val file = File(File(cacheDirectory, "albumart"), text.substringAfterLast('/').substringBefore('?') + ".img")
        if (file.isFile) return file.toURI().toString()
    }
    return null
}

/** Повторный запуск в пределах [DesktopShell.SAME_ALARM_WINDOW_MS] после начала звонка — то же срабатывание. */
internal fun isSameAlarm(lastStartedAt: Long, now: Long): Boolean = now - lastStartedAt < DesktopShell.SAME_ALARM_WINDOW_MS

/**
 * Приглушение музыки на время звонка будильника: как на Android, где звонок забирает аудиофокус,
 * плеер ставится на паузу, а после звонка продолжает, если играл.
 */
internal class AlarmDucking {
    private var resumeAfter = false

    fun onRinging(ringing: Boolean, transport: PlayerTransport?) {
        if (ringing) {
            resumeAfter = transport?.isPlaying == true
            transport?.pause()
        } else if (resumeAfter) {
            resumeAfter = false
            transport?.play()
        }
    }
}
