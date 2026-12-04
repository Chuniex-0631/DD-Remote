package com.ybblab.ddremote.engine;

import android.os.Bundle;
import android.os.IBinder;
import com.ybblab.ddremote.engine.IRemoteEngineListener;
import com.ybblab.ddremote.engine.IRemoteTextInput;

interface IRemoteEngine {
    int getProtocolVersion();
    int getUid();
    void attach(IBinder owner, IRemoteEngineListener listener, IRemoteTextInput textInput);
    Bundle execute(String command);
}
