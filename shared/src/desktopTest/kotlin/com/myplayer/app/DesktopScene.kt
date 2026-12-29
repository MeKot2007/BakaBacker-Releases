package com.myplayer.app

import android.content.Context
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.myplayer.app.PlayerTransport
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.compat.audio.CompatAudioBackend
import com.myplayer.app.compat.audio.CompatAudioBackendRegistry
import com.myplayer.app.library.MusicLibrary
import java.io.InputStream
import java.nio.file.Files

/**
 * Небольшая сцена без настоящего окна с платформой Desktop: в ней работают полоса прокрутки
 * и экран горячих клавиш. Движок не создаётся — звучать здесь нечему, а сеть идёт только
 * на локальную заглушку ([LocalBakaServer]).
 */
@OptIn(ExperimentalTestApi::class)
internal fun <T> desktopScene(
    appName: String,
    /** Заглушка сервера сцены: проверка может менять её ответы прямо во время сцены. */
    onServer: (LocalBakaServer) -> Unit = {},
    /** Плеер для игры, которая заводит собственный (Baka Sekai): по умолчанию его нет — и звучать нечему. */
    previewTransport: () -> PlayerTransport = { error("движок не нужен") },
    block: DesktopComposeUiTest.() -> T
): T = localServer { server ->
    onServer(server)
    val dataDir = Files.createTempDirectory("baka-scene").toFile()
    AndroidCompatEnv.init(appName = appName, dataDir = dataDir)
    val context = Context()
    val library = MusicLibrary(context, "baka-scene")
    val real = AppPlatform.bridge
    val realContext = AndroidCompatEnv.appContext
    AppPlatform.bridge = DesktopPlatformBridge(
        appContext = context, library = library,
        transport = { error("движок не нужен") }, previewTransport = previewTransport
    )
    // как при запуске платформы: общий код берёт контекст приложения из окружения
    AndroidCompatEnv.appContext = context
    // звуки игры (MediaPlayer, SoundPool) не открывают устройство: без движка их бэкенд по умолчанию — колонки
    val realBackend = CompatAudioBackendRegistry.current
    CompatAudioBackendRegistry.install(NoAudioBackend)
    try {
        var result: Result<T>? = null
        runDesktopComposeUiTest { result = runCatching { block() } }
        return result!!.getOrThrow()
    } finally {
        CompatAudioBackendRegistry.install(realBackend)
        AndroidCompatEnv.appContext = realContext
        AppPlatform.bridge = real
        library.close()
        dataDir.deleteRecursively()
    }
}

/** Бэкенд без декодера и без выхода: звуки приложения в сцене тихие и ничего не открывают. */
private object NoAudioBackend : CompatAudioBackend {
    override fun decodeToPcm(data: ByteArray, hint: String?): com.myplayer.app.compat.audio.PcmSource? = null
    override fun decodeToPcm(stream: InputStream, hint: String?): com.myplayer.app.compat.audio.PcmSource? = null
    override fun openOutput(sampleRate: Int, channels: Int): com.myplayer.app.compat.audio.PcmSink? = null
}
