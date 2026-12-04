// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.ui

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.ybblab.ddremote.R
import com.ybblab.ddremote.RemoteHttpServer
import com.ybblab.ddremote.tailnet.TailnetState
import com.ybblab.ddremote.ui.icons.RemoteIcons

/** The drawing for a controller, from the platform it reported. */
internal fun deviceIcon(platform: String): ImageVector = when (platform) {
    "macos", "linux", "chromeos" -> RemoteIcons.Laptop
    "windows" -> RemoteIcons.Monitor
    "ipados" -> RemoteIcons.Tablet
    "ios", "android" -> RemoteIcons.Smartphone
    else -> RemoteIcons.Laptop
}

/** A device as both ends show it: "Name (Model)", or just the name when there is no model or the name says it. */
@Composable
internal fun deviceLabel(name: String, model: String): String {
    val suffix = com.ybblab.ddremote.DeviceNames.modelSuffix(name, model)
    return if (suffix.isEmpty()) name else stringResource(R.string.ui_name_with_model, name, suffix)
}

/** The platform as people call it, or empty when the controller did not say. */
@Composable
internal fun platformName(platform: String): String = when (platform) {
    "macos" -> stringResource(R.string.ui_platform_mac)
    "windows" -> stringResource(R.string.ui_platform_windows)
    "linux" -> stringResource(R.string.ui_platform_linux)
    "ios" -> "iPhone"
    "ipados" -> "iPad"
    "android" -> stringResource(R.string.ui_platform_android)
    "chromeos" -> "ChromeOS"
    else -> ""
}

@Composable
internal fun clientName(client: String): String = if (client == "app") stringResource(R.string.ui_client_app) else ""

/** The controller platform and DD-Remote client, when reported. */
@Composable
internal fun deviceKind(platform: String, client: String): String =
    listOf(platformName(platform), clientName(client)).filter { it.isNotEmpty() }.joinToString(" · ")

@Composable
internal fun routeName(route: String): String = when (RemoteHttpServer.Route.of(route)) {
    RemoteHttpServer.Route.LAN -> stringResource(R.string.ui_route_lan)
    RemoteHttpServer.Route.DIRECT -> stringResource(R.string.ui_route_p2p)
    RemoteHttpServer.Route.TAILSCALE -> stringResource(R.string.ui_route_tailnet)
    null -> stringResource(R.string.ui_route_unknown)
}

/** "Today", "Yesterday" or the date, for grouping and for when a device was last seen. */
@Composable
internal fun dayName(t: Long): String {
    val context = LocalContext.current
    return when {
        DateUtils.isToday(t) -> stringResource(R.string.ui_today)
        DateUtils.isToday(t + DateUtils.DAY_IN_MILLIS) -> stringResource(R.string.ui_yesterday)
        else -> DateUtils.formatDateTime(context, t, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    }
}

/** The clock time of [t]. */
@Composable
internal fun clockTime(t: Long): String = android.text.format.DateFormat.getTimeFormat(LocalContext.current).format(t)

/** When something was last seen: the time today, otherwise the day; empty when unknown (0). */
@Composable
internal fun lastSeen(t: Long): String = when {
    t <= 0L -> ""
    DateUtils.isToday(t) -> clockTime(t)
    else -> dayName(t)
}

/** The name controllers see this phone by: its Tailscale name, else the name the owner gave the phone. */
internal fun phoneName(context: Context, tailnet: TailnetState): String =
    tailnet.dnsName.substringBefore('.').removePrefix("dd-remote-").ifEmpty {
        Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() } ?: Build.MODEL
    }
