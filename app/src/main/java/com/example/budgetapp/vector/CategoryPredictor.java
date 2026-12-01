package com.example.budgetapp.vector;

import android.content.Context;
import android.util.Log;

import com.example.budgetapp.database.CategoryVector;
import com.example.budgetapp.util.CategoryManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 层级联合打分（需求文档 FR-4）。
 *
 * 候选集是 (一级, 二级) 二元组，一级与二级分别判定：
 *   一级分 = γ × 一级锚点 + (1-γ) × 该一级下所有二级样本的最高分
 *   二级分 = β × 二级锚点 + (1-β) × 样本分,  β 随样本数衰减
 *
 * 一级未达阈值 → 整体走兜底，二级留空（D10：宁空不猜）。
 */
public final class CategoryPredictor {

    private static final String TAG = "CategoryPredictor";

    /** "自定义" 是 UI 占位分类，不作为预测目标 */
    private static final String PLACEHOLDER = "自定义";

    public static final class Prediction {
        public String category;
        public String subCategory;
        public float score;
        public float subScore;
        /** 0=向量 1=兜底 */
        public int source;

        @Override
        public String toString() {
            return category + (subCategory == null || subCategory.isEmpty() ? "" : " > " + subCategory)
                    + " (" + String.format("%.3f", score) + "/" + String.format("%.3f", subScore) + ")";
        }
    }

    private CategoryPredictor() {
    }

    /**
     * 是否具备预测条件。
     *
     * **注意：这里绝对不能查数据库。** 本方法会被无障碍的 showConfirmWindow 调用，
     * 而它在主线程执行；Room 默认禁止主线程访问，会抛异常并导致永远走兜底分类。
     * 向量库是否有样本，交给后台线程里的 {@link #predict} 判断。
     */
    public static boolean isAvailable(Context ctx) {
        try {
            if (!VectorConfig.isEnabled(ctx)) return false;
            BgeEmbedder embedder = BgeEmbedder.get(ctx);
            if (!embedder.isReady()) {
                // 顺手预热，下次记账就能用上
                embedder.warmUpAsync();
                return false;
            }
            return true;
        } catch (Throwable e) {
            Log.w(TAG, "isAvailable check failed", e);
            return false;
        }
    }

    /**
     * 预测。任何异常或条件不足都返回 null，调用方走兜底分类。
     * 必须在后台线程调用（内部含推理，最多阻塞 PREDICT_TIMEOUT_MS）。
     */
    public static Prediction predict(Context ctx, String rawText, int type) {
        if (type != 0 && type != 1) return null;
        try {
            if (!VectorConfig.isEnabled(ctx)) return null;

            String core = TextNormalizer.clean(rawText);
            if (!TextNormalizer.isUsable(core)) return null;

            BgeEmbedder embedder = BgeEmbedder.get(ctx);
            if (!embedder.isReady()) {
                embedder.warmUpAsync();
                return null;
            }

            float[] q = embedder.embedWithTimeout(core, VectorConfig.PREDICT_TIMEOUT_MS);
            if (q == null) {
                Log.w(TAG, "embed timeout/unavailable, fallback");
                return null;
            }

            CategoryVectorStore store = CategoryVectorStore.get(ctx);
            CategoryVectorStore.Index idx = store.index(ctx, type);
            if (idx.size == 0) return null;

            List<String> cats = (type == 1)
                    ? CategoryManager.getIncomeCategories(ctx)
                    : CategoryManager.getExpenseCategories(ctx);

            return decide(ctx, store, idx, q, type, cats);
        } catch (Throwable e) {
            Log.e(TAG, "predict failed", e);
            return null;
        }
    }

