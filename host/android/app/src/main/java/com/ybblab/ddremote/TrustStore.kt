// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.ybblab.ddremote.vault.Sealer
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Stores named controller credential hashes in private, non-backed-up preferences, sealed by [cipher] so the list
 * of paired devices is ciphertext outside this app, and writes every pairing, refusal and removal to the
 * connection log.
 */
class TrustStore(
    context: Context,
    private val log: ConnectionLog,
    private val cipher: Sealer,
    preferencesName: String = "trusted_controllers",
) {
    fun interface RevocationListener {
        fun onRevoked(deviceId: String?)
    }

    private val appContext = context.applicationContext ?: context
    private val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
    private val listeners = CopyOnWriteArraySet<RevocationListener>()
    private val registry = PairingRegistry(
        now = SystemClock::elapsedRealtime,
        loadRaw = {
            preferences.getString(KEY_DEVICES, null)?.let { sealed -> runCatching { cipher.openText(sealed) }.getOrDefault("") } ?: ""
        },
        saveRaw = { check(preferences.edit().putString(KEY_DEVICES, cipher.sealText(it)).commit()) },
    )

    init {
        // An earlier build kept this list in the clear; it is dropped, never read.
        if (preferences.contains(CLEAR_DEVICES)) preferences.edit().remove(CLEAR_DEVICES).commit()
    }
    private val _version = MutableStateFlow(0)
    @Volatile private var lastIdleRefusalLogMs = 0L
    @Volatile private var lastKeyMismatchLogMs = 0L

    /** Goes up whenever the list of devices changes, so pages showing it read it again. */
    val version: StateFlow<Int> = _version.asStateFlow()

    fun addRevocationListener(listener: RevocationListener) {
        listeners.add(listener)
    }

    fun removeRevocationListener(listener: RevocationListener) {
        listeners.remove(listener)
    }

    fun createPairingCode(): String = registry.createCode()
    fun cancelPairingCode() = registry.cancelCode()

    fun recordKeyMismatch(info: PairingRegistry.DeviceInfo) {
        val cleanName = PairingRegistry.sanitizeField(info.name)
        val now = SystemClock.elapsedRealtime()
        if (now - lastKeyMismatchLogMs >= KEY_MISMATCH_LOG_INTERVAL_MS) {
            lastKeyMismatchLogMs = now
            log.append(ConnectionLog.Type.PAIR_REFUSED, JSONObject()
                .put("reason", "key_mismatch").put("triesLeft", 0)
                .put("device", JSONObject().put("name", cleanName)
                    .put("platform", PairingRegistry.sanitizeField(info.platform))
                    .put("model", PairingRegistry.sanitizeField(info.model))
                    .put("client", PairingRegistry.sanitizeField(info.client))))
        }
        SecurityAlerts.pairRefused(appContext, cleanName, "key_mismatch", 0)
    }

    internal fun pairApprovedController(info: PairingRegistry.DeviceInfo, via: PairingRegistry.Via, peer: String): String {
        val result = registry.addDevice(info, via, peer)
        recordPaired(result, via)
        return result.token
    }

    private fun recordPaired(result: PairingRegistry.PairResult, via: PairingRegistry.Via) {
        log.append(ConnectionLog.Type.PAIRED, JSONObject()
            .put("device", ConnectionLog.device(result.device)).put("via", via.wire))
        SecurityAlerts.paired(appContext, result.device.name)
        _version.value++
    }

    fun redeem(code: String, info: PairingRegistry.DeviceInfo, via: PairingRegistry.Via, accountlessKey: String = ""): PairingRegistry.Redemption {
        val outcome = registry.redeem(code, info, via, accountlessKey)
        when (outcome) {
            is PairingRegistry.Redemption.Paired -> recordPaired(outcome.result, via)
            is PairingRegistry.Redemption.Refused -> {
                val idleRefusal = outcome.reason == PairingRegistry.Refusal.NO_CODE || outcome.reason == PairingRegistry.Refusal.EXPIRED
                val now = SystemClock.elapsedRealtime()
                val cleanName = PairingRegistry.sanitizeField(info.name)
                if (!idleRefusal || now - lastIdleRefusalLogMs >= IDLE_REFUSAL_LOG_INTERVAL_MS) {
                    if (idleRefusal) lastIdleRefusalLogMs = now
                    log.append(ConnectionLog.Type.PAIR_REFUSED, JSONObject()
                        .put("reason", outcome.reason.name.lowercase()).put("triesLeft", outcome.triesLeft)
                        .put("device", JSONObject().put("name", cleanName)
                            .put("platform", PairingRegistry.sanitizeField(info.platform))
                            .put("model", PairingRegistry.sanitizeField(info.model))
                            .put("client", PairingRegistry.sanitizeField(info.client))))
                }
                if (!idleRefusal) {
                    SecurityAlerts.pairRefused(appContext, cleanName, outcome.reason.name.lowercase(), outcome.triesLeft)
                }
            }
        }
        return outcome
    }

    fun authenticate(token: String): PairingRegistry.TrustedDevice? = registry.authenticate(token)
    fun accepts(token: String): Boolean = registry.accepts(token)
    fun touch(deviceId: String) = registry.touch(deviceId)
    fun listDevices(): List<PairingRegistry.TrustedDevice> = registry.listDevices()
    fun device(deviceId: String): PairingRegistry.TrustedDevice? = registry.device(deviceId)

    fun rename(deviceId: String, name: String) {
        if (registry.rename(deviceId, name)) _version.value++
    }

    fun revokeDevice(deviceId: String): Boolean {
        val removed = registry.revokeDevice(deviceId) ?: return false
        announceRevocation(deviceId)
        writeRevocationLog(ConnectionLog.Type.REMOVED, JSONObject().put("device", ConnectionLog.device(removed)))
        return true
    }

    fun revokeAll() {
        val removed = registry.revokeAll()
        announceRevocation(null)
        writeRevocationLog(ConnectionLog.Type.REMOVED_ALL, JSONObject().put("count", removed.size))
    }

    private fun announceRevocation(deviceId: String?) {
        listeners.forEach { listener ->
            runCatching { listener.onRevoked(deviceId) }.onFailure {
                android.util.Log.e("DDRemote", "Could not complete a revocation listener", it)
            }
        }
        _version.value++
    }

    private fun writeRevocationLog(type: String, fields: JSONObject) {
        runCatching { log.append(type, fields) }.onFailure {
            android.util.Log.e("DDRemote", "Could not record a pairing revocation", it)
        }
    }

    private companion object {
        const val KEY_DEVICES = "devices_sealed"
        const val CLEAR_DEVICES = "devices_json"
        const val IDLE_REFUSAL_LOG_INTERVAL_MS = 10_000L
        const val KEY_MISMATCH_LOG_INTERVAL_MS = 30_000L
    }
}
