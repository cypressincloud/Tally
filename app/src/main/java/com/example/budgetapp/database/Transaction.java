package com.example.budgetapp.database;

import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

// 【优化】精简为 6 个高频核心索引（移除被组合索引前缀覆盖或低基数冗余单列索引，降低写入与备份体积开销）
@Entity(tableName = "transactions",
        indices = {
                @Index("date"),
                @Index("recurringRuleId"),
                @Index(value = {"isSettled", "date"}, name = "index_transactions_isSettled_date"),
                @Index(value = {"isSettled", "type", "date"}, name = "index_transactions_isSettled_type_date"),
                @Index(value = {"assetId", "date"}, name = "index_transactions_assetId_date"),
                @Index(value = {"ledgerId", "date"}, name = "index_transactions_ledgerId_date")
        })
public class Transaction {
    public static final int REIMBURSE_NONE = 0;
    public static final int REIMBURSE_PENDING = 1;
    public static final int REIMBURSE_DONE = 2;
    @PrimaryKey(autoGenerate = true)
    public int id;
    public long date;
    public int type; // 0支出, 1收入, 2转账
    public String category;
    public double amount;
    public String note;
    public String remark;
    public int assetId;
    public String currencySymbol;
    public String photoPath;
    // 【新增】二级分类
    public String subCategory;
    // 【新增】负债/借出对象
    public String targetObject;


    // 【新增】是否不计入预算 (默认 false，即计入预算)
    @androidx.room.ColumnInfo(defaultValue = "0")
    public boolean excludeFromBudget;

    // 【周期记账】是否已生效: true = 正式账单, false = 灰色预生成账单
    @androidx.room.ColumnInfo(defaultValue = "1")
    public boolean isSettled = true;

    // 【周期记账】关联的周期规则 ID (若为 0 则为普通手动账单)
    @androidx.room.ColumnInfo(defaultValue = "0")
    public int recurringRuleId = 0;

    // 【周期记账】计划生效时间戳 (毫秒)
    @androidx.room.ColumnInfo(defaultValue = "0")
    public long scheduledExecuteTime = 0L;

    // 【多账本】所属账本 ID（默认归属内置默认账本 id = 1）
    @androidx.room.ColumnInfo(defaultValue = "1")
    public long ledgerId = 1L;

    // 【报销与退款抵扣】状态：0=普通账单, 1=待报销, 2=已报销/已抵扣
    @androidx.room.ColumnInfo(defaultValue = "0")
    public int reimburseStatus = REIMBURSE_NONE;

    // 【报销与退款抵扣】累计已报销或已退款抵扣金额
    @androidx.room.ColumnInfo(defaultValue = "0.0")
    public double reimbursedAmount = 0.0;

    // 【报销与退款抵扣】最近一次报销/抵扣到账时间戳（毫秒）
    @androidx.room.ColumnInfo(defaultValue = "0")
    public long reimburseTime = 0L;

    // 【报销与退款抵扣】最近一次报销/退款入账的资产账户 ID（0 表示不关联资产）
    @androidx.room.ColumnInfo(defaultValue = "0")
    public int reimburseAssetId = 0;

    // 【大额按月摊销】摊销期数（0 或 1 表示不摊销；>= 2 表示从消费当月起连续均摊 N 个月）
    @androidx.room.ColumnInfo(defaultValue = "0")
    public int amortizeMonths = 0;

    // 【轻量场景标签】逗号分隔的标准化标签名（不含 '#'），如 "川西游,摄影"
    @androidx.room.ColumnInfo(defaultValue = "")
    public String tags = "";

    // 【转账】转入账户 ID（仅 type == 2 转账使用，0 表示未关联转入账户；assetId 表示转出账户）
    @androidx.room.ColumnInfo(defaultValue = "0")
    public int targetAssetId = 0;

    // 【转账】可选手续费（如提现手续费；转出账户扣 amount + transferFee，转入账户入 amount）
    @androidx.room.ColumnInfo(defaultValue = "0.0")
    public double transferFee = 0.0;

    // 【多币种换算】支付币种 -> 关联账户币种的汇率（<= 0 表示未显式指定或同币种）
    @androidx.room.ColumnInfo(defaultValue = "0.0")
    public double exchangeRate = 0.0;

    // 【多币种换算】实际折算到关联账户币种的变动金额（<= 0 表示未显式折算，按 amount 1:1 处理）
    @androidx.room.ColumnInfo(defaultValue = "0.0")
    public double assetAmount = 0.0;

    /**
     * 获取该笔账单实际作用于关联资产账户的金额（账户币种）。
     * 若未记录折算金额（历史老数据或同币种），则回退为原交易金额 amount。
     */
    public double getEffectiveAssetAmount() {
        return assetAmount > 0.000001 ? assetAmount : amount;
    }

    public boolean hasTags() {
        return tags != null && !tags.trim().isEmpty();
    }

    public boolean isAmortized() {
        return type == 0 && amortizeMonths >= 2;
    }

    /**
     * 获取净金额：支出账单扣除已报销/退款抵扣金额（不小于 0），其他类型返回原金额。
     */
    public double getEffectiveAmount() {
        if (type == 0) {
            return Math.max(0.0, amount - Math.max(0.0, reimbursedAmount));
        }
        return amount;
    }

    /**
     * 获取待报销剩余金额（仅在待报销状态下大于 0）。
     */
    public double getPendingReimburseAmount() {
        if (type == 0 && reimburseStatus == REIMBURSE_PENDING) {
            return Math.max(0.0, amount - Math.max(0.0, reimbursedAmount));
        }
        return 0.0;
    }

    /**
     * 获取当前仍可发起报销或退款抵扣的剩余金额。
     */
    public double getRemainingReimbursableAmount() {
        if (type != 0) return 0.0;
        return Math.max(0.0, amount - Math.max(0.0, reimbursedAmount));
    }

    public boolean hasReimbursement() {
        return type == 0 && reimbursedAmount > 0.004;
    }

    public Transaction() {
    }

    @Ignore
    public Transaction(long date, int type, String category, double amount) {
        this(date, type, category, amount, "", "");
    }

    @Ignore
    public Transaction(long date, int type, String category, double amount, String note) {
        this(date, type, category, amount, note, "");
    }

    @Ignore
    public Transaction(long date, int type, String category, double amount, String note, String remark) {
        this.date = date;
        this.type = type;
        this.category = category;
        this.amount = amount;
        this.note = note;
        this.remark = remark;
        this.assetId = 0;
        this.currencySymbol = "¥";
        this.subCategory = ""; // 默认为空
        this.photoPath = "";
        this.excludeFromBudget = false; // 【新增】默认为false
        this.isSettled = true; // 【周期记账】默认为已生效
        this.recurringRuleId = 0;
        this.scheduledExecuteTime = 0L;
        this.ledgerId = 1L;
    }
}