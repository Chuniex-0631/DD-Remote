// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.engine;

import android.app.ActivityManager;
import android.app.TaskInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Process;
import android.os.UserHandle;
import android.view.Display;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Reads ActivityTaskManager root tasks per display to confirm task isolation and detect physical-screen leaks. */
final class DisplayContentInspector {
    private static final int MAX_AUDIO_TASKS = 256;

    private DisplayContentInspector() {}

    /** Package ownership must be unambiguous because an audio mix routes the whole UID. */
    static Set<String> audioPackages(ActivityManager manager, int displayId, Set<String> allowed, String homePackage) {
        if (manager == null || displayId <= Display.DEFAULT_DISPLAY || allowed.isEmpty()) return Set.of();
        try {
            List<ActivityManager.RunningTaskInfo> tasks = manager.getRunningTasks(MAX_AUDIO_TASKS);
            if (tasks == null || tasks.size() >= MAX_AUDIO_TASKS) return Set.of();
            var displayField = TaskInfo.class.getField("displayId");
            var userField = TaskInfo.class.getField("userId");
            int engineUser = (int) UserHandle.class.getMethod("getIdentifier").invoke(Process.myUserHandle());
            Set<String> virtual = new HashSet<>();
            Set<String> ambiguous = new HashSet<>();
            for (ActivityManager.RunningTaskInfo task : tasks) {
                if (!task.isRunning) continue;
                String base = packageName(task.baseActivity);
                String top = packageName(task.topActivity);
                String origin = packageName(task.origActivity);
                String entry = packageName(task.baseIntent == null ? null : task.baseIntent.getComponent());
                if (displayField.getInt(task) == displayId && userField.getInt(task) == engineUser
                        && base != null && base.equals(top) && (origin == null || origin.equals(base))
                        && (entry == null || entry.equals(base))) {
                    if (allowed.contains(base) && !homePackage.equals(base)) virtual.add(base);
                } else {
                    ambiguous.add(base);
                    ambiguous.add(top);
                    ambiguous.add(origin);
                    ambiguous.add(entry);
                }
            }
            virtual.removeAll(ambiguous);
            return virtual;
        } catch (ReflectiveOperationException | RuntimeException error) {
            return Set.of();
        }
    }

    private static String packageName(ComponentName component) {
        return component == null ? null : component.getPackageName();
    }

    static JSONArray virtualTasks(int displayId, ComponentName home) throws ReflectiveOperationException, JSONException {
        JSONArray result = new JSONArray();
        for (Task task : tasksOnDisplay(displayId)) {
            if (!home.equals(task.component)) {
                result.put(new JSONObject().put("id", task.id).put("component", task.component.flattenToString())
                        .put("active", task.visible));
            }
        }
        return result;
    }

    static boolean closeVirtualTask(int displayId, int taskId, ComponentName component, ComponentName home)
            throws ReflectiveOperationException {
        if (component == null || home.equals(component) || displayId <= Display.DEFAULT_DISPLAY) return false;
        boolean matches = tasksOnDisplay(displayId).stream().anyMatch(task -> task.id == taskId && component.equals(task.component));
        if (!matches) return false;
        Method remove = Class.forName("android.app.IActivityTaskManager").getMethod("removeTask", int.class);
        return Boolean.TRUE.equals(remove.invoke(taskManager(), taskId));
    }

    /** Brings a task already on the virtual display back to the front, as a phone's recents screen does. */
    static boolean openVirtualTask(int displayId, int taskId, ComponentName component, ComponentName home)
            throws ReflectiveOperationException {
        if (component == null || home.equals(component) || displayId <= Display.DEFAULT_DISPLAY) return false;
        boolean matches = tasksOnDisplay(displayId).stream().anyMatch(task -> task.id == taskId && component.equals(task.component));
        if (!matches) return false;
        Object manager = taskManager();
        for (Method method : Class.forName("android.app.IActivityTaskManager").getMethods()) {
            if (!method.getName().equals("moveTaskToFront")) continue;
            Class<?>[] types = method.getParameterTypes();
            // moveTaskToFront(IApplicationThread caller, String callingPackage, int taskId, int flags, Bundle options)
            if (types.length == 5 && types[1] == String.class && types[2] == int.class) {
                method.invoke(manager, null, "com.android.shell", taskId, 0, null);
                return true;
            }
        }
        return false;
    }

