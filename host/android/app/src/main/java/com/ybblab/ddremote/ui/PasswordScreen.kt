// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.ui

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ybblab.ddremote.AccessLock
import com.ybblab.ddremote.ConnectionLog
import com.ybblab.ddremote.R
import com.ybblab.ddremote.RemoteApp
import com.ybblab.ddremote.ui.icons.RemoteIcons
import com.ybblab.ddremote.ui.theme.AppShapes
import com.ybblab.ddremote.ui.theme.Ink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Sets or changes the mandatory password after local owner verification. */
@Composable
fun PasswordScreen(app: RemoteApp, onBack: () -> Unit, setup: Boolean = false, onNext: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val set by app.lock.isSet.collectAsStateWithLifecycle()
    var entering by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    var needsScreenLock by remember { mutableStateOf(false) }
    val checkTitle = stringResource(R.string.ui_owner_check)
    val editPassword: () -> Unit = {
        if (context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true) {
            confirmOwner(context, checkTitle) { entering = true }
        } else needsScreenLock = true
    }

    if (needsScreenLock) {
        ConfirmDialog(
            stringResource(R.string.ui_password_screen_lock), stringResource(R.string.ui_password_screen_lock_desc),
            stringResource(R.string.ui_open_settings),
            onConfirm = {
                needsScreenLock = false
                context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
            },
            onDismiss = { needsScreenLock = false },
        )
    }

    if (entering) {
        val leaveEntry = { entering = false; saveFailed = false }
        BackHandler { if (!saving) leaveEntry() }
        PasswordEntry(
            changing = set,
            setup = setup,
            busy = saving,
            saveFailed = saveFailed,
            onBack = { if (!saving) leaveEntry() },
        ) { password ->
            if (!saving) {
                saving = true
                saveFailed = false
                val changing = set
                scope.launch {
                    try {
                        withContext(Dispatchers.Default) {
                            app.lock.set(password)
                            runCatching {
                                app.connectionLog.append(ConnectionLog.Type.PASSWORD,
                                    JSONObject().put("action", if (changing) "changed" else "set"))
                            }.onFailure { Log.e("DDRemote", "Could not record the access password update", it) }
                        }
                        Toast.makeText(context, if (changing) R.string.ui_password_changed_toast else R.string.ui_password_on_toast,
                            Toast.LENGTH_SHORT).show()
                        leaveEntry()
                        app.sessions.retry()
                        if (setup) onNext()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        saveFailed = true
                    } finally {
                        saving = false
                    }
                }
            }
        }
        return
    }

    SubScreen(
        title = if (setup) "" else stringResource(R.string.ui_password_title),
        onBack = onBack,
        actions = { if (setup) SetupStepIndicator(3) },
        bottomBar = {
            if (setup) {
                SetupBottomBar(
                    primaryText = stringResource(if (set) R.string.ui_next else R.string.ui_password_new_title),
                    onPrimary = if (set) onNext else editPassword,
                )
            }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (setup) SETUP_PADDING else 16.dp, vertical = if (setup) SETUP_TOP_PADDING else 12.dp),
        ) {
            if (setup) {
                StepHeader(
                    step = 3,
                    name = stringResource(R.string.ui_step_name_password),
                    title = stringResource(R.string.ui_password_new_title),
                    description = stringResource(R.string.ui_password_note),
                )
            } else {
                Card {
                    SettingRow(RemoteIcons.Lock, stringResource(if (set) R.string.ui_password_change else R.string.ui_password_new_title),
                        onClick = editPassword) { Chevron() }
                }
                GroupFooter(stringResource(R.string.ui_password_note))
            }
            if (setup) SetupGroupTitle(stringResource(R.string.ui_password_rules_title))
            else GroupTitle(stringResource(R.string.ui_password_rules_title), Modifier.padding(top = 24.dp))
            InfoPanel {
                InfoRuleItem(stringResource(R.string.ui_password_rule_wait), stringResource(R.string.ui_password_rule_wait_desc))
                InfoPanelDivider()
                InfoRuleItem(stringResource(R.string.ui_password_rule_remove), stringResource(R.string.ui_password_rule_remove_desc))
                InfoPanelDivider()
                InfoRuleItem(stringResource(R.string.ui_password_rule_alert), stringResource(R.string.ui_password_rule_alert_desc))
            }
            if (setup) SetupFooter(stringResource(R.string.ui_password_forgot))
            else GroupFooter(stringResource(R.string.ui_password_forgot))
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PasswordEntry(
    changing: Boolean,
    setup: Boolean,
    busy: Boolean,
    saveFailed: Boolean,
    onBack: () -> Unit,
    onDone: (String) -> Unit,
) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val submit = {
        if (!busy) {
            error = when (AccessLock.problem(first)) {
                AccessLock.Problem.LENGTH -> R.string.ui_password_length
                AccessLock.Problem.SIMPLE -> R.string.ui_password_simple
                null -> if (first != second) R.string.ui_password_mismatch else null
            }
            if (error == null) onDone(first)
        }
    }
    val horizontal = if (setup) SETUP_PADDING else 16.dp
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Ink.primary,
        unfocusedBorderColor = Ink.cardBorder,
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Ink.fill,
        cursorColor = Ink.primary,
        focusedLabelColor = Ink.primary,
        unfocusedLabelColor = Ink.secondary,
    )
    val transformation = if (visible) VisualTransformation.None else PasswordVisualTransformation()
    val pageTitle = stringResource(if (changing) R.string.ui_password_change_title else R.string.ui_password_new_title)
    SubScreen(
        title = if (setup) "" else pageTitle,
        onBack = onBack,
        actions = { if (setup) SetupStepIndicator(3) },
        bottomBar = {
            Box(Modifier.imePadding()) {
                BottomAction(
                    text = stringResource(R.string.ui_password_save),
                    enabled = !busy,
                    busy = busy,
                    horizontalPadding = horizontal,
                    height = if (setup) SETUP_BUTTON_HEIGHT else 44.dp,
                ) { submit() }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = horizontal, vertical = SETUP_TOP_PADDING),
        ) {
            if (setup) {
                Text(
                    pageTitle,
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 22.sp,
                        lineHeight = 29.sp,
                        letterSpacing = (-0.3).sp,
                        lineBreak = LineBreak.Heading,
                    ),
                    color = Ink.primary,
                    modifier = Modifier.padding(bottom = 18.dp),
                )
            }
            Card {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = first,
                        onValueChange = { first = it.filterNot(Char::isISOControl); error = null },
                        singleLine = true,
                        enabled = !busy,
                        shape = AppShapes.Control,
                        colors = fieldColors,
                        textStyle = MaterialTheme.typography.bodyLarge,
                        label = { Text(stringResource(R.string.ui_password_field)) },
                        visualTransformation = transformation,
                        trailingIcon = {
                            IconButton(onClick = { visible = !visible }) {
                                Icon(
                                    if (visible) RemoteIcons.EyeOff else RemoteIcons.Eye,
                                    contentDescription = stringResource(if (visible) R.string.ui_password_hide else R.string.ui_password_show),
                                    tint = Ink.secondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                    OutlinedTextField(
                        value = second,
                        onValueChange = { second = it.filterNot(Char::isISOControl); error = null },
                        singleLine = true,
                        enabled = !busy,
                        shape = AppShapes.Control,
                        colors = fieldColors,
                        textStyle = MaterialTheme.typography.bodyLarge,
                        label = { Text(stringResource(R.string.ui_password_again)) },
                        visualTransformation = transformation,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            val message = error ?: if (saveFailed) R.string.ui_password_save_failed else null
            if (setup) SetupFooter(stringResource(message ?: R.string.ui_password_hint), warning = message != null)
            else GroupFooter(stringResource(message ?: R.string.ui_password_hint), warning = message != null)
        }
    }
}

/** Verifies the owner with a secure screen lock or biometrics before [onConfirmed]. */
internal fun confirmOwner(
    context: Context,
    title: String,
    onCancelled: () -> Unit = {},
    onConfirmed: () -> Unit,
) {
    val keyguard = context.getSystemService(KeyguardManager::class.java)
    if (keyguard?.isDeviceSecure != true) {
        onCancelled()
        return
    }
    val started = runCatching {
        BiometricPrompt.Builder(context)
            .setTitle(title)
            .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
            .build()
            .authenticate(CancellationSignal(), context.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onConfirmed()
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) = onCancelled()
            })
    }
    if (started.isFailure) onCancelled()
}

/** The access password's state in a word, for the settings row. */
@Composable
internal fun passwordState(app: RemoteApp): String {
    val set by app.lock.isSet.collectAsStateWithLifecycle()
    return stringResource(if (set) R.string.ui_password_on else R.string.ui_password_pending)
}
