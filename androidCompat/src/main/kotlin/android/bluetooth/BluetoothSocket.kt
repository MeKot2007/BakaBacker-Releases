package android.bluetooth

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Desktop-реализация android.bluetooth.BluetoothSocket: подключённый TCP-сокет к службе пира.
 *
 * Сторона гостя: [BluetoothDevice.createRfcommSocketToServiceRecord] создаёт неподключённый
 * сокет, [connect] устанавливает TCP-соединение (таймаут [LanBluetooth.CONNECT_TIMEOUT_MS]).
 * Сторона хоста: [BluetoothServerSocket.accept] возвращает уже подключённый сокет.
 * Потоки — обычные TCP-потоки (`getInputStream`/`getOutputStream`).
 */
class BluetoothSocket internal constructor(
    internal val deviceRef: BluetoothDevice,
    /** Хост и порт удалённой службы (для диагностики и toString). */
    internal val host: String,
    internal val port: Int,
    private val adapter: BluetoothAdapter?,
    /** Подключённый java-сокет; у клиента не null только после [connect]. */
    @Volatile private var accepted: Socket?
) : Closeable {
    /** Устройство второй стороны соединения. */
    @get:JvmName("remoteDeviceProp")
    val remoteDevice: BluetoothDevice
        get() = deviceRef

    fun getRemoteDevice(): BluetoothDevice = remoteDevice

    /** true, пока TCP-соединение открыто. */
    @get:JvmName("isConnectedProp")
    val isConnected: Boolean
        get() = accepted?.isClosed == false

    fun isConnected(): Boolean = isConnected

    /** Устанавливает TCP-соединение; блокирует до результата, при неудаче бросает [IOException]. */
    @Throws(IOException::class)
    fun connect() {
        if (accepted != null) throw IOException("BluetoothSocket уже подключён (или уже был подключён)")
        if (adapter != null && adapter.state != BluetoothAdapter.STATE_ON) {
            throw IOException("Bluetooth выключен")
        }
        val socket = Socket()
        try {
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(host, port), LanBluetooth.CONNECT_TIMEOUT_MS)
        } catch (e: IOException) {
            runCatching { socket.close() }
            throw IOException("Не удалось подключиться к $host:$port", e)
        }
        accepted = socket
    }

    /** Входной поток удалённой стороны (только после подключения). */
    @get:JvmName("inputStreamProp")
    val inputStream: InputStream
        get() = connectedSocket().getInputStream()

    fun getInputStream(): InputStream = inputStream

    /** Выходной поток к удалённой стороне (только после подключения). */
    @get:JvmName("outputStreamProp")
    val outputStream: OutputStream
        get() = connectedSocket().getOutputStream()

    fun getOutputStream(): OutputStream = outputStream

    /** Закрывает соединение; идемпотентно. */
    override fun close() {
        val socket = accepted
        accepted = null
        runCatching { socket?.close() }
    }

    private fun connectedSocket(): Socket =
        accepted?.takeIf { !it.isClosed } ?: throw IOException("BluetoothSocket не подключён")

    override fun toString(): String = "BluetoothSocket($host:$port, connected=$isConnected)"
}
