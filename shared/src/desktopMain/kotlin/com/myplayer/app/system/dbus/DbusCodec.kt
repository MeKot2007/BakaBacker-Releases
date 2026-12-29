package com.myplayer.app.system.dbus

/**
 * Минимальный клиент шины D-Bus (нужен только MPRIS): без сторонних библиотек, через
 * Unix-сокет шины пользователя. Поддержано ровно то, что нужно плееру: вызовы методов,
 * сигналы, обработка входящих вызовов и кодирование всех типов, кроме дескрипторов файлов.
 */

/** Значение варианта: сигнатура и само значение. */
internal data class DBusVariant(val signature: String, val value: Any?)

/** Массив: элементы кодируются по [elementSignature]. */
internal data class DBusArray(val elementSignature: String, val items: List<Any?>) {
    companion object {
        fun ofStrings(items: List<String>) = DBusArray("s", items)
    }
}

/** Структура (кортеж). */
internal data class DBusStruct(val items: List<Any?>)

/** Запись словаря. */
internal data class DBusDictEntry(val key: Any?, val value: Any?)

/** Ошибка, вернувшаяся на вызов метода. */
internal class DBusException(val errorName: String, message: String) : RuntimeException("$errorName: $message")

/** Выравнивание типа. */
internal fun dbusAlignment(type: Char): Int = when (type) {
    'y', 'g', 'v' -> 1
    'n', 'q' -> 2
    'b', 'i', 'u', 's', 'o', 'a' -> 4
    'x', 'd', '(', ')', '{', '}' -> 8
    else -> throw IllegalArgumentException("Неизвестный тип D-Bus: '$type'")
}

/** Длина полного типа, начинающегося с позиции [pos] сигнатуры (у простого типа — 1). */
internal fun dbusTypeLength(signature: String, pos: Int): Int {
    require(pos in signature.indices) { "Сигнатура '$signature' оборвана на позиции $pos" }
    return when (signature[pos]) {
        'a' -> 1 + dbusTypeLength(signature, pos + 1)
        '(', '{' -> {
            val close = if (signature[pos] == '(') ')' else '}'
            var depth = 0
            var index = pos
            do {
                val current = signature[index]
                if (current == signature[pos]) depth++
                else if (current == close) depth--
                index++
            } while (depth > 0 && index < signature.length)
            require(depth == 0) { "Сигнатура '$signature' не закрыта" }
            index - pos
        }
        else -> 1
    }
}

/** Побайтовая запись сообщения D-Bus (little-endian) с выравниванием по позиции в сообщении. */
internal class DBusWriter {
    private var data = ByteArray(512)
    private var size = 0

    /** Сколько байт записано. */
    val position: Int get() = size

    fun align(alignment: Int) {
        while (size % alignment != 0) putByte(0)
    }

    fun putByte(value: Int) {
        ensure(1)
        data[size++] = value.toByte()
    }

    fun putInt16(value: Int) {
        align(2)
        ensure(2)
        data[size] = value.toByte()
        data[size + 1] = (value ushr 8).toByte()
        size += 2
    }

    fun putInt32(value: Int) {
        align(4)
        ensure(4)
        for (i in 0 until 4) data[size + i] = (value ushr (8 * i)).toByte()
        size += 4
    }

    fun putInt64(value: Long) {
        align(8)
        ensure(8)
        for (i in 0 until 8) data[size + i] = (value ushr (8 * i)).toByte()
        size += 8
    }

    fun putDouble(value: Double) = putInt64(value.toBits())

    fun putString(value: String) {
        val bytes = value.encodeToByteArray()
        putInt32(bytes.size)
        putRaw(bytes, 0, bytes.size)
        putByte(0)
    }

    fun putSignature(value: String) {
        require(value.length in 1..255) { "Сигнатура '$value' должна быть длиной 1..255" }
        putByte(value.length)
        putRaw(ascii(value), 0, value.length)
        putByte(0)
    }

    fun putRaw(bytes: ByteArray, offset: Int, length: Int) {
        ensure(length)
        System.arraycopy(bytes, offset, data, size, length)
        size += length
    }

    /** Вписывает 32-битное значение по адресу [at] (на месте заглушки `putInt32(0)`). */
    fun patchInt32(at: Int, value: Int) {
        for (i in 0 until 4) data[at + i] = (value ushr (8 * i)).toByte()
    }

    fun toByteArray(): ByteArray = data.copyOf(size)

    private fun ensure(count: Int) {
        if (size + count > data.size) data = data.copyOf(maxOf(data.size * 2, size + count))
    }
}

