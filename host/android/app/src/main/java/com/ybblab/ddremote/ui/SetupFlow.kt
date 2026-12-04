// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ybblab.ddremote.NotificationGate
import com.ybblab.ddremote.R
import com.ybblab.ddremote.RemoteApp
import com.ybblab.ddremote.tailnet.TailnetManager
import com.ybblab.ddremote.tailnet.TailnetState
import com.ybblab.ddremote.ui.icons.RemoteIcons
import com.ybblab.ddremote.ui.theme.AppShapes
import com.ybblab.ddremote.ui.theme.Ink
import com.ybblab.ddremote.ui.theme.StatusWarning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val SETUP_STEPS = 5

// Shared vertical and horizontal rhythm for every guided setup page so headings, cards, notes,
// step indicators and bottom buttons align cleanly along one 20dp grid.
internal val SETUP_PADDING = 20.dp
internal val SETUP_TOP_PADDING = 8.dp
internal val SETUP_BUTTON_HEIGHT = 46.dp

/** Compact step progress pinned to the top app bar's trailing edge, aligned with the 20dp page grid. */
@Composable
internal fun SetupStepIndicator(step: Int) {
    Row(
        modifier = Modifier.padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(SETUP_STEPS) { i ->
            val current = i + 1 == step
            val done = i + 1 < step
            val width by animateDpAsState(
                targetValue = if (current) 16.dp else 5.dp,
                animationSpec = tween(220),
                label = "stepDotW",
            )
            Box(
                Modifier
                    .size(width = width, height = 5.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            current -> Ink.primary
                            done -> Ink.primary.copy(alpha = 0.48f)
                            else -> Ink.primary.copy(alpha = 0.16f)
                        }
                    )
            )
        }
        Text(
            stringResource(R.string.ui_step_count, step, SETUP_STEPS),
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
            color = Ink.secondary,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** A step page's top: a quiet step label, a clear page title, and a short one- or two-line summary. */
@Composable
fun StepHeader(step: Int, name: String, title: String, description: String) {
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Text(
            stringResource(R.string.ui_step_label, step, name),
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = Ink.secondary,
        )
        Text(
            title,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 22.sp,
                lineHeight = 29.sp,
                letterSpacing = (-0.3).sp,
                lineBreak = LineBreak.Heading,
            ),
            color = Ink.primary,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            emphasizeAppName(description),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
            ),
            color = Ink.secondary,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** Flush-aligned group heading for guided setup pages, sitting cleanly on the 20dp grid. */
@Composable
internal fun SetupGroupTitle(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = Ink.secondary,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}

/** Flush-aligned explanatory note beneath a card in guided setup pages. */
@Composable
internal fun SetupFooter(text: String, warning: Boolean = false, modifier: Modifier = Modifier) {
    Text(
        if (warning) androidx.compose.ui.text.AnnotatedString(text) else emphasizeAppName(text),
        style = MaterialTheme.typography.bodySmall.copy(
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
        ),
        color = if (warning) StatusWarning else Ink.secondary,
        modifier = modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 8.dp),
    )
}

/** Unified bottom action dock for guided setup pages with consistent margins and optional quiet skip action. */
@Composable
internal fun SetupBottomBar(
    primaryText: String,
    filled: Boolean = true,
    enabled: Boolean = true,
    busy: Boolean = false,
    onPrimary: () -> Unit,
    secondaryText: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .padding(bottom = if (secondaryText != null) 4.dp else 6.dp),
    ) {
        BottomAction(
            text = primaryText,
            filled = filled,
            enabled = enabled,
            busy = busy,
            horizontalPadding = SETUP_PADDING,
            height = SETUP_BUTTON_HEIGHT,
            includeNavPadding = false,
            onClick = onPrimary,
        )
        if (secondaryText != null && onSecondary != null) {
            Box(Modifier.fillMaxWidth().padding(bottom = 6.dp), contentAlignment = Alignment.Center) {
                ActionText(secondaryText, color = Ink.secondary, onClick = onSecondary)
            }
        }
    }
}

