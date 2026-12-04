// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

'use strict';

const IMA_INDEX_TABLE = new Int8Array([
  -1, -1, -1, -1, 2, 4, 6, 8,
  -1, -1, -1, -1, 2, 4, 6, 8,
]);

const IMA_STEP_TABLE = new Int16Array([
  7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
  19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
  50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
  130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
  337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
  876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
  2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
  5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
  15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767,
]);

function clampIndex(idx) {
  return idx < 0 ? 0 : idx > 88 ? 88 : idx;
}

function stepIma(predictor, index, code) {
  const step = IMA_STEP_TABLE[index];
  let delta = step >> 3;
  if (code & 4) delta += step;
  if (code & 2) delta += step >> 1;
  if (code & 1) delta += step >> 2;
  predictor = (code & 8) ? (predictor - delta) : (predictor + delta);
  return predictor > 32767 ? 32767 : predictor < -32768 ? -32768 : predictor;
}

class DdAudioPlayerProcessor extends AudioWorkletProcessor {
  constructor() {
    super();
    this.outRate = sampleRate || 48000;
    // 0.6 s stereo ring buffer at hardware output rate.
    this.capacity = Math.max(4096, Math.round(this.outRate * 0.6));
    this.ringL = new Float32Array(this.capacity);
    this.ringR = new Float32Array(this.capacity);
    this.readPos = 0;
    this.writePos = 0;
    this.available = 0;
    this.primed = false;
    this.preFill = Math.round(this.outRate * 0.045); // ~45 ms jitter cushion
    this.maxFill = Math.round(this.outRate * 0.16);  // cap latency at ~160 ms
    this.trimTo = Math.round(this.outRate * 0.065);
    this.lastL = 0;
    this.lastR = 0;
    this.fadeRemaining = 0;
    this.fadeLen = Math.max(64, Math.round(this.outRate * 0.005));

    this.port.onmessage = event => {
      const msg = event.data;
      if (!msg) return;
      if (msg.type === 'pcm') {
        this.pushResampled(msg.left, msg.right, msg.sampleRate || 48000);
      } else if (msg.type === 'adpcm') {
        this.decodeAndPushAdpcm(new Uint8Array(msg.bytes), msg.sampleRate || 24000);
      } else if (msg.type === 'flush') {
        this.readPos = 0;
        this.writePos = 0;
        this.available = 0;
        this.primed = false;
        this.lastL = 0;
        this.lastR = 0;
      }
    };
  }

  decodeAndPushAdpcm(packet, inRate) {
    if (packet.length < 8) return;
    const pairs = 1 + (packet.length - 8);
    const left = new Float32Array(pairs);
    const right = new Float32Array(pairs);

    let lPred = (packet[0] | (packet[1] << 8));
    if (lPred & 0x8000) lPred -= 0x10000;
    let lIdx = clampIndex(packet[2]);

    let rPred = (packet[4] | (packet[5] << 8));
    if (rPred & 0x8000) rPred -= 0x10000;
    let rIdx = clampIndex(packet[6]);

    left[0] = lPred / 32768;
    right[0] = rPred / 32768;

    for (let i = 1; i < pairs; i++) {
      const packed = packet[7 + i];
      const lCode = packed & 0x0F;
      const rCode = (packed >>> 4) & 0x0F;

      lPred = stepIma(lPred, lIdx, lCode);
      lIdx = clampIndex(lIdx + IMA_INDEX_TABLE[lCode]);
      rPred = stepIma(rPred, rIdx, rCode);
      rIdx = clampIndex(rIdx + IMA_INDEX_TABLE[rCode]);

      left[i] = lPred / 32768;
      right[i] = rPred / 32768;
    }
    this.pushResampled(left, right, inRate);
  }

  pushResampled(left, right, inRate) {
    const count = left.length;
    if (!count) return;
    const r = right || left;
    const cap = this.capacity;

    if (inRate === this.outRate) {
      for (let i = 0; i < count; i++) {
        this.ringL[this.writePos] = left[i];
        this.ringR[this.writePos] = r[i];
        this.writePos = (this.writePos + 1) % cap;
      }
      this.available = Math.min(cap, this.available + count);
    } else {
      const ratio = inRate / this.outRate;
      const outCount = Math.max(1, Math.round(count / ratio));
      for (let i = 0; i < outCount; i++) {
        const pos = i * ratio;
        const idx = Math.floor(pos);
        const frac = pos - idx;
        const next = idx + 1 < count ? idx + 1 : idx;
        const lv = left[idx] + (left[next] - left[idx]) * frac;
        const rv = r[idx] + (r[next] - r[idx]) * frac;
        this.ringL[this.writePos] = lv;
        this.ringR[this.writePos] = rv;
        this.writePos = (this.writePos + 1) % cap;
      }
      this.available = Math.min(cap, this.available + outCount);
    }

    if (this.available > this.maxFill) {
      const drop = this.available - this.trimTo;
      this.readPos = (this.readPos + drop) % cap;
      this.available -= drop;
    }
    if (!this.primed && this.available >= this.preFill) {
      this.primed = true;
      this.fadeRemaining = this.fadeLen;
    }
  }

  process(_inputs, outputs) {
    const output = outputs[0];
    if (!output || output.length === 0) return true;
    const outL = output[0];
    const outR = output.length > 1 ? output[1] : null;
    const frames = outL.length;

    if (!this.primed || this.available === 0) {
      // Smoothly decay previous sample to zero to avoid audible clicks on pause/underrun.
      for (let i = 0; i < frames; i++) {
        this.lastL *= 0.92;
        this.lastR *= 0.92;
        outL[i] = this.lastL;
        if (outR) outR[i] = this.lastR;
      }
      if (this.available === 0) this.primed = false;
      return true;
    }

    const cap = this.capacity;
    for (let i = 0; i < frames; i++) {
      if (this.available > 0) {
        let lv = this.ringL[this.readPos];
        let rv = this.ringR[this.readPos];
        this.readPos = (this.readPos + 1) % cap;
        this.available--;
        if (this.fadeRemaining > 0) {
          const t = 1 - (this.fadeRemaining / this.fadeLen);
          lv *= t;
          rv *= t;
          this.fadeRemaining--;
        }
        this.lastL = lv;
        this.lastR = rv;
      } else {
        this.primed = false;
        this.lastL *= 0.92;
        this.lastR *= 0.92;
      }
      outL[i] = this.lastL;
      if (outR) outR[i] = this.lastR;
    }
    return true;
  }
}

registerProcessor('dd-audio-player', DdAudioPlayerProcessor);
