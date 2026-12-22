package com.example.budgetapp.vector;

import android.content.Context;
import android.util.Log;

import com.example.budgetapp.util.CategoryManager;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 第二优先级：PC 端大规模中文消费与电商语料训练的轻量 MLP 分类头（assets/vector/preset_head_v1.bin，~466 KB）。
 *
 * - 复用 BgeEmbedder 的 512 维归一化向量，单次推理耗时 < 1 ms；
 * - 内置 __REJECT__ 拒识类 + 温度缩放校准，解决纯余弦相似度“单字蹭分”问题（如“热狗→宠物”）；
 * - 仅作为第二优先级兜底，绝不覆盖第一优先级（用户本机学习库与手动强纠正）。
 */
public final class PresetHeadClassifier {

    private static final String TAG = "PresetHeadClassifier";
    private static final String ASSET_PATH = "vector/preset_head_v1.bin";
    private static final String REJECT_CAT = "__REJECT__";

    private static final float REJECT_PROB_LIMIT = 0.35f;
    private static final float MIN_CAT_PROB = 0.55f;
    private static final float MIN_SUB_PROB = 0.38f;
    private static final float MIN_SUB_RATIO = 0.65f;

    private static volatile PresetHeadClassifier INSTANCE;

    private Head expenseHead;
    private Head incomeHead;
    private volatile boolean loaded = false;

    private static final class Head {
        int inDim;
        int hiddenDim;
        int numClasses;
        float temperature;
        String[] cats;
        String[] subs;
        float[] w1; // [hiddenDim * inDim]
        float[] b1; // [hiddenDim]
        float[] w2; // [numClasses * hiddenDim]
        float[] b2; // [numClasses]
    }

    private PresetHeadClassifier() {
    }

    public static PresetHeadClassifier get(Context ctx) {
        if (INSTANCE == null) {
            synchronized (PresetHeadClassifier.class) {
                if (INSTANCE == null) {
                    INSTANCE = new PresetHeadClassifier();
                }
            }
        }
        INSTANCE.ensureLoaded(ctx);
        return INSTANCE;
    }

    private void ensureLoaded(Context ctx) {
        if (loaded) return;
        synchronized (this) {
            if (loaded) return;
            try (InputStream raw = ctx.getApplicationContext().getAssets().open(ASSET_PATH);
                 DataInputStream dis = new DataInputStream(new BufferedInputStream(raw, 32768))) {
                byte[] magic = new byte[4];
                dis.readFully(magic);
                if (magic[0] != 'B' || magic[1] != 'G' || magic[2] != 'H' || magic[3] != 'D') {
                    Log.e(TAG, "Invalid BGHD magic");
                    loaded = true;
                    return;
                }
                int version = readU16LE(dis);
                int numHeads = readU16LE(dis);
                if (version != 1) {
                    Log.e(TAG, "Unsupported BGHD version: " + version);
                    loaded = true;
                    return;
                }
                for (int h = 0; h < numHeads; h++) {
                    int txType = dis.readUnsignedByte();
                    Head head = new Head();
                    head.inDim = readU16LE(dis);
                    head.hiddenDim = readU16LE(dis);
                    head.numClasses = readU16LE(dis);
                    head.temperature = Float.intBitsToFloat(readI32LE(dis));
                    if (head.temperature <= 0.05f || Float.isNaN(head.temperature)) {
                        head.temperature = 1.0f;
                    }
                    head.cats = new String[head.numClasses];
                    head.subs = new String[head.numClasses];
                    for (int c = 0; c < head.numClasses; c++) {
                        int cLen = readU16LE(dis);
                        int sLen = readU16LE(dis);
                        byte[] cb = new byte[cLen];
                        if (cLen > 0) dis.readFully(cb);
                        byte[] sb = new byte[sLen];
                        if (sLen > 0) dis.readFully(sb);
                        head.cats[c] = new String(cb, StandardCharsets.UTF_8);
                        head.subs[c] = new String(sb, StandardCharsets.UTF_8);
                    }
                    head.w1 = readF16ArrayLE(dis, head.hiddenDim * head.inDim);
                    head.b1 = readF16ArrayLE(dis, head.hiddenDim);
                    head.w2 = readF16ArrayLE(dis, head.numClasses * head.hiddenDim);
                    head.b2 = readF16ArrayLE(dis, head.numClasses);

                    if (txType == 0) {
                        expenseHead = head;
                    } else if (txType == 1) {
                        incomeHead = head;
                    }
                }
                Log.i(TAG, "Loaded preset_head_v1.bin (exp="
                        + (expenseHead != null ? expenseHead.numClasses : 0)
                        + ", inc=" + (incomeHead != null ? incomeHead.numClasses : 0) + ")");
            } catch (Throwable t) {
                Log.w(TAG, "Failed to load preset_head_v1.bin", t);
            } finally {
                loaded = true;
            }
        }
    }

    public boolean isReady(int type) {
        return (type == 1 ? incomeHead : expenseHead) != null;
    }