/** The app's icon and its name. */
@Composable
fun Brand(large: Boolean = false) {
    val icon = rememberAppIcon()
    Row(verticalAlignment = Alignment.CenterVertically) {
        icon?.let {
            Image(
                it,
                null,
                Modifier
                    .size(if (large) 44.dp else 34.dp)
                    .clip(AppShapes.Large)
                    .border(0.5.dp, Ink.cardBorder, AppShapes.Large),
            )
        }
        Spacer(Modifier.width(if (large) 12.dp else 10.dp))
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = if (large) 17.sp else 15.5.sp,
                lineHeight = if (large) 22.sp else 20.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = Ink.primary,
        )
    }
}

/** The first page on a new install: balanced editorial spacing, crisp hierarchy, and restrained device strip. */
@Composable
fun WelcomeScreen(onStart: () -> Unit) {
    SubScreen("", onBack = null, bottomBar = {
        SetupBottomBar(primaryText = stringResource(R.string.ui_welcome_start), onPrimary = onStart)
    }) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val minHeight = maxHeight
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = minHeight)
                    .padding(horizontal = SETUP_PADDING),
            ) {
                Spacer(Modifier.weight(0.85f).heightIn(min = 24.dp))
                Brand(large = true)
                Text(
                    stringResource(R.string.ui_welcome_title),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 24.sp,
                        lineHeight = 32.sp,
                        letterSpacing = (-0.4).sp,
                        lineBreak = LineBreak.Heading,
                    ),
                    color = Ink.primary,
                    modifier = Modifier.padding(top = 24.dp),
                )
                Text(
                    stringResource(R.string.ui_welcome_body),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                    ),
                    color = Ink.secondary,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Surface(
                    shape = AppShapes.Large,
                    color = Ink.fill,
                    border = BorderStroke(0.5.dp, Ink.cardBorder),
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 11.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val kinds = listOf(
                            RemoteIcons.Laptop to R.string.ui_kind_computer,
                            RemoteIcons.Tablet to R.string.ui_kind_tablet,
                            RemoteIcons.Smartphone to R.string.ui_kind_phone,
                        )
                        kinds.forEachIndexed { index, (icon, name) ->
                            if (index > 0) {
                                Box(Modifier.width(0.5.dp).height(14.dp).background(MaterialTheme.colorScheme.outlineVariant))
                            }
                            Row(
                                Modifier.weight(1f),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(icon, null, tint = Ink.primary, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    stringResource(name),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = Ink.primary,
                                )
                            }
                        }
                    }
                }
                Column(Modifier.padding(top = 30.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    WelcomeFeature(RemoteIcons.Layers, R.string.ui_feature_private_title, R.string.ui_feature_private_desc)
                    WelcomeFeature(RemoteIcons.Bolt, R.string.ui_feature_direct_title, R.string.ui_feature_direct_desc)
                    WelcomeFeature(RemoteIcons.Shield, R.string.ui_feature_yours_title, R.string.ui_feature_yours_desc)
                }
                Spacer(Modifier.weight(1.35f).heightIn(min = 24.dp))
            }
        }
    }
}

@Composable
private fun WelcomeFeature(icon: ImageVector, title: Int, desc: Int) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(
            modifier = Modifier.padding(top = 2.dp).size(34.dp),
            shape = AppShapes.Control,
            color = Ink.fill,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Ink.primary, modifier = Modifier.size(17.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(title),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp, lineHeight = 20.sp),
                color = Ink.primary,
            )
            Text(
                stringResource(desc),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
                color = Ink.secondary,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

@Composable
internal fun NumberedLine(number: Int, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(22.dp).background(Ink.fill, CircleShape), contentAlignment = Alignment.Center) {
            Text(number.toString(), style = MaterialTheme.typography.labelMedium, color = Ink.secondary)
        }
        Spacer(Modifier.width(10.dp))
        Text(emphasizeAppName(text), style = MaterialTheme.typography.bodyMedium, color = Ink.primary, modifier = Modifier.padding(top = 1.dp))
    }
}

