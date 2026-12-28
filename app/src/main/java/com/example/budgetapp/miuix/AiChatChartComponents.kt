package com.example.budgetapp.miuix

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.R
import com.example.budgetapp.util.HapticUtils
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * AI 聊天内嵌图表数据协议模型（覆盖 5 种高频财务图表）：
 * 1. Donut（环形占比图）
 * 2. Line（趋势折线图，可选对比线 & 预算警戒虚线）
 * 3. Bar（单组/双组对比柱状图）
 * 4. Rank（横向排行条）
 * 5. Progress（预算/目标/负债进度指标卡）
 */
sealed class AiChartSpec {
    abstract val title: String
    abstract val subtitle: String
    abstract val unit: String

    data class DonutItem(
        val label: String,
        val value: Double,
        val colorHex: String? = null
    )

    data class Donut(
        override val title: String,
        override val subtitle: String,
        override val unit: String,
        val items: List<DonutItem>
    ) : AiChartSpec()

    data class Line(
        override val title: String,
        override val subtitle: String,
        override val unit: String,
        val labels: List<String>,
        val values: List<Double>,
        val seriesName: String = "",
        val compareValues: List<Double>? = null,
        val compareSeriesName: String = "",
        val referenceValue: Double? = null,
        val referenceLabel: String = ""
    ) : AiChartSpec()

    data class BarSeries(
        val name: String,
        val values: List<Double>,
        val colorHex: String? = null
    )

    data class Bar(
        override val title: String,
        override val subtitle: String,
        override val unit: String,
        val labels: List<String>,
        val series: List<BarSeries>
    ) : AiChartSpec()

    data class RankItem(
        val label: String,
        val value: Double,
        val subLabel: String = "",
        val colorHex: String? = null
    )

    data class Rank(
        override val title: String,
        override val subtitle: String,
        override val unit: String,
        val items: List<RankItem>
    ) : AiChartSpec()

    data class ProgressItem(
        val label: String,
        val current: Double,
        val target: Double,
        val hint: String = "",
        val status: String = "" // normal / warning / danger
    )

    data class Progress(
        override val title: String,
        override val subtitle: String,
        override val unit: String,
        val items: List<ProgressItem>
    ) : AiChartSpec()
}

data class ParsedAiMessage(
    val displayText: String,
    val charts: List<AiChartSpec>
)

/**
 * 容错型 AI 图表代码块解析器：
 * - 自动提取 ```chart ... ``` 或包含合法图表 type 的 ```json ... ``` 代码块；
 * - 任一 JSON 解析失败静默跳过，绝不抛出异常或破坏正常文本展示。
 */
