package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.TagManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Share
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 「#场景标签」跨分类专题汇总详情页（Miuix 风格）：
 * 展示该标签跨时间的累计净支出、收入、跨分类占比条与全部关联账单，支持重命名或批量移除标签。
 */
class MiuixTagDetailActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_TAG_NAME = "extra_tag_name"

        private fun findActivity(context: Context?): android.app.Activity? {
            var cur = context
            while (cur is android.content.ContextWrapper) {
                if (cur is android.app.Activity) return cur
                cur = cur.baseContext
            }
            return cur as? android.app.Activity
        }

        @JvmStatic
        fun start(context: Context, tagName: String) {
            startFromBounds(context, tagName, null)
        }

        @JvmStatic
        fun startFromBounds(context: Context, tagName: String, bounds: CardSourceBounds?) {
            val intent = Intent(context, MiuixTagDetailActivity::class.java).apply {
                putExtra(EXTRA_TAG_NAME, TagManager.normalizeTag(tagName))
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            findActivity(context)?.let { act ->
                CardSourceBounds.disableActivityTransition(act, isOpen = true)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)
        val initialTag = intent.getStringExtra(EXTRA_TAG_NAME).orEmpty()
        val viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val sourceBounds = CardSourceBounds.readFromIntent(intent)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    finish()
                    CardSourceBounds.disableActivityTransition(this, isOpen = false)
                }
            ) { controller ->
                MiuixTagDetailScreen(
                    initialTag = initialTag,
                    viewModel = viewModel,
                    onBack = { controller.dismiss() }
                )
            }
        }
    }
}

