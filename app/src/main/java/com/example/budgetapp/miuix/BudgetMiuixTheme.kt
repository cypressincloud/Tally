package com.example.budgetapp.miuix

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.theme.MiuixTheme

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

@Composable
fun isMiuixDarkTheme(miuixColorMode: Int): Boolean {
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
    val isDark = isMiuixDarkTheme(resolvedMode)
    val useLightStatusBarText = remember(context, isDark) {
        if (ThemeConfig.isMiuixCustomBgActive(context)) {
            MiuixWallpaperGlass.shouldUseLightBareText(context)
        } else {
            isDark
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !useLightStatusBarText
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    val configuration = LocalConfiguration.current
    val colors = remember(context, configuration, resolvedMode, isDark) {
        resolveMiuixColors(context, resolvedMode, isDark)
    }
    MiuixTheme(colors = colors, content = content)
}