object AiChatChartParser {
    private val FENCE_REGEX = Regex("```(?:chart|json)?\\s*\\n?([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
    private val VALID_TYPES = setOf("donut", "pie", "line", "bar", "rank", "progress")

    @JvmStatic
    fun parse(rawContent: String?): ParsedAiMessage {
        if (rawContent.isNullOrBlank()) {
            return ParsedAiMessage("", emptyList())
        }
        val charts = mutableListOf<AiChartSpec>()
        val cleaned = StringBuilder()
        var lastIndex = 0

        for (match in FENCE_REGEX.findAll(rawContent)) {
            val body = match.groupValues.getOrNull(1)?.trim().orEmpty()
            val parsedSpec = tryParseChartJson(body)
            if (parsedSpec != null) {
                cleaned.append(rawContent, lastIndex, match.range.first)
                charts.add(parsedSpec)
                lastIndex = match.range.last + 1
            }
        }
        if (charts.isEmpty()) {
            return ParsedAiMessage(rawContent, emptyList())
        }
        cleaned.append(rawContent, lastIndex, rawContent.length)
        val displayText = cleaned.toString()
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
        return ParsedAiMessage(displayText, charts)
    }

    @JvmStatic
    fun stripChartBlocks(rawContent: String?): String {
        return parse(rawContent).displayText
    }

    private fun JsonObject.optStr(key: String, fallback: String = ""): String {
        val el = get(key) ?: return fallback
        return if (el.isJsonNull) fallback else runCatching { el.asString }.getOrDefault(fallback)
    }

    private fun JsonObject.optDbl(key: String, fallback: Double = Double.NaN): Double {
        val el = get(key) ?: return fallback
        return if (el.isJsonNull) fallback else runCatching { el.asDouble }.getOrDefault(fallback)
    }

    private fun JsonObject.optArr(key: String): JsonArray? {
        val el = get(key) ?: return null
        return if (el.isJsonArray) el.asJsonArray else null
    }

    private fun tryParseChartJson(raw: String): AiChartSpec? {
        if (!raw.startsWith("{") || !raw.endsWith("}")) return null
        return runCatching {
            val parsedEl = JsonParser.parseString(raw)
            if (!parsedEl.isJsonObject) return null
            val obj = parsedEl.asJsonObject
            val type = obj.optStr("type", "").trim().lowercase(Locale.ROOT)
            if (type !in VALID_TYPES) return null

            val title = obj.optStr("title", "").trim().ifEmpty { defaultTitleFor(type) }
            val subtitle = obj.optStr("subtitle", "").trim()
            val unit = obj.optStr("unit", "¥").trim()

            when (type) {
                "donut", "pie" -> {
                    val arr = obj.optArr("items") ?: return null
                    val items = parseDonutItems(arr)
                    if (items.isEmpty()) null else AiChartSpec.Donut(title, subtitle, unit, items)
                }
                "line" -> {
                    val labels = parseStringList(obj.optArr("labels"))
                    val values = parseDoubleList(obj.optArr("values"))
                    if (labels.size < 2 || values.size < 2) return null
                    val count = min(labels.size, values.size)
                    val compareRaw = parseDoubleList(obj.optArr("compareValues"))
                    val compare = if (compareRaw.size >= 2) compareRaw.take(count) else null
                    val refVal = obj.optDbl("referenceValue", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
                    AiChartSpec.Line(
                        title = title,
                        subtitle = subtitle,
                        unit = unit,
                        labels = labels.take(count),
                        values = values.take(count),
                        seriesName = obj.optStr("seriesName", "").trim(),
                        compareValues = compare,
                        compareSeriesName = obj.optStr("compareSeriesName", "").trim(),
                        referenceValue = refVal,
                        referenceLabel = obj.optStr("referenceLabel", "").trim()
                    )
                }
                "bar" -> {
                    val labels = parseStringList(obj.optArr("labels"))
                    if (labels.isEmpty()) return null
                    val seriesList = mutableListOf<AiChartSpec.BarSeries>()
                    val seriesArr = obj.optArr("series")
                    if (seriesArr != null && seriesArr.size() > 0) {
                        for (i in 0 until min(seriesArr.size(), 3)) {
                            val el = seriesArr[i]
                            if (!el.isJsonObject) continue
                            val sObj = el.asJsonObject
                            val vals = parseDoubleList(sObj.optArr("values"))
                            if (vals.isNotEmpty()) {
                                seriesList.add(
                                    AiChartSpec.BarSeries(
                                        name = sObj.optStr("name", "").trim(),
                                        values = vals.take(labels.size),
                                        colorHex = sObj.optStr("color", "").trim().ifEmpty { null }
                                    )
                                )
                            }
                        }
                    } else {
                        val vals = parseDoubleList(obj.optArr("values"))
                        if (vals.isNotEmpty()) {
                            seriesList.add(
                                AiChartSpec.BarSeries(
                                    name = obj.optStr("seriesName", "").trim(),
                                    values = vals.take(labels.size)
                                )
                            )
                        }
                    }
                    if (seriesList.isEmpty()) null else AiChartSpec.Bar(title, subtitle, unit, labels, seriesList)
                }
                "rank" -> {
                    val arr = obj.optArr("items") ?: return null
                    val items = mutableListOf<AiChartSpec.RankItem>()
                    for (i in 0 until min(arr.size(), 8)) {
                        val el = arr[i]
                        if (!el.isJsonObject) continue
                        val it = el.asJsonObject
                        val label = it.optStr("label", "").trim()
                        val value = it.optDbl("value", Double.NaN)
                        if (label.isNotEmpty() && !value.isNaN()) {
                            items.add(
                                AiChartSpec.RankItem(
                                    label = label,
                                    value = kotlin.math.abs(value),
                                    subLabel = it.optStr("subLabel", it.optStr("note", "")).trim(),
                                    colorHex = it.optStr("color", "").trim().ifEmpty { null }
                                )
                            )
                        }
                    }
                    if (items.isEmpty()) null else AiChartSpec.Rank(title, subtitle, unit, items)
                }
                "progress" -> {
                    val arr = obj.optArr("items") ?: return null
                    val items = mutableListOf<AiChartSpec.ProgressItem>()
                    for (i in 0 until min(arr.size(), 6)) {
                        val el = arr[i]
                        if (!el.isJsonObject) continue
                        val it = el.asJsonObject
                        val label = it.optStr("label", "").trim()
                        val current = it.optDbl("current", Double.NaN)
                        val target = it.optDbl("target", Double.NaN)
                        if (label.isNotEmpty() && !current.isNaN() && !target.isNaN() && target > 0.0) {
                            items.add(
                                AiChartSpec.ProgressItem(
                                    label = label,
                                    current = max(0.0, current),
                                    target = target,
                                    hint = it.optStr("hint", "").trim(),
                                    status = it.optStr("status", "").trim().lowercase(Locale.ROOT)
                                )
                            )
                        }
                    }
                    if (items.isEmpty()) null else AiChartSpec.Progress(title, subtitle, unit, items)
                }
                else -> null
            }
        }.getOrNull()
    }

    private fun defaultTitleFor(type: String): String = when (type) {
        "donut", "pie" -> "构成占比"
        "line" -> "趋势走势"
        "bar" -> "对比统计"
        "rank" -> "消费排行"
        "progress" -> "执行进度"
        else -> "数据概览"
    }

    private fun parseDonutItems(arr: JsonArray): List<AiChartSpec.DonutItem> {
        val list = mutableListOf<AiChartSpec.DonutItem>()
        for (i in 0 until min(arr.size(), 8)) {
            val el = arr[i]
            if (!el.isJsonObject) continue
            val it = el.asJsonObject
            val label = it.optStr("label", "").trim()
            val value = it.optDbl("value", Double.NaN)
            if (label.isNotEmpty() && !value.isNaN() && value > 0.0) {
                list.add(
                    AiChartSpec.DonutItem(
                        label = label,
                        value = value,
                        colorHex = it.optStr("color", "").trim().ifEmpty { null }
                    )
                )
            }
        }
        return list
    }

    private fun parseStringList(arr: JsonArray?): List<String> {
        if (arr == null) return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until min(arr.size(), 16)) {
            val el = arr[i]
            val s = if (el.isJsonNull) "" else runCatching { el.asString }.getOrDefault("")
            list.add(s.trim())
        }
        return list
    }

    private fun parseDoubleList(arr: JsonArray?): List<Double> {
        if (arr == null) return emptyList()
        val list = mutableListOf<Double>()
        for (i in 0 until min(arr.size(), 16)) {
            val el = arr[i]
            val v = if (el.isJsonNull) Double.NaN else runCatching { el.asDouble }.getOrDefault(Double.NaN)
            list.add(if (v.isNaN()) 0.0 else v)
        }
        return list
    }
}

/**
 * 供 Java 侧 RecyclerView ViewHolder 直接调用的 Compose 图表挂载桥接器。
 */
object AiChatChartHost {
    private const val TAG_COMPOSE_VIEW = 0x4A434854

