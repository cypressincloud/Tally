package com.example.budgetapp.miuix.record

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.R
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.BudgetMiuixTheme
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_SIZE_SP
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_WEIGHT
import com.example.budgetapp.miuix.MiuixDatePickerHelper
import com.example.budgetapp.miuix.MiuixModuleContentTopSpacing
import com.example.budgetapp.miuix.MiuixModuleTopBarContentOffset
import com.example.budgetapp.miuix.MiuixModuleTopBarHeight
import com.example.budgetapp.miuix.MiuixModuleTitleStartPadding
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarActionSpacing
import com.example.budgetapp.miuix.MiuixTopBarCircleButton
import com.example.budgetapp.miuix.MiuixWallpaperGlass
import com.example.budgetapp.miuix.isMiuixDarkTheme
import com.example.budgetapp.miuix.usesMiuixMonet
import com.example.budgetapp.ui.SettingsActivity
import com.example.budgetapp.ui.CalendarMonthPagerAdapter
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.MonthlyBudget
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.function.BooleanSupplier
import java.util.function.Consumer

internal fun relativeCalendarDateLabel(today: LocalDate, date: LocalDate): String? {
    val days = ChronoUnit.DAYS.between(today, date)
    return when {
        days > 0 -> "${days}天后"
        days < 0 -> "${-days}天前"
        else -> null
    }
}

