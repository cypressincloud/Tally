package com.example.budgetapp.backup.importers;

import com.example.budgetapp.database.AssetAccount;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class CsvImportUtilsTest {

    @Test
    public void parseCsvLine_handlesQuotedCommasAndEscapedQuotes() {
        String line = "2026-12-25 12:30,支出,餐饮,\"午饭, 加蛋\",\"备注\"\"重点\"\"\",日常账本";
        List<String> cols = CsvImportUtils.parseCsvLine(line);
        assertEquals(6, cols.size());
        assertEquals("2026-12-25 12:30", cols.get(0));
        assertEquals("午饭, 加蛋", cols.get(3));
        assertEquals("备注\"重点\"", cols.get(4));
        assertEquals("日常账本", cols.get(5));
    }

    @Test
    public void escapeCsv_roundTripsSpecialCharacters() {
        String original = "星巴克, \"拿铁\"";
        String escaped = CsvImportUtils.escapeCsv(original);
        List<String> parsed = CsvImportUtils.parseCsvLine(escaped);
        assertEquals(1, parsed.size());
        assertEquals(original, parsed.get(0));
    }

    @Test
    public void parseDoubleSafe_handlesValidAndInvalid() {
        assertEquals(12.5, CsvImportUtils.parseDoubleSafe(" 12.50 "), 0.0001);
        assertEquals(0.0, CsvImportUtils.parseDoubleSafe("N/A"), 0.0001);
        assertEquals(0.0, CsvImportUtils.parseDoubleSafe(null), 0.0001);
    }

    @Test
    public void matchAssetId_prefersExactThenFuzzy() {
        AssetAccount wechat = new AssetAccount("微信零钱", 0.0, 0);
        wechat.id = 10;
        AssetAccount alipay = new AssetAccount("支付宝", 0.0, 0);
        alipay.id = 20;
        List<AssetAccount> assets = Arrays.asList(wechat, alipay);

        assertEquals(10, CsvImportUtils.matchAssetId("微信零钱", assets));
        assertEquals(20, CsvImportUtils.matchAssetId("支付宝余额宝", assets));
        assertEquals(0, CsvImportUtils.matchAssetId("/", assets));
        assertEquals(0, CsvImportUtils.matchAssetId("未知银行卡", assets));
    }

    @Test
    public void matchOrCreateCategory_matchesPrimarySecondaryOrCreatesNew() {
        List<String> expCats = new ArrayList<>(Arrays.asList("餐饮", "交通"));
        List<String> incCats = new ArrayList<>(Arrays.asList("工资"));
        Map<String, List<String>> subMap = new HashMap<>();
        subMap.put("餐饮", Arrays.asList("早餐", "咖啡"));

        String[] primary = CsvImportUtils.matchOrCreateCategory("日常餐饮", 0, expCats, incCats, subMap);
        assertEquals("餐饮", primary[0]);
        assertEquals("", primary[1]);

        String[] secondary = CsvImportUtils.matchOrCreateCategory("星巴克咖啡", 0, expCats, incCats, subMap);
        assertEquals("餐饮", secondary[0]);
        assertEquals("咖啡", secondary[1]);

        String[] created = CsvImportUtils.matchOrCreateCategory("宠物", 0, expCats, incCats, subMap);
        assertEquals("宠物", created[0]);
        assertTrue(expCats.contains("宠物"));
    }
}