    @JvmStatic
    fun bindCharts(container: ViewGroup?, charts: List<AiChartSpec>?) {
        if (container == null) return
        if (charts.isNullOrEmpty()) {
            container.visibility = View.GONE
            return
        }
        container.visibility = View.VISIBLE
        var composeView = container.getTag(TAG_COMPOSE_VIEW) as? ComposeView
        if (composeView == null) {
            composeView = ComposeView(container.context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            container.removeAllViews()
            container.addView(composeView)
            container.setTag(TAG_COMPOSE_VIEW, composeView)
        }
        composeView.setContent {
            BudgetMiuixTheme {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    charts.forEach { spec ->
                        AiChartCard(spec = spec)
                    }
                }
            }
        }
    }
}

private val CHART_PALETTE = listOf(
    Color(0xFF3482FF),
    Color(0xFF2CC295),
    Color(0xFFFF8A34),
    Color(0xFF8B6CFF),
    Color(0xFFEF5B70),
    Color(0xFF28B5E8),
    Color(0xFFF2B830),
    Color(0xFF637694)
)

private fun parseColorOrDefault(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)
}

private fun formatChartValue(value: Double, unit: String): String {
    val nonCurrencyUnit = unit == "%" || unit == "天" || unit == "笔" || unit == "次" || unit == "个" || unit == "月"
    if (!nonCurrencyUnit && com.example.budgetapp.util.PrivacyMaskManager.isMasked) {
        return com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
    }
    val absVal = kotlin.math.abs(value)
    val sign = if (value < 0) "-" else ""
    val num = when {
        absVal >= 10000.0 -> String.format(Locale.CHINA, "%.2fw", absVal / 10000.0)
        absVal == kotlin.math.floor(absVal) -> String.format(Locale.CHINA, "%.0f", absVal)
        else -> String.format(Locale.CHINA, "%.2f", absVal)
    }
    return if (unit.isEmpty()) "$sign$num"
    else if (unit == "%" || unit == "元" || unit == "天" || unit == "笔") "$sign$num$unit"
    else "$sign$unit$num"
}

