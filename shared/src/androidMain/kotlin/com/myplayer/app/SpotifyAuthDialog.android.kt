package com.myplayer.app

import androidx.compose.runtime.Composable

@Composable
internal actual fun PlatformSpotifyAuthDialog(
    state: SpotifyAccountState, onStartOAuth: (String) -> Unit, onDismiss: () -> Unit
) = SpotifyAuthDialog(state, onStartOAuth, onDismiss)
