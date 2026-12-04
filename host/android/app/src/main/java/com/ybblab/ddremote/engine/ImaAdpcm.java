// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.engine;

/**
 * Self-contained stereo IMA-ADPCM encoder (48 kHz input downsampled 2x to 24 kHz stereo).
 * Each packet embeds its exact initial left/right predictors and step indices so a dropped
 * packet over UDP never causes decoder drift, while keeping step indices continuous across
 * consecutive packets.
 *
 * Frame layout (8-byte header + 1 byte per remaining stereo sample pair):
 *   [0..1] leftPredictor  (int16 LE) — sample 0 left
 *   [2]    leftIndex      (uint8, 0..88)
 *   [3]    reserved       (0)
 *   [4..5] rightPredictor (int16 LE) — sample 0 right
 *   [6]    rightIndex     (uint8, 0..88)
 *   [7]    reserved       (0)
 *   [8..]  per stereo sample i=1..N-1: low nibble = left code, high nibble = right code
 */
public final class ImaAdpcm {
    static final int[] INDEX_TABLE = {
            -1, -1, -1, -1, 2, 4, 6, 8,
            -1, -1, -1, -1, 2, 4, 6, 8
    };

    static final int[] STEP_TABLE = {
            7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
            19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
            50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
            130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
            337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
            876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
            2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
            5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
            15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
    };

    public static final class State {
        int leftIndex;
        int rightIndex;

        public void reset() {
            leftIndex = 0;
            rightIndex = 0;
        }
    }

    private ImaAdpcm() {}

    /**
     * Encodes interleaved 16-bit LE stereo PCM at 48 kHz into a 24 kHz stereo IMA-ADPCM packet.
     * {@code length} must be a multiple of 8 bytes (each 8 bytes = 2 stereo pairs @ 48 kHz = 1 @ 24 kHz).
     */
    public static byte[] encodeStereo48kTo24k(byte[] pcm, int length, State state) {
        int pairs = length / 8;
        if (pairs < 1) return new byte[0];
        byte[] out = new byte[8 + (pairs - 1)];

        int lPred = avgStereoPair(pcm, 0, 0);
        int rPred = avgStereoPair(pcm, 0, 2);
        int lIdx = clampIndex(state.leftIndex);
        int rIdx = clampIndex(state.rightIndex);

        out[0] = (byte) (lPred & 0xFF);
        out[1] = (byte) ((lPred >>> 8) & 0xFF);
        out[2] = (byte) lIdx;
        out[3] = 0;
        out[4] = (byte) (rPred & 0xFF);
        out[5] = (byte) ((rPred >>> 8) & 0xFF);
        out[6] = (byte) rIdx;
        out[7] = 0;

        for (int i = 1; i < pairs; i++) {
            int offset = i * 8;
            int lSample = avgStereoPair(pcm, offset, 0);
            int rSample = avgStereoPair(pcm, offset, 2);

            int lCode = encodeSample(lSample, lPred, lIdx);
            lPred = stepPredictor(lPred, lIdx, lCode);
            lIdx = clampIndex(lIdx + INDEX_TABLE[lCode]);

            int rCode = encodeSample(rSample, rPred, rIdx);
            rPred = stepPredictor(rPred, rIdx, rCode);
            rIdx = clampIndex(rIdx + INDEX_TABLE[rCode]);

            out[7 + i] = (byte) ((lCode & 0x0F) | ((rCode & 0x0F) << 4));
        }

        state.leftIndex = lIdx;
        state.rightIndex = rIdx;
        return out;
    }

    /** Decodes a 24 kHz stereo IMA-ADPCM packet back to interleaved 16-bit PCM (for tests/verification). */
    public static short[] decodeStereo24k(byte[] packet) {
        if (packet == null || packet.length < 8) return new short[0];
        int pairs = 1 + (packet.length - 8);
        short[] pcm = new short[pairs * 2];

        int lPred = (short) ((packet[0] & 0xFF) | ((packet[1] & 0xFF) << 8));
        int lIdx = clampIndex(packet[2] & 0xFF);
        int rPred = (short) ((packet[4] & 0xFF) | ((packet[5] & 0xFF) << 8));
        int rIdx = clampIndex(packet[6] & 0xFF);

        pcm[0] = (short) lPred;
        pcm[1] = (short) rPred;

        for (int i = 1; i < pairs; i++) {
            int packed = packet[7 + i] & 0xFF;
            int lCode = packed & 0x0F;
            int rCode = (packed >>> 4) & 0x0F;

            lPred = stepPredictor(lPred, lIdx, lCode);
            lIdx = clampIndex(lIdx + INDEX_TABLE[lCode]);
            rPred = stepPredictor(rPred, rIdx, rCode);
            rIdx = clampIndex(rIdx + INDEX_TABLE[rCode]);

            pcm[i * 2] = (short) lPred;
            pcm[i * 2 + 1] = (short) rPred;
        }
        return pcm;
    }

    private static int avgStereoPair(byte[] pcm, int offset, int channelByteOffset) {
        int a = readLe16(pcm, offset + channelByteOffset);
        int b = readLe16(pcm, offset + 4 + channelByteOffset);
        return (a + b) >> 1;
    }

    private static int readLe16(byte[] b, int off) {
        return (short) ((b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8));
    }

    private static int encodeSample(int sample, int predictor, int index) {
        int step = STEP_TABLE[index];
        int diff = sample - predictor;
        int code = 0;
        if (diff < 0) {
            code = 8;
            diff = -diff;
        }
        if (diff >= step) {
            code |= 4;
            diff -= step;
        }
        step >>= 1;
        if (diff >= step) {
            code |= 2;
            diff -= step;
        }
        step >>= 1;
        if (diff >= step) {
            code |= 1;
        }
        return code;
    }

    private static int stepPredictor(int predictor, int index, int code) {
        int step = STEP_TABLE[index];
        int delta = step >> 3;
        if ((code & 4) != 0) delta += step;
        if ((code & 2) != 0) delta += step >> 1;
        if ((code & 1) != 0) delta += step >> 2;
        if ((code & 8) != 0) predictor -= delta;
        else predictor += delta;
        if (predictor > 32767) return 32767;
        if (predictor < -32768) return -32768;
        return predictor;
    }

    private static int clampIndex(int index) {
        return Math.max(0, Math.min(88, index));
    }
}
