package com.example.budgetapp.database;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.util.UUID;

/**
 * AA 账单表：
 * - totalAmount 与 sharesJson 中的分摊额均以「分」为整数单位存储，严禁浮点数。
 * - sharesJson 落盘每个人的精确分摊额 Map<memberId, Long>，防止后续增减成员破坏历史账单。
 * - 支持软删除 isDeleted + updatedAt（LWW），便于二期多端同步。
 */
@Entity(
        tableName = "split_expenses",
        indices = {
                @Index("ledgerId"),
                @Index(value = {"ledgerId", "isDeleted", "expenseDate"})
        }
)
public class SplitExpenseEntity {

    public static final String MODE_EQUAL = "EQUAL";
    public static final String MODE_EXACT = "EXACT";
    public static final String MODE_WEIGHT = "WEIGHT";

    @PrimaryKey
    @NonNull
    public String expenseId = "";

    public long ledgerId = 0L;

    /** 总金额（单位：分，严禁使用浮点数） */
    public long totalAmount = 0L;

    /** 账单标题/摘要（如：晚饭、油费、门票） */
    @NonNull
    public String title = "";

    /** 一级分类标签 */
    @NonNull
    public String category = "餐饮";

    /** 二级分类标签（匹配用户自定义二级分类，默认空字符串） */
    @androidx.room.ColumnInfo(defaultValue = "")
    @NonNull
    public String subCategory = "";

    /** 备注说明 */
    @NonNull
    public String note = "";

    /** 买单人 memberId */
    @NonNull
    public String payerId = "";

    /** 分摊模式：EQUAL / EXACT / WEIGHT */
    @NonNull
    public String splitMode = MODE_EQUAL;

    /** 每位参与人的精确分摊额 JSON：{"memberId": 10000, ...}（单位：分） */
    @NonNull
    public String sharesJson = "{}";

    /** 消费发生时间（毫秒时间戳） */
    public long expenseDate = 0L;

    /** 最后修改时间（毫秒时间戳，用于 LWW 合并） */
    public long updatedAt = 0L;

    /** 软删除标记（多端同步删除态） */
    public boolean isDeleted = false;

    public SplitExpenseEntity() {
    }

    @Ignore
    public SplitExpenseEntity(
            long ledgerId,
            long totalAmount,
            @NonNull String title,
            @NonNull String category,
            @NonNull String note,
            @NonNull String payerId,
            @NonNull String splitMode,
            @NonNull String sharesJson,
            long expenseDate
    ) {
        this.expenseId = UUID.randomUUID().toString();
        this.ledgerId = ledgerId;
        this.totalAmount = totalAmount;
        this.title = title;
        this.category = category;
        this.note = note;
        this.payerId = payerId;
        this.splitMode = splitMode;
        this.sharesJson = sharesJson;
        this.expenseDate = expenseDate;
        this.updatedAt = System.currentTimeMillis();
        this.isDeleted = false;
    }
}
