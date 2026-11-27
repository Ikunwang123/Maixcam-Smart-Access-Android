package com.example.maixcam.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.example.maixcam.model.AccessLog;
import com.example.maixcam.model.Visitor;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据库帮助类 - 管理应用的所有数据存储操作
 * 包括用户管理、开门记录、访客管理等
 */
public class DatabaseHelper extends SQLiteOpenHelper {
    // 数据库配置
    private static final String DB_NAME = "ai_access.db";    // 数据库文件名
    private static final int DB_VERSION = 1;                  // 数据库版本号

    // 用户表 - 存储应用用户信息
    private static final String TABLE_USERS = "users";
    private static final String COL_USER_ID = "id";          // 用户ID，主键
    private static final String COL_USERNAME = "username";  // 用户名，唯一
    private static final String COL_PASSWORD = "password";   // 用户密码

    // 开门记录表 - 存储门禁开门历史记录
    private static final String TABLE_ACCESS_LOG = "access_log";
    private static final String COL_LOG_ID = "id";              // 记录ID，主键
    private static final String COL_LOG_PERSON = "person";       // 识别的人员姓名
    private static final String COL_LOG_TIME = "time";          // 开门时间戳
    private static final String COL_LOG_METHOD = "method";       // 开门方式
    private static final String COL_LOG_IMAGE_PATH = "image_path"; // 抓拍图片路径

    // 访客表 - 存储已注册的访客信息
    private static final String TABLE_VISITORS = "visitors";
    private static final String COL_VISITOR_ID = "id";           // 访客ID，主键
    private static final String COL_VISITOR_NAME = "name";       // 访客姓名，唯一
    private static final String COL_VISITOR_ADD_TIME = "add_time"; // 添加时间戳

    /**
     * 构造函数
     * @param context 应用上下文
     */
    public DatabaseHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    /**
     * 数据库创建时的初始化方法
     * @param db SQLite数据库对象
     */
    @Override
    public void onCreate(SQLiteDatabase db) {
        // 创建用户表
        String createUserTable = "CREATE TABLE " + TABLE_USERS + " (" +
                COL_USER_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                COL_USERNAME + " TEXT UNIQUE, " +
                COL_PASSWORD + " TEXT)";
        db.execSQL(createUserTable);

        // 创建开门记录表
        String createLogTable = "CREATE TABLE " + TABLE_ACCESS_LOG + " (" +
                COL_LOG_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                COL_LOG_PERSON + " TEXT, " +
                COL_LOG_TIME + " INTEGER, " +
                COL_LOG_METHOD + " TEXT, " +
                COL_LOG_IMAGE_PATH + " TEXT)";
        db.execSQL(createLogTable);

        // 创建访客表
        String createVisitorTable = "CREATE TABLE " + TABLE_VISITORS + " (" +
                COL_VISITOR_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                COL_VISITOR_NAME + " TEXT UNIQUE, " +
                COL_VISITOR_ADD_TIME + " INTEGER)";
        db.execSQL(createVisitorTable);

        // 插入默认用户 admin/123456
        ContentValues values = new ContentValues();
        values.put(COL_USERNAME, "admin");
        values.put(COL_PASSWORD, "123456");
        db.insert(TABLE_USERS, null, values);
    }

