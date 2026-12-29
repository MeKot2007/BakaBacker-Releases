package androidx.datastore.preferences.core

/**
 * Потоковая запись Preferences DataStore (androidx.datastore.preferences.proto) без библиотеки protobuf.
 *
 * Схема (PreferenceProtoFile.proto из androidx.datastore):
 *
 * ```
 * message PreferenceMap      { repeated PreferenceMapEntry preferences = 1; }
 * message PreferenceMapEntry {
 *     required string key = 1;
 *     oneof value {
 *         bool     boolean    = 2;   // varint
 *         float    float      = 3;   // 32-bit
 *         int32    integer    = 4;   // varint
 *         int64    long       = 5;   // varint
 *         string   string     = 6;   // length-delimited
 *         StringSet string_set = 7;  // message { repeated string strings = 1; }
 *         double   double     = 8;   // 64-bit
 *         bytes    bytes      = 9;   // length-delimited
 *     }
 * }
 * ```
 *
 * Файл получается байт-в-байт совместимым с Android: настройки можно перенести копированием файла.
 */
internal object PreferencesProto {
    private const val WIRE_VARINT = 0
    private const val WIRE_FIXED64 = 1
    private const val WIRE_LENGTH = 2
    private const val WIRE_FIXED32 = 5

    fun decode(bytes: ByteArray): Map<Key<*>, Any> {
        val result = LinkedHashMap<Key<*>, Any>()
        val reader = Reader(bytes)
        while (!reader.atEnd()) {
            val tag = reader.varint()
            if (tag ushr 3 == 1L && (tag and 7L).toInt() == WIRE_LENGTH) {
                val length = reader.varint().toInt()
                val end = reader.pos + length
                decodeEntry(reader, end, result)
                reader.pos = end
            } else {
                reader.skip((tag and 7).toInt())
            }
        }
        return result
    }

    private fun decodeEntry(reader: Reader, end: Int, result: MutableMap<Key<*>, Any>) {
        var key: String? = null
        var value: Any? = null
        var kind: PreferenceKind? = null
        while (reader.pos < end) {
            val tag = reader.varint()
            val field = (tag ushr 3).toInt()
            when (field) {
                1 -> key = reader.string()
                else -> {
                    val wireType = (tag and 7).toInt()
                    when (field) {
                        2 -> { value = reader.varint() != 0L; kind = PreferenceKind.BOOLEAN }
                        3 -> { value = Float.fromBits(reader.fixed32()); kind = PreferenceKind.FLOAT }
                        4 -> { value = reader.varint().toInt(); kind = PreferenceKind.INTEGER }
                        5 -> { value = reader.varint(); kind = PreferenceKind.LONG }
                        6 -> { value = reader.string(); kind = PreferenceKind.STRING }
                        7 -> {
                            val length = reader.varint().toInt()
                            val setEnd = reader.pos + length
                            val set = LinkedHashSet<String>()
                            while (reader.pos < setEnd) {
                                val setTag = reader.varint()
                                if ((setTag ushr 3).toInt() == 1 && (setTag and 7).toInt() == WIRE_LENGTH) {
                                    set.add(reader.string())
                                } else {
                                    reader.skip((setTag and 7).toInt())
                                }
                            }
                            reader.pos = setEnd
                            value = set
                            kind = PreferenceKind.STRING_SET
                        }
                        8 -> { value = Double.fromBits(reader.fixed64()); kind = PreferenceKind.DOUBLE }
                        9 -> { value = reader.bytes(); kind = PreferenceKind.BYTES }
                        10 -> {
                            // вложенные сущности ( datastore 1.1+ ) общий код не использует — пропускаем
                            reader.skip(wireType)
                        }
                        else -> reader.skip(wireType)
                    }
                }
            }
        }
        if (key != null && value != null && kind != null) {
            result[Key<Any>(key, kind)] = value
        }
    }

