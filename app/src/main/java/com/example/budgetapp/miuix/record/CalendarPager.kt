package com.example.budgetapp.miuix.record

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.RenewalItem
import com.example.budgetapp.miuix.FinanceColors
import com.example.budgetapp.ui.CalendarMonthPagerAdapter
import com.example.budgetapp.util.CreditCardBillingHelper
import com.example.budgetapp.util.HapticUtils
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val referenceStart = LocalDate.of(2000, 1, 3)
private val referenceMonth = YearMonth.from(referenceStart)
private const val referencePage = 12_000
private const val pageCount = 24_001
internal val recordCalendarMonths = referenceMonth.minusMonths(referencePage.toLong())..
    referenceMonth.plusMonths((pageCount - 1 - referencePage).toLong())

internal data class CalendarDateSelection(val date: LocalDate, val animateOutline: Boolean = false)

internal fun weekStart(date: LocalDate): LocalDate = date.minusDays(date.dayOfWeek.value.toLong() - 1)

internal fun monthGridStart(month: YearMonth): LocalDate = weekStart(month.atDay(1))

internal fun monthRows(month: YearMonth): Int =
    (month.atDay(1).dayOfWeek.value - 1 + month.lengthOfMonth() + 6) / 7

internal fun calendarRowSpacing(gridHeight: Float, rows: Int): Float = gridHeight / rows

internal fun foldedCalendarRowTop(
    row: Int,
    selectedRow: Int,
    monthSpacing: Float,
    weekHeight: Float,
    progress: Float,
): Float {
    // Both row groups share the fold progress, with a slightly quicker lift above the selected week.
    val easedAmount = progress * (1f - progress)
    val upperProgress = progress + 0.28f * easedAmount
    val lowerProgress = progress + 0.10f * easedAmount
    val spacingProgress = if (row < selectedRow) upperProgress else lowerProgress
    val spacing = monthSpacing + (weekHeight - monthSpacing) * spacingProgress
    val selectedTop = selectedRow * monthSpacing * (1f - upperProgress)
    return selectedTop + (row - selectedRow) * spacing
}

private fun calendarPage(date: LocalDate, weekly: Boolean): Int {
    val delta = if (weekly) ChronoUnit.WEEKS.between(referenceStart, weekStart(date))
    else ChronoUnit.MONTHS.between(referenceMonth, YearMonth.from(date))
    return (referencePage + delta).toInt().coerceIn(0, pageCount - 1)
}

@Composable
internal fun CalendarWeekHeader() {
    val textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
            Box(
                Modifier.weight(1f).heightIn(min = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = textColor, fontSize = 12.sp)
            }
        }
    }
}

@Immutable
internal data class CalendarGridData(
    val summaries: Map<LocalDate, RecordCalendarTotals>,
    val dailyBudgets: Map<LocalDate, RecordDayBudget>,
    val lunar: Map<LocalDate, String>,
    val renewalItems: List<RenewalItem>,
    val creditAccounts: List<AssetAccount> = emptyList(),
)

@Composable
internal fun CalendarPager(
    motion: CalendarMotion,
    weekly: Boolean,
    selection: CalendarDateSelection,
    today: LocalDate,
    data: CalendarGridData,
    filter: Int,
    dayTransition: RecordDayDetailTransition,
    onPageDate: (LocalDate) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        // Keep both pagers prepared so crossing the week anchor never creates an empty grid.
        CalendarPages(
            motion, false, !weekly, selection, today, data, filter, dayTransition, onPageDate, onSelectDate
        )
        CalendarPages(
            motion, true, weekly, selection, today, data, filter, dayTransition, onPageDate, onSelectDate
        )
    }
}

