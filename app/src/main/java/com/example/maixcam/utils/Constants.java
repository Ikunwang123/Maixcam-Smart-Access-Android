package com.example.maixcam.utils;

public class Constants {
    // 默认设备IP和端口（可在设置中修改）
    public static String DEVICE_IP = "172.29.196.67";
    public static int SOCKET_PORT = 8888;

    // 视频流URL，从服务器获取后设置
    public static String STREAM_URL = "";

    // SharedPreferences 键
    public static final String PREF_NAME = "ai_access_pref";
    public static final String KEY_IS_LOGGED_IN = "is_logged_in";
    public static final String KEY_USERNAME = "username";
    public static final String KEY_DEVICE_IP = "device_ip";
    public static final String KEY_DEVICE_PORT = "device_port";
    public static final String KEY_AUTO_UNLOCK = "auto_unlock";
    public static final String KEY_STRANGER_ALERT = "stranger_alert";

    // 广播Action
    public static final String ACTION_SOCKET_CONNECTED = "com.example.maixcam.SOCKET_CONNECTED";
    public static final String ACTION_SOCKET_DISCONNECTED = "com.example.maixcam.SOCKET_DISCONNECTED";
    public static final String ACTION_FACE_EVENT = "com.example.maixcam.FACE_EVENT";
    public static final String ACTION_NEW_MESSAGE = "com.example.maixcam.NEW_MESSAGE";
    public static final String ACTION_STREAM_URL_READY = "com.example.maixcam.STREAM_URL_READY";
}