package com.example.budgetapp.miuix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.runtime.DisposableEffect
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
import com.example.budgetapp.aa.AaSplitCalculator
import com.example.budgetapp.aa.AaSyncEngine
import com.example.budgetapp.database.LedgerEntity
import com.example.budgetapp.database.LedgerMemberEntity
import com.example.budgetapp.database.SplitExpenseEntity
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * AA 账本专属行程页（Local-First 一期完整闭环）：
 * - 行程概览（总支出、成员数、我的实付/应摊/净余额）
 * - 差异化视角 AA 账单流水（买单人应收绿色 / 参与人应付橙红 / 未参与灰色 / 待同步状态）
 * - 成员管理（增删改昵称、切换当前设备视角身份）
 * - 新建/编辑 AA 账单（均摊 / 按金额 / 按权重，纯分单位整数计算）
 * - 一键最少转账次数结算 & 结算并转入个人账本
 */
class MiuixAaLedgerActivity : ComponentActivity() {

    private lateinit var viewModel: FinanceViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixViewStyler.applySystemBars(this)

        val ledgerId = intent.getLongExtra(EXTRA_LEDGER_ID, -1L)
        if (ledgerId <= 0L) {
            Toast.makeText(this, "AA 账本不存在", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]

        setContent {
            MiuixAaLedgerScreen(
                ledgerId = ledgerId,
                viewModel = viewModel,
                onBack = { finish() }
            )
        }
    }

    companion object {
        private const val EXTRA_LEDGER_ID = "extra_ledger_id"

        @JvmStatic
        fun start(context: Context, ledgerId: Long) {
            val intent = Intent(context, MiuixAaLedgerActivity::class.java).apply {
                putExtra(EXTRA_LEDGER_ID, ledgerId)
            }
            context.startActivity(intent)
        }
    }
}

private val GREEN_RECEIVABLE = Color(0xFF2E9E5B)
private val ORANGE_PAYABLE = Color(0xFFE66A2C)

