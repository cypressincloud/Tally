package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 报销与退款集中管理页（Miuix 风格）：
 * 展示所有「待报销」与「已抵扣/已报销」支出账单，支持一键核销入账与撤销抵扣。
 */
class MiuixReimburseActivity : ComponentActivity() {

    companion object {
        private fun findActivity(context: Context?): android.app.Activity? {
            var cur = context
            while (cur is android.content.ContextWrapper) {
                if (cur is android.app.Activity) return cur
                cur = cur.baseContext
            }
            return cur as? android.app.Activity
        }

        @JvmStatic
        fun start(context: Context) {
            startFromBounds(context, null)
        }

        @JvmStatic
        fun startFromBounds(context: Context, bounds: CardSourceBounds?) {
            val intent = Intent(context, MiuixReimburseActivity::class.java).apply {
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            findActivity(context)?.let { act ->
                CardSourceBounds.disableActivityTransition(act, isOpen = true)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)
        val viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val sourceBounds = CardSourceBounds.readFromIntent(intent)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    finish()
                    CardSourceBounds.disableActivityTransition(this, isOpen = false)
                }
            ) { controller ->
                MiuixReimburseScreen(
                    viewModel = viewModel,
                    onBack = { controller.dismiss() }
                )
            }
        }
    }
}

