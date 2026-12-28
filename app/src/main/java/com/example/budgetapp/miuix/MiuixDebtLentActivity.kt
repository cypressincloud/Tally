package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.CreditCardBillingHelper
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.Image as MiuixImageIcon
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * 负债 / 借出 专属卡片总览与关联账单详情页（同时支持 Miuix 与传统主题）。
 * 长按资产模块顶部的「负债」或「借出」进入。
 */
class MiuixDebtLentActivity : ComponentActivity() {

    private lateinit var viewModel: FinanceViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixViewStyler.applySystemBars(this)

        viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val mode = intent.getIntExtra(EXTRA_MODE, MODE_LENT)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    finish()
                    CardSourceBounds.disableActivityTransition(this, isOpen = false)
                }
            ) { controller ->
                MiuixDebtLentRoot(
                    mode = mode,
                    viewModel = viewModel,
                    onFinish = { controller.dismiss() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_MODE = "extra_mode"
        const val MODE_LIABILITY = 1
        const val MODE_LENT = 2

        private fun findActivity(context: Context?): android.app.Activity? {
            var cur = context
            while (cur is android.content.ContextWrapper) {
                if (cur is android.app.Activity) return cur
                cur = cur.baseContext
            }
            return cur as? android.app.Activity
        }

        @JvmStatic
        fun start(context: Context, mode: Int) {
            startFromBounds(context, mode, null)
        }

        @JvmStatic
        fun startFromBounds(context: Context, mode: Int, bounds: CardSourceBounds?) {
            val intent = Intent(context, MiuixDebtLentActivity::class.java).apply {
                putExtra(EXTRA_MODE, mode)
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            findActivity(context)?.let { act ->
                CardSourceBounds.disableActivityTransition(act, isOpen = true)
            }
        }
    }
}

private data class AccountStats(
    val account: AssetAccount,
    val remaining: Double,
    val relatedTransactions: List<Transaction>,
    val settledAmount: Double,
    val progress: Float,
    val isSettled: Boolean,
    val latestTxTime: Long
)

private fun findRelatedTransactions(account: AssetAccount, allTxs: List<Transaction>): List<Transaction> {
    val accName = account.name?.trim().orEmpty()
    return allTxs.filter { tx ->
        if (tx.assetId > 0 && tx.assetId == account.id) return@filter true
        if (accName.isNotEmpty()) {
            if (accName == tx.targetObject?.trim()) return@filter true
            if (accName == tx.remark?.trim()) return@filter true
            val isTransfer = tx.type == 2 || "资产互转" == tx.category
            if (isTransfer && (tx.note?.contains(accName) == true)) return@filter true
        }
        false
    }.sortedByDescending { it.date }
}

private fun computeAccountStats(account: AssetAccount, allTxs: List<Transaction>): AccountStats {
    val related = findRelatedTransactions(account, allTxs)
    val accName = account.name?.trim().orEmpty()
    val remaining: Double
    val settled: Double
    val progress: Float

    if (account.type == 4) {
        // 分期账户按期数计算
        val totalPeriods = account.totalInstallments.coerceAtLeast(0)
        val paidCount = account.paidInstallmentsList.size.coerceIn(0, totalPeriods)
        val unpaidCount = (totalPeriods - paidCount).coerceAtLeast(0)
        remaining = unpaidCount * account.installmentAmount
        settled = paidCount * account.installmentAmount
        progress = if (totalPeriods > 0) (paidCount.toFloat() / totalPeriods.toFloat()).coerceIn(0f, 1f) else 0f
    } else {
        remaining = account.amount.coerceAtLeast(0.0)
        var repaidSum = 0.0
        for (tx in related) {
            val isTransfer = tx.type == 2 || "资产互转" == tx.category
            if (account.type == 1) {
                // 负债还款：支出且备注匹配对象名，或资产互转转入该负债账户
                val isDirectRepay = tx.type == 0 && accName.isNotEmpty() && accName == tx.remark?.trim()
                val isTransferRepay = isTransfer && accName.isNotEmpty() &&
                    (tx.note?.contains("-> $accName") == true || tx.note?.contains("->$accName") == true)
                if (isDirectRepay || isTransferRepay) repaidSum += tx.amount
            } else if (account.type == 2) {
                // 借出收回：收入且备注匹配对象名，或资产互转从该借出账户转出
                val isDirectCollect = tx.type == 1 && accName.isNotEmpty() && accName == tx.remark?.trim()
                val isTransferCollect = isTransfer && accName.isNotEmpty() &&
                    (tx.note?.contains("$accName ->") == true || tx.note?.contains("$accName->") == true)
                if (isDirectCollect || isTransferCollect) repaidSum += tx.amount
            }
        }
        settled = repaidSum
        val totalEver = remaining + settled
        progress = when {
            remaining <= 0.005 -> 1f
            totalEver > 0.0 -> (settled / totalEver).toFloat().coerceIn(0f, 1f)
            else -> 0f
        }
    }

    val latestTime = related.firstOrNull()?.date ?: account.updateTime
    return AccountStats(
        account = account,
        remaining = remaining,
        relatedTransactions = related,
        settledAmount = settled,
        progress = progress,
        isSettled = remaining <= 0.005,
        latestTxTime = latestTime
    )
}

@Composable
private fun MiuixDebtLentRoot(
    mode: Int,
    viewModel: FinanceViewModel,
    onFinish: () -> Unit
) {
    val allAssets by viewModel.allAssets.observeAsState(emptyList())

    var selectedAccountId by remember { mutableStateOf<Int?>(null) }
    BackHandler(enabled = selectedAccountId != null) {
        selectedAccountId = null
    }

    val targetAccounts = remember(allAssets, mode) {
        allAssets.filter { acc ->
            if (mode == MiuixDebtLentActivity.MODE_LIABILITY) {
                acc.type == 1 || acc.type == 4
            } else {
                acc.type == 2
            }
        }
    }

    val targetIds = remember(targetAccounts) { targetAccounts.map { it.id } }
    val targetNames = remember(targetAccounts) { targetAccounts.mapNotNull { it.name?.takeIf { n -> n.isNotBlank() } } }
    val relatedTxLive = remember(targetIds, targetNames) {
        viewModel.getTransactionsForAccountsLive(targetIds, targetNames)
    }
    val allTransactions by relatedTxLive.observeAsState(emptyList())

    val statsList = remember(targetAccounts, allTransactions) {
        targetAccounts.map { computeAccountStats(it, allTransactions) }
            .sortedWith(compareBy<AccountStats> { it.isSettled }.thenByDescending { it.remaining })
    }

    val selectedStats = remember(statsList, selectedAccountId) {
        selectedAccountId?.let { id -> statsList.firstOrNull { it.account.id == id } }
    }

    // 始终保留总览页在组合树中，退出关联账单详情页时保留滚动位置
    Box(modifier = Modifier.fillMaxSize()) {
        DebtLentOverviewScreen(
            mode = mode,
            statsList = statsList,
            onBack = onFinish,
            onSelectAccount = { selectedAccountId = it.id }
        )

        if (selectedStats != null) {
            DebtLentDetailScreen(
                mode = mode,
                stats = selectedStats,
                allAssets = allAssets,
                viewModel = viewModel,
                onBack = { selectedAccountId = null }
            )
        }
    }
}

private fun resolveDisplayCurrencySymbol(
    enableCurrency: Boolean,
    defaultSymbol: String,
    itemSymbol: String? = null
): String {
    if (!enableCurrency) return ""
    return if (!itemSymbol.isNullOrEmpty()) itemSymbol else defaultSymbol
}

@Composable
private fun DebtLentOverviewScreen(
    mode: Int,
    statsList: List<AccountStats>,
    onBack: () -> Unit,
    onSelectAccount: (AssetAccount) -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val isLiability = mode == MiuixDebtLentActivity.MODE_LIABILITY
    val title = if (isLiability) "负债" else "借出"
    val appPrefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val enableCurrency = remember { appPrefs.getBoolean("enable_currency", false) }
    val defaultCurrencySymbol = remember { appPrefs.getString("default_currency_symbol", "¥") ?: "¥" }
    val totalSym = resolveDisplayCurrencySymbol(enableCurrency, defaultCurrencySymbol)

    val pendingColor = if (isLiability) FinanceColors.expenseGreen else FinanceColors.incomeRed

    val filterTabs = remember { listOf("全部", "未结清", "已结清") }
    var filterIndex by remember { mutableIntStateOf(0) }

    val filteredStats = remember(statsList, filterIndex) {
        when (filterIndex) {
            1 -> statsList.filter { !it.isSettled }
            2 -> statsList.filter { it.isSettled }
            else -> statsList
        }
    }

    val totalRemaining = remember(statsList) { statsList.sumOf { it.remaining } }
    val pendingCount = remember(statsList) { statsList.count { !it.isSettled } }
    val settledCount = remember(statsList) { statsList.count { it.isSettled } }
    val sdfShort = remember { SimpleDateFormat("MM-dd", Locale.CHINA) }

    MiuixAdaptiveScaffold(
        title = title,
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Add,
                contentDescription = "添加$title",
                onClick = {
                    HapticUtils.tap(hostView)
                    MiuixAssetEditorActivity.startForNew(context, mode)
                },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
    ) { paddingValues, listState ->
        val settledColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = paddingValues.calculateTopPadding() + 8.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 顶部汇总卡
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (isLiability) "总待还金额" else "总待收回金额",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                        Text(
                            text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                            else "$totalSym${String.format(Locale.US, "%.2f", totalRemaining)}",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            color = pendingColor,
                            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            SummaryStatItem(label = "账户总数", value = "${statsList.size} 个")
                            SummaryStatItem(label = if (isLiability) "待还款" else "待收回", value = "$pendingCount 笔")
                            SummaryStatItem(label = "已结清", value = "$settledCount 笔")
                        }
                    }
                }
            }

            // 2. 状态筛选栏
            item {
                MiuixSlidingTabRow(
                    tabs = filterTabs,
                    selectedTabIndex = filterIndex,
                    onTabSelected = { idx ->
                        HapticUtils.tick(hostView)
                        filterIndex = idx
                    }
                )
            }

            item {
                SmallTitle(text = "${title}卡片 (${filteredStats.size})")
            }

            if (filteredStats.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "暂无${title}记录，点击右上角「+」可快速添加",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                items(filteredStats, key = { it.account.id }) { item ->
                    val acc = item.account
                    val sym = resolveDisplayCurrencySymbol(enableCurrency, defaultCurrencySymbol, acc.currencySymbol)
                    val isInstallment = acc.type == 4
                    val typeTag = when (acc.type) {
                        4 -> "分期"
                        1 -> "负债"
                        else -> "借出"
                    }
                    val statusText = when {
                        item.isSettled -> "已结清"
                        isInstallment -> "分期 ${acc.paidInstallmentsList.size}/${acc.totalInstallments}"
                        isLiability -> "待还款"
                        else -> "待收回"
                    }
                    val badgeColor = if (item.isSettled) settledColor else pendingColor

                    MiuixSubPageCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                HapticUtils.tap(hostView)
                                onSelectAccount(acc)
                            }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // 顶部：名称 + 类型标签 + 状态徽章
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = acc.name ?: "",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = typeTag,
                                            fontSize = 11.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(badgeColor.copy(alpha = 0.14f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = statusText,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = badgeColor
                                    )
                                }
                            }

                            val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                            // 核心剩余金额
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = if (isLiability) "剩余待还" else "剩余待收回",
                                        fontSize = 11.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                    Text(
                                        text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                        else "$sym${String.format(Locale.US, "%.2f", item.remaining)}",
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (item.isSettled) settledColor else pendingColor,
                                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                                if (item.settledAmount > 0.005 || isInstallment) {
                                    Text(
                                        text = if (isMasked) {
                                            if (isInstallment) "每期 ****"
                                            else "${if (isLiability) "已还" else "已收回"} ****"
                                        } else if (isInstallment) {
                                            "每期 $sym${String.format(Locale.US, "%.2f", acc.installmentAmount)}"
                                        } else {
                                            "${if (isLiability) "已还" else "已收回"} $sym${String.format(Locale.US, "%.2f", item.settledAmount)}"
                                        },
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                            }

                            // 信用账单与还款日状态区（仅启用账单日/还款日的负债账户显示）
                            val billingSummary = remember(acc, item.relatedTransactions) {
                                if (isLiability && acc.hasCreditBillingConfig()) {
                                    CreditCardBillingHelper.computeAccountSummary(acc, item.relatedTransactions)
                                } else {
                                    null
                                }
                            }
                            if (billingSummary != null) {
                                val highlightColor = Color(CreditCardBillingHelper.resolveHighlightColorInt(acc))
                                val countdownLabel = when {
                                    billingSummary.isSettledCurrentBill ->
                                        "本期已结清 · 下次出账 ${billingSummary.nextBillingDate.monthValue}月${billingSummary.nextBillingDate.dayOfMonth}日"
                                    billingSummary.daysUntilRepayment == 0 ->
                                        "今日还款日（${billingSummary.nextRepaymentDate.monthValue}月${billingSummary.nextRepaymentDate.dayOfMonth}日）"
                                    else ->
                                        "距还款 ${billingSummary.daysUntilRepayment} 天（${billingSummary.nextRepaymentDate.monthValue}月${billingSummary.nextRepaymentDate.dayOfMonth}日）"
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(highlightColor.copy(alpha = 0.11f))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = countdownLabel,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = highlightColor
                                    )
                                    val detailLine = buildString {
                                        if (isMasked) {
                                            append("本期应还 **** · 下期未出 ****")
                                            if (billingSummary.creditLimit > 0.0) {
                                                append(" · 可用 ****")
                                            }
                                        } else {
                                            append("本期应还 $sym${String.format(Locale.US, "%.2f", billingSummary.statementDue)}")
                                            append(" · 下期未出 $sym${String.format(Locale.US, "%.2f", billingSummary.unbilledAmount)}")
                                            if (billingSummary.creditLimit > 0.0) {
                                                append(" · 可用 $sym${String.format(Locale.US, "%.2f", billingSummary.availableCredit)}")
                                            }
                                        }
                                    }
                                    Text(
                                        text = detailLine,
                                        fontSize = 11.5.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                            }

                            // 进度条
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f))
                            ) {
                                val fraction = (if (billingSummary != null && billingSummary.creditLimit > 0.0) {
                                    billingSummary.usageRatio
                                } else {
                                    item.progress
                                }).coerceIn(0f, 1f)
                                if (fraction > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(fraction)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(MiuixTheme.colorScheme.primary)
                                    )
                                }
                            }

                            // 底部元数据行
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val dateStr = if (item.latestTxTime > 0L) sdfShort.format(Date(item.latestTxTime)) else "--"
                                Text(
                                    text = "关联 ${item.relatedTransactions.size} 笔账单 · 最近 $dateStr",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (billingSummary != null && item.remaining > 0.005) {
                                        val repayAmount = if (billingSummary.statementDue > 0.005) {
                                            billingSummary.statementDue
                                        } else {
                                            item.remaining
                                        }
                                        Text(
                                            text = "一键还款",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MiuixTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                                .clickable {
                                                    HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                                    MiuixAssetTransferActivity.startForRepayment(
                                                        context,
                                                        acc.id,
                                                        repayAmount,
                                                        "${acc.name ?: "信用账户"} 还款"
                                                    )
                                                }
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    Text(
                                        text = "查看账单 ›",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DebtLentDetailScreen(
    mode: Int,
    stats: AccountStats,
    allAssets: List<AssetAccount>,
    viewModel: FinanceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val account = stats.account
    val isLiability = mode == MiuixDebtLentActivity.MODE_LIABILITY
    val isInstallment = account.type == 4
    val appPrefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val enableCurrency = remember { appPrefs.getBoolean("enable_currency", false) }
    val defaultCurrencySymbol = remember { appPrefs.getString("default_currency_symbol", "¥") ?: "¥" }
    val sym = resolveDisplayCurrencySymbol(enableCurrency, defaultCurrencySymbol, account.currencySymbol)
    val incomeColor = FinanceColors.incomeRed
    val expenseColor = FinanceColors.expenseGreen
    val sdfFull = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA) }

    // 快捷还款 / 收款弹窗状态
    val showQuickSettleDialog = remember { mutableStateOf(false) }
    val normalAssets = remember(allAssets) { allAssets.filter { it.type == 0 } }
    var settleAmountText by remember { mutableStateOf("") }
    var settleNoteText by remember { mutableStateOf("") }
    var selectedNormalIdx by remember { mutableIntStateOf(0) }

    // 图片备注 & 文字描述
    val validPhotos = remember(account.photoPaths) {
        account.photoPathsList.filter { File(it).exists() }
    }
    val descText = account.noteText?.trim().orEmpty()
    var showPhotoGallery by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        MiuixAdaptiveScaffold(
            title = account.name ?: (if (isLiability) "负债详情" else "借出详情"),
            onBack = onBack,
            actions = {
                if (validPhotos.isNotEmpty()) {
                    MiuixTopBarCircleButton(
                        imageVector = MiuixIcons.Regular.MiuixImageIcon,
                        contentDescription = "查看图片备注",
                        onClick = {
                            HapticUtils.tap(hostView)
                            showPhotoGallery = true
                        },
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
                MiuixTopBarCircleButton(
                    imageVector = MiuixIcons.Regular.Edit,
                    contentDescription = "编辑账户",
                    onClick = {
                        HapticUtils.tap(hostView)
                        MiuixAssetEditorActivity.startForEdit(context, account.id)
                    },
                    modifier = Modifier.padding(end = 14.dp)
                )
            }
        ) { paddingValues, listState ->
        val settledColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = paddingValues.calculateTopPadding() + 8.dp,
                bottom = paddingValues.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 0. 可选文字描述板块（位于标题下方、当前剩余待还/待收回卡片上方）
            if (descText.isNotEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "文字描述",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Text(
                                text = descText,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // 1. 账户摘要与快捷操作卡
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (isLiability) "当前剩余待还" else "当前剩余待收回",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                        Text(
                            text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                            else "$sym${String.format(Locale.US, "%.2f", stats.remaining)}",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isLiability) expenseColor else incomeColor,
                            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            SummaryStatItem(
                                label = if (isInstallment) "分期总额" else if (isLiability) "累计待还+已还" else "累计借出",
                                value = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                else "$sym${String.format(Locale.US, "%.2f", stats.remaining + stats.settledAmount)}"
                            )
                            SummaryStatItem(
                                label = if (isLiability) "累计已还" else "累计收回",
                                value = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                else "$sym${String.format(Locale.US, "%.2f", stats.settledAmount)}"
                            )
                            SummaryStatItem(
                                label = "关联账单",
                                value = "${stats.relatedTransactions.size} 笔"
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (isInstallment) {
                                TextButton(
                                    text = "分期还款明细",
                                    onClick = {
                                        HapticUtils.tap(hostView)
                                        MiuixInstallmentDetailActivity.start(context, account.id)
                                    },
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                TextButton(
                                    text = if (isLiability) "记一笔还款" else "记一笔收款",
                                    onClick = {
                                        HapticUtils.tap(hostView)
                                        settleAmountText = if (stats.remaining > 0.0) {
                                            String.format(Locale.US, "%.2f", stats.remaining)
                                        } else ""
                                        settleNoteText = ""
                                        selectedNormalIdx = 0
                                        showQuickSettleDialog.value = true
                                    },
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            TextButton(
                                text = "编辑账户",
                                onClick = {
                                    HapticUtils.tap(hostView)
                                    MiuixAssetEditorActivity.startForEdit(context, account.id)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = "关联账单 (${stats.relatedTransactions.size})")
            }

            if (stats.relatedTransactions.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "暂无与「${account.name}」关联的账单记录",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                items(stats.relatedTransactions, key = { it.id }) { tx ->
                    val txSym = resolveDisplayCurrencySymbol(enableCurrency, defaultCurrencySymbol, tx.currencySymbol)
                    val amountPrefix = when (tx.type) {
                        1 -> "+"
                        0 -> "-"
                        else -> ""
                    }
                    val amountColor = when (tx.type) {
                        1 -> incomeColor
                        0 -> expenseColor
                        else -> MiuixTheme.colorScheme.primary
                    }
                    val subtitle = buildList {
                        if (!tx.note.isNullOrBlank()) add(tx.note.trim())
                        if (!tx.remark.isNullOrBlank() && tx.remark.trim() != tx.note?.trim()) add(tx.remark.trim())
                    }.joinToString(" · ")

                    MiuixSubPageCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                HapticUtils.tap(hostView)
                                MiuixRecordEditorActivity.startForEdit(context, tx.id)
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = tx.category ?: "未分类",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    if (!tx.subCategory.isNullOrBlank()) {
                                        Text(
                                            text = tx.subCategory,
                                            fontSize = 12.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                }
                                if (subtitle.isNotEmpty()) {
                                    Text(
                                        text = subtitle,
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = sdfFull.format(Date(tx.date)),
                                    fontSize = 11.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                            Text(
                                text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                else "$amountPrefix$txSym${String.format(Locale.US, "%.2f", abs(tx.amount))}",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = amountColor,
                                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
            }
        }

        // 快捷还款 / 收款弹窗（常驻 WindowDialog 以保留原生退场动画）
        val actionTitle = if (isLiability) "记一笔还款" else "记一笔收款"
        val assetDropdownLabel = if (isLiability) "付款账户" else "收款账户"
        val assetNames = normalAssets.map { a ->
            val s = resolveDisplayCurrencySymbol(enableCurrency, defaultCurrencySymbol, a.currencySymbol)
            "${a.name} ($s${String.format(Locale.US, "%.2f", a.amount)})"
        }

        WindowDialog(
            show = showQuickSettleDialog,
            title = actionTitle,
            summary = if (isLiability) "从资产账户向「${account.name}」还款" else "从「${account.name}」收回款项至资产账户",
            onDismissRequest = { showQuickSettleDialog.value = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (assetNames.isNotEmpty()) {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperDropdown(
                            title = assetDropdownLabel,
                            items = assetNames,
                            selectedIndex = selectedNormalIdx.coerceIn(0, assetNames.lastIndex),
                            onSelectedIndexChange = { selectedNormalIdx = it }
                        )
                    }
                } else {
                    Text(
                        text = "请先在资产模块添加至少一个普通资产账户",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }

                TextField(
                    value = settleAmountText,
                    onValueChange = { s ->
                        val sb = StringBuilder()
                        var dot = false
                        for (c in s) {
                                if (c in '0'..'9') sb.append(c)
                                else if (c == '.' && !dot) {
                                    dot = true
                                    if (sb.isEmpty()) sb.append('0')
                                    sb.append(c)
                                }
                            }
                            settleAmountText = sb.toString()
                        },
                        label = if (sym.isNotEmpty()) "${if (isLiability) "还款" else "收款"}金额 ($sym)" else "${if (isLiability) "还款" else "收款"}金额",
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )

                    TextField(
                        value = settleNoteText,
                        onValueChange = { settleNoteText = it },
                        label = "备注（选填）",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TextButton(
                            text = "取消",
                            onClick = { showQuickSettleDialog.value = false },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "确认",
                            onClick = {
                                val chosenNormal = normalAssets.getOrNull(selectedNormalIdx)
                                val amount = settleAmountText.trim().toDoubleOrNull()
                                if (chosenNormal == null) {
                                    HapticUtils.reject(hostView)
                                    Toast.makeText(context, "请先添加普通资产账户", Toast.LENGTH_SHORT).show()
                                    return@TextButton
                                }
                                if (amount == null || amount <= 0.0) {
                                    HapticUtils.reject(hostView)
                                    Toast.makeText(context, "请输入有效金额", Toast.LENGTH_SHORT).show()
                                    return@TextButton
                                }
                                val finalNote = settleNoteText.trim().ifEmpty {
                                    if (isLiability) "偿还${account.name}" else "收回${account.name}"
                                }
                                if (isLiability) {
                                    viewModel.transferAsset(chosenNormal, account, amount, 0.0, finalNote)
                                } else {
                                    viewModel.transferAsset(account, chosenNormal, amount, 0.0, finalNote)
                                }
                                HapticUtils.confirm(hostView)
                                Toast.makeText(context, if (isLiability) "还款记录已保存" else "收款记录已保存", Toast.LENGTH_SHORT).show()
                                showQuickSettleDialog.value = false
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 全屏多图查看器
        if (showPhotoGallery && validPhotos.isNotEmpty()) {
            BackHandler { showPhotoGallery = false }
            val pagerState = rememberPagerState(pageCount = { validPhotos.size })
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .clickable(enabled = true) {}
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val path = validPhotos[page]
                    val bmp = remember(path) { loadThumbnailBitmap(path, 1600) }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 72.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "凭证图片 ${page + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(14.dp))
                            )
                        }
                    }
                }

                // 顶部页码 + 关闭按钮
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${validPhotos.size}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.18f))
                            .clickable {
                                HapticUtils.tap(hostView)
                                showPhotoGallery = false
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "×",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStatItem(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface
        )
    }
}
