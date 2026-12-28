package com.example.budgetapp.miuix.stats

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import com.example.budgetapp.miuix.CardSourceBounds
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

internal val STATS_PIE_PALETTE = listOf(
    Color(0xFF3482FF), // Miuix Blue
    Color(0xFF2DC678), // Fresh Green
    Color(0xFFFF8A34), // Warm Orange
    Color(0xFFF2555A), // Coral Red
    Color(0xFF8B6BFF), // Soft Purple
    Color(0xFF1CB8C8), // Cyan Teal
    Color(0xFFF5B82E), // Amber Gold
    Color(0xFFEC5DA7), // Rose Pink
    Color(0xFF5C7CFA), // Indigo
    Color(0xFF7B8794), // Cool Gray (merged "其他")
)

@Immutable
internal data class PieSliceModel(
    val label: String,
    val amount: Double,
    val ratio: Float,
    val color: Color,
    val mergedCategories: ArrayList<String>? = null,
)

/**
 * 原生 Compose Canvas 平滑收支趋势折线图：
 * - 支持支出（绿）、收入（红）双平滑曲线与柔和面积渐变；
 * - 支持点击/横向拖动定位任意节点查看该日/月/周几的精确收支与结余。
 */
@Composable
internal fun StatsTrendLineChart(
    maxX: Int,
    suffix: String,
    customLabels: Array<String>?,
    expenseMap: Map<Int, Double>,
    incomeMap: Map<Int, Double>,
    expenseColor: Color,
    incomeColor: Color,
    balanceColor: Color,
    currencySymbol: String,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    var selectedIdx by remember(maxX, expenseMap, incomeMap) { mutableIntStateOf(-1) }

    val animProgress = remember(maxX, expenseMap, incomeMap) { Animatable(0f) }
    LaunchedEffect(maxX, expenseMap, incomeMap) {
        animProgress.snapTo(0f)
        animProgress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
    }

    val safeMaxX = maxX.coerceAtLeast(2)
    val expenseValues = remember(safeMaxX, expenseMap) {
        FloatArray(safeMaxX) { (expenseMap[it + 1] ?: 0.0).toFloat() }
    }
    val incomeValues = remember(safeMaxX, incomeMap) {
        FloatArray(safeMaxX) { (incomeMap[it + 1] ?: 0.0).toFloat() }
    }
    val maxVal = remember(expenseValues, incomeValues) {
        var m = 0f
        for (v in expenseValues) if (v > m) m = v
        for (v in incomeValues) if (v > m) m = v
        if (m <= 0.01f) 100f else m * 1.15f
    }

    fun labelFor(oneBased: Int): String {
        if (customLabels != null && oneBased in customLabels.indices) {
            return customLabels[oneBased]
        }
        return "$oneBased$suffix"
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // 图例 / 交互浮标
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (selectedIdx in 1..safeMaxX) {
                val exp = expenseMap[selectedIdx] ?: 0.0
                val inc = incomeMap[selectedIdx] ?: 0.0
                val bal = inc - exp
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceContainerHigh.copy(alpha = 0.7f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = labelFor(selectedIdx),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                    Text(
                        text = if (isMasked) "支 ****" else String.format(Locale.CHINA, "支 %s%.2f", currencySymbol, exp),
                        fontSize = 11.5.sp,
                        color = expenseColor
                    )
                    Text(
                        text = if (isMasked) "收 ****" else String.format(Locale.CHINA, "收 %s%.2f", currencySymbol, inc),
                        fontSize = 11.5.sp,
                        color = incomeColor
                    )
                    Text(
                        text = if (isMasked) "结 ****" else String.format(Locale.CHINA, "结 %s%.2f", currencySymbol, bal),
                        fontSize = 11.5.sp,
                        color = balanceColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    LegendDot("支出", expenseColor)
                    LegendDot("收入", incomeColor)
                }
                Text(
                    text = "点击或滑动查看明细",
                    fontSize = 11.sp,
                    color = colors.onSurfaceVariantSummary
                )
            }
        }

        val gridColor = colors.dividerLine.copy(alpha = 0.45f)
        val indicatorColor = colors.onSurface.copy(alpha = 0.35f)
        val dotCenterColor = colors.surfaceContainer

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .pointerInput(safeMaxX) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val idx = (frac * (safeMaxX - 1)).roundToInt() + 1
                        selectedIdx = if (selectedIdx == idx) -1 else idx
                    }
                }
                .pointerInput(safeMaxX) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, _ ->
                            val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            selectedIdx = (frac * (safeMaxX - 1)).roundToInt() + 1
                        }
                    )
                }
        ) {
            val padTop = 10.dp.toPx()
            val padBottom = 10.dp.toPx()
            val padH = 8.dp.toPx()
            val chartW = (size.width - padH * 2f).coerceAtLeast(1f)
            val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

            // 3 条水平参考虚线
            for (i in 0..2) {
                val y = padTop + chartH * (i / 2f)
                drawLine(
                    color = gridColor,
                    start = Offset(padH, y),
                    end = Offset(padH + chartW, y),
                    strokeWidth = 1f,
                    pathEffect = if (i < 2) dashEffect else null
                )
            }

            fun xFor(i: Int): Float = padH + chartW * (i.toFloat() / (safeMaxX - 1).coerceAtLeast(1))
            fun yFor(v: Float): Float = padTop + chartH * (1f - (v / maxVal).coerceIn(0f, 1f) * animProgress.value)

            fun drawSmoothSeries(values: FloatArray, lineColor: Color) {
                val strokePath = Path()
                val fillPath = Path()
                val bottomY = padTop + chartH
                for (i in values.indices) {
                    val x = xFor(i)
                    val y = yFor(values[i])
                    if (i == 0) {
                        strokePath.moveTo(x, y)
                        fillPath.moveTo(x, bottomY)
                        fillPath.lineTo(x, y)
                    } else {
                        val prevX = xFor(i - 1)
                        val prevY = yFor(values[i - 1])
                        val midX = (prevX + x) * 0.5f
                        strokePath.cubicTo(midX, prevY, midX, y, x, y)
                        fillPath.cubicTo(midX, prevY, midX, y, x, y)
                    }
                    if (i == values.lastIndex) {
                        fillPath.lineTo(x, bottomY)
                        fillPath.close()
                    }
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(lineColor.copy(alpha = 0.20f), lineColor.copy(alpha = 0.0f)),
                        startY = padTop,
                        endY = bottomY
                    )
                )
                drawPath(
                    path = strokePath,
                    color = lineColor,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            drawSmoothSeries(incomeValues, incomeColor)
            drawSmoothSeries(expenseValues, expenseColor)

            // 选中垂线与数据圆点
            if (selectedIdx in 1..safeMaxX) {
                val i = selectedIdx - 1
                val x = xFor(i)
                drawLine(
                    color = indicatorColor,
                    start = Offset(x, padTop),
                    end = Offset(x, padTop + chartH),
                    strokeWidth = 1.2.dp.toPx(),
                    pathEffect = dashEffect
                )
                val expY = yFor(expenseValues[i])
                val incY = yFor(incomeValues[i])
                drawCircle(color = expenseColor, radius = 4.5.dp.toPx(), center = Offset(x, expY))
                drawCircle(color = dotCenterColor, radius = 2.dp.toPx(), center = Offset(x, expY))
                drawCircle(color = incomeColor, radius = 4.5.dp.toPx(), center = Offset(x, incY))
                drawCircle(color = dotCenterColor, radius = 2.dp.toPx(), center = Offset(x, incY))
            }
        }

        // X 轴稀疏刻度标签
        val tickIndices = remember(safeMaxX) {
            when {
                safeMaxX <= 7 -> (1..safeMaxX).toList()
                safeMaxX == 12 -> listOf(1, 3, 5, 7, 9, 12)
                else -> listOf(1, 7, 14, 21, safeMaxX)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            tickIndices.forEach { idx ->
                Text(
                    text = labelFor(idx),
                    fontSize = 10.5.sp,
                    color = if (selectedIdx == idx) colors.primary else colors.onSurfaceVariantSummary
                )
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
    }
}

/**
 * 原生 Compose Canvas 环形占比图 + 交互式分类明细列表：
 * - 点击扇区高亮并居中展示该分类占比，再次点击或点击下方列表行直接跳转分类账单明细。
 */
@Composable
internal fun StatsDonutPieSection(
    centerTitle: String,
    totalAmount: Double,
    slices: List<PieSliceModel>,
    currencySymbol: String,
    onSliceClick: (PieSliceModel, CardSourceBounds?) -> Unit,
    modifier: Modifier = Modifier,
    cardCoords: LayoutCoordinates? = null,
) {
    val colors = MiuixTheme.colorScheme
    val hostView = LocalView.current
    var highlightedIndex by remember(slices) { mutableIntStateOf(-1) }
    var donutCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val rowCoordsMap = remember(slices) { mutableStateMapOf<Int, LayoutCoordinates>() }

    val sweepAnim = remember(slices) { Animatable(0f) }
    LaunchedEffect(slices) {
        sweepAnim.snapTo(0f)
        sweepAnim.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
    }

    val activeSlice = slices.getOrNull(highlightedIndex)

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(196.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .size(180.dp)
                    .onGloballyPositioned { donutCoords = it }
                    .pointerInput(slices) {
                        detectTapGestures { offset ->
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val dx = offset.x - cx
                            val dy = offset.y - cy
                            val dist = hypot(dx, dy)
                            val outerR = size.width / 2f
                            val innerR = outerR * 0.48f
                            if (dist < innerR || dist > outerR) {
                                highlightedIndex = -1
                                return@detectTapGestures
                            }
                            var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                            if (angle < 0f) angle += 360f
                            var acc = 0f
                            for (i in slices.indices) {
                                val sweep = slices[i].ratio * 360f
                                if (angle >= acc && angle <= acc + sweep) {
                                    if (highlightedIndex == i) {
                                        val rowCoords = rowCoordsMap[i]
                                        val bounds = CardSourceBounds.fromLayoutCoordinates(
                                            rowCoords ?: cardCoords ?: donutCoords,
                                            if (rowCoords != null) 12f else 16f,
                                            hostView
                                        )
                                        onSliceClick(slices[i], bounds)
                                    } else {
                                        highlightedIndex = i
                                    }
                                    return@detectTapGestures
                                }
                                acc += sweep
                            }
                        }
                    }
            ) {
                val baseStroke = 26.dp.toPx()
                val activeStroke = 31.dp.toPx()
                val inset = activeStroke / 2f + 2.dp.toPx()
                val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                val topLeft = Offset(inset, inset)
                val gapDeg = if (slices.size > 1) 1.6f else 0f

                var startDeg = -90f
                slices.forEachIndexed { idx, slice ->
                    val rawSweep = slice.ratio * 360f * sweepAnim.value
                    val drawSweep = (rawSweep - gapDeg).coerceAtLeast(if (rawSweep > 0.1f) 0.8f else 0f)
                    val strokeW = if (idx == highlightedIndex) activeStroke else baseStroke
                    drawArc(
                        color = slice.color,
                        startAngle = startDeg + gapDeg / 2f,
                        sweepAngle = drawSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeW, cap = StrokeCap.Butt)
                    )
                    startDeg += rawSweep
                }
            }

            // 环形中心汇总文字
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = activeSlice?.label ?: centerTitle,
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                Text(
                    text = if (isMasked) {
                        com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                    } else {
                        String.format(
                            Locale.CHINA,
                            "%s%.2f",
                            currencySymbol,
                            activeSlice?.amount ?: totalAmount
                        )
                    },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    maxLines = 1
                )
                if (activeSlice != null) {
                    Text(
                        text = String.format(Locale.CHINA, "%.1f%%", activeSlice.ratio * 100f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = activeSlice.color
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 分类占比列表（点击从当前分类行平滑展开至消费清单）
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            slices.forEachIndexed { idx, slice ->
                val isSelected = idx == highlightedIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { rowCoordsMap[idx] = it }
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isSelected) slice.color.copy(alpha = 0.10f) else Color.Transparent
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            val bounds = CardSourceBounds.fromLayoutCoordinates(rowCoordsMap[idx], 12f, hostView)
                            onSliceClick(slice, bounds)
                        }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(slice.color)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = slice.label,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = String.format(Locale.CHINA, "%.1f%%", slice.ratio * 100f),
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariantSummary,
                        modifier = Modifier.padding(end = 10.dp)
                    )
                    val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                    Text(
                        text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                        else String.format(Locale.CHINA, "%s%.2f", currencySymbol, slice.amount),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                }
            }
        }
    }
}