class MiuixRecordPage(
    private val activity: Activity,
    private val viewModel: FinanceViewModel,
    savedState: Bundle?,
    private val openYear: Consumer<YearMonth>,
    private val quickRecord: Consumer<View>,
    private val quickAi: BooleanSupplier,
    private val dayDetails: Consumer<LocalDate>,
    private val openBill: Consumer<Transaction>,
    private val billActions: Consumer<Transaction>,
) {
    private val prefs = activity.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    private val assistantConfig = AssistantConfig(activity)
    private var today by mutableStateOf(LocalDate.now())
    private var dateSelection by mutableStateOf(CalendarDateSelection(
        savedState?.takeIf { it.containsKey("miuix_record_date") }
            ?.let { LocalDate.ofEpochDay(it.getLong("miuix_record_date")) } ?: today
    ))
    private val selectedDate get() = dateSelection.date
    private var mode by mutableStateOf(
        CalendarMode.entries.getOrNull(savedState?.getInt("miuix_record_mode", -1) ?: -1)
            ?: CalendarMode.MONTH
    )
    private var filter by mutableIntStateOf(savedState?.getInt("miuix_record_filter", defaultFilter()) ?: defaultFilter())
    private var showSettings by mutableStateOf(!prefs.getBoolean("minimalist_mode", false))
    private var renewalItems by mutableStateOf(assistantConfig.renewalList.toList())
    private var budgetRevision by mutableIntStateOf(0)

    val view = LinearLayout(activity).apply {
        id = R.id.miuix_record_page
        orientation = LinearLayout.VERTICAL
        // The tab animator keeps this header fixed while the calendar content translates.
        addView(ComposeView(activity).apply {
            id = R.id.layout_top_bar
            consumeWindowInsets = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { BudgetMiuixTheme { RecordTopBar() } }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(ComposeView(activity).apply {
            id = R.id.miuix_record_content
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { BudgetMiuixTheme { RecordContent() } }
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }

    fun selectMonth(month: YearMonth) {
        dateSelection = CalendarDateSelection(month.atDay(selectedDate.dayOfMonth.coerceAtMost(month.lengthOfMonth())))
    }

    private fun openDatePicker() {
        val date = selectedDate
        MiuixDatePickerHelper.showDatePicker(activity, date.year, date.monthValue, date.dayOfMonth) { year, month, day ->
            dateSelection = CalendarDateSelection(LocalDate.of(year, month, day))
        }
    }

    fun save(state: Bundle) {
        state.putLong("miuix_record_date", selectedDate.toEpochDay())
        state.putInt("miuix_record_mode", mode.ordinal)
        state.putInt("miuix_record_filter", filter)
    }

    fun refresh() {
        today = LocalDate.now()
        showSettings = !prefs.getBoolean("minimalist_mode", false)
        renewalItems = assistantConfig.renewalList.toList()
        budgetRevision++
    }

    private fun defaultFilter(): Int {
        val mode = prefs.getInt("default_record_mode", 0)
        return if (mode in 3..4) prefs.getInt("overtime_display_mode", 3) else mode
    }

    private fun changeFilter(value: Int) {
        if (value != 3) {
            filter = value
            return
        }
        val next = when (filter) {
            3 -> 4
            4 -> 3
            else -> prefs.getInt("overtime_display_mode", 3)
        }
        if (filter in 3..4) prefs.edit().putInt("overtime_display_mode", next).apply()
        filter = next
    }

    @Composable
    private fun RecordTopBar() {
        val month = YearMonth.from(selectedDate)
        val title = if (month.year == today.year) "${month.monthValue}月" else "${month.year}/${month.monthValue}"
        val relativeDate = relativeCalendarDateLabel(today, selectedDate)
        val modeSetting = ThemeConfig.getMiuixColorMode(activity)
        val dark = isMiuixDarkTheme(modeSetting)
        val wallpaper = ThemeConfig.isMiuixCustomBgActive(activity)
        val colors = MiuixTheme.colorScheme
        val titleBackground = if (usesMiuixMonet(modeSetting)) colors.surface else if (dark) Color.Black else Color.White
        Box(
            Modifier.fillMaxWidth()
                .background(if (wallpaper) Color.Transparent else titleBackground)
        ) {
            if (wallpaper) RecordWallpaperBackdrop(Modifier.matchParentSize())
            Row(
                Modifier.fillMaxWidth()
                    .statusBarsPadding()
                    .height(MiuixModuleTopBarHeight)
                    .offset(y = MiuixModuleTopBarContentOffset)
                    .padding(start = MiuixModuleTitleStartPadding, end = MiuixTopBarActionEdgePadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MiuixTopBarActionSpacing)
            ) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        title,
                        modifier = Modifier.alignByBaseline().clickable(
                            interactionSource = null,
                            indication = null,
                            onClickLabel = "打开年视图",
                            onClick = { openYear.accept(month) }
                        ),
                        color = colors.onSurface,
                        fontSize = (MIUIX_MODULE_TITLE_SIZE_SP + 2).sp,
                        fontWeight = FontWeight(MIUIX_MODULE_TITLE_WEIGHT),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (relativeDate != null) {
                        Text(
                            relativeDate,
                            modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                            color = colors.onSurface,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                MiuixTopBarCircleButton(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_miuix_jump_previous),
                    contentDescription = "跳转到日期",
                    onClick = ::openDatePicker
                )
                MiuixTopBarCircleButton(
                    imageVector = MiuixIcons.Regular.Edit,
                    contentDescription = "记一笔",
                    onClick = { quickRecord.accept(view) },
                    onLongClickLabel = "AI 记账",
                    onLongClick = { quickAi.asBoolean }
                )
                if (showSettings) {
                    MiuixTopBarCircleButton(
                        imageVector = MiuixIcons.Regular.More,
                        contentDescription = "设置",
                        onClick = { activity.startActivity(Intent(activity, SettingsActivity::class.java)) }
                    )
                }
            }
        }
    }

    @Composable
    private fun RecordContent() {
        val month = YearMonth.from(selectedDate)
        val zone = ZoneId.systemDefault()
        // Preload the visible grids of the neighboring months for horizontal paging.
        val firstDay = monthGridStart(month.minusMonths(1))
        val endDay = monthGridStart(month.plusMonths(1)).plusWeeks(monthRows(month.plusMonths(1)).toLong())
        val source = remember(firstDay, endDay, zone) {
            viewModel.observeTransactionsInRange(
                firstDay.atStartOfDay(zone).toInstant().toEpochMilli(),
                endDay.atStartOfDay(zone).toInstant().toEpochMilli() - 1
            )
        }
        val transactions = key(source) { source.observeAsState().value }
        val loadedLedger by produceState<Pair<ClosedRange<LocalDate>, RecordCalendarLedger>?>(
            null, transactions, firstDay, endDay, zone
        ) {
            if (transactions != null) {
                value = (firstDay..endDay.minusDays(1)) to withContext(Dispatchers.Default) {
                    RecordCalendarLedger.from(transactions, zone)
                }
            }
        }
        val ledger = loadedLedger?.second ?: RecordCalendarLedger.Empty
        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key == "is_budget_enabled" || key == "is_detailed_budget_enabled" ||
                    key == "monthly_budget" || key.startsWith("budget_")
                ) budgetRevision++
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        val budgetEnabled = remember(budgetRevision) { prefs.getBoolean("is_budget_enabled", false) }
        val showBudgetDates = remember(budgetRevision) {
            budgetEnabled && prefs.getBoolean(MonthlyBudget.KEY_RECORD_DATE_BACKGROUND, true)
        }
        val showBudgetCard = remember(budgetRevision) {
            budgetEnabled && prefs.getBoolean(MonthlyBudget.KEY_RECORD_CARD, true)
        }
        val monthlyBudgets = remember(firstDay, endDay, budgetRevision) {
            if (!showBudgetDates && !showBudgetCard) emptyMap() else {
                val lastMonth = YearMonth.from(endDay.minusDays(1))
                generateSequence(YearMonth.from(firstDay)) { it.plusMonths(1) }
                    .takeWhile { it <= lastMonth }
                    .associateWith { MonthlyBudget.resolve(activity, it) }
            }
        }
        val dailyBudgets = remember(loadedLedger, monthlyBudgets) {
            if (monthlyBudgets.isEmpty()) emptyMap() else loadedLedger?.let { (dates, data) ->
                buildMap {
                    generateSequence(dates.start) { it.plusDays(1) }.takeWhile { it <= dates.endInclusive }
                        .forEach { date ->
                            recordDayBudget(date, monthlyBudgets, data.dailyTotals[date])?.let { put(date, it) }
                        }
                }
            }.orEmpty()
        }
        val lunar by produceState(emptyMap<LocalDate, String>(), firstDay, endDay) {
            value = withContext(Dispatchers.Default) {
                generateSequence(firstDay) { it.plusDays(1) }
                    .takeWhile { it < endDay }
                    .associateWith(CalendarMonthPagerAdapter::getLunarText)
            }
        }
        val assets by viewModel.allAssets.observeAsState(emptyList())
        val assetsById = remember(assets) { assets.orEmpty().associateBy { it.id } }
        val dayBills = ledger.billsByDay[selectedDate].orEmpty()
        val density = LocalDensity.current
        val nav = activity.findViewById<View>(R.id.miuix_floating_nav)
        var navHeight by remember(nav) { mutableIntStateOf(nav?.height ?: 0) }
        DisposableEffect(nav) {
            val listener = View.OnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
                navHeight = bottom - top
            }
            nav?.addOnLayoutChangeListener(listener)
            onDispose { nav?.removeOnLayoutChangeListener(listener) }
        }
        val navInset = WindowInsets.navigationBars.getBottom(density)
        val bottomClearance = with(density) {
            if (navHeight > 0) navHeight.toDp() + 8.dp else navInset.toDp() + 90.dp
        }
        val modeSetting = ThemeConfig.getMiuixColorMode(activity)
        val dark = isMiuixDarkTheme(modeSetting)
        val wallpaper = ThemeConfig.isMiuixCustomBgActive(activity)
        if (wallpaper) {
            val host = LocalView.current
            DisposableEffect(host) {
                val observer = host.viewTreeObserver
                val listener = ViewTreeObserver.OnPreDrawListener {
                    // The calendar moves the bill sheet by placement, without a native scroll event.
                    if (host.isShown) MiuixWallpaperGlass.invalidateMovedGlassChildren(host)
                    true
                }
                observer.addOnPreDrawListener(listener)
                onDispose {
                    if (observer.isAlive) observer.removeOnPreDrawListener(listener)
                }
            }
        }
        val colors = MiuixTheme.colorScheme
        val monet = usesMiuixMonet(modeSetting)
        val calendarBackground = if (monet) colors.surface else if (dark) Color.Black else Color.White
        val summaryBackground = if (monet || dark) colors.surfaceContainer else Color.White
        val drawerBackground = when {
            wallpaper -> Color.Transparent
            dark -> Color.Black
            else -> colors.surface
        }
        CompositionLocalProvider(LocalRecordWallpaper provides wallpaper) {
            Column(Modifier.fillMaxSize().background(drawerBackground)) {
                Box(Modifier.fillMaxWidth().background(if (!wallpaper) calendarBackground else Color.Transparent)) {
                    if (wallpaper) RecordWallpaperBackdrop(Modifier.matchParentSize())
                    Box(Modifier.padding(top = MiuixModuleContentTopSpacing)) { CalendarWeekHeader() }
                }
                ThreeStateCalendar(
                    modifier = Modifier.weight(1f),
                    selection = dateSelection,
                    today = today,
                    mode = mode,
                    onMode = { mode = it },
                    onPageDate = { dateSelection = CalendarDateSelection(it) },
                    onSelectDate = { date ->
                        if (date != selectedDate) {
                            dateSelection = CalendarDateSelection(date, animateOutline = date != today)
                        } else if (date != today) {
                            dayDetails.accept(date)
                        }
                    },
                    summaries = ledger.dailyTotals,
                    dailyBudgets = dailyBudgets,
                    showBudgetDates = showBudgetDates,
                    showBudgetCard = showBudgetCard,
                    budgetLoaded = loadedLedger?.first?.contains(selectedDate) == true,
                    lunar = lunar,
                    monthly = ledger.monthlyTotals[month] ?: RecordCalendarTotals(),
                    filter = filter,
                    onFilter = ::changeFilter,
                    renewalItems = renewalItems,
                    bills = dayBills,
                    assets = assetsById,
                    bottomClearance = bottomClearance,
                    calendarBackground = calendarBackground,
                    drawerBackground = drawerBackground,
                    summaryBackground = summaryBackground,
                    openBill = { openBill.accept(it) },
                    billActions = { billActions.accept(it) }
                )
            }
        }
    }
}
