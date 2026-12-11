package com.example.budgetapp.aa

import android.content.Context
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.LedgerMemberEntity
import com.example.budgetapp.database.SplitExpenseEntity
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * AA 记账快捷入账与「自动/静默记账半静默接管（方案2）」管理中心：
 * - 统一处理其他记账入口选择 AA 账本后的快捷写入（默认自己买单 + 全员均摊 + 自动同步）
 * - 管理全 App 唯一的「AA 接管自动/静默记账」开关（开启后自动记账弹窗预选该 AA 账本）
 */
object AaQuickRecordHelper {

    private const val PREFS_NAME = "app_prefs"
    const val KEY_TAKEOVER_LEDGER_ID = "aa_takeover_ledger_id"

    data class QuickAaInsertResult(
        val ledgerName: String,
        val memberCount: Int,
        val payerName: String,
        val expense: SplitExpenseEntity
    )

    @JvmStatic
    fun getTakeoverLedgerId(context: Context): Long {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_TAKEOVER_LEDGER_ID, 0L)
    }

    @JvmStatic
    fun isTakeoverEnabledFor(context: Context, ledgerId: Long): Boolean {
        return ledgerId > 0L && getTakeoverLedgerId(context) == ledgerId
    }

    /**
     * 设置或关闭 AA 接管自动/静默记账：
     * 全 App 同一时间最多仅允许 1 个 AA 账本开启接管；传入 <= 0L 表示关闭。
     */
    @JvmStatic
    fun setTakeoverLedgerId(context: Context, ledgerId: Long) {
        val target = if (ledgerId > 0L) ledgerId else 0L
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_TAKEOVER_LEDGER_ID, target)
            .apply()
    }

    /**
     * 后台线程安全校验：返回当前有效的 AA 接管账本 ID（若账本已删/已归档/非 AA 模式则自动清理并返回 0L）。
     */
    @JvmStatic
    fun resolveActiveTakeoverLedgerIdSync(context: Context): Long {
        val id = getTakeoverLedgerId(context)
        if (id <= 0L) return 0L
        return try {
            val ledger = AppDatabase.getDatabase(context.applicationContext)
                .ledgerDao()
                .getLedgerByIdSync(id)
            if (ledger != null && ledger.isAaMode && !ledger.isArchived) {
                ledger.id
            } else {
                setTakeoverLedgerId(context, 0L)
                0L
            }
        } catch (_: Throwable) {
            0L
        }
    }

    /**
     * 同步将一笔支出按「默认自己买单 + 全员均摊」写入指定 AA 账本，并触发云端加密同步。
     * 必须在后台线程调用。
     */
    @JvmStatic
    fun insertQuickAaExpenseSync(
        context: Context,
        ledgerId: Long,
        amountYuan: Double,
        category: String?,
        subCategory: String?,
        titleOrNote: String?,
        remark: String?,
        expenseDateMillis: Long
    ): QuickAaInsertResult? {
        if (ledgerId <= 0L || amountYuan <= 0.0) return null
        val appCtx = context.applicationContext
        val db = AppDatabase.getDatabase(appCtx)
        val ledger = db.ledgerDao().getLedgerByIdSync(ledgerId) ?: return null
        if (!ledger.isAaMode) return null

        val cents = try {
            BigDecimal.valueOf(amountYuan)
                .multiply(BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        } catch (_: Throwable) {
            return null
        }
        if (cents <= 0L) return null

        var activeMembers = db.aaLedgerDao().getAllMembersSync(ledgerId)
            .orEmpty()
            .filter { !it.isDeleted }
        if (activeMembers.isEmpty()) {
            // 已加入/开启多人云同步的房间，若本地成员为空绝不凭空造一个“我”推送污染房间
            if (!ledger.roomId.isNullOrBlank()) {
                return null
            }
            val defaultMe = LedgerMemberEntity(ledgerId, "我")
            db.aaLedgerDao().upsertMember(defaultMe)
            db.ledgerDao().updateMyMemberId(ledgerId, defaultMe.memberId)
            activeMembers = listOf(defaultMe)
        }

        val myId = ledger.myMemberId?.takeIf { id -> activeMembers.any { it.memberId == id } }
        val payer = activeMembers.firstOrNull { it.memberId == myId } ?: activeMembers.first()
        val memberIds = activeMembers.map { it.memberId }
        val shares = AaSplitCalculator.splitEqual(cents, memberIds)
        val sharesJson = AaSplitCalculator.serializeShares(shares)

        val cleanCat = category?.trim()?.takeIf { it.isNotEmpty() } ?: "其他"
        val cleanSub = subCategory?.trim().orEmpty()
        val cleanTitle = cleanQuickTitle(titleOrNote, remark, cleanCat)
        val cleanNote = remark?.trim().orEmpty().let { r ->
            if (r.equals(cleanTitle, ignoreCase = true)) "" else r
        }
        val finalDate = if (expenseDateMillis > 0L) expenseDateMillis else System.currentTimeMillis()

        val entity = SplitExpenseEntity(
            ledgerId,
            cents,
            cleanTitle,
            cleanCat,
            cleanNote,
            payer.memberId,
            SplitExpenseEntity.MODE_EQUAL,
            sharesJson,
            finalDate
        ).apply {
            this.subCategory = cleanSub
        }

        db.aaLedgerDao().upsertExpense(entity)
        AaSyncEngine.enqueueExpenseChangeAndPush(appCtx, ledgerId, entity)

        return QuickAaInsertResult(
            ledgerName = ledger.name?.trim()?.ifEmpty { "AA账本" } ?: "AA账本",
            memberCount = activeMembers.size,
            payerName = payer.nickname?.trim()?.ifEmpty { "我" } ?: "我",
            expense = entity
        )
    }

    private fun cleanQuickTitle(titleOrNote: String?, remark: String?, fallbackCategory: String): String {
        val r = remark?.trim().orEmpty()
        if (r.isNotEmpty()) return r.take(32)
        val raw = titleOrNote?.trim().orEmpty()
        // 去除自动记账常见的时间前缀 "MM-dd HH:mm "
        val stripped = raw.replace(Regex("^\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}\\s*"), "").trim()
        return if (stripped.isNotEmpty()) stripped.take(32) else fallbackCategory
    }
}
