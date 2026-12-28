package com.example.budgetapp.util

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import java.util.concurrent.ConcurrentHashMap

/**
 * 统一系统原生触感反馈管理器：
 * - 统一使用系统原生 performHapticFeedback（唯一且默认，遵循系统马达调校与强度）
 * - 支持总开关 ("haptic_enabled") 与 11 类按控件细分开关
 */
object HapticUtils {
    private const val PREFS_NAME = "app_prefs"
    private const val KEY_HAPTIC_ENABLED = "haptic_enabled"

    enum class Scope(
        val prefKey: String,
        val title: String,
        val summary: String
    ) {
        NAV_BAR("haptic_scope_nav_bar", "底部导航栏", "切换记账/预算/资产/明细/统计模块"),
        CALENDAR("haptic_scope_calendar", "日历与日期切换", "点击日历日期、跳转日期、切换上/下月或周期"),
        PICKER("haptic_scope_picker", "时间与滚轮选择器", "滚动年月日/时分滚轮与确认选择"),
        TAB_FILTER("haptic_scope_tab_filter", "分段标签与筛选", "切换年/月/周、收支类型及分类筛选"),
        BUTTON_ACTION("haptic_scope_button_action", "常规按钮点击", "点击记一笔、顶栏按钮与各类操作项"),
        CONFIRM_REJECT("haptic_scope_confirm_reject", "保存成功与错误提示", "账单保存成功与输入校验报错反馈"),
        CALCULATOR("haptic_scope_calculator", "金额计算器按键", "记一笔与悬浮窗点击 + − × ÷ 及得出结果"),
        CHART_SCRUB("haptic_scope_chart_scrub", "统计图表滑动刻度", "拖动燃烧图、趋势图与柱状图扫过节点"),
        DRAG_REORDER("haptic_scope_drag_reorder", "拖拽排序与落位", "统计板块管理拖动换位与松手归位"),
        SWITCH_TOGGLE("haptic_scope_switch_toggle", "开关切换", "切换各项设置开关"),
        LONG_PRESS("haptic_scope_long_press", "长按快捷操作", "长按唤起 AI、语音记账或快捷菜单")
    }

    @Volatile
    private var cachedEnabled: Boolean? = null

    private val cachedScopes = ConcurrentHashMap<Scope, Boolean>()

    @Volatile
    private var lastVibrateElapsedMs: Long = 0L

    @JvmStatic
    fun isEnabled(context: Context?): Boolean {
        if (context == null) return false
        val cached = cachedEnabled
        if (cached != null) return cached
        val value = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HAPTIC_ENABLED, true)
        cachedEnabled = value
        return value
    }

    @JvmStatic
    fun setEnabled(context: Context, enabled: Boolean) {
        cachedEnabled = enabled
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HAPTIC_ENABLED, enabled)
            .apply()
    }

    @JvmStatic
    fun isScopeFlagEnabled(context: Context?, scope: Scope): Boolean {
        if (context == null) return false
        cachedScopes[scope]?.let { return it }
        val value = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(scope.prefKey, true)
        cachedScopes[scope] = value
        return value
    }

    @JvmStatic
    fun isScopeEnabled(context: Context?, scope: Scope): Boolean {
        return isEnabled(context) && isScopeFlagEnabled(context, scope)
    }

    @JvmStatic
    fun setScopeEnabled(context: Context, scope: Scope, enabled: Boolean) {
        cachedScopes[scope] = enabled
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(scope.prefKey, enabled)
            .apply()
    }

    @JvmStatic
    fun getEnabledScopeCount(context: Context?): Int {
        if (context == null) return 0
        return Scope.values().count { isScopeFlagEnabled(context, it) }
    }

    private fun performSystemHaptic(view: View, constant: Int, bypassThrottle: Boolean = false) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!bypassThrottle && now - lastVibrateElapsedMs < 24L) return
        lastVibrateElapsedMs = now
        view.performHapticFeedback(constant)
    }

    /** 系统刻度轻点（滚轮、日历、图表滑动、计算器按键）。 */
    @JvmStatic
    fun tick(view: View?) {
        tick(view, Scope.PICKER)
    }

    @JvmStatic
    fun tick(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        performSystemHaptic(view, HapticFeedbackConstants.CLOCK_TICK)
    }

    /** 系统常规点击反馈（底部导航、分段标签、操作按钮）。 */
    @JvmStatic
    fun tap(view: View?) {
        tap(view, Scope.BUTTON_ACTION)
    }

    @JvmStatic
    fun tap(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        performSystemHaptic(view, HapticFeedbackConstants.CONTEXT_CLICK)
    }

    /** 系统开关切换反馈。 */
    @JvmStatic
    fun toggle(view: View?, checked: Boolean) {
        toggle(view, checked, Scope.SWITCH_TOGGLE)
    }

    @JvmStatic
    fun toggle(view: View?, checked: Boolean, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (checked) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        performSystemHaptic(view, constant)
    }

    /** 系统确认/保存成功反馈。 */
    @JvmStatic
    fun confirm(view: View?) {
        confirm(view, Scope.CONFIRM_REJECT)
    }

    @JvmStatic
    fun confirm(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        performSystemHaptic(view, constant)
    }

    /** 系统校验错误/拒绝反馈。 */
    @JvmStatic
    fun reject(view: View?) {
        reject(view, Scope.CONFIRM_REJECT)
    }

    @JvmStatic
    fun reject(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        performSystemHaptic(view, constant)
    }

    /** 系统长按反馈。 */
    @JvmStatic
    fun longPress(view: View?) {
        longPress(view, Scope.LONG_PRESS)
    }

    @JvmStatic
    fun longPress(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        performSystemHaptic(view, HapticFeedbackConstants.LONG_PRESS)
    }

    /** 开启单个控件场景开关时的预览反馈。 */
    @JvmStatic
    fun preview(view: View?, scope: Scope) {
        if (view == null || !isEnabled(view.context)) return
        val constant = when (scope) {
            Scope.PICKER, Scope.CHART_SCRUB, Scope.CALCULATOR -> HapticFeedbackConstants.CLOCK_TICK
            Scope.SWITCH_TOGGLE -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                HapticFeedbackConstants.TOGGLE_ON
            } else HapticFeedbackConstants.CONTEXT_CLICK
            Scope.CONFIRM_REJECT -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else HapticFeedbackConstants.CONTEXT_CLICK
            Scope.DRAG_REORDER, Scope.LONG_PRESS -> HapticFeedbackConstants.LONG_PRESS
            else -> HapticFeedbackConstants.CONTEXT_CLICK
        }
        performSystemHaptic(view, constant, bypassThrottle = true)
    }
}
