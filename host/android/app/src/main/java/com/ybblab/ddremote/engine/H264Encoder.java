// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.engine;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.Surface;

import java.nio.ByteBuffer;

/**
 * Low-latency scrcpy-style H.264 encoder reading directly from a Surface.
 * Emits Annex-B NAL units with SPS/PPS prepended to keyframes and computes the exact avc1.PPCCLL codec string.
 */
final class H264Encoder implements AutoCloseable {
    private static final String TAG = "RemoteH264Encoder";
    static final int FLAG_KEY_FRAME = 1;

    interface PacketListener {
        void onConfig(String codecString, int width, int height);
        void onPacket(long ptsUs, int flags, byte[] annexB);
    }

    private final int width;
    private final int height;
    private final PacketListener listener;
    private final MediaCodec codec;
    private final Surface inputSurface;
    private final Thread drainThread;
    private volatile boolean running = true;
    private volatile byte[] codecConfig;
    private volatile String codecString = "avc1.42E01F";

    H264Encoder(int width, int height, int bitRate, int fps, PacketListener listener) throws Exception {
        this.width = width;
        this.height = height;
        this.listener = listener;
        MediaCodec created = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        try {
            configureEncoder(created, width, height, bitRate, fps);
        } catch (Exception firstFailure) {
            // Retry with minimal mandatory keys if vendor codec rejects baseline/latency hints.
            created.reset();
            MediaFormat fallback = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
            fallback.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            fallback.setInteger(MediaFormat.KEY_BIT_RATE, bitRate);
            fallback.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
            fallback.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
            created.configure(fallback, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        }
        this.codec = created;
        this.inputSurface = created.createInputSurface();
        this.codec.start();
        this.drainThread = new Thread(this::drainLoop, "remote-h264-drain");
        this.drainThread.setDaemon(true);
        this.drainThread.start();
    }

    private static void configureEncoder(MediaCodec encoder, int width, int height, int bitRate, int fps) {
        MediaFormat format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        format.setInteger(MediaFormat.KEY_BIT_RATE, bitRate);
        format.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        format.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline);
        format.setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel51);
        if (Build.VERSION.SDK_INT >= 29) {
            format.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
        }
        // Constant bitrate keeps each frame's size predictable, which keeps the send queue short.
        format.setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR);
        // Real-time priority, and a repeated frame while the picture is still, so a viewer that joins
        // a quiet screen gets an image within half a second without waiting for a change.
        format.setInteger(MediaFormat.KEY_PRIORITY, 0);
        format.setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 500_000L);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
    }

    Surface getInputSurface() {
        return inputSurface;
    }

    String getCodecString() {
        return codecString;
    }

    /** Changes the target bitrate while running. */
    void setBitRate(int bitRate) {
        if (!running) return;
        try {
            Bundle params = new Bundle();
            params.putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, bitRate);
            codec.setParameters(params);
        } catch (Throwable ignored) {
        }
    }

    void requestSyncFrame() {
        if (!running) return;
        try {
            Bundle params = new Bundle();
            params.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
            codec.setParameters(params);
        } catch (Throwable ignored) {
        }
    }

    private void drainLoop() {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (running) {
            try {
                int index = codec.dequeueOutputBuffer(info, 25_000L);
                if (index == MediaCodec.INFO_TRY_AGAIN_LATER) continue;
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue;
                if (index < 0) continue;
                try {
                    ByteBuffer out = codec.getOutputBuffer(index);
                    if (out != null && info.size > 0) {
                        out.position(info.offset);
                        out.limit(info.offset + info.size);
                        byte[] bytes = new byte[info.size];
                        out.get(bytes);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            byte[] patchedConfig = H264SpsPatcher.patchAnnexB(bytes);
                            codecConfig = patchedConfig;
                            codecString = parseAvcCodecString(patchedConfig);
                            listener.onConfig(codecString, width, height);
                        } else {
                            boolean keyFrame = (info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
                            byte[] payload = keyFrame ? H264SpsPatcher.patchAnnexB(bytes) : bytes;
                            if (keyFrame && codecConfig != null && !startsWithSps(payload)) {
                                byte[] combined = new byte[codecConfig.length + payload.length];
                                System.arraycopy(codecConfig, 0, combined, 0, codecConfig.length);
                                System.arraycopy(payload, 0, combined, codecConfig.length, payload.length);
                                payload = combined;
                            }
                            listener.onPacket(info.presentationTimeUs, keyFrame ? FLAG_KEY_FRAME : 0, payload);
                        }
                    }
                } finally {
                    codec.releaseOutputBuffer(index, false);
                }
            } catch (Throwable error) {
                if (running) Log.w(TAG, "drainLoop stopped", error);
                break;
            }
        }
    }

    private static boolean startsWithSps(byte[] nal) {
        if (nal.length >= 5 && nal[0] == 0 && nal[1] == 0 && nal[2] == 0 && nal[3] == 1) {
            return (nal[4] & 0x1F) == 7;
        }
        if (nal.length >= 4 && nal[0] == 0 && nal[1] == 0 && nal[2] == 1) {
            return (nal[3] & 0x1F) == 7;
        }
        return false;
    }

    private static String parseAvcCodecString(byte[] config) {
        for (int i = 0; i + 7 < config.length; i++) {
            if (config[i] == 0 && config[i + 1] == 0 && config[i + 2] == 0 && config[i + 3] == 1 && (config[i + 4] & 0x1F) == 7) {
                return String.format("avc1.%02X%02X%02X", config[i + 5] & 0xFF, config[i + 6] & 0xFF, config[i + 7] & 0xFF);
            }
            if (config[i] == 0 && config[i + 1] == 0 && config[i + 2] == 1 && (config[i + 3] & 0x1F) == 7 && i + 6 < config.length) {
                return String.format("avc1.%02X%02X%02X", config[i + 4] & 0xFF, config[i + 5] & 0xFF, config[i + 6] & 0xFF);
            }
        }
        return "avc1.42E01F";
    }

    @Override
    public void close() {
        if (!running) return;
        running = false;
        try { codec.signalEndOfInputStream(); } catch (Throwable ignored) {}
        try { drainThread.join(400L); } catch (InterruptedException ignored) {}
        try { codec.stop(); } catch (Throwable ignored) {}
        try { codec.release(); } catch (Throwable ignored) {}
        try { inputSurface.release(); } catch (Throwable ignored) {}
    }
}
