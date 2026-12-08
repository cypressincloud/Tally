package com.example.budgetapp.xiaoai;

import com.example.budgetapp.database.Transaction;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;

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

    private Transaction bill(long date, String note) {
        return new Transaction(date, 0, "餐饮", 0.90, note);
    }
}