@Composable
private fun CalendarPages(
    motion: CalendarMotion,
    weekly: Boolean,
    visible: Boolean,
    selection: CalendarDateSelection,
    today: LocalDate,
    data: CalendarGridData,
    filter: Int,
    dayTransition: RecordDayDetailTransition,
    onPageDate: (LocalDate) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
) {
    val selectedDate = selection.date
    val index = calendarPage(selectedDate, weekly)
    val state = rememberPagerState(initialPage = index, pageCount = { pageCount })
    val animateOutline = visible && selection.animateOutline &&
        !state.isScrollInProgress && state.settledPage == index
    val activeDate by rememberUpdatedState(selectedDate)
    val selectPage by rememberUpdatedState(onPageDate)
    val isVisible by rememberUpdatedState(visible)
    LaunchedEffect(index, state) {
        if (state.settledPage != index) state.scrollToPage(index)
    }
    LaunchedEffect(state) {
        snapshotFlow { state.settledPage }.collect { page ->
            val date = activeDate
            if (!isVisible || page == calendarPage(date, weekly)) return@collect
            val offset = (page - referencePage).toLong()
            if (weekly) {
                selectPage(referenceStart.plusWeeks(offset).plusDays(date.dayOfWeek.value.toLong() - 1))
            } else {
                val month = referenceMonth.plusMonths(offset)
                selectPage(month.atDay(date.dayOfMonth.coerceAtMost(month.lengthOfMonth())))
            }
        }
    }
    HorizontalPager(
        state = state,
        userScrollEnabled = visible,
        beyondViewportPageCount = 1,
        modifier = Modifier.fillMaxSize()
            .zIndex(if (visible) 1f else 0f)
            .drawWithContent { if (visible) drawContent() }
            .then(if (visible) Modifier else Modifier.clearAndSetSemantics {}),
    ) { page ->
        val offset = (page - referencePage).toLong()
        val first = if (weekly) referenceStart.plusWeeks(offset) else monthGridStart(referenceMonth.plusMonths(offset))
        val month = if (weekly) YearMonth.from(first.plusDays(selectedDate.dayOfWeek.value.toLong() - 1))
        else referenceMonth.plusMonths(offset)
        val rows = if (weekly) 1 else monthRows(month)
        CalendarGrid(
            motion, first, month, rows, visible, selectedDate, today, data, filter,
            animateOutline, dayTransition, onSelectDate
        )
    }
}

@Composable
private fun CalendarGrid(
    motion: CalendarMotion,
    first: LocalDate,
    month: YearMonth,
    rows: Int,
    visible: Boolean,
    selectedDate: LocalDate,
    today: LocalDate,
    data: CalendarGridData,
    filter: Int,
    animateOutline: Boolean,
    dayTransition: RecordDayDetailTransition,
    onSelectDate: (LocalDate) -> Unit,
) {
    val dates = remember(first, rows) { List(rows * 7) { first.plusDays(it.toLong()) } }
    val renewalItems = data.renewalItems
    val renewals = remember(dates, renewalItems) {
        if (renewalItems.isEmpty()) emptySet()
        else dates.filterTo(hashSetOf()) { date ->
            renewalItems.any { CalendarMonthPagerAdapter.isRenewalDate(it, date) }
        }
    }
    val creditAccounts = data.creditAccounts
    val repaymentMap = remember(month, creditAccounts) {
        CreditCardBillingHelper.getRepaymentMapForMonth(month.year, month.monthValue, creditAccounts)
    }
    val billingMap = remember(month, creditAccounts) {
        CreditCardBillingHelper.getBillingMapForMonth(month.year, month.monthValue, creditAccounts)
    }
    val selectedRow = (dates.indexOf(selectedDate).coerceAtLeast(0)) / 7
    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            repeat(rows) { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    repeat(7) { column ->
                        val date = dates[row * 7 + column]
                        val selected = date == selectedDate
                        val isToday = date == today
                        val inMonth = YearMonth.from(date) == month
                        val repayAccs = if (inMonth) repaymentMap[date.dayOfMonth] else null
                        val billAccs = if (inMonth) billingMap[date.dayOfMonth] else null
                        val repayColor = repayAccs?.firstOrNull()?.let {
                            Color(CreditCardBillingHelper.resolveHighlightColorInt(it))
                        }
                        val billColor = billAccs?.firstOrNull()?.let {
                            Color(CreditCardBillingHelper.resolveBillingHighlightColorInt(it))
                        }
                        CalendarDay(
                            Modifier.weight(1f), date, month, selected, isToday, date.isBefore(today),
                            data.summaries[date], data.dailyBudgets[date],
                            filter, data.lunar[date].orEmpty(), date in renewals,
                            repayColor, billColor, visible,
                            selected && !isToday && animateOutline, dayTransition, onSelectDate
                        )
                    }
                }
            }
        }
    ) { measurables, bounds ->
        val weekHeight = motion.anchors.week.toFloat()
        val monthSpacing = if (rows == 1) weekHeight else calendarRowSpacing(motion.anchors.month.toFloat(), rows)
        val cellHeight = motion.anchors.week
        val cellConstraints = bounds.copy(minHeight = cellHeight, maxHeight = cellHeight)
        val cells = measurables.map { it.measure(cellConstraints) }
        layout(bounds.maxWidth, bounds.maxHeight) {
            cells.forEachIndexed { index, row ->
                val top = when {
                    rows == 1 -> 0f
                    motion.height > motion.anchors.month -> index * calendarRowSpacing(motion.height, rows)
                    else -> foldedCalendarRowTop(index, selectedRow, monthSpacing, weekHeight, motion.fold)
                }
                row.placeRelative(0, top.roundToInt())
            }
        }
    }
}

