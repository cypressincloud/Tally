package com.example.budgetapp.ai;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.CategoryManager;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class TransactionDraftMapper {

    public static TransactionDraft fromJson(Context context, JSONObject object) {
        TransactionDraft draft = new TransactionDraft();
        
        // 检查是否为转账
        draft.type = normalizeType(object.opt("type"));
        draft.isTransfer = object.optBoolean("isTransfer", false) || draft.type == 2;
        draft.amount = Math.max(0d, object.optDouble("amount", 0d));
        draft.note = firstNonEmpty(
                object.optString("note", ""),
                object.optString("remark", ""),
                object.optString("description", "")
        );
        draft.targetObject = firstNonEmpty(
                object.optString("targetObject", ""),
                object.optString("target", ""),
                object.optString("person", "")
        );
        draft.tags = parseTagsField(object, draft.note);

        // === 修改时间解析逻辑开始 ===
        long parsedDate = System.currentTimeMillis(); // 默认当前时间
        String timeStr = object.optString("time", "");
        if (!timeStr.isEmpty()) {
            try {
                java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
                java.util.Date d = sdf.parse(timeStr);
                if (d != null) {
                    parsedDate = d.getTime(); // 成功解析出 AI 识别的时间
                }
            } catch (Exception e) {
                // 如果解析失败，走 catch 块，依然使用默认的当前时间
                e.printStackTrace();
            }
        }
        draft.date = parsedDate;
        // === 修改时间解析逻辑结束 ===

        draft.excludeFromBudget = false;

        SharedPreferences prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        boolean currencyEnabled = prefs.getBoolean("enable_currency", false);
        String defaultSym = currencyEnabled
                ? prefs.getString("default_currency_symbol", "¥")
                : "¥";
        if (defaultSym == null || defaultSym.trim().isEmpty()) {
            defaultSym = "¥";
        }
        String rawCurrency = firstNonEmpty(
                object.optString("currency", ""),
                object.optString("currencyCode", ""),
                object.optString("currencySymbol", ""),
                object.optString("currency_symbol", "")
        );
        String resolvedCurrency = com.example.budgetapp.util.CurrencyUtils.resolveSymbolFromRaw(rawCurrency);
        draft.currencySymbol = resolvedCurrency != null ? resolvedCurrency : defaultSym;

        // 处理转账相关字段
        if (draft.isTransfer) {
            draft.fromAsset = firstNonEmpty(
                    object.optString("fromAsset", ""),
                    object.optString("sourceAsset", ""),
                    object.optString("from_account", ""),
                    object.optString("from", "")
            );
            draft.toAsset = firstNonEmpty(
                    object.optString("toAsset", ""),
                    object.optString("destinationAsset", ""),
                    object.optString("to_account", ""),
                    object.optString("to", "")
            );
            draft.discount = Math.max(0d, object.optDouble("discount", 0d));
            draft.transferFee = Math.max(0d, firstPositiveDouble(object, "transferFee", "transfer_fee", "fee", "serviceFee"));
            
            // 解析转出和转入资产ID
            draft.fromAssetId = resolveAssetId(context, draft.fromAsset, "");
            draft.toAssetId = resolveAssetId(context, draft.toAsset, "");
            
            // 转账类型强制为2，分类为"资产互转"
            draft.type = 2;
            draft.category = "资产互转";
            draft.subCategory = "";
            
            // 如果note为空，自动生成
            if (draft.note.isEmpty() && !draft.fromAsset.isEmpty() && !draft.toAsset.isEmpty()) {
                draft.note = draft.fromAsset + " -> " + draft.toAsset;
            }
            
            // 同步写入转出资产 ID，便于统一持久化
            draft.assetId = draft.fromAssetId;
        } else if (draft.type == 3 || draft.type == 4) {
            // 借入(3) / 借出(4)
            draft.category = (draft.type == 3) ? "借入" : "借出";
            draft.subCategory = "";
            String rawAsset = firstNonEmpty(
                    object.optString("asset", ""),
                    object.optString("assetName", ""),
                    object.optString("account", ""),
                    object.optString("paymentAccount", "")
            );
            draft.assetId = resolveAssetId(context, rawAsset, draft.note);
            if (draft.targetObject.isEmpty() && !draft.note.isEmpty()) {
                draft.targetObject = draft.note;
            } else if (draft.note.isEmpty() && !draft.targetObject.isEmpty()) {
                draft.note = draft.targetObject;
            }
        } else {
            // 普通记账逻辑
            String rawCategory = firstNonEmpty(
                    object.optString("category", ""),
                    object.optString("mainCategory", ""),
                    object.optString("primaryCategory", "")
            );
            String rawSubCategory = firstNonEmpty(
                    object.optString("subCategory", ""),
                    object.optString("subcategory", ""),
                    object.optString("secondaryCategory", "")
            );
            String rawAsset = firstNonEmpty(
                    object.optString("asset", ""),
                    object.optString("assetName", ""),
                    object.optString("account", ""),
                    object.optString("paymentAccount", ""),
                    object.optString("paymentMethod", ""),
                    object.optString("wallet", ""),
                    object.optString("sourceAsset", ""),
                    object.optString("destinationAsset", "")
            );

            normalizeCategories(context, draft, rawCategory, rawSubCategory);
            draft.assetId = resolveAssetId(context, rawAsset, draft.note);

            if (draft.note.isEmpty()) {
                draft.note = firstNonEmpty(rawSubCategory, rawCategory, rawAsset);
            }
            
            // 应用AI分类关键字规则
            com.example.budgetapp.util.AiCategoryRuleManager.applyRules(context, draft);
        }
        
        return draft;
    }

    private static void normalizeCategories(Context context, TransactionDraft draft, String rawCategory, String rawSubCategory) {
        List<String> primaryCategories = getAiPrimaryCategories(context, draft.type);
        String fallback = findFallbackCategory(primaryCategories);

        CategoryMatch preferredPrimary = matchPrimary(primaryCategories, rawCategory);

        // 1. 若 AI 已给出明确的一级分类（如 "医疗"、"教育"、"购物"）：
        //    只在【该一级分类内部】匹配 rawSubCategory，绝不跨大类劫持（防止 "工具" 误命中 "数码 / AI 工具"），
        //    也绝不拿 rawCategory 本身去凑二级分类（防止 "医疗" 误命中 "医疗 / 医疗器械"）。
        if (preferredPrimary != null) {
            draft.category = preferredPrimary.value;
            String matchedSub = matchSubCategory(context, preferredPrimary.value, rawSubCategory);
            draft.subCategory = matchedSub;
            return;
        }

        // 2. 仅当 AI 给出的 rawCategory 不是有效一级分类（例如直接填了二级名 "文具耗材"）时，才跨类查找二级分类
        CategoryMatch matchedSubCategory = matchSubCategoryAcrossAll(context, primaryCategories, rawSubCategory, null);
        if (matchedSubCategory == null) {
            matchedSubCategory = matchSubCategoryAcrossAll(context, primaryCategories, rawCategory, null);
        }

        if (matchedSubCategory != null) {
            draft.category = matchedSubCategory.parent;
            draft.subCategory = matchedSubCategory.value;
            return;
        }

        draft.category = fallback;
        draft.subCategory = "";
    }

    private static int resolveAssetId(Context context, String rawAsset, String note) {
        List<AssetAccount> assets = AppDatabase.getDatabase(context).assetAccountDao().getAllAssetsSync();
        List<AssetAccount> selectableAssets = new ArrayList<>();
        if (assets != null) {
            for (AssetAccount asset : assets) {
                if (asset != null && (asset.type == 0 || asset.type == 1 || asset.type == 2)) {
                    selectableAssets.add(asset);
                }
            }
        }

        String combinedHint = firstNonEmpty(rawAsset, note);
        AssetAccount matchedAsset = matchAsset(selectableAssets, combinedHint);
        if (matchedAsset != null) {
            return matchedAsset.id;
        }

        int defaultAssetId = new AssistantConfig(context).getDefaultAssetId();
        if (defaultAssetId > 0) {
            for (AssetAccount asset : selectableAssets) {
                if (asset.id == defaultAssetId) {
                    return defaultAssetId;
                }
            }
        }
        return 0;
    }

    private static AssetAccount matchAsset(List<AssetAccount> assets, String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        String normalizedRaw = normalize(raw);
        for (AssetAccount asset : assets) {
            if (asset.name != null && normalize(asset.name).equals(normalizedRaw)) {
                return asset;
            }
        }
        for (AssetAccount asset : assets) {
            if (asset.name == null) {
                continue;
            }
            String normalizedName = normalize(asset.name);
            if (normalizedRaw.contains(normalizedName) || normalizedName.contains(normalizedRaw)) {
                return asset;
            }
        }
        return null;
    }

    private static List<String> getAiPrimaryCategories(Context context, int type) {
        List<String> source = type == 1
                ? CategoryManager.getIncomeCategories(context)
                : CategoryManager.getExpenseCategories(context);
        List<String> categories = new ArrayList<>();
        if (source != null) {
            for (String category : source) {
                if (category != null && !category.trim().isEmpty()) {
                    categories.add(category.trim());
                }
            }
        }
        if (!categories.contains("其他")) {
            categories.add("其他");
        }
        return categories;
    }

    private static String findFallbackCategory(List<String> categories) {
        if (categories.contains("其他")) {
            return "其他";
        }
        if (categories.contains("自定义")) {
            return "自定义";
        }
        return categories.isEmpty() ? "其他" : categories.get(categories.size() - 1);
    }

    private static CategoryMatch matchPrimary(List<String> categories, String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        String normalizedRaw = normalize(raw);
        for (String category : categories) {
            if (normalize(category).equals(normalizedRaw)) {
                return new CategoryMatch(category, category);
            }
        }
        for (String category : categories) {
            String normalizedCategory = normalize(category);
            if (normalizedCategory.contains(normalizedRaw) || normalizedRaw.contains(normalizedCategory)) {
                return new CategoryMatch(category, category);
            }
        }
        return null;
    }

    private static CategoryMatch matchSubCategoryAcrossAll(Context context, List<String> primaryCategories, String raw, String preferredPrimary) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        if (preferredPrimary != null) {
            String matchedSub = matchSubCategory(context, preferredPrimary, raw);
            if (!matchedSub.isEmpty()) {
                return new CategoryMatch(preferredPrimary, matchedSub);
            }
        }
        for (String category : primaryCategories) {
            if ("其他".equals(category)) {
                continue;
            }
            String matchedSub = matchSubCategory(context, category, raw);
            if (!matchedSub.isEmpty()) {
                return new CategoryMatch(category, matchedSub);
            }
        }
        return null;
    }

    private static String matchSubCategory(Context context, String primaryCategory, String raw) {
        List<String> subCategories = CategoryManager.getSubCategories(context, primaryCategory);
        if (subCategories == null || raw == null || raw.trim().isEmpty()) {
            return "";
        }
        String normalizedRaw = normalize(raw);
        for (String subCategory : subCategories) {
            if (subCategory != null && normalize(subCategory).equals(normalizedRaw)) {
                return subCategory;
            }
        }
        for (String subCategory : subCategories) {
            if (subCategory == null) {
                continue;
            }
            String normalized = normalize(subCategory);
            // 仅当输入长度 >= 2 且不是过短的宽泛词时才允许模糊包含匹配，避免 "工具" 误匹配 "AI 工具"
            if (normalizedRaw.length() >= 2 && normalized.length() >= 2
                    && !"工具".equals(normalizedRaw) && !"其他".equals(normalizedRaw) && !"用品".equals(normalizedRaw)
                    && (normalized.contains(normalizedRaw) || normalizedRaw.contains(normalized))) {
                return subCategory;
            }
        }
        return "";
    }

    private static int normalizeType(Object typeValue) {
        if (typeValue instanceof Number) {
            int v = ((Number) typeValue).intValue();
            if (v >= 0 && v <= 4) return v;
            return 0;
        }
        String text = normalize(String.valueOf(typeValue));
        if (text.contains("转账") || text.contains("互转") || text.contains("transfer")) {
            return 2;
        }
        if (text.contains("借入") || text.contains("负债") || text.contains("borrow") || text.contains("liability")) {
            return 3;
        }
        if (text.contains("借出") || text.contains("出借") || text.contains("lend") || text.contains("loan")) {
            return 4;
        }
        return (text.contains("收入") || text.contains("income") || text.contains("进账")) ? 1 : 0;
    }

    private static String parseTagsField(JSONObject object, String note) {
        List<String> explicit = new ArrayList<>();
        Object rawTags = object.opt("tags");
        if (rawTags instanceof org.json.JSONArray) {
            org.json.JSONArray arr = (org.json.JSONArray) rawTags;
            for (int i = 0; i < arr.length(); i++) {
                String t = arr.optString(i, "").trim();
                if (!t.isEmpty()) explicit.add(t);
            }
        } else if (rawTags instanceof String) {
            explicit.addAll(com.example.budgetapp.util.TagManager.parseTags((String) rawTags));
        }
        List<String> merged = com.example.budgetapp.util.TagManager.mergeTagsWithRemark(explicit, note);
        return com.example.budgetapp.util.TagManager.encodeTags(merged);
    }

    private static double firstPositiveDouble(JSONObject object, String... keys) {
        for (String key : keys) {
            if (object.has(key)) {
                double val = object.optDouble(key, 0d);
                if (!Double.isNaN(val) && val > 0d) {
                    return val;
                }
            }
        }
        return 0d;
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.trim()
                .replace("：", "")
                .replace(":", "")
                .replace(",", "")
                .replace("-", "")
                .replace("_", "")
                .replace(" ", "")
                .toLowerCase(Locale.ROOT);
    }

    private static String firstNonEmpty(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return "";
    }

    private static class CategoryMatch {
        final String parent;
        final String value;

        CategoryMatch(String parent, String value) {
            this.parent = parent;
            this.value = value;
        }
    }
}
