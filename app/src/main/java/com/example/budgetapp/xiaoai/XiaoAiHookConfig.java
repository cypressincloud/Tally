package com.example.budgetapp.xiaoai;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * 澎湃 OS 4 小爱 AI 记账劫持配置与状态检测
 */
public final class XiaoAiHookConfig {
    private static final String PREF_NAME = "xiaoai_hook_prefs";
    private static final String KEY_ENABLED = "xiaoai_hijack_enabled";
    private static final String KEY_FORCE_BOOKKEEPING = "xiaoai_force_bookkeeping";

    // 跨进程只读配置 Provider（仅暴露开关状态，实现开关即时生效）
    public static final String CONFIG_PROVIDER_AUTHORITY = "com.example.budgetapp.xiaoai.config";
    public static final String CONFIG_METHOD_GET = "getConfig";
    public static final String CONFIG_KEY_ENABLED = "enabled";
    public static final String CONFIG_KEY_FORCE_BOOKKEEPING = "force_bookkeeping";

    // 跨进程广播 Action
    public static final String ACTION_XIAOAI_BILL_BASIC = "com.example.budgetapp.ACTION_XIAOAI_BILL_BASIC";
    public static final String ACTION_XIAOAI_BILL_DETAIL = "com.example.budgetapp.ACTION_XIAOAI_BILL_DETAIL";
    public static final String ACTION_WALLET_FETCH_BILL = "com.example.budgetapp.ACTION_WALLET_FETCH_BILL";

    // 广播 Extra Key
    public static final String EXTRA_BILL_ID = "bill_id";
    public static final String EXTRA_BILL_TIME = "bill_time";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_SUB_TITLE = "sub_title";
    public static final String EXTRA_APP_NAME = "app_name";
    public static final String EXTRA_DETAIL_JSON = "detail_json";
    public static final String EXTRA_RAW_PAYLOAD = "raw_payload";

    public static final String TARGET_BUDGET_PKG = "com.example.budgetapp";
    public static final String TARGET_VOICEASSIST_PKG = "com.miui.voiceassist";
    public static final String TARGET_WALLET_PKG = "com.mipay.wallet";

    private XiaoAiHookConfig() {}

    public static boolean isEnabled(Context context) {
        if (context == null) return false;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, enabled)
                .apply();
    }

    public static boolean isForceBookkeeping(Context context) {
        if (context == null) return false;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_FORCE_BOOKKEEPING, false);
    }

    public static void setForceBookkeeping(Context context, boolean force) {
        if (context == null) return;
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_FORCE_BOOKKEEPING, force)
                .apply();
    }

    /**
     * LSPosed 模块激活检测探针：
     * 默认返回 false；在 LSPosed 勾选本应用后，XposedEntry 会 Hook 此方法返回 true。
     */
    public static boolean isModuleActive() {
        return false;
    }

    /**
     * 读取系统属性 ro.mi.os.version.name（例如 OS4.0）
     */
    public static String getHyperOsVersion() {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Object val = sp.getMethod("get", String.class, String.class)
                    .invoke(null, "ro.mi.os.version.name", "");
            return val != null ? val.toString().trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static boolean isXiaomiHyperOs4() {
        String manufacturer = Build.MANUFACTURER != null ? Build.MANUFACTURER.toLowerCase() : "";
        String brand = Build.BRAND != null ? Build.BRAND.toLowerCase() : "";
        boolean isXiaomi = manufacturer.contains("xiaomi") || brand.contains("xiaomi") || brand.contains("redmi");
        if (!isXiaomi) return false;
        String osVer = getHyperOsVersion().toUpperCase();
        return osVer.startsWith("OS4");
    }

    /**
     * 在后台线程检测当前环境是否具备 Root 权限（su）
     */
    public static boolean checkRootSync() {
        Process process = null;
        try {
            process = Runtime.getRuntime().exec(new String[]{"su", "-c", "id"});
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line = reader.readLine();
                int exit = process.waitFor();
                return exit == 0 && line != null && line.contains("uid=0");
            }
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (process != null) {
                try {
                    process.destroy();
                } catch (Throwable ignored) {}
            }
        }
    }
}
