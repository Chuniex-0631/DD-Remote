// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.text.format.DateUtils
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ybblab.ddremote.ConnectionLog
import com.ybblab.ddremote.LogDigest
import com.ybblab.ddremote.LogDigest.Event
import com.ybblab.ddremote.LogDigest.Item
import com.ybblab.ddremote.R
import com.ybblab.ddremote.RemoteApp
import com.ybblab.ddremote.RemoteService
import com.ybblab.ddremote.SecurityAlerts
import com.ybblab.ddremote.ui.icons.RemoteIcons
import com.ybblab.ddremote.ui.theme.AccentBlue
import com.ybblab.ddremote.ui.theme.AppIconSize
import com.ybblab.ddremote.ui.theme.AppShapes
import com.ybblab.ddremote.ui.theme.Ink
import com.ybblab.ddremote.ui.theme.StatusError
import com.ybblab.ddremote.ui.theme.StatusWarning
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToInt

private sealed interface TimelineSlot {
    val key: String
    val timeMs: Long

    data class DayHeader(val dayKey: Long, override val timeMs: Long) : TimelineSlot {
        override val key: String = "day:$dayKey"
    }

    data class Entry(
        val group: LogDigest.Group,
        val isFirstInDay: Boolean,
        val isLastInDay: Boolean,
        override val key: String,
    ) : TimelineSlot {
        override val timeMs: Long get() = group.item.timeMs
    }
}

private fun buildTimelineSlots(groups: List<LogDigest.Group>): List<TimelineSlot> = buildList {
    val zone = ZoneId.systemDefault()
    var previousDay: Long? = null
    groups.forEachIndexed { index, group ->
        val day = LogDigest.day(group.item.timeMs, zone).toEpochDay()
        val first = day != previousDay
        if (first) add(TimelineSlot.DayHeader(day, group.item.timeMs))
        val next = groups.getOrNull(index + 1)?.let { LogDigest.day(it.item.timeMs, zone).toEpochDay() }
        // Keyed by its oldest record, which stays the same when a newer one joins the group.
        add(TimelineSlot.Entry(group, isFirstInDay = first, isLastInDay = day != next, key = "event:${group.rows.last().position.seq}"))
        previousDay = day
    }
}

/** A day or a whole month the list is narrowed to; [date] is the day, or any day of the month. */
private data class DateRange(val month: Boolean, val date: LocalDate) {
    private val first: LocalDate get() = if (month) date.withDayOfMonth(1) else date
    private val end: LocalDate get() = if (month) first.plusMonths(1) else first.plusDays(1)
    fun fromMs(zone: ZoneId): Long = first.atStartOfDay(zone).toInstant().toEpochMilli()
    fun untilMs(zone: ZoneId): Long = end.atStartOfDay(zone).toInstant().toEpochMilli()
    fun save(): String = (if (month) "m:" else "d:") + date

    companion object {
        fun restore(saved: String): DateRange? = runCatching {
            DateRange(saved.startsWith("m:"), LocalDate.parse(saved.substringAfter(':')))
        }.getOrNull()
    }
}

private const val HISTORY_PAGE_SIZE = 60

