package com.ybblab.ddremote

import android.content.Context

/**
 * The size of the virtual screen. By default it is the phone's own screen, upright, which the engine knows;
 * a controller can pick another size, orientation or density, and the choice is kept for the next session.
 */
class DisplaySettings(context: Context) {
    data class Size(val width: Int, val height: Int, val density: Int)

    private val prefs = context.getSharedPreferences("display", Context.MODE_PRIVATE)

    /** The saved size, or null for the phone's own screen. */
    fun saved(): Size? {
        val width = prefs.getInt("width", 0)
        val height = prefs.getInt("height", 0)
        return if (width > 0 && height > 0) Size(width, height, prefs.getInt("density", 0)) else null
    }

    fun save(size: Size) {
        prefs.edit().putInt("width", size.width).putInt("height", size.height).putInt("density", size.density).apply()
    }

    fun reset() {
        prefs.edit().clear().apply()
    }

    /** Checks a size a controller asked for; the density is 0 when the engine should pick one. */
    fun validate(width: Int, height: Int, density: Int): Size? {
        if (width and 1 != 0 || height and 1 != 0) return null
        if (minOf(width, height) < 360 || maxOf(width, height) > 3840 || width.toLong() * height > 4_700_000L) return null
        return Size(width, height, if (density in 120..640) density else 0)
    }
}

/**
 * Tracks when the on-demand virtual display becomes idle after the last controller disconnects,
 * so brief reconnects keep open apps alive while idle standby leaves zero virtual display behind.
 */
internal class DisplayIdleTracker(private val graceMs: Long) {
    private var idleSinceMs: Long = 0L

    @Synchronized fun markActive() {
        idleSinceMs = 0L
    }

    @Synchronized fun markIdle(nowMs: Long) {
        if (idleSinceMs == 0L) idleSinceMs = nowMs
    }

    @Synchronized fun shouldRelease(nowMs: Long, hasActiveControllers: Boolean, force: Boolean): Boolean {
        if (hasActiveControllers) {
            idleSinceMs = 0L
            return false
        }
        if (force) return true
        return idleSinceMs > 0L && nowMs - idleSinceMs >= graceMs
    }

    @Synchronized fun markReleased() {
        idleSinceMs = 0L
    }
}
