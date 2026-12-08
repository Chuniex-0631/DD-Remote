// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigInteger
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Calendar
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedKeyManager

/**
 * Device-specific EC private key kept in AndroidKeyStore, paired with a self-signed
 * X.509 v3 certificate carrying SubjectAlternativeName entries for localhost and active IPs.
 */
object TlsIdentity {
    private const val ALIAS = "ddremote-tls-v2"
    private const val CERT_FILE = "tls-cert-v2.der"

    private fun store(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @Synchronized
    fun context(appContext: Context? = null): SSLContext {
        val (privateKey, cert) = ensureIdentity(appContext)
        val km = object : X509ExtendedKeyManager() {
            override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = emptyArray<String>()
            override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = null
            override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS)
            override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? =
                if (keyType?.startsWith("EC") == true) ALIAS else null
            override fun chooseEngineServerAlias(keyType: String?, issuers: Array<out Principal>?, engine: SSLEngine?): String? =
                if (keyType?.startsWith("EC") == true) ALIAS else null
            override fun getCertificateChain(alias: String?): Array<X509Certificate>? =
                if (alias == ALIAS) arrayOf(cert) else null
            override fun getPrivateKey(alias: String?): PrivateKey? =
                if (alias == ALIAS) privateKey else null
        }
        return SSLContext.getInstance("TLS").apply { init(arrayOf<KeyManager>(km), null, null) }
    }

    @Synchronized
    fun fingerprint(appContext: Context? = null): String {
        val (_, cert) = ensureIdentity(appContext)
        return MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            .joinToString(":") { "%02X".format(it) }
    }

    private var cachedIdentity: Triple<PrivateKey, X509Certificate, String>? = null

    /** Lowercase hex SHA-256 of the SubjectPublicKeyInfo DER, matching what desktop controllers pin. */
    @Synchronized
    fun publicKeySha256(appContext: Context? = null): String {
        val (_, _, sha256) = ensureCached(appContext)
        return sha256
    }

    /** Short 48-bit visual verification code (XXXX-XXXX-XXXX) derived from the public key SHA-256. */
    fun shortKeyCode(publicKeySha256: String): String {
        val clean = publicKeySha256.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }.uppercase().take(12)
        return clean.chunked(4).joinToString("-")
    }

    @Synchronized
    fun certificateDer(appContext: Context? = null): ByteArray = ensureCached(appContext).second.encoded

    private fun ensureCached(appContext: Context?): Triple<PrivateKey, X509Certificate, String> {
        cachedIdentity?.let { existing ->
            if (runCatching { existing.second.checkValidity() }.isSuccess) return existing
        }
        val (key, cert) = loadOrCreateIdentity(appContext)
        val sha256 = MessageDigest.getInstance("SHA-256").digest(cert.publicKey.encoded)
            .joinToString("") { "%02x".format(it) }
        return Triple(key, cert, sha256).also { cachedIdentity = it }
    }

    private fun ensureIdentity(appContext: Context?): Pair<PrivateKey, X509Certificate> {
        val (key, cert, _) = ensureCached(appContext)
        return key to cert
    }

    private fun loadOrCreateIdentity(appContext: Context?): Pair<PrivateKey, X509Certificate> {
        val ks = store()
        if (!ks.containsAlias(ALIAS)) {
            val from = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }.time
            val until = Calendar.getInstance().apply { add(Calendar.YEAR, 5) }.time
            val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(java.security.spec.ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                .setCertificateSubject(javax.security.auth.x500.X500Principal("CN=DD-Remote"))
                .setCertificateSerialNumber(BigInteger(127, java.security.SecureRandom()).max(BigInteger.ONE))
                .setCertificateNotBefore(from).setCertificateNotAfter(until).build()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
                initialize(spec)
                generateKeyPair()
            }
        }
        val entry = ks.getEntry(ALIAS, null) as KeyStore.PrivateKeyEntry
        val desiredIps = listOf("127.0.0.1")
        val certFile = appContext?.filesDir?.let { File(it, CERT_FILE) }

        val cached = certFile?.takeIf { it.isFile }?.let { file ->
            runCatching {
                val parsed = CertificateFactory.getInstance("X.509")
                    .generateCertificate(ByteArrayInputStream(file.readBytes())) as X509Certificate
                parsed.checkValidity()
                parsed.verify(entry.certificate.publicKey)
                val sanIps = parsed.subjectAlternativeNames.orEmpty()
                    .filter { it.size >= 2 && it[0] == 7 }
                    .mapNotNull { it[1]?.toString() }
                    .toSet()
                if (desiredIps.all { it in sanIps }) parsed else null
            }.getOrNull()
        }
        if (cached != null) {
            return entry.privateKey to cached
        }

        val from = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }.time
        val until = Calendar.getInstance().apply { add(Calendar.YEAR, 3) }.time
        val serial = BigInteger(127, java.security.SecureRandom()).max(BigInteger.ONE)
        val signed = X509SelfSignedBuilder.build(
            commonName = "DD-Remote",
            publicKey = entry.certificate.publicKey,
            privateKey = entry.privateKey,
            serialNumber = serial,
            notBefore = from,
            notAfter = until,
            dnsNames = listOf("localhost"),
            ipAddresses = desiredIps,
        )
        certFile?.runCatching { writeBytes(signed.encoded) }
        return entry.privateKey to signed
    }
}
