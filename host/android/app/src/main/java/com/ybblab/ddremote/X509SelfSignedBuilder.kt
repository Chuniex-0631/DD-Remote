// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.net.InetAddress
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Pure DER X.509 v3 self-signed certificate builder with SubjectAlternativeName (IP + DNS). */
object X509SelfSignedBuilder {
    private val OID_ECDSA_SHA256 = intArrayOf(1, 2, 840, 10045, 4, 3, 2)
    private val OID_COMMON_NAME = intArrayOf(2, 5, 4, 3)
    private val OID_BASIC_CONSTRAINTS = intArrayOf(2, 5, 29, 19)
    private val OID_KEY_USAGE = intArrayOf(2, 5, 29, 15)
    private val OID_EXT_KEY_USAGE = intArrayOf(2, 5, 29, 37)
    private val OID_SERVER_AUTH = intArrayOf(1, 3, 6, 1, 5, 5, 7, 3, 1)
    private val OID_SUBJECT_ALT_NAME = intArrayOf(2, 5, 29, 17)

    fun build(
        commonName: String,
        publicKey: PublicKey,
        privateKey: PrivateKey,
        serialNumber: BigInteger,
        notBefore: Date,
        notAfter: Date,
        dnsNames: List<String>,
        ipAddresses: List<String>,
    ): X509Certificate {
        val sigAlg = derSequence(derOid(OID_ECDSA_SHA256))
        val name = derSequence(
            derSet(
                derSequence(
                    derOid(OID_COMMON_NAME),
                    derUtf8String(commonName),
                )
            )
        )
        val validity = derSequence(derTime(notBefore), derTime(notAfter))
        val extensions = derSequence(
            derExtension(OID_BASIC_CONSTRAINTS, critical = true, derSequence()),
            derExtension(OID_KEY_USAGE, critical = true, derBitString(byteArrayOf(0xA0.toByte()), unusedBits = 5)),
            derExtension(OID_EXT_KEY_USAGE, critical = false, derSequence(derOid(OID_SERVER_AUTH))),
            derExtension(OID_SUBJECT_ALT_NAME, critical = false, buildSan(dnsNames, ipAddresses)),
        )
        val tbs = derSequence(
            derTagged(0, derInteger(BigInteger.valueOf(2))), // v3
            derInteger(serialNumber),
            sigAlg,
            name, // issuer
            validity,
            name, // subject
            publicKey.encoded, // SubjectPublicKeyInfo
            derTagged(3, extensions),
        )
        val signature = Signature.getInstance("SHA256withECDSA").apply {
            initSign(privateKey)
            update(tbs)
        }.sign()
        val certDer = derSequence(tbs, sigAlg, derBitString(signature, unusedBits = 0))
        val factory = CertificateFactory.getInstance("X.509")
        return factory.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
    }

    private fun buildSan(dnsNames: List<String>, ipAddresses: List<String>): ByteArray {
        val parts = mutableListOf<ByteArray>()
        dnsNames.distinct().forEach { dns ->
            parts.add(derImplicitPrimitive(2, dns.toByteArray(Charsets.US_ASCII)))
        }
        ipAddresses.distinct().forEach { ip ->
            val bytes = InetAddress.getByName(ip).address
            parts.add(derImplicitPrimitive(7, bytes))
        }
        return derSequence(*parts.toTypedArray())
    }

    private fun derExtension(oid: IntArray, critical: Boolean, value: ByteArray): ByteArray {
        return if (critical) {
            derSequence(derOid(oid), byteArrayOf(0x01, 0x01, 0xFF.toByte()), derOctetString(value))
        } else {
            derSequence(derOid(oid), derOctetString(value))
        }
    }

    private fun derTime(date: Date): ByteArray {
        val fmt = SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val full = fmt.format(date)
        val year = full.substring(0, 4).toInt()
        return if (year in 1950..2049) {
            derPrimitive(0x17, full.substring(2).toByteArray(Charsets.US_ASCII)) // UTCTime
        } else {
            derPrimitive(0x18, full.toByteArray(Charsets.US_ASCII)) // GeneralizedTime
        }
    }

    private fun derInteger(value: BigInteger): ByteArray = derPrimitive(0x02, value.toByteArray())
    private fun derBitString(bytes: ByteArray, unusedBits: Int): ByteArray =
        derPrimitive(0x03, byteArrayOf(unusedBits.toByte()) + bytes)
    private fun derOctetString(bytes: ByteArray): ByteArray = derPrimitive(0x04, bytes)
    private fun derUtf8String(value: String): ByteArray = derPrimitive(0x0C, value.toByteArray(Charsets.UTF_8))
    private fun derSequence(vararg items: ByteArray): ByteArray = derConstructed(0x30, *items)
    private fun derSet(vararg items: ByteArray): ByteArray = derConstructed(0x31, *items)
    private fun derTagged(tag: Int, content: ByteArray): ByteArray = derConstructed(0xA0 or tag, content)
    private fun derImplicitPrimitive(tag: Int, content: ByteArray): ByteArray = derPrimitive(0x80 or tag, content)

    private fun derOid(arcs: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val buf = ByteArray(5)
            var len = 0
            do {
                buf[len++] = (v and 0x7F).toByte()
                v = v ushr 7
            } while (v > 0)
            for (j in len - 1 downTo 0) {
                val b = buf[j].toInt() and 0x7F
                out.write(if (j > 0) b or 0x80 else b)
            }
        }
        return derPrimitive(0x06, out.toByteArray())
    }

    private fun derConstructed(tag: Int, vararg items: ByteArray): ByteArray {
        val body = ByteArrayOutputStream()
        items.forEach { body.write(it) }
        return derPrimitive(tag, body.toByteArray())
    }

    private fun derPrimitive(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        writeLength(out, content.size)
        out.write(content)
        return out.toByteArray()
    }

    private fun writeLength(out: ByteArrayOutputStream, length: Int) {
        if (length < 128) {
            out.write(length)
        } else {
            val bytes = ByteArrayOutputStream()
            var v = length
            while (v > 0) {
                bytes.write(v and 0xFF)
                v = v ushr 8
            }
            val raw = bytes.toByteArray().reversedArray()
            out.write(0x80 or raw.size)
            out.write(raw)
        }
    }
}
