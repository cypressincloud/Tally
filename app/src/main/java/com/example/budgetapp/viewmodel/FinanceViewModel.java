package com.example.budgetapp.viewmodel;

import android.app.Application;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;

import com.example.budgetapp.database.AaLedgerDao;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetAccountDao;
import com.example.budgetapp.database.BigItem;
import com.example.budgetapp.database.BigItemDao;
import com.example.budgetapp.database.Goal;
import com.example.budgetapp.database.GoalDao;
import com.example.budgetapp.database.LedgerDao;
import com.example.budgetapp.database.LedgerEntity;
import com.example.budgetapp.database.LedgerMemberEntity;
import com.example.budgetapp.database.RenewalItem;
import com.example.budgetapp.database.SplitExpenseEntity;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.database.TransactionDao;
import com.example.budgetapp.util.LedgerManager;

import java.util.List;
import java.util.function.Consumer;

/**
 * 核心 ViewModel：管理所有财务数据，包括账单、资产和预算存储目标。
 */
public class FinanceViewModel extends AndroidViewModel {
    private final TransactionDao transactionDao;
    private final AssetAccountDao assetDao;
    private final GoalDao goalDao; // 新增 GoalDao
    private final LedgerDao ledgerDao; // 新增多账本 DAO
    private final AaLedgerDao aaLedgerDao; // 新增 AA 记账 DAO
    private final BigItemDao bigItemDao; // 新增我的大件 DAO
    private final AppDatabase database; // 显式持有数据库引用以供 DAO 访问

    private final LiveData<List<Transaction>> allTransactions;
    private final LiveData<List<AssetAccount>> allAssets;
    private final LiveData<List<Goal>> allGoals; // 新增 LiveData 观察存储目标
    private final LiveData<List<BigItem>> allBigItems; // 新增 LiveData 观察我的大件
    private final LiveData<List<LedgerEntity>> allLedgers;
    private final LiveData<List<LedgerDao.LedgerSummary>> ledgerSummaries;
    private final LiveData<List<AaLedgerDao.AaLedgerSummary>> aaLedgerSummaries;
    private final LiveData<Long> effectiveLedgerId;

    // ================= 新增：动态查询所需变量 =================
    // 存储当前请求的时间范围：[0]是start，[1]是end
    private final MutableLiveData<long[]> currentRangeFilter = new MutableLiveData<>();

    // 合并时间范围与当前激活账本的触发器
    private final MediatorLiveData<long[]> rangeAndLedgerTrigger = new MediatorLiveData<>();

    // 动态观察该时间段内的账单
    private final LiveData<List<Transaction>> rangeTransactions;
    public FinanceViewModel(@NonNull Application application) {
        super(application);
        LedgerManager.ensureInitialized(application);
        // 1. 获取数据库实例
        database = AppDatabase.getDatabase(application);

        // 2. 初始化所有 DAO
        transactionDao = database.transactionDao();
        assetDao = database.assetAccountDao();
        goalDao = database.goalDao(); // 初始化新 DAO
        ledgerDao = database.ledgerDao();
        aaLedgerDao = database.aaLedgerDao();
        bigItemDao = database.bigItemDao();

        // 3. 初始化 LiveData (观察者模式)
        effectiveLedgerId = LedgerManager.getEffectiveLedgerIdLive(application);
        allLedgers = ledgerDao.getAllLedgersLive();
        ledgerSummaries = ledgerDao.getLedgerSummariesLive();
        aaLedgerSummaries = aaLedgerDao.getAaLedgerSummariesLive();
        allTransactions = Transformations.switchMap(effectiveLedgerId, ledgerId ->
                transactionDao.getTransactionsByLedgerLive(ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID)
        );
        allAssets = assetDao.getAllAssets();
        allGoals = goalDao.getAllGoals(); // 获取所有目标
        allBigItems = bigItemDao.getAllBigItemsLive();

        rangeAndLedgerTrigger.addSource(currentRangeFilter, range -> emitRangeAndLedger(range, effectiveLedgerId.getValue()));
        rangeAndLedgerTrigger.addSource(effectiveLedgerId, ledgerId -> emitRangeAndLedger(currentRangeFilter.getValue(), ledgerId));

        // 新增：利用 Transformations.switchMap 实现只要时间范围或账本变化，就自动去数据库查新数据
        rangeTransactions = Transformations.switchMap(rangeAndLedgerTrigger, params -> {
            if (params == null || params.length != 3) {
                return new MutableLiveData<>();
            }
            return transactionDao.getTransactionsByRangeAndLedgerLive(params[0], params[1], params[2]);
        });
    }

    private void emitRangeAndLedger(long[] range, Long ledgerId) {
        if (range == null || range.length != 2) return;
        long lid = ledgerId != null ? ledgerId : LedgerManager.getEffectiveLedgerId(getApplication());
        rangeAndLedgerTrigger.setValue(new long[]{range[0], range[1], lid});
    }

