package com.example.budgetapp.aa

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.budgetapp.BackupManager
import com.example.budgetapp.ai.AiAccountingClient
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.LedgerEntity
import com.example.budgetapp.database.SplitExpenseEntity
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.xiaoai.XiaoAiCategoryMatcher
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * AA 结算按日逐笔导入个人账本（方式 A）+ 批量 AI 一/二级分类适配器：
 * 1. 仅提取我实际参与（myShareCents > 0）的 AA 账单，按原消费日期逐笔导入个人实摊金额
 * 2. 一次性打包调用用户已配置的文本 AI 模型，将每笔账单映射到用户真实的一/二级分类树（带白名单校验与本地降级兜底）
 * 3. 备注末尾自动附加对应项目的总金额，默认关联用户设置的默认资产账户，并记录已导入 expenseId 防止重复导入
 */
object AaAiCategoryMatcher {

    private const val TAG = "AaAiCategoryMatcher"
    private const val PREFS_NAME = "app_prefs"
    private const val KEY_IMPORTED_PREFIX = "aa_imported_expense_ids_"

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    data class ImportPreviewItem(
        val expenseId: String,
        val expenseDate: Long,
        val title: String,
        val totalAmountCents: Long,
        val myShareCents: Long,
        val originalCategory: String,
        val originalSubCategory: String,
        val originalNote: String,
        val matchedCategory: String,
        val matchedSubCategory: String,
        val remarkWithTotal: String,
        val alreadyImported: Boolean,
        val matchSource: String
    )

    data class BatchImportResult(
        val importedCount: Int,
        val totalImportedCents: Long,
        val assetId: Int,
        val assetName: String?
    )