@Composable
fun ConnectionLogScreen(app: RemoteApp, onBack: () -> Unit, onOpenUse: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val log = app.connectionLog
    val version by log.version.collectAsStateWithLifecycle()
    val intact by log.intactState.collectAsStateWithLifecycle()
    val snapshot by app.sessions.snapshot.collectAsStateWithLifecycle()
    val live = remember(snapshot.viewers) { snapshot.viewers.map { it.session }.toSet() }
    var filter by rememberSaveable { mutableIntStateOf(LogDigest.FILTER_ALL) }
    var search by rememberSaveable { mutableStateOf("") }
    var savedRange by rememberSaveable { mutableStateOf("") }
    val range = remember(savedRange) { DateRange.restore(savedRange) }
    var picking by remember { mutableStateOf(false) }
    val query = search.trim()
    val list = rememberLazyListState()
    var page by remember(filter, query, range) { mutableStateOf<ConnectionLog.Page?>(null) }
    var loading by remember(filter, query, range) { mutableStateOf(true) }
    var failed by remember(filter, query, range) { mutableStateOf(false) }
    var more by remember(filter, query, range) { mutableIntStateOf(0) }
    var reload by remember(filter, query, range) { mutableIntStateOf(0) }
    var loadedMore by remember(filter, query, range) { mutableIntStateOf(0) }
    var loadedVersion by remember(filter, query, range) { mutableLongStateOf(-1) }

    // Until the owner moves the list, it stays on the newest records, also while fuller pages replace the first
    // preview and new records arrive (a lazy list otherwise keeps its first row in view as rows appear above it).
    var moved by remember(filter, query, range) { mutableStateOf(false) }
    LaunchedEffect(filter, query, range) {
        list.scrollToItem(0)
        list.interactionSource.interactions.collect { if (it is DragInteraction.Start) moved = true }
    }
    LaunchedEffect(filter, query, range, version, reload, more) {
        loading = true
        failed = false
        try {
            val old = page
            if (old == null && filter == LogDigest.FILTER_ALL && query.isEmpty() && range == null) {
                page = withContext(Dispatchers.IO) { log.recentPreview(HISTORY_PAGE_SIZE) }
            }
            val older = old?.next?.takeIf { loadedVersion == version && more > loadedMore }
            if (query.isNotEmpty() && old == null) delay(180)
            val limit = if (older != null) HISTORY_PAGE_SIZE else maxOf(
                old?.groups?.size ?: 0, HISTORY_PAGE_SIZE * (1 + more),
            )
            val zone = ZoneId.systemDefault()
            val fetched = withContext(Dispatchers.IO) {
                log.page(older, limit, filter, query, range?.fromMs(zone), range?.untilMs(zone))
            }
            page = if (older == null) fetched else ConnectionLog.Page(old.groups + fetched.groups, fetched.next)
            if (older == null && !moved) list.requestScrollToItem(0)
            loadedMore = more
            loadedVersion = version
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }
    // Older records load by themselves as the list nears its end.
    val nearEnd by remember {
        derivedStateOf {
            val info = list.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
            last >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(nearEnd, loading, failed, page?.next) {
        if (nearEnd && !loading && !failed && page?.next != null) more++
    }
    val slots = remember(page) { buildTimelineSlots(page?.groups.orEmpty()) }
    val timeByKey = remember(slots) { slots.associate { it.key to it.timeMs } }
    var exporting by remember { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-ndjson")) { uri ->
        if (uri != null) scope.launch {
            exporting = true
            try {
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri)).bufferedWriter().use(log::writeExport)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                Toast.makeText(context, R.string.ui_log_export_failed, Toast.LENGTH_SHORT).show()
            } finally {
                exporting = false
            }
        }
    }

    if (picking) LogDatePicker(
        days = { withContext(Dispatchers.IO) { log.days(filter) } },
        selected = range,
        onPick = { picked ->
            savedRange = picked.save()
            picking = false
        },
        onDismiss = { picking = false },
    )

    SubScreen(
        stringResource(R.string.ui_log_title),
        onBack = onBack,
        actions = {
            IconButton(onClick = { picking = true }) {
                Icon(RemoteIcons.Calendar, contentDescription = stringResource(R.string.ui_log_pick_date), modifier = Modifier.size(AppIconSize.Bar))
            }
            IconButton(enabled = !exporting, onClick = { save.launch("dd-remote-connection-log.jsonl") }) {
                Icon(RemoteIcons.Download, contentDescription = stringResource(R.string.ui_log_export), modifier = Modifier.size(AppIconSize.Bar))
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Segmented(
                    listOf(
                        stringResource(R.string.ui_log_all),
                        stringResource(R.string.ui_log_uses),
                        stringResource(R.string.ui_log_security),
                    ),
                    filter,
                    { filter = it },
                )
            }

            OutlinedTextField(
                value = search, onValueChange = { search = it }, singleLine = true,
                label = { Text(stringResource(R.string.ui_log_search)) },
                placeholder = { Text(stringResource(R.string.ui_log_search_hint)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )

            if (range != null) DateRangeChip(range, onPick = { picking = true }, onClear = { savedRange = "" })

            Box(Modifier.weight(1f)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(), state = list,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            ) {
                if (intact == false) {
                    item(key = "integrity_warning", contentType = "warning") {
                        Surface(
                            shape = AppShapes.Control,
                            color = StatusError.copy(alpha = 0.10f),
                            border = BorderStroke(0.5.dp, StatusError.copy(alpha = 0.30f)),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                        ) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(RemoteIcons.Warning, null, tint = StatusError, modifier = Modifier.size(16.dp))
                                Text(
                                    stringResource(R.string.ui_log_broken),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusError,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                    }
                }

                if (!loading && !failed && slots.isEmpty()) {
                    item(key = "empty", contentType = "empty") {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 56.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier.size(44.dp).background(Ink.fill, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(RemoteIcons.History, null, tint = Ink.tertiary, modifier = Modifier.size(20.dp))
                            }
                            Text(
                                stringResource(
                                    if (query.isEmpty() && filter == LogDigest.FILTER_ALL && range == null) R.string.ui_log_empty
                                    else R.string.ui_log_no_matches,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Ink.secondary,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                    }
                }

                items(
                    items = slots,
                    key = { it.key },
                    contentType = {
                        when (it) {
                            is TimelineSlot.DayHeader -> "header"
                            is TimelineSlot.Entry -> when (it.group.item) {
                                is Item.Use -> "use"
                                is Item.Refused, is Item.UnlockFailed, is Item.AuthFailed, is Item.LeakDetected,
                                is Item.SensitiveUse, is Item.Access -> "alert"
                                else -> "event"
                            }
                        }
                    },
                ) { slot ->
                    when (slot) {
                        is TimelineSlot.DayHeader -> DayTimelineHeader(slot.timeMs)
                        is TimelineSlot.Entry -> TimelineEntryItem(
                            group = slot.group,
                            live = live,
                            isFirstInDay = slot.isFirstInDay,
                            isLastInDay = slot.isLastInDay,
                            onOpenUse = onOpenUse,
                        )
                    }
                }

                if (loading || failed || page?.next != null) item(key = "page_status") {
                    Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
                        when {
                            loading -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                GroupFooter(stringResource(R.string.ui_log_load_failed), warning = true)
                                ActionText(stringResource(R.string.ui_retry)) { reload++ }
                            }
                            else -> SecondaryButton(stringResource(R.string.ui_log_load_older)) { more++ }
                        }
                    }
                }

                item(key = "footer", contentType = "footer") {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 22.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(RemoteIcons.Lock, null, tint = Ink.tertiary, modifier = Modifier.padding(top = 2.dp).size(13.dp))
                        Text(
                            stringResource(R.string.ui_log_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = Ink.secondary,
                            modifier = Modifier.weight(1f).padding(start = 7.dp),
                        )
                    }
                }
            }
            TimelineScrubber(list, timeByKey, Modifier.align(Alignment.TopEnd)) { moved = true }
            }
        }
    }
}

@Composable
private fun DateRangeChip(range: DateRange, onPick: () -> Unit, onClear: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Surface(shape = CircleShape, color = Ink.fill, onClick = onPick) {
            Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(RemoteIcons.Calendar, null, tint = Ink.secondary, modifier = Modifier.size(14.dp))
                Text(
                    rangeName(range),
                    style = MaterialTheme.typography.labelLarge,
                    color = Ink.primary,
                    modifier = Modifier.padding(start = 6.dp),
                )
                IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                    Icon(RemoteIcons.Close, stringResource(R.string.ui_log_show_all_dates), tint = Ink.secondary, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
private fun rangeName(range: DateRange): String {
    val ms = range.fromMs(ZoneId.systemDefault())
    val flags = if (range.month) DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_MONTH_DAY or DateUtils.FORMAT_SHOW_YEAR
    else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY
    return DateUtils.formatDateTime(LocalContext.current, ms, flags)
}

/**
 * The months that have records, newest first, each as a calendar where only days with records can be chosen,
 * and the whole month can be chosen from its title row.
 */
@Composable
private fun LogDatePicker(
    days: suspend () -> List<LocalDate>,
    selected: DateRange?,
    onPick: (DateRange) -> Unit,
    onDismiss: () -> Unit,
) {
    val loaded by produceState<List<LocalDate>?>(null) { value = runCatching { days() }.getOrDefault(emptyList()) }
    val firstDay = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }
    val weekdays = remember(firstDay) { List(7) { firstDay.plus(it.toLong()) } }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = AppShapes.Card, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
            Column(Modifier.padding(vertical = 16.dp)) {
                Text(
                    stringResource(R.string.ui_log_pick_date),
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink.primary,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                val all = loaded
                when {
                    all == null -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    }
                    all.isEmpty() -> Text(
                        stringResource(R.string.ui_log_no_dates),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ink.secondary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                    )
                    else -> {
                        val months = remember(all) { all.groupBy { YearMonth.from(it) }.toList() }
                        val dayNames = weekdays.map { it.getDisplayName(TextStyle.NARROW, Locale.getDefault()) }
                        LazyColumn(Modifier.padding(top = 8.dp)) {
                            items(months, key = { it.first.toString() }) { (month, withRecords) ->
                                MonthGrid(month, withRecords.toSet(), firstDay, dayNames, selected, onPick)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    withRecords: Set<LocalDate>,
    firstDay: DayOfWeek,
    dayNames: List<String>,
    selected: DateRange?,
    onPick: (DateRange) -> Unit,
) {
    val monthChosen = selected?.month == true && YearMonth.from(selected.date) == month
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                rangeName(DateRange(month = true, date = month.atDay(1))),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Ink.primary,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = CircleShape,
                color = if (monthChosen) Ink.primary else Ink.fill,
                onClick = { onPick(DateRange(month = true, date = month.atDay(1))) },
            ) {
                Text(
                    stringResource(R.string.ui_log_whole_month),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (monthChosen) MaterialTheme.colorScheme.surface else Ink.primary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            dayNames.forEach {
                Text(it, style = MaterialTheme.typography.labelSmall, color = Ink.tertiary, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f))
            }
        }
        val lead = (month.atDay(1).dayOfWeek.value - firstDay.value + 7) % 7
        val cells = lead + month.lengthOfMonth()
        for (week in 0 until (cells + 6) / 7) {
            Row(Modifier.fillMaxWidth()) {
                for (column in 0 until 7) {
                    val dayOfMonth = week * 7 + column - lead + 1
                    Box(Modifier.weight(1f).height(36.dp), contentAlignment = Alignment.Center) {
                        if (dayOfMonth in 1..month.lengthOfMonth()) {
                            val date = month.atDay(dayOfMonth)
                            val has = date in withRecords
                            val chosen = selected?.month == false && selected.date == date
                            Box(
                                Modifier.size(32.dp).clip(CircleShape)
                                    .background(if (chosen) Ink.primary else Color.Transparent)
                                    .then(if (has) Modifier.clickable { onPick(DateRange(month = false, date = date)) } else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    dayOfMonth.toString(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (has) FontWeight.SemiBold else FontWeight.Normal,
                                    color = when {
                                        chosen -> MaterialTheme.colorScheme.surface
                                        has -> Ink.primary
                                        else -> Ink.tertiary.copy(alpha = 0.6f)
                                    },
                                )
                                if (has && !chosen) Box(
                                    Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).size(3.dp)
                                        .background(AccentBlue, CircleShape),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * A thumb on the right edge that shows while the list moves; dragging it runs through what is loaded, naming the
 * day under it, and pulling it to the bottom loads older records.
 */
@Composable
private fun TimelineScrubber(state: LazyListState, timeByKey: Map<String, Long>, modifier: Modifier, onDrag: () -> Unit) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var dragging by remember { mutableStateOf(false) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val worthIt by remember {
        derivedStateOf {
            val info = state.layoutInfo
            info.visibleItemsInfo.isNotEmpty() && info.totalItemsCount > info.visibleItemsInfo.size * 3
        }
    }
    val shown = worthIt && (state.isScrollInProgress || dragging)
    val alpha by animateFloatAsState(
        if (shown) 1f else 0f,
        animationSpec = if (shown) tween(120) else tween(400, delayMillis = 900),
        label = "scrubber",
    )
    if (!worthIt || alpha == 0f) return
    BoxWithConstraints(modifier.fillMaxHeight().width(44.dp).graphicsLayer { this.alpha = alpha }) {
        val thumbHeight = 44.dp
        val track = with(density) { (maxHeight - thumbHeight).toPx() }.coerceAtLeast(1f)
        val fraction by remember {
            derivedStateOf {
                val info = state.layoutInfo
                val scrollable = (info.totalItemsCount - info.visibleItemsInfo.size).coerceAtLeast(1)
                (state.firstVisibleItemIndex.toFloat() / scrollable).coerceIn(0f, 1f)
            }
        }
        val y = if (dragging) dragY else fraction * track
        val label by remember {
            derivedStateOf {
                state.layoutInfo.visibleItemsInfo.firstNotNullOfOrNull { timeByKey[it.key] }
            }
        }
        if (dragging) label?.let { time ->
            Surface(
                shape = CircleShape,
                color = Ink.primary,
                shadowElevation = 4.dp,
                modifier = Modifier.align(Alignment.TopEnd)
                    .offset { IntOffset(-with(density) { 40.dp.roundToPx() }, (y + with(density) { 8.dp.toPx() }).roundToInt()) }
                    .wrapContentWidth(unbounded = true, align = Alignment.End),
            ) {
                Text(
                    dayName(time),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.surface,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        Box(
            Modifier.align(Alignment.TopEnd)
                .offset { IntOffset(0, y.roundToInt()) }
                .size(28.dp, thumbHeight)
                .pointerInput(track) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragY = fraction * track
                            dragging = true
                            onDrag()
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { change, amount ->
                        change.consume()
                        dragY = (dragY + amount).coerceIn(0f, track)
                        val info = state.layoutInfo
                        val scrollable = (info.totalItemsCount - info.visibleItemsInfo.size).coerceAtLeast(0)
                        val index = (dragY / track * scrollable).roundToInt()
                        scope.launch { state.scrollToItem(index) }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.padding(start = 12.dp).width(if (dragging) 6.dp else 4.dp).height(36.dp)
                    .background(if (dragging) Ink.primary else Ink.tertiary, CircleShape),
            )
        }
    }
}

@Composable
private fun DayTimelineHeader(sampleTimeMs: Long) {
    Row(
        Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp, start = 2.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            dayName(sampleTimeMs),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = Ink.primary,
            modifier = Modifier.weight(1f),
        )

    }
}

@Composable
private fun TimelineEntryItem(
    group: LogDigest.Group,
    live: Set<String>,
    isFirstInDay: Boolean,
    isLastInDay: Boolean,
    onOpenUse: (String) -> Unit,
) {
    val item = group.item
    val isLive = group.items.any { it is Item.Use && it.session in live }
    val blue = AccentBlue
    val railColor = MaterialTheme.colorScheme.outlineVariant
    val dotColor = when {
        isLive -> Ink.live
        item is Item.Use -> Ink.primary
        item is Item.ServiceState -> if (item.started) Ink.live else Ink.tertiary
        item is Item.Paired -> blue
        item is Item.Refused || item is Item.UnlockFailed || item is Item.AuthFailed || item is Item.SensitiveUse ||
            item is Item.Access -> StatusWarning
        item is Item.Removed || item is Item.RemovedAll || item is Item.LeakDetected -> StatusError
        else -> Ink.secondary
    }
    // A repeated event names how often and over which span; a single one reads as before.
    val count = group.size
    val span = if (count > 1) stringResource(R.string.ui_log_span, clockTime(group.startMs), clockTime(item.timeMs)) else ""
    fun withSpan(detail: String) = if (span.isEmpty()) detail else listOf(span, detail).filter { it.isNotEmpty() }.joinToString(" · ")

    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        // Left tabular clock time aligned cleanly with the node center.
        Text(
            clockTime(group.startMs),
            style = MaterialTheme.typography.labelMedium,
            color = Ink.secondary,
            maxLines = 1,
            modifier = Modifier.width(44.dp).padding(top = 11.dp),
        )

        // Vertical timeline rail + semantic dot.
        Column(
            Modifier.width(20.dp).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.width(1.dp).height(13.dp)
                    .background(if (isFirstInDay) Color.Transparent else railColor),
            )
            Box(
                Modifier.size(14.dp).background(dotColor.copy(alpha = if (isLive) 0.22f else 0.14f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(if (item is Item.Use || isLive) 7.dp else 6.dp).background(dotColor, CircleShape))
            }
            Box(
                Modifier.width(1.dp).weight(1f)
                    .background(if (isLastInDay) Color.Transparent else railColor),
            )
        }

        // Right event body.
        Box(Modifier.weight(1f).padding(start = 8.dp, bottom = if (isLastInDay) 4.dp else 10.dp)) {
            when (item) {
                is Item.Use -> UseCard(group.items.filterIsInstance<Item.Use>(), live, onOpenUse)
                is Item.Refused -> AlertTimelineCard(
                    title = repeatTitle(count, stringResource(R.string.ui_log_refused)),
                    who = deviceKind(item.device.platform, item.device.client).ifEmpty { item.device.name },
                    detail = withSpan(refusalText(item.reason, item.triesLeft)),
                    tint = StatusWarning,
                )
                is Item.UnlockFailed -> AlertTimelineCard(
                    title = repeatTitle(count, stringResource(R.string.ui_log_unlock_failed)),
                    who = deviceKind(item.device.platform, item.device.client).ifEmpty { item.device.name },
                    detail = withSpan(
                        if (item.triesLeft > 0) pluralStringResource(R.plurals.ui_unlock_tries_left, item.triesLeft, item.triesLeft)
                        else stringResource(R.string.ui_unlock_removed),
                    ),
                    tint = if (item.triesLeft == 0) StatusError else StatusWarning,
                )
                is Item.Paired -> QuietTimelineStrip(
                    title = stringResource(R.string.ui_log_paired),
                    detail = listOf(item.device.name, viaName(item.via)).filter { it.isNotEmpty() }.joinToString(" · "),
                )
                is Item.Removed -> QuietTimelineStrip(
                    title = stringResource(R.string.ui_log_removed),
                    detail = item.device.name,
                )
                is Item.RemovedAll -> QuietTimelineStrip(
                    title = stringResource(R.string.ui_log_removed_all),
                    detail = stringResource(R.string.ui_devices_count, item.count),
                )
                is Item.Password -> QuietTimelineStrip(
                    title = stringResource(when (item.action) {
                        "off" -> R.string.ui_log_password_off
                        "changed" -> R.string.ui_log_password_changed
                        else -> R.string.ui_log_password_set
                    }),
                    detail = "",
                )
                is Item.ServiceState -> QuietTimelineStrip(
                    title = stringResource(
                        when {
                            item.started -> R.string.ui_log_service_start
                            item.reason == RemoteService.STOP_REASON_NOTIFICATIONS -> R.string.ui_log_service_stop_notifications
                            else -> R.string.ui_log_service_stop
                        },
                    ),
                    detail = if (!item.started && item.durationMs > 0L) {
                        stringResource(R.string.ui_log_service_duration, formatDuration(item.durationMs))
                    } else "",
                )
                is Item.AuthFailed -> AlertTimelineCard(
                    title = repeatTitle(count, stringResource(R.string.ui_log_auth_failed)),
                    who = item.transport.uppercase(),
                    detail = withSpan(stringResource(R.string.ui_log_auth_failed_desc)),
                    tint = StatusWarning,
                )
                is Item.LeakDetected -> AlertTimelineCard(
                    title = repeatTitle(count, stringResource(R.string.ui_log_leak)),
                    who = item.device.name,
                    detail = withSpan(stringResource(R.string.ui_log_leak_desc)),
                    tint = StatusError,
                )
                is Item.SensitiveUse, is Item.Access -> PermissionCard(group)
            }
        }
    }
}

/**
 * One device's remote use, or several close together, as one card: who, when and by which route, then each app
 * it used with how long it was in front, how often it was opened and which permissions it used. With several
 * connections, the single ones behind the card show on request.
 */
@Composable
private fun UseCard(uses: List<Item.Use>, live: Set<String>, onOpenUse: (String) -> Unit) {
    val newest = uses.first()
    val oldest = uses.last()
    val single = uses.size == 1
    val isLive = uses.any { it.session in live }
    var open by rememberSaveable(oldest.session) { mutableStateOf(false) }
    val routes = uses.map { routeName(it.route) }.distinct().joinToString(" / ")
    val apps = remember(uses) { LogDigest.combine(uses.reversed().map { it.summary }) }
    val span = if (newest.endMs != null) stringResource(R.string.ui_log_span, clockTime(oldest.timeMs), clockTime(newest.endMs))
    else stringResource(R.string.ui_log_started_at, clockTime(oldest.timeMs))
    val busy = uses.sumOf { ((it.endMs ?: it.timeMs) - it.timeMs).coerceAtLeast(0) }

    Surface(
        onClick = { if (single) onOpenUse(newest.session) else open = !open },
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, if (isLive) Ink.live.copy(alpha = 0.35f) else Ink.cardBorder),
        modifier = Modifier.fillMaxWidth().shadow(
            elevation = 2.dp, shape = AppShapes.Card, ambientColor = Color(0x14101828), spotColor = Color(0x10101828),
        ),
    ) {
        Column(Modifier.padding(horizontal = 13.dp, vertical = 11.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(deviceIcon(newest.device.platform), null, tint = Ink.primary, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    newest.device.name.ifEmpty { stringResource(R.string.ui_unknown_device) },
                    style = MaterialTheme.typography.titleSmall,
                    color = Ink.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                when {
                    isLive -> StatusPill(stringResource(R.string.ui_in_progress), Ink.live)
                    else -> Surface(shape = CircleShape, color = Ink.fill) {
                        Text(
                            if (single) formatDuration(busy) else pluralStringResource(R.plurals.ui_log_merged_uses, uses.size, uses.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = Ink.secondary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                Icon(
                    when {
                        single -> RemoteIcons.ChevronRight
                        open -> RemoteIcons.ChevronUp
                        else -> RemoteIcons.ChevronDown
                    },
                    if (single) null else stringResource(if (open) R.string.ui_log_hide_each else R.string.ui_log_show_each),
                    tint = Ink.tertiary,
                    modifier = Modifier.size(13.dp),
                )
            }

            Text(
                (if (single) listOf(span, routes) else listOf(span, formatDuration(busy), routes)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = Ink.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )

            if (apps.isNotEmpty()) Column(Modifier.padding(top = 6.dp)) {
                apps.take(MAX_APPS_SHOWN).forEach { AppSummaryRow(it) }
                if (apps.size > MAX_APPS_SHOWN) Text(
                    pluralStringResource(R.plurals.ui_log_more_apps, apps.size - MAX_APPS_SHOWN, apps.size - MAX_APPS_SHOWN),
                    style = MaterialTheme.typography.labelSmall,
                    color = Ink.tertiary,
                    modifier = Modifier.padding(start = 30.dp, top = 2.dp),
                )
            }

            if (!single && open) Column(Modifier.padding(top = 8.dp)) {
                uses.forEach { use ->
                    Row(
                        Modifier.fillMaxWidth().clip(AppShapes.Small).clickable { onOpenUse(use.session) }
                            .padding(horizontal = 4.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (use.endMs != null) stringResource(R.string.ui_log_span, clockTime(use.timeMs), clockTime(use.endMs))
                            else stringResource(R.string.ui_log_started_at, clockTime(use.timeMs)),
                            style = MaterialTheme.typography.bodySmall,
                            color = Ink.primary,
                        )
                        Text(
                            listOf(routeName(use.route), use.apps.joinToString(", ")).filter { it.isNotEmpty() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = Ink.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(start = 8.dp),
                        )
                        if (use.session in live) StatusPill(stringResource(R.string.ui_in_progress), Ink.live)
                        Icon(RemoteIcons.ChevronRight, null, tint = Ink.tertiary, modifier = Modifier.padding(start = 4.dp).size(12.dp))
                    }
                }
            }
        }
    }
}

private const val MAX_APPS_SHOWN = 4

/** One app in a use: its icon and name, time in front, how often it was opened, and the permissions it used. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppSummaryRow(app: LogDigest.AppUse) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        PackageIcon(app.packageName, Modifier.padding(top = 1.dp).size(22.dp))
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    app.label.ifEmpty { app.packageName },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = Ink.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                val facts = buildList {
                    if (app.foregroundMs >= 60_000L) add(stringResource(R.string.ui_log_in_front, formatDuration(app.foregroundMs)))
                    if (app.opens > 1) add(pluralStringResource(R.plurals.ui_log_opened_times, app.opens, app.opens))
                }
                if (facts.isNotEmpty()) Text(
                    facts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.secondary,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (app.permissions.isNotEmpty()) PermissionChips(app.permissions, Modifier.padding(top = 4.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PermissionChips(permissions: List<LogDigest.Permission>, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        permissions.forEach { permission ->
            Surface(shape = AppShapes.Small, color = StatusWarning.copy(alpha = 0.10f)) {
                Text(
                    permissionText(permission),
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusWarning,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun permissionText(permission: LogDigest.Permission): String {
    val name = permissionName(permission.kind)
    val counted = if (permission.count > 1) stringResource(R.string.ui_perm_count, name, permission.count) else name
    return if (permission.durationMs >= 60_000L) stringResource(R.string.ui_perm_time, counted, formatDuration(permission.durationMs))
    else counted
}

@Composable
internal fun permissionName(kind: String): String = stringResource(
    when (kind) {
        "camera" -> R.string.ui_perm_camera
        "microphone" -> R.string.ui_perm_microphone
        "contacts" -> R.string.ui_perm_contacts
        "accounts" -> R.string.ui_perm_accounts
        "sms" -> R.string.ui_perm_sms
        "call_log" -> R.string.ui_perm_call_log
        "phone" -> R.string.ui_perm_phone
        "calendar" -> R.string.ui_perm_calendar
        "media" -> R.string.ui_perm_media
        "clipboard" -> R.string.ui_perm_clipboard
        "screen_capture" -> R.string.ui_perm_screen_capture
        else -> R.string.ui_perm_location
    },
)

/**
 * Permissions an app on the virtual screen used with no use to show them in (no controller connected, or the
 * security list): the app, each permission with how often and how long, over which span, and who was connected.
 */
@Composable
private fun PermissionCard(group: LogDigest.Group) {
    val items = group.items
    val head = group.item
    val label = when (head) {
        is Item.SensitiveUse -> head.label
        is Item.Access -> head.label
        else -> ""
    }
    val packageName = when (head) {
        is Item.SensitiveUse -> head.packageName
        is Item.Access -> head.packageName
        else -> ""
    }
    val permissions = remember(items) {
        val kinds = LinkedHashMap<String, LongArray>()
        items.reversed().forEach { item ->
            when (item) {
                is Item.SensitiveUse -> kinds.getOrPut(item.kind) { LongArray(2) }.let {
                    it[0]++
                    it[1] += ((item.endMs ?: item.timeMs) - item.timeMs).coerceAtLeast(0)
                }
                is Item.Access -> kinds.getOrPut(item.kind) { LongArray(2) }.let { it[0] += item.count.toLong() }
                else -> Unit
            }
        }
        kinds.map { (kind, totals) -> LogDigest.Permission(kind, totals[0].toInt(), totals[1]) }
    }
    val devices = items.flatMap {
        when (it) {
            is Item.SensitiveUse -> it.devices
            is Item.Access -> it.devices
            else -> emptyList()
        }
    }.distinct()
    val stillOn = head is Item.SensitiveUse && head.endMs == null
    val end = group.endMs ?: head.timeMs
    val span = if (end - group.startMs >= 60_000L) stringResource(R.string.ui_log_span, clockTime(group.startMs), clockTime(end)) else ""
    val who = if (devices.isEmpty()) stringResource(R.string.ui_log_no_controller) else devices.joinToString(", ")

    Surface(
        shape = AppShapes.Control,
        color = StatusWarning.copy(alpha = 0.06f),
        border = BorderStroke(0.5.dp, StatusWarning.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
            PackageIcon(packageName, Modifier.padding(top = 1.dp).size(22.dp))
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        label.ifEmpty { packageName },
                        style = MaterialTheme.typography.titleSmall,
                        color = Ink.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (stillOn) StatusPill(stringResource(R.string.ui_in_progress), StatusWarning)
                }
                PermissionChips(permissions, Modifier.padding(top = 5.dp))
                Text(
                    listOf(span, who).filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 5.dp),
                )
            }
        }
    }
}

/** An installed app's icon, or a quiet placeholder while it loads or when the app is gone. */
@Composable
private fun PackageIcon(packageName: String, modifier: Modifier) {
    val context = LocalContext.current
    val icon by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, packageName) {
        value = if (packageName.isEmpty()) null else withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96).asImageBitmap()
            }.getOrNull()
        }
    }
    val bitmap = icon
    if (bitmap != null) Image(bitmap, null, modifier.clip(AppShapes.Small))
    else Box(modifier.background(Ink.fill, AppShapes.Small), contentAlignment = Alignment.Center) {
        Icon(RemoteIcons.Apps, null, tint = Ink.tertiary, modifier = Modifier.size(12.dp))
    }
}

@Composable
private fun repeatTitle(count: Int, title: String): String =
    if (count > 1) stringResource(R.string.ui_log_repeat, title, count) else title

@Composable
private fun AlertTimelineCard(title: String, who: String, detail: String, tint: Color) {
    Surface(
        shape = AppShapes.Control,
        color = tint.copy(alpha = 0.08f),
        border = BorderStroke(0.5.dp, tint.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = tint, modifier = Modifier.weight(1f))
                if (who.isNotEmpty()) {
                    Text(who, style = MaterialTheme.typography.labelSmall, color = Ink.secondary, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
                }
            }
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Ink.primary, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

@Composable
private fun QuietTimelineStrip(title: String, detail: String) {
    Surface(
        shape = AppShapes.Control,
        color = Ink.fill,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Ink.primary)
            if (detail.isNotEmpty()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = Ink.secondary, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

@Composable
private fun viaName(via: String): String = when (via) {
    "link" -> stringResource(R.string.ui_via_link)
    "qr" -> stringResource(R.string.ui_via_qr)
    "code" -> stringResource(R.string.ui_via_code)
    else -> ""
}

@Composable
private fun refusalText(reason: String, triesLeft: Int): String = when (reason) {
    "key_mismatch" -> stringResource(R.string.ui_refused_key_mismatch)
    "used_up" -> stringResource(R.string.ui_refused_used_up)
    "wrong_code" -> pluralStringResource(R.plurals.ui_refused_wrong, triesLeft, triesLeft)
    "expired" -> stringResource(R.string.ui_refused_expired)
    else -> stringResource(R.string.ui_refused_no_code)
}

/**
 * One remote use in full: which device, when, by which route, and a timeline of every app it brought to the
 * front, so the owner can tell exactly what was done. Reads directly from the in-memory log cache.
 */
@Composable
fun SessionDetailScreen(app: RemoteApp, session: String, onBack: () -> Unit) {
    val version by app.connectionLog.version.collectAsStateWithLifecycle()
    val snapshot by app.sessions.snapshot.collectAsStateWithLifecycle()
    val trustVersion by app.trust.version.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf(false) }

    val result by produceState<Result<Item.Use?>?>(null, session, version) {
        value = withContext(Dispatchers.IO) { runCatching { app.connectionLog.useBySession(session) } }
    }
    val loaded = result
    val use = loaded?.getOrNull()
    if (use == null) {
        SubScreen(stringResource(R.string.ui_use_title), onBack = onBack) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (loaded == null) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                else Text(stringResource(if (loaded.isFailure) R.string.ui_log_load_failed else R.string.ui_log_no_matches))
            }
        }
        return
    }
    val live = snapshot.viewers.any { it.session == session }
    val device = remember(trustVersion) { app.trust.device(use.device.id) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    if (live) LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(30_000) } }
    val end = use.endMs ?: if (live) now else use.events.last().timeMs
    val events = remember(use) { LogDigest.compactEvents(use.events) }
    if (confirm && device != null) ConfirmDialog(
        stringResource(R.string.ui_not_me_action), stringResource(R.string.ui_remove_device_note, device.name), stringResource(R.string.ui_remove),
        onConfirm = {
            confirm = false
            if (live) app.sessions.disconnect(session)
            app.trust.revokeDevice(device.id)
        }, onDismiss = { confirm = false },
    )
    SubScreen(stringResource(R.string.ui_use_title), onBack = onBack) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                Card {
                    ListRow(use.device.name.ifEmpty { stringResource(R.string.ui_unknown_device) },
                        listOf(deviceKind(use.device.platform, use.device.client), use.device.os).filter { it.isNotEmpty() }.joinToString(" · "),
                        leading = { IconTile(deviceIcon(use.device.platform)) }) {
                        if (live) StatusPill(stringResource(R.string.ui_in_progress), Ink.live)
                        else TrailingValue(stringResource(R.string.ui_ended), Ink.secondary)
                    }
                }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat(stringResource(R.string.ui_stat_start), "${dayName(use.timeMs)} ${clockTime(use.timeMs)}", Modifier.weight(1f))
                    Stat(stringResource(R.string.ui_stat_duration), formatDuration(end - use.timeMs), Modifier.weight(1f))
                    Stat(stringResource(R.string.ui_stat_route), routeName(use.route), Modifier.weight(1f))
                }

                if (use.summary.isNotEmpty()) {
                    GroupTitle(stringResource(R.string.ui_log_apps_title), Modifier.padding(top = 24.dp))
                    Card {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                            use.summary.forEach { AppSummaryRow(it) }
                        }
                    }
                }

                GroupTitle(stringResource(R.string.ui_timeline), Modifier.padding(top = 24.dp))
            }
            itemsIndexed(events) { i, event ->
                Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        // An app stays in front until another one opens or the use ends, whatever it used meanwhile.
                        val next = events.drop(i + 1).firstOrNull { it is Event.AppOpened || it is Event.Ended }?.timeMs ?: end
                        val (title, detail, color) = when (event) {
                            is Event.Unlocked -> Triple(stringResource(R.string.ui_tl_unlocked), "", Ink.secondary)
                            is Event.Connected -> Triple(stringResource(R.string.ui_tl_connected),
                                stringResource(R.string.ui_tl_connected_detail, routeName(event.route)), Ink.live)
                            is Event.RouteChanged -> Triple(stringResource(R.string.ui_tl_route, routeName(event.route)), "", Ink.secondary)
                            is Event.AppOpened -> Triple(stringResource(R.string.ui_tl_app, event.label),
                                if (next > event.timeMs && (next != end || !live)) stringResource(R.string.ui_tl_for, formatDuration(next - event.timeMs))
                                else stringResource(R.string.ui_tl_still), Ink.primary)
                            is Event.Ended -> Triple(stringResource(R.string.ui_tl_ended), "", Ink.secondary)
                            is Event.SensitiveUse -> Triple(
                                stringResource(
                                    if (event.active) R.string.ui_tl_sensitive_start else R.string.ui_tl_sensitive_stop,
                                    event.label, SecurityAlerts.sensitiveKindName(LocalContext.current, event.kind),
                                ),
                                "",
                                StatusWarning,
                            )
                            is Event.Access -> Triple(
                                stringResource(R.string.ui_tl_access, event.label, permissionName(event.kind), event.count),
                                if (event.timeMs - event.firstMs >= 60_000L) {
                                    stringResource(R.string.ui_log_span, clockTime(event.firstMs), clockTime(event.timeMs))
                                } else "",
                                StatusWarning,
                            )
                        }
                        TimelineRow(clockTime(event.timeMs), title, detail, color, last = i == events.lastIndex)
                    }
                }
            }
            item {
                if (use.endMs == null && !live) GroupFooter(stringResource(R.string.ui_tl_cut_short))
                if (device != null) Card(Modifier.padding(top = 24.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.ui_not_me), style = MaterialTheme.typography.titleSmall, color = Ink.primary)
                        Text(stringResource(R.string.ui_not_me_desc), style = MaterialTheme.typography.bodySmall, color = Ink.secondary,
                            modifier = Modifier.padding(top = 2.dp))
                        DangerSoftButton(
                            text = stringResource(R.string.ui_not_me_action),
                            modifier = Modifier.padding(top = 12.dp),
                            onClick = { confirm = true },
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(32.dp)) }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Surface(
        shape = AppShapes.Control,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, Ink.cardBorder),
        modifier = modifier.then(
            Modifier.shadow(
                elevation = 2.dp,
                shape = AppShapes.Control,
                ambientColor = Color(0x14101828),
                spotColor = Color(0x10101828),
            )
        ),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = Ink.secondary, maxLines = 1)
            Text(value, style = MaterialTheme.typography.titleSmall, color = Ink.primary, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun TimelineRow(time: String, title: String, detail: String, color: Color, last: Boolean) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Text(time, style = MaterialTheme.typography.labelMedium, color = Ink.secondary, maxLines = 1,
            modifier = Modifier.width(48.dp).padding(top = 10.dp))
        Column(Modifier.width(16.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 15.dp).size(8.dp).background(color, CircleShape))
            if (!last) Box(Modifier.padding(top = 4.dp).width(1.dp).weight(1f).background(MaterialTheme.colorScheme.outlineVariant))
        }
        Column(Modifier.weight(1f).padding(start = 10.dp, top = 8.dp, bottom = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Ink.primary)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = Ink.secondary,
                modifier = Modifier.padding(top = 2.dp))
        }
    }
}
