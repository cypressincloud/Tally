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
        for (theme in listOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            AppCompatDelegate.MODE_NIGHT_NO,
            AppCompatDelegate.MODE_NIGHT_YES,
            ThemeConfig.THEME_MODE_CUSTOM_BG,
            ThemeConfig.THEME_MODE_MIUIX
        )) {
            assertEquals(theme, ThemeConfig.resolveThemeMode(preferences(theme)))
        }
    }

    private fun preferences(savedMode: Int?): SharedPreferences {
        val type = SharedPreferences::class.java
        return Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            check(method.name == "getInt" && args[0] == ThemeConfig.KEY_THEME_MODE)
            savedMode ?: args[1]
        } as SharedPreferences
    }
}
