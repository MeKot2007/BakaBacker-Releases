package com.myplayer.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myplayer.app.system.DesktopShell
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import java.net.BindException
import java.net.URI

/**
 * Официальный вход в Spotify на Desktop через OAuth 2.0 PKCE и локальный loopback-порт.
 */
@Composable
internal actual fun PlatformSpotifyAuthDialog(
    state: SpotifyAccountState,
    onStartOAuth: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val browser = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val spGreen = Color(0xFF1DB954)
    val builtInClientId = remember { spotifyBuildClientId() }
    var clientIdInput by remember(state.configuredClientId) {
        mutableStateOf(state.configuredClientId.ifBlank { builtInClientId })
    }
    var waiting by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val effectiveClientId = clientIdInput.trim()
    val busy = waiting || state.isLoadingAuth
    val canStart = !busy && effectiveClientId.matches(Regex("[a-zA-Z0-9_-]{16,128}"))

    LaunchedEffect(state.isLoggedIn) {
        if (state.isLoggedIn) onDismiss()
    }

    fun startPkceLogin() {
        if (!canStart) return
        localError = null
        waiting = true
        scope.launch {
            try {
                val (verifier, challenge, stateToken) = SpotifyApi.generatePkcePair()
                val code = awaitLoginCode(URI(SPOTIFY_DESKTOP_REDIRECT), stateToken) {
                    browser.openUri(SpotifyApi.buildAuthorizeUrl(effectiveClientId, challenge, stateToken, SPOTIFY_DESKTOP_REDIRECT))
                }
                DesktopShell.showMainWindow()
                SpotifyManager.finishAuthorization(
                    ctx = context.applicationContext,
                    clientId = effectiveClientId,
                    code = code,
                    verifier = verifier,
                    redirect = SPOTIFY_DESKTOP_REDIRECT
                )
            } catch (_: TimeoutCancellationException) {
                localError = "Время ожидания истекло. Попробуйте ещё раз."
            } catch (e: CancellationException) {
                throw e
            } catch (_: BindException) {
                localError = "Порт входа занят. Закройте другую попытку входа и повторите."
            } catch (_: LoginCancelled) {
                localError = "Вход отменён в браузере."
            } catch (_: Exception) {
                localError = "Не удалось завершить вход. Проверьте браузер и подключение к сети."
            } finally {
                waiting = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Key, null, tint = spGreen)
                Spacer(Modifier.width(8.dp))
                Text("Вход в Spotify")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = when {
                        waiting -> "Подтвердите вход в Spotify в браузере. Плеер вернётся автоматически."
                        state.isLoadingAuth -> "Проверяем профиль Spotify…"
                        builtInClientId.isNotBlank() ->
                            "Официальный вход через OAuth 2.0 PKCE. После подтверждения в браузере плеер подключит аккаунт автоматически."
                        else ->
                            "Официальный вход через OAuth 2.0 PKCE. Укажите Client ID из Spotify Developer Dashboard и добавьте Redirect URI ниже в настройках приложения."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (builtInClientId.isBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Redirect URI",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = SPOTIFY_DESKTOP_REDIRECT,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = spGreen
                                )
                            }
                            IconButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Spotify Redirect URI", SPOTIFY_DESKTOP_REDIRECT))
                                    Toast.makeText(context, "Redirect URI скопирован", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Скопировать", modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    OutlinedTextField(
                        value = clientIdInput,
                        onValueChange = {
                            clientIdInput = it
                            localError = null
                        },
                        label = { Text("Spotify Client ID") },
                        placeholder = { Text("32 символа из Developer Dashboard") },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = spGreen)
                }

                val err = localError ?: state.authError
                if (!busy && !err.isNullOrBlank()) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = ::startPkceLogin,
                enabled = canStart,
                colors = ButtonDefaults.buttonColors(containerColor = spGreen, contentColor = Color(0xFF07160C))
            ) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF07160C))
                } else {
                    Text("Войти через браузер", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
