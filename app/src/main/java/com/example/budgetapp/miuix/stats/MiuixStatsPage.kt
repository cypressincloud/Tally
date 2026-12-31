package com.example.budgetapp.miuix.stats

import android.app.Activity
import android.content.Context
import android.view.View
import android.widget.Toast
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Job
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.R
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.BudgetMiuixTheme
import com.example.budgetapp.miuix.CardSourceBounds
import com.example.budgetapp.miuix.LocalMiuixGlassRefreshTick
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_SIZE_SP
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_WEIGHT
import com.example.budgetapp.miuix.MiuixCategoryListActivity
import com.example.budgetapp.miuix.MiuixDatePickerHelper
import com.example.budgetapp.miuix.MiuixFinancialReportActivity
import com.example.budgetapp.miuix.MiuixModuleContentTopSpacing
import com.example.budgetapp.miuix.MiuixModuleTitleOpticalOffsetY
import com.example.budgetapp.miuix.MiuixModuleTitleStartPadding
import com.example.budgetapp.miuix.MiuixModuleTopBarContentOffset
import com.example.budgetapp.miuix.MiuixModuleTopBarHeight
import com.example.budgetapp.miuix.MiuixRecordEditorActivity
import com.example.budgetapp.miuix.MiuixSlidingTabRow
import com.example.budgetapp.miuix.MiuixStatsSectionDialogHelper
import com.example.budgetapp.miuix.MiuixSubPageCard
import com.example.budgetapp.miuix.MiuixTagDetailActivity
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarActionIconSize
import com.example.budgetapp.miuix.MiuixTopBarActionSize
import com.example.budgetapp.miuix.MiuixTopBarActionSpacing
import com.example.budgetapp.miuix.MiuixViewStyler
import com.example.budgetapp.miuix.MiuixWallpaperGlass
import com.example.budgetapp.miuix.miuixLiveGlass
import com.example.budgetapp.util.AmortizationHelper
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.PrivacyMaskManager
import com.example.budgetapp.util.PrivacyMaskManager.privacyMaskDoubleTap
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.TagManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronBackward
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Date
import java.util.Locale
import java.util.regex.Pattern

private const val STATS_CENTER_PAGE = 5000
private const val STATS_TOTAL_PAGES = 10000
private val LEADING_TIME_PREFIX: Pattern = Pattern.compile("^\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}\\s*")

@Immutable
private data class StatsPlaceItem(
    val name: String,
    val count: Int,
    val total: Double,
)

@Immutable
private data class StatsTagItem(
    val tag: String,
    val count: Int,
    val total: Double,
)

@Immutable
private data class StatsSectionVisibility(
    val overview: Boolean = true,
    val trend: Boolean = true,
    val cumulativeBurn: Boolean = true,
    val expensePie: Boolean = true,
    val incomePie: Boolean = true,
    val accountDist: Boolean = true,
    val sixPeriodCombo: Boolean = true,
    val amountTier: Boolean = true,
    val topExpenses: Boolean = true,
    val frequentPlaces: Boolean = true,
    val tags: Boolean = true,
    val habits: Boolean = true,
    val summary: Boolean = true,
)

@Immutable
private data class StatsPageUiModel(
    val mode: Int = 1,
    val periodDate: LocalDate = LocalDate.now(),
    val maxX: Int = 30,
    val suffix: String = "日",
    val customLabels: Array<String>? = null,
    val incomeMap: Map<Int, Double> = emptyMap(),
    val expenseMap: Map<Int, Double> = emptyMap(),
    val expenseSlices: List<PieSliceModel> = emptyList(),
    val incomeSlices: List<PieSliceModel> = emptyList(),
    val totalExpense: Double = 0.0,
    val totalIncome: Double = 0.0,
    val overtimeTotal: Double = 0.0,
    val overtimeCount: Int = 0,
    val topExpenses: List<Transaction> = emptyList(),
    val topPlaces: List<StatsPlaceItem> = emptyList(),
    val topTags: List<StatsTagItem> = emptyList(),
    val accountSpendMap: Map<Int, Pair<Double, Int>> = emptyMap(),
    val amountTiers: List<StatsAmountTierItem> = emptyList(),
    val yearDailyMap: Map<LocalDate, Double> = emptyMap(),
    val yearMaxDay: Double = 0.0,
    val slotSums: List<Double> = listOf(0.0, 0.0, 0.0, 0.0),
    val slotCounts: List<Int> = listOf(0, 0, 0, 0),
    val billCount: Int = 0,
    val fingerprint: Long = 0L,
) {
    val isEmpty: Boolean get() = billCount == 0
}

/**
 * 纯 Jetpack Compose + Miuix 实现的「统计」主模块：
 * - 完整保留全部 9 个可配置统计板块（周期环比概览、收支趋势、支出/收入构成、大额 Top5、
 *   高频去处 Top5、场景标签专题、消费习惯热力图/时段分布、周期总结）；
 * - 顶栏渐进模糊、居中周期标题动效、顶栏按钮变形、裸露文字阴影、周双行日期均与明细页保持 100% 统一；
 * - 所有图表采用原生 Compose Canvas 120Hz 绘制，后台线程单次遍历聚合 + LRU 预取相邻周期。
 */
