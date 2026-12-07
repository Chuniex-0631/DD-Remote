// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.ui

import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ybblab.ddremote.access.AccessController
import com.ybblab.ddremote.adb.AirModePairingManager.PairingState
import com.ybblab.ddremote.adb.messageRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import com.ybblab.ddremote.ui.theme.AppShapes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.ybblab.ddremote.PairingTileService
import com.ybblab.ddremote.R
import com.ybblab.ddremote.ui.icons.RemoteIcons
import com.ybblab.ddremote.ui.theme.Ink

private enum class SetupPairingWay(val title: Int, val description: Int, val icon: ImageVector) {
    NOTIFICATION(R.string.ui_setup_pair_notification, R.string.ui_setup_pair_notification_desc, RemoteIcons.Notifications),
    TILE(R.string.ui_setup_pair_tile, R.string.pairing_method_tile_desc, RemoteIcons.Tiles),
    SPLIT(R.string.ui_setup_pair_split, R.string.ui_setup_pair_split_desc, RemoteIcons.SplitScreen),
}

@Composable
internal fun SetupWirelessScreen(
    controller: AccessController,
    onBack: () -> Unit,
    onPair: () -> Unit,
    onOpenWirelessDebugging: () -> Unit,
    onEnterPairingCode: () -> Unit,
    onNext: () -> Unit,
) {
    var way by rememberSaveable { mutableStateOf<SetupPairingWay?>(null) }
    val state by controller.state.collectAsStateWithLifecycle()
    val waiting = state.pairingState == PairingState.DISCOVERING || state.pairingState == PairingState.AWAITING_CODE
    val busy = state.pairingState == PairingState.PAIRING || state.pairingState == PairingState.CONNECTING
    val back = {
        if (way == null) onBack()
        else {
            if (way == SetupPairingWay.NOTIFICATION && waiting) controller.cancelPairing()
            way = null
        }
    }
    BackHandler(enabled = way != null, onBack = back)
    SetupScaffold(onBack = back, step = 1, bottomBar = {
        when {
            state.ready -> SetupBottomBar(stringResource(R.string.ui_next), onPrimary = onNext)
            way == SetupPairingWay.NOTIFICATION -> SetupBottomBar(
                stringResource(if (waiting) R.string.action_open_wireless_debugging else R.string.action_start_pairing),
                busy = busy, onPrimary = if (waiting) onOpenWirelessDebugging else onPair,
                secondaryText = if (waiting) stringResource(R.string.action_cancel) else null,
                onSecondary = controller::cancelPairing,
            )
            way == SetupPairingWay.SPLIT -> SetupBottomBar(
                stringResource(R.string.pairing_method_split_action), onPrimary = onEnterPairingCode,
            )
        }
    }) { padding ->
        androidx.compose.runtime.key(way) {
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = SETUP_PADDING, vertical = SETUP_TOP_PADDING)) {
                val selected = way
                if (selected == null) {
                    StepHeader(stringResource(R.string.setup_step_pair_title), stringResource(R.string.ui_setup_pair_desc))
                    SetupGroupTitle(stringResource(R.string.ui_setup_pair_choose))
                    Card {
                        SetupPairingWay.entries.forEachIndexed { index, option ->
                            if (index > 0) SettingDivider()
                            SetupOption(stringResource(option.title), stringResource(option.description), option.icon,
                                onClick = { way = option },
                                status = if (option == SetupPairingWay.NOTIFICATION) stringResource(R.string.setup_recommended) else null)
                        }
                    }
                } else {
                    StepHeader(stringResource(selected.title), stringResource(selected.description))
                    when (selected) {
                        SetupPairingWay.NOTIFICATION -> SetupPairingSteps(listOf(
                            R.string.ui_setup_pair_notification_permission, R.string.ui_setup_pair_open_code, R.string.ui_setup_pair_notification_input,
                        ))
                        SetupPairingWay.TILE -> TileGuide(onboarding = true)
                        SetupPairingWay.SPLIT -> SetupPairingSteps(listOf(
                            R.string.pairing_split_step1, R.string.ui_setup_split_place,
                            R.string.pairing_split_step3, R.string.ui_setup_split_input,
                        ))
                    }
                }
                when {
                    state.ready -> SetupFooter(stringResource(R.string.pairing_success_title))
                    way == SetupPairingWay.NOTIFICATION && waiting -> SetupFooter(stringResource(R.string.pairing_hint))
                    else -> state.pairingFailure?.let { SetupFooter(stringResource(it.messageRes()), warning = true) }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SetupPairingSteps(steps: List<Int>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        steps.forEachIndexed { index, step -> NumberedLine(index + 1, stringResource(step)) }
    }
}

/** The two other ways; one is chosen at a time so its guide is the only one on the page. */
private enum class OtherWay { SPLIT, TILE }

/**
 * Other ways to enter a pairing code, for phones where the app's notification can't be used while
 * the pairing dialog is open. Like choosing how to start in first setup: pick one way above, and
 * only that way's sketch, steps and action follow below.
 */
@Composable
internal fun PairingOptionsScreen(onBack: () -> Unit, onEnterPairingCode: () -> Unit) {
    var way by rememberSaveable { mutableStateOf(OtherWay.SPLIT) }
    SubScreen(stringResource(R.string.pairing_options), onBack, bottomBar = { PrivacyNote() }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Text(stringResource(R.string.pairing_options_intro), style = MaterialTheme.typography.bodySmall,
                color = Ink.secondary, modifier = Modifier.padding(horizontal = 4.dp))
            Column(Modifier.padding(top = 16.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WayChoice(
                    title = stringResource(R.string.pairing_method_split),
                    subtitle = stringResource(R.string.pairing_method_split_desc),
                    icon = RemoteIcons.SplitScreen,
                    selected = way == OtherWay.SPLIT
                ) { way = OtherWay.SPLIT }
                WayChoice(
                    title = stringResource(R.string.pairing_method_tile),
                    subtitle = stringResource(R.string.pairing_method_tile_desc),
                    icon = ImageVector.vectorResource(R.drawable.ic_mark),
                    selected = way == OtherWay.TILE
                ) { way = OtherWay.TILE }
            }
            Text(stringResource(R.string.pairing_way_how), style = MaterialTheme.typography.labelMedium,
                color = Ink.tertiary, modifier = Modifier.padding(start = 4.dp, top = 28.dp, bottom = 8.dp))
            AnimatedContent(way, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "way") { shown ->
                when (shown) {
                    OtherWay.SPLIT -> GuideCard(
                        PairingGuide.SPLIT,
                        listOf(R.string.pairing_split_step1, R.string.pairing_split_step2,
                            R.string.pairing_split_step3, R.string.pairing_split_step4)
                    ) { CardAction(stringResource(R.string.pairing_method_split_action), onClick = onEnterPairingCode) }
                    OtherWay.TILE -> TileGuide()
                }
            }
        }
    }
}

/** A way to choose, drawn like the start methods in first setup: an outline and a dot when chosen. */
@Composable
private fun WayChoice(title: String, subtitle: String, icon: ImageVector, selected: Boolean, onSelect: () -> Unit) {
    val edge by animateColorAsState(if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent, label = "wayEdge")
    Surface(
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, edge),
        modifier = Modifier.fillMaxWidth().clip(AppShapes.Card)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).background(Ink.fill, AppShapes.Control), contentAlignment = Alignment.Center) {
                androidx.compose.material3.Icon(icon, null, tint = Ink.primary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selected) {
                        SelectionDot()
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(title, style = MaterialTheme.typography.titleMedium, color = Ink.primary)
                }
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Ink.secondary,
                    modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

@Composable
private fun TileGuide(onboarding: Boolean = false) {
    val context = LocalContext.current
    val label = stringResource(R.string.pairing_tile_label)
    var tileAdded by rememberSaveable { mutableStateOf(false) }
    // Before Android 13 an app can't offer its tile; the shade's own editor is the only way.
    var manual by rememberSaveable { mutableStateOf(Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) }
    val action: @Composable () -> Unit = {
        when {
            tileAdded -> CardAction(stringResource(R.string.pairing_tile_added), enabled = false) {}
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> CardAction(stringResource(R.string.pairing_tile_add)) {
                val statusBar = context.getSystemService(StatusBarManager::class.java)
                manual = statusBar == null || runCatching {
                    statusBar.requestAddTileService(
                        ComponentName(context, PairingTileService::class.java),
                        label, Icon.createWithResource(context, R.drawable.ic_mark),
                        context.mainExecutor
                    ) { result ->
                        tileAdded = result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                            result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                        manual = !tileAdded
                    }
                }.isFailure
            }
        }
    }
    val steps = listOf(R.string.pairing_tile_step1, R.string.pairing_tile_step2,
        R.string.pairing_tile_step3, R.string.pairing_tile_step4)
    if (onboarding) {
        SetupPairingSteps(listOf(R.string.ui_setup_tile_place, R.string.ui_setup_pair_open_code, R.string.ui_setup_tile_input))
        Spacer(Modifier.height(16.dp))
        action()
    } else GuideCard(PairingGuide.TILE, steps, note = if (manual) stringResource(R.string.pairing_tile_manual) else null, action = action)

}

/**
 * The chosen way, read top to bottom: a sketch of it, its steps on the same numbered rail as first
 * setup, and only then its action, since the steps happen outside the app.
 */
@Composable
private fun GuideCard(guide: PairingGuide, steps: List<Int>, note: String? = null, action: @Composable () -> Unit) {
    Card {
        Column(Modifier.padding(16.dp)) {
            PairingGuideAnimation(guide)
            Spacer(Modifier.height(16.dp))
            steps.forEachIndexed { index, step ->
                StepLine(index, stringResource(step), last = index == steps.lastIndex)
            }
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = Ink.secondary,
                modifier = Modifier.padding(bottom = 12.dp))
            Spacer(Modifier.height(4.dp))
            action()
        }
    }
}

/** The action that ends a method's card, across its full width. */
@Composable
private fun CardAction(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    PrimaryActionButton(text = text, enabled = enabled, onClick = onClick)
}

@Composable
private fun StepLine(index: Int, text: String, last: Boolean) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(Modifier.width(LEADING_SIZE.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(22.dp).background(Ink.fill, CircleShape), contentAlignment = Alignment.Center) {
                Text((index + 1).toString(), style = MaterialTheme.typography.labelMedium, color = Ink.secondary)
            }
            if (!last) Box(Modifier.width(1.5.dp).weight(1f).background(Ink.track))
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = Ink.primary,
            modifier = Modifier.weight(1f).padding(top = 2.dp, bottom = if (last) 8.dp else 14.dp))
    }
}

/** "Your data stays on this phone", the last line of a setup page. */
@Composable
internal fun PrivacyNote() {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).navigationBarsPadding()
            .padding(top = 6.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.material3.Icon(RemoteIcons.Lock, null, tint = Ink.tertiary,
            modifier = Modifier.padding(end = 4.dp).size(12.dp))
        Text(stringResource(R.string.setup_privacy), style = MaterialTheme.typography.labelMedium, color = Ink.tertiary)
    }
}