    /**
     * 数据库升级时的处理方法
     * @param db SQLite数据库对象
     * @param oldVersion 旧版本号
     * @param newVersion 新版本号
     */
    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // 删除所有表（简单处理，实际项目中应该使用更复杂的迁移策略）
        db.execSQL("DROP TABLE IF EXISTS " + TABLE_USERS);
        db.execSQL("DROP TABLE IF EXISTS " + TABLE_ACCESS_LOG);
        db.execSQL("DROP TABLE IF EXISTS " + TABLE_VISITORS);
        // 重新创建表结构
        onCreate(db);
    }

    // ================== 用户相关 ==================
    
    /**
     * 验证用户登录信息
     * @param username 用户名
     * @param password 密码
     * @return true表示验证成功，false表示验证失败
     */
    public boolean checkUser(String username, String password) {
        SQLiteDatabase db = getReadableDatabase();
        // 查询匹配的用户名和密码
        Cursor cursor = db.query(TABLE_USERS, null,
                COL_USERNAME + "=? AND " + COL_PASSWORD + "=?",
                new String[]{username, password}, null, null, null);
        // 检查是否有匹配的记录
        boolean result = cursor.getCount() > 0;
        cursor.close();
        return result;
    }

    /**
     * 注册新用户
     * @param username 用户名
     * @param password 密码
     * @return true表示注册成功，false表示注册失败（用户名可能已存在）
     */
    public boolean registerUser(String username, String password) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COL_USERNAME, username);
        values.put(COL_PASSWORD, password);
        // 插入新用户记录，返回插入的行ID
        long id = db.insert(TABLE_USERS, null, values);
        // 如果返回-1表示插入失败（通常是由于用户名重复）
        return id != -1;
    }

    // ================== 开门记录 ==================
    
    /**
     * 添加开门记录
     * @param person 识别的人员姓名
     * @param time 开门时间戳（毫秒）
     * @param method 开门方式
     * @param imagePath 抓拍图片路径
     */
    public void addAccessLog(String person, long time, String method, String imagePath) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COL_LOG_PERSON, person);
        values.put(COL_LOG_TIME, time);
        values.put(COL_LOG_METHOD, method);
        values.put(COL_LOG_IMAGE_PATH, imagePath);
        db.insert(TABLE_ACCESS_LOG, null, values);
    }

    /**
     * 获取所有开门记录（按时间倒序排列）
     * @return 开门记录列表
     */
    public List<AccessLog> getAllAccessLogs() {
        List<AccessLog> logs = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        // 查询所有记录，按时间倒序排列（最新的在前）
        Cursor cursor = db.query(TABLE_ACCESS_LOG, null, null, null, null, null, COL_LOG_TIME + " DESC");
        // 遍历游标，将每条记录转换为AccessLog对象
        while (cursor.moveToNext()) {
            AccessLog log = new AccessLog();
            log.setId(cursor.getInt(cursor.getColumnIndexOrThrow(COL_LOG_ID)));
            log.setPerson(cursor.getString(cursor.getColumnIndexOrThrow(COL_LOG_PERSON)));
            log.setTime(cursor.getLong(cursor.getColumnIndexOrThrow(COL_LOG_TIME)));
            log.setMethod(cursor.getString(cursor.getColumnIndexOrThrow(COL_LOG_METHOD)));
            log.setImagePath(cursor.getString(cursor.getColumnIndexOrThrow(COL_LOG_IMAGE_PATH)));
            logs.add(log);
        }
        cursor.close();
        return logs;
    }

    /**
     * 清空所有开门记录
     */
    public void clearAllLogs() {
        SQLiteDatabase db = getWritableDatabase();
        // 删除开门记录表中的所有数据
        db.delete(TABLE_ACCESS_LOG, null, null);
    }

    /**
     * 按日期筛选开门记录
     * @param dateStr 日期字符串，格式为"yyyy-MM-dd"
     * @return 指定日期的开门记录列表
     */
    public List<AccessLog> getAccessLogsByDate(String dateStr) {
        List<AccessLog> logs = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        
        // 构建日期筛选条件：查询指定日期的所有记录
        // 使用SQLite的日期函数进行日期匹配
        // time/1000将毫秒转换为秒，datetime转换为日期时间，strftime提取日期部分
        String selection = "date(time/1000, 'unixepoch', 'localtime') = ?";
        String[] selectionArgs = new String[]{dateStr};
        
        // 执行查询，按时间倒序排列
        Cursor cursor = db.query(TABLE_ACCESS_LOG, null, selection, selectionArgs, null, null, COL_LOG_TIME + " DESC");
        // 遍历查询结果，转换为AccessLog对象
        while (cursor.moveToNext()) {
            AccessLog log = new AccessLog();
            log.setId(cursor.getInt(cursor.getColumnIndexOrThrow(COL_LOG_ID)));
            log.setPerson(cursor.getString(cursor.getColumnIndexOrThrow(COL_LOG_PERSON)));
            log.setTime(cursor.getLong(cursor.getColumnIndexOrThrow(COL_LOG_TIME)));
            log.setMethod(cursor.getString(cursor.getColumnIndexOrThrow(COL_LOG_METHOD)));
            log.setImagePath(cursor.getString(cursor.getColumnIndexOrThrow(COL_LOG_IMAGE_PATH)));
            logs.add(log);
        }
        cursor.close();
        return logs;
    }

    // ================== 访客管理 ==================
    
    /**
     * 添加访客
     * @param name 访客姓名
     */
    public void addVisitor(String name) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COL_VISITOR_NAME, name);
        values.put(COL_VISITOR_ADD_TIME, System.currentTimeMillis());
        // 使用CONFLICT_IGNORE策略，如果姓名已存在则忽略插入
        db.insertWithOnConflict(TABLE_VISITORS, null, values, SQLiteDatabase.CONFLICT_IGNORE);
    }

    /**
     * 获取所有访客列表
     * @return 访客列表
     */
    public List<Visitor> getAllVisitors() {
        List<Visitor> visitors = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        // 查询所有访客记录
        Cursor cursor = db.query(TABLE_VISITORS, null, null, null, null, null, null);
        // 遍历游标，将每条记录转换为Visitor对象
        while (cursor.moveToNext()) {
            Visitor v = new Visitor();
            v.setId(cursor.getInt(cursor.getColumnIndexOrThrow(COL_VISITOR_ID)));
            v.setName(cursor.getString(cursor.getColumnIndexOrThrow(COL_VISITOR_NAME)));
            v.setAddTime(cursor.getLong(cursor.getColumnIndexOrThrow(COL_VISITOR_ADD_TIME)));
            visitors.add(v);
        }
        cursor.close();
        return visitors;
    }

    /**
     * 删除指定姓名的访客
     * @param name 要删除的访客姓名
     */
    public void deleteVisitor(String name) {
        SQLiteDatabase db = getWritableDatabase();
        // 根据姓名删除访客记录
        db.delete(TABLE_VISITORS, COL_VISITOR_NAME + "=?", new String[]{name});
    }

    /**
     * 清空所有访客记录
     */
    public void clearVisitors() {
        SQLiteDatabase db = getWritableDatabase();
        // 删除访客表中的所有数据
        db.delete(TABLE_VISITORS, null, null);
    }
}