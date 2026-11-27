package com.example.maixcam;

import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import com.example.maixcam.database.DatabaseHelper;
import com.example.maixcam.model.AccessLog;
import com.example.maixcam.utils.AccessReport;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AccessStatisticsActivity extends AppCompatActivity {
    private Spinner period, method;
    private EditText keyword;
    private TextView summary, preview, empty;
    private Button export;
    private LinearLayout chart;
    private List<AccessLog> filtered = new ArrayList<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private int loadGeneration;
    private String pendingExportPath;
    private final ActivityResultLauncher<String> saveCsv = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("text/csv"), uri -> {
                String path = pendingExportPath;
                pendingExportPath = null;
                if (uri == null) { if (path != null) new File(path).delete(); return; }
                if (path == null) { toast("导出快照已失效，请重新导出"); return; }
                worker.execute(() -> {
                    try (FileInputStream input = new FileInputStream(path);
                         OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                        if (output == null) throw new IllegalStateException("无法打开目标文件");
                        byte[] bytes = new byte[8192]; int count;
                        while ((count = input.read(bytes)) != -1) output.write(bytes, 0, count);
                        runOnUiThread(() -> toast("CSV 已导出到所选位置"));
                    } catch (Exception e) { runOnUiThread(() -> toast("导出失败，请检查文件位置或存储空间")); }
                    finally { new File(path).delete(); }
                });
            });

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_access_statistics);
        period = findViewById(R.id.sp_report_period);
        method = findViewById(R.id.sp_report_method);
        keyword = findViewById(R.id.et_report_keyword);
        summary = findViewById(R.id.tv_report_summary);
        preview = findViewById(R.id.tv_report_preview);
        empty = findViewById(R.id.tv_report_empty);
        export = findViewById(R.id.btn_report_export);
        chart = findViewById(R.id.report_chart);
        options(period, new String[]{"全部日期", "今天", "近 7 天", "近 30 天"});
        options(method, new String[]{"全部类型", "远程开门", "人脸自动开门", "陌生人告警"});
        if (state != null) pendingExportPath = state.getString("export_path");
        findViewById(R.id.btn_report_apply).setOnClickListener(v -> load());
        findViewById(R.id.btn_report_logs).setOnClickListener(v -> startActivity(new Intent(this, AccessLogActivity.class)));
        findViewById(R.id.btn_report_back).setOnClickListener(v -> finish());
        export.setOnClickListener(v -> exportSnapshot());
    }
    private void options(Spinner spinner, String[] values) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
    }
    @Override protected void onResume() { super.onResume(); load(); }

    private void load() {
        final int generation = ++loadGeneration;
        int days = period.getSelectedItemPosition();
        final int selectedMethod = method.getSelectedItemPosition();
        final String text = keyword.getText().toString();
        long today = AccessReport.dayStart(System.currentTimeMillis());
        Calendar start = Calendar.getInstance(); start.setTimeInMillis(today);
        if (days == 2) start.add(Calendar.DAY_OF_YEAR, -6);
        if (days == 3) start.add(Calendar.DAY_OF_YEAR, -29);
        final long from = days == 0 ? Long.MIN_VALUE : start.getTimeInMillis();
        Calendar end = Calendar.getInstance(); end.setTimeInMillis(today); end.add(Calendar.DAY_OF_YEAR, 1);
        final long until = days == 0 ? Long.MAX_VALUE : end.getTimeInMillis();
        final String scope = period.getSelectedItem() + " / " + method.getSelectedItem() + " / 姓名：" + (text.trim().isEmpty() ? "全部" : text.trim());
        export.setEnabled(false);
        summary.setText("正在读取本机记录…");
        worker.execute(() -> {
            try (DatabaseHelper db = new DatabaseHelper(this)) {
                List<AccessLog> result = AccessReport.filter(db.getAllAccessLogs(), from, until, selectedMethod, text);
                int[] counts = AccessReport.counts(result);
                int[] daily = new int[7]; String[] labels = new String[7];
                Calendar day = Calendar.getInstance(); day.setTimeInMillis(today); day.add(Calendar.DAY_OF_YEAR, -6);
                SimpleDateFormat label = new SimpleDateFormat("MM/dd", Locale.CHINA);
                for (int i = 0; i < 7; i++) {
                    long begin = day.getTimeInMillis(); labels[i] = label.format(day.getTime());
                    day.add(Calendar.DAY_OF_YEAR, 1); long finish = day.getTimeInMillis();
                    for (AccessLog log : result) if (AccessReport.isOpening(log) && log.getTime() >= begin && log.getTime() < finish) daily[i]++;
                }
                StringBuilder list = new StringBuilder();
                SimpleDateFormat date = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA);
                for (int i = 0; i < Math.min(30, result.size()); i++) {
                    AccessLog log = result.get(i);
                    list.append(date.format(new Date(log.getTime()))).append("  ").append(log.getPerson())
                            .append("\n").append(AccessReport.methodName(log.getMethod())).append("\n\n");
                }
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || generation != loadGeneration) return;
                    filtered = result;
                    summary.setText(scope + "\n\n事件总数  " + counts[0] + "\n开门指令回执  " + counts[1]
                            + "\n陌生人告警  " + counts[2] + "\n人脸开门涉及人数  " + counts[3]);
                    empty.setText(result.isEmpty() ? "没有匹配记录，请调整条件。" : "预览最近 " + Math.min(30, result.size()) + " 条；导出包含全部 " + result.size() + " 条筛选结果。");
                    preview.setText(list.toString());
                    chart.removeAllViews();
                    chart.addView(new TrendView(labels, daily), new LinearLayout.LayoutParams(-1, (int)(200 * getResources().getDisplayMetrics().density)));
                    export.setEnabled(!result.isEmpty());
                });
            } catch (Exception e) {
                runOnUiThread(() -> { if (generation == loadGeneration && !isDestroyed()) summary.setText("记录读取失败，请重试"); });
            }
        });
    }

    private void exportSnapshot() {
        if (filtered.isEmpty()) { toast("暂无可导出的记录"); return; }
        final List<AccessLog> snapshot = new ArrayList<>(filtered);
        export.setEnabled(false);
        worker.execute(() -> {
            try {
                File file = File.createTempFile("access-report-", ".csv", getCacheDir());
                try (FileOutputStream out = new FileOutputStream(file)) { out.write(AccessReport.csv(snapshot).getBytes(StandardCharsets.UTF_8)); }
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) { file.delete(); return; }
                    pendingExportPath = file.getAbsolutePath();
                    export.setEnabled(true);
                    saveCsv.launch("门禁记录_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA).format(new Date()) + ".csv");
                });
            } catch (Exception e) { runOnUiThread(() -> { export.setEnabled(true); toast("无法生成导出文件"); }); }
        });
    }

    private void toast(String text) { if (!isDestroyed()) Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }
    @Override protected void onSaveInstanceState(Bundle state) { super.onSaveInstanceState(state); state.putString("export_path", pendingExportPath); }
    @Override protected void onDestroy() { ++loadGeneration; worker.shutdown(); super.onDestroy(); }

    private class TrendView extends View {
        private final String[] labels; private final int[] counts;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        TrendView(String[] labels, int[] counts) {
            super(AccessStatisticsActivity.this); this.labels = labels; this.counts = counts;
            StringBuilder description = new StringBuilder("近七天筛选范围内开门次数：");
            for (int i = 0; i < 7; i++) description.append(labels[i]).append(" ").append(counts[i]).append("次；");
            setContentDescription(description.toString()); setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float density = getResources().getDisplayMetrics().density;
            float cell = getWidth() / 7f, base = getHeight() - 30 * density;
            int max = 1; for (int n : counts) max = Math.max(max, n);
            paint.setTextAlign(Paint.Align.CENTER); paint.setTextSize(11 * density);
            for (int i = 0; i < 7; i++) {
                float center = (i + .5f) * cell, height = counts[i] * (base - 28 * density) / max;
                paint.setColor(Color.rgb(40, 112, 111));
                canvas.drawRect(center - cell * .25f, base - height, center + cell * .25f, base, paint);
                paint.setColor(Color.rgb(36, 55, 70));
                canvas.drawText(String.valueOf(counts[i]), center, base - height - 6 * density, paint);
                canvas.drawText(labels[i], center, base + 20 * density, paint);
            }
        }
    }
}