/** Читатель из буфера одного сообщения: выравнивание считается от начала сообщения. */
internal class DBusReader(private val data: ByteArray, val limit: Int, private var position: Int = 0) {
    /** Текущая позиция. */
    val pos: Int get() = position

    fun seek(at: Int) {
        position = at
    }

    fun align(alignment: Int) {
        while (position % alignment != 0) {
            check(position < limit) { "Сообщение D-Bus оборвано" }
            position++
        }
    }

    fun readByte(): Int {
        check(position < limit) { "Сообщение D-Bus оборвано" }
        return data[position++].toInt() and 0xFF
    }

    fun readInt16(): Int = readByte() or (readByte() shl 8)

    fun readInt32(): Int {
        align(4)
        var value = 0
        for (i in 0 until 4) value = value or (readByte() shl (8 * i))
        return value
    }

    fun readInt64(): Long {
        align(8)
        var value = 0L
        for (i in 0 until 8) value = value or (readByte().toLong() shl (8 * i))
        return value
    }

    fun readDouble(): Double = Double.fromBits(readInt64())

    fun readString(): String {
        val length = readInt32()
        val bytes = readRaw(length)
        check(readByte() == 0) { "Строка D-Bus не закрыта нулём" }
        return bytes.decodeToString()
    }

    fun readSignature(): String {
        val length = readByte()
        val bytes = readRaw(length)
        check(readByte() == 0) { "Сигнатура D-Bus не закрыта нулём" }
        return bytes.decodeToString()
    }

    fun readRaw(count: Int): ByteArray {
        check(count >= 0 && position + count <= limit) { "Сообщение D-Bus оборвано" }
        val bytes = data.copyOfRange(position, position + count)
        position += count
        return bytes
    }
}

/** Кодирование и разбор тела сообщения по сигнатуре. */
internal object DBusMarshalling {
    fun write(writer: DBusWriter, signature: String, pos: Int, value: Any?): Int {
        val type = signature[pos]
        when (type) {
            'y' -> writer.putByte(number(value).toInt())
            'b' -> writer.putInt32(if (value == true) 1 else 0)
            'n', 'q' -> writer.putInt16(number(value).toInt())
            'i', 'u' -> writer.putInt32(number(value).toInt())
            'x' -> writer.putInt64(number(value).toLong())
            'd' -> writer.putDouble(number(value).toDouble())
            's', 'o' -> writer.putString(value as? String ?: "")
            'g' -> writer.putSignature(value as? String ?: "")
            'v' -> {
                val variant = value as? DBusVariant ?: DBusVariant("s", value?.toString() ?: "")
                writer.putSignature(variant.signature)
                write(writer, variant.signature, 0, variant.value)
                return pos + 1
            }
            'a' -> return writeArray(writer, signature, pos, value)
            '(' -> {
                writer.align(8)
                val close = pos + dbusTypeLength(signature, pos) - 1
                val items = when (value) {
                    is DBusStruct -> value.items
                    is List<*> -> value
                    else -> throw IllegalArgumentException("Для структуры нужен DBusStruct, получено $value")
                }
                var field = pos + 1
                var index = 0
                while (field < close) {
                    write(writer, signature, field, items.getOrNull(index++))
                    field += dbusTypeLength(signature, field)
                }
                return close + 1
            }
            '{' -> {
                writer.align(8)
                val entry = value as? DBusDictEntry ?: throw IllegalArgumentException("Для записи словаря нужен DBusDictEntry, получено $value")
                val keyLength = dbusTypeLength(signature, pos + 1)
                write(writer, signature, pos + 1, entry.key)
                write(writer, signature, pos + 1 + keyLength, entry.value)
                return pos + dbusTypeLength(signature, pos)
            }
            else -> throw IllegalArgumentException("Тип D-Bus не поддерживается: '$type'")
        }
        return pos + 1
    }

    /** Кодирует все значения тела подряд по общей сигнатуре. */
    fun writeAll(writer: DBusWriter, signature: String, body: List<Any?>) {
        require(signatureLength(signature) == body.size) { "Сигнатура '$signature' не соответствует числу аргументов ${body.size}" }
        var pos = 0
        for (value in body) pos = write(writer, signature, pos, value)
    }

