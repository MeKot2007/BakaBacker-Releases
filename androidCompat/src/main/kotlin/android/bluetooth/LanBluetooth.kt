package android.bluetooth

import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID

/**
 * Внутренние константы и утилиты LAN-эмуляции Bluetooth (UDP discovery + TCP) — общий
 * протокол для всех платформ этой эмуляции (Desktop ↔ Desktop, Desktop ↔ Android-приложение,
 * работающее в той же сети).
 *
 * Протокол discovery (UDP-датаграммы, текст UTF-8):
 *  - запрос:   `BAKA_BACKER_DUEL_DISCOVER <peerId отправителя>`;
 *  - анонс:    `BAKA_BACKER_DUEL_ANNOUNCE <urlEncode(имя)> <peerId отвечающего>`.
 * Имя кодируется URL-encoding, т.к. может содержать пробелы; уникальность пиров — по peerId.
 */
internal object LanBluetooth {
    /** UDP-порт responder'а discovery (слушает только первый экземпляр на машине). */
    const val DISCOVERY_PORT = 42617

    /** Нижняя граница диапазона TCP-портов служб RFCOMM-эмуляции. */
    const val SERVICE_PORT_BASE = 42618

    /** Размер диапазона TCP-портов служб (42618..44617). */
    const val SERVICE_PORT_RANGE = 2000

    /** Таймаут BluetoothSocket.connect() в миллисекундах. */
    const val CONNECT_TIMEOUT_MS = 10_000

    const val MSG_DISCOVER = "BAKA_BACKER_DUEL_DISCOVER"
    const val MSG_ANNOUNCE = "BAKA_BACKER_DUEL_ANNOUNCE"

    /**
     * TCP-порт службы по UUID: `42618 + (первые 4 байта SHA-256(uuid.toString()),
     * интерпретируемые как big-endian без знака) mod 2000`. Обе стороны вычисляют
     * порт одинаково из одного UUID, поэтому discovery не обязателен для подключения.
     */
    fun servicePort(uuid: UUID, servicePortBase: Int): Int {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(uuid.toString().toByteArray(Charsets.UTF_8))
        var head = 0L
        for (i in 0 until 4) head = (head shl 8) or (digest[i].toLong() and 0xFF)
        return servicePortBase + (head % SERVICE_PORT_RANGE.toLong()).toInt()
    }

    /** Кодирование имени для анонса (имя может содержать пробелы и не-ASCII). */
    fun encodeName(name: String): String = URLEncoder.encode(name, Charsets.UTF_8)

    /** Декодирование имени из анонса; при повреждении возвращает как есть. */
    fun decodeName(raw: String): String = runCatching { URLDecoder.decode(raw, Charsets.UTF_8) }.getOrDefault(raw)
}

/**
 * Внутренние настройки LAN-адаптера. По умолчанию — общепротокольные значения; тесты создают
 * адаптеры с другими портами и коротким окном discovery, чтобы работать только по loopback.
 */
internal class LanAdapterConfig(
    /** UDP-порт responder'а discovery. */
    val discoveryPort: Int = LanBluetooth.DISCOVERY_PORT,
    /** База диапазона TCP-портов служб. */
    val servicePortBase: Int = LanBluetooth.SERVICE_PORT_BASE,
    /** Окно активного discovery (мс). */
    val discoveryWindowMs: Long = 12_000,
    /** Интервал повторной рассылки DISCOVER (мс). */
    val discoverResendMs: Long = 1_000,
    /** Период ожидания датаграммы в receive (мс). */
    val receivePollMs: Int = 250,
    /** Рассылать DISCOVER на broadcast-адреса (255.255.255.255 и адреса интерфейсов). */
    val probeBroadcasts: Boolean = true,
    /** Посылать DISCOVER unicast на 127.0.0.1 (нужно только для loopback-тестов). */
    val probeLoopback: Boolean = false
)
