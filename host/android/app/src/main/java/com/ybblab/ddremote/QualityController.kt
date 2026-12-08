// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote

/**
 * Picks how many frames per second and how many bits per second the stream may use.
 *
 * It steps down one level as soon as a viewer cannot keep up (the send queue overflowed) and steps back up one
 * level after a quiet stretch, so a bad link settles at a lower, steady rate instead of stuttering at a high one.
 * The viewer can also cap the rate. Android virtual displays are composed at 60 Hz, which is the ceiling.
 */
internal class QualityController(private val now: () -> Long) {
    data class Level(val fps: Int, val bitrateScale: Double)

    private var level = 0
    private var cap = 60
    private var lastChange = Long.MIN_VALUE / 2
    private var lastCongestion = Long.MIN_VALUE / 2

    @Synchronized fun current(): Level = LEVELS[maxOf(level, floorLevel())]

    /** The viewer's cap in frames per second; 60 means automatic. Returns true when the level changed. */
    @Synchronized fun setCap(fps: Int): Boolean {
        val before = current()
        cap = fps.coerceIn(1, 60)
        level = maxOf(level, floorLevel())
        return current() != before
    }

    /** A viewer's queue overflowed. Returns true when the level changed. */
    @Synchronized fun onCongestion(): Boolean {
        val t = now()
        lastCongestion = t
        if (t - lastChange < STEP_DOWN_GAP_MS || level >= LEVELS.lastIndex) return false
        level++
        lastChange = t
        return true
    }

    /** Call regularly. Returns true when a quiet stretch lets the level step back up. */
    @Synchronized fun tick(): Boolean {
        val t = now()
        if (level <= floorLevel() || t - lastCongestion < STEP_UP_QUIET_MS || t - lastChange < STEP_UP_QUIET_MS) return false
        level--
        lastChange = t
        return true
    }

    @Synchronized fun reset() {
        level = 0
        cap = 60
        lastChange = Long.MIN_VALUE / 2
        lastCongestion = Long.MIN_VALUE / 2
    }

    private fun floorLevel() = LEVELS.indexOfFirst { it.fps <= cap }.coerceAtLeast(0)

    companion object {
        val LEVELS = listOf(Level(60, 1.0), Level(30, 0.7), Level(15, 0.5), Level(10, 0.35), Level(5, 0.25))
        const val STEP_DOWN_GAP_MS = 1_500L
        const val STEP_UP_QUIET_MS = 8_000L
    }
}
