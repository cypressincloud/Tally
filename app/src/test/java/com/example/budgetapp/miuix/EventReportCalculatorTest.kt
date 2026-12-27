package com.example.budgetapp.miuix

import com.example.budgetapp.aa.AaSplitCalculator
import com.example.budgetapp.database.LedgerEntity
import com.example.budgetapp.database.LedgerMemberEntity
import com.example.budgetapp.database.SplitExpenseEntity
import com.example.budgetapp.database.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class EventReportCalculatorTest {

    private fun millisOf(year: Int, month: Int, day: Int, hour: Int): Long {
        return LocalDateTime.of(year, month, day, hour, 0, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    }

    @Test
    fun buildForTag_aggregatesDaysCategoriesAndTopBill() {
        val txs = listOf(
            Transaction(millisOf(2026, 5, 1, 9), 0, "交通", 680.0, "机票", "往返机票 #日本行"),
            Transaction(millisOf(2026, 5, 1, 19), 0, "餐饮", 180.0, "拉面", "一兰拉面 #日本行"),
            Transaction(millisOf(2026, 5, 3, 12), 0, "住宿", 1200.0, "酒店", "新宿酒店两晚 #日本行")
        )
        val report = EventReportCalculator.buildForTag("日本行", txs, "¥")
        assertFalse(report.isAaMode)
        assertEquals("#日本行", report.title)
        assertEquals(3, report.spanDays)
        assertEquals(3, report.billCount)
        assertEquals(2060.0, report.totalExpense, 0.001)
        assertEquals(3, report.categories.size)
        assertEquals("住宿", report.categories[0].category)
        assertNotNull(report.topExpense)
        assertEquals(1200.0, report.topExpense!!.amount, 0.001)
        assertEquals(2, report.dayGroups.size)
        assertEquals(1, report.dayGroups[0].dayIndex)
        assertEquals(2, report.dayGroups[0].entries.size)
    }

    @Test
    fun buildForAaLedger_computesPerPersonAndSettlement() {
        val ledger = LedgerEntity().apply { id = 9L; name = "川西自驾"; type = LedgerEntity.TYPE_AA }
        val members = listOf(
            LedgerMemberEntity().apply { memberId = "a"; nickname = "小王" },
            LedgerMemberEntity().apply { memberId = "b"; nickname = "小李" }
        )
        val expenses = listOf(
            SplitExpenseEntity().apply {
                payerId = "a"
                title = "租车"
                category = "交通"
                totalAmount = 60000L
                expenseDate = millisOf(2026, 10, 1, 10)
                sharesJson = AaSplitCalculator.serializeShares(AaSplitCalculator.splitEqual(60000L, listOf("a", "b")))
            },
            SplitExpenseEntity().apply {
                payerId = "b"
                title = "牦牛肉火锅"
                category = "餐饮"
                totalAmount = 20000L
                expenseDate = millisOf(2026, 10, 2, 18)
                sharesJson = AaSplitCalculator.serializeShares(AaSplitCalculator.splitEqual(20000L, listOf("a", "b")))
            }
        )
        val report = EventReportCalculator.buildForAaLedger(ledger, members, expenses, "¥")
        assertTrue(report.isAaMode)
        assertEquals("川西自驾", report.title)
        assertEquals(800.0, report.totalExpense, 0.001)
        assertEquals(400.0, report.perPersonAverage, 0.001)
        assertEquals(2, report.memberCount)
        assertEquals(1, report.transfers.size)
        assertEquals("小李", report.transfers[0].fromName)
        assertEquals("小王", report.transfers[0].toName)
        assertEquals(200.0, report.transfers[0].amount, 0.001)
        assertEquals("租车", report.topExpense?.title)
        assertEquals(2, report.dayGroups.size)
    }
}
