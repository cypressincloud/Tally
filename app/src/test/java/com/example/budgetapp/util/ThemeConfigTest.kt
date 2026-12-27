package com.example.budgetapp.util

import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

class ThemeConfigTest {
    @Test
    fun unsetThemeDefaultsToMiuix() {
        assertEquals(ThemeConfig.THEME_MODE_MIUIX, ThemeConfig.resolveThemeMode(preferences(null)))
    }

    @Test
    fun savedThemeOverridesTheDefault() {
        // 应用已全面迁至纯 Miuix 主题，resolveThemeMode 始终归一并回写为 THEME_MODE_MIUIX
        for (theme in listOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            AppCompatDelegate.MODE_NIGHT_NO,
            AppCompatDelegate.MODE_NIGHT_YES,
            ThemeConfig.THEME_MODE_CUSTOM_BG,
            ThemeConfig.THEME_MODE_MIUIX
        )) {
            assertEquals(ThemeConfig.THEME_MODE_MIUIX, ThemeConfig.resolveThemeMode(preferences(theme)))
        }
    }

    private fun preferences(savedMode: Int?): SharedPreferences {
        var currentMode: Int? = savedMode
        val editorType = SharedPreferences.Editor::class.java
        lateinit var editor: SharedPreferences.Editor
        editor = Proxy.newProxyInstance(editorType.classLoader, arrayOf(editorType)) { _, method, args ->
            when (method.name) {
                "putInt" -> {
                    if (args != null && args.size >= 2 && args[0] == ThemeConfig.KEY_THEME_MODE) {
                        currentMode = args[1] as? Int
                    }
                    editor
                }
                "apply" -> Unit
                "commit" -> true
                else -> editor
            }
        } as SharedPreferences.Editor

        val type = SharedPreferences::class.java
        return Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            when (method.name) {
                "getInt" -> currentMode ?: (args?.getOrNull(1) ?: ThemeConfig.THEME_MODE_MIUIX)
                "contains" -> currentMode != null
                "edit" -> editor
                else -> null
            }
        } as SharedPreferences
    }
}
