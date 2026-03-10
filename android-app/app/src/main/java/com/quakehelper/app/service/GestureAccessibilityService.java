package com.quakehelper.app.service;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityEvent;

import com.quakehelper.app.AppConfig;
import com.quakehelper.app.EventBus;
import com.quakehelper.app.network.WebSocketService;

/**
 * 无障碍服务 - 核心手势模拟引擎
 *
 * 利用 Android AccessibilityService 的 dispatchGesture API
 * 模拟手指滑动手势（上滑/下滑）
 */
public class GestureAccessibilityService extends AccessibilityService {

    private static final String TAG = "GestureA11yService";
    /**
     * 旧版“鼠标短距离上下甩动 -> 屏幕滑动”映射逻辑暂时停用。
     * 2026-03 当前版本切换为按键映射：
     * - MEDIA_PLAY_PAUSE -> 上滑
     * - MENU -> 下滑
     *
     * 注意：这里保留原有 MouseGestureDetector / onMotionEvent 代码，
     * 方便后续回退或重构时直接恢复，而不是重新实现。
     */
    private static final boolean LEGACY_MOUSE_GESTURE_MAPPING_TEMPORARILY_DISABLED = true;

    // 静态实例引用，供外部调用
    private static GestureAccessibilityService instance;
    private final MouseGestureDetector mouseGestureDetector =
            new MouseGestureDetector(this::handleMouseGestureDetected);

    private boolean mouseGestureModeEnabled = false;


    public static GestureAccessibilityService getInstance() {
        return instance;
    }

    public static boolean isRunning() {
        return instance != null;
    }

    public static boolean isMouseGestureModeEnabled() {
        return instance != null && instance.mouseGestureModeEnabled;
    }

    public static boolean isLegacyMouseGestureMappingTemporarilyDisabled() {
        return LEGACY_MOUSE_GESTURE_MAPPING_TEMPORARILY_DISABLED;
    }

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        Log.i(TAG, "无障碍服务已连接");
        EventBus.get().postLog("[无障碍] 服务已连接");
        EventBus.get().postStatus(EventBus.STATUS_ACCESSIBILITY, true);

        AppConfig config = AppConfig.getInstance(this);
        if (LEGACY_MOUSE_GESTURE_MAPPING_TEMPORARILY_DISABLED) {
            mouseGestureModeEnabled = false;
            config.setMouseGestureEnabled(false);
            EventBus.get().postStatus(EventBus.STATUS_MOUSE_GESTURE, false);
            EventBus.get().postLog("[输入映射] 旧版鼠标甩动映射已暂时停用，当前改为 MEDIA_PLAY_PAUSE=上滑、MENU=下滑");
        } else {
            setMouseGestureModeEnabled(config.isMouseGestureEnabled(), false);
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // 我们不需要处理监听无障碍事件，仅使用手势功能
    }

