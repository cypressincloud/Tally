package com.example.budgetapp.vector;

import android.content.Context;
import android.util.Log;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.CategoryAnchor;
import com.example.budgetapp.database.CategoryVector;
import com.example.budgetapp.database.CategoryVectorDao;
import com.example.budgetapp.util.CategoryManager;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 向量库读写与内存索引。
 *
 * 设计取舍：
 * - 不做 ANN 索引。300~20000 条 × 512 维暴力点积只要几毫秒，HNSW 的复杂度不划算。
 * - 内存里存 float16 字节，点积时即时反量化，避免 20k 条时解出 40MB float。
 */
public final class CategoryVectorStore {

    private static final String TAG = "CategoryVectorStore";

    private static volatile CategoryVectorStore INSTANCE;

    private final CategoryVectorDao dao;
    private final CategoryAnchorDaoAccessor anchorDao;

    /** 两种 type 各一份本机用户索引（第一优先级） */
    private final Index[] indexes = new Index[2];
    /** 两种 type 各一份内置只读预训练索引（第二优先级，不写入 Room、不进入备份） */
    private final Index[] seedIndexes = new Index[2];
    private final Map<String, float[]> anchorCache = new HashMap<>();

    private CategoryVectorStore(Context ctx) {
        AppDatabase db = AppDatabase.getDatabase(ctx);
        this.dao = db.categoryVectorDao();
        this.anchorDao = new CategoryAnchorDaoAccessor(db);
    }

    public static CategoryVectorStore get(Context ctx) {
        if (INSTANCE == null) {
            synchronized (CategoryVectorStore.class) {
                if (INSTANCE == null) {
                    INSTANCE = new CategoryVectorStore(ctx.getApplicationContext());
                }
            }
        }
        return INSTANCE;
    }

    /** 包装 anchor dao，避免在每个调用点重复取 db */
    static final class CategoryAnchorDaoAccessor {
        final com.example.budgetapp.database.CategoryAnchorDao dao;

        CategoryAnchorDaoAccessor(AppDatabase db) {
            this.dao = db.categoryAnchorDao();
        }
    }

    // ==================== 索引 ====================

    public static final class Index {
        public int size;
        public int[] ids = new int[0];
        public byte[][] vectors = new byte[0][];
        public String[] cats = new String[0];
        public String[] subs = new String[0];
        public float[] weights = new float[0];
        public int[] hits = new int[0];
    }

    public Index index(Context ctx, int type) {
        if (type != 0 && type != 1) return new Index();
        Index idx = indexes[type];
        if (idx != null) return idx;
        synchronized (this) {
            idx = indexes[type];
            if (idx != null) return idx;
            idx = loadIndex(type);
            indexes[type] = idx;
            return idx;
        }
    }

    /** 已缓存的索引条数；-1 表示尚未加载（不查库，可安全在主线程调用） */
    public int cachedSize(int type) {
        if (type != 0 && type != 1) return -1;
        Index idx = indexes[type];
        return idx == null ? -1 : idx.size;
    }

    private Index loadIndex(int type) {
        long t0 = System.currentTimeMillis();
        List<CategoryVector> list = dao.loadByType(type);
        Index idx = new Index();
        int n = list == null ? 0 : list.size();
        idx.size = n;
        idx.ids = new int[n];
        idx.vectors = new byte[n][];
        idx.cats = new String[n];
        idx.subs = new String[n];
        idx.weights = new float[n];
        idx.hits = new int[n];

        for (int i = 0; i < n; i++) {
            CategoryVector v = list.get(i);
            idx.ids[i] = v.id;
            idx.vectors[i] = v.vector;
            idx.cats[i] = v.category == null ? "" : v.category;
            idx.subs[i] = v.subCategory == null ? "" : v.subCategory;
            idx.weights[i] = (float) v.weight;
            idx.hits[i] = v.hitCount;
        }
        Log.i(TAG, "index type=" + type + " size=" + n
                + " loaded in " + (System.currentTimeMillis() - t0) + "ms");
        return idx;
    }

