package com.example.budgetapp.miuix.record

import androidx.compose.runtime.Immutable
import com.example.budgetapp.database.Transaction
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private val overtimeHoursPattern = Regex("时长:\\s*([0-9.]+)\\s*小时")

@Immutable
internal data class RecordDayBudget(val limit: Double, val spent: Double) {
    val exceeded get() = spent > limit
    val progress get() = (spent / limit).coerceIn(0.0, 1.0).toFloat()
}

internal fun recordDayBudget(
    date: LocalDate,
    monthlyBudgets: Map<YearMonth, Float>,
    totals: RecordCalendarTotals?,
): RecordDayBudget? {
    val monthly = monthlyBudgets[YearMonth.from(date)] ?: return null
    if (!monthly.isFinite() || monthly <= 0f) return null
    return RecordDayBudget(monthly.toDouble() / date.lengthOfMonth(), totals?.budgetExpense ?: 0.0)
}

@Immutable
internal class RecordCalendarTotals {
    var income = 0.0
        private set
    var expense = 0.0
        private set
    var budgetExpense = 0.0
        private set
    var overtimePay = 0.0
        private set
    var overtimeHours = 0.0
        private set
    val balance get() = income - expense

    fun lerpTo(target: RecordCalendarTotals, fraction: Float): RecordCalendarTotals {
        val f = fraction.coerceIn(0f, 1f).toDouble()
        return RecordCalendarTotals().also { out ->
            out.income = income + (target.income - income) * f
            out.expense = expense + (target.expense - expense) * f
            out.budgetExpense = budgetExpense + (target.budgetExpense - budgetExpense) * f
            out.overtimePay = overtimePay + (target.overtimePay - overtimePay) * f
            out.overtimeHours = overtimeHours + (target.overtimeHours - overtimeHours) * f
        }
    }

    fun add(tx: Transaction, hours: Double, context: android.content.Context? = null) {
        if (tx.type == 2 || tx.category == "资产互转") return
        val convert: (Double) -> Double = { amt ->
            if (context != null) {
                com.example.budgetapp.util.ExchangeRateManager.convertToDefaultCurrencyIfNeeded(
                    context, amt, tx.currencySymbol
                )
            } else amt
        }
        when {
            tx.type == 0 -> {
                val net = convert(tx.effectiveAmount)
                expense += net
                if (tx.isSettled && !tx.excludeFromBudget) budgetExpense += net
            }
            tx.type == 1 && tx.category == "加班" -> {
                overtimePay += convert(tx.amount)
                overtimeHours += hours
            }
            tx.type == 1 -> income += convert(tx.amount)
        }
    }
}

@Immutable
internal class RecordCalendarLedger private constructor(
    val billsByDay: Map<LocalDate, List<Transaction>>,
    val dailyTotals: Map<LocalDate, RecordCalendarTotals>,
    val monthlyTotals: Map<YearMonth, RecordCalendarTotals>,
) {
    companion object {
        val Empty = RecordCalendarLedger(emptyMap(), emptyMap(), emptyMap())

        fun from(
            transactions: List<Transaction>,
            zone: ZoneId,
            context: android.content.Context? = null,
        ): RecordCalendarLedger {
            val bills = mutableMapOf<LocalDate, MutableList<Transaction>>()
            val days = mutableMapOf<LocalDate, RecordCalendarTotals>()
            val months = mutableMapOf<YearMonth, RecordCalendarTotals>()
            for (tx in transactions) {
                val date = Instant.ofEpochMilli(tx.date).atZone(zone).toLocalDate()
                val overtimeHours = if (tx.type == 1 && tx.category == "加班") {
                    overtimeHoursPattern.find(tx.note.orEmpty())?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
                } else 0.0
                bills.getOrPut(date) { mutableListOf() }.add(tx)
                days.getOrPut(date, ::RecordCalendarTotals).add(tx, overtimeHours, context)
                months.getOrPut(YearMonth.from(date), ::RecordCalendarTotals).add(tx, overtimeHours, context)
            }
            return RecordCalendarLedger(bills, days, months)
        }
    }
}
