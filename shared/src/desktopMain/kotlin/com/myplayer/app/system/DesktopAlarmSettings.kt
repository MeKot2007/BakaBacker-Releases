package com.myplayer.app.system

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.myplayer.app.compat.AndroidCompatEnv



/**
 * Карточка «Работа на этом компьютере» в диалоге будильника (вместо разрешений Android):
 * автозапуск с системой, сворачивание в трей и подсказка, что нужно, чтобы будильник звонил.
 */
@Composable
internal fun DesktopAlarmSettings(context: Context) {
    var refresh by remember { mutableIntStateOf(0) }
    val appPathKnown = remember(refresh) { DesktopAutostart.appPath() != null }
    val autostart = remember(refresh) { DesktopAutostart.isEnabled(context) }
    val closeToTray = remember(refresh) { DesktopSettings.closeToTray(context) }
    val wakeTimer = remember(refresh) { DesktopWakeTimer.available() }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Computer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Работа на этом компьютере",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            SwitchRow(
                title = "Запускать вместе с системой",
                note = if (appPathKnown) "Будильник прозвенит и после перезагрузки" else "Доступно для установленного приложения",
                checked = autostart,
                enabled = appPathKnown && DesktopAutostart.systemChangesAllowed
            ) { enabled ->
                if (DesktopAutostart.setEnabled(context, enabled)) refresh++
            }
            SwitchRow(
                title = "Свёрнуто в трей при закрытии",
                note = "Крестик окна не останавливает будильник",
                checked = closeToTray,
                enabled = true
            ) { enabled ->
                DesktopSettings.setCloseToTray(context, enabled)
                refresh++
            }

            Text(
                text = when {
                    !AndroidCompatEnv.isWindows && wakeTimer ->
                        "Будильник звонит, пока запущен BakaBacker. Таймер systemd разбудит компьютер к срабатыванию."
                    else ->
                        "Будильник звонит, пока запущен BakaBacker (даже свёрнутый в трей). Спящему компьютеру нужен таймер systemd."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    note: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}
