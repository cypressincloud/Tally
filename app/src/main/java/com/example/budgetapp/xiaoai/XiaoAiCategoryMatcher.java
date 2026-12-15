package com.example.budgetapp.xiaoai;

import android.content.Context;
import android.text.TextUtils;
import android.util.Log;

import com.example.budgetapp.ai.AiAccountingClient;
import com.example.budgetapp.ai.AiConfig;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.vector.CategoryPredictor;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 动态对齐小米小爱记账结果到用户当前自定义的一/二级分类树（绝不写死任何分类预设）
 *
 * 两段式极速架构：
 * 1) matchFast()：0ms 本地指纹缓存 -> 30ms 离线 ONNX 向量模型 -> 0ms 实时分类树匹配（绝不阻塞备注落库）
 * 2) alignWithUserAi()：后台异步调用用户配置的云端文本模型做语义精排（极简 Prompt + max_tokens=80）
 */
public final class XiaoAiCategoryMatcher {
    private static final String TAG = "XiaoAiCategoryMatcher";

    public static final class MatchResult {
        public String category;
        public String subCategory;
        public String remark;
        /** 标识来源：cache / vector / ai / local */
        public String source;
        /** 为 true 时表示高置信度命中（缓存或高分向量），无需再发起云端 AI 请求 */
        public boolean confident;

        public MatchResult(String category, String subCategory, String remark, String source, boolean confident) {
            this.category = category != null ? category : "";
            this.subCategory = subCategory != null ? subCategory : "";
            this.remark = remark != null ? remark : "";
            this.source = source != null ? source : "local";
            this.confident = confident;
        }
    }

    private XiaoAiCategoryMatcher() {}

    /**
     * 极速本地匹配（< 50ms，不发起任何网络请求）：
     * 缓存命中 -> 离线 BGE 向量模型 -> 用户实时分类树动态匹配
     */
    public static MatchResult matchFast(Context context, int txType, String xiaoAiCat, String rawNote) {
        boolean subEnabled = CategoryManager.isSubCategoryEnabled(context);
        Map<String, List<String>> tree = loadUserCategoryTree(context, txType, subEnabled);
        String cleanedRemark = cleanRemarkPrefix(rawNote);

        if (tree.isEmpty()) {
            String fallbackCat = !TextUtils.isEmpty(xiaoAiCat) ? xiaoAiCat : "其他";
            return new MatchResult(fallbackCat, "", cleanedRemark, "local", false);
        }

        String treeHash = computeTreeHash(txType, subEnabled, tree);
        String cacheKey = buildCacheKey(txType, xiaoAiCat, rawNote);

        // 1. 本地分类树指纹缓存（0ms）
        JSONObject cached = XiaoAiBillStore.getCachedCategoryAlignment(context, treeHash, cacheKey);
        if (cached != null) {
            String c = cached.optString("category", "");
            String sc = cached.optString("subCategory", "");
            if (isValidCategory(tree, c)) {
                String validSub = isValidSubCategory(tree, c, sc) ? sc : "";
                Log.i(TAG, "Fast hit cache: " + c + "/" + validSub);
                return new MatchResult(c, validSub, cleanedRemark, "cache", true);
            }
        }

        // 2. 离线 ONNX 文本向量模型（30~50ms，仅在具备具体备注文本时调用，避免用孤立2字分类名误判）
        if (!TextUtils.isEmpty(cleanedRemark)) {
            String queryText = buildVectorQuery(cleanedRemark, xiaoAiCat);
            if (!TextUtils.isEmpty(queryText)) {
                try {
                    CategoryPredictor.Prediction pred = CategoryPredictor.predict(context, queryText, txType);
                    if (pred != null && pred.source == 0 && isValidCategory(tree, pred.category)) {
                        String validSub = (subEnabled && isValidSubCategory(tree, pred.category, pred.subCategory))
                                ? pred.subCategory : "";
                        boolean highConf = pred.score >= 0.65f;
                        Log.i(TAG, "Fast hit vector: " + pred + " highConf=" + highConf);
                        return new MatchResult(pred.category, validSub, cleanedRemark, "vector", highConf);
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "Vector predict skipped: " + t.getMessage());
                }
            }
        }

        // 3. 实时分类树动态匹配（0ms）
        return matchLocallyAgainstUserTree(tree, subEnabled, xiaoAiCat, rawNote, cleanedRemark);
    }

