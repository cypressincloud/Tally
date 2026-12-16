package com.example.budgetapp.util

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate

object ThemeConfig {
    const val PREFS_NAME = "app_prefs"
    const val KEY_THEME_MODE = "theme_mode"
    const val KEY_MIUIX_COLOR_MODE = "miuix_color_mode"
    const val KEY_MIUIX_TOPBAR_STYLE = "miuix_topbar_style"
    const val KEY_MIUIX_CUSTOM_BG_ENABLED = "miuix_custom_bg_enabled"
    const val KEY_MIUIX_CUSTOM_BG_DAY = "miuix_custom_bg_day_uri"
    const val KEY_MIUIX_CUSTOM_BG_NIGHT = "miuix_custom_bg_night_uri"

    const val THEME_MODE_CUSTOM_BG = 3
    const val THEME_MODE_MIUIX = 4

    const val MIUIX_TOPBAR_NONE = 0
    const val MIUIX_TOPBAR_GRADIENT_BLUR = 1

    @JvmStatic
    val MIUIX_TOPBAR_STYLE_LABELS = arrayOf(
        "无效果",
        "渐变模糊"
    )

    const val MIUIX_COLOR_SYSTEM = 0
    const val MIUIX_COLOR_LIGHT = 1
    const val MIUIX_COLOR_DARK = 2
    const val MIUIX_COLOR_MONET_SYSTEM = 3
    const val MIUIX_COLOR_MONET_LIGHT = 4
    const val MIUIX_COLOR_MONET_DARK = 5

    @JvmStatic
    val MIUIX_COLOR_MODE_LABELS = arrayOf(
        "跟随系统",
        "浅色模式",
        "深色模式",
        "Monet 动态取色（跟随系统）",
        "Monet 动态取色（浅色）",
        "Monet 动态取色（深色）"
    )

    @JvmStatic
    fun getSafeInt(prefs: SharedPreferences, key: String, defValue: Int): Int {
        return try {
            prefs.getInt(key, defValue)
        } catch (_: ClassCastException) {
            try {
                val parsed = prefs.getString(key, defValue.toString())?.toInt() ?: defValue
                prefs.edit().putInt(key, parsed).apply()
                parsed
            } catch (_: Exception) {
                defValue
            }
        }
    }

    @JvmStatic
    fun ensureMiuixMode(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ensureMiuixMode(prefs)
    }

    internal fun ensureMiuixMode(prefs: SharedPreferences) {
        val stored = getSafeInt(prefs, KEY_THEME_MODE, THEME_MODE_MIUIX)
        if (stored != THEME_MODE_MIUIX) {
            val editor = prefs.edit().putInt(KEY_THEME_MODE, THEME_MODE_MIUIX)
            if (!prefs.contains(KEY_MIUIX_COLOR_MODE)) {
                val mappedColorMode = when (stored) {
                    AppCompatDelegate.MODE_NIGHT_NO -> MIUIX_COLOR_LIGHT
                    AppCompatDelegate.MODE_NIGHT_YES -> MIUIX_COLOR_DARK
                    else -> MIUIX_COLOR_SYSTEM
                }
                editor.putInt(KEY_MIUIX_COLOR_MODE, mappedColorMode)
            }
            if (stored == THEME_MODE_CUSTOM_BG) {
                val legacyDay = prefs.getString("custom_bg_day_uri", null)
                val legacyNight = prefs.getString("custom_bg_night_uri", null)
                if (legacyDay != null && prefs.getString(KEY_MIUIX_CUSTOM_BG_DAY, null) == null) {
                    editor.putString(KEY_MIUIX_CUSTOM_BG_DAY, legacyDay)
                }
                if (legacyNight != null && prefs.getString(KEY_MIUIX_CUSTOM_BG_NIGHT, null) == null) {
                    editor.putString(KEY_MIUIX_CUSTOM_BG_NIGHT, legacyNight)
                }
                if (legacyDay != null || legacyNight != null) {
                    editor.putBoolean(KEY_MIUIX_CUSTOM_BG_ENABLED, true)
                }
            }
            editor.apply()
        }
    }

    @JvmStatic
    fun getThemeMode(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return resolveThemeMode(prefs)
    }

    internal fun resolveThemeMode(prefs: SharedPreferences): Int {
        ensureMiuixMode(prefs)
        return THEME_MODE_MIUIX
    }

