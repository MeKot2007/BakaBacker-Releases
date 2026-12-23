package com.myplayer.app.system

import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.myplayer.app.AppCommand
import com.myplayer.app.AppCommands
import com.myplayer.app.AppHiFiEngine
import com.myplayer.app.AppearanceSettings
import com.myplayer.app.AppTheme
import com.myplayer.app.BakaAccountDialog
import com.myplayer.app.GlobalLeaderboardManager
import com.myplayer.app.HiFiEngineStateStore
import com.myplayer.app.OnboardingSectionHeader
import com.myplayer.app.SettingsRow
import com.myplayer.app.ThemeStorage
import com.myplayer.app.library.DesktopLibrary
import kotlinx.coroutines.launch

/**
 * Первый запуск на Desktop: вместо разрешений Android — настройка плеера. Здесь выбираются
 * папки с музыкой, тема, устройство вывода и, по желанию, аккаунт.
 */
@Composable
internal fun DesktopOnboardingStep() {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth()) {
            OnboardingSectionHeader("Папки с музыкой")
            Text(
                "Где искать треки на этом компьютере. Папку можно добавить или убрать в любой момент в настройках.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            MusicFoldersList()

            Spacer(Modifier.height(18.dp))
            OnboardingSectionHeader("Оформление")
            Text(
                "Тему можно сменить позже — там же есть темы, которые открываются карточками.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            ThemeChoice()

            Spacer(Modifier.height(18.dp))
            OnboardingSectionHeader("Устройство вывода")
            Spacer(Modifier.height(4.dp))
            OutputDeviceChoice()

            Spacer(Modifier.height(18.dp))
            OnboardingSectionHeader("Аккаунт")
            Spacer(Modifier.height(4.dp))
            AccountEntry()
        }
    }
}

/** Пункт меню настроек и окно со списком папок. */
@Composable
internal fun MusicFoldersEntry() {
    var open by remember { mutableStateOf(false) }
    SettingsRow(
        icon = Icons.Rounded.LibraryMusic,
        title = "Папки с музыкой",
        subtitle = "Где плеер ищет треки на этом компьютере",
        onClick = { open = true }
    )
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Готово") } },
            title = { Text("Папки с музыкой") },
            text = { MusicFoldersList() }
        )
    }
}

/**
 * Папки библиотеки: добавить — через системный диалог выбора каталога, убрать — крестиком.
 * Если убрать все, останется системная папка «Музыка» — библиотека не бывает без папок.
 */
@Composable
internal fun MusicFoldersList() {
    val context = LocalContext.current
    val library = DesktopLibrary.library
    var folders by remember { mutableStateOf(library.folders()) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val picked = uri?.let { runCatching { DocumentsContract.fileFor(it) }.getOrNull() }
        if (picked != null && picked.isDirectory) {
            library.setFolders(folders.map { it.absolutePath } + picked.absolutePath)
            folders = library.folders()
            AppCommands.send(AppCommand.ReloadLibrary)
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        folders.forEach { folder ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    folder.absolutePath,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    library.setFolders(folders.map { it.absolutePath } - folder.absolutePath)
                    folders = library.folders()
                    AppCommands.send(AppCommand.ReloadLibrary)
                }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Убрать папку", modifier = Modifier.size(18.dp))
                }
            }
        }
        OutlinedButton(onClick = { picker.launch(null) }) {
            Icon(Icons.Rounded.Folder, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Добавить папку…")
        }
    }
}

/** Базовые темы; остальные открываются карточками и в первый запуск недоступны. */
@Composable
private fun ThemeChoice() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appearance by ThemeStorage.getAppearanceFlow(context).collectAsState(initial = AppearanceSettings())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (theme in listOf(AppTheme.DARK, AppTheme.LIGHT, AppTheme.SEPIA)) {
            FilterChip(
                selected = appearance?.appTheme == theme,
                onClick = { scope.launch { ThemeStorage.saveTheme(context, theme) } },
                label = { Text(theme.title) }
            )
        }
    }
}

/** Устройство вывода: «Авто» отдаёт приоритет ЦАПу, иначе выбирается конкретное устройство. */
@Composable
private fun OutputDeviceChoice() {
    val context = LocalContext.current
    val hifi by HiFiEngineStateStore.state.collectAsState()
    val devices = hifi.outputDevices
    if (devices.isEmpty()) {
        Text(
            "Устройства появятся в настройках после первого запуска плеера.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = hifi.pinnedDeviceId == null,
            onClick = { AppHiFiEngine.selectPinnedDevice(context, null) },
            label = { Text("Авто (приоритет ЦАП)") }
        )
        devices.forEach { device ->
            FilterChip(
                selected = hifi.pinnedDeviceId == device.id,
                onClick = { AppHiFiEngine.selectPinnedDevice(context, device.id) },
                label = { Text(device.name) }
            )
        }
    }
}

/** Вход по желанию: без аккаунта плеер работает целиком, аккаунт нужен для рейтинга и чата. */
@Composable
private fun AccountEntry() {
    var showLogin by remember { mutableStateOf(false) }
    val auth = GlobalLeaderboardManager.authState
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (auth.isLoggedIn) "Вы вошли как ${auth.username}" else "Нужен только для рейтинга, чата и мессенджера.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        if (!auth.isLoggedIn) {
            OutlinedButton(onClick = { showLogin = true }) { Text("Войти в аккаунт") }
        }
    }
    if (showLogin) {
        BakaAccountDialog(allowFullManagement = false, onDismiss = { showLogin = false })
    }
}