    fun getImportedExpenseIds(context: Context, aaLedgerId: Long): Set<String> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet("$KEY_IMPORTED_PREFIX$aaLedgerId", null)
        return raw?.toSet() ?: emptySet()
    }

    fun markExpensesImported(context: Context, aaLedgerId: Long, expenseIds: Collection<String>) {
        if (expenseIds.isEmpty()) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = "$KEY_IMPORTED_PREFIX$aaLedgerId"
        val merged = HashSet(prefs.getStringSet(key, emptySet()) ?: emptySet())
        merged.addAll(expenseIds)
        prefs.edit().putStringSet(key, merged).apply()
    }

    fun buildRemarkWithTotal(
        ledgerName: String,
        title: String,
        originalNote: String,
        totalAmountCents: Long,
        currency: String
    ): String {
        val cleanLedger = ledgerName.trim().ifEmpty { "AA行程" }
        val cleanTitle = title.trim().ifEmpty { "AA消费" }
        val cleanNote = originalNote.trim()
        val base = if (cleanNote.isNotEmpty() && !cleanNote.equals(cleanTitle, ignoreCase = true)) {
            "AA·$cleanLedger·$cleanTitle($cleanNote)"
        } else {
            "AA·$cleanLedger·$cleanTitle"
        }
        val totalStr = "$currency${AaSplitCalculator.formatCents(totalAmountCents)}"
        return "$base（总金额 $totalStr）"
    }

    /**
     * 后台批量准备导入预览清单（先过一遍用户 AI 匹配一/二级分类，失败或未配置自动降级本地匹配）
     */
    fun prepareImportPreview(
        context: Context,
        ledger: LedgerEntity,
        myMemberId: String?,
        expenses: List<SplitExpenseEntity>,
        currency: String,
        onResult: (items: List<ImportPreviewItem>, aiSummary: String) -> Unit
    ) {
        val appCtx = context.applicationContext
        executor.execute {
            try {
                if (myMemberId.isNullOrBlank()) {
                    mainHandler.post { onResult(emptyList(), "未绑定当前成员视角") }
                    return@execute
                }

                val importedIds = getImportedExpenseIds(appCtx, ledger.id)
                val myExpenses = expenses
                    .filter { !it.isDeleted && it.totalAmount > 0L }
                    .mapNotNull { exp ->
                        val shares = AaSplitCalculator.parseShares(exp.sharesJson)
                        val myShare = shares[myMemberId] ?: 0L
                        if (myShare > 0L) exp to myShare else null
                    }
                    .sortedByDescending { it.first.expenseDate }

                if (myExpenses.isEmpty()) {
                    mainHandler.post { onResult(emptyList(), "当前没有需要导入的个人分摊账单") }
                    return@execute
                }

                val subEnabled = CategoryManager.isSubCategoryEnabled(appCtx)
                val userCategories = CategoryManager.getExpenseCategories(appCtx)
                    .filter { it.isNotBlank() && it != "自定义" }
                val categoryTree = LinkedHashMap<String, List<String>>()
                for (cat in userCategories) {
                    val subs = if (subEnabled) {
                        CategoryManager.getSubCategories(appCtx, cat).filter { it.isNotBlank() }
                    } else {
                        emptyList()
                    }
                    categoryTree[cat] = subs
                }

                // 1. 尝试单次批量调用云端文本 AI 匹配用户一/二级分类
                var aiMatchedMap: Map<String, Pair<String, String>> = emptyMap()
                var aiSummary = "已使用本地规则匹配分类"
                val aiConfig = AiConfig.load(appCtx)
                if (aiConfig != null && aiConfig.isTextReady) {
                    try {
                        aiMatchedMap = requestBatchAiCategories(
                            aiConfig = aiConfig,
                            ledgerName = ledger.name.orEmpty(),
                            myExpenses = myExpenses,
                            categoryTree = categoryTree,
                            subEnabled = subEnabled
                        )
                        aiSummary = if (aiMatchedMap.isNotEmpty()) {
                            "已通过 AI 自动匹配一/二级分类（点击条目可微调）"
                        } else {
                            "AI 返回为空，已自动降级本地分类匹配"
                        }
                    } catch (e: Throwable) {
                        Log.w(TAG, "Batch AI category match failed, fallback to local", e)
                        aiSummary = "AI 请求失败，已自动降级本地分类匹配"
                    }
                } else {
                    aiSummary = "未配置文本 AI 模型，已使用本地规则匹配分类"
                }

                val fallbackDefaultCat = userCategories.firstOrNull() ?: "其他"

                // 2. 组装最终预览列表（白名单校验 + 本地兜底 + 备注末尾追加总金额）
                val resultItems = myExpenses.map { (exp, myShareCents) ->
                    val title = exp.title?.trim()?.ifEmpty { exp.category?.trim().orEmpty() }
                        ?.ifEmpty { "AA消费" } ?: "AA消费"
                    val origCat = exp.category?.trim().orEmpty()
                    val origSub = exp.subCategory?.trim().orEmpty()
                    val origNote = exp.note?.trim().orEmpty()

                    val aiPair = aiMatchedMap[exp.expenseId]
                    val (finalCat, finalSub, source) = if (aiPair != null && categoryTree.containsKey(aiPair.first)) {
                        val validSubs = categoryTree[aiPair.first].orEmpty()
                        val validSub = if (subEnabled && aiPair.second in validSubs) aiPair.second else ""
                        Triple(aiPair.first, validSub, "ai")
                    } else {
                        val queryNote = listOf(title, origNote).filter { it.isNotBlank() }.joinToString(" ")
                        val local = XiaoAiCategoryMatcher.matchFast(appCtx, 0, origCat, queryNote)
                        val resolvedCat = when {
                            categoryTree.containsKey(local.category) -> local.category
                            categoryTree.containsKey(origCat) -> origCat
                            else -> fallbackDefaultCat
                        }
                        val validSubs = categoryTree[resolvedCat].orEmpty()
                        val resolvedSub = when {
                            !subEnabled -> ""
                            local.subCategory in validSubs -> local.subCategory
                            origSub in validSubs -> origSub
                            else -> ""
                        }
                        Triple(resolvedCat, resolvedSub, "local")
                    }

                    val remark = buildRemarkWithTotal(
                        ledgerName = ledger.name.orEmpty(),
                        title = title,
                        originalNote = origNote,
                        totalAmountCents = exp.totalAmount,
                        currency = currency
                    )

                    ImportPreviewItem(
                        expenseId = exp.expenseId,
                        expenseDate = if (exp.expenseDate > 0L) exp.expenseDate else System.currentTimeMillis(),
                        title = title,
                        totalAmountCents = exp.totalAmount,
                        myShareCents = myShareCents,
                        originalCategory = origCat,
                        originalSubCategory = origSub,
                        originalNote = origNote,
                        matchedCategory = finalCat,
                        matchedSubCategory = finalSub,
                        remarkWithTotal = remark,
                        alreadyImported = importedIds.contains(exp.expenseId),
                        matchSource = source
                    )
                }

                mainHandler.post { onResult(resultItems, aiSummary) }
            } catch (e: Throwable) {
                Log.e(TAG, "prepareImportPreview failed", e)
                mainHandler.post { onResult(emptyList(), "准备导入清单失败：${e.message}") }
            }
        }
    }

    private fun requestBatchAiCategories(
        aiConfig: AiConfig,
        ledgerName: String,
        myExpenses: List<Pair<SplitExpenseEntity, Long>>,
        categoryTree: Map<String, List<String>>,
        subEnabled: Boolean
    ): Map<String, Pair<String, String>> {
        if (categoryTree.isEmpty() || myExpenses.isEmpty()) return emptyMap()

        val treeJson = JSONObject()
        for ((cat, subs) in categoryTree) {
            val arr = JSONArray()
            subs.forEach { arr.put(it) }
            treeJson.put(cat, arr)
        }

        val itemsArr = JSONArray()
        for ((exp, myShareCents) in myExpenses) {
            itemsArr.put(
                JSONObject().apply {
                    put("id", exp.expenseId)
                    put("title", com.example.budgetapp.ai.AiPrivacySanitizer.sanitizeForCloudAi(exp.title.orEmpty()))
                    put("origCategory", exp.category.orEmpty())
                    put("origSubCategory", exp.subCategory.orEmpty())
                    put("note", com.example.budgetapp.ai.AiPrivacySanitizer.sanitizeForCloudAi(exp.note.orEmpty()))
                    put("totalYuan", AaSplitCalculator.formatCents(exp.totalAmount))
                    put("myShareYuan", AaSplitCalculator.formatCents(myShareCents))
                }
            )
        }

        val systemPrompt = buildString {
            append("你是个人记账分类助手。请为 AA 行程「").append(ledgerName).append("」的每一笔待导入支出，严格从下方【用户支出分类树】中选择最贴合的一级分类")
            if (subEnabled) {
                append("与二级分类（若该一级分类下无合适二级分类则 subCategory 填空字符串 \"\"）")
            } else {
                append("（当前未开启二级分类，subCategory 一律填空字符串 \"\"）")
            }
            append("。\n要求：\n")
            append("1. category 必须严格等于分类树中的键名，严禁编造不存在的分类。\n")
            append("2. subCategory 必须严格等于对应一级分类数组中的某一项或空字符串 \"\"。\n")
            append("3. 只返回纯 JSON 数组，不要任何解释或 Markdown 代码块，格式：[{\"id\":\"...\",\"category\":\"...\",\"subCategory\":\"...\"}]\n")
            append("【用户支出分类树】：\n")
            append(treeJson.toString())
        }

        val userPrompt = "请为以下 AA 账单匹配分类：\n${itemsArr}"
        val client = AiAccountingClient()
        client.setConfig(aiConfig)
        val rawReply = client.completeTextFast(systemPrompt, userPrompt, 1200)
        return parseAiBatchReply(rawReply)
    }

    private fun parseAiBatchReply(rawReply: String?): Map<String, Pair<String, String>> {
        if (rawReply.isNullOrBlank()) return emptyMap()
        var cleaned = rawReply.trim()
        if (cleaned.startsWith("```")) {
            cleaned = cleaned.replace(Regex("^```[a-zA-Z]*\\s*"), "").replace(Regex("\\s*```$"), "").trim()
        }
        val startIdx = cleaned.indexOf('[')
        val endIdx = cleaned.lastIndexOf(']')
        if (startIdx < 0 || endIdx <= startIdx) return emptyMap()

        val jsonSlice = cleaned.substring(startIdx, endIdx + 1)
        val arr = JSONArray(jsonSlice)
        val out = LinkedHashMap<String, Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            val cat = obj.optString("category", "").trim()
            val sub = obj.optString("subCategory", "").trim()
            if (id.isNotEmpty() && cat.isNotEmpty()) {
                out[id] = cat to sub
            }
        }
        return out
    }

    /**
     * 执行批量按日逐笔导入个人账本，自动关联用户设置的默认资产账户并扣减对应金额。
     */
    fun executeBatchImport(
        context: Context,
        aaLedgerId: Long,
        targetNormalLedgerId: Long,
        items: List<ImportPreviewItem>,
        onDone: (Result<BatchImportResult>) -> Unit
    ) {
        val appCtx = context.applicationContext
        AppDatabase.databaseWriteExecutor.execute {
            try {
                if (items.isEmpty()) {
                    mainHandler.post { onDone(Result.failure(IllegalArgumentException("请至少选择 1 笔账单"))) }
                    return@execute
                }
                val db = AppDatabase.getDatabase(appCtx)
                var resolvedLedgerId = targetNormalLedgerId
                val targetLedger = db.ledgerDao().getLedgerByIdSync(resolvedLedgerId)
                if (targetLedger == null || targetLedger.isAaMode) {
                    resolvedLedgerId = LedgerManager.getDefaultLedgerIdSync(appCtx)
                }

                val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val currencySymbol = prefs.getString("default_currency_symbol", "¥") ?: "¥"

                val assistantConfig = AssistantConfig(appCtx)
                var resolvedAssetId = 0
                var resolvedAssetName: String? = null
                if (assistantConfig.isAssetsEnabled) {
                    val defaultAssetId = assistantConfig.defaultAssetId
                    if (defaultAssetId > 0) {
                        val acc = db.assetAccountDao().getAssetByIdSync(defaultAssetId)
                        if (acc != null) {
                            resolvedAssetId = acc.id
                            resolvedAssetName = acc.name
                        }
                    }
                }

                val timeFmt = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
                var totalImportedCents = 0L
                val importedIds = ArrayList<String>(items.size)

                db.runInTransaction {
                    for (item in items) {
                        if (item.myShareCents <= 0L) continue
                        val amountYuan = item.myShareCents / 100.0
                        val tx = Transaction().apply {
                            date = item.expenseDate
                            type = 0 // 支出
                            category = item.matchedCategory.ifBlank { "其他" }
                            subCategory = item.matchedSubCategory
                            amount = amountYuan
                            note = timeFmt.format(Date(item.expenseDate))
                            remark = item.remarkWithTotal
                            assetId = resolvedAssetId
                            this.currencySymbol = currencySymbol
                            isSettled = true
                            ledgerId = resolvedLedgerId
                        }
                        db.transactionDao().insert(tx)
                        totalImportedCents += item.myShareCents
                        importedIds.add(item.expenseId)
                    }

                    if (resolvedAssetId > 0 && totalImportedCents > 0L) {
                        val acc = db.assetAccountDao().getAssetByIdSync(resolvedAssetId)
                        if (acc != null) {
                            val deltaYuan = totalImportedCents / 100.0
                            // 普通资产(0)支出减余额；负债账户(1，如信用卡/花呗)支出增加待还欠款
                            if (acc.type == 1) {
                                acc.amount += deltaYuan
                            } else {
                                acc.amount -= deltaYuan
                            }
                            acc.updateTime = System.currentTimeMillis()
                            db.assetAccountDao().update(acc)
                        }
                    }
                }

                markExpensesImported(appCtx, aaLedgerId, importedIds)
                BackupManager.triggerAutoUploadIfEnabled(appCtx)

                val result = BatchImportResult(
                    importedCount = importedIds.size,
                    totalImportedCents = totalImportedCents,
                    assetId = resolvedAssetId,
                    assetName = resolvedAssetName
                )
                mainHandler.post { onDone(Result.success(result)) }
            } catch (e: Throwable) {
                Log.e(TAG, "executeBatchImport failed", e)
                mainHandler.post { onDone(Result.failure(e)) }
            }
        }
    }
}
