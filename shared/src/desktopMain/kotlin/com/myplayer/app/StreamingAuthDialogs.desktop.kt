package com.myplayer.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.unit.sp
import com.myplayer.app.streaming.AuthCredentialCheck
import com.myplayer.app.streaming.BrowserAuthOutcome
import com.myplayer.app.streaming.BrowserAuthService
import com.myplayer.app.streaming.DesktopBrowserAuth
import com.myplayer.app.system.DesktopShell
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Диалоги автоматического входа в стриминги на Desktop (Windows и Linux).
 *
 * Открывают страницу авторизации в отдельном окне системного Chromium-браузера (Edge/Chrome/Brave)
 * с изолированным профилем Baka Backer и автоматически перехватывают OAuth-токен или session-cookie
 * напрямую в нативные клиенты плеера — как встроенный WebView на Android.
 * При желании всегда доступен ручной ввод токена/Cookie.
 */
@Composable
actual fun YandexAuthDialog(
    isLoading: Boolean,
    errorText: String?,
    onTokenCaptured: (String) -> Unit,
    onDismiss: () -> Unit
) {
    DesktopStreamingAuthDialog(
        service = BrowserAuthService.YANDEX,
        title = "Вход в Яндекс Музыку",
        subtitle = "Войдите в свой аккаунт Яндекса",
        accent = Color(0xFFFFCC00),
        accentContent = Color(0xFF1A1600),
        manualButtonLabel = "По токену",
        manualHint = "Откройте страницу входа и войдите в аккаунт, затем вставьте сюда адрес, на который перешёл браузер (с access_token), либо персональный OAuth-токен (начинается с y0_...).",
        manualOpenLabel = "Открыть страницу входа в браузере",
        manualFieldLabel = "Адрес после входа или OAuth-токен",
        isLoading = isLoading,
        errorText = errorText,
        onManualParse = ::yandexTokenFrom,
        onCaptured = onTokenCaptured,
        onDismiss = onDismiss
    )
}

/** Извлекает access_token из адреса, на который перешёл браузер после входа; иначе ввод — это токен. */
internal fun yandexTokenFrom(input: String): String? {
    val text = input.trim()
    if (text.isEmpty()) return null
    if (!text.startsWith("http", ignoreCase = true)) return text
    return DesktopBrowserAuth.extractYandexAccessToken(text)
}

@Composable
actual fun SoundCloudAuthDialog(
    isLoading: Boolean,
    errorText: String?,
    onTokenCaptured: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    DesktopStreamingAuthDialog(
        service = BrowserAuthService.SOUNDCLOUD,
        title = "Вход в SoundCloud",
        subtitle = "Войдите в свой аккаунт SoundCloud",
        accent = Color(0xFFFF5500),
        accentContent = Color.White,
        manualButtonLabel = "По токену",
        manualHint = "Войдите на soundcloud.com в браузере, затем скопируйте из Cookie значение oauth_token и вставьте его сюда.",
        manualOpenLabel = "Открыть soundcloud.com в браузере",
        manualFieldLabel = "oauth_token",
        isLoading = isLoading,
        errorText = errorText,
        onClientId = { cid -> SoundCloudApi.registerClientId(context, cid) },
        validateCredential = { token ->
            val res = SoundCloudApi.fetchMe(token)
            when {
                res.isSuccess -> AuthCredentialCheck.VALID
                res.exceptionOrNull()?.message?.let { it.contains("(401)") || it.contains("(403)") } == true ->
                    AuthCredentialCheck.EXPIRED
                else -> AuthCredentialCheck.SKIP_VALIDATION
            }
        },
        onManualParse = { raw -> raw.trim().removePrefix("OAuth ").trim().takeIf { it.length >= 12 } },
        onCaptured = onTokenCaptured,
        onDismiss = onDismiss
    )
}

