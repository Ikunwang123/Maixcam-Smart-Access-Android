package com.example.maixcam;

import android.content.Context;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.maixcam.database.DatabaseHelper;
import com.example.maixcam.model.AccessLog;
import com.example.maixcam.network.SocketManager;
import com.example.maixcam.utils.Constants;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.File;
import java.io.FileOutputStream;
import android.graphics.Bitmap;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.junit.Assert.*;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.containsString;

/** 使用模拟器内的真实 TCP 服务验证页面与回执入库，不触发物理门锁。 */
@RunWith(AndroidJUnit4.class)
public class NewFeaturesTest {
    private Context context;
    private SocketManager manager;
    private ServerSocket server;
    private Socket client;
    private String previousIp;
    private int previousPort;
    private static final String TEST_PERSON = "__TEST_张三";

    @Before public void setup() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        manager = SocketManager.getInstance(context);
        previousIp = Constants.DEVICE_IP; previousPort = Constants.SOCKET_PORT;
        manager.disconnect();
        try (DatabaseHelper db = new DatabaseHelper(context)) {
            db.getWritableDatabase().delete("access_log", "person=?", new String[]{TEST_PERSON});
        }
    }

    private void startServer(boolean reply) throws Exception {
        server = new ServerSocket(0);
        Constants.DEVICE_IP = "127.0.0.1"; Constants.SOCKET_PORT = server.getLocalPort();
        new Thread(() -> {
            try {
                client = server.accept();
                BufferedReader input = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                PrintWriter output = new PrintWriter(client.getOutputStream(), true);
                String line;
                while ((line = input.readLine()) != null) {
                    JsonObject request = new Gson().fromJson(line, JsonObject.class);
                    if (!reply) continue;
                    JsonObject response = new JsonObject();
                    response.addProperty("type", "response");
                    response.add("request_id", request.get("request_id"));
                    if ("unlock".equals(request.get("action").getAsString())) {
                        response.addProperty("action", "unlock_result"); response.addProperty("success", true);
                        output.println(response); output.println(response); // 重复回执不重复入库
                    } else {
                        response.addProperty("action", "status");
                        JsonObject data = new JsonObject(); data.addProperty("device_ip", "127.0.0.1");
                        data.addProperty("stream_port", 8000); data.addProperty("tcp_port", server.getLocalPort());
                        data.addProperty("face_count", 3); data.addProperty("uptime_seconds", 120); data.addProperty("fps", 12.5);
                        data.addProperty("camera_ready", true); response.add("data", data); output.println(response);
                    }
                }
            } catch (Exception ignored) { }
        }, "test-maixcam").start();
        manager.connect();
        for (int i = 0; i < 60 && !manager.isConnected(); i++) Thread.sleep(100);
        assertTrue("TCP test connection", manager.isConnected());
    }

    @Test public void statusPageDisplaysCorrelatedDeviceResponse() throws Exception {
        startServer(true);
        try (ActivityScenario<DeviceStatusActivity> scenario = ActivityScenario.launch(DeviceStatusActivity.class)) {
            Thread.sleep(900);
            onView(withId(R.id.tv_device_connection)).check(matches(withText(containsString("设备已响应"))));
            onView(withId(R.id.tv_device_details)).check(matches(withText(containsString("8000"))));
            screenshot("device-status");
        }
    }

    @Test public void statusPageDetectsSilentDevice() throws Exception {
        startServer(false);
        try (ActivityScenario<DeviceStatusActivity> scenario = ActivityScenario.launch(DeviceStatusActivity.class)) {
            Thread.sleep(6800);
            onView(withId(R.id.tv_device_connection)).check(matches(withText("设备回复超时")));
        }
    }

    @Test public void acknowledgedUnlockIsRecordedExactlyOnce() throws Exception {
        startServer(true);
        manager.sendUnlock(TEST_PERSON, "remote");
        Thread.sleep(1000);
        try (DatabaseHelper db = new DatabaseHelper(context)) {
            int count = 0;
            for (AccessLog log : db.getAllAccessLogs()) if (TEST_PERSON.equals(log.getPerson())) count++;
            assertEquals(1, count);
        }
    }

    @Test public void reportFiltersByNameAndSeparatesAlerts() throws Exception {
        try (DatabaseHelper db = new DatabaseHelper(context)) {
            db.addAccessLog(TEST_PERSON, System.currentTimeMillis(), "auto_face", "");
            db.addAccessLog(TEST_PERSON, System.currentTimeMillis(), "stranger_alert", "");
        }
        try (ActivityScenario<AccessStatisticsActivity> scenario = ActivityScenario.launch(AccessStatisticsActivity.class)) {
            onView(withId(R.id.et_report_keyword)).perform(scrollTo(), replaceText(TEST_PERSON), closeSoftKeyboard());
            onView(withId(R.id.btn_report_apply)).perform(scrollTo(), click());
            Thread.sleep(500);
            onView(withId(R.id.tv_report_summary)).check(matches(withText(containsString("事件总数  2"))));
            onView(withId(R.id.tv_report_summary)).check(matches(withText(containsString("开门指令回执  1"))));
            onView(withId(R.id.tv_report_summary)).check(matches(withText(containsString("陌生人告警  1"))));
            screenshot("statistics-top");
            onView(withId(R.id.btn_report_export)).perform(scrollTo()).check(matches(isEnabled()));
            screenshot("statistics-chart");
        }
    }

    @Test public void dashboardOffersBothNewModules() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.card_device_status)).perform(scrollTo()).check(matches(isDisplayed()));
            onView(withId(R.id.card_statistics)).perform(scrollTo()).check(matches(isDisplayed()));
            screenshot("dashboard");
        }
    }

    private void screenshot(String name) throws Exception {
        Bitmap bitmap = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        try (FileOutputStream output = new FileOutputStream(new File(context.getExternalFilesDir(null), "qa-" + name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
        }
        bitmap.recycle();
    }

    @After public void cleanup() throws Exception {
        manager.disconnect();
        if (client != null) client.close(); if (server != null) server.close();
        Constants.DEVICE_IP = previousIp; Constants.SOCKET_PORT = previousPort;
        try (DatabaseHelper db = new DatabaseHelper(context)) {
            db.getWritableDatabase().delete("access_log", "person=?", new String[]{TEST_PERSON});
        }
    }
}
