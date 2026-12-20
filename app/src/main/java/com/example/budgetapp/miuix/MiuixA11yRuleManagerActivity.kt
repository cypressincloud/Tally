package com.example.budgetapp.miuix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.budgetapp.a11y.A11yNodeSnapshot
import com.example.budgetapp.a11y.A11yRule
import com.example.budgetapp.a11y.A11yRuleEngine
import com.example.budgetapp.a11y.A11yRuleRepository
import com.example.budgetapp.a11y.A11ySnapshotStore
import com.example.budgetapp.a11y.CapturedNode
import com.example.budgetapp.a11y.FieldSelector
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.extra.WindowDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * 无障碍规则管理、规则集导入/导出、编辑器与沙盒试跑页（Miuix 风格）。
 */
class MiuixA11yRuleManagerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixViewStyler.applySystemBars(this)

        val initialSnapshotId = intent.getStringExtra(EXTRA_SNAPSHOT_ID)

        setContent {
            MiuixA11yRuleManagerRoot(
                initialSnapshotId = initialSnapshotId,
                onFinish = { finish() }
            )
        }
    }

    companion object {
        const val EXTRA_SNAPSHOT_ID = "extra_a11y_snapshot_id"

        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixA11yRuleManagerActivity::class.java))
        }

        @JvmStatic
        fun startFromSnapshot(context: Context, snapshotId: String) {
            val intent = Intent(context, MiuixA11yRuleManagerActivity::class.java).apply {
                putExtra(EXTRA_SNAPSHOT_ID, snapshotId)
            }
            context.startActivity(intent)
        }
    }
}

