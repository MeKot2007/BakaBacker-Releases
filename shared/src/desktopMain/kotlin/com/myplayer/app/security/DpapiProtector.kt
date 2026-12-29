package com.myplayer.app.security

import android.util.Log

/**
 * Windows Data Protection API (DPAPI): ключ связан с учётной записью пользователя Windows —
 * прочитать его может только она на этом компьютере. Вызывается только на Windows.
 */
internal object DpapiProtector : KeyProtector {
    override val scheme = "dpapi"

    override fun wrap(key: ByteArray): ByteArray? = runCatching {
        com.sun.jna.platform.win32.Crypt32Util.cryptProtectData(key)
    }.onFailure { Log.w(TAG, "DPAPI не закрыла ключ", it) }.getOrNull()

    override fun unwrap(wrapped: ByteArray): ByteArray? = runCatching {
        com.sun.jna.platform.win32.Crypt32Util.cryptUnprotectData(wrapped)
    }.onFailure { Log.w(TAG, "DPAPI не открыла ключ", it) }.getOrNull()

    private const val TAG = "ServiceKeys"
}
