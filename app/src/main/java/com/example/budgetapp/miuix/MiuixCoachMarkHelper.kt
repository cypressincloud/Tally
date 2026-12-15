package com.example.budgetapp.miuix

import android.content.Context
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.R
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 首次完成引导进入主页后的轻量气泡引导（Coach Mark），每个核心模块仅提示一次，点击「知道了」即关闭。
 */
object MiuixCoachMarkHelper {

    private const val PREFS = ThemeConfig.PREFS_NAME
    private const val KEY_ACTIVE = "coach_mark_active_v1"
    private const val KEY_RECORD = "coach_mark_record_shown_v1"
    private const val KEY_DETAILS = "coach_mark_details_shown_v1"
    private const val KEY_STATS = "coach_mark_stats_shown_v1"
    private const val OVERLAY_TAG = "miuix_coach_mark_overlay"

    private data class CoachStep(val title: String, val message: String)

    @JvmStatic
    fun resetAll(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ACTIVE, true)
            .putBoolean(KEY_RECORD, false)
            .putBoolean(KEY_DETAILS, false)
            .putBoolean(KEY_STATS, false)
            .apply()
    }

    @JvmStatic
    fun maybeShowForTab(activity: ComponentActivity, tabId: Int) {
        val sp = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!sp.getBoolean(KEY_ACTIVE, false)) return

        val (key, steps) = when (tabId) {
            R.id.nav_record -> KEY_RECORD to listOf(
                CoachStep(
                    "日历手势小贴士",
                    "左右滑动可无缝切换月份；点击左上角「X月」可进入年视图，点击顶栏右侧日期按钮可快速跳转日期。"
                ),
                CoachStep(
                    "快捷操作提示",
                    "单击日期查看当日概览，再点一次进入当日详情；长按顶栏右上角「记一笔」按钮可直达 AI 记账助手。"
                )
            )
            R.id.nav_details -> KEY_DETAILS to listOf(
                CoachStep(
                    "明细页小贴士",
                    "左右滑动可跟手切换周/月/年（顶部控制栏保持不动）；上滑收起控制栏后，顶栏标题会自动显示当前周期。"
                )
            )
            R.id.nav_stats -> KEY_STATS to listOf(
                CoachStep(
                    "统计页小贴士",
                    "点击饼图扇区可直接查看该分类账单；点击右上角 4 宫格图标可自由开关 8 大统计板块。"
                )
            )
            else -> return
        }

        if (sp.getBoolean(key, false)) return
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        if (contentRoot.findViewWithTag<android.view.View>(OVERLAY_TAG) != null) return

        sp.edit().putBoolean(key, true).apply()
        // 若三个引导均已展示过，关闭全局 active 标记
        if (sp.getBoolean(KEY_RECORD, false) && sp.getBoolean(KEY_DETAILS, false) && sp.getBoolean(KEY_STATS, false)) {
            sp.edit().putBoolean(KEY_ACTIVE, false).apply()
        }

        var visible by mutableStateOf(false)
        var removed = false
        lateinit var composeView: ComposeView

        fun closeOverlay() {
            if (removed) return
            visible = false
            composeView.postDelayed({
                if (!removed) {
                    removed = true
                    composeView.disposeComposition()
                    (composeView.parent as? ViewGroup)?.removeView(composeView)
                }
            }, 220L)
        }

        composeView = ComposeView(activity).apply {
            tag = OVERLAY_TAG
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                val hostView = LocalView.current
                val isCustomBg = remember { ThemeConfig.isMiuixCustomBgActive(activity) }
                val isDark = remember { ThemeConfig.isMiuixEffectiveDark(activity) }
                var stepIndex by remember { mutableIntStateOf(0) }

                BudgetMiuixTheme {
                    LaunchedEffect(Unit) { visible = true }
                    val step = steps[stepIndex.coerceIn(0, steps.lastIndex)]
                    val isLastStep = stepIndex >= steps.lastIndex

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                if (isLastStep) closeOverlay() else stepIndex++
                            }
                            .navigationBarsPadding()
                            .padding(horizontal = 18.dp)
                            .padding(bottom = 96.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        AnimatedVisibility(
                            visible = visible,
                            enter = fadeIn() + slideInVertically { it / 3 },
                            exit = fadeOut() + slideOutVertically { it / 3 }
                        ) {
                            val shape = RoundedCornerShape(20.dp)
                            val cardMod = if (isCustomBg) {
                                Modifier.miuixLiveGlass(
                                    cornerRadius = 20.dp,
                                    tintAlpha = if (isDark) 172 else 204,
                                    blurRadiusDp = 24f
                                )
                            } else {
                                val bg = if (isDark) MiuixTheme.colorScheme.surfaceContainerHigh else Color.White
                                val border = MiuixTheme.colorScheme.outline.copy(alpha = 0.22f)
                                Modifier
                                    .background(bg)
                                    .border(0.8.dp, border, shape)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(shape)
                                    .then(cardMod)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {}
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = step.title,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.primary
                                    )
                                    if (steps.size > 1) {
                                        Text(
                                            text = "${stepIndex + 1}/${steps.size}",
                                            fontSize = 11.5.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = step.message,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (!isLastStep) {
                                        Text(
                                            text = "跳过",
                                            fontSize = 12.5.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                                    closeOverlay()
                                                }
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MiuixTheme.colorScheme.primary)
                                            .clickable {
                                                HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                                if (isLastStep) closeOverlay() else stepIndex++
                                            }
                                            .padding(horizontal = 14.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = if (isLastStep) "知道了" else "下一条",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MiuixTheme.colorScheme.onPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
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
}