@Composable
private fun MiuixA11yRuleManagerRoot(
    initialSnapshotId: String?,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    var rules by remember { mutableStateOf(A11yRuleRepository.loadRules(context)) }
    var engineEnabled by remember { mutableStateOf(A11yRuleRepository.isRuleEngineEnabled(context)) }
    var legacyFallbackEnabled by remember { mutableStateOf(A11yRuleRepository.isLegacyFallbackEnabled(context)) }

    // 若从日志节点快照一键跳转进来，直接打开新建规则编辑器并预填包名/页面
    var editingRule by remember {
        val snap = A11ySnapshotStore.getById(context, initialSnapshotId)
        val initial = if (snap != null) {
            A11yRule(
                id = UUID.randomUUID().toString(),
                name = "${snap.appName.ifBlank { snap.packageName }} · 自定义规则",
                enabled = true,
                priority = 95,
                isBuiltIn = false,
                packageName = snap.packageName,
                activityContains = snap.activityName.substringAfterLast('.').let { shortCls ->
                    if (shortCls.equals("FrameLayout", true) ||
                        shortCls.equals("LinearLayout", true) ||
                        shortCls.equals("RelativeLayout", true) ||
                        shortCls.equals("ViewGroup", true) ||
                        shortCls.equals("Dialog", true)
                    ) "" else shortCls
                },
                mustContainTexts = emptyList(),
                amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]?\\s*([0-9]+\\.[0-9]{2})")
            )
        } else null
        mutableStateOf(initial)
    }
    var editorSnapshotId by remember { mutableStateOf(initialSnapshotId) }

    if (editingRule != null) {
        BackHandler {
            editingRule = null
            editorSnapshotId = null
        }
        MiuixA11yRuleEditorScreen(
            initialRule = editingRule!!,
            preferredSnapshotId = editorSnapshotId,
            onBack = {
                editingRule = null
                editorSnapshotId = null
            },
            onSave = { saved ->
                rules = A11yRuleRepository.upsertRule(context, saved)
                Toast.makeText(context, "已保存规则「${saved.name}」", Toast.LENGTH_SHORT).show()
                editingRule = null
                editorSnapshotId = null
            },
            onDelete = { ruleId ->
                rules = A11yRuleRepository.deleteRule(context, ruleId)
                Toast.makeText(context, "已删除规则", Toast.LENGTH_SHORT).show()
                editingRule = null
                editorSnapshotId = null
            }
        )
        return
    }

    // 导入/导出弹窗与 SAF 启动器
    var showExportDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showPasteImportDialog by remember { mutableStateOf(false) }
    var pasteJsonText by remember { mutableStateOf("") }
    var importMergeMode by remember { mutableStateOf(true) }
    var showResetConfirm by remember { mutableStateOf(false) }

    val exportFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val json = A11yRuleRepository.exportRuleSetJson(context)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(context, "规则集已导出为 JSON 文件", Toast.LENGTH_SHORT).show()
            } catch (e: Throwable) {
                Toast.makeText(context, "导出失败：${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                val res = A11yRuleRepository.importRuleSetJson(context, raw, merge = importMergeMode)
                if (res.success) {
                    rules = A11yRuleRepository.loadRules(context)
                }
                Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
            } catch (e: Throwable) {
                Toast.makeText(context, "读取文件失败：${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    val builtInBadgeBg = if (isDark) Color(0x2E4B91FF) else Color(0x1E3482FF)
    val customBadgeBg = if (isDark) Color(0x2E34D399) else Color(0x1E1EB57A)
    val customBadgeFg = if (isDark) Color(0xFF34D399) else Color(0xFF1EB57A)

    MiuixAdaptiveScaffold(
        title = "无障碍规则管理",
        onBack = onFinish,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Add,
                contentDescription = "新建规则",
                onClick = {
                    editorSnapshotId = null
                    editingRule = A11yRule(
                        id = UUID.randomUUID().toString(),
                        name = "",
                        enabled = true,
                        priority = 95,
                        isBuiltIn = false
                    )
                },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
    ) { contentPadding, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 14.dp,
                end = 14.dp,
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SmallTitle(text = "引擎配置")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "启用无障碍规则引擎",
                        summary = "按优先级匹配下方已启用的规则集，命中后自动提取金额/备注/资产/时间",
                        checked = engineEnabled,
                        onCheckedChange = {
                            engineEnabled = it
                            A11yRuleRepository.setRuleEngineEnabled(context, it)
                        }
                    )
                    SuperSwitch(
                        title = "保留内置兜底引擎",
                        summary = "当规则集未命中时，自动回退至原有的微信/支付宝内置解析逻辑",
                        checked = legacyFallbackEnabled,
                        onCheckedChange = {
                            legacyFallbackEnabled = it
                            A11yRuleRepository.setLegacyFallbackEnabled(context, it)
                        }
                    )
                }
            }

            item {
                SmallTitle(text = "规则集导入与导出")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperArrow(
                        title = "导出规则集",
                        summary = "支持导出 JSON 文件或复制到剪贴板分享",
                        onClick = { showExportDialog = true }
                    )
                    SuperArrow(
                        title = "导入规则集",
                        summary = "从 JSON 文件或剪贴板导入（支持合并或覆盖）",
                        onClick = { showImportDialog = true }
                    )
                    SuperArrow(
                        title = "恢复默认规则集",
                        summary = "重置为应用内置的微信、支付宝、云闪付、美团默认规则",
                        onClick = { showResetConfirm = true }
                    )
                }
            }

            item {
                SmallTitle(text = "规则列表（${rules.count { it.enabled }}/${rules.size} 已启用）")
            }

            items(rules, key = { it.id }) { rule ->
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                editorSnapshotId = null
                                editingRule = rule
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = rule.name.ifBlank { "未命名规则" },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (rule.isBuiltIn) "默认" else "自定义",
                                    fontSize = 10.sp,
                                    color = if (rule.isBuiltIn) MiuixTheme.colorScheme.primary else customBadgeFg,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (rule.isBuiltIn) builtInBadgeBg else customBadgeBg)
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "${rule.packageName.ifBlank { "未设包名" }} · 优先级 ${rule.priority}",
                                fontSize = 11.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val mustStr = if (rule.mustContainTexts.isNotEmpty()) {
                                "必含：${rule.mustContainTexts.joinToString("、")}"
                            } else {
                                "页面：${rule.activityContains.ifBlank { "任意页面" }}"
                            }
                            Text(
                                text = mustStr,
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        top.yukonga.miuix.kmp.basic.Switch(
                            checked = rule.enabled,
                            onCheckedChange = { checked ->
                                rules = A11yRuleRepository.upsertRule(context, rule.copy(enabled = checked))
                            }
                        )
                    }
                }
            }
        }
    }

    // 导出方式弹窗
    WindowDialog(
        show = showExportDialog,
        title = "导出规则集",
        summary = "共 ${rules.size} 条规则，选择导出方式：",
        onDismissRequest = { showExportDialog = false }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(
                text = "复制到剪贴板（JSON 文本）",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    showExportDialog = false
                    val json = A11yRuleRepository.exportRuleSetJson(context)
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("柏芸记账_无障碍规则集", json))
                    Toast.makeText(context, "已复制 ${rules.size} 条规则到剪贴板", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(
                text = "导出为本地 .json 文件",
                onClick = {
                    showExportDialog = false
                    val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.CHINA).format(Date())
                    exportFileLauncher.launch("柏芸记账_无障碍规则集_$ts.json")
                },
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(
                text = "取消",
                onClick = { showExportDialog = false },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    // 导入方式弹窗
    WindowDialog(
        show = showImportDialog,
        title = "导入规则集",
        summary = "可选择合并到现有规则或完全覆盖：",
        onDismissRequest = { showImportDialog = false }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MiuixSlidingTabRow(
                tabs = listOf("合并导入", "覆盖导入"),
                selectedTabIndex = if (importMergeMode) 0 else 1,
                onTabSelected = { importMergeMode = (it == 0) }
            )
            TextButton(
                text = "从剪贴板粘贴 JSON",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    showImportDialog = false
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    pasteJsonText = clip
                    showPasteImportDialog = true
                },
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(
                text = "选择本地 .json 文件",
                onClick = {
                    showImportDialog = false
                    importFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(
                text = "取消",
                onClick = { showImportDialog = false },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    // 剪贴板粘贴导入弹窗
    WindowDialog(
        show = showPasteImportDialog,
        title = if (importMergeMode) "合并导入规则集" else "覆盖导入规则集",
        onDismissRequest = { showPasteImportDialog = false }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextField(
                value = pasteJsonText,
                onValueChange = { pasteJsonText = it },
                label = "粘贴规则集 JSON",
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showPasteImportDialog = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "确认导入",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val res = A11yRuleRepository.importRuleSetJson(context, pasteJsonText, merge = importMergeMode)
                        if (res.success) {
                            rules = A11yRuleRepository.loadRules(context)
                            showPasteImportDialog = false
                        }
                        Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // 恢复默认确认弹窗
    WindowDialog(
        show = showResetConfirm,
        title = "恢复默认规则集",
        summary = "将重置为内置默认规则集，当前自定义规则会被替换（建议先导出备份）。",
        onDismissRequest = { showResetConfirm = false }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(
                text = "取消",
                onClick = { showResetConfirm = false },
                modifier = Modifier.weight(1f)
            )
            TextButton(
                text = "确认恢复",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    showResetConfirm = false
                    rules = A11yRuleRepository.resetToDefaults(context)
                    Toast.makeText(context, "已恢复默认规则集", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun MiuixA11yRuleEditorScreen(
    initialRule: A11yRule,
    preferredSnapshotId: String?,
    onBack: () -> Unit,
    onSave: (A11yRule) -> Unit,
    onDelete: (String) -> Unit
) {
    val context = LocalContext.current
    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    val isCustomBg = ThemeConfig.isMiuixCustomBgActive(context)
    val snapshots = remember { A11ySnapshotStore.loadSnapshots(context) }

    var name by remember { mutableStateOf(initialRule.name) }
    var packageName by remember { mutableStateOf(initialRule.packageName) }
    var activityContains by remember { mutableStateOf(initialRule.activityContains) }
    var mustContainText by remember { mutableStateOf(initialRule.mustContainTexts.joinToString(", ")) }
    var mustNotContainText by remember { mutableStateOf(initialRule.mustNotContainTexts.joinToString(", ")) }
    var txTypeMode by remember { mutableIntStateOf(initialRule.txTypeMode) }
    var triggerMode by remember { mutableIntStateOf(initialRule.triggerMode) }
    var fixedCategory by remember { mutableStateOf(initialRule.fixedCategory) }
    var priorityText by remember { mutableStateOf(initialRule.priority.toString()) }
    var cooldownText by remember { mutableStateOf(initialRule.cooldownSeconds.toString()) }

    var amountSel by remember { mutableStateOf(initialRule.amountSelector) }
    var remarkSel by remember { mutableStateOf(initialRule.remarkSelector) }
    var assetSel by remember { mutableStateOf(initialRule.assetSelector) }
    var timeSel by remember { mutableStateOf(initialRule.timeSelector) }

    // 沙盒试跑选中的快照
    var selectedSnapIdx by remember {
        val idx = snapshots.indexOfFirst { it.id == preferredSnapshotId }
            .takeIf { it >= 0 }
            ?: snapshots.indexOfFirst { it.packageName == initialRule.packageName }.takeIf { it >= 0 }
            ?: 0
        mutableIntStateOf(idx)
    }
    var sandboxResult by remember { mutableStateOf<A11yRuleEngine.TestResult?>(null) }
    var showAppPicker by remember { mutableStateOf(false) }
    var nodePickerTarget by remember { mutableStateOf<String?>(null) } // "amount" / "remark" / "asset" / "time"
    var showDeleteConfirm by remember { mutableStateOf(false) }

    fun buildCurrentRule(): A11yRule {
        val mustList = mustContainText.split(",", "，", "\n").map { it.trim() }.filter { it.isNotEmpty() }
        val notList = mustNotContainText.split(",", "，", "\n").map { it.trim() }.filter { it.isNotEmpty() }
        return initialRule.copy(
            name = name.trim().ifBlank { "${packageName.trim()} 规则" },
            isBuiltIn = false,
            packageName = packageName.trim(),
            activityContains = activityContains.trim(),
            mustContainTexts = mustList,
            mustNotContainTexts = notList,
            txTypeMode = txTypeMode,
            amountSelector = amountSel,
            remarkSelector = remarkSel,
            assetSelector = assetSel,
            timeSelector = timeSel,
            fixedCategory = fixedCategory.trim(),
            triggerMode = triggerMode,
            priority = priorityText.toIntOrNull()?.coerceIn(1, 999) ?: 50,
            cooldownSeconds = cooldownText.toIntOrNull()?.coerceIn(1, 60) ?: 5
        )
    }

    val activeSnapshot: A11yNodeSnapshot? = snapshots.getOrNull(selectedSnapIdx)
    val okGreen = if (isDark) Color(0xFF34D399) else Color(0xFF1EB57A)
    val errRed = if (isDark) Color(0xFFF87171) else Color(0xFFE95353)

    MiuixAdaptiveScaffold(
        title = if (initialRule.name.isBlank()) "新建无障碍规则" else "编辑规则",
        onBack = onBack
    ) { contentPadding, listState ->
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 92.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    SmallTitle(text = "应用与触发页面")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextField(
                                value = name,
                                onValueChange = { name = it },
                                label = "规则名称",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TextField(
                                    value = packageName,
                                    onValueChange = { packageName = it },
                                    label = "应用包名（必填）",
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    text = "选应用",
                                    onClick = { showAppPicker = true }
                                )
                            }
                            TextField(
                                value = activityContains,
                                onValueChange = { activityContains = it },
                                label = "页面类名包含（可选）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextField(
                                value = mustContainText,
                                onValueChange = { mustContainText = it },
                                label = "必含文本（逗号分隔）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextField(
                                value = mustNotContainText,
                                onValueChange = { mustNotContainText = it },
                                label = "排除文本（可选）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                item {
                    SmallTitle(text = "记账行为")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperDropdown(
                            title = "交易类型",
                            items = listOf("支出", "收入", "自动判断"),
                            selectedIndex = txTypeMode.coerceIn(0, 2),
                            onSelectedIndexChange = { txTypeMode = it }
                        )
                        SuperDropdown(
                            title = "触发方式",
                            items = listOf("跟随全局", "强制弹窗确认", "强制静默入库"),
                            selectedIndex = triggerMode.coerceIn(0, 2),
                            onSelectedIndexChange = { triggerMode = it }
                        )
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextField(
                                value = fixedCategory,
                                onValueChange = { fixedCategory = it },
                                label = "固定一级分类（可选）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TextField(
                                    value = priorityText,
                                    onValueChange = { priorityText = it.filter { c -> c.isDigit() } },
                                    label = "优先级",
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                TextField(
                                    value = cooldownText,
                                    onValueChange = { cooldownText = it.filter { c -> c.isDigit() } },
                                    label = "冷却(秒)",
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                item {
                    SmallTitle(text = "节点提取配置（除金额外均可选）")
                    FieldSelectorEditorCard(
                        fieldLabel = "金额（必填）",
                        selector = amountSel,
                        onChange = { amountSel = it },
                        canPickFromSnapshot = activeSnapshot != null,
                        onPickNode = { nodePickerTarget = "amount" }
                    )
                }

                item {
                    FieldSelectorEditorCard(
                        fieldLabel = "备注 / 商户（可选）",
                        selector = remarkSel,
                        onChange = { remarkSel = it },
                        canPickFromSnapshot = activeSnapshot != null,
                        onPickNode = { nodePickerTarget = "remark" }
                    )
                }

                item {
                    FieldSelectorEditorCard(
                        fieldLabel = "资产 / 支付方式（可选）",
                        selector = assetSel,
                        onChange = { assetSel = it },
                        canPickFromSnapshot = activeSnapshot != null,
                        onPickNode = { nodePickerTarget = "asset" }
                    )
                }

                item {
                    FieldSelectorEditorCard(
                        fieldLabel = "交易时间（可选）",
                        selector = timeSel,
                        onChange = { timeSel = it },
                        canPickFromSnapshot = activeSnapshot != null,
                        onPickNode = { nodePickerTarget = "time" }
                    )
                }

                // 沙盒试跑区
                item {
                    SmallTitle(text = "沙盒试跑（使用日志中的节点快照）")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (snapshots.isEmpty()) {
                                Text(
                                    text = "暂无节点快照：请先到「设置 → 日志」开启「无障碍文本抓取」，切到目标 App 页面后再回来试跑。",
                                    fontSize = 12.5.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            } else {
                                val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.CHINA) }
                                val snapLabels = remember(snapshots) {
                                    snapshots.map { s ->
                                        "${s.appName.ifBlank { s.packageName }} (${fmt.format(Date(s.timestamp))}) · ${s.nodes.size}节点"
                                    }
                                }
                                SuperDropdown(
                                    title = "测试快照",
                                    items = snapLabels,
                                    selectedIndex = selectedSnapIdx.coerceIn(0, snapshots.lastIndex),
                                    onSelectedIndexChange = {
                                        selectedSnapIdx = it
                                        sandboxResult = null
                                    }
                                )
                                TextButton(
                                    text = "立即试跑当前规则",
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    onClick = {
                                        val snap = snapshots.getOrNull(selectedSnapIdx)
                                        if (snap != null) {
                                            sandboxResult = A11yRuleEngine.testSingleRule(snap, buildCurrentRule())
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )

                                val testRes = sandboxResult
                                if (testRes != null) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (testRes.matched) okGreen.copy(alpha = 0.14f)
                                                else errRed.copy(alpha = 0.14f)
                                            )
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = if (testRes.matched) "✓ 命中成功" else "✗ 未命中：${testRes.reason}",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (testRes.matched) okGreen else errRed
                                        )
                                        val r = testRes.result
                                        if (r != null) {
                                            Text(
                                                text = "类型：${if (r.txType == 1) "收入" else "支出"}   金额：${String.format(Locale.CHINA, "%.2f", r.amount)}",
                                                fontSize = 12.5.sp,
                                                color = MiuixTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "备注：${r.remark.ifBlank { "（未提取）" }}",
                                                fontSize = 12.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            )
                                            Text(
                                                text = "资产：${r.assetText.ifBlank { "（未提取）" }}   时间：${r.timeRaw.ifBlank { "当前时间" }}",
                                                fontSize = 12.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (initialRule.name.isNotBlank()) {
                    item {
                        TextButton(
                            text = "删除此规则",
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // 底部保存按钮（全项目统一毛玻璃/渐隐悬浮底栏）
            MiuixFloatingBottomPrimaryButton(
                text = "保存规则",
                onClick = {
                    val built = buildCurrentRule()
                    if (built.packageName.isBlank()) {
                        Toast.makeText(context, "请填写应用包名", Toast.LENGTH_SHORT).show()
                    } else if (!built.amountSelector.isConfigured()) {
                        Toast.makeText(context, "请配置金额节点的定位方式", Toast.LENGTH_SHORT).show()
                    } else {
                        onSave(built)
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }

    // 从已安装应用选择包名弹窗
    if (showAppPicker) {
        val installedApps = remember {
            try {
                val pm = context.packageManager
                pm.getInstalledApplications(0)
                    .filter { it.packageName != context.packageName && pm.getLaunchIntentForPackage(it.packageName) != null }
                    .map { pm.getApplicationLabel(it).toString() to it.packageName }
                    .sortedBy { it.first }
            } catch (_: Throwable) {
                emptyList()
            }
        }
        var appSearch by remember { mutableStateOf("") }
        val filtered = remember(installedApps, appSearch) {
            val kw = appSearch.trim()
            if (kw.isEmpty()) installedApps else installedApps.filter {
                it.first.contains(kw, ignoreCase = true) || it.second.contains(kw, ignoreCase = true)
            }
        }
        WindowDialog(
            show = true,
            title = "选择目标应用",
            onDismissRequest = { showAppPicker = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = appSearch,
                    onValueChange = { appSearch = it },
                    label = "搜索应用名或包名",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(filtered, key = { it.second }) { (label, pkg) ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    packageName = pkg
                                    if (name.isBlank()) name = "$label · 自动记账"
                                    showAppPicker = false
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(text = label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                            Text(text = pkg, fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                }
                TextButton(text = "取消", onClick = { showAppPicker = false }, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    // 从快照点选节点弹窗
    val targetField = nodePickerTarget
    if (targetField != null && activeSnapshot != null) {
        WindowDialog(
            show = true,
            title = "从快照点选节点",
            summary = "点击节点自动填入当前定位方式",
            onDismissRequest = { nodePickerTarget = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(activeSnapshot.nodes, key = { it.index }) { node ->
                        NodePickItem(node = node) {
                            val currentSel = when (targetField) {
                                "amount" -> amountSel
                                "remark" -> remarkSel
                                "asset" -> assetSel
                                "time" -> timeSel
                                else -> FieldSelector()
                            }
                            val picked = when (currentSel.mode) {
                                FieldSelector.MODE_ANCHOR_NEXT -> currentSel.copy(
                                    value = node.displayText.trim()
                                )
                                FieldSelector.MODE_INDEX -> currentSel.copy(
                                    value = node.index.toString()
                                )
                                FieldSelector.MODE_REGEX -> currentSel.copy(
                                    value = node.displayText.trim()
                                )
                                FieldSelector.MODE_VIEW_ID -> {
                                    if (node.viewId.isNotBlank()) {
                                        currentSel.copy(value = node.viewId)
                                    } else {
                                        Toast.makeText(context, "该节点无 ViewId，请换节点或改用其他方式", Toast.LENGTH_SHORT).show()
                                        null
                                    }
                                }
                                else -> {
                                    if (node.viewId.isNotBlank()) {
                                        FieldSelector(FieldSelector.MODE_VIEW_ID, node.viewId)
                                    } else {
                                        FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, node.displayText.trim(), 1)
                                    }
                                }
                            }
                            if (picked != null) {
                                when (targetField) {
                                    "amount" -> amountSel = picked
                                    "remark" -> remarkSel = picked
                                    "asset" -> assetSel = picked
                                    "time" -> timeSel = picked
                                }
                            }
                            nodePickerTarget = null
                        }
                    }
                }
                TextButton(text = "取消", onClick = { nodePickerTarget = null }, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    WindowDialog(
        show = showDeleteConfirm,
        title = "删除规则",
        summary = "确认删除规则「${name.ifBlank { initialRule.name }}」？",
        onDismissRequest = { showDeleteConfirm = false }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(text = "取消", onClick = { showDeleteConfirm = false }, modifier = Modifier.weight(1f))
            TextButton(
                text = "确认删除",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    showDeleteConfirm = false
                    onDelete(initialRule.id)
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun FieldSelectorEditorCard(
    fieldLabel: String,
    selector: FieldSelector,
    onChange: (FieldSelector) -> Unit,
    canPickFromSnapshot: Boolean,
    onPickNode: () -> Unit
) {
    val modeIdx = FieldSelector.ALL_MODES.indexOf(selector.mode).coerceAtLeast(0)
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SuperDropdown(
                title = fieldLabel,
                items = FieldSelector.ALL_MODE_LABELS,
                selectedIndex = modeIdx,
                onSelectedIndexChange = { idx ->
                    onChange(selector.copy(mode = FieldSelector.ALL_MODES[idx]))
                }
            )
            if (selector.mode == FieldSelector.MODE_SMART_AMOUNT || selector.mode == FieldSelector.MODE_SMART_TIME) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp), thickness = 0.5.dp)
                Text(
                    text = if (selector.mode == FieldSelector.MODE_SMART_AMOUNT) {
                        "自动按字号大小、货币符号与语义提取主金额，自动排除满减/年份/订单号，无需手填节点。"
                    } else {
                        "自动扫描页面标准日期时间格式（如 2026-12-18 10:05），无需手填节点。"
                    },
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            } else if (selector.mode != FieldSelector.MODE_NONE) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp), thickness = 0.5.dp)
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val valueHint = when (selector.mode) {
                        FieldSelector.MODE_VIEW_ID -> "节点 ID（如 id/xxx）"
                        FieldSelector.MODE_ANCHOR_NEXT -> "锚点文本（| 分隔别名）"
                        FieldSelector.MODE_REGEX -> "正则（第1组为结果）"
                        FieldSelector.MODE_INDEX -> "节点序号（如 4）"
                        else -> ""
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextField(
                            value = selector.value,
                            onValueChange = { onChange(selector.copy(value = it)) },
                            label = valueHint,
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        if (canPickFromSnapshot) {
                            TextButton(text = "点选", onClick = onPickNode)
                        }
                    }
                    if (selector.mode == FieldSelector.MODE_ANCHOR_NEXT) {
                        var offsetText by remember(selector.mode, selector.value) {
                            mutableStateOf(selector.offset.toString())
                        }
                        TextField(
                            value = offsetText,
                            onValueChange = { txt ->
                                val filtered = txt.filterIndexed { idx, c ->
                                    c.isDigit() || (idx == 0 && c == '-')
                                }
                                offsetText = filtered
                                val parsed = filtered.toIntOrNull()
                                if (parsed != null && parsed != 0) {
                                    onChange(selector.copy(offset = parsed.coerceIn(-5, 15)))
                                }
                            },
                            label = "偏移量（1后 / -1前，-5~15）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    TextField(
                        value = selector.extractRegex,
                        onValueChange = { onChange(selector.copy(extractRegex = it)) },
                        label = "清洗正则（可选）",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun NodePickItem(node: CapturedNode, onClick: () -> Unit) {
    val shortId = node.viewId.substringAfter(":id/", node.viewId)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Text(
            text = "#${node.index}  ${node.displayText.ifBlank { "(无文本)" }}",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (shortId.isNotBlank() || node.className.isNotBlank()) {
            Text(
                text = listOfNotNull(
                    shortId.takeIf { it.isNotBlank() }?.let { "id: $it" },
                    node.className.takeIf { it.isNotBlank() }
                ).joinToString(" · "),
                fontSize = 10.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
