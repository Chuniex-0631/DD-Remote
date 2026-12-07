// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.ui

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ybblab.ddremote.ui.theme.Ink
import com.ybblab.ddremote.access.AccessController
import com.ybblab.ddremote.R
import com.ybblab.ddremote.ui.icons.RemoteIcons
import com.ybblab.ddremote.ui.theme.AppIconSize
import com.ybblab.ddremote.ui.theme.AppShapes
import com.ybblab.ddremote.ui.theme.StatusError
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.text.NumberFormat
import androidx.core.graphics.drawable.toBitmap

// Shared Compose components aligned with design/ui.css: quiet group titles, soft-elevation white/graphite
// cards, neutral icon tiles, hairline inset dividers, and refined proportions in the one light theme.

@Composable
fun GroupTitle(title: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = Ink.secondary,
            modifier = Modifier.weight(1f)
        )
        trailing()
    }
}

/** Soft-elevation surface card matching design/ui.css: a barely-there diffused shadow and a hairline border. */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(vertical = 3.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, Ink.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .then(
                Modifier.shadow(
                    elevation = 2.dp,
                    shape = AppShapes.Card,
                    ambientColor = Color(0x14101828),
                    spotColor = Color(0x12101828),
                )
            )
    ) {
        Column(Modifier.padding(contentPadding), content = content)
    }
}

/** Divider between rows that start with an icon tile; it begins where the text begins. */
@Composable
fun InsetDivider(start: Dp = 55.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = start, end = 14.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

/** A neutral tinted tile for a drawn symbol; status is told in words and badges, never by tinting the symbol. */
@Composable
fun IconTile(icon: ImageVector, size: Dp = LEADING_SIZE.dp, symbolSize: Dp = AppIconSize.Leading) {
    Surface(
        modifier = Modifier.size(size),
        shape = AppShapes.Control,
        color = Ink.fill
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(symbolSize))
        }
    }
}

/**
 * A card row: leading icon tile or app icon, title with an optional subtitle, then [trailing].
 * Rows with [onClick] are tappable as a whole.
 */
@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    titleStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium,
    subtitleStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodySmall,
    minHeight: Dp = 46.dp,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = minHeight)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(11.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = titleStyle, fontWeight = FontWeight.Medium,
                color = titleColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) {
                Text(subtitle, style = subtitleStyle, color = subtitleColor,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
            extra?.invoke(this)
        }
        trailing()
    }
}

@Composable
fun Chevron() {
    Spacer(Modifier.width(8.dp))
    Icon(RemoteIcons.ChevronRight, contentDescription = null, tint = Ink.tertiary,
        modifier = Modifier.size(AppIconSize.Inline))
}

@Composable
fun TrailingValue(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1,
        modifier = Modifier.widthIn(max = 144.dp).padding(start = 8.dp))
}

@Composable
fun ActionText(text: String, enabled: Boolean = true, color: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge,
            color = if (enabled) color else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun RemoteSwitch(checked: Boolean, enabled: Boolean = true, onCheckedChange: (Boolean) -> Unit) {
    // Drawn at three quarters size and laid out at that size too, so a row with a switch is no
    // taller than its neighbours; the whole row stays the touch target.
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material3.LocalMinimumInteractiveComponentSize provides Dp.Unspecified
    ) {
    Box(Modifier.size(width = 40.dp, height = 24.dp), contentAlignment = Alignment.Center) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = Modifier.requiredSize(width = 52.dp, height = 32.dp).scale(0.75f),
        colors = SwitchDefaults.colors(
            checkedThumbColor = MaterialTheme.colorScheme.surface,
            checkedTrackColor = MaterialTheme.colorScheme.onSurface,
            uncheckedThumbColor = MaterialTheme.colorScheme.surface,
            uncheckedTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
            uncheckedBorderColor = Color.Transparent
        )
    )
    }
    }
}

@Composable
fun SelectionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, modifier = Modifier.weight(1f))
        if (selected) {
            Icon(RemoteIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(AppIconSize.Leading))
        }
    }
}

