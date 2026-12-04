package com.ybblab.ddremote.engine;

interface IRemoteTextInput {
    int commit(int displayId, int uid, String packageName, String text);
}
