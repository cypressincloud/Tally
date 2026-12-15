package com.example.budgetapp.util

import android.content.Context
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.BigItem
import com.example.budgetapp.database.Transaction
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * 纯本地「月度 / 年度财务体检报告」聚合引擎：
 * - 100% 离线秒算，零网络依赖；
 * - 综合统计收支、环比归因、高频商户、消费习惯、待报销、我的大件日均成本、#场景标签与下月固定支出预警；
 * - 提供按需调用的脱敏 AI 财务点评接口与本地缓存。
 */
object FinancialReportGenerator {

    private const val PREFS_REPORT = "financial_report_prefs"
    private const val KEY_LAST_PROMPT_YM = "last_monthly_report_prompt_ym"

    data class CategoryStat(val category: String, val amount: Double, val ratio: Float)
    data class PlaceStat(val name: String, val count: Int, val amount: Double)
    data class TagStat(val tag: String, val count: Int, val amount: Double)
    data class SingleExpenseHighlight(val category: String, val amount: Double, val remark: String, val dateLabel: String)
    data class DaySpendHighlight(val dateLabel: String, val amount: Double)

    data class ReportData(
        val isYearly: Boolean,
        val year: Int,
        val month: Int,
        val periodKey: String,
        val periodTitle: String,
        val prevLabel: String,
        val hasData: Boolean,
        val txCount: Int,
        // Card 1: 收支总览与画像
        val totalExpense: Double,
        val totalIncome: Double,
        val netBalance: Double,
        val savingsRate: Double?, // null when totalIncome <= 0
        val expenseMomPercent: Double?, // null when prevExpense <= 0
        val incomeMomPercent: Double?,
        val personaTags: List<String>,
        // Card 2: 支出结构与归因
        val topCategories: List<CategoryStat>,
        val biggestIncreaseNote: String?,
        val biggestDecreaseNote: String?,
        val maxSingleExpense: SingleExpenseHighlight?,
        val totalReimbursedInPeriod: Double,
        // Card 3: 生活气息与消费习惯
        val topPlaces: List<PlaceStat>,
        val peakTimeSlot: String,
        val peakDayOfWeek: String,
        val highestSpendDay: DaySpendHighlight?,
        val zeroSpendDays: Int,
        val totalDaysInScope: Int,
        val topTag: TagStat?,
        // Card 4: 资产、大件与下周期预警
        val netWorth: Double,
        val pendingReimburseTotal: Double,
        val pendingReimburseCount: Int,
        val activeBigItemDailyCost: Double,
        val activeBigItemCount: Int,
        val upcomingFixedExpense: Double,
        val upcomingFixedBreakdown: String
    )

