package com.example.budgetapp.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.example.budgetapp.BackupManager
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.widget.WidgetUtils
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

/**
 * 单账单防重复记账引擎：
 * 1) 自动通道（无障碍 / 小爱 / 小米钱包）入库前查重 + 智能字段合并（不重复扣款）；
 * 2) 手动通道入库前查重（返回疑似重复记录，交由 UI 弹窗让用户确认，不误杀连续买两杯咖啡）；
 * 3) 历史重复账单扫描分组 + 推荐保留信息最全记录 + 一键清理并回滚资产余额。
 */
object TransactionDedupEngine {

    private const val TAG = "TransactionDedup"
    private const val PREFS_NAME = "app_prefs"
    private const val KEY_DEDUP_ENABLED = "dedup_protection_enabled"
    private const val KEY_AUTO_WINDOW_MIN = "dedup_auto_window_minutes"
    private const val KEY_MANUAL_PROMPT_ENABLED = "dedup_manual_prompt_enabled"

    const val WINDOW_SAME_DAY = -1L

    private val MAIN_HANDLER = Handler(Looper.getMainLooper())
    @Volatile
    private var lastDedupToastAtMs: Long = 0L

    private val GENERIC_CATEGORIES = setOf("", "默认", "其他", "其它", "未知", "未分类", "消费", "支出", "收入")

    data class DuplicateGroup(
        val groupKey: String,
        val type: Int,
        val amount: Double,
        val transactions: List<Transaction>,
        val recommendedKeepId: Int
    )