@Composable
private fun MiuixAaLedgerScreen(
    ledgerId: Long,
    viewModel: FinanceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val colorMode = remember { ThemeConfig.getMiuixColorMode(context) }
    val currency = remember {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("enable_currency", false)) {
            prefs.getString("default_currency_symbol", "¥") ?: "¥"
        } else {
            ""
        }
    }

    val ledger by viewModel.getLedgerByIdLive(ledgerId).observeAsState()
    val activeMembers by viewModel.getAaActiveMembers(ledgerId).observeAsState(emptyList())
    val allMembers by viewModel.getAaAllMembers(ledgerId).observeAsState(emptyList())
    val expenses by viewModel.getAaActiveExpenses(ledgerId).observeAsState(emptyList())
    val pendingExpenseIds by viewModel.getAaPendingExpenseIds(ledgerId).observeAsState(emptyList())
    val allLedgers by viewModel.allLedgers.observeAsState(emptyList())

    val normalLedgers = remember(allLedgers) { allLedgers.filter { it.isNormalMode } }
    val pendingSet = remember(pendingExpenseIds) { pendingExpenseIds.toHashSet() }
    val memberNameMap = remember(allMembers) {
        allMembers.associate { it.memberId to it.nickname.ifBlank { "成员" } }
    }

    // 若老 AA 账本尚无任何成员，自动补建一个默认房主成员“我”
    var autoBootstrapped by remember { mutableStateOf(false) }
    LaunchedEffect(ledger?.id, activeMembers.size) {
        val cur = ledger
        if (cur != null && !autoBootstrapped && activeMembers.isEmpty()) {
            autoBootstrapped = true
            viewModel.addAaMember(cur.id, "我", null)
        }
    }

    val myMemberId = remember(ledger?.myMemberId, activeMembers) {
        val raw = ledger?.myMemberId
        if (!raw.isNullOrBlank()) raw else activeMembers.firstOrNull()?.memberId
    }
    val myNickname = remember(myMemberId, memberNameMap) {
        if (myMemberId != null) memberNameMap[myMemberId] ?: "我" else "我"
    }

    val settlement = remember(allMembers, expenses) {
        AaSplitCalculator.calculateSettlement(allMembers, expenses)
    }
    val myBalance = remember(settlement, myMemberId) {
        settlement.memberBalances.firstOrNull { it.memberId == myMemberId }
    }

    var showMembersDialog by remember { mutableStateOf(false) }
    var showSettlementDialog by remember { mutableStateOf(false) }
    var showSyncDialog by remember { mutableStateOf(false) }
    var showServerConfigDialog by remember { mutableStateOf(false) }
    var wsState by remember { mutableStateOf(AaSyncEngine.WsState.DISCONNECTED) }
    var reconnectNonce by remember { mutableStateOf(0) }

    val isSyncedRoom = AaSyncEngine.isLedgerSynced(ledger)

    // 已开启多人同步时：进页自动双向同步 + 建立 WebSocket Poke 监听
    DisposableEffect(ledger?.roomId, ledger?.roomToken, ledger?.roomSecret, reconnectNonce) {
        val cur = ledger
        var session: AaSyncEngine.PokeSession? = null
        if (cur != null && AaSyncEngine.isLedgerSynced(cur)) {
            AaSyncEngine.syncNow(context, cur.id)
            session = AaSyncEngine.connectPokeWebSocket(context, cur) { state ->
                wsState = state
            }
        } else {
            wsState = AaSyncEngine.WsState.DISCONNECTED
        }
        onDispose {
            session?.close()
        }
    }

    val pageTitle = ledger?.name?.ifBlank { "AA 账本" } ?: "AA 账本"

    Box(modifier = Modifier.fillMaxSize()) {
        MiuixAdaptiveScaffold(
            title = pageTitle,
            onBack = onBack,
            colorMode = colorMode,
            actions = {
                MiuixTopBarCircleButton(
                    imageVector = MiuixIcons.Regular.Add,
                    contentDescription = "记一笔 AA",
                    onClick = {
                        HapticUtils.tap(hostView)
                        if (activeMembers.isEmpty()) {
                            Toast.makeText(context, "请先添加成员", Toast.LENGTH_SHORT).show()
                            showMembersDialog = true
                        } else {
                            MiuixAaExpenseEditorActivity.startForNew(context, ledgerId)
                        }
                    },
                    modifier = Modifier.padding(end = MiuixTopBarActionEdgePadding)
                )
            }
        ) { paddingValues, listState ->
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = paddingValues.calculateTopPadding() + 10.dp,
                    bottom = paddingValues.calculateBottomPadding() + 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. 顶部行程概览与快捷入口卡片
                item(key = "aa_overview") {
                    AaOverviewCard(
                        currency = currency,
                        description = ledger?.description?.trim().orEmpty(),
                        isArchived = ledger?.isArchived == true,
                        totalCents = settlement.totalExpenseCents,
                        expenseCount = expenses.size,
                        memberCount = activeMembers.size,
                        myNickname = myNickname,
                        myPaidCents = myBalance?.paidCents ?: 0L,
                        myShareCents = myBalance?.shareCents ?: 0L,
                        myNetCents = myBalance?.netBalanceCents ?: 0L,
                        onOpenMembers = {
                            HapticUtils.tap(hostView)
                            showMembersDialog = true
                        },
                        onOpenSettlement = {
                            HapticUtils.tap(hostView)
                            showSettlementDialog = true
                        },
                        syncButtonText = when {
                            !isSyncedRoom -> "多人同步"
                            pendingSet.isNotEmpty() -> "待同步(${pendingSet.size})"
                            wsState == AaSyncEngine.WsState.CONNECTED -> "在线同步"
                            else -> "多人同步"
                        },
                        onOpenSyncPlaceholder = {
                            HapticUtils.tap(hostView)
                            showSyncDialog = true
                        }
                    )
                }

                // 2. 账单流水区标题
                item(key = "aa_list_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "行程账单 (${expenses.size})",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Text(
                            text = "当前视角：$myNickname",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    HapticUtils.tap(hostView)
                                    showMembersDialog = true
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                // 3. 空态或账单列表
                if (expenses.isEmpty()) {
                    item(key = "aa_empty") {
                        MiuixSubPageCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 18.dp
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "还没有 AA 账单",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "点击右上角「+」记一笔，或先在「成员」中添加同行伙伴",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                    }
                } else {
                    items(expenses, key = { it.expenseId }) { expense ->
                        val perspective = AaSplitCalculator.computePerspective(expense, myMemberId, currency)
                        val payerName = memberNameMap[expense.payerId] ?: "成员"
                        val shares = AaSplitCalculator.parseShares(expense.sharesJson)
                        AaExpenseCard(
                            expense = expense,
                            currency = currency,
                            payerName = payerName,
                            participantCount = shares.size,
                            perspective = perspective,
                            isPendingSync = pendingSet.contains(expense.expenseId),
                            onClick = {
                                HapticUtils.tap(hostView)
                                MiuixAaExpenseEditorActivity.startForEdit(context, ledgerId, expense.expenseId)
                            }
                        )
                    }
                }
            }

            // 成员管理底部面板（原生 Miuix WindowBottomSheet）
            AaMembersDialog(
                show = showMembersDialog,
                members = activeMembers,
                myMemberId = myMemberId,
                onDismiss = { showMembersDialog = false },
                onAddMember = { nickname ->
                    HapticUtils.confirm(hostView)
                    viewModel.addAaMember(ledgerId, nickname, null)
                },
                onRenameMember = { memberId, newName ->
                    HapticUtils.confirm(hostView)
                    viewModel.renameAaMember(memberId, newName)
                },
                onSelectMe = { memberId ->
                    HapticUtils.tap(hostView)
                    viewModel.setAaMyMemberId(ledgerId, memberId)
                    Toast.makeText(context, "已切换当前视角", Toast.LENGTH_SHORT).show()
                },
                onRemoveMember = { member ->
                    if (activeMembers.size <= 1) {
                        HapticUtils.reject(hostView)
                        Toast.makeText(context, "至少保留 1 位成员", Toast.LENGTH_SHORT).show()
                    } else {
                        HapticUtils.confirm(hostView)
                        viewModel.softDeleteAaMember(member.memberId)
                        if (member.memberId == myMemberId) {
                            val next = activeMembers.firstOrNull { it.memberId != member.memberId }
                            if (next != null) {
                                viewModel.setAaMyMemberId(ledgerId, next.memberId)
                            }
                        }
                    }
                }
            )

            // AA 结算 & 转入个人账本底部面板（原生 Miuix WindowBottomSheet）
            AaSettlementDialog(
                show = showSettlementDialog,
                ledgerName = pageTitle,
                currency = currency,
                settlement = settlement,
                myMemberId = myMemberId,
                normalLedgers = normalLedgers,
                onDismiss = { showSettlementDialog = false },
                onCopySummary = { text ->
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("AA结算清单", text))
                    HapticUtils.confirm(hostView)
                    Toast.makeText(context, "已复制结算清单", Toast.LENGTH_SHORT).show()
                },
                onTransferToPersonal = { targetLedger, amountCents, category ->
                    val amountYuan = amountCents / 100.0
                    val note = "AA结算 · $pageTitle"
                    val remark = "行程总支出 $currency${AaSplitCalculator.formatCents(settlement.totalExpenseCents)}，个人实摊"
                    viewModel.transferAaSettlementToPersonalLedger(
                        targetLedger.id,
                        amountYuan,
                        category,
                        note,
                        remark
                    ) {
                        (context as? ComponentActivity)?.runOnUiThread {
                            HapticUtils.confirm(hostView)
                            Toast.makeText(
                                context,
                                "已转入「${targetLedger.name}」$currency${AaSplitCalculator.formatCents(amountCents)}",
                                Toast.LENGTH_LONG
                            ).show()
                            showSettlementDialog = false
                        }
                    }
                }
            )

            // 多人同步 / 邀请二维码底部面板（原生 Miuix WindowBottomSheet）
            AaRoomSyncDialog(
                show = showSyncDialog,
                ledger = ledger,
                wsState = wsState,
                pendingCount = pendingSet.size,
                onDismiss = { showSyncDialog = false },
                onOpenServerConfig = { showServerConfigDialog = true },
                onSyncCompleted = { reconnectNonce++ }
            )

            // 自定义同步服务器配置弹窗（原生 Miuix WindowDialog）
            AaServerConfigDialog(
                show = showServerConfigDialog,
                onDismiss = { showServerConfigDialog = false },
                onSaved = { reconnectNonce++ }
            )
        }
    }
}

