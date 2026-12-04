// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.inputmethodservice.InputMethodService;
import android.provider.Settings;
import android.view.Display;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputBinding;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;

import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/** Commits controller text only through a system-created connection on the DD-Remote display. */
public final class RemoteInputMethod extends InputMethodService {
    public static final int NO_TARGET = 0;
    public static final int COMMITTED = 1;
    public static final int REJECTED = 2;

    private record Target(int displayId, int uid, String packageName, InputConnection connection) {}

    private static volatile Target target;
    private static final Set<ShowListener> showListeners = new CopyOnWriteArraySet<>();

    interface ShowListener {
        void onShow(int displayId, String packageName);
    }

    static void addShowListener(ShowListener listener) {
        showListeners.add(listener);
    }

    static void removeShowListener(ShowListener listener) {
        showListeners.remove(listener);
    }

    private static ComponentName component() {
        return new ComponentName(RemoteInputMethod.class.getPackageName(), RemoteInputMethod.class.getName());
    }

    public static boolean selected(Context context) {
        String selected = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        return component().equals(selected == null ? null : ComponentName.unflattenFromString(selected));
    }

    public static boolean enabled(Context context) {
        return context.getSystemService(InputMethodManager.class).getEnabledInputMethodList().stream()
                .anyMatch(info -> component().equals(info.getComponent()));
    }

    public static void openSettings(Context context) {
        if (enabled(context)) {
            context.getSystemService(InputMethodManager.class).showInputMethodPicker();
        } else {
            context.startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
        }
    }

    // Called from the Binder thread. The captured connection belongs to one input session; a stale
    // session is invalidated by Android and must never be retried against a newly focused editor.
    static int commit(int displayId, int uid, String packageName, String text) {
        Target current = target;
        if (displayId <= Display.DEFAULT_DISPLAY || current == null || current.displayId() != displayId
                || current.uid() != uid || !packageName.equals(current.packageName())) return NO_TARGET;
        return current.connection().commitText(text, 1) ? COMMITTED : REJECTED;
    }

    @Override
    public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        Display display = getDisplay();
        InputBinding binding = getCurrentInputBinding();
        InputConnection connection = getCurrentInputConnection();
        target = display != null && display.getDisplayId() > Display.DEFAULT_DISPLAY
                && binding != null && connection != null && info != null && info.packageName != null
                ? new Target(display.getDisplayId(), binding.getUid(), info.packageName, connection) : null;
    }

    @Override
    public void onFinishInput() {
        target = null;
        super.onFinishInput();
    }

    @Override
    public void onUnbindInput() {
        target = null;
        super.onUnbindInput();
    }

    @Override
    public void onDestroy() {
        target = null;
        super.onDestroy();
    }

    @Override
    public boolean onEvaluateInputViewShown() {
        Display display = getDisplay();
        return display != null && display.getDisplayId() == Display.DEFAULT_DISPLAY
                && super.onEvaluateInputViewShown();
    }

    @Override
    public boolean onShowInputRequested(int flags, boolean configChange) {
        Display display = getDisplay();
        if (display == null || display.getDisplayId() == Display.DEFAULT_DISPLAY) {
            return super.onShowInputRequested(flags, configChange);
        }
        Target current = target;
        if (!configChange && current != null && current.displayId() == display.getDisplayId()) {
            for (ShowListener listener : showListeners) listener.onShow(current.displayId(), current.packageName());
        }
        return false;
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override
    public View onCreateInputView() {
        Button change = new Button(this);
        change.setText(R.string.remote_input_change_keyboard);
        change.setOnClickListener(v -> {
            if (!switchToPreviousInputMethod()) getSystemService(InputMethodManager.class).showInputMethodPicker();
        });
        return change;
    }
}
