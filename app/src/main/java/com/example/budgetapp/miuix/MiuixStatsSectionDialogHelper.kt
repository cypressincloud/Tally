package com.example.budgetapp.miuix

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.ViewGroup
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 统计板块管理：原生 Miuix `WindowBottomSheet` 底部抽屉 + 重绘的 4 宫格 Bento 板块管理图标。
 * 在自定义壁纸模式下，抽屉容器、每一项开关卡片与底部按钮均应用实时 GPU 高斯模糊 (`miuixLiveGlass`)。
 */
object MiuixStatsSectionDialogHelper {

    private const val PREFS = "stats_section_prefs"
    private const val KEY_SECTION_ORDER = "section_order"

    private data class SectionMeta(
        val key: String,
        val title: String,
        val subtitle: String
    )

    private val sections = listOf(
        SectionMeta("show_overview", "周期环比概览", "总收支、结余、日均与上周期环比涨跌"),
        SectionMeta("show_trend", "收支趋势", "收入、支出与净收支折线趋势图"),
        SectionMeta("show_cumulative_burn", "累计支出燃烧图", "本期累计曲线对比月预算/上期节奏"),
        SectionMeta("show_expense_pie", "支出构成", "各消费分类占比环形图"),
        SectionMeta("show_income_pie", "收入构成", "各收入来源占比环形图"),
        SectionMeta("show_account_dist", "资金账户分布", "按支付账户横向堆叠展示支出占比"),
        SectionMeta("show_six_period_combo", "近 6 期收支与储蓄率", "近 6 个周期收支双柱与储蓄率折线"),
        SectionMeta("show_amount_tier", "消费金额分层", "5 档金额笔数占比与金额占比对比"),
        SectionMeta("show_top_expenses", "单笔大额 Top 5", "本周期金额最高的 5 笔支出"),
        SectionMeta("show_frequent_places", "高频去处 Top 5", "按备注商户聚合最常光顾的 5 个地方"),
        SectionMeta("show_tags", "场景标签专题", "按 #场景标签 跨分类汇总专题支出"),
        SectionMeta("show_habits", "消费习惯", "年视图 365 天热力图 / 月周时段分布"),
        SectionMeta("show_summary", "周期总结", "文字版收支、结余与加班汇总")
    )

    private val sectionByKey: Map<String, SectionMeta> = sections.associateBy { it.key }

    @JvmStatic
    fun loadSectionOrder(context: Context): List<String> {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = sp.getString(KEY_SECTION_ORDER, null).orEmpty()
        val result = ArrayList<String>(sections.size)
        if (raw.isNotBlank()) {
            raw.split(",").forEach { token ->
                val k = token.trim()
                if (k.isNotEmpty() && sectionByKey.containsKey(k) && k !in result) {
                    result.add(k)
                }
            }
        }
        // 自动补齐后续版本新增的板块，确保向后兼容不遗漏
        sections.forEach { sec ->
            if (sec.key !in result) {
                result.add(sec.key)
            }
        }
        return result
    }

    @JvmStatic
    fun saveSectionOrder(context: Context, order: List<String>) {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sp.edit().putString(KEY_SECTION_ORDER, order.joinToString(",")).apply()
    }

