package com.quakehelper.app.service;

import android.view.InputDevice;
import android.view.MotionEvent;

/**
 * 将鼠标短促上下甩动识别成单次逻辑手势。
 *
 * 当前版本该能力在 GestureAccessibilityService 中被入口常量暂时隔离，
 * 这里保留实现，便于后续恢复旧交互或复用识别算法。
 */
public class MouseGestureDetector {
    private static final float SCROLL_TRIGGER_THRESHOLD = 0.75f;

    public interface Listener {
        void onMouseGestureDetected(GestureAccessibilityService.SwipeDirection direction,
                                    float deltaY, long durationMs);
    }

    private static final float VERTICAL_DOMINANCE_RATIO = 1.35f;

    private final Listener listener;

    private boolean tracking = false;
    private float accumulatedDx;
    private float accumulatedDy;
    private float lastAbsX;
    private float lastAbsY;
    private boolean hasLastAbsolutePoint;
    private long gestureStartTime;
    private long lastEventTime;
    private long cooldownUntil;

    public MouseGestureDetector(Listener listener) {
        this.listener = listener;
    }

    public void reset() {
        tracking = false;
        accumulatedDx = 0f;
        accumulatedDy = 0f;
        lastAbsX = 0f;
        lastAbsY = 0f;
        hasLastAbsolutePoint = false;
        gestureStartTime = 0L;
        lastEventTime = 0L;
    }

    public void onMotionEvent(MotionEvent event, int thresholdPx, int windowMs, int cooldownMs) {
        if (event == null || (!event.isFromSource(InputDevice.SOURCE_MOUSE)
                && !event.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE))) {
            return;
        }

        long now = event.getEventTime();
        if (now < cooldownUntil) {
            return;
        }

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_SCROLL:
                handleScroll(event, cooldownMs);
                break;
            case MotionEvent.ACTION_HOVER_ENTER:
                beginTracking(event);
                break;
            case MotionEvent.ACTION_HOVER_MOVE:
            case MotionEvent.ACTION_MOVE:
                handleMove(event, thresholdPx, windowMs, cooldownMs);
                break;
            case MotionEvent.ACTION_HOVER_EXIT:
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_UP:
                reset();
                break;
            default:
                break;
        }
    }

    private void handleScroll(MotionEvent event, int cooldownMs) {
        float scrollY = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
        if (Math.abs(scrollY) < SCROLL_TRIGGER_THRESHOLD) {
            scrollY = event.getAxisValue(MotionEvent.AXIS_SCROLL);
        }

        if (Math.abs(scrollY) < SCROLL_TRIGGER_THRESHOLD) {
            return;
        }

        GestureAccessibilityService.SwipeDirection direction =
                scrollY > 0 ? GestureAccessibilityService.SwipeDirection.DOWN
                        : GestureAccessibilityService.SwipeDirection.UP;
        listener.onMouseGestureDetected(direction, scrollY, 0L);
        cooldownUntil = event.getEventTime() + cooldownMs;
        reset();
    }

    private void handleMove(MotionEvent event, int thresholdPx, int windowMs, int cooldownMs) {
        if ((event.getButtonState() & MotionEvent.BUTTON_PRIMARY) != 0) {
            reset();
            return;
        }

        long now = event.getEventTime();
        if (!tracking || now - lastEventTime > windowMs) {
            beginTracking(event);
            return;
        }

        for (int i = 0; i < event.getHistorySize(); i++) {
            processSample(
                    event.getHistoricalEventTime(i),
                    event.getHistoricalAxisValue(MotionEvent.AXIS_RELATIVE_X, i),
                    event.getHistoricalAxisValue(MotionEvent.AXIS_RELATIVE_Y, i),
                    event.getHistoricalX(i),
                    event.getHistoricalY(i),
                    thresholdPx,
                    windowMs
            );
        }

        boolean triggered = processSample(
                event.getEventTime(),
                event.getAxisValue(MotionEvent.AXIS_RELATIVE_X),
                event.getAxisValue(MotionEvent.AXIS_RELATIVE_Y),
                event.getX(),
                event.getY(),
                thresholdPx,
                windowMs
        );

        if (triggered) {
            cooldownUntil = now + cooldownMs;
            reset();
            return;
        }
    }

    private boolean processSample(long sampleTime, float relativeX, float relativeY,
                                  float absoluteX, float absoluteY,
                                  int thresholdPx, int windowMs) {
        if (!tracking) {
            startSequence(sampleTime, absoluteX, absoluteY);
            return false;
        }

        if (sampleTime - lastEventTime > windowMs) {
            startSequence(sampleTime, absoluteX, absoluteY);
            return false;
        }

        float stepDx = relativeX;
        float stepDy = relativeY;
        boolean hasRelative = Math.abs(relativeX) > 0.001f || Math.abs(relativeY) > 0.001f;

        if (!hasRelative && hasLastAbsolutePoint) {
            stepDx = absoluteX - lastAbsX;
            stepDy = absoluteY - lastAbsY;
        }

        accumulatedDx += stepDx;
        accumulatedDy += stepDy;
        lastEventTime = sampleTime;
        lastAbsX = absoluteX;
        lastAbsY = absoluteY;
        hasLastAbsolutePoint = true;

        long elapsed = sampleTime - gestureStartTime;
        if (elapsed > windowMs) {
            startSequence(sampleTime, absoluteX, absoluteY);
            return false;
        }

        boolean enoughVerticalDistance = Math.abs(accumulatedDy) >= thresholdPx;
        boolean verticallyDominant =
                Math.abs(accumulatedDy) >= Math.abs(accumulatedDx) * VERTICAL_DOMINANCE_RATIO;
        if (!enoughVerticalDistance || !verticallyDominant) {
            return false;
        }

        GestureAccessibilityService.SwipeDirection direction =
                accumulatedDy < 0 ? GestureAccessibilityService.SwipeDirection.DOWN
                        : GestureAccessibilityService.SwipeDirection.UP;
        listener.onMouseGestureDetected(direction, accumulatedDy, elapsed);
        return true;
    }

    private void beginTracking(MotionEvent event) {
        startSequence(event.getEventTime(), event.getX(), event.getY());
    }

    private void startSequence(long eventTime, float absoluteX, float absoluteY) {
        tracking = true;
        accumulatedDx = 0f;
        accumulatedDy = 0f;
        lastAbsX = absoluteX;
        lastAbsY = absoluteY;
        hasLastAbsolutePoint = true;
        gestureStartTime = eventTime;
        lastEventTime = eventTime;
    }
}