private fun resolveAppChartUnit(context: android.content.Context, rawUnit: String): String {
    val trimmed = rawUnit.trim()
    // 非货币类单位（百分比、笔数、天数等）原样保留
    if (trimmed == "%" || trimmed == "天" || trimmed == "笔" || trimmed == "次" || trimmed == "个" || trimmed == "月") {
        return trimmed
    }
    val prefs = context.getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
    val enabled = prefs.getBoolean("enable_currency", false)
    if (!enabled) return ""
    return prefs.getString("default_currency_symbol", "¥") ?: "¥"
}

@Composable
internal fun AiChartCard(spec: AiChartSpec) {
    val context = LocalContext.current
    val resolvedUnit = remember(context, spec.unit) { resolveAppChartUnit(context, spec.unit) }
    val adaptedSpec = remember(spec, resolvedUnit) {
        if (spec.unit == resolvedUnit) spec else when (spec) {
            is AiChartSpec.Donut -> spec.copy(unit = resolvedUnit)
            is AiChartSpec.Line -> spec.copy(unit = resolvedUnit)
            is AiChartSpec.Bar -> spec.copy(unit = resolvedUnit)
            is AiChartSpec.Rank -> spec.copy(unit = resolvedUnit)
            is AiChartSpec.Progress -> spec.copy(unit = resolvedUnit)
        }
    }
    MiuixSubPageCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp)
        ) {
            AiChartHeader(title = adaptedSpec.title, subtitle = adaptedSpec.subtitle)
            Spacer(modifier = Modifier.height(10.dp))
            when (adaptedSpec) {
                is AiChartSpec.Donut -> DonutChartBody(adaptedSpec)
                is AiChartSpec.Line -> LineChartBody(adaptedSpec)
                is AiChartSpec.Bar -> BarChartBody(adaptedSpec)
                is AiChartSpec.Rank -> RankChartBody(adaptedSpec)
                is AiChartSpec.Progress -> ProgressChartBody(adaptedSpec)
            }
        }
    }
}

