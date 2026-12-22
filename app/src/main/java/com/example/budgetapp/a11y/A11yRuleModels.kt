package com.example.budgetapp.a11y

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 单个字段的节点定位与提取配置。
 */
data class FieldSelector(
    val mode: String = MODE_NONE,
    val value: String = "",
    val offset: Int = 1,
    val extractRegex: String = ""
) {
    fun isConfigured(): Boolean = when (mode) {
        MODE_NONE -> false
        MODE_SMART_AMOUNT, MODE_SMART_TIME -> true
        else -> value.isNotBlank()
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("mode", mode)
        put("value", value)
        put("offset", offset)
        put("extractRegex", extractRegex)
    }

    companion object {
        const val MODE_NONE = "NONE"
        const val MODE_VIEW_ID = "VIEW_ID"
        const val MODE_ANCHOR_NEXT = "ANCHOR_NEXT"
        const val MODE_REGEX = "REGEX"
        const val MODE_INDEX = "INDEX"
        const val MODE_SMART_AMOUNT = "SMART_AMOUNT"
        const val MODE_SMART_TIME = "SMART_TIME"

        val ALL_MODES = listOf(
            MODE_NONE,
            MODE_ANCHOR_NEXT,
            MODE_SMART_AMOUNT,
            MODE_SMART_TIME,
            MODE_VIEW_ID,
            MODE_REGEX,
            MODE_INDEX
        )
        val ALL_MODE_LABELS = listOf(
            "不提取",
            "锚点定位",
            "智能主金额",
            "智能交易时间",
            "节点 ID",
            "全文正则",
            "节点序号"
        )

        fun fromJson(obj: JSONObject?): FieldSelector {
            if (obj == null) return FieldSelector()
            return FieldSelector(
                mode = obj.optString("mode", MODE_NONE),
                value = obj.optString("value", ""),
                offset = obj.optInt("offset", 1),
                extractRegex = obj.optString("extractRegex", "")
            )
        }
    }
}

/**
 * 单条无障碍自动记账规则。
 */
data class A11yRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val enabled: Boolean = true,
    val priority: Int = 50,
    val isBuiltIn: Boolean = false,
    val packageName: String = "",
    val activityContains: String = "",
    val mustContainTexts: List<String> = emptyList(),
    val mustNotContainTexts: List<String> = emptyList(),
    /** 0 = 支出, 1 = 收入, 2 = 自动判断, 3 = 转账 */
    val txTypeMode: Int = 0,
    val incomeKeywords: List<String> = listOf("收款", "退款", "已存入", "转入", "收到"),
    val transferKeywords: List<String> = DEFAULT_TRANSFER_KEYWORDS,
    val amountSelector: FieldSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]\\s*([0-9]+(?:\\.[0-9]{1,2})?)"),
    val remarkSelector: FieldSelector = FieldSelector(),
    val assetSelector: FieldSelector = FieldSelector(),
    val targetAssetSelector: FieldSelector = FieldSelector(),
    val timeSelector: FieldSelector = FieldSelector(),
    val fixedCategory: String = "",
    /** 0 = 跟随全局, 1 = 强制弹窗确认, 2 = 强制静默入库 */
    val triggerMode: Int = 0,
    val cooldownSeconds: Int = 5
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("enabled", enabled)
        put("priority", priority)
        put("isBuiltIn", isBuiltIn)
        put("packageName", packageName)
        put("activityContains", activityContains)
        put("mustContainTexts", JSONArray(mustContainTexts))
        put("mustNotContainTexts", JSONArray(mustNotContainTexts))
        put("txTypeMode", txTypeMode)
        put("incomeKeywords", JSONArray(incomeKeywords))
        put("transferKeywords", JSONArray(transferKeywords))
        put("amountSelector", amountSelector.toJson())
        put("remarkSelector", remarkSelector.toJson())
        put("assetSelector", assetSelector.toJson())
        put("targetAssetSelector", targetAssetSelector.toJson())
        put("timeSelector", timeSelector.toJson())
        put("fixedCategory", fixedCategory)
        put("triggerMode", triggerMode)
        put("cooldownSeconds", cooldownSeconds)
    }

    companion object {
        const val TX_TYPE_EXPENSE = 0
        const val TX_TYPE_INCOME = 1
        const val TX_TYPE_AUTO = 2
        const val TX_TYPE_TRANSFER = 3

        val DEFAULT_TRANSFER_KEYWORDS = listOf(
            "零钱提现", "零钱充值", "信用卡还款", "还花呗", "还白条",
            "余额宝转入", "余额宝转出", "转入零钱通", "零钱通转出", "本人银行卡"
        )

        const val TRIGGER_FOLLOW_GLOBAL = 0
        const val TRIGGER_FORCE_POPUP = 1
        const val TRIGGER_FORCE_SILENT = 2

        fun fromJson(obj: JSONObject): A11yRule {
            return A11yRule(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = obj.optString("name", "未命名规则"),
                enabled = obj.optBoolean("enabled", true),
                priority = obj.optInt("priority", 50),
                isBuiltIn = obj.optBoolean("isBuiltIn", false),
                packageName = obj.optString("packageName", "").trim(),
                activityContains = obj.optString("activityContains", "").trim(),
                mustContainTexts = jsonArrayToStrings(obj.optJSONArray("mustContainTexts")),
                mustNotContainTexts = jsonArrayToStrings(obj.optJSONArray("mustNotContainTexts")),
                txTypeMode = obj.optInt("txTypeMode", 0),
                incomeKeywords = jsonArrayToStrings(obj.optJSONArray("incomeKeywords")).ifEmpty {
                    listOf("收款", "退款", "已存入", "转入", "收到")
                },
                transferKeywords = jsonArrayToStrings(obj.optJSONArray("transferKeywords")).ifEmpty {
                    DEFAULT_TRANSFER_KEYWORDS
                },
                amountSelector = FieldSelector.fromJson(obj.optJSONObject("amountSelector")),
                remarkSelector = FieldSelector.fromJson(obj.optJSONObject("remarkSelector")),
                assetSelector = FieldSelector.fromJson(obj.optJSONObject("assetSelector")),
                targetAssetSelector = FieldSelector.fromJson(obj.optJSONObject("targetAssetSelector")),
                timeSelector = FieldSelector.fromJson(obj.optJSONObject("timeSelector")),
                fixedCategory = obj.optString("fixedCategory", "").trim(),
                triggerMode = obj.optInt("triggerMode", 0),
                cooldownSeconds = obj.optInt("cooldownSeconds", 5).coerceIn(1, 60)
            )
        }

        private fun jsonArrayToStrings(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            val list = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "").trim()
                if (s.isNotEmpty()) list.add(s)
            }
            return list
        }
    }
}

