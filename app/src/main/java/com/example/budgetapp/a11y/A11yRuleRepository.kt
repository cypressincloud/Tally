package com.example.budgetapp.a11y

import android.content.Context
import org.json.JSONArray
import java.io.File

/**
 * 无障碍规则集仓库：负责本地持久化、内置默认规则集、JSON 导入导出与引擎开关。
 */
object A11yRuleRepository {

    private const val PREFS_NAME = "app_prefs"
    private const val KEY_RULE_ENGINE_ENABLED = "a11y_rule_engine_enabled"
    private const val KEY_LEGACY_FALLBACK_ENABLED = "a11y_legacy_fallback_enabled"
    private const val KEY_RULES_SCHEMA_VER = "a11y_rules_builtin_ver"
    private const val CURRENT_BUILTIN_VER = 2
    private const val RULES_FILE_NAME = "a11y_rules_v1.json"

    @Volatile
    private var cachedRules: List<A11yRule>? = null
    @Volatile
    private var cachedEnabledPackages: Set<String> = emptySet()

    data class ImportResult(
        val success: Boolean,
        val importedCount: Int,
        val totalCount: Int,
        val message: String
    )

    @JvmStatic
    fun isRuleEngineEnabled(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_RULE_ENGINE_ENABLED, true)
    }

    @JvmStatic
    fun setRuleEngineEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_RULE_ENGINE_ENABLED, enabled)
            .apply()
        com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context)
    }

    /** 是否保留原有微信/支付宝硬编码逻辑作为默认兜底 */
    @JvmStatic
    fun isLegacyFallbackEnabled(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_LEGACY_FALLBACK_ENABLED, true)
    }

    @JvmStatic
    fun setLegacyFallbackEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LEGACY_FALLBACK_ENABLED, enabled)
            .apply()
        com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context)
    }

    /**
     * 内置默认规则集（完整覆盖项目原有 9 个应用、21 个支付/账单页面，可查看、开关、复制修改、一键恢复与导出）。
     */
    @JvmStatic
    fun getDefaultBuiltInRules(): List<A11yRule> = listOf(
        // ==================== 微信 (com.tencent.mm) ====================
        A11yRule(
            id = "builtin_wechat_pay_success",
            name = "微信 · 支付成功页",
            enabled = true,
            priority = 95,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("支付成功", "完成"),
            mustNotContainTexts = listOf("账单详情", "申请退款"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]\\s*([0-9]+(?:\\.[0-9]{1,2})?)"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付成功", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            cooldownSeconds = 5
        ),
        A11yRule(
            id = "builtin_wechat_merchant_app_pay_success",
            name = "微信 · 商户/小程序支付成功页",
            enabled = true,
            priority = 93,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("支付成功", "商户"),
            mustNotContainTexts = listOf("账单详情"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]\\s*([0-9]+(?:\\.[0-9]{1,2})?)"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商户", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            cooldownSeconds = 5
        ),
        A11yRule(
            id = "builtin_wechat_payment_confirm",
            name = "微信 · 支付确认页",
            enabled = true,
            priority = 90,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("立即支付"),
            mustNotContainTexts = listOf("账单详情"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]\\s*([0-9]+(?:\\.[0-9]{1,2})?)"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款给", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            cooldownSeconds = 5
        ),
        A11yRule(
            id = "builtin_wechat_bill_detail",
            name = "微信 · 账单详情页",
            enabled = true,
            priority = 88,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("账单详情", "支付时间"),
            txTypeMode = A11yRule.TX_TYPE_AUTO,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[-+]?\\s*[¥￥]?\\s*([0-9]+\\.[0-9]{2})"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商品", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付方式", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付时间", 1),
            cooldownSeconds = 6
        ),
        A11yRule(
            id = "builtin_wechat_red_packet",
            name = "微信 · 红包领取页（收入）",
            enabled = true,
            priority = 87,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("已存入零钱"),
            txTypeMode = A11yRule.TX_TYPE_INCOME,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "([0-9]+\\.[0-9]{2})\\s*元?"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "的红包", 1),
            assetSelector = FieldSelector(),
            cooldownSeconds = 6
        ),
        A11yRule(
            id = "builtin_wechat_transfer_pending",
            name = "微信 · 转账待收款页",
            enabled = true,
            priority = 86,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("待确认收款"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]\\s*([0-9]+(?:\\.[0-9]{1,2})?)"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "转账说明", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "转账时间", 1),
            cooldownSeconds = 6
        ),
        A11yRule(
            id = "builtin_wechat_transfer_received",
            name = "微信 · 转账已收款页",
            enabled = true,
            priority = 86,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("已收款", "转账时间"),
            txTypeMode = A11yRule.TX_TYPE_AUTO,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]\\s*([0-9]+(?:\\.[0-9]{1,2})?)"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "转账说明", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "转账时间", 1),
            cooldownSeconds = 6
        ),
        A11yRule(
            id = "builtin_wechat_qr_transfer",
            name = "微信 · 二维码收付款/转账页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("转账金额"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]\\s*([0-9]+(?:\\.[0-9]{1,2})?)"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "转账给", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            cooldownSeconds = 5
        ),
        A11yRule(
            id = "builtin_wechat_merchant_transfer",
            name = "微信 · 向商家付款页",
            enabled = true,
            priority = 84,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("向商家付款"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]\\s*([0-9]+(?:\\.[0-9]{1,2})?)"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "向商家付款", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            cooldownSeconds = 5
        ),

        // ==================== 支付宝 (com.eg.android.AlipayGphone) ====================
        A11yRule(
            id = "builtin_alipay_pay_success",
            name = "支付宝 · 支付成功页",
            enabled = true,
            priority = 95,
            isBuiltIn = true,
            packageName = "com.eg.android.AlipayGphone",
            mustContainTexts = listOf("支付成功", "完成"),
            mustNotContainTexts = listOf("账单详情"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]?\\s*([0-9]+\\.[0-9]{2})"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "收款方", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            cooldownSeconds = 5
        ),
        A11yRule(
            id = "builtin_alipay_transfer_detail",
            name = "支付宝 · 个人转账账单详情页",
            enabled = true,
            priority = 92,
            isBuiltIn = true,
            packageName = "com.eg.android.AlipayGphone",
            mustContainTexts = listOf("账单详情", "转账备注"),
            txTypeMode = A11yRule.TX_TYPE_AUTO,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[-+]?\\s*([0-9]+\\.[0-9]{2})"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "转账备注", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "创建时间", 1),
            cooldownSeconds = 6
        ),
        A11yRule(
            id = "builtin_alipay_bill_detail",
            name = "支付宝 · 账单详情/免密支付页",
            enabled = true,
            priority = 88,
            isBuiltIn = true,
            packageName = "com.eg.android.AlipayGphone",
            mustContainTexts = listOf("账单详情", "创建时间"),
            txTypeMode = A11yRule.TX_TYPE_AUTO,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[-+]?\\s*([0-9]+\\.[0-9]{2})"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商品说明", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "创建时间", 1),
            cooldownSeconds = 6
        ),

        // ==================== 拼多多 (com.xunmeng.pinduoduo) ====================
        A11yRule(
            id = "builtin_pdd_payment",
            name = "拼多多 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.xunmeng.pinduoduo",
            mustContainTexts = listOf("支付成功"),
            mustNotContainTexts = listOf("订单编号"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]\\s*([0-9]+(?:\\.[0-9]{1,2})?)"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付成功", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付方式", 1),
            cooldownSeconds = 5
        ),
        A11yRule(
            id = "builtin_pdd_order_detail",
            name = "拼多多 · 订单详情页",
            enabled = true,
            priority = 84,
            isBuiltIn = true,
            packageName = "com.xunmeng.pinduoduo",
            mustContainTexts = listOf("实付", "订单编号"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            amountSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "实付", 1),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "订单编号", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付方式", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "下单时间", 1),
            cooldownSeconds = 6
        ),

        // ==================== 京东 (com.jingdong.app.mall) ====================
        A11yRule(
            id = "builtin_jd_pay_success",
            name = "京东 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.jingdong.app.mall",
            mustContainTexts = listOf("支付成功"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]\\s*([0-9]+(?:\\.[0-9]{1,2})?)"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付成功", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付方式", 1),
            cooldownSeconds = 5
        ),

        // ==================== 抖音 & 抖省省 ====================
        A11yRule(
            id = "builtin_douyin_payment",
            name = "抖音 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.ss.android.ugc.aweme",
            mustContainTexts = listOf("支付成功"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]\\s*([0-9]+(?:\\.[0-9]{1,2})?)"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付成功", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付方式", 1),
            cooldownSeconds = 5
        ),
        A11yRule(
            id = "builtin_doushengsheng_payment",
            name = "抖省省 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.ss.android.ugc.lifeservices",
            mustContainTexts = listOf("支付成功"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]\\s*([0-9]+(?:\\.[0-9]{1,2})?)"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付成功", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            cooldownSeconds = 5
        ),

        // ==================== 通义千问 (com.aliyun.tongyi) ====================
        A11yRule(
            id = "builtin_qwen_payment_confirm",
            name = "通义千问 · 确认付款页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.aliyun.tongyi",
            mustContainTexts = listOf("确认付款"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]\\s*([0-9]+(?:\\.[0-9]{1,2})?)"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "确认付款", 1),
            cooldownSeconds = 5
        ),

        // ==================== 云闪付 (com.unionpay) ====================
        A11yRule(
            id = "builtin_unionpay_pay_success",
            name = "云闪付 · 付款成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.unionpay",
            mustContainTexts = listOf("付款成功"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]?\\s*([0-9]+\\.[0-9]{2})"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商户名称", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款卡", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "交易时间", 1),
            cooldownSeconds = 5
        ),
        A11yRule(
            id = "builtin_unionpay_bill_detail",
            name = "云闪付 · 账单详情页",
            enabled = true,
            priority = 84,
            isBuiltIn = true,
            packageName = "com.unionpay",
            mustContainTexts = listOf("交易时间", "商户名称"),
            txTypeMode = A11yRule.TX_TYPE_AUTO,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[-+]?\\s*[¥￥]?\\s*([0-9]+\\.[0-9]{2})"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商户名称", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款卡", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "交易时间", 1),
            cooldownSeconds = 6
        ),

        // ==================== 美团 (com.sankuai.meituan) ====================
        A11yRule(
            id = "builtin_meituan_pay_success",
            name = "美团 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.sankuai.meituan",
            mustContainTexts = listOf("支付成功"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]\\s*([0-9]+(?:\\.[0-9]{1,2})?)"),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付成功", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付方式", 1),
            cooldownSeconds = 5
        )
    )

    @JvmStatic
    fun hasEnabledRuleForPackage(context: Context, packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        if (cachedRules == null) {
            loadRules(context)
        }
        return packageName in cachedEnabledPackages
    }

    @JvmStatic
    @Synchronized
    fun loadRules(context: Context): List<A11yRule> {
        cachedRules?.let { return it }
        val appCtx = context.applicationContext
        val file = File(appCtx.filesDir, RULES_FILE_NAME)
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!file.exists()) {
            val defaults = getDefaultBuiltInRules()
            saveRulesInternal(appCtx, defaults)
            prefs.edit().putInt(KEY_RULES_SCHEMA_VER, CURRENT_BUILTIN_VER).apply()
            return defaults
        }
        return try {
            val raw = file.readText(Charsets.UTF_8)
            val parsed = A11yRuleSet.fromJsonString(raw)?.rules
            if (parsed != null) {
                val savedVer = prefs.getInt(KEY_RULES_SCHEMA_VER, 1)
                if (savedVer < CURRENT_BUILTIN_VER) {
                    // 增量补全新增的内置默认规则，不覆盖用户自定义规则
                    val existingIds = parsed.map { it.id }.toSet()
                    val merged = parsed.toMutableList()
                    for (def in getDefaultBuiltInRules()) {
                        if (def.id !in existingIds) {
                            merged.add(def)
                        }
                    }
                    saveRulesInternal(appCtx, merged)
                    prefs.edit().putInt(KEY_RULES_SCHEMA_VER, CURRENT_BUILTIN_VER).apply()
                    merged
                } else {
                    updateCache(parsed)
                    parsed
                }
            } else {
                val defaults = getDefaultBuiltInRules()
                updateCache(defaults)
                defaults
            }
        } catch (_: Throwable) {
            val defaults = getDefaultBuiltInRules()
            updateCache(defaults)
            defaults
        }
    }

    @JvmStatic
    @Synchronized
    fun saveRules(context: Context, rules: List<A11yRule>) {
        saveRulesInternal(context.applicationContext, rules)
    }

    @JvmStatic
    @Synchronized
    fun upsertRule(context: Context, rule: A11yRule): List<A11yRule> {
        val current = loadRules(context).toMutableList()
        val idx = current.indexOfFirst { it.id == rule.id }
        if (idx >= 0) {
            current[idx] = rule
        } else {
            current.add(0, rule)
        }
        saveRulesInternal(context.applicationContext, current)
        return current
    }

    @JvmStatic
    @Synchronized
    fun deleteRule(context: Context, ruleId: String): List<A11yRule> {
        val updated = loadRules(context).filterNot { it.id == ruleId }
        saveRulesInternal(context.applicationContext, updated)
        return updated
    }

    @JvmStatic
    @Synchronized
    fun resetToDefaults(context: Context): List<A11yRule> {
        val defaults = getDefaultBuiltInRules()
        saveRulesInternal(context.applicationContext, defaults)
        return defaults
    }

    @JvmStatic
    fun exportRuleSetJson(context: Context): String {
        val rules = loadRules(context)
        return A11yRuleSet(
            name = "柏芸记账无障碍规则集",
            version = 1,
            author = "柏芸记账用户",
            updatedAt = System.currentTimeMillis(),
            rules = rules
        ).toJsonString(pretty = true)
    }

    @JvmStatic
    @Synchronized
    fun importRuleSetJson(context: Context, jsonText: String, merge: Boolean): ImportResult {
        val parsed = A11yRuleSet.fromJsonString(jsonText)
            ?: return ImportResult(false, 0, loadRules(context).size, "规则集 JSON 格式无效")
        if (parsed.rules.isEmpty()) {
            return ImportResult(false, 0, loadRules(context).size, "规则集中没有任何有效规则")
        }
        val finalList = if (merge) {
            val map = LinkedHashMap<String, A11yRule>()
            for (r in loadRules(context)) map[r.id] = r
            for (r in parsed.rules) map[r.id] = r
            map.values.toList()
        } else {
            parsed.rules
        }
        saveRulesInternal(context.applicationContext, finalList)
        return ImportResult(
            success = true,
            importedCount = parsed.rules.size,
            totalCount = finalList.size,
            message = if (merge) "已合并导入 ${parsed.rules.size} 条规则" else "已覆盖导入 ${parsed.rules.size} 条规则"
        )
    }

    private fun updateCache(rules: List<A11yRule>) {
        cachedRules = rules
        cachedEnabledPackages = rules.filter { it.enabled && it.packageName.isNotBlank() }
            .map { it.packageName }
            .toSet()
    }

    private fun saveRulesInternal(appCtx: Context, rules: List<A11yRule>) {
        updateCache(rules)
        try {
            val file = File(appCtx.filesDir, RULES_FILE_NAME)
            val json = A11yRuleSet(
                name = "柏芸记账无障碍规则集",
                version = 1,
                updatedAt = System.currentTimeMillis(),
                rules = rules
            ).toJsonString(pretty = false)
            file.writeText(json, Charsets.UTF_8)
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(appCtx)
        } catch (_: Throwable) {
        }
    }
}

