package android.util

import java.util.Base64 as JBase64

/** Desktop-реализация android.util.Base64. */
object Base64 {
    const val DEFAULT = 0
    const val NO_PADDING = 1
    const val NO_WRAP = 2
    const val CRLF = 4
    const val URL_SAFE = 8
    const val NO_CLOSE = 16

    fun encode(input: ByteArray, flags: Int): ByteArray = JBase64.getEncoder().encode(input)

    fun encode(input: ByteArray, offset: Int, len: Int, flags: Int): ByteArray =
        JBase64.getEncoder().encode(input.copyOfRange(offset, offset + len))

    fun encodeToString(input: ByteArray, flags: Int): String = String(encode(input, flags))

    fun encodeToString(input: ByteArray, offset: Int, len: Int, flags: Int): String =
        String(encode(input, offset, len, flags))

    fun decode(str: String, flags: Int): ByteArray = decode(str.toByteArray(Charsets.UTF_8), flags)

    fun decode(input: ByteArray, flags: Int): ByteArray {
        val isUrlSafe = flags and URL_SAFE != 0
        var s = String(input, Charsets.US_ASCII).trim()
        if (flags and NO_WRAP == 0) s = s.replace("\r", "").replace("\n", "")
        // Терпимость к «чужим» алфавитам: пробуем оба варианта, как это делает Android
        return try {
            if (isUrlSafe) JBase64.getUrlDecoder().decode(s) else JBase64.getDecoder().decode(s)
        } catch (e: IllegalArgumentException) {
            try {
                if (isUrlSafe) JBase64.getDecoder().decode(s) else JBase64.getUrlDecoder().decode(s)
            } catch (e2: IllegalArgumentException) {
                throw IllegalArgumentException("bad base-64")
            }
        }
    }

    fun decode(input: ByteArray, offset: Int, len: Int, flags: Int): ByteArray = decode(input.copyOfRange(offset, offset + len), flags)
}
