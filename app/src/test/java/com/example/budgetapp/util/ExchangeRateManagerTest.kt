package com.example.budgetapp.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExchangeRateManagerTest {

    @Test
    fun symbolToCurrencyCode_mapsCommonSymbolsAndCodes() {
        assertEquals("CNY", ExchangeRateManager.symbolToCurrencyCode("¥"))
        assertEquals("CNY", ExchangeRateManager.symbolToCurrencyCode("￥"))
        assertEquals("CNY", ExchangeRateManager.symbolToCurrencyCode(""))
        assertEquals("CNY", ExchangeRateManager.symbolToCurrencyCode(null))
        assertEquals("USD", ExchangeRateManager.symbolToCurrencyCode("$"))
        assertEquals("USD", ExchangeRateManager.symbolToCurrencyCode("US$"))
        assertEquals("EUR", ExchangeRateManager.symbolToCurrencyCode("€"))
        assertEquals("GBP", ExchangeRateManager.symbolToCurrencyCode("£"))
        assertEquals("HKD", ExchangeRateManager.symbolToCurrencyCode("HK$"))
        assertEquals("JPY", ExchangeRateManager.symbolToCurrencyCode("JP¥"))
        assertEquals("KRW", ExchangeRateManager.symbolToCurrencyCode("₩"))
        assertEquals("USD", ExchangeRateManager.symbolToCurrencyCode("usd"))
    }

    @Test
    fun isSameCurrency_handlesAliasesAndEmpty() {
        assertTrue(ExchangeRateManager.isSameCurrency("¥", "￥"))
        assertTrue(ExchangeRateManager.isSameCurrency("", "¥"))
        assertTrue(ExchangeRateManager.isSameCurrency("$", "USD"))
        assertFalse(ExchangeRateManager.isSameCurrency("$", "¥"))
        assertFalse(ExchangeRateManager.isSameCurrency("HK$", "¥"))
    }

    @Test
    fun getFallbackRate_isConsistentAndReciprocal() {
        assertEquals(1.0, ExchangeRateManager.getFallbackRate("CNY", "CNY"), 1e-9)
        val usdToCny = ExchangeRateManager.getFallbackRate("USD", "CNY")
        val cnyToUsd = ExchangeRateManager.getFallbackRate("CNY", "USD")
        assertTrue("USD->CNY should be > 5", usdToCny > 5.0 && usdToCny < 10.0)
        assertEquals(1.0, usdToCny * cnyToUsd, 1e-6)

        val hkdToJpy = ExchangeRateManager.getFallbackRate("HKD", "JPY")
        val jpyToHkd = ExchangeRateManager.getFallbackRate("JPY", "HKD")
        assertTrue("HKD->JPY should be > 10", hkdToJpy > 10.0)
        assertEquals(1.0, hkdToJpy * jpyToHkd, 1e-6)
    }

    @Test
    fun convertAmountSync_withoutContextUsesFallbackRate() {
        val same = ExchangeRateManager.convertAmountSync(null, 100.0, "¥", "￥")
        assertEquals(100.0, same, 1e-9)

        val usdInCny = ExchangeRateManager.convertAmountSync(null, 10.0, "$", "¥")
        val expected = Math.round(10.0 * ExchangeRateManager.getFallbackRate("USD", "CNY") * 100.0) / 100.0
        assertEquals(expected, usdInCny, 1e-9)
    }

    @Test
    fun allBuiltInCurrencySymbols_haveValidCodeAndNonOneToOneFallbackAgainstCny() {
        for (sym in CurrencyUtils.CURRENCY_SYMBOLS) {
            val code = ExchangeRateManager.symbolToCurrencyCode(sym)
            assertEquals("Symbol $sym should map to 3-letter ISO code, got $code", 3, code.length)
            if (code != "CNY") {
                val rate = ExchangeRateManager.getFallbackRate(sym, "¥")
                assertTrue(
                    "Currency $sym ($code) should not fall back to 1:1 with CNY, got $rate",
                    kotlin.math.abs(rate - 1.0) > 1e-4
                )
            }
        }
        // 特别验证越南盾、印尼盾等低面值货币
        assertEquals("VND", ExchangeRateManager.symbolToCurrencyCode("₫"))
        val vndToCny = ExchangeRateManager.convertAmountSync(null, 100000.0, "₫", "¥")
        assertTrue("100,000 VND should be roughly 25~35 CNY, got $vndToCny", vndToCny in 20.0..40.0)
        assertEquals("IDR", ExchangeRateManager.symbolToCurrencyCode("Rp"))
        val idrToCny = ExchangeRateManager.convertAmountSync(null, 100000.0, "Rp", "¥")
        assertTrue("100,000 IDR should be roughly 40~55 CNY, got $idrToCny", idrToCny in 35.0..60.0)
    }
}