    /**
     * 后台异步云端 AI 语义精排（使用极简 Prompt + max_tokens=80 压缩耗时）
     */
    public static MatchResult alignWithUserAi(Context context, int txType, String xiaoAiCat, String rawNote) {
        AiConfig aiConfig = AiConfig.load(context);
        if (aiConfig == null || !aiConfig.isTextReady()) {
            return null;
        }

        boolean subEnabled = CategoryManager.isSubCategoryEnabled(context);
        Map<String, List<String>> tree = loadUserCategoryTree(context, txType, subEnabled);
        if (tree.isEmpty()) return null;

        long t0 = System.currentTimeMillis();
        try {
            JSONObject catTreeJson = new JSONObject();
            for (Map.Entry<String, List<String>> e : tree.entrySet()) {
                JSONArray arr = new JSONArray();
                for (String s : e.getValue()) {
                    if (!TextUtils.isEmpty(s)) arr.put(s);
                }
                catTreeJson.put(e.getKey(), arr);
            }

            String systemPrompt = "从分类树选最匹配的分类并去掉备注冗余前缀，只返回紧凑JSON不要解释："
                    + "{\"c\":\"一级分类\",\"s\":\"" + (subEnabled ? "二级分类或空" : "") + "\",\"r\":\"干净备注\"}";

            String safeNote = TextUtils.isEmpty(rawNote)
                    ? ""
                    : com.example.budgetapp.ai.AiPrivacySanitizer.sanitizeForCloudAi(rawNote);
            String userContent = (txType == 1 ? "收入" : "支出")
                    + "|参考:" + (TextUtils.isEmpty(xiaoAiCat) ? "" : xiaoAiCat)
                    + "|备注:" + safeNote
                    + "|树:" + catTreeJson;

            AiAccountingClient client = new AiAccountingClient();
            client.setConfig(aiConfig);
            String reply = client.completeTextFast(systemPrompt, userContent, 80);
            JSONObject obj = extractJsonObject(reply);
            if (obj == null) return null;

            String cat = obj.optString("c", obj.optString("category", "")).trim();
            String sub = subEnabled ? obj.optString("s", obj.optString("subCategory", "")).trim() : "";
            String remark = obj.optString("r", obj.optString("remark", "")).trim();

            if (!isValidCategory(tree, cat)) {
                Log.w(TAG, "AI returned invalid category: " + cat);
                return null;
            }
            if (!isValidSubCategory(tree, cat, sub)) {
                sub = "";
            }
            if (TextUtils.isEmpty(remark)) {
                remark = cleanRemarkPrefix(rawNote);
            }

            String treeHash = computeTreeHash(txType, subEnabled, tree);
            String cacheKey = buildCacheKey(txType, xiaoAiCat, rawNote);
            XiaoAiBillStore.putCachedCategoryAlignment(context, treeHash, cacheKey, cat, sub);

            Log.i(TAG, "Async AI aligned in " + (System.currentTimeMillis() - t0) + "ms: "
                    + cat + "/" + sub + " remark=" + remark);
            return new MatchResult(cat, sub, remark, "ai", true);
        } catch (Throwable t) {
            Log.w(TAG, "alignWithUserAi failed in " + (System.currentTimeMillis() - t0) + "ms: " + t.getMessage());
            return null;
        }
    }

    private static Map<String, List<String>> loadUserCategoryTree(Context context, int txType, boolean subEnabled) {
        List<String> parents = (txType == 1)
                ? CategoryManager.getIncomeCategories(context)
                : CategoryManager.getExpenseCategories(context);
        if (parents == null) parents = new ArrayList<>();

        Map<String, List<String>> tree = new LinkedHashMap<>();
        for (String parent : parents) {
            if (TextUtils.isEmpty(parent)) continue;
            List<String> subs = subEnabled ? CategoryManager.getSubCategories(context, parent) : new ArrayList<>();
            tree.put(parent, subs != null ? subs : new ArrayList<>());
        }
        return tree;
    }

    private static String buildVectorQuery(String cleanedRemark, String xiaoAiCat) {
        String r = cleanedRemark != null ? cleanedRemark.trim() : "";
        String c = xiaoAiCat != null ? xiaoAiCat.trim() : "";
        if (!r.isEmpty() && !c.isEmpty()) return r + " " + c;
        return !r.isEmpty() ? r : c;
    }

