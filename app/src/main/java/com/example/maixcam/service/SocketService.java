package com.example.maixcam.service;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;

import com.example.maixcam.network.SocketManager;

/**
 * Socket后台服务 - 负责在后台维持Socket连接，确保应用关闭后仍能接收设备消息
 */
public class SocketService extends Service {
    // 服务标签，用于日志记录
    private static final String TAG = "SocketService";

    /**
     * 服务创建时的初始化方法
     */
    @Override
    public void onCreate() {
        super.onCreate();
        Log.d(TAG, "Service created");
        // 服务启动时立即建立Socket连接
        SocketManager.getInstance(this).connect();
    }

    /**
     * 服务启动命令处理方法
     * @param intent 启动服务的Intent
     * @param flags 启动标志
     * @param startId 启动ID
     * @return 服务启动模式
     */
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // 保持连接活跃 - 检查连接状态，如果断开则重新连接
        if (!SocketManager.getInstance(this).isConnected()) {
            SocketManager.getInstance(this).connect();
        }
        // 返回START_STICKY，系统会在服务被杀死后自动重启
        return START_STICKY;
    }

    /**
     * 服务绑定方法（此服务不提供绑定功能）
     */
    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    /**
     * 服务销毁时的清理方法
     */
    @Override
    public void onDestroy() {
        // 断开Socket连接
        SocketManager.getInstance(this).disconnect();
        super.onDestroy();
    }
}