/**
 * 原生 Compose Canvas 365 天消费热力图（年视图消费习惯）：
 * 单次 Canvas 绘制全量 53 周 × 7 天圆角方格，无逐格重组开销。
 */
@Composable
internal fun StatsYearHeatmap(
    year: Int,
    dailyMap: Map<LocalDate, Double>,
    maxDayAmount: Double,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val jan1 = remember(year) { LocalDate.of(year, 1, 1) }
    val dec31 = remember(year) { LocalDate.of(year, 12, 31) }
    val gridStart = remember(jan1) { jan1.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
    val totalDays = remember(gridStart, dec31) {
        (java.time.temporal.ChronoUnit.DAYS.between(gridStart, dec31).toInt() + 1).coerceAtLeast(7)
    }
    val weekCols = remember(totalDays) { (totalDays + 6) / 7 }
    val emptyCellColor = colors.onSurface.copy(alpha = 0.06f)

    val cellSizeDp = 11.dp
    val gapDp = 3.dp
    val totalWidthDp = cellSizeDp * weekCols + gapDp * (weekCols - 1).coerceAtLeast(0)
    val totalHeightDp = cellSizeDp * 7 + gapDp * 6

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            Canvas(
                modifier = Modifier
                    .width(totalWidthDp)
                    .height(totalHeightDp)
            ) {
                val cellPx = cellSizeDp.toPx()
                val gapPx = gapDp.toPx()
                val step = cellPx + gapPx
                val r = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())

                var d = gridStart
                var col = 0
                while (!d.isAfter(dec31)) {
                    val row = d.dayOfWeek.value - 1
                    val inYear = d.year == year
                    val color = if (!inYear) {
                        Color.Transparent
                    } else {
                        val amt = dailyMap[d] ?: 0.0
                        if (amt <= 0.004 || maxDayAmount <= 0.004) {
                            emptyCellColor
                        } else {
                            val ratio = (amt / maxDayAmount).toFloat().coerceIn(0f, 1f)
                            val alpha = when {
                                ratio < 0.25f -> 0.28f
                                ratio < 0.50f -> 0.52f
                                ratio < 0.75f -> 0.76f
                                else -> 1.0f
                            }
                            accentColor.copy(alpha = alpha)
                        }
                    }
                    if (color != Color.Transparent) {
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(col * step, row * step),
                            size = Size(cellPx, cellPx),
                            cornerRadius = r
                        )
                    }
                    if (row == 6) col++
                    d = d.plusDays(1)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            Text(text = "少", fontSize = 11.sp, color = colors.onSurfaceVariantSummary)
            Spacer(modifier = Modifier.width(6.dp))
            listOf(0f, 0.28f, 0.52f, 0.76f, 1.0f).forEach { a ->
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(RoundedCornerShape(2.5.dp))
                        .background(if (a == 0f) emptyCellColor else accentColor.copy(alpha = a))
                )
                Spacer(modifier = Modifier.width(3.dp))
            }
            Spacer(modifier = Modifier.width(3.dp))
            Text(text = "多", fontSize = 11.sp, color = colors.onSurfaceVariantSummary)
        }
    }
}