    fun generate(context: Context, isYearly: Boolean, year: Int, month: Int): ReportData {
        val zone = ZoneId.systemDefault()
        val db = AppDatabase.getDatabase(context)
        val ledgerId = LedgerManager.getEffectiveLedgerId(context)

        val startDate: LocalDate
        val endDate: LocalDate
        val prevStartDate: LocalDate
        val prevEndDate: LocalDate
        val periodKey: String
        val periodTitle: String
        val prevLabel: String

        if (isYearly) {
            startDate = LocalDate.of(year, 1, 1)
            endDate = LocalDate.of(year, 12, 31)
            prevStartDate = LocalDate.of(year - 1, 1, 1)
            prevEndDate = LocalDate.of(year - 1, 12, 31)
            periodKey = "Y_$year"
            periodTitle = "${year}年度"
            prevLabel = "较去年"
        } else {
            val ym = YearMonth.of(year, month.coerceIn(1, 12))
            val prevYm = ym.minusMonths(1)
            startDate = ym.atDay(1)
            endDate = ym.atEndOfMonth()
            prevStartDate = prevYm.atDay(1)
            prevEndDate = prevYm.atEndOfMonth()
            periodKey = String.format(Locale.US, "M_%04d_%02d", ym.year, ym.monthValue)
            periodTitle = "${ym.year}年${ym.monthValue}月"
            prevLabel = "较上月"
        }

        val startMs = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = endDate.atTime(23, 59, 59, 999_000_000).atZone(zone).toInstant().toEpochMilli()
        val prevStartMs = prevStartDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val prevEndMs = prevEndDate.atTime(23, 59, 59, 999_000_000).atZone(zone).toInstant().toEpochMilli()

        val curList = db.transactionDao()
            .getFilteredTransactionsByLedgerSync(startMs, endMs, null, null, null, null, null, ledgerId)
            .orEmpty()
            .filter { it.isSettled && it.type != 2 && it.category != "资产互转" }

        val prevList = db.transactionDao()
            .getFilteredTransactionsByLedgerSync(prevStartMs, prevEndMs, null, null, null, null, null, ledgerId)
            .orEmpty()
            .filter { it.isSettled && it.type != 2 && it.category != "资产互转" }

        var totalExpense = 0.0
        var totalIncome = 0.0
        var totalReimbursedInPeriod = 0.0
        val catMap = LinkedHashMap<String, Double>()
        val placeCountMap = LinkedHashMap<String, Int>()
        val placeSumMap = LinkedHashMap<String, Double>()
        val tagCountMap = LinkedHashMap<String, Int>()
        val tagSumMap = LinkedHashMap<String, Double>()
        val daySumMap = LinkedHashMap<LocalDate, Double>()
        val slotSums = DoubleArray(4) // 0:早晨(5-11), 1:午间(11-15), 2:晚间(15-22), 3:深夜(22-5)
        val dowCounts = IntArray(7)
        var maxTx: Transaction? = null
        var maxTxAmt = 0.0
        var expenseCount = 0

        for (tx in curList) {
            if (tx.type == 0) {
                val eff = tx.effectiveAmount
                if (tx.reimbursedAmount > 0.004) totalReimbursedInPeriod += tx.reimbursedAmount
                if (eff > 0.004) {
                    expenseCount++
                    totalExpense += eff
                    val cat = tx.category?.ifBlank { "未分类" } ?: "未分类"
                    catMap[cat] = (catMap[cat] ?: 0.0) + eff

                    if (eff > maxTxAmt) {
                        maxTxAmt = eff
                        maxTx = tx
                    }

                    val zdt = Instant.ofEpochMilli(tx.date).atZone(zone)
                    val d = zdt.toLocalDate()
                    daySumMap[d] = (daySumMap[d] ?: 0.0) + eff

                    val hour = zdt.hour
                    val slotIdx = when {
                        hour in 5..10 -> 0
                        hour in 11..14 -> 1
                        hour in 15..21 -> 2
                        else -> 3
                    }
                    slotSums[slotIdx] += eff
                    dowCounts[zdt.dayOfWeek.value - 1]++

                    val merchant = extractMerchant(tx)
                    if (merchant.isNotEmpty()) {
                        placeCountMap[merchant] = (placeCountMap[merchant] ?: 0) + 1
                        placeSumMap[merchant] = (placeSumMap[merchant] ?: 0.0) + eff
                    }

                    if (tx.hasTags()) {
                        for (t in TagManager.parseTags(tx.tags)) {
                            tagCountMap[t] = (tagCountMap[t] ?: 0) + 1
                            tagSumMap[t] = (tagSumMap[t] ?: 0.0) + eff
                        }
                    }
                }
            } else if (tx.type == 1 && tx.category != "加班") {
                totalIncome += tx.amount
            }
        }

        var prevExpense = 0.0
        var prevIncome = 0.0
        val prevCatMap = LinkedHashMap<String, Double>()
        for (tx in prevList) {
            if (tx.type == 0) {
                val eff = tx.effectiveAmount
                if (eff > 0.004) {
                    prevExpense += eff
                    val cat = tx.category?.ifBlank { "未分类" } ?: "未分类"
                    prevCatMap[cat] = (prevCatMap[cat] ?: 0.0) + eff
                }
            } else if (tx.type == 1 && tx.category != "加班") {
                prevIncome += tx.amount
            }
        }

        val netBalance = totalIncome - totalExpense
        val savingsRate = if (totalIncome > 0.004) (netBalance / totalIncome) * 100.0 else null
        val expenseMom = if (prevExpense > 0.004) ((totalExpense - prevExpense) / prevExpense) * 100.0 else null
        val incomeMom = if (prevIncome > 0.004) ((totalIncome - prevIncome) / prevIncome) * 100.0 else null

        // 消费画像标签（纯本地规则引擎）
        val personaTags = mutableListOf<String>()
        if (savingsRate != null) {
            when {
                savingsRate >= 45.0 -> personaTags.add("稳健储蓄派")
                savingsRate >= 20.0 -> personaTags.add("理性平衡派")
                savingsRate < 0.0 -> personaTags.add("本月略超支")
            }
        }
        val lateNightRatio = if (totalExpense > 0.004) slotSums[3] / totalExpense else 0.0
        if (lateNightRatio >= 0.25) personaTags.add("深夜活跃派")
        val diningAmt = catMap["餐饮"] ?: 0.0
        if (totalExpense > 0.004 && diningAmt / totalExpense >= 0.42) personaTags.add("干饭主力军")
        if (expenseCount in 1..15 && !isYearly) personaTags.add("极简克制派")
        if (personaTags.isEmpty() && curList.isNotEmpty()) personaTags.add("认真记账人")

        // Top 3 分类
        val topCategories = catMap.entries
            .sortedByDescending { it.value }
            .take(3)
            .map { (k, v) ->
                CategoryStat(k, v, if (totalExpense > 0.004) (v / totalExpense).toFloat() else 0f)
            }

        // 环比变动归因
        var maxIncCat: String? = null
        var maxIncDiff = 0.0
        var maxDecCat: String? = null
        var maxDecDiff = 0.0
        if (prevList.isNotEmpty()) {
            val allCats = (catMap.keys + prevCatMap.keys).distinct()
            for (c in allCats) {
                val diff = (catMap[c] ?: 0.0) - (prevCatMap[c] ?: 0.0)
                if (diff > maxIncDiff) {
                    maxIncDiff = diff
                    maxIncCat = c
                }
                if (diff < maxDecDiff) {
                    maxDecDiff = diff
                    maxDecCat = c
                }
            }
        }
        val biggestIncreaseNote = if (maxIncCat != null && maxIncDiff >= 20.0) {
            "「$maxIncCat」${prevLabel}多花 ${String.format(Locale.CHINA, "%.0f", maxIncDiff)}，是支出增长主要来源"
        } else null
        val biggestDecreaseNote = if (maxDecCat != null && maxDecDiff <= -20.0) {
            "「$maxDecCat」${prevLabel}节省 ${String.format(Locale.CHINA, "%.0f", -maxDecDiff)}，控制得不错"
        } else null

        val maxSingleExpense = maxTx?.let { tx ->
            val d = Instant.ofEpochMilli(tx.date).atZone(zone).toLocalDate()
            SingleExpenseHighlight(
                category = tx.category?.ifBlank { "未分类" } ?: "未分类",
                amount = tx.effectiveAmount,
                remark = ThemeConfig.extractEditableRemark(tx.note, tx.remark),
                dateLabel = "${d.monthValue}月${d.dayOfMonth}日"
            )
        }

        // 高频去处 Top 3
        val topPlaces = placeCountMap.keys
            .sortedWith(compareByDescending<String> { placeCountMap[it] ?: 0 }.thenByDescending { placeSumMap[it] ?: 0.0 })
            .take(3)
            .map { PlaceStat(it, placeCountMap[it] ?: 0, placeSumMap[it] ?: 0.0) }

        val slotNames = arrayOf("早晨 (05-11点)", "午间 (11-15点)", "晚间 (15-22点)", "深夜 (22-05点)")
        val peakSlotIdx = slotSums.indices.maxByOrNull { slotSums[it] } ?: 2
        val peakTimeSlot = if (totalExpense > 0.004) slotNames[peakSlotIdx] else "暂无"

        val dowNames = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
        val peakDowIdx = dowCounts.indices.maxByOrNull { dowCounts[it] } ?: 0
        val peakDayOfWeek = if (expenseCount > 0) dowNames[peakDowIdx] else "暂无"

        val highestDayEntry = daySumMap.entries.maxByOrNull { it.value }
        val highestSpendDay = highestDayEntry?.let {
            DaySpendHighlight("${it.key.monthValue}月${it.key.dayOfMonth}日", it.value)
        }

        val today = LocalDate.now(zone)
        val effectiveEnd = if (endDate.isAfter(today)) today else endDate
        val totalDaysInScope = if (!effectiveEnd.isBefore(startDate)) {
            (ChronoUnit.DAYS.between(startDate, effectiveEnd) + 1L).toInt().coerceAtLeast(1)
        } else {
            (ChronoUnit.DAYS.between(startDate, endDate) + 1L).toInt().coerceAtLeast(1)
        }
        val activeSpendDays = daySumMap.keys.count { !it.isBefore(startDate) && !it.isAfter(effectiveEnd) }
        val zeroSpendDays = (totalDaysInScope - activeSpendDays).coerceAtLeast(0)

        val topTag = tagSumMap.entries.maxByOrNull { it.value }?.let {
            TagStat(it.key, tagCountMap[it.key] ?: 0, it.value)
        }

        // Card 4: 资产、待报销、大件与下月固定支出预警
        val allAssets = db.assetAccountDao().getAllAssetsSync().orEmpty()
        var positiveAssets = 0.0
        var liabilities = 0.0
        var creditLiabilityTotal = 0.0
        for (a in allAssets) {
            if (!a.isIncludedInTotal) continue
            when (a.type) {
                0, 3 -> positiveAssets += a.amount
                1 -> {
                    liabilities += a.amount
                    if (a.amount > 0.004) creditLiabilityTotal += a.amount
                }
            }
        }
        val netWorth = positiveAssets - liabilities

        // 全部待报销余额
        val allTxForPending = db.transactionDao().getAllTransactionsSync().orEmpty()
        var pendingReimburseTotal = 0.0
        var pendingReimburseCount = 0
        for (t in allTxForPending) {
            if (t.isSettled && t.type == 0 && t.reimburseStatus == Transaction.REIMBURSE_PENDING) {
                val p = t.pendingReimburseAmount
                if (p > 0.004) {
                    pendingReimburseTotal += p
                    pendingReimburseCount++
                }
            }
        }

        // 在用大件日均成本
        val allBigItems = db.bigItemDao().getAllBigItemsSync().orEmpty()
        val activeBigItems = allBigItems.filter { it.status == BigItem.STATUS_ACTIVE }
        val activeBigItemDailyCost = activeBigItems.sumOf { it.dailyCost }

        // 下月固定支出预警（周期记账 + 自动续费 + 当前信用卡/负债待还）
        val recurringMonthly = db.recurringRuleDao().getAllRulesSync().orEmpty()
            .filter { it.isEnabled && it.type == 0 }
            .sumOf { it.amount }
        val renewalsMonthly = AssistantConfig(context).renewalList.orEmpty()
            .sumOf { it.amount.toDouble() }
        val upcomingFixed = recurringMonthly + renewalsMonthly + creditLiabilityTotal
        val parts = mutableListOf<String>()
        if (recurringMonthly > 0.004) parts.add("周期记账 ${String.format(Locale.CHINA, "%.0f", recurringMonthly)}")
        if (renewalsMonthly > 0.004) parts.add("自动续费 ${String.format(Locale.CHINA, "%.0f", renewalsMonthly)}")
        if (creditLiabilityTotal > 0.004) parts.add("信用待还 ${String.format(Locale.CHINA, "%.0f", creditLiabilityTotal)}")
        val upcomingBreakdown = if (parts.isEmpty()) "暂无待扣固定支出或信用账单" else parts.joinToString(" + ")

        return ReportData(
            isYearly = isYearly,
            year = year,
            month = month,
            periodKey = periodKey,
            periodTitle = periodTitle,
            prevLabel = prevLabel,
            hasData = curList.isNotEmpty(),
            txCount = curList.size,
            totalExpense = totalExpense,
            totalIncome = totalIncome,
            netBalance = netBalance,
            savingsRate = savingsRate,
            expenseMomPercent = expenseMom,
            incomeMomPercent = incomeMom,
            personaTags = personaTags,
            topCategories = topCategories,
            biggestIncreaseNote = biggestIncreaseNote,
            biggestDecreaseNote = biggestDecreaseNote,
            maxSingleExpense = maxSingleExpense,
            totalReimbursedInPeriod = totalReimbursedInPeriod,
            topPlaces = topPlaces,
            peakTimeSlot = peakTimeSlot,
            peakDayOfWeek = peakDayOfWeek,
            highestSpendDay = highestSpendDay,
            zeroSpendDays = zeroSpendDays,
            totalDaysInScope = totalDaysInScope,
            topTag = topTag,
            netWorth = netWorth,
            pendingReimburseTotal = pendingReimburseTotal,
            pendingReimburseCount = pendingReimburseCount,
            activeBigItemDailyCost = activeBigItemDailyCost,
            activeBigItemCount = activeBigItems.size,
            upcomingFixedExpense = upcomingFixed,
            upcomingFixedBreakdown = upcomingBreakdown
        )
    }

