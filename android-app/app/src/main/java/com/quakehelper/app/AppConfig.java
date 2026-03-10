package com.quakehelper.app;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 全局配置管理 - 管理滑动参数和网络设置
 */
public class AppConfig {

    private static final String PREFS_NAME = "quakehelper_config";

    // 滑动参数
    private static final String KEY_SWIPE_DURATION = "swipe_duration";
    private static final String KEY_SWIPE_DISTANCE = "swipe_distance";
    private static final String KEY_START_X = "start_x";
    private static final String KEY_START_Y = "start_y";
    private static final String KEY_MOUSE_GESTURE_ENABLED = "mouse_gesture_enabled";
    private static final String KEY_MOUSE_FLICK_THRESHOLD = "mouse_flick_threshold";
    private static final String KEY_MOUSE_FLICK_WINDOW_MS = "mouse_flick_window_ms";
    private static final String KEY_MOUSE_GESTURE_COOLDOWN_MS = "mouse_gesture_cooldown_ms";
    private static final String KEY_MEDIA_MENU_ORDER_REVERSED = "media_menu_order_reversed";
    private static final String KEY_VOLUME_ORDER_REVERSED = "volume_order_reversed";
    private static final String KEY_VOLUME_KEYS_CONTROL_SWIPE = "volume_keys_control_swipe";

    // 网络参数
    private static final String KEY_WS_PORT = "ws_port";

    // 默认值
    public static final int DEFAULT_SWIPE_DURATION = 300; // ms
    public static final int DEFAULT_SWIPE_DISTANCE = 800; // px
    public static final int DEFAULT_WS_PORT = 8765;
    public static final int DEFAULT_START_X = -1; // -1 = screen center
    public static final int DEFAULT_START_Y = -1; // -1 = screen center
    public static final boolean DEFAULT_MOUSE_GESTURE_ENABLED = false;
    public static final int DEFAULT_MOUSE_FLICK_THRESHOLD = 180; // px
    public static final int DEFAULT_MOUSE_FLICK_WINDOW_MS = 220; // ms
    public static final int DEFAULT_MOUSE_GESTURE_COOLDOWN_MS = 650; // ms
    // 默认按用户最新确认的手感：
    // MENU = 上滑/上一页，MEDIA_PLAY_PAUSE = 下滑/下一页
    public static final boolean DEFAULT_MEDIA_MENU_ORDER_REVERSED = false;
    // 默认保持传统语义：音量+ = 上/上一页，音量- = 下/下一页
    public static final boolean DEFAULT_VOLUME_ORDER_REVERSED = false;
    // 默认仍由媒体键承担滑动，音量键承担 PPT/电脑控制
    public static final boolean DEFAULT_VOLUME_KEYS_CONTROL_SWIPE = false;

    private final SharedPreferences prefs;

    private static AppConfig instance;

    public static synchronized AppConfig getInstance(Context context) {
        if (instance == null) {
            instance = new AppConfig(context.getApplicationContext());
        }
        return instance;
    }

    private AppConfig(Context context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    // Swipe Duration
    public int getSwipeDuration() {
        return prefs.getInt(KEY_SWIPE_DURATION, DEFAULT_SWIPE_DURATION);
    }

    public void setSwipeDuration(int duration) {
        prefs.edit().putInt(KEY_SWIPE_DURATION, duration).apply();
    }

    // Swipe Distance
    public int getSwipeDistance() {
        return prefs.getInt(KEY_SWIPE_DISTANCE, DEFAULT_SWIPE_DISTANCE);
    }

    public void setSwipeDistance(int distance) {
        prefs.edit().putInt(KEY_SWIPE_DISTANCE, distance).apply();
    }

    // Start X
    public int getStartX() {
        return prefs.getInt(KEY_START_X, DEFAULT_START_X);
    }

    public void setStartX(int x) {
        prefs.edit().putInt(KEY_START_X, x).apply();
    }

    // Start Y
    public int getStartY() {
        return prefs.getInt(KEY_START_Y, DEFAULT_START_Y);
    }

    public void setStartY(int y) {
        prefs.edit().putInt(KEY_START_Y, y).apply();
    }

    // Mouse Gesture Enabled
    public boolean isMouseGestureEnabled() {
        return prefs.getBoolean(KEY_MOUSE_GESTURE_ENABLED, DEFAULT_MOUSE_GESTURE_ENABLED);
    }

    public void setMouseGestureEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_MOUSE_GESTURE_ENABLED, enabled).apply();
    }

    // Mouse Flick Threshold
    public int getMouseFlickThreshold() {
        return prefs.getInt(KEY_MOUSE_FLICK_THRESHOLD, DEFAULT_MOUSE_FLICK_THRESHOLD);
    }

    public void setMouseFlickThreshold(int threshold) {
        prefs.edit().putInt(KEY_MOUSE_FLICK_THRESHOLD, threshold).apply();
    }

    // Mouse Flick Window
    public int getMouseFlickWindowMs() {
        return prefs.getInt(KEY_MOUSE_FLICK_WINDOW_MS, DEFAULT_MOUSE_FLICK_WINDOW_MS);
    }

    public void setMouseFlickWindowMs(int windowMs) {
        prefs.edit().putInt(KEY_MOUSE_FLICK_WINDOW_MS, windowMs).apply();
    }

    // Mouse Gesture Cooldown
    public int getMouseGestureCooldownMs() {
        return prefs.getInt(KEY_MOUSE_GESTURE_COOLDOWN_MS, DEFAULT_MOUSE_GESTURE_COOLDOWN_MS);
    }

    public void setMouseGestureCooldownMs(int cooldownMs) {
        prefs.edit().putInt(KEY_MOUSE_GESTURE_COOLDOWN_MS, cooldownMs).apply();
    }

    public boolean isMediaMenuOrderReversed() {
        return prefs.getBoolean(KEY_MEDIA_MENU_ORDER_REVERSED, DEFAULT_MEDIA_MENU_ORDER_REVERSED);
    }

    public void setMediaMenuOrderReversed(boolean reversed) {
        prefs.edit().putBoolean(KEY_MEDIA_MENU_ORDER_REVERSED, reversed).apply();
    }

    public boolean isVolumeOrderReversed() {
        return prefs.getBoolean(KEY_VOLUME_ORDER_REVERSED, DEFAULT_VOLUME_ORDER_REVERSED);
    }

    public void setVolumeOrderReversed(boolean reversed) {
        prefs.edit().putBoolean(KEY_VOLUME_ORDER_REVERSED, reversed).apply();
    }

    public boolean isVolumeKeysControlSwipe() {
        return prefs.getBoolean(KEY_VOLUME_KEYS_CONTROL_SWIPE, DEFAULT_VOLUME_KEYS_CONTROL_SWIPE);
    }

    public void setVolumeKeysControlSwipe(boolean enabled) {
        prefs.edit().putBoolean(KEY_VOLUME_KEYS_CONTROL_SWIPE, enabled).apply();
    }

    // WebSocket Port
    public int getWsPort() {
        return prefs.getInt(KEY_WS_PORT, DEFAULT_WS_PORT);
    }

    public void setWsPort(int port) {
        prefs.edit().putInt(KEY_WS_PORT, port).apply();
    }
}
