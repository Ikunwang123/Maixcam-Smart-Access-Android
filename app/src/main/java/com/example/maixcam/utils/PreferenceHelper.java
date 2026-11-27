package com.example.maixcam.utils;

import android.content.Context;
import android.content.SharedPreferences;


/**
 * 获取应用的SharedPreferences实例
 * 提供统一的配置管理接口，简化SharedPreferences的获取过程
 * 
 * @param context 上下文对象，用于获取SharedPreferences
 * @return SharedPreferences实例，用于读写应用配置数据
 */
public class PreferenceHelper {
    public static SharedPreferences getSharedPreferences(Context context) {
        return context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
    }
}