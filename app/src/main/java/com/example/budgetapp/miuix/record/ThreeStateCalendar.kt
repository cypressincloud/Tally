package com.example.budgetapp.miuix.record

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.nlf.calendar.Solar
import com.example.budgetapp.R
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.RenewalItem
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.FinanceColors
import com.example.budgetapp.miuix.MiuixAssetTransferActivity
import com.example.budgetapp.miuix.MiuixRecordEditorActivity
import com.example.budgetapp.miuix.MiuixSubPageCard
import com.example.budgetapp.miuix.MiuixTransactionRow
import com.example.budgetapp.miuix.MiuixViewStyler
import com.example.budgetapp.util.CreditCardBillingHelper
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class CalendarMode { WEEK, MONTH, STRETCHED }

private val calendarSectionSpacing = 12.dp

internal enum class CalendarDragTarget { CALENDAR, BILLS }

internal class CalendarDrag {
    private var target: CalendarDragTarget? = null

    fun route(atWeek: Boolean, listCanScrollBack: Boolean, delta: Float): CalendarDragTarget {
        target?.let { return it }
        val next = if (atWeek && (listCanScrollBack || delta < 0f)) {
            CalendarDragTarget.BILLS
        } else {
            CalendarDragTarget.CALENDAR
        }
        target = next
        return next
    }

    fun finish(): CalendarDragTarget? = target.also { target = null }
}

internal data class CalendarAnchors(val week: Int, val month: Int, val stretched: Int) {
    fun height(mode: CalendarMode): Float = when (mode) {
        CalendarMode.WEEK -> week
        CalendarMode.MONTH -> month
        CalendarMode.STRETCHED -> stretched
    }.toFloat()

    fun closest(height: Float): CalendarMode = when {
        height < (week + month) / 2f -> CalendarMode.WEEK
        height > (month + stretched) / 2f -> CalendarMode.STRETCHED
        else -> CalendarMode.MONTH
    }
}

internal class CalendarMotion(
    val anchors: CalendarAnchors,
    initialMode: CalendarMode,
    private val yearTransition: RecordYearTransition? = null,
) {
    private var gestureHeight by mutableFloatStateOf(anchors.height(initialMode))
    val baseHeight: Float get() = gestureHeight
    val height: Float
        get() {
            val transition = yearTransition ?: return gestureHeight
            if (transition.stage == YearStage.MONTH) return gestureHeight
            val base = if (transition.stage == YearStage.LEAVING) anchors.month.toFloat() else gestureHeight
            return base + (anchors.stretched - base) * transition.motionProgress
        }
    var isSettling by mutableStateOf(false)
        private set
    private var settling: Job? = null

    val atWeek get() = height <= anchors.week
    val fold get() = ((anchors.month - height) / (anchors.month - anchors.week)).coerceIn(0f, 1f)

    fun interrupt() {
        settling?.cancel()
        settling = null
        isSettling = false
    }

    fun snapTo(mode: CalendarMode) {
        interrupt()
        gestureHeight = anchors.height(mode)
    }

    fun drag(delta: Float): Float {
        if (delta == 0f) return 0f
        interrupt()
        val before = height
        gestureHeight = (before + delta).coerceIn(anchors.week.toFloat(), anchors.stretched.toFloat())
        return height - before
    }

    fun settle(scope: CoroutineScope, onSettled: (CalendarMode) -> Unit, target: CalendarMode = anchors.closest(height)) {
        interrupt()
        val end = anchors.height(target)
        if (height == end) {
            onSettled(target)
            return
        }
        isSettling = true
        settling = scope.launch {
            animate(
                initialValue = height,
                targetValue = end,
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
            ) { value, _ -> gestureHeight = value }
            gestureHeight = end
            isSettling = false
            onSettled(target)
        }
    }
}

