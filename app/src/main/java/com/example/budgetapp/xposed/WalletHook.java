package com.example.budgetapp.xposed;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.text.TextUtils;

import com.example.budgetapp.xiaoai.XiaoAiHookConfig;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * 小米钱包 (com.mipay.wallet) Hook：
 * 1) 优先直接获取钱包全局已鉴权 OkHttpClient 单例（h8.r.f().g()，内置 XiaomiAccountCookieJar 与 X-Mifi-Key 签名拦截器）
 * 2) 同时通过 OkHttpClient.newCall(Request) + Request.toString() 作为跨版本动态捕获兜底
 * 收到 bill_id 信号后在后台静默请求 account/v1/detail/pageQuery，
 * 提取包含准确 note 备注与二级分类的完整账单并转发给 BudgetApp。
 */
public final class WalletHook {
    private static final String TAG = "BudgetAppXposed[Wallet]";
    private static final String PAGE_QUERY_BASE =
            "https://api.jr.airstarfinance.net/account/v1/detail/pageQuery?categoryHierarchy=2&pageSize=15&maxTime=";
    private static final String KNOWN_CLIENT_HOLDER = "h8.r";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean RECEIVER_REGISTERED = new AtomicBoolean(false);
    private static volatile Object sAuthedOkHttpClient = null;
    private static final java.util.Map<String, Long> RECENT_FETCHES = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<String, Long>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Long> eldest) {
                    return size() > 30;
                }
            });

    private WalletHook() {}

    public static void init(XC_LoadPackage.LoadPackageParam lpparam) {
        hookOkHttpClientCapture(lpparam.classLoader);
        hookMipayServiceOnBind(lpparam.classLoader);
        try {
            XposedHelpers.findAndHookMethod(
                    Application.class,
                    "onCreate",
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Application app = (Application) param.thisObject;
                            if (app == null) return;
                            registerFetchReceiver(app, lpparam.classLoader);
                        }
                    }
            );
            XposedBridge.log(TAG + ": hooked Application.onCreate");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": init failed: " + t);
        }
    }

    /**
     * Hook 导出的 MipayService.onBind(Intent)：
     * 当小米钱包不在后台运行时，BudgetApp 通过 bindService 静默拉起钱包并携带 bill_id，
     * 一步到位触发后台拉取，彻底解决钱包被杀后台收不到动态广播的问题。
     */
    private static void hookMipayServiceOnBind(ClassLoader classLoader) {
        try {
            Class<?> serviceCls = XposedHelpers.findClassIfExists("com.mipay.counter.MipayService", classLoader);
            if (serviceCls == null) {
                XposedBridge.log(TAG + ": MipayService class not found");
                return;
            }
            XposedHelpers.findAndHookMethod(serviceCls, "onBind", Intent.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Intent intent = (Intent) param.args[0];
                        if (intent == null) return;
                        String billId = intent.getStringExtra(XiaoAiHookConfig.EXTRA_BILL_ID);
                        long billTimeMs = intent.getLongExtra(XiaoAiHookConfig.EXTRA_BILL_TIME, 0L);
                        if (TextUtils.isEmpty(billId)) return;
                        Context ctx = ((android.app.Service) param.thisObject).getApplicationContext();
                        XposedBridge.log(TAG + ": MipayService.onBind woke wallet for billId=" + billId + " time=" + billTimeMs);
                        EXECUTOR.execute(() -> fetchAndForwardBill(ctx, classLoader, billId, billTimeMs));
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + ": MipayService.onBind hook error: " + t);
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked MipayService.onBind successfully");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": failed to hook MipayService.onBind: " + t);
        }
    }

    /**
     * 跨版本兜底：通过 Request.toString() 捕获访问 api.jr.airstarfinance.net 的 OkHttpClient 实例
     */
    private static void hookOkHttpClientCapture(ClassLoader classLoader) {
        try {
            Class<?> okHttpClientCls = XposedHelpers.findClassIfExists("okhttp3.OkHttpClient", classLoader);
            if (okHttpClientCls == null) {
                XposedBridge.log(TAG + ": okhttp3.OkHttpClient not found");
                return;
            }
            XposedBridge.hookAllMethods(okHttpClientCls, "newCall", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (param.thisObject == null || param.args == null || param.args.length == 0 || param.args[0] == null) {
                            return;
                        }
                        String reqStr = param.args[0].toString();
                        if (reqStr != null && reqStr.contains("api.jr.airstarfinance.net")) {
                            if (sAuthedOkHttpClient != param.thisObject) {
                                sAuthedOkHttpClient = param.thisObject;
                                XposedBridge.log(TAG + ": captured authenticated OkHttpClient via newCall");
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            });
            XposedBridge.log(TAG + ": hooked OkHttpClient.newCall successfully");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": failed to hook OkHttpClient.newCall: " + t);
        }
    }

    private static void registerFetchReceiver(Context appContext, ClassLoader classLoader) {
        if (!RECEIVER_REGISTERED.compareAndSet(false, true)) return;

        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null || !XiaoAiHookConfig.ACTION_WALLET_FETCH_BILL.equals(intent.getAction())) {
                    return;
                }
                final String billId = intent.getStringExtra(XiaoAiHookConfig.EXTRA_BILL_ID);
                final long billTimeMs = intent.getLongExtra(XiaoAiHookConfig.EXTRA_BILL_TIME, 0L);
                if (TextUtils.isEmpty(billId)) return;

                XposedBridge.log(TAG + ": received fetch request for billId=" + billId + " time=" + billTimeMs);
                EXECUTOR.execute(() -> fetchAndForwardBill(appContext, classLoader, billId, billTimeMs));
            }
        };

        IntentFilter filter = new IntentFilter(XiaoAiHookConfig.ACTION_WALLET_FETCH_BILL);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                appContext.registerReceiver(receiver, filter);
            }
            XposedBridge.log(TAG + ": registered wallet fetch receiver successfully");
        } catch (Throwable t) {
            RECEIVER_REGISTERED.set(false);
            XposedBridge.log(TAG + ": failed to register fetch receiver: " + t);
        }
    }

    private static void fetchAndForwardBill(Context appContext, ClassLoader classLoader, String billId, long billTimeMs) {
        long now = System.currentTimeMillis();
        Long last = RECENT_FETCHES.get(billId);
        if (last != null && (now - last) < 15_000L) {
            return;
        }
        RECENT_FETCHES.put(billId, now);

        // 若携带了历史消费时间锚点，优先查 maxTime = billTimeMs + 3分钟（可精准命中任意历史订单），
        // 再兜底查 maxTime = 0（最新记录）
        long anchoredMaxTime = (billTimeMs > 0) ? (billTimeMs + 180_000L) : 0L;

        for (int attempt = 1; attempt <= 4; attempt++) {
            try {
                // 奇数次优先锚定时间点，偶数次（或无锚点）查最新列表
                long queryMaxTime = (anchoredMaxTime > 0 && (attempt % 2 == 1)) ? anchoredMaxTime : 0L;
                String body = requestPageQueryJson(classLoader, queryMaxTime);
                if (!TextUtils.isEmpty(body)) {
                    JSONObject detail = findDetailById(body, billId);
                    if (detail != null) {
                        XposedBridge.log(TAG + ": found full bill detail on attempt " + attempt
                                + " (maxTime=" + queryMaxTime + ") billId=" + billId
                                + " note=" + detail.optString("note")
                                + " cat=" + detail.optString("categoryName"));
                        sendDetailToBudgetApp(appContext, billId, detail.toString());
                        return;
                    } else {
                        XposedBridge.log(TAG + ": attempt " + attempt + " (maxTime=" + queryMaxTime
                                + ") got response len=" + body.length()
                                + " but billId=" + billId + " not present yet");
                    }
                }
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": fetch attempt " + attempt + " failed: " + t);
            }

            if (attempt < 4) {
                try {
                    Thread.sleep(350L);
                } catch (InterruptedException ignored) {
                    return;
                }
            }
        }
        XposedBridge.log(TAG + ": billId=" + billId + " not found in pageQuery after retries");
    }

    private static Object resolveAuthedOkHttpClient(ClassLoader classLoader) {
        if (sAuthedOkHttpClient != null) {
            return sAuthedOkHttpClient;
        }
        try {
            Class<?> holderCls = XposedHelpers.findClassIfExists(KNOWN_CLIENT_HOLDER, classLoader);
            Class<?> okHttpCls = XposedHelpers.findClassIfExists("okhttp3.OkHttpClient", classLoader);
            if (holderCls != null && okHttpCls != null) {
                Object holderInstance = null;
                for (Method m : holderCls.getDeclaredMethods()) {
                    if (Modifier.isStatic(m.getModifiers())
                            && m.getParameterCount() == 0
                            && holderCls.isAssignableFrom(m.getReturnType())) {
                        m.setAccessible(true);
                        holderInstance = m.invoke(null);
                        if (holderInstance != null) break;
                    }
                }
                if (holderInstance != null) {
                    for (Method m : holderCls.getDeclaredMethods()) {
                        if (!Modifier.isStatic(m.getModifiers())
                                && m.getParameterCount() == 0
                                && okHttpCls.isAssignableFrom(m.getReturnType())) {
                            m.setAccessible(true);
                            Object client = m.invoke(holderInstance);
                            if (client != null) {
                                sAuthedOkHttpClient = client;
                                XposedBridge.log(TAG + ": resolved authenticated OkHttpClient from " + KNOWN_CLIENT_HOLDER);
                                return client;
                            }
                        }
                    }
                    for (Field f : holderCls.getDeclaredFields()) {
                        if (okHttpCls.isAssignableFrom(f.getType())) {
                            f.setAccessible(true);
                            Object client = f.get(holderInstance);
                            if (client != null) {
                                sAuthedOkHttpClient = client;
                                XposedBridge.log(TAG + ": resolved authenticated OkHttpClient field from " + KNOWN_CLIENT_HOLDER);
                                return client;
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": resolveAuthedOkHttpClient from holder failed: " + t);
        }
        return null;
    }

    private static String requestPageQueryJson(ClassLoader classLoader, long maxTime) throws Exception {
        Object okHttpClient = resolveAuthedOkHttpClient(classLoader);
        if (okHttpClient == null) {
            throw new IllegalStateException("Authenticated OkHttpClient not ready yet");
        }

        Class<?> reqBuilderCls = XposedHelpers.findClass("okhttp3.Request$Builder", classLoader);
        Object builder = reqBuilderCls.newInstance();
        XposedHelpers.callMethod(builder, "url", PAGE_QUERY_BASE + maxTime);
        Object request = XposedHelpers.callMethod(builder, "build");

        Object call = XposedHelpers.callMethod(okHttpClient, "newCall", request);
        Object response = XposedHelpers.callMethod(call, "execute");
        if (response == null) return null;

        try {
            Object bodyObj = XposedHelpers.callMethod(response, "body");
            if (bodyObj == null) return null;
            Object bodyStr = XposedHelpers.callMethod(bodyObj, "string");
            return bodyStr instanceof String ? (String) bodyStr : null;
        } finally {
            try {
                Method closeMethod = response.getClass().getMethod("close");
                closeMethod.invoke(response);
            } catch (Throwable ignored) {}
        }
    }

    private static JSONObject findDetailById(String responseBody, String targetBillId) {
        try {
            JSONObject root = new JSONObject(responseBody);
            JSONObject value = root.optJSONObject("value");
            if (value == null) return null;
            JSONArray dayList = value.optJSONArray("list");
            if (dayList == null) return null;

            for (int i = 0; i < dayList.length(); i++) {
                JSONObject day = dayList.optJSONObject(i);
                if (day == null) continue;
                JSONArray details = day.optJSONArray("details");
                if (details == null) continue;
                for (int j = 0; j < details.length(); j++) {
                    JSONObject detail = details.optJSONObject(j);
                    if (detail == null) continue;
                    String idStr = detail.optString("id", "");
                    if (targetBillId.equals(idStr)) {
                        return detail;
                    }
                }
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": parse pageQuery json error: " + t + " snippet="
                    + (responseBody.length() > 120 ? responseBody.substring(0, 120) : responseBody));
        }
        return null;
    }

    private static void sendDetailToBudgetApp(Context context, String billId, String detailJson) {
        Intent intent = new Intent(XiaoAiHookConfig.ACTION_XIAOAI_BILL_DETAIL);
        intent.setComponent(new ComponentName(
                XiaoAiHookConfig.TARGET_BUDGET_PKG,
                "com.example.budgetapp.xiaoai.XiaoAiBillReceiver"
        ));
        intent.putExtra(XiaoAiHookConfig.EXTRA_BILL_ID, billId);
        intent.putExtra(XiaoAiHookConfig.EXTRA_DETAIL_JSON, detailJson);
        intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
        context.sendBroadcast(intent);
    }
}
