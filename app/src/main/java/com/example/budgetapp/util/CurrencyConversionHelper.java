package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;

/**
 * 跨币种支付与账户扣款统一换算工具（复用 {@link ExchangeRateManager} 的汇率缓存与拉取能力）。
 *
 * 规则：
 * 1. 只要支付币种与关联账户币种不同，即进入跨币种换算流程；
 * 2. 若已开启「统一货币汇总模式」(single_currency_mode)，默认使用实时/缓存汇率；
 * 3. 若未开启「统一货币汇总模式」，默认汇率为 1:1，但仍允许用户在界面手动调整汇率或实际扣款金额；
 * 4. 交易保存时将实际折算金额写入 Transaction.assetAmount，撤回与编辑时按该字段精确回滚。
 */
public final class CurrencyConversionHelper {
    private static final String APP_PREFS = "app_prefs";
    private static final String KEY_SINGLE_CURRENCY_MODE = "single_currency_mode";

    private CurrencyConversionHelper() {}

    public interface RateCallback {
        void onResult(double rate);
    }

    public static String normalizeSymbol(String symbol) {
        if (symbol == null || symbol.trim().isEmpty()) {
            return "¥";
        }
        return symbol.trim();
    }

    public static String toCurrencyCode(String symbol) {
        return CurrencyUtils.symbolToCode(normalizeSymbol(symbol));
    }

    public static boolean isDifferentCurrency(String fromSymbol, String toSymbol) {
        return !toCurrencyCode(fromSymbol).equals(toCurrencyCode(toSymbol));
    }

    public static boolean isSingleCurrencyModeEnabled(Context context) {
        if (context == null) return false;
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_SINGLE_CURRENCY_MODE, false);
    }

    public static boolean canFetchOnlineRate(Context context) {
        return isSingleCurrencyModeEnabled(context) && context != null && !LocalOnlyModeManager.isEnabled(context);
    }

    public static double round2(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) return 0.0;
        return Math.round(value * 100.0) / 100.0;
    }

    /**
     * 供 UI 使用：异步获取跨币种默认汇率（回调保证在主线程执行）。
     */
    public static void fetchRateAsync(
            Context context,
            String fromSymbol,
            String toSymbol,
            boolean forceFetchOnline,
            RateCallback callback
    ) {
        if (callback == null) return;
        Handler mainHandler = new Handler(Looper.getMainLooper());
        String fromCode = toCurrencyCode(fromSymbol);
        String toCode = toCurrencyCode(toSymbol);

        if (fromCode.equals(toCode) || context == null || (!forceFetchOnline && !isSingleCurrencyModeEnabled(context))) {
            mainHandler.post(() -> callback.onResult(1.0));
            return;
        }

        ExchangeRateManager rateManager = new ExchangeRateManager(context);
        if (!forceFetchOnline) {
            double freshRate = rateManager.getCachedRate(fromCode, toCode, true);
            if (freshRate > 0) {
                mainHandler.post(() -> callback.onResult(freshRate));
                return;
            }
        }

        if (LocalOnlyModeManager.isEnabled(context)) {
            double staleRate = rateManager.getCachedRate(fromCode, toCode, false);
            mainHandler.post(() -> callback.onResult(staleRate > 0 ? staleRate : 1.0));
            return;
        }

        rateManager.getExchangeRate(fromCode, toCode, new ExchangeRateManager.ExchangeRateCallback() {
            @Override
            public void onSuccess(double rate) {
                mainHandler.post(() -> callback.onResult(rate > 0 ? rate : 1.0));
            }

            @Override
            public void onError(String error) {
                double staleRate = rateManager.getCachedRate(fromCode, toCode, false);
                mainHandler.post(() -> callback.onResult(staleRate > 0 ? staleRate : 1.0));
            }
        });
    }

    /**
     * 供后台线程同步获取默认汇率。
     */
    public static double resolveDefaultRateSync(Context context, String fromSymbol, String toSymbol) {
        String fromCode = toCurrencyCode(fromSymbol);
        String toCode = toCurrencyCode(toSymbol);
        if (fromCode.equals(toCode) || context == null || !isSingleCurrencyModeEnabled(context)) {
            return 1.0;
        }
        double rate = new ExchangeRateManager(context).fetchRateSync(fromCode, toCode);
        return rate > 0 ? rate : 1.0;
    }

    /**
     * 确保 Transaction 的 exchangeRate 与 assetAmount 已针对关联账户解析完成。
     */
    public static double ensureAssetAmountResolved(Context context, Transaction tx, AssetAccount asset) {
        if (tx == null) return 0.0;
        if (asset == null) return tx.amount;

        String txSymbol = normalizeSymbol(tx.currencySymbol);
        String assetSymbol = normalizeSymbol(asset.currencySymbol);

        if (!isDifferentCurrency(txSymbol, assetSymbol)) {
            if (tx.assetAmount <= 0.000001) tx.assetAmount = tx.amount;
            if (tx.exchangeRate <= 0.000001) tx.exchangeRate = 1.0;
            return tx.getEffectiveAssetAmount();
        }

        if (tx.assetAmount > 0.000001) {
            if (tx.exchangeRate <= 0.000001 && tx.amount > 0.000001) {
                tx.exchangeRate = tx.assetAmount / tx.amount;
            }
            return tx.assetAmount;
        }

        double rate = tx.exchangeRate > 0.000001
                ? tx.exchangeRate
                : resolveDefaultRateSync(context, txSymbol, assetSymbol);
        tx.exchangeRate = rate;
        tx.assetAmount = round2(tx.amount * rate);
        return tx.getEffectiveAssetAmount();
    }

    /**
     * 计算任意金额从源币种换算到目标账户币种后的数值（保留 2 位小数）。
     */
    public static double convertAmountSync(Context context, double amount, String fromSymbol, String toSymbol) {
        if (amount == 0.0 || !isDifferentCurrency(fromSymbol, toSymbol)) {
            return amount;
        }
        return round2(amount * resolveDefaultRateSync(context, fromSymbol, toSymbol));
    }
}
