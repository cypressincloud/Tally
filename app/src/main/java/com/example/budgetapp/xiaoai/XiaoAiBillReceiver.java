package com.example.budgetapp.xiaoai;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.widget.Toast;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.AutoAssetManager;
import com.example.budgetapp.util.AutoTrackLogManager;
import com.example.budgetapp.util.BookkeepingToastHelper;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 接收来自超级小爱 / 小米钱包 LSPosed Hook 转发的 AI 记账广播，执行静默入账与原地补全。
 */
public class XiaoAiBillReceiver extends BroadcastReceiver {
    private static final String TAG = "XiaoAiBillReceiver";
    private static final ExecutorService SERIAL_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final ExecutorService FALLBACK_AI_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final ExecutorService AI_REFINE_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    // 只在 SERIAL_EXECUTOR 上访问。
    private static final RecentFallbackTransactions RECENT_FALLBACK_TRANSACTIONS = new RecentFallbackTransactions();
    // 近期处理过的兜底截图内容哈希，防止短时间内重复识别同一张截图
    private static final Map<String, Long> RECENT_FALLBACK_SCREENSHOT_HASHES = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long FALLBACK_SCREENSHOT_DEDUP_MS = 15_000L;
    // AA 半静默接管：基础段延迟兜底任务与已弹窗 billId 去重集合
    private static final Map<String, Runnable> PENDING_AA_BASIC_POPUPS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Set<String> SHOWN_AA_BILL_IDS = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    // 已被基础段防重拦截的 billId，防止 100ms 后到达的详情段把「防重复保护」Toast 覆盖回普通记账 Toast
    private static final java.util.Set<String> DEDUP_MERGED_BILL_IDS = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    // 匹配超级小爱卡片标题，例如 "支出38元-餐饮"、"收入120.5元-工资"
    private static final Pattern TITLE_PATTERN = Pattern.compile("(支出|收入)\\s*([0-9]+(?:\\.[0-9]+)?)\\s*元?(?:\\s*[-—:：]\\s*(.+))?");

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (!XiaoAiHookConfig.ACTION_XIAOAI_BILL_BASIC.equals(action)
                && !XiaoAiHookConfig.ACTION_XIAOAI_BILL_DETAIL.equals(action)
                && !XiaoAiHookConfig.ACTION_XIAOAI_SCREENSHOT_FALLBACK.equals(action)) {
            return;
        }

        if (!XiaoAiHookConfig.isEnabled(context)) {
            Log.d(TAG, "XiaoAi hijack disabled in settings, ignoring action=" + action);
            return;
        }
        boolean fromAutoBookkeeping = intent.getBooleanExtra(XiaoAiHookConfig.EXTRA_SOURCE_AUTO_BOOKKEEPING, false);
        if (fromAutoBookkeeping && !XiaoAiHookConfig.isAutoBookkeepingEnabled(context)) {
            Log.d(TAG, "XiaoAi auto-bookkeeping hijack disabled in settings, ignoring");
            return;
        }

        final Context appContext = context.getApplicationContext();
        final long receivedAt = SystemClock.elapsedRealtime();
        final PendingResult pendingResult = goAsync();

        if (XiaoAiHookConfig.ACTION_XIAOAI_SCREENSHOT_FALLBACK.equals(action)) {
            // AI 兜底网络请求耗时较长，放到独立线程池执行，避免阻塞小爱原生基础/详情入账队列
            FALLBACK_AI_EXECUTOR.execute(() -> {
                try {
                    handleFallbackScreenshot(appContext, intent, receivedAt);
                } catch (Throwable t) {
                    Log.e(TAG, "Failed to process XiaoAi fallback screenshot", t);
                    logTrack(appContext, "处理小爱AI兜底异常: " + t.getMessage());
                } finally {
                    pendingResult.finish();
                }
            });
            return;
        }

