package com.myplayer.app

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.myplayer.app.shared.R
import java.util.EnumMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Однократные фазовые звуки сцены гибели (падение оружия, отрыв, натяжение, срыв хвата, укусы).
 * Используют существующие предзагруженные 17 SFX-сэмплов с настроенной высотой и громкостью,
 * не меняя набор ресурсов и системную громкость плеера.
 */
enum class ZombieFinaleSoundCue(val fallbackEvent: ZombieSoundEvent) {
    WEAPON_DROP(ZombieSoundEvent.RELOAD),
    ARM_TEAR(ZombieSoundEvent.DISMEMBER),
    TUG_STRAIN(ZombieSoundEvent.DASH),
    GRIP_SNAP(ZombieSoundEvent.DISMEMBER),
    FEAST_BITE(ZombieSoundEvent.HIT)
}

/**
 * Кросс-платформенный интерфейс воспроизведения SFX для «Зомби-шутера».
 * Позволяет подменять движок в юнит- и Compose-тестах без аппаратного аудио.
 */
interface ZombieAudioSink {
    var enabled: Boolean
    fun play(event: ZombieSoundEvent)
    fun playFinaleCue(cue: ZombieFinaleSoundCue) {
        play(cue.fallbackEvent)
    }
    fun release() {}
}

/**
 * Реализация SFX-движка поверх [SoundPool] и общих raw-ресурсов `com.myplayer.app.shared.R.raw.zs_sfx_*`.
 *
 * Работает одинаково на Android и Desktop (через `:androidCompat` + `JavaSoundAudioBackend` при
 * `skipNativeAudio=true`). Устойчив к отсутствию аудиоустройства и безопасно сдерживает спам
 * быстрых выстрелов через per-event throttle (`minGapMs`).
 */
