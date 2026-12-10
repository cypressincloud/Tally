package com.example.budgetapp.aa

import com.example.budgetapp.database.LedgerMemberEntity
import com.example.budgetapp.database.SplitExpenseEntity
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * AA 记账核心纯整数（单位：分）计算引擎：
 * - 分摊算法：EQUAL（均摊）、EXACT（按金额）、WEIGHT（按权重，最大余数法）
 * - 差异化视角计算：买单人（应收）/ 参与人（应付）/ 未参与人
 * - 最少转账次数结算算法（贪心匹配）
 */
object AaSplitCalculator {

    private val gson = Gson()
    private val sharesMapType = object : TypeToken<LinkedHashMap<String, Long>>() {}.type

    enum class PerspectiveType {
        RECEIVABLE,    // 买单人且有应收（绿色）
        SELF_PAID,     // 买单人且全额自付（中性）
        PAYABLE,       // 参与人应付（橙/红色）
        NOT_INVOLVED   // 未参与（灰色）
    }

    data class ExpensePerspective(
        val type: PerspectiveType,
        val label: String,
        val deltaCents: Long // 正数=应收，负数=应付，0=自付/未参与
    )

    data class MemberBalance(
        val memberId: String,
        val nickname: String,
        val paidCents: Long,
        val shareCents: Long,
        val netBalanceCents: Long, // paidCents - shareCents（>0 应收，<0 应付）
        val isDeleted: Boolean = false
    )

    data class TransferInstruction(
        val fromMemberId: String,
        val fromName: String,
        val toMemberId: String,
        val toName: String,
        val amountCents: Long
    )

    data class SettlementSummary(
        val totalExpenseCents: Long,
        val memberBalances: List<MemberBalance>,
        val transfers: List<TransferInstruction>
    )