@Composable
private fun AaOverviewCard(
    currency: String,
    description: String,
    isArchived: Boolean,
    totalCents: Long,
    expenseCount: Int,
    memberCount: Int,
    myNickname: String,
    myPaidCents: Long,
    myShareCents: Long,
    myNetCents: Long,
    onOpenMembers: () -> Unit,
    onOpenSettlement: () -> Unit,
    syncButtonText: String = "多人同步",
    onOpenSyncPlaceholder: () -> Unit
) {
    MiuixSubPageCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "行程累计支出",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "$currency${AaSplitCalculator.formatCents(totalCents)}",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (isArchived) "已归档 · 不计总账" else "AA 隔离 · 不计总账",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = ORANGE_PAYABLE,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(ORANGE_PAYABLE.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "$memberCount 位成员 · $expenseCount 笔账单",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }

            if (description.isNotEmpty()) {
                Text(
                    text = description,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 我的实付 / 应摊 / 净额三栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OverviewMetricColumn(
                    label = "${myNickname}垫付",
                    value = "$currency${AaSplitCalculator.formatCents(myPaidCents)}",
                    valueColor = MiuixTheme.colorScheme.onSurface
                )
                OverviewMetricColumn(
                    label = "个人应摊",
                    value = "$currency${AaSplitCalculator.formatCents(myShareCents)}",
                    valueColor = MiuixTheme.colorScheme.onSurface
                )
                val netLabel = when {
                    myNetCents > 0L -> "净应收"
                    myNetCents < 0L -> "净应付"
                    else -> "已结平"
                }
                val netColor = when {
                    myNetCents > 0L -> GREEN_RECEIVABLE
                    myNetCents < 0L -> ORANGE_PAYABLE
                    else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                }
                OverviewMetricColumn(
                    label = netLabel,
                    value = "$currency${AaSplitCalculator.formatCents(kotlin.math.abs(myNetCents))}",
                    valueColor = netColor
                )
            }

            // 三个快捷入口胶囊
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AaActionPill(
                    text = "成员 ($memberCount)",
                    highlighted = false,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenMembers
                )
                AaActionPill(
                    text = "AA 结算",
                    highlighted = true,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenSettlement
                )
                AaActionPill(
                    text = syncButtonText,
                    highlighted = false,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenSyncPlaceholder
                )
            }
        }
    }
}