    /** 重绘的 HyperOS 风格 4 模块 Bento 板块管理图标（24dp，1.8dp 描边） */
    val StatsSectionsIcon: ImageVector by lazy {
        ImageVector.Builder(
            name = "StatsSectionsBento",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            val stroke = SolidColor(ComposeColor.Black)
            path(
                stroke = stroke,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 4f); lineTo(9f, 4f)
                arcTo(2f, 2f, 0f, false, true, 11f, 6f)
                lineTo(11f, 10f)
                arcTo(2f, 2f, 0f, false, true, 9f, 12f)
                lineTo(5f, 12f)
                arcTo(2f, 2f, 0f, false, true, 3f, 10f)
                lineTo(3f, 6f)
                arcTo(2f, 2f, 0f, false, true, 5f, 4f)
                close()
            }
            path(
                stroke = stroke,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15f, 4f); lineTo(19f, 4f)
                arcTo(2f, 2f, 0f, false, true, 21f, 6f)
                lineTo(21f, 8f)
                arcTo(2f, 2f, 0f, false, true, 19f, 10f)
                lineTo(15f, 10f)
                arcTo(2f, 2f, 0f, false, true, 13f, 8f)
                lineTo(13f, 6f)
                arcTo(2f, 2f, 0f, false, true, 15f, 4f)
                close()
            }
            path(
                stroke = stroke,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 14f); lineTo(9f, 14f)
                arcTo(2f, 2f, 0f, false, true, 11f, 16f)
                lineTo(11f, 18f)
                arcTo(2f, 2f, 0f, false, true, 9f, 20f)
                lineTo(5f, 20f)
                arcTo(2f, 2f, 0f, false, true, 3f, 18f)
                lineTo(3f, 16f)
                arcTo(2f, 2f, 0f, false, true, 5f, 14f)
                close()
            }
            path(
                stroke = stroke,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15f, 12f); lineTo(19f, 12f)
                arcTo(2f, 2f, 0f, false, true, 21f, 14f)
                lineTo(21f, 18f)
                arcTo(2f, 2f, 0f, false, true, 19f, 20f)
                lineTo(15f, 20f)
                arcTo(2f, 2f, 0f, false, true, 13f, 18f)
                lineTo(13f, 14f)
                arcTo(2f, 2f, 0f, false, true, 15f, 12f)
                close()
            }
        }.build()
    }

    /** 财务体检报告图标（24dp 极简报告卡片 + 折线，与 4 宫格图标同款 1.8dp 描边） */
    val FinancialReportIcon: ImageVector by lazy {
        ImageVector.Builder(
            name = "MiuixFinancialReport",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            val stroke = SolidColor(ComposeColor.Black)
            path(
                stroke = stroke,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 3.5f); lineTo(18f, 3.5f)
                arcTo(2f, 2f, 0f, false, true, 20f, 5.5f)
                lineTo(20f, 18.5f)
                arcTo(2f, 2f, 0f, false, true, 18f, 20.5f)
                lineTo(6f, 20.5f)
                arcTo(2f, 2f, 0f, false, true, 4f, 18.5f)
                lineTo(4f, 5.5f)
                arcTo(2f, 2f, 0f, false, true, 6f, 3.5f)
                close()
            }
            path(
                stroke = stroke,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8f, 9f); lineTo(16f, 9f)
                moveTo(8f, 13f); lineTo(13f, 13f)
                moveTo(8f, 16.5f); lineTo(11f, 16.5f)
            }
        }.build()
    }

    private fun findActivity(context: Context): Activity? {
        var ctx: Context? = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    @JvmStatic
    fun show(context: Context, onChanged: Runnable) {
        val activity = findActivity(context) ?: return
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        var show by mutableStateOf(false)
        var dismissing by mutableStateOf(false)
        var removed = false

        lateinit var composeView: ComposeView
        fun removeComposeHost() {
            if (removed) return
            removed = true
            composeView.disposeComposition()
            (composeView.parent as? ViewGroup)?.removeView(composeView)
        }

        fun dismissAndRemove() {
            if (dismissing) return
            dismissing = true
            show = false
            // 兜底定时器：正常由 WindowBottomSheet.onDismissFinished 在动画完整结束后移除，此处仅作异常兜底
            composeView.postDelayed({ removeComposeHost() }, 800L)
        }

        composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                BudgetMiuixTheme {
                    LaunchedEffect(Unit) { show = true }
                    StatsSectionBottomSheetContent(
                        show = show,
                        context = activity,
                        onChanged = { onChanged.run() },
                        onDismiss = { dismissAndRemove() },
                        onDismissFinished = { removeComposeHost() }
                    )
                }
            }
        }

        contentRoot.addView(
            composeView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    @Composable
    private fun StatsSectionBottomSheetContent(
        show: Boolean,
        context: Context,
        onChanged: () -> Unit,
        onDismiss: () -> Unit,
        onDismissFinished: () -> Unit
    ) {
        val sp = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
        val stateMap = remember {
            mutableStateMapOf<String, Boolean>().apply {
                sections.forEach { put(it.key, sp.getBoolean(it.key, true)) }
            }
        }
        val orderedSections = remember {
            mutableStateListOf<SectionMeta>().apply {
                loadSectionOrder(context).mapNotNull { sectionByKey[it] }.forEach { add(it) }
            }
        }
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val density = LocalDensity.current
        val spacingPx = with(density) { 8.dp.toPx() }
        val edgeThresholdPx = with(density) { 44.dp.toPx() }
        val view = LocalView.current

        val isDark = remember(context) { ThemeConfig.isMiuixEffectiveDark(context) }

        var draggingKey by remember { mutableStateOf<String?>(null) }
        var dragOffsetY by remember { mutableFloatStateOf(0f) }
        var settlingKey by remember { mutableStateOf<String?>(null) }
        val settlingOffsetY = remember { Animatable(0f) }

        fun finishDrag(key: String) {
            val residualOffset = dragOffsetY
            draggingKey = null
            dragOffsetY = 0f
            settlingKey = key
            HapticUtils.tick(view, HapticUtils.Scope.DRAG_REORDER)
            saveSectionOrder(context, orderedSections.map { it.key })
            onChanged()
            scope.launch {
                settlingOffsetY.snapTo(residualOffset)
                settlingOffsetY.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f)
                )
                if (settlingKey == key) {
                    settlingKey = null
                }
            }
        }

        WindowBottomSheet(
            show = show,
            title = "统计板块管理",
            onDismissRequest = onDismiss,
            onDismissFinished = onDismissFinished
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "按住左侧手柄上下拖动排序，右侧开关控制显示",
                    fontSize = 12.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(orderedSections, key = { it.key }) { item ->
                        val checked = stateMap[item.key] ?: true
                        val isDragging = draggingKey == item.key
                        val isSettling = settlingKey == item.key
                        val isElevated = isDragging || isSettling
                        val isOtherDragging = draggingKey != null && !isDragging
                        val liftProgress by animateFloatAsState(
                            targetValue = if (isDragging) 1f else 0f,
                            animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f),
                            label = "dragLift"
                        )
                        val scale = 1f + 0.015f * liftProgress
                        val dragElevationPx = with(density) { (10.dp * liftProgress).toPx() }
                        val itemAlpha by animateFloatAsState(
                            targetValue = if (isOtherDragging) 0.78f else 1f,
                            animationSpec = spring(dampingRatio = 0.9f, stiffness = 480f),
                            label = "dragDim"
                        )
                        val toggle = { next: Boolean ->
                            HapticUtils.tap(view, HapticUtils.Scope.SWITCH_TOGGLE)
                            stateMap[item.key] = next
                            sp.edit().putBoolean(item.key, next).apply()
                            onChanged()
                        }
                        val handleColor by animateColorAsState(
                            targetValue = if (isDragging) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.52f)
                            },
                            animationSpec = spring(dampingRatio = 0.9f, stiffness = 460f),
                            label = "handleColor"
                        )
                        val cardShape = RoundedCornerShape(16.dp)
                        val restSurfaceColor = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
                        val dragSurfaceColor = if (isDark) {
                            MiuixTheme.colorScheme.surfaceContainerHigh
                        } else {
                            ComposeColor.White
                        }
                        val animatedCardBg = lerp(restSurfaceColor, dragSurfaceColor, liftProgress)
                        val borderAlpha = (if (isDark) 0.24f else 0.12f) * liftProgress
                        val activeTranslationY = when {
                            isDragging -> dragOffsetY
                            isSettling -> settlingOffsetY.value
                            else -> 0f
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (isElevated) Modifier else Modifier.animateItem())
                                .zIndex(if (isDragging) 10f else if (isSettling) 9f else 0f)
                                .graphicsLayer {
                                    translationY = activeTranslationY
                                    scaleX = scale
                                    scaleY = scale
                                    alpha = itemAlpha
                                    shape = cardShape
                                    shadowElevation = dragElevationPx
                                    ambientShadowColor = ComposeColor.Black.copy(alpha = (if (isDark) 0.36f else 0.10f) * liftProgress)
                                    spotShadowColor = ComposeColor.Black.copy(alpha = (if (isDark) 0.45f else 0.16f) * liftProgress)
                                    clip = false
                                }
                                .then(
                                    if (liftProgress > 0.01f) {
                                        Modifier
                                            .clip(cardShape)
                                            .background(animatedCardBg)
                                            .border(
                                                width = 0.5.dp,
                                                color = MiuixTheme.colorScheme.outline.copy(alpha = borderAlpha),
                                                shape = cardShape
                                            )
                                    } else {
                                        Modifier.miuixDialogItemGlass(
                                            cornerRadius = 16.dp,
                                            fallbackBg = restSurfaceColor
                                        )
                                    }
                                )
                                .clickable(enabled = draggingKey == null && settlingKey == null) { toggle(!checked) }
                                .padding(start = 6.dp, end = 14.dp, top = 11.dp, bottom = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 左侧独立拖动手柄（消费手势，与列表滚动/抽屉下滑互不冲突）
                            Box(
                                modifier = Modifier
                                    .size(width = 34.dp, height = 40.dp)
                                    .pointerInput(item.key) {
                                        detectVerticalDragGestures(
                                            onDragStart = {
                                                settlingKey = null
                                                draggingKey = item.key
                                                dragOffsetY = 0f
                                                HapticUtils.longPress(view, HapticUtils.Scope.DRAG_REORDER)
                                            },
                                            onDragEnd = {
                                                finishDrag(item.key)
                                            },
                                            onDragCancel = {
                                                finishDrag(item.key)
                                            },
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                if (draggingKey != item.key) return@detectVerticalDragGestures
                                                dragOffsetY += dragAmount

                                                val curIdx = orderedSections.indexOfFirst { it.key == item.key }
                                                if (curIdx < 0) return@detectVerticalDragGestures
                                                val visibleItems = listState.layoutInfo.visibleItemsInfo
                                                val curInfo = visibleItems.firstOrNull { it.key == item.key } ?: return@detectVerticalDragGestures
                                                val draggedTop = curInfo.offset + dragOffsetY
                                                val draggedBottom = draggedTop + curInfo.size
                                                val draggedCenter = draggedTop + curInfo.size * 0.5f

                                                if (dragOffsetY > 0f && curIdx < orderedSections.lastIndex) {
                                                    val nextKey = orderedSections[curIdx + 1].key
                                                    val nextInfo = visibleItems.firstOrNull { it.key == nextKey }
                                                    if (nextInfo != null && draggedCenter > nextInfo.offset + nextInfo.size * 0.5f) {
                                                        val moved = orderedSections.removeAt(curIdx)
                                                        orderedSections.add(curIdx + 1, moved)
                                                        dragOffsetY -= (nextInfo.size + spacingPx)
                                                        HapticUtils.tick(view, HapticUtils.Scope.DRAG_REORDER)
                                                    }
                                                } else if (dragOffsetY < 0f && curIdx > 0) {
                                                    val prevKey = orderedSections[curIdx - 1].key
                                                    val prevInfo = visibleItems.firstOrNull { it.key == prevKey }
                                                    if (prevInfo != null && draggedCenter < prevInfo.offset + prevInfo.size * 0.5f) {
                                                        val moved = orderedSections.removeAt(curIdx)
                                                        orderedSections.add(curIdx - 1, moved)
                                                        dragOffsetY += (prevInfo.size + spacingPx)
                                                        HapticUtils.tick(view, HapticUtils.Scope.DRAG_REORDER)
                                                    }
                                                }

                                                // 拖至可视区上下边缘时温和自动滚动
                                                val vpStart = listState.layoutInfo.viewportStartOffset
                                                val vpEnd = listState.layoutInfo.viewportEndOffset
                                                if (draggedBottom > vpEnd - edgeThresholdPx && dragAmount > 0f) {
                                                    scope.launch { listState.scrollBy(dragAmount.coerceAtLeast(10f)) }
                                                } else if (draggedTop < vpStart + edgeThresholdPx && dragAmount < 0f) {
                                                    scope.launch { listState.scrollBy(dragAmount.coerceAtMost(-10f)) }
                                                }
                                            }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                DragGripIcon(color = handleColor)
                            }

                            Spacer(Modifier.width(4.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = if (item.key == "show_summary" && ThemeConfig.isHideOvertimeEnabled(context)) {
                                        "文字版收支与结余汇总"
                                    } else {
                                        item.subtitle
                                    },
                                    fontSize = 11.5.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Switch(
                                checked = checked,
                                onCheckedChange = { toggle(it) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "恢复默认",
                        onClick = {
                            HapticUtils.tap(view, HapticUtils.Scope.BUTTON_ACTION)
                            val ed = sp.edit()
                            ed.remove(KEY_SECTION_ORDER)
                            sections.forEach {
                                stateMap[it.key] = true
                                ed.putBoolean(it.key, true)
                            }
                            ed.apply()
                            orderedSections.clear()
                            orderedSections.addAll(sections)
                            onChanged()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "完成",
                        onClick = {
                            HapticUtils.tap(view, HapticUtils.Scope.BUTTON_ACTION)
                            onDismiss()
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    @Composable
    private fun DragGripIcon(color: ComposeColor) {
        Canvas(modifier = Modifier.size(width = 16.dp, height = 16.dp)) {
            val strokeW = 1.8.dp.toPx()
            val yOffsets = floatArrayOf(size.height * 0.22f, size.height * 0.50f, size.height * 0.78f)
            for (y in yOffsets) {
                drawLine(
                    color = color,
                    start = Offset(2.dp.toPx(), y),
                    end = Offset(size.width - 2.dp.toPx(), y),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
