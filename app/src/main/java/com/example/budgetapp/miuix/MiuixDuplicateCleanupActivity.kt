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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.util.TransactionDedupEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.extra.WindowDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 防重复记账保护与历史重复账单扫描清理页（Miuix 风格）。
 */
class MiuixDuplicateCleanupActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixViewStyler.applySystemBars(this)

        setContent {
            MiuixDuplicateCleanupScreen(onBack = { finish() })
        }
    }

    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixDuplicateCleanupActivity::class.java))
        }
    }
}

@Composable
private fun MiuixDuplicateCleanupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val currencySymbol = remember {
        if (prefs.getBoolean("enable_currency", false)) {
            prefs.getString("default_currency_symbol", "¥") ?: "¥"
        } else ""
    }

    // 第一道防线配置状态
    var dedupEnabled by remember { mutableStateOf(TransactionDedupEngine.isDedupEnabled(context)) }
    var manualPromptEnabled by remember { mutableStateOf(TransactionDedupEngine.isManualPromptEnabled(context)) }
    val windowMinuteOptions = remember { listOf(1, 2, 3, 5, 10) }
    val windowOptionLabels = remember { windowMinuteOptions.map { "${it} 分钟内" } }
    var selectedWindowIdx by remember {
        val cur = TransactionDedupEngine.getAutoWindowMinutes(context)
        val idx = windowMinuteOptions.indexOf(cur).takeIf { it >= 0 } ?: 2
        mutableIntStateOf(idx)
    }

    // 扫描筛选条件
    val rangeLabels = remember { listOf("近 30 天", "近 90 天", "全部") }
    val rangeDaysList = remember { listOf(30, 90, 0) }
    var rangeTab by remember { mutableIntStateOf(0) }

    val scanWindowLabels = remember { listOf("5 分钟内", "1 小时内", "同一天") }
    val scanWindowMillisList = remember {
        listOf(5L * 60_000L, 60L * 60_000L, TransactionDedupEngine.WINDOW_SAME_DAY)
    }
    var scanWindowTab by remember { mutableIntStateOf(0) }

    var isScanning by remember { mutableStateOf(true) }
    var isCleaning by remember { mutableStateOf(false) }
    var groups by remember { mutableStateOf<List<TransactionDedupEngine.DuplicateGroup>>(emptyList()) }
    var assetNameMap by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    // txId -> true 表示标记为「待清理」，false 表示「保留」
    val deleteMarks = remember { mutableStateMapOf<Int, Boolean>() }
    var showConfirmDialog by remember { mutableStateOf(false) }
    var scanTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(rangeTab, scanWindowTab, scanTrigger) {
        isScanning = true
        val (scanned, assets) = withContext(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(context.applicationContext)
            val assetMap = db.assetAccountDao().getAllAssetsSync().orEmpty()
                .associate { it.id to (it.name ?: "") }
            val result = TransactionDedupEngine.scanDuplicateGroupsSync(
                context = context,
                rangeDays = rangeDaysList[rangeTab],
                windowMillis = scanWindowMillisList[scanWindowTab]
            )
            result to assetMap
        }
        groups = scanned
        assetNameMap = assets
        deleteMarks.clear()
        for (g in scanned) {
            for (tx in g.transactions) {
                deleteMarks[tx.id] = (tx.id != g.recommendedKeepId)
            }
        }
        isScanning = false
    }

    val selectedToDelete = remember(groups, deleteMarks.toMap()) {
        groups.flatMap { it.transactions }.filter { deleteMarks[it.id] == true }
    }

    val expenseColor = if (isDark) Color(0xFF34D399) else Color(0xFF1EB57A)
    val incomeColor = if (isDark) Color(0xFFF87171) else Color(0xFFE95353)
    val keepBadgeBg = if (isDark) Color(0x2E34D399) else Color(0x1E1EB57A)
    val deleteBadgeBg = if (isDark) Color(0x33F87171) else Color(0x20EF4444)
    val timeFormat = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA) }

    MiuixAdaptiveScaffold(
        title = "防重复记账与清理",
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
                    bottom = contentPadding.calculateBottomPadding() + if (selectedToDelete.isNotEmpty()) 88.dp else 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            item {
                SmallTitle(text = "实时防重复保护")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "开启防重复记账保护",
                        summary = "无障碍、小米钱包、小爱等自动通道命中重复时智能合并字段，不重复扣款",
                        checked = dedupEnabled,
                        onCheckedChange = {
                            dedupEnabled = it
                            TransactionDedupEngine.setDedupEnabled(context, it)
                        }
                    )
                    if (dedupEnabled) {
                        SuperDropdown(
                            title = "自动通道合并时间窗",
                            summary = "此时间内同类型同金额账单自动合并",
                            items = windowOptionLabels,
                            selectedIndex = selectedWindowIdx,
                            onSelectedIndexChange = { idx ->
                                selectedWindowIdx = idx
                                TransactionDedupEngine.setAutoWindowMinutes(context, windowMinuteOptions[idx])
                            }
                        )
                        SuperSwitch(
                            title = "手动记账防重提醒",
                            summary = "手动保存前若近期有同金额账单则弹窗确认，不误杀连续消费",
                            checked = manualPromptEnabled,
                            onCheckedChange = {
                                manualPromptEnabled = it
                                TransactionDedupEngine.setManualPromptEnabled(context, it)
                            }
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                SmallTitle(text = "历史重复账单扫描")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "扫描范围",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Text(
                                text = if (isScanning) {
                                    "扫描中..."
                                } else if (groups.isEmpty()) {
                                    "未发现重复"
                                } else {
                                    "共 ${groups.size} 组 · 待清理 ${selectedToDelete.size} 笔"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.primary
                            )
                        }
                        MiuixSlidingTabRow(
                            tabs = rangeLabels,
                            selectedTabIndex = rangeTab,
                            onTabSelected = { rangeTab = it }
                        )
                        Text(
                            text = "判定时间窗",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        MiuixSlidingTabRow(
                            tabs = scanWindowLabels,
                            selectedTabIndex = scanWindowTab,
                            onTabSelected = { scanWindowTab = it }
                        )
                    }
                }
            }

            if (!isScanning && groups.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "当前范围内没有发现重复账单",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "可以放宽「扫描范围」或将判定窗切到「同一天」再次排查",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                items(groups, key = { it.groupKey }) { group ->
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${if (group.type == 1) "收入" else "支出"} ${String.format(Locale.CHINA, "%s%.2f", currencySymbol, group.amount)}",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (group.type == 1) incomeColor else expenseColor
                                )
                                Text(
                                    text = "疑似重复 ${group.transactions.size} 笔 · 点击切换保留",
                                    fontSize = 11.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }

                            group.transactions.forEachIndexed { idx, tx ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        thickness = 0.5.dp
                                    )
                                }
                                val markedDelete = deleteMarks[tx.id] == true
                                val catTitle = if (!tx.subCategory.isNullOrBlank()) {
                                    "${tx.category} · ${tx.subCategory}"
                                } else {
                                    tx.category ?: "默认"
                                }
                                val detailText = listOfNotNull(
                                    tx.remark?.takeIf { it.isNotBlank() },
                                    tx.note?.takeIf { it.isNotBlank() },
                                    assetNameMap[tx.assetId]?.takeIf { it.isNotBlank() }
                                ).distinct().joinToString(" · ")

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            deleteMarks[tx.id] = !markedDelete
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = catTitle,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MiuixTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (tx.id == group.recommendedKeepId) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "信息最全",
                                                    fontSize = 10.sp,
                                                    color = expenseColor,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(keepBadgeBg)
                                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = timeFormat.format(Date(tx.date)) +
                                                if (detailText.isNotEmpty()) "  $detailText" else "",
                                            fontSize = 11.5.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (markedDelete) "待清理" else "保留",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (markedDelete) incomeColor else expenseColor,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(if (markedDelete) deleteBadgeBg else keepBadgeBg)
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

            if (selectedToDelete.isNotEmpty()) {
                val isCustomBg = ThemeConfig.isMiuixCustomBgActive(context)
                val btnShape = RoundedCornerShape(18.dp)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    if (isCustomBg) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .miuixLiveGlass(
                                    cornerRadius = 18.dp,
                                    blurRadiusDp = 26f
                                )
                                .clip(btnShape)
                                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.34f))
                                .clickable(enabled = !isCleaning) { showConfirmDialog = true }
                                .padding(vertical = 15.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isCleaning) "正在清理..." else "一键清理 ${selectedToDelete.size} 笔重复账单",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    } else {
                        TextButton(
                            text = if (isCleaning) "正在清理..." else "一键清理 ${selectedToDelete.size} 笔重复账单",
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            enabled = !isCleaning,
                            onClick = { showConfirmDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    WindowDialog(
        show = showConfirmDialog,
        title = "确认清理重复账单",
        summary = "将删除已标记的 ${selectedToDelete.size} 笔重复账单，并自动把关联资产账户多扣/多加的余额精确回滚，此操作不可撤销。",
        onDismissRequest = { showConfirmDialog = false }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(
                text = "取消",
                onClick = { showConfirmDialog = false },
                modifier = Modifier.weight(1f)
            )
            TextButton(
                text = "确认清理",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    showConfirmDialog = false
                    isCleaning = true
                    val batch = selectedToDelete.toList()
                    scope.launch {
                        val count = withContext(Dispatchers.IO) {
                            TransactionDedupEngine.deleteDuplicatesAndRollbackSync(context, batch)
                        }
                        isCleaning = false
                        Toast.makeText(context, "已清理 $count 笔重复账单并回滚余额", Toast.LENGTH_SHORT).show()
                        scanTrigger++
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}
