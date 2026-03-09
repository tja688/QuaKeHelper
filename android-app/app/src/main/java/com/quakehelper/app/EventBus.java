package com.quakehelper.app;

import java.util.ArrayList;
import java.util.List;

/**
 * 简单的事件总线 - 用于组件间通信
 */
public class EventBus {

    public interface LogListener {
        void onLog(String message);
    }

    public interface StatusListener {
        void onStatusChanged(String key, boolean enabled);
    }

    private static final EventBus instance = new EventBus();

    private final List<LogListener> logListeners = new ArrayList<>();
    private final List<StatusListener> statusListeners = new ArrayList<>();

    public static EventBus get() {
        return instance;
    }

    // Log events
    public void addLogListener(LogListener listener) {
        synchronized (logListeners) {
            logListeners.add(listener);
        }
    }

    public void removeLogListener(LogListener listener) {
        synchronized (logListeners) {
            logListeners.remove(listener);
        }
    }

    public void postLog(String message) {
        synchronized (logListeners) {
            for (LogListener l : logListeners) {
                l.onLog(message);
            }
        }
    }

    // Status events
    public void addStatusListener(StatusListener listener) {
        synchronized (statusListeners) {
            statusListeners.add(listener);
        }
    }

    public void removeStatusListener(StatusListener listener) {
        synchronized (statusListeners) {
            statusListeners.remove(listener);
        }
    }

    public void postStatus(String key, boolean enabled) {
        synchronized (statusListeners) {
            for (StatusListener l : statusListeners) {
                l.onStatusChanged(key, enabled);
            }
        }
    }

    // Status key constants
    public static final String STATUS_ACCESSIBILITY = "accessibility";
    public static final String STATUS_FOREGROUND = "foreground";
    public static final String STATUS_WEBSOCKET = "websocket";
    public static final String STATUS_MOUSE_GESTURE = "mouse_gesture";
}