    /**
     * 【新增】同步增加账单及对应的双边资产余额（用于 AI 记账和正常入账）
     */
    public void addTransactionWithAssetSync(Transaction transaction) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            // 兜底保护：若目标账本为 AA 账本且为支出，自动分流写入 split_expenses 并触发云端同步，绝不误入个人 transactions
            if (transaction != null && transaction.ledgerId > 0L && transaction.type == 0) {
                LedgerEntity targetLedger = ledgerDao.getLedgerByIdSync(transaction.ledgerId);
                if (targetLedger != null && targetLedger.isAaMode()) {
                    com.example.budgetapp.aa.AaQuickRecordHelper.insertQuickAaExpenseSync(
                            getApplication(),
                            transaction.ledgerId,
                            transaction.amount,
                            transaction.category,
                            transaction.subCategory,
                            transaction.note,
                            transaction.remark,
                            transaction.date
                    );
                    notifyWidgetUpdate();
                    return;
                }
            }
            database.runInTransaction(() -> {
                // 1. 处理己方支付账户（如微信、支付宝）的资产变更
                if (transaction.assetId != 0) {
                    AssetAccount asset = assetDao.getAssetByIdSync(transaction.assetId);
                    if (asset != null) {
                        applyAssetBalance(asset, transaction); // 调用已有的加减逻辑（含 type==2 转出+手续费）
                        assetDao.update(asset);
                    }
                }

                // 1b. 若为转账（type == 2）且关联了转入账户，同步更新转入账户余额
                if (transaction.type == 2 && transaction.targetAssetId != 0 && transaction.targetAssetId != transaction.assetId) {
                    AssetAccount targetAsset = assetDao.getAssetByIdSync(transaction.targetAssetId);
                    if (targetAsset != null) {
                        applyTransferTargetBalance(targetAsset, transaction);
                        assetDao.update(targetAsset);
                    }
                }

                // 2. 处理对方资产（负债/借出对象）的变更
                if (transaction.type == 3 || transaction.type == 4) {
                    // 类型3（负债借入）或类型4（借出）：增加对应的负债/借出账户金额
                    if (transaction.targetObject != null && !transaction.targetObject.isEmpty()) {
                        int targetType = (transaction.type == 3) ? 1 : 2;
                        AssetAccount targetAccount = assetDao.getAssetByNameAndType(transaction.targetObject, targetType);
                        if (targetAccount == null) {
                            // 如果是新对象，直接创建这个资产
                            targetAccount = new AssetAccount(transaction.targetObject, transaction.amount, targetType);
                            assetDao.insert(targetAccount);
                        } else {
                            // 如果已有对象，累加欠款/借出额
                            targetAccount.amount += transaction.amount;
                            assetDao.update(targetAccount);
                        }
                    }
                } else if (transaction.type == 0 && transaction.note != null && !transaction.note.isEmpty()) {
                    // 类型0（支出）：检查备注是否匹配负债账户名称，如果匹配则减少负债
                    AssetAccount liabilityAccount = assetDao.getAssetByNameAndType(transaction.note, 1);
                    if (liabilityAccount != null) {
                        liabilityAccount.amount -= transaction.amount;
                        // 如果负债已还清，可以选择删除账户或保留为0
                        if (liabilityAccount.amount <= 0) {
                            liabilityAccount.amount = 0;
                        }
                        assetDao.update(liabilityAccount);
                    }
                } else if (transaction.type == 1 && transaction.note != null && !transaction.note.isEmpty()) {
                    // 类型1（收入）：检查备注是否匹配借出账户名称，如果匹配则减少借出
                    AssetAccount lentAccount = assetDao.getAssetByNameAndType(transaction.note, 2);
                    if (lentAccount != null) {
                        lentAccount.amount -= transaction.amount;
                        // 如果借出已收回，可以选择删除账户或保留为0
                        if (lentAccount.amount <= 0) {
                            lentAccount.amount = 0;
                        }
                        assetDao.update(lentAccount);
                    }
                }

                // 3. 最终把账单记录插进数据库（确保 ledgerId 有效）
                if (transaction.ledgerId <= 0L) {
                    transaction.ledgerId = LedgerManager.getDefaultLedgerIdSync(getApplication());
                }
                com.example.budgetapp.util.TagManager.autoPopulateTagsIfNeeded(getApplication(), transaction);
                transactionDao.insert(transaction);
            });
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyWidgetUpdate(); // 事务完成后通知桌面小部件刷新
        });
    }

    // ================= 账单记录 (Transaction) 相关 =================

    public LiveData<List<Transaction>> getAllTransactions() {
        return allTransactions;
    }

    public LiveData<List<Transaction>> getSettledTransactionsByRangeLive(long start, long end) {
        return Transformations.switchMap(effectiveLedgerId, ledgerId ->
                transactionDao.getSettledTransactionsByRangeAndLedgerLive(
                        start, end, ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID
                )
        );
    }

    public LiveData<com.example.budgetapp.database.TransactionStatsSummary> getTransactionStatsSummaryLive() {
        return transactionDao.getTransactionStatsSummaryLive();
    }

    public void addTransaction(Transaction transaction) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (transaction.ledgerId <= 0L) {
                transaction.ledgerId = LedgerManager.getDefaultLedgerIdSync(getApplication());
            }
            transactionDao.insert(transaction);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyWidgetUpdate(); // 【新增】
        });
    }

    public void deleteTransaction(Transaction transaction) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            transactionDao.delete(transaction);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyWidgetUpdate(); // 【新增】
            // 【向量分类】账单删除后同步删除对应样本（FR-6.5）
            try {
                if (transaction != null && transaction.id > 0) {
                    com.example.budgetapp.vector.VectorLearningQueue.get(getApplication())
                            .enqueueDelete(transaction.id);
                }
            } catch (Throwable ignored) {
            }
        });
    }

    public void updateTransaction(Transaction transaction) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            // 【向量分类】先取旧值，判断分类是否被修改（FR-6）
            Transaction old = null;
            try {
                old = transactionDao.getByIdSync(transaction.id);
            } catch (Throwable ignored) {
            }
            transactionDao.update(transaction);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyWidgetUpdate(); // 【新增】
            syncVectorSample(old, transaction);
        });
    }

    /**
     * 【增强】同步修改历史账单及对应的双边资产余额
     */
    public void updateTransactionWithAssetSync(Transaction oldTx, Transaction newTx) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            database.runInTransaction(() -> {
                // 1. 处理己方支付账户（如微信、支付宝）的资产变更
                if (oldTx.assetId == newTx.assetId && oldTx.assetId != 0) {
                    AssetAccount asset = assetDao.getAssetByIdSync(oldTx.assetId);
                    if (asset != null) {
                        revertAssetBalance(asset, oldTx); // 先撤回旧金额
                        applyAssetBalance(asset, newTx);  // 再应用新金额
                        assetDao.update(asset);
                    }
                } else {
                    if (oldTx.assetId != 0) {
                        AssetAccount oldAsset = assetDao.getAssetByIdSync(oldTx.assetId);
                        if (oldAsset != null) {
                            revertAssetBalance(oldAsset, oldTx);
                            assetDao.update(oldAsset);
                        }
                    }
                    if (newTx.assetId != 0) {
                        AssetAccount newAsset = assetDao.getAssetByIdSync(newTx.assetId);
                        if (newAsset != null) {
                            applyAssetBalance(newAsset, newTx);
                            assetDao.update(newAsset);
                        }
                    }
                }

                // 1b. 处理转账（type == 2）转入账户（targetAssetId）的变更
                int oldTargetId = (oldTx.type == 2) ? oldTx.targetAssetId : 0;
                int newTargetId = (newTx.type == 2) ? newTx.targetAssetId : 0;
                if (oldTargetId == newTargetId && oldTargetId != 0) {
                    AssetAccount targetAsset = assetDao.getAssetByIdSync(oldTargetId);
                    if (targetAsset != null) {
                        revertTransferTargetBalance(targetAsset, oldTx);
                        applyTransferTargetBalance(targetAsset, newTx);
                        assetDao.update(targetAsset);
                    }
                } else {
                    if (oldTargetId != 0 && oldTargetId != oldTx.assetId) {
                        AssetAccount oldTarget = assetDao.getAssetByIdSync(oldTargetId);
                        if (oldTarget != null) {
                            revertTransferTargetBalance(oldTarget, oldTx);
                            assetDao.update(oldTarget);
                        }
                    }
                    if (newTargetId != 0 && newTargetId != newTx.assetId) {
                        AssetAccount newTarget = assetDao.getAssetByIdSync(newTargetId);
                        if (newTarget != null) {
                            applyTransferTargetBalance(newTarget, newTx);
                            assetDao.update(newTarget);
                        }
                    }
                }

                // 2. 处理对方资产（负债/借出对象）的变更
                // a) 撤回旧交易对负债/借出账户的影响
                if (oldTx.type == 3 || oldTx.type == 4) {
                    // 旧交易是负债借入或借出：减少对应账户金额
                    if (oldTx.targetObject != null && !oldTx.targetObject.isEmpty()) {
                        int oldTargetType = (oldTx.type == 3) ? 1 : 2;
                        AssetAccount oldTargetAccount = assetDao.getAssetByNameAndType(oldTx.targetObject, oldTargetType);
                        if (oldTargetAccount != null) {
                            oldTargetAccount.amount -= oldTx.amount;
                            if (oldTargetAccount.amount <= 0) {
                                oldTargetAccount.amount = 0;
                            }
                            assetDao.update(oldTargetAccount);
                        }
                    }
                } else if (oldTx.type == 0 && oldTx.note != null && !oldTx.note.isEmpty()) {
                    // 旧交易是支出还款：撤回时增加负债
                    AssetAccount liabilityAccount = assetDao.getAssetByNameAndType(oldTx.note, 1);
                    if (liabilityAccount != null) {
                        liabilityAccount.amount += oldTx.amount;
                        assetDao.update(liabilityAccount);
                    }
                } else if (oldTx.type == 1 && oldTx.note != null && !oldTx.note.isEmpty()) {
                    // 旧交易是收入收款：撤回时增加借出
                    AssetAccount lentAccount = assetDao.getAssetByNameAndType(oldTx.note, 2);
                    if (lentAccount != null) {
                        lentAccount.amount += oldTx.amount;
                        assetDao.update(lentAccount);
                    }
                }
                
                // b) 应用新交易对负债/借出账户的影响
                if (newTx.type == 3 || newTx.type == 4) {
                    // 新交易是负债借入或借出：增加对应账户金额
                    if (newTx.targetObject != null && !newTx.targetObject.isEmpty()) {
                        int newTargetType = (newTx.type == 3) ? 1 : 2;
                        AssetAccount newTargetAccount = assetDao.getAssetByNameAndType(newTx.targetObject, newTargetType);
                        if (newTargetAccount == null) {
                            newTargetAccount = new AssetAccount(newTx.targetObject, newTx.amount, newTargetType);
                            assetDao.insert(newTargetAccount);
                        } else {
                            newTargetAccount.amount += newTx.amount;
                            assetDao.update(newTargetAccount);
                        }
                    }
                } else if (newTx.type == 0 && newTx.note != null && !newTx.note.isEmpty()) {
                    // 新交易是支出还款：减少负债
                    AssetAccount liabilityAccount = assetDao.getAssetByNameAndType(newTx.note, 1);
                    if (liabilityAccount != null) {
                        liabilityAccount.amount -= newTx.amount;
                        if (liabilityAccount.amount <= 0) {
                            liabilityAccount.amount = 0;
                        }
                        assetDao.update(liabilityAccount);
                    }
                } else if (newTx.type == 1 && newTx.note != null && !newTx.note.isEmpty()) {
                    // 新交易是收入收款：减少借出
                    AssetAccount lentAccount = assetDao.getAssetByNameAndType(newTx.note, 2);
                    if (lentAccount != null) {
                        lentAccount.amount -= newTx.amount;
                        if (lentAccount.amount <= 0) {
                            lentAccount.amount = 0;
                        }
                        assetDao.update(lentAccount);
                    }
                }

                // 3. 最终更新数据库中的账单记录
                transactionDao.update(newTx);
            });
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyWidgetUpdate(); // 【新增】事务完成后通知刷新
            syncVectorSample(oldTx, newTx);
        });
    }

    /**
     * 【向量分类】应用内修改分类后重新学习（FR-6）。
     *
     * 只改标签不重算向量；文本变了才重新 embedding。类型变成转账/借还时删除样本。
     */
    private void syncVectorSample(Transaction oldTx, Transaction newTx) {
        try {
            if (newTx == null || newTx.id <= 0) return;
            if (!com.example.budgetapp.vector.VectorConfig.isEnabled(getApplication())) return;

            // 变成转账/借入/借出 → 不属于分类学习范围，删除样本
            if (newTx.type != 0 && newTx.type != 1) {
                com.example.budgetapp.vector.VectorLearningQueue.get(getApplication())
                        .enqueueDelete(newTx.id);
                return;
            }

            boolean catChanged = oldTx == null || !eq(oldTx.category, newTx.category);
            boolean subChanged = oldTx == null || !eq(oldTx.subCategory, newTx.subCategory);
            boolean textChanged = oldTx == null || !eq(oldTx.note, newTx.note);
            if (!catChanged && !subChanged && !textChanged) return;

            com.example.budgetapp.vector.VectorLearningQueue.get(getApplication())
                    .enqueueRelabel(newTx.id, newTx.note, newTx.type,
                            newTx.category, newTx.subCategory, textChanged);
        } catch (Throwable ignored) {
        }
    }

    private static boolean eq(String a, String b) {
        return (a == null ? "" : a).equals(b == null ? "" : b);
    }

    // 【增强】撤回账单对己方/转出资产的影响 (兼容 0支出, 1收入, 2转账转出+手续费, 3负债, 4借出，支持多币种精确回滚)
    private void revertAssetBalance(AssetAccount asset, Transaction tx) {
        double baseDelta = tx.getEffectiveAssetAmount();
        double feeDelta = 0.0;
        if (tx.type == 2 && tx.transferFee > 0.0) {
            double rate = tx.exchangeRate > 0.000001 ? tx.exchangeRate : 1.0;
            feeDelta = com.example.budgetapp.util.CurrencyConversionHelper.round2(tx.transferFee * rate);
        }
        double outDelta = (tx.type == 2) ? (baseDelta + feeDelta) : baseDelta;
        if (asset.type == 0) {
            if (tx.type == 0 || tx.type == 2 || tx.type == 4) asset.amount += outDelta;
            else if (tx.type == 1 || tx.type == 3) asset.amount -= baseDelta;
        } else if (asset.type == 1) {
            if (tx.type == 0 || tx.type == 2 || tx.type == 4) asset.amount -= outDelta;
            else if (tx.type == 1 || tx.type == 3) asset.amount += baseDelta;
        } else if (asset.type == 2) {
            if (tx.type == 0 || tx.type == 2 || tx.type == 4) asset.amount -= outDelta;
            else if (tx.type == 1 || tx.type == 3) asset.amount += baseDelta;
        }
    }

    // 【增强】应用账单对己方/转出资产的影响 (兼容 0支出, 1收入, 2转账转出+手续费, 3负债, 4借出，支持跨币种自动/手动换算)
    private void applyAssetBalance(AssetAccount asset, Transaction tx) {
        double baseDelta = com.example.budgetapp.util.CurrencyConversionHelper.ensureAssetAmountResolved(
                getApplication(), tx, asset);
        double feeDelta = 0.0;
        if (tx.type == 2 && tx.transferFee > 0.0) {
            double rate = tx.exchangeRate > 0.000001 ? tx.exchangeRate : 1.0;
            feeDelta = com.example.budgetapp.util.CurrencyConversionHelper.round2(tx.transferFee * rate);
        }
        double outDelta = (tx.type == 2) ? (baseDelta + feeDelta) : baseDelta;
        if (asset.type == 0) {
            if (tx.type == 0 || tx.type == 2 || tx.type == 4) asset.amount -= outDelta;
            else if (tx.type == 1 || tx.type == 3) asset.amount += baseDelta;
        } else if (asset.type == 1) {
            if (tx.type == 0 || tx.type == 2 || tx.type == 4) asset.amount += outDelta;
            else if (tx.type == 1 || tx.type == 3) asset.amount -= baseDelta;
        } else if (asset.type == 2) {
            if (tx.type == 0 || tx.type == 2 || tx.type == 4) asset.amount += outDelta;
            else if (tx.type == 1 || tx.type == 3) asset.amount -= baseDelta;
        }
    }

    // 【转账】应用转账对转入账户的影响（普通资产增加，负债/借出减少，例如储蓄卡还信用卡/花呗）
    private void applyTransferTargetBalance(AssetAccount targetAsset, Transaction tx) {
        if (targetAsset == null || tx == null || tx.type != 2) return;
        double targetDelta = com.example.budgetapp.util.CurrencyConversionHelper.convertAmountSync(
                getApplication(), tx.amount, tx.currencySymbol, targetAsset.currencySymbol);
        if (targetAsset.type == 0) {
            targetAsset.amount += targetDelta;
        } else if (targetAsset.type == 1 || targetAsset.type == 2) {
            targetAsset.amount -= targetDelta;
            if (targetAsset.amount < 0) targetAsset.amount = 0;
        }
    }

    // 【转账】撤回转账对转入账户的影响
    private void revertTransferTargetBalance(AssetAccount targetAsset, Transaction tx) {
        if (targetAsset == null || tx == null || tx.type != 2) return;
        double targetDelta = com.example.budgetapp.util.CurrencyConversionHelper.convertAmountSync(
                getApplication(), tx.amount, tx.currencySymbol, targetAsset.currencySymbol);
        if (targetAsset.type == 0) {
            targetAsset.amount -= targetDelta;
        } else if (targetAsset.type == 1 || targetAsset.type == 2) {
            targetAsset.amount += targetDelta;
        }
    }

    // ================= 资产账户 (Asset) 相关 =================

    public LiveData<List<AssetAccount>> getAllAssets() {
        return allAssets;
    }

    public void addAsset(AssetAccount asset) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            assetDao.insert(asset);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    public void updateAsset(AssetAccount asset) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            assetDao.update(asset);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    public void deleteAsset(AssetAccount asset) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            assetDao.delete(asset);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    // ================= 预算目标 (Goal) 相关 =================

    public LiveData<List<Goal>> getAllGoals() {
        return allGoals;
    }

    public void insertGoal(Goal goal) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            goalDao.insert(goal);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    public void deleteGoal(Goal goal) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            goalDao.delete(goal);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    /**
     * 设置唯一优先目标
     * 逻辑：清空之前所有的优先标记，将当前目标设为优先
     */
    public void setPriorityGoal(Goal goal) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            goalDao.clearPriorities(); // 先将所有目标的 isPriority 设为 0
            goal.isPriority = true;
            goalDao.update(goal); // 更新当前目标的优先状态
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    // ================= 业务逻辑：撤回与自动续费 =================

    /**
     * 【增强】撤回账单功能
     * @param transaction 要删除的账单
     * @param targetAssetId 关联要恢复余额的己方资产ID
     */
    public void revokeTransaction(Transaction transaction, int targetAssetId) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            database.runInTransaction(() -> {
                // 1. 删除交易流水
                transactionDao.delete(transaction);

                // 2. 撤回己方支付账户余额 (如微信、支付宝)
                if (targetAssetId != 0) {
                    AssetAccount asset = assetDao.getAssetByIdSync(targetAssetId);
                    if (asset != null) {
                        revertAssetBalance(asset, transaction);
                        assetDao.update(asset);
                    }
                }

                // 2a. 若为转账（type == 2）且关联了转入账户，撤回时同步回滚转入账户余额
                if (transaction.type == 2 && transaction.targetAssetId != 0 && transaction.targetAssetId != targetAssetId) {
                    AssetAccount transferTarget = assetDao.getAssetByIdSync(transaction.targetAssetId);
                    if (transferTarget != null) {
                        revertTransferTargetBalance(transferTarget, transaction);
                        assetDao.update(transferTarget);
                    }
                }

                // 2b. 若该支出已存在报销/退款抵扣并入账到资产，撤回时同步回滚该入账资产余额
                if (transaction.type == 0 && transaction.reimbursedAmount > 0.004 && transaction.reimburseAssetId > 0) {
                    AssetAccount reimburseAsset = assetDao.getAssetByIdSync(transaction.reimburseAssetId);
                    if (reimburseAsset != null) {
                        if (reimburseAsset.type == 0) {
                            reimburseAsset.amount -= transaction.reimbursedAmount;
                        } else if (reimburseAsset.type == 1 || reimburseAsset.type == 2) {
                            reimburseAsset.amount += transaction.reimbursedAmount;
                        }
                        assetDao.update(reimburseAsset);
                    }
                }

                // 3. 撤回对方资产 (负债/借出对象) 并自动删除归零账户
                if (transaction.type == 3 || transaction.type == 4) {
                    // 撤回负债借入或借出：减少对应账户金额
                    if (transaction.targetObject != null && !transaction.targetObject.isEmpty()) {
                        int targetAssetType = (transaction.type == 3) ? 1 : 2; // 3->负债区(1), 4->借出区(2)
                        AssetAccount targetAccount = assetDao.getAssetByNameAndType(transaction.targetObject, targetAssetType);
                        if (targetAccount != null) {
                            // 撤回时，扣除这笔交易带来的欠款/借出金额
                            targetAccount.amount -= transaction.amount;

                            // 【预期效果实现】：如果撤回后，该对象欠款/借款金额归零（处理浮点精度 <= 0.01），则直接删除该资产
                            if (targetAccount.amount <= 0.01) {
                                assetDao.delete(targetAccount);
                            } else {
                                assetDao.update(targetAccount);
                            }
                        }
                    }
                } else if (transaction.type == 0 && transaction.note != null && !transaction.note.isEmpty()) {
                    // 撤回支出还款：增加负债
                    AssetAccount liabilityAccount = assetDao.getAssetByNameAndType(transaction.note, 1);
                    if (liabilityAccount != null) {
                        liabilityAccount.amount += transaction.amount;
                        assetDao.update(liabilityAccount);
                    }
                } else if (transaction.type == 1 && transaction.note != null && !transaction.note.isEmpty()) {
                    // 撤回收入收款：增加借出
                    AssetAccount lentAccount = assetDao.getAssetByNameAndType(transaction.note, 2);
                    if (lentAccount != null) {
                        lentAccount.amount += transaction.amount;
                        assetDao.update(lentAccount);
                    }
                }
            });
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyWidgetUpdate(); // 【新增】撤回完成后通知刷新
        });
    }

    // ================= 我的大件 (BigItem) 相关 =================

    public LiveData<List<BigItem>> getAllBigItems() {
        return allBigItems;
    }

    public void insertBigItem(BigItem item) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            bigItemDao.insert(item);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    public void updateBigItem(BigItem item) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            bigItemDao.update(item);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    public void deleteBigItem(BigItem item) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            bigItemDao.delete(item);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    /**
     * 记一笔并同步创建关联大件（原支出与大件卡片原子写入，自动绑定 linkedTransactionId）
     */
    public void addTransactionWithAssetSyncAndBigItem(Transaction transaction, BigItem optionalBigItem) {
        if (optionalBigItem == null) {
            addTransactionWithAssetSync(transaction);
            return;
        }
        AppDatabase.databaseWriteExecutor.execute(() -> {
            database.runInTransaction(() -> {
                if (transaction.assetId != 0) {
                    AssetAccount asset = assetDao.getAssetByIdSync(transaction.assetId);
                    if (asset != null) {
                        applyAssetBalance(asset, transaction);
                        assetDao.update(asset);
                    }
                }
                if (transaction.ledgerId <= 0L) {
                    transaction.ledgerId = LedgerManager.getDefaultLedgerIdSync(getApplication());
                }
                long newTxId = transactionDao.insertAndReturnId(transaction);
                optionalBigItem.linkedTransactionId = (int) newTxId;
                bigItemDao.insert(optionalBigItem);
            });
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyWidgetUpdate();
        });
    }

    // ================= 报销与退款抵扣相关 =================

    public LiveData<List<Transaction>> getPendingReimburseTransactionsLive() {
        return Transformations.switchMap(effectiveLedgerId, ledgerId ->
                transactionDao.getPendingReimburseTransactionsByLedgerLive(
                        ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID
                )
        );
    }

    public LiveData<List<Transaction>> getReimburseHistoryTransactionsLive() {
        return Transformations.switchMap(effectiveLedgerId, ledgerId ->
                transactionDao.getReimburseHistoryTransactionsByLedgerLive(
                        ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID
                )
        );
    }

    /**
     * 对支出账单发起报销或退款抵扣（支持部分抵扣与多次追加抵扣），同步增加入账资产余额（或减少信用卡负债）。
     */
    public void applyReimbursement(int txId, double deltaAmount, int targetAssetId, long reimburseTime, Consumer<Boolean> callback) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final boolean[] ok = {false};
            database.runInTransaction(() -> {
                Transaction tx = transactionDao.getByIdSync(txId);
                if (tx == null || tx.type != 0 || deltaAmount <= 0.004) {
                    return;
                }
                double remaining = tx.getRemainingReimbursableAmount();
                if (remaining <= 0.004) {
                    return;
                }
                double actualDelta = Math.min(deltaAmount, remaining);
                double newReimbursed = tx.reimbursedAmount + actualDelta;
                if (tx.amount - newReimbursed <= 0.005) {
                    newReimbursed = tx.amount;
                    tx.reimburseStatus = Transaction.REIMBURSE_DONE;
                } else {
                    if (tx.reimburseStatus == Transaction.REIMBURSE_NONE) {
                        tx.reimburseStatus = Transaction.REIMBURSE_DONE;
                    }
                }
                tx.reimbursedAmount = newReimbursed;
                tx.reimburseTime = reimburseTime > 0L ? reimburseTime : System.currentTimeMillis();
                if (targetAssetId > 0) {
                    tx.reimburseAssetId = targetAssetId;
                    AssetAccount asset = assetDao.getAssetByIdSync(targetAssetId);
                    if (asset != null) {
                        if (asset.type == 0) {
                            asset.amount += actualDelta;
                        } else if (asset.type == 1 || asset.type == 2) {
                            asset.amount = Math.max(0.0, asset.amount - actualDelta);
                        }
                        assetDao.update(asset);
                    }
                }
                transactionDao.update(tx);
                ok[0] = true;
            });
            if (ok[0]) {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyWidgetUpdate();
            }
            if (callback != null) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> callback.accept(ok[0]));
            }
        });
    }

    /**
     * 撤销某笔支出的全部报销/退款抵扣，同步回滚入账资产余额。
     */
    public void revokeReimbursement(int txId, boolean revertToPending, Consumer<Boolean> callback) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final boolean[] ok = {false};
            database.runInTransaction(() -> {
                Transaction tx = transactionDao.getByIdSync(txId);
                if (tx == null || tx.type != 0) {
                    return;
                }
                double prevReimbursed = tx.reimbursedAmount;
                int prevAssetId = tx.reimburseAssetId;
                if (prevReimbursed > 0.004 && prevAssetId > 0) {
                    AssetAccount asset = assetDao.getAssetByIdSync(prevAssetId);
                    if (asset != null) {
                        if (asset.type == 0) {
                            asset.amount -= prevReimbursed;
                        } else if (asset.type == 1 || asset.type == 2) {
                            asset.amount += prevReimbursed;
                        }
                        assetDao.update(asset);
                    }
                }
                tx.reimbursedAmount = 0.0;
                tx.reimburseTime = 0L;
                tx.reimburseAssetId = 0;
                tx.reimburseStatus = revertToPending ? Transaction.REIMBURSE_PENDING : Transaction.REIMBURSE_NONE;
                transactionDao.update(tx);
                ok[0] = true;
            });
            if (ok[0]) {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyWidgetUpdate();
            }
            if (callback != null) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> callback.accept(ok[0]));
            }
        });
    }

    public void updateGoal(Goal goal) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            goalDao.update(goal);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }
    /**
     * 处理自动续费扣款逻辑
     */
    public void processAutoRenewal(RenewalItem renewal, int assetId) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            AssetAccount asset = assetDao.getAssetByIdSync(assetId);
            boolean canProcess = false;
            SharedPreferences prefs = getApplication().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
            String defaultSym = prefs.getString("default_currency_symbol", "¥");
            Transaction transaction = new Transaction();
            transaction.amount = renewal.amount;
            transaction.type = 0;
            transaction.category = "自动续费";
            transaction.note = "项目: " + renewal.object;
            transaction.date = System.currentTimeMillis();
            transaction.assetId = assetId;
            transaction.currencySymbol = defaultSym != null ? defaultSym : "¥";

            if (asset != null) {
                double deductAmount = com.example.budgetapp.util.CurrencyConversionHelper.ensureAssetAmountResolved(
                        getApplication(), transaction, asset);
                if (asset.type == 0 && asset.amount >= deductAmount) {
                    asset.amount -= deductAmount;
                    canProcess = true;
                } else if (asset.type == 1 || asset.type == 2) { // 【修改这里】兼容借出
                    asset.amount += deductAmount;
                    canProcess = true;
                }
            }

            if (canProcess) {
                assetDao.update(asset);
                com.example.budgetapp.util.TagManager.autoPopulateTagsIfNeeded(getApplication(), transaction);
                transactionDao.insert(transaction);
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyWidgetUpdate(); // 【新增】
            }
        });
    }

    // ================= 业务逻辑：撤回与自动续费 =================
    // (在 ViewModel 中新增转移方法)

    /**
     * 资产转移：处理余额增减（包含优惠逻辑和货币转换），并生成一条转账记录
     */
    public void transferAsset(AssetAccount fromAccount, AssetAccount toAccount, double amount, double discount, String note) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            // 实际扣款金额 = 设定转账金额 - 优惠金额
            double actualDeduct = amount - discount;

            // 【新增】货币转换逻辑
            SharedPreferences prefs = getApplication().getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE);
            boolean isCurrencyEnabled = prefs.getBoolean("enable_currency", false);
            boolean singleCurrencyMode = prefs.getBoolean("single_currency_mode", false);
            
            // 如果启用了货币功能且开启了统一货币模式，需要进行汇率转换
            if (isCurrencyEnabled && singleCurrencyMode) {
                String fromCurrencySymbol = (fromAccount.currencySymbol != null && !fromAccount.currencySymbol.isEmpty()) 
                    ? fromAccount.currencySymbol : "¥";
                String toCurrencySymbol = (toAccount.currencySymbol != null && !toAccount.currencySymbol.isEmpty()) 
                    ? toAccount.currencySymbol : "¥";
                
                String fromCurrencyCode = getCurrencyCode(fromCurrencySymbol);
                String toCurrencyCode = getCurrencyCode(toCurrencySymbol);
                
                // 如果转出和转入账户的货币不同，需要进行汇率转换
                if (!fromCurrencyCode.equals(toCurrencyCode)) {
                    // 使用汇率管理器进行同步转换
                    // 注意：这里使用简化处理，实际应该异步处理并在UI层显示转换结果
                    // 但考虑到 ViewModel 已经在后台线程执行，我们直接同步获取缓存汇率
                    com.example.budgetapp.util.ExchangeRateManager rateManager = 
                        new com.example.budgetapp.util.ExchangeRateManager(getApplication());
                    
                    // 从缓存获取汇率（这里使用简化逻辑，假设缓存已存在）
                    // 实际转账金额按汇率转换
                    double convertedAmount = convertAmountSync(rateManager, amount, fromCurrencyCode, toCurrencyCode);
                    double convertedDiscount = convertAmountSync(rateManager, discount, fromCurrencyCode, toCurrencyCode);
                    double convertedActualDeduct = convertedAmount - convertedDiscount;
                    
                    // 1. 处理转出账户余额 (以转出币种的实际扣款金额计算)
                    if (fromAccount.type == 1) {
                        fromAccount.amount += actualDeduct;
                    } else {
                        fromAccount.amount -= actualDeduct;
                    }

                    // 2. 处理转入账户余额 (以转入币种的转换后金额计算)
                    if (toAccount.type == 1) {
                        toAccount.amount -= convertedAmount;
                    } else {
                        toAccount.amount += convertedAmount;
                    }

                    // 更新数据库中的资产信息
                    assetDao.update(fromAccount);
                    assetDao.update(toAccount);

                    // 3. 生成对应的账单明细
                    Transaction transaction = new Transaction();
                    transaction.amount = actualDeduct; // 账单记录实际支出的金额（转出币种）
                    transaction.type = 2; // 转账
                    transaction.category = "资产互转";

                    String noteContent = fromAccount.name + "(" + fromCurrencySymbol + String.format("%.2f", amount) + ") -> " 
                                       + toAccount.name + "(" + toCurrencySymbol + String.format("%.2f", convertedAmount) + ")";
                    if (discount > 0) {
                        noteContent += " (优惠:" + discount + ")";
                    }
                    transaction.note = noteContent + (note.isEmpty() ? "" : " | 备注: " + note);
                    transaction.date = System.currentTimeMillis();
                    transaction.assetId = fromAccount.id;
                    transaction.targetAssetId = toAccount.id;

                    com.example.budgetapp.util.TagManager.autoPopulateTagsIfNeeded(getApplication(), transaction);
                transactionDao.insert(transaction);
                    com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                    notifyWidgetUpdate();
                    return;
                }
            }
            
            // 【原有逻辑】：相同货币或未启用货币转换
            // 1. 处理转出账户余额 (以实际扣款金额计算)
            if (fromAccount.type == 1) {
                // 从负债账户转出（例如用信用卡取现借出），意味着负债增加
                fromAccount.amount += actualDeduct;
            } else {
                // 从资产(0)、借出(2)、理财(3)转出，余额减少
                fromAccount.amount -= actualDeduct;
            }

            // 2. 处理转入账户余额 (目标账户全额入账或全额抵扣负债)
            if (toAccount.type == 1) {
                // 转入负债账户（例如还信用卡），负债减少目标全额
                toAccount.amount -= amount;
            } else {
                // 转入资产(0)、借出(2)、理财(3)，余额增加全额
                toAccount.amount += amount;
            }

            // 更新数据库中的资产信息
            assetDao.update(fromAccount);
            assetDao.update(toAccount);

            // 3. 生成对应的账单明细
            Transaction transaction = new Transaction();
            transaction.amount = actualDeduct; // 账单记录实际支出的金额
            transaction.type = 2; // 转账
            transaction.category = "资产互转";

            String noteContent = fromAccount.name + " -> " + toAccount.name;
            // 如果存在优惠，在备注里标明原单金额和优惠
            if (discount > 0) {
                noteContent += " (账单:" + amount + " 优惠:" + discount + ")";
            }
            transaction.note = noteContent + (note.isEmpty() ? "" : " | 备注: " + note);
            transaction.date = System.currentTimeMillis();
            transaction.assetId = fromAccount.id; // 关联转出账户
            transaction.targetAssetId = toAccount.id; // 关联转入账户

            transactionDao.insert(transaction);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyWidgetUpdate();
        });
    }
    
    /**
     * 同步获取汇率并转换金额（从缓存）
     */
    private double convertAmountSync(com.example.budgetapp.util.ExchangeRateManager rateManager, 
                                     double amount, String fromCurrency, String toCurrency) {
        if (fromCurrency.equals(toCurrency)) {
            return amount;
        }
        
        // 尝试从缓存获取汇率
        SharedPreferences ratePrefs = getApplication().getSharedPreferences("exchange_rate_prefs", android.content.Context.MODE_PRIVATE);
        try {
            String ratesJson = ratePrefs.getString("rates_json", "{}");
            String baseCurrency = ratePrefs.getString("base_currency", "");
            
            org.json.JSONObject rates = new org.json.JSONObject(ratesJson);
            
            // 如果基础货币是转出货币，直接获取转入货币汇率
            if (baseCurrency.equals(fromCurrency) && rates.has(toCurrency)) {
                double rate = rates.getDouble(toCurrency);
                return amount * rate;
            }
            // 如果基础货币是转入货币，需要取倒数
            else if (baseCurrency.equals(toCurrency) && rates.has(fromCurrency)) {
                double rate = rates.getDouble(fromCurrency);
                return amount / rate;
            }
            // 如果基础货币都不是，需要交叉计算
            else if (rates.has(fromCurrency) && rates.has(toCurrency)) {
                double fromRate = rates.getDouble(fromCurrency);
                double toRate = rates.getDouble(toCurrency);
                return amount * (toRate / fromRate);
            }
        } catch (Exception e) {
            android.util.Log.e("FinanceViewModel", "Error converting currency", e);
        }
        
        // 如果无法转换，返回原金额
        return amount;
    }
    
    /**
     * 将货币符号转换为货币代码（统一委托给 CurrencyUtils.symbolToCode）
     */
    private String getCurrencyCode(String symbol) {
        return com.example.budgetapp.util.CurrencyUtils.symbolToCode(symbol);
    }
