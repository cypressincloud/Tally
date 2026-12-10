package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.path
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.budgetapp.R
import com.example.budgetapp.ui.SettingsActivity
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.BankCards
import top.yukonga.miuix.kmp.icon.extended.Months
import top.yukonga.miuix.kmp.icon.extended.Notes
import top.yukonga.miuix.kmp.theme.MiuixTheme

data class MiuixNavTab(
    val destinationId: Int,
    val label: String,
    val icon: ImageVector
)

class MiuixFloatingNavController(
    private val composeView: ComposeView,
    private val blurSourceView: View?,
    initialDestinationId: Int,
    initialColorMode: Int,
    showBudget: Boolean,
    showAssets: Boolean,
    showDetails: Boolean,
    private val onSelectDestination: (Int) -> Unit
) {
    private val selectedIdState: MutableIntState = mutableIntStateOf(initialDestinationId)
    private val colorModeState: MutableIntState = mutableIntStateOf(initialColorMode)
    private var showBudgetState: Boolean = showBudget
    private var showAssetsState: Boolean = showAssets
    private var showDetailsState: Boolean = showDetails
    private var recordLabelState: String = "记账"
    private val visibleTabsState: MutableState<List<MiuixNavTab>> = mutableStateOf(
        buildTabs(showBudget, showAssets, showDetails, recordLabelState)
    )

    init {
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeView.setContent {
            MiuixFloatingNavOverlay(
                colorMode = colorModeState.intValue,
                blurSourceView = blurSourceView,
                tabs = visibleTabsState.value,
                selectedDestinationId = selectedIdState.intValue,
                onSelect = { destId ->
                    selectedIdState.intValue = destId
                    onSelectDestination(destId)
                }
            )
        }
    }

    fun setSelectedDestination(destinationId: Int) {
        selectedIdState.intValue = destinationId
    }

    fun updateState(
        colorMode: Int,
        showBudget: Boolean,
        showAssets: Boolean,
        showDetails: Boolean
    ) {
        colorModeState.intValue = colorMode
        showBudgetState = showBudget
        showAssetsState = showAssets
        showDetailsState = showDetails
        visibleTabsState.value = buildTabs(showBudget, showAssets, showDetails, recordLabelState)
    }

    fun setRecordTabLabel(label: String) {
        val clean = label.ifBlank { "记账" }
        if (recordLabelState != clean) {
            recordLabelState = clean
            visibleTabsState.value = buildTabs(showBudgetState, showAssetsState, showDetailsState, recordLabelState)
        }
    }

    companion object {
        @JvmStatic
        fun attach(
            composeView: ComposeView,
            blurSourceView: View?,
            initialDestinationId: Int,
            initialColorMode: Int,
            showBudget: Boolean,
            showAssets: Boolean,
            showDetails: Boolean,
            onSelectDestination: java.util.function.IntConsumer
        ): MiuixFloatingNavController {
            return MiuixFloatingNavController(
                composeView = composeView,
                blurSourceView = blurSourceView,
                initialDestinationId = initialDestinationId,
                initialColorMode = initialColorMode,
                showBudget = showBudget,
                showAssets = showAssets,
                showDetails = showDetails,
                onSelectDestination = { destId -> onSelectDestination.accept(destId) }
            )
        }

        private val miuixBudgetPieIcon: ImageVector by lazy {
            ImageVector.Builder(
                name = "MiuixBudgetPie",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f
            ).apply {
                val stroke = SolidColor(Color.Black)
                // Main pie circle (3/4 arc)
                path(
                    stroke = stroke,
                    strokeLineWidth = 1.85f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round
                ) {
                    moveTo(11.2f, 4.2f)
                    arcTo(
                        horizontalEllipseRadius = 8f,
                        verticalEllipseRadius = 8f,
                        theta = 0f,
                        isMoreThanHalf = true,
                        isPositiveArc = false,
                        x1 = 19.8f,
                        y1 = 12.8f
                    )
                    lineTo(11.2f, 12.8f)
                    close()
                }
                // Detached upper-right quarter wedge
                path(
                    stroke = stroke,
                    strokeLineWidth = 1.85f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round
                ) {
                    moveTo(14.0f, 3.6f)
                    arcTo(
                        horizontalEllipseRadius = 6.6f,
                        verticalEllipseRadius = 6.6f,
                        theta = 0f,
                        isMoreThanHalf = false,
                        isPositiveArc = true,
                        x1 = 20.4f,
                        y1 = 10.0f
                    )
                    lineTo(14.0f, 10.0f)
                    close()
                }
            }.build()
        }

        private val miuixStatsBarIcon: ImageVector by lazy {
            ImageVector.Builder(
                name = "MiuixStatsBar",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f
            ).apply {
                val stroke = SolidColor(Color.Black)
                // Bottom baseline
                path(
                    stroke = stroke,
                    strokeLineWidth = 1.85f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round
                ) {
                    moveTo(3.8f, 19.5f)
                    lineTo(20.2f, 19.5f)
                }
                // Left bar (medium)
                path(
                    stroke = stroke,
                    strokeLineWidth = 1.85f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round
                ) {
                    moveTo(6.6f, 16.5f)
                    lineTo(6.6f, 11.5f)
                }
                // Center bar (tall)
                path(
                    stroke = stroke,
                    strokeLineWidth = 1.85f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round
                ) {
                    moveTo(12.0f, 16.5f)
                    lineTo(12.0f, 5.2f)
                }
                // Right bar (short-medium)
                path(
                    stroke = stroke,
                    strokeLineWidth = 1.85f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round
                ) {
                    moveTo(17.4f, 16.5f)
                    lineTo(17.4f, 8.8f)
                }
            }.build()
        }

        private fun buildTabs(
            showBudget: Boolean,
            showAssets: Boolean,
            showDetails: Boolean,
            recordLabel: String = "记账"
        ): List<MiuixNavTab> = buildList {
            add(MiuixNavTab(R.id.nav_record, recordLabel.ifBlank { "记账" }, MiuixIcons.Regular.Months))
            if (showBudget) {
                add(MiuixNavTab(R.id.nav_budget, "预算", miuixBudgetPieIcon))
            }
            if (showAssets) {
                add(MiuixNavTab(R.id.nav_assets, "资产", MiuixIcons.Regular.BankCards))
            }
            if (showDetails) {
                add(MiuixNavTab(R.id.nav_details, "明细", MiuixIcons.Regular.Notes))
            }
            add(MiuixNavTab(R.id.nav_stats, "统计", miuixStatsBarIcon))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MiuixFloatingNavOverlay(
    colorMode: Int,
    blurSourceView: View?,
    tabs: List<MiuixNavTab>,
    selectedDestinationId: Int,
    onSelect: (Int) -> Unit
) {
    val hostView = LocalView.current
    val isDark = isMiuixDarkTheme(colorMode)
    val supportsLiveBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurSourceView != null

    BudgetMiuixTheme(miuixColorMode = colorMode) {
        val onSurfaceColor = MiuixTheme.colorScheme.onSurface
        val activeColor = onSurfaceColor
        val inactiveColor = onSurfaceColor
        val activePillColor = onSurfaceColor.copy(alpha = if (isDark) 0.14f else 0.075f)
        val surfaceBase = MiuixTheme.colorScheme.surfaceContainer
        val glassTint = when {
            supportsLiveBlur -> surfaceBase.copy(alpha = MiuixWallpaperGlass.NAV_GLASS_TINT_ALPHA / 255f)
            else -> surfaceBase.copy(alpha = 0.94f)
        }
        val outlineColor = MiuixTheme.colorScheme.outline
        val glassBorderBrush = if (isDark) {
            Brush.verticalGradient(
                listOf(
                    outlineColor.copy(alpha = 0.45f),
                    outlineColor.copy(alpha = 0.12f)
                )
            )
        } else {
            Brush.verticalGradient(
                listOf(
                    surfaceBase.copy(alpha = 0.92f),
                    outlineColor.copy(alpha = 0.45f)
                )
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 380.dp)
                    .height(62.dp)
                    .shadow(
                        elevation = if (isDark) 16.dp else 12.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = if (isDark) 0.55f else 0.14f),
                        spotColor = Color.Black.copy(alpha = if (isDark) 0.55f else 0.18f)
                    )
                    .clip(CircleShape)
            ) {
                // Layer 1: Live hardware-accelerated frosted glass blur of underlying fragment content
                if (supportsLiveBlur && blurSourceView != null) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            MiuixGlassBackdropView(ctx).apply {
                                bindBlurSource(blurSourceView, blurRadiusDp = MiuixWallpaperGlass.NAV_GLASS_BLUR_DP)
                            }
                        },
                        update = { view ->
                            view.invalidate()
                        }
                    )
                }

                // Layer 2: Translucent glass tint + specular glass hairline border
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(glassTint)
                        .border(width = 1.dp, brush = glassBorderBrush, shape = CircleShape)
                )

                // Layer 3: Evenly spaced HyperOS navigation items with active pill highlight
                androidx.compose.foundation.layout.BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                ) {
                    val tabCount = tabs.size.coerceAtLeast(1)
                    val tabWidth = maxWidth / tabCount
                    val selectedIndex = tabs.indexOfFirst { it.destinationId == selectedDestinationId }
                    if (selectedIndex >= 0) {
                        val pillOffset by animateDpAsState(
                            targetValue = tabWidth * selectedIndex,
                            animationSpec = spring(
                                dampingRatio = 0.78f,
                                stiffness = 420f
                            ),
                            label = "navPillSlide"
                        )
                        Box(
                            modifier = Modifier
                                .offset(x = pillOffset)
                                .width(tabWidth)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(activePillColor)
                        )
                    }
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    tabs.forEach { tab ->
                        val isSelected = tab.destinationId == selectedDestinationId
                        val itemTint by animateColorAsState(
                            targetValue = if (isSelected) activeColor else inactiveColor,
                            animationSpec = tween(durationMillis = 160),
                            label = "navItemTint"
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .combinedClickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        com.example.budgetapp.util.HapticUtils.tap(
                                            hostView,
                                            com.example.budgetapp.util.HapticUtils.Scope.NAV_BAR
                                        )
                                        onSelect(tab.destinationId)
                                    },
                                    onLongClick = {
                                        if (tab.destinationId == R.id.nav_record) {
                                            val ctx = hostView.context
                                            if (com.example.budgetapp.util.LedgerManager.isMultiLedgerEnabled(ctx)) {
                                                com.example.budgetapp.util.HapticUtils.longPress(hostView)
                                                MiuixLedgerManagerActivity.start(ctx)
                                            }
                                        } else if (tab.destinationId == R.id.nav_stats) {
                                            val ctx = hostView.context
                                            val prefs = ctx.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE)
                                            val isMinimalist = try {
                                                prefs.getBoolean("minimalist_mode", false)
                                            } catch (_: Exception) {
                                                false
                                            }
                                            if (isMinimalist) {
                                                com.example.budgetapp.util.HapticUtils.longPress(hostView)
                                                ctx.startActivity(Intent(ctx, SettingsActivity::class.java))
                                            }
                                        }
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    tint = itemTint,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = tab.label,
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = itemTint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip
                                )
                            }
                        }
                    }
                }
                }
            }
        }
    }
}
