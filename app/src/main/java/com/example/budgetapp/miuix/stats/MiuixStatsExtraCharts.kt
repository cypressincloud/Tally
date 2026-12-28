package com.example.budgetapp.miuix.stats

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.miuix.MiuixSubPageCard
import com.example.budgetapp.util.HapticUtils
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

@Immutable
data class StatsAccountSpendItem(
    val assetId: Int,
    val name: String,
    val amount: Double,
    val count: Int,
    val ratio: Float,
    val colorArgb: Int,
)

@Immutable
data class StatsAmountTierItem(
    val label: String,
    val count: Int,
    val amount: Double,
    val countRatio: Float,
    val amountRatio: Float,
)

@Immutable
data class StatsSixPeriodPoint(
    val label: String,
    val income: Double,
    val expense: Double,
    val savingsRate: Float?, // null 当收入 <= 0
)

// ============================================================================================
// 1. 累计支出燃烧图（本期累计曲线 vs 月预算匀速线 / 上期累计曲线）
// ============================================================================================

@Composable
fun StatsCumulativeBurnChartCard(
    mode: Int,
    periodDate: LocalDate,
    maxX: Int,
    suffix: String,
    customLabels: Array<String>?,
    expenseMap: Map<Int, Double>,
    prevExpenseMap: Map<Int, Double>?,
    monthlyBudget: Double,
    currencySymbol: String,
    expenseGreen: Color,
    warningOrange: Color = Color(0xFFE66A2C),
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val hostView = LocalView.current
    val density = LocalDensity.current

    val useBudgetLine = mode == 1 && monthlyBudget > 0.004
    val baselineLabel = if (useBudgetLine) "预算匀速线" else "上期累计"

    // 若为当前进行中的周期，曲线只画到今天/当月，不拉成无意义的水平拖尾
    val today = remember { LocalDate.now() }
    val activeCutoff = remember(mode, periodDate, maxX, today) {
        when (mode) {
            0 -> if (periodDate.year == today.year) today.monthValue.coerceIn(1, maxX) else maxX
            1 -> if (periodDate.year == today.year && periodDate.monthValue == today.monthValue) {
                today.dayOfMonth.coerceIn(1, maxX)
            } else maxX
            else -> {
                val startOfWeek = periodDate.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
                val endOfWeek = startOfWeek.plusDays(6)
                if (!today.isBefore(startOfWeek) && !today.isAfter(endOfWeek)) {
                    today.dayOfWeek.value.coerceIn(1, maxX)
                } else maxX
            }
        }
    }

    val (curCum, baseCum) = remember(expenseMap, prevExpenseMap, maxX, activeCutoff, useBudgetLine, monthlyBudget) {
        val cur = DoubleArray(activeCutoff)
        var run = 0.0
        for (i in 1..activeCutoff) {
            run += (expenseMap[i] ?: 0.0)
            cur[i - 1] = run
        }
        val base = DoubleArray(maxX)
        if (useBudgetLine) {
            for (i in 1..maxX) {
                base[i - 1] = monthlyBudget * (i.toDouble() / maxX.toDouble())
            }
        } else if (!prevExpenseMap.isNullOrEmpty()) {
            var pRun = 0.0
            for (i in 1..maxX) {
                pRun += (prevExpenseMap[i] ?: 0.0)
                base[i - 1] = pRun
            }
        }
        cur to base
    }

    val hasBaseline = remember(baseCum) { baseCum.any { it > 0.004 } }
    var selectedIdx by remember(mode, periodDate, maxX) { mutableIntStateOf((activeCutoff - 1).coerceAtLeast(0)) }
    val clampedIdx = selectedIdx.coerceIn(0, (activeCutoff - 1).coerceAtLeast(0))

    val curVal = curCum.getOrElse(clampedIdx) { 0.0 }
    val baseVal = baseCum.getOrElse(clampedIdx) { 0.0 }
    val diff = curVal - baseVal
    val isOverPace = hasBaseline && diff > 0.004
    val statusColor = if (isOverPace) warningOrange else expenseGreen

    val pointLabel = remember(clampedIdx, customLabels, suffix) {
        val oneBased = clampedIdx + 1
        if (customLabels != null && clampedIdx in customLabels.indices) {
            customLabels[clampedIdx]
        } else {
            "$oneBased$suffix"
        }
    }

    MiuixSubPageCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "累计支出燃烧图",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    Text(
                        text = if (hasBaseline) "实线 本期累计 · 虚线 $baselineLabel" else "本期累计消费进度",
                        fontSize = 11.5.sp,
                        color = colors.onSurfaceVariantSummary
                    )
                }
                val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                if (hasBaseline) {
                    val deltaBadge = if (isMasked) {
                        if (diff > 0.004) "超前 ****" else "结余 ****"
                    } else if (diff > 0.004) {
                        String.format(Locale.CHINA, "超前 +%s%.0f", currencySymbol, diff)
                    } else {
                        String.format(Locale.CHINA, "结余 -%s%.0f", currencySymbol, abs(diff))
                    }
                    Text(
                        text = deltaBadge,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(statusColor.copy(alpha = 0.13f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // 选中点摘要条（手指滑动实时联动）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.secondaryContainer.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "截至 $pointLabel",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurfaceVariantSummary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                    Text(
                        text = if (isMasked) "累计 ****" else String.format(Locale.CHINA, "累计 %s%.2f", currencySymbol, curVal),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                    if (hasBaseline) {
                        Text(
                            text = if (isMasked) "基准 ****" else String.format(Locale.CHINA, "基准 %s%.2f", currencySymbol, baseVal),
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariantSummary
                        )
                    }
                }
            }

            val axisTextArgb = colors.onSurfaceVariantSummary.toArgb()
            val gridLineColor = colors.dividerLine.copy(alpha = 0.55f)
            val baselineColor = colors.onSurfaceVariantSummary.copy(alpha = 0.55f)

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .pointerInput(maxX, activeCutoff) {
                        fun updateIdx(x: Float) {
                            val padL = 10.dp.toPx()
                            val padR = 10.dp.toPx()
                            val usableW = (size.width - padL - padR).coerceAtLeast(1f)
                            val frac = ((x - padL) / usableW).coerceIn(0f, 1f)
                            val idx = (frac * (maxX - 1)).roundToInt().coerceIn(0, (activeCutoff - 1).coerceAtLeast(0))
                            if (idx != selectedIdx) {
                                selectedIdx = idx
                                HapticUtils.tick(hostView, HapticUtils.Scope.CHART_SCRUB)
                            }
                        }
                        detectTapGestures { offset -> updateIdx(offset.x) }
                    }
                    .pointerInput(maxX, activeCutoff) {
                        detectHorizontalDragGestures { change, _ ->
                            val padL = 10.dp.toPx()
                            val padR = 10.dp.toPx()
                            val usableW = (size.width - padL - padR).coerceAtLeast(1f)
                            val frac = ((change.position.x - padL) / usableW).coerceIn(0f, 1f)
                            val idx = (frac * (maxX - 1)).roundToInt().coerceIn(0, (activeCutoff - 1).coerceAtLeast(0))
                            if (idx != selectedIdx) {
                                selectedIdx = idx
                                HapticUtils.tick(hostView, HapticUtils.Scope.CHART_SCRUB)
                            }
                        }
                    }
            ) {
                val padL = 10.dp.toPx()
                val padR = 10.dp.toPx()
                val padT = 14.dp.toPx()
                val padB = 26.dp.toPx()
                val plotW = (size.width - padL - padR).coerceAtLeast(1f)
                val plotH = (size.height - padT - padB).coerceAtLeast(1f)

                val maxY = max(
                    curCum.maxOrNull() ?: 0.0,
                    baseCum.maxOrNull() ?: 0.0
                ).coerceAtLeast(1.0) * 1.12

                fun xFor(i: Int): Float = if (maxX <= 1) padL else padL + plotW * (i.toFloat() / (maxX - 1).toFloat())
                fun yFor(v: Double): Float = padT + plotH * (1f - (v / maxY).toFloat().coerceIn(0f, 1f))

                // 3 条水平参考虚线
                val dashGrid = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                for (step in 0..2) {
                    val y = padT + plotH * (step / 2f)
                    drawLine(gridLineColor, Offset(padL, y), Offset(size.width - padR, y), strokeWidth = 1f, pathEffect = dashGrid)
                }

                // 基准虚线（预算匀速线 / 上期累计）
                if (hasBaseline && maxX >= 2) {
                    val basePath = Path()
                    for (i in 0 until maxX) {
                        val px = xFor(i)
                        val py = yFor(baseCum[i])
                        if (i == 0) basePath.moveTo(px, py) else basePath.lineTo(px, py)
                    }
                    drawPath(
                        path = basePath,
                        color = baselineColor,
                        style = Stroke(
                            width = 1.6.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                        )
                    )
                }

                // 本期累计折线 + 状态渐变填充
                if (curCum.isNotEmpty()) {
                    val linePath = Path()
                    val fillPath = Path()
                    for (i in curCum.indices) {
                        val px = xFor(i)
                        val py = yFor(curCum[i])
                        if (i == 0) {
                            linePath.moveTo(px, py)
                            fillPath.moveTo(px, padT + plotH)
                            fillPath.lineTo(px, py)
                        } else {
                            linePath.lineTo(px, py)
                            fillPath.lineTo(px, py)
                        }
                    }
                    fillPath.lineTo(xFor(curCum.lastIndex), padT + plotH)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(statusColor.copy(alpha = 0.24f), statusColor.copy(alpha = 0.01f)),
                            startY = padT,
                            endY = padT + plotH
                        )
                    )
                    drawPath(
                        path = linePath,
                        color = statusColor,
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )

                    // 选中准星
                    val sx = xFor(clampedIdx)
                    val sy = yFor(curVal)
                    drawLine(
                        color = statusColor.copy(alpha = 0.45f),
                        start = Offset(sx, padT),
                        end = Offset(sx, padT + plotH),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = dashGrid
                    )
                    drawCircle(color = statusColor.copy(alpha = 0.22f), radius = 8.dp.toPx(), center = Offset(sx, sy))
                    drawCircle(color = statusColor, radius = 4.dp.toPx(), center = Offset(sx, sy))
                }

                // X 轴首/中/尾标签
                val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = axisTextArgb
                    textSize = with(density) { 10.5.sp.toPx() }
                }
                val labelIndices = listOf(0, (maxX - 1) / 2, maxX - 1).distinct()
                labelIndices.forEach { idx ->
                    val txt = if (customLabels != null && idx in customLabels.indices) {
                        customLabels[idx]
                    } else {
                        "${idx + 1}$suffix"
                    }
                    val tw = labelPaint.measureText(txt)
                    val lx = (xFor(idx) - tw / 2f).coerceIn(padL, size.width - padR - tw)
                    drawContext.canvas.nativeCanvas.drawText(txt, lx, size.height - 4.dp.toPx(), labelPaint)
                }
            }
        }
    }
}

