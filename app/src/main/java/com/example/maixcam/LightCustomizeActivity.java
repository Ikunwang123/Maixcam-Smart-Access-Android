package com.example.maixcam;

import android.graphics.Color;
import android.os.Bundle;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.example.maixcam.network.SocketManager;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * 灯光自定义设置界面 - 提供RGB颜色调节功能
 */
public class LightCustomizeActivity extends AppCompatActivity {
    // RGB颜色调节滑块
    private SeekBar sbRed, sbGreen, sbBlue;
    // 颜色预览文本
    private TextView tvColor;
    // 应用按钮
    private Button btnApply;

    /**
     * Activity创建时的初始化方法
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 设置布局文件
        setContentView(R.layout.activity_light_customize);

        // 初始化UI控件
        sbRed = findViewById(R.id.sb_red);
        sbGreen = findViewById(R.id.sb_green);
        sbBlue = findViewById(R.id.sb_blue);
        tvColor = findViewById(R.id.tv_color);
        btnApply = findViewById(R.id.btn_apply);

        // 创建滑块变化监听器，实时更新颜色预览
        SeekBar.OnSeekBarChangeListener listener = new SeekBar.OnSeekBarChangeListener() {
            /**
             * 滑块进度变化时的回调方法
             */
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                // 获取当前RGB值
                int r = sbRed.getProgress();
                int g = sbGreen.getProgress();
                int b = sbBlue.getProgress();
                // 更新颜色显示文本
                tvColor.setText(String.format("RGB(%d,%d,%d)", r, g, b));
                // 设置预览背景颜色
                tvColor.setBackgroundColor(Color.rgb(r, g, b));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        };

        // 为三个滑块设置相同的监听器
        sbRed.setOnSeekBarChangeListener(listener);
        sbGreen.setOnSeekBarChangeListener(listener);
        sbBlue.setOnSeekBarChangeListener(listener);
        
        // 设置滑块最大值为255（RGB颜色范围）
        sbRed.setMax(255);
        sbGreen.setMax(255);
        sbBlue.setMax(255);

        // 设置应用按钮点击事件
        btnApply.setOnClickListener(v -> {
            // 获取当前RGB值
            int r = sbRed.getProgress();
            int g = sbGreen.getProgress();
            int b = sbBlue.getProgress();
            
            // 构建JSON参数对象
            JsonObject params = new JsonObject();
            JsonArray color = new JsonArray();
            // 添加RGB值到颜色数组
            color.add(r);
            color.add(g);
            color.add(b);
            // 将颜色数组添加到参数对象
            params.add("color", color);
            
            // 发送灯光设置命令到设备
            SocketManager.getInstance(this).sendCommand("set_light", params);
        });
    }
}