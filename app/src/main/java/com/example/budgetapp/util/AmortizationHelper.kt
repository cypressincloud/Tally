package com.example.budgetapp.util

import com.example.budgetapp.database.Transaction
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * 大额支出按月摊销计算工具：
 * 在统计模块切换至「摊销视角」时，将 amortizeMonths >= 2 的支出均摊到 [消费当月, 消费当月 + N - 1] 各月。
 */
object AmortizationHelper {

    @JvmStatic
    fun applyAmortizationView(
        periodTransactions: List<Transaction>,
        allAmortizedExpenses: List<Transaction>,
        mode: Int,
        periodDate: LocalDate
    ): List<Transaction> {
        // 周视图保持现金流视角，避免按日拆解过于零碎
        if (mode == 2) return periodTransactions

        val zone = ZoneId.systemDefault()
        val result = ArrayList<Transaction>(periodTransactions.size + allAmortizedExpenses.size)
        for (tx in periodTransactions) {
            if (!tx.isAmortized()) {
                result.add(tx)
            }
        }

        if (mode == 1) {
            val targetYm = YearMonth.from(periodDate)
            for (tx in allAmortizedExpenses) {
                if (!tx.isAmortized()) continue
                val eff = tx.effectiveAmount
                if (eff <= 0.004) continue
                val origZdt = Instant.ofEpochMilli(tx.date).atZone(zone)
                val startYm = YearMonth.from(origZdt.toLocalDate())
                val diff = ChronoUnit.MONTHS.between(startYm, targetYm)
                if (diff in 0L until tx.amortizeMonths.toLong()) {
                    val share = eff / tx.amortizeMonths.toDouble()
                    val clampedDay = origZdt.dayOfMonth.coerceAtMost(targetYm.lengthOfMonth())
                    val virtualMillis = LocalDateTime.of(
                        targetYm.year, targetYm.monthValue, clampedDay,
                        origZdt.hour, origZdt.minute, origZdt.second
                    ).atZone(zone).toInstant().toEpochMilli()
                    result.add(cloneWithAmortizedShare(tx, share, virtualMillis))
                }
            }
        } else if (mode == 0) {
            val targetYear = periodDate.year
            for (tx in allAmortizedExpenses) {
                if (!tx.isAmortized()) continue
                val eff = tx.effectiveAmount
                if (eff <= 0.004) continue
                val origZdt = Instant.ofEpochMilli(tx.date).atZone(zone)
                val startYm = YearMonth.from(origZdt.toLocalDate())
                val share = eff / tx.amortizeMonths.toDouble()
                for (m in 1..12) {
                    val ym = YearMonth.of(targetYear, m)
                    val diff = ChronoUnit.MONTHS.between(startYm, ym)
                    if (diff in 0L until tx.amortizeMonths.toLong()) {
                        val clampedDay = origZdt.dayOfMonth.coerceAtMost(ym.lengthOfMonth())
                        val virtualMillis = LocalDateTime.of(
                            ym.year, ym.monthValue, clampedDay,
                            origZdt.hour, origZdt.minute, origZdt.second
                        ).atZone(zone).toInstant().toEpochMilli()
                        result.add(cloneWithAmortizedShare(tx, share, virtualMillis))
                    }
                }
            }
        }
        return result
    }

    private fun cloneWithAmortizedShare(src: Transaction, shareAmount: Double, virtualDate: Long): Transaction {
        return Transaction(virtualDate, src.type, src.category, shareAmount, src.note, src.remark).apply {
            id = src.id
            assetId = src.assetId
            currencySymbol = src.currencySymbol
            subCategory = src.subCategory
            targetObject = src.targetObject
            photoPath = src.photoPath
            excludeFromBudget = src.excludeFromBudget
            isSettled = src.isSettled
            recurringRuleId = src.recurringRuleId
            scheduledExecuteTime = src.scheduledExecuteTime
            ledgerId = src.ledgerId
            reimburseStatus = src.reimburseStatus
            reimbursedAmount = 0.0 // shareAmount 已按 effectiveAmount 均摊，避免二次扣除
            reimburseTime = src.reimburseTime
            reimburseAssetId = src.reimburseAssetId
            amortizeMonths = src.amortizeMonths
        }
    }
}
