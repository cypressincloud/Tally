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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalView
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
import com.example.budgetapp.util.HapticUtils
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
import top.yukonga.miuix.kmp.icon.extended.Help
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

private sealed interface A11yRuleRoute {
    data object List : A11yRuleRoute
    data object Tutorial : A11yRuleRoute
    data class Editor(val rule: A11yRule, val preferredSnapshotId: String?) : A11yRuleRoute
}

@Composable
private fun MiuixA11yRuleManagerRoot(
    initialSnapshotId: String?,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    var rules by remember { mutableStateOf(A11yRuleRepository.loadRules(context)) }
    var engineEnabled by remember { mutableStateOf(A11yRuleRepository.isRuleEngineEnabled(context)) }
    var legacyFallbackEnabled by remember { mutableStateOf(A11yRuleRepository.isLegacyFallbackEnabled(context)) }

    val navState = rememberMiuixNavStackState<A11yRuleRoute>(A11yRuleRoute.List)

    // 若从日志节点快照一键跳转进来，自动压入新建规则编辑器并预填包名/页面
    LaunchedEffect(initialSnapshotId) {
        val snap = A11ySnapshotStore.getById(context, initialSnapshotId) ?: return@LaunchedEffect
        val initialRule = A11yRule(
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
        navState.push(A11yRuleRoute.Editor(initialRule, initialSnapshotId))
    }

    MiuixNavStackHost(state = navState) { route ->
        when (route) {
            A11yRuleRoute.List -> {
                MiuixA11yRuleListScreen(
                    rules = rules,
                    engineEnabled = engineEnabled,
                    legacyFallbackEnabled = legacyFallbackEnabled,
                    onEngineEnabledChange = {
                        engineEnabled = it
                        A11yRuleRepository.setRuleEngineEnabled(context, it)
                    },
                    onLegacyFallbackEnabledChange = {
                        legacyFallbackEnabled = it
                        A11yRuleRepository.setLegacyFallbackEnabled(context, it)
                    },
                    onRulesUpdated = { rules = it },
                    onOpenTutorial = {
                        navState.push(A11yRuleRoute.Tutorial)
                    },
                    onCreateRule = {
                        navState.push(
                            A11yRuleRoute.Editor(
                                rule = A11yRule(
                                    id = UUID.randomUUID().toString(),
                                    name = "",
                                    enabled = true,
                                    priority = 95,
                                    isBuiltIn = false
                                ),
                                preferredSnapshotId = null
                            )
                        )
                    },
                    onEditRule = { rule ->
                        HapticUtils.tap(hostView)
                        navState.push(A11yRuleRoute.Editor(rule = rule, preferredSnapshotId = null))
                    },
                    onFinish = onFinish
                )
            }
            A11yRuleRoute.Tutorial -> {
                A11yRuleTutorialScreen(onBack = { navState.pop() })
            }
            is A11yRuleRoute.Editor -> {
                MiuixA11yRuleEditorScreen(
                    initialRule = route.rule,
                    preferredSnapshotId = route.preferredSnapshotId,
                    onBack = { navState.pop() },
                    onSave = { saved ->
                        rules = A11yRuleRepository.upsertRule(context, saved)
                        Toast.makeText(context, "已保存规则「${saved.name}」", Toast.LENGTH_SHORT).show()
                        navState.pop()
                    },
                    onDelete = { ruleId ->
                        rules = A11yRuleRepository.deleteRule(context, ruleId)
                        Toast.makeText(context, "已删除规则", Toast.LENGTH_SHORT).show()
                        navState.pop()
                    }
                )
            }
        }
    }
}

@Composable
private fun MiuixA11yRuleListScreen(
    rules: List<A11yRule>,
    engineEnabled: Boolean,
    legacyFallbackEnabled: Boolean,
    onEngineEnabledChange: (Boolean) -> Unit,
    onLegacyFallbackEnabledChange: (Boolean) -> Unit,
    onRulesUpdated: (List<A11yRule>) -> Unit,
    onOpenTutorial: () -> Unit,
    onCreateRule: () -> Unit,
    onEditRule: (A11yRule) -> Unit,
    onFinish: () -> Unit
) {
    val context = LocalContext.current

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
                    onRulesUpdated(A11yRuleRepository.loadRules(context))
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
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 14.dp)
            ) {
                MiuixTopBarCircleButton(
                    imageVector = MiuixIcons.Regular.Help,
                    contentDescription = "规则编写教程",
                    onClick = onOpenTutorial
                )
                MiuixTopBarCircleButton(
                    imageVector = MiuixIcons.Regular.Add,
                    contentDescription = "新建规则",
                    onClick = onCreateRule
                )
            }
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
                        onCheckedChange = onEngineEnabledChange
                    )
                    SuperSwitch(
                        title = "保留内置兜底引擎",
                        summary = "当规则集未命中时，自动回退至原有的微信/支付宝内置解析逻辑",
                        checked = legacyFallbackEnabled,
                        onCheckedChange = onLegacyFallbackEnabledChange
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
                                onEditRule(rule)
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
                                onRulesUpdated(A11yRuleRepository.upsertRule(context, rule.copy(enabled = checked)))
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
                            onRulesUpdated(A11yRuleRepository.loadRules(context))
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
                    onRulesUpdated(A11yRuleRepository.resetToDefaults(context))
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
    var targetAssetSel by remember { mutableStateOf(initialRule.targetAssetSelector) }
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
            targetAssetSelector = targetAssetSel,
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
                            items = listOf("支出", "收入", "自动判断", "转账"),
                            selectedIndex = txTypeMode.coerceIn(0, 3),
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
                    val isTransferRelated = (txTypeMode == A11yRule.TX_TYPE_TRANSFER || txTypeMode == A11yRule.TX_TYPE_AUTO)
                    FieldSelectorEditorCard(
                        fieldLabel = if (isTransferRelated) "转出账户 / 支付方式（可选）" else "资产 / 支付方式（可选）",
                        selector = assetSel,
                        onChange = { assetSel = it },
                        canPickFromSnapshot = activeSnapshot != null,
                        onPickNode = { nodePickerTarget = "asset" }
                    )
                }

                if (txTypeMode == A11yRule.TX_TYPE_TRANSFER || txTypeMode == A11yRule.TX_TYPE_AUTO) {
                    item {
                        FieldSelectorEditorCard(
                            fieldLabel = "转入账户（转账可选）",
                            selector = targetAssetSel,
                            onChange = { targetAssetSel = it },
                            canPickFromSnapshot = activeSnapshot != null,
                            onPickNode = { nodePickerTarget = "targetAsset" }
                        )
                    }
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
                                            val typeLabel = when (r.txType) {
                                                1 -> "收入"
                                                2 -> "转账"
                                                else -> "支出"
                                            }
                                            Text(
                                                text = "类型：$typeLabel   金额：${String.format(Locale.CHINA, "%.2f", r.amount)}",
                                                fontSize = 12.5.sp,
                                                color = MiuixTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "备注：${r.remark.ifBlank { "（未提取）" }}",
                                                fontSize = 12.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            )
                                            val assetLine = if (r.txType == 2 || r.targetAssetText.isNotBlank()) {
                                                "转出：${r.assetText.ifBlank { "（未提取）" }}  →  转入：${r.targetAssetText.ifBlank { "（未提取）" }}"
                                            } else {
                                                "资产：${r.assetText.ifBlank { "（未提取）" }}   时间：${r.timeRaw.ifBlank { "当前时间" }}"
                                            }
                                            Text(
                                                text = assetLine,
                                                fontSize = 12.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            )
                                            if (r.txType == 2 || r.targetAssetText.isNotBlank()) {
                                                Text(
                                                    text = "时间：${r.timeRaw.ifBlank { "当前时间" }}",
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
                                "targetAsset" -> targetAssetSel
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
                                    "targetAsset" -> targetAssetSel = picked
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

@Composable
private fun A11yRuleTutorialScreen(onBack: () -> Unit) {
    MiuixAdaptiveScaffold(
        title = "无障碍规则编写教程",
        onBack = onBack
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                A11yTutorialMarkdownCard(
                    title = "快速上手",
                    markdown = """
                        无障碍规则引擎可帮你为任意支付或消费 App 定制自动记账规则，全程**本地离线运行**，只需 4 步即可完成配置：

                        1. 进入 **「设置 → 日志」**，开启 **「无障碍文本抓取」**（请确保系统无障碍权限已开启）。
                        2. 切到目标 App 的 **支付成功页 / 账单详情页** 停留 1~2 秒，系统会自动留存页面节点快照。
                        3. 回到 **「无障碍规则管理」** 点击右上角 **`+`**，选择刚抓到的快照，点击 **「从快照点选」** 自动填入包名与字段。
                        4. 点击 **「用当前快照试跑」**，确认金额、备注、资产与时间无误后保存。

                        > **小贴士**：调试完成后建议关闭「日志 → 无障碍文本抓取」，既省电又保持日志清爽。
                    """.trimIndent()
                )
            }

            item {
                A11yTutorialMarkdownCard(
                    title = "触发条件与匹配判定",
                    markdown = """
                        ### 一、前置命中条件（须全部满足）
                        - **应用包名（必填）**：精确匹配目标 App（如微信 `com.tencent.mm`、支付宝 `com.eg.android.AlipayGphone`）。
                        - **页面类名包含（可选）**：匹配当前页面类名片段（忽略大小写），可将规则精准锁定到「账单详情 / 支付结果」页，避免首页误触。
                        - **必含文本（逗号分隔）**：页面必须**同时包含**列出的全部关键词（`AND` 关系，如 `支付成功,付款方式`），缺一不可。
                        - **排除文本（逗号分隔）**：页面只要命中其中**任意一项**（`NOT` 关系，如 `待支付,支付失败,已取消`），立即跳过不触发。

                        ### 二、优先级与防重复冷却
                        - **优先级与精细度**：多条规则同时命中时，先按 **优先级** 从高到低匹配；优先级相同时，条件越精细（配置了页面类名、必含文本更多、使用锚点/ID 提取）的规则优先命中。
                        - **冷却时间（秒）**：同一规则在冷却窗口内对**相同金额**只触发一次，防止界面刷新导致连续弹窗。
                    """.trimIndent()
                )
            }

            item {
                A11yTutorialMarkdownCard(
                    title = "交易类型与触发方式",
                    markdown = """
                        ### 一、交易类型判定
                        - **支出 / 收入 / 转账**：固定按所选方向入账。选择 **转账** 时，资产字段作为「转出账户」，并可额外配置 **转入账户（转账可选）** 字段，自动实现双向资产同步（不计入收支统计）。
                        - **自动判断**：提取的原始金额以 `+` 开头或命中收入关键词（默认 `收款 / 退款 / 已存入 / 转入 / 收到`）判为 **收入**；页面命中转账关键词（默认 `提现 / 充值 / 还款 / 转入余额宝 / 转出到 / 转入零钱通 / 零钱通转出`）判为 **转账**；否则判为 **支出**。

                        ### 二、触发方式说明
                        - **`跟随全局`**：遵循「记账助手设置」中的静默开关（关则弹窗确认，开则后台静默入库）。
                        - **`强制弹窗确认`**：忽略全局静默设置，命中该规则时**始终弹出确认悬浮窗**，适合需人工核对分类或资产的页面。
                        - **`强制静默入库`**：忽略全局弹窗设置，命中后**直接后台入账**（仍受实时防重复记账保护），适合高频固定场景。
                    """.trimIndent()
                )
            }

            item {
                A11yTutorialMarkdownCard(
                    title = "六大字段提取方式详解",
                    markdown = """
                        ### 1. `锚点定位`（推荐，最抗改版）
                        先锁定页面固定标签词（锚点），再读取它旁边的值。支持用 **`|`** 写多个别名（如 `付款方式|支付方式|付款卡`），按 **精确 > 前缀 > 包含** 优先匹配。
                        - **当 `偏移量 = 1` 时自动执行三层取值**：
                          1. **同节点后置取值**：如 `实付：18.50` 直接截出 `18.50`；
                          2. **同行右侧坐标匹配**：按视觉纵坐标抓取同一行右侧节点，免疫布局树乱序；
                          3. **顺序偏移兜底**：向后数第 `N` 个非空文本节点。
                        - **负偏移（`-1 ~ -5`）**：支持向上回溯，例如在「付款成功」锚点设 `-1` 抓取上方大字金额。

                        ### 2. `智能主金额`（金额最省心）
                        无需填锚点或正则，引擎自动扫描全页综合打分：带货币符号（`¥ / ￥ / ${'$'}`）、两位小数、`+/-` 符号与**大字号高节点**优先，并自动屏蔽 `满减 / 优惠 / 折扣 / 积分 / 余额 / 可用额度 / 年份 / 时间` 等干扰数字。

                        ### 3. `智能交易时间`（时间最省心）
                        自动识别常见日期时间格式（`yyyy-MM-dd HH:mm:ss`、`yyyy/MM/dd HH:mm`、`yyyy年M月d日 HH:mm`、`MM-dd HH:mm` 等）；未识别时自动取当前时间。

                        ### 4. `节点 ID`（高精度）
                        按控件 `viewIdResourceName` 精确提取（支持完整 ID 或 `:id/xxx` 简写）。若目标节点无 ViewId 或 App 升级混淆了 ID，建议改用 `锚点定位`。

                        ### 5. `全文正则`（复杂文案专用）
                        在全页文本上执行 Java 正则；包含捕获组 `(...)` 时取第 1 组内容，否则取完整匹配。例如：`实付[¥￥]?\s*([0-9]+(?:\.[0-9]{1,2})?)`。

                        ### 6. `节点序号`（极简兜底）
                        直接按快照列表第 `N` 个节点取值，若页面多出横幅容易错位，仅建议用于结构极简的弹窗。
                    """.trimIndent()
                )
            }

            item {
                A11yTutorialMarkdownCard(
                    title = "二次清洗、分类与避坑建议",
                    markdown = """
                        - **二次清洗正则（可选）**：对提取结果再提纯（有 `(...)` 时取第 1 组），如把 `向 瑞幸咖啡(万达店) 付款` 清洗为 `瑞幸咖啡`；留空保留原文。
                        - **固定一级分类（可选）**：填写后直接归入指定分类；留空则由本地离线向量模型（`bge-small-zh`）与关键字规则自动预测。
                        - **推荐组合**：金额用 **`智能主金额`** 或 **`锚点定位`**，备注与资产用 **`锚点定位`（`|` 多别名）**，时间用 **`智能交易时间`**，跨版本最稳定。
                        - **导出分享**：调通的规则可通过列表顶部 **导出 / 导入规则集（JSON）** 备份或分享，内置默认规则随时可一键恢复。
                    """.trimIndent()
                )
            }
        }
    }
}

@Composable
private fun A11yTutorialMarkdownCard(
    title: String,
    markdown: String
) {
    val parsed = parseMarkdownAnnotatedString(
        markdown = markdown,
        accentColor = MiuixTheme.colorScheme.primary,
        mutedColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        codeBgColor = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        SmallTitle(text = title)
        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = parsed,
                fontSize = 14.sp,
                lineHeight = 22.sp,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
            )
        }
    }
}
