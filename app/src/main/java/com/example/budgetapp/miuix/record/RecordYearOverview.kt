package com.example.budgetapp.miuix.record

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.database.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class YearStage { MONTH, ENTERING, YEAR, LEAVING }

internal data class YearTransitionGeometry(
    val tileCenter: Offset,
    val contentWidth: Float,
    val weekHeaderHeight: Float,
    val fallbackMonthHeight: Float,
    val zoomScale: Float,
) {
    fun monthCenter(gridHeight: Float): Offset {
        val resolvedHeight = if (gridHeight > 0f) gridHeight else fallbackMonthHeight
        return Offset(
            x = contentWidth * 0.5f,
            y = weekHeaderHeight + resolvedHeight * 0.5f
        )
    }
}

internal class RecordYearTransition(month: YearMonth, restoredYear: Int?) {
    var stage by mutableStateOf(if (restoredYear == null) YearStage.MONTH else YearStage.YEAR)
    var year by mutableIntStateOf(restoredYear ?: month.year)
    var anchorMonth by mutableIntStateOf(month.monthValue)
    var baseGridHeightPx by mutableFloatStateOf(0f)
    var stretchedGridHeightPx by mutableFloatStateOf(0f)
    private val timeline = Animatable(if (restoredYear == null) 0f else 1f)

    val motionProgress: Float
        get() = if (stage == YearStage.LEAVING) 1f - yearMotion(1f - timeline.value)
        else yearMotion(timeline.value)

    val monthAlpha get() = 1f - yearBlend(motionProgress, 0.08f, 0.65f)
    val yearAlpha get() = yearBlend(motionProgress, 0.18f, 0.82f)
    val drawerAlpha get() = 1f - yearBlend(motionProgress, 0f, 0.45f)
    val monthTitleAlpha get() = 1f - yearBlend(motionProgress, 0f, 0.42f)
    val yearTitleAlpha get() = yearBlend(motionProgress, 0.42f, 0.90f)

    fun currentGridHeight(progress: Float): Float {
        if (baseGridHeightPx <= 0f) return 0f
        if (stretchedGridHeightPx <= 0f) return baseGridHeightPx
        return baseGridHeightPx + (stretchedGridHeightPx - baseGridHeightPx) * progress
    }

    suspend fun animate(entering: Boolean) {
        // The clock is shared. Geometry and opacity derive from the same spring progress.
        timeline.animateTo(if (entering) 1f else 0f, tween(460, easing = LinearEasing))
    }
}

private fun yearBlend(progress: Float, start: Float, end: Float): Float {
    val fraction = ((progress - start) / (end - start)).coerceIn(0f, 1f)
    return fraction * fraction * (3f - 2f * fraction)
}

// Fixed-duration spring response from Miuix's NavProgrammaticEasing (response 0.8, damping 0.95).
private val yearMotionDecay = 0.95 * (2 * PI / 0.8)
private val yearMotionFrequency = (2 * PI / 0.8) * sqrt(1.0 - 0.95 * 0.95)

private fun yearMotionResponse(time: Double): Double = 1.0 - exp(-yearMotionDecay * time) *
    (cos(yearMotionFrequency * time) + yearMotionDecay / yearMotionFrequency * sin(yearMotionFrequency * time))

private val yearMotionEnd = yearMotionResponse(1.0)

private fun yearMotion(time: Float): Float = (yearMotionResponse(time.toDouble()) / yearMotionEnd).toFloat()

// Align the pivot with the visual center of the day grid inside each 4x3 month tile.
internal fun yearMonthPivot(month: Int): Offset =
    Offset(((month - 1) % 3 + 0.5f) / 3f, ((month - 1) / 3 + 0.54f) / 4f)

