package com.example.budgetapp.util;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.StyleSpan;
import android.util.Log;

import androidx.core.content.ContextCompat;

import com.example.budgetapp.MainActivity;
import com.example.budgetapp.R;

import java.util.Locale;

/**
 * Android 16+ / 小米澎湃 OS 3/4 超级岛（Live Updates / Promoted Ongoing Notification）适配工具。
 *
 * 使用标准开放协议：
 *   - 权限：android.permission.POST_PROMOTED_NOTIFICATIONS
 *   - API：Notification.Builder.setRequestPromotedOngoing(true) + setShortCriticalText(...) + ProgressStyle
 * 无需小米官方企业白名单即可在澎湃 OS 4 上映射为顶部超级岛胶囊；
 * 不支持的系统或未授权时返回 false，由 BookkeepingToastHelper 自动回退原 Toast。
 */
public final class HyperIslandHelper {

    private static final String TAG = "HyperIslandHelper";
    private static final String PREF_NAME = "app_prefs";
    private static final String KEY_ENABLED = "hyper_island_enabled";

    private static final String CHANNEL_ID = "hyper_island_live_v1";
    private static final String CHANNEL_NAME = "超级岛记账提醒";
    private static final int NOTIFICATION_ID = 40961;

    private static final long RESULT_AUTO_DISMISS_MS = 10_000L;
    private static final long PROGRESS_AUTO_DISMISS_MS = 30_000L;

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static Runnable sDismissRunnable;
    private static volatile Icon sCachedBrandWalletIcon;

    private HyperIslandHelper() {}

