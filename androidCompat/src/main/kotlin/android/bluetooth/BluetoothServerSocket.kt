package android.bluetooth

import java.io.Closeable
import java.io.IOException
import java.net.BindException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.UUID

/**
 * Desktop-реализация android.bluetooth.BluetoothServerSocket: слушающий TCP-порт службы
 * (`listenUsingRfcommWithServiceRecord`). [accept] возвращает подключившийся [BluetoothSocket].
 */
class BluetoothServerSocket internal constructor(
    private val adapterRef: BluetoothAdapter,
    private val uuid: UUID,
    private val server: ServerSocket
) : Closeable {
    @Volatile
    private var closed = false

    /** Ждёт подключение бесконечно; при закрытии сокета бросает [IOException]. */
    @Throws(IOException::class)
    fun accept(): BluetoothSocket = acceptInternal(0)

    /**
     * Ждёт подключение не дольше [timeout] мс; по истечении таймаута бросает [IOException].
     */
    @Throws(IOException::class)
    fun accept(timeout: Int): BluetoothSocket = acceptInternal(timeout)

    private fun acceptInternal(timeoutMs: Int): BluetoothSocket {
        if (closed) throw IOException("BluetoothServerSocket закрыт")
        val accepted = try {
            server.soTimeout = timeoutMs.coerceAtLeast(0)
            server.accept()
        } catch (e: SocketTimeoutException) {
            throw IOException("accept() не дождался подключения за $timeoutMs мс", e)
        } catch (e: SocketException) {
            throw IOException("BluetoothServerSocket закрыт во время accept()", e)
        }
        val host = accepted.inetAddress?.hostAddress ?: "unknown"
        val device = BluetoothDevice(BluetoothDevice.LAN_PREFIX + host, adapterRef)
        return BluetoothSocket(device, host, server.localPort, adapterRef, accepted)
    }

    /** Закрывает слушающий порт и снимает службу с регистрации в адаптере. */
    override fun close() {
        closed = true
        runCatching { server.close() }
        adapterRef.unregisterService(uuid, server)
    }

    override fun toString(): String = "BluetoothServerSocket(${server.localPort}, closed=$closed)"

    internal companion object Opener {
        /**
         * Открывает слушающий порт службы: сначала порт, вычисленный по UUID; если он занят
         * (несколько экземпляров приложения на одной машине) — эфемерный порт.
         */
        fun open(uuid: UUID, preferredPort: Int): ServerSocket = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(preferredPort))
            }
        } catch (e: BindException) {
            try {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(0))
                }
            } catch (inner: IOException) {
                throw IOException("Не удалось открыть порт службы (uuid=$uuid)", inner)
            }
        }
    }
}
