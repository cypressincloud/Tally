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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.budgetapp.aa.AaSplitCalculator
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.LedgerEntity
import com.example.budgetapp.database.LedgerMemberEntity
import com.example.budgetapp.database.SplitExpenseEntity
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.TagManager
import com.example.budgetapp.util.ThemeConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Download
import top.yukonga.miuix.kmp.icon.extended.Share
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 「事件 / 旅行纪念长图」预览与一键导出/分享页面：
 * - 同时支持从 `#场景标签` 与 `AA 多人账本` 一键生成；
 * - 汇总时间跨度、总支出、日均/人均花费、吃住行玩分类占比、最贵一笔（MVP）、成员实付与结算方案、按天时间轴；
 * - 支持一键保存 1080px Miuix 风格高清长图至相册，或直接调用系统分享发给好友/群聊。
 */
class MiuixEventReportActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_MODE = "extra_event_report_mode"
        private const val EXTRA_TAG_NAME = "extra_event_report_tag_name"
        private const val EXTRA_AA_LEDGER_ID = "extra_event_report_aa_ledger_id"

        const val MODE_TAG = 0
        const val MODE_AA_LEDGER = 1

        private fun findActivity(context: Context?): Activity? {
            var cur = context
            while (cur is android.content.ContextWrapper) {
                if (cur is Activity) return cur
                cur = cur.baseContext
            }
            return cur as? Activity
        }

        @JvmStatic
        @JvmOverloads
        fun startForTag(context: Context, tagName: String, bounds: CardSourceBounds? = null) {
            val intent = Intent(context, MiuixEventReportActivity::class.java).apply {
                putExtra(EXTRA_MODE, MODE_TAG)
                putExtra(EXTRA_TAG_NAME, TagManager.normalizeTag(tagName))
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            if (bounds != null) {
                findActivity(context)?.let { CardSourceBounds.disableActivityTransition(it, isOpen = true) }
            }
        }

        @JvmStatic
        @JvmOverloads
        fun startForAaLedger(context: Context, ledgerId: Long, bounds: CardSourceBounds? = null) {
            val intent = Intent(context, MiuixEventReportActivity::class.java).apply {
                putExtra(EXTRA_MODE, MODE_AA_LEDGER)
                putExtra(EXTRA_AA_LEDGER_ID, ledgerId)
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            if (bounds != null) {
                findActivity(context)?.let { CardSourceBounds.disableActivityTransition(it, isOpen = true) }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)

        val mode = intent.getIntExtra(EXTRA_MODE, MODE_TAG)
        val tagName = intent.getStringExtra(EXTRA_TAG_NAME).orEmpty()
        val aaLedgerId = intent.getLongExtra(EXTRA_AA_LEDGER_ID, -1L)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    finish()
                    CardSourceBounds.disableActivityTransition(this, isOpen = false)
                }
            ) { controller ->
                MiuixEventReportScreen(
                    mode = mode,
                    tagName = tagName,
                    aaLedgerId = aaLedgerId,
                    onBack = { controller.dismiss() }
                )
            }
        }
    }
}

// ============================================================================================
// 纯数据模型与聚合计算器（零 UI 依赖，可直接单测）
// ============================================================================================

data class EventCategoryShare(
    val category: String,
    val amount: Double,
    val ratio: Float,
    val count: Int
)

data class EventTimelineEntry(
    val timeText: String,
    val title: String,
    val category: String,
    val payerName: String,
    val amount: Double,
    val isIncome: Boolean = false
)

data class EventDayGroup(
    val dayIndex: Int,
    val dateLabel: String,
    val weekdayLabel: String,
    val dayTotalExpense: Double,
    val entries: List<EventTimelineEntry>
)

data class EventMemberRow(
    val nickname: String,
    val paid: Double,
    val share: Double,
    val net: Double // >0 应收, <0 应付
)

data class EventTransferRow(
    val fromName: String,
    val toName: String,
    val amount: Double
)

data class EventHighlightBill(
    val title: String,
    val category: String,
    val dateLabel: String,
    val payerName: String,
    val amount: Double
)

data class EventReportModel(
    val isAaMode: Boolean,
    val badgeText: String,
    val title: String,
    val currencySymbol: String,
    val dateSpanText: String,
    val spanDays: Int,
    val billCount: Int,
    val totalExpense: Double,
    val totalIncome: Double,
    val dailyAverage: Double,
    val perPersonAverage: Double,
    val memberCount: Int,
    val categories: List<EventCategoryShare>,
    val topExpense: EventHighlightBill?,
    val members: List<EventMemberRow>,
    val transfers: List<EventTransferRow>,
    val dayGroups: List<EventDayGroup>
)

object EventReportCalculator {