/** Tailscale setup with the same login choices available in connection settings. */
@Composable
fun TailnetScreen(app: RemoteApp, onBack: () -> Unit, onNext: () -> Unit) {
    val state by app.tailnet.state.collectAsStateWithLifecycle()
    val running = state.status == TailnetState.Status.RUNNING
    SubScreen(
        title = "",
        onBack = onBack,
        actions = { SetupStepIndicator(2) },
        bottomBar = {
            SetupBottomBar(
                primaryText = stringResource(if (running) R.string.ui_next else R.string.ui_tailnet_skip),
                filled = running,
                onPrimary = onNext,
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SETUP_PADDING, vertical = SETUP_TOP_PADDING),
        ) {
            StepHeader(
                step = 2,
                name = stringResource(R.string.ui_step_name_tailnet),
                title = stringResource(R.string.ui_remote_step_title),
                description = stringResource(R.string.ui_tailnet_what_body),
            )
            SetupGroupTitle(stringResource(R.string.ui_tailnet_login_methods)) {
                if (!running) {
                    Text(
                        stringResource(R.string.ui_tailnet_any_one),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = Ink.secondary,
                    )
                }
            }
            Card {
                if (running) {
                    ListRow(
                        stringResource(R.string.ui_tailnet_row),
                        subtitle = stringResource(R.string.ui_tailnet_signed_in),
                        leading = { IconTile(RemoteIcons.Globe) },
                    ) { DoneMark() }
                } else TailnetSignInChoices(app.tailnet, state)
            }
            SetupFooter(stringResource(if (running) R.string.ui_tailnet_running_note else R.string.ui_tailnet_same_account))
            Spacer(Modifier.height(24.dp))
        }
    }
}

private enum class TailnetLogin(val icon: ImageVector, val title: Int, val description: Int) {
    BROWSER(RemoteIcons.Globe, R.string.ui_tailnet_open_browser, R.string.ui_tailnet_browser_desc),
    QR(RemoteIcons.QrCode, R.string.ui_tailnet_qr, R.string.ui_tailnet_qr_desc),
    COMPUTER(RemoteIcons.Laptop, R.string.ui_tailnet_copy, R.string.ui_tailnet_copy_desc),
}