    fun read(reader: DBusReader, signature: String, pos: Int): Pair<Any?, Int> {
        val type = signature[pos]
        val value: Any? = when (type) {
            'y' -> reader.readByte()
            'b' -> reader.readInt32() != 0
            'n' -> { reader.align(2); reader.readInt16().toShort() }
            'q' -> { reader.align(2); reader.readInt16() }
            'i' -> reader.readInt32()
            'u' -> reader.readInt32().toLong() and 0xFFFFFFFFL
            'x' -> reader.readInt64()
            'd' -> reader.readDouble()
            's', 'o' -> reader.readString()
            'g' -> reader.readSignature()
            'v' -> {
                val inner = reader.readSignature()
                val (innerValue, _) = read(reader, inner, 0)
                DBusVariant(inner, innerValue)
            }
            'a' -> return readArray(reader, signature, pos)
            '(' -> {
                reader.align(8)
                val close = pos + dbusTypeLength(signature, pos) - 1
                val items = ArrayList<Any?>()
                var field = pos + 1
                while (field < close) {
                    val (item, next) = read(reader, signature, field)
                    items += item
                    field = next
                }
                // позиция переходит за закрывающую скобку, а не на следующий символ сигнатуры
                return DBusStruct(items) to close + 1
            }
            '{' -> {
                reader.align(8)
                val keyLength = dbusTypeLength(signature, pos + 1)
                val (key, afterKey) = read(reader, signature, pos + 1)
                val (entryValue, afterValue) = read(reader, signature, afterKey)
                check(signature[afterValue] == '}') { "Запись словаря не закрыта" }
                return DBusDictEntry(key, entryValue) to afterValue + 1
            }
            else -> throw IllegalArgumentException("Тип D-Bus не поддерживается: '$type'")
        }
        return value to pos + 1
    }

    /** Читает все значения тела подряд; пустая сигнатура даёт пустой список. */
    fun readAll(reader: DBusReader, signature: String): List<Any?> {
        val body = ArrayList<Any?>()
        var pos = 0
        while (pos < signature.length) {
            val (value, next) = read(reader, signature, pos)
            body += value
            pos = next
        }
        return body
    }

    /** Число полных типов в сигнатуре (число аргументов тела). */
    fun signatureLength(signature: String): Int {
        var count = 0
        var pos = 0
        while (pos < signature.length) {
            pos += dbusTypeLength(signature, pos)
            count++
        }
        return count
    }

    private fun writeArray(writer: DBusWriter, signature: String, pos: Int, value: Any?): Int {
        val elementEnd = pos + 1 + dbusTypeLength(signature, pos + 1)
        val elementSignature = signature.substring(pos + 1, elementEnd)
        writer.align(4)
        val lengthAt = writer.position
        writer.putInt32(0)
        writer.align(dbusAlignment(elementSignature[0]))
        val start = writer.position
        when {
            value is ByteArray && elementSignature == "y" -> value.forEach { writer.putByte(it.toInt()) }
            value is Map<*, *> -> {
                require(elementSignature[0] == '{') { "Словарь Kotlin соответствует только a{…}, получено a$elementSignature" }
                for ((key, entry) in value) {
                    writer.align(8)
                    write(writer, elementSignature, 1, key)
                    write(writer, elementSignature, 1 + dbusTypeLength(elementSignature, 1), entry)
                }
            }
            else -> {
                val items = when (value) {
                    is DBusArray -> value.items.also { require(value.elementSignature == elementSignature) { "Массив ${value.elementSignature} не подходит для a$elementSignature" } }
                    is Iterable<*> -> value.toList()
                    else -> throw IllegalArgumentException("Для массива нужен список, получено $value")
                }
                for (item in items) write(writer, elementSignature, 0, item)
            }
        }
        writer.patchInt32(lengthAt, writer.position - start)
        return elementEnd
    }

    private fun readArray(reader: DBusReader, signature: String, pos: Int): Pair<DBusArray, Int> {
        val elementEnd = pos + 1 + dbusTypeLength(signature, pos + 1)
        val elementSignature = signature.substring(pos + 1, elementEnd)
        val length = reader.readInt32()
        check(length >= 0) { "Отрицательная длина массива D-Bus" }
        reader.align(dbusAlignment(elementSignature[0]))
        check(reader.pos + length <= reader.limit) { "Длина массива D-Bus выходит за сообщение" }
        val end = reader.pos + length
        if (elementSignature == "y") {
            val bytes = reader.readRaw(length)
            return DBusArray("y", bytes.map { it.toInt() and 0xFF }) to elementEnd
        }
        val items = ArrayList<Any?>()
        while (reader.pos < end) {
            val (item, _) = read(reader, elementSignature, 0)
            items += item
        }
        check(reader.pos == end) { "Элементы массива D-Bus вышли за его длину" }
        return DBusArray(elementSignature, items) to elementEnd
    }

    private fun number(value: Any?): Number = value as? Number
        ?: throw IllegalArgumentException("Ожидалось число, получено $value")
}

/** ASCII-байты (сигнатуры и адреса). */
private fun ascii(value: String): ByteArray = ByteArray(value.length) { value[it].code.toByte() }
