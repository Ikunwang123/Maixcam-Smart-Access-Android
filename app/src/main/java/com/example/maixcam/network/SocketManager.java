package com.example.maixcam.network;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import com.example.maixcam.database.DatabaseHelper;
import com.example.maixcam.utils.Constants;
import com.example.maixcam.utils.PreferenceHelper;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 连接受会话编号保护；旧连接结束时不会关闭刚建立的新连接。 */
public class SocketManager {
    private static final String TAG = "SocketManager";
    private static SocketManager instance;
    private final Context context;
    private final Gson gson = new Gson();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private Socket socket;
    private PrintWriter out;
    private boolean connecting;
    private long generation;
    private MessageCallback messageCallback;
    // 只在主线程访问；离开视频页面仍可处理回执并保存记录。
    private final Map<String, PendingUnlock> unlocks = new HashMap<>();

    private static class PendingUnlock {
        final String person, method;
        PendingUnlock(String person, String method) { this.person = person; this.method = method; }
    }

    public interface MessageCallback { void onMessageReceived(JsonObject message); }

    private SocketManager(Context context) {
        this.context = context.getApplicationContext();
        SharedPreferences prefs = PreferenceHelper.getSharedPreferences(this.context);
        Constants.DEVICE_IP = prefs.getString(Constants.KEY_DEVICE_IP, Constants.DEVICE_IP);
        Constants.SOCKET_PORT = prefs.getInt(Constants.KEY_DEVICE_PORT, Constants.SOCKET_PORT);
    }

    public static synchronized SocketManager getInstance(Context context) {
        if (instance == null) instance = new SocketManager(context);
        return instance;
    }

    public void setMessageCallback(MessageCallback callback) { messageCallback = callback; }

    public synchronized void connect() {
        if (isConnected() || connecting) return;
        connecting = true;
        final long attempt = ++generation;
        final String host = Constants.DEVICE_IP;
        final int port = Constants.SOCKET_PORT;
        executor.execute(() -> {
            Socket candidate = new Socket();
            try {
                candidate.connect(new InetSocketAddress(host, port), 5000);
                candidate.setTcpNoDelay(true);
                BufferedReader reader = new BufferedReader(new InputStreamReader(candidate.getInputStream(), StandardCharsets.UTF_8));
                PrintWriter output = new PrintWriter(new OutputStreamWriter(candidate.getOutputStream(), StandardCharsets.UTF_8), true);
                synchronized (this) {
                    if (attempt != generation) { candidate.close(); return; }
                    socket = candidate;
                    out = output;
                    connecting = false;
                    broadcast(Constants.ACTION_SOCKET_CONNECTED, null);
                }
                String line;
                while ((line = reader.readLine()) != null) {
                    final String message = line;
                    mainHandler.post(() -> {
                        synchronized (SocketManager.this) { if (attempt != generation) return; }
                        processMessage(message);
                    });
                }
            } catch (Exception e) {
                synchronized (this) {
                    if (attempt == generation) reportError("连接异常：" + e.getMessage());
                }
            } finally {
                try { candidate.close(); } catch (IOException ignored) { }
                synchronized (this) { if (attempt == generation) disconnect(); }
            }
        });
    }

    public synchronized boolean isConnected() {
        return socket != null && socket.isConnected() && !socket.isClosed();
    }

    public synchronized void disconnect() {
        ++generation;
        connecting = false;
        // 先关 socket，避免 reader 正在 readLine 时 close() 等待锁。
        if (socket != null) try { socket.close(); } catch (IOException ignored) { }
        socket = null;
        out = null;
        Constants.STREAM_URL = "";
        mainHandler.post(unlocks::clear);
        broadcast(Constants.ACTION_SOCKET_DISCONNECTED, null);
    }

    public void sendCommand(String action) { sendCommand(action, null); }
    public void sendCommand(String action, JsonObject params) { sendRequest(action, params); }

    /** 不自动重放控制指令，避免重连后意外开门。 */
    public String sendRequest(String action, JsonObject params) {
        String id = UUID.randomUUID().toString();
        dispatch(action, params, id);
        return id;
    }

    public void sendUnlock(String person, String method) {
        mainHandler.post(() -> {
            if (!isConnected()) { reportError("设备未连接，请连接后再开门"); return; }
            String id = UUID.randomUUID().toString();
            unlocks.put(id, new PendingUnlock(person, method));
            dispatch("unlock", null, id);
            mainHandler.postDelayed(() -> {
                if (unlocks.remove(id) != null) reportError("开门回复超时，结果未知，请现场确认");
            }, 10000);
        });
    }

    private void dispatch(String action, JsonObject params, String id) {
        final long session;
        synchronized (this) { session = generation; }
        JsonObject cmd = new JsonObject();
        cmd.addProperty("action", action);
        cmd.addProperty("request_id", id);
        if (params != null) cmd.add("params", params.deepCopy());
        writer.execute(() -> {
            boolean failed;
            synchronized (this) {
                failed = session != generation || !isConnected() || out == null;
                if (!failed) { out.println(gson.toJson(cmd)); failed = out.checkError(); }
            }
            if (failed) reportError("发送失败，请检查设备连接：" + action);
        });
    }

    private void processMessage(String json) {
        try {
            JsonObject obj = gson.fromJson(json, JsonObject.class);
            if (obj == null) return;
            updateStreamUrlIfPresent(obj);
            if ("face_event".equals(string(obj, "type"))) broadcast(Constants.ACTION_FACE_EVENT, obj.toString());
            if ("unlock_result".equals(string(obj, "action"))) {
                PendingUnlock pending = unlocks.remove(string(obj, "request_id"));
                if (pending != null && obj.has("success") && obj.get("success").getAsBoolean()) {
                    try (DatabaseHelper db = new DatabaseHelper(context)) {
                        db.addAccessLog(pending.person, System.currentTimeMillis(), pending.method, "");
                    }
                }
            }
            if (messageCallback != null) messageCallback.onMessageReceived(obj);
            broadcast(Constants.ACTION_NEW_MESSAGE, json);
        } catch (Exception e) { Log.w(TAG, "Invalid device message", e); }
    }

    private String string(JsonObject obj, String key) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : "";
    }

    private void updateStreamUrlIfPresent(JsonObject obj) {
        JsonObject source = obj.has("stream_url") ? obj : obj.has("data") && obj.get("data").isJsonObject() ? obj.getAsJsonObject("data") : null;
        if (source == null || !source.has("stream_url")) return;
        String url = string(source, "stream_url");
        if (!url.equals(Constants.STREAM_URL)) {
            Constants.STREAM_URL = url;
            broadcast(Constants.ACTION_STREAM_URL_READY, url);
        }
    }

    private void reportError(String message) {
        mainHandler.post(() -> {
            JsonObject error = new JsonObject();
            error.addProperty("type", "error");
            error.addProperty("message", message);
            if (messageCallback != null) messageCallback.onMessageReceived(error);
            broadcast(Constants.ACTION_NEW_MESSAGE, gson.toJson(error));
        });
    }

    private void broadcast(String action, String data) {
        Intent intent = new Intent(action);
        if (data != null) { intent.putExtra("data", data); intent.putExtra("message", data); }
        LocalBroadcastManager.getInstance(context).sendBroadcast(intent);
    }
}