    @Override
    public void onInterrupt() {
        Log.w(TAG, "无障碍服务被中断");
        EventBus.get().postLog("[无障碍] 服务被中断");
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        int action = event.getAction();

        if (isInterceptedRemoteKey(keyCode)) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                handleInterceptedKeyDown(keyCode);
            }
            return true;
        }
        return super.onKeyEvent(event);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        mouseGestureModeEnabled = false;
        instance = null;
        Log.i(TAG, "无障碍服务已销毁");
        EventBus.get().postLog("[无障碍] 服务已销毁");
        EventBus.get().postStatus(EventBus.STATUS_ACCESSIBILITY, false);
        EventBus.get().postStatus(EventBus.STATUS_MOUSE_GESTURE, false);
    }

    @Override
    public void onMotionEvent(MotionEvent event) {
        super.onMotionEvent(event);

        // 旧版鼠标甩动映射逻辑保留在此，当前版本通过常量统一隔离，避免后续丢失实现。
        if (LEGACY_MOUSE_GESTURE_MAPPING_TEMPORARILY_DISABLED) {
            return;
        }

        if (!mouseGestureModeEnabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return;
        }

        AppConfig config = AppConfig.getInstance(this);
        mouseGestureDetector.onMotionEvent(
                event,
                config.getMouseFlickThreshold(),
                config.getMouseFlickWindowMs(),
                config.getMouseGestureCooldownMs()
        );
    }


    /**
     * 执行上滑手势
     */
    public void performSwipeUp() {
        performSwipe(SwipeDirection.UP);
    }

    /**
     * 执行下滑手势
     */
    public void performSwipeDown() {
        performSwipe(SwipeDirection.DOWN);
    }

    public enum SwipeDirection {
        UP, DOWN
    }

    private enum PhysicalKeyGroup {
        MEDIA_MENU,
        VOLUME
    }

    private enum RemoteAction {
        PRESENTATION_PREVIOUS("presentation_prev", "上一页/左方向键"),
        PRESENTATION_NEXT("presentation_next", "下一页/右方向键");

        private final String message;
        private final String description;

        RemoteAction(String message, String description) {
            this.message = message;
            this.description = description;
        }
    }

    public boolean setMouseGestureModeEnabled(boolean enabled) {
        return setMouseGestureModeEnabled(enabled, true);
    }

    private boolean setMouseGestureModeEnabled(boolean enabled, boolean persistToConfig) {
        if (LEGACY_MOUSE_GESTURE_MAPPING_TEMPORARILY_DISABLED) {
            mouseGestureDetector.reset();
            mouseGestureModeEnabled = false;
            EventBus.get().postStatus(EventBus.STATUS_MOUSE_GESTURE, false);
            if (persistToConfig) {
                AppConfig.getInstance(this).setMouseGestureEnabled(false);
            }
            if (enabled) {
                EventBus.get().postLog("[鼠标手势] 旧版鼠标甩动映射已暂时停用，本版本请使用 MEDIA_PLAY_PAUSE / MENU 按键");
            }
            return !enabled;
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            mouseGestureModeEnabled = false;
            EventBus.get().postStatus(EventBus.STATUS_MOUSE_GESTURE, false);
            EventBus.get().postLog("[鼠标手势] 当前系统低于 Android 14，无法监听系统级鼠标移动");
            if (persistToConfig) {
                AppConfig.getInstance(this).setMouseGestureEnabled(false);
            }
            return false;
        }

        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) {
            EventBus.get().postLog("[鼠标手势] 服务信息不可用，切换失败");
            return false;
        }

        int requestedSources = enabled
                ? (InputDevice.SOURCE_MOUSE | InputDevice.SOURCE_MOUSE_RELATIVE)
                : 0;
        if (info.getMotionEventSources() == requestedSources
                && mouseGestureModeEnabled == enabled) {
            if (persistToConfig) {
                AppConfig.getInstance(this).setMouseGestureEnabled(enabled);
            }
            EventBus.get().postStatus(EventBus.STATUS_MOUSE_GESTURE, enabled);
            return true;
        }

        info.setMotionEventSources(requestedSources);
        setServiceInfo(info);
        mouseGestureDetector.reset();
        mouseGestureModeEnabled = enabled;

        if (persistToConfig) {
            AppConfig.getInstance(this).setMouseGestureEnabled(enabled);
        }

        String statusText = enabled ? "已开启" : "已关闭";
        EventBus.get().postStatus(EventBus.STATUS_MOUSE_GESTURE, enabled);
        EventBus.get().postLog("[鼠标手势] " + statusText
                + (enabled ? "，鼠标移动将由本服务独占并映射为滑动" : ""));
        return true;
    }

    private void handleMouseGestureDetected(SwipeDirection direction, float deltaY, long durationMs) {
        String moveText = deltaY < 0 ? "鼠标上甩" : "鼠标下甩";
        String swipeText = direction == SwipeDirection.UP ? "上滑" : "下滑";
        EventBus.get().postLog(String.format("[鼠标手势] %s -> %s (%.0fpx, %dms)",
                moveText, swipeText, Math.abs(deltaY), durationMs));
        performSwipe(direction);
    }

    private boolean isInterceptedRemoteKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                || keyCode == KeyEvent.KEYCODE_MENU;
    }

    private void handleInterceptedKeyDown(int keyCode) {
        AppConfig config = AppConfig.getInstance(this);
        PhysicalKeyGroup group = getPhysicalKeyGroup(keyCode);
        if (group == null) {
            return;
        }

        if (isSwipeKeyGroup(group, config)) {
            SwipeDirection direction = getSwipeDirectionForKey(keyCode, config);
            if (direction != null) {
                String keyName = getKeyDisplayName(keyCode);
                String swipeName = direction == SwipeDirection.UP ? "上滑" : "下滑";
                Log.i(TAG, "检测到 " + keyName + " 按下，执行" + swipeName);
                EventBus.get().postLog("[按键映射] 收到 " + keyName + "，执行" + swipeName);
                performSwipe(direction);
            }
            return;
        }

        RemoteAction remoteAction = getRemoteActionForKey(keyCode, config);
        if (remoteAction != null) {
            String keyName = getKeyDisplayName(keyCode);
            Log.i(TAG, "检测到 " + keyName + " 按下，发送 " + remoteAction.message);
            EventBus.get().postLog("[按键映射] 收到 " + keyName + "，发送 " + remoteAction.description);
            WebSocketService.broadcast("key_event", remoteAction.message);
        }
    }

    private PhysicalKeyGroup getPhysicalKeyGroup(int keyCode) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            return PhysicalKeyGroup.VOLUME;
        }
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || keyCode == KeyEvent.KEYCODE_MENU) {
            return PhysicalKeyGroup.MEDIA_MENU;
        }
        return null;
    }

    private boolean isSwipeKeyGroup(PhysicalKeyGroup group, AppConfig config) {
        return config.isVolumeKeysControlSwipe()
                ? group == PhysicalKeyGroup.VOLUME
                : group == PhysicalKeyGroup.MEDIA_MENU;
    }

    private SwipeDirection getSwipeDirectionForKey(int keyCode, AppConfig config) {
        return isPositiveActionKey(keyCode, config) ? SwipeDirection.UP : SwipeDirection.DOWN;
    }

    private RemoteAction getRemoteActionForKey(int keyCode, AppConfig config) {
        return isPositiveActionKey(keyCode, config)
                ? RemoteAction.PRESENTATION_PREVIOUS
                : RemoteAction.PRESENTATION_NEXT;
    }

    private boolean isPositiveActionKey(int keyCode, AppConfig config) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_VOLUME_UP:
                return !config.isVolumeOrderReversed();
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                return config.isVolumeOrderReversed();
            case KeyEvent.KEYCODE_MENU:
                return !config.isMediaMenuOrderReversed();
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                return config.isMediaMenuOrderReversed();
            default:
                return false;
        }
    }

    private String getKeyDisplayName(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_VOLUME_UP:
                return "音量+";
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                return "音量-";
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                return "MEDIA_PLAY_PAUSE";
            case KeyEvent.KEYCODE_MENU:
                return "MENU";
            default:
                return "KEYCODE_" + keyCode;
        }
    }

    /**
     * 执行滑动手势
     *
     * @param direction 滑动方向
     */
    public void performSwipe(SwipeDirection direction) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            Log.e(TAG, "API 版本不支持手势模拟 (需要 API 24+)");
            EventBus.get().postLog("[错误] API 版本不支持手势模拟");
            return;
        }

        AppConfig config = AppConfig.getInstance(this);
        int duration = config.getSwipeDuration();
        int distance = config.getSwipeDistance();

        // 获取屏幕尺寸
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        int screenWidth = metrics.widthPixels;
        int screenHeight = metrics.heightPixels;

        // 计算起始坐标
        int startX = config.getStartX();
        int startY = config.getStartY();

        if (startX < 0) startX = screenWidth / 2;
        if (startY < 0) startY = screenHeight / 2;

        // 计算终点坐标
        int endX = startX;
        int endY;

        switch (direction) {
            case UP:
                endY = startY - distance;
                break;
            case DOWN:
                endY = startY + distance;
                break;
            default:
                endY = startY;
                break;
        }

        // 确保坐标在屏幕范围内
        endX = Math.max(0, Math.min(endX, screenWidth - 1));
        endY = Math.max(0, Math.min(endY, screenHeight - 1));
        startX = Math.max(0, Math.min(startX, screenWidth - 1));
        startY = Math.max(0, Math.min(startY, screenHeight - 1));

        // 构建手势路径
        Path path = new Path();
        path.moveTo(startX, startY);
        path.lineTo(endX, endY);

        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, duration);

        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(stroke)
                .build();

        String dirName = direction == SwipeDirection.UP ? "上滑" : "下滑";
        Log.i(TAG, String.format("执行%s: (%d,%d) -> (%d,%d), 时长=%dms",
                dirName, startX, startY, endX, endY, duration));

        boolean dispatched = dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);
                Log.i(TAG, dirName + " 手势完成");
                EventBus.get().postLog("[手势] " + dirName + " 完成 ✓");
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);
                Log.w(TAG, dirName + " 手势被取消");
                EventBus.get().postLog("[手势] " + dirName + " 被取消 ✗");
            }
        }, null);

        if (!dispatched) {
            Log.e(TAG, "手势分发失败");
            EventBus.get().postLog("[错误] 手势分发失败");
        }
    }
}
