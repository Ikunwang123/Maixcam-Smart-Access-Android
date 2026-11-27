package com.example.maixcam;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.util.Log;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import com.example.maixcam.database.DatabaseHelper;
import com.example.maixcam.network.SocketManager;
import com.example.maixcam.utils.Constants;
import com.example.maixcam.utils.PreferenceHelper;
import com.google.gson.Gson;
import com.google.gson.JsonObject;

public class LiveCameraActivity extends AppCompatActivity {
    private static final String TAG = "LiveCameraActivity";
    private static final long AUTO_UNLOCK_COOLDOWN_MS = 6000;
    private static final long STRANGER_ALERT_COOLDOWN_MS = 8000;
    private WebView webView;
    private TextView tvRecognizedPerson;
    private Button btnUnlock;
    private DatabaseHelper dbHelper;
    private final Gson gson = new Gson();
    private long lastAutoUnlockTimeMs = 0L;
    private String lastAutoUnlockPerson = "";
    private long lastStrangerAlertTimeMs = 0L;
    private ToneGenerator toneGenerator;
    private String fallbackStreamUrl = "";
    private boolean retriedOriginalStream = false;

    private final BroadcastReceiver faceReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String data = intent.getStringExtra("data");
            try {
                JsonObject obj = gson.fromJson(data, JsonObject.class);
                String person = obj.has("person") ? obj.get("person").getAsString() : "unknown";
                boolean known = !obj.has("known") || obj.get("known").getAsBoolean();
                runOnUiThread(() -> handleFaceEvent(person, known));
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    };

