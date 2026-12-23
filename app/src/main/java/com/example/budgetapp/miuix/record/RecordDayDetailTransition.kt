package com.example.budgetapp.miuix.record

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import java.time.LocalDate

internal enum class DayDetailStage { CALENDAR, ENTERING, DETAIL, LEAVING }

/**
 * 同页「记账日历 ↔ 当日详情」一镜到底共享元素转场状态机。
 * 用单个弹簧时间轴 [progress] (0f..1f) 同步驱动：
 * - 月份大标题下滑与返回键淡入；
 * - 被点击日期数字从日历格子飞入月份大标题右侧并放大加粗对齐；
 * - 日历网格淡出收起；
 * - 收入/支出/结余汇总卡与当日账单列表同步上滑，汇总数值从当月平滑过渡至当日；
 * - 底部悬浮导航栏同步下沉隐藏，返回时完全镜像逆转。
 */
internal class RecordDayDetailTransition {
    var stage by mutableStateOf(DayDetailStage.CALENDAR)
    var targetDate by mutableStateOf<LocalDate?>(null)

    /** 被点击日期数字在窗口坐标系中的起始左上角与宽高（px） */
    var dayStartPosInWindow by mutableStateOf<Offset?>(null)
    var dayStartSizePx by mutableStateOf<androidx.compose.ui.geometry.Size?>(null)
    var dayStartColor by mutableStateOf(Color.Unspecified)

    /** 月份大标题（p=0 时未下滑位置）的窗口右边界与顶边，用于精确锚定飞行终点 */
    var monthTitleRightInWindow by mutableFloatStateOf(Float.NaN)
    var monthTitleBaseTopInWindow by mutableFloatStateOf(Float.NaN)

    private val timeline = Animatable(0f)

    val progress: Float
        get() = timeline.value.coerceIn(0f, 1f)

    val isActive: Boolean
        get() = stage != DayDetailStage.CALENDAR

    val isDetailSettled: Boolean
        get() = stage == DayDetailStage.DETAIL

    val isAnimating: Boolean
        get() = stage == DayDetailStage.ENTERING || stage == DayDetailStage.LEAVING

    /** 返回按钮显隐与缩放/位移统一曲线（进场待月份下移让位后浮现，退场提前上收避免与月份重叠） */
    val backButtonAlpha: Float
        get() = smoothstep(0.28f, 0.82f, progress)

    /** 日历顶栏右侧按钮（跳转日期/AA/设置）显隐曲线 */
    val calendarActionsAlpha: Float
        get() = 1f - smoothstep(0f, 0.48f, progress)

    /** 相对日期副标签（如“4天前”）透明度：柔和淡出避免生硬消失 */
    val relativeDateAlpha: Float
        get() = 1f - smoothstep(0f, 0.46f, progress)

    /** 当日详情右上角按钮（加班）显隐曲线 */
    val detailActionsAlpha: Float
        get() = smoothstep(0.30f, 0.82f, progress)

    /** 日历网格与星期栏内容透明度（随展开自然浮现，避免半程空白或末尾突现） */
    val calendarGridAlpha: Float
        get() = 1f - smoothstep(0.06f, 0.70f, progress)

    /** 标题栏自身下圆角接管进度：在日历滑至最后 22dp 时无缝接棒 22dp 圆角，消除双圆角断层 */
    val topBarCornerFraction: Float
        get() = smoothstep(0.90f, 1.0f, progress)

    /** 飞入月份后的后缀（如“日”字或跨年“/”）淡入进度 */
    val daySuffixAlpha: Float
        get() = smoothstep(0.48f, 0.92f, progress)

    /** 是否已完全落位，由顶栏静态文本接管（否则由浮层飞行文字渲染） */
    val showSettledDayText: Boolean
        get() = stage == DayDetailStage.DETAIL || dayStartPosInWindow == null

    fun startEnter(date: LocalDate) {
        targetDate = date
        stage = DayDetailStage.ENTERING
    }

    fun startExit() {
        if (stage == DayDetailStage.CALENDAR) return
        stage = DayDetailStage.LEAVING
    }

    suspend fun animateToTarget(entering: Boolean) {
        val target = if (entering) 1f else 0f
        timeline.animateTo(
            targetValue = target,
            animationSpec = spring(
                dampingRatio = if (entering) 0.90f else 0.92f,
                stiffness = if (entering) 340f else 330f
            )
        )
        stage = if (entering) DayDetailStage.DETAIL else DayDetailStage.CALENDAR
        if (!entering) {
            targetDate = null
        }
    }

    companion object {
        fun smoothstep(start: Float, end: Float, value: Float): Float {
            if (end <= start) return if (value >= end) 1f else 0f
            val t = ((value - start) / (end - start)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }
}
