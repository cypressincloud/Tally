package com.example.budgetapp.service;

import android.app.Activity;
import android.os.Bundle;

/**
 * 极简透明无动画中转页：
 * 专供控制中心「截屏记账」通过 TileService.startActivityAndCollapse() 触发系统强制收起
 * 澎湃 OS 控制中心（含独立右侧控制中心），随后立即无感销毁，不将主应用拉到前台。
 */
public class ScreenshotCollapseActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        finish();
        overridePendingTransition(0, 0);
    }
}
