// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.controller

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the core's state key (the 32 bytes that seal its sign-in, pairing tokens and pinned keys) wrapped by an
 * Android Keystore key that never leaves the device's secure hardware. A copy of the app's files alone is ciphertext.
 */
class SealedKeys(context: Context) {
    private val prefs = context.getSharedPreferences("sealed-keys", Context.MODE_PRIVATE)

    fun load(account: String): ByteArray? {
        val stored = prefs.getString(account, null) ?: return null
        return runCatching {
            val raw = Base64.decode(stored, Base64.NO_WRAP)
            if (raw.size <= IV) return null
            Cipher.getInstance(TRANSFORM).run {
                init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, raw, 0, IV))
                doFinal(raw, IV, raw.size - IV)
            }
        }.getOrNull() // a key the Keystore can no longer open reads as none: the core starts afresh
    }

    fun save(account: String, key: ByteArray) {
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, wrapKey()) }
        val sealed = cipher.iv + cipher.doFinal(key)
        check(prefs.edit().putString(account, Base64.encodeToString(sealed, Base64.NO_WRAP)).commit()) { "could not save the key" }
    }

    fun delete(account: String) {
        prefs.edit().remove(account).commit()
    }

    private fun wrapKey(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "dd-remote-controller-state"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV = 12
    }
}