@Composable
actual fun YouTubeMusicAuthDialog(
    isLoading: Boolean,
    errorText: String?,
    onCookiesCaptured: (String) -> Unit,
    onDismiss: () -> Unit
) {
    DesktopStreamingAuthDialog(
        service = BrowserAuthService.YOUTUBE,
        title = "Вход в YouTube Music",
        subtitle = "Войдите в свой аккаунт Google",
        accent = Color(0xFFFF0033),
        accentContent = Color.White,
        manualButtonLabel = "Ввести Cookie",
        manualHint = "Войдите на music.youtube.com в браузере, затем скопируйте заголовок Cookie (должен содержать SAPISID или __Secure-3PAPISID) и вставьте его сюда.",
        manualOpenLabel = "Открыть YouTube Music в браузере",
        manualFieldLabel = "Cookie",
        isLoading = isLoading,
        errorText = errorText,
        validateCredential = { cookieHeader ->
            val res = YouTubeMusicApi.fetchAccountInfo(cookieHeader)
            when {
                res.isSuccess -> AuthCredentialCheck.VALID
                res.exceptionOrNull()?.message?.let {
                    it.contains("(401)") || it.contains("не авторизован", ignoreCase = true)
                } == true -> AuthCredentialCheck.EXPIRED
                else -> AuthCredentialCheck.SKIP_VALIDATION
            }
        },
        onManualParse = { raw ->
            val clean = raw.trim()
            clean.takeIf { YouTubeMusicApi.extractSapisid(it) != null }
        },
        onCaptured = onCookiesCaptured,
        onDismiss = onDismiss
    )
}

