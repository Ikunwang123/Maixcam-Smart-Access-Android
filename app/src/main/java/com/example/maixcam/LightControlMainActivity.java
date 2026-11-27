package com.example.maixcam;

import android.os.Bundle;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.example.maixcam.network.SocketManager;
import com.google.android.material.switchmaterial.SwitchMaterial;

/**
 * 灯光控制主界面 - 提供简单的灯光开关控制功能
 */
public class LightControlMainActivity extends AppCompatActivity {
    // 灯光开关控件
    private SwitchMaterial switchLight;

    /**
     * Activity创建时的初始化方法
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 设置布局文件
        setContentView(R.layout.activity_light_control_main);

        // 初始化灯光开关控件
        switchLight = findViewById(R.id.switch_light);
        
        // 设置开关状态变化监听器
        switchLight.setOnCheckedChangeListener((buttonView, isChecked) -> {
            // 根据开关状态发送相应的控制命令
            if (isChecked) {
                // 开关打开：发送开灯命令
                SocketManager.getInstance(this).sendCommand("set_light_on");
                Toast.makeText(this, "灯光已开", Toast.LENGTH_SHORT).show();
            } else {
                // 开关关闭：发送关灯命令
                SocketManager.getInstance(this).sendCommand("set_light_off");
                Toast.makeText(this, "灯光已关", Toast.LENGTH_SHORT).show();
            }
        });
    }
}