package com.example.budgetapp.a11y

import android.view.accessibility.AccessibilityNodeInfo
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.regex.Pattern

/**
 * 无障碍规则匹配与字段提取引擎（同时驱动实时无障碍服务与规则编辑器沙盒试跑）。
 */
object A11yRuleEngine {

    private const val MAX_CAPTURED_NODES = 180
    private val AMOUNT_CLEAN_REGEX = Pattern.compile("([0-9][0-9,]*(?:\\.[0-9]{1,2})?)")

    data class MatchResult(
        val rule: A11yRule,
        val amount: Double,
        val txType: Int,
        val remark: String,
        val assetText: String,
        val timeMillis: Long,
        val timeRaw: String,
        val fixedCategory: String
    )

    data class TestResult(
        val matched: Boolean,
        val reason: String,
        val result: MatchResult? = null
    )

    /**
     * 将 AccessibilityNodeInfo 树扁平化为结构化快照（只保留含文本/描述/viewId的有效节点）。
     */
    @JvmStatic
    fun captureSnapshot(
        root: AccessibilityNodeInfo?,
        packageName: String,
        appName: String,
        activityName: String
    ): A11yNodeSnapshot {
        val list = ArrayList<CapturedNode>(64)
        if (root != null) {
            traverse(root, 0, list)
        }
        return A11yNodeSnapshot(
            timestamp = System.currentTimeMillis(),
            packageName = packageName,
            appName = appName,
            activityName = activityName,
            nodes = list
        )
    }

    private fun traverse(node: AccessibilityNodeInfo?, depth: Int, out: MutableList<CapturedNode>) {
        if (node == null || out.size >= MAX_CAPTURED_NODES || depth > 32) return
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val viewId = node.viewIdResourceName?.trim().orEmpty()
        val cls = node.className?.toString()?.substringAfterLast('.') ?: ""

        if (text.isNotEmpty() || desc.isNotEmpty() || viewId.isNotEmpty()) {
            out.add(
                CapturedNode(
                    index = out.size,
                    depth = depth,
                    viewId = viewId,
                    text = text,
                    desc = desc,
                    className = cls
                )
            )
        }
        val childCount = node.childCount
        for (i in 0 until childCount) {
            if (out.size >= MAX_CAPTURED_NODES) break
            val child = try {
                node.getChild(i)
            } catch (_: Throwable) {
                null
            }
            if (child != null) {
                traverse(child, depth + 1, out)
            }
        }
    }

    /**
     * 按「优先级降序 → 条件精细度降序」匹配规则集，避免后建的宽泛规则抢占更具体的规则。
     */
    @JvmStatic
    fun matchAndExtract(snapshot: A11yNodeSnapshot, rules: List<A11yRule>): MatchResult? {
        return matchAndExtract(snapshot, rules, null)
    }

    @JvmStatic
    fun matchAndExtract(
        snapshot: A11yNodeSnapshot,
        rules: List<A11yRule>,
        isInCooldown: ((A11yRule, Double) -> Boolean)?
    ): MatchResult? {
        if (snapshot.nodes.isEmpty() || rules.isEmpty()) return null
        val sorted = rules
            .filter { it.enabled && it.packageName.isNotBlank() }
            .sortedWith(
                compareByDescending<A11yRule> { it.priority }
                    .thenByDescending { computeRuleSpecificity(it) }
            )

        for (rule in sorted) {
            val test = testSingleRule(snapshot, rule)
            val res = test.result
            if (test.matched && res != null) {
                if (isInCooldown != null && isInCooldown(rule, res.amount)) {
                    continue
                }
                return res
            }
        }
        return null
    }

    private fun computeRuleSpecificity(rule: A11yRule): Int {
        var score = 0
        if (rule.activityContains.isNotBlank()) score += 30
        score += rule.mustContainTexts.size * 20
        score += rule.mustNotContainTexts.size * 5
        score += when (rule.amountSelector.mode) {
            FieldSelector.MODE_VIEW_ID -> 25
            FieldSelector.MODE_ANCHOR_NEXT -> 20
            FieldSelector.MODE_INDEX -> 15
            else -> 0
        }
        if (rule.remarkSelector.isConfigured()) score += 5
        if (rule.assetSelector.isConfigured()) score += 5
        if (rule.timeSelector.isConfigured()) score += 5
        return score
    }

