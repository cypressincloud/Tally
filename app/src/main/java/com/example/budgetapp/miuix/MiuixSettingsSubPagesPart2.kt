package com.example.budgetapp.miuix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.ui.AssetCategorySettingsActivity
import com.example.budgetapp.util.AutoAssetManager
import com.example.budgetapp.util.AutoTrackLogManager
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.KeywordManager
import com.example.budgetapp.util.ThemeConfig
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.FloatingActionButton
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme

// =====================================================================
// 1. AutoAssetActivity (资产设置)
// =====================================================================
object MiuixAutoAssetEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixAutoAssetScreen(onBack = { activity.finish() })
        }
    }
}

@Composable
internal fun MiuixAutoAssetScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val navigator = LocalMiuixSettingsNavigator.current
    val displayPrefs = remember { context.getSharedPreferences("asset_display_prefs", Context.MODE_PRIVATE) }

    var autoEnabled by remember { mutableStateOf(AutoAssetManager.isEnabled(context)) }
    var showAllAssets by remember { mutableStateOf(displayPrefs.getBoolean("show_all_assets_in_total", false)) }
    var rules by remember { mutableStateOf(AutoAssetManager.getRules(context)) }
    var assets by remember { mutableStateOf<List<AssetAccount>>(emptyList()) }

    val supportedApps = remember { KeywordManager.getSupportedApps().entries.toList() }
    val appNameMap = remember { KeywordManager.getSupportedApps() }
    val assetNameMap = remember(assets) { assets.associate { it.id to it.name } }

    var showDialog by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<AutoAssetManager.AssetRule?>(null) }

    LaunchedEffect(Unit) {
        AppDatabase.databaseWriteExecutor.execute {
            val db = AppDatabase.getDatabase(context)
            val merged = buildList {
                db.assetAccountDao().getAssetsByTypeSync(0)?.let { addAll(it) }
                db.assetAccountDao().getAssetsByTypeSync(1)?.let { addAll(it) }
            }
            assets = merged
        }
    }

    MiuixAdaptiveScaffold(
        title = "资产设置",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Add,
                contentDescription = "新增规则",
                onClick = {
                    if (assets.isEmpty()) {
                        Toast.makeText(context, "暂无可用资产账户", Toast.LENGTH_SHORT).show()
                    } else {
                        editingRule = null
                        showDialog = true
                    }
                },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 88.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                item {
                    SmallTitle(text = "常规设置")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperSwitch(
                            title = "自动资产关联",
                            summary = "无障碍自动记账时根据关键字匹配对应账户",
                            checked = autoEnabled,
                            onCheckedChange = {
                                autoEnabled = it
                                AutoAssetManager.setEnabled(context, it)
                            }
                        )
                        SuperSwitch(
                            title = "总资产显示所有类型",
                            summary = "统计总资产时包含理财与其他类型账户",
                            checked = showAllAssets,
                            onCheckedChange = {
                                showAllAssets = it
                                displayPrefs.edit().putBoolean("show_all_assets_in_total", it).apply()
                            }
                        )
                        SuperArrow(
                            title = "资产分类设置",
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.AssetCategorySettings)
                                    ?: context.startActivity(Intent(context, AssetCategorySettingsActivity::class.java))
                            }
                        )
                    }
                }

                item {
                    SmallTitle(text = "自动关联规则 (${rules.size})")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        if (rules.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "暂无关联规则，点击右上角「+」添加",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                rules.forEachIndexed { idx, rule ->
                                    val appLabel = appNameMap[rule.packageName] ?: rule.packageName
                                    val assetLabel = assetNameMap[rule.assetId] ?: "账户#${rule.assetId}"
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                editingRule = rule
                                                showDialog = true
                                            }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "$appLabel · ${rule.keyword}",
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MiuixTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "关联账户：$assetLabel",
                                                fontSize = 13.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            )
                                        }
                                        IconButton(onClick = {
                                            AutoAssetManager.removeRule(context, rule)
                                            rules = AutoAssetManager.getRules(context)
                                        }) {
                                            Icon(
                                                MiuixIcons.Regular.Delete,
                                                contentDescription = "删除",
                                                tint = MiuixTheme.colorScheme.error
                                            )
                                        }
                                    }
                                    if (idx < rules.lastIndex) {
                                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val old = editingRule
            var selectedAppIdx by remember { mutableIntStateOf(0) }
            var selectedAssetIdx by remember { mutableIntStateOf(0) }
            var keyword by remember { mutableStateOf("") }
            LaunchedEffect(showDialog, old) {
                if (showDialog) {
                    selectedAppIdx = supportedApps.indexOfFirst { it.key == old?.packageName }.coerceAtLeast(0)
                    selectedAssetIdx = assets.indexOfFirst { it.id == old?.assetId }.coerceAtLeast(0)
                    keyword = old?.keyword ?: ""
                }
            }

            WindowDialog(
                show = showDialog && assets.isNotEmpty() && supportedApps.isNotEmpty(),
                title = if (old == null) "新增关联规则" else "编辑关联规则",
                onDismissRequest = { showDialog = false }
            ) {
                if (assets.isNotEmpty() && supportedApps.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            SuperDropdown(
                                title = "来源应用",
                                items = supportedApps.map { it.value },
                                selectedIndex = selectedAppIdx.coerceIn(0, supportedApps.lastIndex),
                                onSelectedIndexChange = { selectedAppIdx = it }
                            )
                            SuperDropdown(
                                title = "目标账户",
                                items = assets.map { it.name },
                                selectedIndex = selectedAssetIdx.coerceIn(0, assets.lastIndex),
                                onSelectedIndexChange = { selectedAssetIdx = it }
                            )
                        }
                        TextField(
                            value = keyword,
                            onValueChange = { keyword = it },
                            label = "匹配关键字（如：招商银行、零钱通）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextButton(text = "取消", onClick = { showDialog = false }, modifier = Modifier.weight(1f))
                            TextButton(
                                text = "保存",
                                onClick = {
                                    if (keyword.isBlank()) {
                                        Toast.makeText(context, "请输入关键字", Toast.LENGTH_SHORT).show()
                                    } else {
                                        if (old != null) AutoAssetManager.removeRule(context, old)
                                        val newRule = AutoAssetManager.AssetRule(
                                            supportedApps[selectedAppIdx.coerceIn(0, supportedApps.lastIndex)].key,
                                            keyword.trim(),
                                            assets[selectedAssetIdx.coerceIn(0, assets.lastIndex)].id
                                        )
                                        AutoAssetManager.addRule(context, newRule)
                                        rules = AutoAssetManager.getRules(context)
                                        showDialog = false
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                }
            }
        }
}

// =====================================================================
// 2. CurrencySettingsActivity (货币单位设置)
// =====================================================================
object MiuixCurrencySettingsEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixCurrencySettingsScreen(onBack = { activity.finish() })
        }
    }
}

