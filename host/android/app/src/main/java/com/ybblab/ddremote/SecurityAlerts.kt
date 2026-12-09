// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import java.util.concurrent.atomic.AtomicInteger

/**
 * Owner-facing notifications, each one standing on its own like a message, fully expanded and time-stamped:
 * - [NotificationGate.CHANNEL_SECURITY] (high): wrong password, pairing, unauthorized probes, screen leak warnings.
 * - [NotificationGate.CHANNEL_PRIVACY] (high): every use of the camera, microphone or location on the virtual screen.
 * - [NotificationGate.CHANNEL_ACTIVITY] (default): controller connected (with quick Disconnect) and disconnected.
 *
 * Every notification carries a group of its own, so Android does not fold a run of them into one bundle.
 */
object SecurityAlerts {
    private val nextId = AtomicInteger(0)
    private fun nextAlertId(): Int = 20_000 + Math.floorMod(nextId.incrementAndGet(), 10_000)
    @Volatile private var lastAuthAlertAt = 0L
    @Volatile private var lastKeyMismatchAlertAt = 0L
    @Volatile private var lastLeakAlertAt = 0L

    private fun manager(context: Context): NotificationManager? =
        runCatching { context.getSystemService(NotificationManager::class.java) }.getOrNull()

    private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun serviceIntent(context: Context, requestCode: Int, intent: Intent): PendingIntent = PendingIntent.getService(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** A standalone, expanded notification: its own group, the full text, and the time it happened. */
    private fun standalone(context: Context, channel: String, id: Int, title: String, text: String): NotificationCompat.Builder =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_mark)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().setBigContentTitle(title).bigText(text))
            .setGroup("$GROUP_PREFIX$id")
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setContentIntent(openAppIntent(context))

    private fun post(context: Context, id: Int, build: (NotificationManager) -> Notification) {
        val mgr = manager(context) ?: return
        runCatching {
            NotificationGate.ensureChannels(context)
            mgr.notify(id, build(mgr))
        }
    }

    private fun postSecurity(context: Context, title: String, text: String) {
        val id = nextAlertId()
        post(context, id) {
            standalone(context, NotificationGate.CHANNEL_SECURITY, id, title, text)
                .setCategory(NotificationCompat.CATEGORY_ERROR)
                .setAutoCancel(true)
                .build()
        }
    }

    fun wrongPassword(context: Context, deviceName: String, triesLeft: Int) {
        val text = if (triesLeft > 0) context.resources.getQuantityString(R.plurals.alert_wrong_password_text, triesLeft, triesLeft)
        else context.getString(R.string.alert_device_removed_text)
        postSecurity(context, context.getString(R.string.alert_wrong_password_title, deviceName), text)
    }

    fun paired(context: Context, deviceName: String) {
        val name = deviceName.ifBlank { context.getString(R.string.ui_unknown_device) }
        postSecurity(
            context,
            context.getString(R.string.alert_paired_title, name),
            context.getString(R.string.alert_paired_text),
        )
    }

    fun pairRefused(context: Context, deviceName: String, reason: String, triesLeft: Int) {
        if (reason == "key_mismatch") {
            val now = SystemClock.elapsedRealtime()
            if (now - lastKeyMismatchAlertAt < AUTH_ALERT_INTERVAL_MS) return
            lastKeyMismatchAlertAt = now
        }
        val name = deviceName.ifBlank { context.getString(R.string.ui_unknown_device) }
        val text = when (reason) {
            "key_mismatch" -> context.getString(R.string.alert_pair_key_mismatch_text)
            "used_up" -> context.getString(R.string.alert_pair_used_up_text)
            else -> context.resources.getQuantityString(R.plurals.alert_pair_wrong_text, triesLeft, triesLeft)
        }
        postSecurity(context, context.getString(R.string.alert_pair_refused_title, name), text)
    }

    fun authFailed(context: Context) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastAuthAlertAt < AUTH_ALERT_INTERVAL_MS) return
        lastAuthAlertAt = now
        postSecurity(
            context,
            context.getString(R.string.alert_auth_failed_title),
            context.getString(R.string.alert_auth_failed_text),
        )
    }

    fun screenLeak(context: Context, deviceName: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastLeakAlertAt < LEAK_ALERT_INTERVAL_MS) return
        lastLeakAlertAt = now
        val name = deviceName.ifBlank { context.getString(R.string.ui_unknown_device) }
        postSecurity(
            context,
            context.getString(R.string.alert_leak_title),
            context.getString(R.string.alert_leak_text, name),
        )
    }

    /** The owner stopped remote, or it stopped itself because its notifications were turned off. */
    fun stoppedForNotifications(context: Context) {
        // Notifications may be off entirely, in which case this is simply dropped; the log still has it.
        postSecurity(
            context,
            context.getString(R.string.alert_stopped_notifications_title),
            context.getString(R.string.alert_stopped_notifications_text),
        )
    }

    /** What a privacy notification is about, in the owner's language. */
    fun sensitiveKindName(context: Context, kind: String): String = context.getString(
        when (kind) {
            "camera" -> R.string.privacy_kind_camera
            "microphone" -> R.string.privacy_kind_microphone
            else -> R.string.privacy_kind_location
        },
    )

    /**
     * An app on the virtual screen started using the camera, microphone or location. The notification stays,
     * and cannot be swiped away, until the use ends; [sensitiveUseEnded] then turns it into a record of the use.
     * Returns the notification's id; [reuseId] continues an earlier notification for a use that just resumed.
     */
    fun sensitiveUseStarted(
        context: Context,
        kind: String,
        appLabel: String,
        packageName: String,
        devices: List<String>,
        reuseId: Int? = null,
    ): Int {
        val id = reuseId ?: nextAlertId()
        val what = sensitiveKindName(context, kind)
        val title = context.getString(R.string.privacy_use_title, appLabel, what)
        val text = if (devices.isEmpty()) context.getString(R.string.privacy_use_text)
        else context.getString(R.string.privacy_use_text_devices, devices.joinToString(", "))
        post(context, id) {
            standalone(context, NotificationGate.CHANNEL_PRIVACY, id, title, text)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setUsesChronometer(true)
                .setOnlyAlertOnce(reuseId != null)
                .addAction(
                    0,
                    context.getString(R.string.privacy_close_app),
                    serviceIntent(
                        context,
                        id,
                        Intent(context, RemoteService::class.java)
                            .setAction(RemoteService.ACTION_CLOSE_APP)
                            .putExtra(RemoteService.EXTRA_PACKAGE, packageName),
                    ),
                )
                .addAction(
                    0,
                    context.getString(R.string.ui_stop_remote),
                    serviceIntent(context, 1, Intent(context, RemoteService::class.java).setAction(RemoteService.ACTION_USER_STOP)),
                )
                .build()
        }
        return id
    }

    /** The use behind notification [id] ended after [durationMs]; the notification now says what happened. */
    fun sensitiveUseEnded(context: Context, id: Int, kind: String, appLabel: String, devices: List<String>, durationMs: Long) {
        val what = sensitiveKindName(context, kind)
        val title = context.getString(R.string.privacy_used_title, appLabel, what)
        val duration = formatBriefDuration(context, durationMs)
        val text = if (devices.isEmpty()) context.getString(R.string.privacy_used_text, duration)
        else context.getString(R.string.privacy_used_text_devices, duration, devices.joinToString(", "))
        post(context, id) {
            standalone(context, NotificationGate.CHANNEL_PRIVACY, id, title, text)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setAutoCancel(true)
                .build()
        }
    }

    fun controllerConnected(context: Context, sessionId: String, deviceName: String, route: RemoteHttpServer.Route) {
        val id = sessionNotifId(sessionId)
        val name = deviceName.ifBlank { context.getString(R.string.ui_unknown_device) }
        val routeLabel = when (route) {
            RemoteHttpServer.Route.LAN -> context.getString(R.string.ui_route_lan)
            RemoteHttpServer.Route.DIRECT -> context.getString(R.string.ui_route_p2p)
            else -> context.getString(R.string.ui_route_tailnet)
        }
        val disconnect = Intent(context, RemoteService::class.java)
            .setAction(RemoteService.ACTION_DISCONNECT)
            .putExtra(RemoteService.EXTRA_SESSION_ID, sessionId)
        post(context, id) {
            standalone(
                context,
                NotificationGate.CHANNEL_ACTIVITY,
                id,
                context.getString(R.string.alert_connected_title, name),
                context.getString(R.string.alert_connected_text, routeLabel),
            )
                .addAction(0, context.getString(R.string.ui_disconnect), serviceIntent(context, id, disconnect))
                .setAutoCancel(true)
                .build()
        }
    }

    fun controllerDisconnected(context: Context, sessionId: String, deviceName: String, durationMs: Long, apps: List<String>) {
        manager(context)?.let { runCatching { it.cancel(sessionNotifId(sessionId)) } }
        val id = nextAlertId()
        val name = deviceName.ifBlank { context.getString(R.string.ui_unknown_device) }
        val duration = formatBriefDuration(context, durationMs)
        val text = if (apps.isNotEmpty()) {
            val summary = apps.take(3).joinToString(" · ") + if (apps.size > 3) " +${apps.size - 3}" else ""
            context.getString(R.string.alert_disconnected_apps_text, duration, summary)
        } else {
            context.getString(R.string.alert_disconnected_text, duration)
        }
        post(context, id) {
            standalone(context, NotificationGate.CHANNEL_ACTIVITY, id, context.getString(R.string.alert_disconnected_title, name), text)
                .setAutoCancel(true)
                .build()
        }
    }

    fun cancelConnected(context: Context, sessionId: String) {
        val mgr = manager(context) ?: return
        runCatching { mgr.cancel(sessionNotifId(sessionId)) }
    }

    private fun sessionNotifId(sessionId: String): Int = 9000 + (sessionId.hashCode() and 0x7FFFFFFF) % 10_000

    private fun formatBriefDuration(context: Context, ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(1L)
        val minutes = (totalSeconds / 60L).toInt()
        val hours = minutes / 60
        return when {
            hours > 0 -> context.getString(R.string.duration_hours_minutes, hours, minutes % 60)
            minutes > 0 -> context.getString(R.string.duration_minutes, minutes)
            else -> context.getString(R.string.alert_duration_seconds, totalSeconds.toInt())
        }
    }

    private const val GROUP_PREFIX = "dd-alert-"
    private const val AUTH_ALERT_INTERVAL_MS = 30_000L
    private const val LEAK_ALERT_INTERVAL_MS = 15_000L
}
