package com.example.budgetapp.miuix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.ui.AssetCategorySettingsActivity
import com.example.budgetapp.util.AutoAssetManager
import com.example.budgetapp.util.AutoTrackLogManager
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.KeywordManager
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.FloatingActionButton
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.extra.WindowDialog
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
private fun MiuixAutoAssetScreen(onBack: () -> Unit) {
    val context = LocalContext.current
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
                            onClick = { context.startActivity(Intent(context, AssetCategorySettingsActivity::class.java)) }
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
                                    text = "暂无关联规则，点击 + 按钮添加",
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

            if (showDialog && assets.isNotEmpty() && supportedApps.isNotEmpty()) {
                val old = editingRule
                var selectedAppIdx by remember(old) {
                    mutableIntStateOf(
                        supportedApps.indexOfFirst { it.key == old?.packageName }.coerceAtLeast(0)
                    )
                }
                var selectedAssetIdx by remember(old) {
                    mutableIntStateOf(
                        assets.indexOfFirst { it.id == old?.assetId }.coerceAtLeast(0)
                    )
                }
                var keyword by remember(old) { mutableStateOf(old?.keyword ?: "") }

                WindowDialog(
                    show = showDialog,
                    title = if (old == null) "新增关联规则" else "编辑关联规则",
                    onDismissRequest = { showDialog = false }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            SuperDropdown(
                                title = "来源应用",
                                items = supportedApps.map { it.value },
                                selectedIndex = selectedAppIdx,
                                onSelectedIndexChange = { selectedAppIdx = it }
                            )
                            SuperDropdown(
                                title = "目标账户",
                                items = assets.map { it.name },
                                selectedIndex = selectedAssetIdx,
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
                                            supportedApps[selectedAppIdx].key,
                                            keyword.trim(),
                                            assets[selectedAssetIdx].id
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

private data class CurrencyDef(val code: String, val symbol: String, val name: String)

private val AllCurrencies = listOf(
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
private fun MiuixCurrencySettingsScreen(onBack: () -> Unit) {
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
private fun MiuixCategorySettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var subCatEnabled by remember { mutableStateOf(CategoryManager.isSubCategoryEnabled(context)) }
    var detailedEnabled by remember { mutableStateOf(CategoryManager.isDetailedCategoryEnabled(context)) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0=支出, 1=收入
    var expenseCats by remember { mutableStateOf(CategoryManager.getExpenseCategories(context)) }
    var incomeCats by remember { mutableStateOf(CategoryManager.getIncomeCategories(context)) }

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
                    SmallTitle(text = "点击分类可编辑、删除或管理二级分类")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            currentList.forEach { cat ->
                                val isFixed = cat == "自定义"
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            MiuixTheme.colorScheme.secondaryContainer.copy(
                                                alpha = if (isFixed) 0.5f else 1f
                                            )
                                        )
                                        .clickable(enabled = !isFixed) { editingCategory = cat }
                                        .padding(horizontal = 14.dp, vertical = 9.dp)
                                ) {
                                    Text(
                                        text = cat,
                                        fontSize = 14.sp,
                                        color = MiuixTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showAddDialog) {
                var newName by remember { mutableStateOf("") }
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
            }

            editingCategory?.let { targetCat ->
                var renameText by remember(targetCat) { mutableStateOf(targetCat) }
                var subList by remember(targetCat) { mutableStateOf(CategoryManager.getSubCategories(context, targetCat)) }
                var newSubText by remember(targetCat) { mutableStateOf("") }

                WindowDialog(
                    show = true,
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
                                text = "二级分类 (${subList.size})",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            if (subList.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    subList.forEach { sub ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(MiuixTheme.colorScheme.secondaryContainer)
                                                .clickable {
                                                    val next = subList.filter { it != sub }
                                                    CategoryManager.saveSubCategories(context, targetCat, next)
                                                    subList = next
                                                }
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Text(text = "$sub ×", fontSize = 13.sp, color = MiuixTheme.colorScheme.onSecondaryContainer)
                                        }
                                    }
                                }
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
            }
        }
}

// =====================================================================
// 4. AutoTrackLogActivity (自动记账日志)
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
private fun MiuixAutoTrackLogScreen(activity: ComponentActivity, onBack: () -> Unit) {
    var captureEnabled by remember { mutableStateOf(AutoTrackLogManager.isLogEnabled(activity)) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var selectedPkgIndex by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        AutoTrackLogManager.setObserver {
            activity.runOnUiThread { refreshTick++ }
        }
        onDispose { AutoTrackLogManager.setObserver(null) }
    }

    val packages = remember(refreshTick) { AutoTrackLogManager.getPackages(activity) }
    val safeIndex = selectedPkgIndex.coerceIn(0, (packages.size - 1).coerceAtLeast(0))
    val activeFilter = packages.getOrElse(safeIndex) { "全部" }
    val appLabels = remember(packages) {
        packages.map { pkg ->
            if (pkg == "全部") "全部应用" else {
                try {
                    val pm = activity.packageManager
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                } catch (_: Exception) {
                    pkg
                }
            }
        }
    }
    val logs = remember(refreshTick, activeFilter) {
        AutoTrackLogManager.getLogs(activity, activeFilter).reversed()
    }

    MiuixAdaptiveScaffold(
        title = "自动记账日志",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Copy,
                contentDescription = "复制日志",
                onClick = {
                    if (logs.isEmpty()) {
                        Toast.makeText(activity, "当前没有可复制的日志", Toast.LENGTH_SHORT).show()
                    } else {
                        val text = buildString {
                            append("--- Tally 自动记账适配日志 ---\n")
                            append("筛选应用: ${appLabels.getOrElse(safeIndex) { activeFilter }}\n\n")
                            logs.reversed().forEach { append("[${it.time}] ${it.message}\n") }
                        }
                        val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Tally_AutoTrack_Log", text))
                        Toast.makeText(activity, "已复制 ${logs.size} 条日志", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.padding(end = 6.dp)
            )
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Delete,
                contentDescription = "清空日志",
                onClick = {
                    AutoTrackLogManager.clearLogs(activity)
                    selectedPkgIndex = 0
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
                bottom = paddingValues.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperSwitch(
                            title = "开启日志抓取",
                            summary = "记录无障碍服务捕获的界面文本以便排查规则",
                            checked = captureEnabled,
                            onCheckedChange = {
                                captureEnabled = it
                                AutoTrackLogManager.setLogEnabled(activity, it)
                            }
                        )
                        if (appLabels.isNotEmpty()) {
                            SuperDropdown(
                                title = "按应用筛选",
                                items = appLabels,
                                selectedIndex = safeIndex,
                                onSelectedIndexChange = { selectedPkgIndex = it }
                            )
                        }
                    }
                }

                item {
                    SmallTitle(text = "日志记录 (${logs.size})")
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
                                    text = "暂无日志记录",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                    }
                } else {
                    items(logs) { entry ->
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "${entry.time} · ${entry.packageName}",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MiuixTheme.colorScheme.primary
                                )
                                Text(
                                    text = entry.message ?: "",
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
}
