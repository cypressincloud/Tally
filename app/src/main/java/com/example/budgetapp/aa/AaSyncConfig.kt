package com.example.budgetapp.aa

import android.content.Context
import com.example.budgetapp.BuildConfig

/**
 * AA 多人同步本地私有配置（保存在独立 SharedPreferences，不硬编码任何私有域名与口令）。
 * 若本机未手动覆盖，则回退读取编译期由本地未追踪文件 aa_sync.local.properties 注入的默认域名。
 */
object AaSyncConfig {
    private const val PREFS_NAME = "aa_sync_prefs"
    private const val KEY_SERVER_URL = "server_url"
    private const val KEY_CREATE_PASSCODE = "create_room_passcode"

    @JvmStatic
    fun getServerUrl(context: Context): String {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = if (prefs.contains(KEY_SERVER_URL)) {
            prefs.getString(KEY_SERVER_URL, "") ?: ""
        } else {
            BuildConfig.DEFAULT_AA_SYNC_HOST
        }
        return normalizeBaseUrl(raw)
    }

    @JvmStatic
    fun setServerUrl(context: Context, url: String?) {
        val normalized = normalizeBaseUrl(url ?: "")
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SERVER_URL, normalized)
            .apply()
    }

    @JvmStatic
    fun getCreatePasscode(context: Context): String {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CREATE_PASSCODE, "")?.trim() ?: ""
    }

    @JvmStatic
    fun setCreatePasscode(context: Context, passcode: String?) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CREATE_PASSCODE, passcode?.trim() ?: "")
            .apply()
    }

    @JvmStatic
    fun isConfigured(context: Context): Boolean {
        return getServerUrl(context).isNotEmpty()
    }

    @JvmStatic
    fun normalizeBaseUrl(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return ""
        if (!s.startsWith("http://", ignoreCase = true) && !s.startsWith("https://", ignoreCase = true)) {
            s = "https://$s"
        }
        while (s.endsWith("/")) {
            s = s.dropLast(1)
        }
        return s
    }
}
