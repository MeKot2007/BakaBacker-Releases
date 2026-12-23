package com.myplayer.app.audio

import com.myplayer.app.StudioDspConfig
import com.myplayer.app.StudioDspCore

/** Источник микшера: непрерывный поток PCM одного формата. */
internal interface MixerSource {
    val sampleRate: Int
    val channels: Int
    val format: Int

    /** Нужны ли кадры прямо сейчас. */
    fun wantsAudio(): Boolean

    /**
     * Рендерит до [frames] кадров. При [add] = false отсчёты записываются в [buffer]
     * начиная с [offsetSamples], иначе прибавляются к уже имеющимся. Возвращает число кадров.
     */
    fun renderInto(buffer: DoubleArray, offsetSamples: Int, frames: Int, add: Boolean): Int

    /** Будит линию вывода, когда источник снова нуждается в кадрах (устанавливается линией). */
    var wake: (() -> Unit)?
}

/**
 * Общая конфигурация DSP для всех голосов (эквалайзер, Preamp, Auto-Headroom, бас, сцена,
 * ясность, баланс). Каждый голос держит собственное состояние фильтров, поэтому при смене
 * дек звуки не смешиваются в одном фильтре, а конфигурация и «прогрев» — общие.
 */
internal object DspBus {
    const val DSP_WARMUP_MS = 22

    @Volatile
    var config: StudioDspConfig = StudioDspConfig()
        private set

    @Volatile
    var version = 0
        private set

    /** Тракт bit-perfect: DSP обходится, что бы ни было включено в эквалайзере. */
    @Volatile
    var bypassed: Boolean = false

    /** DSP реально меняет сигнал (включён, не нейтрален и не обойдён режимом тракта). */
    val active: Boolean get() = !bypassed && config.enabled && !config.isIdentity()

    fun update(config: StudioDspConfig) {
        if (config != this.config) {
            this.config = config
            version++
        }
    }

    /** Кадры для прогрева фильтров перед появлением голоса (22 мс, как на Android). */
    fun warmupFrames(sampleRate: Int): Int = sampleRate * DSP_WARMUP_MS / 1000
}

/**
 * Голос — курсор чтения в буфере деки со своим состоянием DSP и огибающей громкости.
 *
 * На одной деке могут жить несколько голосов (старый затухает, новый нарастает), поэтому
 * перемотка назад в пределах back-buffer сводится к новому голосу на той же деке и
 * кроссфейду без декодирования. Готовность DSP к звучанию обеспечивается прогревом:
 * перед первым кадром фильтры пропускают начало сигнала, а выход отбрасывается.
 */
