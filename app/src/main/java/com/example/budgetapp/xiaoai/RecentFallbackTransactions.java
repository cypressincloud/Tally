package com.example.budgetapp.xiaoai;

import com.example.budgetapp.database.Transaction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

final class RecentFallbackTransactions {
    private static final long WINDOW_MS = 60_000L;
    private static final long CROSS_CHANNEL_WINDOW_MS = 120_000L;
    private static final long TX_TIME_TOLERANCE_MS = 180_000L;
    private static final long DETAIL_DEDUP_WINDOW_MS = 60_000L;

    private final Map<String, Entry> saved = new HashMap<>();
    private final List<SavedRecord> recentRecords = new ArrayList<>();
    private final Map<String, Long> appliedDetailBillIds = new HashMap<>();

    static String keyFor(Transaction tx) {
        if (tx == null || tx.note == null) return null;
        // TransactionDraft.toTransaction() 会在 AI 备注前加上消费日期和时间。
        String note = tx.note.trim().replaceAll("\\s+", " ");
        if (note.length() <= "MM-dd HH:mm".length()) return null;
        return tx.date / 60_000L + "|" + tx.type + "|" + tx.amount + "|" + tx.currencySymbol + "|" + note;
    }

    synchronized int find(String key, long receivedAt) {
        saved.values().removeIf(entry -> receivedAt - entry.receivedAt >= WINDOW_MS);
        Entry entry = saved.get(key);
        return entry == null ? -1 : entry.transactionId;
    }

    synchronized void remember(String key, int transactionId, long receivedAt) {
        saved.put(key, new Entry(transactionId, receivedAt));
    }

    /**
     * 记录一次实际落库（或已弹窗）的交易指纹，用于小爱原生通道与 AI 兜底通道之间的跨通道去重。
     */
    synchronized void recordSaved(int transactionId, int type, double amount, long txDateMs, long receivedAt, boolean fromFallback) {
        pruneRecords(receivedAt);
        recentRecords.add(new SavedRecord(transactionId, type, amount, txDateMs, receivedAt, fromFallback));
    }

    /**
     * 查找近期（2 分钟内）同类型、同金额且消费时间相差 <= 3 分钟的第 occurrenceIndex 条记录。
     * @param onlyFromFallback null 表示不限来源；true 仅查 AI 兜底记录；false 仅查小爱原生记录。
     */
    synchronized int findRecentMatch(int type, double amount, long txDateMs, long receivedAt, int occurrenceIndex, Boolean onlyFromFallback) {
        pruneRecords(receivedAt);
        int matchedCount = 0;
        for (SavedRecord record : recentRecords) {
            if (onlyFromFallback != null && record.fromFallback != onlyFromFallback) continue;
            if (record.type != type) continue;
            if (Math.abs(record.amount - amount) >= 0.005) continue;
            if (Math.abs(record.txDateMs - txDateMs) > TX_TIME_TOLERANCE_MS) continue;
            matchedCount++;
            if (matchedCount >= occurrenceIndex) {
                return record.transactionId;
            }
        }
        return -1;
    }

    synchronized boolean isBillDetailRecentlyApplied(String billId, long nowElapsedMs) {
        if (billId == null || billId.isEmpty()) return false;
        Iterator<Map.Entry<String, Long>> it = appliedDetailBillIds.entrySet().iterator();
        while (it.hasNext()) {
            if (nowElapsedMs - it.next().getValue() >= DETAIL_DEDUP_WINDOW_MS) {
                it.remove();
            }
        }
        Long ts = appliedDetailBillIds.get(billId);
        return ts != null && (nowElapsedMs - ts) < DETAIL_DEDUP_WINDOW_MS;
    }

    synchronized void markBillDetailApplied(String billId, long nowElapsedMs) {
        if (billId == null || billId.isEmpty()) return;
        appliedDetailBillIds.put(billId, nowElapsedMs);
    }

    private void pruneRecords(long nowElapsedMs) {
        recentRecords.removeIf(r -> nowElapsedMs - r.receivedAt >= CROSS_CHANNEL_WINDOW_MS);
    }

    private static final class Entry {
        final int transactionId;
        final long receivedAt;

        Entry(int transactionId, long receivedAt) {
            this.transactionId = transactionId;
            this.receivedAt = receivedAt;
        }
    }

    private static final class SavedRecord {
        final int transactionId;
        final int type;
        final double amount;
        final long txDateMs;
        final long receivedAt;
        final boolean fromFallback;

        SavedRecord(int transactionId, int type, double amount, long txDateMs, long receivedAt, boolean fromFallback) {
            this.transactionId = transactionId;
            this.type = type;
            this.amount = amount;
            this.txDateMs = txDateMs;
            this.receivedAt = receivedAt;
            this.fromFallback = fromFallback;
        }
    }
}