internal fun yearTransitionGeometry(
    contentWidth: Float,
    contentHeight: Float,
    weekHeaderHeight: Float,
    yearPaddingLeft: Float,
    yearPaddingRight: Float,
    yearPaddingTop: Float,
    yearPaddingBottom: Float,
    tileHorizontalPadding: Float,
    monthHorizontalPadding: Float,
    anchorMonth: Int,
): YearTransitionGeometry {
    val safeWidth = contentWidth.coerceAtLeast(1f)
    val gridWidth = (safeWidth - yearPaddingLeft - yearPaddingRight).coerceAtLeast(1f)
    val gridHeight = (contentHeight - yearPaddingTop - yearPaddingBottom).coerceAtLeast(1f)
    val pivot = yearMonthPivot(anchorMonth)
    val tileCenter = Offset(
        x = yearPaddingLeft + pivot.x * gridWidth,
        y = yearPaddingTop + pivot.y * gridHeight
    )
    val tileContentWidth = (gridWidth / 3f - tileHorizontalPadding).coerceAtLeast(1f)
    val monthContentWidth = (safeWidth - monthHorizontalPadding).coerceAtLeast(1f)
    val zoomScale = (monthContentWidth / tileContentWidth).coerceIn(2.6f, 3.4f)
    return YearTransitionGeometry(
        tileCenter = tileCenter,
        contentWidth = safeWidth,
        weekHeaderHeight = weekHeaderHeight,
        fallbackMonthHeight = gridHeight * 0.5f,
        zoomScale = zoomScale
    )
}

@Composable
internal fun RecordYearOverview(
    modifier: Modifier,
    contentPadding: PaddingValues,
    transition: RecordYearTransition,
    geometry: YearTransitionGeometry,
    today: LocalDate,
    dataRevision: Int,
    onMonthSelected: (YearMonth) -> Unit,
) {
    val firstYear = recordCalendarMonths.start.year
    val lastYear = recordCalendarMonths.endInclusive.year
    val pager = rememberPagerState((transition.year - firstYear).coerceIn(0, lastYear - firstYear)) {
        lastYear - firstYear + 1
    }
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val glyphCache = remember(measurer) { YearMiniGlyphCache(measurer) }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { transition.year = firstYear + it }
    }
    HorizontalPager(
        state = pager,
        userScrollEnabled = transition.stage == YearStage.YEAR,
        modifier = modifier.graphicsLayer {
            val progress = transition.motionProgress
            val expansion = 1f - progress
            val scale = 1f + (geometry.zoomScale - 1f) * expansion
            val monthCenter = geometry.monthCenter(transition.currentGridHeight(progress))
            val originX = if (size.width > 0f) geometry.tileCenter.x / size.width else 0.5f
            val originY = if (size.height > 0f) geometry.tileCenter.y / size.height else 0.5f
            transformOrigin = TransformOrigin(originX, originY)
            scaleX = scale
            scaleY = scale
            translationX = (monthCenter.x - geometry.tileCenter.x) * expansion
            translationY = (monthCenter.y - geometry.tileCenter.y) * expansion
            alpha = transition.yearAlpha
        },
    ) { position ->
        val year = firstYear + position
        val context = LocalContext.current
        val effectiveLedgerId by com.example.budgetapp.util.LedgerManager.getEffectiveLedgerIdLive(context)
            .observeAsState(com.example.budgetapp.util.LedgerManager.getEffectiveLedgerId(context))
        val cacheKey = remember(year, effectiveLedgerId) { year.toLong() * 100000L + effectiveLedgerId }
        val initialMonths = remember(cacheKey, dataRevision) { yearMonthsCache[cacheKey].orEmpty() }
        val monthsWithData by produceState(initialMonths, context, year, effectiveLedgerId, dataRevision) {
            value = withContext(Dispatchers.IO) {
                loadYearMonths(context, year, effectiveLedgerId).also { yearMonthsCache[cacheKey] = it }
            }
        }
        Column(
            Modifier.fillMaxSize().padding(contentPadding)
        ) {
            repeat(4) { row ->
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    repeat(3) { column ->
                        val month = YearMonth.of(year, row * 3 + column + 1)
                        YearMonthTile(
                            Modifier.weight(1f), month, today,
                            month.monthValue in monthsWithData,
                            transition.stage == YearStage.YEAR && !pager.isScrollInProgress &&
                                month in recordCalendarMonths,
                            glyphCache,
                            onClick = { onMonthSelected(month) }
                        )
                    }
                }
            }
        }
    }
}

private val yearMonthsCache = java.util.concurrent.ConcurrentHashMap<Long, Set<Int>>()

internal fun invalidateRecordYearMonthsCache() {
    yearMonthsCache.clear()
}

