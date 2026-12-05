package com.example.budgetapp.xposed;

import android.app.AndroidAppHelper;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.TextUtils;

import com.example.budgetapp.xiaoai.XiaoAiHookConfig;

import org.json.JSONObject;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * 超级小爱 (com.miui.voiceassist) Hook：
 * 1) Hook VoiceService.triggerMemoryWithScreenshot()：当三指上滑且用户开启「强制走 AI 记账」时，
 *    将默认 query "记一下" 改写为 "帮我把屏幕上的消费记一笔账"，保留原生动画与截屏并强制走记账意图。
 * 2) Hook InstructionAcceptJsModule.getPayload()：拦截 BILL 卡片 JSON，
 *    立即发兜底基础账单给 BudgetApp，并并行 bindService 拉起小米钱包抓取完整备注与二级分类，
 *    同时将卡片 deepLink 指向 BudgetApp（交互方式 A）。
 */
public final class VoiceAssistHook {
    private static final String TAG = "BudgetAppXposed[VA]";
    private static final String TARGET_JS_MODULE_CLASS =
            "com.xiaomi.voiceassistant.web.module.accept.InstructionAcceptJsModule";
    private static final Uri CONFIG_URI =
            Uri.parse("content://" + XiaoAiHookConfig.CONFIG_PROVIDER_AUTHORITY);
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private static final Map<String, Long> RECENT_BILLS = Collections.synchronizedMap(
            new LinkedHashMap<String, Long>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    return size() > 50;
                }
            });

    private VoiceAssistHook() {}

    public static void init(XC_LoadPackage.LoadPackageParam lpparam) {
        hookBillPayload(lpparam.classLoader);
    }

    private static void hookBillPayload(ClassLoader classLoader) {
        try {
            Class<?> targetCls = XposedHelpers.findClassIfExists(TARGET_JS_MODULE_CLASS, classLoader);
            if (targetCls == null) {
                XposedBridge.log(TAG + ": target class not found: " + TARGET_JS_MODULE_CLASS);
                return;
            }

            XposedBridge.hookAllMethods(targetCls, "getPayload", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Object res = param.getResult();
                        if (!(res instanceof String)) return;
                        String payload = (String) res;
                        if (!payload.contains("\"BILL\"") || !payload.contains("\"bill_data\"")) {
                            return;
                        }

                        Context ctx = AndroidAppHelper.currentApplication();
                        if (ctx == null) {
                            XposedBridge.log(TAG + ": currentApplication is null");
                            return;
                        }

                        // 若用户在设置页关闭了总开关，不修改 deepLink 也不转发
                        Bundle cfg = queryLiveConfig(ctx);
                        if (cfg != null && !cfg.getBoolean(XiaoAiHookConfig.CONFIG_KEY_ENABLED, false)) {
                            return;
                        }

                        JSONObject root = new JSONObject(payload);
                        if (!"BILL".equals(root.optString("param_type"))) {
                            return;
                        }
                        JSONObject paramObj = root.optJSONObject("param");
                        if (paramObj == null) return;
                        JSONObject billData = paramObj.optJSONObject("bill_data");
                        if (billData == null) return;

                        String billId = billData.optString("bill_id", "");
                        String title = billData.optString("title", "");
                        String subTitle = billData.optString("sub_title", "");
                        String appName = billData.optString("app_name", "");

                        if (TextUtils.isEmpty(billId) && TextUtils.isEmpty(title)) return;

                        // 将原生卡片的点击跳转改成 BudgetApp（交互方式 A）
                        String deepLink = "budgetapp://xiaoai/open?bill_id=" + billId;
                        billData.put("deepLink", deepLink);
                        param.setResult(root.toString());

                        // 防止同一张卡片多次 getPayload 重复分发
                        String dedupKey = !TextUtils.isEmpty(billId) ? billId : (title + "|" + subTitle);
                        long now = System.currentTimeMillis();
                        Long last = RECENT_BILLS.get(dedupKey);
                        if (last != null && (now - last) < 15_000L) {
                            return;
                        }
                        RECENT_BILLS.put(dedupKey, now);

                        XposedBridge.log(TAG + ": intercepted BILL billId=" + billId + " title=" + title);

                        // 1. 立即发送基础账单给 BudgetApp（毫秒级兜底）
                        Intent basicIntent = new Intent(XiaoAiHookConfig.ACTION_XIAOAI_BILL_BASIC);
                        basicIntent.setComponent(new ComponentName(
                                XiaoAiHookConfig.TARGET_BUDGET_PKG,
                                "com.example.budgetapp.xiaoai.XiaoAiBillReceiver"
                        ));
                        basicIntent.putExtra(XiaoAiHookConfig.EXTRA_BILL_ID, billId);
                        basicIntent.putExtra(XiaoAiHookConfig.EXTRA_TITLE, title);
                        basicIntent.putExtra(XiaoAiHookConfig.EXTRA_SUB_TITLE, subTitle);
                        basicIntent.putExtra(XiaoAiHookConfig.EXTRA_APP_NAME, appName);
                        basicIntent.putExtra(XiaoAiHookConfig.EXTRA_RAW_PAYLOAD, payload);
                        basicIntent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
                        ctx.sendBroadcast(basicIntent);

                        // 2. 立即并行拉起/通知小米钱包进程拉取完整备注与二级分类（携带 sub_title 解析出的消费时间锚点）
                        if (!TextUtils.isEmpty(billId)) {
                            long billTimeMs = parseSubTitleTime(subTitle);
                            Intent fetchIntent = new Intent(XiaoAiHookConfig.ACTION_WALLET_FETCH_BILL);
                            fetchIntent.setPackage(XiaoAiHookConfig.TARGET_WALLET_PKG);
                            fetchIntent.putExtra(XiaoAiHookConfig.EXTRA_BILL_ID, billId);
                            fetchIntent.putExtra(XiaoAiHookConfig.EXTRA_BILL_TIME, billTimeMs);
                            fetchIntent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
                            ctx.sendBroadcast(fetchIntent);

                            wakeWalletServiceDirectly(ctx, billId, billTimeMs);
                        }
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + ": error in getPayload hook: " + t);
                    }
                }
            });

            XposedBridge.log(TAG + ": hooked InstructionAcceptJsModule.getPayload successfully");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": init failed: " + t);
        }
    }

    private static Bundle queryLiveConfig(Context ctx) {
        try {
            return ctx.getContentResolver().call(
                    CONFIG_URI,
                    XiaoAiHookConfig.CONFIG_METHOD_GET,
                    null,
                    null
            );
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": queryLiveConfig failed: " + t.getMessage());
            return null;
        }
    }

    private static long parseSubTitleTime(String subTitle) {
        if (TextUtils.isEmpty(subTitle)) return 0L;
        String[] patterns = {"yyyy年M月d日 HH:mm", "yyyy-MM-dd HH:mm", "yyyy/MM/dd HH:mm"};
        for (String p : patterns) {
            try {
                java.util.Date d = new java.text.SimpleDateFormat(p, java.util.Locale.CHINA).parse(subTitle.trim());
                if (d != null) return d.getTime();
            } catch (Throwable ignored) {}
        }
        return 0L;
    }

    /**
     * 直接从超级小爱进程并行 bindService 拉起小米钱包，省掉等 BudgetApp 冷启动的 ~1s 串行延迟
     */
    private static void wakeWalletServiceDirectly(Context ctx, String billId, long billTimeMs) {
        MAIN_HANDLER.post(() -> {
            try {
                Intent bindIntent = new Intent();
                bindIntent.setComponent(new ComponentName(
                        XiaoAiHookConfig.TARGET_WALLET_PKG,
                        "com.mipay.counter.MipayService"
                ));
                bindIntent.putExtra(XiaoAiHookConfig.EXTRA_BILL_ID, billId);
                bindIntent.putExtra(XiaoAiHookConfig.EXTRA_BILL_TIME, billTimeMs);

                final ServiceConnection conn = new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {}

                    @Override
                    public void onServiceDisconnected(ComponentName name) {}
                };

                boolean bound = ctx.bindService(bindIntent, conn, Context.BIND_AUTO_CREATE);
                if (bound) {
                    MAIN_HANDLER.postDelayed(() -> {
                        try {
                            ctx.unbindService(conn);
                        } catch (Throwable ignored) {}
                    }, 5000L);
                }
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": wakeWalletServiceDirectly failed: " + t);
            }
        });
    }
}
