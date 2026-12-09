package com.example.budgetapp.miuix.record

import com.example.budgetapp.database.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class RecordCalendarTest {
    @Test
    fun selectedDateLabelUsesCalendarDaysAndHidesForToday() {
        val today = LocalDate.of(2026, 12, 30)
        assertNull(relativeCalendarDateLabel(today, today))
        assertEquals("3天后", relativeCalendarDateLabel(today, LocalDate.of(2027, 1, 2)))
        assertEquals("4天前", relativeCalendarDateLabel(today, LocalDate.of(2026, 12, 26)))
    }

    @Test
    fun upwardDragMustEndAtWeekBeforeAnotherDragScrollsBills() {
        val drag = CalendarDrag()
        assertEquals(CalendarDragTarget.CALENDAR, drag.route(false, false, -100f))
        assertEquals(CalendarDragTarget.CALENDAR, drag.route(true, false, -100f))
        assertEquals(CalendarDragTarget.CALENDAR, drag.finish())
        assertEquals(CalendarDragTarget.BILLS, drag.route(true, false, -100f))
    }

    @Test
    fun downwardDragMustEndAtTopOfBillsBeforeAnotherDragExpandsCalendar() {
        val drag = CalendarDrag()
        assertEquals(CalendarDragTarget.BILLS, drag.route(true, true, 100f))
        assertEquals(CalendarDragTarget.BILLS, drag.route(true, false, 100f))
        assertEquals(CalendarDragTarget.BILLS, drag.finish())
        assertEquals(CalendarDragTarget.CALENDAR, drag.route(true, false, 100f))
    }

    @Test
    fun dragCanCrossMonthInEitherDirectionAndReturnsUnconsumedDistance() {
        val anchors = CalendarAnchors(56, 280, 620)
        val motion = CalendarMotion(anchors, CalendarMode.STRETCHED)

        assertEquals(-60f, motion.drag(-60f), 0f)
        assertEquals(CalendarMode.STRETCHED, anchors.closest(motion.height))
        assertEquals(-504f, motion.drag(-520f), 0f)
        assertEquals(CalendarMode.WEEK, anchors.closest(motion.height))
        assertEquals(560f, motion.drag(560f), 0f)
        assertEquals(CalendarMode.STRETCHED, anchors.closest(motion.height))
    }

    @Test
    fun naturalMonthRowsAndCrossYearWeekUseMondayAsTheBoundary() {
        assertEquals(4, monthRows(YearMonth.of(2027, 2)))
        assertEquals(5, monthRows(YearMonth.of(2026, 12)))
        assertEquals(6, monthRows(YearMonth.of(2026, 11)))
        assertEquals(LocalDate.of(2026, 12, 28), weekStart(LocalDate.of(2027, 1, 1)))
    }

    @Test
    fun monthRowsFillTheSameHeightWithTighterSpacingWhenThereAreMoreWeeks() {
        val height = 340f
        val spacings = (4..6).map { rows ->
            val spacing = calendarRowSpacing(height, rows)
            assertEquals(height, rows * spacing, 0.001f)
            spacing
        }
        assertTrue(spacings[0] > spacings[1])
        assertTrue(spacings[1] > spacings[2])
        assertEquals(68f, spacings[1], 0f)
    }

    @Test
    fun rowsAboveAndBelowSelectedWeekReachTheFoldTogether() {
        val monthHeight = 340f
        val weekHeight = 56f
        for (rows in 4..6) {
            val spacing = calendarRowSpacing(monthHeight, rows)
            for (selected in 1 until rows - 1) {
                fun top(row: Int, progress: Float) =
                    foldedCalendarRowTop(row, selected, spacing, weekHeight, progress)

                assertEquals(selected * spacing, top(selected, 0f), 0.001f)
                for (progress in listOf(0.25f, 0.5f, 0.75f, 0.99f)) {
                    val panelHeight = monthHeight + (weekHeight - monthHeight) * progress
                    assertTrue(top(selected - 1, progress) + weekHeight > 0f)
                    assertTrue(top(selected + 1, progress) < panelHeight)
                    assertTrue(top(selected - 1, progress) + weekHeight <= top(selected, progress))
                    assertTrue(top(selected, progress) + weekHeight <= top(selected + 1, progress))
                }
                assertEquals(-weekHeight, top(selected - 1, 1f), 0.001f)
                assertEquals(0f, top(selected, 1f), 0.001f)
                assertEquals(weekHeight, top(selected + 1, 1f), 0.001f)
            }
        }
    }

    @Test
    fun billsAreGroupedByLocalDateAndTotalsStayInTheirMonth() {
        val zone = ZoneId.of("Asia/Hong_Kong")
        val firstDate = LocalDate.of(2026, 11, 30)
        val secondDate = LocalDate.of(2026, 12, 1)
        fun transaction(date: LocalDate, type: Int, category: String, amount: Double, note: String) =
            Transaction(date.atStartOfDay(zone).toInstant().toEpochMilli(), type, category, amount, note)

        val ledger = RecordCalendarLedger.from(
            listOf(
                transaction(firstDate, 0, "餐饮", 15.0, ""),
                transaction(secondDate, 1, "加班", 90.0, "时长: 2.5 小时"),
                transaction(secondDate, 2, "资产互转", 100.0, ""),
            ),
            zone
        )

        assertEquals(1, ledger.billsByDay.getValue(firstDate).size)
        assertEquals(2, ledger.billsByDay.getValue(secondDate).size)
        assertEquals(-15.0, ledger.monthlyTotals.getValue(YearMonth.from(firstDate)).balance, 0.0)
        val december = ledger.monthlyTotals.getValue(YearMonth.from(secondDate))
        assertEquals(0.0, december.balance, 0.0)
        assertEquals(90.0, december.overtimePay, 0.0)
        assertEquals(2.5, december.overtimeHours, 0.0)
    }

    @Test
    fun dailyBudgetUsesSettledEligibleExpensesAndActualMonthLength() {
        val zone = ZoneId.of("Asia/Hong_Kong")
        val date = LocalDate.of(2028, 2, 10)
        val timestamp = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val ledger = RecordCalendarLedger.from(
            listOf(
                Transaction(timestamp, 0, "餐饮", 115.0),
                Transaction(timestamp, 0, "购物", 200.0).apply { excludeFromBudget = true },
                Transaction(timestamp, 0, "周期账单", 500.0).apply { isSettled = false },
                Transaction(timestamp, 0, "资产互转", 900.0),
                Transaction(timestamp, 1, "工资", 1000.0)
            ),
            zone
        )
        val monthlyBudgets = mapOf(YearMonth.from(date) to 2900f)
        val budget = requireNotNull(recordDayBudget(date, monthlyBudgets, ledger.dailyTotals[date]))

        assertEquals(100.0, budget.limit, 0.0)
        assertEquals(115.0, budget.spent, 0.0)
        assertTrue(budget.exceeded)
        assertEquals(1f, budget.progress, 0f)
        assertEquals(0.0, requireNotNull(recordDayBudget(date.plusDays(1), monthlyBudgets, null)).spent, 0.0)
        assertEquals(null, recordDayBudget(date.minusMonths(1), monthlyBudgets, null))
    }
}
