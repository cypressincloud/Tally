package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.LedgerEntity;

import java.util.List;

/**
 * 多账本全局状态管理中心：
 * 持久化 multiLedgerEnabled / activeLedgerId，并通过 LiveData 驱动所有页面响应式刷新。
 */
public final class LedgerManager {

    public static final String PREFS_NAME = "app_prefs";
    public static final String KEY_MULTI_LEDGER_ENABLED = "multi_ledger_enabled";
    public static final String KEY_ACTIVE_LEDGER_ID = "active_ledger_id";
    public static final String KEY_FIRST_ENABLE_HINT_SHOWN = "multi_ledger_first_hint_shown";

    /** 约定 0L 代表虚拟「总账本」视图 */
    public static final long TOTAL_LEDGER_ID = 0L;
    public static final long DEFAULT_LEDGER_ID = LedgerEntity.DEFAULT_LEDGER_ID;

    public static final int MAX_NAME_LENGTH = 4;
    public static final int MAX_DESC_LENGTH = 50;

    private static volatile boolean initialized = false;
    private static final MutableLiveData<Boolean> multiLedgerEnabledLive = new MutableLiveData<>(false);
    private static final MutableLiveData<Long> activeLedgerIdLive = new MutableLiveData<>(TOTAL_LEDGER_ID);
    private static final MutableLiveData<Long> effectiveLedgerIdLive = new MutableLiveData<>(TOTAL_LEDGER_ID);

    private LedgerManager() {
    }

    public static void ensureInitialized(@NonNull Context context) {
        if (initialized) return;
        synchronized (LedgerManager.class) {
            if (initialized) return;
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            boolean enabled = prefs.getBoolean(KEY_MULTI_LEDGER_ENABLED, false);
            long activeId = prefs.getLong(KEY_ACTIVE_LEDGER_ID, DEFAULT_LEDGER_ID);
            multiLedgerEnabledLive.postValue(enabled);
            activeLedgerIdLive.postValue(activeId);
            effectiveLedgerIdLive.postValue(enabled ? activeId : TOTAL_LEDGER_ID);
            initialized = true;
        }
    }