@Composable
internal fun TailnetSignInChoices(manager: TailnetManager, state: TailnetState) {
    val context = LocalContext.current
    var method by rememberSaveable { mutableStateOf<TailnetLogin?>(null) }
    var openBrowser by rememberSaveable { mutableStateOf(false) }
    val loginUrl = state.loginUrl.takeIf { state.status == TailnetState.Status.NEEDS_LOGIN }
    val waiting = state.status == TailnetState.Status.STARTING ||
        (state.status == TailnetState.Status.NEEDS_LOGIN && loginUrl == null)

    LaunchedEffect(loginUrl, openBrowser) {
        if (openBrowser && loginUrl != null) {
            openBrowser = false
            if (!openUrl(context, loginUrl)) {
                Toast.makeText(context, R.string.ui_tailnet_browser_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    TailnetLogin.entries.forEachIndexed { index, option ->
        if (index > 0) InsetDivider(55.dp)
        val selected = method == option
        val expanded = selected && option != TailnetLogin.BROWSER && loginUrl != null
        ListRow(
            title = stringResource(option.title), subtitle = stringResource(option.description),
            leading = { IconTile(option.icon) },
            onClick = if (manager.available) ({
                method = if (expanded) null else option
                openBrowser = option == TailnetLogin.BROWSER
                if (loginUrl == null && !waiting) {
                    if (state.status == TailnetState.Status.ERROR) manager.stop()
                    if (manager.enabled) manager.start() else manager.enabled = true
                }
            }) else null,
        ) {
            when {
                selected && waiting -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Ink.primary)
                expanded -> Icon(RemoteIcons.ChevronUp, null, Modifier.size(16.dp), tint = Ink.secondary)
                manager.available -> Chevron()
            }
        }
        if (expanded) {
            if (option == TailnetLogin.QR) TailnetQrLink(loginUrl)
            else Box(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
                SecondaryButton(stringResource(R.string.ui_tailnet_copy_short), icon = RemoteIcons.Link) {
                    copy(context, loginUrl, R.string.tailnet_link_copied, sensitive = true)
                }
            }
        }
    }
    if (state.status == TailnetState.Status.ERROR || state.status == TailnetState.Status.UNAVAILABLE) {
        Box(Modifier.padding(bottom = 10.dp)) {
            GroupFooter(tailnetStatusText(state, manager.enabled), warning = true)
        }
    }
}

@Composable
private fun TailnetQrLink(loginUrl: String) {
    key(loginUrl) {
        val bitmap by produceState<android.graphics.Bitmap?>(null) {
            value = withContext(Dispatchers.Default) { generateQrBitmap(loginUrl) }
        }
        Column(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val image = bitmap
            if (image == null) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Surface(shape = AppShapes.Control, color = Color.White, border = BorderStroke(0.5.dp, Ink.cardBorder)) {
                Image(image.asImageBitmap(), stringResource(R.string.ui_tailnet_qr), Modifier.padding(10.dp).size(176.dp))
            }
            Text(stringResource(R.string.ui_tailnet_qr_help), style = MaterialTheme.typography.bodySmall,
                color = Ink.secondary, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun NotificationSetupScreen(onBack: () -> Unit, onNext: () -> Unit) {
    val context = LocalContext.current
    var ready by remember { mutableStateOf(NotificationGate.ready(context)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ready = NotificationGate.ready(context) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        asked = true
        ready = NotificationGate.ready(context)
    }
    SubScreen(
        title = "",
        onBack = onBack,
        actions = { SetupStepIndicator(4) },
        bottomBar = {
            SetupBottomBar(
                primaryText = stringResource(
                    when {
                        ready -> R.string.ui_next
                        !asked && NotificationGate.needsPermission(context) -> R.string.ui_state_notifications_fix
                        else -> R.string.ui_open_settings
                    }
                ),
                onPrimary = {
                    when {
                        ready -> onNext()
                        !asked && NotificationGate.needsPermission(context) -> launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else -> runCatching { context.startActivity(NotificationGate.settingsIntent(context)) }
                    }
                },
                secondaryText = if (!ready) stringResource(R.string.ui_setup_notifications_later) else null,
                onSecondary = if (!ready) onNext else null,
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SETUP_PADDING, vertical = SETUP_TOP_PADDING),
        ) {
            StepHeader(
                step = 4,
                name = stringResource(R.string.ui_step_name_notifications),
                title = stringResource(R.string.ui_setup_notifications_title),
                description = stringResource(R.string.ui_setup_notifications_desc),
            )
            if (ready) {
                Card {
                    ListRow(
                        stringResource(R.string.ui_setup_notifications_ready),
                        leading = { IconTile(RemoteIcons.Notifications) },
                    ) { DoneMark() }
                }
                Spacer(Modifier.height(22.dp))
            }
            SetupGroupTitle(stringResource(R.string.ui_setup_notifications_what))
            InfoPanel {
                InfoRuleItem(
                    stringResource(R.string.ui_setup_notifications_r1_title),
                    stringResource(R.string.ui_setup_notifications_r1_desc),
                )
                InfoPanelDivider()
                InfoRuleItem(
                    stringResource(R.string.ui_setup_notifications_r2_title),
                    stringResource(R.string.ui_setup_notifications_r2_desc),
                )
                InfoPanelDivider()
                InfoRuleItem(
                    stringResource(R.string.ui_setup_notifications_r3_title),
                    stringResource(R.string.ui_setup_notifications_r3_desc),
                )
            }
            if (!ready) SetupFooter(stringResource(R.string.ui_setup_notifications_requirement))
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
internal fun tailnetStatusText(state: TailnetState, enabled: Boolean): String = when (state.status) {
    TailnetState.Status.UNAVAILABLE -> stringResource(R.string.tailnet_unavailable)
    TailnetState.Status.OFF -> stringResource(if (enabled) R.string.tailnet_starting else R.string.ui_tailnet_off)
    TailnetState.Status.STARTING -> stringResource(R.string.tailnet_starting)
    TailnetState.Status.NEEDS_LOGIN -> stringResource(R.string.ui_tailnet_needs_login)
    TailnetState.Status.RUNNING -> stringResource(R.string.ui_tailnet_signed_in)
    TailnetState.Status.ERROR -> stringResource(R.string.tailnet_error, state.message)
}

/**
 * The last step: which apps may be opened and what to do on the controlling device. Remote then comes on by
 * itself, as it does from here on whenever it can.
 */
@Composable
fun ReadyScreen(app: RemoteApp, onBack: () -> Unit, onOpenApps: () -> Unit, onDone: () -> Unit) {
    SubScreen(
        title = "",
        onBack = onBack,
        actions = { SetupStepIndicator(5) },
        bottomBar = {
            SetupBottomBar(primaryText = stringResource(R.string.ui_start_using), onPrimary = onDone)
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SETUP_PADDING, vertical = SETUP_TOP_PADDING),
        ) {
            StepHeader(
                step = 5,
                name = stringResource(R.string.ui_step_name_ready),
                title = stringResource(R.string.ui_ready_title),
                description = stringResource(R.string.ui_ready_desc),
            )
            SetupGroupTitle(stringResource(R.string.ui_apps_group))
            Card {
                ListRow(stringResource(R.string.ui_apps_row), leading = { IconTile(RemoteIcons.Apps) }, onClick = onOpenApps) {
                    TrailingValue(appsScope(app)); Chevron()
                }
            }
            SetupFooter(stringResource(R.string.ui_apps_note))
            SetupGroupTitle(stringResource(R.string.ui_setup_remote_input), Modifier.padding(top = 24.dp))
            Card { RemoteKeyboardSetting() }
            SetupFooter(stringResource(R.string.ui_setup_remote_input_note))
            SetupGroupTitle(stringResource(R.string.ui_ready_on_other), Modifier.padding(top = 24.dp))
            Card(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 4.dp)) {
                TimelineStep(1, R.string.ui_ready_how1, R.string.ui_ready_how1_desc, last = false)
                TimelineStep(2, R.string.ui_ready_how2, R.string.ui_ready_how2_desc, last = false)
                TimelineStep(3, R.string.ui_ready_how3, R.string.ui_ready_how3_desc, last = true)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** One numbered step with a line down to the next. */
@Composable
private fun TimelineStep(number: Int, title: Int, desc: Int, last: Boolean) {
    Row(Modifier.height(IntrinsicSize.Min)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(24.dp).border(1.5.dp, Ink.primary, CircleShape), contentAlignment = Alignment.Center) {
                Text(number.toString(), style = MaterialTheme.typography.labelLarge, color = Ink.primary)
            }
            if (!last) Box(Modifier.padding(vertical = 6.dp).width(1.dp).weight(1f).background(MaterialTheme.colorScheme.outlineVariant))
        }
        Column(Modifier.padding(start = 14.dp, bottom = if (last) 14.dp else 20.dp)) {
            Text(
                stringResource(title),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = Ink.primary,
            )
            Text(
                stringResource(desc),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 18.sp),
                color = Ink.secondary,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

@Composable
internal fun appsScope(app: RemoteApp): String =
    if (app.appPolicy.allowsAll()) stringResource(R.string.ui_apps_all_count)
    else stringResource(R.string.ui_apps_count, app.appPolicy.allowedPackages().size)

/** A round coloured dot telling a state: green for working, amber for attention, grey for off. */
@Composable
internal fun StateDot(color: androidx.compose.ui.graphics.Color, size: androidx.compose.ui.unit.Dp = 8.dp) {
    Box(Modifier.size(size).background(color, CircleShape))
}

internal fun openUrl(context: Context, url: String): Boolean =
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

internal fun copy(context: Context, text: String, toast: Int, sensitive: Boolean = false) {
    val clip = ClipData.newPlainText("dd-remote", text)
    if (sensitive) {
        clip.description.extras = android.os.PersistableBundle().apply {
            putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
    Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
}

@Composable
internal fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { androidx.compose.material3.TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
    )
}
