package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Log;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.BigItem;
import com.example.budgetapp.database.Transaction;

import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 孤儿媒体文件与临时缓存清理器：
 * - 清理 filesDir/asset_photos/ 中已不再被任何账单、资产或大件引用的孤儿图片；
 * - 清理 filesDir/custom_bg/ 中已不再被当前自定义壁纸配置引用的旧壁纸副本；
 * - 清理 cacheDir/qs_screenshots/ 中超过 1 小时的临时截屏以及残留语音录音文件。
 */
public final class OrphanMediaCleaner {
    private static final String TAG = "OrphanMediaCleaner";
    private static final long ORPHAN_GRACE_MS = 5L * 60L * 1000L; // 5 分钟宽限，避免误删正在编辑中的新图片
    private static final long SCREENSHOT_TTL_MS = 60L * 60L * 1000L; // 1 小时

    private static final String[] CUSTOM_BG_PREF_KEYS = new String[]{
            "custom_bg_uri",
            "custom_bg_uri_light",
            "custom_bg_uri_dark",
            "miuix_custom_bg_uri",
            "miuix_custom_bg_uri_light",
            "miuix_custom_bg_uri_dark"
    };

    private OrphanMediaCleaner() {}

    public static void cleanAsync(Context context) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        AppExecutors.runOnSerial(() -> cleanSync(appCtx));
    }

    public static int cleanSync(Context context) {
        if (context == null) return 0;
        Context appCtx = context.getApplicationContext();
        long now = System.currentTimeMillis();
        int deletedCount = 0;

        try {
            deletedCount += cleanTempCaches(appCtx, now);
            deletedCount += cleanOrphanAssetPhotos(appCtx, now);
            deletedCount += cleanOrphanCustomBackgrounds(appCtx, now);
            if (deletedCount > 0) {
                Log.i(TAG, "Cleaned " + deletedCount + " orphan/temp media files");
            }
        } catch (Throwable t) {
            Log.w(TAG, "Orphan media cleanup skipped due to error", t);
        }
        return deletedCount;
    }

    private static int cleanTempCaches(Context ctx, long now) {
        int removed = 0;
        File qsDir = new File(ctx.getCacheDir(), "qs_screenshots");
        if (qsDir.exists() && qsDir.isDirectory()) {
            File[] files = qsDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f != null && f.isFile() && (now - f.lastModified()) > SCREENSHOT_TTL_MS) {
                        if (f.delete()) removed++;
                    }
                }
            }
        }
        File voiceTmp = new File(ctx.getCacheDir(), "voice_record.m4a");
        if (voiceTmp.exists() && voiceTmp.isFile() && (now - voiceTmp.lastModified()) > ORPHAN_GRACE_MS) {
            if (voiceTmp.delete()) removed++;
        }
        return removed;
    }

    private static int cleanOrphanAssetPhotos(Context ctx, long now) {
        File photoDir = new File(ctx.getFilesDir(), "asset_photos");
        if (!photoDir.exists() || !photoDir.isDirectory()) return 0;
        File[] files = photoDir.listFiles();
        if (files == null || files.length == 0) return 0;

        Set<String> referencedNames = new HashSet<>();
        AppDatabase db = AppDatabase.getDatabase(ctx);

        List<AssetAccount> assets = db.assetAccountDao().getAllAssetsSync();
        if (assets != null) {
            for (AssetAccount acc : assets) {
                if (acc == null) continue;
                List<String> paths = acc.getPhotoPathsList();
                if (paths != null) {
                    for (String p : paths) {
                        collectFileName(p, referencedNames);
                    }
                }
            }
        }

        List<BigItem> bigItems = db.bigItemDao().getAllBigItemsSync();
        if (bigItems != null) {
            for (BigItem item : bigItems) {
                if (item != null && item.photoPath != null && !item.photoPath.isEmpty()) {
                    for (String p : item.photoPath.split(",")) {
                        collectFileName(p, referencedNames);
                    }
                }
            }
        }

        List<Transaction> txs = db.transactionDao().getAllTransactionsSync();
        if (txs != null) {
            for (Transaction tx : txs) {
                if (tx != null && tx.photoPath != null && !tx.photoPath.isEmpty()) {
                    collectFileName(tx.photoPath, referencedNames);
                }
            }
        }

        int removed = 0;
        for (File f : files) {
            if (f == null || !f.isFile()) continue;
            if ((now - f.lastModified()) < ORPHAN_GRACE_MS) continue;
            if (!referencedNames.contains(f.getName())) {
                if (f.delete()) removed++;
            }
        }
        return removed;
    }

    private static int cleanOrphanCustomBackgrounds(Context ctx, long now) {
        File bgDir = new File(ctx.getFilesDir(), "custom_bg");
        if (!bgDir.exists() || !bgDir.isDirectory()) return 0;
        File[] files = bgDir.listFiles();
        if (files == null || files.length == 0) return 0;

        Set<String> activeNames = new HashSet<>();
        SharedPreferences prefs = ctx.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        for (String key : CUSTOM_BG_PREF_KEYS) {
            String uriStr = prefs.getString(key, null);
            collectFileName(uriStr, activeNames);
        }

        int removed = 0;
        for (File f : files) {
            if (f == null || !f.isFile()) continue;
            if ((now - f.lastModified()) < ORPHAN_GRACE_MS) continue;
            if (!activeNames.contains(f.getName())) {
                if (f.delete()) removed++;
            }
        }
        return removed;
    }

    private static void collectFileName(String pathOrUri, Set<String> out) {
        if (pathOrUri == null) return;
        String s = pathOrUri.trim();
        if (s.isEmpty()) return;
        try {
            if (s.startsWith("file://")) {
                String path = Uri.parse(s).getPath();
                if (path != null && !path.isEmpty()) {
                    out.add(new File(path).getName());
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
        out.add(new File(s).getName());
    }
}