internal data class CurrencyDef(val code: String, val symbol: String, val name: String)

internal val AllCurrencies = listOf(
    CurrencyDef("CNY", "¥", "人民币"), CurrencyDef("USD", "$", "美元"),
    CurrencyDef("EUR", "€", "欧元"), CurrencyDef("GBP", "£", "英镑"),
    CurrencyDef("HKD", "HK$", "港币"), CurrencyDef("TWD", "NT$", "新台币"),
    CurrencyDef("JPY", "JP¥", "日元"), CurrencyDef("KRW", "₩", "韩元"),
    CurrencyDef("CAD", "C$", "加元"), CurrencyDef("AUD", "A$", "澳元"),
    CurrencyDef("SGD", "S$", "新加坡元"), CurrencyDef("NZD", "NZ$", "新西兰元"),
    CurrencyDef("INR", "₹", "印度卢比"), CurrencyDef("RUB", "₽", "卢布"),
    CurrencyDef("THB", "฿", "泰铢"), CurrencyDef("VND", "₫", "越南盾"),
    CurrencyDef("PHP", "₱", "比索"), CurrencyDef("BRL", "R$", "雷亚尔"),
    CurrencyDef("IDR", "Rp", "印尼盾"), CurrencyDef("MYR", "RM", "林吉特"),
    CurrencyDef("CHF", "CHF", "瑞郎"), CurrencyDef("TRY", "₺", "土耳其里拉"),
    CurrencyDef("ILS", "₪", "谢克尔"), CurrencyDef("SEK", "kr", "瑞典克朗"),
    CurrencyDef("NOK", "kr", "挪威克朗"), CurrencyDef("DKK", "kr", "丹麦克朗"),
    CurrencyDef("PLN", "zł", "波兰兹罗提"), CurrencyDef("CZK", "Kč", "捷克克朗"),
    CurrencyDef("HUF", "Ft", "匈牙利福林"), CurrencyDef("AED", "DH", "阿联酋迪拉姆"),
    CurrencyDef("SAR", "SR", "沙特里亚尔"), CurrencyDef("ZAR", "R", "南非兰特")
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MiuixCurrencySettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }

    var enableCurrency by remember { mutableStateOf(prefs.getBoolean("enable_currency", false)) }
    var singleCurrency by remember { mutableStateOf(prefs.getBoolean("single_currency_mode", false)) }
    var defaultCode by remember { mutableStateOf(prefs.getString("default_currency_code", "CNY") ?: "CNY") }
    var defaultSymbol by remember { mutableStateOf(prefs.getString("default_currency_symbol", "¥") ?: "¥") }
    var showPicker by remember { mutableStateOf(false) }

    MiuixAdaptiveScaffold(
        title = "货币单位设置",
        onBack = onBack
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 12.dp,
                bottom = paddingValues.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                item {
                    SmallTitle(text = "多币种开关")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperSwitch(
                            title = "启用多币种支持",
                            summary = "记账和资产账户可自由选择不同货币单位",
                            checked = enableCurrency,
                            onCheckedChange = {
                                enableCurrency = it
                                prefs.edit().putBoolean("enable_currency", it).apply()
                            }
                        )
                        val localOnlyMode = com.example.budgetapp.util.LocalOnlyModeManager.isLocalOnly
                        if (!localOnlyMode) {
                            SuperSwitch(
                                title = "统一货币汇总模式",
                                summary = "总资产与跨币种转账将按汇率自动换算",
                                checked = singleCurrency,
                                onCheckedChange = {
                                    singleCurrency = it
                                    prefs.edit().putBoolean("single_currency_mode", it).apply()
                                    if (it) {
                                        Toast.makeText(context, "已开启统一货币模式，总资产将按汇率转换", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )
                        }
                    }
                }

                if (enableCurrency) {
                    item {
                        SmallTitle(text = "默认货币")
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            SuperArrow(
                                title = "当前默认货币",
                                summary = "$defaultCode ($defaultSymbol)",
                                onClick = { showPicker = true }
                            )
                        }
                    }
                }
            }

            if (showPicker) {
                var query by remember { mutableStateOf("") }
                val filtered = remember(query) {
                    val q = query.trim().lowercase()
                    if (q.isEmpty()) AllCurrencies else AllCurrencies.filter {
                        it.code.lowercase().contains(q) || it.name.lowercase().contains(q) || it.symbol.lowercase().contains(q)
                    }
                }
                WindowDialog(
                    show = showPicker,
                    title = "选择默认货币",
                    onDismissRequest = { showPicker = false }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextField(
                            value = query,
                            onValueChange = { query = it },
                            label = "搜索币种名称或代码",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                filtered.forEach { item ->
                                    val selected = item.code == defaultCode
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (selected) MiuixTheme.colorScheme.primary
                                                else MiuixTheme.colorScheme.secondaryContainer
                                            )
                                            .clickable {
                                                defaultCode = item.code
                                                defaultSymbol = item.symbol
                                                prefs.edit()
                                                    .putString("default_currency_code", item.code)
                                                    .putString("default_currency_symbol", item.symbol)
                                                    .apply()
                                                Toast.makeText(context, "默认货币已设置为: ${item.name}", Toast.LENGTH_SHORT).show()
                                                showPicker = false
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = "${item.symbol} ${item.name}",
                                            fontSize = 13.sp,
                                            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                        }
                        TextButton(text = "关闭", onClick = { showPicker = false }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
}

// =====================================================================
// 3. CategorySettingsActivity (分类预设设置)
// =====================================================================
object MiuixCategorySettingsEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixCategorySettingsScreen(onBack = { activity.finish() })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MiuixCategorySettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var subCatEnabled by remember { mutableStateOf(CategoryManager.isSubCategoryEnabled(context)) }
    var detailedEnabled by remember { mutableStateOf(CategoryManager.isDetailedCategoryEnabled(context)) }
    var hideCustomCat by remember { mutableStateOf(CategoryManager.isCustomCategoryHidden(context)) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0=支出, 1=收入
    var expenseCats by remember { mutableStateOf(CategoryManager.getExpenseCategories(context)) }
    var incomeCats by remember { mutableStateOf(CategoryManager.getIncomeCategories(context)) }
    val presetController = rememberMiuixPresetCategoryController(context) {
        expenseCats = CategoryManager.getExpenseCategories(context)
        incomeCats = CategoryManager.getIncomeCategories(context)
    }

    var showAddDialog by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<String?>(null) }

    val currentList = if (selectedTab == 0) expenseCats else incomeCats

    MiuixAdaptiveScaffold(
        title = "分类预设设置",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Add,
                contentDescription = "添加分类",
                onClick = { showAddDialog = true },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 88.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                item {
                    SmallTitle(text = "分类选项")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperSwitch(
                            title = "预设分类",
                            summary = if (presetController.presetEnabled) {
                                "已启用标准预设分类，关闭可还原原有分类与账单"
                            } else {
                                "开启后使用全领域标准分类体系（共 30 类），便于统计与 AI 记账"
                            },
                            checked = presetController.presetEnabled,
                            onCheckedChange = { presetController.onToggleRequested(it) }
                        )
                        SuperSwitch(
                            title = "启用二级分类",
                            summary = "点击一级分类后可继续细分二级分类",
                            checked = subCatEnabled,
                            onCheckedChange = {
                                subCatEnabled = it
                                CategoryManager.setSubCategoryEnabled(context, it)
                            }
                        )
                        SuperSwitch(
                            title = "启用详细分类展示",
                            summary = "在统计与明细中展示更细粒度的分类信息",
                            checked = detailedEnabled,
                            onCheckedChange = {
                                detailedEnabled = it
                                CategoryManager.setDetailedCategoryEnabled(context, it)
                            }
                        )
                        SuperSwitch(
                            title = "关闭「自定义」分类",
                            summary = "隐藏记账时的「自定义」入口，仅使用预设或已添加的分类",
                            checked = hideCustomCat,
                            onCheckedChange = {
                                hideCustomCat = it
                                CategoryManager.setCustomCategoryHidden(context, it)
                                expenseCats = CategoryManager.getExpenseCategories(context)
                                incomeCats = CategoryManager.getIncomeCategories(context)
                            }
                        )
                    }
                }

                item {
                    MiuixSlidingTabRow(
                        tabs = listOf("支出分类 (${expenseCats.size})", "收入分类 (${incomeCats.size})"),
                        selectedTabIndex = selectedTab,
                        onTabSelected = { selectedTab = it }
                    )
                }

                item {
                    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
                    val isDark = remember(context) { ThemeConfig.isMiuixEffectiveDark(context) }
                    SmallTitle(text = "点击编辑或管理二级分类，长按拖动调整顺序")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        MiuixReorderableFlowChips(
                            items = currentList,
                            isCustomBg = isCustomBg,
                            isDark = isDark,
                            isFixed = { it == "自定义" },
                            onClickItem = { cat -> editingCategory = cat },
                            onOrderCommitted = { reordered ->
                                if (selectedTab == 0) {
                                    CategoryManager.saveExpenseCategories(context, reordered)
                                    expenseCats = CategoryManager.getExpenseCategories(context)
                                } else {
                                    CategoryManager.saveIncomeCategories(context, reordered)
                                    incomeCats = CategoryManager.getIncomeCategories(context)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        )
                    }
                }
            }

            var newName by remember { mutableStateOf("") }
            LaunchedEffect(showAddDialog) {
                if (showAddDialog) newName = ""
            }
            WindowDialog(
                show = showAddDialog,
                title = if (selectedTab == 0) "新增支出分类" else "新增收入分类",
                onDismissRequest = { showAddDialog = false }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = "分类名称",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(text = "取消", onClick = { showAddDialog = false }, modifier = Modifier.weight(1f))
                        TextButton(
                            text = "添加",
                            onClick = {
                                val trimmed = newName.trim()
                                if (trimmed.isEmpty() || trimmed in currentList) {
                                    Toast.makeText(context, "名称为空或已存在", Toast.LENGTH_SHORT).show()
                                } else {
                                    val updated = currentList.toMutableList()
                                    val customIdx = updated.indexOf("自定义")
                                    if (customIdx >= 0) updated.add(customIdx, trimmed) else updated.add(trimmed)
                                    if (selectedTab == 0) {
                                        CategoryManager.saveExpenseCategories(context, updated)
                                        expenseCats = CategoryManager.getExpenseCategories(context)
                                    } else {
                                        CategoryManager.saveIncomeCategories(context, updated)
                                        incomeCats = CategoryManager.getIncomeCategories(context)
                                    }
                                    showAddDialog = false
                                }
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                }
            }

            var lastEditingCat by remember { mutableStateOf<String?>(null) }
            if (editingCategory != null) lastEditingCat = editingCategory
            val targetCat = editingCategory ?: lastEditingCat ?: ""
            var renameText by remember { mutableStateOf("") }
            var subList by remember { mutableStateOf<List<String>>(emptyList()) }
            var newSubText by remember { mutableStateOf("") }
            var pendingDeleteSub by remember { mutableStateOf<String?>(null) }
            val hostView = LocalView.current
            LaunchedEffect(editingCategory) {
                val c = editingCategory
                if (c != null) {
                    renameText = c
                    subList = CategoryManager.getSubCategories(context, c)
                    newSubText = ""
                    pendingDeleteSub = null
                }
            }

            WindowDialog(
                show = editingCategory != null,
                title = "管理分类 · $targetCat",
                onDismissRequest = { editingCategory = null }
            ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TextField(
                            value = renameText,
                            onValueChange = { renameText = it },
                            label = "分类名称",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (subCatEnabled) {
                            Text(
                                text = "二级分类 (${subList.size}) · 长按拖动排序，点击删除",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            if (subList.isNotEmpty()) {
                                val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
                                val isDark = remember(context) { ThemeConfig.isMiuixEffectiveDark(context) }
                                MiuixReorderableFlowChips(
                                    items = subList,
                                    isCustomBg = isCustomBg,
                                    isDark = isDark,
                                    cornerRadius = 10.dp,
                                    horizontalSpacing = 8.dp,
                                    verticalSpacing = 8.dp,
                                    chipHorizontalPadding = 10.dp,
                                    chipVerticalPadding = 6.dp,
                                    fontSize = 13.sp,
                                    labelFor = { "$it ×" },
                                    onClickItem = { sub ->
                                        HapticUtils.tap(hostView)
                                        pendingDeleteSub = sub
                                    },
                                    onOrderCommitted = { reordered ->
                                        CategoryManager.saveSubCategories(context, targetCat, reordered)
                                        subList = reordered
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextField(
                                    value = newSubText,
                                    onValueChange = { newSubText = it },
                                    label = "新增二级分类",
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    text = "添加",
                                    onClick = {
                                        val s = newSubText.trim()
                                        if (s.isNotEmpty() && s !in subList) {
                                            val next = subList + s
                                            CategoryManager.saveSubCategories(context, targetCat, next)
                                            subList = next
                                            newSubText = ""
                                        }
                                    }
                                )
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            IconButton(onClick = {
                                val next = currentList.filter { it != targetCat }
                                if (selectedTab == 0) {
                                    CategoryManager.saveExpenseCategories(context, next)
                                    expenseCats = CategoryManager.getExpenseCategories(context)
                                } else {
                                    CategoryManager.saveIncomeCategories(context, next)
                                    incomeCats = CategoryManager.getIncomeCategories(context)
                                }
                                editingCategory = null
                                Toast.makeText(context, "已删除分类 $targetCat", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(MiuixIcons.Regular.Delete, contentDescription = "删除", tint = MiuixTheme.colorScheme.error)
                            }
                            TextButton(text = "取消", onClick = { editingCategory = null }, modifier = Modifier.weight(1f))
                            TextButton(
                                text = "保存",
                                onClick = {
                                    val trimmed = renameText.trim()
                                    if (trimmed.isNotEmpty() && trimmed != targetCat) {
                                        val next = currentList.map { if (it == targetCat) trimmed else it }
                                        if (selectedTab == 0) {
                                            CategoryManager.saveExpenseCategories(context, next)
                                            expenseCats = CategoryManager.getExpenseCategories(context)
                                        } else {
                                            CategoryManager.saveIncomeCategories(context, next)
                                            incomeCats = CategoryManager.getIncomeCategories(context)
                                        }
                                    }
                                    editingCategory = null
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                }

            val subToDelete = pendingDeleteSub
            WindowDialog(
                show = subToDelete != null,
                title = "删除二级分类",
                summary = "确定要删除二级分类「${subToDelete ?: ""}」吗？已记录的历史账单不受影响。",
                onDismissRequest = { pendingDeleteSub = null }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { pendingDeleteSub = null },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "确认删除",
                        onClick = {
                            val del = pendingDeleteSub
                            if (del != null) {
                                val next = subList.filter { it != del }
                                CategoryManager.saveSubCategories(context, targetCat, next)
                                subList = next
                                HapticUtils.confirm(hostView)
                                Toast.makeText(context, "已删除二级分类 $del", Toast.LENGTH_SHORT).show()
                            }
                            pendingDeleteSub = null
                        },
                        colors = ButtonDefaults.textButtonColors(
                            color = MiuixTheme.colorScheme.errorContainer,
                            textColor = MiuixTheme.colorScheme.onErrorContainer
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            MiuixPresetCategoryDialogs(
                context = context,
                controller = presetController
            )
        }
}

/**
 * 通用多行流式胶囊长按拖动排序组件（同时服务于一级分类与二级分类）：
 * - 长按任意可排序胶囊后浮起高亮（微放大 + 阴影 + 置顶），可在多行流式布局中自由上下左右拖动换位；
 * - 使用视觉锚点与布局槽位差值计算位移，跨行换位时 0 跳变、完全跟手；
 * - 松手后使用弹簧动画平滑归位并淡出浮起样式，立即持久化新顺序。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MiuixReorderableFlowChips(
    items: List<String>,
    isCustomBg: Boolean,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    horizontalSpacing: Dp = 10.dp,
    verticalSpacing: Dp = 10.dp,
    chipHorizontalPadding: Dp = 14.dp,
    chipVerticalPadding: Dp = 9.dp,
    fontSize: TextUnit = 14.sp,
    isFixed: (String) -> Boolean = { false },
    labelFor: (String) -> String = { it },
    onClickItem: (String) -> Unit,
    onOrderCommitted: (List<String>) -> Unit
) {
    val hostView = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val ordered = remember { mutableStateListOf<String>() }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var dragVisualTopLeft by remember { mutableStateOf(Offset.Zero) }
    var settlingKey by remember { mutableStateOf<String?>(null) }
    val settlingOffsetX = remember { Animatable(0f) }
    val settlingOffsetY = remember { Animatable(0f) }
    val itemRects = remember { mutableStateMapOf<String, Rect>() }
    var lastSwapMs by remember { mutableStateOf(0L) }

    // 外部列表变化（增删/切换标签）且未在拖动时同步内部列表
    LaunchedEffect(items) {
        if (draggingKey == null) {
            ordered.clear()
            ordered.addAll(items)
        }
    }

    fun finishDrag(key: String) {
        val layoutRect = itemRects[key]
        val residual = if (layoutRect != null) {
            dragVisualTopLeft - layoutRect.topLeft
        } else {
            Offset.Zero
        }
        val finalOrder = ordered.toList()
        draggingKey = null
        settlingKey = key
        HapticUtils.tick(hostView, HapticUtils.Scope.DRAG_REORDER)
        if (finalOrder != items) {
            onOrderCommitted(finalOrder)
        }
        scope.launch {
            settlingOffsetX.snapTo(residual.x)
            settlingOffsetY.snapTo(residual.y)
            launch {
                settlingOffsetX.animateTo(0f, spring(dampingRatio = 0.88f, stiffness = 480f))
            }
            launch {
                settlingOffsetY.animateTo(0f, spring(dampingRatio = 0.88f, stiffness = 480f))
            }
        }.invokeOnCompletion {
            if (settlingKey == key) {
                settlingKey = null
            }
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    val restBgColor = MiuixTheme.colorScheme.secondaryContainer
    val dragBgColor = if (isDark) MiuixTheme.colorScheme.surfaceContainerHigh else Color.White

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing)
    ) {
        ordered.forEach { cat ->
            key(cat) {
            val fixed = isFixed(cat)
            val isDragging = draggingKey == cat
            val isSettling = settlingKey == cat
            val isOtherDragging = draggingKey != null && !isDragging
            val liftProgress by animateFloatAsState(
                targetValue = if (isDragging) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.88f, stiffness = 480f),
                label = "chipLift"
            )
            val chipAlpha by animateFloatAsState(
                targetValue = if (isOtherDragging) 0.76f else 1f,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 480f),
                label = "chipDim"
            )
            val currentRect = itemRects[cat]
            val tx = when {
                isDragging && currentRect != null -> dragVisualTopLeft.x - currentRect.left
                isSettling -> settlingOffsetX.value
                else -> 0f
            }
            val ty = when {
                isDragging && currentRect != null -> dragVisualTopLeft.y - currentRect.top
                isSettling -> settlingOffsetY.value
                else -> 0f
            }
            val scale = 1f + 0.06f * liftProgress
            val elevationPx = with(density) { (8.dp * liftProgress).toPx() }
            val animatedBg = lerp(restBgColor.copy(alpha = if (fixed) 0.5f else 1f), dragBgColor, liftProgress)
            val borderAlpha = (if (isDark) 0.30f else 0.16f) * liftProgress

            val bgMod = if (liftProgress > 0.01f) {
                Modifier
                    .clip(shape)
                    .background(animatedBg)
                    .border(
                        width = 0.75.dp,
                        color = MiuixTheme.colorScheme.primary.copy(alpha = borderAlpha * 2.5f),
                        shape = shape
                    )
            } else if (isCustomBg) {
                Modifier
                    .clip(shape)
                    .miuixLiveGlass(
                        cornerRadius = cornerRadius,
                        tintBaseColor = MiuixTheme.colorScheme.secondaryContainer,
                        tintAlpha = if (isDark) (if (fixed) 64 else 112) else (if (fixed) 86 else 138),
                        blurRadiusDp = 18f
                    )
            } else {
                Modifier
                    .clip(shape)
                    .background(restBgColor.copy(alpha = if (fixed) 0.5f else 1f))
            }

            val dragMod = if (fixed) {
                Modifier
            } else {
                Modifier.pointerInput(cat) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            val startRect = itemRects[cat] ?: return@detectDragGesturesAfterLongPress
                            settlingKey = null
                            draggingKey = cat
                            dragVisualTopLeft = startRect.topLeft
                            lastSwapMs = 0L
                            HapticUtils.longPress(hostView, HapticUtils.Scope.DRAG_REORDER)
                        },
                        onDragEnd = {
                            if (draggingKey == cat) finishDrag(cat)
                        },
                        onDragCancel = {
                            if (draggingKey == cat) finishDrag(cat)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            if (draggingKey != cat) return@detectDragGesturesAfterLongPress
                            dragVisualTopLeft += dragAmount

                            val now = android.os.SystemClock.elapsedRealtime()
                            if (now - lastSwapMs < 110L) return@detectDragGesturesAfterLongPress

                            val curRect = itemRects[cat] ?: return@detectDragGesturesAfterLongPress
                            val visualCenter = Offset(
                                dragVisualTopLeft.x + curRect.width * 0.5f,
                                dragVisualTopLeft.y + curRect.height * 0.5f
                            )
                            val fromIdx = ordered.indexOf(cat)
                            if (fromIdx < 0) return@detectDragGesturesAfterLongPress

                            val hitTarget = ordered.firstOrNull { candidate ->
                                candidate != cat && !isFixed(candidate) &&
                                    (itemRects[candidate]?.contains(visualCenter) == true)
                            }
                            if (hitTarget != null) {
                                val toIdx = ordered.indexOf(hitTarget)
                                if (toIdx >= 0 && toIdx != fromIdx) {
                                    val moved = ordered.removeAt(fromIdx)
                                    ordered.add(toIdx, moved)
                                    lastSwapMs = now
                                    HapticUtils.tick(hostView, HapticUtils.Scope.DRAG_REORDER)
                                }
                            }
                        }
                    )
                }
            }

            Box(
                modifier = Modifier
                    .onGloballyPositioned { coords ->
                        itemRects[cat] = coords.boundsInParent()
                    }
                    .zIndex(if (isDragging) 10f else if (isSettling) 9f else 0f)
                    .graphicsLayer {
                        translationX = tx
                        translationY = ty
                        scaleX = scale
                        scaleY = scale
                        alpha = chipAlpha
                        this.shape = shape
                        shadowElevation = elevationPx
                        ambientShadowColor = Color.Black.copy(alpha = (if (isDark) 0.36f else 0.10f) * liftProgress)
                        spotShadowColor = Color.Black.copy(alpha = (if (isDark) 0.45f else 0.16f) * liftProgress)
                        clip = false
                    }
                    .then(bgMod)
                    .then(dragMod)
                    .clickable(enabled = !fixed && draggingKey == null && settlingKey == null) {
                        onClickItem(cat)
                    }
                    .padding(horizontal = chipHorizontalPadding, vertical = chipVerticalPadding)
            ) {
                Text(
                    text = labelFor(cat),
                    fontSize = fontSize,
                    color = if (isDragging) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSecondaryContainer.copy(alpha = if (fixed) 0.6f else 1f)
                    }
                )
            }
            }
        }
    }
}

// =====================================================================
// 4. AutoTrackLogActivity (日志)
// =====================================================================
object MiuixAutoTrackLogEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixAutoTrackLogScreen(activity = activity, onBack = { activity.finish() })
        }
    }
}

@Composable
internal fun MiuixAutoTrackLogScreen(activity: ComponentActivity, onBack: () -> Unit) {
    val hostView = androidx.compose.ui.platform.LocalView.current
    var appLogEnabled by remember { mutableStateOf(AutoTrackLogManager.isAppLogEnabled(activity)) }
    var a11yCaptureEnabled by remember { mutableStateOf(AutoTrackLogManager.isLogEnabled(activity)) }
    var refreshTick by remember { mutableIntStateOf(0) }

    val levelLabels = remember { listOf("全部", "仅报错", "警告+", "信息", "调试") }
    val levelValues = remember {
        listOf(
            AutoTrackLogManager.LEVEL_ALL,
            AutoTrackLogManager.LEVEL_ERROR,
            AutoTrackLogManager.LEVEL_WARN_PLUS,
            AutoTrackLogManager.LEVEL_INFO,
            AutoTrackLogManager.LEVEL_DEBUG
        )
    }
    var selectedLevelIndex by remember { mutableIntStateOf(0) }

    val modules = remember { AutoTrackLogManager.ALL_MODULES }
    var selectedModuleIndex by remember { mutableIntStateOf(0) }
    var selectedPkgFilter by remember { mutableStateOf("全部") }
    var showAppFilterDialog by remember { mutableStateOf(false) }
    var searchKeyword by remember { mutableStateOf("") }
    var expandedKeys by remember { mutableStateOf(setOf<String>()) }

    DisposableEffect(Unit) {
        AutoTrackLogManager.setObserver {
            activity.runOnUiThread { refreshTick++ }
        }
        onDispose { AutoTrackLogManager.setObserver(null) }
    }

    val activeLevel = levelValues.getOrElse(selectedLevelIndex) { AutoTrackLogManager.LEVEL_ALL }
    val activeModule = modules.getOrElse(selectedModuleIndex) { AutoTrackLogManager.MODULE_ALL }

    val allSnapshots = remember(refreshTick) {
        com.example.budgetapp.a11y.A11ySnapshotStore.loadSnapshots(activity)
    }
    val capturedPackages = remember(refreshTick, allSnapshots) {
        val set = LinkedHashSet<String>()
        for (p in AutoTrackLogManager.getPackages(activity)) {
            if (p != "全部" && p.isNotBlank()) set.add(p)
        }
        for (s in allSnapshots) {
            if (s.packageName.isNotBlank()) set.add(s.packageName)
        }
        set.toList()
    }
    val activePkgFilter = selectedPkgFilter
    val activePkgDisplayLabel = remember(activePkgFilter) {
        if (activePkgFilter == "全部") {
            "全部应用"
        } else {
            val label = try {
                val pm = activity.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(activePkgFilter, 0)).toString()
            } catch (_: Exception) {
                activePkgFilter
            }
            if (label == activePkgFilter) label else "$label ($activePkgFilter)"
        }
    }

    val logs = remember(refreshTick, activeLevel, activeModule, activePkgFilter, searchKeyword) {
        AutoTrackLogManager.getFilteredLogs(
            activity,
            activeLevel,
            activeModule,
            activePkgFilter,
            searchKeyword
        ).reversed()
    }
    val snapshots = remember(allSnapshots, activePkgFilter) {
        if (activePkgFilter == "全部") allSnapshots
        else allSnapshots.filter { it.packageName == activePkgFilter }
    }
    var inspectingSnapshot by remember { mutableStateOf<com.example.budgetapp.a11y.A11yNodeSnapshot?>(null) }
    var showSnapshotsExpanded by remember { mutableStateOf(false) }
    val errorCount = remember(logs) { AutoTrackLogManager.countErrors(logs) }
    val isDark = ThemeConfig.isMiuixEffectiveDark(activity)
    val errorRed = if (isDark) Color(0xFFFF6B6B) else Color(0xFFD32F2F)
    val warnAmber = if (isDark) Color(0xFFFFB74D) else Color(0xFFEF6C00)

    MiuixAdaptiveScaffold(
        title = "日志",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Copy,
                contentDescription = "复制日志",
                onClick = {
                    com.example.budgetapp.util.HapticUtils.tap(hostView)
                    if (logs.isEmpty()) {
                        Toast.makeText(activity, "当前没有可复制的日志", Toast.LENGTH_SHORT).show()
                    } else {
                        val summary = "级别=${levelLabels[selectedLevelIndex]}, 模块=$activeModule" +
                            (if (searchKeyword.isNotBlank()) ", 关键词=$searchKeyword" else "")
                        val text = AutoTrackLogManager.formatExportText(logs.reversed(), summary)
                        val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("柏芸记账_Log", text))
                        Toast.makeText(activity, "已复制 ${logs.size} 条日志", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.padding(end = 6.dp)
            )
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Share,
                contentDescription = "分享日志",
                onClick = {
                    com.example.budgetapp.util.HapticUtils.tap(hostView)
                    if (logs.isEmpty()) {
                        Toast.makeText(activity, "当前没有可分享的日志", Toast.LENGTH_SHORT).show()
                    } else {
                        val summary = "级别=${levelLabels[selectedLevelIndex]}, 模块=$activeModule"
                        val text = AutoTrackLogManager.formatExportText(logs.reversed(), summary)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "柏芸记账 运行日志")
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        activity.startActivity(Intent.createChooser(shareIntent, "分享日志"))
                    }
                },
                modifier = Modifier.padding(end = 6.dp)
            )
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Delete,
                contentDescription = "清空日志",
                onClick = {
                    com.example.budgetapp.util.HapticUtils.confirm(hostView)
                    AutoTrackLogManager.clearLogs(activity)
                    com.example.budgetapp.a11y.A11ySnapshotStore.clearAll(activity)
                    selectedPkgFilter = "全部"
                    expandedKeys = emptySet()
                    refreshTick++
                    Toast.makeText(activity, "日志已清空", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "应用运行日志",
                        summary = "自动记录项目自身运行日志与崩溃堆栈",
                        checked = appLogEnabled,
                        onCheckedChange = {
                            com.example.budgetapp.util.HapticUtils.toggle(hostView, it)
                            appLogEnabled = it
                            AutoTrackLogManager.setAppLogEnabled(activity, it)
                        }
                    )
                    SuperSwitch(
                        title = "无障碍文本抓取",
                        summary = "记录外部界面节点快照，供查看节点与一键创建无障碍规则",
                        checked = a11yCaptureEnabled,
                        onCheckedChange = {
                            com.example.budgetapp.util.HapticUtils.toggle(hostView, it)
                            a11yCaptureEnabled = it
                            AutoTrackLogManager.setLogEnabled(activity, it)
                        }
                    )
                    SuperArrow(
                        title = "无障碍规则管理",
                        summary = "自定义应用页面触发条件、节点提取与导入导出",
                        onClick = { MiuixA11yRuleManagerActivity.start(activity) }
                    )
                    SuperDropdown(
                        title = "按模块筛选",
                        items = modules,
                        selectedIndex = selectedModuleIndex,
                        onSelectedIndexChange = {
                            com.example.budgetapp.util.HapticUtils.tick(hostView)
                            selectedModuleIndex = it
                        }
                    )
                    SuperArrow(
                        title = "按应用筛选",
                        summary = activePkgDisplayLabel,
                        onClick = {
                            com.example.budgetapp.util.HapticUtils.tap(hostView)
                            showAppFilterDialog = true
                        }
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        TextField(
                            value = searchKeyword,
                            onValueChange = { searchKeyword = it },
                            label = "搜索关键词（Tag / 日志内容）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            if (snapshots.isNotEmpty()) {
                item {
                    val snapTimeFmt = remember { java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.CHINA) }
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperArrow(
                            title = "无障碍节点快照（${snapshots.size} 条）",
                            summary = if (showSnapshotsExpanded) "点击收起 · 点选快照可查看节点并一键建规则" else "点击展开查看抓取到的页面节点树",
                            onClick = { showSnapshotsExpanded = !showSnapshotsExpanded }
                        )
                        if (showSnapshotsExpanded) {
                            snapshots.take(8).forEachIndexed { idx, snap ->
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    thickness = 0.5.dp
                                )
                                val actShort = snap.activityName.substringAfterLast('.').ifBlank { snap.packageName }
                                SuperArrow(
                                    title = "${snap.appName.ifBlank { snap.packageName }} · $actShort",
                                    summary = "${snapTimeFmt.format(java.util.Date(snap.timestamp))} · ${snap.nodes.size} 个可读节点",
                                    onClick = { inspectingSnapshot = snap }
                                )
                            }
                        }
                    }
                }
            }

            item {
                MiuixSlidingTabRow(
                    tabs = levelLabels,
                    selectedTabIndex = selectedLevelIndex,
                    onTabSelected = { idx ->
                        selectedLevelIndex = idx
                    }
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SmallTitle(text = "日志记录 (${logs.size})")
                    if (errorCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(errorRed.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "报错 $errorCount 条",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = errorRed
                            )
                        }
                    }
                }
            }

            if (logs.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "暂无符合条件的日志记录",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = logs,
                    key = { idx, e -> "${idx}_${e.time}_${e.tag}_${e.message.hashCode()}" }
                ) { idx, entry ->
                    val itemKey = "${idx}_${entry.time}_${entry.tag}"
                    val isExpanded = expandedKeys.contains(itemKey)
                    val isErr = entry.isError()
                    val isWarn = !isErr && entry.isWarn()
                    val accentColor = when {
                        isErr -> errorRed
                        isWarn -> warnAmber
                        entry.level == AutoTrackLogManager.LEVEL_DEBUG -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                        else -> MiuixTheme.colorScheme.primary
                    }
                    val displaySource = if (entry.tag.isNotEmpty()) entry.tag else entry.packageName

                    MiuixSubPageCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                expandedKeys = if (isExpanded) expandedKeys - itemKey else expandedKeys + itemKey
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .then(
                                    if (isErr) Modifier.background(errorRed.copy(alpha = if (isDark) 0.10f else 0.06f))
                                    else Modifier
                                )
                        ) {
                            if (isErr || isWarn) {
                                Box(
                                    modifier = Modifier
                                        .width(3.5.dp)
                                        .fillMaxHeight()
                                        .background(accentColor)
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(accentColor.copy(alpha = 0.16f))
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = entry.level,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = accentColor
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = entry.module,
                                            fontSize = 10.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                    Text(
                                        text = entry.time,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }

                                if (displaySource.isNotEmpty()) {
                                    Text(
                                        text = displaySource,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        fontFamily = FontFamily.Monospace,
                                        color = accentColor
                                    )
                                }

                                Text(
                                    text = entry.message ?: "",
                                    fontSize = 12.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (isErr) errorRed else MiuixTheme.colorScheme.onSurface,
                                    maxLines = if (isExpanded) Int.MAX_VALUE else 4
                                )

                                if (isExpanded) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MiuixTheme.colorScheme.secondaryContainer)
                                                .clickable {
                                                    com.example.budgetapp.util.HapticUtils.tap(hostView)
                                                    val single = "[${entry.time}] [${entry.level}] [${entry.module}] $displaySource: ${entry.message}"
                                                    val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                    cm?.setPrimaryClip(ClipData.newPlainText("柏芸记账_Log_Item", single))
                                                    Toast.makeText(activity, "已复制该条日志", Toast.LENGTH_SHORT).show()
                                                }
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = "复制此条",
                                                fontSize = 11.sp,
                                                color = MiuixTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val activeSnap = inspectingSnapshot
    WindowDialog(
        show = activeSnap != null,
        title = activeSnap?.let { "${it.appName.ifBlank { it.packageName }} 节点快照" } ?: "",
        summary = activeSnap?.let {
            "包名：${it.packageName}\n页面：${it.activityName.ifBlank { "未知" }}（点击任意节点复制 ID/文本）"
        } ?: "",
        onDismissRequest = { inspectingSnapshot = null }
    ) {
        if (activeSnap != null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(activeSnap.nodes, key = { it.index }) { node ->
                        val shortId = node.viewId.substringAfter(":id/", node.viewId)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                                .clickable {
                                    val toCopy = if (node.viewId.isNotBlank()) node.viewId else node.displayText
                                    val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("a11y_node", toCopy))
                                    Toast.makeText(activity, "已复制：$toCopy", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "#${node.index}  ${node.displayText.ifBlank { "(无文本)" }}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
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
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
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
                        text = "关闭",
                        onClick = { inspectingSnapshot = null },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "从此快照建规则",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            val snapId = activeSnap.id
                            inspectingSnapshot = null
                            MiuixA11yRuleManagerActivity.startFromSnapshot(activity, snapId)
                        },
                        modifier = Modifier.weight(1.3f)
                    )
                }
            }
        }
    }

    if (showAppFilterDialog) {
        val allAppItems = remember(capturedPackages) {
            val pm = activity.packageManager
            val seen = HashSet<String>()
            val result = ArrayList<Triple<String, String, Boolean>>() // (appName, pkg, hasLogs)
            for (pkg in capturedPackages) {
                if (seen.add(pkg)) {
                    val label = try {
                        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                    } catch (_: Exception) { pkg }
                    result.add(Triple(label, pkg, true))
                }
            }
            try {
                val installed = pm.getInstalledApplications(0)
                    .filter { pm.getLaunchIntentForPackage(it.packageName) != null && !seen.contains(it.packageName) }
                    .map { pm.getApplicationLabel(it).toString() to it.packageName }
                    .sortedBy { it.first }
                for ((label, pkg) in installed) {
                    result.add(Triple(label, pkg, false))
                }
            } catch (_: Throwable) {
            }
            result
        }
        var appQuery by remember { mutableStateOf("") }
        val filteredApps = remember(allAppItems, appQuery) {
            val kw = appQuery.trim()
            if (kw.isEmpty()) allAppItems
            else allAppItems.filter { (label, pkg, _) ->
                label.contains(kw, ignoreCase = true) || pkg.contains(kw, ignoreCase = true)
            }
        }
        WindowDialog(
            show = true,
            title = "按应用筛选日志",
            summary = "优先展示已有日志/快照的应用，也可搜索任意已安装应用",
            onDismissRequest = { showAppFilterDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = appQuery,
                    onValueChange = { appQuery = it },
                    label = "搜索应用名称或包名",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item {
                        val isAllSelected = selectedPkgFilter == "全部"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isAllSelected) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    selectedPkgFilter = "全部"
                                    showAppFilterDialog = false
                                }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "全部应用",
                                fontSize = 14.sp,
                                fontWeight = if (isAllSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isAllSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                            )
                        }
                    }
                    items(filteredApps, key = { it.second }) { (label, pkg, hasLogs) ->
                        val isSel = selectedPkgFilter == pkg
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isSel) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    selectedPkgFilter = pkg
                                    showAppFilterDialog = false
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = label,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSel) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                                Text(
                                    text = pkg,
                                    fontSize = 11.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                            if (hasLogs) {
                                Text(
                                    text = "有记录",
                                    fontSize = 10.sp,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                TextButton(
                    text = "关闭",
                    onClick = { showAppFilterDialog = false },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
