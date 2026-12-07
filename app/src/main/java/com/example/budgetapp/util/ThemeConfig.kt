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
    fun getThemeMode(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return getSafeInt(prefs, KEY_THEME_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
    }

    @JvmStatic
    fun setThemeMode(context: Context, mode: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_THEME_MODE, mode).apply()
    }

    @JvmStatic
    fun isMiuixMode(context: Context): Boolean = getThemeMode(context) == THEME_MODE_MIUIX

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
    }

    /**
     * Resolve effective dark state in Miuix mode:
     * When Miuix custom background is enabled and only day or only night wallpaper is set,
     * lock to that mode (matching the default theme's custom background behavior).
     */
    @JvmStatic
    fun isMiuixEffectiveDark(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_MIUIX_CUSTOM_BG_ENABLED, false)) {
            val dayUri = prefs.getString(KEY_MIUIX_CUSTOM_BG_DAY, null)
            val nightUri = prefs.getString(KEY_MIUIX_CUSTOM_BG_NIGHT, null)
            if (dayUri != null && nightUri == null) return false
            if (nightUri != null && dayUri == null) return true
        }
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
        val themeMode = getSafeInt(prefs, KEY_THEME_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        val delegateMode = when (themeMode) {
            THEME_MODE_MIUIX -> {
                if (prefs.getBoolean(KEY_MIUIX_CUSTOM_BG_ENABLED, false)) {
                    val dayUri = prefs.getString(KEY_MIUIX_CUSTOM_BG_DAY, null)
                    val nightUri = prefs.getString(KEY_MIUIX_CUSTOM_BG_NIGHT, null)
                    when {
                        dayUri != null && nightUri == null -> AppCompatDelegate.MODE_NIGHT_NO
                        nightUri != null && dayUri == null -> AppCompatDelegate.MODE_NIGHT_YES
                        else -> when (getSafeInt(prefs, KEY_MIUIX_COLOR_MODE, MIUIX_COLOR_SYSTEM)) {
                            MIUIX_COLOR_LIGHT, MIUIX_COLOR_MONET_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                            MIUIX_COLOR_DARK, MIUIX_COLOR_MONET_DARK -> AppCompatDelegate.MODE_NIGHT_YES
                            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                        }
                    }
                } else {
                    when (getSafeInt(prefs, KEY_MIUIX_COLOR_MODE, MIUIX_COLOR_SYSTEM)) {
                        MIUIX_COLOR_LIGHT, MIUIX_COLOR_MONET_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                        MIUIX_COLOR_DARK, MIUIX_COLOR_MONET_DARK -> AppCompatDelegate.MODE_NIGHT_YES
                        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    }
                }
            }
            THEME_MODE_CUSTOM_BG -> {
                val dayUri = prefs.getString("custom_bg_day_uri", null)
                val nightUri = prefs.getString("custom_bg_night_uri", null)
                when {
                    dayUri != null && nightUri == null -> AppCompatDelegate.MODE_NIGHT_NO
                    nightUri != null && dayUri == null -> AppCompatDelegate.MODE_NIGHT_YES
                    else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                }
            }
            else -> themeMode
        }
        AppCompatDelegate.setDefaultNightMode(delegateMode)
    }
}
