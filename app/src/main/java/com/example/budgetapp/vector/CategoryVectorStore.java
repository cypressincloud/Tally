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

    /** 两种 type 各一份索引 */
    private final Index[] indexes = new Index[2];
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
        synchronized (anchorCache) {
            anchorCache.clear();
        }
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
