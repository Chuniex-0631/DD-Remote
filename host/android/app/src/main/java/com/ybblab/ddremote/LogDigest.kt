// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote

import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.TreeMap

/**
 * The connection log read back as the owner sees it: each remote use as one item with its timeline, and each
 * pairing, refusal and removal as an item of its own. Newest first.
 */
object LogDigest {
    /** A controller as written in the log. Every field may be empty. */
    data class Device(val id: String, val name: String, val platform: String, val model: String, val os: String, val client: String) {
        companion object {
            fun of(json: JSONObject?): Device = Device(
                json?.optString("id").orEmpty(), json?.optString("name").orEmpty(), json?.optString("platform").orEmpty(),
                json?.optString("model").orEmpty(), json?.optString("os").orEmpty(), json?.optString("client").orEmpty(),
            )
        }
    }

    sealed interface Event {
        val timeMs: Long
        data class Unlocked(override val timeMs: Long) : Event
        data class Connected(override val timeMs: Long, val route: String) : Event
        data class RouteChanged(override val timeMs: Long, val route: String) : Event
        data class AppOpened(override val timeMs: Long, val label: String, val component: String) : Event
        /** An app on the virtual screen started or stopped using the camera, microphone or location ([kind]). */
        data class SensitiveUse(
            override val timeMs: Long, val kind: String, val label: String, val active: Boolean, val packageName: String = "",
        ) : Event
        /** An app used a permission [count] times from [firstMs] until [timeMs]. */
        data class Access(
            override val timeMs: Long, val kind: String, val label: String, val packageName: String, val count: Int, val firstMs: Long,
        ) : Event
        data class Ended(override val timeMs: Long) : Event
    }

    /** A permission an app used: how many times and, for the camera, microphone and ongoing location, for how long. */
    data class Permission(val kind: String, val count: Int, val durationMs: Long)

    /** What one app did during a use: how long it was in front, how often it was opened, and what it used. */
    data class AppUse(
        val label: String,
        val packageName: String,
        val opens: Int,
        val foregroundMs: Long,
        val permissions: List<Permission>,
    )

    sealed interface Item {
        val timeMs: Long

        /** One remote use: from the controller connecting until it left. [endMs] is null while it lasts or if the
         * phone stopped before the end could be written. */
        data class Use(
            val session: String,
            val device: Device,
            override val timeMs: Long,
            val endMs: Long?,
            val route: String,
            val apps: List<String>,
            val events: List<Event>,
            /** Each app the use touched, in the order it first appeared. */
            val summary: List<AppUse> = emptyList(),
        ) : Item

        data class Paired(override val timeMs: Long, val device: Device, val via: String) : Item
        data class Refused(override val timeMs: Long, val device: Device, val reason: String, val triesLeft: Int) : Item
        data class Removed(override val timeMs: Long, val device: Device) : Item
        data class RemovedAll(override val timeMs: Long, val count: Int) : Item
        /** A wrong access password; [triesLeft] 0 means the device was removed for it. */
        data class UnlockFailed(override val timeMs: Long, val device: Device, val triesLeft: Int) : Item
        /** The access password was set, changed or turned off ([action] "set", "changed" or "off"). */
        data class Password(override val timeMs: Long, val action: String) : Item
        /**
         * The remote service was turned on or off on the phone. [reason] is empty when the owner did it, or why remote
         * stopped by itself ("notifications_off").
         */
        data class ServiceState(override val timeMs: Long, val started: Boolean, val durationMs: Long = 0L, val reason: String = "") : Item
        /** An unknown or revoked token tried to reach the server. */
        data class AuthFailed(override val timeMs: Long, val transport: String) : Item
        /** A remote app window appeared on the physical display. */
        data class LeakDetected(override val timeMs: Long, val device: Device, val component: String) : Item
        /**
         * One use of the camera, microphone or location ([kind]) by an app on the virtual screen, from start to
         * [endMs] (null while it lasts, or when the phone stopped before the end was written). [devices] were
         * connected when it started.
         */
        data class SensitiveUse(
            override val timeMs: Long,
            val kind: String,
            val label: String,
            val packageName: String,
            val devices: List<String>,
            val endMs: Long?,
            /** True when a connected use shows it already, so the full list leaves it out. */
            val attached: Boolean = false,
        ) : Item

