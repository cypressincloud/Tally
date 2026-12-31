package com.example.budgetapp.miuix.budget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.budgetapp.R
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.Goal
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.BudgetMiuixTheme
import com.example.budgetapp.miuix.CardSourceBounds
import com.example.budgetapp.miuix.LocalMiuixGlassRefreshTick
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_SIZE_SP
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_WEIGHT
import com.example.budgetapp.miuix.MiuixDialogHelper
import com.example.budgetapp.miuix.MiuixModuleContentTopSpacing
import com.example.budgetapp.miuix.MiuixModuleDialogsHelper
import com.example.budgetapp.miuix.MiuixModuleTitleOpticalOffsetY
import com.example.budgetapp.miuix.MiuixModuleTitleStartPadding
import com.example.budgetapp.miuix.MiuixModuleTopBarContentOffset
import com.example.budgetapp.miuix.MiuixModuleTopBarHeight
import com.example.budgetapp.miuix.MiuixSlidingTabRow
import com.example.budgetapp.miuix.MiuixSubPageCard
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarActionSpacing
import com.example.budgetapp.miuix.MiuixTopBarCircleButton
import com.example.budgetapp.miuix.MiuixViewStyler
import com.example.budgetapp.miuix.MiuixWallpaperGlass
import com.example.budgetapp.ui.BudgetHistoryActivity
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.PrivacyMaskManager
import com.example.budgetapp.util.PrivacyMaskManager.privacyMaskDoubleTap
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

@Immutable
private data class BudgetHeaderUiState(
    val monthlyBudget: Float = 0f,
    val monthRemaining: Double = 0.0,
    val dailyAvailable: Double = 0.0,
    val hasBudget: Boolean = false,
)

@Immutable
private data class CategoryBudgetItem(
    val name: String,
    val limit: Float,
    val spent: Double,
)

/**
 * 纯 Jetpack Compose + Miuix 实现的「预算」主模块：
 * - 1:1 保留原 Miuix 视觉与交互（顶栏历史/添加目标、月结余汇总卡、详细预算/存储目标分段页）；
 * - 历史结余与分类进度全部在 Dispatchers.Default 异步计算，彻底消除主线程重算与 XML 套皮开销。
 */