    private val DAY_LABEL_FMT = DateTimeFormatter.ofPattern("MM月dd日", Locale.CHINA)
    private val SPAN_DATE_FMT = DateTimeFormatter.ofPattern("yyyy.MM.dd", Locale.CHINA)
    private val WEEKDAY_CN = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    fun buildForTag(
        tagName: String,
        transactions: List<Transaction>,
        currencySymbol: String
    ): EventReportModel {
        val zone = ZoneId.systemDefault()
        val timeFmt = SimpleDateFormat("HH:mm", Locale.CHINA)
        val sorted = transactions.sortedBy { it.date }
        val expenses = sorted.filter { it.type == 0 && it.effectiveAmount > 0.004 }
        val totalExpense = expenses.sumOf { it.effectiveAmount }
        val totalIncome = sorted.filter { it.type == 1 }.sumOf { it.amount }

        val (spanText, spanDays) = computeDateSpan(sorted.map { it.date }, zone)
        val dailyAvg = if (spanDays > 0) totalExpense / spanDays else totalExpense

        // 分类占比
        val catAmounts = LinkedHashMap<String, Double>()
        val catCounts = HashMap<String, Int>()
        for (tx in expenses) {
            val cat = tx.category?.ifBlank { "未分类" } ?: "未分类"
            catAmounts[cat] = (catAmounts[cat] ?: 0.0) + tx.effectiveAmount
            catCounts[cat] = (catCounts[cat] ?: 0) + 1
        }
        val categories = catAmounts.entries
            .sortedByDescending { it.value }
            .map { (cat, amt) ->
                EventCategoryShare(
                    category = cat,
                    amount = amt,
                    ratio = if (totalExpense > 0.001) (amt / totalExpense).toFloat().coerceIn(0f, 1f) else 0f,
                    count = catCounts[cat] ?: 0
                )
            }

        // 最贵一笔
        val maxTx = expenses.maxByOrNull { it.effectiveAmount }
        val topBill = maxTx?.let { tx ->
            val ld = Instant.ofEpochMilli(tx.date).atZone(zone).toLocalDate()
            val label = tx.remark?.takeIf { it.isNotBlank() }
                ?: tx.note?.takeIf { it.isNotBlank() }
                ?: tx.category?.ifBlank { "消费" }
                ?: "消费"
            EventHighlightBill(
                title = label,
                category = tx.category?.ifBlank { "未分类" } ?: "未分类",
                dateLabel = ld.format(DAY_LABEL_FMT),
                payerName = "",
                amount = tx.effectiveAmount
            )
        }

        // 按天时间轴
        val byDate = LinkedHashMap<LocalDate, MutableList<Transaction>>()
        for (tx in sorted) {
            val ld = Instant.ofEpochMilli(tx.date).atZone(zone).toLocalDate()
            byDate.getOrPut(ld) { mutableListOf() }.add(tx)
        }
        val dayGroups = byDate.entries.mapIndexed { idx, (ld, list) ->
            val dayExp = list.filter { it.type == 0 }.sumOf { it.effectiveAmount }
            val entries = list.map { tx ->
                val isInc = tx.type == 1
                val amt = if (isInc) tx.amount else tx.effectiveAmount
                val title = tx.remark?.takeIf { it.isNotBlank() }
                    ?: tx.note?.takeIf { it.isNotBlank() }
                    ?: tx.subCategory?.takeIf { it.isNotBlank() }
                    ?: tx.category?.ifBlank { "账单" }
                    ?: "账单"
                EventTimelineEntry(
                    timeText = timeFmt.format(Date(tx.date)),
                    title = title,
                    category = tx.category?.ifBlank { "未分类" } ?: "未分类",
                    payerName = "",
                    amount = amt,
                    isIncome = isInc
                )
            }
            EventDayGroup(
                dayIndex = idx + 1,
                dateLabel = ld.format(DAY_LABEL_FMT),
                weekdayLabel = WEEKDAY_CN[(ld.dayOfWeek.value - 1).coerceIn(0, 6)],
                dayTotalExpense = dayExp,
                entries = entries
            )
        }

        return EventReportModel(
            isAaMode = false,
            badgeText = "场景专题 · 事件纪念",
            title = "#$tagName",
            currencySymbol = currencySymbol,
            dateSpanText = spanText,
            spanDays = spanDays,
            billCount = sorted.size,
            totalExpense = totalExpense,
            totalIncome = totalIncome,
            dailyAverage = dailyAvg,
            perPersonAverage = if (sorted.isNotEmpty()) totalExpense / sorted.size else 0.0,
            memberCount = 0,
            categories = categories,
            topExpense = topBill,
            members = emptyList(),
            transfers = emptyList(),
            dayGroups = dayGroups
        )
    }

