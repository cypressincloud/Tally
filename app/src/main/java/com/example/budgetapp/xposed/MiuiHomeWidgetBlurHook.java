package com.example.budgetapp.xposed;

import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.RemoteViews;

import com.example.budgetapp.xiaoai.XiaoAiHookConfig;

import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * 方案 C：小米桌面 (com.miui.home) 原生实时硬件毛玻璃 Hook。
 *
 * 仅对 com.example.budgetapp 的桌面小组件生效：
 * - 在 AppWidgetHostView.updateAppWidget / onAttachedToWindow 后检测组件包名；
 * - 尝试调用澎湃 OS View 原生硬件模糊接口（setMiBackgroundBlurMode + setMiBackgroundBlurRadius）；
 * - 仅在原生模糊成功启用后，才隐藏方案 A 的静态模糊底图并切换为通透玻璃边框层；
 * - 若未开启 LSPosed / 未勾选系统桌面 / 系统版本不支持该接口，则无感保留方案 A 兜底。
 */
public final class MiuiHomeWidgetBlurHook {
    private static final String TAG = "BudgetAppXposed[HomeBlur]";
    public static final String TARGET_MIUI_HOME_PKG = "com.miui.home";

    private static volatile boolean loggedBlurSupport = false;
    private static volatile Method methodSetBlurMode = null;
    private static volatile Method methodSetBlurRadius = null;
    private static volatile Method methodSetBlurCornerRadiusFloat = null;
    private static volatile boolean methodsResolved = false;

    private MiuiHomeWidgetBlurHook() {}

    public static void init(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            XposedHelpers.findAndHookMethod(
                    AppWidgetHostView.class,
                    "updateAppWidget",
                    RemoteViews.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            applyIfBudgetWidget((AppWidgetHostView) param.thisObject);
                        }
                    }
            );

            XposedHelpers.findAndHookMethod(
                    AppWidgetHostView.class,
                    "onAttachedToWindow",
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            applyIfBudgetWidget((AppWidgetHostView) param.thisObject);
                        }
                    }
            );

            XposedBridge.log(TAG + ": hooked AppWidgetHostView in com.miui.home successfully");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": init failed: " + t);
        }
    }

    private static void applyIfBudgetWidget(final AppWidgetHostView hostView) {
        if (hostView == null) return;
        try {
            AppWidgetProviderInfo info = hostView.getAppWidgetInfo();
            if (info == null || info.provider == null) return;
            if (!XiaoAiHookConfig.TARGET_BUDGET_PKG.equals(info.provider.getPackageName())) {
                return;
            }
            // post 到下一帧，确保 RemoteViews 树已完成 attach 与测量
            hostView.post(() -> applyNativeBlurInternal(hostView));
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": applyIfBudgetWidget error: " + t);
        }
    }

    private static void applyNativeBlurInternal(AppWidgetHostView hostView) {
        try {
            if (hostView.getChildCount() <= 0) return;
            View root = hostView.getChildAt(0);
            if (root == null) return;
            View cardBox = findViewByResourceEntryName(root, "widget_card_box");
            View blurTarget = cardBox != null ? cardBox : root;

            resolveBlurMethodsOnce();
            if (methodSetBlurMode == null || methodSetBlurRadius == null) {
                return;
            }

            Context ctx = hostView.getContext();
            float density = ctx.getResources().getDisplayMetrics().density;
            final float cornerRadiusPx = 26f * density;
            int blurRadiusPx = Math.round(34f * density);

            // 先尝试在 cardBox 上开启小米原生实时背景模糊
            boolean blurOk = enableMiuiNativeBlur(blurTarget, blurRadiusPx, cornerRadiusPx);
            if (!blurOk) {
                return;
            }

            // 原生模糊确认开启成功后，再隐藏方案 A 的静态模糊底图，并替换为轻透玻璃罩 + 镜面高光边
            View blurBgImg = findViewByResourceEntryName(blurTarget, "iv_widget_blur_bg");
            if (blurBgImg != null) {
                blurBgImg.setVisibility(View.GONE);
            }

            boolean isDark = (ctx.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

            GradientDrawable glassOverlay = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    isDark
                            ? new int[]{0x40181E2C, 0x2C101520}
                            : new int[]{0x42FFFFFF, 0x28EEF4FF}
            );
            glassOverlay.setCornerRadius(cornerRadiusPx);
            glassOverlay.setStroke(
                    Math.max(1, Math.round(1f * density)),
                    isDark ? 0x45FFFFFF : 0xB0FFFFFF
            );

            View contentLayout = findViewByResourceEntryName(blurTarget, "layout_widget_content");
            if (contentLayout != null) {
                contentLayout.setBackground(glassOverlay);
            } else {
                blurTarget.setBackground(glassOverlay);
            }

            // 统一 26dp 圆角裁剪，与小米桌面文件夹完全一致
            blurTarget.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerRadiusPx);
                }
            });
            blurTarget.setClipToOutline(true);
            blurTarget.invalidate();
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": applyNativeBlurInternal error: " + t);
        }
    }

    private static boolean enableMiuiNativeBlur(View target, int blurRadiusPx, float cornerRadiusPx) {
        try {
            // 1 = MI_BACKGROUND_BLUR_MODE_NORMAL（实时背景高斯模糊）
            methodSetBlurMode.invoke(target, 1);
            methodSetBlurRadius.invoke(target, blurRadiusPx);
            if (methodSetBlurCornerRadiusFloat != null) {
                try {
                    methodSetBlurCornerRadiusFloat.invoke(target, cornerRadiusPx);
                } catch (Throwable ignored) {}
            }
            if (!loggedBlurSupport) {
                loggedBlurSupport = true;
                XposedBridge.log(TAG + ": enabled HyperOS native real-time blur (radius=" + blurRadiusPx + "px)");
            }
            return true;
        } catch (Throwable t) {
            if (!loggedBlurSupport) {
                loggedBlurSupport = true;
                XposedBridge.log(TAG + ": native blur invocation failed, falling back to Plan A: " + t);
            }
            return false;
        }
    }

    private static synchronized void resolveBlurMethodsOnce() {
        if (methodsResolved) return;
        methodsResolved = true;
        try {
            methodSetBlurMode = View.class.getMethod("setMiBackgroundBlurMode", int.class);
        } catch (Throwable ignored) {
            try {
                methodSetBlurMode = View.class.getMethod("setMiViewBlurMode", int.class);
            } catch (Throwable ignored2) {}
        }
        try {
            methodSetBlurRadius = View.class.getMethod("setMiBackgroundBlurRadius", int.class);
        } catch (Throwable ignored) {}
        try {
            methodSetBlurCornerRadiusFloat = View.class.getMethod("setMiBackgroundBlurCornerRadius", float.class);
        } catch (Throwable ignored) {}

        if (methodSetBlurMode == null || methodSetBlurRadius == null) {
            XposedBridge.log(TAG + ": HyperOS View blur methods unavailable on this ROM, keeping Plan A fallback");
        }
    }

    private static View findViewByResourceEntryName(View root, String entryName) {
        if (root == null || entryName == null) return null;
        int id = root.getId();
        if (id != View.NO_ID) {
            try {
                if (entryName.equals(root.getResources().getResourceEntryName(id))) {
                    return root;
                }
            } catch (Throwable ignored) {}
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View found = findViewByResourceEntryName(vg.getChildAt(i), entryName);
                if (found != null) return found;
            }
        }
        return null;
    }
}