    /**
     * 将用户输入的元字符串无损转为「分」（严禁浮点误差）。
     * 非法或 <= 0 返回 null。
     */
    fun parseYuanToCents(input: String?): Long? {
        val raw = input?.trim()?.replace(",", "") ?: return null
        if (raw.isEmpty()) return null
        return try {
            val bd = BigDecimal(raw)
            if (bd <= BigDecimal.ZERO) return null
            val cents = bd.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).longValueExact()
            if (cents > 0L) cents else null
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * 允许 0 的元转分（用于按金额输入分摊额）
     */
    fun parseNonNegativeYuanToCents(input: String?): Long? {
        val raw = input?.trim()?.replace(",", "") ?: return 0L
        if (raw.isEmpty()) return 0L
        return try {
            val bd = BigDecimal(raw)
            if (bd < BigDecimal.ZERO) return null
            bd.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).longValueExact()
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * 将「分」格式化为简洁的元字符串（如 40000 -> "400"，1250 -> "12.5"，1234 -> "12.34"）
     */
    fun formatCents(cents: Long): String {
        val negative = cents < 0L
        val absCents = abs(cents)
        val yuan = absCents / 100L
        val rem = absCents % 100L
        val body = when {
            rem == 0L -> yuan.toString()
            rem % 10L == 0L -> "$yuan.${rem / 10L}"
            else -> String.format("%d.%02d", yuan, rem)
        }
        return if (negative) "-$body" else body
    }

    /**
     * 固定两位小数（用于输入框回填）
     */
    fun formatCentsFixed(cents: Long): String {
        val absCents = abs(cents)
        val yuan = absCents / 100L
        val rem = absCents % 100L
        return if (rem == 0L) yuan.toString() else String.format("%d.%02d", yuan, rem)
    }

    fun serializeShares(shares: Map<String, Long>): String {
        val clean = LinkedHashMap<String, Long>()
        for ((k, v) in shares) {
            if (k.isNotBlank() && v > 0L) {
                clean[k] = v
            }
        }
        return gson.toJson(clean)
    }

    fun parseShares(sharesJson: String?): Map<String, Long> {
        if (sharesJson.isNullOrBlank()) return emptyMap()
        return try {
            val parsed: Map<String, Long>? = gson.fromJson(sharesJson, sharesMapType)
            parsed ?: emptyMap()
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    /**
     * 均摊算法（单位：分）：余数按顺序分配给前 rem 位参与人，保证分摊之和严格等于 totalCents。
     */
    fun splitEqual(totalCents: Long, participantIds: List<String>): Map<String, Long> {
        if (totalCents <= 0L || participantIds.isEmpty()) return emptyMap()
        val distinct = participantIds.distinct()
        val count = distinct.size.toLong()
        val base = totalCents / count
        var rem = (totalCents % count).toInt()
        val result = LinkedHashMap<String, Long>(distinct.size)
        for (id in distinct) {
            val share = base + if (rem > 0) {
                rem--
                1L
            } else {
                0L
            }
            if (share > 0L) {
                result[id] = share
            }
        }
        return result
    }

    /**
     * 按权重分摊算法（单位：分）：采用最大余数法保证分摊之和严格等于 totalCents。
     */
    fun splitByWeights(totalCents: Long, weights: Map<String, Double>): Map<String, Long> {
        if (totalCents <= 0L || weights.isEmpty()) return emptyMap()
        val valid = weights.entries.filter { it.value > 0.0 }
        if (valid.isEmpty()) return emptyMap()
        val totalWeight = valid.sumOf { it.value }
        if (totalWeight <= 0.0) return emptyMap()

        data class Bucket(val id: String, var floorVal: Long, val frac: Double)

        var allocated = 0L
        val buckets = valid.map { (id, w) ->
            val exact = totalCents.toDouble() * (w / totalWeight)
            val floorVal = kotlin.math.floor(exact).toLong()
            allocated += floorVal
            Bucket(id, floorVal, exact - floorVal)
        }
        var remainder = (totalCents - allocated).toInt()
        if (remainder > 0) {
            val sortedByFrac = buckets.sortedByDescending { it.frac }
            var idx = 0
            while (remainder > 0 && sortedByFrac.isNotEmpty()) {
                sortedByFrac[idx % sortedByFrac.size].floorVal += 1L
                remainder--
                idx++
            }
        }
        val result = LinkedHashMap<String, Long>(buckets.size)
        for (b in buckets) {
            if (b.floorVal > 0L) {
                result[b.id] = b.floorVal
            }
        }
        return result
    }

    /**
     * 计算单笔 AA 账单在当前设备用户视角（myMemberId）下的副标签。
     */
    fun computePerspective(
        expense: SplitExpenseEntity,
        myMemberId: String?,
        currencySymbol: String
    ): ExpensePerspective {
        if (myMemberId.isNullOrBlank()) {
            return ExpensePerspective(PerspectiveType.NOT_INVOLVED, "未绑定身份", 0L)
        }
        val shares = parseShares(expense.sharesJson)
        val myShare = shares[myMemberId] ?: 0L
        return if (expense.payerId == myMemberId) {
            val receivable = expense.totalAmount - myShare
            if (receivable > 0L) {
                ExpensePerspective(
                    PerspectiveType.RECEIVABLE,
                    "应收 $currencySymbol${formatCents(receivable)}",
                    receivable
                )
            } else {
                ExpensePerspective(
                    PerspectiveType.SELF_PAID,
                    "全额自付",
                    0L
                )
            }
        } else if (myShare > 0L) {
            ExpensePerspective(
                PerspectiveType.PAYABLE,
                "应付 $currencySymbol${formatCents(myShare)}",
                -myShare
            )
        } else {
            ExpensePerspective(
                PerspectiveType.NOT_INVOLVED,
                "未参与",
                0L
            )
        }
    }

    /**
     * 最少转账次数结算算法（贪心）：
     * 1. 计算每位成员净余额：netBalance = paid - share
     * 2. 分成债权人（>0）与债务人（<0）
     * 3. 每次取欠款最多的人转给应收最多的人，金额取两者绝对值较小值，直至全部归零。
     */
    fun calculateSettlement(
        members: List<LedgerMemberEntity>,
        expenses: List<SplitExpenseEntity>
    ): SettlementSummary {
        val nameMap = LinkedHashMap<String, String>()
        val deletedMap = HashMap<String, Boolean>()
        val paidMap = LinkedHashMap<String, Long>()
        val shareMap = LinkedHashMap<String, Long>()

        for (m in members) {
            nameMap[m.memberId] = m.nickname.ifBlank { "成员" }
            deletedMap[m.memberId] = m.isDeleted
            if (!m.isDeleted) {
                paidMap.putIfAbsent(m.memberId, 0L)
                shareMap.putIfAbsent(m.memberId, 0L)
            }
        }

        var totalExpenseCents = 0L
        for (exp in expenses) {
            if (exp.isDeleted || exp.totalAmount <= 0L) continue
            totalExpenseCents += exp.totalAmount
            paidMap[exp.payerId] = (paidMap[exp.payerId] ?: 0L) + exp.totalAmount
            if (!nameMap.containsKey(exp.payerId)) {
                nameMap[exp.payerId] = "已退成员"
            }
            val shares = parseShares(exp.sharesJson)
            for ((mid, share) in shares) {
                if (share <= 0L) continue
                shareMap[mid] = (shareMap[mid] ?: 0L) + share
                if (!nameMap.containsKey(mid)) {
                    nameMap[mid] = "已退成员"
                }
            }
        }

        val allIds = LinkedHashSet<String>().apply {
            addAll(paidMap.keys)
            addAll(shareMap.keys)
        }

        val balances = allIds.map { mid ->
            val paid = paidMap[mid] ?: 0L
            val share = shareMap[mid] ?: 0L
            MemberBalance(
                memberId = mid,
                nickname = nameMap[mid] ?: "成员",
                paidCents = paid,
                shareCents = share,
                netBalanceCents = paid - share,
                isDeleted = deletedMap[mid] ?: false
            )
        }.sortedByDescending { it.netBalanceCents }

        data class Node(val id: String, val name: String, var amount: Long)

        val creditors = balances
            .filter { it.netBalanceCents > 0L }
            .map { Node(it.memberId, it.nickname, it.netBalanceCents) }
            .toMutableList()
        val debtors = balances
            .filter { it.netBalanceCents < 0L }
            .map { Node(it.memberId, it.nickname, -it.netBalanceCents) }
            .toMutableList()

        val transfers = mutableListOf<TransferInstruction>()
        while (creditors.isNotEmpty() && debtors.isNotEmpty()) {
            creditors.sortByDescending { it.amount }
            debtors.sortByDescending { it.amount }
            val topCreditor = creditors[0]
            val topDebtor = debtors[0]
            val transferAmount = minOf(topCreditor.amount, topDebtor.amount)
            if (transferAmount > 0L) {
                transfers.add(
                    TransferInstruction(
                        fromMemberId = topDebtor.id,
                        fromName = topDebtor.name,
                        toMemberId = topCreditor.id,
                        toName = topCreditor.name,
                        amountCents = transferAmount
                    )
                )
            }
            topCreditor.amount -= transferAmount
            topDebtor.amount -= transferAmount
            if (topCreditor.amount <= 0L) creditors.removeAt(0)
            if (topDebtor.amount <= 0L) debtors.removeAt(0)
        }

        return SettlementSummary(
            totalExpenseCents = totalExpenseCents,
            memberBalances = balances,
            transfers = transfers
        )
    }

    fun splitModeLabel(mode: String?): String = when (mode) {
        SplitExpenseEntity.MODE_EXACT -> "按金额"
        SplitExpenseEntity.MODE_WEIGHT -> "按权重"
        else -> "均摊"
    }
}