@Composable
private fun DesktopStreamingAuthDialog(
    service: BrowserAuthService,
    title: String,
    subtitle: String,
    accent: Color,
    accentContent: Color,
    manualButtonLabel: String,
    manualHint: String,
    manualOpenLabel: String,
    manualFieldLabel: String,
    isLoading: Boolean,
    errorText: String?,
    onClientId: (String) -> Unit = {},
    validateCredential: suspend (String) -> AuthCredentialCheck = { AuthCredentialCheck.SKIP_VALIDATION },
    onManualParse: (String) -> String?,
    onCaptured: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val inTests = remember { System.getProperty("baka.desktopTest") == "true" }
    val hasAutoBackend = remember { if (inTests) false else DesktopBrowserAuth.hasAnyAutoLoginBackend() }
    val hasWebViewHost = remember { if (inTests) false else DesktopBrowserAuth.findWebView2AuthHost() != null }
    val externalBrowserName = remember { if (inTests) null else DesktopBrowserAuth.preferredExternalBrowserName() }

    var showManual by remember { mutableStateOf(false) }
    var manualInput by remember { mutableStateOf("") }
    var manualError by remember { mutableStateOf<String?>(null) }

    var waitingBrowser by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var browserError by remember { mutableStateOf<String?>(null) }
    var authJob by remember { mutableStateOf<Job?>(null) }

    fun stopBrowserAuth() {
        authJob?.cancel()
        authJob = null
        waitingBrowser = false
        DesktopBrowserAuth.terminateActive(service)
    }

    fun startBrowserAuth(preferExternal: Boolean = false) {
        if (waitingBrowser || isLoading) return
        if (!preferExternal && !DesktopBrowserAuth.hasAnyAutoLoginBackend()) {
            browserError = "Не найден WebView2 или поддерживаемый браузер (Chrome, Edge, Firefox). Войдите вручную по кнопке «$manualButtonLabel»."
            return
        }
        browserError = null
        statusMessage = "Окно входа открыто. Завершите авторизацию, и плеер подключит аккаунт автоматически."
        waitingBrowser = true
        authJob = scope.launch {
            try {
                when (val outcome = DesktopBrowserAuth.authenticate(
                    service = service,
                    preferExternalBrowser = preferExternal,
                    onClientId = onClientId,
                    validateCredential = validateCredential
                )) {
                    is BrowserAuthOutcome.Captured -> {
                        statusMessage = "Вход подтверждён, загружаем профиль…"
                        DesktopShell.showMainWindow()
                        onCaptured(outcome.credential)
                    }
                    BrowserAuthOutcome.Cancelled -> {
                        statusMessage = null
                        browserError = "Окно входа закрыто. Нажмите «Войти через браузер», чтобы повторить."
                    }
                    BrowserAuthOutcome.TimedOut -> {
                        statusMessage = null
                        browserError = "Время ожидания истекло. Попробуйте ещё раз."
                    }
                    BrowserAuthOutcome.NoBrowser -> {
                        statusMessage = null
                        browserError = "Не найден WebView2 или поддерживаемый браузер (Chrome, Edge, Firefox). Используйте «$manualButtonLabel»."
                    }
                    is BrowserAuthOutcome.Failed -> {
                        statusMessage = null
                        browserError = outcome.message
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                waitingBrowser = false
            }
        }
    }

    LaunchedEffect(service, inTests) {
        if (!inTests && !showManual && hasAutoBackend) {
            startBrowserAuth(preferExternal = false)
        }
    }

    DisposableEffect(service) {
        onDispose {
            stopBrowserAuth()
        }
    }

    if (showManual) {
        AlertDialog(
            onDismissRequest = {
                stopBrowserAuth()
                onDismiss()
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Key, null, tint = accent)
                    Spacer(Modifier.width(8.dp))
                    Text(title, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = manualHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = {
                            manualError = try {
                                uriHandler.openUri(service.startUrl)
                                null
                            } catch (e: Throwable) {
                                "Не удалось открыть браузер: ${e.message ?: e.javaClass.simpleName}"
                            }
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(manualOpenLabel, fontSize = 12.sp)
                    }
                    OutlinedTextField(
                        value = manualInput,
                        onValueChange = {
                            manualInput = it
                            manualError = null
                        },
                        label = { Text(manualFieldLabel) },
                        singleLine = true,
                        isError = manualError != null,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!manualError.isNullOrBlank()) {
                        Text(
                            text = manualError.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (!errorText.isNullOrBlank()) {
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    TextButton(
                        onClick = { showManual = false },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Вернуться к автоматическому входу")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val captured = onManualParse(manualInput)
                        if (captured != null) {
                            onCaptured(captured)
                        } else {
                            manualError = "Во введённом тексте не найдено нужное значение"
                        }
                    },
                    enabled = !isLoading && manualInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = accentContent)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accentContent)
                    } else {
                        Text("Войти", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    stopBrowserAuth()
                    onDismiss()
                }) { Text("Отмена") }
            }
        )
        return
    }

    val busy = waitingBrowser || isLoading
    AlertDialog(
        onDismissRequest = {
            stopBrowserAuth()
            onDismiss()
        },
        title = {
            Column {
                Text(title, fontWeight = FontWeight.Bold)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = when {
                        isLoading -> "Проверяем аккаунт и загружаем медиатеку…"
                        waitingBrowser -> statusMessage
                            ?: "Завершите вход в открывшемся окне браузера. После авторизации плеер подключит аккаунт автоматически."
                        else -> "Откроется отдельное окно входа с изолированным профилем Baka Backer. После авторизации медиатека, лайки и плейлисты сразу появятся в плеере."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (busy) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = accent
                    )
                }

                val err = browserError ?: errorText
                if (!busy && !err.isNullOrBlank()) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    if (hasWebViewHost && externalBrowserName != null && !busy) {
                        TextButton(
                            onClick = { startBrowserAuth(preferExternal = true) }
                        ) {
                            Text("Через $externalBrowserName", fontSize = 12.sp)
                        }
                    }
                    TextButton(
                        onClick = {
                            stopBrowserAuth()
                            showManual = true
                        }
                    ) {
                        Text(manualButtonLabel, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { startBrowserAuth(preferExternal = false) },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = accentContent)
            ) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accentContent)
                } else {
                    Text("Войти через браузер", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                stopBrowserAuth()
                onDismiss()
            }) { Text(if (busy) "Отмена" else "Закрыть") }
        }
    )
}