    /** Finds a root task belonging to [packageName] on [displayId], or -1 if none exists. */
    static int findRootTaskForPackage(int displayId, String packageName) {
        if (packageName == null || packageName.isEmpty() || displayId < Display.DEFAULT_DISPLAY) return -1;
        try {
            for (Task task : tasksOnDisplay(displayId)) {
                if (packageName.equals(task.component.getPackageName())) {
                    return task.id;
                }
            }
            // Fallback: inspect topActivity of root tasks in case baseIntent has no explicit component.
            for (Object root : rootTasks(displayId)) {
                if (root == null) continue;
                Class<?> type = root.getClass();
                if (type.getField("displayId").getInt(root) != displayId) continue;
                Object top = type.getField("topActivity").get(root);
                if (top instanceof ComponentName && packageName.equals(((ComponentName) top).getPackageName())) {
                    return type.getField("taskId").getInt(root);
                }
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    /** A drawn task is permitted only when both its visible activity and its task origin are known. */
    static boolean isAllowedContent(int displayId, Set<String> packages, ComponentName home) {
        return allowedForeground(displayId, packages, home) != null;
    }

    static ComponentName allowedForeground(int displayId, Set<String> packages, ComponentName home) {
        if (displayId <= Display.DEFAULT_DISPLAY) return null;
        try {
            List<?> roots = rootTasks(displayId);
            if (roots == null) return null;
            ComponentName foreground = null;
            for (Object root : roots) {
                Class<?> type = root.getClass();
                if (type.getField("displayId").getInt(root) != displayId) return null;
                if (!type.getField("visible").getBoolean(root)) continue;
                ComponentName base = (ComponentName) type.getField("baseActivity").get(root);
                ComponentName top = (ComponentName) type.getField("topActivity").get(root);
                if (!isAllowedActivity(base, packages, home) || !isAllowedActivity(top, packages, home)) {
                    return null;
                }
                if (foreground == null) foreground = top;
                int[] children = (int[]) type.getField("childTaskIds").get(root);
                if (children == null || children.length != 1 || children[0] != type.getField("taskId").getInt(root)) {
                    return null;
                }
            }
            return foreground;
        } catch (ReflectiveOperationException | RuntimeException error) {
            return null;
        }
    }

    private static boolean isAllowedActivity(ComponentName component, Set<String> packages, ComponentName home) {
        return component != null && (component.equals(home) || packages.contains(component.getPackageName()));
    }

    private static List<Task> tasksOnDisplay(int displayId) throws ReflectiveOperationException {
        List<Task> result = new ArrayList<>();
        if (displayId <= Display.DEFAULT_DISPLAY) return result;
        for (Object root : rootTasks(displayId)) {
            Class<?> type = root.getClass();
            int taskId = type.getField("taskId").getInt(root);
            int[] children = (int[]) type.getField("childTaskIds").get(root);
            // Only a leaf can be closed from this UI. Removing a container could also close its other tasks.
            if (type.getField("displayId").getInt(root) != displayId || children == null
                    || children.length != 1 || children[0] != taskId) continue;
            Intent intent = (Intent) type.getField("baseIntent").get(root);
            ComponentName component = intent == null ? null : intent.getComponent();
            if (component == null) component = (ComponentName) type.getField("baseActivity").get(root);
            if (component != null) result.add(new Task(taskId, component, type.getField("visible").getBoolean(root)));
        }
        return result;
    }

    private static final class Task {
        final int id;
        final ComponentName component;
        final boolean visible;

        Task(int id, ComponentName component, boolean visible) {
            this.id = id;
            this.component = component;
            this.visible = visible;
        }
    }

    static final class Snapshot {
        final boolean querySucceeded;
        final int activityCount;
        final String topComponent;
        final String topPackage;
        final String defaultTopComponent;
        final String defaultTopPackage;

        Snapshot(
                boolean querySucceeded,
                int activityCount,
                String topComponent,
                String defaultTopComponent
        ) {
            this.querySucceeded = querySucceeded;
            this.activityCount = activityCount;
            this.topComponent = topComponent;
            this.topPackage = packageOf(topComponent);
            this.defaultTopComponent = defaultTopComponent;
            this.defaultTopPackage = packageOf(defaultTopComponent);
        }

        private static String packageOf(String component) {
            if (component == null) {
                return null;
            }
            int slash = component.indexOf('/');
            return slash > 0 ? component.substring(0, slash) : null;
        }
    }

    static Snapshot inspect(int virtualDisplayId) {
        if (virtualDisplayId <= Display.DEFAULT_DISPLAY) {
            return new Snapshot(false, 0, null, null);
        }
        try {
            List<?> virtualTasks = rootTasks(virtualDisplayId);
            int count = activityCount(virtualTasks, virtualDisplayId);
            String top = topComponent(virtualTasks);
            String defaultTop = null;
            try {
                defaultTop = topComponent(rootTasks(Display.DEFAULT_DISPLAY));
            } catch (Throwable ignored) {
            }
            return new Snapshot(true, count, top, defaultTop);
        } catch (Throwable error) {
            return new Snapshot(false, 0, null, null);
        }
    }

    private static List<?> rootTasks(int displayId) throws ReflectiveOperationException {
        Class<?> managerClass = Class.forName("android.app.IActivityTaskManager");
        Method query;
        try {
            query = managerClass.getMethod("getAllRootTaskInfosOnDisplay", int.class);
        } catch (NoSuchMethodException stackInventory) {
            query = managerClass.getMethod("getAllStackInfosOnDisplay", int.class);
        }
        return (List<?>) query.invoke(taskManager(), displayId);
    }

    private static Object taskManager() throws ReflectiveOperationException {
        return Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
    }

    private static int activityCount(List<?> rootTasks, int displayId) throws ReflectiveOperationException {
        if (rootTasks == null) {
            return 0;
        }
        int count = 0;
        for (Object task : rootTasks) {
            if (task == null || task.getClass().getField("displayId").getInt(task) != displayId) {
                throw new IllegalArgumentException("Root task display mismatch");
            }
            int activities = activities(task);
            if (activities > 0) {
                count = Math.addExact(count, activities);
            }
        }
        return count;
    }

    private static String topComponent(List<?> rootTasks) throws ReflectiveOperationException {
        if (rootTasks == null) {
            return null;
        }
        for (Object root : rootTasks) {
            if (root == null || !root.getClass().getField("visible").getBoolean(root)) {
                continue;
            }
            Object component = root.getClass().getField("topActivity").get(root);
            if (component != null) {
                return (String) component.getClass().getMethod("flattenToShortString").invoke(component);
            }
        }
        return null;
    }

    private static int activities(Object task) throws ReflectiveOperationException {
        try {
            return task.getClass().getField("numActivities").getInt(task);
        } catch (NoSuchFieldException stackInfo) {
            int[] taskIds = (int[]) task.getClass().getField("taskIds").get(task);
            return taskIds == null ? 0 : taskIds.length;
        }
    }
}
