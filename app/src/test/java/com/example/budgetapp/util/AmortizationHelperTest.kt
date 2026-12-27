package com.example.budgetapp.util

import com.example.budgetapp.database.Transaction
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class AmortizationHelperTest {

    private fun millisOf(year: Int, month: Int, day: Int): Long {
        return LocalDateTime.of(year, month, day, 10, 0, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    }

    @Test
    fun monthlyView_spreadsAmortizedExpenseAndClampsDay() {
        // Bought a 1200 yuan item on Jan 31, amortized over 3 months -> 400/month in Jan, Feb (28), Mar
        val bigTx = Transaction(millisOf(2026, 1, 31), 0, "数码", 1200.0, "耳机", "").apply {
            amortizeMonths = 3
        }
        val normalTx = Transaction(millisOf(2026, 2, 10), 0, "餐饮", 35.0, "午饭", "")

        val febResult = AmortizationHelper.applyAmortizationView(
            periodTransactions = listOf(normalTx),
            allAmortizedExpenses = listOf(bigTx),
            mode = 1,
            periodDate = LocalDate.of(2026, 2, 1)
        )
        assertEquals(2, febResult.size)
        val amortizedInFeb = febResult.first { it.category == "数码" }
        assertEquals(400.0, amortizedInFeb.amount, 0.001)
        val febDate = Instant.ofEpochMilli(amortizedInFeb.date).atZone(ZoneId.systemDefault()).toLocalDate()
        assertEquals(LocalDate.of(2026, 2, 28), febDate)

        // April (month 4) is outside the 3-month window
        val aprResult = AmortizationHelper.applyAmortizationView(
            periodTransactions = emptyList(),
            allAmortizedExpenses = listOf(bigTx),
            mode = 1,
            periodDate = LocalDate.of(2026, 4, 1)
        )
        assertEquals(0, aprResult.size)
    }

    @Test
    fun yearlyView_handlesCrossYearAmortization() {
        // Nov 2025, 4 months -> Nov 2025, Dec 2025, Jan 2026, Feb 2026 (2 shares in 2026)
        val tx = Transaction(millisOf(2025, 11, 15), 0, "保险", 400.0, "年险", "").apply {
            amortizeMonths = 4
        }
        val year2026 = AmortizationHelper.applyAmortizationView(
            periodTransactions = emptyList(),
            allAmortizedExpenses = listOf(tx),
            mode = 0,
            periodDate = LocalDate.of(2026, 6, 1)
        )
        assertEquals(2, year2026.size)
        assertEquals(200.0, year2026.sumOf { it.amount }, 0.001)
    }

    @Test
    fun weekView_keepsCashflowUnchanged() {
        val tx = Transaction(millisOf(2026, 1, 15), 0, "数码", 600.0, "", "").apply {
            amortizeMonths = 6
        }
        val weekResult = AmortizationHelper.applyAmortizationView(
            periodTransactions = listOf(tx),
            allAmortizedExpenses = listOf(tx),
            mode = 2,
            periodDate = LocalDate.of(2026, 1, 15)
        )
        assertEquals(1, weekResult.size)
        assertEquals(600.0, weekResult[0].amount, 0.001)
    }
}
