package com.example.budgetapp;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;

import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.Goal;
import com.example.budgetapp.database.RenewalItem;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.AutoAssetManager;
import com.example.budgetapp.util.CategoryManager;
import com.google.gson.Gson;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import com.example.budgetapp.util.SimpleExcelReader;

public class BackupManager {

    private static final String JSON_FILE_NAME = "backup_data.json";
    private static final String A11Y_RULES_ENTRY_NAME = "files/a11y_rules_v1.json";
    private static final String A11Y_RULES_FILE_NAME = "a11y_rules_v1.json";

    public static final String WEBDAV_PREFS_NAME = "webdav_prefs";
    public static final String KEY_WEBDAV_SYNC_DIRTY = "webdav_sync_dirty";
    public static final String KEY_WEBDAV_LAST_ERROR = "webdav_last_error";
    private static final String KEY_WEBDAV_LAST_MEDIA_HASH = "webdav_last_media_hash";
    private static final String KEY_WEBDAV_LAST_TX_COUNT = "webdav_last_uploaded_tx_count";
    private static final String KEY_WEBDAV_LAST_SNAPSHOT_TIME = "webdav_last_snapshot_time";

    private static final String WEBDAV_DATA_FILE = "budget_backup.zip";
    private static final String WEBDAV_DATA_TMP_FILE = "budget_backup.zip.tmp";
    private static final String WEBDAV_DATA_HISTORY_PREFIX = "budget_backup_history_";
    private static final String WEBDAV_DATA_HISTORY_SUFFIX = ".zip";
    private static final int WEBDAV_HISTORY_MAX_VERSIONS = 3;
    private static final long WEBDAV_SNAPSHOT_MIN_INTERVAL_MS = 60L * 60L * 1000L;
    private static final String WEBDAV_MEDIA_FILE = "budget_media.zip";
    private static final String WEBDAV_MEDIA_TMP_FILE = "budget_media.zip.tmp";

    private static final long AUTO_SYNC_DEBOUNCE_MS = 3000L;
    private static final long[] AUTO_SYNC_RETRY_DELAYS_MS = new long[]{15_000L, 60_000L};

