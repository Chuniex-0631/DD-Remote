package com.ybblab.ddremote.engine;

oneway interface IRemoteEngineListener {
    void onFrame(long frameAtMs, in byte[] jpeg);
    void onH264(int streamId, long ptsUs, int flags, in byte[] data);
    void onAudio(int streamId, long ptsUs, int flags, in byte[] data);
    void onState(String json);
}
