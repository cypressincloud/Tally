package com.example.budgetapp.util

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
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

    @Volatile
    private var cachedVibrator: Vibrator? = null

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

    private fun getVibrator(context: Context): Vibrator? {
        cachedVibrator?.let { return it }
        val appCtx = context.applicationContext
        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (appCtx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appCtx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vib != null && vib.hasVibrator()) {
            cachedVibrator = vib
            return vib
        }
        return null
    }

    private fun playEffect(view: View, effect: VibrationEffect, fallbackConstant: Int) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastVibrateElapsedMs < 25L) return
        lastVibrateElapsedMs = now
        try {
            val vib = getVibrator(view.context)
            if (vib != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val attrs = VibrationAttributes.Builder()
                        .setUsage(VibrationAttributes.USAGE_TOUCH)
                        .build()
                    vib.vibrate(effect, attrs)
                } else {
                    vib.vibrate(effect)
                }
                return
            }
        } catch (_: Throwable) {
            // Fall through to View haptic feedback
        }
        view.performHapticFeedback(fallbackConstant)
    }

    private fun supportsPrimitiveClick(vib: Vibrator?): Boolean {
        if (vib == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return try {
            vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
        } catch (_: Throwable) {
            false
        }
    }

    private fun supportsPrimitiveTick(vib: Vibrator?): Boolean {
        if (vib == null || Build.VERSION_CODES.R > Build.VERSION.SDK_INT) return false
        return try {
            vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)
        } catch (_: Throwable) {
            false
        }
    }

    /** Crisp micro-click for wheel pickers, calendar cells, date/month stepping, and filter chips. */
    @JvmStatic
    fun tick(view: View?) {
        tick(view, Scope.PICKER)
    }

    @JvmStatic
    fun tick(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        val vib = getVibrator(view.context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsPrimitiveClick(vib) -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.72f)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                VibrationEffect.createOneShot(14L, 210)
            }
            else -> null
        }
        if (effect != null) {
            playEffect(view, effect, HapticFeedbackConstants.CLOCK_TICK)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    /** Strong, crisp mechanical click for bottom nav tabs, segmented tabs, and primary/action buttons. */
    @JvmStatic
    fun tap(view: View?) {
        tap(view, Scope.BUTTON_ACTION)
    }

    @JvmStatic
    fun tap(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        val vib = getVibrator(view.context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsPrimitiveClick(vib) -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.95f)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                VibrationEffect.createOneShot(18L, 240)
            }
            else -> null
        }
        if (effect != null) {
            playEffect(view, effect, HapticFeedbackConstants.CONTEXT_CLICK)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        }
    }

    /** Switch toggle feedback (crisp mechanical snap on/off). */
    @JvmStatic
    fun toggle(view: View?, checked: Boolean) {
        toggle(view, checked, Scope.SWITCH_TOGGLE)
    }

    @JvmStatic
    fun toggle(view: View?, checked: Boolean, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        val vib = getVibrator(view.context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsPrimitiveClick(vib) -> {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, if (checked) 0.95f else 0.80f)
                if (checked && supportsPrimitiveTick(vib)) {
                    comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.70f, 26)
                }
                comp.compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(
                    if (checked) VibrationEffect.EFFECT_HEAVY_CLICK else VibrationEffect.EFFECT_CLICK
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                VibrationEffect.createOneShot(if (checked) 20L else 14L, if (checked) 245 else 210)
            }
            else -> null
        }
        if (effect != null) {
            playEffect(view, effect, HapticFeedbackConstants.CONTEXT_CLICK)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        }
    }

    /** Crisp double-click confirmation pulse for saving records, confirming dialogs, and adding items. */
    @JvmStatic
    fun confirm(view: View?) {
        confirm(view, Scope.BUTTON_ACTION)
    }

    @JvmStatic
    fun confirm(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        val vib = getVibrator(view.context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsPrimitiveClick(vib) -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.88f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 36)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                VibrationEffect.createWaveform(longArrayOf(0L, 16L, 36L, 22L), intArrayOf(0, 220, 0, 255), -1)
            }
            else -> null
        }
        if (effect != null) {
            playEffect(view, effect, HapticFeedbackConstants.CONTEXT_CLICK)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        }
    }

    /** Crisp triple-tap rejection feedback for validation errors. */
    @JvmStatic
    fun reject(view: View?) {
        reject(view, Scope.BUTTON_ACTION)
    }

    @JvmStatic
    fun reject(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        val vib = getVibrator(view.context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsPrimitiveClick(vib) -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.90f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 32)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f, 32)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                VibrationEffect.createWaveform(
                    longArrayOf(0L, 16L, 32L, 18L, 32L, 16L),
                    intArrayOf(0, 230, 0, 255, 0, 220),
                    -1
                )
            }
            else -> null
        }
        if (effect != null) {
            playEffect(view, effect, HapticFeedbackConstants.LONG_PRESS)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    /** Firm, sharp heavy click for long-press actions (AI chat shortcut, voice record, debt/lent detail). */
    @JvmStatic
    fun longPress(view: View?) {
        longPress(view, Scope.LONG_PRESS)
    }

    @JvmStatic
    fun longPress(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        val vib = getVibrator(view.context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsPrimitiveClick(vib) -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                VibrationEffect.createOneShot(24L, 255)
            }
            else -> null
        }
        if (effect != null) {
            playEffect(view, effect, HapticFeedbackConstants.LONG_PRESS)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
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
