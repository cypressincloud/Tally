package com.example.budgetapp.miuix

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Miuix-style segmented tab row with a sliding primary-colored pill.
 * The pill is placed directly at the selected position on entry (no animation);
 * it only slides after the user actually taps a tab.
 */
@Composable
fun MiuixSlidingTabRow(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    useHostGlassBackground: Boolean = false
) {
    val context = LocalContext.current
    val view = LocalView.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    var userInteracted by remember { mutableStateOf(false) }
    var lastObservedIndex by remember { mutableStateOf(selectedTabIndex) }
    LaunchedEffect(selectedTabIndex) {
        if (selectedTabIndex != lastObservedIndex) {
            userInteracted = true
            lastObservedIndex = selectedTabIndex
        }
    }
    val count = tabs.size.coerceAtLeast(1)
    val shape = RoundedCornerShape(16.dp)
    val useInternalGlass = isCustomBg && !useHostGlassBackground
    val trackBg = when {
        useHostGlassBackground || useInternalGlass -> Color.Transparent
        isDark -> MiuixTheme.colorScheme.surfaceContainer
        else -> MiuixTheme.colorScheme.secondaryContainer
    }
    val trackBorderModifier = if (!useHostGlassBackground && !useInternalGlass && isDark) {
        Modifier.border(0.6.dp, Color.White.copy(alpha = 0.08f), shape)
    } else {
        Modifier
    }
    val pillBg = MiuixTheme.colorScheme.primary.copy(alpha = if (isDark) 0.24f else 1f)
    val pillBorderModifier = if (isDark) {
        Modifier.border(
            0.8.dp,
            MiuixTheme.colorScheme.primary.copy(alpha = 0.34f),
            RoundedCornerShape(13.dp)
        )
    } else {
        Modifier
    }
    val selectedTextColor = if (isDark) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onPrimary
    }
    val unselectedTextColor = if (isDark) {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    } else {
        MiuixTheme.colorScheme.onSecondaryContainer
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .then(
                if (useInternalGlass) Modifier.miuixLiveGlass()
                else Modifier
            )
            .clip(shape)
            .background(trackBg)
            .then(trackBorderModifier)
            .padding(3.dp)
    ) {
        val tabWidth = maxWidth / count
        val target = tabWidth * selectedTabIndex.coerceIn(0, count - 1)
        val animated by animateDpAsState(
            targetValue = target,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
            label = "tabPillSlide"
        )
        val pillOffset = if (userInteracted) animated else target

        Box(
            modifier = Modifier
                .offset(x = pillOffset)
                .width(tabWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(13.dp))
                .background(pillBg)
                .then(pillBorderModifier)
        )

        Row(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, label ->
                val selected = index == selectedTabIndex
                Box(
                    modifier = Modifier
                        .width(tabWidth)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (index != selectedTabIndex) {
                                userInteracted = true
                                com.example.budgetapp.util.HapticUtils.tap(
                                    view,
                                    com.example.budgetapp.util.HapticUtils.Scope.TAB_FILTER
                                )
                                onTabSelected(index)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) selectedTextColor else unselectedTextColor
                    )
                }
            }
        }
    }
}
