package com.example.budgetapp.miuix

import android.content.Context
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Edit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.ai.AiModelProfile
import com.example.budgetapp.ai.PromptTemplate
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.util.AiCategoryRuleManager
import com.example.budgetapp.util.AssetCategoryManager
import com.example.budgetapp.util.BatchInputParser
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.CategoryRule
import com.example.budgetapp.util.KeywordManager
import com.example.budgetapp.util.PromptManager
import com.example.budgetapp.util.RuleValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme

// =========================================================================
// 1. AssetCategorySettingsActivity (资产分类设置)
// =========================================================================

object MiuixAssetCategorySettingsEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixAssetCategorySettingsScreen(onBack = { activity.finish() })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun MiuixAssetCategorySettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(AssetCategoryManager.isEnabled(context)) }
    var categories by remember { mutableStateOf(AssetCategoryManager.getCategories(context).toList()) }

    var showAddDialog by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<String?>(null) }
    var deletingCategory by remember { mutableStateOf<String?>(null) }
    var inputText by remember { mutableStateOf("") }

    MiuixAdaptiveScaffold(title = "资产分类设置", onBack = onBack) { paddingValues, listState ->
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
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "开启资产分类",
                        summary = if (enabled) "点击分类可编辑，长按可删除" else "开启后可添加、编辑资产分类",
                        checked = enabled,
                        onCheckedChange = { checked ->
                            enabled = checked
                            AssetCategoryManager.setEnabled(context, checked)
                        }
                    )
                }
            }

            item {
                SmallTitle(text = "已有分类")
                MiuixSubPageCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (enabled) 1f else 0.45f)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        if (categories.isEmpty()) {
                            Text(
                                text = "暂无资产分类",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                categories.forEach { cat ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                                            .combinedClickable(
                                                enabled = enabled,
                                                onClick = {
                                                    inputText = cat
                                                    editingCategory = cat
                                                },
                                                onLongClick = {
                                                    deletingCategory = cat
                                                }
                                            )
                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = cat,
                                            fontSize = 14.sp,
                                            color = MiuixTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        TextButton(
                            text = "添加资产分类",
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            enabled = enabled,
                            onClick = {
                                inputText = ""
                                showAddDialog = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    WindowDialog(
        show = showAddDialog,
        title = "添加资产分类",
        onDismissRequest = { showAddDialog = false }
    ) {
        TextField(
            value = inputText,
            onValueChange = { inputText = it },
            label = "分类名称",
            singleLine = true
        )
        Spacer(modifier = Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { showAddDialog = false }, modifier = Modifier.weight(1f))
            TextButton(
                text = "添加",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    val name = inputText.trim()
                    if (name.isEmpty()) {
                        Toast.makeText(context, "请输入资产分类名称", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    if (categories.contains(name)) {
                        Toast.makeText(context, "该资产分类已存在", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    val updated = categories + name
                    AssetCategoryManager.saveCategories(context, updated)
                    categories = updated
                    showAddDialog = false
                },
                modifier = Modifier.weight(1f)
            )
        }
    }

    WindowDialog(
        show = editingCategory != null,
        title = "编辑资产分类",
        onDismissRequest = { editingCategory = null }
    ) {
        TextField(
            value = inputText,
            onValueChange = { inputText = it },
            label = "分类名称",
            singleLine = true
        )
        Spacer(modifier = Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(
                text = "删除",
                onClick = {
                    val target = editingCategory
                    editingCategory = null
                    deletingCategory = target
                },
                modifier = Modifier.weight(1f)
            )
            TextButton(
                text = "保存",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    val oldCat = editingCategory ?: return@TextButton
                    val newCat = inputText.trim()
                    if (newCat.isEmpty()) {
                        Toast.makeText(context, "请输入资产分类名称", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    if (newCat == oldCat) {
                        editingCategory = null
                        return@TextButton
                    }
                    if (categories.contains(newCat)) {
                        Toast.makeText(context, "该资产分类已存在", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    val updated = categories.map { if (it == oldCat) newCat else it }
                    AssetCategoryManager.saveCategories(context, updated)
                    AppDatabase.databaseWriteExecutor.execute {
                        AppDatabase.getDatabase(context.applicationContext)
                            .assetAccountDao()
                            .updateAssetCategoryName(oldCat, newCat)
                    }
                    categories = updated
                    editingCategory = null
                },
                modifier = Modifier.weight(1f)
            )
        }
    }

    WindowDialog(
        show = deletingCategory != null,
        title = "删除资产分类",
        summary = "确定要删除 \"${deletingCategory.orEmpty()}\" 吗？已使用该分类的资产会清空分类。",
        onDismissRequest = { deletingCategory = null }
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { deletingCategory = null }, modifier = Modifier.weight(1f))
            TextButton(
                text = "删除",
                onClick = {
                    val target = deletingCategory ?: return@TextButton
                    val updated = categories.filterNot { it == target }
                    AssetCategoryManager.saveCategories(context, updated)
                    AppDatabase.databaseWriteExecutor.execute {
                        AppDatabase.getDatabase(context.applicationContext)
                            .assetAccountDao()
                            .clearAssetCategory(target)
                    }
                    categories = updated
                    deletingCategory = null
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// =========================================================================
// 2. KeywordSettingActivity (关键字设置)
// =========================================================================

object MiuixKeywordSettingEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixKeywordSettingScreen(onBack = { activity.finish() })
        }
    }
}

private data class MiuixKeywordRow(val keyword: String, val type: Int)

@Composable
fun MiuixKeywordSettingScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { KeywordManager.initDefaults(context) }

    val appEntries = remember { KeywordManager.getSupportedApps().entries.toList() }
    var selectedAppIndex by remember { mutableIntStateOf(0) }
    val currentPkg = appEntries.getOrNull(selectedAppIndex)?.key.orEmpty()
    val currentAppName = appEntries.getOrNull(selectedAppIndex)?.value.orEmpty()

    var selectedTypeIndex by remember { mutableIntStateOf(0) } // 0 = expense, 1 = income
    var keywordInput by remember { mutableStateOf("") }
    var refreshTick by remember { mutableIntStateOf(0) }
    var deletingItem by remember { mutableStateOf<MiuixKeywordRow?>(null) }

    val items = remember(currentPkg, refreshTick) {
        if (currentPkg.isEmpty()) emptyList()
        else {
            val exp = KeywordManager.getKeywords(context, currentPkg, KeywordManager.TYPE_EXPENSE)
                .map { MiuixKeywordRow(it, KeywordManager.TYPE_EXPENSE) }
            val inc = KeywordManager.getKeywords(context, currentPkg, KeywordManager.TYPE_INCOME)
                .map { MiuixKeywordRow(it, KeywordManager.TYPE_INCOME) }
            exp + inc
        }
    }

    MiuixAdaptiveScaffold(title = "关键字设置", onBack = onBack) { paddingValues, listState ->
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
                SmallTitle(text = "目标应用")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    if (appEntries.isNotEmpty()) {
                        SuperDropdown(
                            title = "选择监听应用",
                            summary = "正在编辑 [$currentAppName] 的关键字",
                            items = appEntries.map { it.value },
                            selectedIndex = selectedAppIndex,
                            onSelectedIndexChange = { selectedAppIndex = it }
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "添加触发关键字")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TabRow(
                            tabs = listOf("支出触发词", "收入触发词"),
                            selectedTabIndex = selectedTypeIndex,
                            colors = TabRowDefaults.tabRowColors(
                                selectedBackgroundColor = MiuixTheme.colorScheme.primary,
                                selectedContentColor = MiuixTheme.colorScheme.onPrimary
                            ),
                            onTabSelected = { selectedTypeIndex = it }
                        )
                        TextField(
                            value = keywordInput,
                            onValueChange = { keywordInput = it },
                            label = "输入触发关键字",
                            singleLine = true
                        )
                        TextButton(
                            text = "添加关键字",
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            onClick = {
                                val kw = keywordInput.trim()
                                if (kw.isEmpty()) {
                                    Toast.makeText(context, "请输入关键字", Toast.LENGTH_SHORT).show()
                                    return@TextButton
                                }
                                if (currentPkg.isEmpty()) return@TextButton
                                val type = if (selectedTypeIndex == 1) KeywordManager.TYPE_INCOME else KeywordManager.TYPE_EXPENSE
                                KeywordManager.addKeyword(context, currentPkg, type, kw)
                                keywordInput = ""
                                refreshTick++
                                Toast.makeText(context, "已添加: $kw", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "已配置关键字（${items.size}）")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    if (items.isEmpty()) {
                        Text(
                            text = "暂无触发关键字",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(16.dp)
                        )
                    } else {
                        items.forEach { row ->
                            val isExpense = row.type == KeywordManager.TYPE_EXPENSE
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { deletingItem = row }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = row.keyword,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (isExpense) "支出触发词" else "收入触发词",
                                        fontSize = 13.sp,
                                        color = if (isExpense) FinanceColors.expenseGreen else FinanceColors.incomeRed
                                    )
                                }
                                IconButton(onClick = { deletingItem = row }) {
                                    Icon(
                                        imageVector = MiuixIcons.Regular.Delete,
                                        contentDescription = "删除",
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    WindowDialog(
        show = deletingItem != null,
        title = "删除关键字",
        summary = "确定要删除关键字 “${deletingItem?.keyword.orEmpty()}” 吗？",
        onDismissRequest = { deletingItem = null }
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { deletingItem = null }, modifier = Modifier.weight(1f))
            TextButton(
                text = "删除",
                onClick = {
                    val target = deletingItem ?: return@TextButton
                    KeywordManager.removeKeyword(context, currentPkg, target.type, target.keyword)
                    refreshTick++
                    Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
                    deletingItem = null
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// =========================================================================
// 3. AiModelManagerActivity (AI 模型配置管理)
// =========================================================================

object MiuixAiModelManagerEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity, modelType: String) {
        activity.setContent {
            MiuixAiModelManagerScreen(modelType = modelType, onBack = { activity.finish() })
        }
    }
}

@Composable
fun MiuixAiModelManagerScreen(modelType: String, onBack: () -> Unit) {
    val context = LocalContext.current
    var selectedTab by remember(modelType) {
        mutableIntStateOf(
            when (modelType) {
                "vision" -> 1
                "audio" -> 2
                else -> 0
            }
        )
    }
    val activeModelType = when (selectedTab) {
        1 -> "vision"
        2 -> "audio"
        else -> "text"
    }
    val activeTypeLabel = when (selectedTab) {
        1 -> "视觉模型"
        2 -> "音频模型"
        else -> "文本模型"
    }

    var refreshTick by remember { mutableIntStateOf(0) }
    val profiles = remember(activeModelType, refreshTick) {
        AiModelProfile.loadProfilesByType(context, activeModelType).toList()
    }

    var showEditDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<AiModelProfile?>(null) }
    var deletingProfile by remember { mutableStateOf<AiModelProfile?>(null) }

    var fName by remember { mutableStateOf("") }
    var fModel by remember { mutableStateOf("") }
    var fUrl by remember { mutableStateOf("") }
    var fKey by remember { mutableStateOf("") }

    fun openEditor(profile: AiModelProfile?) {
        editingProfile = profile
        fName = profile?.name.orEmpty()
        fModel = profile?.modelName.orEmpty()
        fUrl = profile?.baseUrl.orEmpty()
        fKey = profile?.apiKey.orEmpty()
        showEditDialog = true
    }

    MiuixAdaptiveScaffold(
        title = "模型预设管理",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Add,
                contentDescription = "添加配置",
                onClick = { openEditor(null) },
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixSlidingTabRow(
                    tabs = listOf("文本模型", "视觉模型", "音频模型"),
                    selectedTabIndex = selectedTab,
                    onTabSelected = { selectedTab = it }
                )
            }
            if (profiles.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "暂无${activeTypeLabel}预设，点击右上角「+」添加",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            TextButton(
                                text = "添加${activeTypeLabel}配置",
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = { openEditor(null) }
                            )
                        }
                    }
                }
            } else {
                items(profiles.size) { index ->
                    val p = profiles[index]
                    val maskedKey = if (!p.apiKey.isNullOrEmpty()) {
                        "sk-***" + p.apiKey.takeLast(4)
                    } else {
                        "未设置"
                    }
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { openEditor(p) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = p.name.orEmpty(),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "模型：${p.modelName.orEmpty()}",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.primary
                                )
                                if (!p.baseUrl.isNullOrBlank()) {
                                    Text(
                                        text = p.baseUrl,
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                                Text(
                                    text = "Key：$maskedKey",
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            IconButton(onClick = { openEditor(p) }) {
                                Icon(
                                    imageVector = MiuixIcons.Regular.Edit,
                                    contentDescription = "编辑",
                                    tint = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(onClick = { deletingProfile = p }) {
                                Icon(
                                    imageVector = MiuixIcons.Regular.Delete,
                                    contentDescription = "删除",
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    WindowDialog(
        show = showEditDialog,
        title = if (editingProfile == null) "添加${activeTypeLabel}配置" else "编辑${activeTypeLabel}配置",
        onDismissRequest = { showEditDialog = false }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val stripBreaks: (String) -> String = { it.replace("\r", "").replace("\n", "") }
            TextField(value = fName, onValueChange = { fName = stripBreaks(it) }, label = "配置名称", singleLine = true)
            TextField(value = fModel, onValueChange = { fModel = stripBreaks(it) }, label = "模型名称", singleLine = true)
            TextField(value = fUrl, onValueChange = { fUrl = stripBreaks(it) }, label = "接口地址 (可选)", singleLine = true)
            TextField(value = fKey, onValueChange = { fKey = stripBreaks(it) }, label = "API Key (可选)", singleLine = true)
            Spacer(modifier = Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(text = "取消", onClick = { showEditDialog = false }, modifier = Modifier.weight(1f))
                TextButton(
                    text = "保存",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val name = com.example.budgetapp.ai.AiConfig.sanitizeSingleLine(fName)
                        val modelName = com.example.budgetapp.ai.AiConfig.sanitizeSingleLine(fModel)
                        val baseUrl = com.example.budgetapp.ai.AiConfig.sanitizeSingleLine(fUrl)
                        val apiKey = com.example.budgetapp.ai.AiConfig.sanitizeSingleLine(fKey)
                        if (name.isEmpty()) {
                            Toast.makeText(context, "请输入配置名称", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        if (modelName.isEmpty()) {
                            Toast.makeText(context, "请输入模型名称", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        val target = editingProfile
                        if (target == null) {
                            AiModelProfile.addProfile(context, AiModelProfile(name, modelName, baseUrl, apiKey, activeModelType))
                            Toast.makeText(context, "添加成功", Toast.LENGTH_SHORT).show()
                        } else {
                            target.name = name
                            target.modelName = modelName
                            target.baseUrl = baseUrl
                            target.apiKey = apiKey
                            AiModelProfile.updateProfile(context, target)
                            Toast.makeText(context, "保存成功", Toast.LENGTH_SHORT).show()
                        }
                        refreshTick++
                        showEditDialog = false
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    WindowDialog(
        show = deletingProfile != null,
        title = "删除配置",
        summary = "确定要删除配置 \"${deletingProfile?.name.orEmpty()}\" 吗？删除后将无法恢复。",
        onDismissRequest = { deletingProfile = null }
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { deletingProfile = null }, modifier = Modifier.weight(1f))
            TextButton(
                text = "删除",
                onClick = {
                    val target = deletingProfile ?: return@TextButton
                    AiModelProfile.deleteProfile(context, target.id)
                    Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
                    refreshTick++
                    deletingProfile = null
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// =========================================================================
// 4. AiCategoryRuleActivity (AI 分类关键字规则)
// =========================================================================

object MiuixAiCategoryRuleEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixAiCategoryRuleScreen(onBack = { activity.finish() })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun MiuixAiCategoryRuleScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var refreshTick by remember { mutableIntStateOf(0) }
    val rules = remember(refreshTick) { AiCategoryRuleManager.getRules(context).toList() }
    val expenseCategories = remember { CategoryManager.getExpenseCategories(context).toList() }
    val incomeCategories = remember { CategoryManager.getIncomeCategories(context).toList() }
    val subEnabled = remember { CategoryManager.isSubCategoryEnabled(context) }

    var showEditor by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableIntStateOf(-1) }
    var keywordInput by remember { mutableStateOf("") }
    var isExpense by remember { mutableStateOf(true) }
    var selectedCategory by remember { mutableStateOf(expenseCategories.firstOrNull().orEmpty()) }
    var selectedSubCategory by remember { mutableStateOf("") }

    var subPickerCategory by remember { mutableStateOf<String?>(null) }
    var deletingTarget by remember { mutableStateOf<Pair<CategoryRule, Int>?>(null) }
    var duplicateWarning by remember { mutableStateOf<RuleValidator.ValidationResult?>(null) }

    fun openEditor(rule: CategoryRule?, index: Int) {
        editingIndex = index
        keywordInput = rule?.keyword.orEmpty()
        isExpense = rule == null || rule.type == 0
        val cats = if (isExpense) expenseCategories else incomeCategories
        selectedCategory = rule?.category ?: cats.firstOrNull().orEmpty()
        selectedSubCategory = rule?.subCategory.orEmpty()
        showEditor = true
    }

    fun saveValidKeywords(validKeywords: List<String>) {
        if (validKeywords.isEmpty()) {
            Toast.makeText(context, "没有可添加的关键字", Toast.LENGTH_SHORT).show()
            return
        }
        val type = if (isExpense) 0 else 1
        val newRules = validKeywords.map { CategoryRule(it, selectedCategory, selectedSubCategory, type) }
        if (editingIndex >= 0) {
            AiCategoryRuleManager.replaceRule(context, editingIndex, newRules)
            Toast.makeText(context, "已更新为 ${newRules.size} 条规则", Toast.LENGTH_SHORT).show()
        } else {
            AiCategoryRuleManager.addRules(context, newRules)
            Toast.makeText(context, "已添加 ${newRules.size} 条规则", Toast.LENGTH_SHORT).show()
        }
        refreshTick++
        showEditor = false
    }

    MiuixAdaptiveScaffold(
        title = "AI 分类关键字规则",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Add,
                contentDescription = "添加规则",
                onClick = { openEditor(null, -1) },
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (rules.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "暂无分类关键字规则",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            TextButton(
                                text = "添加规则",
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = { openEditor(null, -1) }
                            )
                        }
                    }
                }
            } else {
                item {
                    SmallTitle(text = "已配置规则（${rules.size}，长按可删除）")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        rules.forEachIndexed { idx, rule ->
                            val typeStr = if (rule.type == 0) "支出" else "收入"
                            val catDesc = if (!rule.subCategory.isNullOrEmpty()) {
                                "$typeStr - ${rule.category} > ${rule.subCategory}"
                            } else {
                                "$typeStr - ${rule.category}"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = { openEditor(rule, idx) },
                                        onLongClick = { deletingTarget = rule to idx }
                                    )
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rule.keyword.orEmpty(),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = catDesc,
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                                IconButton(onClick = { deletingTarget = rule to idx }) {
                                    Icon(
                                        imageVector = MiuixIcons.Regular.Delete,
                                        contentDescription = "删除",
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    WindowDialog(
        show = showEditor,
        title = if (editingIndex >= 0) "编辑规则" else "添加规则",
        onDismissRequest = { showEditor = false }
    ) {
        val currentCats = if (isExpense) expenseCategories else incomeCategories
        val batchCount = if (BatchInputParser.isBatchInput(keywordInput)) {
            BatchInputParser.parseKeywords(keywordInput).size
        } else 0

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextField(
                value = keywordInput,
                onValueChange = { keywordInput = it },
                label = "关键字（支持逗号/换行批量输入）"
            )
            if (batchCount > 0) {
                Text(
                    text = "将创建 $batchCount 条规则",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.primary
                )
            }
            TabRow(
                tabs = listOf("支出", "收入"),
                selectedTabIndex = if (isExpense) 0 else 1,
                colors = TabRowDefaults.tabRowColors(
                    selectedBackgroundColor = MiuixTheme.colorScheme.primary,
                    selectedContentColor = MiuixTheme.colorScheme.onPrimary
                ),
                onTabSelected = { tabIdx ->
                    val nextExpense = tabIdx == 0
                    if (nextExpense != isExpense) {
                        isExpense = nextExpense
                        val nextCats = if (nextExpense) expenseCategories else incomeCategories
                        selectedCategory = nextCats.firstOrNull().orEmpty()
                        selectedSubCategory = ""
                    }
                }
            )
            Text(
                text = buildString {
                    append("已选择：")
                    append(if (isExpense) "支出" else "收入")
                    append(" - ")
                    append(selectedCategory)
                    if (selectedSubCategory.isNotEmpty()) append(" > $selectedSubCategory")
                    if (subEnabled) append("（长按分类选细分）")
                },
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    currentCats.forEach { cat ->
                        val isSelected = cat == selectedCategory
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) MiuixTheme.colorScheme.primary
                                    else MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                )
                                .combinedClickable(
                                    onClick = {
                                        selectedCategory = cat
                                        selectedSubCategory = ""
                                    },
                                    onLongClick = {
                                        if (subEnabled) {
                                            selectedCategory = cat
                                            subPickerCategory = cat
                                        }
                                    }
                                )
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = cat,
                                fontSize = 13.sp,
                                color = if (isSelected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(text = "取消", onClick = { showEditor = false }, modifier = Modifier.weight(1f))
                TextButton(
                    text = "确定",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val parsed = BatchInputParser.parseKeywords(keywordInput.trim())
                        val validation = RuleValidator.validate(context, parsed, editingIndex)
                        if (!validation.isValid) {
                            Toast.makeText(context, validation.errorMessage, Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        if (selectedCategory.isEmpty()) {
                            Toast.makeText(context, "请选择分类", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        if (validation.duplicateKeywords.isNotEmpty()) {
                            duplicateWarning = validation
                            return@TextButton
                        }
                        saveValidKeywords(validation.validKeywords)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    WindowDialog(
        show = subPickerCategory != null,
        title = "${subPickerCategory.orEmpty()} - 选择细分",
        onDismissRequest = { subPickerCategory = null }
    ) {
        val cat = subPickerCategory.orEmpty()
        val subs = remember(cat) { if (cat.isEmpty()) emptyList() else CategoryManager.getSubCategories(context, cat) }
        if (subs.isEmpty()) {
            Text(
                text = "该分类暂无细分",
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                subs.forEach { sub ->
                    val selected = sub == selectedSubCategory
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) MiuixTheme.colorScheme.primary
                                else MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            )
                            .clickable {
                                selectedSubCategory = if (selected) "" else sub
                                subPickerCategory = null
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = sub,
                            fontSize = 13.sp,
                            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        TextButton(text = "关闭", onClick = { subPickerCategory = null }, modifier = Modifier.fillMaxWidth())
    }

    WindowDialog(
        show = duplicateWarning != null,
        title = "存在重复关键字",
        summary = "以下关键字已存在：${duplicateWarning?.duplicateKeywords?.joinToString(", ").orEmpty()}",
        onDismissRequest = { duplicateWarning = null }
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { duplicateWarning = null }, modifier = Modifier.weight(1f))
            TextButton(
                text = "跳过重复并保存",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    val v = duplicateWarning
                    duplicateWarning = null
                    if (v != null) saveValidKeywords(v.validKeywords)
                },
                modifier = Modifier.weight(1f)
            )
        }
    }

    WindowDialog(
        show = deletingTarget != null,
        title = "删除规则",
        summary = "确定要删除规则 \"${deletingTarget?.first?.keyword.orEmpty()}\" 吗？",
        onDismissRequest = { deletingTarget = null }
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { deletingTarget = null }, modifier = Modifier.weight(1f))
            TextButton(
                text = "删除",
                onClick = {
                    val target = deletingTarget ?: return@TextButton
                    AiCategoryRuleManager.deleteRule(context, target.second)
                    refreshTick++
                    Toast.makeText(context, "规则已删除", Toast.LENGTH_SHORT).show()
                    deletingTarget = null
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// =========================================================================
// 5. AiPromptEditorActivity (AI 系统提示词编辑器)
// =========================================================================

class MiuixPromptEditorBridge(
    val promptState: MutableState<String> = mutableStateOf(""),
    val isCustomState: MutableState<Boolean> = mutableStateOf(false)
)

interface MiuixPromptEditorCallbacks {
    fun onImportRequest()
    fun onExportRequest(currentPrompt: String)
}

object MiuixAiPromptEditorEntry {
    @JvmStatic
    fun attach(
        activity: ComponentActivity,
        bridge: MiuixPromptEditorBridge,
        callbacks: MiuixPromptEditorCallbacks
    ) {
        activity.setContent {
            MiuixAiPromptEditorScreen(
                bridge = bridge,
                callbacks = callbacks,
                onBack = { activity.finish() }
            )
        }
    }
}

@Composable
fun MiuixAiPromptEditorScreen(
    bridge: MiuixPromptEditorBridge,
    callbacks: MiuixPromptEditorCallbacks,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var showClearDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var showRulesDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val (loaded, custom) = withContext(Dispatchers.IO) {
            if (PromptManager.hasCustomPrompt(context)) {
                PromptManager.getCustomPrompt(context) to true
            } else {
                PromptTemplate.buildEditableTemplate() to false
            }
        }
        bridge.promptState.value = loaded
        bridge.isCustomState.value = custom
        if (PromptManager.isFirstTimeAccess(context)) {
            showRulesDialog = true
        }
    }

    val promptText = bridge.promptState.value
    val isCustom = bridge.isCustomState.value

    MiuixAdaptiveScaffold(title = "AI 提示词编辑器", onBack = onBack) { paddingValues, listState ->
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
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isCustom) "当前使用：自定义提示词" else "当前使用：默认提示词",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isCustom) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Text(
                            text = "字符数: ${promptText.length}",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperArrow(title = "查看规则说明", onClick = { showRulesDialog = true })
                    SuperArrow(title = "从文件导入 (.txt)", onClick = { callbacks.onImportRequest() })
                    SuperArrow(
                        title = "导出到文件 (.txt)",
                        onClick = {
                            if (promptText.trim().isEmpty()) {
                                Toast.makeText(context, "提示词内容为空，无法导出", Toast.LENGTH_SHORT).show()
                            } else {
                                callbacks.onExportRequest(promptText)
                            }
                        }
                    )
                    SuperArrow(title = "清空编辑器内容", onClick = { showClearDialog = true })
                }
            }

            item {
                SmallTitle(text = "静态规则模板")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        TextField(
                            value = promptText,
                            onValueChange = { bridge.promptState.value = it },
                            label = "提示词内容",
                            maxLines = 24,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 240.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TextButton(
                                text = "恢复默认",
                                onClick = { showRestoreDialog = true },
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "保存提示词",
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = {
                                    val res = PromptManager.validatePrompt(promptText)
                                    if (!res.isValid) {
                                        Toast.makeText(context, res.errorMessage, Toast.LENGTH_SHORT).show()
                                        return@TextButton
                                    }
                                    if (res.warningMessage != null) {
                                        Toast.makeText(context, res.warningMessage, Toast.LENGTH_LONG).show()
                                    }
                                    PromptManager.saveCustomPrompt(context, promptText)
                                    bridge.isCustomState.value = true
                                    Toast.makeText(context, "提示词已保存", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }

    WindowDialog(
        show = showClearDialog,
        title = "清空内容",
        summary = "确定要清空当前编辑器中的提示词内容吗？",
        onDismissRequest = { showClearDialog = false }
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { showClearDialog = false }, modifier = Modifier.weight(1f))
            TextButton(
                text = "清空",
                onClick = {
                    bridge.promptState.value = ""
                    Toast.makeText(context, "已清空编辑器内容", Toast.LENGTH_SHORT).show()
                    showClearDialog = false
                },
                modifier = Modifier.weight(1f)
            )
        }
    }

    WindowDialog(
        show = showRestoreDialog,
        title = "恢复默认提示词",
        summary = "将清除您的自定义提示词并恢复为系统默认模板，确定继续吗？",
        onDismissRequest = { showRestoreDialog = false }
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { showRestoreDialog = false }, modifier = Modifier.weight(1f))
            TextButton(
                text = "恢复默认",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    PromptManager.clearCustomPrompt(context)
                    bridge.promptState.value = PromptTemplate.buildEditableTemplate()
                    bridge.isCustomState.value = false
                    Toast.makeText(context, "已恢复默认提示词", Toast.LENGTH_SHORT).show()
                    showRestoreDialog = false
                },
                modifier = Modifier.weight(1f)
            )
        }
    }

    WindowDialog(
        show = showRulesDialog,
        title = "提示词编辑说明",
        onDismissRequest = {
            PromptManager.markRulesShown(context)
            showRulesDialog = false
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "编辑器中显示的是可自由编辑的静态规则模板。\n\n" +
                    "以下动态内容会在 AI 识别时自动注入，无需手动维护：\n" +
                    "• 当前系统时间\n" +
                    "• 支出/收入分类与二级分类列表\n" +
                    "• 可用资产账户列表\n" +
                    "• JSON 输出示例\n\n" +
                    "⚠️ 请保持 JSON 输出格式要求完整，否则可能导致识别失败。",
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = MiuixTheme.colorScheme.onSurface
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        TextButton(
            text = "我知道了",
            colors = ButtonDefaults.textButtonColorsPrimary(),
            onClick = {
                PromptManager.markRulesShown(context)
                showRulesDialog = false
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}
