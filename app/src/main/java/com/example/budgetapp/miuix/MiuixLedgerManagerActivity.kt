package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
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
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.LedgerDao
import com.example.budgetapp.database.LedgerEntity
import com.example.budgetapp.util.CurrencyUtils
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.DecimalFormat

/**
 * 多账本管理页（Miuix 风格，供 Miuix 主题与传统主题统一复用）
 */
class MiuixLedgerManagerActivity : ComponentActivity() {

    private lateinit var viewModel: FinanceViewModel
    private var incomingJoinLink by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixViewStyler.applySystemBars(this)

        viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        handleIncomingIntent(intent)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    finish()
                    CardSourceBounds.disableActivityTransition(this, isOpen = false)
                }
            ) { controller ->
                MiuixLedgerManagerScreen(
                    viewModel = viewModel,
                    initialJoinLink = incomingJoinLink,
                    onConsumeJoinLink = { incomingJoinLink = "" },
                    onBack = { controller.dismiss() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val dataStr = intent?.dataString?.trim().orEmpty()
        if (dataStr.startsWith("budgetapp://join", ignoreCase = true)) {
            incomingJoinLink = dataStr
        }
    }

    companion object {
        private fun findActivity(context: Context?): android.app.Activity? {
            var cur = context
            while (cur is android.content.ContextWrapper) {
                if (cur is android.app.Activity) return cur
                cur = cur.baseContext
            }
            return cur as? android.app.Activity
        }

        @JvmStatic
        fun start(context: Context) {
            startFromBounds(context, null)
        }

        @JvmStatic
        fun startFromBounds(context: Context, bounds: CardSourceBounds?) {
            val intent = Intent(context, MiuixLedgerManagerActivity::class.java).apply {
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            findActivity(context)?.let { act ->
                CardSourceBounds.disableActivityTransition(act, isOpen = true)
            }
        }
    }
}

private val amountFormatter = DecimalFormat("#,##0.##")

private fun formatSummaryLine(currency: String, expense: Double, income: Double, count: Int): String {
    val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
    return if (count <= 0) {
        "暂无账单 · 共 0 笔"
    } else if (expense > 0.0 || income <= 0.0) {
        if (isMasked) "累计支出 **** · 共 $count 笔"
        else "累计支出 $currency${amountFormatter.format(expense)} · 共 $count 笔"
    } else {
        if (isMasked) "累计收入 **** · 共 $count 笔"
        else "累计收入 $currency${amountFormatter.format(income)} · 共 $count 笔"
    }
}

@Composable
private fun MiuixLedgerManagerScreen(
    viewModel: FinanceViewModel,
    initialJoinLink: String = "",
    onConsumeJoinLink: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val colorMode = remember { ThemeConfig.getMiuixColorMode(context) }
    val currency = remember {
        val prefs = context.getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
        if (prefs.getBoolean("enable_currency", false)) {
            prefs.getString("default_currency_symbol", "¥") ?: "¥"
        } else {
            ""
        }
    }

    val ledgers by viewModel.allLedgers.observeAsState(emptyList())
    val summaries by viewModel.ledgerSummaries.observeAsState(emptyList())
    val aaSummaries by viewModel.aaLedgerSummaries.observeAsState(emptyList())
    val activeLedgerId by viewModel.activeLedgerId.observeAsState(LedgerManager.getActiveLedgerId(context))

    val summaryMap = remember(summaries) {
        summaries.associateBy { it.ledgerId }
    }
    val aaSummaryMap = remember(aaSummaries) {
        aaSummaries.associateBy { it.ledgerId }
    }
    val visibleLedgers = remember(ledgers) { ledgers.filter { !it.isArchived } }
    val archivedLedgers = remember(ledgers) { ledgers.filter { it.isArchived } }
    var showArchived by remember { mutableStateOf(false) }

    // 总账本聚合：仅汇总 includeInTotal == true 的物理账本
    val totalSummary = remember(ledgers, summaryMap) {
        var totalExp = 0.0
        var totalInc = 0.0
        var totalCnt = 0
        for (l in ledgers) {
            if (l.includeInTotal) {
                val s = summaryMap[l.id]
                if (s != null) {
                    totalExp += s.totalExpense
                    totalInc += s.totalIncome
                    totalCnt += s.transactionCount
                }
            }
        }
        Triple(totalExp, totalInc, totalCnt)
    }

    val normalLedgerCount = remember(ledgers) {
        ledgers.count { it.isNormalMode }
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var showJoinAaDialog by remember { mutableStateOf(initialJoinLink.isNotBlank()) }
    var showServerConfigDialog by remember { mutableStateOf(false) }
    var editingLedger by remember { mutableStateOf<LedgerEntity?>(null) }
    var menuTargetLedger by remember { mutableStateOf<LedgerEntity?>(null) }
    var deleteTargetLedger by remember { mutableStateOf<LedgerEntity?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        MiuixAdaptiveScaffold(
            title = "多账本",
            onBack = onBack,
            colorMode = colorMode,
            actions = {
                MiuixTopBarCircleButton(
                    imageVector = MiuixIcons.Regular.Add,
                    contentDescription = "新建账本",
                    onClick = {
                        HapticUtils.tap(hostView)
                        showCreateDialog = true
                    },
                    modifier = Modifier.padding(end = MiuixTopBarActionEdgePadding)
                )
            }
        ) { paddingValues, listState ->
            val bareHintColor = miuixBareWallpaperTextColor(isSecondary = true)
            val bareHintShadow = miuixBareWallpaperShadow()
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = paddingValues.calculateTopPadding() + 10.dp,
                    bottom = paddingValues.calculateBottomPadding() + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. 置顶虚拟「总账本」卡片
                item(key = "total_ledger") {
                    val isSelected = activeLedgerId == LedgerManager.TOTAL_LEDGER_ID
                    LedgerCardItem(
                        title = "总账本",
                        description = "汇总所有计入总账的账本数据",
                        summaryText = formatSummaryLine(
                            currency = currency,
                            expense = totalSummary.first,
                            income = totalSummary.second,
                            count = totalSummary.third
                        ),
                        badges = buildList {
                            if (isSelected) add(LedgerBadge("当前", BadgeStyle.PRIMARY))
                            add(LedgerBadge("汇总", BadgeStyle.MUTED))
                        },
                        isSelected = isSelected,
                        showMoreButton = false,
                        onClick = {
                            HapticUtils.tap(hostView)
                            viewModel.selectLedger(LedgerManager.TOTAL_LEDGER_ID)
                            onBack()
                        },
                        onMoreClick = {}
                    )
                }

                // 2. 物理账本卡片列表（普通账本 / AA 账本）
                items(visibleLedgers, key = { it.id }) { ledger ->
                    val isSelected = !ledger.isAaMode && activeLedgerId == ledger.id
                    val s = summaryMap[ledger.id]
                    val aaS = aaSummaryMap[ledger.id]
                    val badges = buildList {
                        if (isSelected) add(LedgerBadge("当前", BadgeStyle.PRIMARY))
                        if (ledger.isDefault) add(LedgerBadge("默认", BadgeStyle.SUCCESS))
                        if (ledger.isAaMode) {
                            add(LedgerBadge("AA", BadgeStyle.ACCENT))
                        } else if (!ledger.includeInTotal) {
                            add(LedgerBadge("不计总账", BadgeStyle.MUTED))
                        }
                    }
                    val cardSummary = if (ledger.isAaMode) {
                        formatSummaryLine(
                            currency = currency,
                            expense = (aaS?.totalAmountCents ?: 0L) / 100.0,
                            income = 0.0,
                            count = aaS?.expenseCount ?: 0
                        )
                    } else {
                        formatSummaryLine(
                            currency = currency,
                            expense = s?.totalExpense ?: 0.0,
                            income = s?.totalIncome ?: 0.0,
                            count = s?.transactionCount ?: 0
                        )
                    }
                    LedgerCardItem(
                        title = ledger.name.ifBlank { "日常账本" },
                        description = ledger.description.trim(),
                        summaryText = cardSummary,
                        badges = badges,
                        isSelected = isSelected,
                        showMoreButton = true,
                        onClick = {
                            HapticUtils.tap(hostView)
                            if (ledger.isAaMode) {
                                MiuixAaLedgerActivity.start(context, ledger.id)
                            } else {
                                viewModel.selectLedger(ledger.id)
                                onBack()
                            }
                        },
                        onMoreClick = {
                            HapticUtils.tap(hostView)
                            menuTargetLedger = ledger
                        }
                    )
                }

                // 3. 已归档账本折叠区
                if (archivedLedgers.isNotEmpty()) {
                    item(key = "archived_toggle") {
                        val isCustomBg = ThemeConfig.isMiuixCustomBgActive(context)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "已归档账本 (${archivedLedgers.size})",
                                style = androidx.compose.ui.text.TextStyle(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = bareHintColor,
                                    shadow = bareHintShadow
                                )
                            )
                            Text(
                                text = if (showArchived) "收起" else "展开",
                                style = androidx.compose.ui.text.TextStyle(
                                    fontSize = 12.sp,
                                    color = if (isCustomBg) bareHintColor else MiuixTheme.colorScheme.primary,
                                    shadow = bareHintShadow
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        HapticUtils.tap(hostView)
                                        showArchived = !showArchived
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (showArchived) {
                        items(archivedLedgers, key = { "arch_${it.id}" }) { ledger ->
                            val aaS = aaSummaryMap[ledger.id]
                            val s = summaryMap[ledger.id]
                            val cardSummary = if (ledger.isAaMode) {
                                formatSummaryLine(
                                    currency = currency,
                                    expense = (aaS?.totalAmountCents ?: 0L) / 100.0,
                                    income = 0.0,
                                    count = aaS?.expenseCount ?: 0
                                )
                            } else {
                                formatSummaryLine(
                                    currency = currency,
                                    expense = s?.totalExpense ?: 0.0,
                                    income = s?.totalIncome ?: 0.0,
                                    count = s?.transactionCount ?: 0
                                )
                            }
                            LedgerCardItem(
                                title = ledger.name.ifBlank { "日常账本" },
                                description = ledger.description.trim(),
                                summaryText = cardSummary,
                                badges = buildList {
                                    if (ledger.isAaMode) add(LedgerBadge("AA", BadgeStyle.ACCENT))
                                    add(LedgerBadge("已归档", BadgeStyle.MUTED))
                                },
                                isSelected = false,
                                showMoreButton = true,
                                onClick = {
                                    HapticUtils.tap(hostView)
                                    if (ledger.isAaMode) {
                                        MiuixAaLedgerActivity.start(context, ledger.id)
                                    } else {
                                        viewModel.selectLedger(ledger.id)
                                        onBack()
                                    }
                                },
                                onMoreClick = {
                                    HapticUtils.tap(hostView)
                                    menuTargetLedger = ledger
                                }
                            )
                        }
                    }
                }

                val localOnlyMode = com.example.budgetapp.util.LocalOnlyModeManager.isLocalOnly
                if (!localOnlyMode) {
                    item(key = "aa_sync_actions") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextButton(
                                text = "加入 AA 账本",
                                onClick = {
                                    HapticUtils.tap(hostView)
                                    showJoinAaDialog = true
                                },
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "AA 同步服务器",
                                onClick = {
                                    HapticUtils.tap(hostView)
                                    showServerConfigDialog = true
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item(key = "footer_hint") {
                    Text(
                        text = "点击任意账本立即切换；长按底部「记账」图标可随时回到此页",
                        style = androidx.compose.ui.text.TextStyle(
                            fontSize = 12.sp,
                            color = bareHintColor,
                            shadow = bareHintShadow
                        ),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // 所有弹窗统一放在 BudgetMiuixTheme 中，使用原生 Miuix WindowBottomSheet / WindowDialog 驱动进退场动效
        BudgetMiuixTheme {
            // 记住上一次非空目标，确保退场动画播放期间内容不闪烁消失
            var lastMenuTarget by remember { mutableStateOf<LedgerEntity?>(null) }
            if (menuTargetLedger != null) lastMenuTarget = menuTargetLedger
            val displayMenuTarget = menuTargetLedger ?: lastMenuTarget

            LedgerActionMenuDialog(
                show = menuTargetLedger != null,
                ledger = displayMenuTarget,
                canDelete = displayMenuTarget == null || !(displayMenuTarget.isNormalMode && normalLedgerCount <= 1),
                onDismiss = { menuTargetLedger = null },
                onEdit = {
                    val t = menuTargetLedger ?: return@LedgerActionMenuDialog
                    menuTargetLedger = null
                    editingLedger = t
                },
                onSetDefault = {
                    val t = menuTargetLedger ?: return@LedgerActionMenuDialog
                    menuTargetLedger = null
                    HapticUtils.confirm(hostView)
                    viewModel.setDefaultLedger(t.id)
                    Toast.makeText(context, "已将「${t.name}」设为默认账本", Toast.LENGTH_SHORT).show()
                },
                onToggleArchive = {
                    val t = menuTargetLedger ?: return@LedgerActionMenuDialog
                    menuTargetLedger = null
                    val nextArchived = !t.isArchived
                    HapticUtils.confirm(hostView)
                    viewModel.setLedgerArchived(t.id, nextArchived)
                    Toast.makeText(
                        context,
                        if (nextArchived) "已归档「${t.name}」" else "已取消归档「${t.name}」",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onDelete = {
                    val t = menuTargetLedger ?: return@LedgerActionMenuDialog
                    menuTargetLedger = null
                    if (t.isNormalMode && normalLedgerCount <= 1) {
                        HapticUtils.reject(hostView)
                        Toast.makeText(context, "至少保留一个普通账本", Toast.LENGTH_SHORT).show()
                    } else {
                        deleteTargetLedger = t
                    }
                }
            )

            // 新建账本底部面板（原生 Miuix WindowBottomSheet）
            LedgerEditDialog(
                show = showCreateDialog,
                initialLedger = null,
                onDismiss = { showCreateDialog = false },
                onConfirm = { name, desc, type, includeInTotal, ownerNickname ->
                    HapticUtils.confirm(hostView)
                    if (type == LedgerEntity.TYPE_AA) {
                        viewModel.createAaLedger(name, desc, ownerNickname) { newId ->
                            (context as? ComponentActivity)?.runOnUiThread {
                                Toast.makeText(context, "已新建 AA 账本「$name」", Toast.LENGTH_SHORT).show()
                                if (newId > 0L) {
                                    MiuixAaLedgerActivity.start(context, newId)
                                }
                            }
                        }
                    } else {
                        viewModel.createLedger(name, desc, type, includeInTotal) { _ ->
                            (context as? ComponentActivity)?.runOnUiThread {
                                Toast.makeText(context, "已新建账本「$name」", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    showCreateDialog = false
                }
            )

            // 编辑账本底部面板（原生 Miuix WindowBottomSheet）
            var lastEditTarget by remember { mutableStateOf<LedgerEntity?>(null) }
            if (editingLedger != null) lastEditTarget = editingLedger
            val displayEditTarget = editingLedger ?: lastEditTarget

            LedgerEditDialog(
                show = editingLedger != null,
                initialLedger = displayEditTarget,
                onDismiss = { editingLedger = null },
                onConfirm = { name, desc, _, includeInTotal, _ ->
                    val editTarget = editingLedger ?: return@LedgerEditDialog
                    HapticUtils.confirm(hostView)
                    val updated = LedgerEntity().apply {
                        id = editTarget.id
                        syncId = editTarget.syncId
                        this.name = name
                        this.description = desc
                        this.type = editTarget.type
                        this.isDefault = editTarget.isDefault
                        this.includeInTotal = if (editTarget.isAaMode) false else includeInTotal
                        this.sortOrder = editTarget.sortOrder
                        this.createdAt = editTarget.createdAt
                        this.roomId = editTarget.roomId
                        this.roomToken = editTarget.roomToken
                        this.roomSecret = editTarget.roomSecret
                        this.myMemberId = editTarget.myMemberId
                        this.lastSyncSeq = editTarget.lastSyncSeq
                        this.isArchived = editTarget.isArchived
                    }
                    viewModel.updateLedger(updated)
                    Toast.makeText(context, "已更新账本", Toast.LENGTH_SHORT).show()
                    editingLedger = null
                }
            )

            // 删除确认弹窗（原生 Miuix WindowDialog）
            var lastDeleteTarget by remember { mutableStateOf<LedgerEntity?>(null) }
            if (deleteTargetLedger != null) lastDeleteTarget = deleteTargetLedger
            val displayDeleteTarget = deleteTargetLedger ?: lastDeleteTarget
            val displayDeleteTxCount = displayDeleteTarget?.let { summaryMap[it.id]?.transactionCount } ?: 0

            LedgerDeleteConfirmDialog(
                show = deleteTargetLedger != null,
                ledger = displayDeleteTarget,
                transactionCount = displayDeleteTxCount,
                onDismiss = { deleteTargetLedger = null },
                onDelete = { migrateToDefault ->
                    val delTarget = deleteTargetLedger ?: return@LedgerDeleteConfirmDialog
                    val txCount = summaryMap[delTarget.id]?.transactionCount ?: 0
                    deleteTargetLedger = null
                    viewModel.deleteLedger(delTarget.id, migrateToDefault) { err ->
                        (context as? ComponentActivity)?.runOnUiThread {
                            if (err != null) {
                                HapticUtils.reject(hostView)
                                Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                            } else {
                                HapticUtils.confirm(hostView)
                                val tip = if (txCount > 0 && migrateToDefault) {
                                    "已删除「${delTarget.name}」，账单已移入默认账本"
                                } else {
                                    "已删除账本「${delTarget.name}」"
                                }
                                Toast.makeText(context, tip, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            )

            // 加入多人 AA 账本弹窗（原生 Miuix WindowDialog，支持口令粘贴、相册识码与 DeepLink 拉起）
            AaJoinRoomDialog(
                show = showJoinAaDialog || initialJoinLink.isNotBlank(),
                initialLink = initialJoinLink,
                onDismiss = {
                    showJoinAaDialog = false
                    onConsumeJoinLink()
                },
                onOpenServerConfig = { showServerConfigDialog = true },
                onJoined = { newLedgerId ->
                    showJoinAaDialog = false
                    onConsumeJoinLink()
                    MiuixAaLedgerActivity.start(context, newLedgerId)
                }
            )

            // 自定义 AA 同步服务器配置弹窗（原生 Miuix WindowDialog）
            AaServerConfigDialog(
                show = showServerConfigDialog,
                onDismiss = { showServerConfigDialog = false }
            )
        }
    }
}

private enum class BadgeStyle { PRIMARY, SUCCESS, ACCENT, MUTED }

private data class LedgerBadge(val text: String, val style: BadgeStyle)

@Composable
private fun LedgerCardItem(
    title: String,
    description: String,
    summaryText: String,
    badges: List<LedgerBadge>,
    isSelected: Boolean,
    showMoreButton: Boolean,
    onClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val context = LocalContext.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    val primaryColor = MiuixTheme.colorScheme.primary
    val surfaceColor = MiuixTheme.colorScheme.surfaceContainer
    val shape = RoundedCornerShape(18.dp)

    val containerModifier = if (isCustomBg) {
        Modifier
            .fillMaxWidth()
            .miuixLiveGlass(
                cornerRadius = 18.dp,
                borderColor = if (isSelected) primaryColor.copy(alpha = 0.72f) else null,
                blurRadiusDp = 24f
            )
            .clip(shape)
            .then(
                if (isSelected) {
                    Modifier
                        .background(primaryColor.copy(alpha = 0.12f))
                        .border(1.5.dp, primaryColor.copy(alpha = 0.72f), shape)
                } else {
                    Modifier
                }
            )
    } else {
        val cardBg = if (isSelected) {
            primaryColor.copy(alpha = 0.08f)
        } else {
            surfaceColor
        }
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cardBg)
            .then(
                if (isSelected) {
                    Modifier.border(1.5.dp, primaryColor.copy(alpha = 0.72f), shape)
                } else {
                    Modifier.border(0.6.dp, MiuixTheme.colorScheme.outline.copy(alpha = 0.25f), shape)
                }
            )
    }

    Box(
        modifier = containerModifier
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 顶部行：标题 + 标签 + 更多按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    badges.forEach { badge ->
                        LedgerTagChip(badge)
                    }
                }
                if (showMoreButton) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onMoreClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Regular.More,
                            contentDescription = "更多操作",
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // 中间行：文字描述（未填写时不占位）
            if (description.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = description,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 18.sp
                )
            }

            // 底部行：聚合数据摘要
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = summaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (isSelected) primaryColor else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LedgerTagChip(badge: LedgerBadge) {
    val primary = MiuixTheme.colorScheme.primary
    val (bg, fg) = when (badge.style) {
        BadgeStyle.PRIMARY -> primary.copy(alpha = 0.16f) to primary
        BadgeStyle.SUCCESS -> Color(0xFF2E9E5B).copy(alpha = 0.16f) to Color(0xFF2E9E5B)
        BadgeStyle.ACCENT -> Color(0xFFE67E22).copy(alpha = 0.16f) to Color(0xFFE67E22)
        BadgeStyle.MUTED -> MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f) to MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = badge.text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
private fun LedgerActionMenuDialog(
    show: Boolean,
    ledger: LedgerEntity?,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onSetDefault: () -> Unit,
    onToggleArchive: () -> Unit,
    onDelete: () -> Unit
) {
    WindowBottomSheet(
        show = show && ledger != null,
        title = ledger?.name?.ifBlank { "账本操作" } ?: "账本操作",
        onDismissRequest = onDismiss
    ) {
        val target = ledger ?: return@WindowBottomSheet
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(
                text = "编辑账本",
                onClick = onEdit,
                modifier = Modifier.fillMaxWidth()
            )
            if (target.isNormalMode && !target.isDefault) {
                TextButton(
                    text = "设为默认账本",
                    onClick = onSetDefault,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (target.isAaMode) {
                TextButton(
                    text = if (target.isArchived) "取消归档" else "归档隐藏",
                    onClick = onToggleArchive,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            TextButton(
                text = if (canDelete) "删除账本" else "删除账本（至少保留一个普通账本）",
                onClick = onDelete,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColors(
                    textColor = Color(0xFFE53935)
                )
            )
        }
    }
}

@Composable
private fun LedgerEditDialog(
    show: Boolean,
    initialLedger: LedgerEntity?,
    onDismiss: () -> Unit,
    onConfirm: (name: String, description: String, type: String, includeInTotal: Boolean, ownerNickname: String) -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val isCreate = initialLedger == null

    var type by remember { mutableStateOf(initialLedger?.type ?: LedgerEntity.TYPE_NORMAL) }
    var name by remember { mutableStateOf(initialLedger?.name ?: "") }
    var description by remember { mutableStateOf(initialLedger?.description ?: "") }
    var ownerNickname by remember { mutableStateOf("") }
    var includeInTotal by remember { mutableStateOf(initialLedger?.includeInTotal ?: true) }

    // 每次打开面板时按当前模式重置表单状态
    LaunchedEffect(show, initialLedger?.id) {
        if (show) {
            type = initialLedger?.type ?: LedgerEntity.TYPE_NORMAL
            name = initialLedger?.name ?: ""
            description = initialLedger?.description ?: ""
            ownerNickname = ""
            includeInTotal = initialLedger?.includeInTotal ?: true
        }
    }

    val isAa = type == LedgerEntity.TYPE_AA

    fun submit() {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            HapticUtils.reject(hostView)
            Toast.makeText(context, "请输入账本名称", Toast.LENGTH_SHORT).show()
            return
        }
        if (trimmed.length > LedgerManager.MAX_NAME_LENGTH) {
            HapticUtils.reject(hostView)
            Toast.makeText(context, "账本名称最多 4 个字", Toast.LENGTH_SHORT).show()
            return
        }
        val trimmedNick = ownerNickname.trim()
        if (isCreate && isAa && trimmedNick.isEmpty()) {
            HapticUtils.reject(hostView)
            Toast.makeText(context, "请输入你在账本内的昵称", Toast.LENGTH_SHORT).show()
            return
        }
        onConfirm(
            trimmed,
            description.trim(),
            type,
            if (isAa) false else includeInTotal,
            trimmedNick
        )
    }

    WindowBottomSheet(
        show = show,
        title = if (isCreate) "新建账本" else "编辑账本",
        onDismissRequest = onDismiss,
        endAction = {
            Text(
                text = if (isCreate) "创建" else "保存",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { submit() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 账本模式：仅新建时可选，创建后不可变更
            if (isCreate) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "账本模式（创建后不可变更）",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ModeOptionChip(
                            title = "普通账本",
                            selected = !isAa,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                HapticUtils.tap(hostView)
                                type = LedgerEntity.TYPE_NORMAL
                            }
                        )
                        ModeOptionChip(
                            title = "AA 账本",
                            selected = isAa,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                HapticUtils.tap(hostView)
                                type = LedgerEntity.TYPE_AA
                                includeInTotal = false
                            }
                        )
                    }
                    if (isAa) {
                        Text(
                            text = "AA 账本强制不计入总账本，支持多人端到端加密同步与行程结算转入个人账本。",
                            fontSize = 12.sp,
                            color = Color(0xFFE67E22),
                            lineHeight = 16.sp
                        )
                    }
                }
            } else if (isAa) {
                Text(
                    text = "当前为 AA 账本（强制不计入总账本）",
                    fontSize = 12.sp,
                    color = Color(0xFFE67E22)
                )
            }

            // 账本标题（1~4 字）
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "账本名称（1~4字）",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = "${name.length}/${LedgerManager.MAX_NAME_LENGTH}",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
                TextField(
                    value = name,
                    onValueChange = { input ->
                        val cleaned = input.replace("\n", "")
                        name = if (cleaned.length <= LedgerManager.MAX_NAME_LENGTH) {
                            cleaned
                        } else {
                            cleaned.take(LedgerManager.MAX_NAME_LENGTH)
                        }
                    },
                    label = "例如：川西游、装修",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 文字描述（选填，上限 50 字）
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "描述（选填）",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = "${description.length}/${LedgerManager.MAX_DESC_LENGTH}",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
                TextField(
                    value = description,
                    onValueChange = { input ->
                        description = if (input.length <= LedgerManager.MAX_DESC_LENGTH) {
                            input
                        } else {
                            input.take(LedgerManager.MAX_DESC_LENGTH)
                        }
                    },
                    label = "例如：2026五一自驾，含油费住宿",
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 新建 AA 账本时填写自己在账本内的昵称（必填，不预留默认昵称）
            if (isCreate && isAa) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "我在账本内的昵称（必填）",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    TextField(
                        value = ownerNickname,
                        onValueChange = { ownerNickname = it.replace("\n", "").take(12) },
                        label = "请起一个昵称，例如：阿明、小王",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 计入总账本开关：仅普通账本展示，AA 账本隐藏并强制 false
            if (!isAa) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "计入总账本",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "关闭后不会汇总到「总账本」统计中",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    Switch(
                        checked = includeInTotal,
                        onCheckedChange = { checked ->
                            HapticUtils.toggle(hostView, checked)
                            includeInTotal = checked
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = if (isCreate) "创建" else "保存",
                    onClick = { submit() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary()
                )
            }
        }
    }
}

@Composable
private fun ModeOptionChip(
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val primary = MiuixTheme.colorScheme.primary
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .miuixDialogItemGlass(
                cornerRadius = 12.dp,
                fallbackBg = if (selected) primary.copy(alpha = 0.15f) else MiuixTheme.colorScheme.surface,
                highlighted = selected
            )
            .border(
                width = if (selected) 1.5.dp else 0.8.dp,
                color = if (selected) primary else MiuixTheme.colorScheme.outline.copy(alpha = 0.35f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) primary else MiuixTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun LedgerDeleteConfirmDialog(
    show: Boolean,
    ledger: LedgerEntity?,
    transactionCount: Int,
    onDismiss: () -> Unit,
    onDelete: (migrateToDefault: Boolean) -> Unit
) {
    val targetName = ledger?.name.orEmpty()
    WindowDialog(
        show = show && ledger != null,
        title = "删除账本「$targetName」",
        summary = if (transactionCount > 0) {
            "该账本下共有 $transactionCount 笔账单，请选择处理方式："
        } else {
            "该账本暂无账单，确定要删除吗？"
        },
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (transactionCount > 0) {
                TextButton(
                    text = "移入默认账本并删除（推荐）",
                    onClick = { onDelete(true) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColorsPrimary()
                )
                TextButton(
                    text = "连同账单彻底删除",
                    onClick = { onDelete(false) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColors(textColor = Color(0xFFE53935))
                )
                TextButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "确认删除",
                        onClick = { onDelete(false) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColors(textColor = Color(0xFFE53935))
                    )
                }
            }
        }
    }
}
