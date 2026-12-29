package com.myplayer.app

import androidx.compose.ui.graphics.ImageBitmap
import coil.request.SuccessResult

internal actual fun SuccessResult.vnBitmap(): ImageBitmap? = imageBitmap
