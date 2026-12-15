package com.example.budgetapp.miuix

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.ViewGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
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

    private data class SectionMeta(
        val key: String,
        val title: String,
        val subtitle: String
    )

    private val sections = listOf(
        SectionMeta("show_overview", "周期环比概览", "总收支、结余、日均与上周期环比涨跌"),
        SectionMeta("show_trend", "收支趋势", "收入、支出与净收支折线趋势图"),
        SectionMeta("show_expense_pie", "支出构成", "各消费分类占比环形图"),
        SectionMeta("show_income_pie", "收入构成", "各收入来源占比环形图"),
        SectionMeta("show_top_expenses", "单笔大额 Top 5", "本周期金额最高的 5 笔支出"),
        SectionMeta("show_frequent_places", "高频去处 Top 5", "按备注商户聚合最常光顾的 5 个地方"),
        SectionMeta("show_tags", "场景标签专题", "按 #场景标签 跨分类汇总专题支出"),
        SectionMeta("show_habits", "消费习惯", "年视图 365 天热力图 / 月周时段分布"),
        SectionMeta("show_summary", "周期总结", "文字版收支、结余与加班汇总")
    )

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
        val view = LocalView.current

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
                    text = "自由开关统计页显示的卡片模块",
                    fontSize = 12.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sections.forEach { item ->
                        val checked = stateMap[item.key] ?: true
                        val toggle = { next: Boolean ->
                            HapticUtils.tap(view, HapticUtils.Scope.SWITCH_TOGGLE)
                            stateMap[item.key] = next
                            sp.edit().putBoolean(item.key, next).apply()
                            onChanged()
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .miuixDialogItemGlass(
                                    cornerRadius = 14.dp,
                                    fallbackBg = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                )
                                .clickable { toggle(!checked) }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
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
                            sections.forEach {
                                stateMap[it.key] = true
                                ed.putBoolean(it.key, true)
                            }
                            ed.apply()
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
}
