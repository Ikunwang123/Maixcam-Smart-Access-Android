package com.example.maixcam;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.maixcam.network.SocketManager;
import com.example.maixcam.utils.Constants;
import com.example.maixcam.utils.PreferenceHelper;

public class SettingsActivity extends AppCompatActivity {
    private EditText etIp, etSocketPort;
    private Button btnSave, btnTest, btnLogout;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        etIp = findViewById(R.id.et_ip);
        etSocketPort = findViewById(R.id.et_socket_port);
        btnSave = findViewById(R.id.btn_save);
        btnTest = findViewById(R.id.btn_test);
        btnLogout = findViewById(R.id.btn_logout);

        SharedPreferences prefs = PreferenceHelper.getSharedPreferences(this);
        String savedIp = prefs.getString(Constants.KEY_DEVICE_IP, Constants.DEVICE_IP);
        int savedSocketPort = prefs.getInt(Constants.KEY_DEVICE_PORT, Constants.SOCKET_PORT);
        etIp.setText(savedIp);
        etSocketPort.setText(String.valueOf(savedSocketPort));

        btnSave.setOnClickListener(v -> {
            String ip = etIp.getText().toString().trim();
            String socketPortStr = etSocketPort.getText().toString().trim();
            if (ip.isEmpty() || socketPortStr.isEmpty()) {
                Toast.makeText(this, "请输入IP和端口", Toast.LENGTH_SHORT).show();
                return;
            }

            Integer socketPort = parsePort(socketPortStr);
            if (socketPort == null) {
                Toast.makeText(this, "端口格式错误", Toast.LENGTH_SHORT).show();
                return;
            }

            Constants.DEVICE_IP = ip;
            Constants.SOCKET_PORT = socketPort;
            prefs.edit().putString(Constants.KEY_DEVICE_IP, ip)
                    .putInt(Constants.KEY_DEVICE_PORT, Constants.SOCKET_PORT)
                    .apply();
            SocketManager.getInstance(this).disconnect();
            SocketManager.getInstance(this).connect();
            Toast.makeText(this, "设置已保存", Toast.LENGTH_SHORT).show();
        });

        btnTest.setOnClickListener(v -> {
            SocketManager.getInstance(this).sendCommand("ping");
            Toast.makeText(this, "已发送测试命令", Toast.LENGTH_SHORT).show();
        });

        btnLogout.setOnClickListener(v -> {
            prefs.edit().clear().apply();
            SocketManager.getInstance(this).disconnect();
            startActivity(new Intent(this, LoginActivity.class));
            finishAffinity();
        });
    }

    private Integer parsePort(String value) {
        try {
            int port = Integer.parseInt(value);
            return (port > 0 && port <= 65535) ? port : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}