/**
 * 可导入导出的无障碍规则集。
 */
data class A11yRuleSet(
    val name: String = "柏芸记账无障碍规则集",
    val version: Int = 1,
    val author: String = "柏芸记账",
    val updatedAt: Long = System.currentTimeMillis(),
    val rules: List<A11yRule> = emptyList()
) {
    fun toJsonString(pretty: Boolean = true): String {
        val root = JSONObject().apply {
            put("schema", "budgetapp_a11y_ruleset_v1")
            put("name", name)
            put("version", version)
            put("author", author)
            put("updatedAt", updatedAt)
            val arr = JSONArray()
            for (r in rules) arr.put(r.toJson())
            put("rules", arr)
        }
        return if (pretty) root.toString(2) else root.toString()
    }

    companion object {
        fun fromJsonString(raw: String): A11yRuleSet? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            return try {
                if (trimmed.startsWith("[")) {
                    val arr = JSONArray(trimmed)
                    val list = ArrayList<A11yRule>(arr.length())
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { list.add(A11yRule.fromJson(it)) }
                    }
                    A11yRuleSet(rules = list)
                } else {
                    val root = JSONObject(trimmed)
                    val arr = root.optJSONArray("rules")
                    val list = ArrayList<A11yRule>()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { list.add(A11yRule.fromJson(it)) }
                        }
                    } else if (root.has("packageName")) {
                        // 兼容直接导入单条规则 JSON
                        list.add(A11yRule.fromJson(root))
                    }
                    A11yRuleSet(
                        name = root.optString("name", "导入的规则集"),
                        version = root.optInt("version", 1),
                        author = root.optString("author", "自定义"),
                        updatedAt = root.optLong("updatedAt", System.currentTimeMillis()),
                        rules = list
                    )
                }
            } catch (_: Throwable) {
                null
            }
        }
    }
}

/**
 * 扁平化的无障碍可读节点，用于日志快照展示、点击复制和沙盒试跑。
 */
data class CapturedNode(
    val index: Int,
    val depth: Int,
    val viewId: String,
    val text: String,
    val desc: String,
    val className: String,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0
) {
    val displayText: String
        get() = text.ifBlank { desc }

    val width: Int
        get() = (right - left).coerceAtLeast(0)

    val height: Int
        get() = (bottom - top).coerceAtLeast(0)

    val centerY: Float
        get() = (top + bottom) / 2f

    fun hasBounds(): Boolean = right > left && bottom > top

    fun toJson(): JSONObject = JSONObject().apply {
        put("i", index)
        put("d", depth)
        put("id", viewId)
        put("t", text)
        put("c", desc)
        put("cls", className)
        if (hasBounds()) {
            put("l", left)
            put("tp", top)
            put("r", right)
            put("b", bottom)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): CapturedNode = CapturedNode(
            index = obj.optInt("i", 0),
            depth = obj.optInt("d", 0),
            viewId = obj.optString("id", ""),
            text = obj.optString("t", ""),
            desc = obj.optString("c", ""),
            className = obj.optString("cls", ""),
            left = obj.optInt("l", 0),
            top = obj.optInt("tp", 0),
            right = obj.optInt("r", 0),
            bottom = obj.optInt("b", 0)
        )
    }
}

/**
 * 单次页面无障碍节点树快照（保存在日志中，供用户一键建规则与沙盒试跑）。
 */
data class A11yNodeSnapshot(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val packageName: String = "",
    val appName: String = "",
    val activityName: String = "",
    val nodes: List<CapturedNode> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("ts", timestamp)
        put("pkg", packageName)
        put("app", appName)
        put("act", activityName)
        val arr = JSONArray()
        for (n in nodes) arr.put(n.toJson())
        put("nodes", arr)
    }

    companion object {
        fun fromJson(obj: JSONObject): A11yNodeSnapshot {
            val arr = obj.optJSONArray("nodes")
            val list = ArrayList<CapturedNode>(arr?.length() ?: 0)
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { list.add(CapturedNode.fromJson(it)) }
                }
            }
            return A11yNodeSnapshot(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                timestamp = obj.optLong("ts", System.currentTimeMillis()),
                packageName = obj.optString("pkg", ""),
                appName = obj.optString("app", ""),
                activityName = obj.optString("act", ""),
                nodes = list
            )
        }
    }
}
