package com.example.budgetapp.util;

import android.content.Context;
import android.text.TextUtils;
import android.util.Log;

import com.example.budgetapp.ai.AiAccountingClient;
import com.example.budgetapp.ai.AiConfig;
import com.example.budgetapp.ai.AiPrivacySanitizer;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.RecurringRule;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.vector.CategoryVectorStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 「预设分类」开关与三层漏斗 AI 历史账单重定向引擎。
 *
 * 架构：
 * 1. 第 1 层：本地数据清洗 + AiPrivacySanitizer 强制脱敏
 * 2. 第 2 层：按 (type, oldCat, oldSub) 分组进行单次批量 AI 映射（无 AI 自动降级本地同义词字典）
 * 3. 第 3 层（可选）：模糊旧分类按清洗后商户文本聚类，小批量 AI 精细重定向
 * 4. 事务落库 + 本地快照文件 category_preset_migration_snapshot.json，支持关闭开关无损回滚
 */
public final class CategoryPresetMigrationEngine {

    private static final String TAG = "PresetMigrationEngine";
    private static final String SNAPSHOT_FILE_NAME = "category_preset_migration_snapshot.json";

    private CategoryPresetMigrationEngine() {
    }

    public static final class PreCheckInfo {
        public int txCount;
        public int distinctGroupCount;
        public boolean aiReady;
    }

    public static final class CategoryMappingItem {
        public final int type; // 0=支出, 1=收入
        public final String oldCategory;
        public final String oldSubCategory;
        public final int txCount;
        public final List<String> sampleMerchants;
        public String newCategory;
        public String newSubCategory;
        public String source; // "ai" / "local" / "manual"
        public boolean needsAttention;

        public CategoryMappingItem(
                int type,
                String oldCategory,
                String oldSubCategory,
                int txCount,
                List<String> sampleMerchants,
                String newCategory,
                String newSubCategory,
                String source,
                boolean needsAttention
        ) {
            this.type = type;
            this.oldCategory = oldCategory != null ? oldCategory : "";
            this.oldSubCategory = oldSubCategory != null ? oldSubCategory : "";
            this.txCount = txCount;
            this.sampleMerchants = sampleMerchants != null ? sampleMerchants : new ArrayList<>();
            this.newCategory = newCategory != null ? newCategory : "";
            this.newSubCategory = newSubCategory != null ? newSubCategory : "";
            this.source = source != null ? source : "local";
            this.needsAttention = needsAttention;
        }

        public String groupKey() {
            return type + "|" + oldCategory + "|" + oldSubCategory;
        }
    }

    public static final class MerchantRefinementItem {
        public final int type;
        public final String oldCategory;
        public final String merchantText;
        public final List<Integer> txIds;
        public String newCategory;
        public String newSubCategory;
        public boolean enabled = true;

        public MerchantRefinementItem(
                int type,
                String oldCategory,
                String merchantText,
                List<Integer> txIds,
                String newCategory,
                String newSubCategory
        ) {
            this.type = type;
            this.oldCategory = oldCategory != null ? oldCategory : "";
            this.merchantText = merchantText != null ? merchantText : "";
            this.txIds = txIds != null ? txIds : new ArrayList<>();
            this.newCategory = newCategory != null ? newCategory : "";
            this.newSubCategory = newSubCategory != null ? newSubCategory : "";
        }
    }

    public static final class MigrationPlan {
        public int totalTxCount;
        public boolean usedAi;
        public String summary = "";
        public List<CategoryMappingItem> categoryMappings = new ArrayList<>();
        public List<MerchantRefinementItem> merchantRefinements = new ArrayList<>();
    }

    public static final class ApplyResult {
        public int updatedTxCount;
        public int updatedRuleCount;
        public int updatedAiRuleCount;
    }

    public static final class RestoreResult {
        public int restoredTxCount;
        public int restoredRuleCount;
    }

    // ==================== 1. 预检与空库直接启用 ====================

    public static PreCheckInfo inspectBeforeEnable(Context context) {
        Context app = context.getApplicationContext();
        AppDatabase db = AppDatabase.getDatabase(app);
        PreCheckInfo info = new PreCheckInfo();
        List<Transaction> txs = db.transactionDao().getIncomeExpenseTransactionsSync();
        if (txs == null) txs = Collections.emptyList();
        info.txCount = txs.size();

        Set<String> groups = new HashSet<>();
        for (Transaction tx : txs) {
            String cat = tx.category == null ? "" : tx.category.trim();
            String sub = tx.subCategory == null ? "" : tx.subCategory.trim();
            groups.add(tx.type + "|" + cat + "|" + sub);
        }
        info.distinctGroupCount = groups.size();

        AiConfig aiConfig = AiConfig.load(app);
        info.aiReady = aiConfig != null && aiConfig.isTextReady();
        return info;
    }

