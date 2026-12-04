// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote

import java.util.ArrayDeque

/**
 * Per-viewer send queue that keeps the picture current instead of complete.
 *
 * - JPEG frames are independent, so only the newest one is worth sending.
 * - H.264 delta frames depend on their predecessors. When the link cannot keep up, dropping a single delta
 *   corrupts everything until the next key frame, so the queue drops all queued video, ignores deltas until a
 *   key frame arrives, and asks the caller to request one.
 * - Control messages stay ordered. A peer that cannot drain them is disconnected.
 */
internal class OutboundQueue(
    private val maxQueuedVideo: Int = MAX_QUEUED_VIDEO,
    private val maxQueuedAudio: Int = MAX_QUEUED_AUDIO,
    private val maxControlBytes: Int = 512 * 1024,
    private val maxControlMessages: Int = 128,
) {
    enum class Kind { H264_KEY, H264_DELTA, JPEG, AUDIO, CONTROL }
    enum class Offer { QUEUED, DROPPED, RESYNC, OVERFLOW }

    class Item(val opcode: Int, val payload: ByteArray, val kind: Kind)

    private val lock = Object()
    private val items = ArrayDeque<Item>()
    private val audioItems = ArrayDeque<Item>()
    private var awaitingKey = false
    private var closed = false
    private var controlBytes = 0
    private var controlMessages = 0

    val size: Int get() = synchronized(lock) { items.size + audioItems.size }
    val isAwaitingKeyFrame: Boolean get() = synchronized(lock) { awaitingKey }

    fun offerH264(packet: ByteArray, key: Boolean): Offer = synchronized(lock) {
        if (closed) return Offer.DROPPED
        if (key) {
            removeVideo()
            awaitingKey = false
            items.addLast(Item(OP_BINARY, packet, Kind.H264_KEY))
            lock.notifyAll()
            return Offer.QUEUED
        }
        if (awaitingKey) return Offer.DROPPED
        if (queuedVideo() >= maxQueuedVideo) {
            removeVideo()
            awaitingKey = true
            return Offer.RESYNC
        }
        items.addLast(Item(OP_BINARY, packet, Kind.H264_DELTA))
        lock.notifyAll()
        Offer.QUEUED
    }

    fun offerJpeg(packet: ByteArray): Offer = synchronized(lock) {
        if (closed) return Offer.DROPPED
        items.removeAll { it.kind == Kind.JPEG }
        items.addLast(Item(OP_BINARY, packet, Kind.JPEG))
        lock.notifyAll()
        Offer.QUEUED
    }

    /**
     * Queues a short audio frame in its own bounded queue so video congestion never stalls or drops audio.
     * When full, only the oldest audio frame is discarded without disturbing video state.
     */
    fun offerAudio(packet: ByteArray): Offer = synchronized(lock) {
        if (closed) return Offer.DROPPED
        while (audioItems.size >= maxQueuedAudio) audioItems.removeFirst()
        audioItems.addLast(Item(OP_BINARY, packet, Kind.AUDIO))
        lock.notifyAll()
        Offer.QUEUED
    }

    fun offerControl(opcode: Int, payload: ByteArray): Offer = synchronized(lock) {
        if (closed) return Offer.DROPPED
        if (controlMessages >= maxControlMessages || payload.size > maxControlBytes - controlBytes) {
            close()
            return Offer.OVERFLOW
        }
        controlBytes += payload.size
        controlMessages++
        items.addLast(Item(opcode, payload, Kind.CONTROL))
        lock.notifyAll()
        Offer.QUEUED
    }

    /** Blocks until something is queued; null once closed. Audio jumps ahead of video but never ahead of control. */
    fun take(): Item? = synchronized(lock) {
        while (items.isEmpty() && audioItems.isEmpty() && !closed) lock.wait()
        if (closed) return null
        if (items.firstOrNull()?.kind == Kind.CONTROL) {
            val item = items.removeFirst()
            controlBytes -= item.payload.size
            controlMessages--
            return item
        }
        if (audioItems.isNotEmpty()) return audioItems.pollFirst()
        items.pollFirst()
    }

    fun close() = synchronized(lock) {
        closed = true
        items.clear()
        audioItems.clear()
        controlBytes = 0
        controlMessages = 0
        lock.notifyAll()
    }

    private fun queuedVideo() = items.count { it.kind == Kind.H264_KEY || it.kind == Kind.H264_DELTA }

    private fun removeVideo() {
        items.removeAll { it.kind == Kind.H264_KEY || it.kind == Kind.H264_DELTA }
    }

    companion object {
        const val OP_BINARY = 0x2
        const val MAX_QUEUED_VIDEO = 3
        const val MAX_QUEUED_AUDIO = 6
    }
}