// ============================================================================================
// 2. 资金账户支出分布（横向堆叠胶囊条）
// ============================================================================================

@Composable
fun StatsAccountSpendCard(
    items: List<StatsAccountSpendItem>,
    currencySymbol: String,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val colors = MiuixTheme.colorScheme
    val hostView = LocalView.current
    var selectedIdx by remember(items) { mutableIntStateOf(-1) }

    MiuixSubPageCard(modifier = modifier.fillMaxWidth()) {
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
                    text = "资金账户支出分布",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Text(
                    text = "共 ${items.size} 个账户",
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariantSummary
                )
            }

            // 横向堆叠圆角胶囊条
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .clip(RoundedCornerShape(8.dp)),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items.forEachIndexed { idx, item ->
                    val segWeight = item.ratio.coerceAtLeast(0.025f)
                    val dim = selectedIdx in items.indices && selectedIdx != idx
                    Box(
                        modifier = Modifier
                            .weight(segWeight)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(item.colorArgb).copy(alpha = if (dim) 0.28f else 0.92f))
                            .clickable {
                                HapticUtils.tick(hostView, HapticUtils.Scope.CHART_SCRUB)
                                selectedIdx = if (selectedIdx == idx) -1 else idx
                            }
                    )
                }
            }

            // 紧凑账户图例列表
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEachIndexed { idx, item ->
                    val isSel = selectedIdx == idx
                    val pct = (item.ratio * 100f).roundToInt()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSel) Color(item.colorArgb).copy(alpha = 0.12f)
                                else Color.Transparent
                            )
                            .clickable {
                                HapticUtils.tick(hostView, HapticUtils.Scope.CHART_SCRUB)
                                selectedIdx = if (isSel) -1 else idx
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(Color(item.colorArgb))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = item.name,
                            fontSize = 13.5.sp,
                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${item.count}笔",
                            fontSize = 11.5.sp,
                            color = colors.onSurfaceVariantSummary
                        )
                        Spacer(Modifier.width(10.dp))
                        val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                        Text(
                            text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                            else String.format(Locale.CHINA, "%s%.2f", currencySymbol, item.amount),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "$pct%",
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariantSummary,
                            modifier = Modifier.width(34.dp)
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================================
// 3. 近 6 期收支与储蓄率组合图（双柱 + 储蓄率折线）
// ============================================================================================

@Composable
fun StatsSixPeriodComboCard(
    mode: Int,
    points: List<StatsSixPeriodPoint>,
    currencySymbol: String,
    expenseGreen: Color,
    incomeRed: Color,
    primaryBlue: Color,
    modifier: Modifier = Modifier,
) {
    if (points.isEmpty()) return
    val colors = MiuixTheme.colorScheme
    val hostView = LocalView.current
    val density = LocalDensity.current

    var selectedIdx by remember(points) { mutableIntStateOf(points.lastIndex) }
    val clampedIdx = selectedIdx.coerceIn(0, points.lastIndex)
    val cur = points[clampedIdx]
    val periodUnitTitle = when (mode) {
        0 -> "近 6 年收支与储蓄率"
        2 -> "近 6 周收支与储蓄率"
        else -> "近 6 个月收支与储蓄率"
    }

    MiuixSubPageCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = periodUnitTitle,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LegendDot("收入", incomeRed)
                    LegendDot("支出", expenseGreen)
                    LegendDot("储蓄率", primaryBlue)
                }
            }

            // 选中期详情条
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.secondaryContainer.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = cur.label,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                    Text(
                        text = if (isMasked) "收 ****" else String.format(Locale.CHINA, "收 %s%.0f", currencySymbol, cur.income),
                        fontSize = 12.sp,
                        color = incomeRed,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (isMasked) "支 ****" else String.format(Locale.CHINA, "支 %s%.0f", currencySymbol, cur.expense),
                        fontSize = 12.sp,
                        color = expenseGreen,
                        fontWeight = FontWeight.Medium
                    )
                    val rateStr = cur.savingsRate?.let { String.format(Locale.CHINA, "储蓄 %.0f%%", it * 100f) } ?: "储蓄 --"
                    Text(
                        text = rateStr,
                        fontSize = 12.sp,
                        color = primaryBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            val axisTextArgb = colors.onSurfaceVariantSummary.toArgb()
            val selectedTextArgb = colors.onSurface.toArgb()
            val gridColor = colors.dividerLine.copy(alpha = 0.55f)
            val surfaceBg = colors.surfaceContainer

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(188.dp)
                    .pointerInput(points.size) {
                        detectTapGestures { offset ->
                            val count = points.size.coerceAtLeast(1)
                            val idx = ((offset.x / size.width.coerceAtLeast(1)) * count).toInt().coerceIn(0, count - 1)
                            if (idx != selectedIdx) {
                                selectedIdx = idx
                                HapticUtils.tick(hostView, HapticUtils.Scope.CHART_SCRUB)
                            }
                        }
                    }
            ) {
                val padL = 8.dp.toPx()
                val padR = 8.dp.toPx()
                val padT = 18.dp.toPx()
                val padB = 26.dp.toPx()
                val plotW = (size.width - padL - padR).coerceAtLeast(1f)
                val plotH = (size.height - padT - padB).coerceAtLeast(1f)

                val maxBarVal = points.maxOfOrNull { max(it.income, it.expense) }?.coerceAtLeast(1.0) ?: 1.0
                val groupW = plotW / points.size.toFloat()
                val barW = (groupW * 0.24f).coerceIn(8.dp.toPx(), 16.dp.toPx())
                val barGap = 4.dp.toPx()
                val barCorner = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                // 3 条背景网格线
                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                for (step in 0..2) {
                    val y = padT + plotH * (step / 2f)
                    drawLine(gridColor, Offset(padL, y), Offset(size.width - padR, y), strokeWidth = 1f, pathEffect = dash)
                }

                // 1. 画每期的收入/支出双柱
                val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = with(density) { 10.5.sp.toPx() }
                }
                points.forEachIndexed { idx, pt ->
                    val centerX = padL + groupW * (idx + 0.5f)
                    val isSel = idx == clampedIdx
                    val alphaMul = if (isSel) 1f else 0.65f

                    val incH = ((pt.income / maxBarVal).toFloat().coerceIn(0f, 1f)) * (plotH * 0.84f)
                    val expH = ((pt.expense / maxBarVal).toFloat().coerceIn(0f, 1f)) * (plotH * 0.84f)
                    val baseY = padT + plotH

                    if (incH > 1f) {
                        drawRoundRect(
                            color = incomeRed.copy(alpha = alphaMul),
                            topLeft = Offset(centerX - barGap / 2f - barW, baseY - incH),
                            size = Size(barW, incH),
                            cornerRadius = barCorner
                        )
                    }
                    if (expH > 1f) {
                        drawRoundRect(
                            color = expenseGreen.copy(alpha = alphaMul),
                            topLeft = Offset(centerX + barGap / 2f, baseY - expH),
                            size = Size(barW, expH),
                            cornerRadius = barCorner
                        )
                    }

                    labelPaint.color = if (isSel) selectedTextArgb else axisTextArgb
                    labelPaint.isFakeBoldText = isSel
                    val tw = labelPaint.measureText(pt.label)
                    drawContext.canvas.nativeCanvas.drawText(
                        pt.label,
                        centerX - tw / 2f,
                        size.height - 4.dp.toPx(),
                        labelPaint
                    )
                }

                // 2. 叠加储蓄率折线（映射到 [-50%, 100%] -> plotH 顶部到底部）
                val ratePath = Path()
                val ratePoints = mutableListOf<Pair<Int, Offset>>()
                points.forEachIndexed { idx, pt ->
                    val r = pt.savingsRate ?: return@forEachIndexed
                    val clampedR = r.coerceIn(-0.5f, 1.0f)
                    val norm = (clampedR + 0.5f) / 1.5f
                    val px = padL + groupW * (idx + 0.5f)
                    val py = padT + plotH * (1f - norm) * 0.86f
                    val pos = Offset(px, py)
                    if (ratePoints.isEmpty()) ratePath.moveTo(px, py) else ratePath.lineTo(px, py)
                    ratePoints.add(idx to pos)
                }
                if (ratePoints.size >= 2) {
                    drawPath(
                        path = ratePath,
                        color = primaryBlue,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                ratePoints.forEach { (idx, pos) ->
                    val rOuter = if (idx == clampedIdx) 5.5.dp.toPx() else 3.8.dp.toPx()
                    drawCircle(color = primaryBlue, radius = rOuter, center = pos)
                    drawCircle(color = surfaceBg, radius = rOuter * 0.45f, center = pos)
                }
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(text = label, fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

// ============================================================================================
// 4. 消费金额分层图（小额高频 vs 大额低频 · 笔数占比 vs 金额占比）
// ============================================================================================

@Composable
fun StatsAmountTierCard(
    tiers: List<StatsAmountTierItem>,
    currencySymbol: String,
    primaryBlue: Color,
    expenseGreen: Color,
    modifier: Modifier = Modifier,
) {
    if (tiers.isEmpty() || tiers.all { it.count == 0 }) return
    val colors = MiuixTheme.colorScheme

    val topCountTier = remember(tiers) { tiers.maxByOrNull { it.countRatio } }
    val topAmountTier = remember(tiers) { tiers.maxByOrNull { it.amountRatio } }

    MiuixSubPageCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "消费金额分层",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LegendDot("笔数占比", primaryBlue)
                    LegendDot("金额占比", expenseGreen)
                }
            }

            if (topCountTier != null && topAmountTier != null) {
                val insight = if (topCountTier.label == topAmountTier.label) {
                    "${topCountTier.label} 是核心主力档位：占 ${(topCountTier.countRatio * 100).roundToInt()}% 笔数、${(topAmountTier.amountRatio * 100).roundToInt()}% 金额"
                } else {
                    "${topCountTier.label} 笔数最多（${(topCountTier.countRatio * 100).roundToInt()}%），但 ${topAmountTier.label} 花费最高（${(topAmountTier.amountRatio * 100).roundToInt()}%）"
                }
                Text(
                    text = insight,
                    fontSize = 12.sp,
                    color = colors.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.primary.copy(alpha = 0.09f))
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tiers.forEach { tier ->
                    val countPct = (tier.countRatio * 100f).roundToInt()
                    val amtPct = (tier.amountRatio * 100f).roundToInt()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tier.label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurface
                            )
                            val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                            Text(
                                text = if (isMasked) {
                                    String.format(
                                        Locale.CHINA,
                                        "%d笔 (%d%%)  ·  **** (%d%%)",
                                        tier.count, countPct, amtPct
                                    )
                                } else {
                                    String.format(
                                        Locale.CHINA,
                                        "%d笔 (%d%%)  ·  %s%.0f (%d%%)",
                                        tier.count, countPct, currencySymbol, tier.amount, amtPct
                                    )
                                },
                                fontSize = 11.5.sp,
                                color = colors.onSurfaceVariantSummary
                            )
                        }
                        // 双条对比：上条笔数占比、下条金额占比
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(colors.secondaryContainer)
                        ) {
                            if (tier.countRatio > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(tier.countRatio.coerceIn(0.02f, 1f))
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(primaryBlue.copy(alpha = 0.85f))
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(colors.secondaryContainer)
                        ) {
                            if (tier.amountRatio > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(tier.amountRatio.coerceIn(0.02f, 1f))
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(expenseGreen.copy(alpha = 0.88f))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
