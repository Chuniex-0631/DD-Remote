// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/**
 * Signs bytes with an HMAC key made inside the phone's Android Keystore (StrongBox when the phone has one). The key
 * cannot be read out, so what it signs can only be checked on this phone.
 */
class HardwareSeal(private val alias: String) : (ByteArray) -> ByteArray {
    private val signingKey by lazy { key() }

    override fun invoke(data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(signingKey) }.doFinal(data)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return try {
            generate(strongBox = true)
        } catch (_: StrongBoxUnavailableException) {
            generate(strongBox = false)
        } catch (_: ProviderException) {
            generate(strongBox = false)
        }
    }

    private fun generate(strongBox: Boolean): SecretKey =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, KEYSTORE).apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN).setIsStrongBoxBacked(strongBox).build())
        }.generateKey()

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
    }
}
