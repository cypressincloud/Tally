package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.budgetapp.MainActivity
import com.example.budgetapp.R
import com.example.budgetapp.ui.AssistantManagerActivity
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Search
import top.yukonga.miuix.kmp.icon.basic.SearchCleanup
import top.yukonga.miuix.kmp.theme.MiuixTheme

interface MiuixSettingsCallbacks {
    fun onBackupAction(actionKey: String)
}

object MiuixSettingsEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity, callbacks: MiuixSettingsCallbacks) {
        val sourceBounds = CardSourceBounds.readFromIntent(activity.intent)
        CardSourceBounds.disableActivityTransition(activity, isOpen = true)
        activity.setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    activity.finish()
                    CardSourceBounds.disableActivityTransition(activity, isOpen = false)
                }
            ) { controller ->
                MiuixSettingsScreen(
                    activity = activity,
                    onBack = { controller.dismiss() },
                    callbacks = callbacks
                )
            }
        }
    }
}

@Composable
fun MiuixSettingsScreen(
    activity: ComponentActivity,
    onBack: () -> Unit,
    callbacks: MiuixSettingsCallbacks
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }

    var colorMode by remember { mutableIntStateOf(ThemeConfig.getMiuixColorMode(context)) }
    var customBgActive by remember { mutableStateOf(ThemeConfig.isMiuixCustomBgActive(context)) }
    var hideOvertime by remember { mutableStateOf(ThemeConfig.isHideOvertimeEnabled(context)) }
    var hideFinancialReport by remember { mutableStateOf(prefs.getBoolean("hide_financial_report", false)) }
    var minimalist by remember { mutableStateOf(prefs.getBoolean("minimalist_mode", false)) }
    var multiLedgerEnabled by remember {
        mutableStateOf(com.example.budgetapp.util.LedgerManager.isMultiLedgerEnabled(context))
    }
    var singleLineRemark by remember { mutableStateOf(ThemeConfig.isSingleLineRemarkEnabled(context)) }
    var hapticEnabled by remember { mutableStateOf(com.example.budgetapp.util.HapticUtils.isEnabled(context)) }
    var hapticScopeVersion by remember { mutableIntStateOf(0) }
    val hapticScopes = remember { com.example.budgetapp.util.HapticUtils.Scope.values().toList() }
    val enabledHapticScopeCount = remember(hapticScopeVersion, hapticEnabled) {
        com.example.budgetapp.util.HapticUtils.getEnabledScopeCount(context)
    }
    var demoMode by remember { mutableStateOf(com.example.budgetapp.util.DemoModeManager.isDemoMode(context)) }
    var demoSwitching by remember { mutableStateOf(false) }
    var islandEnabled by remember { mutableStateOf(com.example.budgetapp.util.HyperIslandHelper.isEnabled(context)) }
    var islandPermOk by remember { mutableStateOf(com.example.budgetapp.util.HyperIslandHelper.canPostPromoted(context)) }
    val appPrefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    var premiumActivated by remember { mutableStateOf(appPrefs.getBoolean("is_premium_activated", false)) }
    var showPremiumDialog by remember { mutableStateOf(false) }
    var pendingSaveQr by remember { mutableStateOf<Pair<Int, String>?>(null) }
    val hostView = androidx.compose.ui.platform.LocalView.current

    val displayItems = remember(hideOvertime) {
        if (hideOvertime) listOf("结余", "收入", "支出") else listOf("结余", "收入", "支出", "加班")
    }
    val quickItems = remember { listOf("进入账单详情页", "直接进入记一笔", "直接进入AI记账助手") }
    var displayMode by remember {
        mutableIntStateOf(
            appPrefs.getInt("default_record_mode", 0)
                .let { if (hideOvertime && it >= 3) 0 else it }
                .coerceIn(0, displayItems.lastIndex)
        )
    }
    var quickMode by remember {
        mutableIntStateOf(appPrefs.getInt("quick_record_mode", 0).coerceIn(0, quickItems.lastIndex))
    }

    val refreshRootSummary: () -> Unit = {
        colorMode = ThemeConfig.getMiuixColorMode(context)
        customBgActive = ThemeConfig.isMiuixCustomBgActive(context)
        hapticEnabled = com.example.budgetapp.util.HapticUtils.isEnabled(context)
        hideOvertime = ThemeConfig.isHideOvertimeEnabled(context)
        hideFinancialReport = prefs.getBoolean("hide_financial_report", false)
        minimalist = prefs.getBoolean("minimalist_mode", false)
        singleLineRemark = ThemeConfig.isSingleLineRemarkEnabled(context)
        multiLedgerEnabled = com.example.budgetapp.util.LedgerManager.isMultiLedgerEnabled(context)
        demoMode = com.example.budgetapp.util.DemoModeManager.isDemoMode(context)
        premiumActivated = appPrefs.getBoolean("is_premium_activated", false)
        islandEnabled = com.example.budgetapp.util.HyperIslandHelper.isEnabled(context)
        islandPermOk = com.example.budgetapp.util.HyperIslandHelper.canPostPromoted(context)
        hapticScopeVersion++
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshRootSummary()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val colorModeLabel = ThemeConfig.MIUIX_COLOR_MODE_LABELS.getOrElse(colorMode) { "跟随系统" }
    LaunchedEffect(Unit) {
        if (!appPrefs.getBoolean("is_premium_activated", false)) {
            showPremiumDialog = true
        }
    }
    val navState = rememberMiuixNavStackState<MiuixSettingsRoute>(MiuixSettingsRoute.Root)
    val financeViewModel = remember(activity) {
        ViewModelProvider(activity)[FinanceViewModel::class.java]
    }

    CompositionLocalProvider(
        LocalMiuixSettingsNavigator provides { route -> navState.push(route) }
    ) {
        MiuixNavStackHost(
            state = navState,
            onPoppedToRoot = {
                refreshRootSummary()
                if (!appPrefs.getBoolean("is_premium_activated", false)) {
                    showPremiumDialog = true
                }
            }
        ) { route ->
            val popPage: () -> Unit = {
                if (!navState.pop()) {
                    onBack()
                }
            }
            when (route) {
                MiuixSettingsRoute.Root -> key(customBgActive) {
                    var showMultiLedgerHintDialog by remember { mutableStateOf(false) }
                    var isSearchActive by remember { mutableStateOf(false) }
                    var searchQuery by remember { mutableStateOf("") }
                    var restingSearchTopInWindow by remember { mutableStateOf(0f) }
                    var searchAnimProgress by remember { mutableStateOf(0f) }

                    val searchItems = remember(hideOvertime, minimalist, multiLedgerEnabled) {
                        buildSettingsSearchItems(
                            hideOvertime = hideOvertime,
                            multiLedgerEnabled = multiLedgerEnabled,
                            onNavigate = { target -> navState.push(target) },
                            onOpenAssistant = { context.startActivity(Intent(context, AssistantManagerActivity::class.java)) },
                            onOpenA11yRules = { MiuixA11yRuleManagerActivity.start(context) },
                            onOpenDuplicateCleanup = { MiuixDuplicateCleanupActivity.start(context) },
                            onOpenOnboarding = { MiuixOnboardingActivity.start(context, fromSettings = true) },
                            onOpenOrEnableMultiLedger = {
                                if (multiLedgerEnabled) {
                                    MiuixLedgerManagerActivity.start(context)
                                } else {
                                    multiLedgerEnabled = true
                                    com.example.budgetapp.util.LedgerManager.setMultiLedgerEnabled(context, true)
                                    showMultiLedgerHintDialog = true
                                }
                            }
                        )
                    }

                    val filteredResults = remember(searchQuery, searchItems) {
                        val q = searchQuery.trim()
                        if (q.isEmpty()) emptyList()
                        else searchItems
                            .mapNotNull { item ->
                                val score = fuzzyMatchSettingScore(q, item)
                                if (score > 0) item to score else null
                            }
                            .sortedByDescending { it.second }
                            .map { it.first }
                    }

                    Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationY = -44.dp.toPx() * searchAnimProgress
                                alpha = (1f - searchAnimProgress * 1.25f).coerceIn(0f, 1f)
                            }
                    ) {
                    MiuixAdaptiveScaffold(
                        title = "设置",
                        onBack = onBack,
                        colorMode = colorMode
                    ) { paddingValues, listState ->
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = paddingValues.calculateTopPadding() + 6.dp,
                                bottom = paddingValues.calculateBottomPadding() + 16.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item(key = "settings_search_bar") {
                                MiuixSettingsSearchBarPlaceholder(
                                    onActivate = {
                                        HapticUtils.tap(hostView)
                                        isSearchActive = true
                                    },
                                    onPositionedTopInWindow = { y ->
                                        if (!isSearchActive) restingSearchTopInWindow = y
                                    },
                                    hiddenForSearch = isSearchActive
                                )
                            }

                                item {
                                    SmallTitle(text = "外观与体验")
                                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                        SuperArrow(
                                            title = "主题设置",
                                            summary = if (customBgActive) "$colorModeLabel · 自定义背景" else colorModeLabel,
                                            onClick = { navState.push(MiuixSettingsRoute.ThemeSettings) }
                                        )
                                        SuperArrow(
                                            title = "界面与交互习惯",
                                            summary = buildString {
                                                append("默认显示、快捷按钮、显示简化")
                                                if (minimalist) append(" · 极简已开")
                                            },
                                            onClick = { navState.push(MiuixSettingsRoute.DisplayInteraction) }
                                        )
                                        SuperArrow(
                                            title = "应用默认页面设置",
                                            onClick = { navState.push(MiuixSettingsRoute.DefaultPage) }
                                        )
                                        SuperArrow(
                                            title = "振动设置",
                                            summary = if (hapticEnabled) "已开启 · $enabledHapticScopeCount/${hapticScopes.size} 类控件" else "已关闭",
                                            onClick = { navState.push(MiuixSettingsRoute.HapticSettings) }
                                        )
                                        if (com.example.budgetapp.util.HyperIslandHelper.isSupported()) {
                                            SuperArrow(
                                                title = "超级岛提醒",
                                                summary = when {
                                                    !islandEnabled -> "已关闭"
                                                    islandPermOk -> "已开启 · 已就绪"
                                                    else -> "已开启 · 待授权"
                                                },
                                                onClick = { navState.push(MiuixSettingsRoute.HyperIslandSettings) }
                                            )
                                        }
                                    }
                                }

                                item {
                                    SmallTitle(text = "核心记账")
                                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                        SuperArrow(
                                            title = "多账本设置",
                                            summary = if (multiLedgerEnabled) "已开启 · 再点「记账」快切，长按管理" else "已关闭",
                                            onClick = { navState.push(MiuixSettingsRoute.MultiLedgerSettings) }
                                        )
                                        SuperArrow(
                                            title = "分类预设设置",
                                            onClick = { navState.push(MiuixSettingsRoute.CategorySettings) }
                                        )
                                        SuperArrow(
                                            title = "标签管理设置",
                                            summary = "管理常用 #场景标签、重命名与查看标签账单",
                                            onClick = { navState.push(MiuixSettingsRoute.TagManagement) }
                                        )
                                        SuperArrow(
                                            title = "预算管理设置",
                                            onClick = { navState.push(MiuixSettingsRoute.BudgetManagement) }
                                        )
                                        SuperArrow(
                                            title = "资产设置",
                                            onClick = { navState.push(MiuixSettingsRoute.AutoAsset) }
                                        )
                                        SuperArrow(
                                            title = "周期记账设置",
                                            onClick = { navState.push(MiuixSettingsRoute.RecurringTransaction) }
                                        )
                                        SuperArrow(
                                            title = "自动续费设置",
                                            onClick = { navState.push(MiuixSettingsRoute.AutoRenewal) }
                                        )
                                        SuperArrow(
                                            title = "货币单位设置",
                                            onClick = { navState.push(MiuixSettingsRoute.CurrencySettings) }
                                        )
                                        if (!hideOvertime) {
                                            SuperArrow(
                                                title = "加班薪资标准",
                                                onClick = { navState.push(MiuixSettingsRoute.OvertimeSettings) }
                                            )
                                        }
                                    }
                                }

                                item {
                                    SmallTitle(text = "智能与自动化")
                                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                        SuperArrow(
                                            title = "记账助手设置",
                                            onClick = { context.startActivity(Intent(context, AssistantManagerActivity::class.java)) }
                                        )
                                        SuperArrow(
                                            title = "AI 记账配置",
                                            onClick = { navState.push(MiuixSettingsRoute.AiSetting) }
                                        )
                                        SuperArrow(
                                            title = "无障碍规则管理",
                                            summary = "自定义应用页面触发条件、节点提取与规则集导入导出",
                                            onClick = { MiuixA11yRuleManagerActivity.start(context) }
                                        )
                                        SuperArrow(
                                            title = "防重复记账与清理",
                                            summary = "跨通道智能合并、手动防重提醒与历史重复清理",
                                            onClick = { MiuixDuplicateCleanupActivity.start(context) }
                                        )
                                        SuperArrow(
                                            title = "日志",
                                            onClick = { navState.push(MiuixSettingsRoute.AutoTrackLog) }
                                        )
                                    }
                                }

                                item {
                                    SmallTitle(text = "数据与安全")
                                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                        SuperArrow(
                                            title = "WebDAV 云端备份",
                                            onClick = { navState.push(MiuixSettingsRoute.WebdavSettings) }
                                        )
                                        SuperArrow(
                                            title = "数据备份与恢复",
                                            onClick = { navState.push(MiuixSettingsRoute.BackupRestore) }
                                        )
                                        SuperArrow(
                                            title = "照片备注设置",
                                            onClick = { navState.push(MiuixSettingsRoute.PhotoBackup) }
                                        )
                                        SuperArrow(
                                            title = "密码与生物识别",
                                            onClick = { navState.push(MiuixSettingsRoute.SecuritySettings) }
                                        )
                                        SuperArrow(
                                            title = "演示数据",
                                            summary = if (demoMode) "演示中（点击管理或退出）" else "已关闭",
                                            onClick = { navState.push(MiuixSettingsRoute.DemoModeSettings) }
                                        )
                                    }
                                }

                                item {
                                    SmallTitle(text = "其他")
                                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                        SuperArrow(
                                            title = "新手引导",
                                            summary = "重新查看功能介绍、手势速查与初始配置",
                                            onClick = { MiuixOnboardingActivity.start(context, fromSettings = true) }
                                        )
                                        SuperArrow(
                                            title = "关于",
                                            onClick = { navState.push(MiuixSettingsRoute.About) }
                                        )
                                    }
                                }
                        }

                        WindowDialog(
                            show = showMultiLedgerHintDialog,
                            title = "已开启多账本",
                            summary = "长按底部导航栏「记账」图标，即可随时切换或管理账本。现在去管理账本吗？",
                            onDismissRequest = { showMultiLedgerHintDialog = false }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TextButton(
                                    text = "知道了",
                                    onClick = { showMultiLedgerHintDialog = false },
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    text = "去管理账本",
                                    onClick = {
                                        showMultiLedgerHintDialog = false
                                        MiuixLedgerManagerActivity.start(context)
                                    },
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // Miuix 高级设置激活弹窗（诚信付款支持）
                        WindowDialog(
                            show = showPremiumDialog && !premiumActivated,
                            title = "激活高级设置",
                            summary = "柏芸记账采取诚信付款方式，打赏任意金额即可激活高级设置。您也可以先体验，若觉得软件不错，后续可在设置页面的“捐赠支持”中补票。柏芸记账是纯本地项目，不设检测逻辑，不绑定账号系统。使用柏芸记账前请查看用户须知。",
                            onDismissRequest = {
                                showPremiumDialog = false
                                if (!premiumActivated) {
                                    onBack()
                                }
                            }
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable {
                                                HapticUtils.tap(hostView)
                                                pendingSaveQr = R.drawable.pay to "alipay_qr"
                                            }
                                            .padding(6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Image(
                                            painter = painterResource(id = R.drawable.pay),
                                            contentDescription = "支付宝打赏二维码",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .size(124.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "支付宝",
                                            fontSize = 12.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable {
                                                HapticUtils.tap(hostView)
                                                pendingSaveQr = R.drawable.wechat to "wechat_qr"
                                            }
                                            .padding(6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Image(
                                            painter = painterResource(id = R.drawable.wechat),
                                            contentDescription = "微信打赏二维码",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .size(124.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "微信支付",
                                            fontSize = 12.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                }
                                Text(
                                    text = "点击二维码保存到相册",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    textAlign = TextAlign.Center
                                )
                                TextButton(
                                    text = "用户须知",
                                    onClick = {
                                        HapticUtils.tap(hostView)
                                        showPremiumDialog = false
                                        navState.push(MiuixSettingsRoute.UserNotice)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                TextButton(
                                    text = "我已诚信付款",
                                    onClick = {
                                        HapticUtils.confirm(hostView)
                                        appPrefs.edit().putBoolean("is_premium_activated", true).apply()
                                        premiumActivated = true
                                        showPremiumDialog = false
                                        Toast.makeText(context, "高级设置已激活，感谢支持", Toast.LENGTH_SHORT).show()
                                    },
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        WindowDialog(
                            show = pendingSaveQr != null,
                            title = "保存二维码",
                            summary = "是否将该收款二维码保存到系统相册？",
                            onDismissRequest = { pendingSaveQr = null }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TextButton(
                                    text = "取消",
                                    onClick = { pendingSaveQr = null },
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    text = "保存",
                                    onClick = {
                                        val target = pendingSaveQr
                                        pendingSaveQr = null
                                        if (target != null) {
                                            try {
                                                val drawable = ContextCompat.getDrawable(context, target.first)
                                                val bitmap = if (drawable is android.graphics.drawable.BitmapDrawable) {
                                                    drawable.bitmap
                                                } else if (drawable != null) {
                                                    val bmp = android.graphics.Bitmap.createBitmap(
                                                        drawable.intrinsicWidth.coerceAtLeast(1),
                                                        drawable.intrinsicHeight.coerceAtLeast(1),
                                                        android.graphics.Bitmap.Config.ARGB_8888
                                                    )
                                                    val c = android.graphics.Canvas(bmp)
                                                    drawable.setBounds(0, 0, c.width, c.height)
                                                    drawable.draw(c)
                                                    bmp
                                                } else null
                                                if (bitmap != null) {
                                                    val values = android.content.ContentValues().apply {
                                                        put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "${target.second}_${System.currentTimeMillis()}.png")
                                                        put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
                                                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                                                            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/柏芸记账")
                                                        }
                                                    }
                                                    val uri = context.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                                                    if (uri != null) {
                                                        context.contentResolver.openOutputStream(uri)?.use { out ->
                                                            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                                                        }
                                                        HapticUtils.confirm(hostView)
                                                        Toast.makeText(context, "二维码已保存到相册", Toast.LENGTH_SHORT).show()
                                                    } else {
                                                        Toast.makeText(context, "保存失败", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            } catch (_: Exception) {
                                                Toast.makeText(context, "保存失败", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    }
                    if (isSearchActive) {
                        MiuixSettingsFocusedSearchOverlay(
                            restingTopInWindow = restingSearchTopInWindow,
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            results = filteredResults,
                            onProgressChange = { searchAnimProgress = it },
                            onDismissFinished = {
                                searchAnimProgress = 0f
                                isSearchActive = false
                                searchQuery = ""
                            }
                        )
                    }
                    }
                }

                MiuixSettingsRoute.ThemeSettings -> MiuixThemeSettingsScreen(
                    onBack = popPage,
                    onSwitchOutOfMiuix = {
                        val intent = Intent(activity, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        }
                        activity.startActivity(intent)
                        activity.finish()
                    }
                )
                MiuixSettingsRoute.DisplayInteraction -> MiuixDisplayInteractionPage(
                    onBack = {
                        refreshRootSummary()
                        popPage()
                    }
                )
                MiuixSettingsRoute.DefaultPage -> MiuixDefaultPageScreen(onBack = popPage)
                MiuixSettingsRoute.HapticSettings -> MiuixHapticSettingsPage(
                    onBack = {
                        refreshRootSummary()
                        popPage()
                    }
                )
                MiuixSettingsRoute.HyperIslandSettings -> MiuixHyperIslandSettingsPage(
                    onBack = {
                        refreshRootSummary()
                        popPage()
                    }
                )
                MiuixSettingsRoute.MultiLedgerSettings -> MiuixMultiLedgerSettingsPage(
                    onBack = {
                        refreshRootSummary()
                        popPage()
                    }
                )
                MiuixSettingsRoute.DemoModeSettings -> MiuixDemoModeSettingsPage(
                    onBack = {
                        refreshRootSummary()
                        popPage()
                    }
                )
                MiuixSettingsRoute.CategorySettings -> MiuixCategorySettingsScreen(onBack = popPage)
                MiuixSettingsRoute.TagManagement -> MiuixTagManagementScreen(
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                MiuixSettingsRoute.BudgetManagement -> MiuixBudgetManagementScreen(onBack = popPage)
                MiuixSettingsRoute.AutoAsset -> MiuixAutoAssetScreen(onBack = popPage)
                MiuixSettingsRoute.AssetCategorySettings -> MiuixAssetCategorySettingsScreen(onBack = popPage)
                MiuixSettingsRoute.CurrencySettings -> MiuixCurrencySettingsScreen(onBack = popPage)
                MiuixSettingsRoute.RecurringTransaction -> MiuixRecurringTransactionScreen(
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                MiuixSettingsRoute.AutoRenewal -> MiuixAutoRenewalScreen(onBack = popPage)
                MiuixSettingsRoute.OvertimeSettings -> MiuixOvertimeSettingsPage(onBack = popPage)
                MiuixSettingsRoute.AiSetting -> MiuixAiSettingScreen(onBack = popPage)
                is MiuixSettingsRoute.AiModelManager -> MiuixAiModelManagerScreen(
                    modelType = route.modelType,
                    onBack = popPage
                )
                MiuixSettingsRoute.AiCategoryRule -> MiuixAiCategoryRuleScreen(onBack = popPage)
                MiuixSettingsRoute.AiGuide -> MiuixAiGuideScreen(onBack = popPage)
                MiuixSettingsRoute.AutoTrackLog -> MiuixAutoTrackLogScreen(
                    activity = activity,
                    onBack = popPage
                )
                MiuixSettingsRoute.BackupRestore -> MiuixBackupRestorePage(
                    onBack = popPage,
                    onAction = { key -> callbacks.onBackupAction(key) }
                )
                MiuixSettingsRoute.WebdavSettings -> MiuixWebdavScreen(
                    activity = activity,
                    onBack = popPage
                )
                MiuixSettingsRoute.PhotoBackup -> MiuixPhotoBackupHost(onBack = popPage)
                MiuixSettingsRoute.SecuritySettings -> MiuixSecurityHost(
                    activity = activity,
                    onBack = popPage
                )
                MiuixSettingsRoute.About -> MiuixAboutScreen(
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                MiuixSettingsRoute.UserNotice -> MiuixUserNoticeScreen(onBack = popPage)
                MiuixSettingsRoute.PrivacyPolicy -> MiuixPrivacyPolicyScreen(onBack = popPage)
                MiuixSettingsRoute.OpenSourceLicense -> MiuixOpenSourceLicenseScreen(onBack = popPage)
                MiuixSettingsRoute.Donate -> MiuixDonateScreen(onBack = popPage)
                MiuixSettingsRoute.KeywordSetting -> MiuixKeywordSettingScreen(onBack = popPage)
            }
        }
    }
}

@Composable
private fun MiuixPhotoBackupHost(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }
    var pathText by remember {
        mutableStateOf(
            MiuixPhotoBackupEntry.resolveDisplayPath(context, prefs.getString("photo_backup_uri", "") ?: "")
        )
    }
    val openDocTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            prefs.edit().putString("photo_backup_uri", uri.toString()).apply()
            pathText = MiuixPhotoBackupEntry.resolveDisplayPath(context, uri.toString())
            Toast.makeText(context, "路径已设置", Toast.LENGTH_SHORT).show()
        }
    }
    MiuixPhotoBackupScreen(
        pathText = pathText,
        onPickFolder = { openDocTreeLauncher.launch(null) },
        onBack = onBack
    )
}

@Composable
private fun MiuixSecurityHost(activity: ComponentActivity, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }
    val biometricState = remember { mutableStateOf(prefs.getBoolean("biometric_enabled", false)) }

    val requestEnableBiometric: () -> Unit = {
        val biometricManager = BiometricManager.from(context)
        val status = biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        val hostActivity = activity as? FragmentActivity
        if (status == BiometricManager.BIOMETRIC_SUCCESS && hostActivity != null) {
            val executor = ContextCompat.getMainExecutor(context)
            val biometricPrompt = BiometricPrompt(
                hostActivity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        super.onAuthenticationError(errorCode, errString)
                        Toast.makeText(context.applicationContext, "验证错误: $errString", Toast.LENGTH_SHORT).show()
                        biometricState.value = false
                    }

                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        prefs.edit().putBoolean("biometric_enabled", true).apply()
                        Toast.makeText(context.applicationContext, "指纹验证成功，已开启", Toast.LENGTH_SHORT).show()
                        biometricState.value = true
                    }

                    override fun onAuthenticationFailed() {
                        super.onAuthenticationFailed()
                        Toast.makeText(context.applicationContext, "验证失败，请重试", Toast.LENGTH_SHORT).show()
                        biometricState.value = false
                    }
                }
            )
            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("验证指纹")
                .setSubtitle("请验证以开启生物识别登录功能")
                .setNegativeButtonText("取 消")
                .build()
            biometricPrompt.authenticate(promptInfo)
        } else {
            Toast.makeText(context, "设备不支持或未录入指纹识别", Toast.LENGTH_LONG).show()
            biometricState.value = false
        }
    }

    MiuixSecurityScreen(
        biometricState = biometricState,
        onRequestEnableBiometric = requestEnableBiometric,
        onBack = onBack
    )
}

@Composable
private fun MiuixHapticSettingsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val hostView = androidx.compose.ui.platform.LocalView.current
    var globalEnabled by remember { mutableStateOf(com.example.budgetapp.util.HapticUtils.isEnabled(context)) }
    var scopeVersion by remember { mutableIntStateOf(0) }
    val scopes = remember { com.example.budgetapp.util.HapticUtils.Scope.values().toList() }
    val enabledCount = remember(scopeVersion, globalEnabled) {
        com.example.budgetapp.util.HapticUtils.getEnabledScopeCount(context)
    }

    MiuixAdaptiveScaffold(
        title = "振动设置",
        onBack = onBack
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "总开关")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "开启振动反馈",
                        summary = if (globalEnabled) "已开启 $enabledCount/${scopes.size} 类控件触感反馈" else "已关闭全部触感反馈",
                        checked = globalEnabled,
                        onCheckedChange = { checked ->
                            globalEnabled = checked
                            com.example.budgetapp.util.HapticUtils.setEnabled(context, checked)
                            if (checked) {
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, true)
                            }
                        }
                    )
                }
            }

            if (globalEnabled) {
                item {
                    SmallTitle(text = "按控件细分")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        scopes.forEach { scope ->
                            val checked = remember(scopeVersion, scope) {
                                com.example.budgetapp.util.HapticUtils.isScopeFlagEnabled(context, scope)
                            }
                            SuperSwitch(
                                title = scope.title,
                                summary = scope.summary,
                                checked = checked,
                                onCheckedChange = { enabled ->
                                    com.example.budgetapp.util.HapticUtils.setScopeEnabled(context, scope, enabled)
                                    scopeVersion++
                                    if (enabled) {
                                        com.example.budgetapp.util.HapticUtils.preview(hostView, scope)
                                    }
                                }
                            )
                        }
                    }
                }

                item {
                    TextButton(
                        text = if (enabledCount == scopes.size) "全部关闭" else "全部开启",
                        onClick = {
                            val target = enabledCount != scopes.size
                            scopes.forEach { s ->
                                com.example.budgetapp.util.HapticUtils.setScopeEnabled(context, s, target)
                            }
                            scopeVersion++
                            if (target) {
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, true)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MiuixHyperIslandSettingsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var islandEnabled by remember {
        mutableStateOf(com.example.budgetapp.util.HyperIslandHelper.isEnabled(context))
    }
    var islandPermOk by remember {
        mutableStateOf(com.example.budgetapp.util.HyperIslandHelper.canPostPromoted(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                islandPermOk = com.example.budgetapp.util.HyperIslandHelper.canPostPromoted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    MiuixAdaptiveScaffold(
        title = "超级岛提醒",
        onBack = onBack
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "总开关")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "超级岛记账提醒",
                        summary = when {
                            !islandEnabled -> "已关闭 · 使用悬浮/系统 Toast 提醒"
                            islandPermOk -> "已就绪 · 记账结果与识图进度在顶部超级岛展示"
                            else -> "待授权 · 需在系统设置中开启通知与实时通知权限"
                        },
                        checked = islandEnabled,
                        onCheckedChange = { checked ->
                            islandEnabled = checked
                            com.example.budgetapp.util.HyperIslandHelper.setEnabled(context, checked)
                            if (checked && !com.example.budgetapp.util.HyperIslandHelper.canPostPromoted(context)) {
                                com.example.budgetapp.util.HyperIslandHelper.openPermissionSettings(context)
                            }
                        }
                    )
                }
            }

            if (islandEnabled) {
                item {
                    SmallTitle(text = "权限与体验")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperArrow(
                            title = if (islandPermOk) "实时通知权限" else "去开启实时通知权限",
                            summary = if (islandPermOk) "已授权 · 点击可前往系统设置管理" else "开启后记账成功与 AI 识图将自动上岛",
                            onClick = {
                                com.example.budgetapp.util.HyperIslandHelper.openPermissionSettings(context)
                            }
                        )
                        SuperArrow(
                            title = "预览超级岛效果",
                            summary = "发送一条模拟“识图 → 入账”胶囊体验上岛效果",
                            onClick = {
                                val permNow = com.example.budgetapp.util.HyperIslandHelper.canPostPromoted(context)
                                islandPermOk = permNow
                                if (!permNow) {
                                    com.example.budgetapp.util.HyperIslandHelper.openPermissionSettings(context)
                                } else {
                                    com.example.budgetapp.util.BookkeepingToastHelper.showMessage(
                                        context,
                                        "请上滑返回桌面查看顶部超级岛效果"
                                    )
                                    val previewHandler = android.os.Handler(android.os.Looper.getMainLooper())
                                    previewHandler.postDelayed({
                                        com.example.budgetapp.util.HyperIslandHelper.showProgress(
                                            context,
                                            "识别中",
                                            "AI 截屏识图中…",
                                            "正在识别订单截图"
                                        )
                                    }, 1600L)
                                    previewHandler.postDelayed({
                                        com.example.budgetapp.util.HyperIslandHelper.showBookkeepingResultForPreview(
                                            context,
                                            "截屏记账",
                                            0,
                                            16.04,
                                            "餐饮",
                                            "午餐",
                                            "军哥烧鹅"
                                        )
                                    }, 3600L)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
