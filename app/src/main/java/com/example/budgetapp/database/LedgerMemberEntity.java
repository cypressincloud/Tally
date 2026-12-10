package com.example.budgetapp.database;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.util.UUID;

/**
 * AA 账本成员表（支持离线创建与二期多人 LWW 同步）
 */
@Entity(
        tableName = "ledger_members",
        indices = {
                @Index("ledgerId"),
                @Index(value = {"ledgerId", "isDeleted"})
        }
)
public class LedgerMemberEntity {

    @PrimaryKey
    @NonNull
    public String memberId = "";

    public long ledgerId = 0L;

    @NonNull
    public String nickname = "";

    public long updatedAt = 0L;

    public boolean isDeleted = false;

    public LedgerMemberEntity() {
    }

    @Ignore
    public LedgerMemberEntity(long ledgerId, @NonNull String nickname) {
        this.memberId = UUID.randomUUID().toString();
        this.ledgerId = ledgerId;
        this.nickname = nickname;
        this.updatedAt = System.currentTimeMillis();
        this.isDeleted = false;
    }
}
