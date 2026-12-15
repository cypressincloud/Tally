package com.example.budgetapp.miuix

import android.content.Context
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.database.BigItem
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

/**
 * 供 AssetsFragment (Java) 挂载「我的资产 | 我的大件」分段栏与「我的大件」Compose 视图的桥接类。
 */
object MiuixBigItemsHost {

    fun interface TabChangeListener {
        fun onTabChanged(tabIndex: Int)
    }

    class Controller internal constructor(
        private val selectedState: androidx.compose.runtime.MutableIntState,
        private val firstTabTitleState: androidx.compose.runtime.MutableState<String>,
        private val glassRefreshTick: androidx.compose.runtime.MutableIntState,
        private val tabComposeView: ComposeView,
        private val assetsPaneView: View,
        private val bigItemsComposeView: ComposeView,
        private val listener: TabChangeListener
    ) {
        fun selectTab(index: Int) {
            val clamped = index.coerceIn(0, 1)
            selectedState.intValue = clamped
            assetsPaneView.visibility = if (clamped == 0) View.VISIBLE else View.GONE
            bigItemsComposeView.visibility = if (clamped == 1) View.VISIBLE else View.GONE
            listener.onTabChanged(clamped)
            if (clamped == 1) {
                notifyVisible()
            }
        }

        fun setFirstTabTitle(title: String) {
            firstTabTitleState.value = title
        }

        /**
         * 页面切回或切换至「我的大件」时触发毛玻璃重采样（含动画结束后二次校正），避免切页丢模糊。
         */
        fun notifyVisible() {
            tabComposeView.invalidate()
            if (selectedState.intValue == 1 && bigItemsComposeView.visibility == View.VISIBLE) {
                glassRefreshTick.intValue++
                bigItemsComposeView.post {
                    glassRefreshTick.intValue++
                    bigItemsComposeView.invalidate()
                }
                bigItemsComposeView.postDelayed({
                    if (bigItemsComposeView.isAttachedToWindow && bigItemsComposeView.visibility == View.VISIBLE) {
                        glassRefreshTick.intValue++
                        bigItemsComposeView.invalidate()
                    }
                }, 320L)
            }
        }
    }

    @JvmStatic
    fun attach(
        tabComposeView: ComposeView,
        bigItemsComposeView: ComposeView,
        assetsPaneView: View,
        viewModel: FinanceViewModel,
        listener: TabChangeListener
    ): Controller {
        val context = tabComposeView.context
        val palette = MiuixViewStyler.resolvePalette(context)
        val selectedState = mutableIntStateOf(0)
        val firstTabTitleState = mutableStateOf("我的资产")
        val glassRefreshTick = mutableIntStateOf(0)
        val controller = Controller(
            selectedState = selectedState,
            firstTabTitleState = firstTabTitleState,
            glassRefreshTick = glassRefreshTick,
            tabComposeView = tabComposeView,
            assetsPaneView = assetsPaneView,
            bigItemsComposeView = bigItemsComposeView,
            listener = listener
        )

        tabComposeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        if (palette.isCustomBgActive) {
            tabComposeView.background = MiuixWallpaperGlass.createUniformGlassDrawable(
                hostView = tabComposeView,
                palette = palette,
                radiusDp = 16f,
                drawBorder = true
            )
        } else {
            tabComposeView.background = null
        }

        tabComposeView.setContent {
            val view = LocalView.current
            BudgetMiuixTheme {
                MiuixSlidingTabRow(
                    tabs = listOf(firstTabTitleState.value, "我的大件"),
                    selectedTabIndex = selectedState.intValue,
                    onTabSelected = { newIdx ->
                        HapticUtils.tap(view, HapticUtils.Scope.TAB_FILTER)
                        controller.selectTab(newIdx)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    useHostGlassBackground = palette.isCustomBgActive
                )
            }
        }

        bigItemsComposeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        MiuixWallpaperGlass.registerComposeGlassInvalidator(bigItemsComposeView) {
            glassRefreshTick.intValue++
        }
        bigItemsComposeView.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalMiuixGlassRefreshTick provides glassRefreshTick
            ) {
                MiuixBigItemsPane(
                    viewModel = viewModel,
                    glassRefreshTick = glassRefreshTick.intValue
                )
            }
        }

        return controller
    }
}

/**
 * 资产模块「我的大件」标签页内容（精简 Miuix 风格）：
 * 顶部单张毛玻璃卡片整合「综合日均成本」与「服役中 / 已退役 / 全部」筛选，下方为清爽的大件列表。
 */
