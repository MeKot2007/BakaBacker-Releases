package com.myplayer.app.compat

import android.app.Activity
import android.content.Context
import android.content.Intent
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import androidx.compose.runtime.Composable
import javax.swing.SwingUtilities

/**
 * Окружение Desktop-совместимости: каталоги приложения и «синки», через которые десктопное
 * приложение подключает свои реализации (тосты, лог, интенты).
 *
 * Десктопное приложение вызывает [init] до первого обращения к классам `android.*`.
 * Если [init] не вызывался, используется каталог данных по умолчанию — так работают unit-тесты.
 */
object AndroidCompatEnv {
    const val DEFAULT_APP_NAME = "BakaBacker"
    const val DEFAULT_PACKAGE = "com.myplayer.app"

    @Volatile
    var appName: String = DEFAULT_APP_NAME
        private set

    @Volatile
    var packageName: String = DEFAULT_PACKAGE
        private set

    private val osName = (System.getProperty("os.name") ?: "").lowercase()
    val isWindows: Boolean = osName.startsWith("windows")
    val isMac: Boolean = osName.contains("mac") || osName.contains("darwin")
    val isLinux: Boolean = osName.contains("linux") && !isAndroidLikeJvm()

    /** true, когда JVM сама работает под Android (например, Robolectric); для Desktop всегда false */
    private fun isAndroidLikeJvm(): Boolean = System.getProperty("java.vendor", "").contains("Android", ignoreCase = true)

    @Volatile
    private var appDirOverride: File? = null

    /** Инициализация окружения приложения: имя, package id и (опционально) свой каталог данных. */
    fun init(appName: String = DEFAULT_APP_NAME, packageName: String = DEFAULT_PACKAGE, dataDir: File? = null) {
        this.appName = appName
        this.packageName = packageName
        appDirOverride = dataDir?.absoluteFile
        com.myplayer.app.compat.security.AndroidKeyStore.install()
    }

