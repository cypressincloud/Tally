package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 汇率管理器：
 * - 在线模式优先拉取 exchangerate-api.com 实时汇率并本地缓存 24 小时；
 * - 离线 / 纯本地模式 / 缓存未就绪时自动回退至内置常用币种参考汇率表，确保跨币种扣款与汇总永不静默 1:1 失真。
 */
public class ExchangeRateManager {
    private static final String TAG = "ExchangeRateManager";
    private static final String PREFS_NAME = "exchange_rate_prefs";
    private static final String KEY_RATES = "rates_json";
    private static final String KEY_LAST_UPDATE = "last_update_time";
    private static final String KEY_BASE_CURRENCY = "base_currency";

    // 使用免费API: https://api.exchangerate-api.com/v4/latest/{base}
    private static final String API_URL_TEMPLATE = "https://api.exchangerate-api.com/v4/latest/%s";

    // 缓存有效期：24小时
    private static final long CACHE_VALIDITY_MS = 24 * 60 * 60 * 1000L;

    // 后台静默刷新防抖（5 分钟内不重复触发）
    private static volatile long lastBgRefreshTriggerMs = 0L;

    /**
     * 内置离线参考汇率（以 1 CNY 为基准），覆盖应用内全部 49 种货币，
     * 供断网 / 纯本地模式 / 首次无缓存时兜底换算，确保永不静默 1:1 失真。
     */
    private static final Map<String, Double> FALLBACK_RATES_FROM_CNY;
    static {
        Map<String, Double> m = new HashMap<>();
        m.put("CNY", 1.0);
        m.put("USD", 0.138);    // 1 USD ≈ 7.25 CNY
        m.put("EUR", 0.128);    // 1 EUR ≈ 7.81 CNY
        m.put("GBP", 0.109);    // 1 GBP ≈ 9.17 CNY
        m.put("HKD", 1.075);    // 1 HKD ≈ 0.93 CNY
        m.put("MOP", 1.108);    // 1 MOP ≈ 0.90 CNY
        m.put("TWD", 4.45);     // 1 TWD ≈ 0.225 CNY
        m.put("JPY", 21.20);    // 100 JPY ≈ 4.72 CNY
        m.put("KRW", 192.0);    // 1000 KRW ≈ 5.21 CNY
        m.put("CAD", 0.193);    // 1 CAD ≈ 5.18 CNY
        m.put("AUD", 0.212);    // 1 AUD ≈ 4.72 CNY
        m.put("SGD", 0.185);    // 1 SGD ≈ 5.41 CNY
        m.put("NZD", 0.233);    // 1 NZD ≈ 4.29 CNY
        m.put("INR", 11.70);    // 100 INR ≈ 8.55 CNY
        m.put("RUB", 13.50);    // 100 RUB ≈ 7.41 CNY
        m.put("THB", 4.75);     // 1 THB ≈ 0.21 CNY
        m.put("VND", 3520.0);   // 10000 VND ≈ 2.84 CNY
        m.put("PHP", 8.05);     // 100 PHP ≈ 12.42 CNY
        m.put("BRL", 0.81);     // 1 BRL ≈ 1.23 CNY
        m.put("IDR", 2200.0);   // 10000 IDR ≈ 4.55 CNY
        m.put("MYR", 0.615);    // 1 MYR ≈ 1.63 CNY
        m.put("CHF", 0.122);    // 1 CHF ≈ 8.20 CNY
        m.put("TRY", 4.85);     // 1 TRY ≈ 0.206 CNY
        m.put("ILS", 0.505);    // 1 ILS ≈ 1.98 CNY
        m.put("SEK", 1.48);     // 1 SEK ≈ 0.676 CNY
        m.put("NOK", 1.52);     // 1 NOK ≈ 0.658 CNY
        m.put("DKK", 0.955);    // 1 DKK ≈ 1.05 CNY
        m.put("PLN", 0.555);    // 1 PLN ≈ 1.80 CNY
        m.put("CZK", 3.25);     // 1 CZK ≈ 0.308 CNY
        m.put("HUF", 52.5);     // 100 HUF ≈ 1.90 CNY
        m.put("RON", 0.635);    // 1 RON ≈ 1.57 CNY
        m.put("BGN", 0.250);    // 1 BGN ≈ 4.00 CNY
        m.put("RSD", 15.0);     // 100 RSD ≈ 6.67 CNY
        m.put("ISK", 19.2);     // 100 ISK ≈ 5.21 CNY
        m.put("BYN", 0.45);     // 1 BYN ≈ 2.22 CNY
        m.put("UAH", 5.75);     // 100 UAH ≈ 17.39 CNY
        m.put("MDL", 2.52);     // 1 MDL ≈ 0.397 CNY
        m.put("ALL", 12.7);     // 100 ALL ≈ 7.87 CNY
        m.put("BAM", 0.250);    // 1 BAM ≈ 4.00 CNY
        m.put("MKD", 7.88);     // 100 MKD ≈ 12.69 CNY
        m.put("GEL", 0.38);     // 1 GEL ≈ 2.63 CNY
        m.put("AMD", 54.0);     // 100 AMD ≈ 1.85 CNY
        m.put("AZN", 0.235);    // 1 AZN ≈ 4.26 CNY
        m.put("KWD", 0.0425);   // 1 KWD ≈ 23.53 CNY
        m.put("SAR", 0.518);    // 1 SAR ≈ 1.93 CNY
        m.put("AED", 0.507);    // 1 AED ≈ 1.97 CNY
        m.put("ZAR", 2.52);     // 1 ZAR ≈ 0.397 CNY
        m.put("NGN", 215.0);    // 1000 NGN ≈ 4.65 CNY
        m.put("EGP", 6.90);     // 1 EGP ≈ 0.145 CNY
        FALLBACK_RATES_FROM_CNY = Collections.unmodifiableMap(m);
    }

