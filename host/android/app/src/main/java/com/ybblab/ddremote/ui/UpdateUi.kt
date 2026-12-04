// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ybblab.ddremote.R
import com.ybblab.ddremote.ui.icons.RemoteIcons
import com.ybblab.ddremote.ui.theme.Ink
import com.ybblab.ddremote.ui.theme.StatusError
import com.ybblab.ddremote.update.ApkDownload
import com.ybblab.ddremote.update.HostRelease
import com.ybblab.ddremote.update.HostUpdates
import com.ybblab.ddremote.update.UpdateStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun UpdateRows(updates: HostUpdates) {
    val state by updates.state.collectAsStateWithLifecycle()
    val auto by updates.autoCheck.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var showing by remember { mutableStateOf<HostRelease?>(null) }
    fun show(release: HostRelease) {
        updates.markAnnounced(release.version)
        showing = release
    }
    val subtitle = when (state.status) {
        UpdateStatus.IDLE -> null
        UpdateStatus.CHECKING -> stringResource(R.string.update_checking)
        UpdateStatus.AVAILABLE -> stringResource(R.string.update_available, state.release?.version.orEmpty())
        UpdateStatus.CURRENT -> stringResource(R.string.update_current)
        UpdateStatus.NO_RELEASE -> stringResource(R.string.update_no_release)
        UpdateStatus.NO_ASSET -> stringResource(R.string.update_no_asset)
        UpdateStatus.UNSUPPORTED -> stringResource(R.string.update_unsupported)
        UpdateStatus.NETWORK -> stringResource(R.string.update_network)
        UpdateStatus.INVALID -> stringResource(R.string.update_invalid)
    }
    Card {
        ListRow(
            title = stringResource(R.string.update_check),
            subtitle = subtitle,
            leading = { IconTile(RemoteIcons.Refresh) },
            onClick = if (state.status == UpdateStatus.CHECKING) null else ({
                val release = state.release
                if (release != null) show(release)
                else scope.launch { updates.check().release?.let(::show) }
            }),
        ) {
            if (state.release != null) LiveDot(StatusError, listening = false)
            Chevron()
        }
        SettingDivider()
        ListRow(
            title = stringResource(R.string.update_auto),
            leading = { IconTile(RemoteIcons.Bolt) },
            onClick = { updates.setAuto(!auto) },
        ) { RemoteSwitch(auto, onCheckedChange = updates::setAuto) }
    }
    showing?.let { UpdateDialog(updates, it) { showing = null } }
}

@Composable
internal fun UpdateDialog(updates: HostUpdates, release: HostRelease, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val language = if (LocalConfiguration.current.locales[0].language == "zh") "zh" else "en"
    var job by remember { mutableStateOf<Job?>(null) }
    var downloaded by remember { mutableStateOf<File?>(null) }
    var message by remember { mutableStateOf<Int?>(null) }
    var received by remember { mutableLongStateOf(0L) }
    var attempt by remember { mutableIntStateOf(1) }
    val percent = (received.toDouble() / release.size * 100).toInt().coerceIn(0, 100)
    val close = { job?.cancel(); onClose() }

    suspend fun open(file: File) {
        message = when {
            !withContext(Dispatchers.IO) { updates.installer.verifies(file, release.version) } -> {
                if (file.exists()) R.string.update_invalid_apk else {
                    downloaded = null
                    R.string.update_open_failed
                }
            }
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) -> R.string.update_ready
            !updates.installer.canInstall -> if (updates.installer.requestPermission()) R.string.update_permission else R.string.update_open_failed
            updates.installer.open(file) -> R.string.update_ready
            else -> R.string.update_open_failed
        }
    }

    AlertDialog(
        onDismissRequest = close,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.update_title, release.version), style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(Formatter.formatShortFileSize(context, release.size), style = MaterialTheme.typography.labelMedium, color = Ink.secondary)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    release.notes.getValue(language).lineSequence().filter(String::isNotBlank).forEach { raw ->
                        val line = raw.trim().replace("**", "")
                        if (line.startsWith("### ")) {
                            Text(line.removePrefix("### "), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 5.dp))
                        } else {
                            Text(if (line.startsWith("- ")) "• ${line.removePrefix("- ")}" else line, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (job != null && downloaded == null) {
                    LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    Text(
                        if (attempt == 1) stringResource(R.string.update_progress, percent)
                        else stringResource(R.string.update_progress_retry, percent, attempt),
                        style = MaterialTheme.typography.bodySmall, color = Ink.secondary,
                    )
                }
                message?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = Ink.secondary) }
            }
        },
        confirmButton = {
            TextButton(enabled = job == null, onClick = {
                job = scope.launch {
                    try {
                        val file = downloaded
                        if (file != null) open(file)
                        else {
                            message = null
                            when (val result = updates.download(release) { bytes, tryNumber ->
                                received = bytes
                                attempt = tryNumber
                            }) {
                                is ApkDownload.Ready -> { downloaded = result.file; open(result.file) }
                                ApkDownload.Failed -> message = R.string.update_download_failed
                                ApkDownload.Integrity -> message = R.string.update_integrity
                                ApkDownload.InvalidApk -> message = R.string.update_invalid_apk
                            }
                        }
                    } finally { job = null }
                }
            }) {
                Text(stringResource(when {
                    downloaded != null -> R.string.update_install
                    message != null -> R.string.update_retry
                    else -> R.string.update_download
                }))
            }
        },
        dismissButton = {
            TextButton(onClick = close) {
                Text(stringResource(when {
                    job != null -> R.string.update_cancel
                    downloaded != null -> R.string.update_close
                    else -> R.string.update_later
                }))
            }
        },
    )
}
