package com.example.maixcam;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import com.example.maixcam.network.SocketManager;
import com.example.maixcam.utils.Constants;
import com.google.android.material.chip.Chip;

public class MainActivity extends AppCompatActivity {
    private static final String TAG = "MainActivity";
    private TextView tvConnectionStatus;
    private Chip chipReconnect;
    private CardView cardLive, cardLogs, cardVisitors, cardLight, cardScene, cardSettings;

    private BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Constants.ACTION_SOCKET_CONNECTED.equals(intent.getAction())) {
                Log.d(TAG, "Socket connected broadcast received");
                tvConnectionStatus.setText("● 设备已连接");
                tvConnectionStatus.setTextColor(getColor(android.R.color.holo_green_dark));
            } else if (Constants.ACTION_SOCKET_DISCONNECTED.equals(intent.getAction())) {
                Log.d(TAG, "Socket disconnected broadcast received");
                tvConnectionStatus.setText("● 设备未连接");
                tvConnectionStatus.setTextColor(getColor(android.R.color.holo_red_dark));
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvConnectionStatus = findViewById(R.id.tv_connection_status);
        chipReconnect = findViewById(R.id.chip_reconnect);
        cardLive = findViewById(R.id.card_live);
        cardLogs = findViewById(R.id.card_logs);
        cardVisitors = findViewById(R.id.card_visitors);
        cardLight = findViewById(R.id.card_light);
        cardScene = findViewById(R.id.card_scene);
        cardSettings = findViewById(R.id.card_settings);

        // 确保Socket连接
        if (!SocketManager.getInstance(this).isConnected()) {
            Log.d(TAG, "Socket not connected, trigger connect()");
            SocketManager.getInstance(this).connect();
        }

        chipReconnect.setOnClickListener(v -> {
            SocketManager socketManager = SocketManager.getInstance(this);
            tvConnectionStatus.setText("● 重连中...");
            tvConnectionStatus.setTextColor(getColor(android.R.color.holo_orange_dark));
            socketManager.disconnect();
            socketManager.connect();
        });

        findViewById(R.id.card_device_status).setOnClickListener(v ->
                startActivity(new Intent(this, DeviceStatusActivity.class)));
        findViewById(R.id.card_statistics).setOnClickListener(v ->
                startActivity(new Intent(this, AccessStatisticsActivity.class)));

        cardLive.setOnClickListener(v -> {
            Log.d(TAG, "Click card_live -> LiveCameraActivity");
            startActivity(new Intent(this, LiveCameraActivity.class));
        });
        cardLogs.setOnClickListener(v -> {
            Log.d(TAG, "Click card_logs -> AccessLogActivity");
            startActivity(new Intent(this, AccessLogActivity.class));
        });
        cardVisitors.setOnClickListener(v -> {
            Log.d(TAG, "Click card_visitors -> VisitorListActivity");
            startActivity(new Intent(this, VisitorListActivity.class));
        });
        cardLight.setOnClickListener(v -> {
            Log.d(TAG, "Click card_light -> LightControlMainActivity");
            startActivity(new Intent(this, LightControlMainActivity.class));
        });
        cardScene.setOnClickListener(v -> {
            Log.d(TAG, "Click card_scene -> SceneSettingActivity");
            startActivity(new Intent(this, SceneSettingActivity.class));
        });
        cardSettings.setOnClickListener(v -> {
            Log.d(TAG, "Click card_settings -> SettingsActivity");
            startActivity(new Intent(this, SettingsActivity.class));
        });

        LocalBroadcastManager.getInstance(this).registerReceiver(receiver,
                new IntentFilter(Constants.ACTION_SOCKET_CONNECTED));
        LocalBroadcastManager.getInstance(this).registerReceiver(receiver,
                new IntentFilter(Constants.ACTION_SOCKET_DISCONNECTED));
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean online = SocketManager.getInstance(this).isConnected();
        tvConnectionStatus.setText(online ? "● 设备已连接" : "● 设备未连接");
        tvConnectionStatus.setTextColor(getColor(online ? android.R.color.holo_green_dark
                : android.R.color.holo_red_dark));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        LocalBroadcastManager.getInstance(this).unregisterReceiver(receiver);
    }
}