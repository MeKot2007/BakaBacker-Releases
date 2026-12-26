package com.myplayer.app

import android.util.Log

/**
 * Desktop-реализация стриминговых объектов (этап 4).
 *
 * Android-клиенты Яндекс Музыки, SoundCloud и YouTube Music строят авторизацию на WebView
 * (cookies, экран входа), поэтому их сетевая часть выносится на Desktop отдельными HTTP-клиентами.
 * Пока клиент для сервиса не подключён, его вызовы завершаются «нет данных» без ошибок:
 * «Моя волна» не подмешивает треки, качество не подписывается, тексты песен не загружаются.
 */
private const val TAG = "StreamingDesktop"

private fun unsupported(what: String) {
    Log.i(TAG, "$what: клиент стриминга на Desktop ещё не подключён (этап 4)")
}

actual object YandexMusicApi {
    actual fun getCachedQualityLabel(remoteTrackId: String?): String? = null
}

actual object YandexMusicManager {
    actual val activeRotorStationId: String
        get() = ""

    actual suspend fun fetchWaveBatch(
        queueTrackId: String?,
        isFirstStart: Boolean,
        stationId: String
    ): List<AudioTrack> {
        unsupported("YandexMusicManager.fetchWaveBatch")
        return emptyList()
    }

    actual suspend fun fetchWaveByTrack(remoteTrackId: String): List<AudioTrack> {
        unsupported("YandexMusicManager.fetchWaveByTrack")
        return emptyList()
    }

    actual fun sendWaveFeedback(type: String, trackId: String?, totalPlayedSec: Float?) {
        unsupported("YandexMusicManager.sendWaveFeedback")
    }

    actual suspend fun fetchLyricsLrc(remoteTrackId: String): LyricsData? = null
}

actual object SoundCloudApi {
    actual fun getCachedQualityLabel(remoteTrackId: String?): String? = null
}

actual object SoundCloudManager {
    actual suspend fun fetchRelatedTracks(remoteTrackId: String): List<AudioTrack> {
        unsupported("SoundCloudManager.fetchRelatedTracks")
        return emptyList()
    }
}

actual object YouTubeMusicApi {
    actual fun getCachedQualityLabel(videoId: String?): String? = null
}

actual object YouTubeMusicManager {
    actual suspend fun fetchRadioTracks(videoId: String): List<AudioTrack> {
        unsupported("YouTubeMusicManager.fetchRadioTracks")
        return emptyList()
    }

    actual suspend fun fetchLyrics(videoId: String): LyricsData? = null
}
