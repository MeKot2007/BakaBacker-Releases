package com.myplayer.app.compat.security

import java.security.Security

/**
 * Точка установки Desktop-провайдера «AndroidKeyStore» в `java.security.Security`.
 *
 * Вызывается автоматически при первом обращении к `KeyProperties` / `KeyGenParameterSpec`
 * и явно из `AndroidCompatEnv.init`; можно вызвать и вручную до первого использования
 * `KeyStore.getInstance("AndroidKeyStore")`. Повторные вызовы безопасны.
 */
object AndroidKeyStore {

    /** Регистрирует провайдер, если он ещё не установлен. */
    fun install() {
        synchronized(this) {
            if (Security.getProvider(AndroidKeyStoreProvider.NAME) == null) {
                Security.addProvider(AndroidKeyStoreProvider())
            }
        }
    }
}