    public static boolean isMultiLedgerEnabled(@NonNull Context context) {
        ensureInitialized(context);
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_MULTI_LEDGER_ENABLED, false);
    }

    public static void setMultiLedgerEnabled(@NonNull Context context, boolean enabled) {
        ensureInitialized(context);
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        long activeId = prefs.getLong(KEY_ACTIVE_LEDGER_ID, DEFAULT_LEDGER_ID);
        prefs.edit().putBoolean(KEY_MULTI_LEDGER_ENABLED, enabled).apply();
        multiLedgerEnabledLive.postValue(enabled);
        // 关闭开关时自动回退为「总账本」聚合所有 includeInTotal=true 的账本数据
        effectiveLedgerIdLive.postValue(enabled ? activeId : TOTAL_LEDGER_ID);
    }

    public static boolean hasShownFirstEnableHint(@NonNull Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_FIRST_ENABLE_HINT_SHOWN, false);
    }

    public static void markFirstEnableHintShown(@NonNull Context context) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_FIRST_ENABLE_HINT_SHOWN, true)
                .apply();
    }

    /**
     * 获取用户持久化的当前账本 ID（开启多账本时生效）
     */
    public static long getActiveLedgerId(@NonNull Context context) {
        ensureInitialized(context);
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getLong(KEY_ACTIVE_LEDGER_ID, DEFAULT_LEDGER_ID);
    }

    /**
     * 获取当前视图生效的查询账本 ID：
     * - 多账本关闭：固定返回 TOTAL_LEDGER_ID (0L)，即汇总所有 includeInTotal=true 账本
     * - 多账本开启：返回 activeLedgerId（0L 表示总账本，>0 表示对应物理账本）
     */
    public static long getEffectiveLedgerId(@NonNull Context context) {
        if (!isMultiLedgerEnabled(context)) {
            return TOTAL_LEDGER_ID;
        }
        return getActiveLedgerId(context);
    }

    public static void setActiveLedgerId(@NonNull Context context, long ledgerId) {
        ensureInitialized(context);
        long normalized = ledgerId < 0L ? TOTAL_LEDGER_ID : ledgerId;
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putLong(KEY_ACTIVE_LEDGER_ID, normalized).apply();
        activeLedgerIdLive.postValue(normalized);
        boolean enabled = prefs.getBoolean(KEY_MULTI_LEDGER_ENABLED, false);
        effectiveLedgerIdLive.postValue(enabled ? normalized : TOTAL_LEDGER_ID);
    }

    /**
     * 备份恢复重写 app_prefs 后调用，重新同步内存 LiveData 状态
     */
    public static void reloadFromPreferences(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean enabled = prefs.getBoolean(KEY_MULTI_LEDGER_ENABLED, false);
        long activeId = prefs.getLong(KEY_ACTIVE_LEDGER_ID, DEFAULT_LEDGER_ID);
        if (activeId < 0L) activeId = TOTAL_LEDGER_ID;
        multiLedgerEnabledLive.postValue(enabled);
        activeLedgerIdLive.postValue(activeId);
        effectiveLedgerIdLive.postValue(enabled ? activeId : TOTAL_LEDGER_ID);
        initialized = true;
    }

    public static LiveData<Boolean> getMultiLedgerEnabledLive(@NonNull Context context) {
        ensureInitialized(context);
        return multiLedgerEnabledLive;
    }

    public static LiveData<Long> getActiveLedgerIdLive(@NonNull Context context) {
        ensureInitialized(context);
        return activeLedgerIdLive;
    }

    public static LiveData<Long> getEffectiveLedgerIdLive(@NonNull Context context) {
        ensureInitialized(context);
        return effectiveLedgerIdLive;
    }

    /**
     * 根据当前多账本开关、激活账本与账本列表计算底部导航栏「记账」Tab 动态文案
     */
    @NonNull
    public static String resolveRecordTabLabel(
            boolean multiLedgerEnabled,
            long activeLedgerId,
            @Nullable List<LedgerEntity> ledgers
    ) {
        if (!multiLedgerEnabled) {
            return "记账";
        }
        if (activeLedgerId == TOTAL_LEDGER_ID) {
            return "总账本";
        }
        if (ledgers != null) {
            for (LedgerEntity ledger : ledgers) {
                if (ledger != null && ledger.id == activeLedgerId) {
                    if (ledger.isDefault) {
                        return "记账";
                    }
                    String name = ledger.name != null ? ledger.name.trim() : "";
                    return name.isEmpty() ? "记账" : name;
                }
            }
        }
        return "记账";
    }

    /**
     * 同步获取默认账本 ID（后台线程调用），若异常则兜底返回 1L
     */
    public static long getDefaultLedgerIdSync(@NonNull Context context) {
        try {
            LedgerEntity def = AppDatabase.getDatabase(context).ledgerDao().getDefaultLedgerSync();
            if (def != null && def.id > 0) {
                return def.id;
            }
            List<LedgerEntity> all = AppDatabase.getDatabase(context).ledgerDao().getAllLedgersSync();
            if (all != null) {
                for (LedgerEntity l : all) {
                    if (l != null && l.isNormalMode()) {
                        return l.id;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return DEFAULT_LEDGER_ID;
    }

    /**
     * 解析【应用内手动记账 / 应用内 AI 记账】的默认目标账本 ID（后台线程调用）：
     * - 关闭多账本：默认账本
     * - 开启多账本且当前在总账本：默认账本
     * - 开启多账本且当前在物理账本：当前账本（若不存在则回退默认账本）
     */
    public static long resolveInAppDefaultTargetLedgerIdSync(@NonNull Context context) {
        long defaultId = getDefaultLedgerIdSync(context);
        if (!isMultiLedgerEnabled(context)) {
            return defaultId;
        }
        long activeId = getActiveLedgerId(context);
        if (activeId <= TOTAL_LEDGER_ID) {
            return defaultId;
        }
        try {
            LedgerEntity active = AppDatabase.getDatabase(context).ledgerDao().getLedgerByIdSync(activeId);
            if (active != null && active.id > 0) {
                return active.id;
            }
        } catch (Throwable ignored) {
        }
        return defaultId;
    }

    /**
     * 主线程安全版：根据已加载的 ledgers 列表计算应用内手动/AI 记账的默认预选账本 ID
     */
    public static long resolveInAppDefaultTargetLedgerId(
            @NonNull Context context,
            @Nullable List<LedgerEntity> ledgers
    ) {
        long defaultId = DEFAULT_LEDGER_ID;
        if (ledgers != null) {
            for (LedgerEntity l : ledgers) {
                if (l != null && l.isDefault) {
                    defaultId = l.id;
                    break;
                }
            }
        }
        if (!isMultiLedgerEnabled(context)) {
            return defaultId;
        }
        long activeId = getActiveLedgerId(context);
        if (activeId <= TOTAL_LEDGER_ID) {
            return defaultId;
        }
        if (ledgers != null) {
            for (LedgerEntity l : ledgers) {
                if (l != null && l.id == activeId) {
                    return activeId;
                }
            }
        }
        return defaultId;
    }

    /**
     * 根据账本 ID 查找名称（供总账本视图下的账单详情显示）
     */
    @NonNull
    public static String findLedgerName(long ledgerId, @Nullable List<LedgerEntity> ledgers) {
        if (ledgers != null) {
            for (LedgerEntity l : ledgers) {
                if (l != null && l.id == ledgerId) {
                    return l.name != null && !l.name.isEmpty() ? l.name : "日常账本";
                }
            }
        }
        return "日常账本";
    }
}
