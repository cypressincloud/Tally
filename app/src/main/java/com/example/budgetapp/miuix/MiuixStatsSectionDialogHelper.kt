package com.example.budgetapp.miuix

import androidx.activity.ComponentDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 统计板块管理：Miuix 风格玻璃悬浮窗 + 重绘的 4 宫格 Bento 板块管理图标。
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
            // 左上高块 (3..11, 4..12)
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
            // 右上扁块 (13..21, 4..10)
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
            // 左下扁块 (3..11, 14..20)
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
            // 右下高块 (13..21, 12..20)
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

    @JvmStatic
    fun show(context: Context, onChanged: Runnable) {
        val dialog = ComponentDialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                StatsSectionFloatingDialogContent(
                    context = context,
                    onChanged = { onChanged.run() },
                    onDismiss = { dialog.dismiss() }
                )
            }
        }
        dialog.setContentView(composeView)
        dialog.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            w.setGravity(Gravity.CENTER)
            MiuixViewStyler.applyHyperOsGlassWindow(context, w)
        }
        dialog.setCanceledOnTouchOutside(true)
        dialog.show()
    }

    @Composable
    private fun StatsSectionFloatingDialogContent(
        context: Context,
        onChanged: () -> Unit,
        onDismiss: () -> Unit
    ) {
        val sp = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
        val stateMap = remember {
            mutableStateMapOf<String, Boolean>().apply {
                sections.forEach { put(it.key, sp.getBoolean(it.key, true)) }
            }
        }
        val view = LocalView.current
        val isCustomBg = ThemeConfig.isMiuixCustomBgActive(context)

        BudgetMiuixTheme {
            val isDark = MiuixViewStyler.resolvePalette(context).isDark
            val shape = RoundedCornerShape(28.dp)
            val surfaceMod = if (isCustomBg) {
                Modifier.miuixLiveGlass(
                    cornerRadius = 28.dp,
                    tintAlpha = if (isDark) 156 else 188,
                    blurRadiusDp = 28f
                )
            } else {
                val solidBg = if (isDark) MiuixTheme.colorScheme.surfaceContainer else ComposeColor(0xFFF4F4F4)
                Modifier.background(solidBg)
            }
            val dividerColor = MiuixTheme.colorScheme.dividerLine.copy(alpha = if (isCustomBg) 0.35f else 0.55f)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .then(surfaceMod)
                        .padding(horizontal = 20.dp, vertical = 20.dp)
                ) {
                    Text(
                        text = "统计板块管理",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "自由开关统计页显示的卡片模块",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )

                    Spacer(Modifier.height(12.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 2.dp)
                    ) {
                        sections.forEachIndexed { idx, item ->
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
                                    .clickable { toggle(!checked) }
                                    .padding(vertical = 11.dp),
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
                            if (idx < sections.lastIndex) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(0.6.dp)
                                        .background(dividerColor)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val btnShape = RoundedCornerShape(16.dp)
                        if (isCustomBg) {
                            val secondaryBg = MiuixTheme.colorScheme.surfaceContainerHigh.copy(
                                alpha = if (isDark) 0.48f else 0.62f
                            )
                            val secondaryBorder = MiuixTheme.colorScheme.outline.copy(
                                alpha = if (isDark) 0.30f else 0.24f
                            )
                            val primaryBg = MiuixTheme.colorScheme.primary.copy(
                                alpha = if (isDark) 0.68f else 0.80f
                            )
                            val primaryBorder = ComposeColor.White.copy(alpha = if (isDark) 0.22f else 0.35f)

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(btnShape)
                                    .background(secondaryBg)
                                    .border(0.8.dp, secondaryBorder, btnShape)
                                    .clickable {
                                        HapticUtils.tap(view, HapticUtils.Scope.BUTTON_ACTION)
                                        val ed = sp.edit()
                                        sections.forEach {
                                            stateMap[it.key] = true
                                            ed.putBoolean(it.key, true)
                                        }
                                        ed.apply()
                                        onChanged()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "恢复默认",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(btnShape)
                                    .background(primaryBg)
                                    .border(0.8.dp, primaryBorder, btnShape)
                                    .clickable {
                                        HapticUtils.tap(view, HapticUtils.Scope.BUTTON_ACTION)
                                        onDismiss()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "完成",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onPrimary
                                )
                            }
                        } else {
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
    }
}
