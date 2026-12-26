package com.myplayer.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal actual fun ZombieWindowEffect(fullscreen: Boolean) = Unit

internal actual fun Modifier.zombieArenaCursor(hidden: Boolean): Modifier = this
