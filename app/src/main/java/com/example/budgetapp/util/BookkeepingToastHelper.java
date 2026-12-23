package com.example.budgetapp.util;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * 统一的记账 Toast 通知工具：
 * Android 11+ / HyperOS 会拦截后台进程发起的系统 Toast，
 * 因此在拥有悬浮窗权限（SYSTEM_ALERT_WINDOW）时优先通过 WindowManager 弹出全局悬浮 Toast 胶囊，
 * 确保在任意 App、桌面或后台静默记账时都能稳定弹出；无悬浮窗权限时自动回退系统 Toast。
 */
public final class BookkeepingToastHelper {
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final long DISPLAY_DURATION_MS = 2500L;

    private static Toast sLastToast;
    private static View sOverlayView;
    private static WindowManager sOverlayWm;
    private static Runnable sDismissRunnable;

    private BookkeepingToastHelper() {}

    public static void show(Context context, String sourceLabel, int txType, double amount,
                            String category, String subCategory, String remark) {
        if (context == null) return;
        // Android 16+ / 澎湃 OS 3/4：开启超级岛且具备实时通知权限时优先上岛，不弹重复 Toast
        if (HyperIslandHelper.showBookkeepingResult(context, sourceLabel, txType, amount, category, subCategory, remark)) {
            return;
        }
        String typeText = formatType(txType);
        String catLabel = formatCategory(category, subCategory);
        StringBuilder sb = new StringBuilder();
        if (!TextUtils.isEmpty(sourceLabel)) {
            sb.append(sourceLabel).append("：");
        }
        sb.append(typeText).append(" ").append(String.format(Locale.CHINA, "¥%.2f", amount));
        if (!TextUtils.isEmpty(catLabel)) {
            sb.append(" [").append(catLabel).append("]");
        }
        if (!TextUtils.isEmpty(remark)) {
            String trimmed = remark.trim();
            if (trimmed.length() > 16) {
                trimmed = trimmed.substring(0, 16) + "…";
            }
            sb.append(" ").append(trimmed);
        }
        showMessage(context, sb.toString());
    }

    /**
     * 展示进行中状态（如 AI 截屏识别中）：优先上超级岛胶囊，否则回退原 Toast。
     */
    public static void showProgress(Context context, String shortPill, String title, String fallbackMessage) {
        if (context == null) return;
        if (HyperIslandHelper.showProgress(context, shortPill, title, fallbackMessage)) {
            return;
        }
        showMessage(context, fallbackMessage);
    }

    /**
     * 展示批量入账结果（如一次截屏入账多笔）：优先上超级岛胶囊无缝替代「识别中」，否则回退原 Toast。
     */
    public static void showBatchResult(Context context, String sourceLabel, int count, double totalAmount) {
        if (context == null || count <= 0) return;
        if (HyperIslandHelper.showBatchBookkeepingResult(context, sourceLabel, count, totalAmount)) {
            return;
        }
        String prefix = TextUtils.isEmpty(sourceLabel) ? "" : (sourceLabel + "：");
        showMessage(context, prefix + "已自动记入 " + count + " 笔账单");
    }

    /**
     * 展示防重复记账拦截结果：优先上超级岛胶囊（并无缝替代「识别中」），否则回退原 Toast。
     */
    public static void showDedupBlocked(
            Context context,
            String sourceTag,
            double amount,
            boolean mergedFields,
            String fallbackMessage
    ) {
        if (context == null) return;
        if (HyperIslandHelper.showDedupBlocked(context, sourceTag, amount, mergedFields)) {
            return;
        }
        showMessage(context, fallbackMessage);
    }

    public static void showMessage(Context context, String message) {
        if (context == null || TextUtils.isEmpty(message)) return;
        final Context appCtx = context.getApplicationContext();
        MAIN_HANDLER.post(() -> {
            if (canUseOverlay(appCtx) && showOverlayToast(appCtx, message)) {
                return;
            }
            showSystemToast(appCtx, message);
        });
    }

    private static boolean canUseOverlay(Context appCtx) {
        try {
            return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(appCtx);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean showOverlayToast(Context appCtx, String message) {
        try {
            WindowManager wm = (WindowManager) appCtx.getSystemService(Context.WINDOW_SERVICE);
            if (wm == null) return false;

            removeOverlayImmediate();

            float density = appCtx.getResources().getDisplayMetrics().density;
            int padH = Math.round(18f * density);
            int padV = Math.round(10f * density);
            int maxWidth = Math.round(appCtx.getResources().getDisplayMetrics().widthPixels * 0.86f);

            TextView tv = new TextView(appCtx);
            tv.setText(message);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            tv.setMaxLines(2);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setMaxWidth(maxWidth);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(padH, padV, padH, padV);

            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(22f * density);
            bg.setColor(0xE622262E);
            bg.setStroke(Math.max(1, Math.round(0.8f * density)), 0x33FFFFFF);
            tv.setBackground(bg);
            tv.setElevation(8f * density);
            tv.setAlpha(0f);

            int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );
            params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            params.y = Math.round(92f * density);

            wm.addView(tv, params);
            sOverlayView = tv;
            sOverlayWm = wm;

            tv.animate().alpha(1f).setDuration(180L).start();

            final View targetView = tv;
            sDismissRunnable = () -> {
                if (sOverlayView != targetView) return;
                targetView.animate()
                        .alpha(0f)
                        .setDuration(200L)
                        .setListener(new AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationEnd(Animator animation) {
                                if (sOverlayView == targetView) {
                                    removeOverlayImmediate();
                                }
                            }
                        })
                        .start();
            };
            MAIN_HANDLER.postDelayed(sDismissRunnable, DISPLAY_DURATION_MS);
            return true;
        } catch (Throwable ignored) {
            removeOverlayImmediate();
            return false;
        }
    }

    private static void removeOverlayImmediate() {
        if (sDismissRunnable != null) {
            MAIN_HANDLER.removeCallbacks(sDismissRunnable);
            sDismissRunnable = null;
        }
        if (sOverlayView != null && sOverlayWm != null) {
            try {
                sOverlayView.animate().cancel();
                sOverlayWm.removeViewImmediate(sOverlayView);
            } catch (Throwable ignored) {}
        }
        sOverlayView = null;
        sOverlayWm = null;
    }

    private static void showSystemToast(Context appCtx, String message) {
        try {
            if (sLastToast != null) {
                sLastToast.cancel();
            }
            sLastToast = Toast.makeText(appCtx, message, Toast.LENGTH_SHORT);
            sLastToast.show();
        } catch (Throwable ignored) {}
    }

    private static String formatType(int txType) {
        switch (txType) {
            case 1:
                return "收入";
            case 2:
                return "转账";
            case 3:
                return "借入";
            case 4:
                return "借出";
            default:
                return "支出";
        }
    }

    private static String formatCategory(String category, String subCategory) {
        String c = category != null ? category.trim() : "";
        String s = subCategory != null ? subCategory.trim() : "";
        if (!c.isEmpty() && !s.isEmpty() && !c.equals(s)) {
            return c + "·" + s;
        }
        return !c.isEmpty() ? c : s;
    }
}
