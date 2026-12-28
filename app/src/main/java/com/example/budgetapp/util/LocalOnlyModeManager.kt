package com.example.budgetapp.util

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 全局「纯本地模式」管理器：
 * - 开启后隐藏应用内所有需要联网的功能入口（AI 记账、WebDAV 云端备份、AA 多人云端同步、在线实时汇率）
 * - 同时在底层短路自动同步、汇率请求与 WebSocket 连接，确保零主动联网。
 */
object LocalOnlyModeManager {
    private const val PREFS_NAME = "app_prefs"
    private const val KEY_LOCAL_ONLY_MODE = "local_only_mode_enabled"

    @Volatile
    private var initialized = false

    var isLocalOnly by mutableStateOf(false)
        private set

    @JvmStatic
    fun ensureInit(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            isLocalOnly = sp.getBoolean(KEY_LOCAL_ONLY_MODE, false)
            initialized = true
        }
    }

    @JvmStatic
    fun isEnabled(context: Context): Boolean {
        ensureInit(context)
        return isLocalOnly
    }

    @JvmStatic
    fun setEnabled(context: Context, enabled: Boolean) {
        ensureInit(context)
        isLocalOnly = enabled
        val appCtx = context.applicationContext
        val sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val ed = sp.edit().putBoolean(KEY_LOCAL_ONLY_MODE, enabled)
        // 若此前快捷按钮设为「直接进入AI记账助手」(2)，开启纯本地模式时自动回退到「进入账单详情页」(0)
        if (enabled && sp.getInt("quick_record_mode", 0) == 2) {
            ed.putInt("quick_record_mode", 0)
        }
        ed.apply()
        com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(appCtx)
    }
}
