package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.budgetapp.database.LedgerEntity
import com.example.budgetapp.util.LedgerManager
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
import androidx.compose.foundation.layout.heightIn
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
    private val multiLedgerEnabledState: MutableState<Boolean> = mutableStateOf(false)
    private val activeLedgerIdState: MutableState<Long> = mutableStateOf(LedgerManager.DEFAULT_LEDGER_ID)
    private val ledgersState: MutableState<List<LedgerEntity>> = mutableStateOf(emptyList())
    private var onSelectLedgerCallback: ((Long) -> Unit)? = null

    init {
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeView.setContent {
            MiuixFloatingNavOverlay(
                colorMode = colorModeState.intValue,
                blurSourceView = blurSourceView,
                tabs = visibleTabsState.value,
                selectedDestinationId = selectedIdState.intValue,
                multiLedgerEnabled = multiLedgerEnabledState.value,
                activeLedgerId = activeLedgerIdState.value,
                ledgers = ledgersState.value,
                onSelect = { destId ->
                    selectedIdState.intValue = destId
                    onSelectDestination(destId)
                },
                onSelectLedger = { ledgerId ->
                    onSelectLedgerCallback?.invoke(ledgerId)
                }
            )
        }
    }

    fun setOnSelectLedgerListener(listener: java.util.function.LongConsumer?) {
        onSelectLedgerCallback = if (listener == null) null else { id -> listener.accept(id) }
    }

    fun updateLedgerState(enabled: Boolean, activeLedgerId: Long, ledgers: List<LedgerEntity>?) {
        multiLedgerEnabledState.value = enabled
        activeLedgerIdState.value = activeLedgerId
        ledgersState.value = ledgers?.toList() ?: emptyList()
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
    multiLedgerEnabled: Boolean,
    activeLedgerId: Long,
    ledgers: List<LedgerEntity>,
    onSelect: (Int) -> Unit,
    onSelectLedger: (Long) -> Unit
) {
    val hostView = LocalView.current
    val isDark = isMiuixDarkTheme(colorMode)
    val supportsLiveBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurSourceView != null
    var showLedgerPopover by remember { mutableStateOf(false) }
    var mountLedgerPopover by remember { mutableStateOf(false) }
    LaunchedEffect(showLedgerPopover) {
        if (showLedgerPopover) {
            mountLedgerPopover = true
        }
    }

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
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurSourceView != null) {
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

                        var tabCoords by remember(tab.destinationId) { mutableStateOf<LayoutCoordinates?>(null) }
                        val tabInteraction = remember(tab.destinationId) { MutableInteractionSource() }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .onGloballyPositioned { tabCoords = it }
                                .clip(CircleShape)
                                .combinedClickable(
                                    interactionSource = tabInteraction,
                                    indication = null,
                                    onClick = {
                                        com.example.budgetapp.util.HapticUtils.tap(
                                            hostView,
                                            com.example.budgetapp.util.HapticUtils.Scope.NAV_BAR
                                        )
                                        if (tab.destinationId == R.id.nav_record && isSelected && multiLedgerEnabled) {
                                            // 方案三：已在记账页再次点击「记账」图标，原地弹出/收起账本快切气泡
                                            showLedgerPopover = !showLedgerPopover
                                        } else {
                                            showLedgerPopover = false
                                            onSelect(tab.destinationId)
                                        }
                                    },
                                    onLongClick = {
                                        if (tab.destinationId == R.id.nav_record) {
                                            val ctx = hostView.context
                                            if (multiLedgerEnabled || LedgerManager.isMultiLedgerEnabled(ctx)) {
                                                // 长按「记账」图标直接进入多账本管理页（共享容器展开动画，底栏图标原地淡出/淡入不移动）
                                                showLedgerPopover = false
                                                com.example.budgetapp.util.HapticUtils.longPress(hostView)
                                                val bounds = CardSourceBounds.fromLayoutCoordinates(
                                                    tabCoords, 28f, hostView,
                                                    pinSnapshotInPlace = true,
                                                    startSurfaceColorArgb = surfaceBase.toArgb()
                                                )
                                                MiuixLedgerManagerActivity.startFromBounds(ctx, bounds)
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
                                                val bounds = CardSourceBounds.fromLayoutCoordinates(
                                                    tabCoords, 28f, hostView,
                                                    pinSnapshotInPlace = true,
                                                    startSurfaceColorArgb = surfaceBase.toArgb()
                                                )
                                                val intent = Intent(ctx, SettingsActivity::class.java).apply {
                                                    bounds?.writeToIntent(this)
                                                }
                                                ctx.startActivity(intent)
                                                var cur: Context? = ctx
                                                while (cur is android.content.ContextWrapper && cur !is android.app.Activity) {
                                                    cur = cur.baseContext
                                                }
                                                (cur as? android.app.Activity)?.let { act ->
                                                    if (bounds != null) {
                                                        CardSourceBounds.disableActivityTransition(act, isOpen = true)
                                                    }
                                                }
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

            if (mountLedgerPopover) {
                LedgerQuickSwitcherPopup(
                    visible = showLedgerPopover,
                    isDark = isDark,
                    activeLedgerId = activeLedgerId,
                    ledgers = ledgers,
                    hostView = hostView,
                    onDismissRequest = { showLedgerPopover = false },
                    onDismissFinished = {
                        if (!showLedgerPopover) {
                            mountLedgerPopover = false
                        }
                    },
                    onSelectLedger = { ledgerId ->
                        showLedgerPopover = false
                        onSelectLedger(ledgerId)
                    }
                )
            }
        }
    }
}

@Composable
private fun LedgerQuickSwitcherPopup(
    visible: Boolean,
    isDark: Boolean,
    activeLedgerId: Long,
    ledgers: List<LedgerEntity>,
    hostView: View,
    onDismissRequest: () -> Unit,
    onDismissFinished: () -> Unit,
    onSelectLedger: (Long) -> Unit
) {
    val density = LocalDensity.current
    // 外层预留阴影与微回弹空间（16dp 水平 / 18dp 垂直），避免 PopupWindow 裁切阴影或弹簧过冲
    val padH = 16.dp
    val padV = 18.dp
    val yOffsetPx = with(density) { (74.dp - padV).roundToPx() }
    val xOffsetPx = with(density) { (4.dp - padH).roundToPx() }
    val riseOffsetPx = with(density) { 18.dp.toPx() }
    val visibleLedgers = remember(ledgers) { ledgers.filter { !it.isArchived } }
    val animProgress = remember { Animatable(0f) }

    LaunchedEffect(visible) {
        if (visible) {
            animProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = 380f
                )
            )
        } else {
            animProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = 180,
                    easing = CubicBezierEasing(0.32f, 0f, 0.67f, 0f)
                )
            )
            onDismissFinished()
        }
    }

    val primaryColor = MiuixTheme.colorScheme.primary
    val onSurface = MiuixTheme.colorScheme.onSurface
    val onSurfaceVariant = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val isCustomBg = MiuixViewStyler.resolvePalette(hostView.context).isCustomBgActive
    val popupShape = RoundedCornerShape(22.dp)
    val surfaceBg = if (isCustomBg) {
        MiuixTheme.colorScheme.surfaceContainer.copy(alpha = if (isDark) 0.91f else 0.96f)
    } else {
        MiuixTheme.colorScheme.surfaceContainer
    }
    val borderColor = MiuixTheme.colorScheme.outline.copy(alpha = if (isCustomBg) 0.35f else if (isDark) 0.28f else 0.16f)
    val selectedRowBg = primaryColor.copy(alpha = if (isDark) 0.20f else 0.11f)

    Popup(
        alignment = Alignment.BottomStart,
        offset = IntOffset(xOffsetPx, -yOffsetPx),
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = padH, vertical = padV)
        ) {
            Column(
                modifier = Modifier
                    .graphicsLayer {
                        val p = animProgress.value
                        scaleX = 0.65f + 0.35f * p
                        scaleY = 0.55f + 0.45f * p
                        translationY = riseOffsetPx * (1f - p)
                        alpha = (p / 0.65f).coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(0.16f, 1f)
                    }
                    .widthIn(min = 196.dp, max = 252.dp)
                    .shadow(
                        elevation = if (isDark) 18.dp else 12.dp,
                        shape = popupShape,
                        ambientColor = Color.Black.copy(alpha = if (isDark) 0.50f else 0.14f),
                        spotColor = Color.Black.copy(alpha = if (isDark) 0.55f else 0.18f)
                    )
                    .clip(popupShape)
                    .background(surfaceBg)
                    .border(width = 0.8.dp, color = borderColor, shape = popupShape)
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 296.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    // 1. 总账本
                    val isTotalSelected = activeLedgerId == LedgerManager.TOTAL_LEDGER_ID
                    LedgerQuickItemRow(
                        title = "总账本",
                        badge = "汇总",
                        isSelected = isTotalSelected,
                        primaryColor = primaryColor,
                        onSurface = onSurface,
                        onSurfaceVariant = onSurfaceVariant,
                        selectedBg = selectedRowBg,
                        onClick = {
                            if (!visible) return@LedgerQuickItemRow
                            com.example.budgetapp.util.HapticUtils.tap(
                                hostView,
                                com.example.budgetapp.util.HapticUtils.Scope.NAV_BAR
                            )
                            onSelectLedger(LedgerManager.TOTAL_LEDGER_ID)
                        }
                    )

                    // 2. 各未归档账本（普通账本 & AA 账本）
                    visibleLedgers.forEach { ledger ->
                        val isSelected = !ledger.isAaMode && activeLedgerId == ledger.id
                        LedgerQuickItemRow(
                            title = ledger.name.ifBlank { "未命名账本" },
                            badge = if (ledger.isAaMode) "AA" else null,
                            isSelected = isSelected,
                            primaryColor = primaryColor,
                            onSurface = onSurface,
                            onSurfaceVariant = onSurfaceVariant,
                            selectedBg = selectedRowBg,
                            onClick = {
                                if (!visible) return@LedgerQuickItemRow
                                com.example.budgetapp.util.HapticUtils.tap(
                                    hostView,
                                    com.example.budgetapp.util.HapticUtils.Scope.NAV_BAR
                                )
                                if (ledger.isAaMode) {
                                    onDismissRequest()
                                    MiuixAaLedgerActivity.start(hostView.context, ledger.id)
                                } else {
                                    onSelectLedger(ledger.id)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LedgerQuickItemRow(
    title: String,
    badge: String?,
    isSelected: Boolean,
    primaryColor: Color,
    onSurface: Color,
    onSurfaceVariant: Color,
    selectedBg: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) selectedBg else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isSelected) primaryColor else onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (!badge.isNullOrEmpty()) {
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = badge,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = if (badge == "AA") primaryColor else onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        if (badge == "AA") primaryColor.copy(alpha = 0.14f)
                        else onSurface.copy(alpha = 0.08f)
                    )
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
        }
        Spacer(modifier = Modifier.weight(1f))
    }
}
