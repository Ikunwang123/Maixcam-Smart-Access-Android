package com.example.maixcam;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.maixcam.database.DatabaseHelper;
import com.example.maixcam.model.Visitor;
import com.example.maixcam.network.SocketManager;
import com.example.maixcam.utils.Constants;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.Gson;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import java.util.ArrayList;
import java.util.List;

public class VisitorListActivity extends AppCompatActivity {
    private RecyclerView recyclerView;
    private FloatingActionButton btnAddFace;
    private DatabaseHelper dbHelper;
    private VisitorAdapter adapter;
    private final Gson gson = new Gson();
    private final List<Visitor> visitors = new ArrayList<>();
    private String pendingDeleteName = "";

    private final BroadcastReceiver commandResultReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String raw = intent.getStringExtra("message");
            if (raw == null || raw.isEmpty()) {
                return;
            }

            try {
                JsonObject message = gson.fromJson(raw, JsonObject.class);
                if (message == null || !message.has("action")) {
                    return;
                }

                String action = message.get("action").getAsString();
                if ("list_faces_result".equals(action)) {
                    boolean success = message.has("success") && message.get("success").getAsBoolean();
                    if (!success) {
                        String msg = message.has("message") ? message.get("message").getAsString() : "获取人脸列表失败";
                        Toast.makeText(VisitorListActivity.this, msg, Toast.LENGTH_LONG).show();
                        return;
                    }

                    JsonArray labels = message.has("labels") && message.get("labels").isJsonArray()
                            ? message.getAsJsonArray("labels") : new JsonArray();
                    applyFacesFromDevice(labels);
                    return;
                }

                if (!"remove_face_result".equals(action)) {
                    return;
                }

                boolean success = message.has("success") && message.get("success").getAsBoolean();
                String msg = message.has("message") ? message.get("message").getAsString()
                        : (success ? "设备删除成功" : "设备删除失败");

                if (success) {
                    requestDeviceFaces();
                }

                Toast.makeText(VisitorListActivity.this,
                        (success ? "设备同步成功：" : "设备同步失败：") + msg,
                        Toast.LENGTH_LONG).show();
                pendingDeleteName = "";
            } catch (Exception ignored) {
                // Ignore malformed messages from unrelated actions.
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_visitor_list);

        recyclerView = findViewById(R.id.recycler_view);
        btnAddFace = findViewById(R.id.btn_add_face);
        dbHelper = new DatabaseHelper(this);

        LocalBroadcastManager.getInstance(this)
            .registerReceiver(commandResultReceiver, new IntentFilter(Constants.ACTION_NEW_MESSAGE));

        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        adapter = new VisitorAdapter(visitors);
        recyclerView.setAdapter(adapter);
        requestDeviceFaces();

        btnAddFace.setOnClickListener(v -> {
            startActivity(new Intent(this, FaceRegistrationActivity.class));
        });
    }

    private void requestDeviceFaces() {
        SocketManager socketManager = SocketManager.getInstance(this);
        if (!socketManager.isConnected()) {
            socketManager.connect();
        }
        socketManager.sendCommand("list_faces");
    }

    private void applyFacesFromDevice(JsonArray labels) {
        visitors.clear();
        dbHelper.clearVisitors();

        for (int i = 0; i < labels.size(); i++) {
            try {
                String name = labels.get(i).getAsString().trim();
                if (name.isEmpty()) {
                    continue;
                }

                Visitor visitor = new Visitor();
                visitor.setName(name);
                visitor.setAddTime(System.currentTimeMillis());
                visitors.add(visitor);
                dbHelper.addVisitor(name);
            } catch (Exception ignored) {
                // Ignore malformed labels from device response.
            }
        }

        adapter.notifyDataSetChanged();
    }

    @Override
    protected void onResume() {
        super.onResume();
        requestDeviceFaces();
    }

    private void deleteVisitor(Visitor visitor) {
        String name = visitor.getName();
        new AlertDialog.Builder(this)
            .setTitle("删除人脸")
            .setMessage("确认删除 “" + name + "” 的人脸数据吗？")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (dialog, which) -> {
                    pendingDeleteName = name;

                    JsonObject params = new JsonObject();
                    params.addProperty("label", name);
                    SocketManager socketManager = SocketManager.getInstance(this);
                    if (!socketManager.isConnected()) {
                        socketManager.connect();
                    }
                    socketManager.sendCommand("remove_face", params);

                    Toast.makeText(this, "正在删除设备人脸数据，请稍候...", Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        LocalBroadcastManager.getInstance(this).unregisterReceiver(commandResultReceiver);
    }

    private class VisitorAdapter extends RecyclerView.Adapter<VisitorAdapter.ViewHolder> {
        private List<Visitor> visitors;

        VisitorAdapter(List<Visitor> visitors) { this.visitors = visitors; }

        @Override
        public ViewHolder onCreateViewHolder(android.view.ViewGroup parent, int viewType) {
            android.view.View view = getLayoutInflater().inflate(R.layout.item_visitor, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(ViewHolder holder, int position) {
            Visitor visitor = visitors.get(position);
            holder.textView.setText(visitor.getName());
            holder.btnDelete.setOnClickListener(v -> deleteVisitor(visitor));
            holder.itemView.setOnLongClickListener(v -> {
                deleteVisitor(visitor);
                return true;
            });
        }

        @Override
        public int getItemCount() { return visitors.size(); }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView textView;
            Button btnDelete;
            ViewHolder(android.view.View itemView) {
                super(itemView);
                textView = itemView.findViewById(R.id.tv_name);
                btnDelete = itemView.findViewById(R.id.btn_delete);
            }
        }
    }
}
