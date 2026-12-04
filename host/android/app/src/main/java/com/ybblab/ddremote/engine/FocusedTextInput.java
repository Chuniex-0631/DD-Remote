// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.engine;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;

/** Writes only to the input-focused editor on the engine's own virtual display. */
final class FocusedTextInput {
    private static final String TAG = "RemoteTextInput";

    private FocusedTextInput() {}

    static boolean insert(int displayId, String packageName, String text) {
        if (displayId <= Display.DEFAULT_DISPLAY) return false;
        UiAutomation automation = null;
        boolean connected = false;
        try {
            Class<?> connectionType = Class.forName("android.app.IUiAutomationConnection");
            Object connection = Class.forName("android.app.UiAutomationConnection").getConstructor().newInstance();
            automation = UiAutomation.class.getConstructor(Looper.class, connectionType)
                    .newInstance(Looper.getMainLooper(), connection);
            UiAutomation.class.getMethod("connect", int.class)
                    .invoke(automation, UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            connected = true;
            AccessibilityServiceInfo info = automation.getServiceInfo();
            info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            automation.setServiceInfo(info);

            // Window state can arrive after the short-lived connection is established.
            long deadline = SystemClock.uptimeMillis() + 350;
            do {
                AccessibilityNodeInfo editor = findFocusedEditor(automation, displayId);
                if (editor != null && editor.refresh() && editor.isFocused()
                        && editor.getPackageName() != null && packageName.contentEquals(editor.getPackageName())) {
                    return insertAtSelection(editor, text);
                }
                SystemClock.sleep(35);
            } while (SystemClock.uptimeMillis() < deadline);
        } catch (Exception error) {
            Log.w(TAG, "Could not reach the virtual display editor", error);
        } finally {
            if (connected) {
                try {
                    UiAutomation.class.getMethod("destroy").invoke(automation);
                } catch (Exception error) {
                    Log.w(TAG, "Could not disconnect text input", error);
                }
            }
        }
        return false;
    }

    private static AccessibilityNodeInfo findFocusedEditor(UiAutomation automation, int displayId) {
        List<AccessibilityWindowInfo> windows = automation.getWindowsOnAllDisplays().get(displayId);
        if (windows == null) return null;
        for (AccessibilityWindowInfo window : windows) {
            if (window.getDisplayId() != displayId || !window.isFocused()
                    || window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo root = window.getRoot();
            return root == null ? null : root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        }
        return null;
    }

    private static boolean insertAtSelection(AccessibilityNodeInfo editor, String text) {
        if (!editor.isEditable() || !editor.isEnabled() || !editor.isVisibleToUser() || editor.isPassword()
                || !editor.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT)) return false;
        CharSequence value = editor.isShowingHintText() ? null : editor.getText();
        String current = value == null ? "" : value.toString();
        if (!current.isEmpty() && !editor.getActionList().contains(
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_SELECTION)) return false;
        int start = current.isEmpty() ? 0 : editor.getTextSelectionStart();
        int end = current.isEmpty() ? 0 : editor.getTextSelectionEnd();
        if (start < 0 || end < 0 || start > current.length() || end > current.length()) return false;
        int left = Math.min(start, end), right = Math.max(start, end);
        int maxLength = editor.getMaxTextLength();
        if (maxLength >= 0 && current.length() - (right - left) + text.length() > maxLength) return false;
        Bundle replacement = new Bundle();
        replacement.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                current.substring(0, left) + text + current.substring(right));
        if (!editor.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, replacement)) return false;

        Bundle selection = new Bundle();
        int cursor = left + text.length();
        selection.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursor);
        selection.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursor);
        editor.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selection);
        return true;
    }
}
