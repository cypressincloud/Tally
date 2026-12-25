package com.example.budgetapp;

import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.BigItem;
import com.example.budgetapp.database.Goal;
import com.example.budgetapp.database.LedgerEntity;
import com.example.budgetapp.database.LedgerMemberEntity;
import com.example.budgetapp.database.SplitExpenseEntity;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.database.RenewalItem;
import com.example.budgetapp.database.RecurringRule;

import java.util.List;
import java.util.Map;
import java.util.Set;

public class BackupData {
    public int version = 9; // v9: 完整全量备份（含全部 SharedPreferences、隐私配置、AI 聊天记录、本机向量样本与媒体文件）
    public long createTime;

    public List<LedgerEntity> ledgers; // 【新增】多账本列表（老版本备份为 null）
    public List<LedgerMemberEntity> aaMembers; // 【新增】AA 账本成员列表
    public List<SplitExpenseEntity> aaExpenses; // 【新增】AA 分摊账单列表
    public List<AssetAccount> assets;
    public List<String> expenseCategories;
    public List<String> incomeCategories;
    public Map<String, List<String>> subCategoryMap;
    public List<Goal> goals;
    public List<BigItem> bigItems; // 【新增】我的大件列表
    public List<RecurringRule> recurringRules; // 【新增】周期记账规则

    public AssistantConfigData assistantConfig;
    public List<String> autoAssetRules;
    public List<RenewalItem> renewalList;

    // 【修复】记录数据类型，防止导入后 SharedPreferences 抛出 ClassCastException（保留旧字段兼容老版本）
    public Map<String, PrefItem> appPreferences;

    // 【v9 全量备份】保存应用全部 SharedPreferences（含 AI API Key/模型配置/提示词、坚果云 WebDAV、无障碍规则、AA 同步、标签/分类/汇率/统计偏好等）
    public Map<String, Map<String, PrefItem>> allSharedPreferences;

    // 【v9 全量备份】AI 记账助手聊天历史 JSON（filesDir/ai_chat_history.json）
    public String aiChatHistoryJson;

    // 【v9 全量备份】本机已学习的分类向量样本与强纠正记录（CategoryVector 表）
    public List<VectorSampleBackup> vectorSamples;

    public List<Transaction> records;

    /**
     * 第三方记账应用导入时，与 records 同下标对应的原账本名称（无账本信息时为 null 或空字符串）。
     * 仅在内存导入流程中使用，不参与本应用全量备份序列化。
     */
    public transient List<String> recordLedgerNames;

    public BackupData() {}

    public BackupData(List<Transaction> records, List<AssetAccount> assets, List<Goal> goals) {
        this.createTime = System.currentTimeMillis();
        this.records = records;
        this.assets = assets;
        this.goals = goals;
    }

    // 保留旧的 2 个参数的构造方法（供微信、支付宝等外部账单导入使用）
    public BackupData(List<Transaction> records, List<AssetAccount> assets) {
        this.records = records;
        this.assets = assets;
    }
    public static class AssistantConfigData {
        public boolean enableAutoTrack;
        public boolean enableRefund;
        public boolean enableAssets;
        public int defaultAssetId;
        public Set<String> expenseKeywords;
        public Set<String> incomeKeywords;
        public float weekdayRate;
        public float holidayRate;
        public float monthlyBaseSalary;
    }

    // 【新增】用来包裹配置类型和值的静态类（支持 Boolean/Integer/Float/Long/String/StringSet）
    public static class PrefItem {
        public String type;
        public String value;
        public List<String> stringSet;
        public PrefItem() {}
        public PrefItem(String type, String value) {
            this.type = type;
            this.value = value;
        }
        public PrefItem(List<String> stringSet) {
            this.type = "StringSet";
            this.stringSet = stringSet;
        }
    }

    // 【v9 全量备份】本机向量样本 DTO
    public static class VectorSampleBackup {
        public String textHash;
        public String rawText;
        public String coreText;
        public int type;
        public String category;
        public String subCategory;
        public String vectorBase64;
        public double weight;
        public int hitCount;
        public int source;
        public int transactionId;
        public String modelVersion;
        public long createdAt;
        public long lastHitAt;
    }
}