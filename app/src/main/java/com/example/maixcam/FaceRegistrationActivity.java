package com.example.maixcam;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.util.Log;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.example.maixcam.database.DatabaseHelper;
import com.example.maixcam.network.SocketManager;
import com.example.maixcam.utils.Constants;
import com.google.gson.JsonObject;

public class FaceRegistrationActivity extends AppCompatActivity {
    private static final String TAG = "FaceRegistrationActivity";
    private WebView webView;
    private EditText etName;
    private Button btnCapture;
    private DatabaseHelper dbHelper;
    private String pendingVisitorName = "";

    // 监听视频流地址就绪
    private final BroadcastReceiver streamReadyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            loadStream();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_face_registration);

        webView = findViewById(R.id.webview);
        etName = findViewById(R.id.et_name);
        btnCapture = findViewById(R.id.btn_capture);
        dbHelper = new DatabaseHelper(this);

        // 配置 WebView
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(false);
        settings.setLoadWithOverviewMode(false);
        settings.setUseWideViewPort(false);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        webView.setWebViewClient(new WebViewClient());
        webView.setHorizontalScrollBarEnabled(false);
        webView.setVerticalScrollBarEnabled(false);

        // 如果已有流地址则直接加载
        if (!Constants.STREAM_URL.isEmpty()) {
            loadStream();
        }

        // 监听流地址就绪
        LocalBroadcastManager.getInstance(this)
                .registerReceiver(streamReadyReceiver, new IntentFilter(Constants.ACTION_STREAM_URL_READY));

        btnCapture.setOnClickListener(v -> {
            String name = etName.getText().toString().trim();
            if (name.isEmpty()) {
                Toast.makeText(this, "请输入姓名", Toast.LENGTH_SHORT).show();
                return;
            }

            JsonObject params = new JsonObject();
            params.addProperty("label", name);
            pendingVisitorName = name;
            SocketManager.getInstance(this).sendCommand("add_face", params);
            Toast.makeText(this, "已发送录入指令，请保持人脸在画面中", Toast.LENGTH_LONG).show();
        });

        // 处理录入结果
        SocketManager.getInstance(this).setMessageCallback(message -> {
            if (message.has("action") && "add_face_result".equals(message.get("action").getAsString())) {
                boolean success = message.get("success").getAsBoolean();
                runOnUiThread(() -> {
                    if (success && !pendingVisitorName.isEmpty()) {
                        dbHelper.addVisitor(pendingVisitorName);
                    }
                    pendingVisitorName = "";
                    Toast.makeText(this, success ? "录入成功" : "录入失败", Toast.LENGTH_SHORT).show();
                    if (success) finish();
                });
            }
        });
    }

    private void loadStream() {
        if (Constants.STREAM_URL.isEmpty()) {
            Toast.makeText(this, "视频流地址无效", Toast.LENGTH_SHORT).show();
            return;
        }

        String streamUrl = Constants.STREAM_URL;
        webView.loadUrl(streamUrl);
        Log.d(TAG, "Loading MJPEG stream: " + Constants.STREAM_URL);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        LocalBroadcastManager.getInstance(this).unregisterReceiver(streamReadyReceiver);
        // 可选：移除回调避免内存泄漏
        SocketManager.getInstance(this).setMessageCallback(null);
    }
}