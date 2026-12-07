// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ybblab.ddremote.R
import com.ybblab.ddremote.RemoteApp
import com.ybblab.ddremote.RemoteService
import com.ybblab.ddremote.tailnet.TailnetState
import com.ybblab.ddremote.ui.icons.RemoteIcons
import com.ybblab.ddremote.ui.theme.Ink
import com.ybblab.ddremote.ui.theme.StatusWarning

/**
 * When something does not connect: the phone checks what it can on its own, says what is wrong with a button to
 * fix it, and answers the common questions.
 */
@Composable
fun HelpScreen(app: RemoteApp, onBack: () -> Unit, onOpenAccess: () -> Unit, onOpenNetwork: () -> Unit) {
    val context = LocalContext.current
    val access by app.accessController.state.collectAsStateWithLifecycle()
    val snapshot by app.sessions.snapshot.collectAsStateWithLifecycle()
    val tailnet by app.tailnet.state.collectAsStateWithLifecycle()
    val accountless by app.accountless.state.collectAsStateWithLifecycle()
    val remoteEnabled by app.sessions.enabled.collectAsStateWithLifecycle()
    val starting by app.sessions.starting.collectAsStateWithLifecycle()
    val running = snapshot.state == RemoteService.State.RUNNING
    val online = remember(snapshot.state) {
        runCatching { context.getSystemService(android.net.ConnectivityManager::class.java)?.activeNetwork != null }.getOrDefault(false)
    }
    val crossNetworkReady = tailnet.status == TailnetState.Status.RUNNING ||
        accountless.status == TailnetState.Status.RUNNING

    SubScreen(stringResource(R.string.ui_help_title), onBack = onBack) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(emphasizeAppName(stringResource(R.string.ui_help_intro)), style = MaterialTheme.typography.bodyMedium, color = Ink.secondary,
                modifier = Modifier.padding(start = 16.dp, bottom = 12.dp))
            Card {
                Check(access.ready, R.string.ui_check_access_ok, R.string.ui_check_access_bad, R.string.ui_check_access_why,
                    R.string.ui_open_access, onOpenAccess)
                InsetDivider(48.dp)
                Check(
                    ok = running,
                    okTitle = R.string.ui_check_on_ok,
                    badTitle = if (remoteEnabled) R.string.ui_check_on_bad else R.string.ui_check_off_bad,
                    why = if (remoteEnabled) R.string.ui_check_on_why else R.string.ui_check_off_why,
                    action = when {
                        !remoteEnabled -> R.string.ui_turn_on_now
                        starting -> R.string.status_starting
                        else -> R.string.ui_retry
                    },
                ) {
                    if (!remoteEnabled) app.sessions.setEnabled(true) else app.sessions.retry()
                }
                InsetDivider(48.dp)
                Check(online, R.string.ui_check_wifi_ok, R.string.ui_check_wifi_bad, R.string.ui_check_wifi_why, null) {}
                InsetDivider(48.dp)
                Check(crossNetworkReady, R.string.ui_check_tailnet_ok, R.string.ui_check_tailnet_bad, R.string.ui_check_tailnet_why,
                    R.string.ui_group_connection, onOpenNetwork)
            }

            GroupTitle(stringResource(R.string.ui_faq), Modifier.padding(top = 24.dp))
            Card {
                Question(R.string.ui_faq_not_found_q, R.string.ui_faq_not_found_a)
                InsetDivider(14.dp)
                Question(R.string.ui_faq_reboot_q, R.string.ui_faq_reboot_a)
                InsetDivider(14.dp)
                Question(R.string.ui_faq_slow_q, R.string.ui_faq_slow_a)
                InsetDivider(14.dp)
                Question(R.string.ui_faq_app_q, R.string.ui_faq_app_a)
                InsetDivider(14.dp)
                Question(R.string.ui_faq_code_q, R.string.ui_faq_code_a)
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun Check(ok: Boolean, okTitle: Int, badTitle: Int, why: Int, action: Int?, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.Top) {
        Icon(if (ok) RemoteIcons.CheckCircle else RemoteIcons.Warning, null, tint = if (ok) Ink.live else StatusWarning,
            modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(stringResource(if (ok) okTitle else badTitle), style = if (ok) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                color = if (ok) Ink.secondary else Ink.primary)
            if (!ok) {
                Text(stringResource(why), style = MaterialTheme.typography.bodySmall, color = Ink.secondary, modifier = Modifier.padding(top = 2.dp))
                if (action != null) Box(Modifier.padding(top = 10.dp)) {
                    Surface(onClick = onAction, shape = CircleShape, color = MaterialTheme.colorScheme.onSurface) {
                        Text(stringResource(action), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Question(question: Int, answer: Int) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.animateContentSize()) {
        ListRow(stringResource(question), onClick = { open = !open }) {
            Icon(if (open) RemoteIcons.ChevronUp else RemoteIcons.ChevronDown, null, tint = Ink.secondary, modifier = Modifier.size(16.dp))
        }
        if (open) Text(emphasizeAppName(stringResource(answer)), style = MaterialTheme.typography.bodySmall, color = Ink.secondary,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp))
    }
}