private fun loadYearMonths(context: Context, year: Int, effectiveLedgerId: Long): Set<Int> {
    val zone = ZoneId.systemDefault()
    val start = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
    val end = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    return AppDatabase.getDatabase(context.applicationContext).transactionDao()
        .getMonthsWithDataByLedgerSync(start, end, effectiveLedgerId).orEmpty().toSet()
}

private val miniWeekdays = listOf("一", "二", "三", "四", "五", "六", "日")

private class YearMiniGlyphCache(private val measurer: TextMeasurer) {
    private var cachedFontSizeKey: Int = -1
    private var weekdayLayouts: Array<TextLayoutResult>? = null
    private var dayLayouts: Array<TextLayoutResult>? = null

    private fun ensureMeasured(fontSizeSp: Float) {
        val key = (fontSizeSp * 4f).toInt().coerceAtLeast(1)
        if (key == cachedFontSizeKey && weekdayLayouts != null && dayLayouts != null) return
        val style = TextStyle(fontSize = (key / 4f).sp)
        weekdayLayouts = Array(miniWeekdays.size) { measurer.measure(miniWeekdays[it], style) }
        dayLayouts = Array(31) { measurer.measure((it + 1).toString(), style) }
        cachedFontSizeKey = key
    }

    fun weekday(index: Int, fontSizeSp: Float): TextLayoutResult {
        ensureMeasured(fontSizeSp)
        return weekdayLayouts!![index]
    }

    fun day(dayOfMonth: Int, fontSizeSp: Float): TextLayoutResult {
        ensureMeasured(fontSizeSp)
        return dayLayouts!![dayOfMonth - 1]
    }
}

@Composable
private fun YearMonthTile(
    modifier: Modifier,
    month: YearMonth,
    today: LocalDate,
    hasBills: Boolean,
    enabled: Boolean,
    glyphCache: YearMiniGlyphCache,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val daysCount = month.lengthOfMonth()
    val firstColumn = month.atDay(1).dayOfWeek.value - 1
    val todayDayOfMonth = if (today.year == month.year && today.monthValue == month.monthValue) today.dayOfMonth else -1
    Column(
        modifier.fillMaxSize()
            .semantics { contentDescription = "${month.year}年${month.monthValue}月" }
            .clickable(
                enabled = enabled,
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 5.dp, vertical = 4.dp)
    ) {
        Text(
            "${month.monthValue}月",
            modifier = Modifier.padding(bottom = 4.dp),
            color = if (hasBills) colors.primary else colors.onSurface,
            fontSize = 17.sp,
            fontWeight = FontWeight.Normal
        )
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val cellWidth = size.width / 7
            val cellHeight = minOf(size.height / 7, 15.dp.toPx())
            val fontSizeSp = minOf(10f, (cellHeight * 0.72f).toSp().value)
            val boxSize = minOf(cellWidth, cellHeight) * 0.90f
            val cornerRadius = CornerRadius(boxSize * 0.28f)
            fun drawGlyph(result: TextLayoutResult, index: Int, row: Int, color: Color) {
                val x = (index + 0.5f) * cellWidth
                val y = (row + 0.5f) * cellHeight
                drawText(result, color, topLeft = Offset(x - result.size.width / 2f, y - result.size.height / 2f))
            }
            for (index in miniWeekdays.indices) {
                drawGlyph(glyphCache.weekday(index, fontSizeSp), index, 0, colors.onSurfaceVariantSummary)
            }
            for (day in 1..daysCount) {
                val cell = firstColumn + day - 1
                val column = cell % 7
                val row = cell / 7 + 1
                val isToday = day == todayDayOfMonth
                if (isToday) {
                    val topLeft = Offset(
                        (column + 0.5f) * cellWidth - boxSize / 2f,
                        (row + 0.5f) * cellHeight - boxSize / 2f
                    )
                    drawRoundRect(
                        color = colors.primary,
                        topLeft = topLeft,
                        size = Size(boxSize, boxSize),
                        cornerRadius = cornerRadius
                    )
                }
                val color = when {
                    isToday -> colors.onPrimary
                    column >= 5 -> colors.primary
                    else -> colors.onSurface
                }
                drawGlyph(glyphCache.day(day, fontSizeSp), column, row, color)
            }
        }
    }
}
