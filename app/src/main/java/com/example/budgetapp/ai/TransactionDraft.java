package com.example.budgetapp.ai;

import com.example.budgetapp.database.Transaction;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class TransactionDraft {
    public int type;
    public double amount;
    public String category;
    public String subCategory;
    public String note; // AI 解析出的备注文本
    public long date;
    public int assetId;
    public String currencySymbol;
    public double exchangeRate = 0.0; // 支付币种 -> 关联账户币种汇率（<=0 表示由后端按规则自动解析）
    public double assetAmount = 0.0;  // 折算后的账户实际变动金额（<=0 表示由后端按规则自动解析）
    public boolean excludeFromBudget;
    public String photoPath; // 截图保存路径
    public long ledgerId = 0L; // 所属账本ID（0表示按路由规则默认分配）
    public String targetObject = ""; // 负债/借出对象
    public String tags = ""; // 逗号分隔标准化场景标签（不含 '#'）
    
    // 转账相关字段
    public boolean isTransfer; // 是否为转账
    public String fromAsset; // 转出资产名称（AI识别的原始文本）
    public String toAsset; // 转入资产名称（AI识别的原始文本）
    public int fromAssetId; // 转出资产ID
    public int toAssetId; // 转入资产ID
    public double discount; // 优惠金额（如还款优惠）
    public double transferFee; // 转账手续费（可选）

    public Transaction toTransaction() {
        Transaction transaction = new Transaction();
        transaction.date = date;
        boolean transferMode = isTransfer || type == 2;
        transaction.type = transferMode ? 2 : type;
        transaction.amount = amount;
        if (transferMode) {
            transaction.category = "资产互转";
            transaction.subCategory = "";
        } else if (type == 3) {
            transaction.category = "借入";
            transaction.subCategory = "";
        } else if (type == 4) {
            transaction.category = "借出";
            transaction.subCategory = "";
        } else {
            transaction.category = category;
            transaction.subCategory = subCategory;
        }

        // 1. 格式化当前时间为 "MM-dd HH:mm " (注意末尾有一个空格)
        SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm ", Locale.getDefault());
        String timePrefix = sdf.format(new Date(date));

        // 2. 将“时间前缀”与“AI提取的备注”拼接，存入“记录标识”(note 字段)
        String parsedNote = note == null ? "" : note.trim();
        transaction.note = timePrefix + parsedNote;

        // 3. remark 字段留空
        transaction.remark = "";

        if (transferMode) {
            transaction.assetId = fromAssetId > 0 ? fromAssetId : assetId;
            transaction.targetAssetId = toAssetId;
            transaction.transferFee = Math.max(0d, transferFee);
        } else {
            transaction.assetId = assetId;
            transaction.targetAssetId = 0;
            transaction.transferFee = 0d;
        }
        transaction.currencySymbol = currencySymbol;
        if (exchangeRate > 0.000001) {
            transaction.exchangeRate = exchangeRate;
        }
        if (assetAmount > 0.000001) {
            transaction.assetAmount = assetAmount;
        }
        transaction.excludeFromBudget = excludeFromBudget;
        transaction.photoPath = photoPath == null ? "" : photoPath;
        transaction.targetObject = targetObject == null ? "" : targetObject.trim();
        transaction.tags = tags == null ? "" : tags.trim();
        if (ledgerId > 0L) {
            transaction.ledgerId = ledgerId;
        }

        return transaction;
    }
}