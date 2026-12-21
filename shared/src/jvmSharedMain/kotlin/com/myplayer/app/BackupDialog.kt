package com.myplayer.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/** Пункт меню настроек: резервная копия профиля без сервера. */
@Composable
internal fun BackupEntry() {
    var open by remember { mutableStateOf(false) }
    SettingsRow(
        icon = Icons.Rounded.Backup,
        title = "Резервная копия",
        subtitle = "Профиль в одном файле — без сервера",
        onClick = { open = true }
    )
    if (open) BackupDialog(onDismiss = { open = false })
}

/**
 * Резервная копия профиля (см. [CloudBackup]): сохранить в файл и открыть файл с другого
 * устройства. Работает без аккаунта и без сети.
 */
@Composable
internal fun BackupDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = CloudBackup.build(context).toString(2).toByteArray(Charsets.UTF_8)
                    val out = context.contentResolver.openOutputStream(uri) ?: error("Не удалось открыть файл для записи")
                    out.use { it.write(bytes) }
                }
            }
            message = result.fold(
                { "Резервная копия сохранена. Перенесите файл на другое устройство и откройте его там." },
                ::describe
            )
            busy = false
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                        ?: error("Не удалось открыть файл")
                    CloudBackup.mergeIntoApp(context, JSONObject(text))
                }
            }
            message = result.fold({ it.summary() }, ::describe)
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        confirmButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Закрыть") } },
        title = { Text("Резервная копия") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Карты, монеты, плейлисты, рекорды и лайки — в одном файле. Работает без сервера: " +
                        "сохраните на телефоне и откройте на компьютере или наоборот. " +
                        "При открытии всё объединяется с текущим профилем, ничего не стирается.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedButton(
                    onClick = { export.launch(CloudBackup.suggestedFileName()) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Сохранить в файл…")
                }
                OutlinedButton(
                    onClick = { import.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Открыть копию…")
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
            }
        }
    )
}

/** Текст ошибки для игрока: что не так с файлом, без стека и имён классов. */
private fun describe(e: Throwable): String = when (e) {
    is IllegalArgumentException -> e.message ?: "Файл не подошёл"
    is JSONException -> "Файл повреждён: это не JSON"
    else -> "Не удалось прочитать файл"
}
