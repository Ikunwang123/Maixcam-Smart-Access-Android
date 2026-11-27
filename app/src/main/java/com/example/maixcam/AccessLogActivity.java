package com.example.maixcam;
import com.example.maixcam.R;
import android.app.DatePickerDialog;
import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.DatePicker;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.maixcam.database.DatabaseHelper;
import com.example.maixcam.model.AccessLog;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 开门记录查询界面 - 显示和管理门禁系统的开门历史记录
 */
public class AccessLogActivity extends AppCompatActivity {
    // UI控件
    private RecyclerView recyclerView;        // 记录列表显示控件
    private Button btnDatePicker;            // 日期选择按钮
    private Button btnClearLogs;             // 清空记录按钮
    
    // 数据管理
    private DatabaseHelper dbHelper;         // 数据库帮助类
    private LogAdapter adapter;              // 列表适配器
    
    // 日期格式化工具
    //private SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
    private SimpleDateFormat displayDateFormat = new SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA);
    
    // 筛选条件
    private String selectedDate = null;      // 选中的日期（null表示显示全部）

    /**
     * Activity创建时的初始化方法
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 设置布局文件
        setContentView(R.layout.activity_access_log);

        // 初始化UI控件
        recyclerView = findViewById(R.id.recycler_view);
        btnDatePicker = findViewById(R.id.btn_date_picker);
        btnClearLogs = findViewById(R.id.btn_clear_logs);
        // 设置列表布局管理器
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        // 初始化数据库帮助类
        dbHelper = new DatabaseHelper(this);
        // 设置日期选择器
        setupDatePicker();
        // 加载开门记录
        loadLogs();

        // 设置清空记录按钮点击事件
        btnClearLogs.setOnClickListener(v -> {
            // 检查是否有记录可清空
            if (adapter == null || adapter.getItemCount() == 0) {
                Toast.makeText(this, "暂无开门记录", Toast.LENGTH_SHORT).show();
                return;
            }

            // 显示确认对话框
            new AlertDialog.Builder(this)
                    .setTitle("清空记录")
                    .setMessage("确认清空所有开门记录吗？")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("清空", (dialog, which) -> {
                        // 清空数据库中的所有记录
                        dbHelper.clearAllLogs();
                        // 重新加载记录（此时应为空列表）
                        loadLogs();
                        Toast.makeText(this, "开门记录已清空", Toast.LENGTH_SHORT).show();
                    })
                    .show();
        });
    }

    /**
     * 设置日期选择器
     */
    private void setupDatePicker() {
        btnDatePicker.setOnClickListener(v -> {
            // 获取当前日期作为默认值
            Calendar calendar = Calendar.getInstance();
            int year = calendar.get(Calendar.YEAR);
            int month = calendar.get(Calendar.MONTH);
            int day = calendar.get(Calendar.DAY_OF_MONTH);
            
            // 创建日期选择对话框
            DatePickerDialog datePickerDialog = new DatePickerDialog(
                this,
                (view, selectedYear, selectedMonth, selectedDayOfMonth) -> {
                    // 月份从0开始，需要+1
                    String dateStr = String.format(Locale.CHINA, "%04d-%02d-%02d", selectedYear, selectedMonth + 1, selectedDayOfMonth);
                    // 保存选中的日期
                    selectedDate = dateStr;
                    // 复用Calendar对象设置日期
                    calendar.set(selectedYear, selectedMonth, selectedDayOfMonth);
                    // 更新按钮文本显示选中的日期
                    btnDatePicker.setText(displayDateFormat.format(calendar.getTime()));
                    // 重新加载筛选后的记录
                    loadLogs();
                },
                year, month, day
            );
            
            // 添加"清除筛选"按钮
            datePickerDialog.setButton(DatePickerDialog.BUTTON_NEUTRAL, "清除筛选", 
                (dialog, which) -> {
                    // 清除筛选条件
                    selectedDate = null;
                    // 恢复按钮默认文本
                    btnDatePicker.setText("选择日期");
                    // 重新加载全部记录
                    loadLogs();
                }
            );
            
            // 显示日期选择对话框
            datePickerDialog.show();
        });
    }

    /**
     * 加载日志记录，根据筛选条件过滤
     */
    private void loadLogs() {
        List<AccessLog> logs;
        
        // 根据筛选条件获取记录
        if (selectedDate != null) {
            // 按日期筛选：获取指定日期的记录
            logs = dbHelper.getAccessLogsByDate(selectedDate);
        } else {
            // 显示全部记录：获取所有记录
            logs = dbHelper.getAllAccessLogs();
        }
        
        // 更新适配器数据
        if (adapter == null) {
            // 首次加载：创建适配器并设置给RecyclerView
            adapter = new LogAdapter(logs);
            recyclerView.setAdapter(adapter);
        } else {
            // 更新数据：设置新数据并刷新列表
            adapter.setLogs(logs);
        }
    }

    /**
     * 开门记录列表适配器 - 负责显示开门记录的RecyclerView适配器
     */
    private class LogAdapter extends RecyclerView.Adapter<LogAdapter.ViewHolder> {
        // 数据列表
        private List<AccessLog> logs;
        // 时间格式化工具
        private SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA);

        /**
         * 构造函数
         * @param logs 开门记录列表
         */
        LogAdapter(List<AccessLog> logs) { this.logs = logs; }

        /**
         * 创建ViewHolder
         */
        @Override
        public ViewHolder onCreateViewHolder(android.view.ViewGroup parent, int viewType) {
            // 加载系统提供的两行列表项布局
            android.view.View view = getLayoutInflater().inflate(android.R.layout.simple_list_item_2, parent, false);
            return new ViewHolder(view);
        }

        /**
         * 绑定数据到ViewHolder
         */
        @Override
        public void onBindViewHolder(ViewHolder holder, int position) {
            // 获取当前位置的记录
            AccessLog log = logs.get(position);
            // 设置第一行文本：人员姓名 + 开门方式
            holder.text1.setText(log.getPerson() + " (" + log.getMethod() + ")");
            // 设置第二行文本：格式化后的时间
            holder.text2.setText(sdf.format(new Date(log.getTime())));
        }

        /**
         * 获取数据项数量
         */
        @Override
        public int getItemCount() { return logs.size(); }

        /**
         * 更新数据列表
         * @param logs 新的开门记录列表
         */
        void setLogs(List<AccessLog> logs) {
            this.logs = logs;
            // 通知数据变化，刷新列表
            notifyDataSetChanged();
        }

        /**
         * ViewHolder类 - 持有列表项的视图引用
         */
        class ViewHolder extends RecyclerView.ViewHolder {
            // 列表项的两个文本控件
            TextView text1, text2;
            
            /**
             * 构造函数
             * @param itemView 列表项视图
             */
            ViewHolder(android.view.View itemView) {
                super(itemView);
                // 初始化文本控件
                text1 = itemView.findViewById(android.R.id.text1);
                text2 = itemView.findViewById(android.R.id.text2);
            }
        }
    }
}