private val dayCellCorner = 11.dp
private val dayCellShape = RoundedCornerShape(dayCellCorner)
private val dayNumbers = Array(32) { it.toString() }

@Composable
private fun rememberSelectionOutlineProgress(selected: Boolean, isToday: Boolean, animateSelection: Boolean): Float {
    if (!selected || isToday) return 0f
    val anim = remember { Animatable(if (animateSelection) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (anim.value < 1f) {
            anim.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
        }
    }
    return anim.value
}

@Composable
private fun CalendarDay(
    modifier: Modifier,
    date: LocalDate,
    month: YearMonth,
    selected: Boolean,
    isToday: Boolean,
    isBeforeToday: Boolean,
    summary: RecordCalendarTotals?,
    dailyBudget: RecordDayBudget?,
    filter: Int,
    lunar: String,
    renewal: Boolean,
    repayHighlightColor: Color?,
    billHighlightColor: Color?,
    visible: Boolean,
    animateSelection: Boolean,
    dayTransition: RecordDayDetailTransition,
    onSelectDate: (LocalDate) -> Unit,
) {
    val hostView = LocalView.current
    val colors = MiuixTheme.colorScheme
    val accent = colors.primary
    val onAccent = colors.onPrimary
    val current = YearMonth.from(date) == month
    val creditHighlight = if (current) (repayHighlightColor ?: billHighlightColor) else null
    val budget = dailyBudget?.takeIf { current && isBeforeToday }
    val budgetColor = when (budget?.exceeded) {
        true -> FinanceColors.incomeRed.copy(alpha = 0.22f)
        false -> FinanceColors.expenseGreen.copy(alpha = 0.22f)
        null -> Color.Transparent
    }
    val amount = when (filter) {
        1 -> summary?.income
        2 -> summary?.expense?.unaryMinus()
        3 -> summary?.overtimePay
        4 -> summary?.overtimeHours
        else -> summary?.balance
    } ?: 0.0
    val showAmount = abs(amount) > 0.001
    val creditTagText = when {
        !current -> ""
        repayHighlightColor != null && billHighlightColor != null -> "账/还"
        repayHighlightColor != null -> "还款"
        billHighlightColor != null -> "账单"
        else -> ""
    }
    val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
    val secondary = when {
        !showAmount && creditTagText.isNotEmpty() -> creditTagText
        !showAmount -> lunar
        filter == 4 -> String.format(Locale.US, "%.1fh", amount)
        isMasked -> com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
        else -> String.format(Locale.US, "%.2f", amount).let { if (it.length <= 6) it else it.substringBefore('.') }
    }
    val primaryColor = when {
        isToday -> onAccent
        current && date.dayOfWeek.value >= 6 -> accent
        current -> colors.onSurface
        else -> colors.onSurface.copy(alpha = 0.35f)
    }
    val secondaryColor = when {
        isToday -> onAccent
        !current -> colors.onSurface.copy(alpha = 0.32f)
        !showAmount && creditHighlight != null -> creditHighlight
        !showAmount -> colors.onSurfaceVariantSummary
        filter == 3 -> FinanceColors.warning
        filter == 4 -> accent
        amount > 0 -> FinanceColors.incomeRed
        else -> FinanceColors.expenseGreen
    }
    val outlineProgress = rememberSelectionOutlineProgress(selected, isToday, animateSelection)
    val dayNumberText = dayNumbers.getOrElse(date.dayOfMonth) { date.dayOfMonth.toString() }
    Box(
        modifier.fillMaxSize().padding(horizontal = 3.dp, vertical = 3.dp)
            .clip(dayCellShape)
            .then(
                when {
                    isToday -> Modifier.background(accent.copy(alpha = if (current) 1f else 0.56f))
                    creditHighlight != null && !selected -> Modifier.background(creditHighlight.copy(alpha = 0.16f))
                    budget == null && renewal && !selected -> Modifier.background(accent.copy(alpha = 0.12f))
                    else -> Modifier
                }
            )
            .drawWithContent {
                val progress = outlineProgress
                val selectionScale = 0.88f + 0.12f * progress
                val cellScale = if (budget != null && !selected) 1f else selectionScale
                val cornerRadiusPx = dayCellCorner.toPx()
                if (budget != null && creditHighlight == null) {
                    scale(cellScale) {
                        drawRoundRect(color = budgetColor, cornerRadius = CornerRadius(cornerRadiusPx))
                    }
                }
                drawContent()
                if (progress <= 0f) return@drawWithContent
                val strokeWidth = 1.5.dp.toPx()
                val inset = strokeWidth / 2f
                if (size.minDimension > strokeWidth) {
                    scale(cellScale) {
                        drawRoundRect(
                            color = accent,
                            topLeft = Offset(inset, inset),
                            size = Size(size.width - strokeWidth, size.height - strokeWidth),
                            cornerRadius = CornerRadius(cornerRadiusPx - inset),
                            alpha = progress,
                            style = Stroke(strokeWidth)
                        )
                    }
                }
            }
            .semantics {
                contentDescription = "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
                if (budget != null) stateDescription = if (budget.exceeded) "预算已超支" else "预算未超支"
            }
            .selectable(
                selected = selected,
                enabled = visible,
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClick = {
                    HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
                    onSelectDate(date)
                }
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        if (creditHighlight != null) {
            Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(5.dp).background(creditHighlight, CircleShape))
        } else if (renewal && budget != null) {
            Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(4.dp).background(accent, CircleShape))
        }
        Column(
            Modifier.padding(top = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            val hideFlyingDay = visible && dayTransition.isActive &&
                date == dayTransition.targetDate && !dayTransition.showSettledDayText
            Text(
                dayNumberText,
                modifier = Modifier
                    .onGloballyPositioned { coords ->
                        if (visible && selected && !dayTransition.isActive) {
                            val rect = coords.boundsInWindow()
                            if (rect.width > 0f && rect.height > 0f) {
                                dayTransition.dayStartPosInWindow = rect.topLeft
                                dayTransition.dayStartSizePx = rect.size
                                dayTransition.dayStartColor = primaryColor
                            }
                        }
                    }
                    .then(
                        if (hideFlyingDay) Modifier.graphicsLayer { alpha = 0f } else Modifier
                    ),
                color = primaryColor,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp
            )
            if (secondary.isNotEmpty()) {
                Text(
                    secondary, color = secondaryColor, fontSize = 11.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
