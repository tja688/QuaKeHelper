package com.quakehelper.app.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.quakehelper.app.AppConfig;
import com.quakehelper.app.EventBus;
import com.quakehelper.app.R;
import com.quakehelper.app.network.WebSocketService;
import com.quakehelper.app.service.GestureAccessibilityService;
import com.quakehelper.app.service.KeepAliveService;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 主界面 - 控制中心
 */
public class MainActivity extends AppCompatActivity implements
        EventBus.LogListener, EventBus.StatusListener {

    private static final int REQUEST_NOTIFICATION_PERMISSION = 100;

    // Status views
    private View dotAccessibility, dotForeground, dotWebSocket, dotMouseGesture;
    private TextView tvAccessibilityStatus, tvForegroundStatus, tvWebSocketStatus, tvMouseGestureStatus;
    private TextView tvDeviceIp, tvKeyRoutingSummary;

    // Buttons
    private MaterialButton btnEnableAccessibility;
    private MaterialButton btnStartService, btnStopService;
    private MaterialButton btnBatteryOptimize;
    private MaterialButton btnTestSwipeUp, btnTestSwipeDown;
    private MaterialButton btnEnableMouseGesture, btnDisableMouseGesture;
    private MaterialButton btnToggleKeyGroupRoles, btnToggleMediaMenuOrder, btnToggleVolumeOrder;
    private MaterialButton btnSaveConfig, btnClearLog;

    // Config inputs
    private TextInputEditText etDuration, etDistance, etWsPort;
    private TextInputEditText etMouseThreshold, etMouseWindow;

    // Log
    private TextView tvLog;
    private ScrollView logScrollView;
    private StringBuilder logBuffer = new StringBuilder();

    private Handler mainHandler;
    private AppConfig config;

    // 定时刷新状态
    private final Handler statusHandler = new Handler(Looper.getMainLooper());
    private final Runnable statusRefreshRunnable = new Runnable() {
        @Override
        public void run() {
            refreshStatus();
            statusHandler.postDelayed(this, 2000); // 每 2 秒刷新
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        mainHandler = new Handler(Looper.getMainLooper());
        config = AppConfig.getInstance(this);

        initViews();
        loadConfig();
        setupListeners();

        // 注册事件监听
        EventBus.get().addLogListener(this);
        EventBus.get().addStatusListener(this);

        // 请求通知权限 (Android 13+)
        requestNotificationPermission();

        // 初始刷新
        refreshStatus();
        appendLog("应用已启动 ✓");
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        statusHandler.postDelayed(statusRefreshRunnable, 2000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        statusHandler.removeCallbacks(statusRefreshRunnable);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        EventBus.get().removeLogListener(this);
        EventBus.get().removeStatusListener(this);
        statusHandler.removeCallbacks(statusRefreshRunnable);
    }

    private void initViews() {
        // Status indicators
        dotAccessibility = findViewById(R.id.dotAccessibility);
        dotForeground = findViewById(R.id.dotForeground);
        dotWebSocket = findViewById(R.id.dotWebSocket);
        dotMouseGesture = findViewById(R.id.dotMouseGesture);

        tvAccessibilityStatus = findViewById(R.id.tvAccessibilityStatus);
        tvForegroundStatus = findViewById(R.id.tvForegroundStatus);
        tvWebSocketStatus = findViewById(R.id.tvWebSocketStatus);
        tvMouseGestureStatus = findViewById(R.id.tvMouseGestureStatus);
        tvDeviceIp = findViewById(R.id.tvDeviceIp);
        tvKeyRoutingSummary = findViewById(R.id.tvKeyRoutingSummary);

        // Buttons
        btnEnableAccessibility = findViewById(R.id.btnEnableAccessibility);
        btnStartService = findViewById(R.id.btnStartService);
        btnStopService = findViewById(R.id.btnStopService);
        btnBatteryOptimize = findViewById(R.id.btnBatteryOptimize);
        btnTestSwipeUp = findViewById(R.id.btnTestSwipeUp);
        btnTestSwipeDown = findViewById(R.id.btnTestSwipeDown);
        btnEnableMouseGesture = findViewById(R.id.btnEnableMouseGesture);
        btnDisableMouseGesture = findViewById(R.id.btnDisableMouseGesture);
        btnToggleKeyGroupRoles = findViewById(R.id.btnToggleKeyGroupRoles);
        btnToggleMediaMenuOrder = findViewById(R.id.btnToggleMediaMenuOrder);
        btnToggleVolumeOrder = findViewById(R.id.btnToggleVolumeOrder);
        btnSaveConfig = findViewById(R.id.btnSaveConfig);
        btnClearLog = findViewById(R.id.btnClearLog);

        // Config inputs
        etDuration = findViewById(R.id.etDuration);
        etDistance = findViewById(R.id.etDistance);
        etWsPort = findViewById(R.id.etWsPort);
        etMouseThreshold = findViewById(R.id.etMouseThreshold);
        etMouseWindow = findViewById(R.id.etMouseWindow);

        // Log
        tvLog = findViewById(R.id.tvLog);
        logScrollView = findViewById(R.id.logScrollView);
    }

    private void loadConfig() {
        etDuration.setText(String.valueOf(config.getSwipeDuration()));
        etDistance.setText(String.valueOf(config.getSwipeDistance()));
        etWsPort.setText(String.valueOf(config.getWsPort()));
        etMouseThreshold.setText(String.valueOf(config.getMouseFlickThreshold()));
        etMouseWindow.setText(String.valueOf(config.getMouseFlickWindowMs()));
        boolean legacyMouseMappingDisabled =
                GestureAccessibilityService.isLegacyMouseGestureMappingTemporarilyDisabled();
        etMouseThreshold.setEnabled(!legacyMouseMappingDisabled);
        etMouseWindow.setEnabled(!legacyMouseMappingDisabled);
        refreshKeyRoutingConfigUi();
    }

    private void setupListeners() {
        // 开启无障碍服务
        btnEnableAccessibility.setOnClickListener(v -> {
            Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            startActivity(intent);
            appendLog("请在设置中找到 QuaKeHelper 并开启无障碍服务");
            Toast.makeText(this, "请找到 QuaKeHelper 并开启", Toast.LENGTH_LONG).show();
        });

        // 启动后台服务
        btnStartService.setOnClickListener(v -> {
            if (!GestureAccessibilityService.isRunning()) {
                Toast.makeText(this, "请先开启无障碍服务！", Toast.LENGTH_SHORT).show();
                appendLog("[警告] 请先开启无障碍服务");
                return;
            }
            saveConfig();
            Intent intent = new Intent(this, KeepAliveService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent);
            } else {
                startService(intent);
            }
            appendLog("正在启动后台服务...");
        });

        // 停止后台服务
        btnStopService.setOnClickListener(v -> {
            Intent intent = new Intent(this, KeepAliveService.class);
            stopService(intent);
            appendLog("正在停止后台服务...");
        });

        // 关闭电池优化
        btnBatteryOptimize.setOnClickListener(v -> {
            requestIgnoreBatteryOptimization();
        });

        // 测试上滑
        btnTestSwipeUp.setOnClickListener(v -> {
            testSwipe(true);
        });

        // 测试下滑
        btnTestSwipeDown.setOnClickListener(v -> {
            testSwipe(false);
        });

        btnEnableMouseGesture.setOnClickListener(v -> {
            setMouseGestureMode(true);
        });

        btnDisableMouseGesture.setOnClickListener(v -> {
            setMouseGestureMode(false);
        });

        btnToggleKeyGroupRoles.setOnClickListener(v -> {
            boolean target = !config.isVolumeKeysControlSwipe();
            config.setVolumeKeysControlSwipe(target);
            appendLog(target
                    ? "[按键映射] 已切换为 音量键=滑动，媒体键=PPT/电脑控制"
                    : "[按键映射] 已切换为 媒体键=滑动，音量键=PPT/电脑控制");
            refreshKeyRoutingConfigUi();
            refreshForegroundNotification();
        });

        btnToggleMediaMenuOrder.setOnClickListener(v -> {
            boolean reversed = !config.isMediaMenuOrderReversed();
            config.setMediaMenuOrderReversed(reversed);
            appendLog(reversed
                    ? "[按键映射] 媒体键顺序已反转：MEDIA=上/上一页，MENU=下/下一页"
                    : "[按键映射] 媒体键顺序已设为默认：MENU=上/上一页，MEDIA=下/下一页");
            refreshKeyRoutingConfigUi();
            refreshForegroundNotification();
        });

        btnToggleVolumeOrder.setOnClickListener(v -> {
            boolean reversed = !config.isVolumeOrderReversed();
            config.setVolumeOrderReversed(reversed);
            appendLog(reversed
                    ? "[按键映射] 音量键顺序已反转：音量+=下/下一页，音量-=上/上一页"
                    : "[按键映射] 音量键顺序已设为默认：音量+=上/上一页，音量-=下/下一页");
            refreshKeyRoutingConfigUi();
            refreshForegroundNotification();
        });

        // 保存配置
        btnSaveConfig.setOnClickListener(v -> {
            saveConfig();
            Toast.makeText(this, "配置已保存 ✓", Toast.LENGTH_SHORT).show();
            appendLog("配置已保存 ✓");
        });

        // 清除日志
        btnClearLog.setOnClickListener(v -> {
            logBuffer = new StringBuilder();
            tvLog.setText("日志已清除\n");
        });
    }

    private void testSwipe(boolean isUp) {
        GestureAccessibilityService service = GestureAccessibilityService.getInstance();
        if (service == null) {
            Toast.makeText(this, "无障碍服务未运行！", Toast.LENGTH_SHORT).show();
            appendLog("[错误] 无障碍服务未运行，无法测试");
            return;
        }

        saveConfig(); // 确保用最新配置
        if (isUp) {
            service.performSwipeUp();
            appendLog("[测试] 执行上滑");
        } else {
            service.performSwipeDown();
            appendLog("[测试] 执行下滑");
        }
    }

    private void saveConfig() {
        try {
            String durStr = etDuration.getText().toString().trim();
            String distStr = etDistance.getText().toString().trim();
            String portStr = etWsPort.getText().toString().trim();

            if (!durStr.isEmpty()) {
                config.setSwipeDuration(Integer.parseInt(durStr));
            }
            if (!distStr.isEmpty()) {
                config.setSwipeDistance(Integer.parseInt(distStr));
            }
            if (!portStr.isEmpty()) {
                config.setWsPort(Integer.parseInt(portStr));
            }
            String mouseThresholdStr = etMouseThreshold.getText().toString().trim();
            String mouseWindowStr = etMouseWindow.getText().toString().trim();
            if (!mouseThresholdStr.isEmpty()) {
                config.setMouseFlickThreshold(Integer.parseInt(mouseThresholdStr));
            }
            if (!mouseWindowStr.isEmpty()) {
                config.setMouseFlickWindowMs(Integer.parseInt(mouseWindowStr));
            }
        } catch (NumberFormatException e) {
            Toast.makeText(this, "参数格式错误", Toast.LENGTH_SHORT).show();
        }
    }

    private void refreshStatus() {
        boolean accessibilityOn = GestureAccessibilityService.isRunning();
        boolean foregroundOn = KeepAliveService.isRunning();
        boolean mouseGestureOn = GestureAccessibilityService.isMouseGestureModeEnabled();

        updateStatusUI(dotAccessibility, tvAccessibilityStatus, accessibilityOn,
                getString(R.string.status_enabled), getString(R.string.status_disabled));
        updateStatusUI(dotForeground, tvForegroundStatus, foregroundOn,
                getString(R.string.status_enabled), getString(R.string.status_disabled));
        updateMouseGestureUi(accessibilityOn, mouseGestureOn);

        // 更新 IP
        String ip = WebSocketService.getLocalIpAddress();
        tvDeviceIp.setText(ip);

        // 更新按钮状态
        btnStartService.setEnabled(!foregroundOn);
        btnStopService.setEnabled(foregroundOn);
        refreshKeyRoutingConfigUi();
    }

    private void updateStatusUI(View dot, TextView text, boolean enabled,
                                 String enabledText, String disabledText) {
        if (enabled) {
            dot.setBackgroundResource(R.drawable.status_dot_green);
            text.setText(enabledText);
            text.setTextColor(ContextCompat.getColor(this, R.color.status_green));
        } else {
            dot.setBackgroundResource(R.drawable.status_dot_red);
            text.setText(disabledText);
            text.setTextColor(ContextCompat.getColor(this, R.color.status_red));
        }
    }

    private void updateMouseGestureUi(boolean accessibilityOn, boolean mouseGestureOn) {
        if (GestureAccessibilityService.isLegacyMouseGestureMappingTemporarilyDisabled()) {
            dotMouseGesture.setBackgroundResource(R.drawable.status_dot_red);
            tvMouseGestureStatus.setText(R.string.status_temporarily_disabled);
            tvMouseGestureStatus.setTextColor(ContextCompat.getColor(this, R.color.status_red));
            btnEnableMouseGesture.setEnabled(false);
            btnDisableMouseGesture.setEnabled(false);
            return;
        }

        updateStatusUI(dotMouseGesture, tvMouseGestureStatus, mouseGestureOn,
                getString(R.string.status_enabled), getString(R.string.status_disabled));
        btnEnableMouseGesture.setEnabled(accessibilityOn && !mouseGestureOn);
        btnDisableMouseGesture.setEnabled(accessibilityOn && mouseGestureOn);
    }

    private void refreshKeyRoutingConfigUi() {
        if (tvKeyRoutingSummary == null) {
            return;
        }

        boolean volumeControlsSwipe = config.isVolumeKeysControlSwipe();
        boolean mediaMenuReversed = config.isMediaMenuOrderReversed();
        boolean volumeReversed = config.isVolumeOrderReversed();

        String mediaPositive = mediaMenuReversed ? "MEDIA_PLAY_PAUSE" : "MENU";
        String mediaNegative = mediaMenuReversed ? "MENU" : "MEDIA_PLAY_PAUSE";
        String volumePositive = volumeReversed ? "音量-" : "音量+";
        String volumeNegative = volumeReversed ? "音量+" : "音量-";

        String swipeGroup = volumeControlsSwipe ? "音量键组" : "媒体键组";
        String remoteGroup = volumeControlsSwipe ? "媒体键组" : "音量键组";
        String swipePositive = volumeControlsSwipe ? volumePositive : mediaPositive;
        String swipeNegative = volumeControlsSwipe ? volumeNegative : mediaNegative;
        String remotePositive = volumeControlsSwipe ? mediaPositive : volumePositive;
        String remoteNegative = volumeControlsSwipe ? mediaNegative : volumeNegative;

        tvKeyRoutingSummary.setText(
                "当前职责: " + swipeGroup + " 负责滑动，" + remoteGroup + " 负责 PPT/电脑控制\n"
                        + "滑动映射: " + swipePositive + " = 上滑，" + swipeNegative + " = 下滑\n"
                        + "电脑映射: " + remotePositive + " = 上一页/左方向，"
                        + remoteNegative + " = 下一页/右方向");

        btnToggleKeyGroupRoles.setText(volumeControlsSwipe
                ? "当前: 音量键=滑动，媒体键=PPT，点此切回默认"
                : "当前: 媒体键=滑动，音量键=PPT，点此切换");

        btnToggleMediaMenuOrder.setText(mediaMenuReversed
                ? "媒体键顺序: MEDIA=上/上一页，MENU=下/下一页"
                : "媒体键顺序: MENU=上/上一页，MEDIA=下/下一页");

        btnToggleVolumeOrder.setText(volumeReversed
                ? "音量键顺序: 音量+=下/下一页，音量-=上/上一页"
                : "音量键顺序: 音量+=上/上一页，音量-=下/下一页");
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this,
                    Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        REQUEST_NOTIFICATION_PERMISSION);
            }
        }
    }

    private void requestIgnoreBatteryOptimization() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                intent.setData(Uri.parse("package:" + getPackageName()));
                startActivity(intent);
                appendLog("请允许关闭电池优化");
            } else {
                Toast.makeText(this, "电池优化已关闭 ✓", Toast.LENGTH_SHORT).show();
                appendLog("电池优化已关闭 ✓");
            }
        }
    }

    // ---- EventBus callbacks ----

    @Override
    public void onLog(String message) {
        mainHandler.post(() -> appendLog(message));
    }

    @Override
    public void onStatusChanged(String key, boolean enabled) {
        mainHandler.post(() -> {
            switch (key) {
                case EventBus.STATUS_ACCESSIBILITY:
                    updateStatusUI(dotAccessibility, tvAccessibilityStatus, enabled,
                            getString(R.string.status_enabled), getString(R.string.status_disabled));
                    break;
                case EventBus.STATUS_FOREGROUND:
                    updateStatusUI(dotForeground, tvForegroundStatus, enabled,
                            getString(R.string.status_enabled), getString(R.string.status_disabled));
                    btnStartService.setEnabled(!enabled);
                    btnStopService.setEnabled(enabled);
                    break;
                case EventBus.STATUS_WEBSOCKET:
                    updateStatusUI(dotWebSocket, tvWebSocketStatus, enabled,
                            getString(R.string.status_connected), getString(R.string.status_disconnected));
                    break;
                case EventBus.STATUS_MOUSE_GESTURE:
                    updateMouseGestureUi(GestureAccessibilityService.isRunning(), enabled);
                    refreshForegroundNotification();
                    break;
            }
        });
    }

    private void setMouseGestureMode(boolean enabled) {
        GestureAccessibilityService service = GestureAccessibilityService.getInstance();
        if (service == null) {
            Toast.makeText(this, "请先开启无障碍服务！", Toast.LENGTH_SHORT).show();
            appendLog("[警告] 无障碍服务未运行，无法切换鼠标手势");
            return;
        }

        saveConfig();
        boolean switched = service.setMouseGestureModeEnabled(enabled);
        if (switched) {
            refreshForegroundNotification();
        } else {
            Toast.makeText(this, "切换鼠标手势模式失败", Toast.LENGTH_SHORT).show();
        }
    }

    private void refreshForegroundNotification() {
        if (!KeepAliveService.isRunning()) {
            return;
        }

        Intent intent = new Intent(this, KeepAliveService.class);
        intent.setAction(KeepAliveService.ACTION_REFRESH_NOTIFICATION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }

    // ---- Log helper ----

    private void appendLog(String message) {
        SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
        String time = sdf.format(new Date());
        String line = "[" + time + "] " + message + "\n";

        logBuffer.append(line);

        // 限制日志长度
        if (logBuffer.length() > 10000) {
            logBuffer.delete(0, logBuffer.length() - 8000);
        }

        tvLog.setText(logBuffer.toString());

        // 自动滚动到底部
        logScrollView.post(() -> logScrollView.fullScroll(View.FOCUS_DOWN));
    }
}
