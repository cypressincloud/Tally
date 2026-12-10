package com.example.budgetapp.database;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.util.UUID;

/**
 * 账本实体表（支持普通账本与二期 AA 多人同步账本）
 */
@Entity(
        tableName = "ledgers",
        indices = {
                @Index("syncId"),
                @Index("isDefault"),
                @Index("includeInTotal")
        }
)
public class LedgerEntity {

    public static final String TYPE_NORMAL = "NORMAL";
    public static final String TYPE_AA = "AA";
    public static final long DEFAULT_LEDGER_ID = 1L;

    @PrimaryKey(autoGenerate = true)
    public long id;

    /** 全局唯一标识（为后续 AA 云端同步预留） */
    @NonNull
    public String syncId = "";

    /** 账本标题（最长 4 字） */
    @NonNull
    public String name = "";

    /** 文字描述（选填，默认空字符串） */
    @NonNull
    public String description = "";

    /** 账本模式：NORMAL / AA */
    @NonNull
    public String type = TYPE_NORMAL;

    /** 是否为默认账本（仅普通账本可设为默认） */
    public boolean isDefault = false;

    /** 是否计入总账本汇总（AA 模式强制 false） */
    public boolean includeInTotal = true;

    /** 排序权重 */
    public int sortOrder = 0;

    /** 创建时间戳（毫秒） */
    public long createdAt = 0L;

    /** 【AA 预留】云端房间 ID */
    @Nullable
    public String roomId = null;

    /** 【AA 预留】云端房间 HMAC 鉴权令牌（X-Room-Token） */
    @Nullable
    public String roomToken = null;

    /** 【AA 预留】本地端到端加密密钥 */
    @Nullable
    public String roomSecret = null;

    /** 【AA 预留】当前设备绑定的成员 ID */
    @Nullable
    public String myMemberId = null;

    /** 【AA 预留】本地已同步的最大操作序号 */
    public long lastSyncSeq = 0L;

    /** 是否已归档隐藏（行程结束后可归档，本地数据永久保留） */
    public boolean isArchived = false;

    public LedgerEntity() {
    }

    @Ignore
    public LedgerEntity(@NonNull String name, @NonNull String description, @NonNull String type, boolean includeInTotal) {
        this.syncId = UUID.randomUUID().toString();
        this.name = name;
        this.description = description;
        this.type = TYPE_AA.equals(type) ? TYPE_AA : TYPE_NORMAL;
        this.isDefault = false;
        this.includeInTotal = TYPE_AA.equals(this.type) ? false : includeInTotal;
        this.sortOrder = 0;
        this.createdAt = System.currentTimeMillis();
        this.roomId = null;
        this.roomSecret = null;
        this.myMemberId = null;
        this.lastSyncSeq = 0L;
    }

    public boolean isAaMode() {
        return TYPE_AA.equals(type);
    }

    public boolean isNormalMode() {
        return !isAaMode();
    }
}