@Composable
private fun OverviewMetricColumn(
    label: String,
    value: String,
    valueColor: Color
) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor
        )
    }
}

@Composable
private fun AaActionPill(
    text: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = if (highlighted) {
        MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
    } else {
        MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }
    val fg = if (highlighted) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onSurface
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = fg,
            maxLines = 1
        )
    }
}

private val expenseDateFmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

@Composable
private fun AaExpenseCard(
    expense: SplitExpenseEntity,
    currency: String,
    payerName: String,
    participantCount: Int,
    perspective: AaSplitCalculator.ExpensePerspective,
    isPendingSync: Boolean,
    onClick: () -> Unit
) {
    val perspectiveColor = when (perspective.type) {
        AaSplitCalculator.PerspectiveType.RECEIVABLE -> GREEN_RECEIVABLE
        AaSplitCalculator.PerspectiveType.PAYABLE -> ORANGE_PAYABLE
        AaSplitCalculator.PerspectiveType.SELF_PAID -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        AaSplitCalculator.PerspectiveType.NOT_INVOLVED -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    val perspectiveBg = when (perspective.type) {
        AaSplitCalculator.PerspectiveType.RECEIVABLE -> GREEN_RECEIVABLE.copy(alpha = 0.14f)
        AaSplitCalculator.PerspectiveType.PAYABLE -> ORANGE_PAYABLE.copy(alpha = 0.14f)
        else -> MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }

    MiuixSubPageCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        cornerRadius = 16.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = expense.title.ifBlank { expense.category },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val catLabel = if (expense.subCategory.isNotBlank()) {
                        "${expense.category} · ${expense.subCategory}"
                    } else {
                        expense.category
                    }
                    Text(
                        text = catLabel,
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                    if (isPendingSync) {
                        Text(
                            text = "待同步",
                            fontSize = 10.sp,
                            color = ORANGE_PAYABLE,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(ORANGE_PAYABLE.copy(alpha = 0.14f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                val modeText = AaSplitCalculator.splitModeLabel(expense.splitMode)
                val dateStr = expenseDateFmt.format(Date(expense.expenseDate))
                Text(
                    text = "${payerName}买单 · ${participantCount}人${modeText} · $dateStr",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (expense.note.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = expense.note,
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "$currency${AaSplitCalculator.formatCents(expense.totalAmount)}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = perspective.label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = perspectiveColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(perspectiveBg)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun AaSelectChip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val fg = if (selected) MiuixTheme.colorScheme.primary
    else MiuixTheme.colorScheme.onSurface
    Box(
        modifier = modifier
            .miuixDialogItemGlass(
                cornerRadius = 10.dp,
                fallbackBg = if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                else MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                highlighted = selected
            )
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.4f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
private fun AaMembersDialog(
    show: Boolean,
    members: List<LedgerMemberEntity>,
    myMemberId: String?,
    onDismiss: () -> Unit,
    onAddMember: (String) -> Unit,
    onRenameMember: (String, String) -> Unit,
    onSelectMe: (String) -> Unit,
    onRemoveMember: (LedgerMemberEntity) -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    var newName by remember { mutableStateOf("") }
    var renamingMember by remember { mutableStateOf<LedgerMemberEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }

    LaunchedEffect(show) {
        if (!show) {
            renamingMember = null
            renameInput = ""
        }
    }

    WindowBottomSheet(
        show = show,
        title = "成员管理 (${members.size})",
        onDismissRequest = onDismiss,
        endAction = {
            Text(
                text = "完成",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        HapticUtils.tap(hostView)
                        onDismiss()
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 添加成员行
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextField(
                    value = newName,
                    onValueChange = { newName = it.replace("\n", "").take(12) },
                    label = "输入新成员昵称",
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "添加",
                    onClick = {
                        val clean = newName.trim()
                        if (clean.isEmpty()) {
                            Toast.makeText(context, "请输入昵称", Toast.LENGTH_SHORT).show()
                        } else {
                            onAddMember(clean)
                            newName = ""
                        }
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary()
                )
            }

            // 重命名输入区（点击编辑按钮时展开）
            val target = renamingMember
            if (target != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .miuixDialogItemGlass(
                            cornerRadius = 12.dp,
                            fallbackBg = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        )
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextField(
                        value = renameInput,
                        onValueChange = { renameInput = it.replace("\n", "").take(12) },
                        label = "修改「${target.nickname}」的昵称",
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "确定",
                        onClick = {
                            val clean = renameInput.trim()
                            if (clean.isNotEmpty()) {
                                onRenameMember(target.memberId, clean)
                                renamingMember = null
                            }
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary()
                    )
                }
            }

            // 成员列表
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                members.forEach { m ->
                    val isMe = m.memberId == myMemberId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .miuixDialogItemGlass(
                                cornerRadius = 12.dp,
                                fallbackBg = if (isMe) MiuixTheme.colorScheme.primary.copy(alpha = 0.10f)
                                else MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                highlighted = isMe
                            )
                            .clickable { onSelectMe(m.memberId) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = m.nickname.ifBlank { "成员" },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                if (isMe) {
                                    Text(
                                        text = "当前视角(我)",
                                        fontSize = 11.sp,
                                        color = MiuixTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.15f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (!isMe) {
                                Text(
                                    text = "点击设为当前设备视角",
                                    fontSize = 11.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable {
                                    renamingMember = m
                                    renameInput = m.nickname
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Regular.Edit,
                                contentDescription = "改名",
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable { onRemoveMember(m) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Regular.Delete,
                                contentDescription = "移除",
                                tint = ORANGE_PAYABLE,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AaSettlementDialog(
    show: Boolean,
    ledgerName: String,
    currency: String,
    settlement: AaSplitCalculator.SettlementSummary,
    myMemberId: String?,
    normalLedgers: List<LedgerEntity>,
    onDismiss: () -> Unit,
    onCopySummary: (String) -> Unit,
    onTransferToPersonal: (LedgerEntity, Long, String) -> Unit
) {
    val hostView = LocalView.current
    val context = LocalContext.current

    val defaultNormal = remember(normalLedgers) {
        normalLedgers.firstOrNull { it.isDefault } ?: normalLedgers.firstOrNull()
    }
    var selectedTargetId by remember(defaultNormal) { mutableStateOf(defaultNormal?.id ?: 1L) }
    val myBalance = settlement.memberBalances.firstOrNull { it.memberId == myMemberId }
    val myShareCents = myBalance?.shareCents ?: 0L

    WindowBottomSheet(
        show = show,
        title = "AA 结算 · $ledgerName",
        onDismissRequest = onDismiss,
        endAction = {
            if (settlement.transfers.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val sb = StringBuilder()
                            sb.append("【$ledgerName AA 结算清单】\n")
                            sb.append("行程总支出：$currency${AaSplitCalculator.formatCents(settlement.totalExpenseCents)}\n")
                            settlement.transfers.forEach { t ->
                                sb.append("${t.fromName} → ${t.toName} $currency${AaSplitCalculator.formatCents(t.amountCents)}\n")
                            }
                            onCopySummary(sb.toString().trim())
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = MiuixIcons.Regular.Copy,
                        contentDescription = "复制清单",
                        tint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "复制清单",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.primary
                    )
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 成员净余额明细
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "成员收支汇总（总支出 $currency${AaSplitCalculator.formatCents(settlement.totalExpenseCents)}）",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                settlement.memberBalances.forEach { mb ->
                    val netText = when {
                        mb.netBalanceCents > 0L -> "应收 $currency${AaSplitCalculator.formatCents(mb.netBalanceCents)}"
                        mb.netBalanceCents < 0L -> "应付 $currency${AaSplitCalculator.formatCents(-mb.netBalanceCents)}"
                        else -> "已结平"
                    }
                    val netColor = when {
                        mb.netBalanceCents > 0L -> GREEN_RECEIVABLE
                        mb.netBalanceCents < 0L -> ORANGE_PAYABLE
                        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .miuixDialogItemGlass(
                                cornerRadius = 10.dp,
                                fallbackBg = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            )
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mb.nickname + if (mb.memberId == myMemberId) " (我)" else "",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "垫付 $currency${AaSplitCalculator.formatCents(mb.paidCents)} · 应摊 $currency${AaSplitCalculator.formatCents(mb.shareCents)}",
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        Text(
                            text = netText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = netColor
                        )
                    }
                }
            }

            // 2. 最少转账次数方案
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "最少转账方案 (${settlement.transfers.size} 笔)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )

                if (settlement.transfers.isEmpty()) {
                    Text(
                        text = "所有成员已结平，无需转账",
                        fontSize = 13.sp,
                        color = GREEN_RECEIVABLE,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    settlement.transfers.forEach { tr ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .miuixDialogItemGlass(
                                    cornerRadius = 10.dp,
                                    fallbackBg = MiuixTheme.colorScheme.primary.copy(alpha = 0.08f),
                                    highlighted = true
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${tr.fromName}  →  ${tr.toName}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "$currency${AaSplitCalculator.formatCents(tr.amountCents)}",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // 3. 结算并转入个人账本
            if (myShareCents > 0L && normalLedgers.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .miuixDialogItemGlass(
                            cornerRadius = 12.dp,
                            fallbackBg = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "结算并转入个人账本",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "将我的实际个人净支出 $currency${AaSplitCalculator.formatCents(myShareCents)} 生成一笔支出账单写入所选普通账本，正式计入总账本。",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        lineHeight = 17.sp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        normalLedgers.forEach { nl ->
                            AaSelectChip(
                                text = if (nl.isDefault) "${nl.name} (默认)" else nl.name,
                                selected = selectedTargetId == nl.id,
                                onClick = {
                                    HapticUtils.tap(hostView)
                                    selectedTargetId = nl.id
                                }
                            )
                        }
                    }
                    TextButton(
                        text = "转入个人账本 ($currency${AaSplitCalculator.formatCents(myShareCents)})",
                        onClick = {
                            val target = normalLedgers.firstOrNull { it.id == selectedTargetId } ?: defaultNormal
                            if (target == null) {
                                Toast.makeText(context, "未找到可用的普通账本", Toast.LENGTH_SHORT).show()
                            } else {
                                onTransferToPersonal(target, myShareCents, "旅行")
                            }
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
