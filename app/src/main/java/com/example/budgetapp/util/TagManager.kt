package com.example.budgetapp.util

import android.content.Context
import com.example.budgetapp.database.Transaction

/**
 * 轻量「#场景标签」词库与解析管理工具：
 * - 标准化存储格式：逗号分隔、不含前导 '#'（如 "川西游,摄影"），单笔最多 5 个；
 * - 支持从备注文本自动识别 `#xxx` 标签；
 * - 使用 SharedPreferences("tag_prefs") 记录最近使用过的常用标签顺序。
 */
object TagManager {

    private const val PREFS_NAME = "tag_prefs"
    private const val KEY_RECENT_TAGS = "recent_tags_csv"
    private const val MAX_TAGS_PER_TX = 5
    private const val MAX_RECENT_TAGS = 24
    private val HASH_TAG_REGEX = Regex("#([\\u4e00-\\u9fa5A-Za-z0-9_\\-]{1,16})")

    @JvmStatic
    fun normalizeTag(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val cleaned = raw.trim().trimStart('#').replace(",", "").replace("，", "").trim()
        return if (cleaned.length > 16) cleaned.substring(0, 16) else cleaned
    }

    @JvmStatic
    fun parseTags(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = LinkedHashSet<String>()
        raw.split(',', '，').forEach { token ->
            val norm = normalizeTag(token)
            if (norm.isNotEmpty() && out.size < MAX_TAGS_PER_TX) {
                out.add(norm)
            }
        }
        return out.toList()
    }

    @JvmStatic
    fun encodeTags(tags: Collection<String>?): String {
        if (tags.isNullOrEmpty()) return ""
        val out = LinkedHashSet<String>()
        for (t in tags) {
            val norm = normalizeTag(t)
            if (norm.isNotEmpty() && out.size < MAX_TAGS_PER_TX) {
                out.add(norm)
            }
        }
        return out.joinToString(",")
    }

    @JvmStatic
    fun extractTagsFromText(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        val out = LinkedHashSet<String>()
        HASH_TAG_REGEX.findAll(text).forEach { match ->
            val norm = normalizeTag(match.groupValues.getOrNull(1))
            if (norm.isNotEmpty() && out.size < MAX_TAGS_PER_TX) {
                out.add(norm)
            }
        }
        return out.toList()
    }

    @JvmStatic
    fun mergeTagsWithRemark(explicitTags: Collection<String>?, remarkText: String?): List<String> {
        val out = LinkedHashSet<String>()
        if (!explicitTags.isNullOrEmpty()) {
            for (t in explicitTags) {
                val norm = normalizeTag(t)
                if (norm.isNotEmpty() && out.size < MAX_TAGS_PER_TX) out.add(norm)
            }
        }
        for (t in extractTagsFromText(remarkText)) {
            if (out.size < MAX_TAGS_PER_TX) out.add(t)
        }
        return out.toList()
    }

    @JvmStatic
    fun hasTag(tx: Transaction?, tag: String?): Boolean {
        val target = normalizeTag(tag)
        if (tx == null || target.isEmpty()) return false
        return parseTags(tx.tags).any { it.equals(target, ignoreCase = true) }
    }

    /**
     * 筛选匹配：支持按标签名忽略大小写包含匹配，并兜底检查备注中直接书写的 `#标签`。
     */
    @JvmStatic
    fun matchesTagFilter(tx: Transaction?, query: String?): Boolean {
        val target = normalizeTag(query)
        if (tx == null || target.isEmpty()) return true
        if (parseTags(tx.tags).any { it.contains(target, ignoreCase = true) }) {
            return true
        }
        return extractTagsFromText(tx.remark).any { it.contains(target, ignoreCase = true) }
    }

    @JvmStatic
    fun getRecentTags(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RECENT_TAGS, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        val out = LinkedHashSet<String>()
        raw.split(',').forEach { token ->
            val norm = normalizeTag(token)
            if (norm.isNotEmpty()) out.add(norm)
        }
        return out.toList()
    }

    @JvmStatic
    fun recordUsedTags(context: Context, tags: Collection<String>?) {
        if (tags.isNullOrEmpty()) return
        val normalized = tags.mapNotNull { normalizeTag(it).takeIf { s -> s.isNotEmpty() } }
        if (normalized.isEmpty()) return
        val merged = LinkedHashSet<String>()
        merged.addAll(normalized)
        merged.addAll(getRecentTags(context))
        val limited = merged.take(MAX_RECENT_TAGS)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT_TAGS, limited.joinToString(","))
            .apply()
    }

    @JvmStatic
    fun removeRecentTag(context: Context, tag: String) {
        val target = normalizeTag(tag)
        if (target.isEmpty()) return
        val remaining = getRecentTags(context).filterNot { it.equals(target, ignoreCase = true) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT_TAGS, remaining.joinToString(","))
            .apply()
    }

    @JvmStatic
    fun renameRecentTag(context: Context, oldTag: String, newTag: String) {
        val oldNorm = normalizeTag(oldTag)
        val newNorm = normalizeTag(newTag)
        if (oldNorm.isEmpty() || newNorm.isEmpty()) return
        val updated = LinkedHashSet<String>()
        for (t in getRecentTags(context)) {
            if (t.equals(oldNorm, ignoreCase = true)) updated.add(newNorm)
            else updated.add(t)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT_TAGS, updated.joinToString(","))
            .apply()
    }

    /**
     * 兜底自动提取：若备注中包含 `#xxx` 场景标签，自动合并进 tx.tags 并记入常用标签。
     */
    @JvmStatic
    fun autoPopulateTagsIfNeeded(context: Context, tx: Transaction?) {
        if (tx == null) return
        val existing = parseTags(tx.tags)
        val merged = mergeTagsWithRemark(existing, tx.remark)
        if (merged.isNotEmpty()) {
            tx.tags = encodeTags(merged)
            recordUsedTags(context, merged)
        }
    }
}
