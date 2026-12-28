package com.example.budgetapp.miuix.assets

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.ColorUtils
import com.example.budgetapp.R
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.miuix.BudgetMiuixTheme
import com.example.budgetapp.miuix.CardSourceBounds
import com.example.budgetapp.miuix.LocalMiuixGlassRefreshTick
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_SIZE_SP
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_WEIGHT
import com.example.budgetapp.miuix.MiuixAssetEditorActivity
import com.example.budgetapp.miuix.MiuixAssetTransferActivity
import com.example.budgetapp.miuix.MiuixBigItemEditorActivity
import com.example.budgetapp.miuix.MiuixBigItemsPane
import com.example.budgetapp.miuix.MiuixDebtLentActivity
import com.example.budgetapp.miuix.MiuixModuleContentTopSpacing
import com.example.budgetapp.miuix.MiuixModuleTitleOpticalOffsetY
import com.example.budgetapp.miuix.MiuixModuleTitleStartPadding
import com.example.budgetapp.miuix.MiuixModuleTopBarContentOffset
import com.example.budgetapp.miuix.MiuixModuleTopBarHeight
import com.example.budgetapp.miuix.MiuixReimburseActivity
import com.example.budgetapp.miuix.MiuixSlidingTabRow
import com.example.budgetapp.miuix.MiuixSubPageCard
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarActionSpacing
import com.example.budgetapp.miuix.MiuixTopBarCircleButton
import com.example.budgetapp.miuix.MiuixInstallmentDetailActivity
import com.example.budgetapp.miuix.MiuixViewStyler
import com.example.budgetapp.miuix.MiuixWallpaperGlass
import com.example.budgetapp.miuix.miuixLiveGlass
import com.example.budgetapp.util.AssetCategoryManager
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.ExchangeRateManager
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.PrivacyMaskManager
import com.example.budgetapp.util.PrivacyMaskManager.privacyMaskDoubleTap
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TreeMap
import kotlin.coroutines.resume

@Immutable
private data class AssetsSummaryUiState(
    val totalAssetsText: String = "0.00",
    val totalAssetsCompact: Boolean = false,
    val totalLiabilityText: String = "0.00",
    val totalLentText: String = "0.00",
)

/**
 * 纯 Jetpack Compose + Miuix 实现的「资产」主模块：
 * - 1:1 保留原 Miuix 视觉与全部交互（顶栏互转/添加、总资产/负债/借出/待报销汇总卡含长按、
 *   「我的资产 | 我的大件」分段页、资产分类筛选、默认支付项长按切换、多币种折算、理财/分期卡片）；
 * - 直接内嵌纯 Compose 的 MiuixBigItemsPane，彻底告别 XML 套皮与 ComposeView 桥接开销。
 */
