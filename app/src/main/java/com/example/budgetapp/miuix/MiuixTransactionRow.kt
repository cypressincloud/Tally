package com.example.budgetapp.miuix

import android.widget.ImageView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.TagManager
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ROW_TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA)
private val ROW_GRAY = Color(0xFF9E9E9E)
private val ROW_ORANGE_PENDING = Color(0xFFFF9500)

/**
 * 记账页与明细页共享的纯 Compose 账单行组件：
 * - 零 SimpleDateFormat 分配、颜色由外层一次性解析后透传；
 * - 支持一镜到底卡片坐标回传（onClick）与可选长按操作（onLongClick）。
 */
internal fun formatTransactionAmountText(tx: Transaction, showCurrency: Boolean): String {
    val symbol = if (!tx.currencySymbol.isNullOrEmpty()) tx.currencySymbol else "¥"
    val shownAmount = if (tx.type == 0) tx.effectiveAmount else tx.amount
    val amountFormatted = String.format(Locale.CHINA, "%.2f", shownAmount)
    val displayAmount = if (showCurrency) "$symbol $amountFormatted" else amountFormatted
    return when (tx.type) {
        2 -> "⇄ $displayAmount"
        1 -> "+$displayAmount"
        else -> if (tx.hasReimbursement() && shownAmount <= 0.004) displayAmount else "-$displayAmount"
    }
}

