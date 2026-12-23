package com.example.budgetapp.vector;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 向量分类的全部可调参数。
 * 参数含义与默认值见需求文档附录 A，改动前请同步文档。
 */
public final class VectorConfig {

    private static final String PREF = "app_prefs";

    public static final String KEY_ENABLED = "vector_category_enabled";
    public static final String KEY_MODEL_READY = "vector_model_ready";
    public static final String KEY_MODEL_VERSION = "vector_model_version";
    public static final String KEY_HIGH = "vector_high_threshold";
    public static final String KEY_LOW = "vector_low_threshold";
    public static final String KEY_SUB_HIGH = "vector_sub_high_threshold";
    public static final String KEY_SUB_LOW = "vector_sub_low_threshold";
    public static final String KEY_ALPHA = "vector_anchor_alpha";
    public static final String KEY_GAMMA = "vector_parent_gamma";
    public static final String KEY_TOPK = "vector_top_k";
    public static final String KEY_PREDICT_SUB = "vector_predict_sub_enabled";
    public static final String KEY_LEARN_LOCAL_TX = "vector_learn_local_tx";
    public static final String KEY_LEARN_BG_SAVE = "vector_learn_background_save";
    public static final String KEY_LAST_LEARN = "vector_last_learn_time";
    public static final String KEY_PRESET_SEED_ENABLED = "vector_preset_seed_enabled";

    /** 当前模型版本标识，写入每条向量用于失效判定 */
    public static final String MODEL_VERSION = "bge-small-zh-v1.5-int8-v1";
    public static final String MODEL_ASSET = "vector/bge-small-zh-v1.5-int8.onnx";
    public static final String VOCAB_ASSET = "vector/vocab.txt";
    public static final String PRESET_SEED_ASSET = "vector/preset_seeds_v1.bin";
    public static final int EMBED_DIM = 512;

    /** 核心文本最短长度，小于该值视为无效样本 */
    public static final int MIN_TEXT_LEN = 2;
    /** 核心文本截断长度 */
    public static final int MAX_TEXT_LEN = 64;
    /** 样本上限，超出按 LRU 淘汰 */
    public static final int MAX_SAMPLES = 20000;
    /** 预测超时（毫秒），超时直接走兜底 */
    public static final long PREDICT_TIMEOUT_MS = 350L;
    /** 同文本学习去重窗口（毫秒） */
    public static final long LEARN_DEDUP_WINDOW_MS = 60_000L;

    private VectorConfig() {
    }

    private static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context c) {
        return p(c).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context c, boolean v) {
        p(c).edit().putBoolean(KEY_ENABLED, v).apply();
    }

    public static boolean isModelReady(Context c) {
        return p(c).getBoolean(KEY_MODEL_READY, false);
    }

    public static void setModelReady(Context c, boolean v) {
        p(c).edit().putBoolean(KEY_MODEL_READY, v).apply();
    }

    public static String modelVersion(Context c) {
        return p(c).getString(KEY_MODEL_VERSION, MODEL_VERSION);
    }

    public static float high(Context c) {
        return p(c).getFloat(KEY_HIGH, 0.50f);
    }

    public static float low(Context c) {
        return p(c).getFloat(KEY_LOW, 0.38f);
    }

    public static float subHigh(Context c) {
        return p(c).getFloat(KEY_SUB_HIGH, 0.50f);
    }

    public static float subLow(Context c) {
        return p(c).getFloat(KEY_SUB_LOW, 0.42f);
    }

    public static float alpha(Context c) {
        return p(c).getFloat(KEY_ALPHA, 0.35f);
    }

    public static float gamma(Context c) {
        return p(c).getFloat(KEY_GAMMA, 0.25f);
    }

    public static int topK(Context c) {
        return p(c).getInt(KEY_TOPK, 5);
    }

    public static boolean predictSubEnabled(Context c) {
        return p(c).getBoolean(KEY_PREDICT_SUB, true);
    }

    public static void setPredictSubEnabled(Context c, boolean v) {
        p(c).edit().putBoolean(KEY_PREDICT_SUB, v).apply();
    }

    public static boolean learnLocalTx(Context c) {
        return p(c).getBoolean(KEY_LEARN_LOCAL_TX, true);
    }

    public static void setLearnLocalTx(Context c, boolean v) {
        p(c).edit().putBoolean(KEY_LEARN_LOCAL_TX, v).apply();
    }

    public static boolean learnBackgroundSave(Context c) {
        return p(c).getBoolean(KEY_LEARN_BG_SAVE, true);
    }

    public static void setLearnBackgroundSave(Context c, boolean v) {
        p(c).edit().putBoolean(KEY_LEARN_BG_SAVE, v).apply();
    }

    public static boolean isPresetSeedEnabled(Context c) {
        return p(c).getBoolean(KEY_PRESET_SEED_ENABLED, true);
    }

    public static void setPresetSeedEnabled(Context c, boolean v) {
        p(c).edit().putBoolean(KEY_PRESET_SEED_ENABLED, v).apply();
    }

    public static long lastLearnTime(Context c) {
        return p(c).getLong(KEY_LAST_LEARN, 0L);
    }

    public static void setLastLearnTime(Context c, long t) {
        p(c).edit().putLong(KEY_LAST_LEARN, t).apply();
    }

    /** 各来源对应的样本权重（见需求文档附录 A） */
    public static double weightForSource(int source) {
        switch (source) {
            case com.example.budgetapp.database.CategoryVector.SOURCE_A11Y_STRONG:
                return 1.0;
            case com.example.budgetapp.database.CategoryVector.SOURCE_A11Y_WEAK:
                return 0.8;
            case com.example.budgetapp.database.CategoryVector.SOURCE_BACKGROUND:
                return 0.5;
            case com.example.budgetapp.database.CategoryVector.SOURCE_MANUAL_FIX:
                return 1.2;
            default:
                return 0.8;
        }
    }
}