    /**
     * 空库快速启用：保存当前分类快照，并直接覆盖写入标准预设分类与全部二级分类。
     */
    public static void enableForEmptyLedger(Context context) throws Exception {
        Context app = context.getApplicationContext();
        JSONObject snapshot = buildBaseSnapshotJson(app);
        snapshot.put("txMappings", new JSONArray());
        snapshot.put("recurringMappings", new JSONArray());
        writeSnapshotFile(app, snapshot);

        applyPresetCategoriesToManager(app);
        CategoryManager.triggerPostBatchSync(app);
    }

    // ==================== 2. 三层漏斗分析 ====================

    public static MigrationPlan analyzeMigrationPlan(Context context, boolean refineAmbiguous) {
        Context app = context.getApplicationContext();
        AppDatabase db = AppDatabase.getDatabase(app);
        List<Transaction> txs = db.transactionDao().getIncomeExpenseTransactionsSync();
        if (txs == null) txs = Collections.emptyList();

        MigrationPlan plan = new MigrationPlan();
        plan.totalTxCount = txs.size();
        if (txs.isEmpty()) {
            plan.summary = "当前无历史收支账单，可直接启用预设分类";
            return plan;
        }

        // 第 1 层：按 (type, oldCat, oldSub) 分组并提取脱敏高频样本
        Map<String, List<Transaction>> groupMap = new LinkedHashMap<>();
        Map<String, Map<String, Integer>> groupMerchantFreq = new HashMap<>();
        Map<String, int[]> groupMetaType = new HashMap<>();
        Map<String, String[]> groupMetaNames = new HashMap<>();

        for (Transaction tx : txs) {
            int type = tx.type == 1 ? 1 : 0;
            String oldCat = tx.category == null ? "" : tx.category.trim();
            String oldSub = tx.subCategory == null ? "" : tx.subCategory.trim();
            String key = type + "|" + oldCat + "|" + oldSub;

            groupMap.computeIfAbsent(key, k -> new ArrayList<>()).add(tx);
            groupMetaType.put(key, new int[]{type});
            groupMetaNames.put(key, new String[]{oldCat, oldSub});

            String cleanMerchant = AiPrivacySanitizer.extractCleanMerchantText(tx.remark, tx.note);
            if (!cleanMerchant.isEmpty() && !CategoryPresetDefinitions.isNoisyOrBroadText(cleanMerchant)) {
                Map<String, Integer> freq = groupMerchantFreq.computeIfAbsent(key, k -> new HashMap<>());
                freq.put(cleanMerchant, freq.getOrDefault(cleanMerchant, 0) + 1);
            }
        }

        List<CategoryMappingItem> items = new ArrayList<>();
        for (Map.Entry<String, List<Transaction>> entry : groupMap.entrySet()) {
            String key = entry.getKey();
            int type = groupMetaType.get(key)[0];
            String[] names = groupMetaNames.get(key);
            String oldCat = names[0];
            String oldSub = names[1];
            int count = entry.getValue().size();

            List<String> topSamples = pickTopMerchants(groupMerchantFreq.get(key), 3);

            // 先用本地同义词字典给出保底结果
            String[] localHit = CategoryPresetDefinitions.resolveByLocalDictionary(type, oldCat, oldSub);
            String defaultCat = type == 1 ? "补贴" : "杂项";
            String initCat = localHit != null ? localHit[0] : defaultCat;
            String initSub = localHit != null ? localHit[1] : "";
            boolean needsAttention = (localHit == null);

            items.add(new CategoryMappingItem(
                    type, oldCat, oldSub, count, topSamples,
                    initCat, initSub, "local", needsAttention
            ));
        }

        // 按笔数降序排列，方便用户优先核对高频分类
        Collections.sort(items, (a, b) -> Integer.compare(b.txCount, a.txCount));

        // 第 2 层：如果已配置文本 AI，打包单次请求优化全部组合映射
        AiConfig aiConfig = AiConfig.load(app);
        boolean aiReady = aiConfig != null && aiConfig.isTextReady();
        if (aiReady) {
            try {
                Map<String, String[]> aiGroupResult = requestCategoryLevelMappingWithAi(aiConfig, items);
                if (!aiGroupResult.isEmpty()) {
                    plan.usedAi = true;
                    for (CategoryMappingItem item : items) {
                        String[] mapped = aiGroupResult.get(item.groupKey());
                        if (mapped != null && CategoryPresetDefinitions.isValidPresetCategory(item.type, mapped[0])) {
                            item.newCategory = mapped[0];
                            item.newSubCategory = CategoryPresetDefinitions.isValidPresetSubCategory(item.type, mapped[0], mapped[1])
                                    ? mapped[1] : "";
                            item.source = "ai";
                            item.needsAttention = false;
                        }
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "AI category-level mapping failed, fallback to local dictionary", t);
            }
        }

        plan.categoryMappings = items;

        // 第 3 层（可选）：对模糊旧分类下具备明确商户文本的记录聚类细化
        if (refineAmbiguous && aiReady) {
            try {
                List<MerchantRefinementItem> refinements = buildAndRefineAmbiguousMerchants(aiConfig, txs, items);
                plan.merchantRefinements = refinements;
            } catch (Throwable t) {
                Log.w(TAG, "AI merchant-level refinement failed, skipped", t);
            }
        }

        int attentionCount = 0;
        for (CategoryMappingItem item : plan.categoryMappings) {
            if (item.needsAttention) attentionCount++;
        }

        if (plan.usedAi) {
            plan.summary = "已通过 AI 清洗并规划 " + plan.categoryMappings.size() + " 组分类映射"
                    + (plan.merchantRefinements.isEmpty() ? "" : "及 " + plan.merchantRefinements.size() + " 组模糊商户细化")
                    + "，点击任意项可手动微调";
        } else if (attentionCount > 0) {
            plan.summary = "未配置文本 AI 或请求失败，已使用本地字典完成映射（其中 " + attentionCount + " 项建议手动核对）";
        } else {
            plan.summary = "已使用本地同义词字典完成 " + plan.categoryMappings.size() + " 组分类映射，点击任意项可手动微调";
        }

        return plan;
    }

    private static List<String> pickTopMerchants(Map<String, Integer> freqMap, int limit) {
        if (freqMap == null || freqMap.isEmpty()) return new ArrayList<>();
        List<Map.Entry<String, Integer>> list = new ArrayList<>(freqMap.entrySet());
        Collections.sort(list, (a, b) -> Integer.compare(b.getValue(), a.getValue()));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, list.size()); i++) {
            out.add(list.get(i).getKey());
        }
        return out;
    }

    private static Map<String, String[]> requestCategoryLevelMappingWithAi(
            AiConfig aiConfig,
            List<CategoryMappingItem> items
    ) throws Exception {
        JSONObject expTree = toJsonTree(CategoryPresetDefinitions.getPresetExpenseTree());
        JSONObject incTree = toJsonTree(CategoryPresetDefinitions.getPresetIncomeTree());

        JSONArray inputArr = new JSONArray();
        for (CategoryMappingItem item : items) {
            JSONObject obj = new JSONObject();
            obj.put("key", item.groupKey());
            obj.put("type", item.type);
            obj.put("oldCategory", item.oldCategory);
            obj.put("oldSubCategory", item.oldSubCategory);
            obj.put("count", item.txCount);
            JSONArray samples = new JSONArray();
            for (String s : item.sampleMerchants) {
                samples.put(AiPrivacySanitizer.sanitizeForCloudAi(s));
            }
            obj.put("samples", samples);
            inputArr.put(obj);
        }

        String systemPrompt = "你是记账分类迁移助手。请把用户原有的 (type, oldCategory, oldSubCategory) 分类组合，"
                + "严格映射到【标准预设分类树】中最准确的一级分类与二级分类。\n"
                + "规则：\n"
                + "1. type=0 必须从【支出预设树】中选，type=1 必须从【收入预设树】中选，严禁编造不存在的分类名。\n"
                + "2. 当 oldSubCategory 指向明确领域（如购物·电费→居家·水电燃气，购物·话费→通讯·手机话费，购物·零食→餐饮·零食水果，购物·剪发→丽人·理发造型，娱乐·steam→娱乐·游戏充值）时，优先按二级分类与样本语义归入最准确的标准大类。\n"
                + "3. 若确实无法判断合适二级分类，newSubCategory 填空字符串 \"\"。\n"
                + "4. 仅返回纯 JSON 数组，不要任何解释或 Markdown，格式：[{\"key\":\"...\",\"newCategory\":\"...\",\"newSubCategory\":\"...\"}]\n"
                + CategoryPresetDefinitions.buildAiDisambiguationRules()
                + "\n\n【支出预设树】:\n" + expTree
                + "\n\n【收入预设树】:\n" + incTree;

        String userPrompt = "请映射以下 " + items.size() + " 组旧分类：\n" + inputArr;
        AiAccountingClient client = new AiAccountingClient();
        client.setConfig(aiConfig);

        // 最多重试 1 次
        Exception lastEx = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                String raw = client.completeTextFast(systemPrompt, userPrompt, 2400);
                Map<String, String[]> parsed = parseMappingReply(raw, "key");
                if (!parsed.isEmpty()) return parsed;
            } catch (Exception e) {
                lastEx = e;
            }
        }
        if (lastEx != null) throw lastEx;
        return Collections.emptyMap();
    }

    private static List<MerchantRefinementItem> buildAndRefineAmbiguousMerchants(
            AiConfig aiConfig,
            List<Transaction> txs,
            List<CategoryMappingItem> groupItems
    ) throws Exception {
        Map<String, CategoryMappingItem> groupIndex = new HashMap<>();
        for (CategoryMappingItem item : groupItems) {
            groupIndex.put(item.groupKey(), item);
        }

        // 聚类：key = type + "|" + oldCat + "|" + merchantText
        Map<String, List<Integer>> clusterIds = new LinkedHashMap<>();
        Map<String, Integer> clusterType = new HashMap<>();
        Map<String, String> clusterOldCat = new HashMap<>();
        Map<String, String> clusterMerchant = new HashMap<>();

        for (Transaction tx : txs) {
            int type = tx.type == 1 ? 1 : 0;
            String oldCat = tx.category == null ? "" : tx.category.trim();
            String oldSub = tx.subCategory == null ? "" : tx.subCategory.trim();
            if (!CategoryPresetDefinitions.isAmbiguousOldCategory(type, oldCat, oldSub)) {
                continue;
            }
            String cleanMerchant = AiPrivacySanitizer.extractCleanMerchantText(tx.remark, tx.note);
            if (cleanMerchant.isEmpty() || CategoryPresetDefinitions.isNoisyOrBroadText(cleanMerchant)) {
                continue;
            }
            String cKey = type + "|" + oldCat + "|" + cleanMerchant;
            clusterIds.computeIfAbsent(cKey, k -> new ArrayList<>()).add(tx.id);
            clusterType.put(cKey, type);
            clusterOldCat.put(cKey, oldCat);
            clusterMerchant.put(cKey, cleanMerchant);
        }

        if (clusterIds.isEmpty()) return new ArrayList<>();

        List<String> keys = new ArrayList<>(clusterIds.keySet());
        JSONObject expTree = toJsonTree(CategoryPresetDefinitions.getPresetExpenseTree());
        JSONObject incTree = toJsonTree(CategoryPresetDefinitions.getPresetIncomeTree());

        String systemPrompt = "你是记账商户分类细化助手。以下条目原本属于宽泛旧分类，请根据商户/消费描述将其精确归入【标准预设分类树】。\n"
                + "规则：\n"
                + "1. type=0 仅限【支出预设树】，type=1 仅限【收入预设树】。\n"
                + "2. 只返回纯 JSON 数组，不要解释，格式：[{\"key\":\"...\",\"newCategory\":\"...\",\"newSubCategory\":\"...\"}]\n"
                + CategoryPresetDefinitions.buildAiDisambiguationRules()
                + "\n\n【支出预设树】:\n" + expTree
                + "\n\n【收入预设树】:\n" + incTree;

        AiAccountingClient client = new AiAccountingClient();
        client.setConfig(aiConfig);

        List<MerchantRefinementItem> refinements = new ArrayList<>();
        final int batchSize = 40;
        for (int start = 0; start < keys.size(); start += batchSize) {
            int end = Math.min(start + batchSize, keys.size());
            JSONArray batchArr = new JSONArray();
            for (int i = start; i < end; i++) {
                String k = keys.get(i);
                JSONObject o = new JSONObject();
                o.put("key", k);
                o.put("type", clusterType.get(k));
                o.put("oldCategory", clusterOldCat.get(k));
                o.put("merchant", clusterMerchant.get(k));
                batchArr.put(o);
            }
            String raw = client.completeTextFast(systemPrompt, "请细化分类：\n" + batchArr, 2000);
            Map<String, String[]> mapped = parseMappingReply(raw, "key");
            for (int i = start; i < end; i++) {
                String k = keys.get(i);
                String[] res = mapped.get(k);
                int type = clusterType.get(k);
                String oldCat = clusterOldCat.get(k);
                if (res == null || !CategoryPresetDefinitions.isValidPresetCategory(type, res[0])) {
                    continue;
                }
                String newCat = res[0];
                String newSub = CategoryPresetDefinitions.isValidPresetSubCategory(type, newCat, res[1]) ? res[1] : "";

                // 仅当细化结果与分类级映射不同（真正带来更精细分类）时才列出
                CategoryMappingItem parentGroup = groupIndex.get(type + "|" + oldCat + "|");
                if (parentGroup != null
                        && newCat.equals(parentGroup.newCategory)
                        && newSub.equals(parentGroup.newSubCategory)) {
                    continue;
                }
                refinements.add(new MerchantRefinementItem(
                        type, oldCat, clusterMerchant.get(k), clusterIds.get(k), newCat, newSub
                ));
            }
        }
        return refinements;
    }

    // ==================== 3. 原子化落库 + 迁移快照 ====================

    public static ApplyResult applyMigrationPlan(Context context, MigrationPlan plan) throws Exception {
        Context app = context.getApplicationContext();
        AppDatabase db = AppDatabase.getDatabase(app);

        // 构建快速查找表
        Map<String, CategoryMappingItem> groupLookup = new HashMap<>();
        for (CategoryMappingItem item : plan.categoryMappings) {
            groupLookup.put(item.groupKey(), item);
        }
        Map<Integer, String[]> txOverride = new HashMap<>();
        for (MerchantRefinementItem ref : plan.merchantRefinements) {
            if (!ref.enabled) continue;
            if (!CategoryPresetDefinitions.isValidPresetCategory(ref.type, ref.newCategory)) continue;
            String validSub = CategoryPresetDefinitions.isValidPresetSubCategory(ref.type, ref.newCategory, ref.newSubCategory)
                    ? ref.newSubCategory : "";
            for (Integer txId : ref.txIds) {
                txOverride.put(txId, new String[]{ref.newCategory, validSub});
            }
        }

        // 1. 准备待更新账单列表与快照
        List<Transaction> allTxs = db.transactionDao().getIncomeExpenseTransactionsSync();
        if (allTxs == null) allTxs = Collections.emptyList();

        final List<TxChange> txChanges = new ArrayList<>();
        JSONArray txSnapshotArr = new JSONArray();
        for (Transaction tx : allTxs) {
            int type = tx.type == 1 ? 1 : 0;
            String oldCat = tx.category == null ? "" : tx.category.trim();
            String oldSub = tx.subCategory == null ? "" : tx.subCategory.trim();

            String targetCat = oldCat;
            String targetSub = oldSub;

            String[] override = txOverride.get(tx.id);
            if (override != null) {
                targetCat = override[0];
                targetSub = override[1];
            } else {
                CategoryMappingItem mapped = groupLookup.get(type + "|" + oldCat + "|" + oldSub);
                if (mapped != null && !TextUtils.isEmpty(mapped.newCategory)) {
                    targetCat = mapped.newCategory;
                    targetSub = mapped.newSubCategory != null ? mapped.newSubCategory : "";
                }
            }

            if (!targetCat.equals(oldCat) || !targetSub.equals(oldSub)) {
                txChanges.add(new TxChange(tx.id, oldCat, oldSub, targetCat, targetSub));
                JSONObject o = new JSONObject();
                o.put("id", tx.id);
                o.put("oldCat", oldCat);
                o.put("oldSub", oldSub);
                o.put("newCat", targetCat);
                o.put("newSub", targetSub);
                txSnapshotArr.put(o);
            }
        }

        // 2. 准备周期记账规则同步映射
        List<RecurringRule> recurringRules = db.recurringRuleDao().getAllRulesSync();
        if (recurringRules == null) recurringRules = Collections.emptyList();
        final List<RecurringRule> rulesToUpdate = new ArrayList<>();
        JSONArray recurringSnapArr = new JSONArray();
        for (RecurringRule rule : recurringRules) {
            int type = rule.type == 1 ? 1 : 0;
            String oldCat = rule.category == null ? "" : rule.category.trim();
            String oldSub = rule.subCategory == null ? "" : rule.subCategory.trim();
            String[] mapped = resolveRuleMapping(type, oldCat, oldSub, groupLookup);
            if (mapped != null && (!mapped[0].equals(oldCat) || !mapped[1].equals(oldSub))) {
                JSONObject o = new JSONObject();
                o.put("id", rule.id);
                o.put("oldCat", oldCat);
                o.put("oldSub", oldSub);
                recurringSnapArr.put(o);
                rule.category = mapped[0];
                rule.subCategory = mapped[1];
                rulesToUpdate.add(rule);
            }
        }

        // 3. 准备 AI 分类关键字规则同步映射
        List<CategoryRule> aiRules = AiCategoryRuleManager.getRules(app);
        JSONArray aiRulesPrevArr = new JSONArray();
        List<CategoryRule> updatedAiRules = new ArrayList<>();
        int updatedAiRuleCount = 0;
        for (CategoryRule r : aiRules) {
            aiRulesPrevArr.put(r.toJson());
            String[] mapped = resolveRuleMapping(r.getType(), r.getCategory(), r.getSubCategory(), groupLookup);
            if (mapped != null && (!mapped[0].equals(r.getCategory()) || !mapped[1].equals(r.getSubCategory()))) {
                updatedAiRules.add(new CategoryRule(r.getKeyword(), mapped[0], mapped[1], r.getType()));
                updatedAiRuleCount++;
            } else {
                updatedAiRules.add(r);
            }
        }

        // 4. 写出完整迁移快照（先落盘快照再动库，异常可回滚）
        JSONObject snapshot = buildBaseSnapshotJson(app);
        snapshot.put("txMappings", txSnapshotArr);
        snapshot.put("recurringMappings", recurringSnapArr);
        snapshot.put("prevAiRules", aiRulesPrevArr);
        writeSnapshotFile(app, snapshot);

        // 5. Room 单事务分批执行更新
        db.runInTransaction(() -> {
            for (TxChange c : txChanges) {
                db.transactionDao().updateCategoryById(c.id, c.newCat, c.newSub);
            }
            for (RecurringRule rule : rulesToUpdate) {
                db.recurringRuleDao().update(rule);
            }
        });

        // 6. 写入标准预设分类 + 同步 AI 规则 + 清空旧向量库并重建锚点
        applyPresetCategoriesToManager(app);
        if (updatedAiRuleCount > 0) {
            AiCategoryRuleManager.replaceAllRules(app, updatedAiRules);
        }
        try {
            CategoryVectorStore.get(app).clearAll();
        } catch (Throwable ignored) {
        }
        CategoryManager.triggerPostBatchSync(app);

        ApplyResult result = new ApplyResult();
        result.updatedTxCount = txChanges.size();
        result.updatedRuleCount = rulesToUpdate.size();
        result.updatedAiRuleCount = updatedAiRuleCount;
        return result;
    }

    // ==================== 4. 关闭开关与无损快照回滚 ====================

    public static int getSnapshotTxMappingCount(Context context) {
        try {
            JSONObject snap = readSnapshotFile(context.getApplicationContext());
            if (snap == null) return 0;
            JSONArray arr = snap.optJSONArray("txMappings");
            return arr == null ? 0 : arr.length();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static RestoreResult disablePresetAndRestore(Context context, boolean rollbackTransactions) throws Exception {
        Context app = context.getApplicationContext();
        AppDatabase db = AppDatabase.getDatabase(app);
        JSONObject snapshot = readSnapshotFile(app);

        RestoreResult result = new RestoreResult();

        if (snapshot == null) {
            // 无快照时仅关闭开关，不破坏当前分类
            CategoryManager.setPresetCategoryEnabled(app, false);
            return result;
        }

        // 1. 还原一级分类，并额外保留开启期间用户手动新建的非预设分类
        List<String> prevExp = jsonArrayToList(snapshot.optJSONArray("prevExpenseCategories"));
        List<String> prevInc = jsonArrayToList(snapshot.optJSONArray("prevIncomeCategories"));
        List<String> currExp = CategoryManager.getExpenseCategories(app);
        List<String> currInc = CategoryManager.getIncomeCategories(app);

        mergeUserAddedNonPreset(prevExp, currExp);
        mergeUserAddedNonPreset(prevInc, currInc);

        Map<String, List<String>> subMap = new LinkedHashMap<>();
        JSONObject prevSubsObj = snapshot.optJSONObject("prevSubCategories");
        if (prevSubsObj != null) {
            JSONArray names = prevSubsObj.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    String k = names.optString(i);
                    subMap.put(k, jsonArrayToList(prevSubsObj.optJSONArray(k)));
                }
            }
        }

        // 2. 如用户选择回滚历史账单，在 Room 单事务中安全还原（不覆盖期间手动修改过的单笔账单）
        if (rollbackTransactions) {
            JSONArray txArr = snapshot.optJSONArray("txMappings");
            JSONArray recArr = snapshot.optJSONArray("recurringMappings");
            final int[] restoredTx = {0};
            final int[] restoredRules = {0};

            db.runInTransaction(() -> {
                if (txArr != null) {
                    for (int i = 0; i < txArr.length(); i++) {
                        JSONObject o = txArr.optJSONObject(i);
                        if (o == null) continue;
                        int id = o.optInt("id", -1);
                        if (id <= 0) continue;
                        String oldCat = o.optString("oldCat", "");
                        String oldSub = o.optString("oldSub", "");
                        String newCat = o.optString("newCat", "");
                        String newSub = o.optString("newSub", "");

                        Transaction curr = db.transactionDao().getByIdSync(id);
                        if (curr == null) continue;
                        String currCat = curr.category == null ? "" : curr.category.trim();
                        String currSub = curr.subCategory == null ? "" : curr.subCategory.trim();
                        // 仅回滚仍处于迁移后状态的账单，保护迁移后手动编辑过的账单
                        if (currCat.equals(newCat) && currSub.equals(newSub)) {
                            db.transactionDao().updateCategoryById(id, oldCat, oldSub);
                            restoredTx[0]++;
                        }
                    }
                }
                if (recArr != null) {
                    for (int i = 0; i < recArr.length(); i++) {
                        JSONObject o = recArr.optJSONObject(i);
                        if (o == null) continue;
                        int id = o.optInt("id", -1);
                        if (id <= 0) continue;
                        RecurringRule r = db.recurringRuleDao().getRuleByIdSync(id);
                        if (r != null) {
                            r.category = o.optString("oldCat", r.category);
                            r.subCategory = o.optString("oldSub", r.subCategory);
                            db.recurringRuleDao().update(r);
                            restoredRules[0]++;
                        }
                    }
                }
            });

            result.restoredTxCount = restoredTx[0];
            result.restoredRuleCount = restoredRules[0];

            // 还原 AI 分类规则
            JSONArray prevAiArr = snapshot.optJSONArray("prevAiRules");
            if (prevAiArr != null) {
                List<CategoryRule> prevAiRules = new ArrayList<>();
                for (int i = 0; i < prevAiArr.length(); i++) {
                    JSONObject ro = prevAiArr.optJSONObject(i);
                    if (ro != null) {
                        prevAiRules.add(CategoryRule.fromJson(ro));
                    }
                }
                AiCategoryRuleManager.replaceAllRules(app, prevAiRules);
            }
        }

        // 3. 写回原分类列表并关闭开关
        if (!prevExp.isEmpty() && !prevInc.isEmpty()) {
            CategoryManager.saveCategoriesBatchSilent(app, prevExp, prevInc, subMap, false);
        } else {
            CategoryManager.setPresetCategoryEnabled(app, false);
        }

        deleteSnapshotFile(app);
        try {
            CategoryVectorStore.get(app).clearAll();
        } catch (Throwable ignored) {
        }
        CategoryManager.triggerPostBatchSync(app);
        return result;
    }

    // ==================== 内部工具方法 ====================

    private static void applyPresetCategoriesToManager(Context app) {
        Map<String, List<String>> subMap = new LinkedHashMap<>();
        subMap.putAll(CategoryPresetDefinitions.getPresetExpenseTree());
        subMap.putAll(CategoryPresetDefinitions.getPresetIncomeTree());
        CategoryManager.saveCategoriesBatchSilent(
                app,
                CategoryPresetDefinitions.getPresetExpenseCategories(),
                CategoryPresetDefinitions.getPresetIncomeCategories(),
                subMap,
                true
        );
    }

    private static JSONObject buildBaseSnapshotJson(Context app) throws Exception {
        JSONObject root = new JSONObject();
        root.put("version", 1);
        root.put("migratedAt", System.currentTimeMillis());

        List<String> exp = CategoryManager.getExpenseCategories(app);
        List<String> inc = CategoryManager.getIncomeCategories(app);
        root.put("prevExpenseCategories", listToJsonArray(exp));
        root.put("prevIncomeCategories", listToJsonArray(inc));

        JSONObject subObj = new JSONObject();
        Set<String> allCats = new LinkedHashSet<>();
        allCats.addAll(exp);
        allCats.addAll(inc);
        for (String cat : allCats) {
            if (!TextUtils.isEmpty(cat) && !CategoryPresetDefinitions.CUSTOM_CATEGORY.equals(cat)) {
                subObj.put(cat, listToJsonArray(CategoryManager.getSubCategories(app, cat)));
            }
        }
        root.put("prevSubCategories", subObj);
        return root;
    }

    private static String[] resolveRuleMapping(
            int type,
            String oldCat,
            String oldSub,
            Map<String, CategoryMappingItem> groupLookup
    ) {
        String c = oldCat == null ? "" : oldCat.trim();
        String s = oldSub == null ? "" : oldSub.trim();
        CategoryMappingItem hit = groupLookup.get(type + "|" + c + "|" + s);
        if (hit != null && !TextUtils.isEmpty(hit.newCategory)) {
            return new String[]{hit.newCategory, hit.newSubCategory != null ? hit.newSubCategory : ""};
        }
        CategoryMappingItem hitParent = groupLookup.get(type + "|" + c + "|");
        if (hitParent != null && !TextUtils.isEmpty(hitParent.newCategory)) {
            return new String[]{hitParent.newCategory, hitParent.newSubCategory != null ? hitParent.newSubCategory : ""};
        }
        return CategoryPresetDefinitions.resolveByLocalDictionary(type, c, s);
    }

    private static void mergeUserAddedNonPreset(List<String> target, List<String> current) {
        if (target == null || current == null) return;
        int customIdx = target.indexOf(CategoryPresetDefinitions.CUSTOM_CATEGORY);
        for (String cat : current) {
            if (TextUtils.isEmpty(cat)) continue;
            if (!CategoryPresetDefinitions.isPresetCategoryName(cat) && !target.contains(cat)) {
                if (customIdx >= 0) {
                    target.add(customIdx, cat);
                    customIdx++;
                } else {
                    target.add(cat);
                }
            }
        }
    }

    private static JSONObject toJsonTree(Map<String, List<String>> tree) throws Exception {
        JSONObject obj = new JSONObject();
        for (Map.Entry<String, List<String>> e : tree.entrySet()) {
            obj.put(e.getKey(), listToJsonArray(e.getValue()));
        }
        return obj;
    }

    private static JSONArray listToJsonArray(List<String> list) {
        JSONArray arr = new JSONArray();
        if (list != null) {
            for (String s : list) {
                if (s != null) arr.put(s);
            }
        }
        return arr;
    }

    private static List<String> jsonArrayToList(JSONArray arr) {
        List<String> out = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "").trim();
                if (!s.isEmpty()) out.add(s);
            }
        }
        return out;
    }

    private static Map<String, String[]> parseMappingReply(String rawReply, String keyField) {
        Map<String, String[]> result = new HashMap<>();
        if (TextUtils.isEmpty(rawReply)) return result;
        String cleaned = rawReply.trim();
        int arrStart = cleaned.indexOf('[');
        int arrEnd = cleaned.lastIndexOf(']');
        if (arrStart < 0 || arrEnd <= arrStart) return result;
        String jsonStr = cleaned.substring(arrStart, arrEnd + 1);
        try {
            JSONArray arr = new JSONArray(jsonStr);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String k = o.optString(keyField, "").trim();
                String newCat = o.optString("newCategory", "").trim();
                String newSub = o.optString("newSubCategory", "").trim();
                if (!k.isEmpty() && !newCat.isEmpty()) {
                    result.put(k, new String[]{newCat, newSub});
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to parse AI mapping reply", t);
        }
        return result;
    }

    private static File getSnapshotFile(Context app) {
        return new File(app.getFilesDir(), SNAPSHOT_FILE_NAME);
    }

    private static void writeSnapshotFile(Context app, JSONObject json) throws Exception {
        File f = getSnapshotFile(app);
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(json.toString().getBytes(StandardCharsets.UTF_8));
            fos.flush();
        }
    }

    private static JSONObject readSnapshotFile(Context app) throws Exception {
        File f = getSnapshotFile(app);
        if (!f.exists() || f.length() == 0) return null;
        byte[] bytes;
        try (FileInputStream fis = new FileInputStream(f)) {
            bytes = new byte[(int) f.length()];
            int read = 0;
            while (read < bytes.length) {
                int r = fis.read(bytes, read, bytes.length - read);
                if (r < 0) break;
                read += r;
            }
        }
        return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
    }

    private static void deleteSnapshotFile(Context app) {
        File f = getSnapshotFile(app);
        if (f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    private static final class TxChange {
        final int id;
        final String oldCat;
        final String oldSub;
        final String newCat;
        final String newSub;

        TxChange(int id, String oldCat, String oldSub, String newCat, String newSub) {
            this.id = id;
            this.oldCat = oldCat;
            this.oldSub = oldSub;
            this.newCat = newCat;
            this.newSub = newSub;
        }
    }
}
