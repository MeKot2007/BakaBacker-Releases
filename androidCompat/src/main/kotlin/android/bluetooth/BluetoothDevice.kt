package android.bluetooth

import java.io.Serializable
import java.util.UUID

/**
 * Desktop-реализация android.bluetooth.BluetoothDevice.
 *
 * Устройство LAN-эмуляции — это удалённый (или локальный) экземпляр приложения Baka Backer:
 * `address` имеет вид `LAN:<host>` (host — IP-адрес или имя хоста), `name` — display name
 * пира, известный только после discovery (до этого — null, как на Android без кэша имён).
 *
 * Реализует [Serializable]: устройство кладётся в Intent через `putExtra(BluetoothDevice.EXTRA_DEVICE, device)`
 * и читается как `getParcelableExtra(EXTRA_DEVICE)` / `getParcelableExtra(EXTRA_DEVICE, BluetoothDevice::class.java)`.
 */
class BluetoothDevice internal constructor(
    internal val deviceAddress: String,
    @Transient internal val adapter: BluetoothAdapter? = null
) : Serializable {
    companion object {
        /** Broadcast при discovery: найден пир (extra [EXTRA_DEVICE] и [EXTRA_NAME]). */
        const val ACTION_FOUND = "android.bluetooth.device.action.ACTION_FOUND"

        /** Extra с [BluetoothDevice] в [ACTION_FOUND]. */
        const val EXTRA_DEVICE = "android.bluetooth.device.extra.DEVICE"

        /** Extra с именем устройства в [ACTION_FOUND]. */
        const val EXTRA_NAME = "android.bluetooth.device.extra.NAME"

        /** Extra с классом устройства (в LAN-эмуляции не заполняется). */
        const val EXTRA_CLASS = "android.bluetooth.device.extra.CLASS"

        /** Префикс адреса LAN-эмуляции. */
        const val LAN_PREFIX = "LAN:"

        /** `LAN:<host>` → host; иначе null. */
        fun parseLanHost(address: String?): String? {
            if (address == null || !address.startsWith(LAN_PREFIX)) return null
            val host = address.substring(LAN_PREFIX.length)
            if (host.isEmpty() || host.any { it.isWhitespace() }) return null
            return host
        }
    }

    /** Адрес устройства в формате `LAN:<host>`. */
    @get:JvmName("addressProp")
    val address: String
        get() = deviceAddress

    fun getAddress(): String = address

    /** Display name пира; null, пока имя неизвестно (не было discovery). */
    @get:JvmName("nameProp")
    var name: String? = null
        internal set

    fun getName(): String? = name

    /** Хост из адреса `LAN:<host>` или null, если адрес некорректный. */
    internal val lanHost: String?
        get() = parseLanHost(deviceAddress)

    /**
     * Создаёт сокет для подключения к службе пира. TCP-порт вычисляется из UUID
     * (см. [LanBluetooth.servicePort]) так же, как его вычисляет слушающий хост.
     * Соединение устанавливается в [BluetoothSocket.connect].
     */
    fun createRfcommSocketToServiceRecord(uuid: UUID): BluetoothSocket = createSocket(uuid)

    /** Небезопасный вариант — в LAN-эмуляции идентичен [createRfcommSocketToServiceRecord] (TCP без шифрования). */
    fun createInsecureRfcommSocketToServiceRecord(uuid: UUID): BluetoothSocket = createSocket(uuid)

    private fun createSocket(uuid: UUID): BluetoothSocket {
        val host = lanHost ?: throw IllegalArgumentException("Некорректный адрес устройства: $deviceAddress")
        val base = adapter?.config?.servicePortBase ?: LanBluetooth.SERVICE_PORT_BASE
        return BluetoothSocket(this, host, LanBluetooth.servicePort(uuid, base), adapter, accepted = null)
    }

    override fun equals(other: Any?): Boolean = other is BluetoothDevice && other.deviceAddress == deviceAddress

    override fun hashCode(): Int = deviceAddress.hashCode()

    override fun toString(): String = "BluetoothDevice $deviceAddress"
}
