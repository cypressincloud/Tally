package com.example.budgetapp.miuix

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.util.CurrencyConversionHelper
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

@Stable
class CurrencyConversionState(
    initialRate: Double = 0.0,
    initialConverted: Double = 0.0
) {
    var rateText by mutableStateOf(if (initialRate > 0.000001) formatExchangeRateDisplay(initialRate) else "1")
    var convertedText by mutableStateOf(
        if (initialConverted > 0.000001) String.format(Locale.US, "%.2f", initialConverted) else ""
    )
    var isFetching by mutableStateOf(false)
    internal var userEdited by mutableStateOf(false)
    internal var lastPairKey by mutableStateOf("")
    internal var suppressNextAutoFetch by mutableStateOf(false)

    fun initFromExisting(txSymbol: String, assetSymbol: String?, amount: Double, rate: Double, assetAmount: Double) {
        val initRate = when {
            rate > 0.000001 -> rate
            assetAmount > 0.000001 && amount > 0.000001 -> assetAmount / amount
            else -> 1.0
        }
        val initConv = if (assetAmount > 0.000001) assetAmount else CurrencyConversionHelper.round2(amount * initRate)
        rateText = formatExchangeRateDisplay(initRate)
        convertedText = String.format(Locale.US, "%.2f", initConv)
        lastPairKey = "${CurrencyConversionHelper.toCurrencyCode(txSymbol)}->${CurrencyConversionHelper.toCurrencyCode(assetSymbol)}"
        suppressNextAutoFetch = true
    }

    fun resolveAssetAmount(amount: Double): Double {
        val rate = rateText.trim().toDoubleOrNull()?.takeIf { it > 0.000001 } ?: 1.0
        val conv = convertedText.trim().toDoubleOrNull()?.takeIf { it > 0.000001 }
            ?: CurrencyConversionHelper.round2(amount * rate)
        return CurrencyConversionHelper.round2(conv)
    }

    fun resolveExchangeRate(amount: Double): Double {
        val rate = rateText.trim().toDoubleOrNull()?.takeIf { it > 0.000001 } ?: 1.0
        val conv = resolveAssetAmount(amount)
        return if (amount > 0.000001 && conv > 0.000001) conv / amount else rate
    }

    fun applyRate(rate: Double, amount: Double?) {
        rateText = formatExchangeRateDisplay(rate)
        convertedText = if (amount != null && amount > 0.0) {
            String.format(Locale.US, "%.2f", CurrencyConversionHelper.round2(amount * rate))
        } else ""
    }
}

@Composable
fun rememberCurrencyConversionState(
    context: Context,
    key: Any = Unit,
    isCrossCurrency: Boolean,
    txSymbol: String,
    assetSymbol: String,
    evaluatedAmount: Double?,
    initialRate: Double = 0.0,
    initialConverted: Double = 0.0,
    onResolvedChange: ((rate: Double, assetAmount: Double) -> Unit)? = null
): CurrencyConversionState {
    val state = remember(key) { CurrencyConversionState(initialRate, initialConverted) }
    val pairKey = if (isCrossCurrency) {
        "${CurrencyConversionHelper.toCurrencyCode(txSymbol)}->${CurrencyConversionHelper.toCurrencyCode(assetSymbol)}"
    } else ""

    LaunchedEffect(pairKey, isCrossCurrency) {
        if (!isCrossCurrency) {
            state.lastPairKey = ""
            state.isFetching = false
            onResolvedChange?.invoke(0.0, 0.0)
            return@LaunchedEffect
        }
        if (state.suppressNextAutoFetch && pairKey == state.lastPairKey) {
            state.suppressNextAutoFetch = false
            return@LaunchedEffect
        }
        if (pairKey != state.lastPairKey) {
            state.lastPairKey = pairKey
            state.userEdited = false
            state.isFetching = true
            CurrencyConversionHelper.fetchRateAsync(context, txSymbol, assetSymbol, false) { rate ->
                state.isFetching = false
                if (!state.userEdited) {
                    state.applyRate(rate, evaluatedAmount)
                    if (evaluatedAmount != null && evaluatedAmount > 0.0) {
                        onResolvedChange?.invoke(rate, CurrencyConversionHelper.round2(evaluatedAmount * rate))
                    }
                }
            }
        }
    }

    LaunchedEffect(evaluatedAmount, isCrossCurrency) {
        if (!isCrossCurrency) return@LaunchedEffect
        val rate = state.rateText.trim().toDoubleOrNull()
        if (evaluatedAmount != null && evaluatedAmount > 0.0 && rate != null && rate > 0.0) {
            val conv = CurrencyConversionHelper.round2(evaluatedAmount * rate)
            state.convertedText = String.format(Locale.US, "%.2f", conv)
            onResolvedChange?.invoke(rate, conv)
        } else if (evaluatedAmount == null || evaluatedAmount <= 0.0) {
            state.convertedText = ""
        }
    }

    return state
}

