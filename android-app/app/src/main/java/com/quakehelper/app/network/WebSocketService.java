package com.quakehelper.app.network;

import android.app.Service;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import com.quakehelper.app.AppConfig;
import com.quakehelper.app.EventBus;
import com.quakehelper.app.service.GestureAccessibilityService;

import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

/**
 * WebSocket 服务 - 接收来自 PC 端的控制指令，并可向 PC 发送事件
 *
 * 手机作为 WebSocket Server，PC 作为 Client 连接。
 */
public class WebSocketService extends Service {

    private static final String TAG = "WebSocketService";
    private static WebSocketService instance;

    private QuaKeWebSocketServer wsServer;
    private Handler mainHandler;
    private boolean hasConnectedClient = false;

    public static WebSocketService getInstance() {
        return instance;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        mainHandler = new Handler(Looper.getMainLooper());
        Log.i(TAG, "WebSocket 服务创建");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startWebSocketServer();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        stopWebSocketServer();
        instance = null;
        Log.i(TAG, "WebSocket 服务销毁");
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startWebSocketServer() {
        if (wsServer != null) {
            return;
        }

        int port = AppConfig.getInstance(this).getWsPort();

        try {
            wsServer = new QuaKeWebSocketServer(new InetSocketAddress("0.0.0.0", port));
            wsServer.setReuseAddr(true);
            wsServer.start();

            String ip = getLocalIpAddress();
            EventBus.get().postLog("[WebSocket] 服务器已启动 ws://" + ip + ":" + port);
            Log.i(TAG, "WebSocket server started on port " + port);

        } catch (Exception e) {
            Log.e(TAG, "WebSocket 服务器启动失败", e);
            EventBus.get().postLog("[错误] WebSocket 启动失败: " + e.getMessage());
        }
    }

    private void stopWebSocketServer() {
        if (wsServer != null) {
            try {
                wsServer.stop(1000);
                EventBus.get().postLog("[WebSocket] 服务器已停止");
            } catch (Exception e) {
                Log.e(TAG, "WebSocket 停止异常", e);
            }
            wsServer = null;
        }
        hasConnectedClient = false;
        EventBus.get().postStatus(EventBus.STATUS_WEBSOCKET, false);
    }

    /**
     * 向所有已连接的客户端广播消息
     */
    public static void broadcast(String type, String message) {
        if (instance != null && instance.wsServer != null) {
            String json = "{\"type\":\"" + type + "\",\"message\":\"" + message + "\"}";
            instance.wsServer.broadcast(json);
        }
    }

    /**
     * 获取设备局域网 IP 地址
     */
    public static String getLocalIpAddress() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            List<NetworkInterface> list = Collections.list(interfaces);
            for (NetworkInterface intf : list) {
                List<java.net.InetAddress> addrs = Collections.list(intf.getInetAddresses());
                for (java.net.InetAddress addr : addrs) {
                    if (!addr.isLoopbackAddress() && addr instanceof java.net.Inet4Address) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "获取 IP 失败", e);
        }
        return "0.0.0.0";
    }

    /**
     * 内部 WebSocket Server 实现
     */
    private class QuaKeWebSocketServer extends WebSocketServer {

        public QuaKeWebSocketServer(InetSocketAddress address) {
            super(address);
        }

        @Override
        public void onOpen(WebSocket conn, ClientHandshake handshake) {
            String clientAddr = conn.getRemoteSocketAddress().toString();
            Log.i(TAG, "客户端连接: " + clientAddr);
            mainHandler.post(() -> {
                hasConnectedClient = true;
                EventBus.get().postLog("[WebSocket] PC 已连接: " + clientAddr);
                EventBus.get().postStatus(EventBus.STATUS_WEBSOCKET, true);
            });
            conn.send("{\"type\":\"welcome\",\"message\":\"QuaKeHelper connected\"}");
        }

        @Override
        public void onClose(WebSocket conn, int code, String reason, boolean remote) {
            String clientAddr = conn != null && conn.getRemoteSocketAddress() != null
                    ? conn.getRemoteSocketAddress().toString()
                    : "unknown";
            Log.i(TAG, "客户端断开: " + clientAddr);

            mainHandler.post(() -> {
                if (getConnections().isEmpty()) {
                    hasConnectedClient = false;
                    EventBus.get().postStatus(EventBus.STATUS_WEBSOCKET, false);
                }
                EventBus.get().postLog("[WebSocket] PC 已断开: " + clientAddr);
            });
        }