    fun buildForAaLedger(
        ledger: LedgerEntity,
        members: List<LedgerMemberEntity>,
        expenses: List<SplitExpenseEntity>,
        currencySymbol: String
    ): EventReportModel {
        val zone = ZoneId.systemDefault()
        val timeFmt = SimpleDateFormat("HH:mm", Locale.CHINA)
        val activeMembers = members.filter { !it.isDeleted }
        val nameMap = members.associate { it.memberId to it.nickname.ifBlank { "成员" } }
        val validExpenses = expenses.filter { !it.isDeleted && it.totalAmount > 0L }.sortedBy { it.expenseDate }

        val settlement = AaSplitCalculator.calculateSettlement(members, validExpenses)
        val totalExpense = settlement.totalExpenseCents / 100.0
        val memberCount = activeMembers.size.coerceAtLeast(1)
        val perPerson = totalExpense / memberCount

        val (spanText, spanDays) = computeDateSpan(validExpenses.map { it.expenseDate }, zone)
        val dailyAvg = if (spanDays > 0) totalExpense / spanDays else totalExpense

        // 分类占比
        val catAmounts = LinkedHashMap<String, Double>()
        val catCounts = HashMap<String, Int>()
        for (exp in validExpenses) {
            val cat = exp.category.ifBlank { "未分类" }
            val amt = exp.totalAmount / 100.0
            catAmounts[cat] = (catAmounts[cat] ?: 0.0) + amt
            catCounts[cat] = (catCounts[cat] ?: 0) + 1
        }
        val categories = catAmounts.entries
            .sortedByDescending { it.value }
            .map { (cat, amt) ->
                EventCategoryShare(
                    category = cat,
                    amount = amt,
                    ratio = if (totalExpense > 0.001) (amt / totalExpense).toFloat().coerceIn(0f, 1f) else 0f,
                    count = catCounts[cat] ?: 0
                )
            }

        // 最贵一笔
        val maxExp = validExpenses.maxByOrNull { it.totalAmount }
        val topBill = maxExp?.let { exp ->
            val ld = Instant.ofEpochMilli(exp.expenseDate).atZone(zone).toLocalDate()
            EventHighlightBill(
                title = exp.title.ifBlank { exp.category.ifBlank { "AA消费" } },
                category = exp.category.ifBlank { "未分类" },
                dateLabel = ld.format(DAY_LABEL_FMT),
                payerName = nameMap[exp.payerId] ?: "成员",
                amount = exp.totalAmount / 100.0
            )
        }

        // 成员实付与清账
        val memberRows = settlement.memberBalances.map { mb ->
            EventMemberRow(
                nickname = mb.nickname,
                paid = mb.paidCents / 100.0,
                share = mb.shareCents / 100.0,
                net = mb.netBalanceCents / 100.0
            )
        }
        val transferRows = settlement.transfers.map { tr ->
            EventTransferRow(
                fromName = tr.fromName,
                toName = tr.toName,
                amount = tr.amountCents / 100.0
            )
        }

        // 按天时间轴
        val byDate = LinkedHashMap<LocalDate, MutableList<SplitExpenseEntity>>()
        for (exp in validExpenses) {
            val ld = Instant.ofEpochMilli(exp.expenseDate).atZone(zone).toLocalDate()
            byDate.getOrPut(ld) { mutableListOf() }.add(exp)
        }
        val dayGroups = byDate.entries.mapIndexed { idx, (ld, list) ->
            val dayExp = list.sumOf { it.totalAmount } / 100.0
            val entries = list.map { exp ->
                EventTimelineEntry(
                    timeText = timeFmt.format(Date(exp.expenseDate)),
                    title = exp.title.ifBlank { exp.category.ifBlank { "AA消费" } },
                    category = exp.category.ifBlank { "未分类" },
                    payerName = nameMap[exp.payerId] ?: "成员",
                    amount = exp.totalAmount / 100.0,
                    isIncome = false
                )
            }
            EventDayGroup(
                dayIndex = idx + 1,
                dateLabel = ld.format(DAY_LABEL_FMT),
                weekdayLabel = WEEKDAY_CN[(ld.dayOfWeek.value - 1).coerceIn(0, 6)],
                dayTotalExpense = dayExp,
                entries = entries
            )
        }

        return EventReportModel(
            isAaMode = true,
            badgeText = "AA 多人行程 · 纪念战报",
            title = ledger.name.ifBlank { "AA 行程" },
            currencySymbol = currencySymbol,
            dateSpanText = spanText,
            spanDays = spanDays,
            billCount = validExpenses.size,
            totalExpense = totalExpense,
            totalIncome = 0.0,
            dailyAverage = dailyAvg,
            perPersonAverage = perPerson,
            memberCount = activeMembers.size,
            categories = categories,
            topExpense = topBill,
            members = memberRows,
            transfers = transferRows,
            dayGroups = dayGroups
        )
    }

    private fun computeDateSpan(timestamps: List<Long>, zone: ZoneId): Pair<String, Int> {
        if (timestamps.isEmpty()) return "暂无日期记录" to 0
        val minDate = Instant.ofEpochMilli(timestamps.min()).atZone(zone).toLocalDate()
        val maxDate = Instant.ofEpochMilli(timestamps.max()).atZone(zone).toLocalDate()
        val days = (ChronoUnit.DAYS.between(minDate, maxDate).toInt() + 1).coerceAtLeast(1)
        val text = if (minDate == maxDate) {
            "${minDate.format(SPAN_DATE_FMT)} · 1 天"
        } else {
            "${minDate.format(SPAN_DATE_FMT)} — ${maxDate.format(SPAN_DATE_FMT)} · 共 $days 天"
        }
        return text to days
    }
}

// ============================================================================================
// Compose 实时预览 UI
// ============================================================================================

private val EVENT_CATEGORY_COLORS = listOf(
    Color(0xFF3B82F6),
    Color(0xFF10B981),
    Color(0xFFF59E0B),
    Color(0xFFEC4899),
    Color(0xFF8B5CF6),
    Color(0xFF06B6D4),
    Color(0xFFEF4444),
    Color(0xFF6366F1)
)