    /** 当前系统是否支持 Android 16+ Live Updates / 超级岛标准协议 */
    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= 36;
    }

    public static boolean isEnabled(Context context) {
        if (context == null || !isSupported()) return false;
        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return sp.getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, enabled)
                .apply();
        if (!enabled) {
            dismiss(context);
        }
    }

    /** 检查是否已同时具备普通通知权限与实时/超级岛提升通知权限 */
    public static boolean canPostPromoted(Context context) {
        if (context == null || !isSupported()) return false;
        try {
            NotificationManager nm = (NotificationManager) context.getApplicationContext()
                    .getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null || !nm.areNotificationsEnabled()) return false;
            return nm.canPostPromotedNotifications();
        } catch (Throwable t) {
            Log.w(TAG, "canPostPromoted check failed", t);
            return false;
        }
    }

    /** 引导用户前往系统“实时通知 / 超级岛”授权页 */
    public static void openPermissionSettings(Context context) {
        if (context == null) return;
        try {
            Intent intent;
            if (Build.VERSION.SDK_INT >= 36) {
                intent = new Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS);
                intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName());
            } else {
                intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName());
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Throwable t) {
            try {
                Intent fallback = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                fallback.putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName());
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(fallback);
            } catch (Throwable ignored) {
                Intent appDetail = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.getPackageName(), null));
                appDetail.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(appDetail);
            }
        }
    }

    /** 统一品牌蓝（与桌面蓝底白钱包图标完全一致） */
    private static final int BRAND_BLUE = 0xFF327FFC;

    /**
     * 读取项目内置货币符号设置（与 TransactionDedupEngine / CurrencyUtils 保持一致）：
     * - 未开启货币符号开关时返回空串 ""；
     * - 开启时返回用户配置的默认货币符号（默认 "¥"）。
     */
    private static String resolveCurrencySymbol(Context context) {
        if (context == null) return "";
        try {
            SharedPreferences sp = context.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            if (!sp.getBoolean("enable_currency", false)) {
                return "";
            }
            String sym = sp.getString("default_currency_symbol", "¥");
            return sym == null ? "" : sym;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static CharSequence boldText(String text) {
        if (TextUtils.isEmpty(text)) return "";
        SpannableString ss = new SpannableString(text);
        ss.setSpan(new StyleSpan(Typeface.BOLD), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ss;
    }

    /**
     * 判断应用当前是否处于前台（澎湃 OS 4 在应用前台会自动隐藏本应用的超级岛胶囊，
     * 因此前台记账应自动走原 Toast，后台记账才走超级岛）。
     */
    public static boolean isAppInForeground(Context context) {
        if (context == null) return false;
        try {
            ActivityManager am = (ActivityManager) context.getApplicationContext()
                    .getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return false;
            java.util.List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
            if (procs == null) return false;
            String pkg = context.getPackageName();
            for (ActivityManager.RunningAppProcessInfo p : procs) {
                if (p != null && pkg.equals(p.processName)) {
                    return p.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * 在超级岛展示「进行中」状态（如 AI 截屏识别中…）。
     * @return true 表示已成功上岛，调用方无需再弹重复 Toast
     */
    public static boolean showProgress(Context context, String shortPill, String title, String detail) {
        if (context == null || !isEnabled(context) || !canPostPromoted(context)) {
            return false;
        }
        return postIslandNotification(
                context.getApplicationContext(),
                shortPill,
                title,
                detail,
                BRAND_BLUE,
                true,
                PROGRESS_AUTO_DISMISS_MS,
                null
        );
    }

    /**
     * 防重复记账拦截提示：在超级岛原地展示「已拦截重复」，自动收起。
     */
    public static boolean showDedupBlocked(
            Context context,
            String sourceTag,
            double amount,
            boolean mergedFields
    ) {
        if (context == null || !isEnabled(context) || !canPostPromoted(context)) {
            return false;
        }
        if (isAppInForeground(context)) {
            return false;
        }
        String currency = resolveCurrencySymbol(context);
        String amtStr = currency + String.format(Locale.CHINA, "%.2f", Math.abs(amount));
        String shortPill = "已拦截重复";
        String title = (mergedFields ? "已拦截并合并  " : "已拦截重复记账  ") + amtStr;
        String detail = TextUtils.isEmpty(sourceTag)
                ? "防重复保护已拦截重复入账"
                : ("防重复保护 · " + sourceTag);
        return postIslandNotification(
                context.getApplicationContext(),
                shortPill,
                boldText(title),
                detail,
                BRAND_BLUE,
                false,
                RESULT_AUTO_DISMISS_MS,
                null
        );
    }

    /**
     * 批量入账结果（如一次截屏识别入账多笔订单），在超级岛原地无缝替代「识别中」。
     */
    public static boolean showBatchBookkeepingResult(
            Context context,
            String sourceLabel,
            int count,
            double totalAmount
    ) {
        if (context == null || count <= 0 || !isEnabled(context) || !canPostPromoted(context)) {
            return false;
        }
        if (isAppInForeground(context)) {
            return false;
        }
        String currency = resolveCurrencySymbol(context);
        String shortPill = "已记 " + count + " 笔";
        String title = "已自动入账 " + count + " 笔";
        String detail = (totalAmount > 0d
                ? ("合计 " + currency + String.format(Locale.CHINA, "%.2f", totalAmount))
                : "点击查看账单明细")
                + (TextUtils.isEmpty(sourceLabel) ? "" : (" · " + sourceLabel));
        return postIslandNotification(
                context.getApplicationContext(),
                shortPill,
                boldText(title),
                detail,
                BRAND_BLUE,
                false,
                RESULT_AUTO_DISMISS_MS,
                null
        );
    }

    /**
     * 在超级岛展示「记账完成」反馈，4.8 秒后自动收起消散。
     * 应用在前台时返回 false，自动交由 Toast 提示（避免被澎湃 [AppExpanded] 隐藏）。
     * @return true 表示已成功上岛，调用方无需再弹重复 Toast
     */
    public static boolean showBookkeepingResult(
            Context context,
            String sourceLabel,
            int txType,
            double amount,
            String category,
            String subCategory,
            String remark
    ) {
        return showBookkeepingResultInternal(context, sourceLabel, txType, amount, category, subCategory, remark, false);
    }

    /** 供设置页预览按钮强制上岛（不拦截前台状态） */
    public static boolean showBookkeepingResultForPreview(
            Context context,
            String sourceLabel,
            int txType,
            double amount,
            String category,
            String subCategory,
            String remark
    ) {
        return showBookkeepingResultInternal(context, sourceLabel, txType, amount, category, subCategory, remark, true);
    }

    private static boolean showBookkeepingResultInternal(
            Context context,
            String sourceLabel,
            int txType,
            double amount,
            String category,
            String subCategory,
            String remark,
            boolean forceInForeground
    ) {
        if (context == null || !isEnabled(context) || !canPostPromoted(context)) {
            return false;
        }
        if (!forceInForeground && isAppInForeground(context)) {
            return false;
        }
        String sign;
        switch (txType) {
            case 1:
                sign = "+";
                break;
            case 2:
                sign = "⇄";
                break;
            case 3:
                sign = "借入 ";
                break;
            case 4:
                sign = "借出 ";
                break;
            default:
                sign = "-";
                break;
        }

        // 胶囊短文案：适配项目内置货币符号设置 + 二级分类（无二级时回退一级分类）
        String currency = resolveCurrencySymbol(context);
        String amtStr = (Math.abs(amount - Math.rint(amount)) < 0.005)
                ? String.format(Locale.CHINA, "%.0f", amount)
                : String.format(Locale.CHINA, "%.2f", amount);
        String pillCat = !TextUtils.isEmpty(subCategory)
                ? subCategory.trim()
                : (category != null ? category.trim() : "");
        String shortPill = TextUtils.isEmpty(pillCat)
                ? (sign.trim() + currency + amtStr)
                : (sign.trim() + currency + amtStr + " " + pillCat);

        String catText = TextUtils.isEmpty(subCategory)
                ? (category == null ? "" : category)
                : (category + " · " + subCategory);
        String amountFull = sign + currency + String.format(Locale.CHINA, "%.2f", amount);
        String title = TextUtils.isEmpty(catText)
                ? amountFull
                : (amountFull + "  " + catText);

        // 展开正文保持极简：优先只显示备注（无备注时显示来源），不堆砌多余元素
        String detail = !TextUtils.isEmpty(remark)
                ? remark.trim()
                : (!TextUtils.isEmpty(sourceLabel) ? sourceLabel : "已自动入账");

        return postIslandNotification(
                context.getApplicationContext(),
                shortPill,
                boldText(title),
                detail,
                BRAND_BLUE,
                false,
                RESULT_AUTO_DISMISS_MS,
                null
        );
    }

    /** 立即收起当前超级岛通知 */
    public static void dismiss(Context context) {
        if (context == null) return;
        MAIN_HANDLER.post(() -> {
            if (sDismissRunnable != null) {
                MAIN_HANDLER.removeCallbacks(sDismissRunnable);
                sDismissRunnable = null;
            }
            try {
                NotificationManager nm = (NotificationManager) context.getApplicationContext()
                        .getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    nm.cancel(NOTIFICATION_ID);
                }
            } catch (Throwable ignored) {
            }
        });
    }

    private static boolean postIslandNotification(
            Context appCtx,
            String shortPill,
            CharSequence title,
            String detail,
            int accentColor,
            boolean inProgress,
            long autoDismissMs,
            Notification.Action quickAction
    ) {
        if (Build.VERSION.SDK_INT < 36) return false;
        try {
            NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return false;

            ensureChannel(nm);

            Intent openIntent = new Intent(appCtx, MainActivity.class);
            openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(
                    appCtx,
                    NOTIFICATION_ID,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );

            Bundle extras = new Bundle();
            extras.putBoolean("android.requestPromotedOngoing", true);

            Notification.Builder builder = new Notification.Builder(appCtx, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_island_wallet)
                    .setContentTitle(title)
                    .setContentText(detail)
                    // 注意：Color.TRANSPARENT (0x00000000) 等同于 Notification.COLOR_DEFAULT，会被系统替换成浅蓝底圆；
                    // 使用 0x01000000（1/255 透明黑）既避开 COLOR_DEFAULT 让圆底近乎全透明，又让系统按深色对比度把钱包保持为纯白色！
                    .setColor(0x01000000)
                    .setColorized(false)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setShowWhen(false)
                    .addExtras(extras)
                    .setShortCriticalText(shortPill)
                    .setContentIntent(pi);

            // 仅「进行中（如 AI 识别中）」附带动态进度条；「入账完成」保持极简两行卡片，不显示多余进度条
            if (inProgress) {
                Notification.ProgressStyle progressStyle = new Notification.ProgressStyle()
                        .setStyledByProgress(true)
                        .setProgressIndeterminate(true);
                builder.setStyle(progressStyle);
            }
            if (quickAction != null) {
                builder.addAction(quickAction);
            }

            Notification notification = builder.build();
            boolean promotable = notification.hasPromotableCharacteristics();
            Log.i(TAG, "postIslandNotification: pill=" + shortPill
                    + ", inProgress=" + inProgress
                    + ", promotable=" + promotable
                    + ", canPostPromoted=" + nm.canPostPromotedNotifications());

            nm.notify(NOTIFICATION_ID, notification);

            // 自动收起消散（防抖：新通知覆盖旧定时）
            MAIN_HANDLER.post(() -> {
                if (sDismissRunnable != null) {
                    MAIN_HANDLER.removeCallbacks(sDismissRunnable);
                }
                sDismissRunnable = () -> {
                    try {
                        nm.cancel(NOTIFICATION_ID);
                    } catch (Throwable ignored) {
                    }
                    sDismissRunnable = null;
                };
                MAIN_HANDLER.postDelayed(sDismissRunnable, autoDismissMs);
            });
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "postIslandNotification failed, fallback to toast", t);
            return false;
        }
    }

    /**
     * 生成并缓存「透明无背景 + 纯白色项目钱包」图标，显示在超级岛展开卡片右侧。
     */
    private static Icon getBrandWalletLargeIcon(Context appCtx) {
        Icon cached = sCachedBrandWalletIcon;
        if (cached != null) return cached;
        try {
            int size = 128;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            canvas.drawColor(Color.TRANSPARENT);

            Drawable wallet = ContextCompat.getDrawable(appCtx, R.drawable.ic_island_wallet);
            if (wallet != null) {
                Drawable mutated = wallet.mutate();
                mutated.setTint(Color.WHITE);
                int padH = Math.round(size * 0.16f);
                // 系统卡片底部留白略大于顶部，图标整体下移约 6% 达成视觉上下居中
                int padTop = Math.round(size * 0.22f);
                int padBottom = Math.round(size * 0.10f);
                mutated.setBounds(padH, padTop, size - padH, size - padBottom);
                mutated.draw(canvas);
            }
            Icon icon = Icon.createWithBitmap(bmp);
            sCachedBrandWalletIcon = icon;
            return icon;
        } catch (Throwable t) {
            Log.w(TAG, "createBrandWalletLargeIcon failed", t);
            return null;
        }
    }

    private static void ensureChannel(NotificationManager nm) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel existing = nm.getNotificationChannel(CHANNEL_ID);
        if (existing != null) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
        );
        ch.setDescription("在系统顶部实时胶囊/超级岛中展示记账进度与入账结果");
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.enableLights(false);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }
}
