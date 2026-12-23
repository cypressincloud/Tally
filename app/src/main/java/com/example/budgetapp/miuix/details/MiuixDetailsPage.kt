package com.example.budgetapp.miuix.details

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import com.example.budgetapp.R
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.BudgetMiuixTheme
import com.example.budgetapp.miuix.CardSourceBounds
import com.example.budgetapp.miuix.LocalMiuixGlassRefreshTick
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_SIZE_SP
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_WEIGHT
import com.example.budgetapp.miuix.MiuixDateDetailActivity
import com.example.budgetapp.miuix.MiuixDatePickerHelper
import com.example.budgetapp.miuix.MiuixDialogHelper
import com.example.budgetapp.miuix.MiuixModuleContentTopSpacing
import com.example.budgetapp.miuix.MiuixModuleDialogsHelper
import com.example.budgetapp.miuix.MiuixModuleTitleOpticalOffsetY
import com.example.budgetapp.miuix.MiuixModuleTitleStartPadding
import com.example.budgetapp.miuix.MiuixModuleTopBarContentOffset
import com.example.budgetapp.miuix.MiuixModuleTopBarHeight
import com.example.budgetapp.miuix.MiuixRecordEditorActivity
import com.example.budgetapp.miuix.MiuixSlidingTabRow
import com.example.budgetapp.miuix.MiuixSubPageCard
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarActionIconSize
import com.example.budgetapp.miuix.MiuixTopBarActionSize
import com.example.budgetapp.miuix.MiuixTopBarActionSpacing
import com.example.budgetapp.miuix.MiuixViewStyler
import com.example.budgetapp.miuix.MiuixWallpaperGlass
import com.example.budgetapp.miuix.miuixLiveGlass
import com.example.budgetapp.ui.AiChatActivity
import com.example.budgetapp.ui.DetailsPeriodPagerAdapter
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.util.HapticUtils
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
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.ChevronBackward
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Filter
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
import kotlin.math.roundToInt

private const val DETAILS_CENTER_PAGE = 5000
private const val DETAILS_TOTAL_PAGES = 10000

@Immutable
private data class DetailsFilterState(
    val type: Int? = null,
    val minAmount: Float? = null,
    val maxAmount: Float? = null,
    val keyword: String? = null,
    val assetName: String? = null,
    val startTime: Long? = null,
    val endTime: Long? = null,
    val reimburseFilter: Int? = null,
    val tagFilter: String? = null,
) {
    val isActive: Boolean
        get() = type != null || minAmount != null || maxAmount != null ||
            !keyword.isNullOrBlank() || !assetName.isNullOrBlank() ||
            startTime != null || endTime != null ||
            reimburseFilter != null || !tagFilter.isNullOrBlank()

    val isGlobalFilter: Boolean
        get() = startTime != null || endTime != null || !keyword.isNullOrBlank() ||
            !tagFilter.isNullOrBlank() || reimburseFilter != null

    fun signature(): String =
        "$type|$minAmount|$maxAmount|${keyword.orEmpty()}|${assetName.orEmpty()}|$startTime|$endTime|$reimburseFilter|${tagFilter.orEmpty()}"

    fun toFilterSpec(): DetailsPeriodPagerAdapter.FilterSpec = DetailsPeriodPagerAdapter.FilterSpec().also {
        it.type = type
        it.minAmount = minAmount
        it.maxAmount = maxAmount
        it.keyword = keyword
        it.assetName = assetName
        it.startTime = startTime
        it.endTime = endTime
        it.reimburseFilter = reimburseFilter
        it.tagFilter = tagFilter
    }
}

@Immutable
private data class DayTransactionGroup(
    val dayKey: String,
    val headerText: String,
    val transactions: List<Transaction>,
)

@Immutable
private data class DetailsPageUiModel(
    val groups: List<DayTransactionGroup> = emptyList(),
    val billCount: Int = 0,
    val totalIncome: Double = 0.0,
    val totalExpense: Double = 0.0,
    val fingerprint: Long = 0L,
)

/**
 * 纯 Jetpack Compose + Miuix 实现的「明细」主模块：
 * - 顶栏左标题随上滑收起控制区平滑切换为当前周期，右侧为筛选与快捷记账圆按钮；
 * - 顶部控制区（年/月/周 + 周期导航 + 统计摘要）通过 NestedScroll 随列表上滑平滑折叠；
 * - 周期页使用 HorizontalPager + 后台 LRU 预取相邻页 + 当前页 LiveData 实时联动；
 * - 同日账单合并进同一张 MiuixSubPageCard（单次毛玻璃采样无接缝），每行独立记录坐标实现一镜到底编辑转场。
 */