@Composable
private fun MiuixEventReportScreen(
    mode: Int,
    tagName: String,
    aaLedgerId: Long,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val scope = rememberCoroutineScope()
    val isDark = remember(context) { ThemeConfig.isMiuixEffectiveDark(context) }
    val primaryColor = MiuixTheme.colorScheme.primary
    val bgColor = MiuixTheme.colorScheme.background
    val cardColor = MiuixTheme.colorScheme.surfaceContainer
    val onSurface = MiuixTheme.colorScheme.onSurface
    val onSurfaceVariant = MiuixTheme.colorScheme.onSurfaceVariantSummary

    var report by remember { mutableStateOf<EventReportModel?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isExporting by remember { mutableStateOf(false) }

    LaunchedEffect(mode, tagName, aaLedgerId) {
        isLoading = true
        report = withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            val showCurrency = prefs.getBoolean("enable_currency", false)
            val sym = if (showCurrency) (prefs.getString("default_currency_symbol", "¥") ?: "¥") else "¥"
            val db = AppDatabase.getDatabase(context.applicationContext)
            if (mode == MiuixEventReportActivity.MODE_AA_LEDGER && aaLedgerId > 0L) {
                val ledger = db.ledgerDao().getLedgerByIdSync(aaLedgerId)
                if (ledger != null) {
                    val members = db.aaLedgerDao().getAllMembersSync(aaLedgerId).orEmpty()
                    val expenses = db.aaLedgerDao().getActiveExpensesSync(aaLedgerId).orEmpty()
                    EventReportCalculator.buildForAaLedger(ledger, members, expenses, sym)
                } else null
            } else {
                val normalizedTag = TagManager.normalizeTag(tagName)
                val candidates = if (normalizedTag.isNotEmpty()) {
                    db.transactionDao().getSettledTransactionsByTagLikeSync("%#$normalizedTag%").orEmpty()
                } else emptyList()
                val tagged = candidates.filter { it.isSettled && TagManager.hasTag(it, normalizedTag) }
                EventReportCalculator.buildForTag(normalizedTag, tagged, sym)
            }
        }
        isLoading = false
    }

    fun exportPoster(shareAfter: Boolean) {
        val data = report ?: return
        if (isExporting) return
        HapticUtils.tap(hostView)
        isExporting = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val bmp = renderEventPosterBitmap(
                    report = data,
                    isDark = isDark,
                    bgColor = bgColor.toArgb(),
                    cardColor = cardColor.toArgb(),
                    primaryColor = primaryColor.toArgb(),
                    onSurfaceColor = onSurface.toArgb(),
                    mutedColor = onSurfaceVariant.toArgb()
                ) ?: return@withContext null
                try {
                    if (shareAfter) {
                        savePosterForShare(context, bmp, data.title)
                    } else {
                        savePosterToGallery(context, bmp, data.title)
                    }
                } finally {
                    bmp.recycle()
                }
            }
            isExporting = false
            if (result == null) {
                Toast.makeText(context, "导出纪念长图失败，请重试", Toast.LENGTH_SHORT).show()
            } else if (shareAfter) {
                val uri = android.net.Uri.parse(result)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "分享纪念长图"))
            } else {
                Toast.makeText(context, "✅ 纪念长图已保存到相册「Pictures/柏芸记账」", Toast.LENGTH_LONG).show()
            }
        }
    }

    MiuixAdaptiveScaffold(
        title = "纪念长图",
        onBack = onBack,
        actions = {
            if (report != null && report!!.billCount > 0) {
                MiuixTopBarCircleButton(
                    imageVector = MiuixIcons.Regular.Download,
                    contentDescription = "保存长图",
                    onClick = { exportPoster(shareAfter = false) }
                )
                Spacer(Modifier.width(MiuixTopBarActionSpacing))
                MiuixTopBarCircleButton(
                    imageVector = MiuixIcons.Regular.Share,
                    contentDescription = "分享长图",
                    onClick = { exportPoster(shareAfter = true) },
                    modifier = Modifier.padding(end = MiuixTopBarActionEdgePadding)
                )
            }
        }
    ) { paddingValues, listState ->
        val data = report
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                Text("正在生成纪念战报…", color = onSurfaceVariant, fontSize = 14.sp)
            }
        } else if (data == null || data.billCount == 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                Text("暂无可生成战报的账单记录", color = onSurfaceVariant, fontSize = 14.sp)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = paddingValues.calculateTopPadding() + 10.dp,
                    bottom = paddingValues.calculateBottomPadding() + 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. 顶部事件封面卡
                item {
                    EventHeroCard(data = data, isDark = isDark)
                }

                // 2. 吃住行玩分类占比卡
                if (data.categories.isNotEmpty()) {
                    item {
                        EventCategoryBreakdownCard(data = data)
                    }
                }

                // 3. 最贵一笔（MVP）卡
                data.topExpense?.let { top ->
                    item {
                        EventHighlightBillCard(top = top, sym = data.currencySymbol, isDark = isDark)
                    }
                }

                // 4. AA 成员实付与清账方案卡
                if (data.isAaMode && data.members.isNotEmpty()) {
                    item {
                        EventAaSettlementCard(data = data)
                    }
                }

                // 5. 按天时间轴卡
                if (data.dayGroups.isNotEmpty()) {
                    item {
                        EventTimelineCard(data = data)
                    }
                }

                // 6. 底部一键保存 / 分享按钮组
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TextButton(
                            text = if (isExporting) "导出中…" else "保存到相册",
                            enabled = !isExporting,
                            onClick = { exportPoster(shareAfter = false) },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = if (isExporting) "生成中…" else "一键分享长图",
                            enabled = !isExporting,
                            onClick = { exportPoster(shareAfter = true) },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EventHeroCard(data: EventReportModel, isDark: Boolean) {
    val colors = MiuixTheme.colorScheme
    val expenseColor = if (isDark) FinanceColors.GreenDark else FinanceColors.GreenLight
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = data.badgeText,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.primary.copy(alpha = 0.12f))
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = data.title,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                Text(
                    text = "${data.dateSpanText} · 共 ${data.billCount} 笔",
                    fontSize = 12.5.sp,
                    color = colors.onSurfaceVariantSummary
                )
            }
            HorizontalDivider(color = colors.dividerLine)
            val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                EventKpiColumn(
                    label = "总支出",
                    value = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                    else String.format(Locale.CHINA, "%s%.2f", data.currencySymbol, data.totalExpense),
                    valueColor = expenseColor
                )
                EventKpiColumn(
                    label = "日均花费",
                    value = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                    else String.format(Locale.CHINA, "%s%.2f", data.currencySymbol, data.dailyAverage),
                    valueColor = colors.onSurface
                )
                EventKpiColumn(
                    label = if (data.isAaMode) "人均 (${data.memberCount}人)" else "笔均花费",
                    value = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                    else String.format(Locale.CHINA, "%s%.2f", data.currencySymbol, data.perPersonAverage),
                    valueColor = colors.primary
                )
            }
        }
    }
}

