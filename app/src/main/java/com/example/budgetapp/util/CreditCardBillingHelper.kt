package com.example.budgetapp.util

import android.graphics.Color
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.max

/**
 * 信用卡 / 花呗 / 白条 账单日与还款日计算引擎。
 * 支持两种还款日模式：
 * - repaymentDayType == 0：每月固定还款日（1~28 日）
 * - repaymentDayType == 1：账单日后固定 N 天（1~45 天）
 */
object CreditCardBillingHelper {

    const val REPAY_TYPE_FIXED_DAY = 0
    const val REPAY_TYPE_DAYS_AFTER_BILL = 1

    const val DEFAULT_HIGHLIGHT_HEX = "#FF9500"
    const val DEFAULT_BILLING_HIGHLIGHT_HEX = "#3478F6"

    @JvmField
    val PRESET_HIGHLIGHT_COLORS: List<Pair<String, String>> = listOf(
        "#FF9500" to "暖橙",
        "#FF5A5F" to "珊瑚红",
        "#E5A100" to "琥珀金",
        "#3478F6" to "晴空蓝",
        "#7B61FF" to "紫罗兰",
        "#00A896" to "湖水青"
    )

    data class BillingSummary(
        val statementDue: Double,
        val unbilledAmount: Double,
        val totalDebt: Double,
        val nextRepaymentDate: LocalDate,
        val daysUntilRepayment: Int,
        val nextBillingDate: LocalDate,
        val creditLimit: Double,
        val availableCredit: Double,
        val usageRatio: Float,
        val isSettledCurrentBill: Boolean
    )

    @JvmStatic
    fun resolveRepaymentHighlightHex(account: AssetAccount?): String {
        val raw = account?.repaymentHighlightColor?.trim().orEmpty()
        val first = raw.substringBefore('|').trim()
        return if (first.isNotEmpty()) {
            if (first.startsWith("#")) first else "#$first"
        } else {
            DEFAULT_HIGHLIGHT_HEX
        }
    }

    @JvmStatic
    fun resolveBillingHighlightHex(account: AssetAccount?): String {
        val raw = account?.repaymentHighlightColor?.trim().orEmpty()
        val second = if (raw.contains('|')) raw.substringAfter('|').trim() else ""
        return if (second.isNotEmpty()) {
            if (second.startsWith("#")) second else "#$second"
        } else {
            DEFAULT_BILLING_HIGHLIGHT_HEX
        }
    }

    @JvmStatic
    fun encodeHighlightColors(repayHex: String, billHex: String): String {
        val r = repayHex.trim().ifEmpty { DEFAULT_HIGHLIGHT_HEX }.let { if (it.startsWith("#")) it else "#$it" }
        val b = billHex.trim().ifEmpty { DEFAULT_BILLING_HIGHLIGHT_HEX }.let { if (it.startsWith("#")) it else "#$it" }
        return "$r|$b"
    }

    @JvmStatic
    fun resolveHighlightColorInt(account: AssetAccount?): Int {
        val hex = resolveRepaymentHighlightHex(account)
        try {
            return Color.parseColor(hex)
        } catch (_: Throwable) {
        }
        return Color.parseColor(DEFAULT_HIGHLIGHT_HEX)
    }

    @JvmStatic
    fun resolveBillingHighlightColorInt(account: AssetAccount?): Int {
        val hex = resolveBillingHighlightHex(account)
        try {
            return Color.parseColor(hex)
        } catch (_: Throwable) {
        }
        return Color.parseColor(DEFAULT_BILLING_HIGHLIGHT_HEX)
    }

    @JvmStatic
    fun formatRuleShortText(account: AssetAccount): String {
        if (!account.hasCreditBillingConfig()) return ""
        return if (account.repaymentDayType == REPAY_TYPE_DAYS_AFTER_BILL) {
            "每月${account.billingDay}日出账 · 出账后${account.repaymentDayValue}天还款"
        } else {
            "每月${account.billingDay}日出账 · 每月${account.repaymentDayValue}日还款"
        }
    }

