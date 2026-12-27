package com.example.budgetapp.backup.importers;

import android.content.Context;
import android.net.Uri;
import android.text.TextUtils;

import com.example.budgetapp.BackupData;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.SimpleExcelReader;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static com.example.budgetapp.backup.importers.CsvImportUtils.escapeCsv;
import static com.example.budgetapp.backup.importers.CsvImportUtils.parseCsvLine;
import static com.example.budgetapp.backup.importers.CsvImportUtils.parseDoubleSafe;

/**
 * 第三方记账应用、支付平台账单与官方标准模板导入器集合（从 BackupManager 拆分）。
 * 支持：一木记账、Verifin、小米钱包、飞鸭记账、咔皮记账、小青账、钱迹、蜜蜂记账、微信账单、支付宝账单及官方 CSV 模板。
 */
public final class ThirdPartyBillImporters {

    private ThirdPartyBillImporters() {}
    // ============================================================================================
    // 一木记账账单导入 (支持 xls/xlsx)
    // ============================================================================================
    public static BackupData importFromYimu(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        // 获取现有的分类结构
        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        // 使用轻量级 SimpleExcelReader 读取 Excel（支持 .xlsx 与 .xls）
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri)) {
            List<List<String>> rows = SimpleExcelReader.readFirstSheet(inputStream);
            boolean isDataSection = false;

            int timeIdx = -1, typeIdx = -1, amountIdx = -1, catIdx = -1, subCatIdx = -1, accountIdx = -1, remarkIdx = -1, ledgerIdx = -1;

            SimpleDateFormat sdf1 = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
            SimpleDateFormat sdf2 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            SimpleDateFormat sdf3 = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());

            for (List<String> row : rows) {
                if (row == null || row.isEmpty()) continue;

                // 1. 寻找表头行，确定各列的索引
                if (!isDataSection) {
                    String firstCell = SimpleExcelReader.cellAt(row, 0);
                    if ("日期".equals(firstCell) || firstCell.contains("日期")) {
                        isDataSection = true;
                        for (int i = 0; i < row.size(); i++) {
                            String header = SimpleExcelReader.cellAt(row, i).trim();
                            if ("日期".equals(header)) timeIdx = i;
                            else if ("收支类型".equals(header)) typeIdx = i;
                            else if ("金额".equals(header)) amountIdx = i;
                            else if ("类别".equals(header)) catIdx = i;
                            else if ("二级分类".equals(header)) subCatIdx = i;
                            else if ("账户".equals(header) || "收支账户".equals(header)) accountIdx = i;
                            else if ("备注".equals(header)) remarkIdx = i;
                            else if ("所属账本".equals(header) || "账本".equals(header) || "账本名称".equals(header) || "账本名".equals(header)) ledgerIdx = i;
                        }
                    }
                    continue; // 表头行处理完毕，跳过本次循环
                }

                // 2. 解析数据行
                if (timeIdx == -1 || typeIdx == -1 || amountIdx == -1) continue; // 关键列缺失

                String timeStr = SimpleExcelReader.cellAt(row, timeIdx).trim().replace("/", "-");
                if (TextUtils.isEmpty(timeStr) || !timeStr.contains("-")) continue; // 无效时间直接跳过

                Transaction t = new Transaction();

                // === 解析时间 ===
                Date date = null;
                try {
                    date = sdf2.parse(timeStr);
                } catch (Exception ignored) {}
                if (date == null) {
                    try {
                        date = sdf1.parse(timeStr);
                    } catch (Exception ignored) {}
                }
                if (date == null) {
                    try {
                        date = sdf3.parse(timeStr);
                    } catch (Exception ignored) {}
                }
                if (date == null) {
                    date = new Date();
                }
                t.date = date.getTime();

                // === 备注与标识 ===
                // 将时间格式化为项目规范的 "MM-dd HH:mm"
                SimpleDateFormat noteDateFmt = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                String noteTimePart = noteDateFmt.format(date);

                // 提取备注并拼装记录标识
                String remarkStr = (remarkIdx != -1) ? SimpleExcelReader.cellAt(row, remarkIdx).trim() : "";
                t.remark = "";

                // 统一策略：没有备注只保留时间，有备注则加上空格和备注
                if (TextUtils.isEmpty(remarkStr)) {
                    t.note = noteTimePart;
                } else {
                    t.note = noteTimePart + " " + remarkStr;
                }

                // 收支类型
                String typeStr = (typeIdx != -1) ? SimpleExcelReader.cellAt(row, typeIdx).trim() : "";
                if ("收入".equals(typeStr)) {
                    t.type = 1;
                } else {
                    t.type = 0; // "支出" 默认当作 0
                }

                // 金额 (一木支出的金额可能带有负号，取绝对值)
                String amountStr = SimpleExcelReader.cellAt(row, amountIdx).replace("¥", "").replace(",", "").trim();
                t.amount = Math.abs(parseDoubleSafe(amountStr));

                // 类别处理
                String category = (catIdx != -1) ? SimpleExcelReader.cellAt(row, catIdx).trim() : "";
                if (TextUtils.isEmpty(category)) category = "其它";
                String subCategory = (subCatIdx != -1) ? SimpleExcelReader.cellAt(row, subCatIdx).trim() : "";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) {
                    targetList.add(category);
                }

                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>();
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) {
                        subs.add(subCategory);
                    }
                }
                t.category = category;
                t.subCategory = subCategory;

                // 账户处理
                String accountName = (accountIdx != -1) ? SimpleExcelReader.cellAt(row, accountIdx).trim() : "";
                if (TextUtils.isEmpty(accountName)) {
                    accountName = "默认账户";
                }

                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0 && !"/".equals(accountName)) {
                    if (newAssetMap.containsKey(accountName)) {
                        t.assetId = newAssetMap.get(accountName);
                    } else {
                        maxAssetId++;
                        int newId = maxAssetId;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
                        newAsset.id = newId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, newId);
                        t.assetId = newId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                transactions.add(t);

                String yimuLedgerName = (ledgerIdx != -1) ? SimpleExcelReader.cellAt(row, ledgerIdx).trim() : "";
                if ("/".equals(yimuLedgerName) || "-".equals(yimuLedgerName)) yimuLedgerName = "";
                recordLedgerNames.add(yimuLedgerName);
            }
        }

        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap;
        data.recordLedgerNames = recordLedgerNames;
        return data;
    }

    // ============================================================================================
    // Verifin 账单导入 (支持直接导入 JSON 或 ZIP 压缩包)
    // ============================================================================================
    public static BackupData importFromVerifin(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        StringBuilder sb = new StringBuilder();
        boolean foundInZip = false;

        // 1. 首先尝试作为 ZIP 压缩包来读取
        try (InputStream is = context.getContentResolver().openInputStream(uri);
             ZipInputStream zis = new ZipInputStream(is)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                // 寻找压缩包内的 backup.json 或任何 .json 文件
                if (entry.getName().endsWith(".json")) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(zis, StandardCharsets.UTF_8));
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line);
                    }
                    foundInZip = true;
                    break;
                }
            }
        } catch (Exception e) {
            // 解析 ZIP 失败，可能是个普通的文本文件，忽略此异常
        }

        // 2. 如果不是压缩包，或者压缩包里没找到 JSON，就作为普通文本直接读取
        if (!foundInZip) {
            sb.setLength(0); // 清空
            try (InputStream is = context.getContentResolver().openInputStream(uri);
                 BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
            }
        }

        if (sb.length() == 0) {
            throw new Exception("无法读取文件内容，或压缩包中未找到 JSON 数据");
        }

        org.json.JSONObject root = new org.json.JSONObject(sb.toString());
        if (!root.has("data")) {
            throw new Exception("无效的 Verifin 备份文件: 找不到 data 节点");
        }
        org.json.JSONObject dataObj = root.getJSONObject("data");

        // 1. 缓存分类字典 (categoryId -> categoryName)
        Map<String, String> categoryMap = new HashMap<>();
        if (dataObj.has("categories")) {
            org.json.JSONArray catsArr = dataObj.getJSONArray("categories");
            for (int i = 0; i < catsArr.length(); i++) {
                org.json.JSONObject catObj = catsArr.getJSONObject(i);
                categoryMap.put(catObj.getString("id"), catObj.getString("label"));
            }
        }

        // 2. 缓存账户字典 (accountId -> accountName)
        Map<String, String> accountMap = new HashMap<>();
        if (dataObj.has("accounts")) {
            org.json.JSONArray accsArr = dataObj.getJSONArray("accounts");
            for (int i = 0; i < accsArr.length(); i++) {
                org.json.JSONObject accObj = accsArr.getJSONObject(i);
                accountMap.put(accObj.getString("id"), accObj.getString("name"));
            }
        }

        // 2.5 缓存多账本字典 (bookId -> bookName)，兼容 ledgerBooks / books / ledgers
        Map<String, String> ledgerMap = new HashMap<>();
        String[] bookArrayKeys = new String[]{"ledgerBooks", "books", "ledgers"};
        for (String key : bookArrayKeys) {
            org.json.JSONArray booksArr = dataObj.optJSONArray(key);
            if (booksArr != null) {
                for (int i = 0; i < booksArr.length(); i++) {
                    org.json.JSONObject bookObj = booksArr.optJSONObject(i);
                    if (bookObj == null) continue;
                    String bid = bookObj.optString("id", "").trim();
                    String bname = bookObj.optString("name",
                            bookObj.optString("title",
                                    bookObj.optString("label", ""))).trim();
                    if (!TextUtils.isEmpty(bid) && !TextUtils.isEmpty(bname)) {
                        ledgerMap.put(bid, bname);
                    }
                }
            }
        }

        // 3. 解析交易记录 (Entries)
        if (dataObj.has("entries")) {
            org.json.JSONArray entriesArr = dataObj.getJSONArray("entries");
            SimpleDateFormat parserSdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            for (int i = 0; i < entriesArr.length(); i++) {
                org.json.JSONObject entry = entriesArr.getJSONObject(i);
                Transaction t = new Transaction();

                // 解析类型 (expense -> 0, income -> 1, transfer -> 2)
                String typeStr = entry.optString("type", "expense");
                if ("income".equals(typeStr)) {
                    t.type = 1;
                } else if ("transfer".equals(typeStr)) {
                    t.type = 2; // 柏芸记账 使用 2 代表互转
                } else {
                    t.type = 0;
                }

                // 解析金额
                t.amount = Math.abs(entry.optDouble("amount", 0.0));

                // 解析日期时间，兼容带有毫秒的情况 ("2026-09-29T17:09:22.849")
                String dateStr = entry.optString("occurredAt", "");
                if (dateStr.contains(".")) {
                    dateStr = dateStr.substring(0, dateStr.indexOf('.'));
                }
                Date dateObj;
                try {
                    dateObj = parserSdf.parse(dateStr);
                    t.date = (dateObj != null) ? dateObj.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    dateObj = new Date();
                    t.date = dateObj.getTime();
                }

                // --- 核心：匹配账户与分类 ---
                String accId = entry.optString("accountId", "");
                String accountName = accountMap.containsKey(accId) ? accountMap.get(accId) : "默认账户";
                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0 && !TextUtils.isEmpty(accountName)) {
                    if (newAssetMap.containsKey(accountName)) {
                        t.assetId = newAssetMap.get(accountName);
                    } else {
                        maxAssetId++;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
                        newAsset.id = maxAssetId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, maxAssetId);
                        t.assetId = maxAssetId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                t.remark = ""; // 贯彻策略：原生备注留空

                if (t.type == 2) {
                    // 如果是资产互转，柏芸记账的规则是 "类别为资产互转，note为 A账户 -> B账户"
                    t.category = "资产互转";
                    t.subCategory = "";
                    String toAccId = entry.optString("toAccountId", "");
                    String toAccountName = accountMap.containsKey(toAccId) ? accountMap.get(toAccId) : "未知账户";
                    t.note = accountName + " -> " + toAccountName;
                } else {
                    // 常规支出或收入
                    String catId = entry.optString("categoryId", "");
                    String categoryName = categoryMap.containsKey(catId) ? categoryMap.get(catId) : "其它";
                    t.category = categoryName;
                    t.subCategory = ""; // Verifin结构没有子分类

                    // 动态创建分类
                    if (t.type == 1 && !incCats.contains(categoryName)) incCats.add(categoryName);
                    else if (t.type == 0 && !expCats.contains(categoryName)) expCats.add(categoryName);

                    // 清洗 Verifin 备注：将原本的 "09-29 17:09 芝士奶盖..." 前面的时间剥离
                    String rawNote = entry.optString("note", "");
                    String parsedRemark = rawNote.replaceAll("^\\d{2}-\\d{2} \\d{2}:\\d{2}\\s*", "").trim();

                    // 记录标识拼装策略：没备注不加 auto
                    if (TextUtils.isEmpty(parsedRemark)) {
                        t.note = noteSdf.format(dateObj);
                    } else {
                        t.note = noteSdf.format(dateObj) + " " + parsedRemark;
                    }
                }

                transactions.add(t);

                // 解析所属账本名称（Verifin v6 通过 bookId 关联 ledgerBooks）
                String bookId = entry.optString("bookId", entry.optString("ledgerId", "")).trim();
                String ledgerName = !TextUtils.isEmpty(bookId) ? ledgerMap.get(bookId) : null;
                if (TextUtils.isEmpty(ledgerName)) {
                    ledgerName = entry.optString("bookName", entry.optString("ledgerName", "")).trim();
                }
                recordLedgerNames.add(ledgerName != null ? ledgerName : "");
            }
        }

        BackupData result = new BackupData(transactions, newAssetsToCreate);
        result.expenseCategories = expCats;
        result.incomeCategories = incCats;
        result.subCategoryMap = subCatMap;
        result.recordLedgerNames = recordLedgerNames;
        return result;
    }

    // ============================================================================================
    // 柏芸记账标准账单模板导出与导入 (支持 .csv 与 .xlsx，完整支持多账本 / 币种 / 标签)
    // ============================================================================================
    public static void exportBillTemplateCsv(Context context, Uri uri) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append('\ufeff'); // UTF-8 BOM，确保 Windows Excel 直接打开中文不乱码
        sb.append("日期,时间,收支类型,金额,一级分类,二级分类,账本,资产账户,币种,标签,备注\n");
        sb.append("2026-01-15,12:30,支出,35.50,餐饮,午餐,默认账本,微信零钱,¥,工作日,黄焖鸡米饭（示例行，导入前请删除）\n");
        sb.append("2026-01-15,18:00,收入,5000.00,工资,,工作账本,招商银行,¥,,一月薪资（示例行，导入前请删除）\n");
        sb.append("2026-01-16,09:15,支出,128.00,交通,高铁,旅游账本,支付宝,¥,出游,去杭州高铁票（示例行，导入前请删除）\n");
        sb.append("\n");
        sb.append("# 柏芸记账标准账单导入模板填写说明：\n");
        sb.append("# 1. 请保留第 1 行表头，删除上方 3 行示例数据后再填写自己的账单；\n");
        sb.append("# 2. 必填列：日期（yyyy-MM-dd 或 yyyy/MM/dd）、收支类型（支出 / 收入）、金额；\n");
        sb.append("# 3. 选填列：时间（HH:mm 或 HH:mm:ss，不填默认 00:00）、一级分类（不填归为其它）、二级分类、账本（支持多账本自动匹配/新建，不填归入默认账本）、资产账户（不存在自动新建）、币种（默认 ¥）、标签、备注；\n");
        sb.append("# 4. 填写完成后在 App「设置 → 数据备份与恢复 → 导入账单 (Excel)」中选择本文件即可导入（支持 .csv 与 .xlsx）。\n");

        try (OutputStream os = context.getContentResolver().openOutputStream(uri)) {
            if (os == null) throw new Exception("无法写入目标文件");
            os.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            os.flush();
        }
    }

    /**
     * 检测用户选择的文件是否为「柏芸记账标准账单模板」（区别于旧版多区块 === 交易记录 === 全量 CSV 备份）
     */
    public static boolean isStandardBillTemplate(Context context, Uri uri) {
        // 先检查前几行文本是否包含旧版多区块标记
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) return false;
            byte[] head = new byte[4];
            int n = is.read(head);
            // ZIP/XLSX 魔数 PK\x03\x04 或 OLE2 XLS 魔数 D0 CF 11 E0 -> 直接按模板表格解析
            if (n >= 2 && head[0] == 'P' && head[1] == 'K') return true;
            if (n >= 4 && (head[0] & 0xFF) == 0xD0 && (head[1] & 0xFF) == 0xCF) return true;
        } catch (Exception ignored) {
        }

        try (InputStream is = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            int checked = 0;
            while ((line = reader.readLine()) != null && checked < 15) {
                checked++;
                if (line.startsWith("\ufeff")) line = line.substring(1);
                String t = line.trim();
                if (t.contains("=== 资产账户列表 ===") || t.contains("=== 交易记录 ===")) {
                    return false;
                }
                if (t.contains("日期") && t.contains("金额") && (t.contains("收支类型") || t.contains("类型"))) {
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        try (InputStream is = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(is, "GBK"))) {
            String line;
            int checked = 0;
            while ((line = reader.readLine()) != null && checked < 15) {
                checked++;
                String t = line.trim();
                if (t.contains("=== 资产账户列表 ===") || t.contains("=== 交易记录 ===")) {
                    return false;
                }
                if (t.contains("日期") && t.contains("金额") && (t.contains("收支类型") || t.contains("类型"))) {
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    public static BackupData importFromBillTemplate(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<List<String>> rows = null;
        // 1. 尝试按 Excel (.xlsx/.xls) 读取
        boolean isExcelBinary = false;
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is != null) {
                byte[] head = new byte[4];
                int n = is.read(head);
                if (n >= 2 && head[0] == 'P' && head[1] == 'K') isExcelBinary = true;
                if (n >= 4 && (head[0] & 0xFF) == 0xD0 && (head[1] & 0xFF) == 0xCF) isExcelBinary = true;
            }
        } catch (Exception ignored) {
        }

        if (isExcelBinary) {
            try (InputStream is = context.getContentResolver().openInputStream(uri)) {
                rows = SimpleExcelReader.readFirstSheet(is);
            }
        } else {
            // 2. 按 CSV 读取（先 UTF-8，无有效表头再回退 GBK）
            rows = readCsvRows(context, uri, "UTF-8");
            if (!hasBillTemplateHeader(rows)) {
                rows = readCsvRows(context, uri, "GBK");
            }
        }

        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        boolean isDataSection = false;
        int dateIdx = -1, timeIdx = -1, typeIdx = -1, amtIdx = -1, catIdx = -1, subCatIdx = -1,
                ledgerIdx = -1, accIdx = -1, currencyIdx = -1, tagIdx = -1, remarkIdx = -1;

        SimpleDateFormat sdfFull = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        SimpleDateFormat sdfMin = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
        SimpleDateFormat sdfDay = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

        if (rows != null) {
            for (List<String> row : rows) {
                if (row == null || row.isEmpty()) continue;
                String first = SimpleExcelReader.cellAt(row, 0).trim();
                if (first.startsWith("#")) continue;

                if (!isDataSection) {
                    boolean hasDate = false, hasAmt = false;
                    for (int i = 0; i < row.size(); i++) {
                        String h = SimpleExcelReader.cellAt(row, i).trim();
                        if ("日期".equals(h)) { dateIdx = i; hasDate = true; }
                        else if ("时间".equals(h)) timeIdx = i;
                        else if ("收支类型".equals(h) || "类型".equals(h)) typeIdx = i;
                        else if ("金额".equals(h)) { amtIdx = i; hasAmt = true; }
                        else if ("一级分类".equals(h) || "分类".equals(h) || "类别".equals(h)) catIdx = i;
                        else if ("二级分类".equals(h) || "子分类".equals(h)) subCatIdx = i;
                        else if ("账本".equals(h) || "所属账本".equals(h) || "账本名称".equals(h) || "账本名".equals(h)) ledgerIdx = i;
                        else if ("资产账户".equals(h) || "账户".equals(h) || "收支账户".equals(h) || "账户名称".equals(h)) accIdx = i;
                        else if ("币种".equals(h)) currencyIdx = i;
                        else if ("标签".equals(h)) tagIdx = i;
                        else if ("备注".equals(h) || "备注信息".equals(h)) remarkIdx = i;
                    }
                    if (hasDate && hasAmt) {
                        isDataSection = true;
                    }
                    continue;
                }

                if (dateIdx == -1 || amtIdx == -1) continue;
                String dateStr = SimpleExcelReader.cellAt(row, dateIdx).trim().replace("/", "-");
                if (TextUtils.isEmpty(dateStr) || !dateStr.contains("-")) continue;

                String amtRaw = SimpleExcelReader.cellAt(row, amtIdx).replace("¥", "").replace("$", "").replace(",", "").trim();
                if (TextUtils.isEmpty(amtRaw)) continue;

                String timeStr = (timeIdx != -1) ? SimpleExcelReader.cellAt(row, timeIdx).trim() : "";
                String combined = TextUtils.isEmpty(timeStr) ? dateStr : (dateStr + " " + timeStr);
                Date dateObj = null;
                try { dateObj = sdfFull.parse(combined); } catch (Exception ignored) {}
                if (dateObj == null) { try { dateObj = sdfMin.parse(combined); } catch (Exception ignored) {} }
                if (dateObj == null) { try { dateObj = sdfDay.parse(dateStr); } catch (Exception ignored) {} }
                if (dateObj == null) continue; // 非有效日期行（如说明文字）直接跳过

                Transaction t = new Transaction();
                t.date = dateObj.getTime();

                String typeStr = (typeIdx != -1) ? SimpleExcelReader.cellAt(row, typeIdx).trim() : "";
                if ("收入".equals(typeStr)) {
                    t.type = 1;
                } else if ("转账".equals(typeStr) || "资产互转".equals(typeStr)) {
                    t.type = 2;
                } else {
                    t.type = 0;
                }

                t.amount = Math.abs(parseDoubleSafe(amtRaw));

                String currency = (currencyIdx != -1) ? SimpleExcelReader.cellAt(row, currencyIdx).trim() : "";
                t.currencySymbol = TextUtils.isEmpty(currency) ? "¥" : currency;

                String tagStr = (tagIdx != -1) ? SimpleExcelReader.cellAt(row, tagIdx).trim() : "";
                t.tags = tagStr;

                String category = (catIdx != -1) ? SimpleExcelReader.cellAt(row, catIdx).trim() : "";
                if (TextUtils.isEmpty(category)) category = (t.type == 2) ? "资产互转" : "其它";
                String subCategory = (subCatIdx != -1) ? SimpleExcelReader.cellAt(row, subCatIdx).trim() : "";

                if (t.type != 2) {
                    List<String> targetList = (t.type == 1) ? incCats : expCats;
                    if (!targetList.contains(category)) targetList.add(category);
                    if (!TextUtils.isEmpty(subCategory)) {
                        List<String> subs = subCatMap.get(category);
                        if (subs == null) {
                            subs = new ArrayList<>();
                            subCatMap.put(category, subs);
                        }
                        if (!subs.contains(subCategory)) subs.add(subCategory);
                    }
                }
                t.category = category;
                t.subCategory = subCategory;

                String remark = (remarkIdx != -1) ? SimpleExcelReader.cellAt(row, remarkIdx).trim() : "";
                t.remark = "";
                t.note = TextUtils.isEmpty(remark) ? noteSdf.format(dateObj) : (noteSdf.format(dateObj) + " " + remark);

                String accountName = (accIdx != -1) ? SimpleExcelReader.cellAt(row, accIdx).trim() : "";
                if (!TextUtils.isEmpty(accountName) && !"/".equals(accountName) && !"-".equals(accountName)) {
                    int matchedId = matchAssetId(accountName, allAssets);
                    if (matchedId == 0) {
                        if (newAssetMap.containsKey(accountName)) {
                            t.assetId = newAssetMap.get(accountName);
                        } else {
                            maxAssetId++;
                            AssetAccount na = new AssetAccount(accountName, 0.0, 0);
                            na.id = maxAssetId;
                            newAssetsToCreate.add(na);
                            newAssetMap.put(accountName, maxAssetId);
                            t.assetId = maxAssetId;
                        }
                    } else {
                        t.assetId = matchedId;
                    }
                } else {
                    t.assetId = 0;
                }

                transactions.add(t);

                String ledgerName = (ledgerIdx != -1) ? SimpleExcelReader.cellAt(row, ledgerIdx).trim() : "";
                if ("/".equals(ledgerName) || "-".equals(ledgerName)) ledgerName = "";
                recordLedgerNames.add(ledgerName);
            }
        }

        BackupData result = new BackupData(transactions, newAssetsToCreate);
        result.expenseCategories = expCats;
        result.incomeCategories = incCats;
        result.subCategoryMap = subCatMap;
        result.recordLedgerNames = recordLedgerNames;
        return result;
    }

    private static List<List<String>> readCsvRows(Context context, Uri uri, String charsetName) throws Exception {
        List<List<String>> rows = new ArrayList<>();
        try (InputStream is = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(is, charsetName))) {
            String line;
            boolean first = true;
            while ((line = reader.readLine()) != null) {
                if (first && line.startsWith("\ufeff")) {
                    line = line.substring(1);
                }
                first = false;
                if (TextUtils.isEmpty(line.trim())) continue;
                rows.add(parseCsvLine(line));
            }
        }
        return rows;
    }

    private static boolean hasBillTemplateHeader(List<List<String>> rows) {
        if (rows == null) return false;
        int limit = Math.min(rows.size(), 15);
        for (int r = 0; r < limit; r++) {
            List<String> row = rows.get(r);
            boolean hasDate = false, hasAmt = false;
            for (int i = 0; i < row.size(); i++) {
                String h = row.get(i).trim();
                if ("日期".equals(h)) hasDate = true;
                else if ("金额".equals(h)) hasAmt = true;
            }
            if (hasDate && hasAmt) return true;
        }
        return false;
    }

    // ============================================================================================
    // 小米钱包账单导入 (支持 xlsx)
    // ============================================================================================
    public static BackupData importFromXiaomi(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssets = new ArrayList<>(); // 小米账单通常不带账户名，默认归入“默认账户”

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri)) {
            List<List<String>> rows = SimpleExcelReader.readFirstSheet(inputStream);
            boolean isDataSection = false;

            // 小米时间格式示例: 2026-04-23 08:34:15
            SimpleDateFormat parserSdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int dateIdx = -1, catIdx = -1, subCatIdx = -1, typeIdx = -1, remarkIdx = -1, amtIdx = -1;

            for (List<String> row : rows) {
                if (row == null || row.isEmpty()) continue;

                // 1. 识别表头
                if (!isDataSection) {
                    String firstCell = SimpleExcelReader.cellAt(row, 0);
                    if (firstCell.contains("账单日期") || firstCell.contains("记账分类")) {
                        isDataSection = true;
                        for (int i = 0; i < row.size(); i++) {
                            String h = SimpleExcelReader.cellAt(row, i).trim();
                            if ("账单日期".equals(h)) dateIdx = i;
                            else if ("记账分类".equals(h)) catIdx = i;
                            else if ("分类子类".equals(h)) subCatIdx = i;
                            else if ("收支类型".equals(h)) typeIdx = i;
                            else if ("备注".equals(h)) remarkIdx = i;
                            else if ("金额".equals(h)) amtIdx = i;
                        }
                    }
                    continue;
                }

                // 2. 解析数据行
                if (dateIdx == -1 || typeIdx == -1 || amtIdx == -1) continue;

                String dateStr = SimpleExcelReader.cellAt(row, dateIdx).trim();
                if (TextUtils.isEmpty(dateStr)) continue;

                Transaction t = new Transaction();

                // 时间与记录标识
                Date dateObj;
                try {
                    dateObj = parserSdf.parse(dateStr);
                    t.date = (dateObj != null) ? dateObj.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    dateObj = new Date();
                    t.date = dateObj.getTime();
                }

                // 提取备注并拼装记录标识
                String remark = (remarkIdx != -1) ? SimpleExcelReader.cellAt(row, remarkIdx).trim() : "";
                t.remark = "";

                // 统一策略：没有备注只保留时间，有备注则加上空格和备注
                if (TextUtils.isEmpty(remark)) {
                    t.note = noteSdf.format(dateObj);
                } else {
                    t.note = noteSdf.format(dateObj) + " " + remark;
                }
                // 类型与金额
                String typeStr = SimpleExcelReader.cellAt(row, typeIdx).trim();
                t.type = "收入".equals(typeStr) ? 1 : 0;
                t.amount = Math.abs(parseDoubleSafe(SimpleExcelReader.cellAt(row, amtIdx)));

                // 分类与二级分类
                String category = SimpleExcelReader.cellAt(row, catIdx).trim();
                if (TextUtils.isEmpty(category)) category = "其它";
                String subCategory = (subCatIdx != -1) ? SimpleExcelReader.cellAt(row, subCatIdx).trim() : "";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) targetList.add(category);

                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) subs.add(subCategory);
                }
                t.category = category;
                t.subCategory = subCategory;

                // 账户映射（小米账单通常不指定，默认设为 ID 1 或 匹配“默认账户”）
                t.assetId = matchAssetId("默认账户", allAssets);
                if (t.assetId == 0 && allAssets != null && !allAssets.isEmpty()) {
                    t.assetId = allAssets.get(0).id;
                }

                transactions.add(t);
            }
        }

        BackupData data = new BackupData(transactions, newAssets);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap;
        return data;
    }
    // ============================================================================================
    // 飞鸭记账账单导入 (支持 CSV)
    // ============================================================================================
    public static BackupData importFromFeiya(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        // 第一次尝试：GBK 编码
        BackupData data = parseFeiyaCsvWithEncoding(context, uri, "GBK", allAssets);
        // 如果解析为空，第二次尝试：UTF-8 编码
        if (data.records == null || data.records.isEmpty()) {
            data = parseFeiyaCsvWithEncoding(context, uri, "UTF-8", allAssets);
        }
        return data;
    }

    private static BackupData parseFeiyaCsvWithEncoding(Context context, Uri uri, String charsetName, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            String line;
            boolean isDataSection = false;
            // 飞鸭的时间格式可能是 "2023/2/28 20:22"、"2026-04-20" 也可能是带秒的格式，做多重兼容
            SimpleDateFormat parserSdf1 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            SimpleDateFormat parserSdf1b = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
            SimpleDateFormat parserSdf2 = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int timeIdx = -1, typeIdx = -1, catIdx = -1, subCatIdx = -1, amtIdx = -1, accIdx = -1, remarkIdx = -1, ledgerIdx = -1;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                // 识别表头
                if (!isDataSection && line.contains("时间") && line.contains("类型") && line.contains("金额")) {
                    isDataSection = true;
                    List<String> headers = parseCsvLine(line);
                    for (int i = 0; i < headers.size(); i++) {
                        String h = headers.get(i).trim();
                        if ("时间".equals(h)) timeIdx = i;
                        else if ("类型".equals(h)) typeIdx = i;
                        else if ("分类".equals(h)) catIdx = i;
                        else if ("二级分类".equals(h)) subCatIdx = i;
                        else if ("金额".equals(h)) amtIdx = i;
                        else if ("账户".equals(h)) accIdx = i;
                        else if ("备注".equals(h)) remarkIdx = i;
                        else if ("账本".equals(h) || "所属账本".equals(h) || "账本名称".equals(h) || "账本名".equals(h)) ledgerIdx = i;
                    }
                    continue;
                }

                if (!isDataSection) continue;

                List<String> tokens = parseCsvLine(line);
                if (tokens.size() <= Math.max(timeIdx, amtIdx)) continue; // 关键列缺失则跳过

                Transaction t = new Transaction();

                // 1. 类型映射
                String typeStr = (typeIdx != -1 && typeIdx < tokens.size()) ? tokens.get(typeIdx).trim() : "";
                t.type = "收入".equals(typeStr) ? 1 : 0; // 不是收入默认算作支出 (0)

                // 2. 金额映射 (取绝对值)
                t.amount = Math.abs(parseDoubleSafe(tokens.get(amtIdx).trim()));

                // 3. 时间与记录标识映射
                String dateStr = tokens.get(timeIdx).trim().replace("/", "-");
                Date dateObj = null;
                try { dateObj = parserSdf1.parse(dateStr); } catch (Exception ignored) {}
                if (dateObj == null) {
                    try { dateObj = parserSdf1b.parse(dateStr); } catch (Exception ignored) {}
                }
                if (dateObj == null) {
                    try { dateObj = parserSdf2.parse(dateStr); } catch (Exception ignored) {}
                }
                if (dateObj == null) dateObj = new Date(); // 解析失败兜底为当前时间

                t.date = dateObj.getTime();

                // 提取备注并拼装记录标识
                String remark = (remarkIdx != -1 && remarkIdx < tokens.size()) ? tokens.get(remarkIdx).trim() : "";
                t.remark = "";

                // 统一策略：没有备注只保留时间，有备注则加上空格和备注
                if (TextUtils.isEmpty(remark)) {
                    t.note = noteSdf.format(dateObj);
                } else {
                    t.note = noteSdf.format(dateObj) + " " + remark;
                }
                // 4. 分类映射 (含动态新增)
                String category = (catIdx != -1 && catIdx < tokens.size()) ? tokens.get(catIdx).trim() : "";
                if (TextUtils.isEmpty(category)) category = "其它";
                String subCategory = (subCatIdx != -1 && subCatIdx < tokens.size()) ? tokens.get(subCatIdx).trim() : "";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) targetList.add(category);

                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) subs.add(subCategory);
                }
                t.category = category;
                t.subCategory = subCategory;

                // 5. 账户映射 (含动态新增)
                String accountName = (accIdx != -1 && accIdx < tokens.size()) ? tokens.get(accIdx).trim() : "";
                if (TextUtils.isEmpty(accountName)) accountName = "默认账户"; // 飞鸭中可能为空

                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0 && !TextUtils.isEmpty(accountName)) {
                    if (newAssetMap.containsKey(accountName)) {
                        t.assetId = newAssetMap.get(accountName);
                    } else {
                        maxAssetId++;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
                        newAsset.id = maxAssetId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, maxAssetId);
                        t.assetId = maxAssetId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                transactions.add(t);

                String feiyaLedger = (ledgerIdx != -1 && ledgerIdx < tokens.size()) ? tokens.get(ledgerIdx).trim() : "";
                if ("/".equals(feiyaLedger) || "-".equals(feiyaLedger)) feiyaLedger = "";
                recordLedgerNames.add(feiyaLedger);
            }
        }

        BackupData result = new BackupData(transactions, newAssetsToCreate);
        result.expenseCategories = expCats;
        result.incomeCategories = incCats;
        result.subCategoryMap = subCatMap;
        result.recordLedgerNames = recordLedgerNames;
        return result;
    }



    // ============================================================================================
    // 咔皮记账账单导入 (支持 xlsx)
    // ============================================================================================
    public static BackupData importFromKapi(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri)) {
            List<List<String>> rows = SimpleExcelReader.readFirstSheet(inputStream);
            boolean isDataSection = false;

            // 咔皮记账的日期和时间可能是分开的，需要合并解析
            SimpleDateFormat parserSdf = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int dateIdx = -1, timeIdx = -1, typeIdx = -1, amountIdx = -1, catIdx = -1, subCatIdx = -1, accountIdx = -1, remarkIdx = -1, ledgerIdx = -1;

            for (List<String> row : rows) {
                if (row == null || row.isEmpty()) continue;

                if (!isDataSection) {
                    String firstCell = SimpleExcelReader.cellAt(row, 0);
                    if (firstCell.contains("日期") || firstCell.contains("收支")) {
                        isDataSection = true;
                        for (int i = 0; i < row.size(); i++) {
                            String h = SimpleExcelReader.cellAt(row, i).trim();
                            if ("日期".equals(h)) dateIdx = i;
                            else if ("时间".equals(h)) timeIdx = i;
                            else if ("类型".equals(h) || "收支类型".equals(h)) typeIdx = i;
                            else if ("金额".equals(h)) amountIdx = i;
                            else if ("一级分类".equals(h) || "分类".equals(h)) catIdx = i;
                            else if ("二级分类".equals(h) || "子分类".equals(h)) subCatIdx = i;
                            else if ("账户".equals(h) || "资产账户".equals(h)) accountIdx = i;
                            else if ("备注".equals(h)) remarkIdx = i;
                            else if ("账本".equals(h) || "所属账本".equals(h) || "账本名称".equals(h) || "账本名".equals(h)) ledgerIdx = i;
                        }
                    }
                    continue;
                }

                // 核心必填列
                if (dateIdx == -1 || amountIdx == -1) continue;

                String dateStr = SimpleExcelReader.cellAt(row, dateIdx).trim();
                if (TextUtils.isEmpty(dateStr)) continue;

                String timeStr = (timeIdx != -1) ? SimpleExcelReader.cellAt(row, timeIdx).trim() : "00:00:00";

                Transaction t = new Transaction();

                // 1. 类型映射
                String typeStr = (typeIdx != -1) ? SimpleExcelReader.cellAt(row, typeIdx).trim() : "";
                t.type = "收入".equals(typeStr) ? 1 : 0;

                // 2. 金额映射
                t.amount = Math.abs(parseDoubleSafe(SimpleExcelReader.cellAt(row, amountIdx)));

                // 3. 时间与记录标识映射
                // 兼容带斜杠或带横杠的日期格式
                String cleanDateStr = dateStr.replace("/", "-");
                String combinedDateTime = cleanDateStr + " " + timeStr;

                Date dateObj = null;
                SimpleDateFormat parserSdf1 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                SimpleDateFormat parserSdf2 = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

                try {
                    // 先尝试带秒的格式
                    dateObj = parserSdf1.parse(combinedDateTime);
                } catch (Exception e) {
                    try {
                        // 如果失败，尝试不带秒的格式
                        dateObj = parserSdf2.parse(combinedDateTime);
                    } catch (Exception e2) {
                        // ignore
                    }
                }

                // 如果解析成功使用真实时间，失败则作为兜底使用当前时间
                if (dateObj != null) {
                    t.date = dateObj.getTime();
                } else {
                    dateObj = new Date();
                    t.date = dateObj.getTime();
                }

                // 提取备注并拼装记录标识
                String remark = (remarkIdx != -1) ? SimpleExcelReader.cellAt(row, remarkIdx).trim() : "";
                t.remark = "";

                // 统一策略：没有备注只保留时间，有备注则加上空格和备注
                if (TextUtils.isEmpty(remark)) {
                    t.note = noteSdf.format(dateObj);
                } else {
                    t.note = noteSdf.format(dateObj) + " " + remark;
                }

                // 4. 分类映射
                String category = (catIdx != -1) ? SimpleExcelReader.cellAt(row, catIdx).trim() : "";
                if (TextUtils.isEmpty(category)) category = "其它";
                String subCategory = (subCatIdx != -1) ? SimpleExcelReader.cellAt(row, subCatIdx).trim() : "";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) targetList.add(category);

                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) subs.add(subCategory);
                }
                t.category = category;
                t.subCategory = subCategory;

                // 5. 账户映射
                String accountName = (accountIdx != -1) ? SimpleExcelReader.cellAt(row, accountIdx).trim() : "默认账户";
                if (TextUtils.isEmpty(accountName)) accountName = "默认账户";

                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0) {
                    if (newAssetMap.containsKey(accountName)) {
                        t.assetId = newAssetMap.get(accountName);
                    } else {
                        maxAssetId++;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
                        newAsset.id = maxAssetId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, maxAssetId);
                        t.assetId = maxAssetId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                transactions.add(t);

                String kapiLedger = (ledgerIdx != -1) ? SimpleExcelReader.cellAt(row, ledgerIdx).trim() : "";
                if ("/".equals(kapiLedger) || "-".equals(kapiLedger)) kapiLedger = "";
                recordLedgerNames.add(kapiLedger);
            }
        }

        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap;
        data.recordLedgerNames = recordLedgerNames;
        return data;
    }

    // ============================================================================================
    // 小青账账单导入 (支持 CSV)
    // ============================================================================================
    // 1. 公开的入口方法：负责双重编码尝试
    public static BackupData importFromXiaoqing(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        // 第一次尝试：使用 GBK (ANSI) 编码解析
        BackupData data = parseXiaoqingCsvWithEncoding(context, uri, "GBK", allAssets);

        // 如果解析出来的记录为空，说明编码可能不对，第二次尝试：使用 UTF-8
        if (data.records == null || data.records.isEmpty()) {
            data = parseXiaoqingCsvWithEncoding(context, uri, "UTF-8", allAssets);
        }
        return data;
    }

    // 2. 私有的核心解析方法：注意这里的参数列表必须包含 String charsetName
    private static BackupData parseXiaoqingCsvWithEncoding(Context context, Uri uri, String charsetName, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        // 获取分类配置
        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        // 注意：这里的 charsetName 来源于方法参数
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            String line;
            boolean isDataSection = false;
            // 小青账日期格式: 2026-4-17 16:57
            SimpleDateFormat parserSdf = new SimpleDateFormat("yyyy-M-d H:m", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int typeIdx = -1, amtIdx = -1, catIdx = -1, subCatIdx = -1, dateIdx = -1, remarkIdx = -1, accIdx = -1, ledgerIdx = -1;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                // 识别表头
                if (!isDataSection && line.contains("收支类型") && line.contains("记账日期")) {
                    isDataSection = true;
                    List<String> headers = parseCsvLine(line);
                    for (int i = 0; i < headers.size(); i++) {
                        String h = headers.get(i).trim();
                        if ("收支类型".equals(h)) typeIdx = i;
                        else if ("金额".equals(h)) amtIdx = i;
                        else if ("分类".equals(h)) catIdx = i;
                        else if ("子分类".equals(h)) subCatIdx = i;
                        else if ("记账日期".equals(h)) dateIdx = i;
                        else if ("备注信息".equals(h)) remarkIdx = i;
                        else if ("账户名称".equals(h)) accIdx = i;
                        else if ("账本名称".equals(h) || "账本".equals(h) || "所属账本".equals(h) || "账本名".equals(h)) ledgerIdx = i;
                    }
                    continue;
                }

                if (!isDataSection) continue;

                List<String> tokens = parseCsvLine(line);
                // 确保索引有效
                if (tokens.size() <= Math.max(dateIdx, amtIdx)) continue;

                Transaction t = new Transaction();

                // 类型与金额
                t.type = "收入".equals(tokens.get(typeIdx).trim()) ? 1 : 0;
                t.amount = Math.abs(parseDoubleSafe(tokens.get(amtIdx).trim()));

                // 时间与标识
                String dateStr = tokens.get(dateIdx).trim();
                Date dateObj;
                try {
                    dateObj = parserSdf.parse(dateStr);
                    t.date = (dateObj != null) ? dateObj.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    dateObj = new Date();
                    t.date = dateObj.getTime();
                }

                // 提取备注并拼装记录标识
                String remark = (remarkIdx != -1 && remarkIdx < tokens.size()) ? tokens.get(remarkIdx).trim() : "";
                t.remark = "";

                // 统一策略：没有备注只保留时间，有备注则加上空格和备注
                if (TextUtils.isEmpty(remark)) {
                    t.note = noteSdf.format(dateObj);
                } else {
                    t.note = noteSdf.format(dateObj) + " " + remark;
                }
                // 分类与账户逻辑
                String category = tokens.get(catIdx).trim();
                if (TextUtils.isEmpty(category)) category = "其它";
                String subCategory = (subCatIdx != -1 && subCatIdx < tokens.size()) ? tokens.get(subCatIdx).trim() : "";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) targetList.add(category);
                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) subs.add(subCategory);
                }
                t.category = category; t.subCategory = subCategory;

                String accountName = (accIdx != -1 && accIdx < tokens.size()) ? tokens.get(accIdx).trim() : "默认账户";
                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0 && !TextUtils.isEmpty(accountName)) {
                    if (newAssetMap.containsKey(accountName)) { t.assetId = newAssetMap.get(accountName); }
                    else {
                        maxAssetId++; AssetAccount na = new AssetAccount(accountName, 0.0, 0);
                        na.id = maxAssetId; newAssetsToCreate.add(na);
                        newAssetMap.put(accountName, maxAssetId); t.assetId = maxAssetId;
                    }
                } else { t.assetId = matchedId; }
                transactions.add(t);

                String xqLedger = (ledgerIdx != -1 && ledgerIdx < tokens.size()) ? tokens.get(ledgerIdx).trim() : "";
                if ("/".equals(xqLedger) || "-".equals(xqLedger)) xqLedger = "";
                recordLedgerNames.add(xqLedger);
            }
        }

        BackupData result = new BackupData(transactions, newAssetsToCreate);
        result.expenseCategories = expCats;
        result.incomeCategories = incCats;
        result.subCategoryMap = subCatMap;
        result.recordLedgerNames = recordLedgerNames;
        return result;
    }



    // ============================================================================================
    // 钱迹导入 (同时支持 JSON 与 V10 CSV 模板)
    // ============================================================================================
    public static BackupData importFromQianji(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (InputStream is = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        String raw = sb.toString().trim();
        if (raw.startsWith("\ufeff")) raw = raw.substring(1).trim();
        if (raw.startsWith("[") || raw.startsWith("{")) {
            return com.example.budgetapp.util.ExternalImportHelper.parseExternalBackupData(raw);
        }
        BackupData data = parseQianjiCsvWithEncoding(context, uri, "UTF-8", allAssets);
        if (data.records == null || data.records.isEmpty()) {
            data = parseQianjiCsvWithEncoding(context, uri, "GBK", allAssets);
        }
        return data;
    }

    private static BackupData parseQianjiCsvWithEncoding(Context context, Uri uri, String charsetName, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            String line;
            boolean isDataSection = false;
            SimpleDateFormat sdf1 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            SimpleDateFormat sdf2 = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
            SimpleDateFormat sdf3 = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int timeIdx = -1, catIdx = -1, subCatIdx = -1, typeIdx = -1, amtIdx = -1,
                    acc1Idx = -1, acc2Idx = -1, remarkIdx = -1, ledgerIdx = -1;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                if (!isDataSection && line.contains("时间") && line.contains("类型") && line.contains("金额")) {
                    isDataSection = true;
                    List<String> headers = parseCsvLine(line);
                    for (int i = 0; i < headers.size(); i++) {
                        String h = headers.get(i).trim();
                        if ("时间".equals(h)) timeIdx = i;
                        else if ("分类".equals(h)) catIdx = i;
                        else if ("二级分类".equals(h)) subCatIdx = i;
                        else if ("类型".equals(h)) typeIdx = i;
                        else if ("金额".equals(h)) amtIdx = i;
                        else if ("账户1".equals(h) || "账户".equals(h)) acc1Idx = i;
                        else if ("账户2".equals(h)) acc2Idx = i;
                        else if ("备注".equals(h)) remarkIdx = i;
                        else if ("账本".equals(h) || "所属账本".equals(h) || "账本名称".equals(h) || "账本名".equals(h)) ledgerIdx = i;
                    }
                    continue;
                }

                if (!isDataSection) continue;
                List<String> tokens = parseCsvLine(line);
                if (timeIdx == -1 || amtIdx == -1 || tokens.size() <= Math.max(timeIdx, amtIdx)) continue;

                Transaction t = new Transaction();
                String typeStr = (typeIdx != -1 && typeIdx < tokens.size()) ? tokens.get(typeIdx).trim() : "";
                if ("收入".equals(typeStr)) {
                    t.type = 1;
                } else if ("转账".equals(typeStr)) {
                    t.type = 2;
                } else {
                    t.type = 0;
                }

                t.amount = Math.abs(parseDoubleSafe(tokens.get(amtIdx).replace("¥", "").replace(",", "").trim()));

                String dateStr = tokens.get(timeIdx).trim().replace("/", "-");
                Date dateObj = null;
                try { dateObj = sdf1.parse(dateStr); } catch (Exception ignored) {}
                if (dateObj == null) { try { dateObj = sdf2.parse(dateStr); } catch (Exception ignored) {} }
                if (dateObj == null) { try { dateObj = sdf3.parse(dateStr); } catch (Exception ignored) {} }
                if (dateObj == null) dateObj = new Date();
                t.date = dateObj.getTime();

                String acc1 = (acc1Idx != -1 && acc1Idx < tokens.size()) ? tokens.get(acc1Idx).trim() : "";
                String acc2 = (acc2Idx != -1 && acc2Idx < tokens.size()) ? tokens.get(acc2Idx).trim() : "";
                if (!TextUtils.isEmpty(acc1) && !"/".equals(acc1)) {
                    int matchedId = matchAssetId(acc1, allAssets);
                    if (matchedId == 0) {
                        if (newAssetMap.containsKey(acc1)) {
                            t.assetId = newAssetMap.get(acc1);
                        } else {
                            maxAssetId++;
                            AssetAccount na = new AssetAccount(acc1, 0.0, 0);
                            na.id = maxAssetId;
                            newAssetsToCreate.add(na);
                            newAssetMap.put(acc1, maxAssetId);
                            t.assetId = maxAssetId;
                        }
                    } else {
                        t.assetId = matchedId;
                    }
                } else {
                    t.assetId = 0;
                }

                String remark = (remarkIdx != -1 && remarkIdx < tokens.size()) ? tokens.get(remarkIdx).trim() : "";
                t.remark = "";
                if (t.type == 2) {
                    t.category = "资产互转";
                    t.subCategory = "";
                    String fromName = TextUtils.isEmpty(acc1) ? "未知账户" : acc1;
                    String toName = TextUtils.isEmpty(acc2) ? "未知账户" : acc2;
                    t.note = fromName + " -> " + toName;
                } else {
                    String category = (catIdx != -1 && catIdx < tokens.size()) ? tokens.get(catIdx).trim() : "";
                    if (TextUtils.isEmpty(category)) category = "其它";
                    String subCategory = (subCatIdx != -1 && subCatIdx < tokens.size()) ? tokens.get(subCatIdx).trim() : "";

                    List<String> targetList = (t.type == 1) ? incCats : expCats;
                    if (!targetList.contains(category)) targetList.add(category);
                    if (!TextUtils.isEmpty(subCategory)) {
                        List<String> subs = subCatMap.get(category);
                        if (subs == null) {
                            subs = new ArrayList<>();
                            subCatMap.put(category, subs);
                        }
                        if (!subs.contains(subCategory)) subs.add(subCategory);
                    }
                    t.category = category;
                    t.subCategory = subCategory;
                    t.note = TextUtils.isEmpty(remark) ? noteSdf.format(dateObj) : (noteSdf.format(dateObj) + " " + remark);
                }

                transactions.add(t);
                String qjLedger = (ledgerIdx != -1 && ledgerIdx < tokens.size()) ? tokens.get(ledgerIdx).trim() : "";
                if ("/".equals(qjLedger) || "-".equals(qjLedger)) qjLedger = "";
                recordLedgerNames.add(qjLedger);
            }
        }

        BackupData result = new BackupData(transactions, newAssetsToCreate);
        result.expenseCategories = expCats;
        result.incomeCategories = incCats;
        result.subCategoryMap = subCatMap;
        result.recordLedgerNames = recordLedgerNames;
        return result;
    }



    // ============================================================================================
    // 蜜蜂记账账单导入 (支持 CSV)
    // ============================================================================================
    public static BackupData importFromBeeCount(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        // 先尝试 GBK 解析，失败或为空再尝试 UTF-8 编码
        BackupData data = parseBeeCountCsvWithEncoding(context, uri, "GBK", allAssets);
        if (data.records.isEmpty()) {
            data = parseBeeCountCsvWithEncoding(context, uri, "UTF-8", allAssets);
        }
        return data;
    }

    private static BackupData parseBeeCountCsvWithEncoding(Context context, Uri uri, String charsetName, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            String line;
            boolean isDataSection = false;
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            // 【新增】用于格式化记录标识的时间部分
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int typeIdx = -1, catIdx = -1, subCatIdx = -1, amountIdx = -1, accountIdx = -1, remarkIdx = -1, timeIdx = -1, ledgerIdx = -1;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1); // 过滤 BOM
                if (TextUtils.isEmpty(line.trim())) continue;

                // 识别表头行，蜜蜂记账一般包含这些关键字段
                if (!isDataSection && line.contains("类型") && line.contains("分类") && line.contains("金额")) {
                    isDataSection = true;
                    List<String> headers = parseCsvLine(line);
                    for (int i = 0; i < headers.size(); i++) {
                        String h = headers.get(i).trim();
                        if ("类型".equals(h)) typeIdx = i;
                        else if ("分类".equals(h)) catIdx = i;
                        else if ("二级分类".equals(h)) subCatIdx = i;
                        else if ("金额".equals(h)) amountIdx = i;
                        else if ("账户".equals(h)) accountIdx = i;
                        else if ("备注".equals(h)) remarkIdx = i;
                        else if ("时间".equals(h)) timeIdx = i;
                        else if ("账本".equals(h) || "所属账本".equals(h) || "账本名称".equals(h) || "账本名".equals(h)
                                || "ledger".equalsIgnoreCase(h) || "book".equalsIgnoreCase(h)
                                || "ledger_name".equalsIgnoreCase(h) || "book_name".equalsIgnoreCase(h)) {
                            ledgerIdx = i;
                        }
                    }
                    continue;
                }

                if (!isDataSection) continue;

                List<String> tokens = parseCsvLine(line);
                int maxRequiredIdx = Math.max(Math.max(typeIdx, catIdx), Math.max(amountIdx, timeIdx));

                // 列不足直接跳过
                if (typeIdx == -1 || catIdx == -1 || amountIdx == -1 || timeIdx == -1 || tokens.size() <= maxRequiredIdx) {
                    continue;
                }

                Transaction t = new Transaction();

                // 1. 类型映射
                String typeStr = tokens.get(typeIdx).trim();
                if ("收入".equals(typeStr)) {
                    t.type = 1;
                } else if ("支出".equals(typeStr)) {
                    t.type = 0;
                } else {
                    t.type = 0; // 默认或者其他状态当作支出处理
                }

                // 2. 金额映射
                String amountStr = tokens.get(amountIdx).replace("¥", "").replace(",", "").trim();
                t.amount = Math.abs(parseDoubleSafe(amountStr));

                // 3. 时间与记录标识、备注的统一映射
                String timeStr = tokens.get(timeIdx).trim();
                Date dateObj = null;
                try {
                    dateObj = sdf.parse(timeStr);
                    t.date = (dateObj != null) ? dateObj.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    t.date = System.currentTimeMillis();
                    dateObj = new Date(t.date); // 兜底使用当前时间
                }

                // 提取原账单备注用于拼装记录标识
                String parsedRemark = (remarkIdx != -1 && remarkIdx < tokens.size()) ? tokens.get(remarkIdx).trim() : "";

                // 原生备注字段直接留空，保持界面清爽
                t.remark = "";

                // 将提取出的备注拼接到记录标识 (note) 的时间后面
                if (TextUtils.isEmpty(parsedRemark)) {
                    t.note = noteSdf.format(dateObj); // 没有备注，仅保留时间 "MM-dd HH:mm"
                } else {
                    t.note = noteSdf.format(dateObj) + " " + parsedRemark; // 有备注，拼接空格
                }

                // 5. 分类和二级分类映射 (不存在则自动生成)
                String category = tokens.get(catIdx).trim();
                String subCategory = (subCatIdx != -1 && subCatIdx < tokens.size()) ? tokens.get(subCatIdx).trim() : "";

                if (TextUtils.isEmpty(category)) category = "其它";

                // 分类判断并新增
                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) {
                    targetList.add(category);
                }

                // 二级分类判断并新增
                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>();
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) {
                        subs.add(subCategory);
                    }
                }

                t.category = category;
                t.subCategory = subCategory;

                // 6. 账户映射 (如果不匹配则新建)
                String accountName = (accountIdx != -1 && accountIdx < tokens.size()) ? tokens.get(accountIdx).trim() : "";
                int matchedId = matchAssetId(accountName, allAssets);

                if (matchedId == 0 && !TextUtils.isEmpty(accountName) && !"/".equals(accountName)) {
                    if (newAssetMap.containsKey(accountName)) {
                        t.assetId = newAssetMap.get(accountName);
                    } else {
                        maxAssetId++;
                        int newId = maxAssetId;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0); // 默认为普通资产类型
                        newAsset.id = newId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, newId);
                        t.assetId = newId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                transactions.add(t);

                String ledgerName = (ledgerIdx != -1 && ledgerIdx < tokens.size()) ? tokens.get(ledgerIdx).trim() : "";
                if ("/".equals(ledgerName) || "-".equals(ledgerName)) ledgerName = "";
                recordLedgerNames.add(ledgerName);
            }
        }

        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap; // 返回带新增子分类的列表
        data.recordLedgerNames = recordLedgerNames;
        return data;
    }

    // 辅助方法：模糊匹配当前应用内的一级/二级分类，若都未匹配到则新建一级分类
    private static String[] matchOrCreateCategory(String rawCategory, int type, List<String> expCats, List<String> incCats, Map<String, List<String>> subCatMap) {
        if (TextUtils.isEmpty(rawCategory) || "/".equals(rawCategory)) {
            rawCategory = "其它";
        }

        List<String> targetList = (type == 1) ? incCats : expCats;

        // 1. 模糊匹配一级分类
        for (String cat : targetList) {
            if (rawCategory.contains(cat) || cat.contains(rawCategory)) {
                return new String[]{cat, ""};
            }
        }

        // 2. 模糊匹配二级分类
        for (String parentCat : targetList) {
            List<String> subs = subCatMap.get(parentCat);
            if (subs != null) {
                for (String sub : subs) {
                    if (rawCategory.contains(sub) || sub.contains(rawCategory)) {
                        return new String[]{parentCat, sub};
                    }
                }
            }
        }

        // 3. 都没有匹配到，新建并加入一级分类列表
        if (!targetList.contains(rawCategory)) {
            targetList.add(rawCategory);
        }
        return new String[]{rawCategory, ""};
    }

    public static BackupData importFromWeChat(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        try {
            return importWeChatAsExcel(context, uri, allAssets);
        } catch (Exception e) {
            return importWeChatAsCsv(context, uri, allAssets);
        }
    }

    private static BackupData importWeChatAsExcel(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        // 获取并构建现有分类及子分类的数据结构
        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri)) {
            List<List<String>> rows = SimpleExcelReader.readFirstSheet(inputStream);
            boolean isDataSection = false;

            for (List<String> row : rows) {
                if (row == null || row.isEmpty()) continue;

                String firstColText = SimpleExcelReader.cellAt(row, 0);

                if (firstColText.contains("交易时间")) {
                    isDataSection = true;
                    continue;
                }

                if (!isDataSection || row.size() < 7) continue;

                String timeStr = SimpleExcelReader.cellAt(row, 0);
                if (TextUtils.isEmpty(timeStr) || !timeStr.contains("-")) continue;

                Transaction t = new Transaction();
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                try {
                    Date date = sdf.parse(timeStr.trim());
                    t.date = (date != null) ? date.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    continue;
                }
                t.note = timeStr.trim();
                t.remark = SimpleExcelReader.cellAt(row, 2);

                String typeStr = SimpleExcelReader.cellAt(row, 4);
                if ("收入".equals(typeStr)) {
                    t.type = 1;
                } else if ("支出".equals(typeStr)) {
                    t.type = 0;
                } else {
                    t.type = 0;
                }

                String amountStr = SimpleExcelReader.cellAt(row, 5).replace("¥", "").replace(",", "").trim();
                t.amount = parseDoubleSafe(amountStr);

                String paymentMethod = SimpleExcelReader.cellAt(row, 6).trim();
                int matchedId = matchAssetId(paymentMethod, allAssets);
                if (matchedId == 0 && !TextUtils.isEmpty(paymentMethod) && !"/".equals(paymentMethod)) {
                    if (newAssetMap.containsKey(paymentMethod)) {
                        t.assetId = newAssetMap.get(paymentMethod);
                    } else {
                        maxAssetId++;
                        int newId = maxAssetId;
                        AssetAccount newAsset = new AssetAccount(paymentMethod, 0.0, 0);
                        newAsset.id = newId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(paymentMethod, newId);
                        t.assetId = newId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                // 【修改】获取微信的交易类型(第2列, 索引1)并匹配
                String rawCategory = SimpleExcelReader.cellAt(row, 1).trim();
                String[] matchedCat = matchOrCreateCategory(rawCategory, t.type, expCats, incCats, subCatMap);
                t.category = matchedCat[0];
                t.subCategory = matchedCat[1];

                transactions.add(t);
            }
        }
        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        return data;
    }

    // 回退使用的原生 CSV 解析方法
    private static BackupData importWeChatAsCsv(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {

            String line;
            boolean isDataSection = false;
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                if (line.contains("交易时间") && line.contains("收/支") && line.contains("金额(元)")) {
                    isDataSection = true;
                    continue;
                }

                if (!isDataSection) continue;

                List<String> tokens = parseCsvLine(line);
                if (tokens.size() < 7) continue;

                Transaction t = new Transaction();
                String timeStr = tokens.get(0);
                try {
                    Date date = sdf.parse(timeStr);
                    t.date = (date != null) ? date.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    continue;
                }

                t.note = timeStr;
                t.remark = tokens.get(2);

                String typeStr = tokens.get(4);
                if ("收入".equals(typeStr)) t.type = 1;
                else t.type = 0;

                String amountStr = tokens.get(5).replace("¥", "").replace(",", "").trim();
                t.amount = parseDoubleSafe(amountStr);

                String paymentMethod = tokens.get(6).trim();
                int matchedId = matchAssetId(paymentMethod, allAssets);
                if (matchedId == 0 && !TextUtils.isEmpty(paymentMethod) && !"/".equals(paymentMethod)) {
                    if (newAssetMap.containsKey(paymentMethod)) {
                        t.assetId = newAssetMap.get(paymentMethod);
                    } else {
                        maxAssetId++;
                        int newId = maxAssetId;
                        AssetAccount newAsset = new AssetAccount(paymentMethod, 0.0, 0);
                        newAsset.id = newId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(paymentMethod, newId);
                        t.assetId = newId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                // 【修改】获取微信交易类型(通常在索引1)并匹配
                String rawCategory = tokens.size() > 1 ? tokens.get(1).trim() : "其它";
                String[] matchedCat = matchOrCreateCategory(rawCategory, t.type, expCats, incCats, subCatMap);
                t.category = matchedCat[0];
                t.subCategory = matchedCat[1];

                transactions.add(t);
            }
        }
        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        return data;
    }
    // 辅助方法：通过支付方式文本匹配当前项目中的资产ID
    private static int matchAssetId(String paymentMethod, List<AssetAccount> allAssets) {
        if (TextUtils.isEmpty(paymentMethod) || "/".equals(paymentMethod)) {
            return 0; // 无有效支付方式，不关联资产
        }

        if (allAssets != null) {
            for (AssetAccount asset : allAssets) {
                // 模糊匹配：例如微信的 "招商银行信用卡(1234)" 能够匹配上 app 里的 "招商银行" 或 "招商银行信用卡"
                if (paymentMethod.contains(asset.name) || asset.name.contains(paymentMethod)) {
                    return asset.id;
                }
            }
        }
        return 0; // 未匹配到任何现有资产，设为默认(0)
    }

    // ============================================================================================
    // 支付宝账单导入 (支持 CSV, 动态列索引与双重编码尝试)
    // ============================================================================================
    public static BackupData importFromAlipay(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        BackupData data = parseAlipayCsvWithEncoding(context, uri, "GBK", allAssets);
        if (data.records.isEmpty()) {
            data = parseAlipayCsvWithEncoding(context, uri, "UTF-8", allAssets);
        }
        return data;
    }

    private static BackupData parseAlipayCsvWithEncoding(Context context, Uri uri, String charsetName, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            String line;
            boolean isDataSection = false;
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());

            // 新增 tradeCatIdx 用于定位“交易分类”列
            int timeIdx = -1, typeIdx = -1, amountIdx = -1, descIdx = -1, paymentIdx = -1, tradeCatIdx = -1;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                if (isDataSection && line.startsWith("---")) break;

                if (!isDataSection && line.contains("交易时间") && line.contains("收/支") && line.contains("金额")) {
                    isDataSection = true;
                    List<String> headers = parseCsvLine(line);
                    for (int i = 0; i < headers.size(); i++) {
                        String h = headers.get(i).trim();
                        if (h.contains("交易时间")) timeIdx = i;
                        else if (h.contains("收/支")) typeIdx = i;
                        else if (h.contains("金额")) amountIdx = i;
                        else if (h.contains("商品说明") || h.contains("商品名称")) descIdx = i;
                        else if (h.contains("收/付款方式")) paymentIdx = i;
                        else if (h.contains("交易分类")) tradeCatIdx = i;
                    }
                    continue;
                }

                if (!isDataSection) continue;

                List<String> tokens = parseCsvLine(line);
                int maxRequiredIdx = Math.max(Math.max(timeIdx, typeIdx), Math.max(amountIdx, descIdx));
                maxRequiredIdx = Math.max(maxRequiredIdx, paymentIdx);
                maxRequiredIdx = Math.max(maxRequiredIdx, tradeCatIdx); // 把交易分类也算进下限检查

                if (timeIdx == -1 || typeIdx == -1 || amountIdx == -1 || tokens.size() <= maxRequiredIdx) {
                    continue;
                }

                Transaction t = new Transaction();
                String timeStr = tokens.get(timeIdx).trim();
                try {
                    Date date = sdf.parse(timeStr);
                    t.date = (date != null) ? date.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    continue;
                }

                t.note = timeStr;
                t.remark = (descIdx != -1) ? tokens.get(descIdx).trim() : "";

                String typeStr = tokens.get(typeIdx).trim();
                if ("收入".equals(typeStr)) {
                    t.type = 1;
                } else if ("支出".equals(typeStr)) {
                    t.type = 0;
                } else {
                    t.type = 0;
                }

                String amountStr = tokens.get(amountIdx).replace("¥", "").replace(",", "").trim();
                t.amount = parseDoubleSafe(amountStr);

                String paymentMethod = (paymentIdx != -1) ? tokens.get(paymentIdx).trim() : "";
                int matchedId = matchAssetId(paymentMethod, allAssets);

                if (matchedId == 0 && !TextUtils.isEmpty(paymentMethod) && !"/".equals(paymentMethod)) {
                    if (newAssetMap.containsKey(paymentMethod)) {
                        t.assetId = newAssetMap.get(paymentMethod);
                    } else {
                        maxAssetId++;
                        int newId = maxAssetId;
                        AssetAccount newAsset = new AssetAccount(paymentMethod, 0.0, 0);
                        newAsset.id = newId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(paymentMethod, newId);
                        t.assetId = newId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                // 【修改】获取支付宝交易分类进行匹配
                String rawCategory = (tradeCatIdx != -1) ? tokens.get(tradeCatIdx).trim() : "其它";
                String[] matchedCat = matchOrCreateCategory(rawCategory, t.type, expCats, incCats, subCatMap);
                t.category = matchedCat[0];
                t.subCategory = matchedCat[1];

                transactions.add(t);
            }
        }
        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        return data;
    }
}
