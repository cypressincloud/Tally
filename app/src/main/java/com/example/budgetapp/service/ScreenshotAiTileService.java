package com.example.budgetapp.service;

import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import com.example.budgetapp.ai.AiConfig;
import com.example.budgetapp.ai.BackgroundAiScreenshotHelper;
import com.example.budgetapp.ui.AiChatActivity;
import com.example.budgetapp.util.BookkeepingToastHelper;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;

/**
 * 控制中心快捷磁贴「截屏记账」：
 * 点击后通过 startActivityAndCollapse 强制收起控制中心（兼容澎湃 OS 独立控制中心），
 * 动态等待 SystemUI 退场及毛玻璃动画结束后，通过无障碍服务静默截取当前屏幕并交由 AI 记账处理。
 */
public class ScreenshotAiTileService extends TileService {

    private static final long INITIAL_POLL_DELAY_MS = 260L;
    private static final long POLL_INTERVAL_MS = 60L;
    private static final long BLUR_SETTLE_DELAY_MS = 220L;
    private static final long BACKUP_DISMISS_AT_MS = 520L;
    private static final long MAX_WAIT_MS = 1200L;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile != null) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                tile.setState(Tile.STATE_UNAVAILABLE);
            } else {
                tile.setState(Tile.STATE_INACTIVE);
            }
            tile.updateTile();
        }
    }

    @Override
    public void onClick() {
        super.onClick();
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(Tile.STATE_INACTIVE);
            tile.updateTile();
        }

        if (isLocked()) {
            unlockAndRun(this::handleTileClick);
        } else {
            handleTileClick();
        }
    }

    private void handleTileClick() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            BookkeepingToastHelper.showMessage(getApplicationContext(), "截屏记账需要 Android 11 及以上系统");
            return;
        }

        AiConfig aiConfig = AiConfig.load(this);
        if (!aiConfig.enabled || !aiConfig.hasAnyScreenshotSupport()) {
            BookkeepingToastHelper.showMessage(getApplicationContext(), "请先启用 AI 并配置视觉或文本模型");
            Intent intent = new Intent(this, AiChatActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            collapseAndStartActivity(intent, 102);
            return;
        }

        if (!SelectToSpeakService.isServiceRunning()) {
            BookkeepingToastHelper.showMessage(getApplicationContext(), "请先开启「柏芸记账无障碍记账」以支持无感截屏");
            Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            collapseAndStartActivity(intent, 103);
            return;
        }

        // 0. 提前异步预热视觉 API 域名的 TCP/TLS 连接 + 本地向量模型，把初始化耗时隐藏在控制中心收起与网络请求中
        com.example.budgetapp.ai.AiAccountingClient.prewarmVisionConnection(getApplicationContext());
        if (com.example.budgetapp.vector.VectorConfig.isEnabled(getApplicationContext())) {
            com.example.budgetapp.vector.BgeEmbedder.get(getApplicationContext()).warmUpAsync();
        }

        // 1. 通过 startActivityAndCollapse 启动透明无动画中转页，由 SystemUI 强制收起控制中心（含澎湃 OS 控制中心）
        Intent collapseIntent = new Intent(this, ScreenshotCollapseActivity.class);
        collapseIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        collapseAndStartActivity(collapseIntent, 104);

        // 2. 动态等待 SystemUI 控制中心完全消失 + 毛玻璃淡出后再截屏
        final long startMs = SystemClock.uptimeMillis();
        final boolean[] backupDismissed = { false };
        final Runnable[] pollTask = new Runnable[1];
        pollTask[0] = () -> {
            long elapsed = SystemClock.uptimeMillis() - startMs;
            boolean shadeStillVisible = SelectToSpeakService.isSystemUiShadeVisible();
            if (!shadeStillVisible || elapsed >= MAX_WAIT_MS) {
                mainHandler.postDelayed(this::performCapture, BLUR_SETTLE_DELAY_MS);
                return;
            }
            if (!backupDismissed[0] && elapsed >= BACKUP_DISMISS_AT_MS) {
                backupDismissed[0] = true;
                SelectToSpeakService.dismissNotificationShade();
            }
            mainHandler.postDelayed(pollTask[0], POLL_INTERVAL_MS);
        };
        mainHandler.postDelayed(pollTask[0], INITIAL_POLL_DELAY_MS);
    }

    private void performCapture() {
        SelectToSpeakService.takeScreenshotForAi(new SelectToSpeakService.ScreenshotCallback() {
            @Override
            public void onSuccess(Bitmap bitmap) {
                BackgroundAiScreenshotHelper.processCapturedBitmap(getApplicationContext(), bitmap);
            }

            @Override
            public void onFailure(String reason) {
                BookkeepingToastHelper.showMessage(getApplicationContext(), reason);
            }
        });
    }

    private void collapseAndStartActivity(Intent intent, int requestCode) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                PendingIntent pendingIntent = PendingIntent.getActivity(
                        this,
                        requestCode,
                        intent,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
                );
                startActivityAndCollapse(pendingIntent);
            } else {
                //noinspection deprecation
                startActivityAndCollapse(intent);
            }
        } catch (Exception e) {
            startActivity(intent);
        }
    }
}
