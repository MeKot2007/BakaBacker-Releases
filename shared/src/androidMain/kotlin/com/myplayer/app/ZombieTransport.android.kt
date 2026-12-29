package com.myplayer.app

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.io.Closeable
import java.util.UUID

private val arenaId = UUID.fromString("5b66e6fe-4fdc-4c1b-8340-bcda35993e26")

// Close the pending listener/socket even when accept() or connect() is blocking.
private class Attempt {
    private var cancelled = false
    private var current: Closeable? = null
    @Synchronized fun hold(socket: Closeable) {
        if (cancelled) {
            socket.close()
            throw CancellationException()
        }
        current = socket
    }
    @Synchronized fun release() { current = null }
    @Synchronized fun cancel() {
        cancelled = true
        runCatching { current?.close() }
        current = null
    }
}

@SuppressLint("MissingPermission")
@Composable
internal actual fun zombieTransportPicker(session: ZombieCoopSession, profile: ZombiePlayerProfile): Boolean {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val adapter = remember { context.getSystemService(BluetoothManager::class.java)?.adapter }

    var devices by remember { mutableStateOf<List<BluetoothDevice>?>(null) }
    var status by remember { mutableStateOf("") }
    var attempt by remember { mutableStateOf<Attempt?>(null) }
    var pending by remember { mutableStateOf<BluetoothSocket?>(null) }
    val local = session.relay is ZombieLocalLink
    if (session.phase == ZombieCoopPhase.IN_LOBBY || session.phase == ZombieCoopPhase.IN_MATCH) return false
    if (session.browseOnline) return false
    fun cancel() {
        attempt?.cancel()
        attempt = null
        pending = null
        status = ""
    }
    DisposableEffect(session) { onDispose { cancel() } }
    fun refresh() {
        status = ""
        devices = runCatching {
            when {
                adapter == null -> { status = "Bluetooth недоступен"; null }
                !adapter.isEnabled -> { status = "Включите Bluetooth в настройках"; null }
                else -> adapter.bondedDevices.toList()
            }
        }.getOrElse { status = "Нет доступа к Bluetooth"; null }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) refresh() else status = "Разрешите подключение к устройствам поблизости"
    }
    fun enter(socket: BluetoothSocket, host: Boolean) {
        try {
            val link = ZombieLocalLink(socket.inputStream, socket.outputStream, socket)
            attempt?.release()
            attempt = null
            pending = null
            session.useLocalLink(link, host, profile)
        } catch (_: Exception) {
            cancel()
            status = "Не удалось открыть канал Bluetooth"
        }
    }
    fun begin(device: BluetoothDevice?) {
        val radio = adapter ?: return
        val op = Attempt()
        attempt = op
        status = if (device == null) "Ожидаем второго игрока…" else "Подключаемся…"
        scope.launch {
            try {
                val socket = withContext(Dispatchers.IO) {
                    if (device == null) {
                        radio.listenUsingRfcommWithServiceRecord("Baka Backer", arenaId).use {
                            op.hold(it)
                            it.accept().also { peer -> op.hold(peer) }
                        }
                    } else {
                        device.createRfcommSocketToServiceRecord(arenaId).also {
                            op.hold(it)
                            it.connect()
                            // Host confirms the peer before the guest enters the lobby.
                            check(it.inputStream.read() == 0x42)
                        }
                    }
                }
                if (attempt !== op) return@launch
                if (device == null) {
                    pending = socket
                    status = "Принять игрока " + (socket.remoteDevice.name ?: "Bluetooth") + "?"
                } else enter(socket, false)
            } catch (_: Exception) {
                if (attempt === op) {
                    cancel()
                    status = "Соединение прервано. Проверьте сопряжение и повторите."
                }
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Кооператив", color = Color.White, style = MaterialTheme.typography.titleLarge)
        if (attempt == null) {
            Row {
                Button(onClick = { session.disconnect(); session.browseOnline = true }) { Text("Онлайн") }
                Spacer(Modifier.width(10.dp))
                Button(onClick = {
                    if (Build.VERSION.SDK_INT >= 31 &&
                        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                        permission.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    else refresh()
                }) { Text(if (devices == null) "Bluetooth · 2 игрока" else "Обновить список") }
            }
            Text("Сопрягите телефоны в настройках Bluetooth. На одном создайте комнату, на другом выберите телефон хоста.", color = Color.LightGray)
            TextButton(onClick = {
                runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                    .onFailure { status = "Откройте настройки Bluetooth вручную" }
            }) { Text("Настройки Bluetooth") }
            devices?.let { peers ->
                Button(onClick = { begin(null) }) { Text("Создать комнату") }
                for (peer in peers) {
                    Button(onClick = { begin(peer) }) {
                        Text("Подключиться · " + (runCatching { peer.name }.getOrNull() ?: "Телефон") + " · " + peer.address.takeLast(5))
                    }
                }
            }
        } else {
            pending?.let { socket -> Button(onClick = {
                pending = null
                val op = attempt
                status = "Подключаемся…"
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { socket.outputStream.write(0x42) }
                        if (attempt === op) enter(socket, true)
                    } catch (_: Exception) {
                        if (attempt === op) { cancel(); status = "Гость отключился" }
                    }
                }
            }) { Text("Принять") } }
            TextButton(onClick = { cancel() }) { Text("Отмена") }
        }
        Text(status.ifEmpty { if (local) session.errorText.orEmpty() else "" }, color = Color.White)
    }
    return true
}
