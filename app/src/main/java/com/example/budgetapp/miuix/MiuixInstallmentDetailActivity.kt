package com.example.budgetapp.miuix

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.R
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

/**
 * 纯 Jetpack Compose + Miuix 风格的「分期详情」页面：
 * - 支持从资产列表卡片一镜到底展开（MiuixCardExpandContainer）与自定义壁纸实时毛玻璃；
 * - 顶栏提供编辑与删除圆形按钮，使用 Miuix WindowDialog 弹窗；
 * - 顶部汇总卡片展示分期总额、每期金额、动画进度条、已还/剩余统计与「还下一期 / 全部结清」快捷操作；
 * - 下方 4 列期数网格支持单点切换每期还款状态并即时持久化与触发 WebDAV 自动同步。
 */
class MiuixInstallmentDetailActivity : ComponentActivity() {

    private lateinit var viewModel: FinanceViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixViewStyler.applySystemBars(this)

        viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val accountId = intent.getIntExtra(EXTRA_ACCOUNT_ID, -1)
        if (accountId <= 0) {
            Toast.makeText(this, "无效的分期账户", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val preloaded = consumePendingAccount(accountId)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)
        CardSourceBounds.disableActivityTransition(this, isOpen = true)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    finish()
                    CardSourceBounds.disableActivityTransition(this@MiuixInstallmentDetailActivity, isOpen = false)
                }
            ) { controller ->
                MiuixInstallmentDetailScreen(
                    accountId = accountId,
                    preloadedAccount = preloaded,
                    viewModel = viewModel,
                    onFinish = { controller.dismiss() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_ACCOUNT_ID = "account_id"

        @Volatile
        private var pendingAccount: AssetAccount? = null

        private fun consumePendingAccount(accountId: Int): AssetAccount? {
            val acc = pendingAccount
            pendingAccount = null
            return if (acc != null && acc.id == accountId) acc else null
        }

        @JvmStatic
        fun start(context: Context, accountId: Int) {
            pendingAccount = null
            val intent = Intent(context, MiuixInstallmentDetailActivity::class.java).apply {
                putExtra(EXTRA_ACCOUNT_ID, accountId)
            }
            context.startActivity(intent)
        }

        @JvmStatic
        fun startFromBounds(
            context: Context,
            account: AssetAccount,
            bounds: CardSourceBounds?
        ) {
            pendingAccount = account
            val intent = Intent(context, MiuixInstallmentDetailActivity::class.java).apply {
                putExtra(EXTRA_ACCOUNT_ID, account.id)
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
private fun MiuixInstallmentDetailScreen(
    accountId: Int,
    preloadedAccount: AssetAccount?,
    viewModel: FinanceViewModel,
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val account = remember(allAssets, accountId, preloadedAccount) {
        allAssets.orEmpty().firstOrNull { it.id == accountId } ?: preloadedAccount
    }

    val showCurrency = remember(context) {
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getBoolean("enable_currency", false)
    }

    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    if (account == null) {
        MiuixAdaptiveScaffold(
            title = "分期详情",
            onBack = onFinish
        ) { _, _ -> }
        return
    }

    val symbol = if (showCurrency) {
        account.currencySymbol?.takeIf { it.isNotEmpty() } ?: "¥"
    } else {
        ""
    }
    val totalPeriods = account.totalInstallments.coerceAtLeast(1)
    val paidList = remember(account.paidInstallments, account.totalInstallments) {
        account.paidInstallmentsList
            .filter { it in 1..totalPeriods }
            .distinct()
            .sorted()
    }
    val paidSet = remember(paidList) { paidList.toSet() }
    val paidCount = paidList.size
    val remainingCount = (totalPeriods - paidCount).coerceAtLeast(0)
    val totalAmount = account.totalAmount
    val paidAmount = paidCount * account.installmentAmount
    val remainingAmount = remainingCount * account.installmentAmount
    val progressTarget = (paidCount.toFloat() / totalPeriods.toFloat()).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = tween(durationMillis = 320),
        label = "installment_progress"
    )
    val nextUnpaidPeriod = remember(paidSet, totalPeriods) {
        (1..totalPeriods).firstOrNull { it !in paidSet }
    }

    val colors = MiuixTheme.colorScheme
    val expenseGreen = Color(MiuixViewStyler.resolveColor(context, R.color.expense_green))
    val primaryBlue = colors.primary
    val isFinished = remainingCount == 0

    fun commitPaidPeriods(newPaid: List<Int>) {
        val sorted = newPaid.filter { it in 1..totalPeriods }.distinct().sorted()
        val updated = cloneAccountForUpdate(account)
        updated.setPaidInstallmentsList(sorted)
        updated.amount = updated.remainingAmount
        updated.updateTime = System.currentTimeMillis()
        viewModel.updateAsset(updated)
    }

    MiuixAdaptiveScaffold(
        title = account.name?.takeIf { it.isNotBlank() } ?: "分期详情",
        onBack = onFinish,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Edit,
                contentDescription = "修改分期",
                onClick = {
                    HapticUtils.tap(hostView)
                    showEditDialog = true
                },
                modifier = Modifier.padding(end = 6.dp)
            )
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Delete,
                contentDescription = "删除分期",
                onClick = {
                    HapticUtils.tap(hostView)
                    showDeleteDialog = true
                },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
    ) { innerPadding, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 分期总览卡片
            item(key = "installment_summary") {
                MiuixSubPageCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "分期总额",
                                    fontSize = 13.sp,
                                    color = colors.onSurfaceVariantSummary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                                Text(
                                    text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                    else String.format(Locale.CHINA, "%s%.2f", symbol, totalAmount),
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (isFinished) expenseGreen.copy(alpha = 0.14f)
                                        else primaryBlue.copy(alpha = 0.12f)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = if (isFinished) "已结清" else "剩余 $remainingCount 期",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isFinished) expenseGreen else primaryBlue
                                )
                            }
                        }

                        val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                        Text(
                            text = if (isMasked) "共 $totalPeriods 期 · 每期 ****" else String.format(
                                Locale.CHINA,
                                "共 %d 期 · 每期 %s%.2f",
                                totalPeriods,
                                symbol,
                                account.installmentAmount
                            ),
                            fontSize = 13.sp,
                            color = colors.onSurfaceVariantSummary
                        )

                        if (!account.noteText.isNullOrBlank()) {
                            Text(
                                text = account.noteText.trim(),
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariantSummary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LinearProgressIndicator(
                                progress = animatedProgress,
                                height = 8.dp,
                                colors = ProgressIndicatorDefaults.progressIndicatorColors(
                                    foregroundColor = if (isFinished) expenseGreen else primaryBlue,
                                    backgroundColor = colors.onSurface.copy(alpha = 0.08f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "已还 $paidCount 期",
                                        fontSize = 12.sp,
                                        color = colors.onSurfaceVariantSummary
                                    )
                                    Text(
                                        text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                        else String.format(Locale.CHINA, "%s%.2f", symbol, paidAmount),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryBlue
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "剩余 $remainingCount 期",
                                        fontSize = 12.sp,
                                        color = colors.onSurfaceVariantSummary
                                    )
                                    Text(
                                        text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                        else String.format(Locale.CHINA, "%s%.2f", symbol, remainingAmount),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isFinished) colors.onSurfaceVariantSummary else expenseGreen
                                    )
                                }
                            }
                        }

                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = colors.dividerLine.copy(alpha = 0.55f)
                        )

                        // 快捷操作行
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (nextUnpaidPeriod != null) {
                                TextButton(
                                    text = "还第 $nextUnpaidPeriod 期",
                                    onClick = {
                                        HapticUtils.confirm(hostView)
                                        commitPaidPeriods(paidList + nextUnpaidPeriod)
                                    },
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    text = "全部结清",
                                    onClick = {
                                        HapticUtils.confirm(hostView)
                                        commitPaidPeriods((1..totalPeriods).toList())
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                TextButton(
                                    text = "重置还款进度",
                                    onClick = {
                                        HapticUtils.tap(hostView)
                                        commitPaidPeriods(emptyList())
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            // 2. 期数网格卡片
            item(key = "installment_grid") {
                SmallTitle(text = "还款进度（点击期数切换状态）")
                MiuixSubPageCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp
                ) {
                    val rows = remember(totalPeriods) {
                        (1..totalPeriods).toList().chunked(4)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rows.forEach { rowPeriods ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowPeriods.forEach { period ->
                                    val isPaid = period in paidSet
                                    InstallmentPeriodCell(
                                        period = period,
                                        isPaid = isPaid,
                                        primaryColor = primaryBlue,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            HapticUtils.tap(hostView)
                                            val next = if (isPaid) {
                                                paidList.filterNot { it == period }
                                            } else {
                                                paidList + period
                                            }
                                            commitPaidPeriods(next)
                                        }
                                    )
                                }
                                // 补齐末行空位，保持 4 列等宽对齐
                                repeat(4 - rowPeriods.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 修改分期弹窗（Miuix WindowDialog）
    if (showEditDialog) {
        EditInstallmentDialog(
            account = account,
            currencySymbol = account.currencySymbol?.takeIf { it.isNotEmpty() } ?: "¥",
            onDismiss = { showEditDialog = false },
            onSave = { newName, newTotalPeriods, newPerAmount ->
                val updated = cloneAccountForUpdate(account)
                updated.name = newName
                updated.totalInstallments = newTotalPeriods
                updated.installmentAmount = newPerAmount
                val trimmedPaid = account.paidInstallmentsList
                    .filter { it in 1..newTotalPeriods }
                    .distinct()
                    .sorted()
                updated.setPaidInstallmentsList(trimmedPaid)
                updated.amount = updated.remainingAmount
                updated.updateTime = System.currentTimeMillis()
                viewModel.updateAsset(updated)
                HapticUtils.confirm(hostView)
                Toast.makeText(context, "修改成功", Toast.LENGTH_SHORT).show()
                showEditDialog = false
            }
        )
    }

    // 删除确认弹窗（Miuix WindowDialog）
    WindowDialog(
        show = showDeleteDialog,
        title = "删除分期",
        summary = "确定要删除分期「${account.name.orEmpty()}」吗？所有还款记录将被删除。",
        onDismissRequest = { showDeleteDialog = false }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextButton(
                text = "取消",
                onClick = { showDeleteDialog = false },
                modifier = Modifier.weight(1f)
            )
            TextButton(
                text = "删除",
                onClick = {
                    HapticUtils.confirm(hostView)
                    viewModel.deleteAsset(account)
                    Toast.makeText(context, "分期已删除", Toast.LENGTH_SHORT).show()
                    showDeleteDialog = false
                    onFinish()
                },
                colors = ButtonDefaults.textButtonColors(
                    color = colors.errorContainer,
                    textColor = colors.onErrorContainer
                ),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun InstallmentPeriodCell(
    period: Int,
    isPaid: Boolean,
    primaryColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val bgColor by animateColorAsState(
        targetValue = if (isPaid) primaryColor else colors.onSurface.copy(alpha = 0.06f),
        animationSpec = tween(durationMillis = 180),
        label = "period_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isPaid) primaryColor else colors.outline.copy(alpha = 0.16f),
        animationSpec = tween(durationMillis = 180),
        label = "period_border"
    )
    val numberColor by animateColorAsState(
        targetValue = if (isPaid) Color.White else colors.onSurface,
        animationSpec = tween(durationMillis = 180),
        label = "period_num"
    )
    val subColor by animateColorAsState(
        targetValue = if (isPaid) Color.White.copy(alpha = 0.85f) else colors.onSurfaceVariantSummary,
        animationSpec = tween(durationMillis = 180),
        label = "period_sub"
    )

    Box(
        modifier = modifier
            .height(62.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(0.75.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = period.toString(),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = numberColor
            )
            Text(
                text = if (isPaid) "已还" else "待还",
                fontSize = 10.sp,
                color = subColor
            )
        }
    }
}

@Composable
private fun EditInstallmentDialog(
    account: AssetAccount,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (name: String, totalPeriods: Int, perAmount: Double) -> Unit,
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    var nameText by remember(account) { mutableStateOf(account.name.orEmpty()) }
    var periodsText by remember(account) { mutableStateOf(account.totalInstallments.toString()) }
    var perAmountText by remember(account) {
        mutableStateOf(String.format(Locale.US, "%.2f", account.installmentAmount))
    }

    val previewTotal = remember(periodsText, perAmountText) {
        val p = periodsText.toIntOrNull() ?: 0
        val a = perAmountText.toDoubleOrNull() ?: 0.0
        p * a
    }

    WindowDialog(
        show = true,
        title = "修改分期",
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextField(
                value = nameText,
                onValueChange = { nameText = it },
                label = "分期名称",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            TextField(
                value = periodsText,
                onValueChange = { s -> periodsText = s.filter { it.isDigit() } },
                label = "总期数（月）",
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
            TextField(
                value = perAmountText,
                onValueChange = { s -> perAmountText = sanitizeInstallmentDecimal(s) },
                label = "每期还款金额 ($currencySymbol)",
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = String.format(Locale.CHINA, "分期总额：%s%.2f", currencySymbol, previewTotal),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.primary
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "保存",
                    onClick = {
                        val trimmedName = nameText.trim()
                        val periods = periodsText.trim().toIntOrNull()
                        val perAmt = perAmountText.trim().toDoubleOrNull()
                        when {
                            trimmedName.isEmpty() -> {
                                HapticUtils.reject(hostView)
                                Toast.makeText(context, "请输入分期对象名称", Toast.LENGTH_SHORT).show()
                            }
                            periods == null || periods <= 0 -> {
                                HapticUtils.reject(hostView)
                                Toast.makeText(context, "总期数必须大于0", Toast.LENGTH_SHORT).show()
                            }
                            perAmt == null || perAmt <= 0.0 -> {
                                HapticUtils.reject(hostView)
                                Toast.makeText(context, "每期金额必须大于0", Toast.LENGTH_SHORT).show()
                            }
                            else -> onSave(trimmedName, periods, perAmt)
                        }
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun sanitizeInstallmentDecimal(input: String): String {
    val sb = StringBuilder()
    var hasDot = false
    for (ch in input) {
        if (ch in '0'..'9') {
            sb.append(ch)
        } else if (ch == '.' && !hasDot) {
            hasDot = true
            if (sb.isEmpty()) sb.append('0')
            sb.append(ch)
        }
    }
    return sb.toString()
}

/**
 * 复制一个新的 AssetAccount 实例提交给 Room，确保 LiveData / Compose 列表 diff 立即触发刷新。
 */
private fun cloneAccountForUpdate(src: AssetAccount): AssetAccount {
    val dst = AssetAccount(src.name, src.amount, src.type)
    dst.id = src.id
    dst.currencySymbol = src.currencySymbol
    dst.updateTime = src.updateTime
    dst.isIncludedInTotal = src.isIncludedInTotal
    dst.colorType = src.colorType
    dst.customColorHex = src.customColorHex
    dst.isFixedTerm = src.isFixedTerm
    dst.depositDate = src.depositDate
    dst.durationMonths = src.durationMonths
    dst.interestRate = src.interestRate
    dst.expectedReturn = src.expectedReturn
    dst.isCompoundInterest = src.isCompoundInterest
    dst.totalInstallments = src.totalInstallments
    dst.installmentAmount = src.installmentAmount
    dst.paidInstallments = src.paidInstallments
    dst.assetCategory = src.assetCategory
    dst.svgIcon = src.svgIcon
    dst.creditLimit = src.creditLimit
    dst.billingDay = src.billingDay
    dst.repaymentDayType = src.repaymentDayType
    dst.repaymentDayValue = src.repaymentDayValue
    dst.repaymentHighlightColor = src.repaymentHighlightColor
    dst.noteText = src.noteText
    dst.photoPaths = src.photoPaths
    return dst
}
