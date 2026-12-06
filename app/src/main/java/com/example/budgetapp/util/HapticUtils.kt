package com.example.budgetapp.util

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Unified HyperOS-tuned haptic feedback manager.
 * Respects the global "振动" toggle stored in SharedPreferences ("app_prefs", key "haptic_enabled").
 */
object HapticUtils {
    private const val PREFS_NAME = "app_prefs"
    private const val KEY_HAPTIC_ENABLED = "haptic_enabled"

    @Volatile
    private var cachedEnabled: Boolean? = null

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

    /** Ultra-crisp micro-tick for wheel pickers, calendar cells, date/month stepping, and filter chips. */
    @JvmStatic
    fun tick(view: View?) {
        if (view == null || !isEnabled(view.context)) return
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
        if (view == null || !isEnabled(view.context)) return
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
        if (view == null || !isEnabled(view.context)) return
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
        if (view == null || !isEnabled(view.context)) return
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
        if (view == null || !isEnabled(view.context)) return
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
        if (view == null || !isEnabled(view.context)) return
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }
}
