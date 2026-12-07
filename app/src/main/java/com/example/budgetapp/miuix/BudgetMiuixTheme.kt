package com.example.budgetapp.miuix

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

object FinanceColors {
    // HyperOS / Miuix harmonized semantic finance tokens (Chinese accounting convention: 收入红 / 支出绿)
    val RedLight = Color(0xFFE53935)
    val RedDark = Color(0xFFFF6B60)
    val GreenLight = Color(0xFF24B47E)
    val GreenDark = Color(0xFF4CD99A)
    val WarningLight = Color(0xFFFB8C00)
    val WarningDark = Color(0xFFFFB74D)

    // Legacy static aliases kept for compatibility
    val ExpenseLight = RedLight
    val ExpenseDark = RedDark
    val IncomeLight = GreenLight
    val IncomeDark = GreenDark

    val destructive: Color
        @Composable get() = MiuixTheme.colorScheme.error

    val incomeRed: Color
        @Composable get() {
            val dark = isMiuixDarkTheme(ThemeConfig.getMiuixColorMode(LocalContext.current))
            return if (dark) RedDark else RedLight
        }

    val expenseGreen: Color
        @Composable get() {
            val dark = isMiuixDarkTheme(ThemeConfig.getMiuixColorMode(LocalContext.current))
            return if (dark) GreenDark else GreenLight
        }

    val warning: Color
        @Composable get() {
            val dark = isMiuixDarkTheme(ThemeConfig.getMiuixColorMode(LocalContext.current))
            return if (dark) WarningDark else WarningLight
        }
}

fun mapColorSchemeMode(miuixColorMode: Int): ColorSchemeMode = when (miuixColorMode) {
    ThemeConfig.MIUIX_COLOR_LIGHT -> ColorSchemeMode.Light
    ThemeConfig.MIUIX_COLOR_DARK -> ColorSchemeMode.Dark
    ThemeConfig.MIUIX_COLOR_MONET_SYSTEM -> ColorSchemeMode.MonetSystem
    ThemeConfig.MIUIX_COLOR_MONET_LIGHT -> ColorSchemeMode.MonetLight
    ThemeConfig.MIUIX_COLOR_MONET_DARK -> ColorSchemeMode.MonetDark
    else -> ColorSchemeMode.System
}

@Composable
fun isMiuixDarkTheme(miuixColorMode: Int): Boolean {
    val context = LocalContext.current
    if (ThemeConfig.isMiuixCustomBgEnabled(context)) {
        val dayUri = ThemeConfig.getMiuixCustomBgDayUri(context)
        val nightUri = ThemeConfig.getMiuixCustomBgNightUri(context)
        if (dayUri != null && nightUri == null) return false
        if (nightUri != null && dayUri == null) return true
    }
    return when (miuixColorMode) {
        ThemeConfig.MIUIX_COLOR_LIGHT, ThemeConfig.MIUIX_COLOR_MONET_LIGHT -> false
        ThemeConfig.MIUIX_COLOR_DARK, ThemeConfig.MIUIX_COLOR_MONET_DARK -> true
        else -> isSystemInDarkTheme()
    }
}

@Composable
fun BudgetMiuixTheme(
    miuixColorMode: Int? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val resolvedMode = miuixColorMode ?: ThemeConfig.getMiuixColorMode(context)
    val schemeMode = mapColorSchemeMode(resolvedMode)
    val isDark = isMiuixDarkTheme(resolvedMode)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    val isMonet = resolvedMode == ThemeConfig.MIUIX_COLOR_MONET_SYSTEM ||
        resolvedMode == ThemeConfig.MIUIX_COLOR_MONET_LIGHT ||
        resolvedMode == ThemeConfig.MIUIX_COLOR_MONET_DARK
    val customWallpaperUri = if (isMonet) {
        ThemeConfig.resolveMiuixCustomBgUri(context, isDark)
    } else null
    val customWallpaperSeed = remember(customWallpaperUri, isMonet, isDark) {
        if (isMonet && customWallpaperUri != null) {
            MiuixWallpaperGlass.extractWallpaperSeedColor(context, customWallpaperUri)
        } else null
    }

    val controller = remember(schemeMode, customWallpaperSeed) {
        ThemeController(
            colorSchemeMode = schemeMode,
            keyColor = customWallpaperSeed?.let { Color(it) }
        )
    }

    MiuixTheme(controller = controller) {
        val patchedColors = when {
            isDark -> MiuixTheme.colorScheme.copy(
                surface = Color.Black,
                background = Color.Black
            )
            !isMonet -> MiuixTheme.colorScheme.copy(
                surface = Color(0xFFF7F7F7),
                background = Color(0xFFF7F7F7)
            )
            else -> MiuixTheme.colorScheme
        }
        MiuixTheme(colors = patchedColors) {
            content()
        }
    }
}