@Composable
fun MiuixBigItemsPane(
    viewModel: FinanceViewModel,
    glassRefreshTick: Int = 0
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val showCurrency = remember { prefs.getBoolean("enable_currency", false) }
    val defaultSymbol = remember { prefs.getString("default_currency_symbol", "¥") ?: "¥" }
    val sym = if (showCurrency) defaultSymbol else ""

    val allItems by viewModel.allBigItems.observeAsState(emptyList())
    val activeItems = remember(allItems) { allItems.filter { it.status == BigItem.STATUS_ACTIVE } }
    val retiredItems = remember(allItems) { allItems.filter { it.status != BigItem.STATUS_ACTIVE } }

    val totalDailyCost = remember(activeItems) { activeItems.sumOf { it.dailyCost } }
    val totalActiveInvest = remember(activeItems) { activeItems.sumOf { it.purchasePrice } }

    var filterIndex by remember { mutableIntStateOf(0) } // 0=服役中, 1=已退役, 2=全部
    val filterTabs = remember(activeItems.size, retiredItems.size, allItems.size) {
        listOf(
            "服役中 (${activeItems.size})",
            "已退役 (${retiredItems.size})",
            "全部 (${allItems.size})"
        )
    }
    val displayed = remember(filterIndex, activeItems, retiredItems, allItems) {
        when (filterIndex) {
            0 -> activeItems
            1 -> retiredItems
            else -> allItems
        }
    }

    val glassInvalidator = Modifier.drawBehind {
        @Suppress("UNUSED_VARIABLE")
        val tick = glassRefreshTick
    }

    BudgetMiuixTheme {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = 104.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. 精简整合卡片：日均总览 + 状态筛选（同享一张毛玻璃卡片，画面更整洁）
            item(key = "summary_header") {
                MiuixSubPageCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(glassInvalidator)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text(
                                    text = "在用综合日均成本",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Spacer(Modifier.height(2.dp))
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(
                                        text = String.format(Locale.CHINA, "%s%.2f", sym, totalDailyCost),
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MiuixTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Text(
                                        text = "/ 天",
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.padding(bottom = 3.dp)
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "在用总投入",
                                    fontSize = 11.5.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = String.format(Locale.CHINA, "%s%.0f", sym, totalActiveInvest),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MiuixTheme.colorScheme.outline.copy(alpha = 0.16f)
                        )
                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            filterTabs.forEachIndexed { idx, label ->
                                val selected = filterIndex == idx
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                            else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.05f)
                                        )
                                        .clickable {
                                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                            filterIndex = idx
                                        }
                                        .padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. 大件列表 / 空态
            if (displayed.isEmpty()) {
                item(key = "empty_state") {
                    MiuixSubPageCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(glassInvalidator)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp, horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = when (filterIndex) {
                                    0 -> "暂无服役中的大件"
                                    1 -> "暂无已退役或转卖的大件"
                                    else -> "还没有记录任何大件"
                                },
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "点右上角「+」添加，或在记一笔时勾选同步加入大件",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                items(displayed, key = { it.id }) { item ->
                    BigItemCard(
                        item = item,
                        sym = sym,
                        glassInvalidator = glassInvalidator,
                        onClick = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            MiuixBigItemEditorActivity.startForEdit(context, item.id)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun BigItemCard(
    item: BigItem,
    sym: String,
    glassInvalidator: Modifier,
    onClick: () -> Unit
) {
    val usedDays = remember(item.purchaseDate, item.status, item.retireDate) { item.usedDays }
    val dailyCost = remember(item.purchasePrice, item.resalePrice, item.status, usedDays) { item.dailyCost }
    val netCost = remember(item.purchasePrice, item.resalePrice, item.status) { item.netCost }
    val isDark = ThemeConfig.isMiuixEffectiveDark(LocalContext.current)
    val greenColor = if (isDark) FinanceColors.GreenDark else FinanceColors.GreenLight

    MiuixSubPageCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(glassInvalidator)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.name.ifBlank { "未命名大件" },
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (item.status != BigItem.STATUS_ACTIVE) {
                            Spacer(Modifier.width(6.dp))
                            val badgeColor = if (item.status == BigItem.STATUS_RESOLD) greenColor else MiuixTheme.colorScheme.onSurfaceVariantSummary
                            Text(
                                text = if (item.status == BigItem.STATUS_RESOLD) "已转卖" else "已退役",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = badgeColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(badgeColor.copy(alpha = 0.14f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        } else if (item.category.isNotBlank()) {
                            Spacer(Modifier.width(6.dp))
                            val catBadge = if (!item.subCategory.isNullOrBlank()) {
                                "${item.category} · ${item.subCategory}"
                            } else {
                                item.category
                            }
                            Text(
                                text = catBadge,
                                fontSize = 10.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    val subLine = if (item.status == BigItem.STATUS_RESOLD && item.resalePrice > 0.004) {
                        String.format(Locale.CHINA, "净 %s%.0f (回血 %s%.0f) · 已用 %d 天", sym, netCost, sym, item.resalePrice, usedDays)
                    } else {
                        String.format(Locale.CHINA, "购入 %s%.0f · 已用 %d 天", sym, item.purchasePrice, usedDays)
                    }
                    Text(
                        text = subLine,
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = String.format(Locale.CHINA, "%s%.2f/天", sym, dailyCost),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (item.status == BigItem.STATUS_ACTIVE) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                    )
                    if (item.expectedMonths > 0) {
                        val pct = (item.expectedProgress * 100).toInt()
                        Text(
                            text = "${item.expectedMonths}个月 · $pct%",
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            if (item.expectedMonths > 0) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = item.expectedProgress,
                    modifier = Modifier.fillMaxWidth(),
                    height = 4.dp,
                    colors = ProgressIndicatorDefaults.progressIndicatorColors(
                        foregroundColor = MiuixTheme.colorScheme.primary,
                        backgroundColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                    )
                )
            }
        }
    }
}
