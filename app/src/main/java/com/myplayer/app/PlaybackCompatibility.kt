package com.myplayer.app

internal object PlaybackCompatibility {
    fun isMediaTek(socMaker: String, socModel: String, hardware: String, board: String): Boolean {
        return socMaker.contains("mediatek", ignoreCase = true) ||
            listOf(socModel, hardware, board).any {
                it.lowercase().let { name ->
                    name.startsWith("mediatek") || name.startsWith("mtk") ||
                        Regex("^mt[0-9]{4}").containsMatchIn(name)
                }
            }
    }

    fun useSystemOutput(override: Boolean?, brand: String, model: String, device: String, mtk: Boolean): Boolean {
        override?.let { return it }
        if (brand.lowercase() !in setOf("redmi", "xiaomi")) return false
        return model.uppercase().startsWith("23117RA68") ||
            model.equals("Redmi Note 13 Pro 4G", true) ||
            (mtk && (device.equals("emerald", true) || model.equals("Redmi Note 13 Pro", true)))
    }

    // Audio codecs may report softwareOnly even for a vendor wrapper.
    fun preferPlatformCodec(mime: String, secure: Boolean, tunneled: Boolean, name: String): Boolean =
        !secure && !tunneled && mime.startsWith("audio/") &&
            (name.startsWith("c2.android.", true) || name.startsWith("OMX.google.", true))
}
