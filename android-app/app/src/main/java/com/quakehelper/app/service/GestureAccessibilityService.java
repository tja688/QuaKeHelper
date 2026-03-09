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

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        Log.i(TAG, "无障碍服务已连接");
        EventBus.get().postLog("[无障碍] 服务已连接");
        EventBus.get().postStatus(EventBus.STATUS_ACCESSIBILITY, true);

        AppConfig config = AppConfig.getInstance(this);
        setMouseGestureModeEnabled(config.isMouseGestureEnabled(), false);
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

        if (action == KeyEvent.ACTION_DOWN) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                Log.i(TAG, "检测到音量+按下");
                EventBus.get().postLog("[音量键] 收到音量+，发送左方向键指令");
                WebSocketService.broadcast("key_event", "volume_up");
                return true; // 拦截音量变化
            } else if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                Log.i(TAG, "检测到音量-按下");
                EventBus.get().postLog("[音量键] 收到音量-，发送右方向键指令");
                WebSocketService.broadcast("key_event", "volume_down");
                return true; // 拦截音量变化
            }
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

    public boolean setMouseGestureModeEnabled(boolean enabled) {
        return setMouseGestureModeEnabled(enabled, true);
    }

    private boolean setMouseGestureModeEnabled(boolean enabled, boolean persistToConfig) {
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
