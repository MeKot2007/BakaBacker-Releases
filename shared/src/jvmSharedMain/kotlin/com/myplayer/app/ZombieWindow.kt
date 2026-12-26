package com.myplayer.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal expect fun ZombieWindowEffect(fullscreen: Boolean)

internal expect fun Modifier.zombieArenaCursor(hidden: Boolean): Modifier