        /**
         * A permission ([kind]) used [count] times by an app on the virtual screen from [firstMs] until [lastMs];
         * [timeMs] is when it was written. [attached] as for [SensitiveUse].
         */
        data class Access(
            override val timeMs: Long,
            val kind: String,
            val label: String,
            val packageName: String,
            val count: Int,
            val firstMs: Long,
            val lastMs: Long,
            val devices: List<String>,
            val attached: Boolean,
        ) : Item
    }

    /** Sums what [events] say each app did; an app in front, or a sensor still on, at the end runs until [endMs]. */
    fun summarize(events: List<Event>, endMs: Long?): List<AppUse> {
        class Acc(val label: String, val packageName: String) {
            var opens = 0
            var foregroundMs = 0L
            val permissions = LinkedHashMap<String, LongArray>() // kind -> [count, durationMs]
            fun add(kind: String, count: Int, durationMs: Long) {
                val totals = permissions.getOrPut(kind) { LongArray(2) }
                totals[0] += count.toLong()
                totals[1] += durationMs
            }
        }
        val apps = LinkedHashMap<String, Acc>()
        val byLabel = HashMap<String, String>()
        fun app(label: String, packageName: String): Acc {
            val key = packageName.ifEmpty { byLabel[label] ?: label }
            if (packageName.isNotEmpty()) byLabel[label] = packageName
            return apps.getOrPut(key) { Acc(label, packageName) }
        }
        val end = endMs ?: events.lastOrNull()?.timeMs ?: 0L
        var front: Pair<Acc, Long>? = null
        val sensing = HashMap<String, Pair<Acc, Long>>()
        for (event in events) {
            when (event) {
                is Event.AppOpened -> {
                    front?.let { (acc, since) -> acc.foregroundMs += (event.timeMs - since).coerceAtLeast(0) }
                    val acc = app(event.label, event.component.substringBefore('/'))
                    if (front?.first !== acc) acc.opens++
                    front = acc to event.timeMs
                }
                is Event.SensitiveUse -> {
                    val acc = app(event.label, event.packageName)
                    val key = "${event.kind}|${acc.label}"
                    if (event.active) {
                        if (key !in sensing) sensing[key] = acc to event.timeMs
                    } else sensing.remove(key)?.let { (open, since) ->
                        open.add(event.kind, 1, (event.timeMs - since).coerceAtLeast(0))
                    }
                }
                is Event.Access -> app(event.label, event.packageName).add(event.kind, event.count, 0L)
                is Event.Ended -> {
                    front?.let { (acc, since) -> acc.foregroundMs += (event.timeMs - since).coerceAtLeast(0) }
                    front = null
                }
                is Event.Unlocked, is Event.Connected, is Event.RouteChanged -> Unit
            }
        }
        front?.let { (acc, since) -> acc.foregroundMs += (end - since).coerceAtLeast(0) }
        sensing.forEach { (key, open) -> open.first.add(key.substringBefore('|'), 1, (end - open.second).coerceAtLeast(0)) }
        return apps.values.map { acc ->
            AppUse(acc.label, acc.packageName, acc.opens, acc.foregroundMs,
                acc.permissions.map { (kind, totals) -> Permission(kind, totals[0].toInt(), totals[1]) })
        }
    }

    /** Adds up what several uses did, app by app, keeping the order apps first appeared in (oldest use first). */
    fun combine(summaries: List<List<AppUse>>): List<AppUse> {
        val apps = LinkedHashMap<String, AppUse>()
        for (summary in summaries) for (use in summary) {
            val key = use.packageName.ifEmpty { use.label }
            val old = apps[key]
            apps[key] = if (old == null) use else {
                val kinds = LinkedHashMap<String, Permission>()
                (old.permissions + use.permissions).forEach { p ->
                    val seen = kinds[p.kind]
                    kinds[p.kind] = if (seen == null) p else Permission(p.kind, seen.count + p.count, seen.durationMs + p.durationMs)
                }
                AppUse(old.label, old.packageName.ifEmpty { use.packageName }, old.opens + use.opens,
                    old.foregroundMs + use.foregroundMs, kinds.values.toList())
            }
        }
        return apps.values.toList()
    }

