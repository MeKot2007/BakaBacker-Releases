package com.myplayer.app

import android.content.Context
import com.myplayer.app.audio.installDesktopAudio
import android.content.Intent
import android.content.Uris
import android.net.Uri
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.myplayer.app.AppReleaseInfo
import com.myplayer.app.UpdateLaunch
import com.myplayer.app.UpdatePackage
import java.io.File
import kotlin.system.exitProcess
import com.myplayer.app.audio.AudioQualityProbe
import com.myplayer.app.audio.DesktopAudioEngine
import com.myplayer.app.audio.PcmDecoder
import com.myplayer.app.streaming.StreamingSources
import com.myplayer.app.library.DesktopLibrary
import com.myplayer.app.library.MusicLibrary
import com.myplayer.app.system.DesktopAutostart
import com.myplayer.app.system.DesktopIdentity
import com.myplayer.app.system.DesktopScrollbar
import com.myplayer.app.system.HotkeySettingsEntry
import com.myplayer.app.system.DesktopPerformance
import com.myplayer.app.system.PerformanceSettingsEntry
import com.myplayer.app.system.DesktopOnboardingStep
import com.myplayer.app.system.MusicFoldersEntry
import com.myplayer.app.system.DesktopShell
import com.myplayer.app.system.DesktopUpdater
import com.myplayer.app.system.UpdatePackages
import com.myplayer.app.compat.AndroidCompatEnv
import java.util.concurrent.CopyOnWriteArrayList

/** Внешний вид приложения для того, что живёт вне Compose: окно, трей, виджет. */
internal object DesktopAppearance {
    @Volatile
    var current: AppearanceSettings = AppearanceSettings()
        private set

    private val listeners = CopyOnWriteArrayList<(AppearanceSettings) -> Unit>()

    /** Подписывает на смену внешнего вида; текущее значение доставляется сразу. */
    fun addListener(listener: (AppearanceSettings) -> Unit) {
        listeners += listener
        listener(current)
    }

    fun removeListener(listener: (AppearanceSettings) -> Unit) {
        listeners -= listener
    }

    fun publish(settings: AppearanceSettings) {
        current = settings
        for (listener in listeners) runCatching { listener(settings) }
    }
}

/**
 * Мост Desktop для общего кода: транспорт — плеер движка приложения, медиатека — выбранные
 * папки, декодирование для анализа — FFmpeg.
 *
 * Зависимости передаются снаружи, чтобы мост проверялся на подменных плеерах и папках.
 */
internal class DesktopPlatformBridge(
    private val appContext: Context,
    private val library: MusicLibrary,
    private val transport: () -> PlayerTransport,
    private val previewTransport: () -> PlayerTransport,
    private val decode: (Uri, Float, Long, PcmSink) -> Boolean = PcmDecoder::decode,
    /** Запуск скачанного пакета обновления (по умолчанию — установщик системы). */
    private val launchUpdatePackage: (File, UpdatePackage) -> UpdateLaunch = ::launchInstalledUpdate
) : PlatformBridge {
    override fun appContext(): Context = appContext

    /** Плеер живёт в том же процессе: подключение мгновенное и не требует освобождения. */
    override fun connectPlaybackTransport(context: Context, onConnected: (PlayerTransport?) -> Unit): PlaybackConnection {
        onConnected(runCatching { transport() }.getOrNull())
        return PlaybackConnection { }
    }

    override fun createInProcessPlayer(context: Context): PlayerTransport = previewTransport()

    override fun queryLocalAudioTracks(context: Context): List<AudioTrack> = library.tracks()
    override fun refreshLocalAudioTracks(context: Context): List<AudioTrack> = library.tracks(forceRescan = true)

    /** Файлы и папки извне читаются декодером (теги, длительность), сетевые адреса идут как есть. */
    override fun externalTracks(context: Context, uris: List<Uri>): List<AudioTrack> =
        com.myplayer.app.library.externalTracks(uris)

    /** Правая кнопка мыши — как долгое нажатие. */
    override fun rightClickModifier(onLongClick: (() -> Unit)?): Modifier = Modifier.rightClickAsLongClick(onLongClick)

    override fun modifiedTrackClick(toggle: () -> Unit, extend: () -> Unit): Modifier =
        Modifier.selectWithModifiers(toggle, extend)

    /** Единая полоса прокрутки у правого края области. */
    @Composable
    override fun verticalScrollbar(state: ScrollableState, reserveSpace: Boolean): Modifier = DesktopScrollbar.modifier(state, reserveSpace)

    override val scrollbarWidth: Dp get() = DesktopScrollbar.Thickness

    /** В сессиях аккаунта компьютер виден как «Linux x64» или «Windows ARM64». */
    override fun deviceName(): String = DesktopIdentity.deviceName()

    /** В онлайн-комнатах — различимый ник («Игрок-4F2A»), а не одна на всех модель системы. */
    override fun defaultPlayerName(): String = DesktopIdentity.playerName(appContext)

    override val platformName: String get() = "desktop"

    override val handlesGameKeys: Boolean get() = true

    /** Название клавиши — системное: на любом языке системы клавиша в подсказке узнаваема. */
    override fun keyLabel(keyCode: Long): String? = runCatching {
        java.awt.event.KeyEvent.getKeyText(keyCode.toInt())
    }.getOrNull()?.takeIf { it.isNotBlank() && !it.startsWith("Unknown") }

    /** В меню настроек — папки с музыкой и таблица горячих клавиш. */
    @Composable
    override fun profileBackupEntry() = Unit

    @Composable
    override fun libraryTitle(title: @Composable () -> Unit) = DesktopLibraryTitle(title)

    @Composable
    override fun playerControls(layout: ControlsLayout, gradient: Boolean, controls: @Composable () -> Unit) =
        DesktopPlayerControls(layout, gradient, controls)

    @Composable
    override fun extraSettings() {
        MusicFoldersEntry()
        HotkeySettingsEntry()
        PerformanceSettingsEntry()
    }

    override fun onArcadeChanged(open: Boolean) = DesktopPerformance.arcade(open)
    override fun onPlayerVisible(visible: Boolean) = DesktopPerformance.window(visible)
    override suspend fun awaitAnalysisSlot() = DesktopPerformance.awaitAnalysisSlot()

    override val hasSetupOnboarding: Boolean get() = true

    @Composable
    override fun onboardingSetupStep() = DesktopOnboardingStep()

    /** Установщик под систему и архитектуру этой машины. */
    override fun updatePackageFor(release: AppReleaseInfo): UpdatePackage? {
        val asset = UpdatePackages.select(release.assets, AndroidCompatEnv.isWindows, System.getProperty("os.arch"))
            ?: return null
        return UpdatePackages.toPackage(asset, release.assets)
    }

    override fun missingUpdatePackageMessage(release: AppReleaseInfo): String =
        "В релизе v${release.versionName} пока нет пакета для этой системы и архитектуры."

    override fun launchUpdate(context: Context, file: File, pkg: UpdatePackage): UpdateLaunch =
        launchUpdatePackage(file, pkg)

    override fun probeAudioQualityLabel(context: Context, track: AudioTrack): String? =
        AudioQualityProbe.label(track.uri, Uris.toFileOrNull(track.uri), track.fileName.substringAfterLast('.', ""))

    override fun onAppearanceChanged(context: Context, appearance: AppearanceSettings) {
        DesktopAppearance.publish(appearance)
    }

    /** Системных панелей на Desktop нет; оформление окна задаёт само приложение. */
    override fun setSystemBarsAppearance(context: Context, lightBars: Boolean) = Unit

    /** Открытие главного экрана: окно приложения показывается обработчиком Intent. */
    override fun mainActivityIntent(context: Context): Intent =
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

    override fun decodeAudioToPcm(
        context: Context,
        uri: Uri,
        seekFraction: Float,
        fallbackDurationMs: Long,
        sink: PcmSink
    ): Boolean = decode(uri, seekFraction, fallbackDurationMs, sink)
}