@Composable
private fun EventKpiColumn(label: String, value: String, valueColor: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(text = label, fontSize = 11.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        Text(text = value, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = valueColor)
    }
}

@Composable
private fun EventCategoryBreakdownCard(data: EventReportModel) {
    val colors = MiuixTheme.colorScheme
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "消费构成占比",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )
            data.categories.take(8).forEachIndexed { idx, cat ->
                val barColor = EVENT_CATEGORY_COLORS[idx % EVENT_CATEGORY_COLORS.size]
                val pct = (cat.ratio * 100f).roundToInt()
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(barColor)
                            )
                            Text(
                                text = "${cat.category} (${cat.count}笔)",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurface
                            )
                        }
                        val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                        Text(
                            text = if (isMasked) "****  $pct%"
                            else String.format(Locale.CHINA, "%s%.2f  %d%%", data.currencySymbol, cat.amount, pct),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                    }
                    LinearProgressIndicator(
                        progress = cat.ratio,
                        height = 6.dp,
                        colors = ProgressIndicatorDefaults.progressIndicatorColors(
                            foregroundColor = barColor,
                            backgroundColor = colors.secondaryContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun EventHighlightBillCard(top: EventHighlightBill, sym: String, isDark: Boolean) {
    val colors = MiuixTheme.colorScheme
    val accent = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "最贵一笔 · 消费之最",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent
                )
                Text(
                    text = top.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = buildString {
                    append(top.category)
                    append(" · ")
                    append(top.dateLabel)
                    if (top.payerName.isNotEmpty()) {
                        append(" · ")
                        append(top.payerName)
                        append("买单")
                    }
                }
                Text(text = sub, fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
            }
            Spacer(Modifier.width(12.dp))
            val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
            Text(
                text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                else String.format(Locale.CHINA, "%s%.2f", sym, top.amount),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = accent
            )
        }
    }
}

