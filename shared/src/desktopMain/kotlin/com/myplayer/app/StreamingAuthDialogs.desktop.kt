package com.myplayer.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Диалоги входа в сервисы на Desktop.
 *
 * Встроенного браузера (WebView) на Desktop нет, поэтому вход идёт через системный браузер:
 * пользователь открывает страницу входа и вставывает в приложение то, что выдаёт сервис
 * (адрес с токеном, токен или Cookie) — те же ручные способы, что есть на Android.
 */
@Composable
actual fun YandexAuthDialog(
    isLoading: Boolean,
    errorText: String?,
    onTokenCaptured: (String) -> Unit,
    onDismiss: () -> Unit
) {
    StreamingLoginDialog(
        title = "Вход в Яндекс Музыку",
        subtitle = "Войдите в свой аккаунт Яндекса",
        accent = Color(0xFFFFCC00),
        openButton = "Открыть страницу входа в браузере",
        url = YANDEX_OAUTH_AUTHORIZE_URL,
        hint = "Откройте страницу входа и войдите в аккаунт, затем вставьте сюда адрес, на который перешёл браузер " +
            "(в нём access_token), — либо персональный OAuth-токен (начинается с y0_...).",
        fieldLabel = "Адрес после входа или OAuth-токен",
        isLoading = isLoading,
        errorText = errorText,
        onSubmit = ::yandexTokenFrom,
        onCaptured = onTokenCaptured,
        onDismiss = onDismiss
    )
}

/** Извлекает access_token из адреса, на который перешёл браузер после входа; иначе ввод — это токен. */
internal fun yandexTokenFrom(input: String): String? {
    val text = input.trim()
    if (text.isEmpty()) return null
    if (!text.startsWith("http", ignoreCase = true)) return text
    val marker = "access_token="
    val start = text.indexOf(marker)
    if (start < 0) return null
    return text.substring(start + marker.length).substringBefore('&').substringBefore('#').trim().ifEmpty { null }
}

@Composable
actual fun SoundCloudAuthDialog(
    isLoading: Boolean,
    errorText: String?,
    onTokenCaptured: (String) -> Unit,
    onDismiss: () -> Unit
) {
    StreamingLoginDialog(
        title = "Вход в SoundCloud",
        subtitle = "Войдите в свой аккаунт SoundCloud",
        accent = Color(0xFFFF5500),
        openButton = "Открыть soundcloud.com в браузере",
        url = SOUNDCLOUD_SIGNIN_URL,
        hint = "Войдите на soundcloud.com в браузере, затем скопируйте из Cookie браузера значение oauth_token " +
            "и вставьте его сюда.",
        fieldLabel = "oauth_token",
        isLoading = isLoading,
        errorText = errorText,
        onSubmit = { input -> input.trim().ifEmpty { null } },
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
    StreamingLoginDialog(
        title = "Вход в YouTube Music",
        subtitle = "Войдите в аккаунт Google",
        accent = Color(0xFFFF0033),
        openButton = "Открыть music.youtube.com в браузере",
        url = YOUTUBE_MUSIC_SIGNIN_URL,
        hint = "Войдите на music.youtube.com в браузере, затем в инструментах разработчика (F12 → Network) " +
            "выберите любой запрос к music.youtube.com и вставьте сюда значение заголовка Cookie.",
        fieldLabel = "Cookie",
        isLoading = isLoading,
        errorText = errorText,
        onSubmit = { input -> input.trim().ifEmpty { null } },
        onCaptured = onCookiesCaptured,
        onDismiss = onDismiss
    )
}

/**
 * Общий вид диалога входа: страница входа открывается в системном браузере, результат
 * (токен, Cookie или адрес с токеном) вставляется в поле. [onSubmit] возвращает null,
 * если во вводе не найдено нужное значение.
 */
@Composable
private fun StreamingLoginDialog(
    title: String,
    subtitle: String,
    accent: Color,
    openButton: String,
    url: String,
    hint: String,
    fieldLabel: String,
    isLoading: Boolean,
    errorText: String?,
    onSubmit: (String) -> String?,
    onCaptured: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var inputError by remember { mutableStateOf<String?>(null) }
    val uriHandler = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = {
                        inputError = try {
                            uriHandler.openUri(url)
                            null
                        } catch (e: Throwable) {
                            "Не удалось открыть браузер: ${e.message ?: e.javaClass.simpleName}"
                        }
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(openButton, fontSize = 12.sp)
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        inputError = null
                    },
                    label = { Text(fieldLabel) },
                    singleLine = true,
                    isError = inputError != null,
                    modifier = Modifier.fillMaxWidth()
                )
                if (inputError != null) {
                    Text(
                        text = inputError.orEmpty(),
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
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val captured = onSubmit(input)
                    if (captured != null) onCaptured(captured) else inputError = "Во введённом тексте не найдено нужное значение"
                },
                enabled = !isLoading && input.isNotBlank()
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Войти")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