@Composable
private fun MiuixTagDetailScreen(
    initialTag: String,
    viewModel: FinanceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val showCurrency = remember { prefs.getBoolean("enable_currency", false) }
    val defaultSymbol = remember { prefs.getString("default_currency_symbol", "¥") ?: "¥" }
    val sym = if (showCurrency) defaultSymbol else ""
    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    val expenseColor = if (isDark) FinanceColors.GreenDark else FinanceColors.GreenLight
    val incomeColor = if (isDark) FinanceColors.RedDark else FinanceColors.RedLight

    var currentTag by remember { mutableStateOf(initialTag) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember { mutableStateOf(initialTag) }
    var showRemoveConfirm by remember { mutableStateOf(false) }

    val tagCandidatesLive = remember(currentTag) {
        viewModel.getSettledTransactionsByTagLive(currentTag)
    }
    val allTransactions by tagCandidatesLive.observeAsState(emptyList())
    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val assetMap = remember(allAssets) { allAssets.associateBy { it.id } }

    val taggedList = remember(allTransactions, currentTag) {
        allTransactions
            .filter { it.isSettled && TagManager.hasTag(it, currentTag) }
            .sortedByDescending { it.date }
    }

    val totalExpense = remember(taggedList) {
        taggedList.filter { it.type == 0 }.sumOf { it.effectiveAmount }
    }
    val totalIncome = remember(taggedList) {
        taggedList.filter { it.type == 1 }.sumOf { it.amount }
    }
    val categoryBreakdown = remember(taggedList) {
        val map = LinkedHashMap<String, Double>()
        for (tx in taggedList) {
            if (tx.type == 0) {
                val eff = tx.effectiveAmount
                if (eff > 0.004) {
                    val cat = tx.category?.ifBlank { "未分类" } ?: "未分类"
                    map[cat] = (map[cat] ?: 0.0) + eff
                }
            }
        }
        map.entries.sortedByDescending { it.value }
    }

    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA) }
    val dayFmt = remember { SimpleDateFormat("yyyy-MM-dd", Locale.CHINA) }

    MiuixAdaptiveScaffold(
        title = "#$currentTag",
        onBack = onBack,
        actions = {
            if (taggedList.isNotEmpty()) {
                MiuixTopBarCircleButton(
                    imageVector = MiuixIcons.Regular.Share,
                    contentDescription = "生成纪念长图",
                    onClick = {
                        HapticUtils.tap(hostView)
                        MiuixEventReportActivity.startForTag(context, currentTag)
                    },
                    modifier = Modifier.padding(end = MiuixTopBarActionEdgePadding)
                )
            }
        }
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 专题总览卡
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "专题累计净支出",
                                fontSize = 12.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "重命名",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                        .clickable {
                                            renameInput = currentTag
                                            showRenameDialog = true
                                        }
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                                Text(
                                    text = "移除标签",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                                        .clickable { showRemoveConfirm = true }
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                            else String.format(Locale.CHINA, "%s%.2f", sym, totalExpense),
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = expenseColor
                        )

                        Spacer(Modifier.height(10.dp))
                        val spanText = if (taggedList.isNotEmpty()) {
                            val minD = dayFmt.format(Date(taggedList.minOf { it.date }))
                            val maxD = dayFmt.format(Date(taggedList.maxOf { it.date }))
                            if (minD == maxD) minD else "$minD ~ $maxD"
                        } else "暂无记录"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "共 ${taggedList.size} 笔" + if (totalIncome > 0.004) {
                                    if (isMasked) " · 收入 ****" else " · 收入 ${String.format(Locale.CHINA, "%s%.2f", sym, totalIncome)}"
                                } else "",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Text(
                                text = spanText,
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            }

            // 2. 跨分类支出构成
            if (categoryBreakdown.isNotEmpty() && totalExpense > 0.004) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "跨分类支出构成",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            categoryBreakdown.take(6).forEach { (cat, sum) ->
                                val ratio = (sum / totalExpense).toFloat().coerceIn(0f, 1f)
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = cat,
                                            fontSize = 13.sp,
                                            color = MiuixTheme.colorScheme.onSurface
                                        )
                                        val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                                        Text(
                                            text = if (isMasked) String.format(Locale.CHINA, "**** (%.1f%%)", ratio * 100f)
                                            else String.format(Locale.CHINA, "%s%.2f (%.1f%%)", sym, sum, ratio * 100f),
                                            fontSize = 12.5.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = ratio,
                                        modifier = Modifier.fillMaxWidth(),
                                        height = 5.dp,
                                        colors = ProgressIndicatorDefaults.progressIndicatorColors(
                                            foregroundColor = MiuixTheme.colorScheme.primary,
                                            backgroundColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. 专题账单列表
            if (taggedList.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp, horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "该标签下暂无账单",
                                fontSize = 14.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                items(taggedList, key = { it.id }) { tx ->
                    val shownAmt = if (tx.type == 0) tx.effectiveAmount else tx.amount
                    val amtColor = if (tx.type == 1) incomeColor else expenseColor
                    val prefix = if (tx.type == 1) "+" else "-"
                    val remark = ThemeConfig.extractEditableRemark(tx.note, tx.remark)
                    val assetName = assetMap[tx.assetId]?.name
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    HapticUtils.tap(hostView)
                                    MiuixRecordEditorActivity.startForEdit(context, tx.id)
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = tx.category ?: "未分类",
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    if (!tx.subCategory.isNullOrBlank()) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = tx.subCategory,
                                            fontSize = 11.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                val sub = buildList {
                                    add(dateFmt.format(Date(tx.date)))
                                    if (remark.isNotEmpty()) add(remark)
                                }.joinToString(" · ")
                                Text(
                                    text = sub,
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                                Text(
                                    text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                    else String.format(Locale.CHINA, "%s%s%.2f", prefix, sym, shownAmt),
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = amtColor
                                )
                                if (!assetName.isNullOrBlank()) {
                                    Text(
                                        text = assetName,
                                        fontSize = 11.5.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 重命名标签弹窗
        WindowDialog(
            show = showRenameDialog,
            title = "重命名场景标签",
            summary = "将同步更新所有关联账单中的「#$currentTag」",
            onDismissRequest = { showRenameDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = renameInput,
                    onValueChange = { renameInput = it.replace("\n", "") },
                    label = "新标签名称（无需输入 #）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { showRenameDialog = false },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "确认",
                        onClick = {
                            val newName = TagManager.normalizeTag(renameInput)
                            if (newName.isEmpty()) {
                                Toast.makeText(context, "请输入有效的标签名称", Toast.LENGTH_SHORT).show()
                                return@TextButton
                            }
                            val oldName = currentTag
                            val snapshot = taggedList.toList()
                            AppDatabase.databaseWriteExecutor.execute {
                                val dao = AppDatabase.getDatabase(context).transactionDao()
                                for (tx in snapshot) {
                                    val updated = TagManager.parseTags(tx.tags).map {
                                        if (it.equals(oldName, ignoreCase = true)) newName else it
                                    }
                                    tx.tags = TagManager.encodeTags(updated)
                                    dao.update(tx)
                                }
                                TagManager.renameRecentTag(context, oldName, newName)
                                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context)
                            }
                            currentTag = newName
                            showRenameDialog = false
                            Toast.makeText(context, "已重命名为 #$newName", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 移除标签确认弹窗
        WindowDialog(
            show = showRemoveConfirm,
            title = "移除标签 #$currentTag",
            summary = "仅从 ${taggedList.size} 笔账单中移除该标签，不会删除任何账单记录。",
            onDismissRequest = { showRemoveConfirm = false }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showRemoveConfirm = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "移除",
                    onClick = {
                        val targetTag = currentTag
                        val snapshot = taggedList.toList()
                        AppDatabase.databaseWriteExecutor.execute {
                            val dao = AppDatabase.getDatabase(context).transactionDao()
                            for (tx in snapshot) {
                                val remaining = TagManager.parseTags(tx.tags)
                                    .filterNot { it.equals(targetTag, ignoreCase = true) }
                                tx.tags = TagManager.encodeTags(remaining)
                                dao.update(tx)
                            }
                            TagManager.removeRecentTag(context, targetTag)
                            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context)
                        }
                        showRemoveConfirm = false
                        Toast.makeText(context, "已移除标签 #$targetTag", Toast.LENGTH_SHORT).show()
                        onBack()
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