internal class DeckVoice(
    val deck: Deck,
    /** Индекс элемента очереди; сдвигается, когда очередь правится. */
    var itemIndex: Int,
    /** Кадр буфера деки, с которого голос начинает звучать. */
    val startFrame: Long
) : MixerSource {
    companion object {
        /** Нарастание при стыке треков: стык бесшовный, рампа лишь убирает щелчок. */
        const val TAKEOVER_FADE_MS = 2

        /** Сколько подготовленный голос должен иметь в буфере, чтобы принять звук. */
        const val MIN_TAKEOVER_MS = 100
    }

    override val sampleRate = deck.sampleRate
    override val channels = deck.channels.coerceAtLeast(1)

    /** Формат, которым микшер кодирует голос; меняется при смене профиля тракта без перезагрузки источника. */
    @Volatile
    override var format = deck.format

    @Volatile
    var readFrame = startFrame
        private set

    /** Кадр, до которого голос уже отдал аудио в устройство (сыгранное минус задержка вывода). */
    @Volatile
    var submittedEndFrame = startFrame
        private set

    /** Голос — текущий у плеера: только такой голос передаёт очередь следующему. */
    @Volatile
    var active = false

    /** Ждёт очереди, чтобы подхватить звук после окончания предыдущего. */
    @Volatile
    var primed = false
        private set

    /** Дочитан до конца: больше звук не отдавает. */
    @Volatile
    var finished = false
        private set

    /** Буфер опустел раньше конца источника (недогрузка). */
    @Volatile
    var starved = false

    /** Микшер уже сообщил об окончании этого голоса. */
    @Volatile
    var exhaustionReported = false

    @Volatile
    override var wake: (() -> Unit)? = null

    @Volatile
    private var playing = false
    private var fadingOut = false
    private var gain = 0.0
    private var gainTarget = 0.0
    private var rampRemaining = 0
    private var rampStep = 0.0
    private var warmedUp = false
    private val dsp = StudioDspCore(sampleRate, channels)
    private var appliedDspVersion = -1
    private var renderScratch = DoubleArray(0)
    private val frameScratch = DoubleArray(channels)

    init {
        deck.registerVoice(this)
    }

    /** Голос звучит, нарастая до полного уровня за [fadeInMs]. */
    fun play(fadeInMs: Int) {
        playing = true
        fadingOut = false
        primed = false
        finished = false
        warmedUp = false
        rampTo(1.0, fadeInMs)
        wake?.invoke()
    }

    /** Готовит голос к стыку: он молчит, пока микшер не передаст ему очередь. */
    fun prime() {
        primed = true
        playing = false
        fadingOut = false
        gain = 0.0
        gainTarget = 0.0
        rampRemaining = 0
    }

    /** Плавно затихает за [fadeOutMs]. */
    fun fadeOut(fadeOutMs: Int) {
        playing = false
        fadingOut = true
        rampTo(0.0, fadeOutMs)
        wake?.invoke()
    }

    /** Замолкает сразу. */
    fun silence() {
        playing = false
        fadingOut = false
        finished = true
        gain = 0.0
        gainTarget = 0.0
        rampRemaining = 0
    }

    /** Пауза: замолкает, оставаясь текущим голосом. */
    fun hold() {
        playing = false
        gain = 0.0
        gainTarget = 0.0
        rampRemaining = 0
    }

    /** Микшер передаёт очередь подготовленному голосу. */
    fun takeOver() = play(TAKEOVER_FADE_MS)

    /** Готов ли подготовленный голос принять звук без отставания декодера. */
    fun canTakeOver(): Boolean =
        primed && (deck.endOfInput || deck.framesAhead(startFrame) * 1000 >= MIN_TAKEOVER_MS.toLong() * sampleRate)

    /** Возвращает позицию чтения к кадру [frame] (после сброса несыгранного звука в устройстве). */
    fun rewindTo(frame: Long) {
        val target = maxOf(frame, startFrame)
        readFrame = target
        submittedEndFrame = target
    }

    fun clearStarvation() {
        starved = false
        wake?.invoke()
    }

    /** Голос уже звучит (например, принял очередь в микшере). */
    val sounding: Boolean get() = playing

    override fun wantsAudio(): Boolean =
        !finished && !starved && (playing || (fadingOut && rampRemaining > 0))

    override fun renderInto(buffer: DoubleArray, offsetSamples: Int, frames: Int, add: Boolean): Int {
        if (finished || frames <= 0) return 0
        if (!warmedUp) warmUp()
        applyDspConfig()
        val ring = deck.ring
        var count = minOf(frames.toLong(), ring.framesAhead(readFrame)).toInt()
        if (fadingOut) count = minOf(count, rampRemaining)
        if (count <= 0) {
            markExhausted()
            return 0
        }
        val useDsp = !dsp.isFullyDry() || DspBus.active
        val rendered: Int
        if (!useDsp && rampRemaining == 0 && gain == 1.0 && !add) {
            // сквозной проход: отсчёты попадают в устройство без изменений (bit-perfect)
            rendered = ring.read(readFrame, buffer, offsetSamples, count)
        } else {
            if (renderScratch.size < count * channels) renderScratch = DoubleArray(count * channels)
            val taken = ring.read(readFrame, renderScratch, 0, count)
            if (useDsp) applyDsp(taken)
            applyGain(taken)
            if (add) {
                var i = 0
                val base = offsetSamples
                while (i < taken * channels) {
                    buffer[base + i] += renderScratch[i]
                    i++
                }
            } else {
                System.arraycopy(renderScratch, 0, buffer, offsetSamples, taken * channels)
            }
            rendered = taken
        }
        readFrame += rendered
        submittedEndFrame = readFrame
        if (rampRemaining > 0) {
            rampRemaining -= rendered
            if (rampRemaining <= 0) {
                rampRemaining = 0
                gain = gainTarget
            } else {
                gain += rampStep * rendered
            }
        }
        if (fadingOut && rampRemaining == 0) {
            finished = true
            fadingOut = false
        } else if (!fadingOut && (rendered < frames || readFrame >= ring.endFrame)) {
            markExhausted()
        }
        return rendered
    }

    private fun markExhausted() {
        if (fadingOut) {
            finished = true
            fadingOut = false
        } else if (deck.endOfInput && readFrame >= deck.ring.endFrame) {
            finished = true
        } else {
            starved = true
        }
    }

    private fun rampTo(target: Double, ms: Int) {
        gainTarget = target
        val frames = (ms.toLong() * sampleRate / 1000).toInt()
        if (frames <= 0) {
            gain = target
            rampRemaining = 0
            rampStep = 0.0
        } else {
            rampRemaining = frames
            rampStep = (target - gain) / frames
        }
    }

    private fun applyDsp(frames: Int) {
        var i = 0
        if (channels == 2) {
            val frame = frameScratch
            repeat(frames) {
                frame[0] = renderScratch[i]
                frame[1] = renderScratch[i + 1]
                dsp.processFrame(frame)
                renderScratch[i] = frame[0]
                renderScratch[i + 1] = frame[1]
                i += 2
            }
        } else {
            val frame = frameScratch
            repeat(frames) {
                for (ch in 0 until channels) frame[ch] = renderScratch[i + ch]
                dsp.processFrame(frame)
                for (ch in 0 until channels) renderScratch[i + ch] = frame[ch]
                i += channels
            }
        }
    }

    private fun applyGain(frames: Int) {
        // рампа действует ровно до своего конца, остаток куска идёт с целевым усилением
        val rampFrames = minOf(frames, rampRemaining)
        var i = 0
        if (rampFrames > 0) {
            var g = gain
            val step = rampStep
            repeat(rampFrames) {
                for (ch in 0 until channels) {
                    renderScratch[i] *= g
                    i++
                }
                g += step
            }
        }
        if (gainTarget != 1.0) {
            val limit = frames * channels
            while (i < limit) {
                renderScratch[i] *= gainTarget
                i++
            }
        }
    }

    /** Прогревает фильтры DSP началом сигнала, не двигая позицию чтения (выход отбрасывается). */
    private fun warmUp() {
        warmedUp = true
        applyDspConfig()
        if (!DspBus.active) return
        val frames = minOf(DspBus.warmupFrames(sampleRate).toLong(), deck.ring.framesAhead(readFrame)).toInt()
        if (frames <= 0) return
        if (renderScratch.size < frames * channels) renderScratch = DoubleArray(frames * channels)
        applyDsp(deck.ring.read(readFrame, renderScratch, 0, frames))
    }

    private fun applyDspConfig() {
        val version = DspBus.version
        if (version != appliedDspVersion) {
            dsp.updateConfig(DspBus.config)
            appliedDspVersion = version
        }
    }
}
