package com.myplayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackFocusVolumePolicyTest {

    @Test
    fun manualPause_beforeVoiceMessageOrTikTok_neverAutoResumes() {
        val policy = PlaybackFocusVolumePolicy()

        // 1. Пользователь включил музыку
        policy.onPlayRequested()
        policy.onFocusRequestResult(granted = true)
        assertTrue(policy.hasAudioFocus)

        // 2. Пользователь сам поставил на паузу -> фокус освобождается
        val shouldAbandon = policy.onManualPauseOrStop()
        assertTrue(shouldAbandon)
        assertFalse(policy.hasAudioFocus)
        assertFalse(policy.resumeOnFocusGain)

        // 3. Даже если система прислала LOSS_TRANSIENT / GAIN после ГС или TikTok — музыка НЕ включается
        val loss = policy.onFocusChange(AudioFocusEvent.LOSS_TRANSIENT, isActivelyPlaying = false)
        assertFalse(loss.pauseInternal)
        assertFalse(policy.resumeOnFocusGain)

        val gain = policy.onFocusChange(AudioFocusEvent.GAIN, isActivelyPlaying = false)
        assertFalse(gain.resumePlayback)
    }

    @Test
    fun playingMusic_interruptedByVoiceMessage_resumesAfterVoiceMessageEnds() {
        val policy = PlaybackFocusVolumePolicy()

        policy.onPlayRequested()
        policy.onFocusRequestResult(granted = true)

        // Музыка играла -> ГС временно забрало фокус
        val loss = policy.onFocusChange(AudioFocusEvent.LOSS_TRANSIENT, isActivelyPlaying = true)
        assertTrue(loss.pauseInternal)
        assertTrue(policy.resumeOnFocusGain)

        // ГС закончилось -> фокус вернулся -> музыка продолжает играть
        val gain = policy.onFocusChange(AudioFocusEvent.GAIN, isActivelyPlaying = false)
        assertTrue(gain.resumePlayback)
        assertFalse(policy.resumeOnFocusGain)
    }

    @Test
    fun playingMusic_pausedManuallyDuringTransientLoss_doesNotResumeOnExit() {
        val policy = PlaybackFocusVolumePolicy()

        policy.onPlayRequested()
        policy.onFocusRequestResult(granted = true)

        // Вход в TikTok (временная потеря фокуса)
        val loss = policy.onFocusChange(AudioFocusEvent.LOSS_TRANSIENT, isActivelyPlaying = true)
        assertTrue(loss.pauseInternal)
        assertTrue(policy.resumeOnFocusGain)

        // Пользователь вручную жмёт паузу
        assertTrue(policy.onManualPauseOrStop())
        assertFalse(policy.resumeOnFocusGain)

        // Выход из TikTok -> фокус вернулся, но музыка остаётся на паузе
        val gain = policy.onFocusChange(AudioFocusEvent.GAIN, isActivelyPlaying = false)
        assertFalse(gain.resumePlayback)
    }

    @Test
    fun permanentFocusLoss_neverAutoResumes() {
        val policy = PlaybackFocusVolumePolicy()

        policy.onPlayRequested()
        policy.onFocusRequestResult(granted = true)

        val loss = policy.onFocusChange(AudioFocusEvent.LOSS, isActivelyPlaying = true)
        assertTrue(loss.pauseInternal)
        assertFalse(policy.resumeOnFocusGain)

        val gain = policy.onFocusChange(AudioFocusEvent.GAIN, isActivelyPlaying = false)
        assertFalse(gain.resumePlayback)
    }

    @Test
    fun zeroVolume_pausesActivePlayback_andResumesWhenVolumeRaised() {
        val policy = PlaybackFocusVolumePolicy()

        policy.onPlayRequested()
        policy.onFocusRequestResult(granted = true)

        // Убавили громкость до 0 во время воспроизведения -> пауза
        val drop = policy.onVolumeStateChanged(
            isVolumeZero = true,
            isActivelyPlaying = true,
            isOtherMusicActive = false,
            hasMediaItems = true
        )
        assertEquals(VolumeReaction.PAUSE_FOR_ZERO_VOLUME, drop)
        assertTrue(policy.pausedByZeroVolume)

        // Прибавили громкость > 0 -> музыка автоматически продолжает играть
        val raise = policy.onVolumeStateChanged(
            isVolumeZero = false,
            isActivelyPlaying = false,
            isOtherMusicActive = false,
            hasMediaItems = true
        )
        assertEquals(VolumeReaction.RESUME_FROM_ZERO_VOLUME, raise)
        assertFalse(policy.pausedByZeroVolume)
    }

    @Test
    fun manualPause_thenVolumeZeroAndBackUp_staysPaused() {
        val policy = PlaybackFocusVolumePolicy()

        policy.onPlayRequested()
        policy.onFocusRequestResult(granted = true)
        policy.onManualPauseOrStop()

        // На ручной паузе убавили до 0, потом прибавили -> остаётся на паузе
        val drop = policy.onVolumeStateChanged(
            isVolumeZero = true,
            isActivelyPlaying = false,
            isOtherMusicActive = false,
            hasMediaItems = true
        )
        assertEquals(VolumeReaction.NONE, drop)
        assertFalse(policy.pausedByZeroVolume)

        val raise = policy.onVolumeStateChanged(
            isVolumeZero = false,
            isActivelyPlaying = false,
            isOtherMusicActive = false,
            hasMediaItems = true
        )
        assertEquals(VolumeReaction.NONE, raise)
    }

    @Test
    fun zeroVolumePause_cancelledIfAnotherAppTakesFocusOrPlaysAudio() {
        val policy = PlaybackFocusVolumePolicy()

        policy.onPlayRequested()
        policy.onFocusRequestResult(granted = true)

        // Поставили на паузу убавлением громкости до 0
        assertEquals(
            VolumeReaction.PAUSE_FOR_ZERO_VOLUME,
            policy.onVolumeStateChanged(true, isActivelyPlaying = true, isOtherMusicActive = false, hasMediaItems = true)
        )
        assertTrue(policy.pausedByZeroVolume)

        // Открыли TikTok (перехват фокуса, пока музыка уже на паузе из-за 0 громкости)
        val loss = policy.onFocusChange(AudioFocusEvent.LOSS_TRANSIENT, isActivelyPlaying = false)
        assertFalse(loss.pauseInternal)
        assertFalse(policy.resumeOnFocusGain)
        assertFalse(policy.pausedByZeroVolume)

        // Прибавили громкость в TikTok -> наша музыка НЕ включается
        assertEquals(
            VolumeReaction.NONE,
            policy.onVolumeStateChanged(false, isActivelyPlaying = false, isOtherMusicActive = false, hasMediaItems = true)
        )
        // Закрыли TikTok -> наша музыка всё равно НЕ включается
        assertFalse(policy.onFocusChange(AudioFocusEvent.GAIN, isActivelyPlaying = false).resumePlayback)
    }

    @Test
    fun zeroVolumePause_cancelledWhenHeadphonesUnplugged() {
        val policy = PlaybackFocusVolumePolicy()

        policy.onPlayRequested()
        policy.onFocusRequestResult(granted = true)

        assertEquals(
            VolumeReaction.PAUSE_FOR_ZERO_VOLUME,
            policy.onVolumeStateChanged(true, isActivelyPlaying = true, isOtherMusicActive = false, hasMediaItems = true)
        )

        // Отключили наушники -> автозапуск при повышении громкости динамика отменён
        assertTrue(policy.onAudioBecomingNoisy())
        assertFalse(policy.pausedByZeroVolume)
        assertEquals(
            VolumeReaction.NONE,
            policy.onVolumeStateChanged(false, isActivelyPlaying = false, isOtherMusicActive = false, hasMediaItems = true)
        )
    }
}
