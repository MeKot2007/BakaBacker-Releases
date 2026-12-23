package com.myplayer.app.compat.audio

/**
 * Реестр аудио-SPI: SoundPool / MediaPlayer / MediaExtractor получают декодер и выходную линию
 * отсюда. По умолчанию используется [JavaSoundAudioBackend] (несжатые WAV/PCM); десктопный
 * движок с полноценными кодеками (FFmpeg и т.п.) регистрирует свой бэкенд через [install]
 * до первого обращения к аудио-классам.
 */
object CompatAudioBackendRegistry {
    @Volatile
    private var installed: CompatAudioBackend? = null

    @Volatile
    private var defaultBackend: CompatAudioBackend? = null

    /**
     * Устанавливает активный бэкенд. Повторный вызов заменяет прежний; передача null
     * возвращает значение по умолчанию ([JavaSoundAudioBackend]) — удобно для тестов.
     */
    fun install(backend: CompatAudioBackend?) {
        installed = backend
    }

    /** Активный бэкенд: установленный через [install], иначе значение по умолчанию. */
    val current: CompatAudioBackend
        get() {
            installed?.let { return it }
            defaultBackend?.let { return it }
            return JavaSoundAudioBackend().also { defaultBackend = it }
        }
}
