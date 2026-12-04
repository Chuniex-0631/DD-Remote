// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.ui

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.ybblab.ddremote.R
import com.ybblab.ddremote.RemoteInputMethod
import com.ybblab.ddremote.ui.icons.RemoteIcons

@Composable
internal fun RemoteKeyboardSetting() {
    val context = LocalContext.current
    var status by remember(context) { mutableIntStateOf(keyboardStatus(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                status = keyboardStatus(context)
            }
        }
        val resolver = context.contentResolver
        resolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ENABLED_INPUT_METHODS), false, observer)
        resolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.DEFAULT_INPUT_METHOD), false, observer)
        status = keyboardStatus(context)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    SettingRow(
        RemoteIcons.MessageCheck,
        stringResource(R.string.remote_input_name),
        value = stringResource(status),
        onClick = { RemoteInputMethod.openSettings(context) },
    )
}

private fun keyboardStatus(context: Context): Int = when {
    RemoteInputMethod.selected(context) -> R.string.remote_input_selected
    RemoteInputMethod.enabled(context) -> R.string.remote_input_select
    else -> R.string.remote_input_disabled
}