class MiuixAssetsPage(
    private val activity: Activity,
    private val viewModel: FinanceViewModel,
) {
    private val prefs = activity.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    private val assetDisplayPrefs = activity.getSharedPreferences("asset_display_prefs", Context.MODE_PRIVATE)
    private val config = AssistantConfig(activity)

    private var refreshRevision by mutableIntStateOf(0)
    private val glassRefreshTick = mutableIntStateOf(0)
    private var currentType by mutableIntStateOf(0) // 0=资产, 1=负债, 2=借出
    private var currentMainTab by mutableIntStateOf(0) // 0=我的资产, 1=我的大件
    private var defaultAssetId by mutableIntStateOf(config.defaultAssetId)
    private var selectedCategoryFilter by mutableStateOf("全部")
    private var cachedAccounts: List<AssetAccount> = emptyList()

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
                        BudgetMiuixTheme { AssetsTopBar() }
                    }
                }
            }
            val contentCompose = ComposeView(activity).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    CompositionLocalProvider(LocalMiuixGlassRefreshTick provides glassRefreshTick) {
                        BudgetMiuixTheme { AssetsContent() }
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
        defaultAssetId = config.defaultAssetId
        refreshRevision++
        glassRefreshTick.intValue++
        view.post { glassRefreshTick.intValue++ }
    }

    @Composable
    private fun AssetsTopBar() {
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
                    text = "资产",
                    fontSize = MIUIX_MODULE_TITLE_SIZE_SP.sp,
                    fontWeight = FontWeight(MIUIX_MODULE_TITLE_WEIGHT),
                    color = titleColor,
                    modifier = Modifier.offset(y = MiuixModuleTitleOpticalOffsetY)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MiuixTopBarActionSpacing)
                ) {
                    var transferBtnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    Box(modifier = Modifier.onGloballyPositioned { transferBtnCoords = it }) {
                        MiuixTopBarCircleButton(
                            imageVector = MiuixViewStyler.miuixTransferIcon(),
                            contentDescription = "转移资产",
                            onClick = {
                                HapticUtils.tap(hostView)
                                if (cachedAccounts.size < 2) {
                                    Toast.makeText(activity, "至少需要两个资产账户才能进行转移", Toast.LENGTH_SHORT).show()
                                } else {
                                    val bounds = CardSourceBounds.fromLayoutCoordinates(transferBtnCoords, 21f, hostView, pinSnapshotInPlace = true)
                                    MiuixAssetTransferActivity.startFromBounds(activity, bounds)
                                }
                            }
                        )
                    }
                    var addBtnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    Box(modifier = Modifier.onGloballyPositioned { addBtnCoords = it }) {
                        MiuixTopBarCircleButton(
                            imageVector = MiuixIcons.Regular.Add,
                            contentDescription = if (currentMainTab == 1) "添加大件" else "添加资产",
                            onClick = {
                                HapticUtils.tap(hostView)
                                // 按钮快照原地固定淡出/淡入，不跟随容器横向飞移
                                val bounds = CardSourceBounds.fromLayoutCoordinates(addBtnCoords, 21f, hostView, pinSnapshotInPlace = true)
                                if (currentMainTab == 1) {
                                    MiuixBigItemEditorActivity.startForNewFromBounds(activity, bounds)
                                } else {
                                    MiuixAssetEditorActivity.startForNewFromBounds(activity, currentType, bounds)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun AssetsContent() {
        val hostView = LocalView.current
        val scope = rememberCoroutineScope()
        val isCustomBg = remember(refreshRevision) { ThemeConfig.isMiuixCustomBgActive(activity) }
        val useLightBare = remember(refreshRevision) {
            isCustomBg && MiuixWallpaperGlass.shouldUseLightBareText(activity)
        }
        val rootBg = if (isCustomBg) Color.Transparent else MiuixTheme.colorScheme.background
        val bareTextColor = if (isCustomBg) {
            if (useLightBare) Color.White else Color(0xFF1A1A1A)
        } else {
            MiuixTheme.colorScheme.onSurfaceVariantSummary
        }

        val allAccountsLive by viewModel.allAssets.observeAsState(emptyList())
        val allAccounts = allAccountsLive.orEmpty()
        cachedAccounts = allAccounts

        val pendingList by viewModel.pendingReimburseTransactionsLive.observeAsState(emptyList())
        val isCurrencyEnabled = remember(refreshRevision) { prefs.getBoolean("enable_currency", false) }
        val singleCurrencyMode = remember(refreshRevision) { prefs.getBoolean("single_currency_mode", false) }
        val defaultCurrencyCode = remember(refreshRevision) { prefs.getString("default_currency_code", "CNY") ?: "CNY" }
        val defaultCurrencySymbol = remember(refreshRevision) { prefs.getString("default_currency_symbol", "¥") ?: "¥" }
        val showAllAssets = remember(refreshRevision) {
            assetDisplayPrefs.getBoolean("show_all_assets_in_total", false)
        }
        val categoryFilterEnabled = remember(refreshRevision) { AssetCategoryManager.isEnabled(activity) }
        val assetCategories = remember(refreshRevision, categoryFilterEnabled) {
            if (categoryFilterEnabled) AssetCategoryManager.getCategories(activity).orEmpty() else emptyList()
        }

        LaunchedEffect(assetCategories) {
            if (selectedCategoryFilter != "全部" && selectedCategoryFilter !in assetCategories) {
                selectedCategoryFilter = "全部"
            }
        }

        val pendingReimburseText = remember(pendingList, isCurrencyEnabled, defaultCurrencySymbol) {
            var sum = 0.0
            for (tx in pendingList.orEmpty()) {
                sum += tx.pendingReimburseAmount
            }
            val sym = if (isCurrencyEnabled) defaultCurrencySymbol else ""
            String.format(Locale.CHINA, "%s%.2f", sym, sum)
        }

        // 异步计算总资产/负债/借出（兼容单币种、分币种及统一货币汇率折算）
        var summaryState by remember { mutableStateOf(AssetsSummaryUiState()) }
        LaunchedEffect(allAccounts, isCurrencyEnabled, singleCurrencyMode, defaultCurrencyCode, defaultCurrencySymbol, refreshRevision) {
            if (!isCurrencyEnabled) {
                summaryState = withContext(Dispatchers.Default) {
                    computeSingleCurrencySummary(allAccounts)
                }
            } else if (!singleCurrencyMode) {
                summaryState = withContext(Dispatchers.Default) {
                    computeMultiCurrencySeparateSummary(allAccounts)
                }
            } else {
                summaryState = AssetsSummaryUiState(
                    totalAssetsText = "$defaultCurrencySymbol 计算中...",
                    totalLiabilityText = "$defaultCurrencySymbol 计算中...",
                    totalLentText = "$defaultCurrencySymbol 计算中..."
                )
                summaryState = computeUnifiedCurrencySummary(
                    appCtx = activity.applicationContext,
                    accounts = allAccounts,
                    targetCode = defaultCurrencyCode,
                    targetSymbol = defaultCurrencySymbol
                )
            }
        }

        // 后台过滤和排序当前显示的账户列表
        val filteredAccounts = remember(allAccounts, currentType, showAllAssets, selectedCategoryFilter, categoryFilterEnabled) {
            val activeCat = if (categoryFilterEnabled && currentType == 0) selectedCategoryFilter else "全部"
            val list = allAccounts.filter { acc ->
                when {
                    currentType == 0 && showAllAssets ->
                        activeCat == "全部" || activeCat == acc.assetCategory
                    currentType == 0 ->
                        (acc.type == 0 || acc.type == 3) && (activeCat == "全部" || activeCat == acc.assetCategory)
                    currentType == 1 ->
                        acc.type == 1 || acc.type == 4
                    else ->
                        acc.type == currentType
                }
            }
            if (currentType == 0) list.sortedBy { it.type } else list
        }

        val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
        LaunchedEffect(pagerState.currentPage) {
            currentMainTab = pagerState.currentPage
        }

        val firstTabTitle = when (currentType) {
            1 -> "我的负债"
            2 -> "我的借出"
            else -> "我的资产"
        }

        val switchTypeTo: (Int) -> Unit = { targetType ->
            if (pagerState.currentPage != 0) {
                scope.launch { pagerState.animateScrollToPage(0) }
            }
            currentType = targetType
        }

        val navBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val listBottomPadding = navBottomInset + 96.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(rootBg)
        ) {
            Spacer(modifier = Modifier.height(MiuixModuleContentTopSpacing))

            // 1. 顶部资产汇总大卡
            AssetsSummaryCard(
                summary = summaryState,
                pendingReimburseText = pendingReimburseText,
                onClickAssets = {
                    HapticUtils.tap(hostView)
                    switchTypeTo(0)
                },
                onClickLiability = {
                    HapticUtils.tap(hostView)
                    switchTypeTo(1)
                },
                onLongClickLiability = { bounds ->
                    HapticUtils.longPress(hostView)
                    MiuixDebtLentActivity.startFromBounds(activity, MiuixDebtLentActivity.MODE_LIABILITY, bounds)
                },
                onClickLent = {
                    HapticUtils.tap(hostView)
                    switchTypeTo(2)
                },
                onLongClickLent = { bounds ->
                    HapticUtils.longPress(hostView)
                    MiuixDebtLentActivity.startFromBounds(activity, MiuixDebtLentActivity.MODE_LENT, bounds)
                },
                onClickPendingReimburse = { bounds ->
                    HapticUtils.tap(hostView)
                    MiuixReimburseActivity.startFromBounds(activity, bounds)
                }
            )

            Spacer(modifier = Modifier.height(10.dp))

            // 2. 「我的资产 | 我的大件」分段栏
            MiuixSlidingTabRow(
                tabs = listOf(firstTabTitle, "我的大件"),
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

            Spacer(modifier = Modifier.height(8.dp))

            // 3. 左右横滑内容区
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { page ->
                if (page == 0) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (currentType == 0 && categoryFilterEnabled && assetCategories.isNotEmpty()) {
                            AssetCategoryFilterBar(
                                categories = assetCategories,
                                selected = selectedCategoryFilter,
                                labelColor = bareTextColor,
                                onSelect = { cat ->
                                    HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                    selectedCategoryFilter = cat
                                }
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }

                        if (filteredAccounts.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(bottom = listBottomPadding),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "暂无记录，点击右上角 + 添加",
                                    fontSize = 14.sp,
                                    color = bareTextColor.copy(alpha = 0.7f)
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 2.dp,
                                    bottom = listBottomPadding
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(filteredAccounts, key = { it.id }) { item ->
                                    if (item.type == 3) {
                                        InvestmentAssetCard(
                                            item = item,
                                            isDefault = item.id == defaultAssetId,
                                            isCustomBg = isCustomBg,
                                            modifier = Modifier.animateItem(),
                                            onClick = { bounds ->
                                                HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                                MiuixAssetEditorActivity.startForEditFromBounds(activity, item, bounds)
                                            },
                                            onLongClick = {
                                                HapticUtils.longPress(hostView)
                                                toggleDefaultAsset(item)
                                            }
                                        )
                                    } else {
                                        NormalAssetCard(
                                            item = item,
                                            isDefault = item.id == defaultAssetId,
                                            isCurrencyEnabled = isCurrencyEnabled,
                                            isCustomBg = isCustomBg,
                                            modifier = Modifier.animateItem(),
                                            onClick = { bounds ->
                                                HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                                if (item.type == 4) {
                                                    MiuixInstallmentDetailActivity.startFromBounds(activity, item, bounds)
                                                } else {
                                                    MiuixAssetEditorActivity.startForEditFromBounds(activity, item, bounds)
                                                }
                                            },
                                            onLongClick = {
                                                HapticUtils.longPress(hostView)
                                                toggleDefaultAsset(item)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    MiuixBigItemsPane(
                        viewModel = viewModel,
                        glassRefreshTick = glassRefreshTick.intValue
                    )
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun AssetsSummaryCard(
        summary: AssetsSummaryUiState,
        pendingReimburseText: String,
        onClickAssets: () -> Unit,
        onClickLiability: () -> Unit,
        onLongClickLiability: (CardSourceBounds?) -> Unit,
        onClickLent: () -> Unit,
        onLongClickLent: (CardSourceBounds?) -> Unit,
        onClickPendingReimburse: (CardSourceBounds?) -> Unit,
    ) {
        val colors = MiuixTheme.colorScheme
        val hostView = LocalView.current
        val isMasked = PrivacyMaskManager.isMasked
        val expenseGreen = Color(MiuixViewStyler.resolveColor(activity, R.color.expense_green))
        val incomeRed = Color(MiuixViewStyler.resolveColor(activity, R.color.income_red))
        val pendingOrange = Color(0xFFFF9500)

        MiuixSubPageCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            cornerRadius = 16.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 18.dp)
            ) {
                val assetsInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = assetsInteraction,
                            indication = null,
                            onClick = onClickAssets
                        )
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "总资产",
                        fontSize = 14.sp,
                        color = colors.onSurfaceVariantSummary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (isMasked) PrivacyMaskManager.MASK_TEXT else summary.totalAssetsText,
                        fontSize = if (summary.totalAssetsCompact) 20.sp else 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    thickness = 0.5.dp,
                    color = colors.dividerLine.copy(alpha = 0.65f)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    var liabilityCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    val liabilityInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .onGloballyPositioned { liabilityCoords = it }
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(
                                interactionSource = liabilityInteraction,
                                indication = null,
                                onClick = onClickLiability,
                                onLongClick = {
                                    onLongClickLiability(
                                        CardSourceBounds.fromLayoutCoordinates(
                                            liabilityCoords, 12f, hostView,
                                            pinSnapshotInPlace = true,
                                            startSurfaceColorArgb = colors.surfaceContainer.toArgb()
                                        )
                                    )
                                }
                            )
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(text = "负债", fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isMasked) PrivacyMaskManager.MASK_TEXT else summary.totalLiabilityText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = expenseGreen,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    var lentCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    val lentInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .onGloballyPositioned { lentCoords = it }
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(
                                interactionSource = lentInteraction,
                                indication = null,
                                onClick = onClickLent,
                                onLongClick = {
                                    onLongClickLent(
                                        CardSourceBounds.fromLayoutCoordinates(
                                            lentCoords, 12f, hostView,
                                            pinSnapshotInPlace = true,
                                            startSurfaceColorArgb = colors.surfaceContainer.toArgb()
                                        )
                                    )
                                }
                            )
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(text = "借出", fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isMasked) PrivacyMaskManager.MASK_TEXT else summary.totalLentText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = incomeRed,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    var reimburseCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    val reimburseInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .onGloballyPositioned { reimburseCoords = it }
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(
                                interactionSource = reimburseInteraction,
                                indication = null,
                                onClick = {
                                    onClickPendingReimburse(
                                        CardSourceBounds.fromLayoutCoordinates(
                                            reimburseCoords, 12f, hostView,
                                            pinSnapshotInPlace = true,
                                            startSurfaceColorArgb = colors.surfaceContainer.toArgb()
                                        )
                                    )
                                },
                                onLongClick = {
                                    onClickPendingReimburse(
                                        CardSourceBounds.fromLayoutCoordinates(
                                            reimburseCoords, 12f, hostView,
                                            pinSnapshotInPlace = true,
                                            startSurfaceColorArgb = colors.surfaceContainer.toArgb()
                                        )
                                    )
                                }
                            )
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(text = "待报销", fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isMasked) PrivacyMaskManager.MASK_TEXT else pendingReimburseText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = pendingOrange,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun AssetCategoryFilterBar(
        categories: List<String>,
        selected: String,
        labelColor: Color,
        onSelect: (String) -> Unit,
    ) {
        val colors = MiuixTheme.colorScheme
        val chips = remember(categories) { listOf("全部") + categories }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item(key = "filter_label") {
                Text(
                    text = "筛选",
                    fontSize = 13.sp,
                    color = labelColor,
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
            items(chips, key = { it }) { cat ->
                val isSelected = cat == selected
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (isSelected) colors.primary
                            else colors.surfaceContainerHigh.copy(alpha = 0.85f)
                        )
                        .clickable { onSelect(cat) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = cat,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) colors.onPrimary else colors.onSurface
                    )
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun NormalAssetCard(
        item: AssetAccount,
        isDefault: Boolean,
        isCurrencyEnabled: Boolean,
        isCustomBg: Boolean,
        modifier: Modifier = Modifier,
        onClick: (CardSourceBounds?) -> Unit,
        onLongClick: () -> Unit,
    ) {
        val colors = MiuixTheme.colorScheme
        val hostView = LocalView.current
        var cardCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
        val symbol = if (!item.currencySymbol.isNullOrEmpty()) item.currencySymbol else "¥"
        val displaySymbol = if (isCurrencyEnabled) symbol else ""

        val isMasked = PrivacyMaskManager.isMasked
        val amountText = if (isMasked) {
            PrivacyMaskManager.MASK_TEXT
        } else if (item.type == 4) {
            displaySymbol + String.format(Locale.CHINA, "%.2f", item.remainingAmount)
        } else {
            displaySymbol + String.format(Locale.CHINA, "%.2f", item.amount)
        }
        val subtitle = if (item.type == 4) {
            if (isMasked) {
                "还剩 ${item.remainingInstallments}/${item.totalInstallments} 期 | ****/期"
            } else {
                String.format(
                    Locale.CHINA,
                    "还剩 %d/%d 期 | %s%.2f/期",
                    item.remainingInstallments,
                    item.totalInstallments,
                    displaySymbol,
                    item.installmentAmount
                )
            }
        } else {
            item.assetCategory.orEmpty()
        }

        val customColorArgb = resolveCustomColorArgb(item)
        val hasHighlight = isDefault || customColorArgb != null
        val cardTintArgb = if (isDefault) colors.primary.toArgb() else customColorArgb
        val highlightTextColor = when {
            isDefault -> colors.onPrimary
            customColorArgb != null && ColorUtils.calculateLuminance(customColorArgb) > 0.40 -> Color(0xFF111111)
            else -> Color.White
        }

        val defaultAmountColor = when (item.type) {
            0 -> colors.primary
            1, 4 -> Color(MiuixViewStyler.resolveColor(activity, R.color.expense_green))
            else -> Color(MiuixViewStyler.resolveColor(activity, R.color.income_red))
        }

        val cardContent: @Composable () -> Unit = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { onClick(CardSourceBounds.fromLayoutCoordinates(cardCoords, 16f, hostView)) },
                        onLongClick = onLongClick
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (AssetIconHelper.hasSvgIcon(item.svgIcon)) {
                    AssetSvgIconView(svg = item.svgIcon, modifier = Modifier.size(26.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name.orEmpty(),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (hasHighlight) highlightTextColor else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = subtitle,
                            fontSize = 12.sp,
                            color = if (hasHighlight) highlightTextColor.copy(alpha = 0.8f) else colors.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = amountText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (hasHighlight) highlightTextColor else defaultAmountColor
                )
            }
        }

        if (cardTintArgb != null) {
            val tintedColor = Color(cardTintArgb)
            val cardModifier = if (isCustomBg) {
                modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { cardCoords = it }
                    .miuixLiveGlass(cornerRadius = 16.dp, blurRadiusDp = 24f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(tintedColor.copy(alpha = 0.72f))
            } else {
                modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { cardCoords = it }
                    .clip(RoundedCornerShape(16.dp))
                    .background(tintedColor)
            }
            Box(modifier = cardModifier) { cardContent() }
        } else {
            MiuixSubPageCard(
                modifier = modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { cardCoords = it },
                cornerRadius = 16.dp
            ) {
                cardContent()
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun InvestmentAssetCard(
        item: AssetAccount,
        isDefault: Boolean,
        isCustomBg: Boolean,
        modifier: Modifier = Modifier,
        onClick: (CardSourceBounds?) -> Unit,
        onLongClick: () -> Unit,
    ) {
        val colors = MiuixTheme.colorScheme
        val hostView = LocalView.current
        var cardCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
        val symbol = if (!item.currencySymbol.isNullOrEmpty()) item.currencySymbol else "¥"
        val typeStr = if (item.isFixedTerm) "定期" else "活期"
        val interestModeStr = if (item.isCompoundInterest) "复利" else "单利"

        val (depositStr, settlementStr) = remember(item.depositDate, item.durationMonths) {
            if (item.depositDate > 0L) {
                val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd")
                val dDate = Instant.ofEpochMilli(item.depositDate).atZone(ZoneId.systemDefault()).toLocalDate()
                val sDate = dDate.plusMonths(item.durationMonths.toLong())
                dDate.format(fmt) to sDate.format(fmt)
            } else {
                "--" to "--"
            }
        }

        val isMasked = PrivacyMaskManager.isMasked
        val infoText = if (isMasked) {
            String.format(
                Locale.CHINA,
                "%s (%s | %s)\n本金: %s\n存入: %s | 结算: %s\n周期: %d个月 | 年化: %.2f%%\n预计结算: %s",
                item.name.orEmpty(),
                typeStr,
                interestModeStr,
                PrivacyMaskManager.MASK_TEXT,
                depositStr,
                settlementStr,
                item.durationMonths,
                item.interestRate,
                PrivacyMaskManager.MASK_TEXT
            )
        } else {
            String.format(
                Locale.CHINA,
                "%s (%s | %s)\n本金: %s%.2f\n存入: %s | 结算: %s\n周期: %d个月 | 年化: %.2f%%\n预计结算: %s%.2f",
                item.name.orEmpty(),
                typeStr,
                interestModeStr,
                symbol,
                item.amount,
                depositStr,
                settlementStr,
                item.durationMonths,
                item.interestRate,
                symbol,
                item.expectedReturn
            )
        }

        val customColorArgb = resolveCustomColorArgb(item)
        val hasHighlight = isDefault || customColorArgb != null
        val cardTintArgb = if (isDefault) colors.primary.toArgb() else customColorArgb
        val textColor = when {
            isDefault -> colors.onPrimary
            customColorArgb != null && ColorUtils.calculateLuminance(customColorArgb) > 0.40 -> Color(0xFF111111)
            hasHighlight -> Color.White
            else -> colors.onSurface
        }

        val cardContent: @Composable () -> Unit = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { onClick(CardSourceBounds.fromLayoutCoordinates(cardCoords, 16f, hostView)) },
                        onLongClick = onLongClick
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (AssetIconHelper.hasSvgIcon(item.svgIcon)) {
                    AssetSvgIconView(svg = item.svgIcon, modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Text(
                    text = infoText,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = textColor,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (cardTintArgb != null) {
            val tintedColor = Color(cardTintArgb)
            val cardModifier = if (isCustomBg) {
                modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { cardCoords = it }
                    .miuixLiveGlass(cornerRadius = 16.dp, blurRadiusDp = 24f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(tintedColor.copy(alpha = 0.72f))
            } else {
                modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { cardCoords = it }
                    .clip(RoundedCornerShape(16.dp))
                    .background(tintedColor)
            }
            Box(modifier = cardModifier) { cardContent() }
        } else {
            MiuixSubPageCard(
                modifier = modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { cardCoords = it },
                cornerRadius = 16.dp
            ) {
                cardContent()
            }
        }
    }

    @Composable
    private fun AssetSvgIconView(svg: String?, modifier: Modifier = Modifier) {
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                ImageView(ctx).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
            },
            update = { iv ->
                AssetIconHelper.bindSvgIcon(iv, svg)
            }
        )
    }

    private fun resolveCustomColorArgb(item: AssetAccount): Int? {
        return when (item.colorType) {
            1 -> MiuixViewStyler.resolveColor(activity, R.color.income_red)
            2 -> MiuixViewStyler.resolveColor(activity, R.color.expense_green)
            3 -> try {
                AndroidColor.parseColor(item.customColorHex)
            } catch (_: Exception) {
                null
            }
            else -> null
        }
    }

    private fun toggleDefaultAsset(account: AssetAccount) {
        if (account.type == 0 || account.type == 1) {
            if (config.defaultAssetId == account.id) {
                config.defaultAssetId = -1
                defaultAssetId = -1
                Toast.makeText(activity, "已取消默认支付项", Toast.LENGTH_SHORT).show()
            } else {
                config.defaultAssetId = account.id
                defaultAssetId = account.id
                Toast.makeText(activity, "已设为默认支付项", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(activity, "仅支持将资产或负债设为默认支付项", Toast.LENGTH_SHORT).show()
        }
    }

    private fun computeSingleCurrencySummary(accounts: List<AssetAccount>): AssetsSummaryUiState {
        var totalAsset = 0.0
        var totalLiability = 0.0
        var totalLent = 0.0
        for (acc in accounts) {
            if (acc.type == 1 || acc.type == 4) {
                totalLiability += acc.amount
            } else if (acc.type == 2) {
                totalLent += acc.amount
            }
            if (acc.isIncludedInTotal) {
                when (acc.type) {
                    0, 3, 2 -> totalAsset += acc.amount
                    1, 4 -> totalAsset -= acc.amount
                }
            }
        }
        return AssetsSummaryUiState(
            totalAssetsText = String.format(Locale.CHINA, "%.2f", totalAsset),
            totalAssetsCompact = false,
            totalLiabilityText = String.format(Locale.CHINA, "%.2f", totalLiability),
            totalLentText = String.format(Locale.CHINA, "%.2f", totalLent)
        )
    }

    private fun computeMultiCurrencySeparateSummary(accounts: List<AssetAccount>): AssetsSummaryUiState {
        val assetMap = TreeMap<String, Double>()
        val liabilityMap = TreeMap<String, Double>()
        val lentMap = TreeMap<String, Double>()

        for (acc in accounts) {
            val symbol = if (!acc.currencySymbol.isNullOrEmpty()) acc.currencySymbol else "¥"
            if (acc.type == 1 || acc.type == 4) {
                liabilityMap[symbol] = (liabilityMap[symbol] ?: 0.0) + acc.amount
            } else if (acc.type == 2) {
                lentMap[symbol] = (lentMap[symbol] ?: 0.0) + acc.amount
            }
            if (acc.isIncludedInTotal) {
                val cur = assetMap[symbol] ?: 0.0
                when (acc.type) {
                    0, 3, 2 -> assetMap[symbol] = cur + acc.amount
                    1, 4 -> assetMap[symbol] = cur - acc.amount
                }
            }
        }
        return AssetsSummaryUiState(
            totalAssetsText = formatMultiCurrency(assetMap),
            totalAssetsCompact = assetMap.size > 1,
            totalLiabilityText = formatMultiCurrency(liabilityMap),
            totalLentText = formatMultiCurrency(lentMap)
        )
    }

    private suspend fun computeUnifiedCurrencySummary(
        appCtx: Context,
        accounts: List<AssetAccount>,
        targetCode: String,
        targetSymbol: String,
    ): AssetsSummaryUiState {
        val assetAmounts = HashMap<String, Double>()
        val liabilityAmounts = HashMap<String, Double>()
        val lentAmounts = HashMap<String, Double>()

        for (acc in accounts) {
            val code = symbolToCurrencyCode(acc.currencySymbol)
            if (acc.type == 1 || acc.type == 4) {
                liabilityAmounts[code] = (liabilityAmounts[code] ?: 0.0) + acc.amount
            } else if (acc.type == 2) {
                lentAmounts[code] = (lentAmounts[code] ?: 0.0) + acc.amount
            }
            if (acc.isIncludedInTotal) {
                val cur = assetAmounts[code] ?: 0.0
                when (acc.type) {
                    0, 3, 2 -> assetAmounts[code] = cur + acc.amount
                    1, 4 -> assetAmounts[code] = cur - acc.amount
                }
            }
        }

        val rateManager = ExchangeRateManager(appCtx)
        val totalAssetText = convertAmountMap(rateManager, assetAmounts, targetCode)?.let {
            targetSymbol + String.format(Locale.CHINA, "%.2f", it)
        } ?: "$targetSymbol 网络错误"
        val totalLiabText = convertAmountMap(rateManager, liabilityAmounts, targetCode)?.let {
            targetSymbol + String.format(Locale.CHINA, "%.2f", it)
        } ?: "$targetSymbol -"
        val totalLentText = convertAmountMap(rateManager, lentAmounts, targetCode)?.let {
            targetSymbol + String.format(Locale.CHINA, "%.2f", it)
        } ?: "$targetSymbol -"

        return AssetsSummaryUiState(
            totalAssetsText = totalAssetText,
            totalAssetsCompact = false,
            totalLiabilityText = totalLiabText,
            totalLentText = totalLentText
        )
    }

    private suspend fun convertAmountMap(
        rateManager: ExchangeRateManager,
        amounts: Map<String, Double>,
        targetCode: String,
    ): Double? = suspendCancellableCoroutine { cont ->
        rateManager.convertAmounts(amounts, targetCode, object : ExchangeRateManager.ConvertCallback {
            override fun onSuccess(convertedAmount: Double) {
                if (cont.isActive) cont.resume(convertedAmount)
            }

            override fun onError(error: String) {
                if (cont.isActive) cont.resume(null)
            }
        })
    }

    private fun formatMultiCurrency(map: Map<String, Double>): String {
        if (map.isEmpty()) return "0.00"
        return map.entries.joinToString("  ") { (sym, v) ->
            sym + String.format(Locale.CHINA, "%.2f", v)
        }
    }

    private fun symbolToCurrencyCode(symbol: String?): String = when (symbol) {
        null, "", "¥" -> "CNY"
        "$" -> "USD"
        "€" -> "EUR"
        "£" -> "GBP"
        "HK$" -> "HKD"
        "NT$" -> "TWD"
        "JP¥" -> "JPY"
        "₩" -> "KRW"
        "C$" -> "CAD"
        "A$" -> "AUD"
        "S$" -> "SGD"
        "NZ$" -> "NZD"
        "₹" -> "INR"
        "₽" -> "RUB"
        "฿" -> "THB"
        "₫" -> "VND"
        "₱" -> "PHP"
        "R$" -> "BRL"
        "Rp" -> "IDR"
        else -> "CNY"
    }
}