    public void invalidate(int type) {
        if (type == 0 || type == 1) {
            indexes[type] = null;
        } else {
            indexes[0] = null;
            indexes[1] = null;
        }
    }

    public void invalidateAll() {
        indexes[0] = null;
        indexes[1] = null;
        seedIndexes[0] = null;
        seedIndexes[1] = null;
        synchronized (anchorCache) {
            anchorCache.clear();
        }
    }

    /**
     * 读取内置中文消费预训练向量索引（只读冷数据，仅在用户开启预训练开关且本机库未命中时作为第二优先级兜底）。
     */
    public Index seedIndex(Context ctx, int type) {
        if (type != 0 && type != 1) return new Index();
        if (!VectorConfig.isPresetSeedEnabled(ctx)) return new Index();
        Index idx = seedIndexes[type];
        if (idx != null) return idx;
        synchronized (this) {
            idx = seedIndexes[type];
            if (idx != null) return idx;
            loadSeedIndexes(ctx);
            return seedIndexes[type] != null ? seedIndexes[type] : new Index();
        }
    }

    private void loadSeedIndexes(Context ctx) {
        long t0 = System.currentTimeMillis();
        Index empty0 = new Index();
        Index empty1 = new Index();
        try (java.io.InputStream raw = ctx.getAssets().open(VectorConfig.PRESET_SEED_ASSET);
             java.io.BufferedInputStream bis = new java.io.BufferedInputStream(raw, 65536)) {
            byte[] magic = new byte[4];
            if (readFully(bis, magic) < 4
                    || magic[0] != 'B' || magic[1] != 'G' || magic[2] != 'S' || magic[3] != 'D') {
                Log.w(TAG, "invalid preset seed pack magic");
                seedIndexes[0] = empty0;
                seedIndexes[1] = empty1;
                return;
            }
            int version = readU16LE(bis);
            int dim = readU16LE(bis);
            int strCount = readU16LE(bis);
            if (version != 1 || dim <= 0 || strCount <= 0) {
                seedIndexes[0] = empty0;
                seedIndexes[1] = empty1;
                return;
            }
            String[] strings = new String[strCount];
            for (int i = 0; i < strCount; i++) {
                int len = readU16LE(bis);
                byte[] sb = new byte[len];
                readFully(bis, sb);
                strings[i] = new String(sb, java.nio.charset.StandardCharsets.UTF_8);
            }
            int totalRecords = readU32LE(bis);
            int vecBytesLen = dim * 2;

            // 动态按用户当前启用的分类白名单过滤，避免预测出用户已删除的分类
            java.util.Set<String> validExp = new java.util.HashSet<>();
            List<String> expList = CategoryManager.getExpenseCategories(ctx);
            if (expList != null) validExp.addAll(expList);
            java.util.Set<String> validInc = new java.util.HashSet<>();
            List<String> incList = CategoryManager.getIncomeCategories(ctx);
            if (incList != null) validInc.addAll(incList);

            List<byte[]> vecs0 = new ArrayList<>();
            List<String> cats0 = new ArrayList<>();
            List<String> subs0 = new ArrayList<>();
            List<byte[]> vecs1 = new ArrayList<>();
            List<String> cats1 = new ArrayList<>();
            List<String> subs1 = new ArrayList<>();

            for (int i = 0; i < totalRecords; i++) {
                int recType = bis.read();
                if (recType < 0) break;
                int catIdx = readU16LE(bis);
                int subIdx = readU16LE(bis);
                byte[] vec = new byte[vecBytesLen];
                if (readFully(bis, vec) < vecBytesLen) break;

                if (catIdx >= strCount || subIdx >= strCount) continue;
                String cat = strings[catIdx];
                String sub = strings[subIdx];
                if (recType == 0 && validExp.contains(cat)) {
                    vecs0.add(vec);
                    cats0.add(cat);
                    subs0.add(sub);
                } else if (recType == 1 && validInc.contains(cat)) {
                    vecs1.add(vec);
                    cats1.add(cat);
                    subs1.add(sub);
                }
            }

            seedIndexes[0] = buildSeedIndex(vecs0, cats0, subs0);
            seedIndexes[1] = buildSeedIndex(vecs1, cats1, subs1);
            Log.i(TAG, "preset seed index loaded: exp=" + seedIndexes[0].size
                    + " inc=" + seedIndexes[1].size
                    + " in " + (System.currentTimeMillis() - t0) + "ms");
        } catch (Throwable t) {
            Log.w(TAG, "loadSeedIndexes failed (fallback to local only)", t);
            seedIndexes[0] = empty0;
            seedIndexes[1] = empty1;
        }
    }