@Composable
fun MiuixCurrencyConversionPanel(
    context: Context,
    state: CurrencyConversionState,
    txSymbol: String,
    assetSymbol: String,
    evaluatedAmount: Double?,
    actionLabel: String = "账户实际金额",
    isDark: Boolean = false,
    modifier: Modifier = Modifier,
    onManualChange: ((rate: Double, assetAmount: Double) -> Unit)? = null
) {
    val colors = MiuixTheme.colorScheme
    val canFetchOnlineRate = CurrencyConversionHelper.canFetchOnlineRate(context)
    val inputBg = colors.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "跨币种换算 ($txSymbol → $assetSymbol)",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary
            )
            if (canFetchOnlineRate) {
                Text(
                    text = if (state.isFetching) "获取中…" else "获取汇率",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.primary.copy(alpha = 0.12f))
                        .clickable(enabled = !state.isFetching) {
                            state.isFetching = true
                            state.userEdited = false
                            CurrencyConversionHelper.fetchRateAsync(context, txSymbol, assetSymbol, true) { rate ->
                                state.isFetching = false
                                state.applyRate(rate, evaluatedAmount)
                                if (evaluatedAmount != null && evaluatedAmount > 0.0) {
                                    onManualChange?.invoke(rate, CurrencyConversionHelper.round2(evaluatedAmount * rate))
                                }
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "汇率 (1$txSymbol = ?$assetSymbol)",
                    fontSize = 11.sp,
                    color = colors.onSurfaceVariantSummary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(inputBg)
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    BasicTextField(
                        value = state.rateText,
                        onValueChange = { incoming ->
                            val cleaned = incoming.filter { it.isDigit() || it == '.' }
                            if (cleaned.count { it == '.' } <= 1) {
                                state.userEdited = true
                                state.rateText = cleaned
                                val rateVal = cleaned.toDoubleOrNull()
                                if (rateVal != null && rateVal > 0.0 && evaluatedAmount != null && evaluatedAmount > 0.0) {
                                    val conv = CurrencyConversionHelper.round2(evaluatedAmount * rateVal)
                                    state.convertedText = String.format(Locale.US, "%.2f", conv)
                                    onManualChange?.invoke(rateVal, conv)
                                }
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = TextStyle(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface
                        ),
                        cursorBrush = SolidColor(colors.primary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$actionLabel ($assetSymbol)",
                    fontSize = 11.sp,
                    color = colors.onSurfaceVariantSummary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(inputBg)
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    BasicTextField(
                        value = state.convertedText,
                        onValueChange = { incoming ->
                            val cleaned = incoming.filter { it.isDigit() || it == '.' }
                            if (cleaned.count { it == '.' } <= 1) {
                                state.userEdited = true
                                state.convertedText = cleaned
                                val convVal = cleaned.toDoubleOrNull()
                                if (convVal != null && convVal > 0.0 && evaluatedAmount != null && evaluatedAmount > 0.0) {
                                    val newRate = convVal / evaluatedAmount
                                    state.rateText = formatExchangeRateDisplay(newRate)
                                    onManualChange?.invoke(newRate, CurrencyConversionHelper.round2(convVal))
                                }
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = TextStyle(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary
                        ),
                        cursorBrush = SolidColor(colors.primary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

fun formatExchangeRateDisplay(rate: Double): String {
    if (kotlin.math.abs(rate - kotlin.math.round(rate)) < 0.00005) {
        return String.format(Locale.US, "%.0f", rate)
    }
    return String.format(Locale.US, "%.4f", rate).trimEnd('0').trimEnd('.')
}