    private static Prediction decide(Context ctx, CategoryVectorStore store,
                                     CategoryVectorStore.Index idx, float[] q,
                                     int type, List<String> cats) {
        float alpha = VectorConfig.alpha(ctx);
        float gamma = VectorConfig.gamma(ctx);
        float tHigh = VectorConfig.high(ctx);
        float tLow = VectorConfig.low(ctx);

        // ---------- 1. 细分类样本分 ----------
        Map<String, Float> pairScore = new HashMap<>();   // key: cat|sub
        Map<String, Integer> pairCount = new HashMap<>();
        for (int i = 0; i < idx.size; i++) {
            String cat = idx.cats[i];
            String sub = idx.subs[i];
            float sim = CategoryVectorStore.dot(idx.vectors[i], q);
            if (sim < 0) sim = 0;
            double pop = 1.0 + 0.1 * Math.log(1.0 + Math.max(0, idx.hits[i]));
            float s = (float) (sim * sim * idx.weights[i] * pop);
            String key = cat + "|" + sub;
            Float old = pairScore.get(key);
            if (old == null || s > old) pairScore.put(key, s);
            Integer c = pairCount.get(key);
            pairCount.put(key, c == null ? 1 : c + 1);
        }

        // ---------- 2. 一级聚合 ----------
        Map<String, Float> parentSample = new HashMap<>();
        for (Map.Entry<String, Float> e : pairScore.entrySet()) {
            String cat = e.getKey().substring(0, e.getKey().indexOf('|'));
            Float old = parentSample.get(cat);
            if (old == null || e.getValue() > old) parentSample.put(cat, e.getValue());
        }

        String bestCat = null;
        float bestCatScore = -1f;
        String secondCat = null;
        float secondCatScore = -1f;

        List<String> candidates = new ArrayList<>();
        if (cats != null) {
            for (String c : cats) {
                if (c == null || c.isEmpty() || PLACEHOLDER.equals(c)) continue;
                candidates.add(c);
            }
        }

        for (String cat : candidates) {
            Float ps = parentSample.get(cat);
            float samplePart = ps == null ? 0f : ps;

            float[] anchor = store.anchor(ctx, type, cat, "");
            float score;
            if (anchor != null) {
                float anchorScore = dotNormalized(anchor, q);
                if (anchorScore < 0) anchorScore = 0;
                if (samplePart <= 0f) {
                    // 该分类一条样本都没有 → 纯锚点零样本分类。
                    // 不能套用 γ 加权，否则 0.25×anchor 会被直接打到阈值以下。
                    score = anchorScore * 0.9f;
                } else {
                    score = gamma * anchorScore + (1 - gamma) * samplePart;
                }
            } else {
                score = samplePart;
            }

            if (score > bestCatScore) {
                secondCatScore = bestCatScore;
                secondCat = bestCat;
                bestCatScore = score;
                bestCat = cat;
            } else if (score > secondCatScore) {
                secondCatScore = score;
                secondCat = cat;
            }
        }

        if (bestCat == null || bestCatScore <= 0) return null;

        // ---------- 3. 一级阈值判定 ----------
        boolean catAccepted;
        if (bestCatScore >= tHigh) {
            catAccepted = true;
        } else if (bestCatScore >= tLow && (bestCatScore - Math.max(0, secondCatScore)) >= 0.05f) {
            catAccepted = true;
        } else {
            catAccepted = false;
        }

        if (!catAccepted) {
            Log.d(TAG, "reject: best=" + bestCat + " " + bestCatScore + " second=" + secondCat + " " + secondCatScore);
            return null;
        }

        Prediction p = new Prediction();
        p.category = bestCat;
        p.score = bestCatScore;
        p.source = 0;

        // ---------- 4. 二级判定 ----------
        p.subCategory = "";
        p.subScore = 0f;

        if (!VectorConfig.predictSubEnabled(ctx) || !CategoryManager.isSubCategoryEnabled(ctx)) {
            return p;
        }

        List<String> subs = CategoryManager.getSubCategories(ctx, bestCat);
        if (subs == null || subs.isEmpty()) {
            return p;
        }

        float tSubHigh = VectorConfig.subHigh(ctx);
        float tSubLow = VectorConfig.subLow(ctx);

        String bestSub = null;
        float bestSubScore = -1f;
        String secondSub = null;
        float secondSubScore = -1f;

        for (String sub : subs) {
            if (sub == null || sub.isEmpty()) continue;
            String key = bestCat + "|" + sub;
            Float ps = pairScore.get(key);
            float samplePart = ps == null ? 0f : ps;
            Integer cntObj = pairCount.get(key);
            int cnt = cntObj == null ? 0 : cntObj;

            float[] anchor = store.anchor(ctx, type, bestCat, sub);
            float beta = alpha * Math.min(1f, 3f / (1f + cnt));
            float score;
            if (anchor != null) {
                float anchorScore = dotNormalized(anchor, q);
                if (anchorScore < 0) anchorScore = 0;
                if (cnt == 0) {
                    // 零样本细分类：纯锚点，不能套 β 加权（否则只剩 0.35×anchor）
                    score = anchorScore * 0.85f;
                } else {
                    score = beta * anchorScore + (1 - beta) * samplePart;
                }
            } else {
                score = samplePart;
            }

            // 小样本补偿：样本 < 5 时降权，避免 1 条样本的细分类被过度放大
            if (cnt > 0 && cnt < 5) {
                score *= (float) (1.0 / Math.sqrt(cnt));
            }

            if (score > bestSubScore) {
                secondSubScore = bestSubScore;
                secondSub = bestSub;
                bestSubScore = score;
                bestSub = sub;
            } else if (score > secondSubScore) {
                secondSubScore = score;
                secondSub = sub;
            }
        }

        if (bestSub == null || bestSubScore <= 0) return p;

        boolean subAccepted;
        if (bestSubScore >= tSubHigh) {
            subAccepted = true;
        } else if (bestSubScore >= tSubLow && (bestSubScore - Math.max(0, secondSubScore)) >= 0.06f) {
            // margin 0.06 来自实测：二级误差多为"高置信错误"（同一商户堂食/外卖标签矛盾），
            // 提高阈值只能牺牲覆盖率、换不来精确率，所以这里只做小幅领先约束。
            subAccepted = true;
        } else {
            subAccepted = false;
        }

        if (subAccepted) {
            p.subCategory = bestSub;
            p.subScore = bestSubScore;
        } else {
            Log.d(TAG, "sub reject: " + bestSub + " " + bestSubScore + " vs " + secondSub + " " + secondSubScore);
        }
        return p;
    }

    private static float dotNormalized(float[] a, float[] b) {
        int n = Math.min(a.length, b.length);
        float sum = 0;
        for (int i = 0; i < n; i++) sum += a[i] * b[i];
        return sum;
    }
}
