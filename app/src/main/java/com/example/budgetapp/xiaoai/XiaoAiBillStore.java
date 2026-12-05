package com.example.budgetapp.xiaoai;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Iterator;

/**
 * 轻量本地存储：
 * 1. 维护小米 bill_id -> 本地 Transaction.id 映射（防重 + 支持钱包详情原地补全）
 * 2. 维护基于「用户实时分类树指纹」的 AI 分类对齐缓存（分类一改自动失效）
 */
public final class XiaoAiBillStore {
    private static final String PREF_NAME = "xiaoai_bill_store";
    private static final String KEY_BILL_MAP = "bill_id_to_tx_id_json";
    private static final String KEY_CAT_CACHE_HASH = "cat_tree_hash";
    private static final String KEY_CAT_CACHE_MAP = "cat_align_cache_json";
    private static final int MAX_BILL_MAP_SIZE = 400;
    private static final int MAX_CAT_CACHE_SIZE = 200;

    private XiaoAiBillStore() {}

    public static synchronized int getLocalTxId(Context context, String billId) {
        if (context == null || billId == null || billId.isEmpty()) return -1;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            JSONObject obj = new JSONObject(prefs.getString(KEY_BILL_MAP, "{}"));
            return obj.optInt(billId, -1);
        } catch (Exception e) {
            return -1;
        }
    }

    public static synchronized void bindBillId(Context context, String billId, int localTxId) {
        if (context == null || billId == null || billId.isEmpty() || localTxId <= 0) return;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            JSONObject obj = new JSONObject(prefs.getString(KEY_BILL_MAP, "{}"));
            if (obj.length() >= MAX_BILL_MAP_SIZE) {
                Iterator<String> it = obj.keys();
                int removeCount = obj.length() - MAX_BILL_MAP_SIZE + 50;
                while (it.hasNext() && removeCount > 0) {
                    it.next();
                    it.remove();
                    removeCount--;
                }
            }
            obj.put(billId, localTxId);
            prefs.edit().putString(KEY_BILL_MAP, obj.toString()).apply();
        } catch (Exception ignored) {}
    }

    public static synchronized JSONObject getCachedCategoryAlignment(Context context, String treeHash, String cacheKey) {
        if (context == null || treeHash == null || cacheKey == null || cacheKey.isEmpty()) return null;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String savedHash = prefs.getString(KEY_CAT_CACHE_HASH, "");
        if (!treeHash.equals(savedHash)) {
            // 用户修改了自定义分类树，自动失效旧缓存
            prefs.edit().putString(KEY_CAT_CACHE_HASH, treeHash).putString(KEY_CAT_CACHE_MAP, "{}").apply();
            return null;
        }
        try {
            JSONObject map = new JSONObject(prefs.getString(KEY_CAT_CACHE_MAP, "{}"));
            return map.optJSONObject(cacheKey);
        } catch (Exception e) {
            return null;
        }
    }

    public static synchronized void putCachedCategoryAlignment(Context context, String treeHash, String cacheKey,
                                                               String category, String subCategory) {
        if (context == null || treeHash == null || cacheKey == null || cacheKey.isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            String savedHash = prefs.getString(KEY_CAT_CACHE_HASH, "");
            JSONObject map = treeHash.equals(savedHash)
                    ? new JSONObject(prefs.getString(KEY_CAT_CACHE_MAP, "{}"))
                    : new JSONObject();
            if (map.length() >= MAX_CAT_CACHE_SIZE) {
                Iterator<String> it = map.keys();
                int removeCount = map.length() - MAX_CAT_CACHE_SIZE + 30;
                while (it.hasNext() && removeCount > 0) {
                    it.next();
                    it.remove();
                    removeCount--;
                }
            }
            JSONObject entry = new JSONObject();
            entry.put("category", category != null ? category : "");
            entry.put("subCategory", subCategory != null ? subCategory : "");
            map.put(cacheKey, entry);
            prefs.edit()
                    .putString(KEY_CAT_CACHE_HASH, treeHash)
                    .putString(KEY_CAT_CACHE_MAP, map.toString())
                    .apply();
        } catch (Exception ignored) {}
    }
}
