package com.example.budgetapp.util

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import java.util.concurrent.ConcurrentHashMap

/**
 * Unified HyperOS-tuned haptic feedback manager with granular per-control switches.
 * Respects the global "振动" toggle ("app_prefs", "haptic_enabled") as well as per-scope flags.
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
        BUTTON_ACTION("haptic_scope_button_action", "按钮与保存操作", "点击记一笔、保存账单、确认与错误提示"),
        SWITCH_TOGGLE("haptic_scope_switch_toggle", "开关切换", "切换各项设置开关"),
        LONG_PRESS("haptic_scope_long_press", "长按快捷操作", "长按唤起 AI、语音记账或快捷菜单")
    }

    @Volatile
    private var cachedEnabled: Boolean? = null
    private val cachedScopes = ConcurrentHashMap<Scope, Boolean>()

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

    /** Ultra-crisp micro-tick for wheel pickers, calendar cells, date/month stepping, and filter chips. */
    @JvmStatic
    fun tick(view: View?) {
        tick(view, Scope.PICKER)
    }

    @JvmStatic
    fun tick(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(constant)
    }

    /** Crisp tactile tap for bottom nav tabs, segmented tabs, and primary/action buttons. */
    @JvmStatic
    fun tap(view: View?) {
        tap(view, Scope.BUTTON_ACTION)
    }

    @JvmStatic
    fun tap(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        view.performHapticFeedback(constant)
    }

    /** Switch toggle feedback (distinct on/off feel on Android 14+). */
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
        view.performHapticFeedback(constant)
    }

    /** Crisp confirmation pulse for saving records, confirming dialogs, and adding items. */
    @JvmStatic
    fun confirm(view: View?) {
        confirm(view, Scope.BUTTON_ACTION)
    }

    @JvmStatic
    fun confirm(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        view.performHapticFeedback(constant)
    }

    /** Subtle rejection feedback for validation errors. */
    @JvmStatic
    fun reject(view: View?) {
        reject(view, Scope.BUTTON_ACTION)
    }

    @JvmStatic
    fun reject(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(constant)
    }

    /** Firm pulse for long-press actions (AI chat shortcut, voice record, set default asset). */
    @JvmStatic
    fun longPress(view: View?) {
        longPress(view, Scope.LONG_PRESS)
    }

    @JvmStatic
    fun longPress(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    /** Preview pulse used in settings when turning on a specific scope. */
    @JvmStatic
    fun preview(view: View?, scope: Scope) {
        if (view == null || !isEnabled(view.context)) return
        when (scope) {
            Scope.PICKER -> tick(view, scope)
            Scope.SWITCH_TOGGLE -> toggle(view, true, scope)
            Scope.LONG_PRESS -> longPress(view, scope)
            else -> tap(view, scope)
        }
    }
}