// ================= 新增：动态按需加载 API =================

    /**
     * Fragment 调用此方法设置当前要查看的时间范围
     */
    public void setDateRange(long startMillis, long endMillis) {
        currentRangeFilter.setValue(new long[]{startMillis, endMillis});
    }

    /**
     * Fragment 观察此 LiveData 获取按需加载的账单数据
     */
    public LiveData<List<Transaction>> getRangeTransactions() {
        return rangeTransactions;
    }

    public LiveData<List<Transaction>> observeTransactionsInRange(long startMillis, long endMillis) {
        return Transformations.switchMap(effectiveLedgerId, ledgerId ->
                transactionDao.getTransactionsByRangeAndLedgerLive(
                        startMillis, endMillis, ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID
                )
        );
    }

    public LiveData<Transaction> getTransactionByIdLive(int id) {
        return transactionDao.getByIdLive(id);
    }

    public LiveData<List<Transaction>> getSettledTransactionsByTagLive(String tagName) {
        String normalized = com.example.budgetapp.util.TagManager.normalizeTag(tagName);
        if (normalized.isEmpty()) {
            MutableLiveData<List<Transaction>> empty = new MutableLiveData<>();
            empty.setValue(java.util.Collections.emptyList());
            return empty;
        }
        return transactionDao.getSettledTransactionsByTagLikeLive("%#" + normalized + "%");
    }

    public LiveData<List<Transaction>> getSettledTransactionsWithTagsLive() {
        return transactionDao.getSettledTransactionsWithTagsLive();
    }

    public LiveData<List<Transaction>> getTransactionsForAccountsLive(List<Integer> assetIds, List<String> assetNames) {
        if ((assetIds == null || assetIds.isEmpty()) && (assetNames == null || assetNames.isEmpty())) {
            MutableLiveData<List<Transaction>> empty = new MutableLiveData<>();
            empty.setValue(java.util.Collections.emptyList());
            return empty;
        }
        List<Integer> safeIds = (assetIds != null && !assetIds.isEmpty()) ? assetIds : java.util.Collections.singletonList(-1);
        List<String> safeNames = (assetNames != null && !assetNames.isEmpty()) ? assetNames : java.util.Collections.singletonList("\u0000");
        return transactionDao.getTransactionsForAccountsLive(safeIds, safeNames);
    }

    /**
     * 直接获取指定时间段的总收支（用于顶部面板统计）
     */
    public LiveData<Double> getTotalAmountByType(long start, long end, int type) {
        return Transformations.switchMap(effectiveLedgerId, ledgerId ->
                transactionDao.getTotalAmountByTypeAndLedgerLive(
                        start, end, type, ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID
                )
        );
    }

    /**
     * 获取指定时间段的加班总金额
     */
    public LiveData<Double> getOvertimeTotalAmount(long start, long end) {
        return Transformations.switchMap(effectiveLedgerId, ledgerId ->
                transactionDao.getOvertimeTotalAmountAndLedgerLive(
                        start, end, ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID
                )
        );
    }

    /**
     * 供 DetailsFragment 使用：直接从数据库进行多条件混合查询
     */
    // 修改方法签名，增加 Float minAmount, Float maxAmount 参数
    public LiveData<List<Transaction>> getFilteredTransactions(long start, long end, Integer type, Float minAmount, Float maxAmount, String keyword, String assetName) {
        return Transformations.switchMap(effectiveLedgerId, ledgerId ->
                transactionDao.getFilteredTransactionsByLedger(
                        start, end, type, minAmount, maxAmount, keyword, assetName,
                        ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID
                )
        );
    }

    // ================= 多账本管理 API =================

    public LiveData<List<LedgerEntity>> getAllLedgers() {
        return allLedgers;
    }

    public LiveData<List<LedgerDao.LedgerSummary>> getLedgerSummaries() {
        return ledgerSummaries;
    }

    public LiveData<List<AaLedgerDao.AaLedgerSummary>> getAaLedgerSummaries() {
        return aaLedgerSummaries;
    }

    public LiveData<LedgerEntity> getLedgerByIdLive(long ledgerId) {
        return ledgerDao.getLedgerByIdLive(ledgerId);
    }

    public LiveData<List<LedgerMemberEntity>> getAaActiveMembers(long ledgerId) {
        return aaLedgerDao.getActiveMembersLive(ledgerId);
    }

    public LiveData<List<LedgerMemberEntity>> getAaAllMembers(long ledgerId) {
        return aaLedgerDao.getAllMembersLive(ledgerId);
    }

    public LiveData<List<SplitExpenseEntity>> getAaActiveExpenses(long ledgerId) {
        return aaLedgerDao.getActiveExpensesLive(ledgerId);
    }

    public LiveData<List<String>> getAaPendingExpenseIds(long ledgerId) {
        return aaLedgerDao.getPendingExpenseIdsLive(ledgerId);
    }

    public LiveData<Long> getEffectiveLedgerId() {
        return effectiveLedgerId;
    }

    public LiveData<Long> getActiveLedgerId() {
        return LedgerManager.getActiveLedgerIdLive(getApplication());
    }

    public LiveData<Boolean> getMultiLedgerEnabled() {
        return LedgerManager.getMultiLedgerEnabledLive(getApplication());
    }

    public void selectLedger(long ledgerId) {
        LedgerManager.setActiveLedgerId(getApplication(), ledgerId);
    }

    public void createLedger(String name, String description, String type, boolean includeInTotal, Consumer<Long> onCreated) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            String cleanName = name != null ? name.trim() : "";
            String cleanDesc = description != null ? description.trim() : "";
            String cleanType = LedgerEntity.TYPE_AA.equals(type) ? LedgerEntity.TYPE_AA : LedgerEntity.TYPE_NORMAL;
            boolean effectiveInclude = LedgerEntity.TYPE_AA.equals(cleanType) ? false : includeInTotal;
            LedgerEntity entity = new LedgerEntity(cleanName, cleanDesc, cleanType, effectiveInclude);
            entity.sortOrder = ledgerDao.countAllLedgersSync();
            long newId = ledgerDao.insert(entity);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            if (onCreated != null) {
                onCreated.accept(newId);
            }
        });
    }

    public void updateLedger(LedgerEntity ledger) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (ledger == null) return;
            if (ledger.isAaMode()) {
                ledger.includeInTotal = false;
                ledger.isDefault = false;
            }
            ledgerDao.update(ledger);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    public void setDefaultLedger(long ledgerId) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            database.runInTransaction(() -> {
                LedgerEntity target = ledgerDao.getLedgerByIdSync(ledgerId);
                if (target == null || target.isAaMode()) return;
                ledgerDao.clearDefaultFlag();
                ledgerDao.setDefaultById(ledgerId);
            });
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    /**
     * 删除账本（严格执行保护规则）：
     * - 至少保留 1 个普通账本
     * - 若删除当前默认账本，自动将剩余列表中首个普通账本设为新默认
     * - 若 migrateToDefault == true，将该账本下所有账单迁移至目标默认账本；否则级联删除账单
     * - 若删除的是当前正在浏览的账本，自动切回默认账本
     */
    public void deleteLedger(long ledgerId, boolean migrateToDefault, Consumer<String> onResult) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final String[] errorMsg = {null};
            final long[] fallbackDefaultId = {LedgerManager.DEFAULT_LEDGER_ID};
            database.runInTransaction(() -> {
                LedgerEntity target = ledgerDao.getLedgerByIdSync(ledgerId);
                if (target == null) {
                    errorMsg[0] = "账本不存在";
                    return;
                }
                if (target.isNormalMode() && ledgerDao.countNormalLedgersSync() <= 1) {
                    errorMsg[0] = "至少保留一个普通账本";
                    return;
                }

                // 确定删除后的默认账本
                long targetDefaultId = LedgerManager.DEFAULT_LEDGER_ID;
                List<LedgerEntity> all = ledgerDao.getAllLedgersSync();
                if (target.isDefault) {
                    LedgerEntity nextDefault = null;
                    for (LedgerEntity l : all) {
                        if (l.id != ledgerId && l.isNormalMode()) {
                            nextDefault = l;
                            break;
                        }
                    }
                    if (nextDefault == null) {
                        errorMsg[0] = "至少保留一个普通账本";
                        return;
                    }
                    ledgerDao.clearDefaultFlag();
                    ledgerDao.setDefaultById(nextDefault.id);
                    targetDefaultId = nextDefault.id;
                } else {
                    LedgerEntity curDef = ledgerDao.getDefaultLedgerSync();
                    if (curDef != null && curDef.id != ledgerId) {
                        targetDefaultId = curDef.id;
                    } else {
                        for (LedgerEntity l : all) {
                            if (l.id != ledgerId && l.isNormalMode()) {
                                ledgerDao.clearDefaultFlag();
                                ledgerDao.setDefaultById(l.id);
                                targetDefaultId = l.id;
                                break;
                            }
                        }
                    }
                }
                fallbackDefaultId[0] = targetDefaultId;

                if (migrateToDefault) {
                    ledgerDao.migrateTransactions(ledgerId, targetDefaultId);
                } else {
                    ledgerDao.deleteTransactionsByLedger(ledgerId);
                }
                if (target.isAaMode()) {
                    aaLedgerDao.deleteMembersByLedger(ledgerId);
                    aaLedgerDao.deleteExpensesByLedger(ledgerId);
                    aaLedgerDao.deletePendingOpsByLedger(ledgerId);
                }
                ledgerDao.deleteById(ledgerId);
            });

            if (errorMsg[0] == null) {
                long activeId = LedgerManager.getActiveLedgerId(getApplication());
                if (activeId == ledgerId) {
                    LedgerManager.setActiveLedgerId(getApplication(), fallbackDefaultId[0]);
                }
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyWidgetUpdate();
            }
            if (onResult != null) {
                onResult.accept(errorMsg[0]);
            }
        });
    }

    // ================= AA 账本专属操作 API =================

    /**
     * 创建 AA 账本并原子写入房主成员与 myMemberId 绑定
     */
    public void createAaLedger(String name, String description, String ownerNickname, Consumer<Long> onCreated) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final long[] createdId = {0L};
            database.runInTransaction(() -> {
                String cleanName = name != null ? name.trim() : "";
                String cleanDesc = description != null ? description.trim() : "";
                String cleanNick = ownerNickname != null ? ownerNickname.trim() : "";
                if (cleanName.isEmpty() || cleanNick.isEmpty()) {
                    return;
                }
                LedgerEntity entity = new LedgerEntity(cleanName, cleanDesc, LedgerEntity.TYPE_AA, false);
                entity.sortOrder = ledgerDao.countAllLedgersSync();
                long newId = ledgerDao.insert(entity);
                createdId[0] = newId;

                LedgerMemberEntity owner = new LedgerMemberEntity(newId, cleanNick);
                aaLedgerDao.upsertMember(owner);
                ledgerDao.updateMyMemberId(newId, owner.memberId);
            });
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            if (onCreated != null) {
                onCreated.accept(createdId[0]);
            }
        });
    }

    public void setLedgerArchived(long ledgerId, boolean archived) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            ledgerDao.updateArchived(ledgerId, archived);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    public void setAaMyMemberId(long ledgerId, String memberId) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            ledgerDao.updateMyMemberId(ledgerId, memberId);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    /**
     * 安全兜底：仅当本地未同步的旧 AA 账本在数据库事务内确认完全没有成员记录时，才补建一个默认房主“我”（不主动推送至云端）。
     */
    public void ensureDefaultAaOwnerIfEmpty(long ledgerId) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            database.runInTransaction(() -> {
                LedgerEntity ledger = ledgerDao.getLedgerByIdSync(ledgerId);
                if (ledger == null || !ledger.isAaMode()) return;
                if (ledger.roomId != null && !ledger.roomId.trim().isEmpty()) return;
                List<LedgerMemberEntity> all = aaLedgerDao.getAllMembersSync(ledgerId);
                if (all != null) {
                    for (LedgerMemberEntity m : all) {
                        if (m != null && !m.isDeleted) return;
                    }
                }
                LedgerMemberEntity owner = new LedgerMemberEntity(ledgerId, "我");
                aaLedgerDao.upsertMember(owner);
                ledgerDao.updateMyMemberId(ledgerId, owner.memberId);
            });
        });
    }

    public void addAaMember(long ledgerId, String nickname, Consumer<String> onCreated) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            String clean = nickname != null ? nickname.trim() : "";
            if (clean.isEmpty()) return;
            LedgerMemberEntity member = new LedgerMemberEntity(ledgerId, clean);
            aaLedgerDao.upsertMember(member);
            LedgerEntity ledger = ledgerDao.getLedgerByIdSync(ledgerId);
            if (ledger != null && (ledger.myMemberId == null || ledger.myMemberId.trim().isEmpty())) {
                ledgerDao.updateMyMemberId(ledgerId, member.memberId);
            }
            com.example.budgetapp.aa.AaSyncEngine.enqueueMemberChangeAndPush(getApplication(), ledgerId, member);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            if (onCreated != null) {
                onCreated.accept(member.memberId);
            }
        });
    }

    public void renameAaMember(String memberId, String newNickname) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (memberId == null || newNickname == null || newNickname.trim().isEmpty()) return;
            LedgerMemberEntity m = aaLedgerDao.getMemberByIdSync(memberId);
            if (m == null) return;
            m.nickname = newNickname.trim();
            m.updatedAt = System.currentTimeMillis();
            aaLedgerDao.updateMember(m);
            com.example.budgetapp.aa.AaSyncEngine.enqueueMemberChangeAndPush(getApplication(), m.ledgerId, m);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    public void softDeleteAaMember(String memberId) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (memberId == null || memberId.trim().isEmpty()) return;
            long now = System.currentTimeMillis();
            aaLedgerDao.softDeleteMember(memberId, now);
            LedgerMemberEntity m = aaLedgerDao.getMemberByIdSync(memberId);
            if (m != null) {
                com.example.budgetapp.aa.AaSyncEngine.enqueueMemberChangeAndPush(getApplication(), m.ledgerId, m);
            }
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    public void upsertAaExpense(SplitExpenseEntity expense) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (expense == null) return;
            expense.updatedAt = System.currentTimeMillis();
            aaLedgerDao.upsertExpense(expense);
            com.example.budgetapp.aa.AaSyncEngine.enqueueExpenseChangeAndPush(getApplication(), expense.ledgerId, expense);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    public void softDeleteAaExpense(String expenseId) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (expenseId == null || expenseId.trim().isEmpty()) return;
            long now = System.currentTimeMillis();
            aaLedgerDao.softDeleteExpense(expenseId, now);
            SplitExpenseEntity exp = aaLedgerDao.getExpenseByIdSync(expenseId);
            if (exp != null) {
                com.example.budgetapp.aa.AaSyncEngine.enqueueExpenseChangeAndPush(getApplication(), exp.ledgerId, exp);
            }
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
        });
    }

    /**
     * AA 结算并转入个人账本：将当前用户在该行程中的实际个人净支出汇总生成一笔普通支出账单，
     * 写入指定普通账本（默认写入默认账本），并在转入时统一关联默认资产并同步计算资产余额。
     */
    public void transferAaSettlementToPersonalLedger(
            long targetNormalLedgerId,
            double amountYuan,
            String category,
            String note,
            String remark,
            Runnable onDone
    ) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (amountYuan <= 0.0) return;
            long resolvedLedgerId = targetNormalLedgerId;
            LedgerEntity target = ledgerDao.getLedgerByIdSync(resolvedLedgerId);
            if (target == null || target.isAaMode()) {
                resolvedLedgerId = LedgerManager.getDefaultLedgerIdSync(getApplication());
            }
            SharedPreferences prefs = getApplication().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
            String currencySymbol = prefs.getString("default_currency_symbol", "¥");

            com.example.budgetapp.util.AssistantConfig assistantConfig =
                    new com.example.budgetapp.util.AssistantConfig(getApplication());
            int resolvedAssetId = 0;
            if (assistantConfig.isAssetsEnabled() && assistantConfig.getDefaultAssetId() > 0) {
                AssetAccount defaultAcc = assetDao.getAssetByIdSync(assistantConfig.getDefaultAssetId());
                if (defaultAcc != null) {
                    resolvedAssetId = defaultAcc.id;
                }
            }

            final long finalLedgerId = resolvedLedgerId;
            final int finalAssetId = resolvedAssetId;
            final String finalCurrency = currencySymbol != null ? currencySymbol : "¥";

            database.runInTransaction(() -> {
                Transaction tx = new Transaction();
                tx.date = System.currentTimeMillis();
                tx.type = 0; // 支出
                tx.category = (category != null && !category.trim().isEmpty()) ? category.trim() : "其他";
                tx.subCategory = "";
                tx.amount = amountYuan;
                tx.note = note != null ? note : "";
                tx.remark = remark != null ? remark : "";
                tx.assetId = finalAssetId;
                tx.currencySymbol = finalCurrency;
                tx.isSettled = true;
                tx.ledgerId = finalLedgerId;

                if (finalAssetId > 0) {
                    AssetAccount asset = assetDao.getAssetByIdSync(finalAssetId);
                    if (asset != null) {
                        applyAssetBalance(asset, tx);
                        asset.updateTime = System.currentTimeMillis();
                        assetDao.update(asset);
                    }
                }
                transactionDao.insert(tx);
            });
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyWidgetUpdate();
            if (onDone != null) {
                onDone.run();
            }
        });
    }

    // ================= 通知桌面小组件刷新 =================
    private void notifyWidgetUpdate() {
        com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(getApplication());
    }

}