class PlatformZombieSoundEngine(
    context: Context,
    initialEnabled: Boolean = true
) : ZombieAudioSink {

    @Volatile
    private var enabledState: Boolean = initialEnabled

    override var enabled: Boolean
        get() = enabledState
        set(value) {
            val prev = enabledState
            enabledState = value
            if (prev && !value) {
                stopActiveStreams()
            }
        }

    private val appContext: Context = context.applicationContext
    private val soundPool: SoundPool?
    private val sampleIds = EnumMap<ZombieSoundEvent, Int>(ZombieSoundEvent::class.java)
    private val readyIds = HashSet<Int>()
    private val lastPlayMs = EnumMap<ZombieSoundEvent, Long>(ZombieSoundEvent::class.java)
    private val lastFinaleCueMs = EnumMap<ZombieFinaleSoundCue, Long>(ZombieFinaleSoundCue::class.java)
    private val recentStreams = IntArray(16)
    private var recentStreamCursor = 0
    private val loadLatch = CountDownLatch(SFX_RESOURCE_MAP.size)
    private val random = Random(System.nanoTime())

    @Volatile
    private var released = false

    @Volatile
    var loadedSampleCount: Int = 0
        private set

    init {
        val pool = runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            SoundPool.Builder()
                .setMaxStreams(8)
                .setAudioAttributes(attrs)
                .build()
        }.getOrNull()

        soundPool = pool

        if (pool != null) {
            runCatching {
                pool.setOnLoadCompleteListener { _, sampleId, status ->
                    synchronized(readyIds) {
                        if (status == 0 && sampleId != 0) {
                            readyIds.add(sampleId)
                            loadedSampleCount = readyIds.size
                        }
                    }
                    loadLatch.countDown()
                }
            }
            for ((event, resId) in SFX_RESOURCE_MAP) {
                val sid = runCatching { pool.load(appContext, resId, 1) }.getOrDefault(0)
                if (sid != 0) {
                    sampleIds[event] = sid
                } else {
                    loadLatch.countDown()
                }
            }
        } else {
            repeat(SFX_RESOURCE_MAP.size) { loadLatch.countDown() }
        }
    }

    fun isSampleLoaded(event: ZombieSoundEvent): Boolean {
        val sid = sampleIds[event] ?: return false
        synchronized(readyIds) {
            return sid in readyIds
        }
    }

    fun awaitReady(timeoutMs: Long = 3000L): Boolean =
        runCatching { loadLatch.await(timeoutMs, TimeUnit.MILLISECONDS) }.getOrDefault(false)

    override fun play(event: ZombieSoundEvent) {
        if (!enabled || released) return
        val pool = soundPool ?: return
        val sampleId = sampleIds[event] ?: return

        val now = System.currentTimeMillis()
        val gap = minGapMsFor(event)
        synchronized(lastPlayMs) {
            val prev = lastPlayMs[event] ?: 0L
            if (now - prev < gap) return
            lastPlayMs[event] = now
        }

        val vol = volumeFor(event)
        val rate = rateFor(event)
        val priority = priorityFor(event)
        val streamId = runCatching {
            pool.play(sampleId, vol, vol, priority, 0, rate)
        }.getOrDefault(0)
        if (streamId != 0) {
            synchronized(recentStreams) {
                recentStreams[recentStreamCursor] = streamId
                recentStreamCursor = (recentStreamCursor + 1) % recentStreams.size
            }
        }
    }

    override fun playFinaleCue(cue: ZombieFinaleSoundCue) {
        if (!enabled || released) return
        val pool = soundPool ?: return
        val sampleId = sampleIds[cue.fallbackEvent] ?: return

        val now = System.currentTimeMillis()
        val gap = when (cue) {
            ZombieFinaleSoundCue.FEAST_BITE -> 220L
            else -> 140L
        }
        synchronized(lastFinaleCueMs) {
            val prev = lastFinaleCueMs[cue] ?: 0L
            if (now - prev < gap) return
            lastFinaleCueMs[cue] = now
        }

        val vol = when (cue) {
            ZombieFinaleSoundCue.WEAPON_DROP -> 0.66f
            ZombieFinaleSoundCue.ARM_TEAR -> 0.84f
            ZombieFinaleSoundCue.TUG_STRAIN -> 0.56f
            ZombieFinaleSoundCue.GRIP_SNAP -> 0.82f
            ZombieFinaleSoundCue.FEAST_BITE -> 0.62f
        }
        val rate = when (cue) {
            ZombieFinaleSoundCue.WEAPON_DROP -> 0.72f
            ZombieFinaleSoundCue.ARM_TEAR -> 0.78f
            ZombieFinaleSoundCue.TUG_STRAIN -> 0.64f
            ZombieFinaleSoundCue.GRIP_SNAP -> 0.76f
            ZombieFinaleSoundCue.FEAST_BITE -> 0.58f + random.nextFloat() * 0.08f
        }
        val streamId = runCatching {
            pool.play(sampleId, vol, vol, 2, 0, rate)
        }.getOrDefault(0)
        if (streamId != 0) {
            synchronized(recentStreams) {
                recentStreams[recentStreamCursor] = streamId
                recentStreamCursor = (recentStreamCursor + 1) % recentStreams.size
            }
        }
    }

    private fun stopActiveStreams() {
        val pool = soundPool ?: return
        val ids = synchronized(recentStreams) {
            recentStreams.copyOf().also { recentStreams.fill(0) }
        }
        for (sid in ids) {
            if (sid != 0) runCatching { pool.stop(sid) }
        }
    }

    override fun release() {
        if (released) return
        released = true
        stopActiveStreams()
        runCatching { soundPool?.setOnLoadCompleteListener(null) }
        runCatching { soundPool?.release() }
        sampleIds.clear()
        synchronized(readyIds) {
            readyIds.clear()
        }
    }

    private fun minGapMsFor(event: ZombieSoundEvent): Long = when (event) {
        ZombieSoundEvent.SHOT_RIFLE -> 45L
        ZombieSoundEvent.SHOT_PISTOL, ZombieSoundEvent.SHOT_PLASMA -> 55L
        ZombieSoundEvent.SHOT_SHOTGUN, ZombieSoundEvent.SHOT_ROCKET -> 90L
        ZombieSoundEvent.EXPLOSION -> 110L
        ZombieSoundEvent.DISMEMBER -> 85L
        ZombieSoundEvent.SHIELD_RICOCHET -> 60L
        ZombieSoundEvent.HIT -> 75L
        ZombieSoundEvent.KILL -> 95L
        ZombieSoundEvent.PLAYER_HIT -> 140L
        ZombieSoundEvent.RELOAD,
        ZombieSoundEvent.DASH,
        ZombieSoundEvent.SKILL,
        ZombieSoundEvent.PICKUP,
        ZombieSoundEvent.REVIVE -> 100L
        ZombieSoundEvent.BOSS_ROAR,
        ZombieSoundEvent.WAVE_CLEAR,
        ZombieSoundEvent.LEVEL_UP,
        ZombieSoundEvent.GAME_OVER -> 240L
    }

    private fun volumeFor(event: ZombieSoundEvent): Float = when (event) {
        ZombieSoundEvent.HIT -> 0.58f
        ZombieSoundEvent.SHIELD_RICOCHET -> 0.72f
        ZombieSoundEvent.DISMEMBER -> 0.88f
        ZombieSoundEvent.EXPLOSION -> 1.0f
        ZombieSoundEvent.SHOT_RIFLE -> 0.72f
        ZombieSoundEvent.SHOT_PISTOL, ZombieSoundEvent.SHOT_PLASMA -> 0.80f
        ZombieSoundEvent.SHOT_SHOTGUN, ZombieSoundEvent.SHOT_ROCKET -> 0.92f
        ZombieSoundEvent.BOSS_ROAR, ZombieSoundEvent.WAVE_CLEAR, ZombieSoundEvent.LEVEL_UP, ZombieSoundEvent.GAME_OVER -> 0.95f
        else -> 0.84f
    }

    private fun rateFor(event: ZombieSoundEvent): Float = when {
        event.isShot || event == ZombieSoundEvent.HIT || event == ZombieSoundEvent.KILL ||
            event == ZombieSoundEvent.DISMEMBER || event == ZombieSoundEvent.SHIELD_RICOCHET ->
            0.94f + random.nextFloat() * 0.12f
        event == ZombieSoundEvent.EXPLOSION ->
            0.93f + random.nextFloat() * 0.10f
        else -> 1.0f
    }

    internal fun priorityFor(event: ZombieSoundEvent): Int = when (event) {
        ZombieSoundEvent.PLAYER_HIT,
        ZombieSoundEvent.EXPLOSION,
        ZombieSoundEvent.BOSS_ROAR,
        ZombieSoundEvent.WAVE_CLEAR,
        ZombieSoundEvent.LEVEL_UP,
        ZombieSoundEvent.GAME_OVER,
        ZombieSoundEvent.REVIVE -> 3
        ZombieSoundEvent.SKILL,
        ZombieSoundEvent.DISMEMBER,
        ZombieSoundEvent.SHOT_ROCKET,
        ZombieSoundEvent.SHOT_SHOTGUN -> 2
        else -> 1
    }

    companion object {
        val SFX_RESOURCE_MAP: Map<ZombieSoundEvent, Int> = mapOf(
            ZombieSoundEvent.SHOT_PISTOL to R.raw.zs_sfx_pistol,
            ZombieSoundEvent.SHOT_SHOTGUN to R.raw.zs_sfx_shotgun,
            ZombieSoundEvent.SHOT_RIFLE to R.raw.zs_sfx_rifle,
            ZombieSoundEvent.SHOT_PLASMA to R.raw.zs_sfx_plasma,
            ZombieSoundEvent.SHOT_ROCKET to R.raw.zs_sfx_rocket,
            ZombieSoundEvent.RELOAD to R.raw.zs_sfx_reload,
            ZombieSoundEvent.HIT to R.raw.zs_sfx_hit,
            ZombieSoundEvent.KILL to R.raw.zs_sfx_kill,
            ZombieSoundEvent.DASH to R.raw.zs_sfx_dash,
            ZombieSoundEvent.SKILL to R.raw.zs_sfx_skill,
            ZombieSoundEvent.PICKUP to R.raw.zs_sfx_pickup,
            ZombieSoundEvent.PLAYER_HIT to R.raw.zs_sfx_player_hit,
            ZombieSoundEvent.BOSS_ROAR to R.raw.zs_sfx_boss_roar,
            ZombieSoundEvent.WAVE_CLEAR to R.raw.zs_sfx_wave_clear,
            ZombieSoundEvent.LEVEL_UP to R.raw.zs_sfx_level_up,
            ZombieSoundEvent.REVIVE to R.raw.zs_sfx_revive,
            ZombieSoundEvent.GAME_OVER to R.raw.zs_sfx_game_over,
            ZombieSoundEvent.EXPLOSION to R.raw.zs_sfx_explosion,
            ZombieSoundEvent.DISMEMBER to R.raw.zs_sfx_dismember,
            ZombieSoundEvent.SHIELD_RICOCHET to R.raw.zs_sfx_shield_ricochet
        )
    }
}
