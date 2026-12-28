package com.example.budgetapp.util

import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

/**
 * 记账金额轻量四则运算引擎（+ / - / × / ÷）：
 * - 支持标准乘除优先于加减（左结合）
 * - 支持全角与 ASCII 运算符自动规范化（* / x -> ×，/ -> ÷，＋ -> +，－ / − -> -）
 * - 供记一笔页面（Compose）与全部应用外悬浮窗记账（Java/View）共用
 */
object AmountExpressionHelper {

    private const val EPS = 1e-9

    @JvmStatic
    fun isOperator(ch: Char): Boolean = ch == '+' || ch == '-' || ch == '×' || ch == '÷'

    @JvmStatic
    fun hasOperator(expr: String?): Boolean {
        if (expr.isNullOrEmpty()) return false
        for (ch in expr) {
            if (isOperator(ch)) return true
        }
        return false
    }

    private fun normalizeChar(ch: Char): Char = when (ch) {
        '＋' -> '+'
        '－', '−' -> '-'
        '*', 'x', 'X' -> '×'
        '/' -> '÷'
        else -> ch
    }

    /**
     * 清洗输入表达式：
     * - 每段数字最多 1 个小数点且小数部分最多 2 位
     * - 禁止前导运算符；连续运算符自动替换为最新运算符
     * - 小数点后紧跟运算符时移除多余小数点（如 "5." + "+" -> "5+"）
     * - 运算符后直接输入小数点时自动补 0（如 "5+." -> "5+0."）
     */
    @JvmStatic
    fun sanitize(input: String?): String {
        if (input.isNullOrEmpty()) return ""
        val out = StringBuilder(input.length + 2)
        var segHasDot = false
        var segFracCount = 0
        var lastWasOp = true
        for (rawCh in input) {
            val ch = normalizeChar(rawCh)
            when {
                ch.isDigit() -> {
                    if (segHasDot) {
                        if (segFracCount >= 2) continue
                        segFracCount++
                    }
                    out.append(ch)
                    lastWasOp = false
                }
                ch == '.' -> {
                    if (!segHasDot) {
                        if (lastWasOp) {
                            out.append('0')
                        }
                        out.append('.')
                        segHasDot = true
                        segFracCount = 0
                        lastWasOp = false
                    }
                }
                isOperator(ch) -> {
                    if (out.isEmpty()) continue
                    if (out[out.length - 1] == '.') {
                        out.deleteCharAt(out.length - 1)
                    }
                    if (out.isEmpty()) continue
                    if (isOperator(out[out.length - 1])) {
                        out.setCharAt(out.length - 1, ch)
                    } else {
                        out.append(ch)
                    }
                    lastWasOp = true
                    segHasDot = false
                    segFracCount = 0
                }
            }
        }
        return out.toString()
    }

    /**
     * 点击运算符按钮时的智能追加/替换：
     * - 若末尾已是运算符，则替换为新运算符（如 "5+" 点 "×" -> "5×"）
     * - 若末尾是小数点，则清理小数点后追加（如 "5." 点 "+" -> "5+"）
     */
    @JvmStatic
    fun appendOperator(current: String?, op: Char): String {
        val normOp = normalizeChar(op)
        if (!isOperator(normOp)) return sanitize(current)
        val base = sanitize(current)
        if (base.isEmpty()) return ""
        return sanitize(base + normOp)
    }

    /**
     * 检查表达式在剥离末尾悬空运算符后是否包含「除以 0」。
     */
    @JvmStatic
    fun hasDivisionByZero(expr: String?): Boolean {
        val clean = stripTrailingIncomplete(expr)
        if (clean.isEmpty()) return false
        val tokens = tokenize(clean) ?: return false
        for (i in tokens.ops.indices) {
            if (tokens.ops[i] == '÷' && abs(tokens.nums[i + 1]) < EPS) {
                return true
            }
        }
        return false
    }

    /**
     * 计算四则运算表达式（先乘除后加减，结果四舍五入至 2 位小数）。
     * 表达式为空、非法、存在除以 0 或结果非有限数时返回 null。
     */
    @JvmStatic
    fun evaluateOrNull(expr: String?): Double? {
        val clean = stripTrailingIncomplete(expr)
        if (clean.isEmpty()) return null
        val tokens = tokenize(clean) ?: return null

        // 第一遍：先算乘除（左结合）
        val reducedNums = ArrayList<Double>(tokens.nums.size)
        val reducedOps = ArrayList<Char>(tokens.ops.size)
        var acc = tokens.nums[0]
        for (i in tokens.ops.indices) {
            val op = tokens.ops[i]
            val rhs = tokens.nums[i + 1]
            when (op) {
                '×' -> acc *= rhs
                '÷' -> {
                    if (abs(rhs) < EPS) return null
                    acc /= rhs
                }
                else -> {
                    reducedNums.add(acc)
                    reducedOps.add(op)
                    acc = rhs
                }
            }
        }
        reducedNums.add(acc)

        // 第二遍：再算加减（左结合）
        var total = reducedNums[0]
        for (i in reducedOps.indices) {
            val rhs = reducedNums[i + 1]
            total = if (reducedOps[i] == '-') total - rhs else total + rhs
        }
        if (total.isNaN() || total.isInfinite()) return null
        return round(total * 100.0) / 100.0
    }

    /**
     * 将计算结果格式化为干净的输入字符串（去除无意义的尾随 .00 / 0，方便继续接续运算）。
     * 例如：16.0 -> "16"，16.5 -> "16.5"，16.25 -> "16.25"
     */
    @JvmStatic
    fun formatResult(value: Double): String {
        val rounded = round(value * 100.0) / 100.0
        val s = String.format(Locale.US, "%.2f", rounded)
        return when {
            s.endsWith(".00") -> s.dropLast(3)
            s.endsWith("0") && s.contains('.') -> s.dropLast(1)
            else -> s
        }
    }

    private fun stripTrailingIncomplete(expr: String?): String {
        if (expr.isNullOrEmpty()) return ""
        val sanitized = sanitize(expr)
        var end = sanitized.length
        while (end > 0) {
            val last = sanitized[end - 1]
            if (isOperator(last) || last == '.') {
                end--
            } else {
                break
            }
        }
        return sanitized.substring(0, end)
    }

    private data class TokenList(val nums: List<Double>, val ops: List<Char>)

    private fun tokenize(clean: String): TokenList? {
        val nums = ArrayList<Double>()
        val ops = ArrayList<Char>()
        var start = 0
        for (i in 0..clean.length) {
            val isEnd = i == clean.length
            val ch = if (isEnd) '\u0000' else clean[i]
            if (isEnd || isOperator(ch)) {
                val token = clean.substring(start, i)
                if (token.isEmpty()) return null
                val v = token.toDoubleOrNull() ?: return null
                nums.add(v)
                if (!isEnd) ops.add(ch)
                start = i + 1
            }
        }
        if (nums.isEmpty() || nums.size != ops.size + 1) return null
        return TokenList(nums, ops)
    }
}