    @JvmStatic
    fun setThemeMode(context: Context, mode: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_THEME_MODE, THEME_MODE_MIUIX).apply()
    }

    @JvmStatic
    fun isMiuixMode(context: Context): Boolean {
        ensureMiuixMode(context)
        return true
    }

    @JvmStatic
    fun getMiuixColorMode(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return getSafeInt(prefs, KEY_MIUIX_COLOR_MODE, MIUIX_COLOR_SYSTEM)
    }

    @JvmStatic
    fun setMiuixColorMode(context: Context, colorMode: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_MIUIX_COLOR_MODE, colorMode).apply()
    }

    @JvmStatic
    fun getMiuixTopBarStyle(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return getSafeInt(prefs, KEY_MIUIX_TOPBAR_STYLE, MIUIX_TOPBAR_GRADIENT_BLUR)
    }

    @JvmStatic
    fun setMiuixTopBarStyle(context: Context, style: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_MIUIX_TOPBAR_STYLE, style).apply()
    }

    @JvmStatic
    fun isMiuixCustomBgEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_MIUIX_CUSTOM_BG_ENABLED, false)
    }

    @JvmStatic
    fun setMiuixCustomBgEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_MIUIX_CUSTOM_BG_ENABLED, enabled).apply()
        com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(context)
    }

    @JvmStatic
    fun getMiuixCustomBgDayUri(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_MIUIX_CUSTOM_BG_DAY, null)
    }

    @JvmStatic
    fun setMiuixCustomBgDayUri(context: Context, uri: String?) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (uri == null) prefs.edit().remove(KEY_MIUIX_CUSTOM_BG_DAY).apply()
        else prefs.edit().putString(KEY_MIUIX_CUSTOM_BG_DAY, uri).apply()
        com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(context)
    }

    @JvmStatic
    fun getMiuixCustomBgNightUri(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_MIUIX_CUSTOM_BG_NIGHT, null)
    }

    @JvmStatic
    fun setMiuixCustomBgNightUri(context: Context, uri: String?) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (uri == null) prefs.edit().remove(KEY_MIUIX_CUSTOM_BG_NIGHT).apply()
        else prefs.edit().putString(KEY_MIUIX_CUSTOM_BG_NIGHT, uri).apply()
        com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(context)
    }

    @JvmStatic
    fun isMiuixEffectiveDark(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val colorMode = getSafeInt(prefs, KEY_MIUIX_COLOR_MODE, MIUIX_COLOR_SYSTEM)
        val systemDark = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        return when (colorMode) {
            MIUIX_COLOR_LIGHT, MIUIX_COLOR_MONET_LIGHT -> false
            MIUIX_COLOR_DARK, MIUIX_COLOR_MONET_DARK -> true
            else -> systemDark
        }
    }

    @JvmStatic
    fun resolveActiveMiuixCustomBgUri(context: Context): String? {
        return resolveMiuixCustomBgUri(context, isMiuixEffectiveDark(context))
    }

    @JvmStatic
    fun resolveMiuixCustomBgUri(context: Context, isDark: Boolean): String? {
        if (!isMiuixMode(context) || !isMiuixCustomBgEnabled(context)) return null
        val dayUri = getMiuixCustomBgDayUri(context)
        val nightUri = getMiuixCustomBgNightUri(context)
        return when {
            dayUri != null && nightUri == null -> dayUri
            nightUri != null && dayUri == null -> nightUri
            dayUri != null && nightUri != null -> if (isDark) nightUri else dayUri
            else -> null
        }
    }

    @JvmStatic
    fun isMiuixCustomBgActive(context: Context): Boolean = resolveActiveMiuixCustomBgUri(context) != null

    const val KEY_MIUIX_CUSTOM_BG_TEXT_MODE = "miuix_custom_bg_text_mode"
    const val MIUIX_BG_TEXT_AUTO = 0
    const val MIUIX_BG_TEXT_DARK = 1
    const val MIUIX_BG_TEXT_LIGHT = 2

    @JvmStatic
    fun getMiuixCustomBgTextMode(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return getSafeInt(prefs, KEY_MIUIX_CUSTOM_BG_TEXT_MODE, MIUIX_BG_TEXT_AUTO)
            .coerceIn(MIUIX_BG_TEXT_AUTO, MIUIX_BG_TEXT_LIGHT)
    }

    @JvmStatic
    fun setMiuixCustomBgTextMode(context: Context, mode: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MIUIX_CUSTOM_BG_TEXT_MODE, mode.coerceIn(MIUIX_BG_TEXT_AUTO, MIUIX_BG_TEXT_LIGHT))
            .apply()
    }

    const val KEY_UNIFIED_REMARK_MODE = "unified_remark_mode"
    const val KEY_SINGLE_LINE_REMARK = "single_line_remark"
    const val KEY_HIDE_OVERTIME = "hide_overtime"

    /**
     * 统一备注与资产原色模式：
     * - Miuix 主题下强制开启；
     * - 传统主题下由用户开关控制（默认关闭）。
     */
    @JvmStatic
    fun isUnifiedRemarkMode(context: Context): Boolean {
        if (isMiuixMode(context)) return true
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_UNIFIED_REMARK_MODE, false)
    }

    @JvmStatic
    fun isUnifiedRemarkPrefEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_UNIFIED_REMARK_MODE, false)
    }

    @JvmStatic
    fun setUnifiedRemarkPrefEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_UNIFIED_REMARK_MODE, enabled)
            .apply()
    }

    /** 账单备注单行显示开关（开启后长备注仅显示 1 行，超出用 ... 省略） */
    @JvmStatic
    fun isSingleLineRemarkEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SINGLE_LINE_REMARK, false)
    }

    @JvmStatic
    fun setSingleLineRemarkEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SINGLE_LINE_REMARK, enabled)
            .apply()
    }

    /** 隐藏加班开关（开启后隐藏项目中所有加班相关元素与入口） */
    @JvmStatic
    fun isHideOvertimeEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HIDE_OVERTIME, false)
    }

    @JvmStatic
    fun setHideOvertimeEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit().putBoolean(KEY_HIDE_OVERTIME, enabled)
        if (enabled && prefs.getInt("default_record_mode", 0) >= 3) {
            editor.putInt("default_record_mode", 0)
        }
        editor.apply()
    }

    private val LEADING_NOTE_TIME_REGEX = Regex("^\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}\\s*")

    /**
     * 从账单的 note / remark 中提取可编辑或展示的纯备注文字（剥离前导 MM-dd HH:mm 时间前缀）。
     */
    @JvmStatic
    fun stripLeadingNoteTime(note: String?): String {
        val raw = note?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        return raw.replaceFirst(LEADING_NOTE_TIME_REGEX, "").trim()
    }

    @JvmStatic
    fun extractEditableRemark(note: String?, remark: String?): String {
        val r = remark?.trim().orEmpty()
        if (r.isNotEmpty() && r != "PREVIEW_BILL") return r
        return stripLeadingNoteTime(note)
    }

    /**
     * 按用户在「资产」模块中为该资产设定的颜色返回展示色值。
     */
    @JvmStatic
    fun resolveAssetDisplayColor(
        context: Context,
        asset: com.example.budgetapp.database.AssetAccount?
    ): Int {
        val defaultColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(
            context,
            com.example.budgetapp.R.color.text_secondary
        )
        if (asset == null) return defaultColor
        return when (asset.colorType) {
            1 -> com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(
                context,
                com.example.budgetapp.R.color.income_red
            )
            2 -> com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(
                context,
                com.example.budgetapp.R.color.expense_green
            )
            3 -> {
                val raw = asset.customColorHex?.trim().orEmpty()
                if (raw.isNotEmpty()) {
                    try {
                        android.graphics.Color.parseColor(if (raw.startsWith("#")) raw else "#$raw")
                    } catch (_: Exception) {
                        defaultColor
                    }
                } else defaultColor
            }
            else -> defaultColor
        }
    }

    @JvmStatic
    fun getMiuixCustomBgStateSignature(context: Context): String {
        val enabled = isMiuixCustomBgEnabled(context)
        val day = getMiuixCustomBgDayUri(context).orEmpty()
        val night = getMiuixCustomBgNightUri(context).orEmpty()
        val textMode = getMiuixCustomBgTextMode(context)
        return "$enabled|$day|$night|$textMode"
    }

    @JvmStatic
    fun applyNightMode(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ensureMiuixMode(prefs)
        val delegateMode = when (getSafeInt(prefs, KEY_MIUIX_COLOR_MODE, MIUIX_COLOR_SYSTEM)) {
            MIUIX_COLOR_LIGHT, MIUIX_COLOR_MONET_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            MIUIX_COLOR_DARK, MIUIX_COLOR_MONET_DARK -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(delegateMode)
    }
}
