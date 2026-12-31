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
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.example.budgetapp.R
import com.example.budgetapp.aa.AaQuickRecordHelper
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.BudgetMiuixTheme
import com.example.budgetapp.miuix.CardSourceBounds
import com.example.budgetapp.miuix.LocalMiuixGlassRefreshTick
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_SIZE_SP
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_WEIGHT
import com.example.budgetapp.miuix.MiuixAaLedgerActivity
import com.example.budgetapp.miuix.MiuixDatePickerHelper
import com.example.budgetapp.miuix.MiuixModuleContentTopSpacing
import com.example.budgetapp.miuix.MiuixModuleTopBarContentOffset
import com.example.budgetapp.miuix.MiuixModuleTitleOpticalOffsetY
import com.example.budgetapp.miuix.MiuixModuleTopBarHeight
import com.example.budgetapp.miuix.MiuixModuleTitleStartPadding
import com.example.budgetapp.miuix.MiuixRecordEditorActivity
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarActionSpacing
import com.example.budgetapp.miuix.MiuixTopBarCircleButton
import com.example.budgetapp.miuix.MiuixWallpaperGlass
import com.example.budgetapp.miuix.TextButton
import com.example.budgetapp.miuix.TextField
import com.example.budgetapp.miuix.WindowDialog
import com.example.budgetapp.miuix.isMiuixDarkTheme
import com.example.budgetapp.miuix.miuixOvertimeIcon
import com.example.budgetapp.miuix.usesMiuixMonet
import com.example.budgetapp.ui.SettingsActivity
import com.example.budgetapp.ui.CalendarMonthPagerAdapter
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.PrivacyMaskManager.privacyMaskDoubleTap
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.MonthlyBudget
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.ChevronBackward
import top.yukonga.miuix.kmp.icon.extended.Community
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Calendar
import java.util.Locale
import java.util.function.BooleanSupplier
import java.util.function.Consumer
import kotlin.math.roundToInt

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
    private val yearTransition = RecordYearTransition(
        YearMonth.from(selectedDate),
        savedState?.takeIf { it.containsKey("miuix_record_year") }?.getInt("miuix_record_year")
    )
    private val dayTransition = RecordDayDetailTransition()
    private var showOvertimeDialog by mutableStateOf(false)
    private var filter by mutableIntStateOf(
        (savedState?.getInt("miuix_record_filter", defaultFilter()) ?: defaultFilter()).let {
            if (ThemeConfig.isHideOvertimeEnabled(activity) && it in 3..4) 0 else it
        }
    )
    private var hideOvertime by mutableStateOf(ThemeConfig.isHideOvertimeEnabled(activity))
    private var showSettings by mutableStateOf(!prefs.getBoolean("minimalist_mode", false))
    private var aaTakeoverLedgerId by mutableLongStateOf(AaQuickRecordHelper.getTakeoverLedgerId(activity))
    private var renewalItems by mutableStateOf(assistantConfig.renewalList.toList())
    private var budgetRevision by mutableIntStateOf(0)
    private var yearDataRevision by mutableIntStateOf(0)
    private val glassRefreshTick = mutableIntStateOf(0)

    private val titleDropDp = 44.dp

    val view: View = FrameLayout(activity).apply {
        id = R.id.miuix_record_page
        // 底层全屏内容（从 y=0 开始承载统一的圆角底板、四态日历与账单抽屉，消除顶栏与日历间的接缝与圆角交接）
        addView(ComposeView(activity).apply {
            id = R.id.miuix_record_content
            consumeWindowInsets = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                CompositionLocalProvider(LocalMiuixGlassRefreshTick provides glassRefreshTick) {
                    BudgetMiuixTheme { RecordContent() }
                }
            }
        }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        // 前景透明顶栏（固定不随底栏 Tab 切换平移，仅承载标题与操作按钮，底板由底层统一绘制）
        addView(ComposeView(activity).apply {
            id = R.id.layout_top_bar
            consumeWindowInsets = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                CompositionLocalProvider(LocalMiuixGlassRefreshTick provides glassRefreshTick) {
                    BudgetMiuixTheme { RecordTopBar() }
                }
            }
        }, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        // 顶层透明共享元素浮层：承载被点击日期数字跨日历与顶栏飞行过渡，零裁剪、不拦截触摸
        addView(ComposeView(activity).apply {
            consumeWindowInsets = false
            isClickable = false
            isFocusable = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { BudgetMiuixTheme { FlyingDayNumberOverlay() } }
        }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        MiuixWallpaperGlass.registerComposeGlassInvalidator(this) {
            glassRefreshTick.intValue++
        }
    }

    fun selectMonth(month: YearMonth) {
        if (dayTransition.isActive) closeDayDetail()
        dateSelection = CalendarDateSelection(month.atDay(selectedDate.dayOfMonth.coerceAtMost(month.lengthOfMonth())))
    }

    private fun openDayDetail(date: LocalDate) {
        if (yearTransition.stage != YearStage.MONTH) return
        if (dayTransition.stage == DayDetailStage.ENTERING || dayTransition.stage == DayDetailStage.DETAIL) return
        dayTransition.startEnter(date)
    }

    private fun closeDayDetail() {
        if (dayTransition.stage == DayDetailStage.CALENDAR || dayTransition.stage == DayDetailStage.LEAVING) return
        dayTransition.startExit()
    }

    private fun openYear(month: YearMonth) {
        if (yearTransition.stage != YearStage.MONTH || dayTransition.isActive) return
        yearTransition.year = month.year
        yearTransition.anchorMonth = month.monthValue
        yearTransition.stage = YearStage.ENTERING
    }

    private fun closeYear(month: YearMonth? = null) {
        if (yearTransition.stage != YearStage.YEAR) return
        if (month != null) selectMonth(month)
        yearTransition.anchorMonth = selectedDate.monthValue
        mode = CalendarMode.MONTH
        yearTransition.stage = YearStage.LEAVING
    }

    private fun openDatePicker(hostView: View) {
        if (yearTransition.stage == YearStage.ENTERING || yearTransition.stage == YearStage.LEAVING) return
        HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
        val date = selectedDate
        MiuixDatePickerHelper.showDatePicker(activity, date.year, date.monthValue, date.dayOfMonth) { year, month, day ->
            dateSelection = CalendarDateSelection(LocalDate.of(year, month, day))
            closeYear()
        }
    }

    fun save(state: Bundle) {
        state.putLong("miuix_record_date", selectedDate.toEpochDay())
        state.putInt("miuix_record_mode", mode.ordinal)
        state.putInt("miuix_record_filter", filter)
        if (yearTransition.stage == YearStage.YEAR || yearTransition.stage == YearStage.ENTERING) {
            state.putInt("miuix_record_year", yearTransition.year)
        }
    }

    fun refresh() {
        today = LocalDate.now()
        hideOvertime = ThemeConfig.isHideOvertimeEnabled(activity)
        if (hideOvertime && filter in 3..4) filter = 0
        showSettings = !prefs.getBoolean("minimalist_mode", false)
        aaTakeoverLedgerId = AaQuickRecordHelper.getTakeoverLedgerId(activity)
        renewalItems = assistantConfig.renewalList.toList()
        budgetRevision++
        invalidateRecordYearMonthsCache()
        yearDataRevision++
        glassRefreshTick.intValue++
    }

    private fun defaultFilter(): Int {
        val mode = prefs.getInt("default_record_mode", 0)
        if (ThemeConfig.isHideOvertimeEnabled(activity) && mode in 3..4) return 0
        return if (mode in 3..4) prefs.getInt("overtime_display_mode", 3) else mode
    }

    private fun changeFilter(value: Int) {
        if (value == 3 && hideOvertime) return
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
        val hostView = LocalView.current
        val allLedgers by viewModel.allLedgers.observeAsState(emptyList())
        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key == AaQuickRecordHelper.KEY_TAKEOVER_LEDGER_ID) {
                    aaTakeoverLedgerId = AaQuickRecordHelper.getTakeoverLedgerId(activity)
                }
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        val activeTakeoverAaLedger = remember(allLedgers, aaTakeoverLedgerId) {
            if (aaTakeoverLedgerId > 0L) {
                allLedgers.orEmpty().firstOrNull {
                    it.id == aaTakeoverLedgerId && it.isAaMode && !it.isArchived
                }
            } else {
                null
            }
        }
        val month = YearMonth.from(selectedDate)
        val sameYear = month.year == today.year
        val title = if (sameYear) "${month.monthValue}月" else "${month.year}/${month.monthValue}"
        val detailDate = dayTransition.targetDate ?: selectedDate
        val settledDaySuffix = if (sameYear) "${detailDate.dayOfMonth}日" else "/${detailDate.dayOfMonth}"
        val relativeDate = relativeCalendarDateLabel(today, selectedDate)
        val modeSetting = ThemeConfig.getMiuixColorMode(activity)
        val dark = isMiuixDarkTheme(modeSetting)
        val wallpaper = ThemeConfig.isMiuixCustomBgActive(activity)
        val colors = MiuixTheme.colorScheme
        val monet = usesMiuixMonet(modeSetting)
        val recordTopBarBgArgb = remember(colors, dark, monet) {
            (if (monet) colors.surface else if (dark) Color.Black else Color.White).toArgb()
        }
        val density = LocalDensity.current
        val dayP = dayTransition.progress
        val titleDropPx = with(density) { titleDropDp.toPx() }
        val expandedHeaderHeight = MiuixModuleTopBarHeight + (titleDropDp + 6.dp) * dayP
        val titleFontSize = (MIUIX_MODULE_TITLE_SIZE_SP + 2).sp
        val titleFontWeight = FontWeight(MIUIX_MODULE_TITLE_WEIGHT)

        // 顶栏保持透明前景，底板（毛玻璃/纯色 + 22dp 底角）由底层统一四态表面无缝承载
        Box(
            Modifier.fillMaxWidth()
        ) {
            Box(
                Modifier.fillMaxWidth()
            ) {
                Box(
                    Modifier.fillMaxWidth()
                        .statusBarsPadding()
                        .height(expandedHeaderHeight)
                        .privacyMaskDoubleTap(activity)
                ) {
                // 顶行操作栏：左返回键（详情态淡入）+ 右侧操作按钮（日历态 ↔ 详情态交叉切换）
                Row(
                    Modifier.fillMaxWidth()
                        .height(MiuixModuleTopBarHeight)
                        .offset(y = MiuixModuleTopBarContentOffset)
                        .padding(start = 16.dp, end = MiuixTopBarActionEdgePadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(contentAlignment = Alignment.CenterStart) {
                        val backT = dayTransition.backButtonAlpha
                        if (backT > 0.01f) {
                            Box(
                                Modifier.graphicsLayer {
                                    alpha = backT
                                    val s = 0.72f + 0.28f * backT
                                    scaleX = s
                                    scaleY = s
                                    transformOrigin = TransformOrigin.Center
                                }
                            ) {
                                MiuixTopBarCircleButton(
                                    imageVector = MiuixIcons.Regular.ChevronBackward,
                                    contentDescription = "返回日历",
                                    onClick = {
                                        HapticUtils.tap(hostView)
                                        closeDayDetail()
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 左侧槽位：日历态（跳转日期 + AA）与详情态（记加班）原地中心缩放淡入淡出
                        Box(
                            modifier = Modifier.padding(end = MiuixTopBarActionSpacing),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            val calT = dayTransition.calendarActionsAlpha
                            if (calT > 0.01f) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(MiuixTopBarActionSpacing)
                                ) {
                                    Box(
                                        Modifier.graphicsLayer {
                                            alpha = calT
                                            val s = 0.72f + 0.28f * calT
                                            scaleX = s
                                            scaleY = s
                                            transformOrigin = TransformOrigin.Center
                                        }
                                    ) {
                                        MiuixTopBarCircleButton(
                                            imageVector = ImageVector.vectorResource(R.drawable.ic_miuix_jump_previous),
                                            contentDescription = "跳转到日期",
                                            onClick = {
                                                if (!dayTransition.isActive) openDatePicker(hostView)
                                            }
                                        )
                                    }
                                    if (activeTakeoverAaLedger != null) {
                                        var aaBtnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                                        Box(
                                            Modifier
                                                .onGloballyPositioned { aaBtnCoords = it }
                                                .graphicsLayer {
                                                    alpha = calT
                                                    val s = 0.72f + 0.28f * calT
                                                    scaleX = s
                                                    scaleY = s
                                                    transformOrigin = TransformOrigin.Center
                                                }
                                        ) {
                                            MiuixTopBarCircleButton(
                                                imageVector = MiuixIcons.Regular.Community,
                                                contentDescription = "进入AA账本「${activeTakeoverAaLedger.name}」",
                                                onClick = {
                                                    if (!dayTransition.isActive) {
                                                        HapticUtils.tap(hostView)
                                                        val bounds = CardSourceBounds.fromLayoutCoordinates(
                                                            aaBtnCoords, 21f, hostView,
                                                            pinSnapshotInPlace = true,
                                                            startSurfaceColorArgb = recordTopBarBgArgb
                                                        )
                                                        MiuixAaLedgerActivity.startFromBounds(activity, activeTakeoverAaLedger.id, bounds)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            val detailT = dayTransition.detailActionsAlpha
                            if (!hideOvertime && detailT > 0.01f) {
                                Box(
                                    Modifier.graphicsLayer {
                                        alpha = detailT
                                        val s = 0.72f + 0.28f * detailT
                                        scaleX = s
                                        scaleY = s
                                        transformOrigin = TransformOrigin.Center
                                    }
                                ) {
                                    MiuixTopBarCircleButton(
                                        imageVector = miuixOvertimeIcon,
                                        contentDescription = "记加班",
                                        onClick = {
                                            if (dayTransition.isActive) {
                                                HapticUtils.tap(hostView)
                                                showOvertimeDialog = true
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        // 常驻唯一「+」添加按钮：点击时从圆形按钮一镜到底共享容器展开至编辑页
                        var addBtnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                        Box(modifier = Modifier.onGloballyPositioned { addBtnCoords = it }) {
                            MiuixTopBarCircleButton(
                                imageVector = MiuixIcons.Regular.Add,
                                contentDescription = "记一笔",
                                onClick = {
                                    // 按钮快照原地固定淡出/淡入，不跟随容器横向飞移
                                    if (dayTransition.isActive) {
                                        HapticUtils.tap(hostView)
                                        val bounds = CardSourceBounds.fromLayoutCoordinates(
                                            addBtnCoords, 21f, hostView,
                                            pinSnapshotInPlace = true,
                                            startSurfaceColorArgb = recordTopBarBgArgb
                                        )
                                        MiuixRecordEditorActivity.startForNewFromBounds(activity, detailDate, bounds)
                                    } else if (prefs.getInt("quick_record_mode", 0) == 1) {
                                        HapticUtils.tap(hostView)
                                        val bounds = CardSourceBounds.fromLayoutCoordinates(
                                            addBtnCoords, 21f, hostView,
                                            pinSnapshotInPlace = true,
                                            startSurfaceColorArgb = recordTopBarBgArgb
                                        )
                                        MiuixRecordEditorActivity.startForNewFromBounds(activity, LocalDate.now(), bounds)
                                    } else if (prefs.getInt("quick_record_mode", 0) == 2 && !com.example.budgetapp.util.LocalOnlyModeManager.isEnabled(activity)) {
                                        if (com.example.budgetapp.ai.AiConfig.isEnabledQuickCheck(activity)) {
                                            HapticUtils.tap(hostView)
                                            val bounds = CardSourceBounds.fromLayoutCoordinates(
                                                addBtnCoords, 21f, hostView,
                                                pinSnapshotInPlace = true,
                                                startSurfaceColorArgb = recordTopBarBgArgb
                                            )
                                            com.example.budgetapp.ui.AiChatActivity.startFromBounds(activity, bounds)
                                        } else {
                                            quickRecord.accept(view)
                                        }
                                    } else {
                                        quickRecord.accept(view)
                                    }
                                },
                                onLongClickLabel = if (!dayTransition.isActive && !com.example.budgetapp.util.LocalOnlyModeManager.isLocalOnly) "AI 记账" else null,
                                onLongClick = {
                                    if (!dayTransition.isActive && !com.example.budgetapp.util.LocalOnlyModeManager.isEnabled(activity)) {
                                        if (com.example.budgetapp.ai.AiConfig.isEnabledQuickCheck(activity)) {
                                            HapticUtils.longPress(hostView)
                                            val bounds = CardSourceBounds.fromLayoutCoordinates(
                                                addBtnCoords, 21f, hostView,
                                                pinSnapshotInPlace = true,
                                                startSurfaceColorArgb = recordTopBarBgArgb
                                            )
                                            com.example.budgetapp.ui.AiChatActivity.startFromBounds(activity, bounds)
                                            true
                                        } else {
                                            quickAi.asBoolean
                                        }
                                    } else {
                                        false
                                    }
                                }
                            )
                        }

                        // 右侧「设置」按钮槽位：原地中心缩放淡出并同步收起宽度，带动「+」平滑滑动
                        if (showSettings) {
                            val settingsFraction = (1f - dayP).coerceIn(0f, 1f)
                            val settingsT = dayTransition.calendarActionsAlpha
                            var settingsBtnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                            Layout(
                                content = {
                                    Box(
                                        modifier = Modifier
                                            .padding(start = MiuixTopBarActionSpacing)
                                            .onGloballyPositioned { settingsBtnCoords = it }
                                            .graphicsLayer {
                                                alpha = settingsT
                                                val s = 0.72f + 0.28f * settingsT
                                                scaleX = s
                                                scaleY = s
                                                transformOrigin = TransformOrigin.Center
                                            }
                                    ) {
                                        MiuixTopBarCircleButton(
                                            imageVector = MiuixIcons.Regular.More,
                                            contentDescription = "设置",
                                            onClick = {
                                                if (!dayTransition.isActive) {
                                                    val bounds = CardSourceBounds.fromLayoutCoordinates(
                                                        settingsBtnCoords, 21f, hostView,
                                                        pinSnapshotInPlace = true,
                                                        startSurfaceColorArgb = recordTopBarBgArgb
                                                    )
                                                    val intent = Intent(activity, SettingsActivity::class.java).apply {
                                                        bounds?.writeToIntent(this)
                                                    }
                                                    activity.startActivity(intent)
                                                    if (bounds != null) {
                                                        CardSourceBounds.disableActivityTransition(activity, isOpen = true)
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            ) { measurables, constraints ->
                                val placeable = measurables[0].measure(constraints.copy(minWidth = 0))
                                val animatedWidth = (placeable.width * settingsFraction).roundToInt().coerceAtLeast(0)
                                layout(animatedWidth, placeable.height) {
                                    if (settingsT > 0.01f) {
                                        placeable.placeRelative(0, 0)
                                    }
                                }
                            }
                        }
                    }
                }

                // 大标题层：月份大标题保持字号与粗细，随 dayP 平滑下滑给左上角返回按钮让出位置
                Box(
                    Modifier.fillMaxWidth()
                        .height(MiuixModuleTopBarHeight)
                        .offset {
                            IntOffset(
                                x = 0,
                                y = with(density) {
                                    (MiuixModuleTopBarContentOffset + MiuixModuleTitleOpticalOffsetY).roundToPx()
                                } + (titleDropPx * dayP).roundToInt()
                            )
                        }
                        .padding(start = MiuixModuleTitleStartPadding, end = MiuixTopBarActionEdgePadding),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (yearTransition.stage != YearStage.YEAR) {
                        Box(
                            Modifier.fillMaxWidth().graphicsLayer { alpha = yearTransition.monthTitleAlpha },
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    title,
                                    modifier = Modifier
                                        .alignByBaseline()
                                        .onGloballyPositioned { coords ->
                                            val rect = coords.boundsInWindow()
                                            if (rect.width > 0f && rect.height > 0f) {
                                                dayTransition.monthTitleRightInWindow = rect.right
                                                dayTransition.monthTitleBaseTopInWindow = rect.top - titleDropPx * dayP
                                            }
                                        }
                                        .clickable(
                                            enabled = yearTransition.stage == YearStage.MONTH && !dayTransition.isActive,
                                            interactionSource = null,
                                            indication = null,
                                            onClickLabel = "打开年视图",
                                            onClick = { openYear(month) }
                                        ),
                                    color = colors.onSurface,
                                    fontSize = titleFontSize,
                                    fontWeight = titleFontWeight,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (dayTransition.isActive) {
                                    Text(
                                        settledDaySuffix,
                                        modifier = Modifier
                                            .alignByBaseline()
                                            .graphicsLayer {
                                                alpha = if (dayTransition.showSettledDayText) 1f else 0f
                                            },
                                        color = colors.onSurface,
                                        fontSize = titleFontSize,
                                        fontWeight = titleFontWeight,
                                        maxLines = 1,
                                        overflow = TextOverflow.Clip
                                    )
                                }
                            }
                            // 相对日期（如“4天前”）独立基线对齐在月份之后，转场时不发生占位跳变，柔和右移并淡出
                            if (relativeDate != null && dayTransition.relativeDateAlpha > 0.01f) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        title,
                                        modifier = Modifier
                                            .alignByBaseline()
                                            .graphicsLayer { alpha = 0f },
                                        color = colors.onSurface,
                                        fontSize = titleFontSize,
                                        fontWeight = titleFontWeight,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        relativeDate,
                                        modifier = Modifier
                                            .padding(start = 3.dp)
                                            .weight(1f, fill = false)
                                            .alignByBaseline()
                                            .graphicsLayer {
                                                alpha = dayTransition.relativeDateAlpha
                                                translationX = with(density) { 12.dp.toPx() } * dayP
                                                val s = 1f - 0.08f * dayP
                                                scaleX = s
                                                scaleY = s
                                            },
                                        color = colors.onSurface,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    if (yearTransition.stage != YearStage.MONTH) {
                        Text(
                            yearTransition.year.toString(),
                            modifier = Modifier.graphicsLayer { alpha = yearTransition.yearTitleAlpha },
                            color = colors.onSurface,
                            fontSize = titleFontSize,
                            fontWeight = titleFontWeight,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            }
        }
    }

    @Composable
    private fun FlyingDayNumberOverlay() {
        val targetDate = dayTransition.targetDate ?: return
        if (!dayTransition.isActive || dayTransition.showSettledDayText) return
        val startPos = dayTransition.dayStartPosInWindow ?: return
        val endRight = dayTransition.monthTitleRightInWindow
        val endBaseTop = dayTransition.monthTitleBaseTopInWindow
        if (endRight.isNaN() || endBaseTop.isNaN()) return

        val density = LocalDensity.current
        val colors = MiuixTheme.colorScheme
        val titleDropPx = with(density) { titleDropDp.toPx() }
        val sameYear = targetDate.year == today.year
        val titleFontSizeSp = (MIUIX_MODULE_TITLE_SIZE_SP + 2).toFloat()
        val startFontSizeSp = 18f
        val minScale = (startFontSizeSp / titleFontSizeSp).coerceIn(0.45f, 1f)
        val p = dayTransition.progress
        val scale = minScale + (1f - minScale) * p
        val startColor = if (dayTransition.dayStartColor != Color.Unspecified) {
            dayTransition.dayStartColor
        } else {
            colors.onSurface
        }
        val curColor = lerp(startColor, colors.onSurface, p)
        val titleFontWeight = FontWeight(MIUIX_MODULE_TITLE_WEIGHT)

        var overlayOriginInWindow by remember { mutableStateOf(Offset.Zero) }
        val startLocalX = startPos.x - overlayOriginInWindow.x
        val startLocalY = startPos.y - overlayOriginInWindow.y
        val endLocalX = endRight - overlayOriginInWindow.x
        val endLocalY = (endBaseTop + titleDropPx) - overlayOriginInWindow.y

        val curX = startLocalX + (endLocalX - startLocalX) * p
        val curY = startLocalY + (endLocalY - startLocalY) * p

        Box(
            Modifier.fillMaxSize()
                .onGloballyPositioned { coords ->
                    overlayOriginInWindow = coords.positionInWindow()
                }
        ) {
            Row(
                modifier = Modifier
                    .offset { IntOffset(curX.roundToInt(), curY.roundToInt()) }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!sameYear) {
                    Text(
                        text = "/",
                        modifier = Modifier.graphicsLayer { alpha = dayTransition.daySuffixAlpha },
                        color = colors.onSurface,
                        fontSize = titleFontSizeSp.sp,
                        fontWeight = titleFontWeight,
                        maxLines = 1
                    )
                }
                Text(
                    text = targetDate.dayOfMonth.toString(),
                    color = curColor,
                    fontSize = titleFontSizeSp.sp,
                    fontWeight = titleFontWeight,
                    maxLines = 1
                )
                if (sameYear) {
                    Text(
                        text = "日",
                        modifier = Modifier.graphicsLayer { alpha = dayTransition.daySuffixAlpha },
                        color = colors.onSurface,
                        fontSize = titleFontSizeSp.sp,
                        fontWeight = titleFontWeight,
                        maxLines = 1
                    )
                }
            }
        }
    }

    @Composable
    private fun RecordContent() {
        val stage = yearTransition.stage
        val dayStage = dayTransition.stage
        val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        BackHandler(enabled = dayTransition.isActive && lifecycleState == Lifecycle.State.RESUMED) {
            closeDayDetail()
        }
        BackHandler(enabled = stage != YearStage.MONTH && !dayTransition.isActive && lifecycleState == Lifecycle.State.RESUMED) {
            closeYear()
        }
        LaunchedEffect(stage) {
            if (stage != YearStage.ENTERING && stage != YearStage.LEAVING) return@LaunchedEffect
            // Let both calendars lay out before starting their shared transition.
            withFrameNanos { }
            val entering = stage == YearStage.ENTERING
            yearTransition.animate(entering)
            yearTransition.stage = if (entering) YearStage.YEAR else YearStage.MONTH
        }
        LaunchedEffect(dayStage) {
            if (dayStage != DayDetailStage.ENTERING && dayStage != DayDetailStage.LEAVING) return@LaunchedEffect
            withFrameNanos { }
            dayTransition.animateToTarget(dayStage == DayDetailStage.ENTERING)
        }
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
        LaunchedEffect(transactions) {
            if (transactions != null) {
                invalidateRecordYearMonthsCache()
                yearDataRevision++
            }
        }
        val loadedLedger by produceState<Pair<ClosedRange<LocalDate>, RecordCalendarLedger>?>(
            null, transactions, firstDay, endDay, zone
        ) {
            if (transactions != null) {
                value = (firstDay..endDay.minusDays(1)) to withContext(Dispatchers.Default) {
                    RecordCalendarLedger.from(transactions, zone, activity)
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
        val initialLunar = remember(firstDay, endDay) { snapshotRecordLunar(firstDay, endDay) }
        val lunar by produceState(initialLunar, firstDay, endDay) {
            value = withContext(Dispatchers.Default) {
                resolveRecordLunarRange(firstDay, endDay)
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
            onDispose {
                nav?.removeOnLayoutChangeListener(listener)
                nav?.translationY = 0f
                nav?.alpha = 1f
                nav?.visibility = View.VISIBLE
            }
        }
        // 进入当日详情时将底部悬浮导航栏同步向下滑出隐藏，返回时镜像滑入恢复
        val dayP = dayTransition.progress
        val navHideDistancePx = with(density) {
            (if (navHeight > 0) navHeight.toFloat() else 92.dp.toPx()) + 36.dp.toPx()
        }
        LaunchedEffect(nav, dayP, navHideDistancePx) {
            if (nav != null) {
                if (dayP <= 0.001f) {
                    nav.translationY = 0f
                    nav.alpha = 1f
                    nav.visibility = View.VISIBLE
                } else {
                    nav.translationY = navHideDistancePx * dayP
                    nav.alpha = (1f - dayP * 1.35f).coerceIn(0f, 1f)
                    nav.visibility = if (dayP >= 0.96f) View.INVISIBLE else View.VISIBLE
                }
            }
        }
        val navInset = WindowInsets.navigationBars.getBottom(density)
        val bottomClearance = with(density) {
            if (navHeight > 0) navHeight.toDp() + 8.dp else navInset.toDp() + 90.dp
        }
        val modeSetting = ThemeConfig.getMiuixColorMode(activity)
        val dark = isMiuixDarkTheme(modeSetting)
        val wallpaper = ThemeConfig.isMiuixCustomBgActive(activity)
        val colors = MiuixTheme.colorScheme
        val monet = usesMiuixMonet(modeSetting)
        val calendarBackground = if (monet) colors.surface else if (dark) Color.Black else Color.White
        val summaryBackground = if (monet || dark) colors.surfaceContainer else Color.White
        val drawerBackground = when {
            wallpaper -> Color.Transparent
            dark -> Color.Black
            else -> colors.surface
        }
        val statusTopPx = WindowInsets.statusBars.getTop(density)
        val baseTopBarHeightPx = statusTopPx + with(density) { MiuixModuleTopBarHeight.roundToPx() }
        val dayDetailHeaderHeightPx = statusTopPx + with(density) { (MiuixModuleTopBarHeight + titleDropDp + 6.dp).roundToPx() }

        CompositionLocalProvider(LocalRecordWallpaper provides wallpaper) {
            BoxWithConstraints(Modifier.fillMaxSize().background(drawerBackground).clipToBounds()) {
                val yearContentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = MiuixModuleContentTopSpacing,
                    bottom = bottomClearance
                )
                val defaultWeekHeaderHeightPx = with(density) { (MiuixModuleContentTopSpacing + 32.dp).roundToPx() }
                var weekHeaderHeightPx by remember(defaultWeekHeaderHeightPx) {
                    mutableIntStateOf(defaultWeekHeaderHeightPx)
                }
                val transitionGeometry = with(density) {
                    yearTransitionGeometry(
                        contentWidth = constraints.maxWidth.toFloat(),
                        contentHeight = (constraints.maxHeight - baseTopBarHeightPx).coerceAtLeast(1).toFloat(),
                        weekHeaderHeight = weekHeaderHeightPx.toFloat(),
                        yearPaddingLeft = 12.dp.toPx(),
                        yearPaddingRight = 12.dp.toPx(),
                        yearPaddingTop = MiuixModuleContentTopSpacing.toPx(),
                        yearPaddingBottom = bottomClearance.toPx(),
                        tileHorizontalPadding = 10.dp.toPx(),
                        monthHorizontalPadding = 16.dp.toPx(),
                        anchorMonth = yearTransition.anchorMonth,
                    )
                }
                Layout(
                    modifier = Modifier.fillMaxSize(),
                    content = {
                        Box(
                            Modifier.fillMaxSize()
                                .graphicsLayer { alpha = if (wallpaper) 0f else yearTransition.yearAlpha }
                        ) {
                            if (!wallpaper && stage != YearStage.MONTH) {
                                Box(Modifier.matchParentSize().background(calendarBackground))
                            }
                        }
                        ThreeStateCalendar(
                            modifier = Modifier.fillMaxSize()
                                .then(if (stage == YearStage.MONTH) Modifier else Modifier.blockCalendarInput()),
                            selection = dateSelection,
                            today = today,
                            mode = mode,
                            yearTransition = yearTransition,
                            yearTransitionGeometry = transitionGeometry,
                            dayTransition = dayTransition,
                            topBarHeightPx = baseTopBarHeightPx,
                            weekHeaderHeightPx = weekHeaderHeightPx,
                            dayDetailHeaderHeightPx = dayDetailHeaderHeightPx,
                            onMode = { mode = it },
                            onPageDate = {
                                if (yearTransition.stage == YearStage.MONTH && !dayTransition.isActive) {
                                    dateSelection = CalendarDateSelection(it)
                                }
                            },
                            onSelectDate = { date ->
                                if (dayTransition.isActive) return@ThreeStateCalendar
                                if (date != selectedDate) {
                                    dateSelection = CalendarDateSelection(date, animateOutline = date != today)
                                } else {
                                    openDayDetail(date)
                                }
                            },
                            summaries = ledger.dailyTotals,
                            dailyBudgets = dailyBudgets,
                            showBudgetDates = showBudgetDates,
                            showBudgetCard = showBudgetCard,
                            budgetLoaded = loadedLedger?.first?.contains(selectedDate) == true,
                            lunar = lunar,
                            monthly = ledger.monthlyTotals[month] ?: RecordCalendarTotals(),
                            daily = ledger.dailyTotals[selectedDate] ?: RecordCalendarTotals(),
                            filter = filter,
                            hideOvertime = hideOvertime,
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
                        Box(Modifier.fillMaxSize().clipToBounds()) {
                            if (stage != YearStage.MONTH) {
                                RecordYearOverview(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = yearContentPadding,
                                    transition = yearTransition,
                                    geometry = transitionGeometry,
                                    today = today,
                                    dataRevision = yearDataRevision,
                                    onMonthSelected = { closeYear(it) }
                                )
                            }
                        }
                        Box(
                            Modifier.fillMaxWidth()
                                .padding(top = MiuixModuleContentTopSpacing)
                                .graphicsLayer { alpha = yearTransition.monthTitleAlpha * dayTransition.calendarGridAlpha }
                                .then(if (stage == YearStage.MONTH && !dayTransition.isActive) Modifier else Modifier.clearAndSetSemantics { })
                        ) {
                            CalendarWeekHeader()
                        }
                    }
                ) { measurables, bounds ->
                    val weekHeader = measurables[3].measure(bounds.copy(minHeight = 0))
                    if (weekHeaderHeightPx != weekHeader.height) weekHeaderHeightPx = weekHeader.height
                    val yearBackdrop = measurables[0].measure(bounds)
                    val calendar = measurables[1].measure(bounds)
                    val yearHeight = (bounds.maxHeight - baseTopBarHeightPx).coerceAtLeast(0)
                    val yearOverview = measurables[2].measure(
                        bounds.copy(minHeight = yearHeight, maxHeight = yearHeight)
                    )
                    layout(bounds.maxWidth, bounds.maxHeight) {
                        yearBackdrop.placeRelative(0, 0)
                        calendar.placeRelative(0, 0)
                        yearOverview.placeRelative(0, baseTopBarHeightPx)
                        if (dayTransition.calendarGridAlpha > 0.005f) {
                            weekHeader.placeRelative(0, baseTopBarHeightPx)
                        }
                    }
                }
            }
        }

        if (showOvertimeDialog) {
            RecordDayOvertimeDialog(
                date = dayTransition.targetDate ?: selectedDate,
                onDismiss = { showOvertimeDialog = false }
            )
        }
    }

    @Composable
    private fun RecordDayOvertimeDialog(
        date: LocalDate,
        onDismiss: () -> Unit
    ) {
        val allLedgers by viewModel.allLedgers.observeAsState(emptyList())
        val defaultRate = remember(date) {
            val isWeekday = date.dayOfWeek.value <= 5
            if (isWeekday) assistantConfig.weekdayOvertimeRate else assistantConfig.holidayOvertimeRate
        }
        var rateText by remember(defaultRate) { mutableStateOf(if (defaultRate > 0f) defaultRate.toString() else "") }
        var hoursText by remember { mutableStateOf("") }
        val previewPay = remember(rateText, hoursText) {
            val r = rateText.toDoubleOrNull() ?: 0.0
            val h = hoursText.toDoubleOrNull() ?: 0.0
            r * h
        }

        WindowDialog(
            show = true,
            title = "记录加班",
            summary = String.format(Locale.CHINA, "预计加班收入：+%.2f", previewPay),
            onDismissRequest = onDismiss
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = rateText,
                    onValueChange = { rateText = it },
                    label = "时薪（元/小时）",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextField(
                    value = hoursText,
                    onValueChange = { hoursText = it },
                    label = "加班时长（小时）",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "保存",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            val r = rateText.toDoubleOrNull()
                            val h = hoursText.toDoubleOrNull()
                            if (r == null || h == null || r <= 0 || h <= 0) {
                                Toast.makeText(activity, "请输入有效的时薪和时长", Toast.LENGTH_SHORT).show()
                                return@TextButton
                            }
                            val cal = Calendar.getInstance().apply {
                                set(date.year, date.monthValue - 1, date.dayOfMonth)
                            }
                            val tx = Transaction(
                                cal.timeInMillis,
                                1,
                                "加班",
                                r * h,
                                String.format(Locale.CHINA, "时长: %.1f 小时 (时薪 %.2f)", h, r),
                                ""
                            )
                            tx.currencySymbol = prefs.getString("default_currency_symbol", "¥") ?: "¥"
                            tx.ledgerId = LedgerManager.resolveInAppDefaultTargetLedgerId(activity, allLedgers.orEmpty())
                            viewModel.addTransaction(tx)
                            Toast.makeText(activity, "已记录加班收入", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

private val recordLunarCache = java.util.concurrent.ConcurrentHashMap<LocalDate, String>()

private fun snapshotRecordLunar(firstDay: LocalDate, endDay: LocalDate): Map<LocalDate, String> {
    if (recordLunarCache.isEmpty()) return emptyMap()
    return buildMap {
        var d = firstDay
        while (d < endDay) {
            recordLunarCache[d]?.let { put(d, it) }
            d = d.plusDays(1)
        }
    }
}

private fun resolveRecordLunarRange(firstDay: LocalDate, endDay: LocalDate): Map<LocalDate, String> {
    return buildMap {
        var d = firstDay
        while (d < endDay) {
            val text = recordLunarCache[d] ?: CalendarMonthPagerAdapter.getLunarText(d).also {
                recordLunarCache[d] = it
            }
            put(d, text)
            d = d.plusDays(1)
        }
    }
}

private fun Modifier.blockCalendarInput(): Modifier = clearAndSetSemantics { }
    .pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
    }
