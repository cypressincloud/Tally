package com.example.budgetapp.database;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;
import androidx.annotation.NonNull;

/**
 * 分类锚点向量表。
 *
 * 一级锚点：subCategory = ""，anchorText = "餐饮"
 * 二级锚点：subCategory = "外卖"，anchorText = "餐饮 外卖"
 *
 * 二级锚点必须带父级前缀：配置里「闲鱼」同时是购物的二级和收入的一级，
 * 单独编码会导致跨父级误选。
 */
@Entity(tableName = "category_anchors",
        indices = {@Index(value = {"type", "category", "subCategory"}, unique = true)})
public class CategoryAnchor {

    @PrimaryKey(autoGenerate = true)
    public int id;

    public int type;

    @NonNull
    public String category;
    /** 空串 = 一级锚点 */
    @NonNull
    public String subCategory = "";

    /** 编码时使用的原始文本，模型升级后可直接重建 */
    @NonNull
    public String anchorText;

    /** float16 × dim */
    @NonNull
    public byte[] vector;

    @NonNull
    public String modelVersion;
    public long updatedAt;

    public CategoryAnchor() {
    }

    @androidx.room.Ignore
    public CategoryAnchor(int type, String category, String subCategory, String anchorText,
                          byte[] vector, String modelVersion, long updatedAt) {
        this.type = type;
        this.category = category;
        this.subCategory = subCategory == null ? "" : subCategory;
        this.anchorText = anchorText;
        this.vector = vector;
        this.modelVersion = modelVersion;
        this.updatedAt = updatedAt;
    }
}
