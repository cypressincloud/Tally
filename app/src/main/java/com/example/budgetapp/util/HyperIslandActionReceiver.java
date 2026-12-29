package com.example.budgetapp.util;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetAccountDao;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.widget.WidgetUtils;

/**
 * 处理超级岛展开卡片上的快捷操作（如一键「撤回」刚刚入账的账单）。
 */
public class HyperIslandActionReceiver extends BroadcastReceiver {

    private static final String TAG = "HyperIslandAction";
    public static final String ACTION_REVOKE_LATEST = "com.example.budgetapp.action.ISLAND_REVOKE_LATEST";
    public static final String EXTRA_TX_TYPE = "extra_tx_type";
    public static final String EXTRA_TX_AMOUNT = "extra_tx_amount";
    public static final String EXTRA_IS_PREVIEW = "extra_is_preview";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        if (!ACTION_REVOKE_LATEST.equals(intent.getAction())) return;

        final Context appCtx = context.getApplicationContext();
        final int expectedType = intent.getIntExtra(EXTRA_TX_TYPE, -1);
        final double expectedAmount = intent.getDoubleExtra(EXTRA_TX_AMOUNT, -1d);
        final boolean isPreview = intent.getBooleanExtra(EXTRA_IS_PREVIEW, false);

        // 先立即收起超级岛
        HyperIslandHelper.dismiss(appCtx);

        if (isPreview) {
            BookkeepingToastHelper.showMessage(appCtx, "预览模式：已收起超级岛（未改动真实账单）");
            return;
        }

        if (expectedType < 0 || expectedAmount <= 0d) return;

        final PendingResult pending = goAsync();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                AppDatabase db = AppDatabase.getDatabase(appCtx);
                Transaction latest = db.transactionDao().getLatestSync();
                if (latest == null || latest.type != expectedType
                        || Math.abs(latest.amount - expectedAmount) >= 0.01d) {
                    BookkeepingToastHelper.showMessage(appCtx, "该笔账单已变更或不存在");
                    return;
                }

                // 回滚关联资产余额（优先按记录的折算账户金额精确回滚）
                AssetAccountDao assetDao = db.assetAccountDao();
                double rollbackDelta = latest.getEffectiveAssetAmount();
                if (latest.type == 2) {
                    if (latest.assetId > 0) {
                        AssetAccount from = assetDao.getAssetByIdSync(latest.assetId);
                        if (from != null) {
                            double feeDelta = latest.transferFee > 0d
                                    ? CurrencyConversionHelper.round2(
                                            latest.transferFee * (latest.exchangeRate > 0.000001 ? latest.exchangeRate : 1.0))
                                    : 0d;
                            from.amount += (rollbackDelta + feeDelta);
                            from.updateTime = System.currentTimeMillis();
                            assetDao.update(from);
                        }
                    }
                    if (latest.targetAssetId > 0) {
                        AssetAccount to = assetDao.getAssetByIdSync(latest.targetAssetId);
                        if (to != null) {
                            double targetDelta = CurrencyConversionHelper.convertAmountSync(
                                    appCtx, latest.amount, latest.currencySymbol, to.currencySymbol);
                            to.amount -= targetDelta;
                            to.updateTime = System.currentTimeMillis();
                            assetDao.update(to);
                        }
                    }
                } else if (latest.assetId > 0) {
                    AssetAccount asset = assetDao.getAssetByIdSync(latest.assetId);
                    if (asset != null) {
                        if (latest.type == 0) {
                            asset.amount += rollbackDelta;
                        } else if (latest.type == 1) {
                            asset.amount -= rollbackDelta;
                        }
                        asset.updateTime = System.currentTimeMillis();
                        assetDao.update(asset);
                    }
                }

                db.transactionDao().delete(latest);
                WidgetUtils.updateAllWidgets(appCtx);
                BackupManager.triggerAutoUploadIfEnabled(appCtx);
                BookkeepingToastHelper.showMessage(appCtx, "已撤回该笔账单");
            } catch (Throwable t) {
                Log.e(TAG, "Revoke latest transaction from island failed", t);
                BookkeepingToastHelper.showMessage(appCtx, "撤回失败，请在明细页手动删除");
            } finally {
                if (pending != null) {
                    pending.finish();
                }
            }
        });
    }
}