class MiuixDetailsPage(
    private val activity: Activity,
    private val viewModel: FinanceViewModel,
) {
    private val appPrefs = activity.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    private val detailsPrefs = activity.getSharedPreferences("details_prefs", Context.MODE_PRIVATE)

    private var refreshRevision by mutableIntStateOf(0)
    private var lastUiPrefsSignature: String = ""
    private val glassRefreshTick = mutableIntStateOf(0)
    private var currentMode by mutableIntStateOf(detailsPrefs.getInt("details_time_mode", 1).coerceIn(0, 2))
    private var anchorDate by mutableStateOf(LocalDate.now())
    private var activePeriodDate by mutableStateOf(LocalDate.now())
    private var filterState by mutableStateOf(DetailsFilterState())
    private var isHeaderCollapsed by mutableStateOf(false)
    private var topBarScrollProgress by mutableFloatStateOf(0f)
    private var showQuickButton by mutableStateOf(appPrefs.getBoolean("details_quick_button", true))
    private var pagerResetNonce by mutableIntStateOf(0)

    // 统一可观察缓存：Room LiveData 与后台预取共同写入同一张表，HorizontalPager 内不再切换数据分支，彻底消除翻页闪烁
    private val pageModels = mutableStateMapOf<String, DetailsPageUiModel>()

    private fun putPageModel(key: String, model: DetailsPageUiModel) {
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
        // 底层：全屏内容 + Haze 渐进模糊背景条
        val contentCompose = ComposeView(activity).apply {
            consumeWindowInsets = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                CompositionLocalProvider(LocalMiuixGlassRefreshTick provides glassRefreshTick) {
                    BudgetMiuixTheme { DetailsRootScreen() }
                }
            }
        }
        // 顶层：独立标题与右侧按钮（R.id.tv_top_title），确保 MainActivity 切换 Tab 时标题栏固定不平移
        val topBarCompose = ComposeView(activity).apply {
            id = R.id.tv_top_title
            consumeWindowInsets = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                CompositionLocalProvider(LocalMiuixGlassRefreshTick provides glassRefreshTick) {
                    BudgetMiuixTheme { DetailsFloatingTopBar() }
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
        val unifiedRemark = ThemeConfig.isUnifiedRemarkMode(activity)
        val singleLine = ThemeConfig.isSingleLineRemarkEnabled(activity)
        return "$isCustomBg|$useLightBare|$isDark|$topBarStyle|$showCurrency|$defaultSymbol|$unifiedRemark|$singleLine"
    }

    fun refresh() {
        showQuickButton = appPrefs.getBoolean("details_quick_button", true)
        // 不清空 pageModels：Room LiveData 已实时联动数据变更，返回页面时直接保持原列表不闪白重载
        val sig = computeUiPrefsSignature()
        if (lastUiPrefsSignature.isNotEmpty() && sig != lastUiPrefsSignature) {
            refreshRevision++
        }
        lastUiPrefsSignature = sig
        glassRefreshTick.intValue++
        view.post { glassRefreshTick.intValue++ }
    }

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
    private fun DetailsRootScreen() {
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
        val unifiedRemarkMode = remember(refreshRevision) { ThemeConfig.isUnifiedRemarkMode(activity) }
        val singleLineRemark = remember(refreshRevision) { ThemeConfig.isSingleLineRemarkEnabled(activity) }

        val allAssets by viewModel.allAssets.observeAsState(emptyList())
        val assetMap = remember(allAssets) {
            allAssets.orEmpty().associateBy { it.id }
        }
        val effectiveLedgerId by viewModel.effectiveLedgerId.observeAsState(LedgerManager.getEffectiveLedgerId(activity))
        val ledgerId = effectiveLedgerId ?: LedgerManager.TOTAL_LEDGER_ID

        LaunchedEffect(ledgerId) {
            pageModels.clear()
        }

        val isGlobal = filterState.isGlobalFilter
        val pageCount = if (isGlobal) 1 else DETAILS_TOTAL_PAGES
        val initialPage = if (isGlobal) 0 else DETAILS_CENTER_PAGE

        val pagerState = rememberPagerState(
            initialPage = initialPage,
            pageCount = { pageCount }
        )

        LaunchedEffect(currentMode, anchorDate, isGlobal, pagerResetNonce) {
            val target = if (isGlobal) 0 else DETAILS_CENTER_PAGE
            if (pagerState.currentPage != target) {
                pagerState.scrollToPage(target)
            }
            activePeriodDate = if (isGlobal) anchorDate else dateForPosition(currentMode, anchorDate, target)
        }

        // 顶栏与控制区日期跟随 currentPage 立即刷新，保持轻快跟手
        LaunchedEffect(pagerState.currentPage, currentMode, anchorDate, isGlobal) {
            activePeriodDate = if (isGlobal) {
                anchorDate
            } else {
                dateForPosition(currentMode, anchorDate, pagerState.currentPage)
            }
        }

        // 仅在翻页静止后（settledPage）切换 Room LiveData 观察与相邻页预取，彻底消除左右滑动中途掉帧卡顿
        val settledPos = pagerState.settledPage
        val currentRange = remember(currentMode, anchorDate, settledPos, filterState) {
            computeTimeRange(currentMode, anchorDate, settledPos, filterState)
        }
        val currentLive = remember(currentRange.first, currentRange.second, filterState, ledgerId) {
            viewModel.getFilteredTransactions(
                currentRange.first,
                currentRange.second,
                filterState.type,
                filterState.minAmount,
                filterState.maxAmount,
                filterState.keyword,
                filterState.assetName
            )
        }
        val settledCacheKey = remember(ledgerId, currentMode, anchorDate, settledPos, filterState) {
            cacheKeyFor(ledgerId, currentMode, anchorDate, settledPos, filterState)
        }

        // 用 DisposableEffect 绑定每个周期专属的 LiveData，避免 observeAsState 残留上一页旧数据覆盖新页导致闪烁
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(currentLive, settledCacheKey, lifecycleOwner) {
            var pendingJob: Job? = null
            val observer = Observer<List<Transaction>?> { raw ->
                if (raw == null) return@Observer
                pendingJob?.cancel()
                pendingJob = scope.launch {
                    val built = withContext(Dispatchers.Default) {
                        buildPageUiModel(raw, filterState)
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

        LaunchedEffect(settledPos, currentMode, anchorDate, filterState, ledgerId) {
            if (isGlobal) return@LaunchedEffect
            val appCtx = activity.applicationContext
            // 1. 预取当前模式左右相邻页
            for (neighbor in listOf(settledPos - 1, settledPos + 1)) {
                if (neighbor !in 0 until DETAILS_TOTAL_PAGES) continue
                val key = cacheKeyFor(ledgerId, currentMode, anchorDate, neighbor, filterState)
                if (pageModels.containsKey(key)) continue
                val built = withContext(Dispatchers.IO) {
                    val range = computeTimeRange(currentMode, anchorDate, neighbor, filterState)
                    val list = try {
                        AppDatabase.getDatabase(appCtx).transactionDao().getFilteredTransactionsByLedgerSync(
                            range.first,
                            range.second,
                            filterState.type,
                            filterState.minAmount,
                            filterState.maxAmount,
                            filterState.keyword,
                            filterState.assetName,
                            ledgerId
                        ).orEmpty()
                    } catch (_: Throwable) {
                        emptyList()
                    }
                    buildPageUiModel(list, filterState)
                }
                putPageModel(key, built)
            }
            // 2. 预热另外两个时间维度（年/月/周）的当前周期，切换维度时 0ms 命中零闪烁
            val curDate = dateForPosition(currentMode, anchorDate, settledPos)
            for (otherMode in 0..2) {
                if (otherMode == currentMode) continue
                val key = cacheKeyFor(ledgerId, otherMode, curDate, DETAILS_CENTER_PAGE, filterState)
                if (pageModels.containsKey(key)) continue
                val built = withContext(Dispatchers.IO) {
                    val range = computeTimeRange(otherMode, curDate, DETAILS_CENTER_PAGE, filterState)
                    val list = try {
                        AppDatabase.getDatabase(appCtx).transactionDao().getFilteredTransactionsByLedgerSync(
                            range.first,
                            range.second,
                            filterState.type,
                            filterState.minAmount,
                            filterState.maxAmount,
                            filterState.keyword,
                            filterState.assetName,
                            ledgerId
                        ).orEmpty()
                    } catch (_: Throwable) {
                        emptyList()
                    }
                    buildPageUiModel(list, filterState)
                }
                putPageModel(key, built)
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

        LaunchedEffect(currentMode, anchorDate, isGlobal, pagerResetNonce) {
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
                    // 上滑时先平滑收起顶部控制区，收起完毕后交给 LazyColumn 继续滚进顶栏模糊层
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
                    // 列表滚回顶部后继续下拉时，平滑展开顶部控制区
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
            // 内容层铺满全屏（从 y=0 开始）作为 Haze 模糊源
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
                    beyondViewportPageCount = 1,
                    userScrollEnabled = !isGlobal
                ) { page ->
                    val pageListState = rememberLazyListState()
                    val isSettledPage = page == settledPos
                    val key = cacheKeyFor(ledgerId, currentMode, anchorDate, page, filterState)
                    val pageModel = pageModels[key]

                    // 当前静止页实时上报滚动位置；左右相邻页在离屏时自动对齐同一纵向滚动位置，实现无缝横滑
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
                        val built = withContext(Dispatchers.IO) {
                            val range = computeTimeRange(currentMode, anchorDate, page, filterState)
                            val list = try {
                                AppDatabase.getDatabase(appCtx).transactionDao().getFilteredTransactionsByLedgerSync(
                                    range.first,
                                    range.second,
                                    filterState.type,
                                    filterState.minAmount,
                                    filterState.maxAmount,
                                    filterState.keyword,
                                    filterState.assetName,
                                    ledgerId
                                ).orEmpty()
                            } catch (_: Throwable) {
                                emptyList()
                            }
                            buildPageUiModel(list, filterState)
                        }
                        if (!pageModels.containsKey(key)) {
                            putPageModel(key, built)
                        }
                    }

                    DetailsTransactionList(
                        listState = pageListState,
                        model = pageModel,
                        assetMap = assetMap,
                        showCurrency = showCurrency,
                        unifiedRemarkMode = unifiedRemarkMode,
                        singleLineRemark = singleLineRemark,
                        dayHeaderColor = bareSecondaryColor,
                        dayHeaderShadow = bareShadow,
                        topPadding = topBarTotalHeight,
                        headerSpacerHeight = visibleHeaderHeightDp,
                        bottomPadding = listBottomPadding,
                        onTransactionClick = { tx, bounds ->
                            handleTransactionClick(tx, bounds)
                        }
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

                    val currentHeaderKey = cacheKeyFor(
                        ledgerId, currentMode, anchorDate, pagerState.currentPage, filterState
                    )
                    val headerSummary = pageModels[currentHeaderKey] ?: pageModels[settledCacheKey] ?: DetailsPageUiModel()
                    DetailsControlsHeader(
                        mode = selectedModeTab,
                        periodDate = activePeriodDate,
                        filter = filterState,
                        summary = headerSummary,
                        showCurrency = showCurrency,
                        defaultSymbol = defaultSymbol,
                        primaryTextColor = barePrimaryColor,
                        secondaryTextColor = bareSecondaryColor,
                        textShadow = bareShadow,
                        onSelectMode = { newMode ->
                            if (newMode != selectedModeTab) {
                                HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                selectedModeTab = newMode
                                detailsPrefs.edit().putInt("details_time_mode", newMode).apply()
                                val nextAnchor = activePeriodDate
                                val targetPos = if (isGlobal) 0 else DETAILS_CENTER_PAGE
                                val targetKey = cacheKeyFor(ledgerId, newMode, nextAnchor, targetPos, filterState)
                                scope.launch {
                                    // 若目标维度尚未命中缓存，先在后台准备好数据再切换内容，避免白屏闪烁
                                    if (!pageModels.containsKey(targetKey)) {
                                        val appCtx = activity.applicationContext
                                        val built = withContext(Dispatchers.IO) {
                                            val range = computeTimeRange(newMode, nextAnchor, targetPos, filterState)
                                            val list = try {
                                                AppDatabase.getDatabase(appCtx).transactionDao().getFilteredTransactionsByLedgerSync(
                                                    range.first,
                                                    range.second,
                                                    filterState.type,
                                                    filterState.minAmount,
                                                    filterState.maxAmount,
                                                    filterState.keyword,
                                                    filterState.assetName,
                                                    ledgerId
                                                ).orEmpty()
                                            } catch (_: Throwable) {
                                                emptyList()
                                            }
                                            buildPageUiModel(list, filterState)
                                        }
                                        putPageModel(targetKey, built)
                                    }
                                    if (selectedModeTab != newMode) return@launch
                                    anchorDate = nextAnchor
                                    currentMode = newMode
                                    activePeriodDate = nextAnchor
                                    if (pagerState.currentPage != targetPos) {
                                        pagerState.scrollToPage(targetPos)
                                    }
                                }
                            }
                        },
                        onPrev = {
                            if (!isGlobal && pagerState.currentPage > 0) {
                                HapticUtils.tap(hostView)
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                            }
                        },
                        onNext = {
                            if (!isGlobal && pagerState.currentPage < pageCount - 1) {
                                HapticUtils.tap(hostView)
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                            }
                        },
                        onPickDate = {
                            HapticUtils.tap(hostView)
                            val d = activePeriodDate
                            MiuixDatePickerHelper.showDatePicker(activity, d.year, d.monthValue, d.dayOfMonth) { y, m, day ->
                                val picked = LocalDate.of(y, m, day)
                                val targetPos = if (isGlobal) 0 else DETAILS_CENTER_PAGE
                                val targetKey = cacheKeyFor(ledgerId, currentMode, picked, targetPos, filterState)
                                scope.launch {
                                    if (!pageModels.containsKey(targetKey)) {
                                        val appCtx = activity.applicationContext
                                        val built = withContext(Dispatchers.IO) {
                                            val range = computeTimeRange(currentMode, picked, targetPos, filterState)
                                            val list = try {
                                                AppDatabase.getDatabase(appCtx).transactionDao().getFilteredTransactionsByLedgerSync(
                                                    range.first,
                                                    range.second,
                                                    filterState.type,
                                                    filterState.minAmount,
                                                    filterState.maxAmount,
                                                    filterState.keyword,
                                                    filterState.assetName,
                                                    ledgerId
                                                ).orEmpty()
                                            } catch (_: Throwable) {
                                                emptyList()
                                            }
                                            buildPageUiModel(list, filterState)
                                        }
                                        putPageModel(targetKey, built)
                                    }
                                    anchorDate = picked
                                    activePeriodDate = picked
                                    if (pagerState.currentPage != targetPos) {
                                        pagerState.scrollToPage(targetPos)
                                    }
                                }
                            }
                        },
                        onResetFilter = {
                            HapticUtils.tap(hostView)
                            filterState = DetailsFilterState()
                            pagerResetNonce++
                        }
                    )
                }
            }

            // 顶栏浮层：上滑时 Haze 25dp 渐进模糊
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
    private fun DetailsFloatingTopBar() {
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

        DetailsTopBar(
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
    private fun DetailsTopBarActionButton(
        imageVector: androidx.compose.ui.graphics.vector.ImageVector,
        contentDescription: String,
        scrollProgress: Float,
        isCustomBg: Boolean,
        isDark: Boolean,
        onClick: () -> Unit,
        onLongClick: (() -> Unit)? = null,
    ) {
        val colors = MiuixTheme.colorScheme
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
                onClick = onClick,
                onLongClick = onLongClick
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
    private fun DetailsTopBar(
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
        val titleText = if (collapsed) {
            if (filterState.isGlobalFilter) "筛选结果" else formatCompactPeriodTitle(currentMode, activePeriodDate)
        } else {
            "明细"
        }

        Box(
            modifier = modifier
                .statusBarsPadding()
                .height(MiuixModuleTopBarHeight)
        ) {
            // 标题过渡：1:1 复刻统计页克制动效——原位 6dp 轻滑淡出(110ms) 后在目标位置 6dp 轻滑淡入(140ms)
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
                label = "detailsTopTitle"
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

            // 右侧操作按钮固定在右侧
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset(y = MiuixModuleTopBarContentOffset)
                    .padding(end = MiuixTopBarActionEdgePadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MiuixTopBarActionSpacing)
            ) {
                Box {
                    DetailsTopBarActionButton(
                        imageVector = MiuixIcons.Regular.Filter,
                        contentDescription = "筛选",
                        scrollProgress = scrollProgress,
                        isCustomBg = isCustomBg,
                        isDark = isDark,
                        onClick = {
                            HapticUtils.tap(hostView)
                            showFilterSheet()
                        }
                    )
                    if (filterState.isActive) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 5.dp, end = 5.dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(MiuixTheme.colorScheme.primary)
                        )
                    }
                }

                if (showQuickButton) {
                    DetailsTopBarActionButton(
                        imageVector = MiuixIcons.Regular.Add,
                        contentDescription = "记一笔",
                        scrollProgress = scrollProgress,
                        isCustomBg = isCustomBg,
                        isDark = isDark,
                        onClick = {
                            HapticUtils.tap(hostView)
                            handleQuickRecordClick()
                        },
                        onLongClick = {
                            HapticUtils.longPress(hostView)
                            openAiChat()
                        }
                    )
                }
            }
        }
    }

    @Composable
    private fun DetailsControlsHeader(
        mode: Int,
        periodDate: LocalDate,
        filter: DetailsFilterState,
        summary: DetailsPageUiModel,
        showCurrency: Boolean,
        defaultSymbol: String,
        primaryTextColor: Color,
        secondaryTextColor: Color,
        textShadow: Shadow?,
        onSelectMode: (Int) -> Unit,
        onPrev: () -> Unit,
        onNext: () -> Unit,
        onPickDate: () -> Unit,
        onResetFilter: () -> Unit,
    ) {
        val sym = if (showCurrency) defaultSymbol else ""
        val balance = summary.totalIncome - summary.totalExpense
        val expenseGreen = Color(MiuixViewStyler.resolveColor(activity, R.color.expense_green))
        val incomeRed = Color(MiuixViewStyler.resolveColor(activity, R.color.income_red))
        val primaryBlue = MiuixTheme.colorScheme.primary
        val summaryAnnotated = buildAnnotatedString {
            append("账单 ${summary.billCount} 条  支出 ")
            withStyle(SpanStyle(color = expenseGreen, fontWeight = FontWeight.Medium)) {
                append(String.format(Locale.CHINA, "%s%.2f", sym, summary.totalExpense))
            }
            append("  收入 ")
            withStyle(SpanStyle(color = incomeRed, fontWeight = FontWeight.Medium)) {
                append(String.format(Locale.CHINA, "%s%.2f", sym, summary.totalIncome))
            }
            append("  结余 ")
            withStyle(SpanStyle(color = primaryBlue, fontWeight = FontWeight.Medium)) {
                append(String.format(Locale.CHINA, "%s%.2f", sym, balance))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = MiuixModuleContentTopSpacing, bottom = 6.dp)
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
                if (!filter.isGlobalFilter) {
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
                } else {
                    Spacer(modifier = Modifier.width(12.dp))
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clickable(
                            enabled = !filter.isGlobalFilter,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onPickDate
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (!filter.isGlobalFilter && mode == 2) {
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
                            text = if (filter.isGlobalFilter) formatGlobalFilterLabel(filter) else formatDateRangeLabel(mode, periodDate),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryTextColor,
                            style = TextStyle(shadow = textShadow),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (!filter.isGlobalFilter) {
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
                } else {
                    Text(
                        text = "重置",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onResetFilter)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Text(
                text = summaryAnnotated,
                fontSize = 12.sp,
                color = secondaryTextColor,
                style = TextStyle(shadow = textShadow),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }

    @Composable
    private fun DetailsTransactionList(
        listState: LazyListState,
        model: DetailsPageUiModel?,
        assetMap: Map<Int, AssetAccount>,
        showCurrency: Boolean,
        unifiedRemarkMode: Boolean,
        singleLineRemark: Boolean,
        dayHeaderColor: Color,
        dayHeaderShadow: Shadow?,
        topPadding: androidx.compose.ui.unit.Dp,
        headerSpacerHeight: androidx.compose.ui.unit.Dp,
        bottomPadding: androidx.compose.ui.unit.Dp,
        onTransactionClick: (Transaction, CardSourceBounds?) -> Unit,
    ) {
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
                // 尚未加载完成时保持空白占位，避免闪现“暂无账单记录”
            } else if (model.groups.isEmpty()) {
                item(key = "empty_state") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 120.dp, bottom = 60.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "暂无账单记录",
                            fontSize = 14.sp,
                            color = dayHeaderColor.copy(alpha = 0.85f),
                            style = TextStyle(shadow = dayHeaderShadow)
                        )
                    }
                }
            } else {
                items(model.groups, key = { it.dayKey }) { group ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Text(
                            text = group.headerText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = dayHeaderColor,
                            style = TextStyle(shadow = dayHeaderShadow),
                            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
                        )
                        MiuixSubPageCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 16.dp
                        ) {
                            group.transactions.forEachIndexed { idx, tx ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        thickness = 0.5.dp,
                                        color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f)
                                    )
                                }
                                DetailsTransactionRow(
                                    tx = tx,
                                    assetMap = assetMap,
                                    showCurrency = showCurrency,
                                    unifiedRemarkMode = unifiedRemarkMode,
                                    singleLineRemark = singleLineRemark,
                                    onClick = { bounds -> onTransactionClick(tx, bounds) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun DetailsTransactionRow(
        tx: Transaction,
        assetMap: Map<Int, AssetAccount>,
        showCurrency: Boolean,
        unifiedRemarkMode: Boolean,
        singleLineRemark: Boolean,
        onClick: (CardSourceBounds?) -> Unit,
    ) {
        val colors = MiuixTheme.colorScheme
        val hostView = LocalView.current
        var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

        val isUnsettled = !tx.isSettled
        val grayColor = Color(0xFF9E9E9E)
        val primaryBlue = colors.primary
        val expenseGreen = Color(MiuixViewStyler.resolveColor(activity, R.color.expense_green))
        val incomeRed = Color(MiuixViewStyler.resolveColor(activity, R.color.income_red))
        val orangePending = Color(0xFFFF9500)

        val symbol = if (!tx.currencySymbol.isNullOrEmpty()) tx.currencySymbol else "¥"
        val shownAmount = if (tx.type == 0) tx.effectiveAmount else tx.amount
        val amountFormatted = String.format(Locale.CHINA, "%.2f", shownAmount)
        val displayAmount = if (showCurrency) "$symbol $amountFormatted" else amountFormatted
        val amountText = when (tx.type) {
            2 -> "⇄ $displayAmount"
            1 -> "+$displayAmount"
            else -> if (tx.hasReimbursement() && shownAmount <= 0.004) displayAmount else "-$displayAmount"
        }
        val amountColor = when {
            isUnsettled -> grayColor
            tx.type == 2 -> primaryBlue
            tx.type == 1 -> incomeRed
            tx.hasReimbursement() && tx.effectiveAmount <= 0.004 -> colors.onSurfaceVariantSummary
            else -> expenseGreen
        }

        val subLine = remember(tx, isUnsettled, showCurrency, symbol) {
            val reimburseBadge: Pair<String, Color>? = when {
                tx.type == 0 && tx.reimburseStatus == Transaction.REIMBURSE_PENDING -> {
                    val label = if (tx.hasReimbursement()) {
                        String.format(Locale.CHINA, "待报销·已抵%.2f", tx.reimbursedAmount)
                    } else {
                        "待报销"
                    }
                    label to orangePending
                }
                tx.hasReimbursement() -> {
                    val label = if (tx.effectiveAmount <= 0.004) {
                        String.format(Locale.CHINA, "已报销·原%.2f", tx.amount)
                    } else {
                        String.format(Locale.CHINA, "已抵%.2f·原%.2f", tx.reimbursedAmount, tx.amount)
                    }
                    label to primaryBlue
                }
                else -> null
            }

            val transferFeeBadge = if (tx.type == 2 && tx.transferFee > 0.004) {
                String.format(Locale.CHINA, "手续费 %s%.2f", if (showCurrency) symbol else "", tx.transferFee)
            } else {
                null
            }

            val tagList = TagManager.parseTags(tx.tags)
            if (tx.subCategory.isNullOrEmpty() && reimburseBadge == null && transferFeeBadge == null && tagList.isEmpty()) {
                null
            } else {
                buildAnnotatedString {
                    if (!tx.subCategory.isNullOrEmpty()) {
                        append(tx.subCategory)
                    }
                    if (transferFeeBadge != null) {
                        if (length > 0) append(" · ")
                        withStyle(SpanStyle(color = if (isUnsettled) grayColor else primaryBlue)) {
                            append(transferFeeBadge)
                        }
                    }
                    if (tagList.isNotEmpty()) {
                        val showCount = minOf(2, tagList.size)
                        for (i in 0 until showCount) {
                            if (length > 0) append(" ")
                            withStyle(SpanStyle(color = if (isUnsettled) grayColor else primaryBlue)) {
                                append("#${tagList[i]}")
                            }
                        }
                        if (tagList.size > 2) {
                            append(" +${tagList.size - 2}")
                        }
                    }
                    if (reimburseBadge != null) {
                        if (length > 0) append(" · ")
                        withStyle(SpanStyle(color = if (isUnsettled) grayColor else reimburseBadge.second)) {
                            append(reimburseBadge.first)
                        }
                    }
                }
            }
        }

        val noteText = remember(tx.date, tx.note, tx.remark, unifiedRemarkMode) {
            if (unifiedRemarkMode) {
                val timeStr = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(tx.date))
                val cleanRemark = ThemeConfig.extractEditableRemark(tx.note, tx.remark)
                if (cleanRemark.isEmpty()) timeStr else "$timeStr $cleanRemark"
            } else {
                tx.note.orEmpty()
            }
        }

        val assetAccount = assetMap[tx.assetId]
        val targetAssetAccount = if (tx.type == 2 && tx.targetAssetId > 0) assetMap[tx.targetAssetId] else null
        val assetDisplayName = when {
            assetAccount != null && targetAssetAccount != null && !targetAssetAccount.name.isNullOrEmpty() ->
                "${assetAccount.name} → ${targetAssetAccount.name}"
            assetAccount != null -> assetAccount.name
            else -> null
        }
        val hasRemarkOrPhoto = !tx.remark.isNullOrEmpty() || !tx.photoPath.isNullOrEmpty()
        val fallbackStatusColor = if (hasRemarkOrPhoto) expenseGreen else incomeRed
        val assetNameColor = when {
            isUnsettled -> grayColor
            assetAccount != null && unifiedRemarkMode -> Color(ThemeConfig.resolveAssetDisplayColor(activity, assetAccount))
            else -> fallbackStatusColor
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { rowCoords = it }
                .alpha(if (isUnsettled) 0.6f else 1f)
                .clickable(enabled = !isUnsettled) {
                    HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                    onClick(CardSourceBounds.fromLayoutCoordinates(rowCoords, 16f, hostView))
                }
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // 第一行：[一级分类] + [二级分类/手续费/#标签/报销]（同行右侧紧跟）  |  [金额]
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tx.category.orEmpty(),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isUnsettled) grayColor else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subLine != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = subLine,
                            fontSize = 12.sp,
                            color = if (isUnsettled) grayColor else colors.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = amountText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = amountColor,
                    maxLines = 1
                )
            }

            // 第二行：[备注]  |  [资产图标 + 资产名称 / 状态圆点]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = noteText,
                    fontSize = 12.sp,
                    color = if (isUnsettled) grayColor else colors.onSurfaceVariantSummary,
                    maxLines = if (singleLineRemark) 1 else Int.MAX_VALUE,
                    overflow = if (singleLineRemark) TextOverflow.Ellipsis else TextOverflow.Clip,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                if (assetAccount != null && !assetDisplayName.isNullOrEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (AssetIconHelper.hasSvgIcon(assetAccount.svgIcon)) {
                            AndroidView(
                                modifier = Modifier.size(16.dp),
                                factory = { ctx ->
                                    ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
                                },
                                update = { iv -> AssetIconHelper.bindSvgIcon(iv, assetAccount.svgIcon) }
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = assetDisplayName,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = assetNameColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(fallbackStatusColor)
                    )
                }
            }
        }
    }

    private fun handleTransactionClick(tx: Transaction, bounds: CardSourceBounds?) {
        val isTransfer = tx.type == 2 || "资产互转" == tx.category
        if (isTransfer) {
            val hostAct = activity as? FragmentActivity ?: return
            MiuixDialogHelper.showConfirmDialog(
                hostAct,
                "删除转移记录",
                "确定要删除这条资产转移记录吗？",
                "删除",
                "取消",
                true
            ) {
                viewModel.deleteTransaction(tx)
                Toast.makeText(activity, "转移记录已删除", Toast.LENGTH_SHORT).show()
            }
            return
        }
        MiuixRecordEditorActivity.startForEditFromBounds(activity, tx.id, bounds)
    }

    private fun handleQuickRecordClick() {
        val quickMode = appPrefs.getInt("quick_record_mode", 0)
        when (quickMode) {
            1 -> MiuixRecordEditorActivity.startForNew(activity, LocalDate.now())
            2 -> openAiChat()
            else -> MiuixDateDetailActivity.start(activity, LocalDate.now())
        }
    }

    private fun openAiChat() {
        val config = AiConfig.load(activity)
        if (config.isEnabledAndReady()) {
            activity.startActivity(Intent(activity, AiChatActivity::class.java))
        } else {
            Toast.makeText(
                activity,
                "请先在设置中启用 AI 记账，并至少填写 Base URL、API Key、文本模型。",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun showFilterSheet() {
        MiuixModuleDialogsHelper.showDetailsFilterSheet(
            activity,
            filterState.type,
            filterState.minAmount,
            filterState.maxAmount,
            filterState.keyword,
            filterState.assetName,
            filterState.startTime,
            filterState.endTime,
            filterState.reimburseFilter,
            filterState.tagFilter,
            object : MiuixModuleDialogsHelper.DetailsFilterCallback {
                override fun onApply(
                    type: Int?,
                    minAmount: Float?,
                    maxAmount: Float?,
                    category: String,
                    assetName: String,
                    startTime: Long?,
                    endTime: Long?,
                    reimburseFilter: Int?,
                    tagFilter: String?,
                ) {
                    filterState = DetailsFilterState(
                        type = type,
                        minAmount = minAmount,
                        maxAmount = maxAmount,
                        keyword = category.takeIf { it.isNotBlank() },
                        assetName = assetName.takeIf { it.isNotBlank() },
                        startTime = startTime,
                        endTime = endTime,
                        reimburseFilter = reimburseFilter,
                        tagFilter = tagFilter
                    )
                    pageModels.clear()
                    pagerResetNonce++
                }

                override fun onReset() {
                    filterState = DetailsFilterState()
                    pageModels.clear()
                    pagerResetNonce++
                }
            }
        )
    }

    private fun dateForPosition(mode: Int, anchor: LocalDate, position: Int): LocalDate {
        val offset = (position - DETAILS_CENTER_PAGE).toLong()
        return when (mode) {
            0 -> anchor.plusYears(offset)
            2 -> anchor.plusWeeks(offset)
            else -> anchor.plusMonths(offset)
        }
    }

    private fun computeTimeRange(
        mode: Int,
        anchor: LocalDate,
        position: Int,
        filter: DetailsFilterState,
    ): Pair<Long, Long> {
        if (filter.isGlobalFilter) {
            return (filter.startTime ?: 0L) to (filter.endTime ?: Long.MAX_VALUE)
        }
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

    private fun buildPageUiModel(raw: List<Transaction>, filter: DetailsFilterState): DetailsPageUiModel {
        val filtered = DetailsPeriodPagerAdapter.FilterSpec.applyExtraFilters(
            raw,
            filter.reimburseFilter,
            filter.tagFilter
        )
        if (filtered.isEmpty()) return DetailsPageUiModel()

        var income = 0.0
        var expense = 0.0
        var fp = 1125899906842597L
        val dayKeyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
        val dayHeaderFmt = SimpleDateFormat("yyyy年MM月dd日 EEEE", Locale.CHINA)
        val grouped = LinkedHashMap<String, Pair<String, MutableList<Transaction>>>()

        for (tx in filtered) {
            fp = fp * 31L + tx.id
            fp = fp * 31L + tx.date
            fp = fp * 31L + java.lang.Double.doubleToLongBits(tx.amount)
            fp = fp * 31L + java.lang.Double.doubleToLongBits(tx.effectiveAmount)
            fp = fp * 31L + tx.type
            fp = fp * 31L + tx.assetId
            fp = fp * 31L + (tx.category?.hashCode() ?: 0)
            fp = fp * 31L + (tx.subCategory?.hashCode() ?: 0)
            fp = fp * 31L + (tx.note?.hashCode() ?: 0)
            fp = fp * 31L + (tx.remark?.hashCode() ?: 0)
            fp = fp * 31L + (tx.tags?.hashCode() ?: 0)
            fp = fp * 31L + (if (tx.isSettled) 1L else 0L)
            fp = fp * 31L + (if (tx.hasReimbursement()) 1L else 0L)
            fp = fp * 31L + java.lang.Double.doubleToLongBits(tx.reimbursedAmount)
            if (tx.isSettled && tx.type != 2 && "资产互转" != tx.category) {
                if (tx.type == 1) income += tx.amount
                else if (tx.type == 0) expense += tx.effectiveAmount
            }
            val d = Date(tx.date)
            val key = dayKeyFmt.format(d)
            val entry = grouped.getOrPut(key) { dayHeaderFmt.format(d) to ArrayList() }
            entry.second.add(tx)
        }

        val groups = grouped.entries.map { (k, pair) ->
            DayTransactionGroup(dayKey = k, headerText = pair.first, transactions = pair.second)
        }
        return DetailsPageUiModel(
            groups = groups,
            billCount = filtered.size,
            totalIncome = income,
            totalExpense = expense,
            fingerprint = fp
        )
    }

    private fun cacheKeyFor(
        ledgerId: Long,
        mode: Int,
        anchor: LocalDate,
        position: Int,
        filter: DetailsFilterState,
    ): String {
        val range = computeTimeRange(mode, anchor, position, filter)
        return "$ledgerId|$mode|${range.first}|${range.second}|${filter.signature()}"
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

    private fun formatDateRangeLabel(mode: Int, date: LocalDate): String = when (mode) {
        0 -> date.format(DateTimeFormatter.ofPattern("yyyy年"))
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
        val subtitle = "${start.format(mdFmt)} - ${end.format(mdFmt)}"
        return title to subtitle
    }

    private fun formatGlobalFilterLabel(filter: DetailsFilterState): String {
        val parts = ArrayList<String>()
        if (!filter.keyword.isNullOrBlank()) parts.add("含“${filter.keyword}”")
        if (!filter.tagFilter.isNullOrBlank()) parts.add("#${filter.tagFilter}")
        if (filter.reimburseFilter == 1) parts.add("待报销")
        else if (filter.reimburseFilter == 2) parts.add("已报销")
        if (filter.startTime != null || filter.endTime != null) {
            val fmt = DateTimeFormatter.ofPattern("yy/MM/dd")
            val zone = ZoneId.systemDefault()
            val s = filter.startTime?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().format(fmt) } ?: "起始"
            val e = filter.endTime?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().format(fmt) } ?: "至今"
            parts.add("$s - $e")
        }
        return if (parts.isEmpty()) "全局筛选结果" else parts.joinToString(" · ")
    }
}
