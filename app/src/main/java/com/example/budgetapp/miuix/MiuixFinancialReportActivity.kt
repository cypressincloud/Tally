package com.example.budgetapp.miuix

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.util.FinancialReportGenerator
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Download
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/**
 * 月度 / 年度财务体检卡片报告页面（Miuix 风格）：
 * - 4 张纯本地离线秒开体检卡片 + 第 5 张按需 AI 财务点评（脱敏聚合 + 本地缓存）
 * - 支持切换月度/年度与任意历史周期
 * - 支持一键保存高清 PNG 长图至系统相册 Pictures/柏芸记账
 */
class MiuixFinancialReportActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_IS_YEARLY = "extra_is_yearly"
        private const val EXTRA_YEAR = "extra_year"
        private const val EXTRA_MONTH = "extra_month"

        @JvmStatic
        @JvmOverloads
        fun start(
            context: Context,
            isYearly: Boolean = false,
            year: Int = LocalDate.now().year,
            month: Int = LocalDate.now().monthValue
        ) {
            val intent = Intent(context, MiuixFinancialReportActivity::class.java).apply {
                putExtra(EXTRA_IS_YEARLY, isYearly)
                putExtra(EXTRA_YEAR, year)
                putExtra(EXTRA_MONTH, month)
            }
            context.startActivity(intent)
        }

        @JvmStatic
        @JvmOverloads
        fun startFromBounds(
            context: Context,
            bounds: CardSourceBounds?,
            isYearly: Boolean = false,
            year: Int = LocalDate.now().year,
            month: Int = LocalDate.now().monthValue
        ) {
            val intent = Intent(context, MiuixFinancialReportActivity::class.java).apply {
                putExtra(EXTRA_IS_YEARLY, isYearly)
                putExtra(EXTRA_YEAR, year)
                putExtra(EXTRA_MONTH, month)
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            if (bounds != null && context is Activity) {
                CardSourceBounds.disableActivityTransition(context, isOpen = true)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)
        val today = LocalDate.now()
        val initYearly = intent.getBooleanExtra(EXTRA_IS_YEARLY, false)
        val initYear = intent.getIntExtra(EXTRA_YEAR, today.year)
        val initMonth = intent.getIntExtra(EXTRA_MONTH, today.monthValue).coerceIn(1, 12)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)
        CardSourceBounds.disableActivityTransition(this, isOpen = true)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    finish()
                    CardSourceBounds.disableActivityTransition(this@MiuixFinancialReportActivity, isOpen = false)
                }
            ) { controller ->
                MiuixFinancialReportScreen(
                    initialYearly = initYearly,
                    initialYear = initYear,
                    initialMonth = initMonth,
                    onBack = { controller.dismiss() }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MiuixFinancialReportScreen(
    initialYearly: Boolean,
    initialYear: Int,
    initialMonth: Int,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val showCurrency = remember { prefs.getBoolean("enable_currency", false) }
    val sym = if (showCurrency) (prefs.getString("default_currency_symbol", "¥") ?: "¥") else ""
    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    val expenseColor = if (isDark) FinanceColors.GreenDark else FinanceColors.GreenLight
    val incomeColor = if (isDark) FinanceColors.RedDark else FinanceColors.RedLight
    val amberColor = Color(0xFFFF9500)

    var isYearly by remember { mutableStateOf(initialYearly) }
    var year by remember { mutableIntStateOf(initialYear) }
    var month by remember { mutableIntStateOf(initialMonth) }

    var report by remember { mutableStateOf<FinancialReportGenerator.ReportData?>(null) }
    var exporting by remember { mutableStateOf(false) }

    LaunchedEffect(isYearly, year, month) {
        val generated = withContext(Dispatchers.IO) {
            FinancialReportGenerator.generate(context, isYearly, year, month)
        }
        report = generated
    }

    fun stepPeriod(delta: Int) {
        HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
        if (isYearly) {
            year = (year + delta).coerceIn(2000, 2099)
        } else {
            val next = YearMonth.of(year, month).plusMonths(delta.toLong())
            year = next.year
            month = next.monthValue
        }
    }

    MiuixAdaptiveScaffold(
        title = "财务体检报告",
        onBack = onBack,
        actions = {
            val curReport = report
            val primaryArgb = MiuixTheme.colorScheme.primary.toArgb()
            if (curReport != null && curReport.hasData) {
                MiuixTopBarCircleButton(
                    imageVector = MiuixIcons.Regular.Download,
                    contentDescription = if (exporting) "导出中" else "保存长图",
                    onClick = {
                        if (exporting) return@MiuixTopBarCircleButton
                        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                        exporting = true
                        Toast.makeText(context, "正在生成长图...", Toast.LENGTH_SHORT).show()
                        scope.launch {
                            val savedPath = withContext(Dispatchers.IO) {
                                exportReportLongImage(
                                    context = context,
                                    report = curReport,
                                    sym = sym,
                                    isDark = isDark,
                                    primaryArgb = primaryArgb,
                                    expenseArgb = expenseColor.toArgb(),
                                    incomeArgb = incomeColor.toArgb()
                                )
                            }
                            exporting = false
                            if (savedPath != null) {
                                Toast.makeText(context, "已保存长图到相册 Pictures/柏芸记账", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(context, "保存图片失败", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    modifier = Modifier.padding(end = 14.dp)
                )
            }
        }
    ) { paddingValues, listState ->
        val dividerColor = MiuixTheme.colorScheme.outline.copy(alpha = 0.16f)

        val density = LocalDensity.current
        val swipeThresholdPx = with(density) { 56.dp.toPx() }
        var accumDragX by remember { mutableStateOf(0f) }
        var swipeTriggered by remember { mutableStateOf(false) }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isYearly, year, month) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            accumDragX = 0f
                            swipeTriggered = false
                        },
                        onDragEnd = {
                            accumDragX = 0f
                            swipeTriggered = false
                        },
                        onDragCancel = {
                            accumDragX = 0f
                            swipeTriggered = false
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            if (swipeTriggered) return@detectHorizontalDragGestures
                            accumDragX += dragAmount
                            if (accumDragX >= swipeThresholdPx) {
                                swipeTriggered = true
                                stepPeriod(-1)
                            } else if (accumDragX <= -swipeThresholdPx) {
                                swipeTriggered = true
                                stepPeriod(1)
                            }
                        }
                    )
                },
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 8.dp,
                bottom = paddingValues.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 顶部切换：月度报告 / 年度报告 + 周期步进栏
            item(key = "header_controls") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MiuixSlidingTabRow(
                        tabs = listOf("月度报告", "年度报告"),
                        selectedTabIndex = if (isYearly) 1 else 0,
                        onTabSelected = { idx ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                            isYearly = idx == 1
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isYearly) "${year}年度" else "${year}年${month}月",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            val cur = report
            if (cur == null) {
                item(key = "initial_loading") {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "正在生成财务体检报告...",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else if (!cur.hasData) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp, horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "${cur.periodTitle}暂无记账数据",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "左右滑动可切换其他月份或年份查看历史财务体检报告。",
                                fontSize = 12.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                // 卡片 1 · 周期收支总览与消费画像
                item(key = "card_overview") {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${cur.periodTitle} · 财务体检总览",
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "共 ${cur.txCount} 笔",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "总净支出",
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                        else String.format(Locale.CHINA, "%s%.2f", sym, cur.totalExpense),
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = expenseColor
                                    )
                                    cur.expenseMomPercent?.let { mom ->
                                        val arrow = if (mom >= 0) "↑" else "↓"
                                        Text(
                                            text = String.format(Locale.CHINA, "%s %+.1f%% %s", cur.prevLabel, mom, arrow),
                                            fontSize = 11.5.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "总收入",
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                        else String.format(Locale.CHINA, "%s%.2f", sym, cur.totalIncome),
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = incomeColor
                                    )
                                    cur.incomeMomPercent?.let { mom ->
                                        val arrow = if (mom >= 0) "↑" else "↓"
                                        Text(
                                            text = String.format(Locale.CHINA, "%s %+.1f%% %s", cur.prevLabel, mom, arrow),
                                            fontSize = 11.5.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                                Text(
                                    text = if (isMasked) "净结余 ****" else String.format(Locale.CHINA, "净结余 %s%+.2f", sym, cur.netBalance),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (cur.netBalance >= 0) incomeColor else expenseColor
                                )
                                Text(
                                    text = cur.savingsRate?.let {
                                        String.format(Locale.CHINA, "结余率 %.1f%%", it)
                                    } ?: "暂无收入记录",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }

                            if (cur.personaTags.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    cur.personaTags.forEach { tag ->
                                        Text(
                                            text = tag,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.13f))
                                                .padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 卡片 2 · 支出结构与关键变动
                if (cur.topCategories.isNotEmpty()) {
                    item(key = "card_structure") {
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "支出结构与关键变动",
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                cur.topCategories.forEach { cat ->
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = cat.category,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MiuixTheme.colorScheme.onSurface
                                            )
                                            val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                                            Text(
                                                text = if (isMasked) String.format(Locale.CHINA, "**** (%.1f%%)", cat.ratio * 100f)
                                                else String.format(Locale.CHINA, "%s%.2f (%.1f%%)", sym, cat.amount, cat.ratio * 100f),
                                                fontSize = 12.5.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = cat.ratio.coerceIn(0f, 1f),
                                            modifier = Modifier.fillMaxWidth(),
                                            height = 5.dp,
                                            colors = ProgressIndicatorDefaults.progressIndicatorColors(
                                                foregroundColor = MiuixTheme.colorScheme.primary,
                                                backgroundColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                            )
                                        )
                                    }
                                }

                                if (cur.biggestIncreaseNote != null || cur.biggestDecreaseNote != null) {
                                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                                    cur.biggestIncreaseNote?.let { note ->
                                        Text(
                                            text = "• $note",
                                            fontSize = 12.5.sp,
                                            color = MiuixTheme.colorScheme.onSurface
                                        )
                                    }
                                    cur.biggestDecreaseNote?.let { note ->
                                        Text(
                                            text = "• $note",
                                            fontSize = 12.5.sp,
                                            color = expenseColor
                                        )
                                    }
                                }

                                cur.maxSingleExpense?.let { max ->
                                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                                    val remarkPart = if (max.remark.isNotEmpty()) "（${max.remark}）" else ""
                                    val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                                    Text(
                                        text = if (isMasked) "单笔最大：${max.dateLabel} · ${max.category}$remarkPart ****"
                                        else "单笔最大：${max.dateLabel} · ${max.category}$remarkPart ${String.format(Locale.CHINA, "%s%.2f", sym, max.amount)}",
                                        fontSize = 12.5.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }

                                if (cur.totalReimbursedInPeriod > 0.004) {
                                    val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                                    Text(
                                        text = if (isMasked) "已自动扣除本周期报销 / 退款抵扣 ****"
                                        else "已自动扣除本周期报销 / 退款抵扣 ${String.format(Locale.CHINA, "%s%.2f", sym, cur.totalReimbursedInPeriod)}",
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                // 卡片 3 · 生活气息与消费习惯
                item(key = "card_habits") {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "生活气息与消费习惯",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ReportHabitPill(
                                    label = "消费高峰时段",
                                    value = cur.peakTimeSlot,
                                    modifier = Modifier.weight(1f)
                                )
                                ReportHabitPill(
                                    label = "零消费天数",
                                    value = "${cur.zeroSpendDays} / ${cur.totalDaysInScope} 天",
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ReportHabitPill(
                                    label = "最常消费日",
                                    value = cur.peakDayOfWeek,
                                    modifier = Modifier.weight(1f)
                                )
                                val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                                ReportHabitPill(
                                    label = "单日最高消费",
                                    value = cur.highestSpendDay?.let {
                                        if (isMasked) "${it.dateLabel} ****"
                                        else "${it.dateLabel} ${String.format(Locale.CHINA, "%s%.0f", sym, it.amount)}"
                                    } ?: "暂无",
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (cur.topPlaces.isNotEmpty()) {
                                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                                Text(
                                    text = "最常光顾 Top ${cur.topPlaces.size}",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                cur.topPlaces.forEach { p ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = p.name,
                                            fontSize = 13.sp,
                                            color = MiuixTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                                        Text(
                                            text = if (isMasked) "${p.count} 次 · ****"
                                            else "${p.count} 次 · ${String.format(Locale.CHINA, "%s%.2f", sym, p.amount)}",
                                            fontSize = 12.5.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                }
                            }

                            cur.topTag?.let { topTag ->
                                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { MiuixTagDetailActivity.start(context, topTag.tag) },
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "最高专题标签 #${topTag.tag}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.primary
                                    )
                                    val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                                    Text(
                                        text = if (isMasked) "${topTag.count} 笔 · **** ›"
                                        else "${topTag.count} 笔 · ${String.format(Locale.CHINA, "%s%.2f", sym, topTag.amount)} ›",
                                        fontSize = 12.5.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                            }
                        }
                    }
                }

                // 卡片 4 · 资产、大件与下周期预警
                item(key = "card_assets") {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "资产、大件与下月预警",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface
                            )

                            val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("当前净资产", fontSize = 11.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                        else String.format(Locale.CHINA, "%s%.2f", sym, cur.netWorth),
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MiuixTheme.colorScheme.primary
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("待报销余额", fontSize = 11.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                        else String.format(Locale.CHINA, "%s%.2f", sym, cur.pendingReimburseTotal),
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (cur.pendingReimburseCount > 0) amberColor else MiuixTheme.colorScheme.onSurface
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                                    Text("大件日均 (${cur.activeBigItemCount}件)", fontSize = 11.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = if (isMasked) "****/天"
                                        else String.format(Locale.CHINA, "%s%.2f/天", sym, cur.activeBigItemDailyCost),
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                            Text(
                                text = if (cur.upcomingFixedExpense > 0.004) {
                                    if (isMasked) "下月已知固定支出 / 待还约 ****，建议提前预留资金"
                                    else "下月已知固定支出 / 待还约 ${String.format(Locale.CHINA, "%s%.0f", sym, cur.upcomingFixedExpense)}，建议提前预留资金"
                                } else {
                                    "下月暂无已知固定扣款或信用待还账单"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (cur.upcomingFixedExpense > 0.004) amberColor else MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = cur.upcomingFixedBreakdown,
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportHabitPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.05f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * 离屏渲染高清 PNG 财务体检长图并保存至系统相册 Pictures/柏芸记账。
 */
private fun exportReportLongImage(
    context: Context,
    report: FinancialReportGenerator.ReportData,
    sym: String,
    isDark: Boolean,
    primaryArgb: Int,
    expenseArgb: Int,
    incomeArgb: Int
): String? {
    return try {
        val width = 1080
        val pad = 48f
        val cardPad = 40f
        val innerW = (width - pad * 2 - cardPad * 2).toInt()

        val bgColor = if (isDark) android.graphics.Color.parseColor("#111318") else android.graphics.Color.parseColor("#F4F6FA")
        val cardColor = if (isDark) android.graphics.Color.parseColor("#1C1F26") else android.graphics.Color.WHITE
        val textPrimary = if (isDark) android.graphics.Color.parseColor("#F2F4F8") else android.graphics.Color.parseColor("#181A1F")
        val textSecondary = if (isDark) android.graphics.Color.parseColor("#9AA0AA") else android.graphics.Color.parseColor("#6B7280")

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 52f
            typeface = Typeface.DEFAULT_BOLD
        }
        val subTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 30f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 36f
            typeface = Typeface.DEFAULT_BOLD
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 30f
        }
        val mutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 26f
        }
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardColor }

        val sections = mutableListOf<Pair<String, List<String>>>()
        sections += "收支总览" to buildList {
            add("总净支出：${String.format(Locale.CHINA, "%s%.2f", sym, report.totalExpense)}")
            add("总收入：${String.format(Locale.CHINA, "%s%.2f", sym, report.totalIncome)}")
            add("净结余：${String.format(Locale.CHINA, "%s%+.2f", sym, report.netBalance)}" +
                    (report.savingsRate?.let { "（结余率 ${String.format(Locale.CHINA, "%.1f%%", it)}）" } ?: ""))
            if (report.personaTags.isNotEmpty()) add("消费画像：${report.personaTags.joinToString(" · ")}")
        }
        if (report.topCategories.isNotEmpty()) {
            sections += "支出结构 Top 3" to buildList {
                report.topCategories.forEachIndexed { idx, c ->
                    add("${idx + 1}. ${c.category}：${String.format(Locale.CHINA, "%s%.2f (%.1f%%)", sym, c.amount, c.ratio * 100f)}")
                }
                report.biggestIncreaseNote?.let { add("• $it") }
                report.biggestDecreaseNote?.let { add("• $it") }
            }
        }
        sections += "生活气息与习惯" to buildList {
            add("消费高峰：${report.peakTimeSlot} · 最常消费：${report.peakDayOfWeek}")
            add("零消费天数：${report.zeroSpendDays} / ${report.totalDaysInScope} 天")
            report.highestSpendDay?.let { add("单日最高：${it.dateLabel} ${String.format(Locale.CHINA, "%s%.2f", sym, it.amount)}") }
            if (report.topPlaces.isNotEmpty()) {
                add("常去商户：" + report.topPlaces.joinToString("、") { "${it.name}(${it.count}次)" })
            }
            report.topTag?.let { add("最高专题标签：#${it.tag}（${it.count}笔 ${String.format(Locale.CHINA, "%s%.2f", sym, it.amount)}）") }
        }
        sections += "资产、大件与预警" to buildList {
            add("当前净资产：${String.format(Locale.CHINA, "%s%.2f", sym, report.netWorth)}")
            if (report.pendingReimburseCount > 0) {
                add("待报销余额：${String.format(Locale.CHINA, "%s%.2f（%d笔）", sym, report.pendingReimburseTotal, report.pendingReimburseCount)}")
            }
            if (report.activeBigItemCount > 0) {
                add("在用大件：${report.activeBigItemCount} 件 · 综合日均 ${String.format(Locale.CHINA, "%s%.2f/天", sym, report.activeBigItemDailyCost)}")
            }
            add("下月固定支出/待还：${String.format(Locale.CHINA, "%s%.0f（%s）", sym, report.upcomingFixedExpense, report.upcomingFixedBreakdown)}")
        }

        // 先测量总高度
        fun buildStaticLayout(text: String): StaticLayout {
            return StaticLayout.Builder.obtain(text, 0, text.length, bodyPaint, innerW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(10f, 1f)
                .build()
        }

        val measuredLayouts = sections.map { (secTitle, lines) ->
            secTitle to lines.map { buildStaticLayout(it) }
        }
        var totalHeight = 230f
        for ((_, layouts) in measuredLayouts) {
            var cardH = cardPad * 2 + 54f
            for (l in layouts) cardH += l.height + 16f
            totalHeight += cardH + 28f
        }
        totalHeight += 110f

        val bmp = Bitmap.createBitmap(width, totalHeight.toInt().coerceAtLeast(600), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(bgColor)

        // 顶部标题
        canvas.drawText("${report.periodTitle} 财务体检报告", pad, 118f, titlePaint)
        canvas.drawText("柏芸记账 · 共 ${report.txCount} 笔账单", pad, 168f, subTitlePaint)

        var curY = 216f
        for ((secTitle, layouts) in measuredLayouts) {
            var cardH = cardPad * 2 + 54f
            for (l in layouts) cardH += l.height + 16f
            val rect = RectF(pad, curY, width - pad, curY + cardH)
            canvas.drawRoundRect(rect, 34f, 34f, cardPaint)

            var y = curY + cardPad + 34f
            sectionPaint.color = primaryArgb
            canvas.drawText(secTitle, pad + cardPad, y, sectionPaint)
            y += 28f
            for (l in layouts) {
                canvas.save()
                canvas.translate(pad + cardPad, y)
                l.draw(canvas)
                canvas.restore()
                y += l.height + 16f
            }
            curY += cardH + 28f
        }

        mutedPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("由 柏芸记账 本地生成", width / 2f, curY + 42f, mutedPaint)

        val fileName = "柏芸记账_财务体检_${report.periodKey}_${System.currentTimeMillis()}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/柏芸记账")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return null
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 96, out)
            }
            bmp.recycle()
            uri.toString()
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "柏芸记账")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, fileName)
            FileOutputStream(file).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 96, out)
            }
            bmp.recycle()
            file.absolutePath
        }
    } catch (_: Exception) {
        null
    }
}