    /**
     * 计算指定账单日对应的还款日。
     */
    @JvmStatic
    fun computeRepaymentDateForBill(
        billDate: LocalDate,
        repaymentDayType: Int,
        repaymentDayValue: Int
    ): LocalDate {
        return if (repaymentDayType == REPAY_TYPE_DAYS_AFTER_BILL) {
            billDate.plusDays(repaymentDayValue.coerceIn(1, 60).toLong())
        } else {
            val fixedDay = repaymentDayValue.coerceIn(1, 31)
            val targetYm = if (fixedDay <= billDate.dayOfMonth) {
                YearMonth.from(billDate).plusMonths(1)
            } else {
                YearMonth.from(billDate)
            }
            targetYm.atDay(fixedDay.coerceAtMost(targetYm.lengthOfMonth()))
        }
    }

    /**
     * 获取指定年月中，每一天（dayOfMonth -> 账户列表）对应的账单日映射，供日历 O(1) 渲染。
     */
    @JvmStatic
    fun getBillingMapForMonth(
        year: Int,
        month: Int,
        accounts: List<AssetAccount>?
    ): Map<Int, List<AssetAccount>> {
        if (accounts.isNullOrEmpty()) return emptyMap()
        val targetYm = YearMonth.of(year, month)
        val result = LinkedHashMap<Int, MutableList<AssetAccount>>()

        for (acc in accounts) {
            if (!acc.hasCreditBillingConfig()) continue
            val billDay = acc.billingDay.coerceIn(1, 31).coerceAtMost(targetYm.lengthOfMonth())
            val list = result.getOrPut(billDay) { ArrayList() }
            if (list.none { it.id == acc.id }) {
                list.add(acc)
            }
        }
        return result
    }

    /**
     * 获取指定年月中，每一天（dayOfMonth -> 账户列表）对应的还款日映射，供日历 O(1) 渲染。
     */
    @JvmStatic
    fun getRepaymentMapForMonth(
        year: Int,
        month: Int,
        accounts: List<AssetAccount>?
    ): Map<Int, List<AssetAccount>> {
        if (accounts.isNullOrEmpty()) return emptyMap()
        val targetYm = YearMonth.of(year, month)
        val result = LinkedHashMap<Int, MutableList<AssetAccount>>()

        for (acc in accounts) {
            if (!acc.hasCreditBillingConfig()) continue
            val billDay = acc.billingDay.coerceIn(1, 31)
            // 检查前 2 个月、当月、下月出账的账单，覆盖最多 60 天顺延与跨月固定还款日
            for (monthOffset in -2L..1L) {
                val billYm = targetYm.plusMonths(monthOffset)
                val billDate = billYm.atDay(billDay.coerceAtMost(billYm.lengthOfMonth()))
                val repayDate = computeRepaymentDateForBill(billDate, acc.repaymentDayType, acc.repaymentDayValue)
                if (repayDate.year == year && repayDate.monthValue == month) {
                    val list = result.getOrPut(repayDate.dayOfMonth) { ArrayList() }
                    if (list.none { it.id == acc.id }) {
                        list.add(acc)
                    }
                }
            }
        }
        return result
    }

