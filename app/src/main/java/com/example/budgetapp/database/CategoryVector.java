package com.example.budgetapp.database;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;
import androidx.annotation.NonNull;

/**
 * 分类向量样本表。
 *
 * 一条记录 = 「一段核心文本」→「(一级分类, 二级分类)」的知识。
 * 注意：唯一索引必须包含 subCategory，否则
 * 「赵一鸣 → 购物/零食」与「赵一鸣 → 购物/饮料」会被误判为重复。
 */
@Entity(tableName = "category_vectors",
        indices = {
                @Index(value = {"type", "category", "subCategory"}),
                @Index(value = {"textHash", "type", "category", "subCategory"}, unique = true),
                @Index("transactionId"),
                @Index("modelVersion")
        })
public class CategoryVector {

    /** 来源：无障碍强样本（用户主动改过分类） */
    public static final int SOURCE_A11Y_STRONG = 0;
    /** 来源：无障碍弱样本（用户未修改直接保存） */
    public static final int SOURCE_A11Y_WEAK = 1;
    /** 来源：CSV 导入 */
    public static final int SOURCE_CSV = 2;
    /** 来源：本机账单导入 */
    public static final int SOURCE_LOCAL_TX = 3;
    /** 来源：应用内人工修正 */
    public static final int SOURCE_MANUAL_FIX = 4;
    /** 来源：无悬浮窗后台直存 */
    public static final int SOURCE_BACKGROUND = 5;

    @PrimaryKey(autoGenerate = true)
    public int id;

    /** 核心文本 SHA-1，用于去重 */
    @NonNull
    public String textHash;
    /** 原始文本（截断 256 字） */
    @NonNull
    public String rawText;
    /** 清洗后的核心文本（截断 64 字） */
    @NonNull
    public String coreText;

    /** 0 支出 / 1 收入 */
    public int type;

    /** 一级分类 */
    @NonNull
    public String category;
    /** 二级分类，空串表示不细分 */
    @NonNull
    public String subCategory = "";

    /** float16 × dim 的向量字节 */
    @NonNull
    public byte[] vector;

    /** 样本权重（0.5 ~ 1.2） */
    public double weight = 0.8;

    /** 被命中次数，用于频次加成 */
    public int hitCount = 0;

    /** 见 SOURCE_* 常量 */
    public int source = SOURCE_A11Y_WEAK;

    /** 关联账单 ID，0 表示无关联 */
    public int transactionId = 0;

    /** 生成该向量的模型版本，模型升级后旧向量失效 */
    @NonNull
    public String modelVersion;

    public long createdAt;
    public long lastHitAt;

    public CategoryVector() {
    }

    @androidx.room.Ignore
    public CategoryVector(String textHash, String rawText, String coreText, int type,
                          String category, String subCategory, byte[] vector,
                          double weight, int source, String modelVersion, long createdAt) {
        this.textHash = textHash;
        this.rawText = rawText;
        this.coreText = coreText;
        this.type = type;
        this.category = category;
        this.subCategory = subCategory == null ? "" : subCategory;
        this.vector = vector;
        this.weight = weight;
        this.source = source;
        this.modelVersion = modelVersion;
        this.createdAt = createdAt;
    }
}