@Composable
internal fun ThreeStateCalendar(
    modifier: Modifier,
    selection: CalendarDateSelection,
    today: LocalDate,
    mode: CalendarMode,
    yearTransition: RecordYearTransition,
    yearTransitionGeometry: YearTransitionGeometry,
    dayTransition: RecordDayDetailTransition,
    topBarHeightPx: Int = 0,
    weekHeaderHeightPx: Int = 0,
    dayDetailHeaderHeightPx: Int = 0,
    onMode: (CalendarMode) -> Unit,
    onPageDate: (LocalDate) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    summaries: Map<LocalDate, RecordCalendarTotals>,
    dailyBudgets: Map<LocalDate, RecordDayBudget>,
    showBudgetDates: Boolean,
    showBudgetCard: Boolean,
    budgetLoaded: Boolean,
    lunar: Map<LocalDate, String>,
    monthly: RecordCalendarTotals,
    daily: RecordCalendarTotals,
    filter: Int,
    hideOvertime: Boolean,
    onFilter: (Int) -> Unit,
    renewalItems: List<RenewalItem>,
    bills: List<Transaction>,
    assets: Map<Int, AssetAccount>,
    bottomClearance: Dp,
    calendarBackground: Color,
    drawerBackground: Color,
    summaryBackground: Color,
    openBill: (Transaction) -> Unit,
    billActions: (Transaction) -> Unit,
) {
    val creditAccounts = remember(assets) {
        assets.values.filter { it.hasCreditBillingConfig() }
    }
    val selectedDayRepayAccounts = remember(selection.date, creditAccounts) {
        CreditCardBillingHelper.getRepaymentMapForMonth(
            selection.date.year, selection.date.monthValue, creditAccounts
        )[selection.date.dayOfMonth].orEmpty()
    }
    val selectedDayBillAccounts = remember(selection.date, creditAccounts) {
        CreditCardBillingHelper.getBillingMapForMonth(
            selection.date.year, selection.date.monthValue, creditAccounts
        )[selection.date.dayOfMonth].orEmpty()
    }
    val gridData = remember(summaries, dailyBudgets, showBudgetDates, lunar, renewalItems, creditAccounts) {
        CalendarGridData(
            summaries = summaries,
            dailyBudgets = if (showBudgetDates) dailyBudgets else emptyMap(),
            lunar = lunar,
            renewalItems = renewalItems,
            creditAccounts = creditAccounts
        )
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val selectedDate = selection.date
        val density = LocalDensity.current
        val calendarCorner = 22.dp
        val preferredFooterHeight = calendarCorner + 4.dp
        val footerHeight = minOf(preferredFooterHeight, maxHeight / 5)
        val handleHeight = 3.dp
        val handleCenter = if (footerHeight < preferredFooterHeight) footerHeight / 2 else 17.dp
        val handleTop = (handleCenter - handleHeight / 2).coerceAtLeast(0.dp)
        val anchors = with(density) {
            val contentMaxHeight = (constraints.maxHeight - topBarHeightPx - weekHeaderHeightPx).coerceAtLeast(100)
            val gridLimit = contentMaxHeight - footerHeight.roundToPx()
            val stretched = (gridLimit - bottomClearance.roundToPx() - 16.dp.roundToPx())
                .coerceAtLeast(7)
            val compactLimit = (gridLimit - 90.dp.roundToPx()).coerceAtLeast(6)
            val scaledFont = fontScale.coerceIn(1f, 1.35f)
            // Use the same five-row reference height for every month.
            val month = minOf((340.dp * scaledFont).roundToPx(), stretched - 1, compactLimit)
            val week = minOf((56.dp * scaledFont).roundToPx(), month / 6)
            CalendarAnchors(week, month, stretched)
        }
        val motion = remember(anchors) { CalendarMotion(anchors, mode, yearTransition) }
        DisposableEffect(motion) { onDispose { motion.interrupt() } }
        SideEffect {
            yearTransition.stretchedGridHeightPx = anchors.stretched.toFloat()
            yearTransition.baseGridHeightPx =
                if (yearTransition.stage == YearStage.YEAR || yearTransition.stage == YearStage.LEAVING) {
                    anchors.month.toFloat()
                } else {
                    motion.baseHeight
                }
        }
        LaunchedEffect(motion, yearTransition.stage) {
            when (yearTransition.stage) {
                YearStage.ENTERING -> motion.interrupt()
                YearStage.LEAVING -> motion.snapTo(CalendarMode.MONTH)
                else -> Unit
            }
        }
        val scope = rememberCoroutineScope()
        val onSettled by rememberUpdatedState(onMode)
        val list = rememberLazyListState()
        LaunchedEffect(selectedDate) { list.scrollToItem(0) }
        LaunchedEffect(dayTransition.stage) {
            if (dayTransition.stage == DayDetailStage.ENTERING) {
                motion.interrupt()
                list.scrollToItem(0)
            }
        }
        val inWeek by remember(motion) { derivedStateOf { motion.atWeek } }
        val connection = remember(motion, scope, list, dayTransition) {
            object : NestedScrollConnection {
                private val drag = CalendarDrag()

                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (dayTransition.isActive) return Offset.Zero
                    if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
                    if (drag.route(motion.atWeek, list.canScrollBackward, available.y) == CalendarDragTarget.CALENDAR) {
                        motion.drag(available.y)
                        // Keep even the excess delta in this gesture once the calendar reaches a stop.
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (dayTransition.isActive) return Velocity.Zero
                    if (drag.finish() == CalendarDragTarget.CALENDAR) {
                        motion.settle(scope, onSettled)
                        return Velocity(0f, available.y)
                    }
                    return Velocity.Zero
                }
            }
        }
        val calendarDrag = remember(motion, list) { CalendarDrag() }
        val dragState = rememberDraggableState { delta ->
            if (delta != 0f) {
                when (calendarDrag.route(motion.atWeek, list.canScrollBackward, delta)) {
                    CalendarDragTarget.CALENDAR -> motion.drag(delta)
                    CalendarDragTarget.BILLS -> list.dispatchRawDelta(-delta)
                }
            }
        }
        val dragModifier = Modifier.draggable(
            state = dragState,
            orientation = Orientation.Vertical,
            enabled = !dayTransition.isActive,
            startDragImmediately = motion.isSettling,
            onDragStarted = {
                motion.interrupt()
                list.stopScroll()
            },
            onDragStopped = {
                if (calendarDrag.finish() != CalendarDragTarget.BILLS) motion.settle(scope, onSettled)
            }
        )
        val colors = MiuixTheme.colorScheme
        val wallpaper = LocalRecordWallpaper.current
        val baseCalendarShape = remember(calendarCorner) {
            RoundedCornerShape(bottomStart = calendarCorner, bottomEnd = calendarCorner)
        }
        val onBill by rememberUpdatedState(openBill)
        val context = LocalContext.current
        val appPrefs = remember(context) { context.getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE) }
        val showCurrency = remember(bills) { appPrefs.getBoolean("enable_currency", false) }
        val unifiedRemarkMode = remember(bills) { ThemeConfig.isUnifiedRemarkMode(context) }
        val singleLineRemark = remember(bills) { ThemeConfig.isSingleLineRemarkEnabled(context) }
        val expenseGreen = remember(context) { Color(MiuixViewStyler.resolveColor(context, R.color.expense_green)) }
        val incomeRed = remember(context) { Color(MiuixViewStyler.resolveColor(context, R.color.income_red)) }
        val assetColorMap = remember(assets) {
            assets.mapValues { (_, acc) -> Color(ThemeConfig.resolveAssetDisplayColor(context, acc)) }
        }
        Layout(
            modifier = Modifier.fillMaxSize()
                .then(if (yearTransition.stage == YearStage.MONTH) Modifier.clipToBounds() else Modifier),
            content = {
                Box(
                    Modifier.fillMaxSize()
                        .graphicsLayer {
                            clip = true
                            shape = if (wallpaper && yearTransition.stage != YearStage.MONTH) {
                                val corner = calendarCorner * (1f - yearTransition.motionProgress)
                                RoundedCornerShape(bottomStart = corner, bottomEnd = corner)
                            } else {
                                baseCalendarShape
                            }
                        }
                        .then(dragModifier)
                ) {
                    if (wallpaper) {
                        val surfaceBottomCorner = if (yearTransition.stage != YearStage.MONTH) {
                            calendarCorner.value * (1f - yearTransition.motionProgress)
                        } else {
                            calendarCorner.value
                        }
                        // 单底板贯穿顶栏 + 星期栏 + 日历，四态共用同一张毛玻璃与同一个 22dp 底角
                        RecordWallpaperBackdrop(
                            modifier = Modifier.matchParentSize(),
                            bottomCornerRadiusDp = surfaceBottomCorner
                        )
                    }
                    Box(
                        Modifier.fillMaxSize()
                            .background(if (!wallpaper) calendarBackground else Color.Transparent)
                    ) {
                        Box(
                            Modifier.align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(footerHeight)
                                .semantics {
                                    contentDescription = "日历拖拽手柄"
                                    customActions = CalendarMode.entries.map { target ->
                                        val label = when (target) {
                                            CalendarMode.WEEK -> "收起为周历"
                                            CalendarMode.MONTH -> "显示普通月历"
                                            CalendarMode.STRETCHED -> "拉伸月历"
                                        }
                                        CustomAccessibilityAction(label) {
                                            motion.settle(scope, onSettled, target)
                                            true
                                        }
                                    }
                                },
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Box(
                                Modifier.padding(top = handleTop).size(36.dp, handleHeight)
                                    .graphicsLayer { alpha = yearTransition.drawerAlpha * dayTransition.calendarGridAlpha }
                                    .clip(CircleShape)
                                    .background(colors.outline.copy(alpha = 0.5f))
                            )
                        }
                    }
                }
                val dayP = dayTransition.progress
                val listBottomPadding = bottomClearance * (1f - dayP) + 24.dp * dayP
                LazyColumn(
                    modifier = Modifier.fillMaxSize()
                        .graphicsLayer { alpha = yearTransition.drawerAlpha }
                        .background(drawerBackground)
                        .nestedScroll(connection),
                    state = list,
                    contentPadding = PaddingValues(bottom = listBottomPadding)
                ) {
                    item(key = "monthly_totals") {
                        MonthlySummary(monthly, daily, dayP, filter, hideOvertime, onFilter, summaryBackground)
                    }
                    item(key = "lunar_date") {
                        LunarDateCard(selectedDate, summaryBackground)
                    }
                    if (selectedDayRepayAccounts.isNotEmpty() || selectedDayBillAccounts.isNotEmpty()) {
                        item(key = "credit_reminder") {
                            CreditBillingReminderCard(
                                repayAccounts = selectedDayRepayAccounts,
                                billAccounts = selectedDayBillAccounts,
                                background = summaryBackground
                            )
                        }
                    }
                    if (showBudgetCard) {
                        item(key = "day_budget") {
                            DailyBudgetCard(selectedDate, today, dailyBudgets[selectedDate], budgetLoaded, summaryBackground)
                        }
                    }
                    if (bills.isEmpty()) {
                        item(key = "empty_day") {
                            Box(
                                Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box {
                                    if (wallpaper) RecordWallpaperBackdrop(Modifier.matchParentSize(), 16f)
                                    Text(
                                        "当日暂无账单",
                                        modifier = if (!wallpaper) Modifier
                                            else Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                        color = colors.onSurfaceVariantSummary,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                    }
                    if (bills.isNotEmpty()) {
                        item(key = "day_bills_card") {
                            MiuixSubPageCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, top = calendarSectionSpacing, end = 16.dp),
                                cornerRadius = 16.dp
                            ) {
                                bills.forEachIndexed { index, bill ->
                                    if (index > 0) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            thickness = 0.5.dp,
                                            color = colors.dividerLine.copy(alpha = 0.55f)
                                        )
                                    }
                                    MiuixTransactionRow(
                                        tx = bill,
                                        assetMap = assets,
                                        assetColorMap = assetColorMap,
                                        expenseGreen = expenseGreen,
                                        incomeRed = incomeRed,
                                        showCurrency = showCurrency,
                                        unifiedRemarkMode = unifiedRemarkMode,
                                        singleLineRemark = singleLineRemark,
                                        onClick = { bounds ->
                                            val isTransfer = bill.type == 2 || "资产互转" == bill.category
                                            if (isTransfer) {
                                                onBill(bill)
                                            } else {
                                                MiuixRecordEditorActivity.startForEditFromBounds(context, bill.id, bounds)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                Box(
                    Modifier.fillMaxSize()
                        .then(
                            if (yearTransition.stage == YearStage.MONTH) {
                                Modifier.clipToBounds()
                            } else {
                                // 年/月视图缩放时在顶栏底边裁剪，防止月历网格越过标题栏
                                Modifier.drawWithContent {
                                    clipRect(top = -weekHeaderHeightPx.toFloat()) {
                                        this@drawWithContent.drawContent()
                                    }
                                }
                            }
                        )
                        .graphicsLayer {
                            if (yearTransition.stage != YearStage.MONTH) {
                                val progress = yearTransition.motionProgress
                                val zoom = yearTransitionGeometry.zoomScale
                                val scale = (1f + (zoom - 1f) * (1f - progress)) / zoom
                                val monthCenter = yearTransitionGeometry.monthCenter(motion.height)
                                transformOrigin = TransformOrigin.Center
                                scaleX = scale
                                scaleY = scale
                                translationX = (yearTransitionGeometry.tileCenter.x - monthCenter.x) * progress
                                translationY = (yearTransitionGeometry.tileCenter.y - monthCenter.y) * progress
                                alpha = yearTransition.monthAlpha
                            } else if (dayTransition.isActive) {
                                val p = dayTransition.progress
                                alpha = dayTransition.calendarGridAlpha
                                translationY = -with(density) { 18.dp.toPx() } * p
                                val sy = 0.95f + 0.05f * (1f - p)
                                scaleY = sy
                                transformOrigin = TransformOrigin(0.5f, 0f)
                            }
                        }
                        .then(dragModifier)
                ) {
                    CalendarPager(
                        motion, inWeek, selection, today, gridData, filter,
                        dayTransition, onPageDate, onSelectDate
                    )
                }
            }
        ) { measurables, bounds ->
            val footer = footerHeight.roundToPx()
            val headerTopOffset = topBarHeightPx + weekHeaderHeightPx
            val availableCalendarHeight = (bounds.maxHeight - headerTopOffset).coerceAtLeast(0)
            val gridHeight = motion.height.roundToInt().coerceAtMost((availableCalendarHeight - footer).coerceAtLeast(0))
            val baseHeight = (gridHeight + footer).coerceAtMost(availableCalendarHeight)
            val calendarFullBaseHeight = (headerTopOffset + baseHeight).coerceAtMost(bounds.maxHeight)
            val dayP = dayTransition.progress
            val detailHeight = dayDetailHeaderHeightPx.coerceIn(0, bounds.maxHeight)
            // 四态统一单底板高度：拉伸月历 / 普通月历 / 周历 / 单日详情（第四态）全程平滑缩放同一张底板与 22dp 底角
            val unifiedSurfaceHeight = when {
                dayTransition.isActive ->
                    (detailHeight + (calendarFullBaseHeight - detailHeight) * (1f - dayP))
                        .roundToInt()
                        .coerceAtLeast(detailHeight)
                wallpaper && yearTransition.stage != YearStage.MONTH ->
                    (calendarFullBaseHeight + ((bounds.maxHeight - calendarFullBaseHeight) * yearTransition.motionProgress).roundToInt())
                        .coerceAtMost(bounds.maxHeight)
                else -> calendarFullBaseHeight
            }
            val calendarSurface = measurables[0].measure(
                bounds.copy(minHeight = unifiedSurfaceHeight, maxHeight = unifiedSurfaceHeight)
            )
            // Measure the list at its settled size so drag frames only move it.
            val sheetHeight = if (dayTransition.isActive) {
                (bounds.maxHeight - detailHeight).coerceAtLeast(0)
            } else {
                (bounds.maxHeight - headerTopOffset - anchors.week - footer).coerceAtLeast(0)
            }
            val sheet = measurables[1].measure(bounds.copy(minHeight = sheetHeight, maxHeight = sheetHeight))
            val effectiveWeekHeaderOffset = (weekHeaderHeightPx * (1f - dayP)).roundToInt().coerceAtLeast(0)
            val gridTopY = topBarHeightPx + effectiveWeekHeaderOffset
            val clippedGridHeight = if (dayTransition.isActive) {
                (unifiedSurfaceHeight - gridTopY - footer).coerceIn(0, gridHeight)
            } else {
                gridHeight
            }
            val calendarGrid = measurables[2].measure(
                bounds.copy(minHeight = clippedGridHeight, maxHeight = clippedGridHeight)
            )
            layout(bounds.maxWidth, bounds.maxHeight) {
                if (unifiedSurfaceHeight > 0) {
                    calendarSurface.placeRelative(0, 0)
                }
                sheet.placeRelative(0, unifiedSurfaceHeight)
                if (clippedGridHeight > 0 && dayTransition.calendarGridAlpha > 0.005f) {
                    calendarGrid.placeRelative(0, gridTopY)
                }
            }
        }
    }
}

@Composable
private fun CreditBillingReminderCard(
    repayAccounts: List<AssetAccount>,
    billAccounts: List<AssetAccount>,
    background: Color,
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val colors = MiuixTheme.colorScheme
    RecordSummaryCard(background) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            repayAccounts.forEach { acc ->
                val accent = Color(CreditCardBillingHelper.resolveHighlightColorInt(acc))
                val sym = acc.currencySymbol?.takeIf { it.isNotEmpty() } ?: "¥"
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(8.dp).background(accent, CircleShape))
                            Text(
                                "${acc.name} · 还款日",
                                color = colors.onSurface,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                        Text(
                            if (acc.amount > 0.005) {
                                if (isMasked) "当前待还 ${com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT}"
                                else "当前待还 $sym${String.format(Locale.US, "%.2f", acc.amount)}"
                            } else "当前已结清",
                            color = colors.onSurfaceVariantSummary,
                            fontSize = 12.5.sp
                        )
                    }
                    if (acc.amount > 0.005) {
                        Text(
                            text = "一键还款",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(accent.copy(alpha = 0.14f))
                                .clickable {
                                    HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                    MiuixAssetTransferActivity.startForRepayment(
                                        context,
                                        acc.id,
                                        acc.amount,
                                        "${acc.name} 还款"
                                    )
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
            billAccounts.forEach { acc ->
                val accent = Color(CreditCardBillingHelper.resolveBillingHighlightColorInt(acc))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(8.dp).background(accent, CircleShape))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${acc.name} · 账单日",
                            color = colors.onSurface,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            CreditCardBillingHelper.formatRuleShortText(acc),
                            color = colors.onSurfaceVariantSummary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyBudgetCard(
    date: LocalDate,
    today: LocalDate,
    budget: RecordDayBudget?,
    loaded: Boolean,
    background: Color,
) {
    val colors = MiuixTheme.colorScheme
    val title = if (date == today) "今日预算" else "${date.monthValue}月${date.dayOfMonth}日预算"
    RecordSummaryCard(background) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(title, color = colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (budget == null) {
                Text(
                    if (loaded) "当月暂无可用预算" else "正在加载",
                    color = colors.onSurfaceVariantSummary,
                    fontSize = 13.sp
                )
            } else {
                val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                val statusColor = if (budget.exceeded) FinanceColors.incomeRed else FinanceColors.expenseGreen
                val amounts = if (isMasked) {
                    "已用 **** / 日预算 ****"
                } else {
                    String.format(Locale.getDefault(), "已用 %.2f / 日预算 %.2f", budget.spent, budget.limit)
                }
                Text(amounts, color = colors.onSurfaceVariantSummary, fontSize = 13.sp)
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    progress = budget.progress,
                    height = 5.dp,
                    colors = ProgressIndicatorDefaults.progressIndicatorColors(foregroundColor = statusColor)
                )
                val status = if (budget.exceeded) "已超支" else "剩余"
                Text(
                    if (isMasked) "$status ****" else String.format(Locale.getDefault(), "%s %.2f", status, abs(budget.limit - budget.spent)),
                    color = statusColor,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun LunarDateCard(date: LocalDate, background: Color) {
    val lunar = remember(date) {
        runCatching { Solar.fromYmd(date.year, date.monthValue, date.dayOfMonth).lunar }.getOrNull()
    } ?: return
    val colors = MiuixTheme.colorScheme
    RecordSummaryCard(background) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "${lunar.monthInChinese}月${lunar.dayInChinese}",
                color = colors.primary,
                fontSize = 21.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "${lunar.yearInGanZhi}年 ${lunar.monthInGanZhi}月 ${lunar.dayInGanZhi}日",
                color = colors.onSurfaceVariantSummary,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun MonthlySummary(
    monthlyTotals: RecordCalendarTotals,
    dailyTotals: RecordCalendarTotals,
    dayProgress: Float,
    filter: Int,
    hideOvertime: Boolean,
    onFilter: (Int) -> Unit,
    background: Color,
) {
    val colors = MiuixTheme.colorScheme
    val density = LocalDensity.current
    // 与资产模块 @drawable/ripple_stat_item (#331677FF) 保持完全一致的水波纹色值
    val pressColor = Color(0x331677FF)
    val pressIndication = remember(pressColor) { RecordSummaryIndication(pressColor) }
    val displaysHours = filter == 4
    val labels = if (hideOvertime) listOf("收入", "支出", "结余") else listOf("收入", "支出", "结余", "加班")
    val filters = if (hideOvertime) listOf(1, 2, 0) else listOf(1, 2, 0, 3)

    fun buildValues(totals: RecordCalendarTotals): List<String> = buildList {
        add(formatSummary(totals.income))
        add(formatSummary(-totals.expense, forceMinus = true))
        add(formatSummary(totals.balance))
        if (!hideOvertime) {
            add(if (displaysHours) String.format(Locale.US, "%.1fh", totals.overtimeHours) else formatSummary(totals.overtimePay))
        }
    }

    val monthlyValues = buildValues(monthlyTotals)
    val dailyValues = buildValues(dailyTotals)
    val valueColors = buildList {
        add(FinanceColors.incomeRed)
        add(FinanceColors.expenseGreen)
        add(colors.primary)
        if (!hideOvertime) {
            add(FinanceColors.warning)
        }
    }

    // 纵向柔和交叉淡入淡出：告别逐帧随机小数跳动，保持标签静止、金额干净利落切换
    val p = dayProgress.coerceIn(0f, 1f)
    val outT = ((p - 0.04f) / 0.42f).coerceIn(0f, 1f).let { t -> t * t * (3f - 2f * t) }
    val inT = ((p - 0.34f) / 0.46f).coerceIn(0f, 1f).let { t -> t * t * (3f - 2f * t) }
    val monthlyAlpha = 1f - outT
    val dailyAlpha = inT
    val travelPx = with(density) { 6.dp.toPx() }
    val tnumStyle = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")

    RecordSummaryCard(background) {
        Row(
            Modifier.fillMaxWidth().padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            labels.indices.forEach { index ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(13.dp))
                        .clickable(
                            interactionSource = null,
                            indication = pressIndication,
                            role = Role.Button,
                            onClick = { onFilter(filters[index]) }
                        )
                        .padding(horizontal = 3.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(labels[index], color = colors.onSurfaceVariantSummary, fontSize = 12.sp)
                    Box(contentAlignment = Alignment.Center) {
                        if (monthlyAlpha > 0.005f) {
                            Text(
                                monthlyValues[index],
                                color = valueColors[index],
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = tnumStyle,
                                modifier = Modifier.graphicsLayer {
                                    alpha = monthlyAlpha
                                    translationY = -travelPx * outT
                                    val s = 1f - 0.06f * outT
                                    scaleX = s
                                    scaleY = s
                                }
                            )
                        }
                        if (dailyAlpha > 0.005f) {
                            Text(
                                dailyValues[index],
                                color = valueColors[index],
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = tnumStyle,
                                modifier = Modifier.graphicsLayer {
                                    alpha = dailyAlpha
                                    translationY = travelPx * (1f - inT)
                                    val s = 0.94f + 0.06f * inT
                                    scaleX = s
                                    scaleY = s
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordSummaryCard(background: Color, content: @Composable () -> Unit) {
    val wallpaper = LocalRecordWallpaper.current
    Box(
        Modifier.fillMaxWidth()
            .padding(start = 16.dp, top = calendarSectionSpacing, end = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (!wallpaper) background else Color.Transparent)
    ) {
        if (wallpaper) RecordWallpaperBackdrop(Modifier.matchParentSize(), 16f)
        content()
    }
}

private fun formatSummary(amount: Double, forceMinus: Boolean = false): String {
    if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) {
        return com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
    }
    val prefix = if (forceMinus || amount < 0) "-" else "+"
    val result = prefix + String.format(Locale.US, "%.2f", abs(amount))
    return if (result.length > 8) result.substringBefore('.') else result
}
