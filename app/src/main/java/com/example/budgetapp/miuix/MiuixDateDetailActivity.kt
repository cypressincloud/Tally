package com.example.budgetapp.miuix

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Full-screen Miuix page opened when double-tapping a date cell in RecordFragment.
 */
class MiuixDateDetailActivity : ComponentActivity() {

    private lateinit var viewModel: FinanceViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixViewStyler.applySystemBars(this)

        viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val epochDay = intent.getLongExtra(EXTRA_EPOCH_DAY, LocalDate.now().toEpochDay())
        val targetDate = LocalDate.ofEpochDay(epochDay)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)
        CardSourceBounds.disableActivityTransition(this, isOpen = true)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    finish()
                    CardSourceBounds.disableActivityTransition(this@MiuixDateDetailActivity, isOpen = false)
                }
            ) { controller ->
                MiuixDateDetailScreen(
                    date = targetDate,
                    viewModel = viewModel,
                    onBack = { controller.dismiss() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_EPOCH_DAY = "extra_epoch_day"

        @JvmStatic
        fun start(context: Context, date: LocalDate) {
            val intent = Intent(context, MiuixDateDetailActivity::class.java).apply {
                putExtra(EXTRA_EPOCH_DAY, date.toEpochDay())
            }
            context.startActivity(intent)
        }

        @JvmStatic
        fun startFromBounds(context: Context, date: LocalDate, bounds: CardSourceBounds?) {
            val intent = Intent(context, MiuixDateDetailActivity::class.java).apply {
                putExtra(EXTRA_EPOCH_DAY, date.toEpochDay())
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            if (bounds != null && context is Activity) {
                CardSourceBounds.disableActivityTransition(context, isOpen = true)
            }
        }
    }
}

@Composable
private fun MiuixDateDetailScreen(
    date: LocalDate,
    viewModel: FinanceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val dayRangeLive = remember(date) {
        val zone = ZoneId.systemDefault()
        val startMs = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        viewModel.observeTransactionsInRange(startMs, endMs)
    }
    val allTransactions by dayRangeLive.observeAsState(emptyList())
    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val allLedgers by viewModel.allLedgers.observeAsState(emptyList())
    val effectiveLedgerId by viewModel.effectiveLedgerId.observeAsState(
        com.example.budgetapp.util.LedgerManager.getEffectiveLedgerId(context)
    )
    val isMultiLedgerEnabled = remember(context) {
        com.example.budgetapp.util.LedgerManager.isMultiLedgerEnabled(context)
    }
    val showLedgerBadge = isMultiLedgerEnabled && effectiveLedgerId == com.example.budgetapp.util.LedgerManager.TOTAL_LEDGER_ID

    val assetMap = remember(allAssets) {
        allAssets.associateBy { it.id }
    }
    val ledgerNameMap = remember(allLedgers) {
        allLedgers.associate { it.id to it.name }
    }

    val dayTransactions = remember(allTransactions, date) {
        allTransactions.filter { tx ->
            val txDate = Instant.ofEpochMilli(tx.date)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
            txDate == date
        }.sortedByDescending { it.date }
    }

    val (dayIncome, dayExpense) = remember(dayTransactions) {
        var inc = 0.0
        var exp = 0.0
        for (tx in dayTransactions) {
            val isTransfer = tx.type == 2 || "资产互转" == tx.category
            if (isTransfer) continue
            if (tx.type == 1) inc += tx.amount
            else if (tx.type == 0) exp += tx.effectiveAmount
        }
        inc to exp
    }
    val dayBalance = dayIncome - dayExpense

    val titleText = remember(date) {
        date.format(DateTimeFormatter.ofPattern("M月d日", Locale.CHINA))
    }
    val fullDateText = remember(date) {
        date.format(DateTimeFormatter.ofPattern("yyyy年MM月dd日 EEEE", Locale.CHINA))
    }

    var showOvertimeDialog by remember { mutableStateOf(false) }
    var deletingTransfer by remember { mutableStateOf<Transaction?>(null) }
    val hideOvertime = remember(context) { ThemeConfig.isHideOvertimeEnabled(context) }

    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    val incomeColor = Color(if (isDark) 0xFFFF6B6B else 0xFFE53935)
    val expenseColor = Color(if (isDark) 0xFF52D18A else 0xFF2E9E5B)

    MiuixAdaptiveScaffold(
        title = titleText,
        onBack = onBack,
        actions = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 10.dp)
            ) {
                if (!hideOvertime) {
                    MiuixTopBarCircleButton(
                        imageVector = miuixOvertimeIcon,
                        contentDescription = "记加班",
                        onClick = {
                            com.example.budgetapp.util.HapticUtils.tap(hostView)
                            showOvertimeDialog = true
                        }
                    )
                }
                MiuixTopBarCircleButton(
                    imageVector = MiuixIcons.Regular.Add,
                    contentDescription = "记一笔",
                    onClick = {
                        com.example.budgetapp.util.HapticUtils.tap(hostView)
                        MiuixRecordEditorActivity.startForNew(context, date)
                    }
                )
            }
        }
    ) { paddingValues, listState ->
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
            // 1. Daily Summary Card
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = fullDateText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${dayTransactions.size} 笔账单",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        val detailPrefs = remember(context) {
                            context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                        }
                        val isCurrencyEnabled = remember(detailPrefs) {
                            detailPrefs.getBoolean("enable_currency", false)
                        }
                        val summarySymbol = remember(detailPrefs, isCurrencyEnabled) {
                            if (isCurrencyEnabled) (detailPrefs.getString("default_currency_symbol", "¥") ?: "¥") else ""
                        }
                        val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                        Row(modifier = Modifier.fillMaxWidth()) {
                            SummaryStatColumn(
                                label = "支出",
                                value = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                else String.format(Locale.CHINA, "-%s%.2f", summarySymbol, dayExpense),
                                valueColor = expenseColor,
                                modifier = Modifier.weight(1f)
                            )
                            SummaryStatColumn(
                                label = "收入",
                                value = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                else String.format(Locale.CHINA, "+%s%.2f", summarySymbol, dayIncome),
                                valueColor = incomeColor,
                                modifier = Modifier.weight(1f)
                            )
                            SummaryStatColumn(
                                label = "结余",
                                value = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                else String.format(
                                    Locale.CHINA,
                                    "%s%s%.2f",
                                    if (dayBalance >= 0) "+" else "-",
                                    summarySymbol,
                                    kotlin.math.abs(dayBalance)
                                ),
                                valueColor = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 2. Transaction List
            item {
                SmallTitle(text = "当日账单明细")
                if (dayTransactions.isEmpty()) {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp, horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "当日暂无账单记录",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "点击右上角「+」按钮添加记录",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                } else {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        dayTransactions.forEachIndexed { index, tx ->
                            MiuixTransactionListRow(
                                tx = tx,
                                asset = assetMap[tx.assetId],
                                targetAsset = if (tx.type == 2 && tx.targetAssetId > 0) assetMap[tx.targetAssetId] else null,
                                ledgerName = if (showLedgerBadge) ledgerNameMap[tx.ledgerId] else null,
                                incomeColor = incomeColor,
                                expenseColor = expenseColor,
                                onClick = { bounds ->
                                    if ("PREVIEW_BILL" == tx.remark) {
                                        Toast.makeText(context, "待扣费账单：到达日期后将自动执行", Toast.LENGTH_SHORT).show()
                                        return@MiuixTransactionListRow
                                    }
                                    MiuixRecordEditorActivity.startForEditFromBounds(context, tx.id, bounds)
                                }
                            )
                            if (index < dayTransactions.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
                    }
                }
            }
        }

        // Overtime & Delete Transfer Dialogs (原生 Miuix WindowDialog + 自定义壁纸实时毛玻璃)
        BudgetMiuixTheme {
            val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
            val defaultRate = remember(date) {
                val cfg = com.example.budgetapp.util.AssistantConfig(context)
                val isWeekday = date.dayOfWeek.value <= 5
                if (isWeekday) cfg.weekdayOvertimeRate else cfg.holidayOvertimeRate
            }
            var rateText by remember(defaultRate) { mutableStateOf(if (defaultRate > 0f) defaultRate.toString() else "") }
            var hoursText by remember { mutableStateOf("") }
            androidx.compose.runtime.LaunchedEffect(showOvertimeDialog) {
                if (showOvertimeDialog) {
                    rateText = if (defaultRate > 0f) defaultRate.toString() else ""
                    hoursText = ""
                }
            }
            val previewPay = remember(rateText, hoursText) {
                val r = rateText.toDoubleOrNull() ?: 0.0
                val h = hoursText.toDoubleOrNull() ?: 0.0
                r * h
            }

            WindowDialog(
                show = showOvertimeDialog,
                title = "记录加班",
                summary = String.format(Locale.CHINA, "预计加班收入：+%.2f", previewPay),
                onDismissRequest = { showOvertimeDialog = false }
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
                            onClick = { showOvertimeDialog = false },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "保存",
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            onClick = {
                                val r = rateText.toDoubleOrNull()
                                val h = hoursText.toDoubleOrNull()
                                if (r == null || h == null || r <= 0 || h <= 0) {
                                    Toast.makeText(context, "请输入有效的时薪和时长", Toast.LENGTH_SHORT).show()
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
                                tx.ledgerId = com.example.budgetapp.util.LedgerManager.resolveInAppDefaultTargetLedgerId(
                                    context, allLedgers
                                )
                                viewModel.addTransaction(tx)
                                showOvertimeDialog = false
                                Toast.makeText(context, "已记录加班", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Delete Transfer Confirmation Dialog
            WindowDialog(
                show = deletingTransfer != null,
                title = "删除资产转移记录",
                summary = "确定要删除这条资产转移记录吗？",
                onDismissRequest = { deletingTransfer = null }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { deletingTransfer = null },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "删除",
                        colors = ButtonDefaults.textButtonColors(
                            color = MiuixTheme.colorScheme.errorContainer,
                            textColor = MiuixTheme.colorScheme.onErrorContainer
                        ),
                        onClick = {
                            val targetTransfer = deletingTransfer ?: return@TextButton
                            viewModel.deleteTransaction(targetTransfer)
                            deletingTransfer = null
                            Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryStatColumn(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MiuixTransactionListRow(
    tx: Transaction,
    asset: AssetAccount?,
    targetAsset: AssetAccount? = null,
    ledgerName: String? = null,
    incomeColor: Color,
    expenseColor: Color,
    onClick: (CardSourceBounds?) -> Unit
) {
    var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val timeText = remember(tx.date) {
        SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(tx.date))
    }
    val context = LocalContext.current
    val isCurrencyEnabled = remember(context) {
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getBoolean("enable_currency", false)
    }
    val defaultSymbol = remember(context) {
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getString("default_currency_symbol", "¥") ?: "¥"
    }
    val symbol = if (isCurrencyEnabled) {
        if (!tx.currencySymbol.isNullOrEmpty()) tx.currencySymbol else defaultSymbol
    } else {
        ""
    }
    val isTransfer = tx.type == 2 || "资产互转" == tx.category
    val amountColor = when {
        isTransfer -> MiuixTheme.colorScheme.primary
        tx.type == 1 || tx.type == 3 -> incomeColor
        else -> expenseColor
    }
    val amountPrefix = when {
        isTransfer -> "⇄ "
        tx.type == 1 || tx.type == 3 -> "+"
        else -> "-"
    }
    val singleLineRemark = remember(context) {
        ThemeConfig.isSingleLineRemarkEnabled(context)
    }
    val subtitleParts = buildList {
        add(timeText)
        if (!tx.targetObject.isNullOrBlank()) add(tx.targetObject)
        val cleanRemark = ThemeConfig.extractEditableRemark(tx.note, tx.remark)
        if (cleanRemark.isNotEmpty()) add(cleanRemark)
    }

    val hostView = androidx.compose.ui.platform.LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { rowCoords = it }
            .clickable { onClick(CardSourceBounds.fromLayoutCoordinates(rowCoords, 16f, hostView)) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = tx.category ?: "未分类",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!tx.subCategory.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tx.subCategory,
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MiuixTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                val parsedTags = remember(tx.tags) { com.example.budgetapp.util.TagManager.parseTags(tx.tags) }
                if (parsedTags.isNotEmpty()) {
                    parsedTags.take(2).forEach { tag ->
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "#$tag",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (parsedTags.size > 2) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "+${parsedTags.size - 2}",
                            fontSize = 10.5.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
                if (isTransfer && tx.transferFee > 0.004) {
                    Spacer(modifier = Modifier.width(6.dp))
                    val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                    Text(
                        text = if (isMasked) "手续费 ****" else String.format(Locale.CHINA, "手续费 %s%.2f", symbol, tx.transferFee),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (tx.type == 0 && tx.reimburseStatus == Transaction.REIMBURSE_PENDING) {
                    Spacer(modifier = Modifier.width(6.dp))
                    val badgeColor = Color(0xFFFF9500)
                    Text(
                        text = if (tx.hasReimbursement()) "待报销" else "待报销",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = badgeColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(badgeColor.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                } else if (tx.hasReimbursement()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    val badgeColor = MiuixTheme.colorScheme.primary
                    Text(
                        text = if (tx.effectiveAmount <= 0.004) "已报销" else "已抵扣",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = badgeColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(badgeColor.copy(alpha = 0.12f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (!ledgerName.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = ledgerName,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            if (subtitleParts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitleParts.joinToString(" · "),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = if (singleLineRemark) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))
        val shownAmount = if (tx.type == 0) tx.effectiveAmount else tx.amount
        val effectivePrefix = if (tx.type == 0 && tx.hasReimbursement() && shownAmount <= 0.004) "" else amountPrefix
        val effectiveAmountColor = if (tx.type == 0 && tx.hasReimbursement() && shownAmount <= 0.004) {
            MiuixTheme.colorScheme.onSurfaceVariantSummary
        } else amountColor
        Column(horizontalAlignment = Alignment.End) {
            val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
            Text(
                text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                else String.format(Locale.CHINA, "%s%s%.2f", effectivePrefix, symbol, shownAmount),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = effectiveAmountColor
            )
            if (tx.hasReimbursement()) {
                Text(
                    text = if (isMasked) "原 **** · 已抵 ****"
                    else String.format(Locale.CHINA, "原 %s%.2f · 已抵 %s%.2f", symbol, tx.amount, symbol, tx.reimbursedAmount),
                    fontSize = 10.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            if (asset != null) {
                Spacer(modifier = Modifier.height(3.dp))
                val defaultAssetColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
                val assetColor = remember(asset.colorType, asset.customColorHex, incomeColor, expenseColor, defaultAssetColor) {
                    when (asset.colorType) {
                        1 -> incomeColor
                        2 -> expenseColor
                        3 -> {
                            val raw = asset.customColorHex?.trim().orEmpty()
                            if (raw.isNotEmpty()) {
                                val normalized = if (raw.startsWith("#")) raw else "#$raw"
                                try {
                                    Color(android.graphics.Color.parseColor(normalized))
                                } catch (_: Exception) {
                                    defaultAssetColor
                                }
                            } else {
                                defaultAssetColor
                            }
                        }
                        else -> defaultAssetColor
                    }
                }
                val hasSvg = AssetIconHelper.hasSvgIcon(asset.svgIcon)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasSvg) {
                        AndroidView(
                            modifier = Modifier.size(14.dp),
                            factory = { ctx -> android.widget.ImageView(ctx) },
                            update = { iv -> AssetIconHelper.bindSvgIcon(iv, asset.svgIcon) }
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = if (isTransfer && targetAsset != null) "${asset.name} → ${targetAsset.name}" else asset.name,
                        fontSize = 11.sp,
                        fontWeight = if (asset.colorType != 0) FontWeight.Medium else FontWeight.Normal,
                        color = assetColor
                    )
                }
            }
        }
    }
}

internal val miuixOvertimeIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "MiuixOvertime",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        val stroke = SolidColor(Color.Black)
        // Clock outer arc leaving clean space at bottom-right for the '+' badge
        path(
            stroke = stroke,
            strokeLineWidth = 1.85f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(12.2f, 19.6f)
            arcTo(
                horizontalEllipseRadius = 7.8f,
                verticalEllipseRadius = 7.8f,
                theta = 0f,
                isMoreThanHalf = true,
                isPositiveArc = true,
                x1 = 19.6f,
                y1 = 12.2f
            )
        }
        // Clock hands
        path(
            stroke = stroke,
            strokeLineWidth = 1.85f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(11.8f, 7.6f)
            lineTo(11.8f, 12.0f)
            lineTo(14.9f, 13.6f)
        }
        // Bottom-right '+' badge (overtime / extra hours)
        path(
            stroke = stroke,
            strokeLineWidth = 1.85f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(17.8f, 15.2f)
            lineTo(17.8f, 20.4f)
            moveTo(15.2f, 17.8f)
            lineTo(20.4f, 17.8f)
        }
    }.build()
}