    private final Context context;
    private final SharedPreferences prefs;

    public ExchangeRateManager(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /**
     * 将货币符号或代码规范化为 ISO 3 位货币代码（默认 CNY），覆盖全部内置货币符号与常见别名。
     */
    public static String symbolToCurrencyCode(String symbolOrCode) {
        if (symbolOrCode == null) return "CNY";
        String s = symbolOrCode.trim();
        if (s.isEmpty()) return "CNY";
        switch (s) {
            case "¥":
            case "￥":
            case "RMB":
            case "CN¥":
            case "CNY":
                return "CNY";
            case "$":
            case "US$":
            case "USD":
                return "USD";
            case "€":
            case "EUR":
                return "EUR";
            case "£":
            case "GBP":
                return "GBP";
            case "JP¥":
            case "JPY":
            case "円":
                return "JPY";
            case "HK$":
            case "HKD":
                return "HKD";
            case "MOP$":
            case "MOP":
                return "MOP";
            case "NT$":
            case "TW$":
            case "TWD":
                return "TWD";
            case "₩":
            case "KRW":
                return "KRW";
            case "A$":
            case "AU$":
            case "AUD":
                return "AUD";
            case "C$":
            case "CA$":
            case "CAD":
                return "CAD";
            case "S$":
            case "SG$":
            case "SGD":
                return "SGD";
            case "NZ$":
            case "NZD":
                return "NZD";
            case "₹":
            case "INR":
                return "INR";
            case "₽":
            case "RUB":
                return "RUB";
            case "฿":
            case "THB":
                return "THB";
            case "₫":
            case "VND":
                return "VND";
            case "₱":
            case "PHP":
                return "PHP";
            case "R$":
            case "BRL":
                return "BRL";
            case "Rp":
            case "IDR":
                return "IDR";
            case "RM":
            case "MYR":
                return "MYR";
            case "CHF":
            case "Fr":
                return "CHF";
            case "₺":
            case "TRY":
                return "TRY";
            case "₪":
            case "ILS":
                return "ILS";
            case "kr":
                return "SEK";
            case "zł":
            case "PLN":
                return "PLN";
            case "Kč":
            case "CZK":
                return "CZK";
            case "Ft":
            case "HUF":
                return "HUF";
            case "lei":
            case "RON":
                return "RON";
            case "лв":
            case "BGN":
                return "BGN";
            case "₴":
            case "UAH":
                return "UAH";
            case "L":
            case "MDL":
                return "MDL";
            case "Lek":
            case "ALL":
                return "ALL";
            case "KM":
            case "BAM":
                return "BAM";
            case "den":
            case "MKD":
                return "MKD";
            case "₾":
            case "GEL":
                return "GEL";
            case "֏":
            case "AMD":
                return "AMD";
            case "₼":
            case "AZN":
                return "AZN";
            case "KD":
            case "KWD":
                return "KWD";
            case "SR":
            case "SAR":
                return "SAR";
            case "DH":
            case "AED":
                return "AED";
            case "R":
            case "ZAR":
                return "ZAR";
            case "₦":
            case "NGN":
                return "NGN";
            case "E£":
            case "EGP":
                return "EGP";
            default:
                String upper = s.toUpperCase(Locale.ROOT);
                if (upper.length() == 3 && FALLBACK_RATES_FROM_CNY.containsKey(upper)) {
                    return upper;
                }
                // 兜底查询 CurrencyUtils 映射表
                String mapped = CurrencyUtils.symbolToCode(s);
                if (!"CNY".equals(mapped)) {
                    return mapped;
                }
                return upper;
        }
    }

    /**
     * 友好格式化汇率数值，避免越南盾/印尼盾等极小汇率（如 0.000284）被 %.4f 截断显示不精确。
     */
    public static String formatRate(double rate) {
        if (rate >= 100.0) {
            return String.format(Locale.US, "%.2f", rate);
        } else if (rate >= 0.01) {
            return String.format(Locale.US, "%.4f", rate);
        } else {
            return String.format(Locale.US, "%.6f", rate);
        }
    }

    /**
     * 判断两个货币符号/代码是否表示同一种货币。
     */
    public static boolean isSameCurrency(String symA, String symB) {
        return symbolToCurrencyCode(symA).equals(symbolToCurrencyCode(symB));
    }

    /**
     * 纯离线内置参考汇率换算（不访问 Context/网络，可用于单元测试与离线兜底）。
     */
    public static double getFallbackRate(String fromSymbolOrCode, String toSymbolOrCode) {
        String fromCode = symbolToCurrencyCode(fromSymbolOrCode);
        String toCode = symbolToCurrencyCode(toSymbolOrCode);
        if (fromCode.equals(toCode)) return 1.0;
        Double rFrom = FALLBACK_RATES_FROM_CNY.get(fromCode);
        Double rTo = FALLBACK_RATES_FROM_CNY.get(toCode);
        if (rFrom != null && rTo != null && rFrom > 0.0) {
            return rTo / rFrom;
        }
        return 1.0;
    }

    /**
     * 同步获取当前有效汇率（优先本地已缓存的实时汇率，缓存不存在时回退内置参考汇率；
     * 若未开启纯本地模式且缓存已过期，会在后台静默刷新一次缓存）。
     */
    public static double getEffectiveRateSync(Context context, String fromSymbolOrCode, String toSymbolOrCode) {
        String fromCode = symbolToCurrencyCode(fromSymbolOrCode);
        String toCode = symbolToCurrencyCode(toSymbolOrCode);
        if (fromCode.equals(toCode)) return 1.0;

        if (context != null) {
            Context appCtx = context.getApplicationContext();
            SharedPreferences sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            double cached = lookupCachedRate(sp, fromCode, toCode);
            triggerSilentRefreshIfStale(appCtx, sp, fromCode);
            if (cached > 0.0) {
                return cached;
            }
        }
        return getFallbackRate(fromCode, toCode);
    }

    /**
     * 同步按有效汇率换算金额（保留 2 位小数）。
     */
    public static double convertAmountSync(Context context, double amount, String fromSymbolOrCode, String toSymbolOrCode) {
        if (Math.abs(amount) < 1e-9) return 0.0;
        if (isSameCurrency(fromSymbolOrCode, toSymbolOrCode)) return amount;
        double rate = getEffectiveRateSync(context, fromSymbolOrCode, toSymbolOrCode);
        return Math.round(amount * rate * 100.0) / 100.0;
    }

    /**
     * 专供统计 / 明细 / 预算 / 日历汇总使用：
     * 仅当用户同时开启「启用多币种支持」与「统一货币汇总模式」时，
     * 自动将账单金额折算为当前默认货币；否则原值返回。
     */
    public static double convertToDefaultCurrencyIfNeeded(Context context, double amount, String txCurrencySymbol) {
        if (context == null || Math.abs(amount) < 1e-9) return amount;
        SharedPreferences appPrefs = context.getApplicationContext()
                .getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        if (!appPrefs.getBoolean("enable_currency", false)
                || !appPrefs.getBoolean("single_currency_mode", false)) {
            return amount;
        }
        String defaultSym = appPrefs.getString("default_currency_symbol", "¥");
        if (isSameCurrency(txCurrencySymbol, defaultSym)) {
            return amount;
        }
        return convertAmountSync(context, amount, txCurrencySymbol, defaultSym);
    }

    private static double lookupCachedRate(SharedPreferences sp, String fromCode, String toCode) {
        try {
            String ratesJson = sp.getString(KEY_RATES, null);
            String baseCurrency = sp.getString(KEY_BASE_CURRENCY, "");
            if (ratesJson == null || ratesJson.isEmpty() || baseCurrency == null || baseCurrency.isEmpty()) {
                return -1.0;
            }
            JSONObject rates = new JSONObject(ratesJson);
            if (baseCurrency.equals(fromCode) && rates.has(toCode)) {
                double r = rates.optDouble(toCode, -1.0);
                if (r > 0.0) return r;
            } else if (baseCurrency.equals(toCode) && rates.has(fromCode)) {
                double r = rates.optDouble(fromCode, -1.0);
                if (r > 0.0) return 1.0 / r;
            } else if (rates.has(fromCode) && rates.has(toCode)) {
                double rFrom = rates.optDouble(fromCode, -1.0);
                double rTo = rates.optDouble(toCode, -1.0);
                if (rFrom > 0.0 && rTo > 0.0) return rTo / rFrom;
            }
        } catch (Exception e) {
            Log.e(TAG, "Error looking up cached rate", e);
        }
        return -1.0;
    }

    private static void triggerSilentRefreshIfStale(Context appCtx, SharedPreferences sp, String baseCode) {
        if (LocalOnlyModeManager.isEnabled(appCtx)) return;
        long lastUpdate = sp.getLong(KEY_LAST_UPDATE, 0L);
        long now = System.currentTimeMillis();
        if (now - lastUpdate < CACHE_VALIDITY_MS) return;
        if (now - lastBgRefreshTriggerMs < 5 * 60 * 1000L) return;
        lastBgRefreshTriggerMs = now;
        new ExchangeRateManager(appCtx).fetchRatesFromAPI(baseCode, new ExchangeRateCallback() {
            @Override public void onSuccess(double rate) {}
            @Override public void onError(String error) {}
        }, null);
    }

    /**
     * 获取汇率（优先缓存，无有效缓存时联网拉取，失败/离线则自动返回内置参考汇率）
     */
    public void getExchangeRate(String fromCurrency, String toCurrency, ExchangeRateCallback callback) {
        String fromCode = symbolToCurrencyCode(fromCurrency);
        String toCode = symbolToCurrencyCode(toCurrency);
        if (fromCode.equals(toCode)) {
            callback.onSuccess(1.0);
            return;
        }

        // 先检查有效缓存
        if (isCacheValid(fromCode)) {
            double rate = lookupCachedRate(prefs, fromCode, toCode);
            if (rate > 0) {
                callback.onSuccess(rate);
                return;
            }
        }

        // 纯本地模式直接返回缓存或内置离线参考汇率
        if (LocalOnlyModeManager.isEnabled(context)) {
            callback.onSuccess(getEffectiveRateSync(context, fromCode, toCode));
            return;
        }

        // 在线拉取，失败时回退本地缓存 / 内置参考汇率
        fetchRatesFromAPI(fromCode, new ExchangeRateCallback() {
            @Override
            public void onSuccess(double rate) {
                callback.onSuccess(rate);
            }

            @Override
            public void onError(String error) {
                double fallback = getEffectiveRateSync(context, fromCode, toCode);
                if (fallback > 0.0) {
                    callback.onSuccess(fallback);
                } else {
                    callback.onError(error);
                }
            }
        }, toCode);
    }

    /**
     * 批量转换金额（用于资产列表）
     */
    public void convertAmounts(Map<String, Double> amounts, String targetCurrency, ConvertCallback callback) {
        String targetCode = symbolToCurrencyCode(targetCurrency);
        boolean needRefresh = false;
        for (String currency : amounts.keySet()) {
            if (!symbolToCurrencyCode(currency).equals(targetCode) && !isCacheValid(targetCode)) {
                needRefresh = true;
                break;
            }
        }

        if (!needRefresh || LocalOnlyModeManager.isEnabled(context)) {
            callback.onSuccess(computeTotalSync(amounts, targetCode));
            return;
        }

        fetchRatesFromAPI(targetCode, new ExchangeRateCallback() {
            @Override
            public void onSuccess(double rate) {
                callback.onSuccess(computeTotalSync(amounts, targetCode));
            }

            @Override
            public void onError(String error) {
                // 网络失败时仍使用历史缓存或内置参考汇率完成折算
                callback.onSuccess(computeTotalSync(amounts, targetCode));
            }
        }, null);
    }

    private double computeTotalSync(Map<String, Double> amounts, String targetCode) {
        double total = 0.0;
        for (Map.Entry<String, Double> entry : amounts.entrySet()) {
            String fromCode = symbolToCurrencyCode(entry.getKey());
            double amount = entry.getValue();
            if (fromCode.equals(targetCode)) {
                total += amount;
            } else {
                double rate = getEffectiveRateSync(context, fromCode, targetCode);
                total += amount * rate;
            }
        }
        return Math.round(total * 100.0) / 100.0;
    }

    private boolean isCacheValid(String baseCurrency) {
        long lastUpdate = prefs.getLong(KEY_LAST_UPDATE, 0);
        String ratesJson = prefs.getString(KEY_RATES, null);
        long now = System.currentTimeMillis();
        return ratesJson != null && !ratesJson.isEmpty() && (now - lastUpdate) < CACHE_VALIDITY_MS;
    }

    private void fetchRatesFromAPI(String baseCurrency, ExchangeRateCallback callback, String targetCurrency) {
        if (LocalOnlyModeManager.isEnabled(context)) {
            if (callback != null) {
                callback.onError("纯本地模式下已停用在线汇率更新");
            }
            return;
        }
        com.example.budgetapp.util.AppExecutors.runOnNetwork(() -> {
            try {
                String urlString = String.format(API_URL_TEMPLATE, baseCurrency);
                URL url = new URL(urlString);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                int responseCode = conn.getResponseCode();
                if (responseCode == 200) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    StringBuilder response = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        response.append(line);
                    }
                    reader.close();

                    JSONObject json = new JSONObject(response.toString());
                    JSONObject rates = json.getJSONObject("rates");

                    prefs.edit()
                            .putString(KEY_RATES, rates.toString())
                            .putString(KEY_BASE_CURRENCY, baseCurrency)
                            .putLong(KEY_LAST_UPDATE, System.currentTimeMillis())
                            .apply();

                    Log.d(TAG, "Fetched rates from API for base: " + baseCurrency);

                    if (targetCurrency != null) {
                        if (rates.has(targetCurrency)) {
                            double rate = rates.getDouble(targetCurrency);
                            callback.onSuccess(rate);
                        } else {
                            callback.onSuccess(getEffectiveRateSync(context, baseCurrency, targetCurrency));
                        }
                    } else {
                        callback.onSuccess(1.0);
                    }
                } else {
                    callback.onError("API返回错误: " + responseCode);
                }

                conn.disconnect();
            } catch (Exception e) {
                Log.e(TAG, "Error fetching rates", e);
                callback.onError("网络错误: " + e.getMessage());
            }
        });
    }

    public void clearCache() {
        prefs.edit().clear().apply();
    }

    public interface ExchangeRateCallback {
        void onSuccess(double rate);
        void onError(String error);
    }

    public interface ConvertCallback {
        void onSuccess(double convertedTotal);
        void onError(String error);
    }
}
