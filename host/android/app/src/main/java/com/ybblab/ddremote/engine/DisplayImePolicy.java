// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.engine;

import android.content.Context;
import android.os.IBinder;
import android.util.Log;

import java.lang.reflect.Method;

/**
 * Chooses where the soft keyboard of the virtual display may appear. Without a policy the keyboard of an app
 * running on the virtual display can open on the phone's physical screen. The default hides it there; the
 * viewer types with its own keyboard. {@link #LOCAL} lets Android show the keyboard inside the stream.
 */
final class DisplayImePolicy {
    private static final String TAG = "RemoteImePolicy";
    static final int LOCAL = 0;
    static final int HIDE = 2;

    private final Object windows;
    private final Method setPolicy;
    private final boolean booleanPolicy;

    private DisplayImePolicy(Object windows, Method setPolicy) {
        this.windows = windows;
        this.setPolicy = setPolicy;
        this.booleanPolicy = setPolicy.getParameterTypes()[1] == boolean.class;
    }

    static DisplayImePolicy open() {
        try {
            IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                    .getMethod("getService", String.class).invoke(null, Context.WINDOW_SERVICE);
            if (binder == null) return null;
            Class<?> windowClass = Class.forName("android.view.IWindowManager");
            Object windows = Class.forName("android.view.IWindowManager$Stub")
                    .getMethod("asInterface", IBinder.class).invoke(null, binder);
            Method method;
            try {
                method = windowClass.getMethod("setDisplayImePolicy", int.class, int.class);
            } catch (NoSuchMethodException booleanOnly) {
                method = windowClass.getMethod("setShouldShowIme", int.class, boolean.class);
            }
            return new DisplayImePolicy(windows, method);
        } catch (Throwable error) {
            Log.w(TAG, "IME policy unavailable", error);
            return null;
        }
    }

    boolean set(int displayId, int policy) {
        try {
            if (booleanPolicy) setPolicy.invoke(windows, displayId, policy == LOCAL);
            else setPolicy.invoke(windows, displayId, policy);
            return true;
        } catch (Throwable error) {
            Log.w(TAG, "Could not set IME policy", error);
            return false;
        }
    }
}