class MiuixBudgetPage(
    private val activity: Activity,
    private val viewModel: FinanceViewModel,
) {
    private val prefs = activity.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    private var refreshRevision by mutableIntStateOf(0)
    private val glassRefreshTick = mutableIntStateOf(0)
    private var isDetailedEnabled by mutableStateOf(prefs.getBoolean("is_detailed_budget_enabled", false))

    val view: View = FrameLayout(activity).apply {
        tag = "miuix_compose_module_page"
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            // 与 MainActivity 底栏切换动画对接：使用 R.id.tv_top_title 让顶栏在切 Tab 时保持固定交叉过渡
            val topBarCompose = ComposeView(activity).apply {
                id = R.id.tv_top_title
                consumeWindowInsets = false
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    CompositionLocalProvider(LocalMiuixGlassRefreshTick provides glassRefreshTick) {
                        BudgetMiuixTheme { BudgetTopBar() }
                    }
                }
            }
            val contentCompose = ComposeView(activity).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    CompositionLocalProvider(LocalMiuixGlassRefreshTick provides glassRefreshTick) {
                        BudgetMiuixTheme { BudgetContent() }
                    }
                }
            }
            addView(topBarCompose, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(contentCompose, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        addView(column, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        // 注册毛玻璃重绘回调，确保 MainActivity 切页平移动画每一帧实时重采样壁纸模糊，不丢模糊
        MiuixWallpaperGlass.registerComposeGlassInvalidator(this) {
            glassRefreshTick.intValue++
        }
    }

    fun refresh() {
        isDetailedEnabled = prefs.getBoolean("is_detailed_budget_enabled", false)
        refreshRevision++
        glassRefreshTick.intValue++
        view.post { glassRefreshTick.intValue++ }
    }

    @Composable
    private fun BudgetTopBar() {
        val hostView = LocalView.current
        val isCustomBg = remember(refreshRevision) { ThemeConfig.isMiuixCustomBgActive(activity) }
        val useLightBare = remember(refreshRevision) {
            isCustomBg && MiuixWallpaperGlass.shouldUseLightBareText(activity)
        }
        val titleColor = if (isCustomBg) {
            if (useLightBare) Color.White else Color(0xFF1A1A1A)
        } else {
            MiuixTheme.colorScheme.onSurface
        }
        val barBg = if (isCustomBg) Color.Transparent else MiuixTheme.colorScheme.background

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(barBg)
                .statusBarsPadding()
                .height(MiuixModuleTopBarHeight)
                .privacyMaskDoubleTap(activity)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .offset(y = MiuixModuleTopBarContentOffset)
                    .padding(start = MiuixModuleTitleStartPadding, end = MiuixTopBarActionEdgePadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "预算",
                    fontSize = MIUIX_MODULE_TITLE_SIZE_SP.sp,
                    fontWeight = FontWeight(MIUIX_MODULE_TITLE_WEIGHT),
                    color = titleColor,
                    modifier = Modifier.offset(y = MiuixModuleTitleOpticalOffsetY)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MiuixTopBarActionSpacing)
                ) {
                    var historyBtnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    Box(modifier = Modifier.onGloballyPositioned { historyBtnCoords = it }) {
                        MiuixTopBarCircleButton(
                            imageVector = MiuixViewStyler.miuixHistoryIcon(),
                            contentDescription = "预算历史",
                            onClick = {
                                HapticUtils.tap(hostView)
                                val bounds = CardSourceBounds.fromLayoutCoordinates(historyBtnCoords, 21f, hostView, pinSnapshotInPlace = true)
                                val intent = Intent(activity, BudgetHistoryActivity::class.java).apply {
                                    bounds?.writeToIntent(this)
                                }
                                activity.startActivity(intent)
                                if (bounds != null) {
                                    CardSourceBounds.disableActivityTransition(activity, isOpen = true)
                                }
                            }
                        )
                    }
                    MiuixTopBarCircleButton(
                        imageVector = MiuixIcons.Regular.Add,
                        contentDescription = "添加目标",
                        onClick = {
                            HapticUtils.tap(hostView)
                            showAddGoalDialog()
                        }
                    )
                }
            }
        }
    }

    @Composable
    private fun BudgetContent() {
        val hostView = LocalView.current
        val isCustomBg = remember(refreshRevision) { ThemeConfig.isMiuixCustomBgActive(activity) }
        val useLightBare = remember(refreshRevision) {
            isCustomBg && MiuixWallpaperGlass.shouldUseLightBareText(activity)
        }
        val rootBg = if (isCustomBg) Color.Transparent else MiuixTheme.colorScheme.background
        val sectionTitleColor = if (isCustomBg) {
            if (useLightBare) Color.White else Color(0xFF1A1A1A)
        } else {
            MiuixTheme.colorScheme.onSurface
        }

        val monthBounds = remember(refreshRevision) {
            val today = LocalDate.now()
            val zone = ZoneId.systemDefault()
            val start = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val end = today.withDayOfMonth(today.lengthOfMonth()).plusDays(1)
                .atStartOfDay(zone).toInstant().toEpochMilli() - 1L
            Triple(today, start, end)
        }

        val monthExpensesLive = remember(monthBounds.second, monthBounds.third) {
            viewModel.getFilteredTransactions(monthBounds.second, monthBounds.third, 0, null, null, null, null)
        }
        val monthExpenses by monthExpensesLive.observeAsState(emptyList())
        val allGoals by viewModel.allGoals.observeAsState(emptyList())
        val activeGoals = remember(allGoals) {
            allGoals.orEmpty().filter { !it.isFinished }
        }

        // 后台线程计算月预算汇总 + 分类预算进度
        val computedSummary by produceState(
            initialValue = Pair(BudgetHeaderUiState(), emptyList<CategoryBudgetItem>()),
            key1 = monthExpenses,
            key2 = isDetailedEnabled,
            key3 = refreshRevision
        ) {
            value = withContext(Dispatchers.Default) {
                computeHeaderAndDetailedBudgets(
                    appCtx = activity.applicationContext,
                    today = monthBounds.first,
                    startOfMonth = monthBounds.second,
                    endOfMonth = monthBounds.third,
                    expenses = monthExpenses.orEmpty(),
                    detailedEnabled = isDetailedEnabled
                )
            }
        }

        // 后台线程 O(天数 + 账单数) 计算历史结余分配到各存储目标
        val surplusMap by produceState(
            initialValue = emptyMap<Int, Double>(),
            key1 = activeGoals,
            key2 = monthExpenses,
            key3 = refreshRevision
        ) {
            value = withContext(Dispatchers.Default) {
                computeGoalSurplusAllocation(activity.applicationContext, activeGoals)
            }
        }

        val headerState = computedSummary.first
        val detailedItems = computedSummary.second
        val navBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val listBottomPadding = navBottomInset + 96.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(rootBg)
        ) {
            Spacer(modifier = Modifier.height(MiuixModuleContentTopSpacing))

            // 1. 顶部月度预算汇总大卡
            BudgetSummaryCard(
                state = headerState,
                onClickMonthlyBudget = {
                    HapticUtils.tap(hostView)
                    showSetMonthBudgetDialog()
                }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 2. 分段页（详细预算 | 存储目标）或单一存储目标列表
            if (isDetailedEnabled) {
                val initialPage = remember { prefs.getInt("last_budget_tab", 0).coerceIn(0, 1) }
                val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { 2 })
                val scope = rememberCoroutineScope()

                LaunchedEffect(pagerState.currentPage) {
                    prefs.edit().putInt("last_budget_tab", pagerState.currentPage).apply()
                }

                MiuixSlidingTabRow(
                    tabs = listOf("详细预算", "存储目标"),
                    selectedTabIndex = pagerState.currentPage,
                    onTabSelected = { target ->
                        HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                        scope.launch { pagerState.animateScrollToPage(target) }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    useHostGlassBackground = false
                )

                Spacer(modifier = Modifier.height(10.dp))

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) { page ->
                    if (page == 0) {
                        DetailedBudgetList(
                            items = detailedItems,
                            bottomPadding = listBottomPadding,
                            emptyTextColor = sectionTitleColor,
                            onItemClick = { item ->
                                HapticUtils.tap(hostView)
                                showEditCategoryBudgetDialog(item)
                            }
                        )
                    } else {
                        GoalList(
                            goals = activeGoals,
                            surplusMap = surplusMap,
                            bottomPadding = listBottomPadding,
                            emptyTextColor = sectionTitleColor,
                            onGoalClick = { goal ->
                                HapticUtils.tap(hostView)
                                showEditGoalDialog(goal)
                            }
                        )
                    }
                }
            } else {
                Text(
                    text = "存储目标",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = sectionTitleColor,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 10.dp)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    GoalList(
                        goals = activeGoals,
                        surplusMap = surplusMap,
                        bottomPadding = listBottomPadding,
                        emptyTextColor = sectionTitleColor,
                        onGoalClick = { goal ->
                            HapticUtils.tap(hostView)
                            showEditGoalDialog(goal)
                        }
                    )
                }
            }
        }
    }

    @Composable
    private fun BudgetSummaryCard(
        state: BudgetHeaderUiState,
        onClickMonthlyBudget: () -> Unit,
    ) {
        val colors = MiuixTheme.colorScheme
        val exceedColor = Color(MiuixViewStyler.resolveColor(activity, R.color.budget_progress_exceed))
        val surplusColor = if (!state.hasBudget || state.monthRemaining >= 0.0) colors.primary else exceedColor
        val isMasked = PrivacyMaskManager.isMasked
        val surplusText = if (!state.hasBudget) {
            "未设置预算"
        } else if (isMasked) {
            PrivacyMaskManager.MASK_TEXT
        } else {
            val sign = if (state.monthRemaining >= 0.0) "+" else ""
            String.format(Locale.CHINA, "%s%.2f", sign, state.monthRemaining)
        }

        MiuixSubPageCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            cornerRadius = 24.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "本月预算累积结余",
                    fontSize = 14.sp,
                    color = colors.onSurfaceVariantSummary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = surplusText,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = surplusColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    thickness = 0.5.dp,
                    color = colors.dividerLine.copy(alpha = 0.65f)
                )

                Row(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onClickMonthlyBudget)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "月总预算",
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariantSummary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isMasked) PrivacyMaskManager.MASK_TEXT else String.format(Locale.CHINA, "%.2f", state.monthlyBudget),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "今日预计可用",
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariantSummary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isMasked) PrivacyMaskManager.MASK_TEXT else String.format(Locale.CHINA, "%.2f", state.dailyAvailable),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun DetailedBudgetList(
        items: List<CategoryBudgetItem>,
        bottomPadding: androidx.compose.ui.unit.Dp,
        emptyTextColor: Color,
        onItemClick: (CategoryBudgetItem) -> Unit,
    ) {
        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "暂未设置分类预算",
                    fontSize = 14.sp,
                    color = emptyTextColor.copy(alpha = 0.65f)
                )
            }
            return
        }
        val colors = MiuixTheme.colorScheme
        val safeColor = Color(MiuixViewStyler.resolveColor(activity, R.color.budget_progress_safe))
        val exceedColor = Color(MiuixViewStyler.resolveColor(activity, R.color.budget_progress_exceed))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(items, key = { it.name }) { item ->
                val isExceeded = item.spent > item.limit
                val progress = if (item.limit > 0f) (item.spent / item.limit).toFloat().coerceIn(0f, 1f) else 0f
                MiuixSubPageCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onItemClick(item) },
                    cornerRadius = 16.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = item.name,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface
                            )
                            Text(
                                text = if (PrivacyMaskManager.isMasked) "已用 **** / ****" else String.format(Locale.CHINA, "已用 %.2f / %.2f", item.spent, item.limit),
                                fontSize = 13.sp,
                                color = if (isExceeded) exceedColor else colors.onSurfaceVariantSummary
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = progress,
                            modifier = Modifier.fillMaxWidth(),
                            height = 6.dp,
                            colors = ProgressIndicatorDefaults.progressIndicatorColors(
                                foregroundColor = if (isExceeded) exceedColor else safeColor,
                                backgroundColor = colors.dividerLine.copy(alpha = 0.45f)
                            )
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun GoalList(
        goals: List<Goal>,
        surplusMap: Map<Int, Double>,
        bottomPadding: androidx.compose.ui.unit.Dp,
        emptyTextColor: Color,
        onGoalClick: (Goal) -> Unit,
    ) {
        if (goals.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "暂无存储目标，点击右上角 + 添加",
                    fontSize = 14.sp,
                    color = emptyTextColor.copy(alpha = 0.65f)
                )
            }
            return
        }
        val colors = MiuixTheme.colorScheme

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(goals, key = { it.id }) { goal ->
                val allocated = surplusMap[goal.id] ?: 0.0
                val finalSaved = goal.savedAmount + allocated
                val percent = if (goal.targetAmount > 0.0) {
                    ((finalSaved / goal.targetAmount) * 100.0).toInt().coerceAtLeast(0)
                } else {
                    0
                }
                val progress = (percent / 100f).coerceIn(0f, 1f)

                MiuixSubPageCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onGoalClick(goal) },
                    cornerRadius = 16.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (goal.isPriority) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(colors.primary)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text(
                                    text = goal.name.orEmpty(),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "$percent%",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (PrivacyMaskManager.isMasked) "已实现 **** / ****" else String.format(Locale.CHINA, "已实现 %.2f / %.2f", finalSaved, goal.targetAmount),
                            fontSize = 13.sp,
                            color = colors.onSurfaceVariantSummary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = progress,
                            modifier = Modifier.fillMaxWidth(),
                            height = 6.dp,
                            colors = ProgressIndicatorDefaults.progressIndicatorColors(
                                foregroundColor = colors.primary,
                                backgroundColor = colors.dividerLine.copy(alpha = 0.45f)
                            )
                        )
                    }
                }
            }
        }
    }

    private fun showSetMonthBudgetDialog() {
        if (isDetailedEnabled) {
            Toast.makeText(activity, "开启详细预算时，请在设置中修改分类金额", Toast.LENGTH_SHORT).show()
            return
        }
        val today = LocalDate.now()
        val defaultBudget = prefs.getFloat("monthly_budget", 0f)
        val monthKey = "budget_${today.year}_${today.monthValue}"
        val currentMonthBudget = prefs.getFloat(monthKey, defaultBudget)
        MiuixModuleDialogsHelper.showBudgetAmountDialog(
            activity,
            "设置 ${today.year}年${today.monthValue}月 预算",
            currentMonthBudget,
            false,
            object : MiuixModuleDialogsHelper.BudgetAmountCallback {
                override fun onSave(amount: Float) {
                    val editor = prefs.edit().putFloat(monthKey, amount)
                    if (prefs.getLong("budget_start_time", 0L) == 0L) {
                        editor.putLong("budget_start_time", System.currentTimeMillis())
                    }
                    editor.apply()
                    refreshRevision++
                }
            }
        )
    }

    private fun showEditCategoryBudgetDialog(item: CategoryBudgetItem) {
        MiuixModuleDialogsHelper.showBudgetAmountDialog(
            activity,
            "修改 ${item.name} 预算",
            item.limit,
            true,
            object : MiuixModuleDialogsHelper.BudgetAmountCallback {
                override fun onSave(amount: Float) {
                    prefs.edit().putFloat("budget_cat_${item.name}", amount).apply()
                    refreshRevision++
                    Toast.makeText(activity, "预算已更新", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    private fun showAddGoalDialog() {
        MiuixModuleDialogsHelper.showAddGoalDialog(
            activity,
            object : MiuixModuleDialogsHelper.AddGoalCallback {
                override fun onSave(name: String, targetAmount: Double) {
                    val startOfDay = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    val goal = Goal(name, targetAmount, 0.0, false, startOfDay)
                    viewModel.insertGoal(goal)
                }
            }
        )
    }

    private fun showEditGoalDialog(goal: Goal) {
        MiuixModuleDialogsHelper.showEditGoalDialog(
            activity,
            goal.name,
            goal.targetAmount,
            goal.savedAmount,
            goal.isPriority,
            object : MiuixModuleDialogsHelper.EditGoalCallback {
                override fun onUpdate(name: String, targetAmount: Double, savedAmount: Double, isPriority: Boolean) {
                    goal.name = name
                    goal.targetAmount = targetAmount
                    goal.savedAmount = savedAmount
                    if (isPriority) {
                        viewModel.setPriorityGoal(goal)
                    } else {
                        goal.isPriority = false
                        viewModel.updateGoal(goal)
                    }
                }

                override fun onFinishGoal() {
                    goal.isFinished = true
                    goal.finishedDate = System.currentTimeMillis()
                    goal.isPriority = false
                    viewModel.updateGoal(goal)
                    Toast.makeText(activity, "🎉 目标已完成！已归档至历史记录", Toast.LENGTH_SHORT).show()
                }

                override fun onDeleteGoal() {
                    val hostAct = activity as? FragmentActivity ?: return
                    MiuixDialogHelper.showConfirmDialog(
                        hostAct,
                        "删除目标",
                        "确定要删除“${goal.name}”这个目标吗？\n删除后进度数据将无法找回。",
                        "删除",
                        "取消",
                        true
                    ) {
                        viewModel.deleteGoal(goal)
                        Toast.makeText(activity, "已删除目标", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    private fun computeHeaderAndDetailedBudgets(
        appCtx: Context,
        today: LocalDate,
        startOfMonth: Long,
        endOfMonth: Long,
        expenses: List<Transaction>,
        detailedEnabled: Boolean,
    ): Pair<BudgetHeaderUiState, List<CategoryBudgetItem>> {
        val sp = appCtx.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val expenseCategories = CategoryManager.getExpenseCategories(appCtx)

        var monthlyBudget = 0f
        if (detailedEnabled) {
            for (cat in expenseCategories) {
                monthlyBudget += sp.getFloat("budget_cat_$cat", 0f)
            }
        } else {
            val defaultBudget = sp.getFloat("monthly_budget", 0f)
            val monthKey = "budget_${today.year}_${today.monthValue}"
            monthlyBudget = sp.getFloat(monthKey, defaultBudget)
        }

        if (monthlyBudget > 0f && sp.getLong("budget_start_time", 0L) == 0L) {
            sp.edit().putLong("budget_start_time", System.currentTimeMillis()).apply()
        }

        var actualExpenseSoFar = 0.0
        val catSpentMap = HashMap<String, Double>()
        for (t in expenses) {
            if (t.type != 0 || t.excludeFromBudget || t.date < startOfMonth || t.date > endOfMonth) continue
            val eff = com.example.budgetapp.util.ExchangeRateManager.convertToDefaultCurrencyIfNeeded(
                appCtx, t.effectiveAmount, t.currencySymbol
            )
            val isTransfer = "资产互转" == t.category
            if (!isTransfer) {
                actualExpenseSoFar += eff
            }
            if (detailedEnabled && t.category != null) {
                catSpentMap[t.category] = (catSpentMap[t.category] ?: 0.0) + eff
            }
        }

        val detailedList = if (detailedEnabled) {
            expenseCategories.mapNotNull { cat ->
                val limit = sp.getFloat("budget_cat_$cat", 0f)
                if (limit > 0f) {
                    CategoryBudgetItem(cat, limit, catSpentMap[cat] ?: 0.0)
                } else {
                    null
                }
            }
        } else {
            emptyList()
        }

        if (monthlyBudget <= 0f) {
            return BudgetHeaderUiState(monthlyBudget = 0f, hasBudget = false) to detailedList
        }

        val monthRemaining = monthlyBudget - actualExpenseSoFar
        val remainingDays = (today.lengthOfMonth() - today.dayOfMonth + 1).coerceAtLeast(1)
        val dailyAvailable = if (monthRemaining > 0.0) monthRemaining / remainingDays else 0.0

        return BudgetHeaderUiState(
            monthlyBudget = monthlyBudget,
            monthRemaining = monthRemaining,
            dailyAvailable = dailyAvailable.coerceAtLeast(0.0),
            hasBudget = true
        ) to detailedList
    }

    private fun computeGoalSurplusAllocation(appCtx: Context, goalsSnapshot: List<Goal>): Map<Int, Double> {
        if (goalsSnapshot.isEmpty()) return emptyMap()
        val resultMap = HashMap<Int, Double>(goalsSnapshot.size)
        for (g in goalsSnapshot) resultMap[g.id] = 0.0

        val sortedGoals = goalsSnapshot.sortedWith(
            compareByDescending<Goal> { it.isPriority }.thenBy { it.createdAt }
        )
        val sp = appCtx.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val defaultBudget = sp.getFloat("monthly_budget", 0f)

        var earliestGoal = Long.MAX_VALUE
        for (g in sortedGoals) {
            if (g.createdAt < earliestGoal) earliestGoal = g.createdAt
        }
        val startTs = sp.getLong("budget_start_time", earliestGoal)
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(startTs).atZone(zone).toLocalDate().withDayOfMonth(1)
        val today = LocalDate.now()

        if (!start.isBefore(today)) return resultMap

        val rangeStart = start.atStartOfDay(zone).toInstant().toEpochMilli()
        val rangeEnd = today.atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        val ledgerId = LedgerManager.getEffectiveLedgerId(appCtx)

        val rangeExpenses = try {
            AppDatabase.getDatabase(appCtx)
                .transactionDao()
                .getFilteredTransactionsByLedgerSync(rangeStart, rangeEnd, 0, null, null, null, null, ledgerId)
                .orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }

        val dailyExpenseMap = HashMap<LocalDate, Double>()
        for (t in rangeExpenses) {
            if (t.type != 0 || t.excludeFromBudget || "资产互转" == t.category) continue
            val txDay = Instant.ofEpochMilli(t.date).atZone(zone).toLocalDate()
            val eff = com.example.budgetapp.util.ExchangeRateManager.convertToDefaultCurrencyIfNeeded(
                appCtx, t.effectiveAmount, t.currencySymbol
            )
            dailyExpenseMap[txDay] = (dailyExpenseMap[txDay] ?: 0.0) + eff
        }

        val createDates = Array(sortedGoals.size) { i ->
            Instant.ofEpochMilli(sortedGoals[i].createdAt).atZone(zone).toLocalDate()
        }

        var pool = 0.0
        var d = start
        while (d.isBefore(today)) {
            val key = "budget_${d.year}_${d.monthValue}"
            val monthBudget = sp.getFloat(key, defaultBudget)
            val dailyBudget = if (monthBudget > 0f) monthBudget.toDouble() / d.lengthOfMonth() else 0.0
            val expenseToday = dailyExpenseMap[d] ?: 0.0

            var hasActiveGoal = false
            for (i in sortedGoals.indices) {
                if (!sortedGoals[i].isFinished && !d.isBefore(createDates[i])) {
                    hasActiveGoal = true
                    break
                }
            }

            if (hasActiveGoal) {
                pool += (dailyBudget - expenseToday)
                if (pool > 0.0) {
                    for (i in sortedGoals.indices) {
                        val g = sortedGoals[i]
                        if (g.isFinished || d.isBefore(createDates[i])) continue
                        val allocated = resultMap[g.id] ?: 0.0
                        val needed = g.targetAmount - g.savedAmount - allocated
                        if (needed > 0.0) {
                            val take = minOf(pool, needed)
                            resultMap[g.id] = allocated + take
                            pool -= take
                        }
                        if (pool <= 0.0) break
                    }
                }
            } else {
                pool = 0.0
            }
            d = d.plusDays(1)
        }
        return resultMap
    }
}