/** Мост для запуска приложения: движок, библиотека папок и декодер настоящие. */
internal fun createDesktopPlatformBridge(context: Context): PlatformBridge {
    DesktopAudioEngine.ensureInitialized(context)
    val library = DesktopLibrary.ensureInitialized(context)
    val player = DesktopAudioEngine.createPlayer(StreamingSources::input, primary = true)
    return DesktopPlatformBridge(
        appContext = context.applicationContext,
        library = library,
        transport = { player },
        previewTransport = { DesktopAudioEngine.createPlayer(StreamingSources::input, primary = false) }
    )
}

/**
 * Запуск Desktop-приложения: окружение (каталог данных, контекст), движок, библиотека папок
 * и звуки приложения. Вызывается один раз до первого обращения общего кода к платформе.
 */
/**
 * Запускает установщик обновления и завершает приложение. Тестовая среда ничего не устанавливает:
 * процесс не запускается, приложение не завершается.
 */
internal fun launchInstalledUpdate(file: File, pkg: UpdatePackage): UpdateLaunch = DesktopUpdater.launch(
    file = file,
    pkg = pkg,
    runningAppImage = System.getenv("APPIMAGE"),
    fetchChecksums = DesktopUpdater::downloadText,
    start = { command ->
        DesktopAutostart.systemChangesAllowed && runCatching { ProcessBuilder(command).start() }.isSuccess
    },
    exit = { DesktopShell.exit() }
)

fun startDesktopPlatform(appName: String = "BakaBacker", dataDir: File? = null, args: List<String> = emptyList()) {
    AndroidCompatEnv.init(appName = appName, dataDir = dataDir)
    val context = Context()
    AndroidCompatEnv.appContext = context
    // повторный запуск не открывает вторую копию: команда уходит работающей, а эта завершается
    if (!com.myplayer.app.system.DesktopShell.acquireSingleton(AndroidCompatEnv.cacheDir, args)) {
        // движок и библиотека не нужны: второй экземпляр ничего не играет
        exitProcess(0)
    }
    // запуск по автозапуску или от таймера systemd: главное окно скрыто, работает трей и будильник
    if (args.contains("--tray") || args.contains("--alarm")) AndroidCompatEnv.startHidden = true
    DesktopPerformance.load(context, visible = !AndroidCompatEnv.startHidden)
    AppPlatform.bridge = createDesktopPlatformBridge(context)
    AppHiFiEngine.current = HiFiAudioEngine
    installDesktopAudio()
    com.myplayer.app.system.DesktopShell.install(context)
    if (args.contains("--alarm")) com.myplayer.app.system.DesktopShell.startRinging()
}

/**
 * Открывает главный экран приложения: Activity общего кода показывает ComponentHost совместимого
 * слоя в окне (жизненный цикл, ViewModel, Esc как «Назад»). Вызывается внутри `application { }`
 * после [startDesktopPlatform].
 */
fun startDesktopMainActivity() {
    val context: Context = AndroidCompatEnv.appContext ?: Context()
    context.startActivity(Intent().setClassName(context.packageName, MainActivity::class.java.name))
}
