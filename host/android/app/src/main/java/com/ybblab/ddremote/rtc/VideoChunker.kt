// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.rtc

import java.nio.ByteBuffer

/**
 * Wire format of one video frame on the unreliable video data channel.
 *
 * A frame is cut into messages of at most [MAX_PAYLOAD] bytes, each with a 22 byte header:
 * `0x03, flags (bit 0 = key frame), frameId u32, index u16, count u16, streamId u32, ptsUs i64` (big endian).
 * Frames are numbered one by one even when the sender drops them, so the viewer sees a gap and asks for a key
 * frame instead of decoding a picture that depends on a frame it never received.
 */
internal object VideoChunker {
    const val TYPE = 0x03
    const val HEADER = 22
    // RFC 8831 recommends <= 16 KiB messages on SCTP data channels so single UDP packet loss does not amplify.
    const val MAX_PAYLOAD = 15_000

    fun chunk(frameId: Int, streamId: Int, ptsUs: Long, key: Boolean, data: ByteArray): List<ByteBuffer> {
        val count = maxOf(1, (data.size + MAX_PAYLOAD - 1) / MAX_PAYLOAD)
        require(count <= 0xFFFF)
        return List(count) { index ->
            val from = index * MAX_PAYLOAD
            val length = minOf(MAX_PAYLOAD, data.size - from).coerceAtLeast(0)
            ByteBuffer.allocate(HEADER + length).apply {
                put(TYPE.toByte())
                put((if (key) 1 else 0).toByte())
                putInt(frameId)
                putShort(index.toShort())
                putShort(count.toShort())
                putInt(streamId)
                putLong(ptsUs)
                put(data, from, length)
                flip()
            }
        }
    }
}
