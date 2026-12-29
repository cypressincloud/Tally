package com.example.budgetapp.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;

import org.junit.Test;

public class CurrencyConversionHelperTest {

    @Test
    public void testDifferentCurrencyDetection() {
        assertTrue(CurrencyConversionHelper.isDifferentCurrency("$", "¥"));
        assertTrue(CurrencyConversionHelper.isDifferentCurrency("JP¥", "¥"));
        assertFalse(CurrencyConversionHelper.isDifferentCurrency("¥", ""));
        assertFalse(CurrencyConversionHelper.isDifferentCurrency("¥", null));
        assertFalse(CurrencyConversionHelper.isDifferentCurrency("$", "$"));
    }

    @Test
    public void testEnsureAssetAmountPreservesManualAdjustment() {
        Transaction tx = new Transaction();
        tx.amount = 10.0;
        tx.currencySymbol = "$";
        tx.assetAmount = 72.50; // 用户手动调整的实际扣款金额

        AssetAccount asset = new AssetAccount("人民币储蓄卡", 1000.0, 0);
        asset.currencySymbol = "¥";

        double resolved = CurrencyConversionHelper.ensureAssetAmountResolved(null, tx, asset);
        assertEquals(72.50, resolved, 0.0001);
        assertEquals(7.25, tx.exchangeRate, 0.0001);
        assertEquals(72.50, tx.getEffectiveAssetAmount(), 0.0001);
    }

    @Test
    public void testEnsureAssetAmountComputesFromExplicitRate() {
        Transaction tx = new Transaction();
        tx.amount = 100.0;
        tx.currencySymbol = "JP¥";
        tx.exchangeRate = 0.0485;

        AssetAccount asset = new AssetAccount("人民币账户", 500.0, 0);
        asset.currencySymbol = "¥";

        double resolved = CurrencyConversionHelper.ensureAssetAmountResolved(null, tx, asset);
        assertEquals(4.85, resolved, 0.0001);
        assertEquals(4.85, tx.assetAmount, 0.0001);
    }

    @Test
    public void testDefaultFallbackOneToOneWhenSingleCurrencyOffOrNoContext() {
        Transaction tx = new Transaction();
        tx.amount = 25.0;
        tx.currencySymbol = "$";

        AssetAccount asset = new AssetAccount("人民币账户", 500.0, 0);
        asset.currencySymbol = "¥";

        double resolved = CurrencyConversionHelper.ensureAssetAmountResolved(null, tx, asset);
        assertEquals(25.0, resolved, 0.0001);
        assertEquals(1.0, tx.exchangeRate, 0.0001);
    }

    @Test
    public void testLegacyTransactionFallbackToAmount() {
        Transaction legacy = new Transaction();
        legacy.amount = 88.88;
        legacy.assetAmount = 0.0;
        assertEquals(88.88, legacy.getEffectiveAssetAmount(), 0.0001);
    }

    @Test
    public void testResolveSymbolFromRawAiCurrency() {
        assertEquals("HK$", CurrencyUtils.resolveSymbolFromRaw("HKD"));
        assertEquals("HK$", CurrencyUtils.resolveSymbolFromRaw("港币"));
        assertEquals("HK$", CurrencyUtils.resolveSymbolFromRaw("HK$"));
        assertEquals("$", CurrencyUtils.resolveSymbolFromRaw("USD"));
        assertEquals("$", CurrencyUtils.resolveSymbolFromRaw("美元"));
        assertEquals("JP¥", CurrencyUtils.resolveSymbolFromRaw("JPY"));
        assertEquals("JP¥", CurrencyUtils.resolveSymbolFromRaw("日元"));
        assertEquals("¥", CurrencyUtils.resolveSymbolFromRaw("CNY"));
        assertEquals("¥", CurrencyUtils.resolveSymbolFromRaw("人民币"));
        assertEquals("€", CurrencyUtils.resolveSymbolFromRaw("EUR"));
        assertEquals(null, CurrencyUtils.resolveSymbolFromRaw(""));
    }
}
