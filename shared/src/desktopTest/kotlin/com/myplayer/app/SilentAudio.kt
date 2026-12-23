package com.myplayer.app

import com.myplayer.app.audio.DesktopAudioEngine
import com.myplayer.app.audio.awaitPlayer
import com.myplayer.app.audio.FakeAudioOutputBridge

/**
 * Беззвучный выход для проверок, которые могут запустить воспроизведение (интерфейс, пасхалки,
 * будильник): движок и короткие звуки приложения пишут в подставное устройство, а не на колонки.
 * Ставится до первого запуска платформы; тест, который открывает интерфейс, проверяет это
 * через [bridge].
 */
internal object SilentAudio {
    /** Ход времени настоящий, чтобы интерфейс вёл себя как при обычном воспроизведении. */
    val bridge = FakeAudioOutputBridge(timeScale = 1.0)

    /**
     * Подменяет вывод движка. true — экземпляр движка заменён, и платформу нужно запустить заново:
     * её плееры были созданы на прежнем выводе.
     */
    fun install(): Boolean = DesktopAudioEngine.useTestBridge(bridge)

    /**
     * Сколько потоков открыто на подставном устройстве: счётчик растёт монотонно, в отличие от числа
     * записанных кадров (устройство обнуляет его при открытии и сбросе следующего потока).
     */
    val streams: Int get() = bridge.openCount

    /** Ждёт открытия нового потока и записи в него не меньше [frames] кадров (0 — достаточно открытия). */
    fun awaitNewStream(streamsBefore: Int, frames: Long = 0): Boolean = awaitPlayer(timeoutMs = 15_000) {
        streams > streamsBefore && (frames <= 0L || bridge.writtenFrames() >= frames)
    }
}