    private static Index buildSeedIndex(List<byte[]> vecs, List<String> cats, List<String> subs) {
        int n = vecs.size();
        Index idx = new Index();
        idx.size = n;
        idx.ids = new int[n];
        idx.vectors = new byte[n][];
        idx.cats = new String[n];
        idx.subs = new String[n];
        idx.weights = new float[n];
        idx.hits = new int[n];
        for (int i = 0; i < n; i++) {
            idx.ids[i] = -(i + 1); // 负数 ID 标识只读预训练样本
            idx.vectors[i] = vecs.get(i);
            idx.cats[i] = cats.get(i);
            idx.subs[i] = subs.get(i);
            idx.weights[i] = 0.80f;
            idx.hits[i] = 0;
        }
        return idx;
    }

    private static int readFully(java.io.InputStream is, byte[] buf) throws java.io.IOException {
        int off = 0;
        while (off < buf.length) {
            int r = is.read(buf, off, buf.length - off);
            if (r < 0) break;
            off += r;
        }
        return off;
    }

    private static int readU16LE(java.io.InputStream is) throws java.io.IOException {
        int b0 = is.read();
        int b1 = is.read();
        if (b0 < 0 || b1 < 0) throw new java.io.EOFException();
        return (b0 & 0xFF) | ((b1 & 0xFF) << 8);
    }

    private static int readU32LE(java.io.InputStream is) throws java.io.IOException {
        int b0 = is.read();
        int b1 = is.read();
        int b2 = is.read();
        int b3 = is.read();
        if ((b0 | b1 | b2 | b3) < 0) throw new java.io.EOFException();
        return (b0 & 0xFF) | ((b1 & 0xFF) << 8) | ((b2 & 0xFF) << 16) | ((b3 & 0xFF) << 24);
    }

    // ==================== 写入 ====================

    /**
     * 写入一条样本。同 (hash, type, category, subCategory) 已存在时只累加 hitCount。
     *
     * @return true 表示新增，false 表示命中已有样本
     */
    public boolean addOrMerge(Context ctx, CategoryVector v) {
        CategoryVector exist = dao.find(v.textHash, v.type, v.category, v.subCategory);
        if (exist != null) {
            dao.markHit(exist.id, System.currentTimeMillis());
            invalidate(v.type);
            return false;
        }
        long id = dao.insert(v);
        if (id > 0) {
            invalidate(v.type);
            return true;
        }
        // 唯一索引冲突（并发）也算命中
        return false;
    }

    public void touchHit(int type, int id) {
        dao.markHit(id, System.currentTimeMillis());
    }

    public int count() {
        return dao.count();
    }

    public int countDistinctPairs() {
        return dao.countDistinctPairs();
    }

    public int countDistinctCategories() {
        return dao.countDistinctCategories();
    }

    public long totalBytes() {
        return dao.totalVectorBytes();
    }

    public void clearAll() {
        dao.deleteAll();
        invalidateAll();
        anchorDao.dao.deleteAll();
    }

    /** LRU 淘汰，超过上限时调用 */
    public void trimToLimit(int limit) {
        int total = dao.count();
        if (total <= limit) return;
        int need = total - limit;
        List<Integer> ids = dao.findEvictable(Math.min(need, 500));
        if (ids != null && !ids.isEmpty()) {
            dao.deleteByIds(ids);
            invalidateAll();
            Log.i(TAG, "evicted " + ids.size() + " samples");
        }
    }

