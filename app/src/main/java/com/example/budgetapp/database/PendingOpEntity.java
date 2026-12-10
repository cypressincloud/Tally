package com.example.budgetapp.database;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.util.UUID;

/**
 * AA 离线待上传操作队列（二期云端同步使用，一期提前建表并支持 UI 展示“待同步”状态）
 */
@Entity(
        tableName = "pending_ops",
        indices = {
                @Index("ledgerId"),
                @Index(value = {"ledgerId", "createdAt"})
        }
)
public class PendingOpEntity {

    public static final String ENTITY_MEMBER = "MEMBER";
    public static final String ENTITY_EXPENSE = "EXPENSE";

    @PrimaryKey
    @NonNull
    public String opId = "";

    public long ledgerId = 0L;

    @NonNull
    public String entityType = ENTITY_EXPENSE;

    @NonNull
    public String entityId = "";

    @NonNull
    public String encryptedPayload = "";

    public long createdAt = 0L;

    public PendingOpEntity() {
    }

    @Ignore
    public PendingOpEntity(
            long ledgerId,
            @NonNull String entityType,
            @NonNull String entityId,
            @NonNull String encryptedPayload
    ) {
        this.opId = UUID.randomUUID().toString();
        this.ledgerId = ledgerId;
        this.entityType = entityType;
        this.entityId = entityId;
        this.encryptedPayload = encryptedPayload;
        this.createdAt = System.currentTimeMillis();
    }
}