internal fun formatTransactionNoteText(tx: Transaction, unifiedRemarkMode: Boolean): String {
    return if (unifiedRemarkMode) {
        val timeStr = Instant.ofEpochMilli(tx.date)
            .atZone(ZoneId.systemDefault())
            .format(ROW_TIME_FMT)
        val cleanRemark = ThemeConfig.extractEditableRemark(tx.note, tx.remark)
        if (cleanRemark.isEmpty()) timeStr else "$timeStr $cleanRemark"
    } else {
        tx.note.orEmpty()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MiuixTransactionRow(
    tx: Transaction,
    assetMap: Map<Int, AssetAccount>,
    assetColorMap: Map<Int, Color>,
    expenseGreen: Color,
    incomeRed: Color,
    showCurrency: Boolean,
    unifiedRemarkMode: Boolean,
    singleLineRemark: Boolean,
    onClick: (CardSourceBounds?) -> Unit,
    onLongClick: (() -> Unit)? = null,
    preformattedAmount: String? = null,
    preformattedNote: String? = null,
) {
    val colors = MiuixTheme.colorScheme
    val hostView = LocalView.current
    var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val isUnsettled = !tx.isSettled
    val primaryBlue = colors.primary

    val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
    val symbol = if (!tx.currencySymbol.isNullOrEmpty()) tx.currencySymbol else "¥"
    val shownAmount = if (tx.type == 0) tx.effectiveAmount else tx.amount
    val amountText = if (isMasked) {
        com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
    } else {
        preformattedAmount ?: remember(tx.type, shownAmount, showCurrency, symbol, tx.reimbursedAmount) {
            formatTransactionAmountText(tx, showCurrency)
        }
    }
    val amountColor = when {
        isUnsettled -> ROW_GRAY
        tx.type == 2 -> primaryBlue
        tx.type == 1 -> incomeRed
        tx.hasReimbursement() && tx.effectiveAmount <= 0.004 -> colors.onSurfaceVariantSummary
        else -> expenseGreen
    }

    val subLine = remember(
        tx.subCategory,
        tx.type,
        tx.reimburseStatus,
        tx.reimbursedAmount,
        tx.amount,
        tx.transferFee,
        tx.tags,
        isUnsettled,
        showCurrency,
        symbol,
        primaryBlue,
        isMasked
    ) {
        val reimburseBadge: Pair<String, Color>? = when {
            tx.type == 0 && tx.reimburseStatus == Transaction.REIMBURSE_PENDING -> {
                val label = if (tx.hasReimbursement()) {
                    if (isMasked) "待报销·已抵****" else String.format(Locale.CHINA, "待报销·已抵%.2f", tx.reimbursedAmount)
                } else {
                    "待报销"
                }
                label to ROW_ORANGE_PENDING
            }
            tx.hasReimbursement() -> {
                val label = if (isMasked) {
                    if (tx.effectiveAmount <= 0.004) "已报销" else "已抵****"
                } else if (tx.effectiveAmount <= 0.004) {
                    String.format(Locale.CHINA, "已报销·原%.2f", tx.amount)
                } else {
                    String.format(Locale.CHINA, "已抵%.2f·原%.2f", tx.reimbursedAmount, tx.amount)
                }
                label to primaryBlue
            }
            else -> null
        }

        val transferFeeBadge = if (tx.type == 2 && tx.transferFee > 0.004) {
            if (isMasked) "手续费 ****" else String.format(Locale.CHINA, "手续费 %s%.2f", if (showCurrency) symbol else "", tx.transferFee)
        } else {
            null
        }

        val tagList = TagManager.parseTags(tx.tags)
        if (tx.subCategory.isNullOrEmpty() && reimburseBadge == null && transferFeeBadge == null && tagList.isEmpty()) {
            null
        } else {
            buildAnnotatedString {
                if (!tx.subCategory.isNullOrEmpty()) {
                    append(tx.subCategory)
                }
                if (transferFeeBadge != null) {
                    if (length > 0) append(" · ")
                    withStyle(SpanStyle(color = if (isUnsettled) ROW_GRAY else primaryBlue)) {
                        append(transferFeeBadge)
                    }
                }
                if (tagList.isNotEmpty()) {
                    val showCount = minOf(2, tagList.size)
                    for (i in 0 until showCount) {
                        if (length > 0) append(" ")
                        withStyle(SpanStyle(color = if (isUnsettled) ROW_GRAY else primaryBlue)) {
                            append("#${tagList[i]}")
                        }
                    }
                    if (tagList.size > 2) {
                        append(" +${tagList.size - 2}")
                    }
                }
                if (reimburseBadge != null) {
                    if (length > 0) append(" · ")
                    withStyle(SpanStyle(color = if (isUnsettled) ROW_GRAY else reimburseBadge.second)) {
                        append(reimburseBadge.first)
                    }
                }
            }
        }
    }

    val noteText = preformattedNote ?: remember(tx.date, tx.note, tx.remark, unifiedRemarkMode) {
        formatTransactionNoteText(tx, unifiedRemarkMode)
    }

    val assetAccount = assetMap[tx.assetId]
    val targetAssetAccount = if (tx.type == 2 && tx.targetAssetId > 0) assetMap[tx.targetAssetId] else null
    val assetDisplayName = when {
        assetAccount != null && targetAssetAccount != null && !targetAssetAccount.name.isNullOrEmpty() ->
            "${assetAccount.name} → ${targetAssetAccount.name}"
        assetAccount != null -> assetAccount.name
        else -> null
    }
    val hasRemarkOrPhoto = !tx.remark.isNullOrEmpty() || !tx.photoPath.isNullOrEmpty()
    val fallbackStatusColor = if (hasRemarkOrPhoto) expenseGreen else incomeRed
    val assetNameColor = when {
        isUnsettled -> ROW_GRAY
        assetAccount != null && unifiedRemarkMode -> assetColorMap[assetAccount.id] ?: fallbackStatusColor
        else -> fallbackStatusColor
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { rowCoords = it }
            .alpha(if (isUnsettled) 0.6f else 1f)
            .combinedClickable(
                enabled = !isUnsettled,
                onClick = {
                    HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                    onClick(CardSourceBounds.fromLayoutCoordinates(rowCoords, 16f, hostView))
                },
                onLongClick = if (onLongClick != null) {
                    {
                        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                        onLongClick()
                    }
                } else null
            )
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // 第一行：[一级分类] + [二级分类/手续费/#标签/报销]（同行右侧紧跟）  |  [金额]
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tx.category.orEmpty(),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isUnsettled) ROW_GRAY else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subLine != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = subLine,
                        fontSize = 12.sp,
                        color = if (isUnsettled) ROW_GRAY else colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = amountText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = amountColor,
                maxLines = 1
            )
        }

        // 第二行：[备注]  |  [资产图标 + 资产名称 / 状态圆点]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = noteText,
                fontSize = 12.sp,
                color = if (isUnsettled) ROW_GRAY else colors.onSurfaceVariantSummary,
                maxLines = if (singleLineRemark) 1 else Int.MAX_VALUE,
                overflow = if (singleLineRemark) TextOverflow.Ellipsis else TextOverflow.Clip,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            if (assetAccount != null && !assetDisplayName.isNullOrEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (AssetIconHelper.hasSvgIcon(assetAccount.svgIcon)) {
                        AndroidView(
                            modifier = Modifier.size(16.dp),
                            factory = { ctx ->
                                ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
                            },
                            update = { iv -> AssetIconHelper.bindSvgIcon(iv, assetAccount.svgIcon) }
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = assetDisplayName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = assetNameColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(fallbackStatusColor)
                )
            }
        }
    }
}