    private static final ScheduledExecutorService AUTO_SYNC_SCHEDULER =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "WebDavAutoSync");
                t.setDaemon(true);
                return t;
            });
    private static final Object AUTO_SYNC_LOCK = new Object();
    private static final Object UPLOAD_MUTEX = new Object();
    private static ScheduledFuture<?> pendingAutoSyncTask = null;
    private static final AtomicBoolean isAutoUploading = new AtomicBoolean(false);
    private static final AtomicBoolean hasPendingAfterUpload = new AtomicBoolean(false);
    private static final AtomicInteger autoSyncRetryCount = new AtomicInteger(0);
    private static final AtomicInteger restoreDepth = new AtomicInteger(0);
    private static volatile String lastVerifiedDirUrl = null;

    // ============================================================================================
    // ZIP 导出/导入 (v9 全量备份：含全部 SharedPreferences、隐私配置、AI 聊天记录、本机向量、媒体文件)
    // ============================================================================================
    private static final String[] KNOWN_PREFS_NAMES = new String[]{
            "app_prefs",
            "webdav_prefs",
            "ai_model_profiles",
            "ai_prompt_prefs",
            "ai_category_rule_prefs",
            "aa_sync_prefs",
            "tag_prefs",
            "category_prefs",
            "app_specific_keywords_prefs",
            "asset_category_prefs",
            "asset_display_prefs",
            "assistant_settings",
            "auto_asset_prefs",
            "exchange_rate_prefs",
            "daily_interest_prefs",
            "stats_section_prefs",
            "details_prefs",
            "xiaoai_hook_prefs",
            "xiaoai_bill_store",
            "TallySettings",
            "vector_queue_prefs"
    };

    private static final String[] CUSTOM_BG_KEYS = new String[]{
            "custom_bg_uri",
            "custom_bg_day_uri",
            "custom_bg_night_uri"
    };

    public static void exportToZip(Context context, Uri uri, List<Transaction> transactions, List<AssetAccount> assets, List<Goal> goals) throws Exception {
        BackupData data = buildFullBackupData(context, transactions, assets, goals);
        try (OutputStream outputStream = context.getContentResolver().openOutputStream(uri);
             ZipOutputStream zos = new ZipOutputStream(outputStream)) {
            writeFullBackupZip(context, zos, data);
        }
    }

    private static BackupData buildFullBackupData(Context context, List<Transaction> transactions, List<AssetAccount> assets, List<Goal> goals) {
        if (transactions == null) transactions = new ArrayList<>();
        if (assets == null) assets = new ArrayList<>();
        if (goals == null) goals = new ArrayList<>();

        BackupData data = new BackupData(transactions, assets, goals);

        List<String> expenseCats = CategoryManager.getExpenseCategories(context);
        List<String> incomeCats = CategoryManager.getIncomeCategories(context);
        data.expenseCategories = expenseCats;
        data.incomeCategories = incomeCats;

        Map<String, List<String>> subMap = new HashMap<>();
        List<String> allCats = new ArrayList<>(expenseCats);
        allCats.addAll(incomeCats);
        for (String parent : allCats) {
            List<String> subs = CategoryManager.getSubCategories(context, parent);
            if (subs != null && !subs.isEmpty()) {
                subMap.put(parent, subs);
            }
        }
        data.subCategoryMap = subMap;

        List<AutoAssetManager.AssetRule> rules = AutoAssetManager.getRules(context);
        List<String> ruleStrings = new ArrayList<>();
        for (AutoAssetManager.AssetRule rule : rules) {
            ruleStrings.add(rule.toString());
        }
        data.autoAssetRules = ruleStrings;

        AssistantConfig config = new AssistantConfig(context);
        BackupData.AssistantConfigData configData = new BackupData.AssistantConfigData();
        configData.enableAutoTrack = config.isEnabled();
        configData.enableAssets = config.isAssetsEnabled();
        configData.defaultAssetId = config.getDefaultAssetId();
        configData.expenseKeywords = config.getExpenseKeywords();
        configData.incomeKeywords = config.getIncomeKeywords();
        configData.weekdayRate = config.getWeekdayOvertimeRate();
        configData.holidayRate = config.getHolidayOvertimeRate();
        configData.monthlyBaseSalary = config.getMonthlyBaseSalary();
        data.assistantConfig = configData;

        data.renewalList = config.getRenewalList();

        // 完整导出 Room 业务表（周期记账、我的大件、多账本、AA 成员/账单、本机向量学习样本）
        AppDatabase db = AppDatabase.getDatabase(context);
        data.recurringRules = db.recurringRuleDao().getAllRulesSync();
        data.bigItems = db.bigItemDao().getAllBigItemsSync();
        data.ledgers = db.ledgerDao().getAllLedgersSync();
        data.aaMembers = db.aaLedgerDao().getAllMembersGlobalSync();
        data.aaExpenses = db.aaLedgerDao().getAllExpensesGlobalSync();

        // 导出本机分类向量样本与强纠正记录
        try {
            List<BackupData.VectorSampleBackup> vecBackups = new ArrayList<>();
            for (int vType = 0; vType <= 1; vType++) {
                List<com.example.budgetapp.database.CategoryVector> list = db.categoryVectorDao().loadByType(vType);
                if (list == null) continue;
                for (com.example.budgetapp.database.CategoryVector cv : list) {
                    if (cv == null || cv.vector == null) continue;
                    BackupData.VectorSampleBackup dto = new BackupData.VectorSampleBackup();
                    dto.textHash = cv.textHash;
                    dto.rawText = cv.rawText;
                    dto.coreText = cv.coreText;
                    dto.type = cv.type;
                    dto.category = cv.category;
                    dto.subCategory = cv.subCategory;
                    dto.vectorBase64 = android.util.Base64.encodeToString(cv.vector, android.util.Base64.NO_WRAP);
                    dto.weight = cv.weight;
                    dto.hitCount = cv.hitCount;
                    dto.source = cv.source;
                    dto.transactionId = cv.transactionId;
                    dto.modelVersion = cv.modelVersion;
                    dto.createdAt = cv.createdAt;
                    dto.lastHitAt = cv.lastHitAt;
                    vecBackups.add(dto);
                }
            }
            data.vectorSamples = vecBackups;
        } catch (Throwable t) {
            Log.w("BackupManager", "导出本机向量样本失败（忽略）", t);
        }

        // 导出全部应用 SharedPreferences（含隐私配置：AI API Key、多模型预设、提示词、坚果云 WebDAV、无障碍规则、AA 同步等）
        Set<String> prefNames = collectAllAppPrefNames(context);
        Map<String, Map<String, BackupData.PrefItem>> allPrefsMap = new HashMap<>();
        for (String prefName : prefNames) {
            Map<String, BackupData.PrefItem> serialized = serializeSharedPreferences(context, prefName);
            if (!serialized.isEmpty()) {
                allPrefsMap.put(prefName, serialized);
            }
        }
        data.allSharedPreferences = allPrefsMap;
        // 兼容老版本备份字段
        data.appPreferences = allPrefsMap.containsKey("app_prefs")
                ? allPrefsMap.get("app_prefs")
                : new HashMap<>();

        // 导出 AI 聊天历史（filesDir/ai_chat_history.json）
        try {
            java.io.File chatFile = new java.io.File(context.getFilesDir(), "ai_chat_history.json");
            if (chatFile.exists() && chatFile.length() > 0 && chatFile.length() < 8 * 1024 * 1024) {
                byte[] chatBytes = readFileBytes(chatFile);
                data.aiChatHistoryJson = new String(chatBytes, StandardCharsets.UTF_8);
            }
        } catch (Throwable t) {
            Log.w("BackupManager", "导出 AI 聊天记录失败（忽略）", t);
        }

        return data;
    }

    private static void writeDataOnlyBackupZip(Context context, ZipOutputStream zos, BackupData data) throws Exception {
        Gson gson = new Gson();
        ZipEntry jsonEntry = new ZipEntry(JSON_FILE_NAME);
        zos.putNextEntry(jsonEntry);
        java.io.BufferedWriter writer = new java.io.BufferedWriter(
                new java.io.OutputStreamWriter(zos, StandardCharsets.UTF_8)
        );
        gson.toJson(data, writer);
        writer.flush();
        zos.closeEntry();

        // 打包自定义无障碍规则集（filesDir/a11y_rules_v1.json，体积极小）
        try {
            java.io.File a11yFile = new java.io.File(context.getFilesDir(), A11Y_RULES_FILE_NAME);
            if (a11yFile.exists() && a11yFile.isFile() && a11yFile.length() > 0 && a11yFile.length() < 4 * 1024 * 1024) {
                ZipEntry ae = new ZipEntry(A11Y_RULES_ENTRY_NAME);
                zos.putNextEntry(ae);
                zos.write(readFileBytes(a11yFile));
                zos.closeEntry();
            }
        } catch (Throwable t) {
            Log.w("BackupManager", "打包无障碍规则集失败（忽略）", t);
        }
    }

    private static boolean writeMediaOnlyBackupZip(Context context, ZipOutputStream zos) {
        com.example.budgetapp.util.OrphanMediaCleaner.cleanSync(context);
        boolean hasAny = false;
        // 打包资产凭证照片（filesDir/asset_photos/*）
        try {
            java.io.File photoDir = new java.io.File(context.getFilesDir(), "asset_photos");
            java.io.File[] photos = photoDir.exists() ? photoDir.listFiles() : null;
            if (photos != null) {
                for (java.io.File f : photos) {
                    if (f == null || !f.isFile() || f.length() <= 0 || f.length() > 15 * 1024 * 1024) continue;
                    ZipEntry pe = new ZipEntry("media/asset_photos/" + f.getName());
                    zos.putNextEntry(pe);
                    zos.write(readFileBytes(f));
                    zos.closeEntry();
                    hasAny = true;
                }
            }
        } catch (Throwable t) {
            Log.w("BackupManager", "打包资产照片失败（忽略）", t);
        }

        // 打包自定义背景壁纸（custom_bg_uri / custom_bg_day_uri / custom_bg_night_uri）
        try {
            SharedPreferences appPrefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
            for (String key : CUSTOM_BG_KEYS) {
                String uriStr = appPrefs.getString(key, "");
                if (TextUtils.isEmpty(uriStr)) continue;
                byte[] imgBytes = readUriOrFileBytes(context, uriStr);
                if (imgBytes != null && imgBytes.length > 0 && imgBytes.length <= 20 * 1024 * 1024) {
                    ZipEntry be = new ZipEntry("media/custom_bg/" + key + ".img");
                    zos.putNextEntry(be);
                    zos.write(imgBytes);
                    zos.closeEntry();
                    hasAny = true;
                }
            }
        } catch (Throwable t) {
            Log.w("BackupManager", "打包自定义背景图失败（忽略）", t);
        }
        return hasAny;
    }

    private static void writeFullBackupZip(Context context, ZipOutputStream zos, BackupData data) throws Exception {
        writeDataOnlyBackupZip(context, zos, data);
        writeMediaOnlyBackupZip(context, zos);
    }

    /**
     * 快速计算媒体文件（资产照片 + 自定义壁纸）的元数据指纹，用于自动同步按需上传媒体包。
     */
    private static String computeMediaFingerprint(Context context) {
        StringBuilder sb = new StringBuilder();
        try {
            java.io.File photoDir = new java.io.File(context.getFilesDir(), "asset_photos");
            java.io.File[] photos = photoDir.exists() ? photoDir.listFiles() : null;
            if (photos != null && photos.length > 0) {
                java.util.Arrays.sort(photos, (a, b) -> a.getName().compareTo(b.getName()));
                for (java.io.File f : photos) {
                    if (f == null || !f.isFile() || f.length() <= 0 || f.length() > 15 * 1024 * 1024) continue;
                    sb.append("p:").append(f.getName()).append(':')
                            .append(f.length()).append(':').append(f.lastModified()).append(';');
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            SharedPreferences appPrefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
            for (String key : CUSTOM_BG_KEYS) {
                String uriStr = appPrefs.getString(key, "");
                if (TextUtils.isEmpty(uriStr)) continue;
                sb.append("bg:").append(key).append('=').append(uriStr);
                try {
                    if (uriStr.startsWith("/")) {
                        java.io.File f = new java.io.File(uriStr);
                        if (f.exists()) sb.append(':').append(f.length()).append(':').append(f.lastModified());
                    } else {
                        Uri u = Uri.parse(uriStr);
                        if ("file".equalsIgnoreCase(u.getScheme()) && u.getPath() != null) {
                            java.io.File f = new java.io.File(u.getPath());
                            if (f.exists()) sb.append(':').append(f.length()).append(':').append(f.lastModified());
                        }
                    }
                } catch (Throwable ignored) {
                }
                sb.append(';');
            }
        } catch (Throwable ignored) {
        }
        if (sb.length() == 0) return "";
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format(Locale.US, "%02x", b));
            }
            return hex.toString();
        } catch (Throwable t) {
            return Integer.toHexString(sb.toString().hashCode());
        }
    }

    private static void restoreMediaOnlyZip(Context context, ZipInputStream zis) throws Exception {
        Map<String, String> restoredCustomBgPaths = new HashMap<>();
        ZipEntry entry;
        while ((entry = zis.getNextEntry()) != null) {
            String name = entry.getName();
            if (name != null && name.startsWith("media/asset_photos/") && !entry.isDirectory()) {
                String fileName = new java.io.File(name).getName();
                if (!TextUtils.isEmpty(fileName)) {
                    java.io.File dir = new java.io.File(context.getFilesDir(), "asset_photos");
                    if (!dir.exists()) dir.mkdirs();
                    writeFileBytes(new java.io.File(dir, fileName), readStreamBytes(zis));
                }
            } else if (name != null && name.startsWith("media/custom_bg/") && name.endsWith(".img") && !entry.isDirectory()) {
                String fileName = new java.io.File(name).getName();
                String key = fileName.substring(0, fileName.length() - 4);
                java.io.File dir = new java.io.File(context.getFilesDir(), "custom_bg");
                if (!dir.exists()) dir.mkdirs();
                java.io.File outFile = new java.io.File(dir, fileName);
                writeFileBytes(outFile, readStreamBytes(zis));
                restoredCustomBgPaths.put(key, Uri.fromFile(outFile).toString());
            }
            zis.closeEntry();
        }
        if (!restoredCustomBgPaths.isEmpty()) {
            SharedPreferences.Editor bgEditor = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit();
            for (Map.Entry<String, String> e : restoredCustomBgPaths.entrySet()) {
                bgEditor.putString(e.getKey(), e.getValue());
            }
            bgEditor.commit();
        }
    }

    private static BackupData readAndRestoreFullBackupZip(Context context, ZipInputStream zis, boolean replaceAll) throws Exception {
        restoreDepth.incrementAndGet();
        try {
            return readAndRestoreFullBackupZipInternal(context, zis, replaceAll);
        } finally {
            restoreDepth.decrementAndGet();
        }
    }

    private static BackupData readAndRestoreFullBackupZipInternal(Context context, ZipInputStream zis, boolean replaceAll) throws Exception {
        BackupData data = null;
        Map<String, String> restoredCustomBgPaths = new HashMap<>();

        ZipEntry entry;
        while ((entry = zis.getNextEntry()) != null) {
            String name = entry.getName();
            if (JSON_FILE_NAME.equals(name)) {
                BufferedReader reader = new BufferedReader(new InputStreamReader(zis, StandardCharsets.UTF_8));
                data = new Gson().fromJson(reader, BackupData.class);
            } else if (A11Y_RULES_ENTRY_NAME.equals(name) && !entry.isDirectory()) {
                try {
                    java.io.File outFile = new java.io.File(context.getFilesDir(), A11Y_RULES_FILE_NAME);
                    writeFileBytes(outFile, readStreamBytes(zis));
                } catch (Throwable t) {
                    Log.w("BackupManager", "恢复无障碍规则集失败（忽略）", t);
                }
            } else if (name != null && name.startsWith("media/asset_photos/") && !entry.isDirectory()) {
                String fileName = new java.io.File(name).getName();
                if (!TextUtils.isEmpty(fileName)) {
                    java.io.File dir = new java.io.File(context.getFilesDir(), "asset_photos");
                    if (!dir.exists()) dir.mkdirs();
                    writeFileBytes(new java.io.File(dir, fileName), readStreamBytes(zis));
                }
            } else if (name != null && name.startsWith("media/custom_bg/") && name.endsWith(".img") && !entry.isDirectory()) {
                String fileName = new java.io.File(name).getName();
                String key = fileName.substring(0, fileName.length() - 4);
                java.io.File dir = new java.io.File(context.getFilesDir(), "custom_bg");
                if (!dir.exists()) dir.mkdirs();
                java.io.File outFile = new java.io.File(dir, fileName);
                writeFileBytes(outFile, readStreamBytes(zis));
                restoredCustomBgPaths.put(key, Uri.fromFile(outFile).toString());
            }
            zis.closeEntry();
        }

        if (data == null) {
            throw new Exception("无法识别的备份文件：未找到数据文件 " + JSON_FILE_NAME);
        }

        // 1. 优先恢复 v9 全量 SharedPreferences（含 AI Key、坚果云 WebDAV、模型预设、提示词、无障碍规则、AA 同步、标签/分类等）
        if (data.allSharedPreferences != null && !data.allSharedPreferences.isEmpty()) {
            for (Map.Entry<String, Map<String, BackupData.PrefItem>> prefEntry : data.allSharedPreferences.entrySet()) {
                String prefName = prefEntry.getKey();
                if (TextUtils.isEmpty(prefName) || isExcludedPrefName(prefName)) continue;
                restoreSharedPreferences(context, prefName, prefEntry.getValue(), true);
            }
        } else {
            // 兼容 v1~v8 老备份
            if (data.expenseCategories != null && !data.expenseCategories.isEmpty()) {
                CategoryManager.saveExpenseCategories(context, data.expenseCategories);
            }
            if (data.incomeCategories != null && !data.incomeCategories.isEmpty()) {
                CategoryManager.saveIncomeCategories(context, data.incomeCategories);
            }
            if (data.autoAssetRules != null && !data.autoAssetRules.isEmpty()) {
                for (String ruleStr : data.autoAssetRules) {
                    AutoAssetManager.AssetRule rule = AutoAssetManager.AssetRule.fromString(ruleStr);
                    if (rule != null) AutoAssetManager.addRule(context, rule);
                }
            }
            if (data.assistantConfig != null) {
                restoreAssistantConfig(context, data.assistantConfig);
            }
            if (data.subCategoryMap != null) {
                for (Map.Entry<String, List<String>> entryMap : data.subCategoryMap.entrySet()) {
                    CategoryManager.saveSubCategories(context, entryMap.getKey(), entryMap.getValue());
                }
            }
            if (data.renewalList != null) {
                new AssistantConfig(context).saveRenewalList(data.renewalList);
            }
            if (data.appPreferences != null) {
                restoreSharedPreferences(context, "app_prefs", data.appPreferences, false);
            }
        }

        // 2. 若 ZIP 中包含自定义背景壁纸，更新 app_prefs 中的路径指向本机已解压文件（跨设备无缝还原壁纸）
        if (!restoredCustomBgPaths.isEmpty()) {
            SharedPreferences.Editor bgEditor = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit();
            for (Map.Entry<String, String> e : restoredCustomBgPaths.entrySet()) {
                bgEditor.putString(e.getKey(), e.getValue());
            }
            bgEditor.commit();
        }

        // 3. 恢复 AI 聊天历史
        if (data.aiChatHistoryJson != null) {
            try {
                java.io.File chatFile = new java.io.File(context.getFilesDir(), "ai_chat_history.json");
                writeFileBytes(chatFile, data.aiChatHistoryJson.getBytes(StandardCharsets.UTF_8));
            } catch (Throwable t) {
                Log.w("BackupManager", "恢复 AI 聊天记录失败（忽略）", t);
            }
        }

        // 4. 恢复周期记账、我的大件、多账本与本机向量学习样本
        AppDatabase db = AppDatabase.getDatabase(context);
        if (data.recurringRules != null) {
            db.recurringRuleDao().deleteAll();
            for (com.example.budgetapp.database.RecurringRule rule : data.recurringRules) {
                if (rule == null) continue;
                rule.id = 0;
                db.recurringRuleDao().insert(rule);
            }
        }
        if (data.bigItems != null) {
            db.bigItemDao().deleteAll();
            for (com.example.budgetapp.database.BigItem item : data.bigItems) {
                if (item == null) continue;
                item.id = 0;
                db.bigItemDao().insert(item);
            }
        }
        if (data.vectorSamples != null) {
            try {
                db.categoryVectorDao().deleteAll();
                List<com.example.budgetapp.database.CategoryVector> toInsert = new ArrayList<>();
                for (BackupData.VectorSampleBackup dto : data.vectorSamples) {
                    if (dto == null || dto.vectorBase64 == null || dto.textHash == null) continue;
                    byte[] vecBytes = android.util.Base64.decode(dto.vectorBase64, android.util.Base64.NO_WRAP);
                    com.example.budgetapp.database.CategoryVector cv = new com.example.budgetapp.database.CategoryVector();
                    cv.textHash = dto.textHash;
                    cv.rawText = dto.rawText != null ? dto.rawText : "";
                    cv.coreText = dto.coreText != null ? dto.coreText : "";
                    cv.type = dto.type;
                    cv.category = dto.category != null ? dto.category : "";
                    cv.subCategory = dto.subCategory != null ? dto.subCategory : "";
                    cv.vector = vecBytes;
                    cv.weight = dto.weight;
                    cv.hitCount = dto.hitCount;
                    cv.source = dto.source;
                    cv.transactionId = dto.transactionId;
                    cv.modelVersion = dto.modelVersion != null ? dto.modelVersion : com.example.budgetapp.vector.VectorConfig.MODEL_VERSION;
                    cv.createdAt = dto.createdAt;
                    cv.lastHitAt = dto.lastHitAt;
                    toInsert.add(cv);
                }
                if (!toInsert.isEmpty()) {
                    db.categoryVectorDao().insertAll(toInsert);
                }
                com.example.budgetapp.vector.CategoryVectorStore.get(context).invalidateAll();
            } catch (Throwable t) {
                Log.w("BackupManager", "恢复本机向量样本失败（忽略）", t);
            }
        }

        restoreLedgersAndNormalizeRecords(context, data, replaceAll);
        com.example.budgetapp.util.LedgerManager.reloadFromPreferences(context);
        return data;
    }

    private static Set<String> collectAllAppPrefNames(Context context) {
        Set<String> names = new HashSet<>();
        for (String n : KNOWN_PREFS_NAMES) names.add(n);
        try {
            java.io.File prefsDir = new java.io.File(context.getApplicationInfo().dataDir, "shared_prefs");
            java.io.File[] files = prefsDir.exists() ? prefsDir.listFiles() : null;
            if (files != null) {
                for (java.io.File f : files) {
                    String fn = f.getName();
                    if (fn.endsWith(".xml")) {
                        String prefName = fn.substring(0, fn.length() - 4);
                        if (!isExcludedPrefName(prefName)) {
                            names.add(prefName);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return names;
    }

    private static boolean isExcludedPrefName(String prefName) {
        if (TextUtils.isEmpty(prefName)) return true;
        return prefName.startsWith("demo_backup_")
                || prefName.startsWith("androidx.")
                || prefName.startsWith("com.google.")
                || prefName.startsWith("WebView")
                || prefName.contains("Firebase");
    }

    private static boolean isDeviceBoundSecretKey(String prefName, String key) {
        if (key == null) return false;
        if (WEBDAV_PREFS_NAME.equals(prefName) && "webdav_password".equals(key)) {
            return true;
        }
        if ("app_prefs".equals(prefName)) {
            return com.example.budgetapp.ai.AiConfig.KEY_API_KEY.equals(key)
                    || com.example.budgetapp.ai.AiConfig.KEY_TEXT_API_KEY.equals(key)
                    || com.example.budgetapp.ai.AiConfig.KEY_VISION_API_KEY.equals(key)
                    || com.example.budgetapp.ai.AiConfig.KEY_AUDIO_API_KEY.equals(key);
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, BackupData.PrefItem> serializeSharedPreferences(Context context, String prefName) {
        Map<String, BackupData.PrefItem> map = new HashMap<>();
        SharedPreferences prefs = context.getSharedPreferences(prefName, Context.MODE_PRIVATE);
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            String key = entry.getKey();
            Object val = entry.getValue();
            if (val == null || isDeviceBoundSecretKey(prefName, key)) continue;
            if (val instanceof String && com.example.budgetapp.util.SecurePrefsHelper.isEncryptedValue((String) val)) {
                // 跳过本机 Android Keystore 绑定的密文，避免跨设备恢复后无法解密
                continue;
            }
            if (val instanceof Set) {
                List<String> list = new ArrayList<>();
                for (Object elem : (Set<?>) val) {
                    if (elem != null) list.add(String.valueOf(elem));
                }
                map.put(key, new BackupData.PrefItem(list));
            } else {
                String type = val.getClass().getSimpleName();
                map.put(key, new BackupData.PrefItem(type, String.valueOf(val)));
            }
        }
        return map;
    }

    private static void restoreSharedPreferences(Context context, String prefName, Map<String, BackupData.PrefItem> items, boolean clearFirst) {
        if (items == null) return;
        SharedPreferences prefs = context.getSharedPreferences(prefName, Context.MODE_PRIVATE);
        // 保留本机已配置的敏感凭据（AI API Key / WebDAV 密码），避免同机恢复覆盖清零
        Map<String, String> preservedSecrets = new HashMap<>();
        if (clearFirst) {
            for (Map.Entry<String, ?> existing : prefs.getAll().entrySet()) {
                String k = existing.getKey();
                Object v = existing.getValue();
                if (isDeviceBoundSecretKey(prefName, k) && v instanceof String && !((String) v).isEmpty()) {
                    preservedSecrets.put(k, (String) v);
                }
            }
        }
        SharedPreferences.Editor editor = prefs.edit();
        if (clearFirst) {
            editor.clear();
            for (Map.Entry<String, String> sec : preservedSecrets.entrySet()) {
                editor.putString(sec.getKey(), sec.getValue());
            }
        }
        for (Map.Entry<String, BackupData.PrefItem> entryMap : items.entrySet()) {
            String key = entryMap.getKey();
            BackupData.PrefItem item = entryMap.getValue();
            if (key == null || item == null) continue;
            if (isDeviceBoundSecretKey(prefName, key)) continue;
            try {
                if ("StringSet".equals(item.type) && item.stringSet != null) {
                    editor.putStringSet(key, new HashSet<>(item.stringSet));
                    continue;
                }
                if (item.value == null) continue;
                if (com.example.budgetapp.util.SecurePrefsHelper.isEncryptedValue(item.value)) {
                    continue;
                }
                switch (item.type == null ? "String" : item.type) {
                    case "Boolean": editor.putBoolean(key, Boolean.parseBoolean(item.value)); break;
                    case "Integer": editor.putInt(key, Integer.parseInt(item.value)); break;
                    case "Float": editor.putFloat(key, Float.parseFloat(item.value)); break;
                    case "Long": editor.putLong(key, Long.parseLong(item.value)); break;
                    default: editor.putString(key, item.value); break;
                }
            } catch (Exception e) {
                Log.e("BackupManager", "恢复配置异常: " + prefName + "/" + key, e);
            }
        }
        editor.commit();
    }

    private static byte[] readFileBytes(java.io.File f) throws java.io.IOException {
        try (java.io.FileInputStream fis = new java.io.FileInputStream(f)) {
            return readStreamBytes(fis);
        }
    }

    private static byte[] readUriOrFileBytes(Context context, String uriStr) {
        try {
            if (uriStr.startsWith("/")) {
                java.io.File f = new java.io.File(uriStr);
                if (f.exists() && f.isFile()) return readFileBytes(f);
                return null;
            }
            Uri u = Uri.parse(uriStr);
            if ("file".equalsIgnoreCase(u.getScheme()) && u.getPath() != null) {
                java.io.File f = new java.io.File(u.getPath());
                if (f.exists() && f.isFile()) return readFileBytes(f);
                return null;
            }
            try (InputStream in = context.getContentResolver().openInputStream(u)) {
                return in != null ? readStreamBytes(in) : null;
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static byte[] readStreamBytes(InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    private static void writeFileBytes(java.io.File outFile, byte[] bytes) throws java.io.IOException {
        try (java.io.FileOutputStream fos = new java.io.FileOutputStream(outFile)) {
            fos.write(bytes);
            fos.flush();
        }
    }



    // ============================================================================================
    // 第三方记账应用与官方模板导入（已拆分至 ThirdPartyBillImporters，此处保留静态门面以兼容调用方）
    // ============================================================================================
    public static BackupData importFromYimu(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        return com.example.budgetapp.backup.importers.ThirdPartyBillImporters.importFromYimu(context, uri, allAssets);
    }

    public static BackupData importFromVerifin(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        return com.example.budgetapp.backup.importers.ThirdPartyBillImporters.importFromVerifin(context, uri, allAssets);
    }

    public static void exportBillTemplateCsv(Context context, Uri uri) throws Exception {
        com.example.budgetapp.backup.importers.ThirdPartyBillImporters.exportBillTemplateCsv(context, uri);
    }

    public static boolean isStandardBillTemplate(Context context, Uri uri) {
        return com.example.budgetapp.backup.importers.ThirdPartyBillImporters.isStandardBillTemplate(context, uri);
    }

    public static BackupData importFromBillTemplate(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        return com.example.budgetapp.backup.importers.ThirdPartyBillImporters.importFromBillTemplate(context, uri, allAssets);
    }

    public static BackupData importFromXiaomi(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        return com.example.budgetapp.backup.importers.ThirdPartyBillImporters.importFromXiaomi(context, uri, allAssets);
    }

    public static BackupData importFromFeiya(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        return com.example.budgetapp.backup.importers.ThirdPartyBillImporters.importFromFeiya(context, uri, allAssets);
    }

    public static BackupData importFromKapi(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        return com.example.budgetapp.backup.importers.ThirdPartyBillImporters.importFromKapi(context, uri, allAssets);
    }

    public static BackupData importFromXiaoqing(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        return com.example.budgetapp.backup.importers.ThirdPartyBillImporters.importFromXiaoqing(context, uri, allAssets);
    }

    public static BackupData importFromQianji(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        return com.example.budgetapp.backup.importers.ThirdPartyBillImporters.importFromQianji(context, uri, allAssets);
    }

    public static BackupData importFromBeeCount(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        return com.example.budgetapp.backup.importers.ThirdPartyBillImporters.importFromBeeCount(context, uri, allAssets);
    }
    public static BackupData importFromZip(Context context, Uri uri) throws Exception {
         try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             ZipInputStream zis = new ZipInputStream(inputStream)) {
            return readAndRestoreFullBackupZip(context, zis, true);
        }
    }

    // ============================================================================================
    // Excel (CSV) 导出/导入
    // ============================================================================================

    public static void exportToExcel(Context context, Uri uri, List<Transaction> transactions, List<AssetAccount> assets) throws Exception {
        if (transactions == null) transactions = new ArrayList<>();
        if (assets == null) assets = new ArrayList<>();

        Map<Integer, String> assetMap = new HashMap<>();
        for (AssetAccount asset : assets) {
            assetMap.put(asset.id, asset.name);
        }

        StringBuilder csvBuilder = new StringBuilder();
        csvBuilder.append('\ufeff'); // BOM

        // 【修改】写入顺序：先写配置数据，最后写交易记录

        // -------------------------
        // 1. 资产列表 (原第2部分，现移至第1)
        // -------------------------
        csvBuilder.append("=== 资产账户列表 ===\n");
        // 【修改】加入 "计入总资产" 和 "图标"
        csvBuilder.append("ID,账户名称,余额,类型,币种,计入总资产,图标,资产分类\n");
        for (AssetAccount asset : assets) {
            csvBuilder.append(asset.id).append(",");
            csvBuilder.append(escapeCsv(asset.name)).append(",");
            csvBuilder.append(asset.amount).append(",");
            String assetTypeStr;
            switch (asset.type) {
                case 1: assetTypeStr = "负债"; break;
                case 2: assetTypeStr = "借出"; break;
                default: assetTypeStr = "资产"; break;
            }
            csvBuilder.append(assetTypeStr).append(",");
            String symbol = (asset.currencySymbol == null) ? "¥" : asset.currencySymbol;
            csvBuilder.append(escapeCsv(symbol)).append(",");
            csvBuilder.append(asset.isIncludedInTotal).append(",");
            csvBuilder.append(escapeCsv(asset.svgIcon == null ? "" : asset.svgIcon)).append(",");
            csvBuilder.append(escapeCsv(asset.assetCategory == null ? "" : asset.assetCategory)).append("\n");
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 2. 分类预设
        // -------------------------
        csvBuilder.append("=== 分类预设配置 ===\n");
        csvBuilder.append("分类类型,分类名称\n");
        List<String> expenseCategories = CategoryManager.getExpenseCategories(context);
        for (String category : expenseCategories) {
            csvBuilder.append("支出,").append(escapeCsv(category)).append("\n");
        }
        List<String> incomeCategories = CategoryManager.getIncomeCategories(context);
        for (String category : incomeCategories) {
            csvBuilder.append("收入,").append(escapeCsv(category)).append("\n");
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 3. 二级分类配置
        // -------------------------
        csvBuilder.append("=== 二级分类配置 ===\n");
        csvBuilder.append("一级分类,二级分类列表\n");
        List<String> allCats = new ArrayList<>(expenseCategories);
        allCats.addAll(incomeCategories);
        for (String parent : allCats) {
            List<String> subs = CategoryManager.getSubCategories(context, parent);
            if (subs != null && !subs.isEmpty()) {
                csvBuilder.append(escapeCsv(parent)).append(",")
                          .append(escapeCsv(TextUtils.join("|", subs))).append("\n");
            }
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 4. 记账助手配置
        // -------------------------
        csvBuilder.append("=== 记账助手配置 ===\n");
        csvBuilder.append("配置项,值\n");
        AssistantConfig config = new AssistantConfig(context);
        csvBuilder.append("自动记账开关,").append(config.isEnabled()).append("\n");
//        csvBuilder.append("退款监听,").append(config.isRefundEnabled()).append("\n");
        csvBuilder.append("资产模块,").append(config.isAssetsEnabled()).append("\n");
        csvBuilder.append("默认资产ID,").append(config.getDefaultAssetId()).append("\n");
        csvBuilder.append("工作日加班倍率,").append(config.getWeekdayOvertimeRate()).append("\n");
        csvBuilder.append("节假日加班倍率,").append(config.getHolidayOvertimeRate()).append("\n");
        csvBuilder.append("月薪底薪,").append(config.getMonthlyBaseSalary()).append("\n");
        csvBuilder.append("支出关键字,").append(escapeCsv(joinSet(config.getExpenseKeywords()))).append("\n");
        csvBuilder.append("收入关键字,").append(escapeCsv(joinSet(config.getIncomeKeywords()))).append("\n");
        csvBuilder.append("\n\n");

        // -------------------------
        // 5. 自动资产规则
        // -------------------------
        csvBuilder.append("=== 自动资产规则 ===\n");
        csvBuilder.append("应用包名,关键字,绑定资产ID\n");
        List<AutoAssetManager.AssetRule> rules = AutoAssetManager.getRules(context);
        for (AutoAssetManager.AssetRule rule : rules) {
            csvBuilder.append(escapeCsv(rule.packageName)).append(",");
            csvBuilder.append(escapeCsv(rule.keyword)).append(",");
            csvBuilder.append(rule.assetId).append("\n");
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 6. 应用偏好设置 (找到这部分，加入类型列)
        // -------------------------
        csvBuilder.append("=== 应用偏好设置 ===\n");
        csvBuilder.append("键,类型,值\n"); // 【修复】增加"类型"列
        SharedPreferences prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            Object val = entry.getValue();
            if (val == null) continue;
            String type = val.getClass().getSimpleName();
            csvBuilder.append(escapeCsv(entry.getKey())).append(",")
                    .append(escapeCsv(type)).append(",")
                    .append(escapeCsv(String.valueOf(val))).append("\n");
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 7. 自动续费设置【新增】
        // -------------------------
        csvBuilder.append("=== 自动续费设置 ===\n");
        csvBuilder.append("JSON数据\n");
        List<RenewalItem> renewals = new AssistantConfig(context).getRenewalList();
        for (RenewalItem item : renewals) {
            csvBuilder.append(escapeCsv(item.toJson())).append("\n");
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 8. 交易记录
        // -------------------------
        csvBuilder.append("=== 交易记录 ===\n");
        // 【修改】加入币种
        csvBuilder.append("交易ID,时间,类型,分类,金额,资产账户,记录标识,备注,二级分类,币种\n");
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA);

        for (Transaction t : transactions) {
            csvBuilder.append(t.id).append(",");
            csvBuilder.append(sdf.format(new Date(t.date))).append(",");
            String typeStr = (t.type == 0) ? "支出" : (t.type == 1 ? "收入" : "其他");
            csvBuilder.append(typeStr).append(",");
            csvBuilder.append(escapeCsv(t.category)).append(",");
            csvBuilder.append(t.amount).append(",");
            String assetName = assetMap.get(t.assetId);
            if (assetName == null) assetName = "未知账户";
            csvBuilder.append(escapeCsv(assetName)).append(",");
            csvBuilder.append(escapeCsv(t.note)).append(",");
            csvBuilder.append(escapeCsv(t.remark)).append(",");
            csvBuilder.append(escapeCsv(t.subCategory)).append(",");
            String currency = (t.currencySymbol == null) ? "¥" : t.currencySymbol;
            csvBuilder.append(escapeCsv(currency)).append("\n"); // 【新增】多币种支持
        }

        try (OutputStream outputStream = context.getContentResolver().openOutputStream(uri)) {
            outputStream.write(csvBuilder.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    public static BackupData importFromExcel(Context context, Uri uri) throws Exception {
        List<String> lines = new ArrayList<>();
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
        }

        if (lines.isEmpty()) {
            throw new Exception("文件内容为空");
        }

        if (lines.get(0).startsWith("\ufeff")) {
            lines.set(0, lines.get(0).substring(1));
        }

        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> assets = new ArrayList<>();
        List<String> expenseCats = new ArrayList<>();
        List<String> incomeCats = new ArrayList<>();
        
        List<List<String>> transactionRows = new ArrayList<>();
        List<List<String>> assetRows = new ArrayList<>();
        List<List<String>> categoryRows = new ArrayList<>();
        List<List<String>> assistantRows = new ArrayList<>(); 
        List<List<String>> ruleRows = new ArrayList<>();
        List<List<String>> subCategoryRows = new ArrayList<>();
        List<List<String>> appPrefsRows = new ArrayList<>(); // 【新增】
        List<List<String>> renewalRows = new ArrayList<>(); // 【新增】


        // 默认状态：0=交易, 1=资产, 2=分类, 3=助手, 4=规则, 5=二级分类
        // 如果没有明确Header（旧版备份），默认认为是交易记录
        int currentSection = 0; 

        for (String line : lines) {
            String trimmed = line.trim();
            if (TextUtils.isEmpty(trimmed)) continue;

            // 检测区块头
            if (trimmed.contains("=== 交易记录 ===")) { // 新增检测
                currentSection = 0; continue;
            } else if (trimmed.contains("=== 资产账户列表 ===")) {
                currentSection = 1; continue;
            } else if (trimmed.contains("=== 分类预设配置 ===")) {
                currentSection = 2; continue;
            } else if (trimmed.contains("=== 二级分类配置 ===")) {
                currentSection = 5; continue;
            } else if (trimmed.contains("=== 记账助手配置 ===")) {
                currentSection = 3; continue;
            } else if (trimmed.contains("=== 自动资产规则 ===")) {
                currentSection = 4; continue;
            }  else if (trimmed.contains("=== 应用偏好设置 ===")) { // 【新增】
                currentSection = 6; continue;
            } else if (trimmed.contains("=== 自动续费设置 ===")) { // 【新增】
                currentSection = 7; continue;
            } else if (trimmed.startsWith("交易ID,") || trimmed.startsWith("ID,")
                    || trimmed.startsWith("分类类型,") || trimmed.startsWith("配置项,")
                    || trimmed.startsWith("应用包名,") || trimmed.startsWith("一级分类,")) {
                // 跳过表头
                continue;
            }

            List<String> tokens = parseCsvLine(line);
            if (tokens.isEmpty()) continue;

            if (currentSection == 0) transactionRows.add(tokens);
            else if (currentSection == 1) assetRows.add(tokens);
            else if (currentSection == 2) categoryRows.add(tokens);
            else if (currentSection == 3) assistantRows.add(tokens);
            else if (currentSection == 4) ruleRows.add(tokens);
            else if (currentSection == 5) subCategoryRows.add(tokens);
            else if (currentSection == 6) appPrefsRows.add(tokens); // 【新增】
            else if (currentSection == 7) renewalRows.add(tokens); // 【新增】
        }

        // 解析资产 (ID映射)
        Map<String, Integer> assetNameToIdMap = new HashMap<>();
        for (List<String> row : assetRows) {
            if (row.size() < 2) continue;
            try {
                int id = Integer.parseInt(row.get(0));
                String name = row.get(1);
                double amount = parseDoubleSafe(row.size() > 2 ? row.get(2) : "0");
                String typeStr = row.size() > 3 ? row.get(3) : "资产";
                String symbol = row.size() > 4 ? row.get(4) : "¥";

                // 【必须加上这一行】声明 included 变量，读取 Excel 第6列(索引为5)的数据
                boolean included = row.size() <= 5 || Boolean.parseBoolean(row.get(5));

                int type = 0;
                if ("负债".equals(typeStr)) type = 1;
                else if ("借出".equals(typeStr)) type = 2;
                AssetAccount asset = new AssetAccount(name, amount, type);
                asset.id = id;
                asset.currencySymbol = symbol;
                asset.svgIcon = row.size() > 6 ? row.get(6) : "";
                asset.assetCategory = row.size() > 7 ? row.get(7) : "";
                asset.isIncludedInTotal = included; // 【新增】计入总资产
                assets.add(asset);
                assetNameToIdMap.put(name, id);
            } catch (Exception e) {
                Log.e("BackupManager", "解析资产行失败", e);
            }
        }

        // 解析交易
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA);
        for (List<String> row : transactionRows) {
            // 至少要有到金额的列
            if (row.size() < 5) continue;
            try {
                Transaction t = new Transaction();
                try { t.id = Integer.parseInt(row.get(0)); } catch (Exception e) { t.id = 0; }
                Date date = sdf.parse(row.get(1));
                t.date = (date != null) ? date.getTime() : System.currentTimeMillis();
                String typeStr = row.get(2);
                t.type = "收入".equals(typeStr) ? 1 : ("支出".equals(typeStr) ? 0 : 2);
                t.category = row.get(3);
                t.amount = parseDoubleSafe(row.get(4));
                String assetName = (row.size() > 5) ? row.get(5) : "";
                t.assetId = assetNameToIdMap.containsKey(assetName) ? assetNameToIdMap.get(assetName) : 0;
                t.note = (row.size() > 6) ? row.get(6) : "";
                t.remark = (row.size() > 7) ? row.get(7) : "";
                t.subCategory = (row.size() > 8) ? row.get(8) : "";
                t.currencySymbol = (row.size() > 9) ? row.get(9) : "¥"; // 【新增】恢复多币种
                transactions.add(t);
            } catch (Exception e) {
                Log.e("BackupManager", "解析交易行失败", e);
            }
        }

        // 【修复】按照带类型的三列格式恢复配置。如果是旧版两列格式，则进行智能数据类型推断
        SharedPreferences.Editor editor = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit();
        for (List<String> row : appPrefsRows) {
            if (row.size() < 2) continue;

            String key = row.get(0);

            // 兼容旧版本：只有「键、值」两列的情况
            if (row.size() == 2) {
                String val = row.get(1);
                if ("true".equalsIgnoreCase(val) || "false".equalsIgnoreCase(val)) {
                    editor.putBoolean(key, Boolean.parseBoolean(val));
                } else if (val.matches("-?\\d+")) {
                    // 纯整数（识别 Int 或 Long，比如 budget_start_time 是个极大的 Long 时间戳）
                    try {
                        long longVal = Long.parseLong(val);
                        if (longVal >= Integer.MIN_VALUE && longVal <= Integer.MAX_VALUE) {
                            editor.putInt(key, (int) longVal);
                        } else {
                            editor.putLong(key, longVal);
                        }
                    } catch (NumberFormatException e) {
                        editor.putString(key, val);
                    }
                } else if (val.matches("-?\\d+\\.\\d+")) {
                    // 浮点数（识别 Float，比如 budget_cat_交通 的 100.0）
                    try {
                        editor.putFloat(key, Float.parseFloat(val));
                    } catch (NumberFormatException e) {
                        editor.putString(key, val);
                    }
                } else {
                    // 普通字符串（如 URI）
                    editor.putString(key, val);
                }
                continue;
            }

            // 新版本：包含「键、类型、值」三列的情况
            String type = row.get(1);
            String val = row.get(2);
            try {
                if ("Boolean".equals(type)) editor.putBoolean(key, Boolean.parseBoolean(val));
                else if ("Integer".equals(type)) editor.putInt(key, Integer.parseInt(val));
                else if ("Float".equals(type)) editor.putFloat(key, Float.parseFloat(val));
                else if ("Long".equals(type)) editor.putLong(key, Long.parseLong(val));
                else editor.putString(key, val);
            } catch (Exception e) {
                Log.e("BackupManager", "Excel解析配置行失败", e);
            }
        }
        editor.apply();
        // 解析分类
        for (List<String> row : categoryRows) {
            if (row.size() < 2) continue;
            String type = row.get(0);
            String name = row.get(1);
            if ("支出".equals(type)) {
                if (!expenseCats.contains(name)) expenseCats.add(name);
            } else if ("收入".equals(type)) {
                if (!incomeCats.contains(name)) incomeCats.add(name);
            }
        }

        // 解析二级分类
        Map<String, List<String>> restoredSubMap = new HashMap<>();
        for (List<String> row : subCategoryRows) {
            if (row.size() < 2) continue;
            String parent = row.get(0);
            String subsStr = row.get(1);
            if (!TextUtils.isEmpty(subsStr)) {
                String[] subsArr = subsStr.split("\\|");
                List<String> subList = new ArrayList<>();
                for (String s : subsArr) {
                    if (!TextUtils.isEmpty(s)) subList.add(s);
                }
                CategoryManager.saveSubCategories(context, parent, subList);
                restoredSubMap.put(parent, subList);
            }
        }

        // 解析助手配置
        BackupData.AssistantConfigData restoredConfig = new BackupData.AssistantConfigData();
        AssistantConfig currentConfig = new AssistantConfig(context);
        // 初始化为当前值，防止文件缺少配置
        restoredConfig.enableAutoTrack = currentConfig.isEnabled();
//        restoredConfig.enableRefund = currentConfig.isRefundEnabled();
        restoredConfig.enableAssets = currentConfig.isAssetsEnabled();
        restoredConfig.defaultAssetId = currentConfig.getDefaultAssetId();
        
        for (List<String> row : assistantRows) {
            if (row.size() < 2) continue;
            String key = row.get(0);
            String val = row.get(1);
            try {
                switch (key) {
                    case "自动记账开关": restoredConfig.enableAutoTrack = Boolean.parseBoolean(val); break;
                    case "退款监听": restoredConfig.enableRefund = Boolean.parseBoolean(val); break;
                    case "资产模块": restoredConfig.enableAssets = Boolean.parseBoolean(val); break;
                    case "默认资产ID": restoredConfig.defaultAssetId = Integer.parseInt(val); break;
                    case "工作日加班倍率": restoredConfig.weekdayRate = Float.parseFloat(val); break;
                    case "节假日加班倍率": restoredConfig.holidayRate = Float.parseFloat(val); break;
                    case "月薪底薪": restoredConfig.monthlyBaseSalary = Float.parseFloat(val); break;
                    case "支出关键字": restoredConfig.expenseKeywords = splitSet(val); break;
                    case "收入关键字": restoredConfig.incomeKeywords = splitSet(val); break;
                }
            } catch (Exception e) {
                Log.e("BackupManager", "解析配置行失败: " + key, e);
            }
        }
        restoreAssistantConfig(context, restoredConfig);

        // 解析自动资产规则
        List<String> restoredRules = new ArrayList<>();
        for (List<String> row : ruleRows) {
            if (row.size() < 3) continue;
            String pkg = row.get(0);
            String kw = row.get(1);
            try {
                int id = Integer.parseInt(row.get(2));
                AutoAssetManager.AssetRule rule = new AutoAssetManager.AssetRule(pkg, kw, id);
                AutoAssetManager.addRule(context, rule);
                restoredRules.add(rule.toString());
            } catch (Exception e) {
                Log.e("BackupManager", "解析规则行失败", e);
            }
        }

        // 【新增】解析自动续费设置并存入
        List<RenewalItem> restoredRenewals = new ArrayList<>();
        for (List<String> row : renewalRows) {
            if (row.size() < 1) continue;
            try {
                restoredRenewals.add(RenewalItem.fromJson(row.get(0)));
            } catch (Exception e) {
                // ignore
            }
        }
        if (!restoredRenewals.isEmpty()) {
            new AssistantConfig(context).saveRenewalList(restoredRenewals);
        }

        BackupData data = new BackupData(transactions, assets);
        data.expenseCategories = expenseCats;
        data.incomeCategories = incomeCats;
        data.assistantConfig = restoredConfig;
        data.autoAssetRules = restoredRules;
        data.subCategoryMap = restoredSubMap;
        return data;
    }

    // ============================================================================================
    // 微信账单导入 (支持 .xlsx 和 .csv)
    // ============================================================================================

    public static BackupData importFromWeChat(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        return com.example.budgetapp.backup.importers.ThirdPartyBillImporters.importFromWeChat(context, uri, allAssets);
    }

    public static BackupData importFromAlipay(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        return com.example.budgetapp.backup.importers.ThirdPartyBillImporters.importFromAlipay(context, uri, allAssets);
    }
    // ... (rest of the helper methods: restoreAssistantConfig, joinSet, splitSet, parseCsvLine, parseDoubleSafe, escapeCsv remain unchanged) ...
    private static void restoreAssistantConfig(Context context, BackupData.AssistantConfigData cd) {
        if (cd == null) return;
        AssistantConfig config = new AssistantConfig(context);
        config.setEnabled(cd.enableAutoTrack);
//        config.setRefundEnabled(cd.enableRefund);
        config.setAssetsEnabled(cd.enableAssets);
        config.setDefaultAssetId(cd.defaultAssetId);
        config.setWeekdayOvertimeRate(cd.weekdayRate);
        config.setHolidayOvertimeRate(cd.holidayRate);
        config.setMonthlyBaseSalary(cd.monthlyBaseSalary);

        if (cd.expenseKeywords != null) {
            for (String k : cd.expenseKeywords) config.addExpenseKeyword(k);
        }
        if (cd.incomeKeywords != null) {
            for (String k : cd.incomeKeywords) config.addIncomeKeyword(k);
        }
    }

    private static String joinSet(Set<String> set) {
        if (set == null || set.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String s : set) {
            if (sb.length() > 0) sb.append("|");
            sb.append(s);
        }
        return sb.toString();
    }

    private static Set<String> splitSet(String val) {
        Set<String> set = new HashSet<>();
        if (TextUtils.isEmpty(val)) return set;
        String[] parts = val.split("\\|");
        for (String p : parts) {
            if (!TextUtils.isEmpty(p)) set.add(p);
        }
        return set;
    }

    private static List<String> parseCsvLine(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '\"') {
                    sb.append('\"'); i++; 
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == ',' && !inQuotes) {
                tokens.add(sb.toString()); sb.setLength(0);
            } else {
                sb.append(c);
            }
        }
        tokens.add(sb.toString());
        return tokens;
    }

    private static double parseDoubleSafe(String val) {
        try { return Double.parseDouble(val); } catch (Exception e) { return 0.0; }
    }
    
    private static String escapeCsv(String value) {
        if (value == null) return "";
        String result = value.replace("\"", "\"\""); 
        if (result.contains(",") || result.contains("\n") || result.contains("\"")) {
            return "\"" + result + "\"";
        }
        return result;
    }

    // ============================================================================================
    // WebDAV 备份上传（串行互斥 + 临时文件流式传输 + PUT.tmp -> MOVE 原子替换 + 媒体分离按需上传）
    // ============================================================================================
    public static void uploadToWebDAV(Context context, String webdavUrl, String username, String password, List<Transaction> transactions, List<AssetAccount> assets, List<Goal> goals) throws Exception {
        Context appCtx = context.getApplicationContext();
        uploadToWebDAVInternal(appCtx, webdavUrl, username, password, transactions, assets, goals, false);
        // 手动上传成功后一并清除脏标记与历史错误
        appCtx.getSharedPreferences(WEBDAV_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_WEBDAV_SYNC_DIRTY, false)
                .remove(KEY_WEBDAV_LAST_ERROR)
                .apply();
    }

    private static void uploadToWebDAVInternal(
            Context appCtx,
            String webdavUrl,
            String username,
            String password,
            List<Transaction> transactions,
            List<AssetAccount> assets,
            List<Goal> goals,
            boolean isAutoSync
    ) throws Exception {
        synchronized (UPLOAD_MUTEX) {
            SharedPreferences prefs = appCtx.getSharedPreferences(WEBDAV_PREFS_NAME, Context.MODE_PRIVATE);
            int currentTxCount = transactions == null ? 0 : transactions.size();

            // 0. 自动同步防空库/骤降覆盖保护：防止换机或清空数据后静默覆盖云端完整账本
            if (isAutoSync) {
                int lastTxCount = prefs.getInt(KEY_WEBDAV_LAST_TX_COUNT, -1);
                boolean emptyOverwrite = lastTxCount > 0 && currentTxCount == 0;
                boolean sharpDrop = lastTxCount >= 20 && currentTxCount * 2 < lastTxCount;
                if (emptyOverwrite || sharpDrop) {
                    String guardMsg = "已触发防误覆盖保护：本地账单数由 " + lastTxCount + " 骤降至 " + currentTxCount
                            + "，已拦截自动上传；如确认覆盖云端请手动执行备份";
                    Log.w("BackupManager", guardMsg);
                    throw new IllegalStateException(guardMsg);
                }
            }

            BackupData data = buildFullBackupData(appCtx, transactions, assets, goals);

            String dirUrlStr = webdavUrl.trim();
            if (!dirUrlStr.endsWith("/")) dirUrlStr += "/";

            String auth = username + ":" + password;
            String encodedAuth = android.util.Base64.encodeToString(
                    auth.getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP);

            // 1. 确保目录存在（同一目录仅首次 MKCOL，减少多余请求）
            if (!dirUrlStr.equals(lastVerifiedDirUrl)) {
                ensureWebDavDirectory(dirUrlStr, encodedAuth);
                lastVerifiedDirUrl = dirUrlStr;
            }

            // 1.5 云端多版本历史快照轮转（保留最近 3 份 budget_backup_history_1~3.zip，手动上传或距上次快照 ≥ 1 小时触发）
            long nowMs = System.currentTimeMillis();
            long lastSnapshotMs = prefs.getLong(KEY_WEBDAV_LAST_SNAPSHOT_TIME, 0L);
            boolean shouldRotateSnapshot = !isAutoSync || (nowMs - lastSnapshotMs >= WEBDAV_SNAPSHOT_MIN_INTERVAL_MS);
            if (shouldRotateSnapshot) {
                rotateWebDavHistoryBestEffort(dirUrlStr, encodedAuth);
            }

            // 2. 先将轻量数据包写入本地临时文件，再通过固定长度流式 PUT + MOVE 原子上传（避免大包占堆内存 OOM 或写坏云端文件）
            java.io.File dataTmpFile = new java.io.File(appCtx.getCacheDir(), "webdav_data_upload_" + System.currentTimeMillis() + ".zip");
            try {
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(dataTmpFile);
                     java.io.BufferedOutputStream bos = new java.io.BufferedOutputStream(fos);
                     ZipOutputStream zos = new ZipOutputStream(bos)) {
                    writeDataOnlyBackupZip(appCtx, zos, data);
                }
                putFileToWebDavAtomic(dirUrlStr, encodedAuth, WEBDAV_DATA_FILE, WEBDAV_DATA_TMP_FILE, dataTmpFile);
                SharedPreferences.Editor successEditor = prefs.edit()
                        .putInt(KEY_WEBDAV_LAST_TX_COUNT, currentTxCount);
                if (shouldRotateSnapshot) {
                    successEditor.putLong(KEY_WEBDAV_LAST_SNAPSHOT_TIME, nowMs);
                }
                successEditor.apply();
            } finally {
                if (dataTmpFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    dataTmpFile.delete();
                }
            }

            // 3. 媒体文件（壁纸 + 资产照片）独立打包为 budget_media.zip，按指纹变化按需上传，避免每次记账重复上传几十 MB 壁纸
            String mediaFingerprint = computeMediaFingerprint(appCtx);
            String lastMediaHash = prefs.getString(KEY_WEBDAV_LAST_MEDIA_HASH, "");
            boolean shouldUploadMedia = !TextUtils.isEmpty(mediaFingerprint)
                    && (!isAutoSync || !mediaFingerprint.equals(lastMediaHash));

            if (shouldUploadMedia) {
                java.io.File mediaTmpFile = new java.io.File(appCtx.getCacheDir(), "webdav_media_upload_" + System.currentTimeMillis() + ".zip");
                try {
                    boolean hasMediaEntries;
                    try (java.io.FileOutputStream fos = new java.io.FileOutputStream(mediaTmpFile);
                         java.io.BufferedOutputStream bos = new java.io.BufferedOutputStream(fos);
                         ZipOutputStream zos = new ZipOutputStream(bos)) {
                        hasMediaEntries = writeMediaOnlyBackupZip(appCtx, zos);
                    }
                    if (hasMediaEntries && mediaTmpFile.length() > 0) {
                        putFileToWebDavAtomic(dirUrlStr, encodedAuth, WEBDAV_MEDIA_FILE, WEBDAV_MEDIA_TMP_FILE, mediaTmpFile);
                        prefs.edit().putString(KEY_WEBDAV_LAST_MEDIA_HASH, mediaFingerprint).apply();
                    }
                } catch (Exception mediaEx) {
                    if (!isAutoSync) {
                        throw mediaEx;
                    }
                    // 自动同步时核心数据包已安全落盘，媒体包失败仅记日志，下次指纹仍不同会自动重试
                    Log.w("BackupManager", "WebDAV 媒体包自动同步失败（核心数据已同步）: " + mediaEx.getMessage());
                } finally {
                    if (mediaTmpFile.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        mediaTmpFile.delete();
                    }
                }
            }
        }
    }

    private static void ensureWebDavDirectory(String dirUrlStr, String encodedAuth) {
        java.net.HttpURLConnection dirConn = null;
        try {
            java.net.URL dirUrl = new java.net.URL(dirUrlStr);
            dirConn = (java.net.HttpURLConnection) dirUrl.openConnection();
            dirConn.setRequestMethod("MKCOL");
            dirConn.setRequestProperty("Authorization", "Basic " + encodedAuth);
            dirConn.setConnectTimeout(5000);
            dirConn.setReadTimeout(5000);
            dirConn.getResponseCode();
        } catch (Exception ignored) {
            // 目录已存在时服务器通常返回 405 Method Not Allowed，属正常现象
        } finally {
            if (dirConn != null) dirConn.disconnect();
        }
    }

    /**
     * 原子上传单个文件到 WebDAV：
     * 1) 流式 PUT 到 .tmp 临时文件；
     * 2) 发送 WebDAV MOVE (Overwrite: T) 原子替换为正式文件；
     * 3) 若服务器不支持 MOVE（405/501/400/403），自动回退直接 PUT 正式文件并清理 .tmp。
     */
    private static void putFileToWebDavAtomic(
            String dirUrlStr,
            String encodedAuth,
            String targetFileName,
            String tmpFileName,
            java.io.File localFile
    ) throws Exception {
        String tmpUrlStr = dirUrlStr + tmpFileName;
        String targetUrlStr = dirUrlStr + targetFileName;

        int putCode = executeStreamingPut(tmpUrlStr, encodedAuth, localFile);
        if (putCode == 404 || putCode == 409) {
            // 可能远端目录被删除，重做一次 MKCOL 后重试
            lastVerifiedDirUrl = null;
            ensureWebDavDirectory(dirUrlStr, encodedAuth);
            lastVerifiedDirUrl = dirUrlStr;
            putCode = executeStreamingPut(tmpUrlStr, encodedAuth, localFile);
        }
        checkWebDavResponseCode(putCode, "上传临时文件");

        int moveCode = executeWebDavMove(tmpUrlStr, targetUrlStr, encodedAuth);
        if (moveCode >= 200 && moveCode < 300) {
            return;
        }
        // 部分轻量化 WebDAV 服务端不支持 MOVE，自动回退直接 PUT 覆盖正式文件
        if (moveCode == 405 || moveCode == 501 || moveCode == 400 || moveCode == 403 || moveCode == 502) {
            Log.w("BackupManager", "WebDAV MOVE 返回 " + moveCode + "，回退直接 PUT 覆盖 " + targetFileName);
            int fallbackCode = executeStreamingPut(targetUrlStr, encodedAuth, localFile);
            checkWebDavResponseCode(fallbackCode, "上传备份文件");
            deleteWebDavFileBestEffort(tmpUrlStr, encodedAuth);
            return;
        }
        checkWebDavResponseCode(moveCode, "替换正式备份文件");
    }

    private static int executeStreamingPut(String fileUrlStr, String encodedAuth, java.io.File localFile) throws Exception {
        java.net.HttpURLConnection conn = null;
        try {
            java.net.URL url = new java.net.URL(fileUrlStr);
            conn = (java.net.HttpURLConnection) url.openConnection();
            conn.setDoOutput(true);
            conn.setRequestMethod("PUT");
            conn.setRequestProperty("Authorization", "Basic " + encodedAuth);
            conn.setRequestProperty("Content-Type", "application/zip");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(60000);
            long length = localFile.length();
            if (length >= 0) {
                conn.setFixedLengthStreamingMode(length);
            }
            try (java.io.FileInputStream fis = new java.io.FileInputStream(localFile);
                 OutputStream out = conn.getOutputStream()) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = fis.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                out.flush();
            }
            return conn.getResponseCode();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /**
     * 服务端多版本历史快照轮转（保留最近 WEBDAV_HISTORY_MAX_VERSIONS 份）：
     * history_2 -> history_3, history_1 -> history_2, budget_backup.zip --COPY--> history_1。
     * 全程服务端 COPY/MOVE 零带宽开销，失败时静默跳过绝不阻断主备份上传。
     */
    private static void rotateWebDavHistoryBestEffort(String dirUrlStr, String encodedAuth) {
        try {
            for (int i = WEBDAV_HISTORY_MAX_VERSIONS - 1; i >= 1; i--) {
                String src = dirUrlStr + WEBDAV_DATA_HISTORY_PREFIX + i + WEBDAV_DATA_HISTORY_SUFFIX;
                String dst = dirUrlStr + WEBDAV_DATA_HISTORY_PREFIX + (i + 1) + WEBDAV_DATA_HISTORY_SUFFIX;
                executeWebDavMove(src, dst, encodedAuth);
            }
            String mainUrl = dirUrlStr + WEBDAV_DATA_FILE;
            String firstHistoryUrl = dirUrlStr + WEBDAV_DATA_HISTORY_PREFIX + 1 + WEBDAV_DATA_HISTORY_SUFFIX;
            executeWebDavCopy(mainUrl, firstHistoryUrl, encodedAuth);
        } catch (Throwable t) {
            Log.d("BackupManager", "WebDAV 历史快照轮转跳过: " + t.getMessage());
        }
    }

    private static int executeWebDavCopy(String srcUrlStr, String destUrlStr, String encodedAuth) {
        java.net.HttpURLConnection conn = null;
        try {
            java.net.URL url = new java.net.URL(srcUrlStr);
            conn = (java.net.HttpURLConnection) url.openConnection();
            conn.setRequestMethod("COPY");
            conn.setRequestProperty("Authorization", "Basic " + encodedAuth);
            conn.setRequestProperty("Destination", destUrlStr);
            conn.setRequestProperty("Overwrite", "T");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(12000);
            return conn.getResponseCode();
        } catch (Exception e) {
            return 405;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static int executeWebDavMove(String srcUrlStr, String destUrlStr, String encodedAuth) {
        java.net.HttpURLConnection conn = null;
        try {
            java.net.URL url = new java.net.URL(srcUrlStr);
            conn = (java.net.HttpURLConnection) url.openConnection();
            conn.setRequestMethod("MOVE");
            conn.setRequestProperty("Authorization", "Basic " + encodedAuth);
            conn.setRequestProperty("Destination", destUrlStr);
            conn.setRequestProperty("Overwrite", "T");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            return conn.getResponseCode();
        } catch (Exception e) {
            Log.w("BackupManager", "WebDAV MOVE 异常: " + e.getMessage());
            return 405;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void deleteWebDavFileBestEffort(String fileUrlStr, String encodedAuth) {
        java.net.HttpURLConnection conn = null;
        try {
            java.net.URL url = new java.net.URL(fileUrlStr);
            conn = (java.net.HttpURLConnection) url.openConnection();
            conn.setRequestMethod("DELETE");
            conn.setRequestProperty("Authorization", "Basic " + encodedAuth);
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.getResponseCode();
        } catch (Exception ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void checkWebDavResponseCode(int responseCode, String actionLabel) throws Exception {
        if (responseCode == 404 || responseCode == 409) {
            throw new Exception("服务器返回 " + responseCode + "。请检查 WebDAV 地址是否拼写错误，或手动前往网盘新建该文件夹。");
        } else if (responseCode == 401) {
            throw new Exception("账号或密码(授权码)错误，服务器拒绝访问 (401)。");
        } else if (responseCode == 423) {
            throw new Exception("云端文件被锁定 (423)，请稍后重试。");
        } else if (responseCode == 429) {
            throw new Exception("WebDAV 请求过于频繁被限流 (429)，请稍后重试。");
        } else if (responseCode == 507) {
            throw new Exception("网盘空间或月度上传流量不足 (507)。");
        } else if (responseCode < 200 || responseCode >= 300) {
            throw new Exception(actionLabel + "失败，服务器返回状态码: " + responseCode);
        }
    }

    // ============================================================================================
    // WebDAV 备份下载与同步（兼容老版单文件包 & 新版数据/媒体分离包）
    // ============================================================================================
    public static BackupData downloadFromWebDAV(Context context, String webdavUrl, String username, String password) throws Exception {
        Context appCtx = context.getApplicationContext();
        String dirUrlStr = webdavUrl.trim();
        if (!dirUrlStr.endsWith("/")) dirUrlStr += "/";
        String targetUrl = dirUrlStr + WEBDAV_DATA_FILE;

        String auth = username + ":" + password;
        String encodedAuth = android.util.Base64.encodeToString(
                auth.getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP);

        BackupData restoredData;
        java.net.HttpURLConnection conn = null;
        try {
            java.net.URL url = new java.net.URL(targetUrl);
            conn = (java.net.HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Authorization", "Basic " + encodedAuth);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);

            int responseCode = conn.getResponseCode();
            if (responseCode == 404) {
                throw new Exception("服务器上找不到备份文件，请先在其他设备上执行“上传数据”。");
            } else if (responseCode == 401) {
                throw new Exception("账号或密码(授权码)错误，服务器拒绝访问 (401)。");
            } else if (responseCode < 200 || responseCode >= 300) {
                throw new Exception("服务器返回错误状态码: " + responseCode + " - " + conn.getResponseMessage());
            }

            try (InputStream inputStream = conn.getInputStream();
                 ZipInputStream zis = new ZipInputStream(inputStream)) {
                restoredData = readAndRestoreFullBackupZip(appCtx, zis, true);
            }
        } finally {
            if (conn != null) conn.disconnect();
        }

        // 尝试同步下载新版独立的媒体包（若为老版单文件备份返回 404，静默忽略）
        java.net.HttpURLConnection mediaConn = null;
        try {
            java.net.URL mediaUrl = new java.net.URL(dirUrlStr + WEBDAV_MEDIA_FILE);
            mediaConn = (java.net.HttpURLConnection) mediaUrl.openConnection();
            mediaConn.setRequestMethod("GET");
            mediaConn.setRequestProperty("Authorization", "Basic " + encodedAuth);
            mediaConn.setConnectTimeout(15000);
            mediaConn.setReadTimeout(60000);
            int mediaCode = mediaConn.getResponseCode();
            if (mediaCode >= 200 && mediaCode < 300) {
                restoreDepth.incrementAndGet();
                try (InputStream mis = mediaConn.getInputStream();
                     ZipInputStream mzis = new ZipInputStream(mis)) {
                    restoreMediaOnlyZip(appCtx, mzis);
                } finally {
                    restoreDepth.decrementAndGet();
                }
                String mediaHash = computeMediaFingerprint(appCtx);
                if (!TextUtils.isEmpty(mediaHash)) {
                    appCtx.getSharedPreferences(WEBDAV_PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putString(KEY_WEBDAV_LAST_MEDIA_HASH, mediaHash)
                            .apply();
                }
            }
        } catch (Throwable t) {
            Log.w("BackupManager", "下载 WebDAV 媒体包失败或不存在（忽略）: " + t.getMessage());
        } finally {
            if (mediaConn != null) mediaConn.disconnect();
        }

        // 同步恢复后清理待同步脏标记与错误记录
        appCtx.getSharedPreferences(WEBDAV_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_WEBDAV_SYNC_DIRTY, false)
                .remove(KEY_WEBDAV_LAST_ERROR)
                .apply();
        return restoredData;
    }

    /**
     * 【多账本】恢复账本列表并兼容老版本备份：
     * - 若备份含 ledgers：清洗非空字段与 AA 约束后入库（replaceAll=true 时先清空旧账本），并确保至少存在一个默认普通账本。
     * - 若为老版本备份（ledgers 为空）：保留/确保默认账本 id=1 存在。
     * - 遍历 data.records，缺省或无效 ledgerId 统一回落至默认账本（兜底 1L）。
     */
    private static void restoreLedgersAndNormalizeRecords(Context context, BackupData data, boolean replaceAll) {
        if (data == null) return;
        final List<com.example.budgetapp.database.LedgerEntity> sanitizedLedgers = new ArrayList<>();
        final Set<Long> validLedgerIds = new HashSet<>();
        long fallbackDefaultId = com.example.budgetapp.database.LedgerEntity.DEFAULT_LEDGER_ID;

        if (data.ledgers != null && !data.ledgers.isEmpty()) {
            boolean hasDefaultNormal = false;
            for (com.example.budgetapp.database.LedgerEntity src : data.ledgers) {
                if (src == null) continue;
                if (src.syncId == null || src.syncId.trim().isEmpty()) {
                    src.syncId = java.util.UUID.randomUUID().toString();
                }
                if (src.name == null || src.name.trim().isEmpty()) {
                    src.name = "日常账本";
                }
                if (src.description == null) {
                    src.description = "";
                }
                if (!com.example.budgetapp.database.LedgerEntity.TYPE_AA.equals(src.type)) {
                    src.type = com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL;
                }
                if (src.isAaMode()) {
                    src.includeInTotal = false;
                    src.isDefault = false;
                }
                if (src.isDefault && src.isNormalMode()) {
                    if (!hasDefaultNormal) {
                        hasDefaultNormal = true;
                        if (src.id > 0L) fallbackDefaultId = src.id;
                    } else {
                        src.isDefault = false;
                    }
                }
                sanitizedLedgers.add(src);
                if (src.id > 0L) {
                    validLedgerIds.add(src.id);
                }
            }
            if (!hasDefaultNormal) {
                com.example.budgetapp.database.LedgerEntity firstNormal = null;
                for (com.example.budgetapp.database.LedgerEntity l : sanitizedLedgers) {
                    if (l.isNormalMode()) {
                        firstNormal = l;
                        break;
                    }
                }
                if (firstNormal != null) {
                    firstNormal.isDefault = true;
                    if (firstNormal.id > 0L) fallbackDefaultId = firstNormal.id;
                } else {
                    com.example.budgetapp.database.LedgerEntity def = new com.example.budgetapp.database.LedgerEntity(
                            "日常账本", "", com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL, true);
                    def.id = com.example.budgetapp.database.LedgerEntity.DEFAULT_LEDGER_ID;
                    def.isDefault = true;
                    sanitizedLedgers.add(0, def);
                    validLedgerIds.add(def.id);
                    fallbackDefaultId = def.id;
                }
            }
        }

        // 老版本备份或引用无效 ledgerId 的账单统一回落至默认账本
        if (data.records != null) {
            for (Transaction t : data.records) {
                if (t == null) continue;
                if (t.ledgerId <= 0L) {
                    t.ledgerId = fallbackDefaultId;
                } else if (!validLedgerIds.isEmpty() && !validLedgerIds.contains(t.ledgerId)) {
                    t.ledgerId = fallbackDefaultId;
                }
            }
        }

        final Context appCtx = context.getApplicationContext();
        final long finalFallbackDefaultId = fallbackDefaultId;
        Runnable persistTask = () -> {
            try {
                AppDatabase db = AppDatabase.getDatabase(appCtx);
                db.runInTransaction(() -> {
                    if (!sanitizedLedgers.isEmpty()) {
                        if (replaceAll) {
                            db.ledgerDao().deleteAll();
                        }
                        db.ledgerDao().insertAll(sanitizedLedgers);
                    }
                    // 【AA 记账】恢复 AA 成员与分摊账单（老版本备份为空时跳过）
                    if (replaceAll) {
                        db.aaLedgerDao().deleteAllMembers();
                        db.aaLedgerDao().deleteAllExpenses();
                        db.aaLedgerDao().deleteAllPendingOps();
                    }
                    if (data.aaMembers != null && !data.aaMembers.isEmpty()) {
                        db.aaLedgerDao().upsertMembers(data.aaMembers);
                    }
                    if (data.aaExpenses != null && !data.aaExpenses.isEmpty()) {
                        db.aaLedgerDao().upsertExpenses(data.aaExpenses);
                    }
                    // 确保默认普通账本始终存在
                    if (db.ledgerDao().getDefaultLedgerSync() == null) {
                        List<com.example.budgetapp.database.LedgerEntity> all = db.ledgerDao().getAllLedgersSync();
                        com.example.budgetapp.database.LedgerEntity firstNormal = null;
                        if (all != null) {
                            for (com.example.budgetapp.database.LedgerEntity l : all) {
                                if (l != null && l.isNormalMode()) {
                                    firstNormal = l;
                                    break;
                                }
                            }
                        }
                        if (firstNormal != null) {
                            db.ledgerDao().clearDefaultFlag();
                            db.ledgerDao().setDefaultById(firstNormal.id);
                        } else {
                            com.example.budgetapp.database.LedgerEntity def = new com.example.budgetapp.database.LedgerEntity(
                                    "日常账本", "", com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL, true);
                            def.id = com.example.budgetapp.database.LedgerEntity.DEFAULT_LEDGER_ID;
                            def.isDefault = true;
                            db.ledgerDao().insert(def);
                        }
                    }
                });
                // 若当前激活账本已不存在，重置为默认账本
                long activeId = com.example.budgetapp.util.LedgerManager.getActiveLedgerId(appCtx);
                if (activeId > com.example.budgetapp.util.LedgerManager.TOTAL_LEDGER_ID
                        && db.ledgerDao().getLedgerByIdSync(activeId) == null) {
                    com.example.budgetapp.util.LedgerManager.setActiveLedgerId(appCtx, finalFallbackDefaultId);
                }
            } catch (Throwable e) {
                Log.e("BackupManager", "恢复多账本数据失败", e);
            }
        };

        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            AppDatabase.databaseWriteExecutor.execute(persistTask);
        } else {
            persistTask.run();
        }
    }

    // ============================================================================================
    // WebDAV 自动同步辅助方法（3 秒防抖合并 + 单线程串行队列 + 失败退避重试 + 脏标记补偿 + 空库保护）
    // ============================================================================================

    /**
     * 在恢复/导入等批量写入期间临时抑制自动上传，避免残缺状态反向覆盖云端备份。
     */
    public static void runWithAutoSyncSuppressed(Runnable action) {
        if (action == null) return;
        restoreDepth.incrementAndGet();
        try {
            action.run();
        } finally {
            restoreDepth.decrementAndGet();
        }
    }

    /**
     * 触发 WebDAV 自动上传（如果已启用自动同步）
     * - 自动转为 ApplicationContext，避免持有 Activity 导致内存泄漏；
     * - 3 秒防抖合并连续操作（如批量入账、连改分类），避免并发 PUT 竞态丢单和限流；
     * - 先写入持久化脏标记，断网/进程被杀后下次回到前台自动补传。
     */
    public static void triggerAutoUploadIfEnabled(Context context) {
        if (context == null) return;
        if (restoreDepth.get() > 0) return;

        final Context appCtx = context.getApplicationContext();
        if (com.example.budgetapp.util.LocalOnlyModeManager.isEnabled(appCtx)) {
            return; // 纯本地模式下禁止 WebDAV 自动联网上传
        }
        if (com.example.budgetapp.util.DemoModeManager.isDemoMode(appCtx)) {
            return; // 演示模式下禁止自动上传，避免覆盖云端真实备份
        }
        SharedPreferences prefs = appCtx.getSharedPreferences(WEBDAV_PREFS_NAME, Context.MODE_PRIVATE);
        if (!prefs.getBoolean("webdav_auto_sync", false)) {
            return;
        }
        String url = prefs.getString("webdav_url", "");
        String username = prefs.getString("webdav_username", "");
        String password = com.example.budgetapp.util.SecurePrefsHelper.getSecret(prefs, "webdav_password");
        if (url.isEmpty() || username.isEmpty() || password.isEmpty()) {
            return;
        }

        // 先落盘脏标记，保证断网或后台被杀后下次启动能补传
        prefs.edit().putBoolean(KEY_WEBDAV_SYNC_DIRTY, true).apply();
        autoSyncRetryCount.set(0);

        scheduleAutoUpload(appCtx, AUTO_SYNC_DEBOUNCE_MS);
    }

    /**
     * 在应用回到前台时调用：若上次自动同步因断网或后台被杀未完成（存在脏标记），自动补传一次。
     */
    public static void flushPendingAutoUploadIfNeeded(Context context) {
        if (context == null) return;
        if (restoreDepth.get() > 0) return;

        final Context appCtx = context.getApplicationContext();
        if (com.example.budgetapp.util.LocalOnlyModeManager.isEnabled(appCtx)) {
            return; // 纯本地模式下禁止 WebDAV 自动联网上传
        }
        if (com.example.budgetapp.util.DemoModeManager.isDemoMode(appCtx)) {
            return;
        }
        SharedPreferences prefs = appCtx.getSharedPreferences(WEBDAV_PREFS_NAME, Context.MODE_PRIVATE);
        if (!prefs.getBoolean("webdav_auto_sync", false)) {
            return;
        }
        if (!prefs.getBoolean(KEY_WEBDAV_SYNC_DIRTY, false)) {
            return;
        }
        String url = prefs.getString("webdav_url", "");
        String username = prefs.getString("webdav_username", "");
        String password = com.example.budgetapp.util.SecurePrefsHelper.getSecret(prefs, "webdav_password");
        if (url.isEmpty() || username.isEmpty() || password.isEmpty()) {
            return;
        }
        autoSyncRetryCount.set(0);
        scheduleAutoUpload(appCtx, 1500L);
    }

    private static void scheduleAutoUpload(Context appCtx, long delayMs) {
        synchronized (AUTO_SYNC_LOCK) {
            if (isAutoUploading.get()) {
                // 当前已有上传在执行：标记结束后补跑一轮最新快照，不并发开启新线程
                hasPendingAfterUpload.set(true);
                return;
            }
            if (pendingAutoSyncTask != null && !pendingAutoSyncTask.isDone()) {
                pendingAutoSyncTask.cancel(false);
            }
            pendingAutoSyncTask = AUTO_SYNC_SCHEDULER.schedule(
                    () -> executeAutoUpload(appCtx),
                    delayMs,
                    TimeUnit.MILLISECONDS
            );
        }
    }

    private static void executeAutoUpload(Context appCtx) {
        if (restoreDepth.get() > 0) return;
        if (com.example.budgetapp.util.DemoModeManager.isDemoMode(appCtx)) return;

        SharedPreferences prefs = appCtx.getSharedPreferences(WEBDAV_PREFS_NAME, Context.MODE_PRIVATE);
        if (!prefs.getBoolean("webdav_auto_sync", false)) return;

        String url = prefs.getString("webdav_url", "");
        String username = prefs.getString("webdav_username", "");
        String password = com.example.budgetapp.util.SecurePrefsHelper.getSecret(prefs, "webdav_password");
        if (url.isEmpty() || username.isEmpty() || password.isEmpty()) return;

        if (!isAutoUploading.compareAndSet(false, true)) {
            hasPendingAfterUpload.set(true);
            return;
        }

        try {
            AppDatabase db = AppDatabase.getDatabase(appCtx);
            List<Transaction> transactions = db.transactionDao().getAllTransactionsSync();
            List<AssetAccount> assets = db.assetAccountDao().getAllAssetsSync();
            List<Goal> goals = db.goalDao().getAllGoalsSync();

            // 空库防误覆盖保护：云端已有历史备份且本地三张核心表全空时，禁止自动同步覆盖云端
            boolean isLocalEmpty = (transactions == null || transactions.isEmpty())
                    && (assets == null || assets.isEmpty())
                    && (goals == null || goals.isEmpty());
            long lastBackupTime = prefs.getLong("webdav_last_backup_time", 0L);
            if (isLocalEmpty && lastBackupTime > 0L) {
                Log.w("BackupManager", "检测到本地核心数据为空且云端存在历史备份，已跳过自动上传以防误覆盖");
                prefs.edit()
                        .putBoolean(KEY_WEBDAV_SYNC_DIRTY, false)
                        .putString(KEY_WEBDAV_LAST_ERROR, "已拦截空数据自动覆盖（如需覆盖请手动上传）")
                        .apply();
                return;
            }

            uploadToWebDAVInternal(appCtx, url, username, password, transactions, assets, goals, true);

            prefs.edit()
                    .putLong("webdav_last_backup_time", System.currentTimeMillis())
                    .putBoolean(KEY_WEBDAV_SYNC_DIRTY, false)
                    .remove(KEY_WEBDAV_LAST_ERROR)
                    .apply();
            autoSyncRetryCount.set(0);
            Log.d("BackupManager", "WebDAV 自动上传成功");
        } catch (Exception e) {
            String errMsg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            Log.e("BackupManager", "WebDAV 自动上传失败: " + errMsg, e);
            prefs.edit()
                    .putBoolean(KEY_WEBDAV_SYNC_DIRTY, true)
                    .putString(KEY_WEBDAV_LAST_ERROR, errMsg)
                    .apply();

            int retryIdx = autoSyncRetryCount.getAndIncrement();
            if (retryIdx < AUTO_SYNC_RETRY_DELAYS_MS.length) {
                long retryDelay = AUTO_SYNC_RETRY_DELAYS_MS[retryIdx];
                Log.d("BackupManager", "将在 " + (retryDelay / 1000L) + " 秒后重试 WebDAV 自动上传 (#" + (retryIdx + 1) + ")");
                synchronized (AUTO_SYNC_LOCK) {
                    if (pendingAutoSyncTask != null && !pendingAutoSyncTask.isDone()) {
                        pendingAutoSyncTask.cancel(false);
                    }
                    pendingAutoSyncTask = AUTO_SYNC_SCHEDULER.schedule(
                            () -> executeAutoUpload(appCtx),
                            retryDelay,
                            TimeUnit.MILLISECONDS
                    );
                }
            }
        } finally {
            isAutoUploading.set(false);
            if (hasPendingAfterUpload.getAndSet(false)) {
                scheduleAutoUpload(appCtx, 1000L);
            }
        }
    }

    public static boolean isAutoSyncDirty(Context context) {
        if (context == null) return false;
        return context.getApplicationContext()
                .getSharedPreferences(WEBDAV_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_WEBDAV_SYNC_DIRTY, false);
    }

    public static String getLastAutoSyncError(Context context) {
        if (context == null) return "";
        String err = context.getApplicationContext()
                .getSharedPreferences(WEBDAV_PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_WEBDAV_LAST_ERROR, "");
        return err != null ? err : "";
    }
}