@Composable
private fun AiChartHeader(title: String, subtitle: String) {
    val colors = MiuixTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = colors.onSurfaceVariantSummary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ============================================================================================
// 1. 环形占比图 (Donut)
// ============================================================================================
@Composable
private fun DonutChartBody(spec: AiChartSpec.Donut) {
    val colors = MiuixTheme.colorScheme
    val hostView = LocalView.current
    val total = remember(spec.items) { spec.items.sumOf { it.value }.coerceAtLeast(0.0001) }
    var selectedIdx by remember(spec) { mutableIntStateOf(-1) }
    val sliceColors = remember(spec.items) {
        spec.items.mapIndexed { idx, item ->
            parseColorOrDefault(item.colorHex, CHART_PALETTE[idx % CHART_PALETTE.size])
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(126.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .size(126.dp)
                    .pointerInput(spec.items) {
                        detectTapGestures { offset ->
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            val dx = offset.x - cx
                            val dy = offset.y - cy
                            val dist = hypot(dx, dy)
                            val outerR = min(cx, cy)
                            if (dist < outerR * 0.35f || dist > outerR) {
                                selectedIdx = -1
                                return@detectTapGestures
                            }
                            var angle = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat() + 90f
                            if (angle < 0f) angle += 360f
                            var acc = 0f
                            for (i in spec.items.indices) {
                                val sweep = (spec.items[i].value / total * 360.0).toFloat()
                                if (angle >= acc && angle <= acc + sweep) {
                                    selectedIdx = if (selectedIdx == i) -1 else i
                                    HapticUtils.tick(hostView, HapticUtils.Scope.TAB_FILTER)
                                    break
                                }
                                acc += sweep
                            }
                        }
                    }
            ) {
                val baseStroke = 18.dp.toPx()
                val pad = 12.dp.toPx()
                val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
                var startAngle = -90f
                spec.items.forEachIndexed { idx, item ->
                    val sweep = (item.value / total * 360.0).toFloat()
                    val isSel = selectedIdx == idx
                    val alpha = if (selectedIdx == -1 || isSel) 1f else 0.35f
                    drawArc(
                        color = sliceColors[idx].copy(alpha = alpha),
                        startAngle = startAngle,
                        sweepAngle = (sweep - 1.5f).coerceAtLeast(1f),
                        useCenter = false,
                        topLeft = Offset(pad, pad),
                        size = arcSize,
                        style = Stroke(
                            width = if (isSel) baseStroke + 4.dp.toPx() else baseStroke,
                            cap = StrokeCap.Butt
                        )
                    )
                    startAngle += sweep
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val active = spec.items.getOrNull(selectedIdx)
                Text(
                    text = active?.label ?: "总计",
                    fontSize = 10.5.sp,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = formatChartValue(active?.value ?: total, spec.unit),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    maxLines = 1
                )
                if (active != null) {
                    Text(
                        text = String.format(Locale.CHINA, "%.1f%%", active.value / total * 100.0),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = sliceColors[selectedIdx]
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            spec.items.forEachIndexed { idx, item ->
                val pct = item.value / total * 100.0
                val isSel = selectedIdx == idx
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isSel) sliceColors[idx].copy(alpha = 0.12f) else Color.Transparent
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            selectedIdx = if (selectedIdx == idx) -1 else idx
                            HapticUtils.tick(hostView, HapticUtils.Scope.TAB_FILTER)
                        }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(sliceColors[idx])
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = item.label,
                        fontSize = 12.sp,
                        color = colors.onSurface,
                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = String.format(Locale.CHINA, "%.0f%%", pct),
                        fontSize = 11.sp,
                        color = colors.onSurfaceVariantSummary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = formatChartValue(item.value, spec.unit),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface
                    )
                }
            }
        }
    }
}

// ============================================================================================
// 2. 趋势折线图 (Line，支持对比线与预算警戒虚线)
// ============================================================================================
@Composable
private fun LineChartBody(spec: AiChartSpec.Line) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val colors = MiuixTheme.colorScheme
    val primaryLine = Color(MiuixViewStyler.resolveColor(context, R.color.expense_green))
    val compareLine = colors.primary
    val refColor = Color(0xFFFF6B57)
    val gridColor = colors.dividerLine.copy(alpha = 0.45f)

    var selectedIdx by remember(spec) { mutableIntStateOf(spec.values.lastIndex) }

    val allVals = buildList {
        addAll(spec.values)
        spec.compareValues?.let { addAll(it) }
        spec.referenceValue?.let { add(it) }
    }
    val maxVal = (allVals.maxOrNull() ?: 1.0).coerceAtLeast(1.0) * 1.12
    val minVal = min(0.0, allVals.minOrNull() ?: 0.0)
    val span = (maxVal - minVal).coerceAtLeast(1.0)

    // 顶部选中点数值提示条
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val selLabel = spec.labels.getOrNull(selectedIdx).orEmpty()
        val selVal = spec.values.getOrNull(selectedIdx)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (selVal != null) {
                Text(
                    text = "$selLabel · ${formatChartValue(selVal, spec.unit)}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = primaryLine
                )
            }
            val cmpVal = spec.compareValues?.getOrNull(selectedIdx)
            if (cmpVal != null) {
                val cmpPrefix = spec.compareSeriesName.ifEmpty { "对比" }
                Text(
                    text = "$cmpPrefix ${formatChartValue(cmpVal, spec.unit)}",
                    fontSize = 11.5.sp,
                    color = compareLine
                )
            }
        }
        if (spec.referenceValue != null) {
            val refText = spec.referenceLabel.ifEmpty { "警戒线" }
            Text(
                text = "$refText ${formatChartValue(spec.referenceValue, spec.unit)}",
                fontSize = 10.5.sp,
                color = refColor
            )
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(136.dp)
            .pointerInput(spec.values) {
                detectTapGestures { offset ->
                    val padH = 12.dp.toPx()
                    val usableW = (size.width - padH * 2).coerceAtLeast(1f)
                    val ratio = ((offset.x - padH) / usableW).coerceIn(0f, 1f)
                    val idx = (ratio * (spec.values.size - 1)).toInt()
                        .coerceIn(0, spec.values.lastIndex)
                    if (idx != selectedIdx) {
                        selectedIdx = idx
                        HapticUtils.tick(hostView, HapticUtils.Scope.TAB_FILTER)
                    }
                }
            }
    ) {
        val padH = 12.dp.toPx()
        val padTop = 10.dp.toPx()
        val padBottom = 8.dp.toPx()
        val chartW = (size.width - padH * 2).coerceAtLeast(1f)
        val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)

        // 3 条柔和水平网格线
        for (g in 0..2) {
            val y = padTop + chartH * (g / 2f)
            drawLine(gridColor, Offset(padH, y), Offset(size.width - padH, y), strokeWidth = 0.8.dp.toPx())
        }

        fun xAt(i: Int): Float = padH + chartW * (i.toFloat() / (spec.values.size - 1).coerceAtLeast(1))
        fun yAt(v: Double): Float = padTop + chartH * (1f - ((v - minVal) / span).toFloat()).coerceIn(0f, 1f)

        // 预算警戒虚线
        spec.referenceValue?.let { rv ->
            val ry = yAt(rv)
            drawLine(
                color = refColor.copy(alpha = 0.75f),
                start = Offset(padH, ry),
                end = Offset(size.width - padH, ry),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
            )
        }

        // 对比折线（如有）
        spec.compareValues?.let { cmpVals ->
            if (cmpVals.size >= 2) {
                val cmpPath = buildSmoothPath(cmpVals.indices.map { Offset(xAt(it), yAt(cmpVals[it])) })
                drawPath(
                    path = cmpPath,
                    color = compareLine.copy(alpha = 0.72f),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        // 主折线 + 渐变填充
        val pts = spec.values.indices.map { Offset(xAt(it), yAt(spec.values[it])) }
        val linePath = buildSmoothPath(pts)
        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(pts.last().x, padTop + chartH)
            lineTo(pts.first().x, padTop + chartH)
            close()
        }
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                listOf(primaryLine.copy(alpha = 0.22f), primaryLine.copy(alpha = 0.0f)),
                startY = padTop,
                endY = padTop + chartH
            )
        )
        drawPath(
            path = linePath,
            color = primaryLine,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
        )

        // 选中点指示线与圆点
        pts.getOrNull(selectedIdx)?.let { p ->
            drawLine(
                color = primaryLine.copy(alpha = 0.32f),
                start = Offset(p.x, padTop),
                end = Offset(p.x, padTop + chartH),
                strokeWidth = 1.dp.toPx()
            )
            drawCircle(color = Color.White, radius = 5.dp.toPx(), center = p)
            drawCircle(color = primaryLine, radius = 3.2.dp.toPx(), center = p)
        }
    }

    // X 轴稀疏标签
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        val step = max(1, (spec.labels.size - 1) / 4)
        spec.labels.forEachIndexed { idx, label ->
            val show = idx == 0 || idx == spec.labels.lastIndex || idx % step == 0
            if (show) {
                Text(
                    text = label,
                    fontSize = 10.sp,
                    color = if (idx == selectedIdx) colors.onSurface else colors.onSurfaceVariantSummary,
                    fontWeight = if (idx == selectedIdx) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1
                )
            }
        }
    }
}

