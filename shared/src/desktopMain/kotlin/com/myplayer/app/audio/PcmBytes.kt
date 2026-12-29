package com.myplayer.app.audio

/** Чтение и запись little-endian отсчётов PCM в байтовых буферах движка. */
internal object PcmBytes {
    fun readInt32LE(bytes: ByteArray, index: Int): Int =
        (bytes[index].toInt() and 0xFF) or
            ((bytes[index + 1].toInt() and 0xFF) shl 8) or
            ((bytes[index + 2].toInt() and 0xFF) shl 16) or
            (bytes[index + 3].toInt() shl 24)

    fun writeInt32LE(bytes: ByteArray, index: Int, value: Int) {
        bytes[index] = value.toByte()
        bytes[index + 1] = (value ushr 8).toByte()
        bytes[index + 2] = (value ushr 16).toByte()
        bytes[index + 3] = (value ushr 24).toByte()
    }

    fun writeInt16LE(bytes: ByteArray, index: Int, value: Short) {
        bytes[index] = value.toByte()
        bytes[index + 1] = (value.toInt() ushr 8).toByte()
    }

    fun writeFloatLE(bytes: ByteArray, index: Int, value: Float) {
        writeInt32LE(bytes, index, value.toRawBits())
    }
}
