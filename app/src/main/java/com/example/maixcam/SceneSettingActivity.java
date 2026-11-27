package com.example.maixcam;

import android.content.SharedPreferences;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import com.example.maixcam.utils.Constants;
import com.example.maixcam.utils.PreferenceHelper;
import com.google.android.material.switchmaterial.SwitchMaterial;

public class SceneSettingActivity extends AppCompatActivity {
    private SwitchMaterial swAutoUnlock, swStrangerAlert;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_scene_setting);

        swAutoUnlock = findViewById(R.id.sw_auto_unlock);
        swStrangerAlert = findViewById(R.id.sw_stranger_alert);

        SharedPreferences prefs = PreferenceHelper.getSharedPreferences(this);
        swAutoUnlock.setChecked(prefs.getBoolean(Constants.KEY_AUTO_UNLOCK, false));
        swStrangerAlert.setChecked(prefs.getBoolean(Constants.KEY_STRANGER_ALERT, false));

        swAutoUnlock.setOnCheckedChangeListener((buttonView, isChecked) ->
            prefs.edit().putBoolean(Constants.KEY_AUTO_UNLOCK, isChecked).apply());
        swStrangerAlert.setOnCheckedChangeListener((buttonView, isChecked) ->
            prefs.edit().putBoolean(Constants.KEY_STRANGER_ALERT, isChecked).apply());
    }
}