@Composable
private fun MiuixReimburseScreen(
    viewModel: FinanceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val showCurrency = remember { prefs.getBoolean("enable_currency", false) }
    val defaultSymbol = remember { prefs.getString("default_currency_symbol", "¥") ?: "¥" }
    val sym = if (showCurrency) defaultSymbol else ""

    val allReimburseList by viewModel.reimburseHistoryTransactionsLive.observeAsState(emptyList())
    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val assetMap = remember(allAssets) { allAssets.associateBy { it.id } }

    val pendingList = remember(allReimburseList) {
        allReimburseList.filter { it.reimburseStatus == Transaction.REIMBURSE_PENDING }
    }
    val doneList = remember(allReimburseList) {
        allReimburseList.filter { it.reimburseStatus != Transaction.REIMBURSE_PENDING && it.hasReimbursement() }
    }

    val totalPendingAmount = remember(pendingList) { pendingList.sumOf { it.pendingReimburseAmount } }
    val totalReimbursedAmount = remember(allReimburseList) { allReimburseList.sumOf { it.reimbursedAmount } }

    var selectedTab by remember { mutableIntStateOf(0) } // 0=待报销, 1=已抵扣, 2=全部
    val tabLabels = remember { listOf("待报销", "已抵扣", "全部") }

    val displayedList = remember(selectedTab, pendingList, doneList, allReimburseList) {
        when (selectedTab) {
            0 -> pendingList
            1 -> doneList
            else -> allReimburseList
        }
    }

    var targetTxForReimburse by remember { mutableStateOf<Transaction?>(null) }
    var targetTxForRevoke by remember { mutableStateOf<Transaction?>(null) }

    MiuixAdaptiveScaffold(
        title = "报销与退款",
        onBack = onBack
    ) { paddingValues, listState ->
        val isDark = ThemeConfig.isMiuixEffectiveDark(context)
        val amber = Color(0xFFFF9500)
        val green = if (isDark) FinanceColors.GreenDark else FinanceColors.GreenLight

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 总览卡片
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp)
                    ) {
                        Text(
                            text = "待报销总额",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Spacer(Modifier.height(6.dp))
                        val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                        Text(
                            text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                            else String.format(Locale.CHINA, "%s%.2f", sym, totalPendingAmount),
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (totalPendingAmount > 0.004) amber else green
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            ReimburseStatCell(
                                label = "待报销",
                                value = "${pendingList.size} 笔",
                                modifier = Modifier.weight(1f)
                            )
                            ReimburseStatCell(
                                label = "累计已抵扣",
                                value = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                else String.format(Locale.CHINA, "%s%.2f", sym, totalReimbursedAmount),
                                modifier = Modifier.weight(1f)
                            )
                            ReimburseStatCell(
                                label = "已结清",
                                value = "${doneList.size} 笔",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 2. 分段筛选栏
            item {
                MiuixSlidingTabRow(
                    tabs = tabLabels,
                    selectedTabIndex = selectedTab,
                    onTabSelected = { idx ->
                        HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                        selectedTab = idx
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 3. 账单列表 / 空态
            if (displayedList.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 42.dp, horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = when (selectedTab) {
                                    0 -> "暂无待报销账单"
                                    1 -> "暂无已抵扣记录"
                                    else -> "暂无报销或退款记录"
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "在「记一笔」或任意历史支出账单中，可标记待报销或直接发起报销 / 退款抵扣。",
                                fontSize = 12.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                items(displayedList, key = { it.id }) { tx ->
                    ReimburseBillCard(
                        tx = tx,
                        sym = if (showCurrency) (tx.currencySymbol?.takeIf { it.isNotEmpty() } ?: defaultSymbol) else "",
                        payAssetName = assetMap[tx.assetId]?.name,
                        reimburseAssetName = assetMap[tx.reimburseAssetId]?.name,
                        onOpenDetail = {
                            MiuixRecordEditorActivity.startForEdit(context, tx.id)
                        },
                        onReimburse = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            targetTxForReimburse = tx
                        },
                        onRevoke = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            targetTxForRevoke = tx
                        }
                    )
                }
            }
        }

        // 核销 / 抵扣弹窗
        MiuixReimburseActionDialog(
            tx = targetTxForReimburse,
            assets = allAssets,
            showCurrency = showCurrency,
            defaultSymbol = defaultSymbol,
            onDismiss = { targetTxForReimburse = null },
            onConfirm = { txId, deltaAmount, targetAssetId, reimburseTime ->
                viewModel.applyReimbursement(txId, deltaAmount, targetAssetId, reimburseTime) { ok ->
                    if (ok) {
                        Toast.makeText(context, "已抵扣 ${String.format(Locale.CHINA, "%.2f", deltaAmount)}", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "抵扣失败，请检查金额", Toast.LENGTH_SHORT).show()
                    }
                }
                targetTxForReimburse = null
            }
        )

        // 撤销抵扣确认弹窗
        MiuixRevokeReimburseDialog(
            tx = targetTxForRevoke,
            showCurrency = showCurrency,
            defaultSymbol = defaultSymbol,
            onDismiss = { targetTxForRevoke = null },
            onConfirm = { txId, revertToPending ->
                viewModel.revokeReimbursement(txId, revertToPending) { ok ->
                    if (ok) {
                        Toast.makeText(context, "已撤销抵扣并回滚资产余额", Toast.LENGTH_SHORT).show()
                    }
                }
                targetTxForRevoke = null
            }
        )
    }
}

@Composable
private fun ReimburseStatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ReimburseBillCard(
    tx: Transaction,
    sym: String,
    payAssetName: String?,
    reimburseAssetName: String?,
    onOpenDetail: () -> Unit,
    onReimburse: () -> Unit,
    onRevoke: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA) }
    val cleanRemark = remember(tx.note, tx.remark) { ThemeConfig.extractEditableRemark(tx.note, tx.remark) }
    val isPending = tx.reimburseStatus == Transaction.REIMBURSE_PENDING
    val remaining = tx.remainingReimbursableAmount
    val amber = Color(0xFFFF9500)
    val primary = MiuixTheme.colorScheme.primary
    val badgeColor = if (isPending) amber else primary
    val badgeText = when {
        isPending && tx.hasReimbursement() -> "待报销 · 部分已抵"
        isPending -> "待报销"
        tx.effectiveAmount <= 0.004 -> "已全额抵扣"
        else -> "部分抵扣"
    }

    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenDetail)
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tx.category ?: "支出",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                if (!tx.subCategory.isNullOrBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = tx.subCategory,
                        fontSize = 11.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MiuixTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = badgeText,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = badgeColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(badgeColor.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            Spacer(Modifier.height(6.dp))
            val metaLine = buildList {
                add(dateFmt.format(Date(tx.date)))
                if (!payAssetName.isNullOrBlank()) add(payAssetName)
                if (cleanRemark.isNotEmpty()) add(cleanRemark)
            }.joinToString(" · ")
            Text(
                text = metaLine,
                fontSize = 12.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(12.dp))
            val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = if (isMasked) "原支出 ****" else String.format(Locale.CHINA, "原支出 %s%.2f", sym, tx.amount),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    if (tx.hasReimbursement()) {
                        val destHint = if (!reimburseAssetName.isNullOrBlank()) " → $reimburseAssetName" else ""
                        Text(
                            text = if (isMasked) "已抵扣 ****$destHint" else String.format(Locale.CHINA, "已抵扣 %s%.2f%s", sym, tx.reimbursedAmount, destHint),
                            fontSize = 12.sp,
                            color = primary
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (isPending) "待报销" else "净支出",
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                        else String.format(Locale.CHINA, "%s%.2f", sym, if (isPending) remaining else tx.effectiveAmount),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isPending) amber else MiuixTheme.colorScheme.onSurface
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
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (tx.hasReimbursement()) {
                    MiuixGlassTextButton(
                        text = "撤销抵扣",
                        onClick = onRevoke,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (remaining > 0.004) {
                    MiuixGlassTextButton(
                        text = if (isPending) "去核销" else "继续抵扣",
                        primary = true,
                        onClick = onReimburse,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * 可复用的「报销 / 退款抵扣」原生 Miuix 弹窗（供 MiuixRecordEditorActivity 与 MiuixReimburseActivity 共用）。
 */
@Composable
fun MiuixReimburseActionDialog(
    tx: Transaction?,
    assets: List<AssetAccount>,
    showCurrency: Boolean,
    defaultSymbol: String,
    onDismiss: () -> Unit,
    onConfirm: (txId: Int, deltaAmount: Double, targetAssetId: Int, reimburseTime: Long) -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    var cachedTx by remember { mutableStateOf<Transaction?>(null) }
    if (tx != null) cachedTx = tx
    val currentTx = tx ?: cachedTx

    val remaining = currentTx?.remainingReimbursableAmount ?: 0.0
    val sym = if (showCurrency) (currentTx?.currencySymbol?.takeIf { it.isNotEmpty() } ?: defaultSymbol) else ""

    // 可选入账资产：普通资产(0) 与 信用卡/负债(1)
    val targetAssets = remember(assets) {
        assets.filter { it.type == 0 || it.type == 1 }
    }
    val assetLabels = remember(targetAssets) {
        listOf("不关联资产") + targetAssets.map { a ->
            val tag = if (a.type == 1) "（负债/信用）" else ""
            "${a.name}$tag"
        }
    }

    var amountInput by remember(tx?.id, tx?.reimbursedAmount) {
        mutableStateOf(if (remaining > 0.004) String.format(Locale.US, "%.2f", remaining) else "")
    }
    var selectedAssetIdx by remember(tx?.id, targetAssets) {
        val defaultIdx = if (currentTx != null && currentTx.assetId > 0) {
            val found = targetAssets.indexOfFirst { it.id == currentTx.assetId }
            if (found >= 0) found + 1 else 0
        } else 0
        mutableIntStateOf(defaultIdx)
    }
    var selectedTime by remember(tx?.id) { mutableLongStateOf(System.currentTimeMillis()) }
    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd", Locale.CHINA) }

    WindowDialog(
        show = tx != null,
        title = "报销 / 退款抵扣",
        summary = if (currentTx != null) {
            String.format(Locale.CHINA, "原支出 %s%.2f · 剩余可抵 %s%.2f", sym, currentTx.amount, sym, remaining)
        } else null,
        onDismissRequest = onDismiss
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextField(
                value = amountInput,
                onValueChange = { raw ->
                    amountInput = raw.filter { it.isDigit() || it == '.' }
                },
                label = "本次抵扣金额${if (sym.isNotEmpty()) " ($sym)" else ""}",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // 快捷金额胶囊
            if (remaining > 0.004) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val half = remaining / 2.0
                    ReimburseQuickChip(
                        text = "全额 ${String.format(Locale.US, "%.2f", remaining)}",
                        onClick = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                            amountInput = String.format(Locale.US, "%.2f", remaining)
                        }
                    )
                    ReimburseQuickChip(
                        text = "一半 ${String.format(Locale.US, "%.2f", half)}",
                        onClick = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                            amountInput = String.format(Locale.US, "%.2f", half)
                        }
                    )
                }
            }

            SuperDropdown(
                title = "入账资产",
                summary = "选择回款进入的账户（信用卡将自动抵减待还）",
                items = assetLabels,
                selectedIndex = selectedAssetIdx.coerceIn(0, assetLabels.lastIndex),
                onSelectedIndexChange = { selectedAssetIdx = it }
            )

            SuperArrow(
                title = "到账日期",
                summary = dateFmt.format(Date(selectedTime)),
                onClick = {
                    val cal = java.util.Calendar.getInstance().apply { timeInMillis = selectedTime }
                    MiuixDatePickerHelper.showDatePicker(
                        context,
                        cal.get(java.util.Calendar.YEAR),
                        cal.get(java.util.Calendar.MONTH) + 1,
                        cal.get(java.util.Calendar.DAY_OF_MONTH)
                    ) { y, m, d ->
                        val picked = java.util.Calendar.getInstance().apply {
                            set(y, m - 1, d, 12, 0, 0)
                        }
                        selectedTime = picked.timeInMillis
                    }
                }
            )

            Spacer(Modifier.height(4.dp))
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
                    text = "确认抵扣",
                    onClick = {
                        val target = currentTx ?: return@TextButton
                        val parsed = amountInput.trim().toDoubleOrNull()
                        if (parsed == null || parsed <= 0.004) {
                            Toast.makeText(context, "请输入大于 0 的抵扣金额", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        if (parsed > remaining + 0.005) {
                            Toast.makeText(
                                context,
                                "抵扣金额不能超过剩余可抵金额 ${String.format(Locale.US, "%.2f", remaining)}",
                                Toast.LENGTH_SHORT
                            ).show()
                            return@TextButton
                        }
                        val assetId = if (selectedAssetIdx > 0 && selectedAssetIdx - 1 < targetAssets.size) {
                            targetAssets[selectedAssetIdx - 1].id
                        } else 0
                        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                        onConfirm(target.id, parsed, assetId, selectedTime)
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ReimburseQuickChip(
    text: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.primary
        )
    }
}

/**
 * 可复用的「撤销报销 / 退款抵扣」确认弹窗。
 */
@Composable
fun MiuixRevokeReimburseDialog(
    tx: Transaction?,
    showCurrency: Boolean,
    defaultSymbol: String,
    onDismiss: () -> Unit,
    onConfirm: (txId: Int, revertToPending: Boolean) -> Unit
) {
    var cachedTx by remember { mutableStateOf<Transaction?>(null) }
    if (tx != null) cachedTx = tx
    val currentTx = tx ?: cachedTx
    val sym = if (showCurrency) (currentTx?.currencySymbol?.takeIf { it.isNotEmpty() } ?: defaultSymbol) else ""

    WindowDialog(
        show = tx != null,
        title = "撤销报销 / 退款抵扣",
        summary = if (currentTx != null) {
            String.format(
                Locale.CHINA,
                "将清零已抵扣的 %s%.2f，并同步回滚入账资产余额。撤销后希望如何标记该账单？",
                sym,
                currentTx.reimbursedAmount
            )
        } else null,
        onDismissRequest = onDismiss
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                text = "撤销并恢复为「待报销」",
                onClick = {
                    val target = currentTx ?: return@TextButton
                    onConfirm(target.id, true)
                },
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(
                text = "撤销并恢复为普通支出",
                onClick = {
                    val target = currentTx ?: return@TextButton
                    onConfirm(target.id, false)
                },
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(
                text = "取消",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
