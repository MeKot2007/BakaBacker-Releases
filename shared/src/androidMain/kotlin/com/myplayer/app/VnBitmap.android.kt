package com.myplayer.app

import androidx.compose.ui.graphics.ImageBitmap
import coil.request.SuccessResult
import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.graphics.asImageBitmap

internal actual fun SuccessResult.vnBitmap(): ImageBitmap? =
    (drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