@Composable
private fun EventAaSettlementCard(data: EventReportModel) {
    val colors = MiuixTheme.colorScheme
    val green = Color(0xFF2E9E5B)
    val orange = Color(0xFFE66A2C)
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "成员实付与结算",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )
            val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
            data.members.forEach { m ->
                val netStr = when {
                    m.net > 0.004 -> if (isMasked) "应收 ****" else String.format(Locale.CHINA, "应收 +%s%.2f", data.currencySymbol, m.net)
                    m.net < -0.004 -> if (isMasked) "应付 ****" else String.format(Locale.CHINA, "应付 -%s%.2f", data.currencySymbol, -m.net)
                    else -> "已结平"
                }
                val netColor = when {
                    m.net > 0.004 -> green
                    m.net < -0.004 -> orange
                    else -> colors.onSurfaceVariantSummary
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = m.nickname, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
                        Text(
                            text = if (isMasked) "实付 **** · 应摊 ****" else String.format(
                                Locale.CHINA,
                                "实付 %s%.2f · 应摊 %s%.2f",
                                data.currencySymbol, m.paid, data.currencySymbol, m.share
                            ),
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariantSummary
                        )
                    }
                    Text(text = netStr, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = netColor)
                }
            }
            HorizontalDivider(color = colors.dividerLine)
            if (data.transfers.isEmpty()) {
                Text(
                    text = "所有成员已结平，完美收官",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = green
                )
            } else {
                Text(
                    text = "清账方案（${data.transfers.size} 笔转账）",
                    fontSize = 12.5.sp,
                    color = colors.onSurfaceVariantSummary
                )
                data.transfers.forEach { tr ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.primary.copy(alpha = 0.08f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${tr.fromName}  →  ${tr.toName}",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface
                        )
                        Text(
                            text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                            else String.format(Locale.CHINA, "%s%.2f", data.currencySymbol, tr.amount),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EventTimelineCard(data: EventReportModel) {
    val colors = MiuixTheme.colorScheme
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "按天时间轴（共 ${data.dayGroups.size} 天）",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )
            data.dayGroups.forEachIndexed { idx, day ->
                if (idx > 0) {
                    HorizontalDivider(color = colors.dividerLine.copy(alpha = 0.6f))
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Day ${day.dayIndex}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onPrimary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.primary)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                            Text(
                                text = "${day.dateLabel} ${day.weekdayLabel}",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface
                            )
                        }
                        val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                        Text(
                            text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                            else String.format(Locale.CHINA, "%s%.2f", data.currencySymbol, day.dayTotalExpense),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurfaceVariantSummary
                        )
                    }
                    day.entries.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    fontSize = 13.5.sp,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = buildString {
                                    append(item.timeText)
                                    append(" · ")
                                    append(item.category)
                                    if (item.payerName.isNotEmpty()) {
                                        append(" · ")
                                        append(item.payerName)
                                        append("买单")
                                    }
                                }
                                Text(text = meta, fontSize = 11.5.sp, color = colors.onSurfaceVariantSummary)
                            }
                            Spacer(Modifier.width(8.dp))
                            val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                            Text(
                                text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                else String.format(
                                    Locale.CHINA,
                                    "%s%s%.2f",
                                    if (item.isIncome) "+" else "",
                                    data.currencySymbol,
                                    item.amount
                                ),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================================
// 1080px Miuix 风格高清纪念长图 Canvas 渲染与保存/分享
// ============================================================================================

private val POSTER_BAR_ARGBS = intArrayOf(
    0xFF3B82F6.toInt(),
    0xFF10B981.toInt(),
    0xFFF59E0B.toInt(),
    0xFFEC4899.toInt(),
    0xFF8B5CF6.toInt(),
    0xFF06B6D4.toInt(),
    0xFFEF4444.toInt(),
    0xFF6366F1.toInt()
)

private fun renderEventPosterBitmap(
    report: EventReportModel,
    isDark: Boolean,
    bgColor: Int,
    cardColor: Int,
    primaryColor: Int,
    onSurfaceColor: Int,
    mutedColor: Int
): Bitmap? {
    return try {
        val width = 1080
        val pad = 48f
        val cardPad = 42f
        val innerW = (width - pad * 2 - cardPad * 2).toInt()
        val cardRadius = 36f
        val trackColor = if (isDark) 0x26FFFFFF else 0x14000000
        val dividerColor = if (isDark) 0x22FFFFFF else 0x14000000
        val accentGold = if (isDark) 0xFFFBBF24.toInt() else 0xFFD97706.toInt()
        val greenArgb = 0xFF2E9E5B.toInt()
        val orangeArgb = 0xFFE66A2C.toInt()

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardColor }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dividerColor; strokeWidth = 2f }
        val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = (primaryColor and 0x00FFFFFF) or 0x24000000
        }
        val badgeTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColor
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = onSurfaceColor
            textSize = 62f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedColor
            textSize = 30f
        }
        val secTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = onSurfaceColor
            textSize = 38f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val kpiLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedColor
            textSize = 27f
        }
        val kpiValPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = onSurfaceColor
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = onSurfaceColor
            textSize = 32f
        }
        val bodyBoldPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = onSurfaceColor
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val smallMutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedColor
            textSize = 26f
        }

        // 预计算各区块高度
        val heroH = 380f
        val catCount = report.categories.take(8).size
        val catCardH = if (catCount > 0) cardPad * 2 + 56f + catCount * 86f else 0f
        val topCardH = if (report.topExpense != null) 210f else 0f
        val aaCardH = if (report.isAaMode && report.members.isNotEmpty()) {
            cardPad * 2 + 60f + report.members.size * 92f + 36f +
                if (report.transfers.isEmpty()) 52f else (46f + report.transfers.size * 76f)
        } else 0f

        val maxTimelineDays = report.dayGroups.take(20)
        var timelineCardH = 0f
        if (maxTimelineDays.isNotEmpty()) {
            timelineCardH = cardPad * 2 + 64f
            for (day in maxTimelineDays) {
                timelineCardH += 64f + day.entries.take(12).size * 80f + 24f
            }
        }

        var totalH = 60f + heroH + 28f
        if (catCardH > 0f) totalH += catCardH + 28f
        if (topCardH > 0f) totalH += topCardH + 28f
        if (aaCardH > 0f) totalH += aaCardH + 28f
        if (timelineCardH > 0f) totalH += timelineCardH + 28f
        totalH += 110f

        val bmp = Bitmap.createBitmap(width, totalH.toInt().coerceAtLeast(800), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(bgColor)

        var curY = 60f

        // 1. Hero 封面卡
        canvas.drawRoundRect(RectF(pad, curY, width - pad, curY + heroH), cardRadius, cardRadius, cardPaint)
        val badgeW = badgeTextPaint.measureText(report.badgeText) + 40f
        canvas.drawRoundRect(RectF(pad + cardPad, curY + cardPad, pad + cardPad + badgeW, curY + cardPad + 48f), 16f, 16f, badgeBgPaint)
        canvas.drawText(report.badgeText, pad + cardPad + 20f, curY + cardPad + 34f, badgeTextPaint)

        val titleLayout = StaticLayout.Builder.obtain(report.title, 0, report.title.length, titlePaint, innerW)
            .setMaxLines(1)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
        canvas.save()
        canvas.translate(pad + cardPad, curY + cardPad + 68f)
        titleLayout.draw(canvas)
        canvas.restore()

        canvas.drawText("${report.dateSpanText} · 共 ${report.billCount} 笔", pad + cardPad, curY + cardPad + 178f, subPaint)
        canvas.drawLine(pad + cardPad, curY + 236f, width - pad - cardPad, curY + 236f, dividerPaint)

        val colW = innerW / 3f
        val kpiY = curY + 280f
        val sym = report.currencySymbol
        val kpis = listOf(
            Triple("总支出", String.format(Locale.CHINA, "%s%.2f", sym, report.totalExpense), greenArgb),
            Triple("日均花费", String.format(Locale.CHINA, "%s%.2f", sym, report.dailyAverage), onSurfaceColor),
            Triple(
                if (report.isAaMode) "人均 (${report.memberCount}人)" else "笔均花费",
                String.format(Locale.CHINA, "%s%.2f", sym, report.perPersonAverage),
                primaryColor
            )
        )
        kpis.forEachIndexed { i, (lbl, v, col) ->
            val x = pad + cardPad + i * colW
            canvas.drawText(lbl, x, kpiY, kpiLabelPaint)
            kpiValPaint.color = col
            canvas.drawText(v, x, kpiY + 54f, kpiValPaint)
        }
        curY += heroH + 28f

        // 2. 分类占比卡
        if (catCardH > 0f) {
            canvas.drawRoundRect(RectF(pad, curY, width - pad, curY + catCardH), cardRadius, cardRadius, cardPaint)
            var y = curY + cardPad + 34f
            canvas.drawText("消费构成占比", pad + cardPad, y, secTitlePaint)
            y += 42f
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = trackColor }
            report.categories.take(8).forEachIndexed { idx, cat ->
                val col = POSTER_BAR_ARGBS[idx % POSTER_BAR_ARGBS.size]
                barPaint.color = col
                canvas.drawCircle(pad + cardPad + 10f, y - 10f, 10f, barPaint)
                canvas.drawText("${cat.category} (${cat.count}笔)", pad + cardPad + 32f, y, bodyPaint)
                val rightStr = String.format(Locale.CHINA, "%s%.2f  %d%%", sym, cat.amount, (cat.ratio * 100f).roundToInt())
                val rw = bodyBoldPaint.measureText(rightStr)
                canvas.drawText(rightStr, width - pad - cardPad - rw, y, bodyBoldPaint)
                val barTop = y + 18f
                val barH = 16f
                canvas.drawRoundRect(RectF(pad + cardPad, barTop, width - pad - cardPad, barTop + barH), 8f, 8f, trackPaint)
                val fillW = (innerW * cat.ratio).coerceAtLeast(16f)
                canvas.drawRoundRect(RectF(pad + cardPad, barTop, pad + cardPad + fillW, barTop + barH), 8f, 8f, barPaint)
                y += 86f
            }
            curY += catCardH + 28f
        }

        // 3. 最贵一笔卡
        report.topExpense?.let { top ->
            canvas.drawRoundRect(RectF(pad, curY, width - pad, curY + topCardH), cardRadius, cardRadius, cardPaint)
            val goldPaint = TextPaint(badgeTextPaint).apply { color = accentGold; textSize = 28f }
            canvas.drawText("最贵一笔 · 消费之最", pad + cardPad, curY + cardPad + 24f, goldPaint)
            val amtStr = String.format(Locale.CHINA, "%s%.2f", sym, top.amount)
            val amtPaint = TextPaint(kpiValPaint).apply { color = accentGold; textSize = 48f }
            val aw = amtPaint.measureText(amtStr)
            canvas.drawText(amtStr, width - pad - cardPad - aw, curY + topCardH / 2f + 16f, amtPaint)
            val maxTitleW = (innerW - aw - 28f).toInt().coerceAtLeast(200)
            val topTitleLayout = StaticLayout.Builder.obtain(top.title, 0, top.title.length, secTitlePaint, maxTitleW)
                .setMaxLines(1)
                .build()
            canvas.save()
            canvas.translate(pad + cardPad, curY + cardPad + 46f)
            topTitleLayout.draw(canvas)
            canvas.restore()
            val meta = buildString {
                append(top.category).append(" · ").append(top.dateLabel)
                if (top.payerName.isNotEmpty()) append(" · ").append(top.payerName).append("买单")
            }
            canvas.drawText(meta, pad + cardPad, curY + topCardH - cardPad, smallMutedPaint)
            curY += topCardH + 28f
        }

        // 4. AA 成员实付与清账卡
        if (aaCardH > 0f) {
            canvas.drawRoundRect(RectF(pad, curY, width - pad, curY + aaCardH), cardRadius, cardRadius, cardPaint)
            var y = curY + cardPad + 34f
            canvas.drawText("成员实付与结算", pad + cardPad, y, secTitlePaint)
            y += 46f
            val netPaint = TextPaint(bodyBoldPaint)
            report.members.forEach { m ->
                canvas.drawText(m.nickname, pad + cardPad, y, bodyBoldPaint)
                val sub = String.format(Locale.CHINA, "实付 %s%.2f · 应摊 %s%.2f", sym, m.paid, sym, m.share)
                canvas.drawText(sub, pad + cardPad, y + 36f, smallMutedPaint)
                val netStr = when {
                    m.net > 0.004 -> String.format(Locale.CHINA, "应收 +%s%.2f", sym, m.net)
                    m.net < -0.004 -> String.format(Locale.CHINA, "应付 -%s%.2f", sym, -m.net)
                    else -> "已结平"
                }
                netPaint.color = when {
                    m.net > 0.004 -> greenArgb
                    m.net < -0.004 -> orangeArgb
                    else -> mutedColor
                }
                val nw = netPaint.measureText(netStr)
                canvas.drawText(netStr, width - pad - cardPad - nw, y + 14f, netPaint)
                y += 92f
            }
            canvas.drawLine(pad + cardPad, y - 16f, width - pad - cardPad, y - 16f, dividerPaint)
            y += 22f
            if (report.transfers.isEmpty()) {
                netPaint.color = greenArgb
                canvas.drawText("所有成员已结平，完美收官", pad + cardPad, y + 10f, netPaint)
            } else {
                canvas.drawText("清账方案（${report.transfers.size} 笔转账）", pad + cardPad, y + 6f, smallMutedPaint)
                y += 38f
                report.transfers.forEach { tr ->
                    canvas.drawRoundRect(RectF(pad + cardPad, y - 12f, width - pad - cardPad, y + 50f), 18f, 18f, badgeBgPaint)
                    canvas.drawText("${tr.fromName}  →  ${tr.toName}", pad + cardPad + 22f, y + 29f, bodyPaint)
                    val aStr = String.format(Locale.CHINA, "%s%.2f", sym, tr.amount)
                    netPaint.color = primaryColor
                    val aw = netPaint.measureText(aStr)
                    canvas.drawText(aStr, width - pad - cardPad - 22f - aw, y + 29f, netPaint)
                    y += 76f
                }
            }
            curY += aaCardH + 28f
        }

        // 5. 按天时间轴卡
        if (timelineCardH > 0f) {
            canvas.drawRoundRect(RectF(pad, curY, width - pad, curY + timelineCardH), cardRadius, cardRadius, cardPaint)
            var y = curY + cardPad + 34f
            canvas.drawText("按天时间轴（共 ${report.dayGroups.size} 天）", pad + cardPad, y, secTitlePaint)
            y += 46f
            val dayPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primaryColor }
            val dayPillText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                textSize = 24f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (primaryColor and 0x00FFFFFF) or 0x44000000
                strokeWidth = 4f
            }
            maxTimelineDays.forEach { day ->
                val pillTxt = "Day ${day.dayIndex}"
                val pw = dayPillText.measureText(pillTxt) + 28f
                canvas.drawRoundRect(RectF(pad + cardPad, y - 26f, pad + cardPad + pw, y + 10f), 10f, 10f, dayPillPaint)
                canvas.drawText(pillTxt, pad + cardPad + 14f, y, dayPillText)
                canvas.drawText("${day.dateLabel} ${day.weekdayLabel}", pad + cardPad + pw + 16f, y + 2f, bodyBoldPaint)
                val daySum = String.format(Locale.CHINA, "%s%.2f", sym, day.dayTotalExpense)
                val sw = smallMutedPaint.measureText(daySum)
                canvas.drawText(daySum, width - pad - cardPad - sw, y + 2f, smallMutedPaint)
                y += 44f
                val items = day.entries.take(12)
                val lineStartY = y + 8f
                val lineEndY = y + (items.size - 1).coerceAtLeast(0) * 80f + 8f
                if (items.size > 1) {
                    canvas.drawLine(pad + cardPad + 14f, lineStartY, pad + cardPad + 14f, lineEndY, linePaint)
                }
                items.forEach { item ->
                    canvas.drawCircle(pad + cardPad + 14f, y + 8f, 7f, dayPillPaint)
                    val aStr = String.format(Locale.CHINA, "%s%s%.2f", if (item.isIncome) "+" else "", sym, item.amount)
                    val aw = bodyBoldPaint.measureText(aStr)
                    canvas.drawText(aStr, width - pad - cardPad - aw, y + 18f, bodyBoldPaint)
                    val titleClip = item.title.take(18)
                    canvas.drawText(titleClip, pad + cardPad + 36f, y + 14f, bodyPaint)
                    val meta = buildString {
                        append(item.timeText).append(" · ").append(item.category)
                        if (item.payerName.isNotEmpty()) append(" · ").append(item.payerName).append("买单")
                    }
                    canvas.drawText(meta, pad + cardPad + 36f, y + 48f, smallMutedPaint)
                    y += 80f
                }
                y += 24f
            }
            curY += timelineCardH + 28f
        }

        // 页脚
        val footerPaint = TextPaint(smallMutedPaint).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText("由 柏芸记账 本地生成 · 每一笔都值得铭记", width / 2f, curY + 46f, footerPaint)
        bmp
    } catch (_: Throwable) {
        null
    }
}

private fun savePosterToGallery(context: Context, bmp: Bitmap, rawTitle: String): String? {
    val safeName = rawTitle.replace(Regex("[^\\u4e00-\\u9fa5a-zA-Z0-9_-]"), "").ifEmpty { "事件" }
    val fileName = "柏芸记账_纪念长图_${safeName}_${System.currentTimeMillis()}.png"
    return try {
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
            uri.toString()
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "柏芸记账")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, fileName)
            FileOutputStream(file).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 96, out)
            }
            file.absolutePath
        }
    } catch (_: Throwable) {
        null
    }
}

private fun savePosterForShare(context: Context, bmp: Bitmap, rawTitle: String): String? {
    return try {
        val dir = File(context.cacheDir, "shared_reports")
        if (!dir.exists()) dir.mkdirs()
        // 清理旧的分享临时图避免堆积
        dir.listFiles()?.forEach { old ->
            if (old != null && old.isFile) old.delete()
        }
        val safeName = rawTitle.replace(Regex("[^\\u4e00-\\u9fa5a-zA-Z0-9_-]"), "").ifEmpty { "event" }
        val file = File(dir, "tally_event_${safeName}_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 96, out)
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        uri.toString()
    } catch (_: Throwable) {
        null
    }
}
