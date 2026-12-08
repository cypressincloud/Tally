package com.example.budgetapp.xiaoai;

import com.example.budgetapp.database.Transaction;

import java.util.HashMap;
import java.util.Map;

final class RecentFallbackTransactions {
    private static final long WINDOW_MS = 60_000L;
    private final Map<String, Entry> saved = new HashMap<>();

    static String keyFor(Transaction tx) {
        if (tx == null || tx.note == null) return null;
        // TransactionDraft.toTransaction() 会在 AI 备注前加上消费日期和时间。
        String note = tx.note.trim().replaceAll("\\s+", " ");
        if (note.length() <= "MM-dd HH:mm".length()) return null;
        return tx.date / 60_000L + "|" + tx.type + "|" + tx.amount + "|" + tx.currencySymbol + "|" + note;
    }

    int find(String key, long receivedAt) {
        saved.values().removeIf(entry -> receivedAt - entry.receivedAt >= WINDOW_MS);
        Entry entry = saved.get(key);
        return entry == null ? -1 : entry.transactionId;
    }

    void remember(String key, int transactionId, long receivedAt) {
        saved.put(key, new Entry(transactionId, receivedAt));
    }

    private static final class Entry {
        final int transactionId;
        final long receivedAt;

        Entry(int transactionId, long receivedAt) {
            this.transactionId = transactionId;
            this.receivedAt = receivedAt;
        }
    }
}
