package com.quakehelper.app.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import com.quakehelper.app.AppConfig;
import com.quakehelper.app.EventBus;
import com.quakehelper.app.R;
import com.quakehelper.app.network.WebSocketService;
import com.quakehelper.app.ui.MainActivity;

/**
 * 前台服务 - 保持应用常驻后台
 *
 * 通过显示常驻通知，防止系统杀死应用进程。
 * 同时管理 WebSocket 服务的生命周期。
 */
public class KeepAliveService extends Service {

    private static final String TAG = "KeepAliveService";
    private static final String CHANNEL_ID = "quakehelper_channel";
    private static final int NOTIFICATION_ID = 1001;
    private static final String ACTION_TOGGLE_MOUSE_GESTURE =
            "com.quakehelper.app.action.TOGGLE_MOUSE_GESTURE";
    public static final String ACTION_REFRESH_NOTIFICATION =
            "com.quakehelper.app.action.REFRESH_NOTIFICATION";

    private static boolean isRunning = false;
    private PowerManager.WakeLock wakeLock;

    public static boolean isRunning() {
        return isRunning;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Log.i(TAG, "前台服务创建");
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.i(TAG, "前台服务启动");

        if (intent != null) {
            if (ACTION_TOGGLE_MOUSE_GESTURE.equals(intent.getAction())) {
                toggleMouseGestureMode();
            } else if (ACTION_REFRESH_NOTIFICATION.equals(intent.getAction())) {
                refreshNotification();
            }
        }

        // 显示前台通知
        Notification notification = buildNotification();
        startForeground(NOTIFICATION_ID, notification);

        // 获取 WakeLock 保持 CPU 唤醒
        acquireWakeLock();

        // 启动 WebSocket 服务
        Intent wsIntent = new Intent(this, WebSocketService.class);
        startService(wsIntent);

        isRunning = true;
        EventBus.get().postLog("[服务] 前台服务已启动");
        EventBus.get().postStatus(EventBus.STATUS_FOREGROUND, true);

        // 如果被系统杀死，自动重启
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        Log.i(TAG, "前台服务销毁");

        // 停止 WebSocket 服务
        Intent wsIntent = new Intent(this, WebSocketService.class);
        stopService(wsIntent);

        // 释放 WakeLock
        releaseWakeLock();

        isRunning = false;
        EventBus.get().postLog("[服务] 前台服务已停止");
        EventBus.get().postStatus(EventBus.STATUS_FOREGROUND, false);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("QuaKeHelper 后台运行通知");
            channel.setShowBadge(false);

            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification() {
        Intent notificationIntent = new Intent(this, MainActivity.class);
        notificationIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);

        PendingIntent pendingIntent = PendingIntent.getActivity(
                this, 0, notificationIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(R.string.notification_title))
                .setContentText(getNotificationText())
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                ;

        if (!GestureAccessibilityService.isLegacyMouseGestureMappingTemporarilyDisabled()) {
            Intent toggleIntent = new Intent(this, KeepAliveService.class);
            toggleIntent.setAction(ACTION_TOGGLE_MOUSE_GESTURE);
            PendingIntent togglePendingIntent = PendingIntent.getService(
                    this, 1, toggleIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );

            boolean mouseGestureEnabled = GestureAccessibilityService.isMouseGestureModeEnabled();
            String toggleText = mouseGestureEnabled ? "关闭鼠标手势" : "开启鼠标手势";
            builder.addAction(0, toggleText, togglePendingIntent);
        }

        return builder.build();
    }

    private void toggleMouseGestureMode() {
        if (GestureAccessibilityService.isLegacyMouseGestureMappingTemporarilyDisabled()) {
            EventBus.get().postLog("[鼠标手势] 旧版鼠标甩动映射已暂时停用，当前请使用 MEDIA_PLAY_PAUSE / MENU 按键");
            refreshNotification();
            return;
        }

        GestureAccessibilityService service = GestureAccessibilityService.getInstance();
        if (service == null) {
            EventBus.get().postLog("[鼠标手势] 无障碍服务未连接，无法切换");
            return;
        }

        boolean targetState = !GestureAccessibilityService.isMouseGestureModeEnabled();
        service.setMouseGestureModeEnabled(targetState);
        refreshNotification();
    }

    private void refreshNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, buildNotification());
        }
    }

    private String getNotificationText() {
        if (GestureAccessibilityService.isLegacyMouseGestureMappingTemporarilyDisabled()) {
            AppConfig config = AppConfig.getInstance(this);
            boolean volumeControlsSwipe = config.isVolumeKeysControlSwipe();
            String swipeGroup = volumeControlsSwipe ? "音量键" : "媒体键";
            String remoteGroup = volumeControlsSwipe ? "媒体键" : "音量键";
            return swipeGroup + "负责滑动，" + remoteGroup + "负责 PPT";
        }
        return getString(R.string.notification_text);
    }

    private void acquireWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            return;
        }

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "QuaKeHelper::KeepAlive"
            );
            wakeLock.acquire(10 * 60 * 60 * 1000L); // 10 hours max
            Log.i(TAG, "WakeLock 已获取");
        }
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
            Log.i(TAG, "WakeLock 已释放");
        }
    }
}