        @Override
        public void onMessage(WebSocket conn, String message) {
            Log.d(TAG, "收到消息: " + message);
            mainHandler.post(() -> {
                handleCommand(message, conn);
            });
        }

        @Override
        public void onError(WebSocket conn, Exception ex) {
            Log.e(TAG, "WebSocket 错误", ex);
            mainHandler.post(() -> {
                EventBus.get().postLog("[WebSocket] 错误: " + ex.getMessage());
            });
        }

        @Override
        public void onStart() {
            Log.i(TAG, "WebSocket Server onStart");
        }
    }

    private void handleCommand(String message, WebSocket conn) {
        String cmd = message.trim().toLowerCase();

        switch (cmd) {
            case "swipe_up":
                executeSwipe(true);
                sendResponse(conn, "ok", "swipe_up executed");
                break;

            case "swipe_down":
                executeSwipe(false);
                sendResponse(conn, "ok", "swipe_down executed");
                break;

            case "ping":
                sendResponse(conn, "pong", "alive");
                break;

            case "mouse_gesture_on":
                setMouseGesture(conn, true);
                break;

            case "mouse_gesture_off":
                setMouseGesture(conn, false);
                break;

            case "mouse_gesture_status":
                sendResponse(conn, "status",
                        GestureAccessibilityService.isLegacyMouseGestureMappingTemporarilyDisabled()
                                ? "mouse_gesture_temporarily_disabled"
                                : (GestureAccessibilityService.isMouseGestureModeEnabled()
                                ? "mouse_gesture_on"
                                : "mouse_gesture_off"));
                break;

            default:
                if (message.contains("\"action\"")) {
                    handleJsonCommand(message, conn);
                } else {
                    EventBus.get().postLog("[WebSocket] 未知指令: " + cmd);
                    sendResponse(conn, "error", "unknown command: " + cmd);
                }
                break;
        }
    }

    private void handleJsonCommand(String json, WebSocket conn) {
        try {
            if (json.contains("\"swipe_up\"")) {
                executeSwipe(true);
                sendResponse(conn, "ok", "swipe_up executed");
            } else if (json.contains("\"swipe_down\"")) {
                executeSwipe(false);
                sendResponse(conn, "ok", "swipe_down executed");
            } else if (json.contains("\"mouse_gesture_on\"")) {
                setMouseGesture(conn, true);
            } else if (json.contains("\"mouse_gesture_off\"")) {
                setMouseGesture(conn, false);
            } else {
                EventBus.get().postLog("[WebSocket] 未识别的 JSON 指令");
                sendResponse(conn, "error", "unrecognized action");
            }
        } catch (Exception e) {
            EventBus.get().postLog("[WebSocket] JSON 解析错误: " + e.getMessage());
        }
    }

    private void setMouseGesture(WebSocket conn, boolean enabled) {
        GestureAccessibilityService service = GestureAccessibilityService.getInstance();
        if (service == null) {
            EventBus.get().postLog("[错误] 无障碍服务未运行，无法切换鼠标手势模式");
            sendResponse(conn, "error", "accessibility service unavailable");
            return;
        }

        if (GestureAccessibilityService.isLegacyMouseGestureMappingTemporarilyDisabled()) {
            EventBus.get().postLog("[WebSocket] 已拒绝鼠标手势切换：当前版本临时改为 MEDIA_PLAY_PAUSE / MENU 按键映射");
            sendResponse(conn, "error", "mouse gesture temporarily disabled in this build");
            return;
        }

        boolean switched = service.setMouseGestureModeEnabled(enabled);
        if (switched) {
            sendResponse(conn, "ok", enabled ? "mouse_gesture_on" : "mouse_gesture_off");
        } else {
            sendResponse(conn, "error", "mouse gesture toggle failed");
        }
    }

    private void executeSwipe(boolean isUp) {
        GestureAccessibilityService service = GestureAccessibilityService.getInstance();
        if (service != null) {
            if (isUp) {
                service.performSwipeUp();
            } else {
                service.performSwipeDown();
            }
        } else {
            EventBus.get().postLog("[错误] 无障碍服务未运行，无法执行手势");
        }
    }

    private void sendResponse(WebSocket conn, String type, String message) {
        if (conn != null && conn.isOpen()) {
            conn.send("{\"type\":\"" + type + "\",\"message\":\"" + message + "\"}");
        }
    }
}