private fun buildSmoothPath(points: List<Offset>): Path {
    val path = Path()
    if (points.isEmpty()) return path
    path.moveTo(points.first().x, points.first().y)
    for (i in 0 until points.lastIndex) {
        val p0 = points[i]
        val p1 = points[i + 1]
        val midX = (p0.x + p1.x) * 0.5f
        path.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
    }
    return path
}

// ============================================================================================
// 3. 对比柱状图 (Bar，支持单组或双组并排对比)
// ============================================================================================
@Composable
private fun BarChartBody(spec: AiChartSpec.Bar) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val colors = MiuixTheme.colorScheme
    val defaultSeriesColors = listOf(
        colors.primary,
        Color(MiuixViewStyler.resolveColor(context, R.color.expense_green)),
        Color(0xFFFF8A34)
    )
    val seriesColors = remember(spec.series) {
        spec.series.mapIndexed { i, s ->
            parseColorOrDefault(s.colorHex, defaultSeriesColors[i % defaultSeriesColors.size])
        }
    }
    var selectedCol by remember(spec) { mutableIntStateOf(0) }
    val maxVal = remember(spec.series) {
        spec.series.flatMap { it.values }.maxOrNull()?.coerceAtLeast(1.0)?.times(1.12) ?: 1.0
    }

    // 顶部图例 + 选中列数值
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            spec.series.forEachIndexed { idx, s ->
                if (s.name.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(seriesColors[idx])
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = s.name, fontSize = 11.sp, color = colors.onSurfaceVariantSummary)
                    }
                }
            }
        }
        val selLabel = spec.labels.getOrNull(selectedCol).orEmpty()
        val selSummary = spec.series.mapIndexedNotNull { idx, s ->
            s.values.getOrNull(selectedCol)?.let { v ->
                val prefix = if (s.name.isNotEmpty() && spec.series.size > 1) "${s.name}:" else ""
                "$prefix${formatChartValue(v, spec.unit)}"
            }
        }.joinToString(" / ")
        if (selSummary.isNotEmpty()) {
            Text(
                text = "$selLabel · $selSummary",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    val gridColor = colors.dividerLine.copy(alpha = 0.45f)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(132.dp)
            .pointerInput(spec.labels) {
                detectTapGestures { offset ->
                    val colCount = spec.labels.size.coerceAtLeast(1)
                    val idx = ((offset.x / size.width.coerceAtLeast(1)) * colCount).toInt()
                        .coerceIn(0, colCount - 1)
                    if (idx != selectedCol) {
                        selectedCol = idx
                        HapticUtils.tick(hostView, HapticUtils.Scope.TAB_FILTER)
                    }
                }
            }
    ) {
        val padTop = 8.dp.toPx()
        val padBottom = 4.dp.toPx()
        val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)
        for (g in 0..2) {
            val y = padTop + chartH * (g / 2f)
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 0.8.dp.toPx())
        }

        val colCount = spec.labels.size.coerceAtLeast(1)
        val groupW = size.width / colCount
        val seriesCount = spec.series.size.coerceAtLeast(1)
        val gap = 4.dp.toPx()
        val barW = ((groupW * 0.62f - gap * (seriesCount - 1)) / seriesCount)
            .coerceIn(6.dp.toPx(), 24.dp.toPx())
        val totalBarsW = barW * seriesCount + gap * (seriesCount - 1)

        for (c in 0 until colCount) {
            val startX = c * groupW + (groupW - totalBarsW) * 0.5f
            val isSel = c == selectedCol
            for (s in 0 until seriesCount) {
                val v = spec.series[s].values.getOrNull(c) ?: 0.0
                val h = (chartH * (v / maxVal).toFloat()).coerceIn(2.dp.toPx(), chartH)
                val x = startX + s * (barW + gap)
                val y = padTop + chartH - h
                drawRoundRect(
                    color = seriesColors[s].copy(alpha = if (isSel) 1f else 0.62f),
                    topLeft = Offset(x, y),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                )
            }
        }
    }

    Row(modifier = Modifier.fillMaxWidth()) {
        spec.labels.forEachIndexed { idx, label ->
            Text(
                text = label,
                fontSize = 10.5.sp,
                color = if (idx == selectedCol) colors.onSurface else colors.onSurfaceVariantSummary,
                fontWeight = if (idx == selectedCol) FontWeight.SemiBold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// ============================================================================================
// 4. 横向排行条 (Rank)
// ============================================================================================
@Composable
private fun RankChartBody(spec: AiChartSpec.Rank) {
    val colors = MiuixTheme.colorScheme
    val maxVal = remember(spec.items) { spec.items.maxOfOrNull { it.value }?.coerceAtLeast(0.0001) ?: 1.0 }
    val trackColor = colors.dividerLine.copy(alpha = 0.30f)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        spec.items.forEachIndexed { idx, item ->
            val barColor = parseColorOrDefault(item.colorHex, CHART_PALETTE[idx % CHART_PALETTE.size])
            val fraction = (item.value / maxVal).toFloat().coerceIn(0.04f, 1f)
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(barColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${idx + 1}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = barColor
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = item.label,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (item.subLabel.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = item.subLabel,
                            fontSize = 10.5.sp,
                            color = colors.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formatChartValue(item.value, spec.unit),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(trackColor)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(barColor)
                    )
                }
            }
        }
    }
}

// ============================================================================================
// 5. 进度指标卡 (Progress，预算/目标/负债健康度)
// ============================================================================================
@Composable
private fun ProgressChartBody(spec: AiChartSpec.Progress) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val safeGreen = Color(MiuixViewStyler.resolveColor(context, R.color.expense_green))
    val warnOrange = Color(0xFFFF9500)
    val dangerRed = Color(0xFFEF5350)
    val trackColor = colors.dividerLine.copy(alpha = 0.30f)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        spec.items.forEach { item ->
            val ratio = (item.current / item.target).toFloat()
            val pct = ratio * 100f
            val barColor = when (item.status) {
                "danger" -> dangerRed
                "warning" -> warnOrange
                "normal", "safe" -> safeGreen
                else -> when {
                    ratio >= 1.0f -> dangerRed
                    ratio >= 0.8f -> warnOrange
                    else -> colors.primary
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.label,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${formatChartValue(item.current, spec.unit)} / ${formatChartValue(item.target, spec.unit)}",
                        fontSize = 11.5.sp,
                        color = colors.onSurfaceVariantSummary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = String.format(Locale.CHINA, "%.0f%%", pct),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = barColor
                    )
                }
                Spacer(modifier = Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(3.5.dp))
                        .background(trackColor)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(ratio.coerceIn(0.02f, 1f))
                            .height(7.dp)
                            .clip(RoundedCornerShape(3.5.dp))
                            .background(barColor)
                    )
                }
                if (item.hint.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = item.hint,
                        fontSize = 10.5.sp,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
