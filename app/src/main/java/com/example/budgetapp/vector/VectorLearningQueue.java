package com.example.budgetapp.vector;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.CategoryVector;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 学习入队器（需求文档 FR-5.5 / FR-5.7 / FR-6）。
 *
 * 记账保存、应用内改分类、删除账单都往这里投递，由单线程异步消费：
 *   - 队列持久化在 SharedPreferences，进程被杀不丢
 *   - 60 秒内同文本只入队一次，避免无障碍高频触发造成重复学习
 *   - 任何失败都静默，绝不影响记账主流程
 */
public final class VectorLearningQueue {

    private static final String TAG = "VectorLearningQueue";
    private static final String PREF = "vector_queue_prefs";
    private static final String KEY_PENDING = "pending";
    private static final int MAX_PENDING = 200;

    private static volatile VectorLearningQueue INSTANCE;

    private final Context ctx;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "vector-learn");
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });

    /** 最近入队的文本 hash → 时间戳 */
    private final Map<String, Long> recent = new HashMap<>();

    private VectorLearningQueue(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    public static VectorLearningQueue get(Context ctx) {
        if (INSTANCE == null) {
            synchronized (VectorLearningQueue.class) {
                if (INSTANCE == null) {
                    INSTANCE = new VectorLearningQueue(ctx);
                }
            }
        }
        return INSTANCE;
    }

    /** 一条待学习样本 */
    public static final class Sample {
        public String note;
        public int type;
        public String category;
        public String subCategory;
        public int source;
        public int transactionId;
        /** 系统当时建议的分类，用于判断用户是否修正 */
        public String suggestedCategory;
        public String suggestedSub;

        public Sample(String note, int type, String category, String subCategory,
                      int source, int transactionId) {
            this.note = note;
            this.type = type;
            this.category = category;
            this.subCategory = subCategory;
            this.source = source;
            this.transactionId = transactionId;
        }

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("n", note == null ? "" : note);
                o.put("t", type);
                o.put("c", category == null ? "" : category);
                o.put("s", subCategory == null ? "" : subCategory);
                o.put("src", source);
                o.put("tx", transactionId);
                o.put("sc", suggestedCategory == null ? "" : suggestedCategory);
                o.put("ss", suggestedSub == null ? "" : suggestedSub);
            } catch (Exception ignored) {
            }
            return o;
        }

        static Sample fromJson(JSONObject o) {
            Sample s = new Sample(o.optString("n"), o.optInt("t"), o.optString("c"),
                    o.optString("s"), o.optInt("src"), o.optInt("tx"));
            s.suggestedCategory = o.optString("sc");
            s.suggestedSub = o.optString("ss");
            return s;
        }
    }

    // ==================== 投递 ====================

    /** 保存账单后调用 */
    public void enqueueSaved(String note, int type, String category, String subCategory,
                             int source, int transactionId,
                             String suggestedCategory, String suggestedSub) {
        if (!VectorConfig.isEnabled(ctx)) return;
        if (type != 0 && type != 1) return;
        try {
            Sample s = new Sample(note, type, category, subCategory, source, transactionId);
            s.suggestedCategory = suggestedCategory;
            s.suggestedSub = suggestedSub;
            submit(s);
        } catch (Throwable e) {
            Log.w(TAG, "enqueue failed", e);
        }
    }

    /** 应用内修改分类后调用（FR-6） */
    public void enqueueRelabel(int transactionId, String note, int type,
                               String category, String subCategory, boolean textChanged) {
        if (!VectorConfig.isEnabled(ctx)) return;
        if (type != 0 && type != 1) return;
        worker.execute(() -> {
            try {
                AppDatabase db = AppDatabase.getDatabase(ctx);
                List<CategoryVector> olds = db.categoryVectorDao().findAllByTransactionId(transactionId);
                String core = TextNormalizer.clean(note);
                if (!TextNormalizer.isUsable(core)) {
                    if (olds != null) {
                        for (CategoryVector v : olds) db.categoryVectorDao().deleteById(v.id);
                    }
                    CategoryVectorStore.get(ctx).invalidate(type);
                    return;
                }
                String sub = subCategory == null ? "" : subCategory;
                String hash = CategoryVectorStore.sha1(core);
                long now = System.currentTimeMillis();
                double strongWeight = VectorConfig.weightForSource(CategoryVector.SOURCE_MANUAL_FIX);

                // 【强纠正】先清除本机库中同文本 hash 但指向旧分类的冲突样本，避免旧弱样本与新纠正打架
                db.categoryVectorDao().deleteConflictingByHash(hash, type, category, sub);

                if (olds != null && !olds.isEmpty()) {
                    CategoryVector v = olds.get(0);
                    boolean labelChanged = !eq(v.category, category) || !eq(v.subCategory, sub);
                    if (textChanged) {
                        float[] vec = BgeEmbedder.get(ctx).embedSync(core);
                        if (vec == null) return;
                        db.categoryVectorDao().relabel(v.id, category, sub,
                                strongWeight, CategoryVector.SOURCE_MANUAL_FIX,
                                VectorCodec.encode(vec), now);
                        db.categoryVectorDao().boostStrongCorrection(v.id, strongWeight,
                                CategoryVector.SOURCE_MANUAL_FIX, 3, now);
                    } else if (labelChanged) {
                        // 只改标签：不重算 embedding（FR-6.2b），直接提升为强纠正高权重样本
                        if (!eq(v.category, category)) {
                            db.categoryVectorDao().relabel(v.id, category, sub,
                                    strongWeight, CategoryVector.SOURCE_MANUAL_FIX, v.vector, now);
                        } else {
                            db.categoryVectorDao().relabelSubOnly(v.id, sub,
                                    strongWeight, CategoryVector.SOURCE_MANUAL_FIX, now);
                        }
                        db.categoryVectorDao().boostStrongCorrection(v.id, strongWeight,
                                CategoryVector.SOURCE_MANUAL_FIX, 3, now);
                    }
                    CategoryVectorStore.get(ctx).invalidate(type);
                } else {
                    // 原本没有本机样本（例如该笔账单由内置预训练库命中或历史账单）→ 直接写入高权重强纠正样本，彻底压制预训练默认分类
                    CategoryVector exist = db.categoryVectorDao().find(hash, type, category, sub);
                    if (exist != null) {
                        db.categoryVectorDao().boostStrongCorrection(exist.id, strongWeight,
                                CategoryVector.SOURCE_MANUAL_FIX, 3, now);
                        CategoryVectorStore.get(ctx).invalidate(type);
                    } else {
                        float[] vec = BgeEmbedder.get(ctx).embedSync(core);
                        if (vec == null) return;
                        CategoryVector nv = new CategoryVector(hash, note, core, type, category, sub,
                                VectorCodec.encode(vec), strongWeight,
                                CategoryVector.SOURCE_MANUAL_FIX, VectorConfig.modelVersion(ctx), now);
                        nv.transactionId = transactionId;
                        nv.hitCount = 3;
                        CategoryVectorStore.get(ctx).addOrMerge(ctx, nv);
                    }
                }
            } catch (Throwable e) {
                Log.w(TAG, "relabel failed", e);
            }
        });
    }

    /** 账单被删除后调用（FR-6.5） */
    public void enqueueDelete(int transactionId) {
        if (transactionId <= 0) return;
        worker.execute(() -> {
            try {
                AppDatabase.getDatabase(ctx).categoryVectorDao().deleteByTransactionId(transactionId);
                CategoryVectorStore.get(ctx).invalidateAll();
            } catch (Throwable e) {
                Log.w(TAG, "delete sample failed", e);
            }
        });
    }

    // ==================== 消费 ====================

    private void submit(Sample s) {
        String core = TextNormalizer.clean(s.note);
        if (!TextNormalizer.isUsable(core)) return;
        String hash = CategoryVectorStore.sha1(core);

        synchronized (recent) {
            Long last = recent.get(hash);
            long now = System.currentTimeMillis();
            if (last != null && now - last < VectorConfig.LEARN_DEDUP_WINDOW_MS) {
                return;
            }
            recent.put(hash, now);
            if (recent.size() > 500) {
                long cutoff = now - VectorConfig.LEARN_DEDUP_WINDOW_MS;
                recent.entrySet().removeIf(e -> e.getValue() < cutoff);
            }
        }

        persist(s);
        worker.execute(this::drain);
    }

    private void persist(Sample s) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            JSONArray arr = new JSONArray(sp.getString(KEY_PENDING, "[]"));
            if (arr.length() >= MAX_PENDING) {
                return;
            }
            arr.put(s.toJson());
            sp.edit().putString(KEY_PENDING, arr.toString()).apply();
        } catch (Throwable e) {
            Log.w(TAG, "persist failed", e);
        }
    }

    /** 进程重启后把遗留队列继续消费 */
    public void resumePending() {
        worker.execute(this::drain);
    }

    private void drain() {
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY_PENDING, "[]");
            JSONArray arr = new JSONArray(raw);
            if (arr.length() == 0) return;

            BgeEmbedder embedder = BgeEmbedder.get(ctx);
            if (!embedder.isReady()) {
                embedder.warmUpAsync();
                return; // 模型未就绪，保留队列等下次
            }

            JSONArray remain = new JSONArray();
            int ok = 0;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Sample s = Sample.fromJson(o);
                boolean done = process(embedder, s);
                if (done) ok++; else remain.put(o);
            }
            sp.edit().putString(KEY_PENDING, remain.toString()).apply();
            if (ok > 0) {
                Log.i(TAG, "learned " + ok + " samples, " + remain.length() + " pending");
                CategoryVectorStore.get(ctx).trimToLimit(VectorConfig.MAX_SAMPLES);
            }
        } catch (Throwable e) {
            Log.w(TAG, "drain failed", e);
        }
    }

    private boolean process(BgeEmbedder embedder, Sample s) {
        StringBuilder core = new StringBuilder();
        SampleFilter.Reason reason = SampleFilter.check(ctx, s.note, s.category, s.type, core);
        if (reason != SampleFilter.Reason.OK) {
            return true; // 无效样本直接丢弃，不再重试
        }
        String sub = SampleFilter.normalizeSub(ctx, s.category, s.subCategory);
        float[] vec = embedder.embedSync(core.toString());
        if (vec == null) return false; // 推理失败，留待重试

        CategoryVector v = new CategoryVector(
                CategoryVectorStore.sha1(core.toString()),
                s.note, core.toString(), s.type, s.category, sub,
                VectorCodec.encode(vec),
                VectorConfig.weightForSource(s.source),
                s.source, VectorConfig.modelVersion(ctx),
                System.currentTimeMillis());
        v.transactionId = s.transactionId;

        CategoryVectorStore.get(ctx).addOrMerge(ctx, v);
        return true;
    }

    private static boolean eq(String a, String b) {
        return (a == null ? "" : a).equals(b == null ? "" : b);
    }
}