    private final BroadcastReceiver streamReadyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            loadStream();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_live_camera_vlc);

        webView = findViewById(R.id.webview);
        tvRecognizedPerson = findViewById(R.id.tv_recognized_person);
        btnUnlock = findViewById(R.id.btn_unlock);
        dbHelper = new DatabaseHelper(this);
        toneGenerator = new ToneGenerator(AudioManager.STREAM_ALARM, 90);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(false);
        settings.setLoadWithOverviewMode(false);
        settings.setUseWideViewPort(false);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                if (retriedOriginalStream || fallbackStreamUrl == null || fallbackStreamUrl.isEmpty()) {
                    return;
                }

                if (!fallbackStreamUrl.equals(failingUrl)) {
                    retriedOriginalStream = true;
                    Log.w(TAG, "Direct stream failed, fallback to original stream url: " + fallbackStreamUrl);
                    view.loadUrl(fallbackStreamUrl);
                }
            }
        });
        webView.setHorizontalScrollBarEnabled(false);
        webView.setVerticalScrollBarEnabled(false);

        SocketManager socketManager = SocketManager.getInstance(this);
        if (!socketManager.isConnected()) {
            socketManager.connect();
        }

        if (!Constants.STREAM_URL.isEmpty()) {
            loadStream();
        } else {
            tvRecognizedPerson.setText("视频连接中...");
        }

        btnUnlock.setOnClickListener(v -> {
            Log.d(TAG, "Click unlock button, send unlock command");
            requestUnlock("远程开门", "remote");
        });

    }

    private final BroadcastReceiver commandReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            try {
                JsonObject obj = gson.fromJson(intent.getStringExtra("message"), JsonObject.class);
                String type = obj.has("type") ? obj.get("type").getAsString() : "";
                String action = obj.has("action") ? obj.get("action").getAsString() : "";
                if ("unlock_result".equals(action) || "error".equals(type)) {
                    String message = obj.has("message") ? obj.get("message").getAsString() : "设备已回复";
                    Toast.makeText(LiveCameraActivity.this, message, Toast.LENGTH_LONG).show();
                }
            } catch (Exception e) { Log.w(TAG, "Command response invalid", e); }
        }
    };

    private void requestUnlock(String person, String method) {
        SocketManager socket = SocketManager.getInstance(this);
        if (!socket.isConnected()) {
            Toast.makeText(this, "设备未连接，请先连接设备", Toast.LENGTH_SHORT).show();
            return;
        }
        socket.sendUnlock(person, method);
        Toast.makeText(this, "正在请求开门，等待设备回复", Toast.LENGTH_SHORT).show();
    }

    @Override protected void onStart() {
        super.onStart();
        LocalBroadcastManager manager = LocalBroadcastManager.getInstance(this);
        manager.registerReceiver(faceReceiver, new IntentFilter(Constants.ACTION_FACE_EVENT));
        manager.registerReceiver(streamReadyReceiver, new IntentFilter(Constants.ACTION_STREAM_URL_READY));
        manager.registerReceiver(commandReceiver, new IntentFilter(Constants.ACTION_NEW_MESSAGE));
        loadStream();
    }

    @Override protected void onStop() {
        LocalBroadcastManager manager = LocalBroadcastManager.getInstance(this);
        manager.unregisterReceiver(faceReceiver);
        manager.unregisterReceiver(streamReadyReceiver);
        manager.unregisterReceiver(commandReceiver);
        super.onStop();
    }

    private void loadStream() {
        String streamUrl = Constants.STREAM_URL;
        if (streamUrl == null || streamUrl.isEmpty()) {
            webView.stopLoading();
            webView.loadUrl("about:blank");
            tvRecognizedPerson.setText("等待设备视频地址，请检查连接");
            return;
        }

        String directStreamUrl = buildPureStreamUrl(streamUrl);
        fallbackStreamUrl = streamUrl;
        retriedOriginalStream = false;
        webView.loadUrl(directStreamUrl);
        tvRecognizedPerson.setText("视频已连接，等待识别...");
        Log.d(TAG, "Loading MJPEG stream: " + directStreamUrl);
    }

    private String buildPureStreamUrl(String streamUrl) {
        if (streamUrl == null || streamUrl.isEmpty()) {
            return streamUrl;
        }

        String lower = streamUrl.toLowerCase();
        if (lower.contains("stream") || lower.endsWith(".mjpg") || lower.endsWith(".mjpeg")) {
            return streamUrl;
        }

        if (streamUrl.endsWith("/")) {
            return streamUrl + "stream";
        }

        return streamUrl + "/stream";
    }

    private boolean shouldAutoUnlock(String person) {
        long now = System.currentTimeMillis();
        boolean inCooldown = person.equals(lastAutoUnlockPerson)
                && (now - lastAutoUnlockTimeMs) < AUTO_UNLOCK_COOLDOWN_MS;
        if (inCooldown) {
            return false;
        }

        lastAutoUnlockPerson = person;
        lastAutoUnlockTimeMs = now;
        return true;
    }

    private boolean shouldTriggerStrangerAlert() {
        long now = System.currentTimeMillis();
        if ((now - lastStrangerAlertTimeMs) < STRANGER_ALERT_COOLDOWN_MS) {
            return false;
        }
        lastStrangerAlertTimeMs = now;
        return true;
    }

    private void handleFaceEvent(String person, boolean known) {
        SharedPreferences prefs = PreferenceHelper.getSharedPreferences(this);

        if (known) {
            tvRecognizedPerson.setText("识别到: " + person);
            boolean autoUnlockEnabled = prefs.getBoolean(Constants.KEY_AUTO_UNLOCK, false);
            if (autoUnlockEnabled && shouldAutoUnlock(person)) {
                requestUnlock(person, "auto_face");
            } else if (autoUnlockEnabled) {
                Toast.makeText(this, person + " 出现在门口", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, person + " 已识别（自动开门已关闭）", Toast.LENGTH_SHORT).show();
            }
            return;
        }

        tvRecognizedPerson.setText("识别到: 陌生人");
        boolean strangerAlertEnabled = prefs.getBoolean(Constants.KEY_STRANGER_ALERT, false);
        if (strangerAlertEnabled && shouldTriggerStrangerAlert()) {
            if (toneGenerator != null) {
                toneGenerator.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 280);
            }
            dbHelper.addAccessLog("陌生人", System.currentTimeMillis(), "stranger_alert", "");
            Toast.makeText(this, "陌生人告警：检测到未知人脸", Toast.LENGTH_LONG).show();
        } else if (!strangerAlertEnabled) {
            Toast.makeText(this, "检测到陌生人（告警已关闭）", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        dbHelper.close();
        if (toneGenerator != null) {
            toneGenerator.release();
            toneGenerator = null;
        }
        webView.stopLoading();
        webView.destroy();
    }
}