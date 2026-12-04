// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.InputStream
import java.net.ProtocolException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/** Reads complete client messages, yielding interleaved control frames as they arrive. */
internal class WebSocketReader(source: InputStream) {
    data class Frame(val opcode: Int, val payload: ByteArray)

    private val input = DataInputStream(source)
    private var fragments: ByteArrayOutputStream? = null
    private var fragmentedOpcode = 0

    fun read(): Frame? {
        while (true) {
            val first = input.read()
            if (first < 0) return null
            val second = input.readUnsignedByte()
            val opcode = first and 0x0f
            val final = first and 0x80 != 0
            val control = opcode in 8..10
            checkFrame(first and 0x70 == 0 && second and 0x80 != 0)
            checkFrame(opcode in 0..2 || control)
            val sizeCode = second and 0x7f
            checkFrame(!control || (final && sizeCode <= 125))
            val size = when (sizeCode) {
                126 -> input.readUnsignedShort().toLong().also { checkFrame(it >= 126) }
                127 -> input.readLong().also { checkFrame(it >= 65_536) }
                else -> sizeCode.toLong()
            }
            val pending = fragments
            checkFrame(control || ((opcode == 0) == (pending != null)))
            val previousSize = if (opcode == 0) pending!!.size() else 0
            checkFrame(size <= MAX_MESSAGE - previousSize)
            val mask = ByteArray(4).also(input::readFully)
            val payload = ByteArray(size.toInt()).also(input::readFully)
            for (i in payload.indices) payload[i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()

            if (control) {
                if (opcode == 8) {
                    checkFrame(payload.size != 1)
                    if (payload.isNotEmpty()) {
                        val code = ((payload[0].toInt() and 255) shl 8) or (payload[1].toInt() and 255)
                        checkFrame(code in 1000..1014 && code !in 1004..1006 || code in 3000..4999)
                        validateText(payload, 2)
                    }
                }
                return Frame(opcode, payload)
            }
            if (pending != null) {
                pending.write(payload)
                if (!final) continue
                fragments = null
                return message(fragmentedOpcode, pending.toByteArray())
            }
            if (final) return message(opcode, payload)
            fragmentedOpcode = opcode
            fragments = ByteArrayOutputStream().apply { write(payload) }
        }
    }

    private fun message(opcode: Int, payload: ByteArray): Frame {
        if (opcode == 1) validateText(payload)
        return Frame(opcode, payload)
    }

    private fun validateText(payload: ByteArray, offset: Int = 0) {
        try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(payload, offset, payload.size - offset))
        } catch (_: CharacterCodingException) {
            throw ProtocolException("Invalid WebSocket text")
        }
    }

    private fun checkFrame(valid: Boolean) {
        if (!valid) throw ProtocolException("Invalid WebSocket frame")
    }

    private companion object {
        const val MAX_MESSAGE = 512 * 1024
    }
}
