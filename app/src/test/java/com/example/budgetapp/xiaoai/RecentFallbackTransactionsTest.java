package com.example.budgetapp.xiaoai;

import com.example.budgetapp.database.Transaction;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class RecentFallbackTransactionsTest {
    @Test
    public void matchesRepeatedBillAcrossFallbackRequests() {
        RecentFallbackTransactions recent = new RecentFallbackTransactions();
        Transaction first = bill(120_000L, "12-08 21:04 益禾堂惊喜券包");
        Transaction second = bill(123_000L, "12-08 21:04  益禾堂惊喜券包");
        second.category = "购物";

        recent.remember(RecentFallbackTransactions.keyFor(first), 1284, 1_000L);

        assertEquals(1284, recent.find(RecentFallbackTransactions.keyFor(second), 13_268L));
        assertEquals(-1, recent.find(RecentFallbackTransactions.keyFor(second), 61_000L));
    }

    @Test
    public void distinguishesDifferentBills() {
        Transaction first = bill(120_000L, "12-08 21:04 益禾堂惊喜券包");
        Transaction later = bill(180_000L, "12-08 21:05 益禾堂惊喜券包");
        Transaction other = bill(120_000L, "12-08 21:04 红茶");

        assertNotEquals(RecentFallbackTransactions.keyFor(first), RecentFallbackTransactions.keyFor(later));
        assertNotEquals(RecentFallbackTransactions.keyFor(first), RecentFallbackTransactions.keyFor(other));
        assertNull(RecentFallbackTransactions.keyFor(bill(120_000L, "12-08 21:04 ")));
    }

    @Test
    public void deduplicatesAcrossFallbackAndXiaoAiNativeChannels() {
        RecentFallbackTransactions recent = new RecentFallbackTransactions();
        // 模拟 AI 兜底先在 17:50 记下一笔 5.00 元，88ms 后小爱原生通道（17:49）到达
        long fallbackTxDate = 1_700_000_060_000L;
        long nativeTxDate = 1_700_000_000_000L; // 相差 1 分钟，跨分钟边界
        recent.recordSaved(1302, 0, 5.00, fallbackTxDate, 10_000L, true);

        assertEquals(1302, recent.findRecentMatch(0, 5.00, nativeTxDate, 10_088L, 1, true));
        assertEquals(-1, recent.findRecentMatch(0, 5.00, nativeTxDate, 10_088L, 1, false));
        // 超过 2 分钟接收窗口则不再命中
        assertEquals(-1, recent.findRecentMatch(0, 5.00, nativeTxDate, 130_001L, 1, true));
    }

    @Test
    public void deduplicatesDuplicateBillDetailWithinWindow() {
        RecentFallbackTransactions recent = new RecentFallbackTransactions();
        assertFalse(recent.isBillDetailRecentlyApplied("3858990707633029144", 1_000L));
        recent.markBillDetailApplied("3858990707633029144", 1_000L);
        assertTrue(recent.isBillDetailRecentlyApplied("3858990707633029144", 1_089L));
        assertFalse(recent.isBillDetailRecentlyApplied("3858990707633029144", 61_000L));
    }

    private Transaction bill(long date, String note) {
        return new Transaction(date, 0, "餐饮", 0.90, note);
    }
}
