package com.myplayer.app

import androidx.compose.runtime.*
import java.io.*
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

@Composable
internal expect fun zombieTransportPicker(session: ZombieCoopSession, profile: ZombiePlayerProfile): Boolean

/** A paired, point-to-point channel. Room membership is established by accepting the socket. */
internal class ZombieLocalLink(
    private val input: InputStream,
    private val output: OutputStream,
    private val socket: Closeable
) : OnlineRelayClient("") {
    var roundTripMs by mutableIntStateOf(-1)
        private set
    private val alive = AtomicBoolean(true)
    private class Frame(val data: String, val pong: Long? = null)
    private val queue = LinkedBlockingDeque<Frame>(32)
    private var latest: Frame? = null

    override fun isConnected() = alive.get()
    override fun lockRoom() {}
    override fun requestRoomList(game: String) {}
    override fun leaveRoom() = close()
    override fun connectAsync() {}
    override fun createRoom(game: String, playerName: String, maxPlayers: Int, isPublic: Boolean, authToken: String) {}
    override fun joinRoom(code: String, game: String, playerName: String, authToken: String) {}
    override fun sendPayload(to: String, dataLine: String) = enqueue(dataLine, false)
    override fun sendCoalescedPayload(to: String, key: String, payload: String) = enqueue(payload, true)

    @Synchronized private fun enqueue(data: String, replaceable: Boolean) {
        if (!alive.get()) return
        // Never allow an older queued position to overtake a shot, reward or match end.
        latest?.let { queue.remove(it) }
        val frame = Frame(data)
        latest = if (replaceable) frame else null
        if (!queue.offer(frame)) finish(true)
    }

    fun start(host: Boolean) {
        thread(isDaemon = true, name = "Arena-BT-send") {
            try {
                val out = DataOutputStream(BufferedOutputStream(output))
                var nextPing = 0L
                while (alive.get()) {
                    val frame = queue.take()
                    if (!alive.get()) break
                    if (frame.pong != null) {
                        out.writeInt(-2)
                        out.writeLong(frame.pong)
                    } else {
                        val bytes = frame.data.toByteArray()
                        val now = System.nanoTime()
                        if (nextPing == 0L || now - nextPing >= 0L) {
                            nextPing = now + 1_000_000_000L
                            out.writeInt(-1)
                            out.writeLong(now)
                        }
                        require(bytes.size in 1..131072)
                        out.writeInt(bytes.size)
                        out.write(bytes)
                    }
                    out.flush()
                }
            } catch (_: Exception) { finish(true) }
        }
        thread(isDaemon = true, name = "Arena-BT-read") {
            try {
                val src = DataInputStream(input)
                while (alive.get()) {
                    val n = src.readInt()
                    if (n == -1) {
                        // Keep reading while both writers are blocked on full radio buffers.
                        check(queue.offerFirst(Frame("", src.readLong())))
                        continue
                    }
                    if (n == -2) {
                        roundTripMs = ((System.nanoTime() - src.readLong()) / 1_000_000L).coerceIn(0L, 60000L).toInt()
                        continue
                    }
                    require(n in 1..131072)
                    val bytes = ByteArray(n)
                    src.readFully(bytes)
                    if (alive.get()) onMessage?.invoke(if (host) "guest" else "host", bytes.decodeToString())
                }
            } catch (_: Exception) { finish(true) }
        }
    }

    override fun close(sendLeave: Boolean) = finish(false)
    private fun finish(notify: Boolean) {
        if (!alive.compareAndSet(true, false)) return
        queue.clear()
        queue.offer(Frame(""))
        thread(isDaemon = true) { runCatching { socket.close() } }
        if (notify) onDisconnected?.invoke("Bluetooth отключён. Создайте комнату заново.")
    }
}
