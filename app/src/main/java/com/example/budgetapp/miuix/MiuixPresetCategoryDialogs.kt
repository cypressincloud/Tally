package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.ui.VectorLearningActivity
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.CategoryPresetDefinitions
import com.example.budgetapp.util.CategoryPresetMigrationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Miuix「预设分类」开关交互状态控制器：
 * 负责开启预检 -> 空库直启 / 有账单引导 -> 三层漏斗分析 -> 预览微调 -> 事务落库 -> 关闭无损回滚。
 */
@Stable
internal class MiuixPresetCategoryController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onCategoriesUpdated: () -> Unit
) {
    var presetEnabled by mutableStateOf(CategoryManager.isPresetCategoryEnabled(context))
        private set

    var loadingMessage by mutableStateOf<String?>(null)
        private set

    var enableGuideInfo by mutableStateOf<CategoryPresetMigrationEngine.PreCheckInfo?>(null)
        private set

    var refineAmbiguous by mutableStateOf(true)

    var previewPlan by mutableStateOf<CategoryPresetMigrationEngine.MigrationPlan?>(null)
        private set

    var previewVersion by mutableIntStateOf(0)
        private set

    // 当前正在手动微调的分类级项或模糊商户项
    var editingGroupItem by mutableStateOf<CategoryPresetMigrationEngine.CategoryMappingItem?>(null)
        private set
    var editingMerchantItem by mutableStateOf<CategoryPresetMigrationEngine.MerchantRefinementItem?>(null)
        private set

    // 关闭开关时的回滚确认弹窗（非空表示显示，数值为快照中的账单条数）
    var disableRollbackCount by mutableStateOf<Int?>(null)
        private set

    // 迁移成功后的向量重学引导弹窗
    var applyResultDialog by mutableStateOf<CategoryPresetMigrationEngine.ApplyResult?>(null)
        private set

    fun onToggleRequested(targetChecked: Boolean) {
        if (loadingMessage != null) return
        if (targetChecked) {
            scope.launch {
                loadingMessage = "正在检查历史账单与分类结构…"
                try {
                    val info = withContext(Dispatchers.IO) {
                        CategoryPresetMigrationEngine.inspectBeforeEnable(context)
                    }
                    if (info.txCount == 0) {
                        withContext(Dispatchers.IO) {
                            CategoryPresetMigrationEngine.enableForEmptyLedger(context)
                        }
                        loadingMessage = null
                        presetEnabled = true
                        onCategoriesUpdated()
                        Toast.makeText(context, "已启用标准预设分类（支出 20 类 / 收入 10 类）", Toast.LENGTH_SHORT).show()
                    } else {
                        loadingMessage = null
                        refineAmbiguous = info.aiReady
                        enableGuideInfo = info
                    }
                } catch (e: Throwable) {
                    loadingMessage = null
                    Toast.makeText(context, "检查失败：${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        } else {
            scope.launch {
                val snapCount = withContext(Dispatchers.IO) {
                    CategoryPresetMigrationEngine.getSnapshotTxMappingCount(context)
                }
                if (snapCount > 0) {
                    disableRollbackCount = snapCount
                } else {
                    performDisable(rollbackTransactions = false)
                }
            }
        }
    }

    fun dismissEnableGuide() {
        enableGuideInfo = null
    }

    fun startAnalyze() {
        val doRefine = refineAmbiguous
        enableGuideInfo = null
        scope.launch {
            loadingMessage = "正在本地清洗脱敏并规划分类迁移方案…"
            try {
                val plan = withContext(Dispatchers.IO) {
                    CategoryPresetMigrationEngine.analyzeMigrationPlan(context, doRefine)
                }
                loadingMessage = null
                previewPlan = plan
                previewVersion++
            } catch (e: Throwable) {
                loadingMessage = null
                Toast.makeText(context, "生成迁移方案失败：${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun dismissPreview() {
        previewPlan = null
        editingGroupItem = null
        editingMerchantItem = null
    }

    fun openEditGroup(item: CategoryPresetMigrationEngine.CategoryMappingItem) {
        editingGroupItem = item
    }

    fun openEditMerchant(item: CategoryPresetMigrationEngine.MerchantRefinementItem) {
        editingMerchantItem = item
    }

    fun toggleMerchantEnabled(item: CategoryPresetMigrationEngine.MerchantRefinementItem) {
        item.enabled = !item.enabled
        previewVersion++
    }

    fun applyManualPick(newCat: String, newSub: String) {
        editingGroupItem?.let {
            it.newCategory = newCat
            it.newSubCategory = newSub
            it.source = "manual"
            it.needsAttention = false
            editingGroupItem = null
            previewVersion++
            return
        }
        editingMerchantItem?.let {
            it.newCategory = newCat
            it.newSubCategory = newSub
            it.enabled = true
            editingMerchantItem = null
            previewVersion++
        }
    }

    fun dismissManualPick() {
        editingGroupItem = null
        editingMerchantItem = null
    }

    fun confirmApplyMigration() {
        val plan = previewPlan ?: return
        previewPlan = null
        scope.launch {
            loadingMessage = "正在写入迁移快照并原子化更新账单…"
            try {
                val result = withContext(Dispatchers.IO) {
                    CategoryPresetMigrationEngine.applyMigrationPlan(context, plan)
                }
                loadingMessage = null
                presetEnabled = true
                onCategoriesUpdated()
                applyResultDialog = result
            } catch (e: Throwable) {
                loadingMessage = null
                Toast.makeText(context, "迁移失败（已自动回滚）：${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun dismissDisableDialog() {
        disableRollbackCount = null
    }

    fun performDisable(rollbackTransactions: Boolean) {
        disableRollbackCount = null
        scope.launch {
            loadingMessage = if (rollbackTransactions) "正在还原原有分类并回滚历史账单…" else "正在还原原有分类列表…"
            try {
                val res = withContext(Dispatchers.IO) {
                    CategoryPresetMigrationEngine.disablePresetAndRestore(context, rollbackTransactions)
                }
                loadingMessage = null
                presetEnabled = false
                onCategoriesUpdated()
                val msg = if (rollbackTransactions && res.restoredTxCount > 0) {
                    "已关闭预设分类，恢复原有分类并回滚 ${res.restoredTxCount} 笔历史账单"
                } else {
                    "已关闭预设分类并恢复原有分类列表"
                }
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            } catch (e: Throwable) {
                loadingMessage = null
                Toast.makeText(context, "恢复失败：${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun dismissApplyResult() {
        applyResultDialog = null
    }
}

@Composable
internal fun rememberMiuixPresetCategoryController(
    context: Context,
    onCategoriesUpdated: () -> Unit
): MiuixPresetCategoryController {
    val scope = rememberCoroutineScope()
    return remember(context) {
        MiuixPresetCategoryController(context, scope, onCategoriesUpdated)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MiuixPresetCategoryDialogs(
    context: Context,
    controller: MiuixPresetCategoryController
) {
    // 1. 加载中弹窗
    val loadingText = controller.loadingMessage
    WindowDialog(
        show = loadingText != null,
        title = "请稍候",
        onDismissRequest = { /* 处理中禁止误触关闭 */ }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = loadingText ?: "",
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }

    // 2. 开启确认引导弹窗（有历史账单时）
    val guideInfo = controller.enableGuideInfo
    WindowDialog(
        show = guideInfo != null,
        title = "启用预设分类并迁移历史账单",
        onDismissRequest = { controller.dismissEnableGuide() }
    ) {
        if (guideInfo != null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "检测到本机共有 ${guideInfo.txCount} 笔历史收支账单（去重后 ${guideInfo.distinctGroupCount} 组分类组合）。",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = "开启后将用全领域标准预设分类（支出 20 类 / 收入 10 类）覆盖现有分类，并先在本地完成数据清洗与隐私脱敏（抹除手机号/敏感收款人），再生成迁移方案供你逐项预览与微调。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                if (guideInfo.aiReady) {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperSwitch(
                            title = "同时细化模糊分类账单",
                            summary = "对「购物/收入/转账」等宽泛旧分类中有明确商户名的账单进一步细分",
                            checked = controller.refineAmbiguous,
                            onCheckedChange = { controller.refineAmbiguous = it }
                        )
                    }
                } else {
                    Text(
                        text = "提示：当前未配置文本 AI 模型，将自动使用本地同义词字典生成迁移方案，你仍可在预览页手动微调。",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.primary
                    )
                }
                Text(
                    text = "迁移前会自动保存本地快照，随时关闭开关即可无损回滚。",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { controller.dismissEnableGuide() },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "生成迁移方案",
                        onClick = { controller.startAnalyze() },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary()
                    )
                }
            }
        }
    }

    // 3. 迁移预览与手动微调弹窗
    val plan = controller.previewPlan
    val ver = controller.previewVersion
    WindowDialog(
        show = plan != null,
        title = "迁移方案预览（共 ${plan?.totalTxCount ?: 0} 笔）",
        onDismissRequest = { controller.dismissPreview() }
    ) {
        if (plan != null) {
            // 读取 ver 以确保微调后立即重组刷新
            val ignoredVersion = ver
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = plan.summary,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "分类级映射（${plan.categoryMappings.size} 组，点击可修改）",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary
                    )
                    plan.categoryMappings.forEach { item ->
                        val typeLabel = if (item.type == 1) "收入" else "支出"
                        val oldLabel = if (item.oldSubCategory.isNotEmpty()) {
                            "${item.oldCategory} · ${item.oldSubCategory}"
                        } else {
                            item.oldCategory.ifEmpty { "(空)" }
                        }
                        val newLabel = if (item.newSubCategory.isNotEmpty()) {
                            "${item.newCategory} · ${item.newSubCategory}"
                        } else {
                            item.newCategory
                        }
                        val bgColor = if (item.needsAttention) {
                            MiuixTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                        } else {
                            MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(bgColor)
                                .clickable { controller.openEditGroup(item) }
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "[$typeLabel] $oldLabel",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${item.txCount} 笔",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "→ $newLabel" + if (item.needsAttention) "（建议核对）" else "",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (item.needsAttention) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary
                            )
                        }
                    }

                    if (plan.merchantRefinements.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "模糊商户细化（${plan.merchantRefinements.size} 组，点右侧可切换启用/跳过）",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.primary
                        )
                        plan.merchantRefinements.forEach { ref ->
                            val newLabel = if (ref.newSubCategory.isNotEmpty()) {
                                "${ref.newCategory} · ${ref.newSubCategory}"
                            } else {
                                ref.newCategory
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        MiuixTheme.colorScheme.secondaryContainer.copy(
                                            alpha = if (ref.enabled) 0.55f else 0.25f
                                        )
                                    )
                                    .clickable { controller.openEditMerchant(ref) }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${ref.merchantText}（原：${ref.oldCategory}，${ref.txIds.size} 笔）",
                                        fontSize = 12.5.sp,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (ref.enabled) "→ $newLabel" else "已跳过（沿用分类级映射）",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (ref.enabled) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                                Text(
                                    text = if (ref.enabled) "跳过" else "启用",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { controller.toggleMerchantEnabled(ref) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { controller.dismissPreview() },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "确认覆盖并迁移",
                        onClick = { controller.confirmApplyMigration() },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary()
                    )
                }
            }
        }
    }

    // 4. 单条映射手动微调选择器弹窗
    val editGroup = controller.editingGroupItem
    val editMerchant = controller.editingMerchantItem
    val pickingType = editGroup?.type ?: editMerchant?.type ?: 0
    val initCat = editGroup?.newCategory ?: editMerchant?.newCategory ?: ""
    val initSub = editGroup?.newSubCategory ?: editMerchant?.newSubCategory ?: ""
    val showPicker = editGroup != null || editMerchant != null

    var pickedCat by remember(editGroup, editMerchant) { mutableStateOf(initCat) }
    var pickedSub by remember(editGroup, editMerchant) { mutableStateOf(initSub) }

    WindowDialog(
        show = showPicker,
        title = if (pickingType == 1) "选择目标收入分类" else "选择目标支出分类",
        onDismissRequest = { controller.dismissManualPick() }
    ) {
        if (showPicker) {
            val tree = if (pickingType == 1) {
                CategoryPresetDefinitions.getPresetIncomeTree()
            } else {
                CategoryPresetDefinitions.getPresetExpenseTree()
            }
            val subOptions = tree[pickedCat].orEmpty()

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "一级分类",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        tree.keys.forEach { cat ->
                            val selected = cat == pickedCat
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) MiuixTheme.colorScheme.primary
                                        else MiuixTheme.colorScheme.secondaryContainer
                                    )
                                    .clickable {
                                        pickedCat = cat
                                        if (pickedSub !in tree[cat].orEmpty()) {
                                            pickedSub = ""
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = cat,
                                    fontSize = 13.sp,
                                    color = if (selected) MiuixTheme.colorScheme.onPrimary
                                    else MiuixTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }

                    if (subOptions.isNotEmpty()) {
                        Text(
                            text = "二级分类（可选）",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val noneSelected = pickedSub.isEmpty()
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (noneSelected) MiuixTheme.colorScheme.primary
                                        else MiuixTheme.colorScheme.secondaryContainer
                                    )
                                    .clickable { pickedSub = "" }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "不设二级",
                                    fontSize = 12.5.sp,
                                    color = if (noneSelected) MiuixTheme.colorScheme.onPrimary
                                    else MiuixTheme.colorScheme.onSecondaryContainer
                                )
                            }
                            subOptions.forEach { sub ->
                                val selected = sub == pickedSub
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) MiuixTheme.colorScheme.primary
                                            else MiuixTheme.colorScheme.secondaryContainer
                                        )
                                        .clickable { pickedSub = sub }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = sub,
                                        fontSize = 12.5.sp,
                                        color = if (selected) MiuixTheme.colorScheme.onPrimary
                                        else MiuixTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { controller.dismissManualPick() },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "确定",
                        onClick = {
                            if (pickedCat.isNotEmpty()) {
                                controller.applyManualPick(pickedCat, pickedSub)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary()
                    )
                }
            }
        }
    }

    // 5. 关闭开关回滚确认弹窗
    val rollbackCount = controller.disableRollbackCount
    WindowDialog(
        show = rollbackCount != null,
        title = "关闭预设分类",
        onDismissRequest = { controller.dismissDisableDialog() }
    ) {
        if (rollbackCount != null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "检测到开启预设分类时迁移了 $rollbackCount 笔历史账单，请选择关闭方式：",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = "• 还原并回滚历史账单：恢复原有分类列表，并将未手动改动的已迁移账单还原为原分类（开启期间新记账单不受影响）。\n• 仅恢复分类列表：历史账单保持当前分类不变。",
                    fontSize = 12.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                TextButton(
                    text = "还原分类并回滚历史账单（推荐）",
                    onClick = { controller.performDisable(rollbackTransactions = true) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColorsPrimary()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { controller.dismissDisableDialog() },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "仅恢复分类列表",
                        onClick = { controller.performDisable(rollbackTransactions = false) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    // 6. 迁移完成引导向量重学弹窗
    val applyRes = controller.applyResultDialog
    WindowDialog(
        show = applyRes != null,
        title = "预设分类已启用",
        onDismissRequest = { controller.dismissApplyResult() }
    ) {
        if (applyRes != null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "已完成覆盖并重定向 ${applyRes.updatedTxCount} 笔历史账单" +
                            (if (applyRes.updatedRuleCount > 0) "、${applyRes.updatedRuleCount} 条周期规则" else "") +
                            (if (applyRes.updatedAiRuleCount > 0) "、${applyRes.updatedAiRuleCount} 条 AI 规则" else "") + "。",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = "旧的本地向量分类样本已自动清空。建议前往「向量模型学习」用新分类重新学习本机账单，离线自动记账会更精准。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "稍后再说",
                        onClick = { controller.dismissApplyResult() },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "去重新学习",
                        onClick = {
                            controller.dismissApplyResult()
                            context.startActivity(Intent(context, VectorLearningActivity::class.java))
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary()
                    )
                }
            }
        }
    }
}