/**
 * A page with a title bar and a back arrow; [onBack] is null for a root page with nowhere to go back to.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubScreen(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    setupStep: Int? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    if (setupStep != null) {
        SetupScaffold(onBack, setupStep, bottomBar, content)
        return
    }
    Scaffold(
        topBar = {
            // A back arrow on its own line, then the page's name on the left.
            if (onBack != null) Column(Modifier.background(MaterialTheme.colorScheme.background)) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(RemoteIcons.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                    },
                    title = {},
                    actions = actions,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                        actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                )
                if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp))
            }
        },
        bottomBar = bottomBar,
        containerColor = MaterialTheme.colorScheme.background,
        content = content
    )
}

/**
 * The one shape of a settings row: icon, name, an optional value in grey, then a chevron when it opens a page or
 * [trailing] (a switch). Every settings list is built from it, so all rows are the same height and read alike.
 */
@Composable
fun SettingRow(
    icon: ImageVector,
    title: String,
    value: String? = null,
    valueDot: Color? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon)
        Spacer(Modifier.width(11.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (valueDot != null) Box(Modifier.padding(start = 8.dp).size(6.dp).background(valueDot, CircleShape))
        if (value != null) Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, modifier = Modifier.padding(start = 6.dp).widthIn(max = 160.dp))
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
        else if (onClick != null) Chevron()
    }
}

/** The divider between settings rows: it starts where the names start. */
@Composable
fun SettingDivider() = InsetDivider(55.dp)

@Composable
fun Badge(text: String, color: Color) {
    Surface(shape = CircleShape, color = color.copy(alpha = 0.12f)) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

/** A steady dot with an optional slow pulsing ring going out from it: live and listening. */
@Composable
fun LiveDot(color: Color, listening: Boolean) {
    val pulse = rememberInfiniteTransition(label = "live")
    val t by pulse.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(2200, easing = LinearOutSlowInEasing)),
        label = "ring",
    )
    Box(Modifier.size(10.dp), contentAlignment = Alignment.Center) {
        if (listening) Box(
            Modifier.size(10.dp).graphicsLayer {
                scaleX = 0.5f + 0.65f * t
                scaleY = scaleX
                alpha = 0.44f * (1 - t)
            }.background(color, CircleShape)
        )
        Box(Modifier.size(6.dp).background(color, CircleShape))
    }
}

/** Compact colored status pill with an optional leading dot (steady or pulsing), aligned with design/ui.css .status-pill. */
@Composable
fun StatusPill(
    text: String,
    color: Color,
    background: Color = color.copy(alpha = 0.12f),
    showDot: Boolean = true,
    pulsing: Boolean = false,
) {
    Surface(shape = CircleShape, color = background) {
        Row(
            Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showDot) {
                if (pulsing) LiveDot(color, listening = true)
                else Box(Modifier.size(6.dp).background(color, CircleShape))
            }
            Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, color = color, maxLines = 1)
        }
    }
}

/**
 * Quiet tonal information panel (distinct from elevated tappable menu Cards): no chevrons,
 * designed for read-only specifications, addresses, and security rules.
 */
@Composable
fun InfoPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = AppShapes.Card,
        color = Ink.fill,
        border = BorderStroke(0.5.dp, Ink.cardBorder),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
            content = content,
        )
    }
}

/** Hairline divider between items inside an [InfoPanel], aligned with design/ui.css .info-item. */
@Composable
fun InfoPanelDivider() {
    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
}