    // ==================== 锚点 ====================

    /**
     * 重建全部锚点（一级 + 二级）。
     * 分类增删改后调用；模型升级后也调用。
     */
    public void rebuildAnchors(Context ctx) {
        BgeEmbedder embedder = BgeEmbedder.get(ctx);
        if (!embedder.isReady()) {
            Log.w(TAG, "rebuildAnchors skipped: model not ready");
            return;
        }
        long t0 = System.currentTimeMillis();
        List<CategoryAnchor> anchors = new ArrayList<>();
        String ver = VectorConfig.modelVersion(ctx);

        for (int type = 0; type <= 1; type++) {
            List<String> cats = (type == 1)
                    ? CategoryManager.getIncomeCategories(ctx)
                    : CategoryManager.getExpenseCategories(ctx);
            if (cats == null) continue;
            for (String cat : cats) {
                if (cat == null || cat.isEmpty()) continue;
                // 一级锚点
                float[] v1 = embedder.embedSync(cat);
                if (v1 != null) {
                    anchors.add(new CategoryAnchor(type, cat, "", cat,
                            VectorCodec.encode(v1), ver, System.currentTimeMillis()));
                }
                // 二级锚点：文本 = "一级 二级"，避免"闲鱼"这类跨父级歧义
                List<String> subs = CategoryManager.getSubCategories(ctx, cat);
                if (subs != null) {
                    for (String sub : subs) {
                        if (sub == null || sub.isEmpty()) continue;
                        String text = cat + " " + sub;
                        float[] v2 = embedder.embedSync(text);
                        if (v2 != null) {
                            anchors.add(new CategoryAnchor(type, cat, sub, text,
                                    VectorCodec.encode(v2), ver, System.currentTimeMillis()));
                        }
                    }
                }
            }
        }

        anchorDao.dao.deleteAll();
        if (!anchors.isEmpty()) {
            anchorDao.dao.insertAll(anchors);
        }
        invalidateAll();
        Log.i(TAG, "anchors rebuilt: " + anchors.size()
                + " in " + (System.currentTimeMillis() - t0) + "ms");
    }

    /** 取锚点向量，未命中返回 null */
    public float[] anchor(Context ctx, int type, String category, String sub) {
        String key = type + "|" + category + "|" + (sub == null ? "" : sub);
        synchronized (anchorCache) {
            float[] cached = anchorCache.get(key);
            if (cached != null) return cached;
        }
        CategoryAnchor a = anchorDao.dao.find(type, category, sub == null ? "" : sub);
        if (a == null || a.vector == null) return null;
        float[] v = VectorCodec.decode(a.vector);
        synchronized (anchorCache) {
            anchorCache.put(key, v);
        }
        return v;
    }

    public int anchorCount() {
        return anchorDao.dao.count();
    }

    /** 模型升级后旧向量失效 */
    public int staleCount(Context ctx) {
        return dao.countStale(VectorConfig.modelVersion(ctx));
    }

    public int deleteStale(Context ctx) {
        int n = dao.deleteStale(VectorConfig.modelVersion(ctx));
        anchorDao.dao.deleteStale(VectorConfig.modelVersion(ctx));
        invalidateAll();
        return n;
    }

    // ==================== 工具 ====================

    public static String sha1(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    /** 归一化向量的点积 = 余弦相似度；字节即时反量化，避免分配 */
    public static float dot(byte[] a, float[] b) {
        int n = Math.min(a.length / 2, b.length);
        float sum = 0f;
        for (int i = 0; i < n; i++) {
            int lo = a[i * 2] & 0xFF;
            int hi = a[i * 2 + 1] & 0xFF;
            sum += VectorCodec.halfToFloat((short) ((hi << 8) | lo)) * b[i];
        }
        return sum;
    }
}
