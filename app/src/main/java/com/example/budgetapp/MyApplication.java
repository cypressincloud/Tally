package com.example.budgetapp;

import android.app.Activity;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Bundle;

import com.example.budgetapp.service.AccessibilityGuardWorker;
import com.example.budgetapp.ui.AuthActivity;
import com.example.budgetapp.util.ShizukuManager;

import rikka.shizuku.Shizuku;

public class MyApplication extends Application {

    // 全局静态变量，记录当前是否已经解锁过
    public static boolean isUnlocked = false;
    private int lastUiNightMode = Configuration.UI_MODE_NIGHT_UNDEFINED;

    private final Shizuku.OnBinderReceivedListener binderReceivedListener = () -> {
        // Shizuku Binder 连接成功，如果已有权限则立即做一次自愈加固
        if (ShizukuManager.hasShizukuPermission()) {
            ShizukuManager.grantBackgroundKeepAlive(this);
            if (!ShizukuManager.isAccessibilityRunning(this)) {
                ShizukuManager.enableAccessibilityService(this);
            }
        }
    };

    private final Shizuku.OnRequestPermissionResultListener permissionResultListener = (requestCode, grantResult) -> {
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            ShizukuManager.grantBackgroundKeepAlive(this);
            ShizukuManager.enableAccessibilityService(this);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();

        // 0. 启动全局应用日志采集与崩溃捕获（零侵入收集本进程 Logcat 与未捕获异常）
        com.example.budgetapp.util.AutoTrackLogManager.init(this);
        // 统一强制切换至 Miuix 主题（兼容旧版本升级迁移）
        com.example.budgetapp.util.ThemeConfig.ensureMiuixMode(this);
        com.example.budgetapp.util.PrivacyMaskManager.ensureInit(this);
        com.example.budgetapp.util.LocalOnlyModeManager.ensureInit(this);
        lastUiNightMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;

        // 1. 注册 Shizuku 事件监听
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener);
        Shizuku.addRequestPermissionResultListener(permissionResultListener);

        // 2. 监听系统锁屏广播（一旦屏幕熄灭，就将状态改为未解锁）
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                    isUnlocked = false;
                }
            }
        }, filter);

        // 3. 全局监听所有页面的生命周期，自动拦截未解锁状态
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}
            @Override
            public void onActivityStarted(Activity activity) {
                try {
                    com.example.budgetapp.miuix.MiuixViewStyler.applyToActivity(activity);
                } catch (Throwable ignored) {
                }
            }

            @Override
            public void onActivityResumed(Activity activity) {
                // 如果当前进入的页面不是验证页本身，检查是否需要拦截
                if (!(activity instanceof AuthActivity)) {
                    SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
                    String pwd = prefs.getString("app_password", "");
                    
                    // 如果用户设置了密码，且当前状态是“未解锁”
                    if (!pwd.isEmpty() && !isUnlocked) {
                        Intent intent = new Intent(activity, AuthActivity.class);
                        // 去除跳转动画，让遮挡更自然
                        intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION); 
                        activity.startActivity(intent);
                    }
                }
            }

            @Override
            public void onActivityPaused(Activity activity) {}
            @Override
            public void onActivityStopped(Activity activity) {}
            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
            @Override
            public void onActivityDestroyed(Activity activity) {}
        });

        // 4. 首帧优先策略：将非首帧必需的后台初始化（守护 Worker、向量模型预热、周期记账、活期计息）
        //    延后到主线程空闲且首帧完成后执行，显著缩短冷启动耗时、避免与首屏渲染争抢 CPU/IO
        android.os.Looper.myQueue().addIdleHandler(() -> {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                    this::runDeferredBackgroundInit,
                    1200L
            );
            return false;
        });
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        int nightMode = newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (nightMode != lastUiNightMode) {
            lastUiNightMode = nightMode;
            com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(this);
        }
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // 退到后台或系统内存紧张时自动释放闲置 ONNX Session，日常内存可省 40~70MB
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            com.example.budgetapp.vector.BgeEmbedder.releaseIfLoadedAsync(0L);
        } else if (level >= TRIM_MEMORY_UI_HIDDEN) {
            com.example.budgetapp.vector.BgeEmbedder.releaseIfLoadedAsync(180_000L);
        }
    }

    private void runDeferredBackgroundInit() {
        // 启动守护 Worker 与周期记账定时任务
        AccessibilityGuardWorker.startPeriodicWork(this);
        scheduleRecurringTransactionWorker();
        // 空闲时低优先级清理孤儿图片与过期临时截屏/录音缓存
        com.example.budgetapp.util.OrphanMediaCleaner.cleanAsync(this);

        // 【向量分类】惰性加载策略：冷启动不抢先常驻 40~70MB 模型，仅消费上次未完成的学习队列，
        // 真正触发无障碍记账或 AI 截屏分类时再按需加载 Session
        try {
            if (com.example.budgetapp.vector.VectorConfig.isEnabled(this)) {
                com.example.budgetapp.vector.VectorLearningQueue.get(this).resumePending();
            }
        } catch (Throwable ignored) {
        }

        // SQLite 查询计划器例行轻量统计维护（官方推荐，几乎零开销）
        com.example.budgetapp.util.AppExecutors.runOnSerial(() -> {
            try {
                com.example.budgetapp.database.AppDatabase.getDatabase(this)
                        .getOpenHelper()
                        .getWritableDatabase()
                        .execSQL("PRAGMA optimize");
            } catch (Throwable ignored) {
            }
        });

        // 检查是否有活期理财资产，自动安排每日计息闹钟
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                java.util.List<com.example.budgetapp.database.AssetAccount> deposits =
                        com.example.budgetapp.database.AppDatabase.getDatabase(this).assetAccountDao().getCurrentDepositAssetsSync();
                if (deposits != null && !deposits.isEmpty()) {
                    for (com.example.budgetapp.database.AssetAccount a : deposits) {
                        if (a.interestRate > 0) {
                            com.example.budgetapp.service.DailyInterestService.scheduleAlarm(this);
                            break;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        });
    }

    /**
     * 初始化周期记账后台任务
     * 需要先在 build.gradle 添加 WorkManager 依赖
     */

    private void scheduleRecurringTransactionWorker() {
        try {
            androidx.work.Constraints constraints = new androidx.work.Constraints.Builder()
                    .setRequiresBatteryNotLow(false)
                    .build();

            androidx.work.PeriodicWorkRequest workRequest =
                    new androidx.work.PeriodicWorkRequest.Builder(
                            com.example.budgetapp.service.RecurringTransactionWorker.class,
                            1, java.util.concurrent.TimeUnit.HOURS) // 每小时检查一次
                            .setConstraints(constraints)
                            .build();

            androidx.work.WorkManager.getInstance(this)
                    .enqueueUniquePeriodicWork(
                            "RecurringTransactionWorker",
                            androidx.work.ExistingPeriodicWorkPolicy.KEEP,
                            workRequest);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

}