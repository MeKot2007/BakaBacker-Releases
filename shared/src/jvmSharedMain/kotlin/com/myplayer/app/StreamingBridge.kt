package com.myplayer.app

/**
 * Стриминги для общего кода: объявления в `jvmSharedMain`, реализации — на платформах.
 *
 * Android использует текущие WebView-клиенты (`androidMain`), Desktop — HTTP-клиенты.
 * Здесь перечислены только те члены, к которым обращается общий код (`PlayerViewModel`
 * и «Моя волна»); остальные члены объектов доступны лишь платформенному коду.
 */
expect object YandexMusicApi {
    fun getCachedQualityLabel(remoteTrackId: String?): String?
}

expect object YandexMusicManager {
    // Только чтение: смену станции выполняет сам менеджер при загрузке волн
    val activeRotorStationId: String

    suspend fun fetchWaveBatch(
        queueTrackId: String?,
        isFirstStart: Boolean,
        stationId: String
    ): List<AudioTrack>

    suspend fun fetchWaveByTrack(remoteTrackId: String): List<AudioTrack>

    fun sendWaveFeedback(type: String, trackId: String?, totalPlayedSec: Float? = null)

    suspend fun fetchLyricsLrc(remoteTrackId: String): LyricsData?
}

expect object SoundCloudApi {
    fun getCachedQualityLabel(remoteTrackId: String?): String?
}

expect object SoundCloudManager {
    suspend fun fetchRelatedTracks(remoteTrackId: String): List<AudioTrack>
}

expect object YouTubeMusicApi {
    fun getCachedQualityLabel(videoId: String?): String?
}

expect object YouTubeMusicManager {
    suspend fun fetchRadioTracks(videoId: String): List<AudioTrack>

    suspend fun fetchLyrics(videoId: String): LyricsData?
}
