package com.myplayer.app

import androidx.media3.common.util.UnstableApi

/**
 * Единственный media3-процессор студийного эквалайзера.
 *
 * Эквалайзер (общий код) не знает о Media3: он рассылает [StudioDspConfig] приёмникам
 * [EqualizerManager.DspSink]. Этот объект подключает к нему процессор и отдаёт его
 * ExoPlayer'у (Hi-Fi движок, две деки).
 */
@UnstableApi
object DspEngineConnector {
    val processor = StudioEqualizerAudioProcessor()

    init {
        EqualizerManager.addDspSink { config -> processor.updateConfig(config) }
    }
}
