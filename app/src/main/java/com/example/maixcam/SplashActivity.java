package com.example.maixcam;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import androidx.appcompat.app.AppCompatActivity;
import com.example.maixcam.network.SocketManager;
import com.example.maixcam.utils.Constants;
import com.example.maixcam.utils.PreferenceHelper;

/**
 * 启动页Activity - 应用入口，负责初始化连接和登录状态检查
 */
public class SplashActivity extends AppCompatActivity {
    
    /**
     * Activity创建时的初始化方法
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 设置布局文件
        setContentView(R.layout.activity_splash);

        // 初始化Socket连接 - 启动时尝试连接设备
        SocketManager.getInstance(this).connect();

        // 延迟2秒执行页面跳转逻辑，给用户展示启动画面
        new Handler().postDelayed(() -> {
            // 获取SharedPreferences实例，用于读取用户登录状态
            SharedPreferences prefs = PreferenceHelper.getSharedPreferences(this);
            // 检查用户是否已登录
            boolean isLoggedIn = prefs.getBoolean(Constants.KEY_IS_LOGGED_IN, false);
            
            Intent intent;
            // 根据登录状态决定跳转到哪个页面
            if (isLoggedIn) {
                // 已登录：跳转到主页面
                intent = new Intent(SplashActivity.this, MainActivity.class);
            } else {
                // 未登录：跳转到登录页面
                intent = new Intent(SplashActivity.this, LoginActivity.class);
            }
            // 启动目标Activity
            startActivity(intent);
            // 结束当前启动页，防止用户按返回键回到此页
            finish();
        }, 2000);
    }
}