    /**
     * 单条规则测试（供实时匹配和编辑器沙盒试跑复用，返回详细诊断信息）。
     */
    @JvmStatic
    fun testSingleRule(snapshot: A11yNodeSnapshot, rule: A11yRule): TestResult {
        if (rule.packageName.isBlank()) {
            return TestResult(false, "规则未配置应用包名")
        }
        if (snapshot.packageName != rule.packageName) {
            return TestResult(false, "包名不匹配（快照为 ${snapshot.packageName}）")
        }
        if (rule.activityContains.isNotBlank() &&
            !snapshot.activityName.contains(rule.activityContains, ignoreCase = true)
        ) {
            return TestResult(
                false,
                "页面类名不匹配（需包含「${rule.activityContains}」，当前为「${snapshot.activityName.ifBlank { "未知" }}」）"
            )
        }

        val fullText = buildString {
            for (n in snapshot.nodes) {
                if (n.text.isNotEmpty()) append(n.text).append('\n')
                if (n.desc.isNotEmpty() && n.desc != n.text) append(n.desc).append('\n')
            }
        }

        for (must in rule.mustContainTexts) {
            if (must.isNotBlank() && !fullText.contains(must, ignoreCase = true)) {
                return TestResult(false, "缺少必含文本「$must」")
            }
        }
        for (exclude in rule.mustNotContainTexts) {
            if (exclude.isNotBlank() && fullText.contains(exclude, ignoreCase = true)) {
                return TestResult(false, "命中排除文本「$exclude」")
            }
        }

        // 1. 提取金额（必填）
        val rawAmount = extractField(snapshot.nodes, fullText, rule.amountSelector)
        val parsedAmount = parseAmount(rawAmount)
        if (parsedAmount == null || parsedAmount <= 0.0) {
            return TestResult(
                false,
                "未能提取有效金额（原始匹配：${rawAmount.ifBlank { "空" }}）"
            )
        }

        // 2. 判断交易类型（支出 / 收入）
        val txType = when (rule.txTypeMode) {
            A11yRule.TX_TYPE_INCOME -> 1
            A11yRule.TX_TYPE_AUTO -> {
                val rawHasPlus = rawAmount.trim().startsWith("+")
                val fullHasIncomeKw = rule.incomeKeywords.any { kw ->
                    kw.isNotBlank() && fullText.contains(kw, ignoreCase = true)
                }
                if (rawHasPlus || fullHasIncomeKw) 1 else 0
            }
            else -> 0
        }

        // 3. 提取可选字段：备注、资产、时间
        val remark = extractField(snapshot.nodes, fullText, rule.remarkSelector).trim()
        val assetText = extractField(snapshot.nodes, fullText, rule.assetSelector).trim()
        val timeRaw = extractField(snapshot.nodes, fullText, rule.timeSelector).trim()
        val timeMillis = parseTimeMillis(timeRaw) ?: snapshot.timestamp

        return TestResult(
            matched = true,
            reason = "匹配成功",
            result = MatchResult(
                rule = rule,
                amount = parsedAmount,
                txType = txType,
                remark = remark,
                assetText = assetText,
                timeMillis = timeMillis,
                timeRaw = timeRaw,
                fixedCategory = rule.fixedCategory
            )
        )
    }

    private fun extractField(
        nodes: List<CapturedNode>,
        fullText: String,
        selector: FieldSelector
    ): String {
        if (!selector.isConfigured()) return ""
        val raw = when (selector.mode) {
            FieldSelector.MODE_VIEW_ID -> {
                val targetId = selector.value.trim()
                nodes.firstOrNull { n ->
                    n.viewId.isNotEmpty() &&
                        (n.viewId == targetId || n.viewId.endsWith(":id/$targetId") || n.viewId.endsWith(targetId)) &&
                        n.displayText.isNotEmpty()
                }?.displayText.orEmpty()
            }
            FieldSelector.MODE_ANCHOR_NEXT -> {
                val anchor = selector.value.trim()
                val anchorIdx = nodes.indexOfFirst { n ->
                    n.displayText.contains(anchor, ignoreCase = true)
                }
                if (anchorIdx >= 0) {
                    var step = 0
                    val targetStep = selector.offset.coerceIn(1, 15)
                    var found = ""
                    for (i in (anchorIdx + 1) until nodes.size) {
                        val t = nodes[i].displayText.trim()
                        if (t.isNotEmpty()) {
                            step++
                            if (step == targetStep) {
                                found = t
                                break
                            }
                        }
                    }
                    found
                } else ""
            }
            FieldSelector.MODE_REGEX -> {
                try {
                    val m = Pattern.compile(selector.value).matcher(fullText)
                    if (m.find()) {
                        if (m.groupCount() >= 1) (m.group(1) ?: m.group(0) ?: "") else (m.group(0) ?: "")
                    } else ""
                } catch (_: Throwable) {
                    ""
                }
            }
            FieldSelector.MODE_INDEX -> {
                val idx = selector.value.trim().toIntOrNull()
                if (idx != null && idx in nodes.indices) nodes[idx].displayText else ""
            }
            else -> ""
        }

        if (raw.isEmpty() || selector.extractRegex.isBlank()) return raw.trim()
        return try {
            val m = Pattern.compile(selector.extractRegex).matcher(raw)
            if (m.find()) {
                val extracted = if (m.groupCount() >= 1) (m.group(1) ?: m.group(0)) else m.group(0)
                extracted?.trim().orEmpty()
            } else raw.trim()
        } catch (_: Throwable) {
            raw.trim()
        }
    }

    private fun parseAmount(raw: String): Double? {
        if (raw.isBlank()) return null
        val m = AMOUNT_CLEAN_REGEX.matcher(raw)
        if (!m.find()) return null
        val cleaned = m.group(1)?.replace(",", "") ?: return null
        return cleaned.toDoubleOrNull()
    }

    private fun parseTimeMillis(raw: String): Long? {
        if (raw.isBlank()) return null
        val clean = raw.trim()
        val patterns = listOf(
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy/MM/dd HH:mm",
            "yyyy年M月d日 HH:mm:ss",
            "yyyy年M月d日 HH:mm",
            "MM-dd HH:mm:ss",
            "MM-dd HH:mm",
            "M月d日 HH:mm"
        )
        val curYear = Calendar.getInstance().get(Calendar.YEAR)
        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.CHINA).apply { isLenient = false }
                val d = sdf.parse(clean) ?: continue
                val cal = Calendar.getInstance().apply { time = d }
                if (!p.contains("yyyy")) {
                    cal.set(Calendar.YEAR, curYear)
                }
                return cal.timeInMillis
            } catch (_: Throwable) {
            }
        }
        return null
    }
}
