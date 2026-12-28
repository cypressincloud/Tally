package com.example.budgetapp.miuix

import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.BackupManager
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.TagManager
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

private data class TagManageSummary(
    val name: String,
    val txCount: Int,
    val totalExpense: Double,
    val totalIncome: Double,
    val matchedTransactions: List<Transaction>
)

@Composable
internal fun MiuixTagManagementScreen(
    viewModel: FinanceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val taggedTxLive = remember { viewModel.getSettledTransactionsWithTagsLive() }
    val allTransactions by taggedTxLive.observeAsState(emptyList())
    val appPrefs = remember(context) { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val currencySymbol = remember(appPrefs) {
        if (appPrefs.getBoolean("enable_currency", false)) {
            appPrefs.getString("default_currency_symbol", "¥") ?: "¥"
        } else {
            ""
        }
    }

    var recentVersion by remember { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    var addInput by remember { mutableStateOf("") }
    var renamingTag by remember { mutableStateOf<TagManageSummary?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deletingTag by remember { mutableStateOf<TagManageSummary?>(null) }

    val tagSummaries = remember(allTransactions, recentVersion) {
        val recentTags = TagManager.getRecentTags(context)
        val map = LinkedHashMap<String, MutableList<Transaction>>()
        val canonicalNames = LinkedHashMap<String, String>()

        for (tag in recentTags) {
            val key = tag.lowercase(Locale.ROOT)
            canonicalNames.putIfAbsent(key, tag)
            map.putIfAbsent(key, mutableListOf())
        }

        for (tx in allTransactions) {
            val merged = LinkedHashSet<String>()
            merged.addAll(TagManager.parseTags(tx.tags))
            merged.addAll(TagManager.extractTagsFromText(tx.remark))
            for (tag in merged) {
                val key = tag.lowercase(Locale.ROOT)
                canonicalNames.putIfAbsent(key, tag)
                map.getOrPut(key) { mutableListOf() }.add(tx)
            }
        }

        map.entries.map { (key, txs) ->
            var exp = 0.0
            var inc = 0.0
            for (tx in txs) {
                if (tx.type == 2 || "资产互转" == tx.category) continue
                if (tx.type == 0) exp += tx.effectiveAmount
                else if (tx.type == 1) inc += tx.amount
            }
            TagManageSummary(
                name = canonicalNames[key] ?: key,
                txCount = txs.size,
                totalExpense = exp,
                totalIncome = inc,
                matchedTransactions = txs
            )
        }.sortedWith(
            compareByDescending<TagManageSummary> { it.txCount }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
    }

    MiuixAdaptiveScaffold(
        title = "标签管理",
        onBack = onBack,
        actions = {
            Row(
                modifier = Modifier.padding(end = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiuixTopBarCircleButton(
                    imageVector = MiuixIcons.Regular.Add,
                    contentDescription = "新增标签",
                    onClick = {
                        HapticUtils.tap(hostView)
                        addInput = ""
                        showAddDialog = true
                    }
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
            item {
                SmallTitle(text = "全部场景标签（共 ${tagSummaries.size} 个）")
                if (tagSummaries.isEmpty()) {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "暂无场景标签",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "点击右上角「+」添加常用标签，或在记账备注中输入 #标签名 自动创建",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                } else {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        tagSummaries.forEachIndexed { index, item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        HapticUtils.tap(hostView)
                                        MiuixTagDetailActivity.start(context, item.name)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "#${item.name}",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                                    val statsText = buildString {
                                        append("${item.txCount} 笔账单")
                                        if (item.totalExpense > 0.005) {
                                            append(if (isMasked) " · 支出 ****" else " · 支出 $currencySymbol${String.format(Locale.CHINA, "%.2f", item.totalExpense)}")
                                        }
                                        if (item.totalIncome > 0.005) {
                                            append(if (isMasked) " · 收入 ****" else " · 收入 $currencySymbol${String.format(Locale.CHINA, "%.2f", item.totalIncome)}")
                                        }
                                    }
                                    Text(
                                        text = statsText,
                                        fontSize = 12.5.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "重命名",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                        .clickable {
                                            HapticUtils.tap(hostView)
                                            renamingTag = item
                                            renameInput = item.name
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "删除",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = FinanceColors.incomeRed,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(FinanceColors.incomeRed.copy(alpha = 0.12f))
                                        .clickable {
                                            HapticUtils.tap(hostView)
                                            deletingTag = item
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                            if (index < tagSummaries.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "提示：点击任意标签可查看该标签下的跨分类账单汇总；重命名或删除标签会同步更新关联账单，不会删除账单本身。",
                    fontSize = 12.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        }
    }

    // 新增常用标签弹窗
    WindowDialog(
        show = showAddDialog,
        title = "新增常用标签",
        summary = "添加后可在记账页一键选用，无需输入 #",
        onDismissRequest = { showAddDialog = false }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                value = addInput,
                onValueChange = { addInput = it.replace("\n", "") },
                label = "标签名称（最多 16 字）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showAddDialog = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "添加",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val normalized = TagManager.normalizeTag(addInput)
                        if (normalized.isEmpty()) {
                            Toast.makeText(context, "请输入有效的标签名称", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        TagManager.recordUsedTags(context, listOf(normalized))
                        recentVersion++
                        HapticUtils.confirm(hostView)
                        showAddDialog = false
                        Toast.makeText(context, "已添加标签 #$normalized", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // 重命名标签弹窗
    val currentRenaming = renamingTag
    WindowDialog(
        show = currentRenaming != null,
        title = "重命名标签",
        summary = currentRenaming?.let {
            if (it.txCount > 0) "将同步更新 ${it.txCount} 笔关联账单中的「#${it.name}」"
            else "修改常用标签「#${it.name}」"
        },
        onDismissRequest = { renamingTag = null }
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
                    onClick = { renamingTag = null },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "确认",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val target = currentRenaming ?: return@TextButton
                        val newName = TagManager.normalizeTag(renameInput)
                        if (newName.isEmpty()) {
                            Toast.makeText(context, "请输入有效的标签名称", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        val oldName = target.name
                        val snapshot = target.matchedTransactions.toList()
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
                            BackupManager.triggerAutoUploadIfEnabled(context)
                        }
                        recentVersion++
                        HapticUtils.confirm(hostView)
                        renamingTag = null
                        Toast.makeText(context, "已重命名为 #$newName", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // 删除标签确认弹窗
    val currentDeleting = deletingTag
    WindowDialog(
        show = currentDeleting != null,
        title = "删除标签 #${currentDeleting?.name.orEmpty()}",
        summary = currentDeleting?.let {
            if (it.txCount > 0) "将从常用标签库及 ${it.txCount} 笔关联账单中移除该标签，不会删除任何账单记录。"
            else "将从常用标签库中移除该标签。"
        },
        onDismissRequest = { deletingTag = null }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(
                text = "取消",
                onClick = { deletingTag = null },
                modifier = Modifier.weight(1f)
            )
            TextButton(
                text = "删除",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    val target = currentDeleting ?: return@TextButton
                    val snapshot = target.matchedTransactions.toList()
                    AppDatabase.databaseWriteExecutor.execute {
                        val dao = AppDatabase.getDatabase(context).transactionDao()
                        for (tx in snapshot) {
                            val remaining = TagManager.parseTags(tx.tags)
                                .filterNot { it.equals(target.name, ignoreCase = true) }
                            tx.tags = TagManager.encodeTags(remaining)
                            dao.update(tx)
                        }
                        TagManager.removeRecentTag(context, target.name)
                        BackupManager.triggerAutoUploadIfEnabled(context)
                    }
                    recentVersion++
                    HapticUtils.confirm(hostView)
                    deletingTag = null
                    Toast.makeText(context, "已删除标签 #${target.name}", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}