    fun encode(values: Map<Key<*>, Any>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        for ((key, value) in values) {
            val entry = java.io.ByteArrayOutputStream()
            writeString(entry, 1, key.name)
            when (value) {
                is Boolean -> writeVarintField(entry, 2, if (value) 1L else 0L)
                is Float -> writeFixed32Field(entry, 3, value.toRawBits())
                is Int -> writeVarintField(entry, 4, value.toLong())
                is Long -> writeVarintField(entry, 5, value)
                is String -> writeString(entry, 6, value)
                is Double -> writeFixed64Field(entry, 8, value.toRawBits())
                is Set<*> -> {
                    val set = java.io.ByteArrayOutputStream()
                    for (item in value) writeString(set, 1, item as String)
                    writeLengthDelimited(entry, 7, set.toByteArray())
                }
                is ByteArray -> writeLengthDelimited(entry, 9, value)
                else -> continue
            }
            writeLengthDelimited(out, 1, entry.toByteArray())
        }
        return out.toByteArray()
    }

    private fun writeVarint(out: java.io.OutputStream, value: Long) {
        var v = value
        while (true) {
            if (v and 0x7FL.inv() == 0L) {
                out.write(v.toInt())
                return
            }
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
    }

    private fun writeTag(out: java.io.OutputStream, field: Int, wireType: Int) = writeVarint(out, ((field shl 3) or wireType).toLong())

    private fun writeVarintField(out: java.io.OutputStream, field: Int, value: Long) {
        writeTag(out, field, WIRE_VARINT)
        writeVarint(out, value)
    }

    private fun writeFixed32Field(out: java.io.OutputStream, field: Int, bits: Int) {
        writeTag(out, field, WIRE_FIXED32)
        for (i in 0 until 4) out.write((bits ushr (8 * i)) and 0xFF)
    }

    private fun writeFixed64Field(out: java.io.OutputStream, field: Int, bits: Long) {
        writeTag(out, field, WIRE_FIXED64)
        for (i in 0 until 8) out.write(((bits ushr (8 * i)) and 0xFF).toInt())
    }

    private fun writeString(out: java.io.OutputStream, field: Int, value: String) =
        writeLengthDelimited(out, field, value.toByteArray(Charsets.UTF_8))

    private fun writeLengthDelimited(out: java.io.OutputStream, field: Int, bytes: ByteArray) {
        writeTag(out, field, WIRE_LENGTH)
        writeVarint(out, bytes.size.toLong())
        out.write(bytes)
    }

    private class Reader(private val data: ByteArray) {
        var pos = 0

        fun atEnd(): Boolean = pos >= data.size

        fun varint(): Long {
            var shift = 0
            var result = 0L
            while (shift < 64) {
                if (pos >= data.size) throw java.io.EOFException("truncated varint")
                val b = data[pos++].toInt()
                // при shift = 63 в long помещается только младший бит — старшие уходят за разрядную сетку,
                // так что знак 10-байтового varint (отрицательные int32/int64) читается верно
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
            throw java.io.IOException("malformed varint")
        }

        fun fixed32(): Int {
            need(4)
            val v = (data[pos].toInt() and 0xFF) or ((data[pos + 1].toInt() and 0xFF) shl 8) or
                ((data[pos + 2].toInt() and 0xFF) shl 16) or ((data[pos + 3].toInt() and 0xFF) shl 24)
            pos += 4
            return v
        }

        fun fixed64(): Long {
            need(8)
            var v = 0L
            for (i in 7 downTo 0) v = (v shl 8) or (data[pos + i].toLong() and 0xFF)
            pos += 8
            return v
        }

        fun bytes(): ByteArray {
            val length = varint().toInt()
            need(length)
            val out = data.copyOfRange(pos, pos + length)
            pos += length
            return out
        }

        fun string(): String = String(bytes(), Charsets.UTF_8)

        fun skip(wireType: Int) {
            when (wireType) {
                WIRE_VARINT -> varint()
                WIRE_FIXED64 -> fixed64()
                WIRE_LENGTH -> pos += varint().toInt()
                WIRE_FIXED32 -> fixed32()
                else -> throw java.io.IOException("unsupported wire type $wireType")
            }
        }

        private fun need(count: Int) {
            if (pos + count > data.size) throw java.io.EOFException("truncated message")
        }
    }
}
