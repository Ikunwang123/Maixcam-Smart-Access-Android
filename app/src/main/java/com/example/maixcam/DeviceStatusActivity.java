package com.example.maixcam;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import com.example.maixcam.network.SocketManager;
import com.example.maixcam.utils.Constants;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 本次状态请求有匹配回执才能显示设备健康。 */
public class DeviceStatusActivity extends AppCompatActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView connection, details, diagnostic;
    private SocketManager socket;
    private String pendingId;
    private long sentAt;
    private boolean active;
    private final Runnable timeout = () -> {
        if (!active || pendingId == null) return;
        pendingId = null;
        connection.setText("设备回复超时");
        details.setText("状态数据不可用，之前的信息已过期。");
        diagnostic.setText("请核对屏幕 IP、端口 8888、同一局域网及 MaixCAM 程序是否仍在运行。");
    };
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!active) return;
            requestStatus();
            handler.postDelayed(this, 10000);
        }
    };
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!active) return;
            if (Constants.ACTION_SOCKET_CONNECTED.equals(intent.getAction())) {
                pendingId = null;
                requestStatus();
                return;
            }
            if (Constants.ACTION_SOCKET_DISCONNECTED.equals(intent.getAction())) {
                pendingId = null;
                handler.removeCallbacks(timeout);
                connection.setText("设备未连接");
                details.setText("状态数据已失效。目标：" + Constants.DEVICE_IP + ":" + Constants.SOCKET_PORT);
                diagnostic.setText("请在设备屏幕查看当前 IP，进入系统设置保存，再点击重新连接。");
                return;
            }
            try {
                JsonObject msg = new Gson().fromJson(intent.getStringExtra("message"), JsonObject.class);
                if ("error".equals(value(msg, "type"))) { diagnostic.setText(value(msg, "message")); return; }
                if (!"status".equals(value(msg, "action"))) return;
                if (pendingId == null || !pendingId.equals(value(msg, "request_id"))) return;
                long rtt = SystemClock.elapsedRealtime() - sentAt;
                pendingId = null;
                handler.removeCallbacks(timeout);
                JsonObject data = msg.getAsJsonObject("data");
                connection.setText("设备已响应 · 往返 " + rtt + " ms");
                details.setText("设备 IP：" + value(data, "device_ip")
                        + "\n控制端口：" + value(data, "tcp_port")
                        + "\n视频端口：" + value(data, "stream_port")
                        + "\n视频地址：" + value(data, "stream_url")
                        + "\n已登记人脸：" + value(data, "face_count")
                        + "\n已连接客户端：" + value(data, "clients")
                        + "\n运行时长：" + value(data, "uptime_seconds") + " 秒"
                        + "\n处理帧率：" + value(data, "fps") + " FPS"
                        + "\n摄像头近期出帧：" + value(data, "camera_ready")
                        + "\n显示屏可用：" + value(data, "display_ready")
                        + "\n最近灯光指令：" + value(data, "light_command")
                        + "\n网络诊断：" + value(data, "network_error")
                        + "\n更新时间：" + new SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(new Date()));
                diagnostic.setText("每 10 秒刷新；6 秒未回复判为超时。往返时间包含网络与设备处理耗时。灯光指令不代表实际硬件状态。");
            } catch (Exception e) { diagnostic.setText("状态数据格式错误，请更新 MaixCAM 端程序。"); }
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_device_status);
        connection = findViewById(R.id.tv_device_connection);
        details = findViewById(R.id.tv_device_details);
        diagnostic = findViewById(R.id.tv_device_diagnostic);
        socket = SocketManager.getInstance(this);
        findViewById(R.id.btn_status_refresh).setOnClickListener(v -> requestStatus());
        findViewById(R.id.btn_status_reconnect).setOnClickListener(v -> {
            pendingId = null;
            socket.disconnect(); socket.connect();
            connection.setText("正在重新连接…");
        });
        findViewById(R.id.btn_status_settings).setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.btn_status_back).setOnClickListener(v -> finish());
    }

    private String value(JsonObject data, String key) {
        return data != null && data.has(key) && !data.get(key).isJsonNull() ? data.get(key).getAsString() : "—";
    }

    private void requestStatus() {
        if (!active || pendingId != null) return;
        if (!socket.isConnected()) {
            connection.setText("设备未连接，正在尝试连接…");
            details.setText("目标：" + Constants.DEVICE_IP + ":" + Constants.SOCKET_PORT);
            diagnostic.setText("连接失败时请核对屏幕 IP，确认两端在可互通的局域网内。");
            socket.connect(); return;
        }
        sentAt = SystemClock.elapsedRealtime();
        pendingId = socket.sendRequest("get_status", null);
        connection.setText("等待设备状态回复…");
        handler.removeCallbacks(timeout);
        handler.postDelayed(timeout, 6000);
    }

    @Override protected void onStart() {
        super.onStart(); active = true;
        IntentFilter filter = new IntentFilter(Constants.ACTION_NEW_MESSAGE);
        filter.addAction(Constants.ACTION_SOCKET_CONNECTED);
        filter.addAction(Constants.ACTION_SOCKET_DISCONNECTED);
        LocalBroadcastManager.getInstance(this).registerReceiver(receiver, filter);
        handler.post(poll);
    }

    @Override protected void onStop() {
        active = false; pendingId = null;
        handler.removeCallbacksAndMessages(null);
        LocalBroadcastManager.getInstance(this).unregisterReceiver(receiver);
        super.onStop();
    }
}