    public CategoryPredictor.Prediction predict(Context ctx, float[] q, int type, List<String> validCats) {
        Head head = (type == 1) ? incomeHead : expenseHead;
        if (head == null || q == null || q.length != head.inDim) {
            return null;
        }

        // 1. Hidden layer: ReLU(W1 * q + b1)
        final int H = head.hiddenDim;
        final int D = head.inDim;
        final int C = head.numClasses;
        float[] hidden = new float[H];
        float[] w1 = head.w1;
        float[] b1 = head.b1;
        for (int h = 0; h < H; h++) {
            float sum = b1[h];
            int base = h * D;
            for (int d = 0; d < D; d++) {
                sum += w1[base + d] * q[d];
            }
            hidden[h] = sum > 0f ? sum : 0f;
        }

        // 2. Output logits with calibrated temperature + Softmax
        float[] logits = new float[C];
        float[] w2 = head.w2;
        float[] b2 = head.b2;
        float invT = 1.0f / head.temperature;
        float maxLogit = -Float.MAX_VALUE;
        for (int c = 0; c < C; c++) {
            float sum = b2[c];
            int base = c * H;
            for (int h = 0; h < H; h++) {
                sum += w2[base + h] * hidden[h];
            }
            float scaled = sum * invT;
            logits[c] = scaled;
            if (scaled > maxLogit) maxLogit = scaled;
        }

        float[] probs = new float[C];
        double expSum = 0.0;
        for (int c = 0; c < C; c++) {
            double e = Math.exp(logits[c] - maxLogit);
            probs[c] = (float) e;
            expSum += e;
        }
        if (expSum <= 0.0) return null;
        float invSum = (float) (1.0 / expSum);
        for (int c = 0; c < C; c++) {
            probs[c] *= invSum;
        }

        // 3. 拒识类判定
        if (C > 0 && REJECT_CAT.equals(head.cats[0]) && probs[0] >= REJECT_PROB_LIMIT) {
            Log.d(TAG, "MLP reject: __REJECT__ prob=" + probs[0]);
            return null;
        }

        Set<String> allowed = null;
        if (validCats != null && !validCats.isEmpty()) {
            allowed = new HashSet<>(validCats);
        }

        // 4. 一级概率聚合 & 二级最优选择
        Map<String, Float> catProbMap = new HashMap<>();
        Map<String, String> bestSubMap = new HashMap<>();
        Map<String, Float> bestSubProbMap = new HashMap<>();

        for (int c = 0; c < C; c++) {
            String cat = head.cats[c];
            if (cat == null || cat.isEmpty() || REJECT_CAT.equals(cat)) continue;
            if (allowed != null && !allowed.contains(cat)) continue;
            float p = probs[c];
            Float prev = catProbMap.get(cat);
            catProbMap.put(cat, (prev == null ? 0f : prev) + p);

            Float prevSubP = bestSubProbMap.get(cat);
            if (prevSubP == null || p > prevSubP) {
                bestSubProbMap.put(cat, p);
                bestSubMap.put(cat, head.subs[c]);
            }
        }

        String bestCat = null;
        float bestCatProb = -1f;
        for (Map.Entry<String, Float> e : catProbMap.entrySet()) {
            if (e.getValue() > bestCatProb) {
                bestCatProb = e.getValue();
                bestCat = e.getKey();
            }
        }

        if (bestCat == null || bestCatProb < MIN_CAT_PROB) {
            Log.d(TAG, "MLP low confidence: best=" + bestCat + " prob=" + bestCatProb);
            return null;
        }

        CategoryPredictor.Prediction pred = new CategoryPredictor.Prediction();
        pred.category = bestCat;
        pred.score = bestCatProb;
        pred.rawSim = bestCatProb;
        pred.source = 0;
        pred.fromSeedFallback = true;
        pred.subCategory = "";
        pred.subScore = 0f;

        if (VectorConfig.predictSubEnabled(ctx) && CategoryManager.isSubCategoryEnabled(ctx)) {
            String candSub = bestSubMap.get(bestCat);
            Float candSubP = bestSubProbMap.get(bestCat);
            if (candSub != null && !candSub.isEmpty() && candSubP != null) {
                List<String> validSubs = CategoryManager.getSubCategories(ctx, bestCat);
                if (validSubs != null && validSubs.contains(candSub)
                        && (candSubP >= MIN_SUB_PROB || candSubP >= MIN_SUB_RATIO * bestCatProb)) {
                    pred.subCategory = candSub;
                    pred.subScore = candSubP;
                }
            }
        }

        return pred;
    }

    private static int readU16LE(DataInputStream dis) throws Exception {
        int b0 = dis.readUnsignedByte();
        int b1 = dis.readUnsignedByte();
        return b0 | (b1 << 8);
    }

    private static int readI32LE(DataInputStream dis) throws Exception {
        int b0 = dis.readUnsignedByte();
        int b1 = dis.readUnsignedByte();
        int b2 = dis.readUnsignedByte();
        int b3 = dis.readUnsignedByte();
        return b0 | (b1 << 8) | (b2 << 16) | (b3 << 24);
    }

    private static float[] readF16ArrayLE(DataInputStream dis, int count) throws Exception {
        byte[] buf = new byte[count * 2];
        dis.readFully(buf);
        float[] out = new float[count];
        for (int i = 0; i < count; i++) {
            int bits = (buf[i * 2] & 0xFF) | ((buf[i * 2 + 1] & 0xFF) << 8);
            out[i] = halfToFloat(bits);
        }
        return out;
    }

    private static float halfToFloat(int hbits) {
        int mant = hbits & 0x03FF;
        int exp = hbits & 0x7C00;
        if (exp == 0x7C00) {
            exp = 0x3FC00;
        } else if (exp != 0) {
            exp += 0x1C000;
            if (mant == 0 && exp > 0x1C400) {
                return Float.intBitsToFloat(((hbits & 0x8000) << 16) | (exp << 13));
            }
        } else if (mant != 0) {
            exp = 0x1C400;
            do {
                mant <<= 1;
                exp -= 0x400;
            } while ((mant & 0x0400) == 0);
            mant &= 0x03FF;
        }
        return Float.intBitsToFloat(((hbits & 0x8000) << 16) | ((exp | mant) << 13));
    }
}