/**
 * 持久化最近 20 条无障碍节点树快照，与「日志」页深度集成（供一键建规则与沙盒试跑）。
 */
object A11ySnapshotStore {
    private const val SNAPSHOT_FILE = "a11y_node_snapshots_v1.json"
    private const val MAX_SNAPSHOTS = 20

    @Volatile
    private var cache: MutableList<A11yNodeSnapshot>? = null

    @JvmStatic
    @Synchronized
    fun loadSnapshots(context: Context): List<A11yNodeSnapshot> {
        cache?.let { return it.toList() }
        val file = File(context.applicationContext.cacheDir, SNAPSHOT_FILE)
        val list = ArrayList<A11yNodeSnapshot>()
        if (file.exists()) {
            try {
                val arr = JSONArray(file.readText(Charsets.UTF_8))
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { list.add(A11yNodeSnapshot.fromJson(it)) }
                }
            } catch (_: Throwable) {
            }
        }
        cache = list
        return list.toList()
    }

    @JvmStatic
    @Synchronized
    fun saveSnapshot(context: Context, snapshot: A11yNodeSnapshot) {
        if (snapshot.nodes.isEmpty()) return
        val list = loadSnapshots(context).toMutableList()
        // 若与最新一条包名、Activity 和节点数完全一致且间隔 < 2.5s，去重覆盖
        val latest = list.firstOrNull()
        if (latest != null &&
            latest.packageName == snapshot.packageName &&
            latest.activityName == snapshot.activityName &&
            latest.nodes.size == snapshot.nodes.size &&
            (snapshot.timestamp - latest.timestamp) < 2500L
        ) {
            list[0] = snapshot
        } else {
            list.add(0, snapshot)
        }
        while (list.size > MAX_SNAPSHOTS) {
            list.removeAt(list.lastIndex)
        }
        cache = list
        persist(context.applicationContext, list)
    }

    @JvmStatic
    @Synchronized
    fun getById(context: Context, id: String?): A11yNodeSnapshot? {
        if (id.isNullOrBlank()) return null
        return loadSnapshots(context).firstOrNull { it.id == id }
    }

    @JvmStatic
    @Synchronized
    fun clearAll(context: Context) {
        cache = mutableListOf()
        try {
            File(context.applicationContext.cacheDir, SNAPSHOT_FILE).delete()
        } catch (_: Throwable) {
        }
    }

    private fun persist(appCtx: Context, list: List<A11yNodeSnapshot>) {
        try {
            val arr = JSONArray()
            for (s in list) arr.put(s.toJson())
            File(appCtx.cacheDir, SNAPSHOT_FILE).writeText(arr.toString(), Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }
}