class MiuixStatsPage(
    private val activity: Activity,
    private val viewModel: FinanceViewModel,
) {
    private val appPrefs = activity.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    private val statsPrefs = activity.getSharedPreferences("stats_prefs", Context.MODE_PRIVATE)
    private val sectionPrefs = activity.getSharedPreferences("stats_section_prefs", Context.MODE_PRIVATE)

    private var refreshRevision by mutableIntStateOf(0)
    private var lastUiPrefsSignature: String = ""
    private val glassRefreshTick = mutableIntStateOf(0)
    private var currentMode by mutableIntStateOf(statsPrefs.getInt("stats_time_mode", 1).coerceIn(0, 2)) // 0=年, 1=月, 2=周
    private var isAmortizeViewEnabled by mutableStateOf(statsPrefs.getBoolean("stats_amortize_view", false))
    private var anchorDate by mutableStateOf(LocalDate.now())
    private var activePeriodDate by mutableStateOf(LocalDate.now())
    private var isHeaderCollapsed by mutableStateOf(false)
    private var topBarScrollProgress by mutableFloatStateOf(0f)
    private var pagerResetNonce by mutableIntStateOf(0)
    private var hideReportBtn by mutableStateOf(appPrefs.getBoolean("hide_financial_report", false))
    private var hideOvertime by mutableStateOf(ThemeConfig.isHideOvertimeEnabled(activity))
    private var sectionVis by mutableStateOf(readSectionVisibility())
    private var sectionOrder by mutableStateOf(MiuixStatsSectionDialogHelper.loadSectionOrder(activity))

    // 统一可观察缓存：Room LiveData 与后台预取共同写入同一张表，HorizontalPager 内不再切换数据分支，彻底消除翻页闪烁
    private val pageModels = mutableStateMapOf<String, StatsPageUiModel>()
    private val sixPeriodCache = mutableStateMapOf<String, List<StatsSixPeriodPoint>>()

    private fun putPageModel(key: String, model: StatsPageUiModel) {
        val existing = pageModels[key]
        if (existing != null && existing.fingerprint == model.fingerprint && existing.billCount == model.billCount) {
            return
        }
        if (pageModels.size >= 24 && !pageModels.containsKey(key)) {
            pageModels.keys.firstOrNull()?.let { pageModels.remove(it) }
        }
        pageModels[key] = model
    }

    val view: View = FrameLayout(activity).apply {
        tag = "miuix_compose_module_page"
        // 底层：全屏统计内容 + Haze 渐进模糊背景条
        val contentCompose = ComposeView(activity).apply {
            consumeWindowInsets = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                CompositionLocalProvider(LocalMiuixGlassRefreshTick provides glassRefreshTick) {
                    BudgetMiuixTheme { StatsRootScreen() }
                }
            }
            CardSourceBounds.markHazeHost(this)
        }
        // 顶层：独立标题与右侧按钮（R.id.tv_top_title），确保 MainActivity 切换 Tab 时标题栏固定不平移
        val topBarCompose = ComposeView(activity).apply {
            id = R.id.tv_top_title
            consumeWindowInsets = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                CompositionLocalProvider(LocalMiuixGlassRefreshTick provides glassRefreshTick) {
                    BudgetMiuixTheme { StatsFloatingTopBar() }
                }
            }
        }
        addView(contentCompose, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(topBarCompose, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        MiuixWallpaperGlass.registerComposeGlassInvalidator(this) {
            glassRefreshTick.intValue++
        }
    }

    private fun computeUiPrefsSignature(): String {
        val isCustomBg = ThemeConfig.isMiuixCustomBgActive(activity)
        val useLightBare = isCustomBg && MiuixWallpaperGlass.shouldUseLightBareText(activity)
        val isDark = ThemeConfig.isMiuixEffectiveDark(activity)
        val topBarStyle = ThemeConfig.getMiuixTopBarStyle(activity)
        val showCurrency = appPrefs.getBoolean("enable_currency", false)
        val defaultSymbol = appPrefs.getString("default_currency_symbol", "¥") ?: "¥"
        return "$isCustomBg|$useLightBare|$isDark|$topBarStyle|$showCurrency|$defaultSymbol"
    }

    fun refresh() {
        hideReportBtn = appPrefs.getBoolean("hide_financial_report", false)
        hideOvertime = ThemeConfig.isHideOvertimeEnabled(activity)
        sectionVis = readSectionVisibility()
        sectionOrder = MiuixStatsSectionDialogHelper.loadSectionOrder(activity)
        // 不清空 pageModels：Room LiveData 已实时联动数据变更，返回页面时直接保持原页面不闪白重载
        val sig = computeUiPrefsSignature()
        if (lastUiPrefsSignature.isNotEmpty() && sig != lastUiPrefsSignature) {
            refreshRevision++
        }
        lastUiPrefsSignature = sig
        glassRefreshTick.intValue++
        view.post { glassRefreshTick.intValue++ }
    }

    private fun readSectionVisibility(): StatsSectionVisibility = StatsSectionVisibility(
        overview = sectionPrefs.getBoolean("show_overview", true),
        trend = sectionPrefs.getBoolean("show_trend", true),
        cumulativeBurn = sectionPrefs.getBoolean("show_cumulative_burn", true),
        expensePie = sectionPrefs.getBoolean("show_expense_pie", true),
        incomePie = sectionPrefs.getBoolean("show_income_pie", true),
        accountDist = sectionPrefs.getBoolean("show_account_dist", true),
        sixPeriodCombo = sectionPrefs.getBoolean("show_six_period_combo", true),
        amountTier = sectionPrefs.getBoolean("show_amount_tier", true),
        topExpenses = sectionPrefs.getBoolean("show_top_expenses", true),
        frequentPlaces = sectionPrefs.getBoolean("show_frequent_places", true),
        tags = sectionPrefs.getBoolean("show_tags", true),
        habits = sectionPrefs.getBoolean("show_habits", true),
        summary = sectionPrefs.getBoolean("show_summary", true)
    )

    @Composable
    private fun bareTextShadow(isCustomBg: Boolean, useLightBare: Boolean): Shadow? {
        if (!isCustomBg || !useLightBare) return null
        val density = LocalDensity.current
        return remember(density) {
            Shadow(
                color = Color(0x66000000),
                offset = Offset(0f, with(density) { 1.dp.toPx() }),
                blurRadius = with(density) { 3.dp.toPx() }
            )
        }
    }

    @Composable
    private fun StatsRootScreen() {
        val hostView = LocalView.current
        val density = LocalDensity.current
        val scope = rememberCoroutineScope()

        val isCustomBg = remember(refreshRevision) { ThemeConfig.isMiuixCustomBgActive(activity) }
        val useLightBare = remember(refreshRevision) {
            isCustomBg && MiuixWallpaperGlass.shouldUseLightBareText(activity)
        }
        val isDark = remember(refreshRevision) { ThemeConfig.isMiuixEffectiveDark(activity) }
        val useGradientBlur = remember(refreshRevision) {
            ThemeConfig.getMiuixTopBarStyle(activity) == ThemeConfig.MIUIX_TOPBAR_GRADIENT_BLUR
        }
        val rootBg = if (isCustomBg) Color.Transparent else MiuixTheme.colorScheme.background
        val barePrimaryColor = when {
            isCustomBg && useLightBare -> Color(0xF8FFFFFF)
            isCustomBg -> Color(0xEB111111)
            else -> MiuixTheme.colorScheme.onSurface
        }
        val bareSecondaryColor = when {
            isCustomBg && useLightBare -> Color(0xE0FFFFFF)
            isCustomBg -> Color(0xC2222222)
            else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        }
        val bareShadow = bareTextShadow(isCustomBg, useLightBare)

        val showCurrency = remember(refreshRevision) { appPrefs.getBoolean("enable_currency", false) }
        val defaultSymbol = remember(refreshRevision) { appPrefs.getString("default_currency_symbol", "¥") ?: "¥" }
        val sym = if (showCurrency) defaultSymbol else ""

        val effectiveLedgerId by viewModel.effectiveLedgerId.observeAsState(LedgerManager.getEffectiveLedgerId(activity))
        val ledgerId = effectiveLedgerId ?: LedgerManager.TOTAL_LEDGER_ID
        val allAssets by viewModel.allAssets.observeAsState(emptyList())
        val assetMap = remember(allAssets) { allAssets.orEmpty().associateBy { it.id } }

        LaunchedEffect(ledgerId) {
            pageModels.clear()
            sixPeriodCache.clear()
        }

        val pagerState = rememberPagerState(
            initialPage = STATS_CENTER_PAGE,
            pageCount = { STATS_TOTAL_PAGES }
        )

        LaunchedEffect(currentMode, anchorDate, pagerResetNonce) {
            if (pagerState.currentPage != STATS_CENTER_PAGE) {
                pagerState.scrollToPage(STATS_CENTER_PAGE)
            }
            activePeriodDate = dateForPosition(currentMode, anchorDate, STATS_CENTER_PAGE)
        }

        // 顶栏与控制区日期跟随 currentPage 立即刷新，保持轻快跟手
        LaunchedEffect(pagerState.currentPage, currentMode, anchorDate) {
            activePeriodDate = dateForPosition(currentMode, anchorDate, pagerState.currentPage)
        }

        // 仅在翻页静止后（settledPage）切换 Room LiveData 观察与相邻页预取，彻底消除左右滑动中途掉帧
        val settledPos = pagerState.settledPage
        val currentRange = remember(currentMode, anchorDate, settledPos) {
            computeTimeRange(currentMode, anchorDate, settledPos)
        }
        val currentLive = remember(currentRange.first, currentRange.second, ledgerId) {
            viewModel.getFilteredTransactions(
                currentRange.first, currentRange.second,
                null, null, null, null, null
            )
        }
        val settledCacheKey = remember(ledgerId, currentMode, anchorDate, settledPos, isAmortizeViewEnabled) {
            cacheKeyFor(ledgerId, currentMode, anchorDate, settledPos, isAmortizeViewEnabled)
        }
        val settledPeriodDate = remember(currentMode, anchorDate, settledPos) {
            dateForPosition(currentMode, anchorDate, settledPos)
        }

        // 用 DisposableEffect 绑定每个周期专属的 LiveData，避免 observeAsState 残留上一页旧数据覆盖新页导致闪烁
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(currentLive, settledCacheKey, lifecycleOwner) {
            var pendingJob: Job? = null
            val amortizeSnapshot = isAmortizeViewEnabled
            val observer = Observer<List<Transaction>?> { raw ->
                if (raw == null) return@Observer
                pendingJob?.cancel()
                pendingJob = scope.launch {
                    val built = withContext(Dispatchers.IO) {
                        val effective = applyAmortizeIfNeeded(
                            activity.applicationContext,
                            raw,
                            currentMode,
                            settledPeriodDate,
                            ledgerId,
                            amortizeSnapshot
                        )
                        computeStatsModel(currentMode, settledPeriodDate, effective)
                    }
                    putPageModel(settledCacheKey, built)
                }
            }
            currentLive.observe(lifecycleOwner, observer)
            onDispose {
                pendingJob?.cancel()
                currentLive.removeObserver(observer)
            }
        }

        // 后台预取左右相邻页（同时支持上周期环比数据）+ 预热另外两个时间维度，切换年/月/周零闪烁
        LaunchedEffect(settledPos, currentMode, anchorDate, ledgerId, isAmortizeViewEnabled) {
            val appCtx = activity.applicationContext
            val amortizeSnapshot = isAmortizeViewEnabled
            for (neighbor in listOf(settledPos - 1, settledPos + 1)) {
                if (neighbor !in 0 until STATS_TOTAL_PAGES) continue
                val key = cacheKeyFor(ledgerId, currentMode, anchorDate, neighbor, amortizeSnapshot)
                if (pageModels.containsKey(key)) continue
                val built = withContext(Dispatchers.IO) {
                    val range = computeTimeRange(currentMode, anchorDate, neighbor)
                    val date = dateForPosition(currentMode, anchorDate, neighbor)
                    val list = queryRangeSync(appCtx, range.first, range.second, ledgerId)
                    val effective = applyAmortizeIfNeeded(appCtx, list, currentMode, date, ledgerId, amortizeSnapshot)
                    computeStatsModel(currentMode, date, effective)
                }
                putPageModel(key, built)
            }
            val curDate = dateForPosition(currentMode, anchorDate, settledPos)
            for (otherMode in 0..2) {
                if (otherMode == currentMode) continue
                for (pos in listOf(STATS_CENTER_PAGE, STATS_CENTER_PAGE - 1)) {
                    val key = cacheKeyFor(ledgerId, otherMode, curDate, pos, amortizeSnapshot)
                    if (pageModels.containsKey(key)) continue
                    val built = withContext(Dispatchers.IO) {
                        val range = computeTimeRange(otherMode, curDate, pos)
                        val date = dateForPosition(otherMode, curDate, pos)
                        val list = queryRangeSync(appCtx, range.first, range.second, ledgerId)
                        val effective = applyAmortizeIfNeeded(appCtx, list, otherMode, date, ledgerId, amortizeSnapshot)
                        computeStatsModel(otherMode, date, effective)
                    }
                    putPageModel(key, built)
                }
            }
        }

        // 共享的纵向折叠与滚动位置状态：左右横滑时相邻页预先对齐同一滚动高度，无缝衔接不弹回顶部
        var headerHeightPx by remember { mutableFloatStateOf(0f) }
        var headerOffsetPx by remember { mutableFloatStateOf(0f) }
        var activeListScrollPx by remember { mutableFloatStateOf(0f) }
        var syncedScrollIndex by remember { mutableIntStateOf(0) }
        var syncedScrollOffset by remember { mutableIntStateOf(0) }
        val collapseThresholdPx = with(density) { 72.dp.toPx() }
        val blurFadeDistancePx = with(density) { 36.dp.toPx() }
        val totalScrollForBlur = (-headerOffsetPx) + activeListScrollPx
        val scrollProgress = (totalScrollForBlur / blurFadeDistancePx).coerceIn(0f, 1f)

        LaunchedEffect(currentMode, anchorDate, pagerResetNonce) {
            headerOffsetPx = 0f
            activeListScrollPx = 0f
            syncedScrollIndex = 0
            syncedScrollOffset = 0
        }

        LaunchedEffect(headerOffsetPx, collapseThresholdPx, scrollProgress) {
            isHeaderCollapsed = -headerOffsetPx > collapseThresholdPx
            topBarScrollProgress = scrollProgress
        }

        val headerNestedScroll = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val maxCollapse = headerHeightPx
                    if (maxCollapse <= 1f || available.y >= 0f) return Offset.Zero
                    val cur = headerOffsetPx
                    if (cur > -maxCollapse) {
                        val next = (cur + available.y).coerceIn(-maxCollapse, 0f)
                        val consumed = next - cur
                        headerOffsetPx = next
                        return Offset(0f, consumed)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource
                ): Offset {
                    val maxCollapse = headerHeightPx
                    if (maxCollapse <= 1f || available.y <= 0f) return Offset.Zero
                    val cur = headerOffsetPx
                    if (cur < 0f) {
                        val next = (cur + available.y).coerceIn(-maxCollapse, 0f)
                        val used = next - cur
                        headerOffsetPx = next
                        return Offset(0f, used)
                    }
                    return Offset.Zero
                }
            }
        }

        val hazeState = remember { HazeState() }
        val bgColor = MiuixTheme.colorScheme.background
        val hazeStyle = remember(bgColor, isCustomBg, isDark, scrollProgress) {
            val tintAlpha = if (isCustomBg) {
                (if (isDark) 0.30f else 0.36f) * scrollProgress
            } else {
                0.70f * scrollProgress
            }
            HazeStyle(
                backgroundColor = bgColor,
                tint = HazeTint(bgColor.copy(alpha = tintAlpha))
            )
        }

        val statusTopInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val topBarTotalHeight = statusTopInset + MiuixModuleTopBarHeight
        val visibleHeaderHeightDp = with(density) { (headerHeightPx + headerOffsetPx).coerceAtLeast(0f).toDp() }
        val navBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val listBottomPadding = navBottomInset + 96.dp

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(rootBg)
                .nestedScroll(headerNestedScroll)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(state = hazeState)
            ) {
                // 自定义壁纸模式下，仅在顶栏模糊区域内补入与底层像素对齐的壁纸源，让 Haze 同步模糊壁纸与卡片（与设置页效果一致）
                if (isCustomBg) {
                    val blurStripHeightPx = with(density) { (topBarTotalHeight + 36.dp).toPx() }
                    AndroidView(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                if (scrollProgress > 0.005f) {
                                    clipRect(bottom = blurStripHeightPx) {
                                        this@drawWithContent.drawContent()
                                    }
                                }
                            },
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                background = MiuixWallpaperGlass.loadActiveWallpaperDrawable(ctx)
                            }
                        },
                        update = { host ->
                            if (host.background == null) {
                                host.background = MiuixWallpaperGlass.loadActiveWallpaperDrawable(host.context)
                            }
                        }
                    )
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 1
                ) { page ->
                    val pageListState = rememberLazyListState()
                    val isSettledPage = page == settledPos
                    val pageDate = dateForPosition(currentMode, anchorDate, page)
                    val key = cacheKeyFor(ledgerId, currentMode, anchorDate, page, isAmortizeViewEnabled)
                    val pageModel = pageModels[key]

                    // 当前静止页实时上报滚动位置；左右相邻页在离屏时自动对齐同一纵向滚动位置，实现无缝横滑对比
                    LaunchedEffect(isSettledPage, pageListState) {
                        if (!isSettledPage) return@LaunchedEffect
                        snapshotFlow {
                            pageListState.firstVisibleItemIndex to pageListState.firstVisibleItemScrollOffset
                        }.collect { (idx, off) ->
                            syncedScrollIndex = idx
                            syncedScrollOffset = off
                            activeListScrollPx = if (idx == 0) off.toFloat() else 200f
                        }
                    }

                    LaunchedEffect(isSettledPage, syncedScrollIndex, syncedScrollOffset, pageModel != null) {
                        if (!isSettledPage && pageModel != null) {
                            if (pageListState.firstVisibleItemIndex != syncedScrollIndex ||
                                pageListState.firstVisibleItemScrollOffset != syncedScrollOffset
                            ) {
                                pageListState.scrollToItem(syncedScrollIndex, syncedScrollOffset)
                            }
                        }
                    }

                    LaunchedEffect(key) {
                        if (pageModels.containsKey(key)) return@LaunchedEffect
                        val appCtx = activity.applicationContext
                        val amortizeSnapshot = isAmortizeViewEnabled
                        val built = withContext(Dispatchers.IO) {
                            val range = computeTimeRange(currentMode, anchorDate, page)
                            val list = queryRangeSync(appCtx, range.first, range.second, ledgerId)
                            val effective = applyAmortizeIfNeeded(appCtx, list, currentMode, pageDate, ledgerId, amortizeSnapshot)
                            computeStatsModel(currentMode, pageDate, effective)
                        }
                        if (!pageModels.containsKey(key)) {
                            putPageModel(key, built)
                        }
                    }

                    // 上周期汇总（用于周期环比概览）
                    val prevKey = cacheKeyFor(ledgerId, currentMode, anchorDate, page - 1, isAmortizeViewEnabled)
                    val prevModel = pageModels[prevKey]
                    LaunchedEffect(prevKey) {
                        if (page - 1 < 0 || pageModels.containsKey(prevKey)) return@LaunchedEffect
                        val appCtx = activity.applicationContext
                        val amortizeSnapshot = isAmortizeViewEnabled
                        val built = withContext(Dispatchers.IO) {
                            val range = computeTimeRange(currentMode, anchorDate, page - 1)
                            val prevDate = dateForPosition(currentMode, anchorDate, page - 1)
                            val list = queryRangeSync(appCtx, range.first, range.second, ledgerId)
                            val effective = applyAmortizeIfNeeded(appCtx, list, currentMode, prevDate, ledgerId, amortizeSnapshot)
                            computeStatsModel(currentMode, prevDate, effective)
                        }
                        if (!pageModels.containsKey(prevKey)) {
                            putPageModel(prevKey, built)
                        }
                    }

                    val sixKey = "$ledgerId|$currentMode|$pageDate"
                    val sixPoints = sixPeriodCache[sixKey]
                    LaunchedEffect(sixKey, sectionVis.sixPeriodCombo) {
                        if (!sectionVis.sixPeriodCombo || sixPeriodCache.containsKey(sixKey)) return@LaunchedEffect
                        val appCtx = activity.applicationContext
                        val computed = withContext(Dispatchers.IO) {
                            computeSixPeriodCombo(appCtx, currentMode, pageDate, ledgerId)
                        }
                        if (sixPeriodCache.size >= 16) {
                            sixPeriodCache.keys.firstOrNull()?.let { sixPeriodCache.remove(it) }
                        }
                        sixPeriodCache[sixKey] = computed
                    }

                    val monthlyBudget = remember(pageDate, currentMode, refreshRevision) {
                        if (currentMode == 1 && appPrefs.getBoolean("is_budget_enabled", false)) {
                            val defaultB = appPrefs.getFloat("monthly_budget", 0f)
                            appPrefs.getFloat("budget_${pageDate.year}_${pageDate.monthValue}", defaultB).toDouble()
                        } else {
                            0.0
                        }
                    }

                    StatsPageBody(
                        listState = pageListState,
                        model = pageModel,
                        prevModel = prevModel,
                        vis = sectionVis,
                        sectionOrder = sectionOrder,
                        currencySymbol = sym,
                        hideOvertime = hideOvertime,
                        amortizeEnabled = isAmortizeViewEnabled,
                        assetMap = assetMap,
                        monthlyBudget = monthlyBudget,
                        sixPeriodPoints = sixPoints.orEmpty(),
                        onToggleAmortize = {
                            HapticUtils.tap(hostView)
                            val nextAmortize = !isAmortizeViewEnabled
                            statsPrefs.edit().putBoolean("stats_amortize_view", nextAmortize).apply()
                            Toast.makeText(
                                activity,
                                if (nextAmortize) "已切换至摊销视角（大额按月均摊）" else "已切换至现金流视角",
                                Toast.LENGTH_SHORT
                            ).show()
                            val curPage = pagerState.currentPage
                            val curKey = cacheKeyFor(ledgerId, currentMode, anchorDate, curPage, nextAmortize)
                            val prevToggleKey = cacheKeyFor(ledgerId, currentMode, anchorDate, curPage - 1, nextAmortize)
                            scope.launch {
                                val appCtx = activity.applicationContext
                                if (!pageModels.containsKey(curKey)) {
                                    val built = withContext(Dispatchers.IO) {
                                        val range = computeTimeRange(currentMode, anchorDate, curPage)
                                        val date = dateForPosition(currentMode, anchorDate, curPage)
                                        val list = queryRangeSync(appCtx, range.first, range.second, ledgerId)
                                        val effective = applyAmortizeIfNeeded(appCtx, list, currentMode, date, ledgerId, nextAmortize)
                                        computeStatsModel(currentMode, date, effective)
                                    }
                                    putPageModel(curKey, built)
                                }
                                if (curPage - 1 >= 0 && !pageModels.containsKey(prevToggleKey)) {
                                    val prevBuilt = withContext(Dispatchers.IO) {
                                        val range = computeTimeRange(currentMode, anchorDate, curPage - 1)
                                        val prevDate = dateForPosition(currentMode, anchorDate, curPage - 1)
                                        val list = queryRangeSync(appCtx, range.first, range.second, ledgerId)
                                        val effective = applyAmortizeIfNeeded(appCtx, list, currentMode, prevDate, ledgerId, nextAmortize)
                                        computeStatsModel(currentMode, prevDate, effective)
                                    }
                                    putPageModel(prevToggleKey, prevBuilt)
                                }
                                isAmortizeViewEnabled = nextAmortize
                            }
                        },
                        barePrimaryColor = barePrimaryColor,
                        bareSecondaryColor = bareSecondaryColor,
                        bareShadow = bareShadow,
                        topPadding = topBarTotalHeight,
                        headerSpacerHeight = visibleHeaderHeightDp,
                        bottomPadding = listBottomPadding
                    )
                }

                // 顶部控制区位于 HorizontalPager 之外：左右翻页时水平固定且保持当前折叠状态不弹回
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = topBarTotalHeight)
                        .onSizeChanged { size ->
                            if (size.height > 0) {
                                headerHeightPx = size.height.toFloat()
                            }
                        }
                        .graphicsLayer {
                            translationY = headerOffsetPx
                            alpha = if (headerHeightPx > 1f && headerOffsetPx <= -headerHeightPx + 0.5f) 0f else 1f
                        }
                ) {
                    var selectedModeTab by remember { mutableIntStateOf(currentMode) }
                    LaunchedEffect(currentMode) { selectedModeTab = currentMode }

                    StatsControlsHeader(
                        mode = selectedModeTab,
                        periodDate = activePeriodDate,
                        primaryTextColor = barePrimaryColor,
                        secondaryTextColor = bareSecondaryColor,
                        textShadow = bareShadow,
                        onSelectMode = { newMode ->
                            if (newMode != selectedModeTab) {
                                // MiuixSlidingTabRow 内部已触发一次清脆的 TAB_FILTER 振动，此处不再重复振动
                                selectedModeTab = newMode
                                statsPrefs.edit().putInt("stats_time_mode", newMode).apply()
                                val nextAnchor = activePeriodDate
                                val amortizeSnapshot = isAmortizeViewEnabled
                                val targetKey = cacheKeyFor(ledgerId, newMode, nextAnchor, STATS_CENTER_PAGE, amortizeSnapshot)
                                val prevTargetKey = cacheKeyFor(ledgerId, newMode, nextAnchor, STATS_CENTER_PAGE - 1, amortizeSnapshot)
                                scope.launch {
                                    // 若目标维度尚未命中缓存，先在后台准备好数据再切换内容，避免白屏闪烁
                                    val appCtx = activity.applicationContext
                                    if (!pageModels.containsKey(targetKey)) {
                                        val built = withContext(Dispatchers.IO) {
                                            val range = computeTimeRange(newMode, nextAnchor, STATS_CENTER_PAGE)
                                            val list = queryRangeSync(appCtx, range.first, range.second, ledgerId)
                                            val effective = applyAmortizeIfNeeded(appCtx, list, newMode, nextAnchor, ledgerId, amortizeSnapshot)
                                            computeStatsModel(newMode, nextAnchor, effective)
                                        }
                                        putPageModel(targetKey, built)
                                    }
                                    if (!pageModels.containsKey(prevTargetKey)) {
                                        val prevBuilt = withContext(Dispatchers.IO) {
                                            val range = computeTimeRange(newMode, nextAnchor, STATS_CENTER_PAGE - 1)
                                            val prevDate = dateForPosition(newMode, nextAnchor, STATS_CENTER_PAGE - 1)
                                            val list = queryRangeSync(appCtx, range.first, range.second, ledgerId)
                                            val effective = applyAmortizeIfNeeded(appCtx, list, newMode, prevDate, ledgerId, amortizeSnapshot)
                                            computeStatsModel(newMode, prevDate, effective)
                                        }
                                        putPageModel(prevTargetKey, prevBuilt)
                                    }
                                    if (selectedModeTab != newMode) return@launch
                                    anchorDate = nextAnchor
                                    currentMode = newMode
                                    activePeriodDate = nextAnchor
                                    if (pagerState.currentPage != STATS_CENTER_PAGE) {
                                        pagerState.scrollToPage(STATS_CENTER_PAGE)
                                    }
                                }
                            }
                        },
                        onPrev = {
                            if (pagerState.currentPage > 0) {
                                HapticUtils.tap(hostView)
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                            }
                        },
                        onNext = {
                            if (pagerState.currentPage < STATS_TOTAL_PAGES - 1) {
                                HapticUtils.tap(hostView)
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                            }
                        },
                        onPickDate = {
                            HapticUtils.tap(hostView)
                            val d = activePeriodDate
                            MiuixDatePickerHelper.showDatePicker(activity, d.year, d.monthValue, d.dayOfMonth) { y, m, day ->
                                val picked = LocalDate.of(y, m, day)
                                val amortizeSnapshot = isAmortizeViewEnabled
                                val targetKey = cacheKeyFor(ledgerId, currentMode, picked, STATS_CENTER_PAGE, amortizeSnapshot)
                                scope.launch {
                                    val appCtx = activity.applicationContext
                                    if (!pageModels.containsKey(targetKey)) {
                                        val built = withContext(Dispatchers.IO) {
                                            val range = computeTimeRange(currentMode, picked, STATS_CENTER_PAGE)
                                            val list = queryRangeSync(appCtx, range.first, range.second, ledgerId)
                                            val effective = applyAmortizeIfNeeded(appCtx, list, currentMode, picked, ledgerId, amortizeSnapshot)
                                            computeStatsModel(currentMode, picked, effective)
                                        }
                                        putPageModel(targetKey, built)
                                    }
                                    anchorDate = picked
                                    activePeriodDate = picked
                                    if (pagerState.currentPage != STATS_CENTER_PAGE) {
                                        pagerState.scrollToPage(STATS_CENTER_PAGE)
                                    }
                                }
                            }
                        }
                    )
                }
            }

            // 顶栏浮层：与明细页 100% 统一的渐进模糊 + 居中周期标题 + 按钮变形
            val topBarModifier = if (useGradientBlur) {
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .hazeEffect(state = hazeState, style = hazeStyle) {
                        blurEnabled = scrollProgress > 0.01f
                        blurRadius = 25.dp
                        noiseFactor = 0f
                        alpha = scrollProgress
                        progressive = HazeProgressive.verticalGradient(
                            startIntensity = 1f,
                            endIntensity = 0f
                        )
                    }
            } else if (isCustomBg) {
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Transparent)
            } else {
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(bgColor.copy(alpha = scrollProgress))
            }

            // 顶栏渐进模糊背景条（与内容和壁纸共享 HazeState，底边多留 10dp 柔和羽化过渡）
            Box(
                modifier = topBarModifier
                    .statusBarsPadding()
                    .height(MiuixModuleTopBarHeight + 10.dp)
            )
        }
    }

    @Composable
    private fun StatsFloatingTopBar() {
        val isCustomBg = remember(refreshRevision) { ThemeConfig.isMiuixCustomBgActive(activity) }
        val useLightBare = remember(refreshRevision) {
            isCustomBg && MiuixWallpaperGlass.shouldUseLightBareText(activity)
        }
        val isDark = remember(refreshRevision) { ThemeConfig.isMiuixEffectiveDark(activity) }
        val barePrimaryColor = when {
            isCustomBg && useLightBare -> Color(0xF8FFFFFF)
            isCustomBg -> Color(0xEB111111)
            else -> MiuixTheme.colorScheme.onSurface
        }
        val bareShadow = bareTextShadow(isCustomBg, useLightBare)

        StatsTopBar(
            modifier = Modifier.fillMaxWidth(),
            titleColor = barePrimaryColor,
            titleShadow = bareShadow,
            collapsed = isHeaderCollapsed,
            scrollProgress = topBarScrollProgress,
            isCustomBg = isCustomBg,
            isDark = isDark
        )
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun StatsTopBarActionButton(
        imageVector: ImageVector,
        contentDescription: String,
        scrollProgress: Float,
        isCustomBg: Boolean,
        isDark: Boolean,
        onClick: () -> Unit,
    ) {
        val colors = MiuixTheme.colorScheme
        val interactionSource = remember { MutableInteractionSource() }
        val btnModifier = if (isCustomBg) {
            Modifier
                .size(MiuixTopBarActionSize)
                .miuixLiveGlass(isCircle = true)
                .clip(CircleShape)
        } else {
            val pillBgColor = colors.surfaceContainer.copy(
                alpha = (if (isDark) 0.94f else 0.96f) * scrollProgress
            )
            val pillBorderColor = colors.outline.copy(
                alpha = (if (isDark) 0.35f else 0.28f) * scrollProgress
            )
            Modifier
                .size(MiuixTopBarActionSize)
                .shadow(
                    elevation = (4f * scrollProgress).dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.14f * scrollProgress),
                    spotColor = Color.Black.copy(alpha = 0.14f * scrollProgress)
                )
                .clip(CircleShape)
                .background(pillBgColor)
                .border(0.6.dp, pillBorderColor, CircleShape)
        }

        Box(
            modifier = btnModifier.combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = imageVector,
                contentDescription = contentDescription,
                tint = colors.onSurface,
                modifier = Modifier.size(MiuixTopBarActionIconSize)
            )
        }
    }

    @Composable
    private fun StatsTopBar(
        modifier: Modifier,
        titleColor: Color,
        titleShadow: Shadow?,
        collapsed: Boolean,
        scrollProgress: Float,
        isCustomBg: Boolean,
        isDark: Boolean,
    ) {
        val hostView = LocalView.current
        val density = LocalDensity.current
        val slide6Px = with(density) { 6.dp.roundToPx() }
        val titleText = if (collapsed) formatCompactPeriodTitle(currentMode, activePeriodDate) else "统计"

        Box(
            modifier = modifier
                .statusBarsPadding()
                .height(MiuixModuleTopBarHeight)
                .privacyMaskDoubleTap(activity)
        ) {
            AnimatedContent(
                targetState = titleText to collapsed,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    val toCollapsed = targetState.second
                    (fadeIn(tween(durationMillis = 140, delayMillis = 90)) +
                        slideInVertically(tween(durationMillis = 140, delayMillis = 90)) {
                            if (toCollapsed) slide6Px else -slide6Px
                        })
                        .togetherWith(
                            fadeOut(tween(durationMillis = 110)) +
                                slideOutVertically(tween(durationMillis = 110)) {
                                    if (toCollapsed) -slide6Px else slide6Px
                                }
                        )
                },
                label = "statsTopTitle"
            ) { (text, isCompact) ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset(
                            y = if (isCompact) {
                                MiuixModuleTopBarContentOffset - 1.dp
                            } else {
                                MiuixModuleTopBarContentOffset + MiuixModuleTitleOpticalOffsetY
                            }
                        ),
                    contentAlignment = if (isCompact) Alignment.Center else Alignment.CenterStart
                ) {
                    Text(
                        text = text,
                        fontSize = if (isCompact) 19.sp else MIUIX_MODULE_TITLE_SIZE_SP.sp,
                        fontWeight = if (isCompact) FontWeight(500) else FontWeight(MIUIX_MODULE_TITLE_WEIGHT),
                        color = titleColor,
                        style = TextStyle(shadow = titleShadow),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (isCompact) {
                            Modifier.padding(horizontal = 96.dp)
                        } else {
                            Modifier.padding(start = MiuixModuleTitleStartPadding)
                        }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset(y = MiuixModuleTopBarContentOffset)
                    .padding(end = MiuixTopBarActionEdgePadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MiuixTopBarActionSpacing)
            ) {
                if (!hideReportBtn) {
                    var reportBtnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    Box(modifier = Modifier.onGloballyPositioned { reportBtnCoords = it }) {
                        StatsTopBarActionButton(
                            imageVector = MiuixStatsSectionDialogHelper.FinancialReportIcon,
                            contentDescription = "财务体检报告",
                            scrollProgress = scrollProgress,
                            isCustomBg = isCustomBg,
                            isDark = isDark,
                            onClick = {
                                HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                val bounds = CardSourceBounds.fromLayoutCoordinates(reportBtnCoords, 21f, hostView, pinSnapshotInPlace = true)
                                MiuixFinancialReportActivity.startFromBounds(activity, bounds)
                            }
                        )
                    }
                }
                StatsTopBarActionButton(
                    imageVector = MiuixStatsSectionDialogHelper.StatsSectionsIcon,
                    contentDescription = "统计板块管理",
                    scrollProgress = scrollProgress,
                    isCustomBg = isCustomBg,
                    isDark = isDark,
                    onClick = {
                        HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                        MiuixStatsSectionDialogHelper.show(activity) {
                            sectionVis = readSectionVisibility()
                            sectionOrder = MiuixStatsSectionDialogHelper.loadSectionOrder(activity)
                            refreshRevision++
                        }
                    }
                )
            }
        }
    }

    @Composable
    private fun StatsControlsHeader(
        mode: Int,
        periodDate: LocalDate,
        primaryTextColor: Color,
        secondaryTextColor: Color,
        textShadow: Shadow?,
        onSelectMode: (Int) -> Unit,
        onPrev: () -> Unit,
        onNext: () -> Unit,
        onPickDate: () -> Unit,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = MiuixModuleContentTopSpacing, bottom = 4.dp)
        ) {
            MiuixSlidingTabRow(
                tabs = listOf("年", "月", "周"),
                selectedTabIndex = mode,
                onTabSelected = onSelectMode,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                useHostGlassBackground = false
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onPrev
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = MiuixIcons.Regular.ChevronBackward,
                        contentDescription = "上一周期",
                        tint = primaryTextColor,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onPickDate
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (mode == 2) {
                        val (weekTitle, weekSubtitle) = formatWeekRangeLines(periodDate)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = weekTitle,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryTextColor,
                                style = TextStyle(shadow = textShadow),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = weekSubtitle,
                                fontSize = 13.sp,
                                color = secondaryTextColor,
                                style = TextStyle(shadow = textShadow),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Text(
                            text = if (mode == 0) {
                                periodDate.format(DateTimeFormatter.ofPattern("yyyy年"))
                            } else {
                                periodDate.format(DateTimeFormatter.ofPattern("yyyy年MM月"))
                            },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryTextColor,
                            style = TextStyle(shadow = textShadow),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onNext
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = MiuixIcons.Regular.ChevronForward,
                        contentDescription = "下一周期",
                        tint = primaryTextColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }

    @Composable
    private fun StatsPageBody(
        listState: LazyListState,
        model: StatsPageUiModel?,
        prevModel: StatsPageUiModel?,
        vis: StatsSectionVisibility,
        sectionOrder: List<String>,
        currencySymbol: String,
        hideOvertime: Boolean,
        amortizeEnabled: Boolean,
        assetMap: Map<Int, com.example.budgetapp.database.AssetAccount>,
        monthlyBudget: Double,
        sixPeriodPoints: List<StatsSixPeriodPoint>,
        onToggleAmortize: () -> Unit,
        barePrimaryColor: Color,
        bareSecondaryColor: Color,
        bareShadow: Shadow?,
        topPadding: androidx.compose.ui.unit.Dp,
        headerSpacerHeight: androidx.compose.ui.unit.Dp,
        bottomPadding: androidx.compose.ui.unit.Dp,
    ) {
        val expenseGreen = Color(MiuixViewStyler.resolveColor(activity, R.color.expense_green))
        val incomeRed = Color(MiuixViewStyler.resolveColor(activity, R.color.income_red))
        val primaryBlue = MiuixTheme.colorScheme.primary
        val hostView = LocalView.current

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header_spacer") {
                Spacer(modifier = Modifier.height(headerSpacerHeight))
            }

            if (model == null) {
                return@LazyColumn
            }

            if (model.isEmpty) {
                item(key = "empty_stats") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 120.dp, bottom = 60.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "本周期暂无统计数据",
                            fontSize = 14.sp,
                            color = bareSecondaryColor.copy(alpha = 0.85f),
                            style = TextStyle(shadow = bareShadow)
                        )
                    }
                }
                return@LazyColumn
            }

            for (secKey in sectionOrder) {
                when (secKey) {
                    "show_overview" -> if (vis.overview) {
                        item(key = "sec_overview") {
                            OverviewSectionCard(
                                model = model,
                                prevModel = prevModel,
                                currencySymbol = currencySymbol,
                                expenseGreen = expenseGreen,
                                incomeRed = incomeRed,
                                primaryBlue = primaryBlue,
                                amortizeEnabled = amortizeEnabled,
                                onToggleAmortize = onToggleAmortize
                            )
                        }
                    }

                    "show_trend" -> if (vis.trend) {
                        item(key = "sec_trend") {
                            StatsSectionCard(title = "收支趋势") {
                                StatsTrendLineChart(
                                    maxX = model.maxX,
                                    suffix = model.suffix,
                                    customLabels = model.customLabels,
                                    expenseMap = model.expenseMap,
                                    incomeMap = model.incomeMap,
                                    expenseColor = expenseGreen,
                                    incomeColor = incomeRed,
                                    balanceColor = primaryBlue,
                                    currencySymbol = currencySymbol
                                )
                            }
                        }
                    }

                    "show_cumulative_burn" -> if (vis.cumulativeBurn && model.totalExpense > 0.004) {
                        item(key = "sec_cumulative_burn") {
                            StatsCumulativeBurnChartCard(
                                mode = model.mode,
                                periodDate = model.periodDate,
                                maxX = model.maxX,
                                suffix = model.suffix,
                                customLabels = model.customLabels,
                                expenseMap = model.expenseMap,
                                prevExpenseMap = prevModel?.expenseMap,
                                monthlyBudget = monthlyBudget,
                                currencySymbol = currencySymbol,
                                expenseGreen = expenseGreen,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }

                    "show_expense_pie" -> if (vis.expensePie && model.expenseSlices.isNotEmpty()) {
                        item(key = "sec_expense_pie") {
                            var expensePieCardCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                            Box(modifier = Modifier.onGloballyPositioned { expensePieCardCoords = it }) {
                                StatsSectionCard(title = "支出构成") {
                                    StatsDonutPieSection(
                                        centerTitle = "总支出",
                                        totalAmount = model.totalExpense,
                                        slices = model.expenseSlices,
                                        currencySymbol = currencySymbol,
                                        cardCoords = expensePieCardCoords,
                                        onSliceClick = { slice, bounds ->
                                            HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                            MiuixCategoryListActivity.startFromBounds(
                                                activity,
                                                slice.label,
                                                0,
                                                model.mode,
                                                model.periodDate,
                                                slice.mergedCategories,
                                                bounds
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    "show_income_pie" -> if (vis.incomePie && model.incomeSlices.isNotEmpty()) {
                        item(key = "sec_income_pie") {
                            var incomePieCardCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                            Box(modifier = Modifier.onGloballyPositioned { incomePieCardCoords = it }) {
                                StatsSectionCard(title = "收入构成") {
                                    StatsDonutPieSection(
                                        centerTitle = "总收入",
                                        totalAmount = model.totalIncome,
                                        slices = model.incomeSlices,
                                        currencySymbol = currencySymbol,
                                        cardCoords = incomePieCardCoords,
                                        onSliceClick = { slice, bounds ->
                                            HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                            MiuixCategoryListActivity.startFromBounds(
                                                activity,
                                                slice.label,
                                                1,
                                                model.mode,
                                                model.periodDate,
                                                slice.mergedCategories,
                                                bounds
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    "show_account_dist" -> if (vis.accountDist && model.accountSpendMap.isNotEmpty() && model.totalExpense > 0.004) {
                        item(key = "sec_account_dist") {
                            val accountItems = remember(model.accountSpendMap, assetMap, model.totalExpense) {
                                val paletteFallback = STATS_PIE_PALETTE
                                model.accountSpendMap.entries
                                    .filter { it.value.first > 0.004 }
                                    .sortedByDescending { it.value.first }
                                    .mapIndexed { idx, (assetId, pair) ->
                                        val acc = assetMap[assetId]
                                        val name = acc?.name?.takeIf { it.isNotBlank() } ?: "未关联账户"
                                        val colorArgb = if (acc != null) {
                                            ThemeConfig.resolveAssetDisplayColor(activity, acc)
                                        } else {
                                            paletteFallback[idx % paletteFallback.size].hashCode()
                                        }
                                        StatsAccountSpendItem(
                                            assetId = assetId,
                                            name = name,
                                            amount = pair.first,
                                            count = pair.second,
                                            ratio = (pair.first / model.totalExpense).toFloat().coerceIn(0f, 1f),
                                            colorArgb = if (acc != null) colorArgb else android.graphics.Color.parseColor("#8E96A4")
                                        )
                                    }
                            }
                            if (accountItems.isNotEmpty()) {
                                StatsAccountSpendCard(
                                    items = accountItems,
                                    currencySymbol = currencySymbol,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }
                        }
                    }

                    "show_six_period_combo" -> if (vis.sixPeriodCombo && sixPeriodPoints.isNotEmpty()) {
                        item(key = "sec_six_period_combo") {
                            StatsSixPeriodComboCard(
                                mode = model.mode,
                                points = sixPeriodPoints,
                                currencySymbol = currencySymbol,
                                expenseGreen = expenseGreen,
                                incomeRed = incomeRed,
                                primaryBlue = primaryBlue,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }

                    "show_amount_tier" -> if (vis.amountTier && model.amountTiers.any { it.count > 0 }) {
                        item(key = "sec_amount_tier") {
                            StatsAmountTierCard(
                                tiers = model.amountTiers,
                                currencySymbol = currencySymbol,
                                primaryBlue = primaryBlue,
                                expenseGreen = expenseGreen,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }

                    "show_top_expenses" -> if (vis.topExpenses && model.topExpenses.isNotEmpty()) {
                        item(key = "sec_top_expenses") {
                            TopExpensesSectionCard(
                                items = model.topExpenses,
                                currencySymbol = currencySymbol,
                                expenseGreen = expenseGreen
                            )
                        }
                    }

                    "show_frequent_places" -> if (vis.frequentPlaces && model.topPlaces.isNotEmpty()) {
                        item(key = "sec_places") {
                            FrequentPlacesSectionCard(
                                places = model.topPlaces,
                                currencySymbol = currencySymbol,
                                accentColor = primaryBlue
                            )
                        }
                    }

                    "show_tags" -> if (vis.tags && model.topTags.isNotEmpty()) {
                        item(key = "sec_tags") {
                            TagsSectionCard(
                                tags = model.topTags,
                                currencySymbol = currencySymbol,
                                expenseGreen = expenseGreen
                            )
                        }
                    }

                    "show_habits" -> if (vis.habits && model.totalExpense > 0.004) {
                        item(key = "sec_habits") {
                            HabitsSectionCard(
                                model = model,
                                currencySymbol = currencySymbol,
                                expenseGreen = expenseGreen
                            )
                        }
                    }

                    "show_summary" -> if (vis.summary) {
                        item(key = "sec_summary") {
                            SummarySectionCard(
                                model = model,
                                currencySymbol = currencySymbol,
                                hideOvertime = hideOvertime,
                                expenseGreen = expenseGreen,
                                incomeRed = incomeRed,
                                primaryBlue = primaryBlue
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun StatsSectionCard(
        title: String,
        trailing: (@Composable () -> Unit)? = null,
        content: @Composable () -> Unit,
    ) {
        val colors = MiuixTheme.colorScheme
        MiuixSubPageCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            cornerRadius = 16.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    trailing?.invoke()
                }
                Spacer(modifier = Modifier.height(12.dp))
                content()
            }
        }
    }

    @Composable
    private fun OverviewSectionCard(
        model: StatsPageUiModel,
        prevModel: StatsPageUiModel?,
        currencySymbol: String,
        expenseGreen: Color,
        incomeRed: Color,
        primaryBlue: Color,
        amortizeEnabled: Boolean,
        onToggleAmortize: () -> Unit,
    ) {
        val colors = MiuixTheme.colorScheme
        val balance = model.totalIncome - model.totalExpense
        val elapsedDays = remember(model.mode, model.periodDate) {
            val today = LocalDate.now()
            when (model.mode) {
                0 -> if (model.periodDate.year == today.year) today.dayOfYear.coerceAtLeast(1) else model.periodDate.lengthOfYear()
                2 -> {
                    val mon = model.periodDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    val sun = model.periodDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                    if (!today.isBefore(mon) && !today.isAfter(sun)) {
                        (today.dayOfWeek.value).coerceAtLeast(1)
                    } else 7
                }
                else -> if (model.periodDate.year == today.year && model.periodDate.monthValue == today.monthValue) {
                    today.dayOfMonth.coerceAtLeast(1)
                } else model.periodDate.lengthOfMonth()
            }
        }
        val dailyAvgExpense = model.totalExpense / elapsedDays.coerceAtLeast(1)
        val prevLabel = when (model.mode) {
            0 -> "较上年"
            2 -> "较上周"
            else -> "较上月"
        }

        StatsSectionCard(
            title = "周期概览",
            trailing = if (model.mode != 2) {
                {
                    Box(
                        modifier = Modifier
                            .height(26.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (amortizeEnabled) primaryBlue.copy(alpha = 0.14f)
                                else colors.onSurfaceVariantSummary.copy(alpha = 0.10f)
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onToggleAmortize
                            )
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (amortizeEnabled) "摊销视角 ⇄" else "现金流视角 ⇄",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (amortizeEnabled) primaryBlue else colors.onSurfaceVariantSummary
                        )
                    }
                }
            } else null
        ) {
            val isMasked = PrivacyMaskManager.isMasked
            Row(modifier = Modifier.fillMaxWidth()) {
                OverviewMetricColumn(
                    label = "总支出",
                    value = if (isMasked) PrivacyMaskManager.MASK_TEXT else String.format(Locale.CHINA, "%s%.2f", currencySymbol, model.totalExpense),
                    valueColor = expenseGreen,
                    momText = formatMomDelta(prevLabel, model.totalExpense, prevModel?.totalExpense),
                    momColor = if (prevModel != null && model.totalExpense > prevModel.totalExpense) incomeRed else expenseGreen,
                    modifier = Modifier.weight(1f)
                )
                OverviewMetricColumn(
                    label = "总收入",
                    value = if (isMasked) PrivacyMaskManager.MASK_TEXT else String.format(Locale.CHINA, "%s%.2f", currencySymbol, model.totalIncome),
                    valueColor = incomeRed,
                    momText = formatMomDelta(prevLabel, model.totalIncome, prevModel?.totalIncome),
                    momColor = if (prevModel != null && model.totalIncome >= prevModel.totalIncome) incomeRed else expenseGreen,
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                thickness = 0.5.dp,
                color = colors.dividerLine.copy(alpha = 0.55f)
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                OverviewMetricColumn(
                    label = "净结余",
                    value = if (isMasked) PrivacyMaskManager.MASK_TEXT else String.format(Locale.CHINA, "%s%.2f", currencySymbol, balance),
                    valueColor = primaryBlue,
                    momText = null,
                    momColor = primaryBlue,
                    modifier = Modifier.weight(1f)
                )
                OverviewMetricColumn(
                    label = "日均支出",
                    value = if (isMasked) PrivacyMaskManager.MASK_TEXT else String.format(Locale.CHINA, "%s%.2f", currencySymbol, dailyAvgExpense),
                    valueColor = colors.onSurface,
                    momText = "共 ${model.billCount} 笔",
                    momColor = colors.onSurfaceVariantSummary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    @Composable
    private fun OverviewMetricColumn(
        label: String,
        value: String,
        valueColor: Color,
        momText: String?,
        momColor: Color,
        modifier: Modifier = Modifier,
    ) {
        val colors = MiuixTheme.colorScheme
        Column(modifier = modifier.padding(end = 6.dp)) {
            Text(text = label, fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = value,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!momText.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = momText,
                    fontSize = 11.sp,
                    color = momColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(momColor.copy(alpha = 0.12f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }

    @Composable
    private fun TopExpensesSectionCard(
        items: List<Transaction>,
        currencySymbol: String,
        expenseGreen: Color,
    ) {
        val colors = MiuixTheme.colorScheme
        val hostView = LocalView.current
        val dateFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }

        StatsSectionCard(title = "单笔大额 Top ${items.size}") {
            Column {
                items.forEachIndexed { idx, tx ->
                    var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    if (idx > 0) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = colors.dividerLine.copy(alpha = 0.5f)
                        )
                    }
                    val cleanRemark = ThemeConfig.extractEditableRemark(tx.note, tx.remark)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { rowCoords = it }
                            .clickable {
                                HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                val bounds = CardSourceBounds.fromLayoutCoordinates(rowCoords, 12f, hostView)
                                MiuixRecordEditorActivity.startForEditFromBounds(activity, tx.id, bounds)
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(
                                    if (idx == 0) colors.primary.copy(alpha = 0.16f)
                                    else colors.onSurface.copy(alpha = 0.06f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${idx + 1}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (idx == 0) colors.primary else colors.onSurfaceVariantSummary
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = tx.category.orEmpty(),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!tx.subCategory.isNullOrEmpty()) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = tx.subCategory,
                                        fontSize = 11.5.sp,
                                        color = colors.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            val sub = if (cleanRemark.isNotEmpty()) {
                                "${dateFmt.format(Date(tx.date))} · $cleanRemark"
                            } else {
                                dateFmt.format(Date(tx.date))
                            }
                            Text(
                                text = sub,
                                fontSize = 11.5.sp,
                                color = colors.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        val isMasked = PrivacyMaskManager.isMasked
                        Text(
                            text = if (isMasked) PrivacyMaskManager.MASK_TEXT
                            else String.format(Locale.CHINA, "-%s%.2f", currencySymbol, tx.effectiveAmount),
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = expenseGreen
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun FrequentPlacesSectionCard(
        places: List<StatsPlaceItem>,
        currencySymbol: String,
        accentColor: Color,
    ) {
        val colors = MiuixTheme.colorScheme
        val maxCount = remember(places) { (places.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1) }

        StatsSectionCard(title = "高频去处 Top ${places.size}") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                places.forEach { place ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = place.name,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val isMasked = PrivacyMaskManager.isMasked
                            Text(
                                text = if (isMasked) "${place.count} 次 · ${PrivacyMaskManager.MASK_TEXT}"
                                else String.format(Locale.CHINA, "%d 次 · %s%.2f", place.count, currencySymbol, place.total),
                                fontSize = 12.5.sp,
                                color = colors.onSurfaceVariantSummary
                            )
                        }
                        Spacer(modifier = Modifier.height(5.dp))
                        LinearProgressIndicator(
                            progress = (place.count.toFloat() / maxCount).coerceIn(0f, 1f),
                            modifier = Modifier.fillMaxWidth(),
                            height = 5.dp,
                            colors = ProgressIndicatorDefaults.progressIndicatorColors(
                                foregroundColor = accentColor,
                                backgroundColor = colors.dividerLine.copy(alpha = 0.4f)
                            )
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun TagsSectionCard(
        tags: List<StatsTagItem>,
        currencySymbol: String,
        expenseGreen: Color,
    ) {
        val colors = MiuixTheme.colorScheme
        val hostView = LocalView.current

        StatsSectionCard(title = "场景标签专题") {
            Column {
                tags.forEachIndexed { idx, item ->
                    if (idx > 0) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = colors.dividerLine.copy(alpha = 0.5f)
                        )
                    }
                    var tagRowCoords by remember(item.tag) { mutableStateOf<LayoutCoordinates?>(null) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { tagRowCoords = it }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                val bounds = CardSourceBounds.fromLayoutCoordinates(tagRowCoords, 12f, hostView)
                                MiuixTagDetailActivity.startFromBounds(activity, item.tag, bounds)
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Text(
                                text = "#${item.tag}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${item.count} 笔",
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariantSummary
                            )
                        }
                        val isMasked = PrivacyMaskManager.isMasked
                        Text(
                            text = if (isMasked) PrivacyMaskManager.MASK_TEXT
                            else String.format(Locale.CHINA, "%s%.2f", currencySymbol, item.total),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = expenseGreen
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun HabitsSectionCard(
        model: StatsPageUiModel,
        currencySymbol: String,
        expenseGreen: Color,
    ) {
        val colors = MiuixTheme.colorScheme
        StatsSectionCard(title = if (model.mode == 0) "年度消费热力图" else "消费时段分布") {
            if (model.mode == 0) {
                StatsYearHeatmap(
                    year = model.periodDate.year,
                    dailyMap = model.yearDailyMap,
                    maxDayAmount = model.yearMaxDay,
                    accentColor = expenseGreen
                )
            } else {
                val labels = listOf("清晨 05-11", "午间 11-15", "晚间 15-22", "深夜 22-05")
                val total = model.slotSums.sum().coerceAtLeast(0.01)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    labels.forEachIndexed { idx, label ->
                        val amt = model.slotSums.getOrElse(idx) { 0.0 }
                        val cnt = model.slotCounts.getOrElse(idx) { 0 }
                        val ratio = (amt / total).toFloat().coerceIn(0f, 1f)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$label · $cnt 笔",
                                    fontSize = 13.sp,
                                    color = colors.onSurface
                                )
                                val isMasked = PrivacyMaskManager.isMasked
                                Text(
                                    text = if (isMasked) {
                                        String.format(Locale.CHINA, "%s (%.0f%%)", PrivacyMaskManager.MASK_TEXT, ratio * 100f)
                                    } else {
                                        String.format(
                                            Locale.CHINA,
                                            "%s%.2f (%.0f%%)",
                                            currencySymbol,
                                            amt,
                                            ratio * 100f
                                        )
                                    },
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurfaceVariantSummary
                                )
                            }
                            Spacer(modifier = Modifier.height(5.dp))
                            LinearProgressIndicator(
                                progress = ratio,
                                modifier = Modifier.fillMaxWidth(),
                                height = 5.dp,
                                colors = ProgressIndicatorDefaults.progressIndicatorColors(
                                    foregroundColor = expenseGreen,
                                    backgroundColor = colors.dividerLine.copy(alpha = 0.4f)
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun SummarySectionCard(
        model: StatsPageUiModel,
        currencySymbol: String,
        hideOvertime: Boolean,
        expenseGreen: Color,
        incomeRed: Color,
        primaryBlue: Color,
    ) {
        val colors = MiuixTheme.colorScheme
        val balance = model.totalIncome - model.totalExpense
        val topExpCats = model.expenseSlices.take(3)
        val topIncCat = model.incomeSlices.firstOrNull()
        val periodName = when (model.mode) {
            0 -> "本年"
            2 -> "本周"
            else -> "本月"
        }
        val balanceTagText = if (balance >= 0.0) "净结余" else "净超支"
        val balanceTagColor = if (balance >= 0.0) primaryBlue else Color(0xFFFF8A34)

        StatsSectionCard(
            title = "周期总结",
            trailing = {
                Text(
                    text = "$periodName · ${model.billCount} 笔",
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariantSummary
                )
            }
        ) {
            val isMasked = PrivacyMaskManager.isMasked
            // 1. 顶部三栏色块：支出(绿) / 收入(红) / 结余(主题蓝) 一眼看清
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SummaryHighlightChip(
                    label = "累计支出",
                    value = if (isMasked) PrivacyMaskManager.MASK_TEXT else String.format(Locale.CHINA, "%s%.2f", currencySymbol, model.totalExpense),
                    accent = expenseGreen,
                    modifier = Modifier.weight(1f)
                )
                SummaryHighlightChip(
                    label = "累计收入",
                    value = if (isMasked) PrivacyMaskManager.MASK_TEXT else String.format(Locale.CHINA, "%s%.2f", currencySymbol, model.totalIncome),
                    accent = incomeRed,
                    modifier = Modifier.weight(1f)
                )
                SummaryHighlightChip(
                    label = balanceTagText,
                    value = if (isMasked) PrivacyMaskManager.MASK_TEXT else String.format(
                        Locale.CHINA,
                        "%s%s%.2f",
                        if (balance > 0.004) "+" else "",
                        currencySymbol,
                        balance
                    ),
                    accent = balanceTagColor,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 2. 分条重点摘要：前三大支出分类 + 主要收入 + 加班汇总
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (topExpCats.isNotEmpty()) {
                    val rankLabels = listOf("第一大支出", "第二大支出", "第三大支出")
                    topExpCats.forEachIndexed { idx, cat ->
                        SummaryBulletRow(
                            dotColor = cat.color,
                            text = buildAnnotatedString {
                                append("${rankLabels[idx]} ")
                                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = colors.onSurface)) {
                                    append(cat.label)
                                }
                                append("，共 ")
                                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = expenseGreen)) {
                                    append(if (isMasked) PrivacyMaskManager.MASK_TEXT else String.format(Locale.CHINA, "%s%.2f", currencySymbol, cat.amount))
                                }
                                append("（占 ")
                                withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = expenseGreen)) {
                                    append(String.format(Locale.CHINA, "%.1f%%", cat.ratio * 100f))
                                }
                                append("）")
                            }
                        )
                    }
                }

                if (topIncCat != null) {
                    SummaryBulletRow(
                        dotColor = incomeRed,
                        text = buildAnnotatedString {
                            append("主要收入 ")
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = colors.onSurface)) {
                                append(topIncCat.label)
                            }
                            append("，共 ")
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = incomeRed)) {
                                append(if (isMasked) PrivacyMaskManager.MASK_TEXT else String.format(Locale.CHINA, "%s%.2f", currencySymbol, topIncCat.amount))
                            }
                            append("（占 ")
                            withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = incomeRed)) {
                                append(String.format(Locale.CHINA, "%.1f%%", topIncCat.ratio * 100f))
                            }
                            append("）")
                        }
                    )
                }

                if (!hideOvertime && model.overtimeCount > 0) {
                    SummaryBulletRow(
                        dotColor = primaryBlue,
                        text = buildAnnotatedString {
                            append("加班记录 ")
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = colors.onSurface)) {
                                append("${model.overtimeCount} 次")
                            }
                            append("，累计 ")
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = primaryBlue)) {
                                append(if (isMasked) PrivacyMaskManager.MASK_TEXT else String.format(Locale.CHINA, "+%s%.2f", currencySymbol, model.overtimeTotal))
                            }
                        }
                    )
                }
            }
        }
    }

    @Composable
    private fun SummaryHighlightChip(
        label: String,
        value: String,
        accent: Color,
        modifier: Modifier = Modifier,
    ) {
        Column(
            modifier = modifier
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.10f))
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = value,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    @Composable
    private fun SummaryBulletRow(
        dotColor: Color,
        text: androidx.compose.ui.text.AnnotatedString,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
    }

    private fun queryRangeSync(appCtx: Context, start: Long, end: Long, ledgerId: Long): List<Transaction> {
        return try {
            AppDatabase.getDatabase(appCtx).transactionDao().getFilteredTransactionsByLedgerSync(
                start, end, null, null, null, null, null, ledgerId
            ).orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun computeStatsModel(mode: Int, periodDate: LocalDate, rawTx: List<Transaction>): StatsPageUiModel {
        val zone = ZoneId.systemDefault()
        val targetYear = periodDate.year
        val targetMonth = periodDate.monthValue
        val maxX: Int
        val suffix: String
        val customLabels: Array<String>?
        var startOfWeek: LocalDate? = null
        var endOfWeek: LocalDate? = null
        when (mode) {
            0 -> {
                maxX = 12; suffix = "月"; customLabels = null
            }
            2 -> {
                maxX = 7; suffix = ""; customLabels = arrayOf("", "周一", "周二", "周三", "周四", "周五", "周六", "周日")
                startOfWeek = periodDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                endOfWeek = periodDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
            }
            else -> {
                maxX = periodDate.lengthOfMonth(); suffix = "日"; customLabels = null
            }
        }

        val incomeMap = HashMap<Int, Double>()
        val expenseMap = HashMap<Int, Double>()
        val expensePieCats = HashMap<String, Double>()
        val incomePieCats = HashMap<String, Double>()
        var totalExpense = 0.0
        var totalIncome = 0.0
        var overtimeTotal = 0.0
        var overtimeCount = 0
        val expenseList = ArrayList<Transaction>()
        val placeCountMap = HashMap<String, Int>()
        val placeSumMap = HashMap<String, Double>()
        val tagCountMap = HashMap<String, Int>()
        val tagSumMap = HashMap<String, Double>()
        val yearDailyMap = if (mode == 0) HashMap<LocalDate, Double>() else emptyMap()
        var yearMaxDay = 0.0
        val slotSums = DoubleArray(4)
        val slotCounts = IntArray(4)
        val accountSumMap = HashMap<Int, Double>()
        val accountCountMap = HashMap<Int, Int>()
        val tierCounts = IntArray(5)
        val tierSums = DoubleArray(5)
        var fp = 1125899906842597L

        for (t in rawTx) {
            if (!t.isSettled || t.type == 2 || "资产互转" == t.category) continue
            fp = fp * 31L + t.id
            fp = fp * 31L + t.date
            fp = fp * 31L + java.lang.Double.doubleToLongBits(t.amount)
            fp = fp * 31L + java.lang.Double.doubleToLongBits(t.effectiveAmount)
            fp = fp * 31L + t.type
            fp = fp * 31L + (t.category?.hashCode() ?: 0)
            fp = fp * 31L + (t.remark?.hashCode() ?: 0)
            fp = fp * 31L + (t.tags?.hashCode() ?: 0)
            val zdt = Instant.ofEpochMilli(t.date).atZone(zone)
            val d = zdt.toLocalDate()
            val idx = when (mode) {
                0 -> if (d.year == targetYear) d.monthValue else -1
                1 -> if (d.year == targetYear && d.monthValue == targetMonth) d.dayOfMonth else -1
                else -> if (startOfWeek != null && endOfWeek != null && !d.isBefore(startOfWeek) && !d.isAfter(endOfWeek)) {
                    d.dayOfWeek.value
                } else -1
            }

            if (t.type == 1) {
                val incAmt = com.example.budgetapp.util.ExchangeRateManager.convertToDefaultCurrencyIfNeeded(
                    activity, t.amount, t.currencySymbol
                )
                if ("加班" == t.category) {
                    overtimeTotal += incAmt
                    overtimeCount++
                } else {
                    totalIncome += incAmt
                    if (idx != -1) {
                        incomeMap[idx] = (incomeMap[idx] ?: 0.0) + incAmt
                        val cat = t.category ?: "其他"
                        incomePieCats[cat] = (incomePieCats[cat] ?: 0.0) + incAmt
                    }
                }
            } else if (t.type == 0) {
                val eff = com.example.budgetapp.util.ExchangeRateManager.convertToDefaultCurrencyIfNeeded(
                    activity, t.effectiveAmount, t.currencySymbol
                )
                totalExpense += eff
                if (idx != -1) {
                    expenseMap[idx] = (expenseMap[idx] ?: 0.0) + eff
                    val cat = t.category ?: "其他"
                    expensePieCats[cat] = (expensePieCats[cat] ?: 0.0) + eff
                }
                if (eff > 0.004) {
                    expenseList.add(t)
                    accountSumMap[t.assetId] = (accountSumMap[t.assetId] ?: 0.0) + eff
                    accountCountMap[t.assetId] = (accountCountMap[t.assetId] ?: 0) + 1
                    val tierIdx = when {
                        eff <= 20.0 -> 0
                        eff <= 50.0 -> 1
                        eff <= 150.0 -> 2
                        eff <= 500.0 -> 3
                        else -> 4
                    }
                    tierCounts[tierIdx]++
                    tierSums[tierIdx] += eff
                    val place = extractMerchantName(t)
                    if (place.isNotEmpty()) {
                        placeCountMap[place] = (placeCountMap[place] ?: 0) + 1
                        placeSumMap[place] = (placeSumMap[place] ?: 0.0) + eff
                    }
                    if (mode == 0 && yearDailyMap is HashMap<LocalDate, Double>) {
                        val next = (yearDailyMap[d] ?: 0.0) + eff
                        yearDailyMap[d] = next
                        if (next > yearMaxDay) yearMaxDay = next
                    } else if (mode != 0) {
                        val hour = zdt.hour
                        val sIdx = when {
                            hour in 5..10 -> 0
                            hour in 11..14 -> 1
                            hour in 15..21 -> 2
                            else -> 3
                        }
                        slotSums[sIdx] += eff
                        slotCounts[sIdx]++
                    }
                }
            }

            if (t.hasTags()) {
                val tagList = TagManager.parseTags(t.tags)
                val contribution = if (t.type == 0) {
                    com.example.budgetapp.util.ExchangeRateManager.convertToDefaultCurrencyIfNeeded(
                        activity, t.effectiveAmount, t.currencySymbol
                    )
                } else 0.0
                for (tg in tagList) {
                    tagCountMap[tg] = (tagCountMap[tg] ?: 0) + 1
                    tagSumMap[tg] = (tagSumMap[tg] ?: 0.0) + contribution
                }
            }
        }

        val topExpenses = expenseList.sortedByDescending {
            com.example.budgetapp.util.ExchangeRateManager.convertToDefaultCurrencyIfNeeded(
                activity, it.effectiveAmount, it.currencySymbol
            )
        }.take(5)
        val topPlaces = placeCountMap.keys
            .sortedWith(compareByDescending<String> { placeCountMap[it] ?: 0 }.thenByDescending { placeSumMap[it] ?: 0.0 })
            .take(5)
            .map { StatsPlaceItem(it, placeCountMap[it] ?: 0, placeSumMap[it] ?: 0.0) }
        val topTags = tagCountMap.keys
            .sortedWith(compareByDescending<String> { tagSumMap[it] ?: 0.0 }.thenByDescending { tagCountMap[it] ?: 0 })
            .take(5)
            .map { StatsTagItem(it, tagCountMap[it] ?: 0, tagSumMap[it] ?: 0.0) }

        val accountSpendMap = LinkedHashMap<Int, Pair<Double, Int>>()
        for ((aid, sum) in accountSumMap) {
            accountSpendMap[aid] = sum to (accountCountMap[aid] ?: 0)
        }
        val tierLabels = arrayOf("≤20", "20~50", "50~150", "150~500", ">500")
        val totalTierCount = tierCounts.sum().coerceAtLeast(1)
        val totalTierSum = tierSums.sum().coerceAtLeast(0.001)
        val amountTiers = List(5) { i ->
            StatsAmountTierItem(
                label = tierLabels[i],
                count = tierCounts[i],
                amount = tierSums[i],
                countRatio = tierCounts[i].toFloat() / totalTierCount.toFloat(),
                amountRatio = (tierSums[i] / totalTierSum).toFloat().coerceIn(0f, 1f)
            )
        }

        return StatsPageUiModel(
            mode = mode,
            periodDate = periodDate,
            maxX = maxX,
            suffix = suffix,
            customLabels = customLabels,
            incomeMap = incomeMap,
            expenseMap = expenseMap,
            expenseSlices = buildPieSlices(expensePieCats, totalExpense),
            incomeSlices = buildPieSlices(incomePieCats, totalIncome),
            totalExpense = totalExpense,
            totalIncome = totalIncome,
            overtimeTotal = overtimeTotal,
            overtimeCount = overtimeCount,
            topExpenses = topExpenses,
            topPlaces = topPlaces,
            topTags = topTags,
            accountSpendMap = accountSpendMap,
            amountTiers = amountTiers,
            yearDailyMap = yearDailyMap,
            yearMaxDay = yearMaxDay,
            slotSums = slotSums.toList(),
            slotCounts = slotCounts.toList(),
            billCount = rawTx.count { it.isSettled && it.type != 2 && "资产互转" != it.category },
            fingerprint = fp
        )
    }

    private fun computeSixPeriodCombo(
        appCtx: Context,
        mode: Int,
        endPeriodDate: LocalDate,
        ledgerId: Long
    ): List<StatsSixPeriodPoint> {
        val zone = ZoneId.systemDefault()
        val buckets = ArrayList<Triple<String, Long, Long>>(6)
        for (offset in -5L..0L) {
            val d = when (mode) {
                0 -> endPeriodDate.plusYears(offset)
                2 -> endPeriodDate.plusWeeks(offset)
                else -> endPeriodDate.plusMonths(offset)
            }
            val startD: LocalDate
            val endD: LocalDate
            val label: String
            when (mode) {
                0 -> {
                    startD = d.withDayOfYear(1)
                    endD = d.withDayOfYear(d.lengthOfYear())
                    label = "${d.year}年"
                }
                2 -> {
                    startD = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    endD = d.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                    label = "${startD.monthValue}/${startD.dayOfMonth}"
                }
                else -> {
                    startD = d.withDayOfMonth(1)
                    endD = d.withDayOfMonth(d.lengthOfMonth())
                    label = "${d.monthValue}月"
                }
            }
            val sMs = startD.atStartOfDay(zone).toInstant().toEpochMilli()
            val eMs = endD.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
            buckets.add(Triple(label, sMs, eMs))
        }
        val windowStart = buckets.first().second
        val windowEnd = buckets.last().third
        val allTx = queryRangeSync(appCtx, windowStart, windowEnd, ledgerId)
        val incArr = DoubleArray(6)
        val expArr = DoubleArray(6)
        for (t in allTx) {
            if (!t.isSettled || t.type == 2 || "资产互转" == t.category) continue
            for (i in 0 until 6) {
                if (t.date >= buckets[i].second && t.date <= buckets[i].third) {
                    if (t.type == 1 && "加班" != t.category) {
                        incArr[i] += com.example.budgetapp.util.ExchangeRateManager.convertToDefaultCurrencyIfNeeded(
                            appCtx, t.amount, t.currencySymbol
                        )
                    } else if (t.type == 0) {
                        expArr[i] += com.example.budgetapp.util.ExchangeRateManager.convertToDefaultCurrencyIfNeeded(
                            appCtx, t.effectiveAmount, t.currencySymbol
                        )
                    }
                    break
                }
            }
        }
        return List(6) { i ->
            val inc = incArr[i]
            val exp = expArr[i]
            val rate = if (inc > 0.004) ((inc - exp) / inc).toFloat() else null
            StatsSixPeriodPoint(label = buckets[i].first, income = inc, expense = exp, savingsRate = rate)
        }
    }

    private fun buildPieSlices(catMap: Map<String, Double>, total: Double): List<PieSliceModel> {
        if (catMap.isEmpty() || total <= 0.004) return emptyList()
        val sorted = catMap.entries.filter { it.value > 0.004 }.sortedByDescending { it.value }
        val main = ArrayList<PieSliceModel>()
        val mergedNames = ArrayList<String>()
        var mergedSum = 0.0

        sorted.forEachIndexed { idx, entry ->
            val ratio = (entry.value / total).toFloat()
            if (main.size < 8 && (ratio >= 0.025f || sorted.size <= 8)) {
                main.add(
                    PieSliceModel(
                        label = entry.key,
                        amount = entry.value,
                        ratio = ratio,
                        color = STATS_PIE_PALETTE[main.size % (STATS_PIE_PALETTE.size - 1)]
                    )
                )
            } else {
                mergedNames.add(entry.key)
                mergedSum += entry.value
            }
        }
        if (mergedNames.isNotEmpty() && mergedSum > 0.004) {
            main.add(
                PieSliceModel(
                    label = if (mergedNames.size == 1) mergedNames[0] else "其他",
                    amount = mergedSum,
                    ratio = (mergedSum / total).toFloat(),
                    color = STATS_PIE_PALETTE.last(),
                    mergedCategories = if (mergedNames.size > 1) mergedNames else null
                )
            )
        }
        return main
    }

    private fun extractMerchantName(t: Transaction): String {
        val raw = if (!t.remark.isNullOrBlank()) t.remark.trim() else t.note?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        var cleaned = LEADING_TIME_PREFIX.matcher(raw).replaceFirst("").trim()
        cleaned = cleaned.replaceFirst(Regex("\\s*[（(]总金额[^）)]*[）)]\\s*$"), "").trim()
        if (cleaned.startsWith("AA·")) {
            val parts = cleaned.split("·")
            if (parts.size == 3 && parts[1] == parts[2]) {
                cleaned = "${parts[0]}·${parts[1]}"
            }
        }
        if (cleaned.isEmpty() || cleaned == "平账" || cleaned == "资产互转" || cleaned == "自动续费") {
            return ""
        }
        return cleaned
    }

    private fun formatMomDelta(prefix: String, current: Double, prev: Double?): String? {
        if (prev == null || prev <= 0.004) return null
        val pct = ((current - prev) / prev) * 100.0
        val sign = if (pct >= 0.0) "+" else ""
        return String.format(Locale.CHINA, "%s %s%.1f%%", prefix, sign, pct)
    }

    private fun dateForPosition(mode: Int, anchor: LocalDate, position: Int): LocalDate {
        val offset = (position - STATS_CENTER_PAGE).toLong()
        return when (mode) {
            0 -> anchor.plusYears(offset)
            2 -> anchor.plusWeeks(offset)
            else -> anchor.plusMonths(offset)
        }
    }

    private fun computeTimeRange(mode: Int, anchor: LocalDate, position: Int): Pair<Long, Long> {
        val targetDate = dateForPosition(mode, anchor, position)
        val zone = ZoneId.systemDefault()
        val startDate: LocalDate
        val endDate: LocalDate
        when (mode) {
            0 -> {
                startDate = targetDate.withDayOfYear(1)
                endDate = targetDate.withDayOfYear(targetDate.lengthOfYear())
            }
            2 -> {
                startDate = targetDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                endDate = targetDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
            }
            else -> {
                startDate = targetDate.withDayOfMonth(1)
                endDate = targetDate.withDayOfMonth(targetDate.lengthOfMonth())
            }
        }
        val startMs = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = endDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        return startMs to endMs
    }

    private fun applyAmortizeIfNeeded(
        appCtx: Context,
        raw: List<Transaction>,
        mode: Int,
        periodDate: LocalDate,
        ledgerId: Long,
        amortize: Boolean,
    ): List<Transaction> {
        if (!amortize || mode == 2) return raw
        val amortizedAll = try {
            AppDatabase.getDatabase(appCtx)
                .transactionDao()
                .getAmortizedExpenseTransactionsByLedgerSync(ledgerId)
                .orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
        return AmortizationHelper.applyAmortizationView(raw, amortizedAll, mode, periodDate)
    }

    private fun cacheKeyFor(
        ledgerId: Long,
        mode: Int,
        anchor: LocalDate,
        position: Int,
        amortize: Boolean = isAmortizeViewEnabled,
    ): String {
        val range = computeTimeRange(mode, anchor, position)
        val amortizeFlag = if (mode != 2 && amortize) 1 else 0
        return "$ledgerId|$mode|$amortizeFlag|${range.first}|${range.second}"
    }

    private fun formatCompactPeriodTitle(mode: Int, date: LocalDate): String = when (mode) {
        0 -> date.format(DateTimeFormatter.ofPattern("yyyy年"))
        2 -> {
            val wf = WeekFields.of(Locale.CHINA)
            String.format(
                Locale.CHINA,
                "%s 第%d周",
                date.format(DateTimeFormatter.ofPattern("yyyy年M月")),
                date.get(wf.weekOfMonth())
            )
        }
        else -> date.format(DateTimeFormatter.ofPattern("yyyy年MM月"))
    }

    private fun formatWeekRangeLines(date: LocalDate): Pair<String, String> {
        val wf = WeekFields.of(Locale.CHINA)
        val title = String.format(
            Locale.CHINA,
            "%s 第%d周",
            date.format(DateTimeFormatter.ofPattern("yyyy年M月")),
            date.get(wf.weekOfMonth())
        )
        val start = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val end = date.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        val mdFmt = DateTimeFormatter.ofPattern("M月d日")
        return title to "${start.format(mdFmt)} - ${end.format(mdFmt)}"
    }
}