    @JvmStatic
    fun isDedupEnabled(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEDUP_ENABLED, true)
    }

    @JvmStatic
    fun setDedupEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DEDUP_ENABLED, enabled)
            .apply()
    }

    @JvmStatic
    fun getAutoWindowMinutes(context: Context): Int {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_AUTO_WINDOW_MIN, 3)
            .coerceIn(1, 30)
    }

    @JvmStatic
    fun setAutoWindowMinutes(context: Context, minutes: Int) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_AUTO_WINDOW_MIN, minutes.coerceIn(1, 30))
            .apply()
    }

    @JvmStatic
    fun isManualPromptEnabled(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_MANUAL_PROMPT_ENABLED, true)
    }

    @JvmStatic
    fun setManualPromptEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MANUAL_PROMPT_ENABLED, enabled)
            .apply()
    }

    /**
     * 自动通道入库前查重 & 智能合并（必须在后台线程调用）。
     * 若命中重复记录：自动合并更丰富的分类/备注信息并更新原记录，返回已存在的 txId (> 0)；
     * 若未命中重复或开关已关闭：返回 -1，调用方照常新建入库。
     */
    @JvmStatic
    fun tryMergeAutoDuplicateSync(
        context: Context,
        candidate: Transaction,
        sourceTag: String
    ): Int {
        if (!isDedupEnabled(context)) return -1
        if (candidate.type != 0 && candidate.type != 1) return -1
        if (candidate.amount <= 0.004 || "资产互转" == candidate.category) return -1

        val appCtx = context.applicationContext
        val db = AppDatabase.getDatabase(appCtx)
        val windowMs = getAutoWindowMinutes(appCtx) * 60_000L
        val ts = if (candidate.date > 0L) candidate.date else System.currentTimeMillis()
        val matches = db.transactionDao().findPotentialDuplicatesSync(
            candidate.type,
            candidate.amount,
            ts - windowMs,
            ts + windowMs
        ).orEmpty()

        if (matches.isEmpty()) return -1

        val best = matches.minByOrNull { abs(it.date - ts) } ?: return -1
        var changed = false

        // 1. 若原分类为空或泛化分类（默认/其他），而新账单有具体分类，则补全
        val oldCat = best.category?.trim().orEmpty()
        val newCat = candidate.category?.trim().orEmpty()
        if (oldCat in GENERIC_CATEGORIES && newCat.isNotEmpty() && newCat !in GENERIC_CATEGORIES) {
            best.category = newCat
            changed = true
        }

        // 2. 二级分类补全
        val oldSub = best.subCategory?.trim().orEmpty()
        val newSub = candidate.subCategory?.trim().orEmpty()
        if (oldSub.isEmpty() && newSub.isNotEmpty()) {
            best.subCategory = newSub
            changed = true
        }

        // 3. 备注 / 记录标识补全（优先保留更详细、非纯通用词的内容）
        val oldRemark = best.remark?.trim().orEmpty()
        val newRemark = candidate.remark?.trim().orEmpty()
        if (isBetterText(oldRemark, newRemark)) {
            best.remark = newRemark
            changed = true
        }

        val oldNote = best.note?.trim().orEmpty()
        val newNote = candidate.note?.trim().orEmpty()
        if (isBetterText(oldNote, newNote)) {
            best.note = newNote
            changed = true
        }

        // 4. 合并场景标签
        val mergedTags = mergeTags(best.tags, candidate.tags)
        if (mergedTags != (best.tags ?: "")) {
            best.tags = mergedTags
            changed = true
        }

        // 5. 若原记录缺少照片而新记录有照片，补全
        if (best.photoPath.isNullOrBlank() && !candidate.photoPath.isNullOrBlank()) {
            best.photoPath = candidate.photoPath
            changed = true
        }

        if (changed) {
            db.transactionDao().update(best)
            WidgetUtils.updateAllWidgets(appCtx)
            BackupManager.triggerAutoUploadIfEnabled(appCtx)
        }

        Log.i(
            TAG,
            "[$sourceTag] merged duplicate into txId=${best.id} amount=${candidate.amount} diffMs=${abs(best.date - ts)} changed=$changed"
        )
        notifyDedupBlocked(appCtx, sourceTag, candidate.amount, changed)
        return best.id
    }

    @JvmStatic
    fun notifyDedupBlocked(
        context: Context,
        sourceTag: String,
        amount: Double,
        mergedFields: Boolean
    ) {
        val now = System.currentTimeMillis()
        if (now - lastDedupToastAtMs < 2000L) return
        lastDedupToastAtMs = now

        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val symbol = if (prefs.getBoolean("enable_currency", false)) {
            prefs.getString("default_currency_symbol", "¥") ?: "¥"
        } else ""
        val amtStr = String.format(Locale.CHINA, "%s%.2f", symbol, amount)
        val msg = if (mergedFields) {
            "防重复保护：已拦截重复记账并合并信息（$sourceTag $amtStr）"
        } else {
            "防重复保护：已拦截重复记账（$sourceTag $amtStr）"
        }
        BookkeepingToastHelper.showDedupBlocked(appCtx, sourceTag, amount, mergedFields, msg)
    }

    /**
     * 手动记账保存前查重（必须在后台线程调用）。
     * 若命中近期同类型同金额账单，返回最接近的那一条，供 UI 弹出确认提示。
     */
    @JvmStatic
    fun findRecentManualDuplicateSync(
        context: Context,
        type: Int,
        amount: Double,
        timestampMillis: Long
    ): Transaction? {
        if (!isDedupEnabled(context) || !isManualPromptEnabled(context)) return null
        if (type != 0 && type != 1) return null
        if (amount <= 0.004) return null

        val appCtx = context.applicationContext
        val db = AppDatabase.getDatabase(appCtx)
        val windowMin = maxOf(5, getAutoWindowMinutes(appCtx))
        val windowMs = windowMin * 60_000L
        val matches = db.transactionDao().findPotentialDuplicatesSync(
            type,
            amount,
            timestampMillis - windowMs,
            timestampMillis + windowMs
        ).orEmpty()

        return matches.minByOrNull { abs(it.date - timestampMillis) }
    }

    /**
     * 扫描历史重复账单分组（后台线程调用）。
     * @param rangeDays 30 / 90 / 0（0 表示全部历史）
     * @param windowMillis 判定窗口毫秒数，或 WINDOW_SAME_DAY 表示同一自然日
     */
    @JvmStatic
    fun scanDuplicateGroupsSync(
        context: Context,
        rangeDays: Int,
        windowMillis: Long
    ): List<DuplicateGroup> {
        val db = AppDatabase.getDatabase(context.applicationContext)
        val all = if (rangeDays > 0) {
            val start = System.currentTimeMillis() - rangeDays.toLong() * 24L * 3600_000L
            db.transactionDao().getTransactionsByRange(start, System.currentTimeMillis()).orEmpty()
        } else {
            db.transactionDao().getAllTransactionsSync().orEmpty()
        }

        val candidates = all.filter {
            it.isSettled && (it.type == 0 || it.type == 1) && "资产互转" != it.category && it.amount > 0.004
        }.sortedBy { it.date }

        val visited = HashSet<Int>()
        val groups = ArrayList<DuplicateGroup>()
        val zone = ZoneId.systemDefault()

        for (i in candidates.indices) {
            val anchor = candidates[i]
            if (anchor.id in visited) continue

            val cluster = ArrayList<Transaction>()
            cluster.add(anchor)
            val anchorDay = Instant.ofEpochMilli(anchor.date).atZone(zone).toLocalDate()

            for (j in (i + 1) until candidates.size) {
                val other = candidates[j]
                if (other.id in visited) continue
                if (other.type != anchor.type) continue
                if (abs(other.amount - anchor.amount) >= 0.01) continue

                val inWindow = if (windowMillis == WINDOW_SAME_DAY) {
                    val otherDay = Instant.ofEpochMilli(other.date).atZone(zone).toLocalDate()
                    otherDay == anchorDay
                } else {
                    abs(other.date - cluster.last().date) <= windowMillis
                }
                if (inWindow) {
                    cluster.add(other)
                }
            }

            if (cluster.size >= 2) {
                for (tx in cluster) visited.add(tx.id)
                val keep = cluster.maxWithOrNull(
                    compareBy<Transaction> { computeRichnessScore(it) }.thenBy { it.date }
                ) ?: cluster.first()
                groups.add(
                    DuplicateGroup(
                        groupKey = "${anchor.type}_${anchor.amount}_${anchor.id}",
                        type = anchor.type,
                        amount = anchor.amount,
                        transactions = cluster.sortedByDescending { it.date },
                        recommendedKeepId = keep.id
                    )
                )
            }
        }

        return groups.sortedByDescending { it.transactions.firstOrNull()?.date ?: 0L }
    }

    /**
     * 批量删除重复账单并精确回滚关联资产账户余额（后台线程调用）。
     * 返回实际删除的笔数。
     */
    @JvmStatic
    fun deleteDuplicatesAndRollbackSync(context: Context, toDelete: List<Transaction>): Int {
        if (toDelete.isEmpty()) return 0
        val appCtx = context.applicationContext
        val db = AppDatabase.getDatabase(appCtx)
        val txDao = db.transactionDao()
        val assetDao = db.assetAccountDao()

        var deleted = 0
        for (tx in toDelete) {
            val fresh = txDao.getByIdSync(tx.id) ?: continue
            txDao.delete(fresh)
            deleted++

            // 回滚关联资产余额（与 FinanceViewModel.deleteTransaction 保持一致）
            if (fresh.assetId > 0 && fresh.isSettled) {
                val acc = assetDao.getAssetByIdSync(fresh.assetId)
                if (acc != null) {
                    if (fresh.type == 0) {
                        // 支出回滚：资产加回，负债（type==1）扣回
                        if (acc.type == 1) {
                            acc.amount = maxOf(0.0, acc.amount - fresh.amount)
                        } else {
                            acc.amount += fresh.amount
                        }
                    } else if (fresh.type == 1) {
                        // 收入回滚：资产扣回，负债加回
                        if (acc.type == 1) {
                            acc.amount += fresh.amount
                        } else {
                            acc.amount -= fresh.amount
                        }
                    }
                    acc.updateTime = System.currentTimeMillis()
                    assetDao.update(acc)
                }
            }
        }

        if (deleted > 0) {
            WidgetUtils.updateAllWidgets(appCtx)
            BackupManager.triggerAutoUploadIfEnabled(appCtx)
        }
        return deleted
    }

    private fun computeRichnessScore(tx: Transaction): Int {
        var score = 0
        val cat = tx.category?.trim().orEmpty()
        if (cat.isNotEmpty() && cat !in GENERIC_CATEGORIES) score += 20
        if (!tx.subCategory.isNullOrBlank()) score += 20
        if (!tx.remark.isNullOrBlank()) score += 15 + minOf(15, tx.remark.trim().length)
        if (!tx.note.isNullOrBlank()) score += 10 + minOf(10, tx.note.trim().length)
        if (tx.assetId > 0) score += 15
        if (!tx.photoPath.isNullOrBlank()) score += 25
        if (!tx.tags.isNullOrBlank()) score += 15
        if (tx.reimburseStatus > 0 || tx.reimbursedAmount > 0.004) score += 40
        if (tx.amortizeMonths >= 2) score += 30
        return score
    }

    private fun isBetterText(oldText: String, newText: String): Boolean {
        if (newText.isEmpty()) return false
        if (oldText.isEmpty()) return true
        // 去除“(后台)”后缀后比较信息量
        val cleanOld = oldText.replace("(后台)", "").trim()
        val cleanNew = newText.replace("(后台)", "").trim()
        return cleanNew.length > cleanOld.length + 2
    }

    private fun mergeTags(oldTags: String?, newTags: String?): String {
        val a = TagManager.parseTags(oldTags)
        val b = TagManager.parseTags(newTags)
        if (b.isEmpty()) return oldTags ?: ""
        val merged = LinkedHashSet<String>(a)
        merged.addAll(b)
        return TagManager.encodeTags(merged.toList())
    }
}
