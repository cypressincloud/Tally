package com.example.budgetapp.vector;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.CategoryVector;
import com.example.budgetapp.database.Transaction;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 批量学习流水线（需求文档 FR-8 / FR-9）。
 *
 * 阶段划分（对应进度条）：
 *   0 解析      0% ~ 10%
 *   1 清洗去重  10% ~ 20%
 *   2 向量化    20% ~ 95%
 *   3 落库统计  95% ~ 100%
 */
public final class VectorLearningPipeline {

    private static final String TAG = "VectorLearningPipeline";

    public static final int STAGE_PARSE = 0;
    public static final int STAGE_CLEAN = 1;
    public static final int STAGE_EMBED = 2;
    public static final int STAGE_STORE = 3;

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "vector-pipeline");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);
    private static volatile boolean cancelled = false;

    private VectorLearningPipeline() {
    }

    public static boolean isRunning() {
        return RUNNING.get();
    }

    public static void cancel() {
        cancelled = true;
    }

    public interface Listener {
        void onStage(int stage, String label);

        void onProgress(int done, int total);

        void onFinished(LearnResult r);

        void onError(String msg);
    }

    public static final class LearnResult {
        public int parsed;
        public int kept;
        public int deduped;
        public int categoryCount;
        public int pairCount;
        public long costMs;
        public final Map<SampleFilter.Reason, Integer> skipped = new EnumMap<>(SampleFilter.Reason.class);

        public int skippedTotal() {
            int n = 0;
            for (Integer v : skipped.values()) n += v;
            return n;
        }

        public void addSkip(SampleFilter.Reason r) {
            Integer v = skipped.get(r);
            skipped.put(r, v == null ? 1 : v + 1);
        }

        public String summary() {
            StringBuilder sb = new StringBuilder();
            sb.append("成功 ").append(kept).append(" 条");
            if (deduped > 0) sb.append("（含去重合并 ").append(deduped).append("）");
            sb.append(" · 跳过 ").append(skippedTotal()).append(" 条");
            sb.append(" · ").append(categoryCount).append(" 个分类 / ")
                    .append(pairCount).append(" 个细分类");
            sb.append(" · 耗时 ").append(costMs / 1000.0).append(" 秒");
            return sb.toString();
        }
    }

    /** 一条待处理记录 */
    private static final class Item {
        String note;
        int type;
        String category;
        String sub;
        int transactionId;
    }

    // ==================== 本机账单 ====================

    public static void startLocal(Context ctx, Listener listener) {
        start(ctx, listener, true, null);
    }

    // ==================== CSV ====================

    public static void startCsv(Context ctx, Uri uri, Listener listener) {
        start(ctx, listener, false, uri);
    }

    private static void start(Context ctx, Listener listener, boolean fromLocal, Uri csvUri) {
        if (!RUNNING.compareAndSet(false, true)) {
            post(() -> {
                if (listener != null) listener.onError("已有学习任务在进行中");
            });
            return;
        }
        cancelled = false;
        final Context app = ctx.getApplicationContext();
        EXEC.execute(() -> {
            LearnResult result = new LearnResult();
            long t0 = System.currentTimeMillis();
            try {
                stage(listener, STAGE_PARSE, "解析数据");
                List<Item> items = fromLocal ? loadFromLocal(app) : loadFromCsv(app, csvUri);
                result.parsed = items.size();
                progress(listener, 0, Math.max(1, items.size()));

                if (cancelled) {
                    finish(listener, result, t0);
                    return;
                }

                // 阶段 2：清洗
                stage(listener, STAGE_CLEAN, "清洗去重");
                List<String> cores = new ArrayList<>(items.size());
                List<Item> valid = new ArrayList<>(items.size());
                for (int i = 0; i < items.size(); i++) {
                    if (cancelled) break;
                    Item it = items.get(i);
                    StringBuilder sb = new StringBuilder();
                    SampleFilter.Reason r = SampleFilter.check(app, it.note, it.category, it.type, sb);
                    if (r == SampleFilter.Reason.OK) {
                        valid.add(it);
                        cores.add(sb.toString());
                    } else {
                        result.addSkip(r);
                    }
                    if (i % 20 == 0) progress(listener, i, items.size());
                }

                if (cancelled) {
                    finish(listener, result, t0);
                    return;
                }

                // 阶段 3：向量化
                stage(listener, STAGE_EMBED, "向量化");
                BgeEmbedder embedder = BgeEmbedder.get(app);
                if (!embedder.isReady()) {
                    embedder.ensureLoaded();
                }
                if (!embedder.isReady()) {
                    throw new IllegalStateException("模型未就绪，无法学习");
                }

                CategoryVectorStore store = CategoryVectorStore.get(app);
                String ver = VectorConfig.modelVersion(app);

                for (int i = 0; i < valid.size(); i++) {
                    if (cancelled) break;
                    Item it = valid.get(i);
                    String core = cores.get(i);
                    float[] vec = embedder.embedSync(core);
                    if (vec == null) {
                        result.addSkip(SampleFilter.Reason.PARSE_ERROR);
                        continue;
                    }
                    String sub = SampleFilter.normalizeSub(app, it.category, it.sub);
                    CategoryVector v = new CategoryVector(
                            CategoryVectorStore.sha1(core), it.note, core, it.type,
                            it.category, sub, VectorCodec.encode(vec),
                            VectorConfig.weightForSource(CategoryVector.SOURCE_LOCAL_TX),
                            fromLocal ? CategoryVector.SOURCE_LOCAL_TX : CategoryVector.SOURCE_CSV,
                            ver, System.currentTimeMillis());
                    v.transactionId = it.transactionId;

                    boolean added = store.addOrMerge(app, v);
                    if (added) result.kept++; else result.deduped++;
                    progress(listener, i + 1, valid.size());
                }

                // 阶段 4：落库统计
                stage(listener, STAGE_STORE, "整理索引");
                store.trimToLimit(VectorConfig.MAX_SAMPLES);
                store.rebuildAnchors(app);
                result.categoryCount = store.countDistinctCategories();
                result.pairCount = store.countDistinctPairs();
                VectorConfig.setLastLearnTime(app, System.currentTimeMillis());

                finish(listener, result, t0);
            } catch (Throwable e) {
                Log.e(TAG, "learn failed", e);
                RUNNING.set(false);
                post(() -> {
                    if (listener != null) listener.onError(String.valueOf(e.getMessage()));
                });
            }
        });
    }

    private static void finish(Listener listener, LearnResult r, long t0) {
        r.costMs = System.currentTimeMillis() - t0;
        RUNNING.set(false);
        final boolean wasCancelled = cancelled;
        cancelled = false;
        post(() -> {
            if (listener != null) listener.onFinished(r);
        });
        Log.i(TAG, (wasCancelled ? "[cancelled] " : "") + r.summary());
    }

    // ==================== 数据源 ====================

    private static List<Item> loadFromLocal(Context ctx) {
        List<Item> out = new ArrayList<>();
        try {
            List<Transaction> all = AppDatabase.getDatabase(ctx).transactionDao().getAllTransactionsSync();
            if (all == null) return out;
            for (Transaction t : all) {
                if (t == null) continue;
                if (t.type != 0 && t.type != 1) continue;
                if (!t.isSettled) continue;
                if (t.note == null || t.note.trim().isEmpty()) continue;
                Item it = new Item();
                it.note = t.note;
                it.type = t.type;
                it.category = t.category;
                it.sub = t.subCategory;
                it.transactionId = t.id;
                out.add(it);
            }
        } catch (Throwable e) {
            Log.e(TAG, "loadFromLocal failed", e);
        }
        return out;
    }

    private static List<Item> loadFromCsv(Context ctx, Uri uri) throws Exception {
        List<Item> out = new ArrayList<>();
        if (uri == null) return out;

        ContentResolver cr = ctx.getContentResolver();
        List<String> lines = readLines(cr, uri, StandardCharsets.UTF_8);
        String block = extractTradeBlock(lines);
        if (block == null) {
            // UTF-8 解析不出区块，按 GBK 再试一次
            lines = readLines(cr, uri, java.nio.charset.Charset.forName("GBK"));
            block = extractTradeBlock(lines);
        }
        if (block == null) {
            throw new IllegalArgumentException("未找到「=== 交易记录 ===」区块，请使用本应用导出的 CSV");
        }

        List<List<String>> rows = new ArrayList<>();
        for (String line : block.split("\n")) {
            if (line.trim().isEmpty()) continue;
            rows.add(parseCsvLine(line));
        }
        if (rows.isEmpty()) return out;

        // 按表头名称匹配列下标，缺失时回退到固定下标
        Map<String, Integer> col = new HashMap<>();
        List<String> header = rows.get(0);
        for (int i = 0; i < header.size(); i++) {
            col.put(header.get(i).trim(), i);
        }
        int iType = colIdx(col, "类型", 2);
        int iCat = colIdx(col, "分类", 3);
        int iNote = colIdx(col, "记录标识", 6);
        int iRemark = colIdx(col, "备注", 7);
        int iSub = colIdx(col, "二级分类", 8);
        int iId = colIdx(col, "交易ID", 0);

        for (int i = 1; i < rows.size(); i++) {
            List<String> r = rows.get(i);
            if (r.size() <= Math.max(iCat, iNote)) continue;
            String typeStr = get(r, iType);
            int type;
            if ("支出".equals(typeStr)) type = 0;
            else if ("收入".equals(typeStr)) type = 1;
            else continue;

            Item it = new Item();
            it.type = type;
            it.category = get(r, iCat);
            it.note = get(r, iNote);
            String remark = get(r, iRemark);
            if (!remark.isEmpty()) {
                it.note = it.note.isEmpty() ? remark : it.note + " " + remark;
            }
            it.sub = get(r, iSub);
            try {
                it.transactionId = Integer.parseInt(get(r, iId));
            } catch (Exception ignored) {
                it.transactionId = 0;
            }
            out.add(it);
        }
        return out;
    }

    private static int colIdx(Map<String, Integer> col, String name, int fallback) {
        Integer v = col.get(name);
        return v == null ? fallback : v;
    }

    private static String get(List<String> r, int idx) {
        if (idx < 0 || idx >= r.size()) return "";
        String s = r.get(idx);
        return s == null ? "" : s.trim();
    }

    private static List<String> readLines(ContentResolver cr, Uri uri, java.nio.charset.Charset cs)
            throws Exception {
        List<String> lines = new ArrayList<>();
        try (InputStream is = cr.openInputStream(uri);
             BufferedReader br = new BufferedReader(new InputStreamReader(is, cs))) {
            String line;
            while ((line = br.readLine()) != null) {
                lines.add(line);
            }
        }
        return lines;
    }

    private static String extractTradeBlock(List<String> lines) {
        int start = -1;
        for (int i = 0; i < lines.size(); i++) {
            if ("=== 交易记录 ===".equals(lines.get(i).trim())) {
                start = i + 1;
                break;
            }
        }
        if (start < 0) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < lines.size(); i++) {
            String l = lines.get(i);
            if (l.startsWith("===")) break;
            sb.append(l).append('\n');
        }
        String s = sb.toString().trim();
        return s.isEmpty() ? null : s;
    }

    /** CSV 行解析，支持双引号包裹与 "" 转义 */
    static List<String> parseCsvLine(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuote = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuote) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        inQuote = false;
                    }
                } else {
                    cur.append(c);
                }
            } else {
                if (c == '"') {
                    inQuote = true;
                } else if (c == ',') {
                    out.add(cur.toString());
                    cur.setLength(0);
                } else {
                    cur.append(c);
                }
            }
        }
        out.add(cur.toString());
        return out;
    }

    // ==================== 回调 ====================

    private static void stage(Listener l, int stage, String label) {
        post(() -> {
            if (l != null) l.onStage(stage, label);
        });
    }

    private static void progress(Listener l, int done, int total) {
        post(() -> {
            if (l != null) l.onProgress(done, total);
        });
    }

    private static void post(Runnable r) {
        MAIN.post(r);
    }
}