    fun build(entries: List<ConnectionLog.Entry>): List<Item> {
        val builder = Builder()
        for (entry in entries) builder.add(entry)
        return builder.snapshot()
    }

    data class Position(val timeMs: Long, val seq: Long) : Comparable<Position> {
        override fun compareTo(other: Position): Int = compareValuesBy(this, other, Position::timeMs, Position::seq)
    }

    data class Row(val position: Position, val item: Item)

    /**
     * Rows next to each other in the list that say the same thing, shown as one: the same device coming back
     * within [MERGE_GAP_MS], or the same refusal, probe or sensor use repeating. Newest first; the stored records
     * stay one per event and the detail of each use stays whole.
     */
    data class Group(val rows: List<Row>) {
        init { require(rows.isNotEmpty()) }
        val position: Position get() = rows.first().position
        val item: Item get() = rows.first().item
        val items: List<Item> get() = rows.map(Row::item)
        val size: Int get() = rows.size
        /** When the oldest of them began. */
        val startMs: Long get() = rows.last().item.let { if (it is Item.Access) it.firstMs else it.timeMs }
        /** When the newest of them ended; null while it lasts or when its end was never written. */
        val endMs: Long? get() = when (val newest = item) {
            is Item.Use -> newest.endMs
            is Item.SensitiveUse -> newest.endMs
            is Item.Access -> newest.lastMs
            else -> newest.timeMs
        }
    }

    /** How long a gap still counts as the same stretch of use. */
    const val MERGE_GAP_MS = 10 * 60_000L

    /** Filter values of the log page: everything, remote uses only, or security events only. */
    const val FILTER_ALL = 0
    const val FILTER_USES = 1
    const val FILTER_SECURITY = 2

    fun passes(item: Item, filter: Int): Boolean = when (filter) {
        FILTER_USES -> item is Item.Use
        FILTER_SECURITY -> isSecurity(item)
        // A permission used while a controller was connected shows inside that use.
        else -> !(item is Item.SensitiveUse && item.attached) && !(item is Item.Access && item.attached)
    }

    /** The app a permission row belongs to, or null for any other row. */
    private fun permissionApp(item: Item): String? = when (item) {
        is Item.SensitiveUse -> item.packageName
        is Item.Access -> item.packageName
        else -> null
    }

    /** True when [older], listed right after [newer], reads as more of the same and joins its group. */
    fun joins(newer: Item, older: Item, zone: ZoneId): Boolean {
        val olderEnd = when (older) {
            is Item.Use -> older.endMs ?: older.timeMs
            is Item.SensitiveUse -> older.endMs ?: older.timeMs
            is Item.Access -> older.lastMs
            else -> older.timeMs
        }
        if (newer.timeMs - olderEnd > MERGE_GAP_MS) return false
        if (day(newer.timeMs, zone) != day(older.timeMs, zone)) return false
        return when (newer) {
            is Item.Use -> older is Item.Use && sameDevice(newer.device, older.device)
            is Item.AuthFailed -> older is Item.AuthFailed && newer.transport == older.transport
            is Item.Refused -> older is Item.Refused && newer.reason == older.reason && sameDevice(newer.device, older.device)
            is Item.UnlockFailed -> older is Item.UnlockFailed && sameDevice(newer.device, older.device)
            is Item.SensitiveUse, is Item.Access -> permissionApp(newer).let { it != null && it.isNotEmpty() && it == permissionApp(older) }
            is Item.LeakDetected -> older is Item.LeakDetected && newer.component == older.component &&
                sameDevice(newer.device, older.device)
            else -> false
        }
    }