    private fun extractMerchant(tx: Transaction): String {
        val raw = ThemeConfig.extractEditableRemark(tx.note, tx.remark).trim()
        if (raw.isEmpty()) return ""
        val cleaned = raw.replace(Regex("#[\\u4e00-\\u9fa5A-Za-z0-9_\\-]+"), "").trim()
        if (cleaned.length < 2) return ""
        return if (cleaned.length > 14) cleaned.substring(0, 14) else cleaned
    }

    // ================= 每月 1~3 日轻量触达提示 =================

    @JvmStatic
    fun getMonthlyPromptTarget(context: Context): IntArray? {
        val today = LocalDate.now()
        if (today.dayOfMonth > 3) return null
        val curYmKey = String.format(Locale.US, "%04d-%02d", today.year, today.monthValue)
        val prefs = context.getSharedPreferences(PREFS_REPORT, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_LAST_PROMPT_YM, "") == curYmKey) return null
        val prevYm = YearMonth.from(today).minusMonths(1)
        return intArrayOf(prevYm.year, prevYm.monthValue)
    }

    @JvmStatic
    fun markMonthlyPromptDismissed(context: Context) {
        val today = LocalDate.now()
        val curYmKey = String.format(Locale.US, "%04d-%02d", today.year, today.monthValue)
        context.getSharedPreferences(PREFS_REPORT, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_PROMPT_YM, curYmKey)
            .apply()
    }

    // ================= 按需 AI 财务点评（脱敏聚合 + 本地缓存） =================

    fun getCachedAiComment(context: Context, periodKey: String): String? {
        val raw = context.getSharedPreferences(PREFS_REPORT, Context.MODE_PRIVATE)
            .getString("ai_comment_$periodKey", null)
        return raw?.takeIf { it.isNotBlank() }
    }

    fun saveCachedAiComment(context: Context, periodKey: String, comment: String) {
        context.getSharedPreferences(PREFS_REPORT, Context.MODE_PRIVATE)
            .edit()
            .putString("ai_comment_$periodKey", comment)
            .apply()
    }

    fun requestAiComment(context: Context, report: ReportData): Result<String> {
        return try {
            val cfg = AiConfig.load(context)
            if (!cfg.enabled) {
                return Result.failure(IllegalStateException("请先在「设置 → AI 记账配置」中启用 AI 记账"))
            }
            val rawBase = (cfg.textBaseUrl?.takeIf { it.isNotBlank() } ?: cfg.baseUrl).orEmpty().trim()
            val apiKey = (cfg.textApiKey?.takeIf { it.isNotBlank() } ?: cfg.apiKey).orEmpty().trim()
            val model = cfg.textModel?.trim().orEmpty()
            if (rawBase.isEmpty() || apiKey.isEmpty() || model.isEmpty()) {
                return Result.failure(IllegalStateException("AI 文本模型配置不完整，请先在 AI 设置中填写接口与密钥"))
            }

            val endpoint = if (rawBase.endsWith("/chat/completions")) rawBase
            else rawBase.trimEnd('/') + "/chat/completions"

            val summaryBuilder = StringBuilder().apply {
                append("周期：${report.periodTitle}\n")
                append("总支出：${String.format(Locale.CHINA, "%.2f", report.totalExpense)}，总收入：${String.format(Locale.CHINA, "%.2f", report.totalIncome)}，净结余：${String.format(Locale.CHINA, "%.2f", report.netBalance)}\n")
                report.savingsRate?.let { append("结余率：${String.format(Locale.CHINA, "%.1f%%", it)}\n") }
                report.expenseMomPercent?.let { append("支出${report.prevLabel}：${String.format(Locale.CHINA, "%+.1f%%", it)}\n") }
                if (report.topCategories.isNotEmpty()) {
                    append("支出前三分类：")
                    append(report.topCategories.joinToString("、") { "${it.category}(${String.format(Locale.CHINA, "%.0f", it.amount)}, ${String.format(Locale.CHINA, "%.0f%%", it.ratio * 100f)})" })
                    append("\n")
                }
                report.biggestIncreaseNote?.let { append("变动归因：$it\n") }
                append("零消费天数：${report.zeroSpendDays}/${report.totalDaysInScope}天，消费高峰：${report.peakTimeSlot}\n")
                if (report.activeBigItemCount > 0) {
                    append("在用大件：${report.activeBigItemCount}件，日均成本 ${String.format(Locale.CHINA, "%.2f", report.activeBigItemDailyCost)}\n")
                }
                if (report.upcomingFixedExpense > 0.004) {
                    append("下月已知固定支出/待还：${String.format(Locale.CHINA, "%.0f", report.upcomingFixedExpense)}（${report.upcomingFixedBreakdown}）\n")
                }
            }

            val payload = JSONObject().apply {
                put("model", model)
                put("temperature", 0.7)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", "你是柏芸记账的温和个人财务顾问。请根据脱敏后的个人记账聚合数据，输出 160~240 字中文财务体检点评：先肯定亮点，再指出 1 个核心优化点，最后给出 2 条具体可执行的省钱或现金流建议。不要使用 Markdown 标题符号，直接分段清晰表达。")
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", summaryBuilder.toString())
                    })
                })
            }

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 45_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }

            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { it.write(payload.toString()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { it.readText() }
            conn.disconnect()

            if (code !in 200..299) {
                return Result.failure(IllegalStateException("AI 接口返回异常 ($code)"))
            }
            val json = JSONObject(body)
            val content = json.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                .orEmpty()
            if (content.isEmpty()) {
                return Result.failure(IllegalStateException("AI 未返回有效内容"))
            }
            saveCachedAiComment(context, report.periodKey, content)
            Result.success(content)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
