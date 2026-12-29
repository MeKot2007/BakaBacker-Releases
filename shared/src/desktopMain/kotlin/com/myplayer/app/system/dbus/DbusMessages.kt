package com.myplayer.app.system.dbus

internal enum class DBusMessageType(val code: Int) { METHOD_CALL(1), METHOD_RETURN(2), ERROR(3), SIGNAL(4) }

/** Отправитель не ждёт ответа: сигналы и вызовы-уведомления. */
internal const val DBUS_FLAG_NO_REPLY_EXPECTED = 1

internal class DBusMessage(
    val type: DBusMessageType,
    val flags: Int = 0,
    val serial: Int = 0,
    val replySerial: Int = 0,
    val sender: String? = null,
    val destination: String? = null,
    val path: String? = null,
    val interfaceName: String? = null,
    val member: String? = null,
    val errorName: String? = null,
    val signature: String = "",
    val body: List<Any?> = emptyList()
) {
    /** Аргумент тела, приведённый к типу [T] (null, если аргумента нет или тип другой). */
    inline fun <reified T> argument(index: Int = 0): T? = body.getOrNull(index) as? T

    /** Текст ошибки (для сообщений типа ERROR). */
    fun errorText(): String? = if (type == DBusMessageType.ERROR) argument<String>(0) else null

    companion object {
        fun call(
            destination: String?,
            path: String,
            interfaceName: String,
            member: String,
            signature: String = "",
            body: List<Any?> = emptyList()
        ) = DBusMessage(
            type = DBusMessageType.METHOD_CALL, destination = destination, path = path,
            interfaceName = interfaceName, member = member, signature = signature, body = body
        )

        fun signal(path: String, interfaceName: String, member: String, signature: String = "", body: List<Any?> = emptyList()) =
            DBusMessage(
                type = DBusMessageType.SIGNAL, flags = DBUS_FLAG_NO_REPLY_EXPECTED, path = path,
                interfaceName = interfaceName, member = member, signature = signature, body = body
            )

        /** Успешный ответ на [request]. */
        fun returnOf(request: DBusMessage, signature: String = "", body: List<Any?> = emptyList()) = DBusMessage(
            type = DBusMessageType.METHOD_RETURN, replySerial = request.serial,
            destination = request.sender, signature = signature, body = body
        )

        /** Ответ-ошибка на [request]. */
        fun error(request: DBusMessage, name: String, message: String) = DBusMessage(
            type = DBusMessageType.ERROR, replySerial = request.serial,
            destination = request.sender, errorName = name, signature = "s", body = listOf(message)
        )
    }
}

/** Кодирование и разбор кадра сообщения: заголовок с полями и тело. */
internal object DBusMessages {
    private const val LITTLE_ENDIAN = 'l'.code
    private const val PROTOCOL_VERSION = 1

    private const val FIELD_PATH = 1
    private const val FIELD_INTERFACE = 2
    private const val FIELD_MEMBER = 3
    private const val FIELD_ERROR_NAME = 4
    private const val FIELD_REPLY_SERIAL = 5
    private const val FIELD_DESTINATION = 6
    private const val FIELD_SENDER = 7
    private const val FIELD_SIGNATURE = 8

    fun encode(message: DBusMessage): ByteArray {
        val body = DBusWriter()
        DBusMarshalling.writeAll(body, message.signature, message.body)
        val bodyBytes = body.toByteArray()
        val header = DBusWriter()
        with(header) {
            putByte(LITTLE_ENDIAN)
            putByte(message.type.code)
            putByte(message.flags)
            putByte(PROTOCOL_VERSION)
            putInt32(bodyBytes.size)
            putInt32(message.serial)
            val lengthAt = position
            putInt32(0)
            putField(FIELD_PATH, "o", message.path)
            putField(FIELD_INTERFACE, "s", message.interfaceName)
            putField(FIELD_MEMBER, "s", message.member)
            putField(FIELD_ERROR_NAME, "s", message.errorName)
            if (message.replySerial != 0) {
                align(8)
                putByte(FIELD_REPLY_SERIAL)
                DBusMarshalling.write(this, "v", 0, DBusVariant("u", message.replySerial))
            }
            putField(FIELD_DESTINATION, "s", message.destination)
            putField(FIELD_SIGNATURE, "g", message.signature.takeIf { it.isNotEmpty() })
            patchInt32(lengthAt, position - lengthAt - 4)
            align(8)
        }
        return header.toByteArray() + bodyBytes
    }

    fun decode(frame: ByteArray): DBusMessage {
        require(frame.size >= 16 && frame[0] == LITTLE_ENDIAN.toByte()) { "Поддержаны только little-endian сообщения D-Bus" }
        require(frame[3] == PROTOCOL_VERSION.toByte()) { "Неподдерживаемая версия протокола D-Bus: ${frame[3]}" }
        val type = DBusMessageType.entries.first { it.code == frame[1].toInt() }
        val flags = frame[2].toInt()
        val reader = DBusReader(frame, frame.size)
        reader.seek(4)
        reader.readInt32() // длина тела: тело уже целиком в кадре
        val serial = reader.readInt32()
        val headerLength = reader.readInt32()
        val headerEnd = reader.pos + headerLength
        var path: String? = null
        var interfaceName: String? = null
        var member: String? = null
        var errorName: String? = null
        var replySerial = 0
        var destination: String? = null
        var sender: String? = null
        var signature = ""
        while (reader.pos < headerEnd) {
            reader.align(8)
            val code = reader.readByte()
            val (field, _) = DBusMarshalling.read(reader, "v", 0)
            val value = (field as DBusVariant).value
            when (code) {
                FIELD_PATH -> path = value as? String
                FIELD_INTERFACE -> interfaceName = value as? String
                FIELD_MEMBER -> member = value as? String
                FIELD_ERROR_NAME -> errorName = value as? String
                FIELD_REPLY_SERIAL -> replySerial = (value as? Long)?.toInt() ?: 0
                FIELD_DESTINATION -> destination = value as? String
                FIELD_SENDER -> sender = value as? String
                FIELD_SIGNATURE -> signature = value as? String ?: ""
                // остальные поля (число дескрипторов) не используются
            }
        }
        reader.seek(headerEnd)
        reader.align(8)
        val body = if (signature.isEmpty()) emptyList() else DBusMarshalling.readAll(reader, signature)
        return DBusMessage(
            type, flags, serial, replySerial, sender, destination, path, interfaceName, member, errorName, signature, body
        )
    }

    /** Длина кадра сообщения, начинающегося в [offset] (нужно не меньше 16 прочитанных байт). */
    fun frameLength(frame: ByteArray, offset: Int): Int {
        require(frame[offset] == LITTLE_ENDIAN.toByte()) { "Поддержаны только little-endian сообщения D-Bus" }
        val bodyLength = littleEndianInt(frame, offset + 4)
        val headerLength = littleEndianInt(frame, offset + 12)
        return 16 + (headerLength + 7) / 8 * 8 + bodyLength
    }

    private fun littleEndianInt(frame: ByteArray, offset: Int): Int {
        var value = 0
        for (i in 0 until 4) value = value or ((frame[offset + i].toInt() and 0xFF) shl (8 * i))
        return value
    }

    private fun DBusWriter.putField(code: Int, signature: String, value: String?) {
        if (value == null) return
        align(8)
        putByte(code)
        DBusMarshalling.write(this, "v", 0, DBusVariant(signature, value))
    }
}