    /** Каталог данных приложения (аналог /data/data/<package>). */
    val appDir: File
        get() {
            appDirOverride?.let { return it }
            val base = when {
                isWindows -> File(System.getenv("APPDATA") ?: System.getProperty("user.home"))
                isMac -> File(System.getProperty("user.home"), "Library/Application Support")
                else -> System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }?.let { File(it) }
                    ?: File(System.getProperty("user.home"), ".local/share")
            }
            return File(base, appName)
        }

    /** Домашний каталог пользователя: на Desktop играет роль «внешней памяти» (Music, Pictures, …). */
    val userHome: File
        get() = File(System.getProperty("user.home") ?: ".")

    /** Аналог context.filesDir — постоянные файлы приложения. */
    val filesDir: File
        get() = File(appDir, "files").apply { mkdirs() }

    /** Аналог context.cacheDir — временный кэш. */
    val cacheDir: File
        get() = File(appDir, "cache").apply { mkdirs() }

    /** Аналог /data/data/<package>/shared_prefs. */
    val sharedPrefsDir: File
        get() = File(appDir, "shared_prefs").apply { mkdirs() }

    /** Приложению (или тесту) достаточно один раз создать контекст — дальше его отдаёт android.content.Context. */
    @Volatile
    var appContext: Context? = null

    /** Показ тостов: подключается десктопным приложением (оверлей поверх окна). */
    @Volatile
    var toastSink: ((text: CharSequence, long: Boolean) -> Unit)? = null

    /** Обработка «запусков» Intent'ов: возвращает true, если интент обработан нестандартным образом. */
    @Volatile
    var intentHandler: ((Intent) -> Boolean)? = null

    /** Глобальный обработчик PendingIntent.send(): (intent) -> true, если приложение обработало его само. */
    @Volatile
    var pendingIntentHandler: ((Intent) -> Boolean)? = null

    /** Приёмник логов (уровень Log.*, tag, сообщение). По умолчанию — stderr/stdout. */
    @Volatile
    var logSink: ((level: Int, tag: String, msg: String) -> Unit)? = null

    /** Флаги окна Activity (FLAG_KEEP_SCREEN_ON / FLAG_SHOW_WHEN_LOCKED): (keepScreenOn, showOverLock). */
    @Volatile
    var windowFlagsSink: ((keepScreenOn: Boolean, showOverLock: Boolean) -> Unit)? = null

    /** Завершение Activity (finish()): хост закрывает окно/приложение. */
    @Volatile
    var activityFinishHandler: ((Activity) -> Unit)? = null

    /**
     * Закрытие окна пользователем (крестик): вернёт true — окно только скрывается (приложение
     * остаётся в трее), Activity не завершается. Подключается десктопным приложением.
     */
    @Volatile
    var windowCloseHandler: ((Activity) -> Boolean)? = null

    /**
     * Нажатие клавиши, не поглощённое элементами интерфейса (поле ввода, кнопка): вернёт true —
     * клавиша обработана приложением (горячие клавиши Desktop). Подключается десктопным приложением.
     */
    @Volatile
    var keyEventHandler: ((androidx.compose.ui.input.key.KeyEvent) -> Boolean)? = null

    /**
     * В фокусе ли поле ввода (по семантике интерфейса). Пока поле в фокусе, горячие клавиши не действуют.
     * Окно хоста спрашивает семантику самого окна; для стороннего окна ([activityHost]) задаётся здесь.
     */
    @Volatile
    var focusedTextInput: (() -> Boolean)? = null

    /**
     * Есть ли у чего-нибудь в сцене фокус (попап, другой корень). Если фокус ушёл другому окну сцены,
     * корень горячего окна его не отбирает. Для окна хоста спрашивается семантика окна, для
     * стороннего окна ([activityHost]) задаётся здесь.
     */
    @Volatile
    var sceneHasFocus: (() -> Boolean?)? = null

    /**
     * Следующее показанное окно Activity открывается скрытым (запуск «в трей» по аргументу --tray);
     * сбрасывается после первого показа.
     */
    @Volatile
    var startHidden: Boolean = false

    /**
     * Библиотека аудио пользователя для «медиастора» (запрос content://media/external/audio/media):
     * десктопное приложение отдаёт треки так, чтобы общий код (выбор трека будильника) видел
     * те же файлы, что и основная библиотека.
     */
    @Volatile
    var mediaAudioLibrary: (() -> List<MediaAudioRow>)? = null

    /**
     * Обложка альбома для content://media/external/audio/albumart/<albumId>: десктопное приложение
     * извлекает встроенную обложку из файла альбома и отдаёт её файл (как MediaStore на Android).
     */
    @Volatile
    var mediaAlbumArt: ((albumId: Long) -> File?)? = null

    /**
     * Показ окна Activity общего кода (например, экран звонящего будильника): (activity, содержимое).
     * Если не подключён, compat открывает собственное Compose-окно.
     */
    @Volatile
    var activityHost: ((activity: Activity, content: @Composable () -> Unit) -> Unit)? = null


    /** Пул потоков для фоновой работы (как Dispatchers.IO, только для java-кода совместимости). */
    val ioExecutor: Executor = Executors.newCachedThreadPool { r ->
        Thread(r, "compat-io").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
        }
    }

    /** Аналог context.mainExecutor: выполняет код в UI-потоке (AWT Event Dispatch Thread). */
    val mainExecutor: Executor
        get() = Executor { SwingUtilities.invokeLater(it) }

    /** Обновляет значок уже открытого окна, включая скрытое в трей. */
    fun updateWindowIcon(activity: Class<out Activity>, resourceId: Int) {
        runOnMain { ComponentHost.updateWindowIcon(activity, resourceId) }
    }

    fun runOnMain(r: Runnable) {
        if (SwingUtilities.isEventDispatchThread()) r.run() else SwingUtilities.invokeLater(r)
    }

    val isMainThread: Boolean
        get() = SwingUtilities.isEventDispatchThread()
}

/** Трек библиотеки для запроса MediaStore.Audio (см. [AndroidCompatEnv.mediaAudioLibrary]). */
class MediaAudioRow(
    val id: Long,
    val title: String,
    val artist: String?,
    val albumId: Long,
    val path: String,
    val durationMs: Long,
    val album: String? = null,
    /** Как MediaStore.DATE_ADDED: секунды эпохи. */
    val dateAdded: Long = 0L
)
