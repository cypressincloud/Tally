package com.example.budgetapp.backup.importers;

import com.example.budgetapp.database.AssetAccount;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 账单导入通用纯函数工具集（零 Android 运行时依赖，可直接用于 JVM 单元测试）：
 * - RFC 4180 兼容 CSV 行解析与转义
 * - 安全浮点解析
 * - 支付方式 -> 资产账户模糊匹配
 * - 一级 / 二级分类模糊匹配与自动创建
 */
public final class CsvImportUtils {

    private CsvImportUtils() {}

    public static List<String> parseCsvLine(String line) {
        List<String> tokens = new ArrayList<>();
        if (line == null) return tokens;
        StringBuilder sb = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '\"') {
                    sb.append('\"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == ',' && !inQuotes) {
                tokens.add(sb.toString());
                sb.setLength(0);
            } else {
                sb.append(c);
            }
        }
        tokens.add(sb.toString());
        return tokens;
    }

    public static double parseDoubleSafe(String val) {
        if (val == null || val.trim().isEmpty()) return 0.0;
        try {
            return Double.parseDouble(val.trim());
        } catch (Exception e) {
            return 0.0;
        }
    }

    public static String escapeCsv(String value) {
        if (value == null) return "";
        String result = value.replace("\"", "\"\"");
        if (result.contains(",") || result.contains("\n") || result.contains("\"")) {
            return "\"" + result + "\"";
        }
        return result;
    }

    public static int matchAssetId(String paymentMethod, List<AssetAccount> allAssets) {
        if (paymentMethod == null || paymentMethod.isEmpty() || "/".equals(paymentMethod) || allAssets == null) {
            return 0;
        }
        for (AssetAccount acc : allAssets) {
            if (acc.name != null && acc.name.equals(paymentMethod)) {
                return acc.id;
            }
        }
        for (AssetAccount acc : allAssets) {
            if (acc.name != null && (paymentMethod.contains(acc.name) || acc.name.contains(paymentMethod))) {
                return acc.id;
            }
        }
        return 0;
    }

    public static String[] matchOrCreateCategory(
            String rawCategory,
            int type,
            List<String> expCats,
            List<String> incCats,
            Map<String, List<String>> subCatMap
    ) {
        if (rawCategory == null || rawCategory.isEmpty() || "/".equals(rawCategory)) {
            rawCategory = "其它";
        }

        List<String> targetList = (type == 1) ? incCats : expCats;

        for (String cat : targetList) {
            if (rawCategory.contains(cat) || cat.contains(rawCategory)) {
                return new String[]{cat, ""};
            }
        }

        if (subCatMap != null) {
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
        }

        if (!targetList.contains(rawCategory)) {
            targetList.add(rawCategory);
        }
        return new String[]{rawCategory, ""};
    }
}
