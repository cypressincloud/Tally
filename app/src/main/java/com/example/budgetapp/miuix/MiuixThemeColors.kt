package com.example.budgetapp.miuix

import android.content.Context
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

internal fun usesMiuixMonet(mode: Int): Boolean = when (mode) {
    ThemeConfig.MIUIX_COLOR_MONET_SYSTEM, ThemeConfig.MIUIX_COLOR_MONET_LIGHT,
    ThemeConfig.MIUIX_COLOR_MONET_DARK -> true
    else -> false
}

internal fun resolveMiuixColors(context: Context, mode: Int, dark: Boolean): Colors {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val background = if (dark) Color.Black else Color(0xFFF7F7F7)
    if (!usesMiuixMonet(mode) || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        return base.copy(surface = background, background = background)
    }

    fun systemColor(lightId: Int, darkId: Int): Color = Color(context.getColor(if (dark) darkId else lightId))

    val primary: Color
    val onPrimary: Color
    val primaryContainer: Color
    val onPrimaryContainer: Color
    val secondaryContainer: Color
    val onSecondaryContainer: Color
    val surface: Color
    val panel: Color
    val raisedPanel: Color
    val onSurface: Color
    val muted: Color
    val outline: Color
    val divider: Color
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        primary = systemColor(android.R.color.system_primary_light, android.R.color.system_primary_dark)
        onPrimary = systemColor(android.R.color.system_on_primary_light, android.R.color.system_on_primary_dark)
        primaryContainer = systemColor(android.R.color.system_primary_container_light, android.R.color.system_primary_container_dark)
        onPrimaryContainer = systemColor(android.R.color.system_on_primary_container_light, android.R.color.system_on_primary_container_dark)
        secondaryContainer = systemColor(android.R.color.system_secondary_container_light, android.R.color.system_secondary_container_dark)
        onSecondaryContainer = systemColor(android.R.color.system_on_secondary_container_light, android.R.color.system_on_secondary_container_dark)
        surface = systemColor(android.R.color.system_surface_light, android.R.color.system_surface_dark)
        panel = systemColor(android.R.color.system_surface_container_light, android.R.color.system_surface_container_dark)
        raisedPanel = systemColor(android.R.color.system_surface_container_high_light, android.R.color.system_surface_container_high_dark)
        onSurface = systemColor(android.R.color.system_on_surface_light, android.R.color.system_on_surface_dark)
        muted = systemColor(android.R.color.system_on_surface_variant_light, android.R.color.system_on_surface_variant_dark)
        outline = systemColor(android.R.color.system_outline_light, android.R.color.system_outline_dark)
        divider = systemColor(android.R.color.system_outline_variant_light, android.R.color.system_outline_variant_dark)
    } else {
        primary = systemColor(android.R.color.system_accent1_600, android.R.color.system_accent1_200)
        onPrimary = systemColor(android.R.color.system_accent1_0, android.R.color.system_accent1_800)
        primaryContainer = systemColor(android.R.color.system_accent1_100, android.R.color.system_accent1_700)
        onPrimaryContainer = systemColor(android.R.color.system_accent1_900, android.R.color.system_accent1_100)
        secondaryContainer = systemColor(android.R.color.system_accent2_100, android.R.color.system_accent2_700)
        onSecondaryContainer = systemColor(android.R.color.system_accent2_900, android.R.color.system_accent2_100)
        surface = systemColor(android.R.color.system_neutral1_50, android.R.color.system_neutral1_900)
        panel = systemColor(android.R.color.system_neutral1_100, android.R.color.system_neutral1_800)
        raisedPanel = systemColor(android.R.color.system_neutral1_200, android.R.color.system_neutral1_700)
        onSurface = systemColor(android.R.color.system_neutral1_900, android.R.color.system_neutral1_100)
        muted = systemColor(android.R.color.system_neutral2_700, android.R.color.system_neutral2_200)
        outline = systemColor(android.R.color.system_neutral2_500, android.R.color.system_neutral2_400)
        divider = systemColor(android.R.color.system_neutral2_200, android.R.color.system_neutral2_700)
    }
    val appSurface = if (dark) Color.Black else surface
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryVariant = primaryContainer,
        onPrimaryVariant = onPrimaryContainer,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = divider,
        onSecondary = outline,
        secondaryVariant = raisedPanel,
        onSecondaryVariant = onSurface,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        secondaryContainerVariant = raisedPanel,
        onSecondaryContainerVariant = muted,
        background = appSurface,
        onBackground = onSurface,
        onBackgroundVariant = primary,
        surface = appSurface,
        onSurface = onSurface,
        surfaceVariant = raisedPanel,
        onSurfaceSecondary = onSurface.copy(alpha = 0.8f).compositeOver(surface),
        onSurfaceVariantSummary = muted,
        onSurfaceVariantActions = muted,
        disabledOnSurface = muted,
        surfaceContainer = panel,
        onSurfaceContainer = onSurface,
        onSurfaceContainerVariant = muted,
        surfaceContainerHigh = raisedPanel,
        onSurfaceContainerHigh = onSurface,
        surfaceContainerHighest = raisedPanel,
        onSurfaceContainerHighest = onSurface,
        outline = outline,
        dividerLine = divider,
        sliderKeyPoint = primary,
        sliderKeyPointForeground = raisedPanel,
        sliderBackground = primary.copy(alpha = 0.2f).compositeOver(surface)
    )
}