    /** Groups rows already in list order (newest first). */
    fun group(rows: List<Row>, zone: ZoneId): List<Group> {
        val groups = ArrayList<Group>()
        var open: ArrayList<Row>? = null
        for (row in rows) {
            val current = open
            if (current != null && joins(current.last().item, row.item, zone)) current.add(row)
            else {
                current?.let { groups.add(Group(it)) }
                open = arrayListOf(row)
            }
        }
        open?.let { groups.add(Group(it)) }
        return groups
    }

    /** A use's timeline without the same app shown twice in a row. */
    fun compactEvents(events: List<Event>): List<Event> = buildList {
        for (event in events) {
            val last = lastOrNull()
            if (event is Event.AppOpened && last is Event.AppOpened && last.label == event.label) continue
            if (event is Event.Access && last is Event.Access && last.kind == event.kind && last.packageName == event.packageName) {
                set(lastIndex, event.copy(count = last.count + event.count, firstMs = last.firstMs))
                continue
            }
            add(event)
        }
    }

    fun day(timeMs: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(timeMs).atZone(zone).toLocalDate()

    private fun sameDevice(a: Device, b: Device): Boolean {
        val key = a.id.ifEmpty { a.name }
        return key.isNotEmpty() && key == b.id.ifEmpty { b.name }
    }
    data class DeviceHistory(val last: Item.Use?, val routeCounts: Map<String, Int>)

    /** Updates only the affected timeline rows. The sorted index supports reading a window at a time. */
    class Builder {
        private class MutableUse(
            val session: String,
            val device: Device,
            val timeMs: Long,
            var endMs: Long?,
            var route: String,
            val appSet: LinkedHashSet<String>,
            val events: ArrayList<Event>,
        ) {
            fun freeze(includeEvents: Boolean = true): Item.Use =
                Item.Use(session, device, timeMs, endMs, route, appSet.toList(), if (includeEvents) events.toList() else emptyList(),
                    summarize(events, endMs))
        }

        private sealed interface Indexed {
            data class Use(val session: String) : Indexed
            data class Other(val index: Int) : Indexed
        }

        private val rows = TreeMap<Position, Indexed>()
        private val uses = HashMap<String, MutableUse>()
        private val sessionsByDevice = HashMap<String, MutableList<MutableUse>>()
        private val others = ArrayList<Item>()
        // Where each camera/microphone/location use still open sits in [others], so its end can fill it in.
        private val openSensitive = HashMap<String, Int>()
        // A right password is shown as the first step of the use that follows it from the same device.
        private val unlockedAt = HashMap<String, Long>()

        fun add(entry: ConnectionLog.Entry) {
            val data = entry.data
            val position = Position(entry.timeMs, entry.seq)
            val previousSize = others.size
            when (entry.type) {
                ConnectionLog.Type.SESSION_START -> {
                    val session = data.optString("session")
                    val route = data.optString("route")
                    val device = Device.of(data.optJSONObject("device"))
                    val events = ArrayList<Event>(4)
                    unlockedAt.remove(device.id)?.let { events.add(Event.Unlocked(it)) }
                    events.add(Event.Connected(entry.timeMs, route))
                    val use = MutableUse(session, device, entry.timeMs, null, route, LinkedHashSet(), events)
                    uses[session] = use
                    rows[position] = Indexed.Use(session)
                    sessionsByDevice.getOrPut(device.id) { ArrayList() }.add(use)
                }
                ConnectionLog.Type.ROUTE -> uses[data.optString("session")]?.let { use ->
                    val route = data.optString("route")
                    use.route = route
                    use.events.add(Event.RouteChanged(entry.timeMs, route))
                }
                ConnectionLog.Type.APP -> {
                    val sessions = data.optJSONArray("sessions")
                    val label = data.optString("label")
                    val component = data.optString("component")
                    for (i in 0 until (sessions?.length() ?: 0)) {
                        uses[sessions!!.optString(i)]?.let { use ->
                            use.appSet.add(label)
                            use.events.add(Event.AppOpened(entry.timeMs, label, component))
                        }
                    }
                }
                ConnectionLog.Type.SESSION_END -> uses[data.optString("session")]?.let { use ->
                    use.endMs = entry.timeMs
                    use.events.add(Event.Ended(entry.timeMs))
                }
                ConnectionLog.Type.PAIRED -> others.add(Item.Paired(entry.timeMs, Device.of(data.optJSONObject("device")), data.optString("via")))
                ConnectionLog.Type.PAIR_REFUSED -> others.add(
                    Item.Refused(entry.timeMs, Device.of(data.optJSONObject("device")), data.optString("reason"), data.optInt("triesLeft")),
                )
                ConnectionLog.Type.REMOVED -> others.add(Item.Removed(entry.timeMs, Device.of(data.optJSONObject("device"))))
                ConnectionLog.Type.REMOVED_ALL -> others.add(Item.RemovedAll(entry.timeMs, data.optInt("count")))
                ConnectionLog.Type.UNLOCKED -> unlockedAt[Device.of(data.optJSONObject("device")).id] = entry.timeMs
                ConnectionLog.Type.UNLOCK_FAILED -> others.add(
                    Item.UnlockFailed(entry.timeMs, Device.of(data.optJSONObject("device")), data.optInt("triesLeft")),
                )
                ConnectionLog.Type.PASSWORD -> others.add(Item.Password(entry.timeMs, data.optString("action")))
                ConnectionLog.Type.SERVICE_START -> others.add(Item.ServiceState(entry.timeMs, started = true))
                ConnectionLog.Type.SERVICE_STOP -> others.add(
                    Item.ServiceState(
                        entry.timeMs, started = false, durationMs = data.optLong("durationMs", 0L),
                        reason = data.optString("reason"),
                    ),
                )
                ConnectionLog.Type.SENSITIVE_USE -> addSensitiveUse(entry)
                ConnectionLog.Type.APP_ACCESS -> addAccess(entry)
                ConnectionLog.Type.AUTH_FAILED -> others.add(Item.AuthFailed(entry.timeMs, data.optString("transport")))
                ConnectionLog.Type.LEAK_DETECTED -> others.add(
                    Item.LeakDetected(entry.timeMs, Device.of(data.optJSONObject("device")), data.optString("component")),
                )
            }
            if (others.size > previousSize) rows[position] = Indexed.Other(previousSize)
        }

        private fun addSensitiveUse(entry: ConnectionLog.Entry) {
            val data = entry.data
            val kind = data.optString("kind")
            val label = data.optString("label")
            val packageName = data.optString("package")
            val active = data.optBoolean("active")
            val key = "$kind|$packageName"
            val sessions = data.optJSONArray("sessions")
            var attached = false
            for (i in 0 until (sessions?.length() ?: 0)) {
                uses[sessions!!.optString(i)]?.let { use ->
                    use.events.add(Event.SensitiveUse(entry.timeMs, kind, label, active, packageName))
                    attached = true
                }
            }
            if (active) {
                val devices = data.optJSONArray("devices")
                val names = List(devices?.length() ?: 0) { devices!!.optString(it) }.filter { it.isNotEmpty() }
                openSensitive[key] = others.size
                others.add(Item.SensitiveUse(entry.timeMs, kind, label, packageName, names, null, attached))
            } else {
                val index = openSensitive.remove(key) ?: return
                val open = others[index] as? Item.SensitiveUse ?: return
                others[index] = open.copy(endMs = entry.timeMs)
            }
        }

        private fun addAccess(entry: ConnectionLog.Entry) {
            val data = entry.data
            val kind = data.optString("kind")
            val label = data.optString("label")
            val packageName = data.optString("package")
            val count = data.optInt("count", 1)
            val first = data.optLong("firstMs", entry.timeMs).takeIf { it in 1..entry.timeMs } ?: entry.timeMs
            val last = data.optLong("lastMs", entry.timeMs).coerceIn(first, entry.timeMs)
            val sessions = data.optJSONArray("sessions")
            var attached = false
            for (i in 0 until (sessions?.length() ?: 0)) {
                uses[sessions!!.optString(i)]?.let { use ->
                    use.events.add(Event.Access(last, kind, label, packageName, count, first))
                    attached = true
                }
            }
            val devices = data.optJSONArray("devices")
            val names = List(devices?.length() ?: 0) { devices!!.optString(it) }.filter { it.isNotEmpty() }
            others.add(Item.Access(entry.timeMs, kind, label, packageName, count, first, last, names, attached))
        }

        fun use(session: String): Item.Use? = uses[session]?.freeze()

        fun snapshot(): List<Item> = slice(null, rows.size, includeEvents = true).map { it.item }

        fun slice(before: Position?, limit: Int, includeEvents: Boolean = false): List<Row> {
            val range = if (before == null) rows else rows.headMap(before, false)
            return range.descendingMap().entries.asSequence().take(limit).map { (position, value) ->
                val item = when (value) {
                    is Indexed.Use -> uses.getValue(value.session).freeze(includeEvents)
                    is Indexed.Other -> others[value.index]
                }
                Row(position, item)
            }.toList()
        }

        /** Every day that has a record passing [filter], newest first. */
        fun days(filter: Int, zone: ZoneId): List<LocalDate> {
            val days = java.util.TreeSet<LocalDate>()
            var skipUntil = Long.MAX_VALUE
            for ((position, value) in rows.descendingMap()) {
                if (position.timeMs >= skipUntil) continue
                val item = when (value) {
                    is Indexed.Use -> if (filter == FILTER_SECURITY) continue else null
                    is Indexed.Other -> others[value.index]
                }
                if (item != null && !passes(item, filter)) continue
                val day = day(position.timeMs, zone)
                days.add(day)
                // The rest of that day adds nothing; carry on from the day before it.
                skipUntil = day.atStartOfDay(zone).toInstant().toEpochMilli()
            }
            return days.descendingSet().toList()
        }

        fun useCountSince(timeMs: Long): Int = rows.tailMap(Position(timeMs, Long.MIN_VALUE)).values.count { it is Indexed.Use }

        fun deviceHistory(deviceId: String): DeviceHistory {
            val sessions = sessionsByDevice[deviceId].orEmpty()
            return DeviceHistory(sessions.maxByOrNull { it.timeMs }?.freeze(includeEvents = false), sessions.groupingBy { it.route }.eachCount())
        }
    }

    fun matches(item: Item, terms: List<String>, day: String): Boolean {
        val values = when (item) {
            is Item.Use -> listOf(item.device.name, item.device.model, item.route) + item.apps +
                item.events.filterIsInstance<Event.AppOpened>().map { it.component.substringBefore('/') } +
                item.events.filterIsInstance<Event.SensitiveUse>().flatMap { listOf(it.label, it.kind) } +
                item.events.filterIsInstance<Event.Access>().flatMap { listOf(it.label, it.packageName, it.kind) }
            is Item.Paired -> listOf(item.device.name, item.device.model, item.via)
            is Item.Refused -> listOf(item.device.name, item.device.model, item.reason)
            is Item.Removed -> listOf(item.device.name, item.device.model)
            is Item.UnlockFailed -> listOf(item.device.name, item.device.model)
            is Item.SensitiveUse -> listOf(item.label, item.packageName, item.kind) + item.devices
            is Item.Access -> listOf(item.label, item.packageName, item.kind) + item.devices
            is Item.LeakDetected -> listOf(item.device.name, item.device.model, item.component)
            is Item.AuthFailed -> listOf(item.transport)
            is Item.Password, is Item.ServiceState, is Item.RemovedAll -> emptyList()
        }
        return terms.all { term -> day.contains(term) || values.any { it.contains(term, ignoreCase = true) } }
    }

    /** True for the items the "security" filter shows: pairings, refusals, removals, auth probes and screen leaks. */
    fun isSecurity(item: Item): Boolean = item !is Item.Use && item !is Item.ServiceState
}
