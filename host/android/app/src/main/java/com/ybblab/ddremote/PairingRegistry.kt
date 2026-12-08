// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Expiring, single-use pairing and per-device revocable controller credentials.
 *
 * A pairing code is six digits a person can read off the phone and type. It lasts five minutes and is thrown away
 * after [MAX_FAILURES] wrong tries, so guessing it is hopeless. [now] is a monotonic clock for that expiry;
 * [wallClock] stamps when a device was paired and last seen, which the phone shows as dates.
 */
class PairingRegistry(
    private val now: () -> Long,
    private val loadRaw: () -> String,
    private val saveRaw: (String) -> Unit,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val random: SecureRandom = SecureRandom(),
) {
    /** What a controller says about itself when it pairs. Every field may be empty. */
    data class DeviceInfo(
        val name: String = "",
        val platform: String = "",
        val model: String = "",
        val os: String = "",
        val client: String = "",
    )

    /** How the code reached the controller: typed in, opened from a copied link, or scanned from the QR code. */
    enum class Via(val wire: String) {
        CODE("code"), LINK("link"), QR("qr");

        companion object {
            fun of(wire: String?): Via = entries.firstOrNull { it.wire == wire } ?: CODE
        }
    }

    data class TrustedDevice(
        val id: String,
        val name: String,
        val tokenHash: String,
        val pairedAtMs: Long,
        val lastSeenAtMs: Long,
        val platform: String = "",
        val model: String = "",
        val os: String = "",
        val client: String = "",
        val via: Via = Via.CODE,
        val accountlessKey: String = "",
    )

    data class PairResult(val id: String, val name: String, val token: String, val device: TrustedDevice)

    /** Why a pairing was refused. */
    enum class Refusal { NO_CODE, EXPIRED, WRONG_CODE, USED_UP }

    sealed interface Redemption {
        data class Paired(val result: PairResult) : Redemption
        data class Refused(val reason: Refusal, val triesLeft: Int) : Redemption
    }

    private var pendingCode: String? = null
    private var expiresAt = 0L
    private var failures = 0

    @Synchronized
    fun createCode(): String {
        val code = (0 until CODE_DIGITS).joinToString("") { random.nextInt(10).toString() }
        pendingCode = code
        expiresAt = now() + CODE_LIFETIME_MS
        failures = 0
        return code
    }

    /** Invalidates any unused pairing code immediately (for example, when the owner leaves the Add device screen). */
    @Synchronized
    fun cancelCode() {
        pendingCode = null
        expiresAt = 0L
        failures = 0
    }

    @Synchronized
    fun redeem(code: String, info: DeviceInfo = DeviceInfo(), via: Via = Via.CODE, accountlessKey: String = ""): Redemption {
        val pending = pendingCode ?: return Redemption.Refused(Refusal.NO_CODE, 0)
        if (now() >= expiresAt) {
            pendingCode = null
            return Redemption.Refused(Refusal.EXPIRED, 0)
        }
        val typed = code.filter(Char::isDigit)
        if (!MessageDigest.isEqual(pending.toByteArray(Charsets.UTF_8), typed.toByteArray(Charsets.UTF_8))) {
            failures++
            val left = MAX_FAILURES - failures
            if (left <= 0) {
                pendingCode = null
                return Redemption.Refused(Refusal.USED_UP, 0)
            }
            return Redemption.Refused(Refusal.WRONG_CODE, left)
        }
        val result = addDevice(info, via, accountlessKey)
        pendingCode = null
        return Redemption.Paired(result)
    }

    /** Called by the pairing-only listener after the device owner approves its authenticated peer. */
    @Synchronized
    internal fun addDevice(info: DeviceInfo, via: Via, accountlessKey: String): PairResult {
        val token = randomValue(32)
        val timestamp = wallClock()
        val device = TrustedDevice(
            id = randomValue(9),
            name = sanitizeName(info.name),
            tokenHash = hash(token),
            pairedAtMs = timestamp,
            lastSeenAtMs = timestamp,
            platform = sanitizeField(info.platform),
            model = sanitizeField(info.model),
            os = sanitizeField(info.os),
            client = sanitizeField(info.client),
            via = via,
            accountlessKey = accountlessKey,
        )
        writeDevices(readDevices() + device)
        return PairResult(device.id, device.name, token, device)
    }

    @Synchronized
    fun authenticate(token: String): TrustedDevice? {
        if (token.length !in 32..128) return null
        val candidate = hash(token).toByteArray(Charsets.US_ASCII)
        return readDevices().firstOrNull {
            MessageDigest.isEqual(it.tokenHash.toByteArray(Charsets.US_ASCII), candidate)
        }
    }

    @Synchronized
    fun accepts(token: String): Boolean = authenticate(token) != null

    @Synchronized
    fun touch(deviceId: String) {
        val current = wallClock()
        var changed = false
        val updated = readDevices().map { device ->
            if (device.id == deviceId && current - device.lastSeenAtMs >= 15_000L) {
                changed = true
                device.copy(lastSeenAtMs = current)
            } else {
                device
            }
        }
        if (changed) writeDevices(updated)
    }

    @Synchronized
    fun listDevices(): List<TrustedDevice> = readDevices().sortedByDescending { it.lastSeenAtMs }

    @Synchronized
    fun device(deviceId: String): TrustedDevice? = readDevices().firstOrNull { it.id == deviceId }

    @Synchronized
    fun rename(deviceId: String, rawName: String): Boolean {
        val devices = readDevices()
        if (devices.none { it.id == deviceId }) return false
        writeDevices(devices.map { if (it.id == deviceId) it.copy(name = sanitizeName(rawName)) else it })
        return true
    }

    @Synchronized
    fun revokeDevice(deviceId: String): TrustedDevice? {
        val devices = readDevices()
        val removed = devices.firstOrNull { it.id == deviceId } ?: return null
        writeDevices(devices - removed)
        return removed
    }

    @Synchronized
    fun revokeAll(): List<TrustedDevice> {
        pendingCode = null
        val devices = readDevices()
        writeDevices(emptyList())
        return devices
    }

    private var cachedDevices: List<TrustedDevice>? = null

    private fun readDevices(): List<TrustedDevice> {
        cachedDevices?.let { return it }
        val raw = loadRaw().trim()
        if (raw.isEmpty()) return emptyList<TrustedDevice>().also { cachedDevices = it }
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val id = obj.optString("id")
                    val hash = obj.optString("tokenHash")
                    if (id.isNotEmpty() && hash.isNotEmpty()) {
                        add(
                            TrustedDevice(
                                id = id,
                                name = obj.optString("name", DEFAULT_DEVICE_NAME),
                                tokenHash = hash,
                                pairedAtMs = wallTime(obj.optLong("pairedAtMs", 0L)),
                                lastSeenAtMs = wallTime(obj.optLong("lastSeenAtMs", 0L)),
                                platform = obj.optString("platform"),
                                model = obj.optString("model"),
                                os = obj.optString("os"),
                                client = obj.optString("client"),
                                via = Via.of(obj.optString("via")),
                                accountlessKey = obj.optString("accountlessKey"),
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList()).also { cachedDevices = it }
    }

    /**
     * A stored date, or 0 when unknown. Records written before dates used the wall clock counted from the phone's
     * boot instead; those small numbers are not dates and read as unknown.
     */
    private fun wallTime(value: Long): Long = if (value >= EARLIEST_DATE_MS) value else 0L

    private fun writeDevices(devices: List<TrustedDevice>) {
        val array = JSONArray()
        devices.forEach { d ->
            array.put(
                JSONObject()
                    .put("id", d.id)
                    .put("name", d.name)
                    .put("tokenHash", d.tokenHash)
                    .put("pairedAtMs", d.pairedAtMs)
                    .put("lastSeenAtMs", d.lastSeenAtMs)
                    .put("platform", d.platform)
                    .put("model", d.model)
                    .put("os", d.os)
                    .put("client", d.client)
                    .put("via", d.via.wire)
                    .put("accountlessKey", d.accountlessKey)
            )
        }
        saveRaw(array.toString())
        cachedDevices = devices
    }

    private fun randomValue(bytes: Int): String = ByteArray(bytes).also(random::nextBytes).let {
        Base64.getUrlEncoder().withoutPadding().encodeToString(it)
    }

    private fun hash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    companion object {
        const val CODE_DIGITS = 6
        const val MAX_FAILURES = 3
        const val CODE_LIFETIME_MS = 5 * 60_000L
        private const val EARLIEST_DATE_MS = 1_577_836_800_000L // 2020-01-01
        private const val DEFAULT_DEVICE_NAME = "Controller"

        fun sanitizeName(raw: String?): String = sanitizeField(raw).ifEmpty { DEFAULT_DEVICE_NAME }

        fun sanitizeField(raw: String?): String = raw.orEmpty()
            .replace(Regex("[\\p{Cntrl}]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(48)
    }
}
