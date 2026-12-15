package com.example.budgetapp.database;

import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * 「我的大件」耐用消费品实体：跟踪购入原价、服役天数、日均成本、预期摊销周期及退役/转卖残值。
 */
@Entity(
        tableName = "big_items",
        indices = {
                @Index("status"),
                @Index("purchaseDate"),
                @Index("linkedTransactionId")
        }
)
public class BigItem {

    public static final int STATUS_ACTIVE = 0;   // 服役中
    public static final int STATUS_RETIRED = 1;  // 已退役 / 停用
    public static final int STATUS_RESOLD = 2;   // 已转卖

    @PrimaryKey(autoGenerate = true)
    public int id;

    public String name = "";

    public String category = "";

    @ColumnInfo(defaultValue = "")
    public String subCategory = "";

    public double purchasePrice = 0.0;

    public long purchaseDate = 0L;

    /** 预期使用 / 摊销月数（0 表示不设固定期限，按自然持有天数算日均） */
    @ColumnInfo(defaultValue = "0")
    public int expectedMonths = 0;

    /** 0 = 服役中，1 = 已退役，2 = 已转卖 */
    @ColumnInfo(defaultValue = "0")
    public int status = STATUS_ACTIVE;

    /** 退役或转卖日期时间戳（毫秒；非 0 时使用天数定格到该日） */
    @ColumnInfo(defaultValue = "0")
    public long retireDate = 0L;

    /** 转卖回血金额（仅 status == STATUS_RESOLD 时抵扣净成本） */
    @ColumnInfo(defaultValue = "0.0")
    public double resalePrice = 0.0;

    /** 关联的原支出账单 ID（0 表示独立手动录入的大件） */
    @ColumnInfo(defaultValue = "0")
    public int linkedTransactionId = 0;

    public String note = "";

    public String photoPath = "";

    public BigItem() {
    }

    @Ignore
    public BigItem(String name, String category, double purchasePrice, long purchaseDate, int expectedMonths) {
        this.name = name != null ? name : "";
        this.category = category != null ? category : "";
        this.purchasePrice = purchasePrice;
        this.purchaseDate = purchaseDate;
        this.expectedMonths = Math.max(0, expectedMonths);
        this.status = STATUS_ACTIVE;
        this.retireDate = 0L;
        this.resalePrice = 0.0;
        this.linkedTransactionId = 0;
        this.note = "";
        this.photoPath = "";
    }

    /** 净投入成本（转卖时扣除回血残值，不小于 0） */
    public double getNetCost() {
        double deduct = (status == STATUS_RESOLD) ? Math.max(0.0, resalePrice) : 0.0;
        return Math.max(0.0, purchasePrice - deduct);
    }

    /** 已使用天数（至少 1 天；已退役/转卖则定格至 retireDate） */
    public long getUsedDays() {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate start = Instant.ofEpochMilli(purchaseDate > 0L ? purchaseDate : System.currentTimeMillis())
                .atZone(zone)
                .toLocalDate();
        LocalDate end = (status != STATUS_ACTIVE && retireDate > 0L)
                ? Instant.ofEpochMilli(retireDate).atZone(zone).toLocalDate()
                : LocalDate.now(zone);
        long diff = ChronoUnit.DAYS.between(start, end) + 1L;
        return Math.max(1L, diff);
    }

    /** 当前日均成本 */
    public double getDailyCost() {
        return getNetCost() / (double) getUsedDays();
    }

    /** 预期使用总天数（按每月 30 天估算；未设置预期月数返回 0） */
    public long getExpectedTotalDays() {
        return expectedMonths > 0 ? expectedMonths * 30L : 0L;
    }

    /** 预期使用进度 [0f, 1f] */
    public float getExpectedProgress() {
        long total = getExpectedTotalDays();
        if (total <= 0L) return 0f;
        return (float) Math.min(1.0, Math.max(0.0, (double) getUsedDays() / (double) total));
    }

    public boolean isActive() {
        return status == STATUS_ACTIVE;
    }
}