    /**
     * 计算某张信用账户的「本期已出账单 / 下期未出账单 / 距还款日倒计时 / 信用额度使用率」。
     */
    @JvmStatic
    fun computeAccountSummary(
        account: AssetAccount,
        allTransactions: List<Transaction>?,
        today: LocalDate = LocalDate.now()
    ): BillingSummary {
        val zone = ZoneId.systemDefault()
        val billDay = account.billingDay.coerceIn(1, 31)

        // 最近一次已出账单日（<= today），小月自动对齐月末
        val todayYm = YearMonth.from(today)
        val thisMonthBill = todayYm.atDay(billDay.coerceAtMost(todayYm.lengthOfMonth()))
        val lastBillDate = if (!today.isBefore(thisMonthBill)) {
            thisMonthBill
        } else {
            val prevYm = todayYm.minusMonths(1)
            prevYm.atDay(billDay.coerceAtMost(prevYm.lengthOfMonth()))
        }
        val prevBillYm = YearMonth.from(lastBillDate).minusMonths(1)
        val nextBillYm = YearMonth.from(lastBillDate).plusMonths(1)
        val prevBillDate = prevBillYm.atDay(billDay.coerceAtMost(prevBillYm.lengthOfMonth()))
        val nextBillDate = nextBillYm.atDay(billDay.coerceAtMost(nextBillYm.lengthOfMonth()))

        // 本期账单区间：(prevBillDate, lastBillDate]；未出账单区间：(lastBillDate, today]
        val prevBillEndMillis = prevBillDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val lastBillEndMillis = lastBillDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        var billedSpend = 0.0
        var repaidAfterLastBill = 0.0
        var unbilledSpend = 0.0
        val accName = account.name?.trim().orEmpty()

        if (allTransactions != null) {
            for (tx in allTransactions) {
                if (!tx.isSettled) continue
                val isTransfer = "资产互转" == tx.category
                // 刷该信用账户的支出（不含互转）
                if (!isTransfer && tx.assetId == account.id && tx.type == 0) {
                    if (tx.date >= prevBillEndMillis && tx.date < lastBillEndMillis) {
                        billedSpend += tx.amount
                    } else if (tx.date >= lastBillEndMillis) {
                        unbilledSpend += tx.amount
                    }
                }
                // 退款冲抵（收入关联到该信用账户）
                if (!isTransfer && tx.assetId == account.id && tx.type == 1) {
                    if (tx.date >= prevBillEndMillis && tx.date < lastBillEndMillis) {
                        billedSpend = max(0.0, billedSpend - tx.amount)
                    } else if (tx.date >= lastBillEndMillis) {
                        unbilledSpend = max(0.0, unbilledSpend - tx.amount)
                    }
                }
                // 上个账单日之后的还款（资产互转转入该账户，或支出备注匹配账户名）
                if (tx.date >= lastBillEndMillis) {
                    val isDirectRepay = tx.type == 0 && accName.isNotEmpty() && accName == tx.remark?.trim()
                    val isTransferRepay = isTransfer && accName.isNotEmpty() &&
                        ((tx.note?.contains("→ $accName") == true) ||
                            (tx.note?.contains("-> $accName") == true) ||
                            (tx.remark?.contains("→ $accName") == true))
                    if (isDirectRepay || isTransferRepay) {
                        repaidAfterLastBill += tx.amount
                    }
                }
            }
        }

        val currentDebt = max(0.0, account.amount)
        // 若用户未通过流水记录历史账单而直接填了账户当前待还余额，用 currentDebt 做合理兜底
        val rawStatementDue = max(0.0, billedSpend - repaidAfterLastBill)
        val statementDue = if (billedSpend <= 0.01 && unbilledSpend <= 0.01) {
            currentDebt
        } else {
            rawStatementDue.coerceAtMost(currentDebt)
        }
        val effectiveUnbilled = if (billedSpend <= 0.01 && unbilledSpend <= 0.01) {
            0.0
        } else {
            unbilledSpend.coerceAtMost(max(0.0, currentDebt - statementDue))
        }

        // 计算最近一次尚未过去的还款日
        val currentBillRepay = computeRepaymentDateForBill(lastBillDate, account.repaymentDayType, account.repaymentDayValue)
        val nextRepayDate = if (!currentBillRepay.isBefore(today)) {
            currentBillRepay
        } else {
            computeRepaymentDateForBill(nextBillDate, account.repaymentDayType, account.repaymentDayValue)
        }
        val daysUntil = ChronoUnit.DAYS.between(today, nextRepayDate).toInt().coerceAtLeast(0)

        val limit = max(0.0, account.creditLimit)
        val available = if (limit > 0.0) max(0.0, limit - currentDebt) else 0.0
        val ratio = if (limit > 0.0) (currentDebt / limit).toFloat().coerceIn(0f, 1f) else 0f

        return BillingSummary(
            statementDue = statementDue,
            unbilledAmount = effectiveUnbilled,
            totalDebt = currentDebt,
            nextRepaymentDate = nextRepayDate,
            daysUntilRepayment = daysUntil,
            nextBillingDate = nextBillDate,
            creditLimit = limit,
            availableCredit = available,
            usageRatio = ratio,
            isSettledCurrentBill = statementDue <= 0.01
        )
    }
}