        SERIAL_EXECUTOR.execute(() -> {
            try {
                if (XiaoAiHookConfig.ACTION_XIAOAI_BILL_BASIC.equals(action)) {
                    handleBasicBill(appContext, intent, receivedAt);
                } else if (XiaoAiHookConfig.ACTION_XIAOAI_BILL_DETAIL.equals(action)) {
                    handleDetailBill(appContext, intent, receivedAt);
                }
            } catch (Throwable t) {
                Log.e(TAG, "Failed to process XiaoAi bill broadcast", t);
                logTrack(appContext, "处理小爱账单异常: " + t.getMessage());
            } finally {
                pendingResult.finish();
            }
        });
    }

    /**
     * 第一段：超级小爱卡片基础信息（毫秒级到达，先保底落库）
     */
    private void handleBasicBill(Context context, Intent intent, long receivedAt) {
        String billId = intent.getStringExtra(XiaoAiHookConfig.EXTRA_BILL_ID);
        String title = intent.getStringExtra(XiaoAiHookConfig.EXTRA_TITLE);
        String subTitle = intent.getStringExtra(XiaoAiHookConfig.EXTRA_SUB_TITLE);
        String appName = intent.getStringExtra(XiaoAiHookConfig.EXTRA_APP_NAME);

        if (TextUtils.isEmpty(title)) return;
        Matcher matcher = TITLE_PATTERN.matcher(title.trim());
        if (!matcher.find()) {
            logTrack(context, "无法解析小爱卡片标题: " + title);
            return;
        }

        int txType = "收入".equals(matcher.group(1)) ? 1 : 0;
        double amount;
        try {
            amount = Double.parseDouble(matcher.group(2));
        } catch (Exception e) {
            return;
        }
        if (amount <= 0) return;

        String rawCategory = matcher.group(3) != null ? matcher.group(3).trim() : "";
        long timestamp = parseSubTitleTime(subTitle);

        // 若该 billId 已被完整详情入账过，不再用精简版覆盖
        if (!TextUtils.isEmpty(billId) && XiaoAiBillStore.getLocalTxId(context, billId) > 0) {
            logTrack(context, "billId=" + billId + " 已入账，跳过基础版重复写入");
            if (amount > 0.004) {
                com.example.budgetapp.util.TransactionDedupEngine.notifyDedupBlocked(context, "小爱记账", amount, false);
            }
            return;
        }

        // 基础版使用极速本地匹配（<50ms，不发网络请求）
        XiaoAiCategoryMatcher.MatchResult matched = XiaoAiCategoryMatcher.matchFast(
                context, txType, rawCategory, "");

        // 方案 2（半静默确认窗）：若开启了 AA 账本接管且本次为支出，不静默写入个人账本
        long aaTakeoverLedgerId = (txType == 0)
                ? com.example.budgetapp.aa.AaQuickRecordHelper.resolveActiveTakeoverLedgerIdSync(context)
                : 0L;
        if (aaTakeoverLedgerId > 0L) {
            if (!FloatingConfirmWindowHelper.canShowOverlay(context)) {
                logTrack(context, "[AA接管·基础段] 未授予悬浮窗权限，无法弹出 AA 确认窗");
                showQuickToast(context, "AA 接管记账需要开启悬浮窗权限");
                return;
            }
            com.example.budgetapp.ai.TransactionDraft draft = new com.example.budgetapp.ai.TransactionDraft();
            draft.type = 0;
            draft.amount = amount;
            draft.category = matched.category;
            draft.subCategory = matched.subCategory;
            draft.note = rawCategory;
            draft.date = timestamp;
            draft.ledgerId = aaTakeoverLedgerId;

            if (!TextUtils.isEmpty(billId)) {
                if (SHOWN_AA_BILL_IDS.contains(billId)) {
                    logTrack(context, "[AA接管·基础段] billId=" + billId + " 已弹出确认窗，跳过重复");
                    return;
                }
                Runnable fallbackTask = () -> {
                    PENDING_AA_BASIC_POPUPS.remove(billId);
                    if (SHOWN_AA_BILL_IDS.add(billId)) {
                        FloatingConfirmWindowHelper.showDrafts(context, java.util.Collections.singletonList(draft));
                        logTrack(context, "[AA接管·基础段兜底] 详情未在 1.8s 内到达，已弹出预选 AA 确认窗 billId=" + billId);
                    }
                };
                Runnable prev = PENDING_AA_BASIC_POPUPS.put(billId, fallbackTask);
                if (prev != null) MAIN_HANDLER.removeCallbacks(prev);
                MAIN_HANDLER.postDelayed(fallbackTask, 1800L);
                logTrack(context, "[AA接管·基础段] billId=" + billId + " 唤醒钱包拉详情（1.8s 未到达则自动弹出 AA 确认窗）");
                wakeWalletToFetchDetail(context, billId, timestamp);
                return;
            }

            FloatingConfirmWindowHelper.showDrafts(context, java.util.Collections.singletonList(draft));
            logTrack(context, "[AA接管·基础段] 已弹出预选 AA 账本确认窗 ledgerId=" + aaTakeoverLedgerId);
            return;
        }

        AppDatabase db = AppDatabase.getDatabase(context);

        // 跨通道去重：若近期 AI 兜底已抢先写入了同类型同金额的账单，直接绑定 billId 复用，绝不重复入账
        int recentFallbackTxId = RECENT_FALLBACK_TRANSACTIONS.findRecentMatch(
                txType, amount, timestamp, receivedAt, 1, true);
        if (recentFallbackTxId > 0 && db.transactionDao().getByIdSync(recentFallbackTxId) != null) {
            if (!TextUtils.isEmpty(billId)) {
                XiaoAiBillStore.bindBillId(context, billId, recentFallbackTxId);
                DEDUP_MERGED_BILL_IDS.add(billId);
            }
            logTrack(context, String.format(Locale.CHINA,
                    "[小爱基础入账] 命中近期 AI 兜底 txId=%d，已直接绑定 billId=%s 跳过重复写入",
                    recentFallbackTxId, billId));
            com.example.budgetapp.util.TransactionDedupEngine.notifyDedupBlocked(context, "小爱记账", amount, false);
            return;
        }

        int assetId = resolveAssetId(context, appName, "");
        String noteText = formatNoteWithTime(timestamp, rawCategory);

        Transaction tx = new Transaction(timestamp, txType, matched.category, amount, noteText, "");
        tx.subCategory = matched.subCategory;
        tx.assetId = assetId;
        tx.isSettled = true;
        tx.ledgerId = com.example.budgetapp.util.LedgerManager.getDefaultLedgerIdSync(context);

        int mergedBasicId = com.example.budgetapp.util.TransactionDedupEngine.tryMergeAutoDuplicateSync(
                context, tx, "小爱基础入账");
        if (mergedBasicId > 0) {
            if (!TextUtils.isEmpty(billId)) {
                XiaoAiBillStore.bindBillId(context, billId, mergedBasicId);
                DEDUP_MERGED_BILL_IDS.add(billId);
            }
            logTrack(context, String.format(Locale.CHINA,
                    "[防重合并·小爱基础] billId=%s 命中已有账单 txId=%d ¥%.2f，已跳过重复入账",
                    billId, mergedBasicId, amount));
            return;
        }

        long insertedId = db.transactionDao().insertAndReturnId(tx);
        int localId = (int) insertedId;
        if (!TextUtils.isEmpty(billId) && localId > 0) {
            XiaoAiBillStore.bindBillId(context, billId, localId);
        }
        if (localId > 0) {
            RECENT_FALLBACK_TRANSACTIONS.recordSaved(localId, txType, amount, timestamp, receivedAt, false);
        }

        applyAssetBalanceDelta(db, assetId, txType, amount);
        BackupManager.triggerAutoUploadIfEnabled(context);

        logTrack(context, String.format(Locale.CHINA,
                "[小爱基础入账] billId=%s txId=%d %s ¥%.2f 分类=%s/%s 备注=%s 来源=%s",
                billId, localId, txType == 1 ? "收入" : "支出", amount,
                tx.category, tx.subCategory, tx.note, appName));

        // 若小米钱包被系统杀后台，通过 bindService 静默拉起钱包并携带 billId + 消费时间锚点触发详情补全
        if (!TextUtils.isEmpty(billId)) {
            wakeWalletToFetchDetail(context, billId, timestamp);
        }

        BookkeepingToastHelper.show(context, "小爱AI记账", txType, amount, tx.category, tx.subCategory, rawCategory);
    }

    /**
     * 第二段：小米钱包完整账单明细（含准确 note 备注与二级分类，原地补全或新建）
     */
    private void handleDetailBill(Context context, Intent intent, long receivedAt) throws Exception {
        boolean fromAutoBookkeeping = intent.getBooleanExtra(XiaoAiHookConfig.EXTRA_SOURCE_AUTO_BOOKKEEPING, false);
        String detailJsonStr = intent.getStringExtra(XiaoAiHookConfig.EXTRA_DETAIL_JSON);
        if (TextUtils.isEmpty(detailJsonStr)) return;

        JSONObject item = new JSONObject(detailJsonStr);
        String billId = item.optString("id", "");
        if (TextUtils.isEmpty(billId)) {
            billId = intent.getStringExtra(XiaoAiHookConfig.EXTRA_BILL_ID);
        }

        // 短时详情秒补去重：防止同一 billId 重复广播导致两次秒补与两次云端 AI 精排
        if (!TextUtils.isEmpty(billId) && RECENT_FALLBACK_TRANSACTIONS.isBillDetailRecentlyApplied(billId, receivedAt)) {
            logTrack(context, "[小爱详情秒补] billId=" + billId + " 近期已秒补，跳过重复广播");
            return;
        }

        // 若是自动记账接管且该 billId 已入账，直接跳过避免重复覆盖或重复提醒
        if (fromAutoBookkeeping && !TextUtils.isEmpty(billId) && XiaoAiBillStore.getLocalTxId(context, billId) > 0) {
            logTrack(context, "[小爱自动记账] billId=" + billId + " 已入账，跳过重复写入");
            return;
        }

        long amountCents = item.optLong("amount", 0L);
        if (amountCents <= 0) return;
        double amount = amountCents / 100.0;

        // 小米钱包: type=2 为支出, type=1 为收入
        int miType = item.optInt("type", 2);
        int txType = (miType == 1) ? 1 : 0;

        long timestamp = item.optLong("time", System.currentTimeMillis());
        if (timestamp <= 0) timestamp = System.currentTimeMillis();

        String rawNote = item.optString("note", "").trim();
        String miCategoryName = item.optString("categoryName", "").trim();
        int fromApp = item.optInt("fromApp", 0);
        String sourcePkg = mapFromAppToPackage(fromApp);

        // 第 1 步（<50ms 立即落库完整备注）：走本地缓存 -> 离线向量模型 -> 实时分类树匹配
        XiaoAiCategoryMatcher.MatchResult fast = XiaoAiCategoryMatcher.matchFast(
                context, txType, miCategoryName, rawNote);

        // 方案 2（半静默确认窗）：若开启了 AA 账本接管且本次为支出，弹出预选该 AA 账本的悬浮确认窗，不静默入个人账本
        long aaTakeoverLedgerId = (txType == 0)
                ? com.example.budgetapp.aa.AaQuickRecordHelper.resolveActiveTakeoverLedgerIdSync(context)
                : 0L;
        if (aaTakeoverLedgerId > 0L) {
            if (!TextUtils.isEmpty(billId)) {
                Runnable pendingTask = PENDING_AA_BASIC_POPUPS.remove(billId);
                if (pendingTask != null) {
                    MAIN_HANDLER.removeCallbacks(pendingTask);
                }
                if (!SHOWN_AA_BILL_IDS.add(billId)) {
                    logTrack(context, "[AA接管·详情段] billId=" + billId + " 已弹过确认窗，跳过重复");
                    return;
                }
            }
            if (!FloatingConfirmWindowHelper.canShowOverlay(context)) {
                logTrack(context, "[AA接管·详情段] 未授予悬浮窗权限，无法弹出 AA 确认窗");
                showQuickToast(context, "AA 接管记账需要开启悬浮窗权限");
                return;
            }
            String cleanRemark = !TextUtils.isEmpty(fast.remark) ? fast.remark : rawNote;
            com.example.budgetapp.ai.TransactionDraft draft = new com.example.budgetapp.ai.TransactionDraft();
            draft.type = 0;
            draft.amount = amount;
            draft.category = fast.category;
            draft.subCategory = fast.subCategory;
            draft.note = cleanRemark;
            draft.date = timestamp;
            draft.ledgerId = aaTakeoverLedgerId;
            FloatingConfirmWindowHelper.showDrafts(context, java.util.Collections.singletonList(draft));
            logTrack(context, String.format(Locale.CHINA,
                    "[AA接管·详情段] billId=%s ¥%.2f 分类=%s/%s 备注=%s -> 弹出 AA 确认窗 (ledgerId=%d)",
                    billId, amount, fast.category, fast.subCategory, cleanRemark, aaTakeoverLedgerId));
            return;
        }

        AppDatabase db = AppDatabase.getDatabase(context);
        int existingTxId = !TextUtils.isEmpty(billId) ? XiaoAiBillStore.getLocalTxId(context, billId) : -1;
        if (existingTxId <= 0) {
            // 跨通道去重：若近期 AI 兜底已先落库同类型同金额账单，直接复用该记录原地补全，不再新建第二条
            int recentFallbackTxId = RECENT_FALLBACK_TRANSACTIONS.findRecentMatch(
                    txType, amount, timestamp, receivedAt, 1, true);
            if (recentFallbackTxId > 0 && db.transactionDao().getByIdSync(recentFallbackTxId) != null) {
                existingTxId = recentFallbackTxId;
                if (!TextUtils.isEmpty(billId)) {
                    XiaoAiBillStore.bindBillId(context, billId, existingTxId);
                }
            }
        }
        final int targetTxId;

        if (existingTxId > 0) {
            Transaction existing = db.transactionDao().getByIdSync(existingTxId);
            if (existing != null) {
                double oldAmount = existing.amount;
                int oldType = existing.type;
                int oldAssetId = existing.assetId;

                int newAssetId = existing.assetId > 0 ? existing.assetId : resolveAssetId(context, sourcePkg, rawNote);

                existing.date = timestamp;
                existing.type = txType;
                existing.amount = amount;
                existing.category = fast.category;
                existing.subCategory = fast.subCategory;
                String cleanRemark = !TextUtils.isEmpty(fast.remark) ? fast.remark : rawNote;
                existing.note = formatNoteWithTime(timestamp, cleanRemark);
                existing.assetId = newAssetId;

                db.transactionDao().update(existing);
                targetTxId = existingTxId;

                if (oldAssetId != newAssetId || oldType != txType || Math.abs(oldAmount - amount) > 0.001) {
                    revertAssetBalanceDelta(db, oldAssetId, oldType, oldAmount);
                    applyAssetBalanceDelta(db, newAssetId, txType, amount);
                }

                BackupManager.triggerAutoUploadIfEnabled(context);
                logTrack(context, String.format(Locale.CHINA,
                        "[小爱详情秒补] billId=%s txId=%d %s ¥%.2f 分类=%s/%s 备注=%s (src=%s)",
                        billId, existingTxId, txType == 1 ? "收入" : "支出", amount,
                        existing.category, existing.subCategory, existing.note, fast.source));

                boolean wasDedupMerged = !TextUtils.isEmpty(billId) && DEDUP_MERGED_BILL_IDS.remove(billId);
                if (wasDedupMerged) {
                    com.example.budgetapp.util.TransactionDedupEngine.notifyDedupBlocked(
                            context, fromAutoBookkeeping ? "小爱自动记账" : "小爱AI记账", amount, true);
                } else {
                    BookkeepingToastHelper.show(context, fromAutoBookkeeping ? "小爱自动记账" : "小爱AI记账",
                            txType, amount, existing.category, existing.subCategory, cleanRemark);
                }
            } else {
                targetTxId = insertDetailTransaction(context, db, billId, timestamp, txType, amount, sourcePkg, rawNote, fast, fromAutoBookkeeping, receivedAt);
            }
        } else {
            targetTxId = insertDetailTransaction(context, db, billId, timestamp, txType, amount, sourcePkg, rawNote, fast, fromAutoBookkeeping, receivedAt);
        }

        if (!TextUtils.isEmpty(billId) && targetTxId > 0) {
            RECENT_FALLBACK_TRANSACTIONS.markBillDetailApplied(billId, receivedAt);
        }

        // 第 2 步（后台异步云端 AI 精排，绝不阻塞完整备注显示）
        if (!fast.confident && targetTxId > 0) {
            scheduleAsyncAiRefinement(context, targetTxId, billId, timestamp, txType, miCategoryName, rawNote);
        }
    }

    private int insertDetailTransaction(Context context, AppDatabase db, String billId, long timestamp, int txType,
                                        double amount, String sourcePkg, String rawNote,
                                        XiaoAiCategoryMatcher.MatchResult matched, boolean fromAutoBookkeeping,
                                        long receivedAt) {
        int assetId = resolveAssetId(context, sourcePkg, rawNote);
        String cleanRemark = !TextUtils.isEmpty(matched.remark) ? matched.remark : rawNote;
        String finalNote = formatNoteWithTime(timestamp, cleanRemark);

        Transaction tx = new Transaction(timestamp, txType, matched.category, amount, finalNote, "");
        tx.subCategory = matched.subCategory;
        tx.assetId = assetId;
        tx.isSettled = true;
        tx.ledgerId = com.example.budgetapp.util.LedgerManager.getDefaultLedgerIdSync(context);

        int mergedDetailId = com.example.budgetapp.util.TransactionDedupEngine.tryMergeAutoDuplicateSync(
                context, tx, "小米钱包自动记账");
        if (mergedDetailId > 0) {
            if (!TextUtils.isEmpty(billId)) {
                XiaoAiBillStore.bindBillId(context, billId, mergedDetailId);
            }
            logTrack(context, String.format(Locale.CHINA,
                    "[防重合并·钱包详情] billId=%s 命中已有账单 txId=%d ¥%.2f，已智能补全字段并跳过重复入账",
                    billId, mergedDetailId, amount));
            return mergedDetailId;
        }

        long insertedId = db.transactionDao().insertAndReturnId(tx);
        int localId = (int) insertedId;
        if (!TextUtils.isEmpty(billId) && localId > 0) {
            XiaoAiBillStore.bindBillId(context, billId, localId);
        }
        if (localId > 0) {
            RECENT_FALLBACK_TRANSACTIONS.recordSaved(localId, txType, amount, timestamp, receivedAt, false);
        }

        applyAssetBalanceDelta(db, assetId, txType, amount);
        BackupManager.triggerAutoUploadIfEnabled(context);

        String sourceTag = fromAutoBookkeeping ? "小爱自动记账" : "小爱AI记账";
        logTrack(context, String.format(Locale.CHINA,
                "[%s] billId=%s txId=%d %s ¥%.2f 分类=%s/%s 备注=%s (src=%s)",
                sourceTag, billId, localId, txType == 1 ? "收入" : "支出", amount,
                tx.category, tx.subCategory, tx.note, matched.source));

        BookkeepingToastHelper.show(context, sourceTag, txType, amount, tx.category, tx.subCategory, cleanRemark);
        return localId;
    }

    /**
     * 在独立后台线程调用用户配置的文本 AI 做语义精排，若有更优分类/备注则静默原地更新
     */
    private void scheduleAsyncAiRefinement(Context context, int txId, String billId, long timestamp,
                                           int txType, String miCategoryName, String rawNote) {
        AI_REFINE_EXECUTOR.execute(() -> {
            try {
                XiaoAiCategoryMatcher.MatchResult aiRes = XiaoAiCategoryMatcher.alignWithUserAi(
                        context, txType, miCategoryName, rawNote);
                if (aiRes == null) return;

                AppDatabase db = AppDatabase.getDatabase(context);
                Transaction current = db.transactionDao().getByIdSync(txId);
                if (current == null) return;

                String newNote = formatNoteWithTime(timestamp, !TextUtils.isEmpty(aiRes.remark) ? aiRes.remark : rawNote);
                boolean changed = !TextUtils.equals(current.category, aiRes.category)
                        || !TextUtils.equals(current.subCategory, aiRes.subCategory)
                        || !TextUtils.equals(current.note, newNote);

                if (changed) {
                    current.category = aiRes.category;
                    current.subCategory = aiRes.subCategory;
                    current.note = newNote;
                    db.transactionDao().update(current);
                    BackupManager.triggerAutoUploadIfEnabled(context);
                    logTrack(context, String.format(Locale.CHINA,
                            "[AI异步精排更新] billId=%s txId=%d 分类=%s/%s 备注=%s",
                            billId, txId, current.category, current.subCategory, current.note));
                }
            } catch (Throwable t) {
                Log.w(TAG, "Async AI refinement failed: " + t.getMessage());
            }
        });
    }

    private int resolveAssetId(Context context, String packageName, String textHint) {
        try {
            if (!TextUtils.isEmpty(packageName)) {
                String matchText = !TextUtils.isEmpty(textHint) ? textHint : packageName;
                int matched = AutoAssetManager.matchAsset(context, packageName, matchText);
                if (matched > 0) return matched;
            }
            int defaultId = new AssistantConfig(context).getDefaultAssetId();
            return Math.max(defaultId, 0);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private void applyAssetBalanceDelta(AppDatabase db, int assetId, int txType, double amount) {
        if (assetId <= 0 || amount <= 0) return;
        AssetAccount account = db.assetAccountDao().getAssetByIdSync(assetId);
        if (account == null) return;
        if (txType == 0) {
            // 支出：普通资产减少，负债增加
            if (account.type == 1) {
                account.amount += amount;
            } else {
                account.amount -= amount;
            }
        } else if (txType == 1) {
            // 收入：普通资产增加，负债减少
            if (account.type == 1) {
                account.amount -= amount;
            } else {
                account.amount += amount;
            }
        }
        account.updateTime = System.currentTimeMillis();
        db.assetAccountDao().update(account);
    }

    private void revertAssetBalanceDelta(AppDatabase db, int assetId, int txType, double amount) {
        if (assetId <= 0 || amount <= 0) return;
        AssetAccount account = db.assetAccountDao().getAssetByIdSync(assetId);
        if (account == null) return;
        if (txType == 0) {
            if (account.type == 1) {
                account.amount -= amount;
            } else {
                account.amount += amount;
            }
        } else if (txType == 1) {
            if (account.type == 1) {
                account.amount += amount;
            } else {
                account.amount -= amount;
            }
        }
        account.updateTime = System.currentTimeMillis();
        db.assetAccountDao().update(account);
    }

    private long parseSubTitleTime(String subTitle) {
        if (TextUtils.isEmpty(subTitle)) return System.currentTimeMillis();
        String[] patterns = {"yyyy年M月d日 HH:mm", "yyyy-MM-dd HH:mm", "yyyy/MM/dd HH:mm"};
        for (String p : patterns) {
            try {
                Date d = new SimpleDateFormat(p, Locale.CHINA).parse(subTitle.trim());
                if (d != null) return d.getTime();
            } catch (Exception ignored) {}
        }
        return System.currentTimeMillis();
    }

    private String mapFromAppToPackage(int fromApp) {
        switch (fromApp) {
            case 1:
                return "com.eg.android.AlipayGphone";
            case 2:
                return "com.tencent.mm";
            case 7:
                return "com.sankuai.meituan";
            case 10:
                return "com.taobao.taobao";
            default:
                return "";
        }
    }

    private String formatNoteWithTime(long timestamp, String remarkContent) {
        String timePrefix = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(timestamp));
        if (TextUtils.isEmpty(remarkContent)) {
            return timePrefix;
        }
        String trimmed = remarkContent.trim();
        // 避免重复拼接时间前缀
        if (trimmed.startsWith(timePrefix)) {
            return trimmed;
        }
        return timePrefix + " " + trimmed;
    }

    /**
     * 通过 bindService 静默拉起小米钱包导出的 MipayService（不受 Android 后台限制、零界面闪烁），
     * 并在 6 秒后自动解绑释放。
     */
    private void wakeWalletToFetchDetail(Context context, String billId, long billTimeMs) {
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
                    public void onServiceConnected(ComponentName name, IBinder service) {
                        Log.i(TAG, "Silently bound MipayService for billId=" + billId);
                    }

                    @Override
                    public void onServiceDisconnected(ComponentName name) {}
                };

                boolean bound = context.bindService(bindIntent, conn, Context.BIND_AUTO_CREATE);
                Log.i(TAG, "bindService(MipayService) result=" + bound + " billId=" + billId);
                if (bound) {
                    MAIN_HANDLER.postDelayed(() -> {
                        try {
                            context.unbindService(conn);
                        } catch (Throwable ignored) {}
                    }, 6000L);
                }
            } catch (Throwable t) {
                Log.w(TAG, "wakeWalletToFetchDetail failed: " + t.getMessage());
            }
        });
    }

    /**
     * 三指上滑未触发小爱原生记账时的截图兜底重定向：
     * - 默认（静默入库关闭）：直接拉起 AiChatActivity，展示识别出的账单确认卡片（向量优先分类 + AI 兜底）；
     * - 开启静默入库后：后台调用内置 AI（视觉优先，OCR+文本降级）+ 本地向量模型优先分类，直接静默入账并联动资产与云同步。
     */
    private void handleFallbackScreenshot(Context context, Intent intent, long receivedAt) {
        if (!XiaoAiHookConfig.isFallbackAiEnabled(context)) {
            return;
        }
        String path = intent.getStringExtra(XiaoAiHookConfig.EXTRA_SCREENSHOT_PATH);
        if (TextUtils.isEmpty(path)) return;
        java.io.File file = new java.io.File(path);
        if (!file.exists()) {
            logTrack(context, "[AI兜底] 截图文件不存在: " + path);
            return;
        }

        boolean silent = XiaoAiHookConfig.isFallbackAiSilent(context);

        com.example.budgetapp.ai.AiConfig aiConfig = com.example.budgetapp.ai.AiConfig.load(context);
        if (aiConfig == null || (!aiConfig.isVisionReady() && !aiConfig.isTextReady())) {
            logTrack(context, "[AI兜底] 未配置可用的视觉或文本模型，跳过");
            showQuickToast(context, "AI兜底失败：请先配置视觉或文本模型");
            return;
        }

        if (!silent) {
            showQuickToast(context, "未触发小爱记账，正在用内置 AI 识别...");
        }

        if (com.example.budgetapp.vector.VectorConfig.isEnabled(context)) {
            com.example.budgetapp.vector.BgeEmbedder.get(context).warmUpAsync();
        }

        try {
            byte[] imageBytes = readFileBytes(file);
            if (imageBytes == null || imageBytes.length == 0) return;

            // 截图内容 SHA-256 短时去重，防止同一张截图短时间内触发两次 AI 兜底
            String imgHash = computeSha256Hex(imageBytes);
            if (imgHash != null) {
                long nowMs = SystemClock.elapsedRealtime();
                RECENT_FALLBACK_SCREENSHOT_HASHES.entrySet().removeIf(
                        e -> nowMs - e.getValue() >= FALLBACK_SCREENSHOT_DEDUP_MS);
                Long prevTs = RECENT_FALLBACK_SCREENSHOT_HASHES.putIfAbsent(imgHash, nowMs);
                if (prevTs != null && (nowMs - prevTs) < FALLBACK_SCREENSHOT_DEDUP_MS) {
                    logTrack(context, "[AI兜底] 15秒内重复截图，已跳过重复识别");
                    return;
                }
            }

            com.example.budgetapp.ai.AiAccountingClient client = new com.example.budgetapp.ai.AiAccountingClient();
            client.setConfig(aiConfig);
            java.util.List<com.example.budgetapp.ai.TransactionDraft> drafts = null;
            String prompt = "请提取截图里的记账信息。如果截图不是消费、收支或转账账单，请直接返回空数组 []，禁止编造。";

            if (aiConfig.isVisionReady()) {
                try {
                    drafts = client.parseVisionImage(context, prompt, imageBytes, "image/jpeg");
                } catch (Exception visionErr) {
                    logTrack(context, "[AI兜底] 视觉模型失败，尝试 OCR+文本降级: " + visionErr.getMessage());
                }
            }
            if ((drafts == null || drafts.isEmpty()) && aiConfig.isTextReady()) {
                android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length);
                if (bmp != null) {
                    try {
                        com.example.budgetapp.ai.ScreenshotOcrHelper ocr = new com.example.budgetapp.ai.ScreenshotOcrHelper();
                        com.example.budgetapp.ai.OcrExtractResult ocrResult = ocr.extract(bmp);
                        if (ocrResult.hasText()) {
                            drafts = client.parseText(context, ocrResult.buildPrompt());
                        }
                    } finally {
                        bmp.recycle();
                    }
                }
            }

            if (drafts == null || drafts.isEmpty()) {
                logTrack(context, "[AI兜底] 未从截图中识别到有效账单");
                return;
            }

            // 向量模型优先分类（低置信度回退 AI），补全默认资产
            boolean subEnabled = com.example.budgetapp.util.CategoryManager.isSubCategoryEnabled(context);
            java.util.List<String> expenseCats = com.example.budgetapp.util.CategoryManager.getExpenseCategories(context);
            java.util.List<String> incomeCats = com.example.budgetapp.util.CategoryManager.getIncomeCategories(context);
            java.util.List<com.example.budgetapp.ai.TransactionDraft> validDrafts = new java.util.ArrayList<>();

            for (com.example.budgetapp.ai.TransactionDraft draft : drafts) {
                if (draft == null || draft.amount <= 0) continue;

                if (!draft.isTransfer && (draft.type == 0 || draft.type == 1)
                        && com.example.budgetapp.vector.VectorConfig.isEnabled(context)) {
                    String queryText = draft.note != null ? draft.note.trim() : "";
                    if (!queryText.isEmpty()) {
                        try {
                            com.example.budgetapp.vector.CategoryPredictor.Prediction pred =
                                    com.example.budgetapp.vector.CategoryPredictor.predict(context, queryText, draft.type);
                            if (pred != null && pred.source == 0 && !TextUtils.isEmpty(pred.category)) {
                                java.util.List<String> validParents = (draft.type == 1) ? incomeCats : expenseCats;
                                if (validParents != null && validParents.contains(pred.category)) {
                                    String aiCat = draft.category;
                                    String aiSub = draft.subCategory;
                                    draft.category = pred.category;
                                    if (subEnabled) {
                                        java.util.List<String> validSubs = com.example.budgetapp.util.CategoryManager.getSubCategories(context, pred.category);
                                        if (!TextUtils.isEmpty(pred.subCategory) && validSubs != null && validSubs.contains(pred.subCategory)) {
                                            draft.subCategory = pred.subCategory;
                                        } else if (pred.category.equals(aiCat) && !TextUtils.isEmpty(aiSub) && validSubs != null && validSubs.contains(aiSub)) {
                                            draft.subCategory = aiSub;
                                        } else {
                                            draft.subCategory = "";
                                        }
                                    } else {
                                        draft.subCategory = "";
                                    }
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }

                if (draft.assetId <= 0) {
                    draft.assetId = resolveAssetId(context, "", draft.note != null ? draft.note : "");
                }
                validDrafts.add(draft);
            }

            if (validDrafts.isEmpty()) return;

            // 跨通道去重：AI 识别耗时期间，小爱原生通道可能已将同一笔账单落库，先剔除已入账的重复草稿
            AppDatabase db = AppDatabase.getDatabase(context);
            long nowElapsed = SystemClock.elapsedRealtime();
            Map<String, Integer> nativeCheckOccurrences = new HashMap<>();
            java.util.List<com.example.budgetapp.ai.TransactionDraft> dedupedDrafts = new java.util.ArrayList<>();
            for (com.example.budgetapp.ai.TransactionDraft draft : validDrafts) {
                if (!draft.isTransfer && (draft.type == 0 || draft.type == 1)) {
                    Transaction probe = draft.toTransaction();
                    String fp = probe.type + "|" + Math.round(probe.amount * 100.0);
                    int occ = nativeCheckOccurrences.merge(fp, 1, Integer::sum);
                    int nativeTxId = RECENT_FALLBACK_TRANSACTIONS.findRecentMatch(
                            probe.type, probe.amount, probe.date, nowElapsed, occ, false);
                    if (nativeTxId > 0 && db.transactionDao().getByIdSync(nativeTxId) != null) {
                        logTrack(context, "[AI兜底] 检测到小爱原生已入账 txId=" + nativeTxId + "，跳过重复兜底");
                        com.example.budgetapp.util.TransactionDedupEngine.notifyDedupBlocked(context, "小爱AI兜底", probe.amount, false);
                        continue;
                    }
                    int mergedPreId = com.example.budgetapp.util.TransactionDedupEngine.tryMergeAutoDuplicateSync(
                            context, probe, "小爱AI兜底");
                    if (mergedPreId > 0) {
                        logTrack(context, "[防重合并·AI兜底前置] 命中已有账单 txId=" + mergedPreId + "，跳过重复弹窗/入账");
                        continue;
                    }
                }
                dedupedDrafts.add(draft);
            }
            if (dedupedDrafts.isEmpty()) return;
            validDrafts = dedupedDrafts;

            // 方案 2（半静默确认窗）：若开启了 AA 账本接管，为支出草稿预选该 AA 账本并强制弹出确认窗（即使开启了 AI 兜底静默入库）
            long aaTakeoverLedgerId = com.example.budgetapp.aa.AaQuickRecordHelper.resolveActiveTakeoverLedgerIdSync(context);
            boolean hasAaExpenseDraft = false;
            if (aaTakeoverLedgerId > 0L) {
                for (com.example.budgetapp.ai.TransactionDraft d : validDrafts) {
                    if (!d.isTransfer && d.type == 0) {
                        d.ledgerId = aaTakeoverLedgerId;
                        hasAaExpenseDraft = true;
                    }
                }
            }

            // 默认模式（不静默入库）或 AA 接管半静默模式：即时弹出无障碍同款记账确认悬浮窗
            if (!silent || hasAaExpenseDraft) {
                if (FloatingConfirmWindowHelper.canShowOverlay(context)) {
                    logTrack(context, "[AI兜底] 识别到 " + validDrafts.size() + " 笔账单，即时弹出确认悬浮窗"
                            + (hasAaExpenseDraft ? "（AA 接管预选 ledgerId=" + aaTakeoverLedgerId + "）" : ""));
                    FloatingConfirmWindowHelper.showDrafts(context, validDrafts);
                } else {
                    logTrack(context, "[AI兜底] 未授予悬浮窗权限，回退打开 AI 记账确认页");
                    MAIN_HANDLER.post(() -> {
                        try {
                            Intent chatIntent = new Intent(context, com.example.budgetapp.ui.AiChatActivity.class);
                            chatIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                            chatIntent.putExtra(XiaoAiHookConfig.EXTRA_SCREENSHOT_PATH, path);
                            context.startActivity(chatIntent);
                        } catch (Throwable t) {
                            Log.e(TAG, "Failed to open AiChatActivity fallback", t);
                        }
                    });
                }
                return;
            }

            // 静默入库模式：后台直接落库（按规范强制写入默认账本）
            long defaultLedgerId = com.example.budgetapp.util.LedgerManager.getDefaultLedgerIdSync(context);
            Map<String, Integer> occurrences = new HashMap<>();
            Map<String, Integer> fpOccurrences = new HashMap<>();
            int savedCount = 0;
            String lastSummary = "";
            for (com.example.budgetapp.ai.TransactionDraft draft : validDrafts) {
                Transaction tx = draft.toTransaction();
                tx.ledgerId = defaultLedgerId;
                long saveCheckAt = SystemClock.elapsedRealtime();
                String key = RecentFallbackTransactions.keyFor(tx);
                String entryKey = null;
                if (key != null) {
                    // 按出现次数匹配上一批账单，允许一张截图里含有相同的多笔账单。
                    entryKey = occurrences.merge(key, 1, Integer::sum) + "|" + key;
                    int previousId = RECENT_FALLBACK_TRANSACTIONS.find(entryKey, saveCheckAt);
                    if (previousId > 0 && key.equals(RecentFallbackTransactions.keyFor(
                            db.transactionDao().getByIdSync(previousId)))) {
                        logTrack(context, "[AI兜底] 跳过重复账单 txId=" + previousId);
                        com.example.budgetapp.util.TransactionDedupEngine.notifyDedupBlocked(context, "小爱AI兜底", tx.amount, false);
                        continue;
                    }
                }
                // 宽容去重：即便 AI 两次生成的备注略有差异或消费时间跨分钟边界，也按类型+金额+时间窗去重
                String fp = tx.type + "|" + Math.round(tx.amount * 100.0);
                int fpOcc = fpOccurrences.merge(fp, 1, Integer::sum);
                int recentAnyTxId = RECENT_FALLBACK_TRANSACTIONS.findRecentMatch(
                        tx.type, tx.amount, tx.date, saveCheckAt, fpOcc, null);
                if (recentAnyTxId > 0 && db.transactionDao().getByIdSync(recentAnyTxId) != null) {
                    logTrack(context, "[AI兜底] 命中近期同金额账单 txId=" + recentAnyTxId + "，跳过重复静默入账");
                    com.example.budgetapp.util.TransactionDedupEngine.notifyDedupBlocked(context, "小爱AI兜底", tx.amount, false);
                    continue;
                }
                int mergedFallbackId = com.example.budgetapp.util.TransactionDedupEngine.tryMergeAutoDuplicateSync(
                        context, tx, "小爱AI兜底入账");
                if (mergedFallbackId > 0) {
                    logTrack(context, String.format(Locale.CHINA,
                            "[防重合并·AI兜底] 命中已有账单 txId=%d ¥%.2f，已跳过重复入账",
                            mergedFallbackId, tx.amount));
                    continue;
                }
                long txId = db.runInTransaction(() -> {
                    long id = db.transactionDao().insertAndReturnId(tx);
                    if (tx.assetId > 0) {
                        AssetAccount asset = db.assetAccountDao().getAssetByIdSync(tx.assetId);
                        if (asset != null) {
                            if (tx.type == 1) asset.amount += tx.amount;
                            else if (tx.type == 0) asset.amount -= tx.amount;
                            asset.updateTime = System.currentTimeMillis();
                            db.assetAccountDao().update(asset);
                        }
                    }
                    return id;
                });
                long recordedAt = SystemClock.elapsedRealtime();
                if (entryKey != null) {
                    RECENT_FALLBACK_TRANSACTIONS.remember(entryKey, (int) txId, recordedAt);
                }
                if (txId > 0) {
                    RECENT_FALLBACK_TRANSACTIONS.recordSaved((int) txId, tx.type, tx.amount, tx.date, recordedAt, true);
                }
                savedCount++;
                String typeStr = tx.type == 1 ? "收入" : "支出";
                lastSummary = String.format(Locale.CHINA, "%s ¥%.2f [%s]", typeStr, tx.amount, formatCatLabel(tx.category, tx.subCategory));
                logTrack(context, String.format(Locale.CHINA, "[AI兜底静默入账] txId=%d %s 备注=%s", txId, lastSummary, tx.note));
            }

            if (savedCount > 0) {
                BackupManager.triggerAutoUploadIfEnabled(context);
                showQuickToast(context, savedCount == 1
                        ? "AI兜底已入账：" + lastSummary
                        : "AI兜底已入账 " + savedCount + " 笔账单");
            }
        } catch (Throwable t) {
            logTrack(context, "[AI兜底] 识别异常: " + t.getMessage());
        }
    }

    private String computeSha256Hex(byte[] data) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data);
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format(Locale.US, "%02x", b));
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private byte[] readFileBytes(java.io.File file) {
        try (java.io.FileInputStream fis = new java.io.FileInputStream(file);
             java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = fis.read(buf)) > 0) {
                baos.write(buf, 0, len);
            }
            return baos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    private String formatCatLabel(String cat, String subCat) {
        if (!TextUtils.isEmpty(subCat)) {
            return cat + "/" + subCat;
        }
        return !TextUtils.isEmpty(cat) ? cat : "未分类";
    }

    private void showQuickToast(Context context, String msg) {
        BookkeepingToastHelper.showMessage(context, msg);
    }

    private void logTrack(Context context, String msg) {
        Log.i(TAG, msg);
        AutoTrackLogManager.addLog(XiaoAiHookConfig.TARGET_VOICEASSIST_PKG, msg);
        AutoTrackLogManager.saveLogsToDisk(context);
    }
}