    private static MatchResult matchLocallyAgainstUserTree(Map<String, List<String>> tree, boolean subEnabled,
                                                           String xiaoAiCat, String rawNote, String cleanedRemark) {
        String catHint = xiaoAiCat != null ? xiaoAiCat.trim() : "";
        String noteHint = rawNote != null ? rawNote.trim() : "";

        // 1. 精确匹配二级分类
        if (subEnabled && !catHint.isEmpty()) {
            for (Map.Entry<String, List<String>> e : tree.entrySet()) {
                for (String sub : e.getValue()) {
                    if (catHint.equals(sub)) {
                        return new MatchResult(e.getKey(), sub, cleanedRemark, "local", false);
                    }
                }
            }
        }

        // 2. 精确匹配一级分类
        if (!catHint.isEmpty() && tree.containsKey(catHint)) {
            return new MatchResult(catHint, "", cleanedRemark, "local", false);
        }

        // 3. 动态子串匹配
        String combined = (catHint + " " + noteHint).trim();
        if (subEnabled && !combined.isEmpty()) {
            for (Map.Entry<String, List<String>> e : tree.entrySet()) {
                for (String sub : e.getValue()) {
                    if (!TextUtils.isEmpty(sub) && (combined.contains(sub) || (!catHint.isEmpty() && sub.contains(catHint)))) {
                        return new MatchResult(e.getKey(), sub, cleanedRemark, "local", false);
                    }
                }
            }
        }
        if (!combined.isEmpty()) {
            for (String parent : tree.keySet()) {
                if (combined.contains(parent) || (!catHint.isEmpty() && parent.contains(catHint))) {
                    return new MatchResult(parent, "", cleanedRemark, "local", false);
                }
            }
        }

        // 4. 兜底：用户当前分类列表最后一项
        String fallback = "";
        for (String parent : tree.keySet()) {
            fallback = parent;
        }
        return new MatchResult(fallback, "", cleanedRemark, "local", false);
    }

    private static boolean isValidCategory(Map<String, List<String>> tree, String category) {
        return !TextUtils.isEmpty(category) && tree.containsKey(category);
    }

    private static boolean isValidSubCategory(Map<String, List<String>> tree, String category, String subCategory) {
        if (TextUtils.isEmpty(subCategory)) return true;
        List<String> subs = tree.get(category);
        return subs != null && subs.contains(subCategory);
    }

    private static String cleanRemarkPrefix(String rawNote) {
        if (TextUtils.isEmpty(rawNote)) return "";
        String trimmed = rawNote.trim();
        int dash = trimmed.indexOf('-');
        if (dash > 0 && dash <= 6 && dash + 1 < trimmed.length()) {
            String rest = trimmed.substring(dash + 1).trim();
            if (!rest.isEmpty()) {
                return rest;
            }
        }
        return trimmed;
    }

    private static JSONObject extractJsonObject(String text) {
        if (TextUtils.isEmpty(text)) return null;
        String s = text.trim();
        int start = s.indexOf('{');
        int end = s.lastIndexOf('}');
        if (start >= 0 && end > start) {
            try {
                return new JSONObject(s.substring(start, end + 1));
            } catch (Exception ignored) {}
        }
        return null;
    }

    private static String buildCacheKey(int txType, String xiaoAiCat, String rawNote) {
        String c = xiaoAiCat != null ? xiaoAiCat.trim() : "";
        String n = rawNote != null ? rawNote.trim() : "";
        if (n.length() > 40) n = n.substring(0, 40);
        return txType + "|" + c + "|" + n;
    }

    private static String computeTreeHash(int txType, boolean subEnabled, Map<String, List<String>> tree) {
        StringBuilder sb = new StringBuilder();
        sb.append(txType).append('|').append(subEnabled).append('|');
        for (Map.Entry<String, List<String>> e : tree.entrySet()) {
            sb.append(e.getKey()).append(':');
            for (String s : e.getValue()) {
                sb.append(s).append(',');
            }
            sb.append(';');
        }
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(sb.toString().getBytes());
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            return String.valueOf(sb.toString().hashCode());
        }
    }
}