/** One clearly labeled key/value specification inside an [InfoPanel], with an optional quiet copy icon. */
@Composable
fun InfoSpecItem(
    label: String,
    value: String,
    hint: String? = null,
    monospace: Boolean = false,
    onCopy: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Ink.secondary)
            Text(
                value,
                style = if (monospace) MaterialTheme.typography.bodyMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                else MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Ink.primary,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (!hint.isNullOrEmpty()) {
                Text(hint, style = MaterialTheme.typography.labelSmall, color = Ink.tertiary, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (onCopy != null) {
            Spacer(Modifier.width(10.dp))
            Surface(
                onClick = onCopy,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.5.dp, Ink.cardBorder),
                modifier = Modifier.size(32.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(RemoteIcons.Copy, contentDescription = stringResource(R.string.action_copy), tint = Ink.secondary, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

/** One quiet bulleted explanation inside an [InfoPanel] (for security protection rules, etc.). */
@Composable
fun InfoRuleItem(title: String, detail: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 7.dp).size(5.dp).background(Ink.tertiary, CircleShape))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Ink.primary)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Ink.secondary, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** Generates a crisp black-on-white QR code bitmap for login URLs or pairing links. */
internal fun generateQrBitmap(text: String, size: Int = 520): android.graphics.Bitmap {
    val bits = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
    val pixels = IntArray(size * size) { i ->
        if (bits[i % size, i / size]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        .apply { setPixels(pixels, 0, size, 0, 0, size, size) }
}

@Composable
fun shortTime(t: Long): String {
    val context = LocalContext.current
    return if (DateUtils.isToday(t)) DateFormat.getTimeFormat(context).format(t)
    else DateUtils.formatDateTime(context, t, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR)
}

fun formatCount(value: Long): String = NumberFormat.getIntegerInstance().format(value)

@Composable
fun formatBytes(bytes: Long): String = android.text.format.Formatter.formatShortFileSize(LocalContext.current, bytes)

/**
 * Equal choices sharing the width, as iOS draws them: a sunken track and a raised thumb that slides to
 * the chosen one, whose label is bold and full ink while the others stay grey.
 */
@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    activeOption: Int? = null
) {
    val activeDescription = activeOption?.let { stringResource(R.string.connection_current_method) }
    val thumb = MaterialTheme.colorScheme.surfaceBright
    val count = options.size.coerceAtLeast(1)
    val animatedIndex by animateFloatAsState(
        targetValue = selected.coerceIn(0, count - 1).toFloat(),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
        label = "segment",
    )
    Box(modifier.clip(SegmentTrack).background(Ink.track).padding(3.dp)) {
        Box(Modifier.fillMaxWidth().height(SEGMENT_HEIGHT)) {
            Box(
                Modifier
                    .fillMaxWidth(1f / count)
                    .height(SEGMENT_HEIGHT)
                    .graphicsLayer { translationX = animatedIndex * size.width }
                    .shadow(3.dp, SegmentThumb, ambientColor = Color.Black.copy(alpha = 0.10f),
                        spotColor = Color.Black.copy(alpha = 0.14f))
                    .background(thumb, SegmentThumb)
            )
            Row(Modifier.fillMaxWidth().height(SEGMENT_HEIGHT)) {
                options.forEachIndexed { index, label ->
                    val chosen = index == selected
                    val active = index == activeOption
                    val color by animateColorAsState(if (chosen) Ink.primary else Ink.secondary, label = "segmentLabel")
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clip(SegmentThumb)
                            .selectable(selected = chosen, role = Role.Tab, interactionSource = null, indication = null) { onSelect(index) }
                            .then(if (active && activeDescription != null) Modifier.semantics {
                                stateDescription = activeDescription
                            } else Modifier),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(Modifier.padding(horizontal = if (activeOption == null) 6.dp else 2.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (active) {
                                SelectionDot()
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(label, style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
                                color = color, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** Marks a chosen option without implying its connection or permission is ready. */
@Composable
internal fun SelectionDot() {
    Box(Modifier.size(6.dp).background(Ink.primary, CircleShape))
}

private val SEGMENT_HEIGHT = 28.dp
private val SegmentTrack = AppShapes.Control
private val SegmentThumb = AppShapes.Small

/**
 * Views of one list, as a quiet row of words over a hairline: the chosen one in full ink, the others
 * faint, and a short rule on the hairline under the chosen word that slides to the next. Unlike
 * [Segmented], which filters, these change what is shown, so they read as headings, not as a control.
 */
@Composable
fun ViewTabs(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    // Where each word sits along the row, measured once laid out, so the rule matches its width.
    val spans = remember(options.size) { mutableStateListOf<Pair<Dp, Dp>>().apply { repeat(options.size) { add(0.dp to 0.dp) } } }
    val target = spans.getOrElse(selected) { 0.dp to 0.dp }
    val motion = spring<Dp>(dampingRatio = 0.86f, stiffness = 480f)
    val x by animateDpAsState(target.first, motion, label = "viewTabX")
    val w by animateDpAsState(target.second, motion, label = "viewTabW")
    Box(modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            options.forEachIndexed { index, label ->
                val chosen = index == selected
                val color by animateColorAsState(if (chosen) Ink.primary else Ink.tertiary, label = "viewTab")
                Text(
                    label,
                    style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 0.3.sp),
                    fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
                    color = color,
                    modifier = Modifier
                        .onGloballyPositioned { c ->
                            spans[index] = with(density) { c.positionInParent().x.toDp() to c.size.width.toDp() }
                        }
                        .selectable(selected = chosen, role = Role.Tab, interactionSource = null, indication = null) { onSelect(index) }
                        .padding(top = 6.dp, bottom = 11.dp)
                )
            }
        }
        HorizontalDivider(Modifier.align(Alignment.BottomStart), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Box(
            Modifier.align(Alignment.BottomStart).padding(start = 4.dp).offset(x = x).width(w).height(1.5.dp)
                .background(Ink.primary, CircleShape)
        )
    }
}

/** Days and hours, hours and minutes, or minutes, whichever reads best. */
@Composable
fun formatDuration(ms: Long): String {
    val minutes = (ms / 60_000L).toInt()
    val days = minutes / (24 * 60)
    val hours = minutes / 60 % 24
    return when {
        days > 0 -> stringResource(R.string.duration_days_hours, days, hours)
        minutes >= 60 -> stringResource(R.string.duration_hours_minutes, minutes / 60, minutes % 60)
        else -> stringResource(R.string.duration_minutes, minutes)
    }
}

/** A session's span: its start, and its end or "in progress". */
@Composable
fun sessionSpan(start: Long, end: Long?): String =
    shortDateTime(start) + " – " + (end?.let { shortDateTime(it) } ?: stringResource(R.string.session_in_progress))

@Composable
fun shortDateTime(t: Long): String = DateUtils.formatDateTime(LocalContext.current, t,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR)

@Composable
fun shortDate(t: Long): String = DateUtils.formatDateTime(LocalContext.current, t,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR)

/** The one filled action of a card, full width. */
@Composable
fun PrimaryButton(text: String, busy: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = !busy,
        shape = AppShapes.Large,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.onSurface,
            contentColor = MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).height(42.dp)
    ) {
        if (busy) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.surface)
        } else {
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Full-width high-contrast primary button for padded card bodies, unified at 42dp height and 12dp radius. */
@Composable
fun PrimaryActionButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = AppShapes.Large,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.45f),
        contentColor = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth().height(42.dp),
    ) {
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Quiet secondary button matching design/ui.css .btn.secondary. */
@Composable
fun SecondaryButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = AppShapes.Large,
        color = Ink.fill,
        contentColor = if (enabled) Ink.primary else Ink.secondary,
        modifier = modifier.height(40.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Soft red destructive action matching design/ui.css .btn.danger-soft. */
@Composable
fun DangerSoftButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val fg = StatusError
    val bg = fg.copy(alpha = 0.10f)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = AppShapes.Large,
        color = bg,
        contentColor = fg,
        modifier = modifier.fillMaxWidth().height(42.dp),
    ) {
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** The one action at the foot of a page, above the navigation bar: filled to go on, outlined to cancel. */
@Composable
fun BottomAction(
    text: String,
    filled: Boolean = true,
    enabled: Boolean = true,
    busy: Boolean = false,
    horizontalPadding: Dp = 16.dp,
    height: Dp = 44.dp,
    includeNavPadding: Boolean = true,
    labelSize: androidx.compose.ui.unit.TextUnit = 14.5.sp,
    onClick: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth().then(if (includeNavPadding) Modifier.navigationBarsPadding() else Modifier),
    ) {
        Surface(
            onClick = onClick,
            enabled = enabled && !busy,
            shape = AppShapes.Large,
            color = if (filled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surface,
            contentColor = if (filled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
            border = if (filled) null else BorderStroke(0.5.dp, Ink.cardBorder),
            modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = 10.dp).height(height),
        ) {
            Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp,
                        color = if (filled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(8.dp))
                }
                Text(text, style = MaterialTheme.typography.titleMedium.copy(fontSize = labelSize))
            }
        }
    }
}

/** A granted step: a small check in a grey circle where its action was. */
@Composable
fun DoneMark() {
    Surface(modifier = Modifier.size(28.dp), shape = androidx.compose.foundation.shape.CircleShape, color = Ink.fill) {
        Box(contentAlignment = Alignment.Center) {
            Icon(RemoteIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(15.dp))
        }
    }
}

/**
 * The time a list row leads with, at its left edge: the clock time for today, otherwise the date over
 * the clock time. Rows of one list line up on it.
 */
@Composable
fun TimeColumn(t: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val clock = DateFormat.getTimeFormat(context).format(t)
    Column(modifier.width(TIME_COLUMN_WIDTH)) {
        if (DateUtils.isToday(t)) {
            Text(clock, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        } else {
            Text(DateUtils.formatDateTime(context, t, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NUMERIC_DATE or DateUtils.FORMAT_NO_YEAR),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(clock, style = MaterialTheme.typography.labelSmall,
                color = Ink.tertiary, maxLines = 1)
        }
    }
}

val TIME_COLUMN_WIDTH = 48.dp

/** The leading icon tile or app icon of a list row; dividers start past it. */
const val LEADING_SIZE = 30

/** A quiet pill-shaped button beside a row: grey fill, graphite label, for actions such as stopping. */
@Composable
fun PillButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = androidx.compose.foundation.shape.CircleShape,
        color = Ink.fill
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    }
}

/**
 * [text] with the app's name set in semibold and full ink wherever it appears, so the reader sees at
 * a glance which part is about the app itself.
 */
@Composable
fun emphasizeAppName(text: String): androidx.compose.ui.text.AnnotatedString {
    val name = androidx.compose.ui.res.stringResource(com.ybblab.ddremote.R.string.app_name)
    val ink = MaterialTheme.colorScheme.onSurface
    return androidx.compose.ui.text.buildAnnotatedString {
        var from = 0
        while (true) {
            val at = text.indexOf(name, from)
            if (at < 0) { append(text.substring(from)); break }
            append(text.substring(from, at))
            pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.SemiBold, color = ink))
            append(name)
            pop()
            from = at + name.length
        }
    }
}

/**
 * Tapping copies [text] to the clipboard. Android 13 and later confirm a copy themselves; older
 * versions get a short note.
 */
@Composable
fun Modifier.copyOnClick(text: String): Modifier {
    val context = LocalContext.current
    val label = stringResource(com.ybblab.ddremote.R.string.copied_package)
    return clickable(onClickLabel = stringResource(com.ybblab.ddremote.R.string.action_copy)) {
        context.getSystemService(android.content.ClipboardManager::class.java)
            ?.setPrimaryClip(android.content.ClipData.newPlainText(text, text))
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
            android.widget.Toast.makeText(context, label, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
}

/** The note under a group of rows. */
@Composable
internal fun GroupFooter(text: String, warning: Boolean = false) {
    Text(if (warning) androidx.compose.ui.text.AnnotatedString(text) else emphasizeAppName(text), style = MaterialTheme.typography.bodySmall,
        color = if (warning) com.ybblab.ddremote.ui.theme.StatusWarning else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 7.dp))
}

/** The launcher icon as a bitmap, for the places the app signs its own pages. */
@Composable
internal fun rememberAppIcon(): androidx.compose.ui.graphics.ImageBitmap? {
    val context = LocalContext.current
    return androidx.compose.runtime.remember {
        runCatching { context.packageManager.getApplicationIcon(context.packageName).toBitmap(192, 192).asImageBitmap() }.getOrNull()
    }
}
