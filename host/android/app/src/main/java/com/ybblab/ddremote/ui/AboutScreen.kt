// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ybblab.ddremote.R
import com.ybblab.ddremote.RemoteApp
import com.ybblab.ddremote.update.HostUpdates
import com.ybblab.ddremote.ui.icons.RemoteIcons
import com.ybblab.ddremote.ui.theme.AppShapes
import com.ybblab.ddremote.ui.theme.Ink
import com.ybblab.ddremote.ui.theme.StatusError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Official website and open-source repository. */
private const val WEBSITE_HOST = "dd-remote.ybblab.com"
private const val WEBSITE_URL = "https://$WEBSITE_HOST"
private const val SOURCE_URL = "https://github.com/ybblab/DD-Remote"

/**
 * About DD-Remote: identity and version, read-only phone specs, official links & help, and a quiet
 * collapsible Advanced section (certificate security code & revoke all devices) kept out of the way until opened.
 */
@Composable
internal fun AboutScreen(
    app: RemoteApp,
    updates: HostUpdates,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenLicenses: () -> Unit,
) {
    val context = LocalContext.current
    val tailnet by app.tailnet.state.collectAsStateWithLifecycle()
    val icon = remember {
        runCatching { context.packageManager.getApplicationIcon(context.packageName).toBitmap(192, 192).asImageBitmap() }.getOrNull()
    }
    var advancedOpen by rememberSaveable { mutableStateOf(false) }
    var fingerprint by remember { mutableStateOf("") }
    var keyCode by remember { mutableStateOf("") }
    var confirmRevoke by remember { mutableStateOf(false) }
    LaunchedEffect(advancedOpen) {
        if (advancedOpen && fingerprint.isEmpty()) {
            fingerprint = app.sessions.fingerprint()
            keyCode = app.sessions.keyCode()
        }
    }
    if (confirmRevoke) ConfirmDialog(
        stringResource(R.string.revoke),
        stringResource(R.string.ui_revoke_all_note),
        stringResource(R.string.revoke),
        onConfirm = {
            confirmRevoke = false
            app.trust.revokeAll()
            Toast.makeText(context, R.string.revoked, Toast.LENGTH_SHORT).show()
        },
        onDismiss = { confirmRevoke = false },
    )

    SubScreen("", onBack = onBack) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (icon != null) Image(icon, null, Modifier.size(72.dp).clip(AppShapes.Card))
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge, color = Ink.primary,
                    modifier = Modifier.padding(top = 14.dp))
                Text(stringResource(R.string.ui_about_version, versionName(app)), style = MaterialTheme.typography.bodySmall,
                    color = Ink.secondary, modifier = Modifier.padding(top = 4.dp))
                Text(stringResource(R.string.ui_about_tagline), style = MaterialTheme.typography.bodySmall,
                    color = Ink.tertiary, modifier = Modifier.padding(top = 6.dp))
            }

            GroupTitle(stringResource(R.string.ui_group_this_phone))
            val name = phoneName(context, tailnet)
            InfoPanel {
                InfoSpecItem(
                    label = stringResource(R.string.ui_phone_name),
                    value = name,
                    onCopy = { copy(context, name, R.string.ui_copied) },
                )
                InfoPanelDivider()
                InfoSpecItem(
                    label = stringResource(R.string.ui_phone_model),
                    value = listOf(com.ybblab.ddremote.DeviceNames.manufacturer, Build.MODEL).filter { it.isNotEmpty() }.distinct().joinToString(" "),
                )
                InfoPanelDivider()
                InfoSpecItem(
                    label = stringResource(R.string.ui_phone_android),
                    value = "Android ${Build.VERSION.RELEASE}",
                )
            }

            Spacer(Modifier.height(22.dp))
            UpdateRows(updates)

            Spacer(Modifier.height(20.dp))
            Card {
                SettingRow(RemoteIcons.Globe, stringResource(R.string.ui_about_website), value = WEBSITE_HOST, onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(WEBSITE_URL))) }
                })
                SettingDivider()
                SettingRow(RemoteIcons.Help, stringResource(R.string.ui_help_short), onClick = onOpenHelp)
                SettingDivider()
                SettingRow(RemoteIcons.Code, stringResource(R.string.ui_about_source), value = "GitHub", onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE_URL))) }
                })
                SettingDivider()
                SettingRow(RemoteIcons.Shield, stringResource(R.string.ui_privacy_policy), onClick = onOpenPrivacy)
                SettingDivider()
                SettingRow(RemoteIcons.FileText, stringResource(R.string.ui_licenses), onClick = onOpenLicenses)
            }

            // Quiet collapsible Advanced section: hidden until opened by tapping.
            Spacer(Modifier.height(14.dp))
            Card {
                Column(Modifier.animateContentSize()) {
                    ListRow(
                        title = stringResource(R.string.ui_advanced),
                        subtitle = if (advancedOpen) null else stringResource(R.string.ui_advanced_collapsed_hint),
                        leading = { IconTile(RemoteIcons.Sliders) },
                        onClick = { advancedOpen = !advancedOpen },
                    ) {
                        Icon(
                            if (advancedOpen) RemoteIcons.ChevronUp else RemoteIcons.ChevronDown,
                            contentDescription = null,
                            tint = Ink.secondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (advancedOpen) {
                        InsetDivider(14.dp)
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            InfoPanel {
                                if (keyCode.isNotEmpty()) {
                                    InfoSpecItem(
                                        label = stringResource(R.string.ui_key_verify_code),
                                        value = keyCode,
                                        hint = stringResource(R.string.ui_key_verify_hint),
                                        monospace = true,
                                        onCopy = { copy(context, keyCode, R.string.ui_copied) },
                                    )
                                    InfoPanelDivider()
                                }
                                InfoSpecItem(
                                    label = stringResource(R.string.ui_fingerprint),
                                    value = fingerprint.ifEmpty { "…" },
                                    hint = stringResource(R.string.ui_fingerprint_note),
                                    monospace = true,
                                    onCopy = if (fingerprint.isNotEmpty()) ({ copy(context, fingerprint, R.string.ui_copied) }) else null,
                                )
                            }
                            DangerSoftButton(
                                text = stringResource(R.string.revoke),
                                icon = RemoteIcons.Ban,
                                onClick = { confirmRevoke = true },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

/** What the app keeps, where it goes, and who sees it, in plain words. Written for this app as it is. */
@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) {
    val sections = listOf(
        R.string.ui_privacy_s1_title to R.string.ui_privacy_s1,
        R.string.ui_privacy_s2_title to R.string.ui_privacy_s2,
        R.string.ui_privacy_s3_title to R.string.ui_privacy_s3,
        R.string.ui_privacy_s4_title to R.string.ui_privacy_s4,
        R.string.ui_privacy_s5_title to R.string.ui_privacy_s5,
    )
    SubScreen(stringResource(R.string.ui_privacy_policy), onBack = onBack) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.ui_privacy_intro), style = MaterialTheme.typography.bodyMedium, color = Ink.secondary)
            sections.forEach { (title, body) ->
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = Ink.primary, modifier = Modifier.padding(top = 24.dp))
                Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = Ink.primary, modifier = Modifier.padding(top = 6.dp))
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

/** This app's license and the notices of what it ships, read from the copies inside the app. */
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var open by remember { mutableStateOf<String?>(null) }
    val files by produceState(emptyList<String>()) {
        value = withContext(Dispatchers.IO) { context.assets.list("licenses")?.sorted().orEmpty() }
    }
    val current = open
    if (current != null) {
        androidx.activity.compose.BackHandler { open = null }
        val text by produceState("", current) {
            value = withContext(Dispatchers.IO) { runCatching { context.assets.open("licenses/$current").bufferedReader().readText() }.getOrDefault("") }
        }
        SubScreen(current.removeSuffix(".txt"), onBack = { open = null }) { padding ->
            Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(text, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = Ink.primary)
                Spacer(Modifier.height(32.dp))
            }
        }
        return
    }
    SubScreen(stringResource(R.string.ui_licenses), onBack = onBack) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Card {
                files.forEachIndexed { i, file ->
                    if (i > 0) InsetDivider(14.dp)
                    ListRow(file.removeSuffix(".txt"), onClick = { open = file }) { Chevron() }
                }
            }
            GroupFooter(stringResource(R.string.ui_licenses_note))
        }
    }
}
