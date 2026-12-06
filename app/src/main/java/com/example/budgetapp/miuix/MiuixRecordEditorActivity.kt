package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.extra.WindowDialog
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Full-screen Miuix page for creating or editing a transaction ("记一笔" / "编辑账单").
 */
class MiuixRecordEditorActivity : ComponentActivity() {

    private lateinit var viewModel: FinanceViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixViewStyler.applySystemBars(this)

        viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val editTxId = intent.getIntExtra(EXTRA_TX_ID, -1)
        val epochDay = intent.getLongExtra(EXTRA_EPOCH_DAY, LocalDate.now().toEpochDay())
        val initialDate = LocalDate.ofEpochDay(epochDay)

        setContent {
            MiuixRecordEditorScreen(
                editTxId = editTxId,
                initialDate = initialDate,
                viewModel = viewModel,
                onFinish = { finish() }
            )
        }
    }

    companion object {
        const val EXTRA_TX_ID = "extra_tx_id"
        const val EXTRA_EPOCH_DAY = "extra_epoch_day"

        @JvmStatic
        fun startForNew(context: Context, date: LocalDate) {
            val intent = Intent(context, MiuixRecordEditorActivity::class.java).apply {
                putExtra(EXTRA_TX_ID, -1)
                putExtra(EXTRA_EPOCH_DAY, date.toEpochDay())
            }
            context.startActivity(intent)
        }

        @JvmStatic
        fun startForEdit(context: Context, transactionId: Int) {
            val intent = Intent(context, MiuixRecordEditorActivity::class.java).apply {
                putExtra(EXTRA_TX_ID, transactionId)
            }
            context.startActivity(intent)
        }
    }
}

private fun sanitizeDecimalAmount(input: String): String {
    val filtered = input.filter { it.isDigit() || it == '.' }
    val dotIdx = filtered.indexOf('.')
    if (dotIdx < 0) return filtered
    val before = filtered.substring(0, dotIdx + 1)
    val after = filtered.substring(dotIdx + 1).replace(".", "").take(2)
    return before + after
}

@Composable
private fun MiuixRecordEditorScreen(
    editTxId: Int,
    initialDate: LocalDate,
    viewModel: FinanceViewModel,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val assistantConfig = remember { AssistantConfig(context) }

    val allTransactions by viewModel.allTransactions.observeAsState(emptyList())
    val allAssets by viewModel.allAssets.observeAsState(emptyList())

    val existingTx = remember(editTxId, allTransactions) {
        if (editTxId > 0) allTransactions.firstOrNull { it.id == editTxId } else null
    }
    val isEditMode = editTxId > 0

    val isAssetEnabled = remember { assistantConfig.isAssetsEnabled }
    val isBudgetFeatureEnabled = remember { prefs.getBoolean("is_budget_enabled", false) }
    val isCurrencyEnabled = remember { prefs.getBoolean("enable_currency", false) }
    val isSubCategoryEnabled = remember { CategoryManager.isSubCategoryEnabled(context) }

    val selectableAssets = remember(allAssets) {
        buildList {
            add(AssetAccount("不关联资产", 0.0, 0).apply { id = 0 })
            allAssets.filter { it.type == 0 || it.type == 1 || it.type == 2 }.forEach { add(it) }
        }
    }

    val expenseCategories = remember { CategoryManager.getExpenseCategories(context) }
    val incomeCategories = remember { CategoryManager.getIncomeCategories(context) }

    // Form states
    var initializedFromExisting by remember { mutableStateOf(false) }
    var typeTabIndex by remember { mutableIntStateOf(0) } // 0=支出, 1=收入, 2=负债, 3=借出
    var amountText by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(expenseCategories.firstOrNull() ?: "餐饮") }
    var selectedSubCategory by remember { mutableStateOf("") }
    var customCategoryText by remember { mutableStateOf("") }
    var targetObjectText by remember { mutableStateOf("") }
    var remarkText by remember { mutableStateOf("") }
    var excludeFromBudget by remember { mutableStateOf(false) }
    var currencySymbol by remember {
        mutableStateOf(prefs.getString("default_currency_symbol", "¥") ?: "¥")
    }
    var selectedAssetIndex by remember { mutableIntStateOf(0) }
    var timestampMillis by remember {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, initialDate.year)
            set(Calendar.MONTH, initialDate.monthValue - 1)
            set(Calendar.DAY_OF_MONTH, initialDate.dayOfMonth)
        }
        mutableLongStateOf(cal.timeInMillis)
    }

    // Sub-category picker state
    var subCatPickerParent by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showRevokeConfirm by remember { mutableStateOf(false) }
    var showCurrencyDialog by remember { mutableStateOf(false) }

    // Pre-fill default asset for new transaction
    LaunchedEffect(selectableAssets, isEditMode) {
        if (!isEditMode && selectedAssetIndex == 0 && selectableAssets.size > 1) {
            val defaultId = assistantConfig.defaultAssetId
            val idx = selectableAssets.indexOfFirst { it.id == defaultId }
            if (idx > 0) selectedAssetIndex = idx
        }
    }

    // Pre-fill existing transaction once loaded
    LaunchedEffect(existingTx, selectableAssets) {
        val tx = existingTx ?: return@LaunchedEffect
        if (initializedFromExisting) return@LaunchedEffect
        initializedFromExisting = true

        typeTabIndex = when (tx.type) {
            1 -> 1
            3 -> 2
            4 -> 3
            else -> 0
        }
        amountText = String.format(Locale.US, "%.2f", tx.amount)
        timestampMillis = tx.date
        remarkText = tx.remark ?: ""
        targetObjectText = tx.targetObject ?: ""
        excludeFromBudget = tx.excludeFromBudget
        if (!tx.currencySymbol.isNullOrEmpty()) {
            currencySymbol = tx.currencySymbol
        }
        selectedSubCategory = tx.subCategory ?: ""

        val listForType = if (typeTabIndex == 1) incomeCategories else expenseCategories
        val txCat = tx.category ?: ""
        if (typeTabIndex == 0 || typeTabIndex == 1) {
            if (listForType.contains(txCat)) {
                selectedCategory = txCat
            } else if (txCat.isNotEmpty()) {
                selectedCategory = "自定义"
                customCategoryText = txCat
            }
        }
        if (tx.assetId != 0) {
            val idx = selectableAssets.indexOfFirst { it.id == tx.assetId }
            if (idx >= 0) selectedAssetIndex = idx
        }
    }

    val currentCategories = if (typeTabIndex == 1) incomeCategories else expenseCategories
    val formattedDateTime = remember(timestampMillis) {
        SimpleDateFormat("yyyy年MM月dd日 HH:mm", Locale.CHINA).format(Date(timestampMillis))
    }

    fun performSave() {
        val amount = amountText.toDoubleOrNull()
        if (amount == null || amount <= 0.0) {
            Toast.makeText(context, "请输入有效金额", Toast.LENGTH_SHORT).show()
            return
        }
        val txType = when (typeTabIndex) {
            1 -> 1
            2 -> 3
            3 -> 4
            else -> 0
        }
        val finalCategory = when (txType) {
            3 -> "借入"
            4 -> "借出"
            else -> {
                if (selectedCategory == "自定义") {
                    val custom = customCategoryText.trim()
                    if (custom.isEmpty()) {
                        Toast.makeText(context, "请输入自定义分类", Toast.LENGTH_SHORT).show()
                        return
                    }
                    custom
                } else {
                    selectedCategory
                }
            }
        }
        val finalTarget = if (txType == 3 || txType == 4) {
            val t = targetObjectText.trim()
            if (t.isEmpty()) {
                Toast.makeText(context, "请输入负债/借出对象", Toast.LENGTH_SHORT).show()
                return
            }
            t
        } else ""

        val assetId = if (isAssetEnabled && selectedAssetIndex in selectableAssets.indices) {
            selectableAssets[selectedAssetIndex].id
        } else 0

        val noteText = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(timestampMillis))
        val newTx = Transaction(
            timestampMillis,
            txType,
            finalCategory,
            amount,
            noteText,
            remarkText.trim()
        ).apply {
            this.assetId = assetId
            this.currencySymbol = currencySymbol
            this.subCategory = if (txType == 0 || txType == 1) selectedSubCategory else ""
            this.targetObject = finalTarget
            this.excludeFromBudget = if (txType == 0) excludeFromBudget else false
            if (existingTx != null) {
                this.id = existingTx.id
                this.photoPath = existingTx.photoPath ?: ""
                this.isSettled = existingTx.isSettled
                this.recurringRuleId = existingTx.recurringRuleId
                this.scheduledExecuteTime = existingTx.scheduledExecuteTime
            }
        }

        com.example.budgetapp.util.HapticUtils.tap(hostView)
        if (existingTx != null) {
            viewModel.updateTransactionWithAssetSync(existingTx, newTx)
            Toast.makeText(context, "已更新账单", Toast.LENGTH_SHORT).show()
        } else {
            viewModel.addTransactionWithAssetSync(newTx)
            Toast.makeText(context, "已保存账单", Toast.LENGTH_SHORT).show()
        }
        onFinish()
    }

    MiuixAdaptiveScaffold(
        title = if (isEditMode) "编辑账单" else "记一笔",
        onBack = onFinish
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Type Segmented Selector
            item {
                val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
                MiuixSlidingTabRow(
                    tabs = listOf("支出", "收入", "负债", "借出"),
                    selectedTabIndex = typeTabIndex,
                    onTabSelected = { newIdx ->
                        typeTabIndex = newIdx
                        selectedSubCategory = ""
                        if (newIdx == 0 && !expenseCategories.contains(selectedCategory)) {
                            selectedCategory = expenseCategories.firstOrNull() ?: "餐饮"
                        } else if (newIdx == 1 && !incomeCategories.contains(selectedCategory)) {
                            selectedCategory = incomeCategories.firstOrNull() ?: "工资"
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .miuixLiveGlass(cornerRadius = 16.dp, blurRadiusDp = 22f),
                    useHostGlassBackground = isCustomBg
                )
            }

            // 2. Amount & Date Card
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (isCurrencyEnabled) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MiuixTheme.colorScheme.secondaryContainer)
                                        .clickable { showCurrencyDialog = true }
                                        .padding(horizontal = 14.dp, vertical = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = currencySymbol,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.primary
                                    )
                                }
                            }
                            MiuixGlassTextField(
                                value = amountText,
                                onValueChange = { amountText = sanitizeDecimalAmount(it) },
                                label = "金额（$currencySymbol）",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    SuperArrow(
                        title = "日期与时间",
                        summary = formattedDateTime,
                        onClick = {
                            val cal = Calendar.getInstance().apply { timeInMillis = timestampMillis }
                            MiuixDatePickerHelper.showDatePicker(
                                context,
                                cal.get(Calendar.YEAR),
                                cal.get(Calendar.MONTH) + 1,
                                cal.get(Calendar.DAY_OF_MONTH)
                            ) { y, m, d ->
                                cal.set(Calendar.YEAR, y)
                                cal.set(Calendar.MONTH, m - 1)
                                cal.set(Calendar.DAY_OF_MONTH, d)
                                timestampMillis = cal.timeInMillis
                                MiuixDatePickerHelper.showTimePicker(
                                    context,
                                    cal.get(Calendar.HOUR_OF_DAY),
                                    cal.get(Calendar.MINUTE)
                                ) { h, min ->
                                    cal.set(Calendar.HOUR_OF_DAY, h)
                                    cal.set(Calendar.MINUTE, min)
                                    timestampMillis = cal.timeInMillis
                                }
                            }
                        }
                    )
                }
            }

            // 3. Category Grid (Expense / Income) OR Counterparty (Liability / Lend)
            if (typeTabIndex == 0 || typeTabIndex == 1) {
                item {
                    val catHeader = if (selectedSubCategory.isNotEmpty()) {
                        "选择分类（已选：$selectedCategory · $selectedSubCategory）"
                    } else {
                        "选择分类"
                    }
                    SmallTitle(text = catHeader)
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val rows = currentCategories.chunked(4)
                            rows.forEach { rowCats ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowCats.forEach { cat ->
                                        val isSelected = selectedCategory == cat
                                        val bgColor = if (isSelected) {
                                            MiuixTheme.colorScheme.primary
                                        } else {
                                            MiuixTheme.colorScheme.secondaryContainer
                                        }
                                        val fgColor = if (isSelected) {
                                            MiuixTheme.colorScheme.onPrimary
                                        } else {
                                            MiuixTheme.colorScheme.onSurface
                                        }
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(40.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(bgColor)
                                                .clickable {
                                                    com.example.budgetapp.util.HapticUtils.tap(hostView)
                                                    selectedCategory = cat
                                                    selectedSubCategory = ""
                                                    if (isSubCategoryEnabled && cat != "自定义") {
                                                        val subs = CategoryManager.getSubCategories(context, cat)
                                                        if (subs.isNotEmpty()) {
                                                            subCatPickerParent = cat
                                                        }
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = cat,
                                                fontSize = 13.sp,
                                                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                                                color = fgColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.padding(horizontal = 4.dp)
                                            )
                                        }
                                    }
                                    repeat(4 - rowCats.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }

                            if (selectedCategory == "自定义") {
                                Spacer(modifier = Modifier.height(4.dp))
                                TextField(
                                    value = customCategoryText,
                                    onValueChange = { customCategoryText = it },
                                    label = "输入自定义分类名称",
                                    singleLine = true
                                )
                            }
                        }
                    }
                }
            } else {
                item {
                    SmallTitle(text = if (typeTabIndex == 2) "负债对象" else "借出对象")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.padding(16.dp)) {
                            MiuixGlassTextField(
                                value = targetObjectText,
                                onValueChange = { targetObjectText = it },
                                label = if (typeTabIndex == 2) "输入负债对象（必填）" else "输入借出对象（必填）",
                                singleLine = true
                            )
                        }
                    }
                }
            }

            // 4. Asset, Remark & Budget Options Card
            item {
                SmallTitle(text = "账户与备注")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    if (isAssetEnabled && selectableAssets.isNotEmpty()) {
                        SuperDropdown(
                            title = "关联资产账户",
                            items = selectableAssets.map { it.name },
                            selectedIndex = selectedAssetIndex.coerceIn(0, selectableAssets.lastIndex),
                            onSelectedIndexChange = { selectedAssetIndex = it }
                        )
                    }
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        MiuixGlassTextField(
                            value = remarkText,
                            onValueChange = { remarkText = it },
                            label = "备注（可选）",
                            singleLine = true
                        )
                    }
                    if (isBudgetFeatureEnabled && typeTabIndex == 0) {
                        SuperSwitch(
                            title = "不计入本月预算",
                            summary = "开启后此笔支出不参与预算统计",
                            checked = excludeFromBudget,
                            onCheckedChange = { excludeFromBudget = it }
                        )
                    }
                }
            }

            // 5. Save / Delete / Revoke Actions
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MiuixGlassTextButton(
                        text = if (isEditMode) "保存修改" else "保 存",
                        primary = true,
                        onClick = { performSave() },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isEditMode && existingTx != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MiuixGlassTextButton(
                                text = "删除",
                                onClick = { showDeleteConfirm = true },
                                modifier = Modifier.weight(1f)
                            )
                            MiuixGlassTextButton(
                                text = "撤回（还原资产）",
                                onClick = { showRevokeConfirm = true },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }

    // Sub-category picker dialog
    val parentForSub = subCatPickerParent
    if (parentForSub != null) {
        val subs = remember(parentForSub) { CategoryManager.getSubCategories(context, parentForSub) }
        WindowDialog(
            show = true,
            title = "$parentForSub · 二级分类",
            summary = "选择细分分类（可跳过）",
            onDismissRequest = { subCatPickerParent = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                subs.chunked(3).forEach { rowSubs ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowSubs.forEach { sub ->
                            TextButton(
                                text = sub,
                                onClick = {
                                    selectedSubCategory = sub
                                    subCatPickerParent = null
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(3 - rowSubs.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    text = "不选二级分类",
                    onClick = {
                        selectedSubCategory = ""
                        subCatPickerParent = null
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    // Currency Picker Dialog
    if (showCurrencyDialog) {
        val symbols = remember { listOf("¥", "$", "€", "£", "HK$", "NT$", "₩", "₽") }
        WindowDialog(
            show = true,
            title = "选择货币单位",
            onDismissRequest = { showCurrencyDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                symbols.chunked(4).forEach { rowSyms ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowSyms.forEach { sym ->
                            TextButton(
                                text = sym,
                                colors = if (sym == currencySymbol) {
                                    ButtonDefaults.textButtonColorsPrimary()
                                } else {
                                    ButtonDefaults.textButtonColors()
                                },
                                onClick = {
                                    currencySymbol = sym
                                    showCurrencyDialog = false
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }

    // Delete Confirmation Dialog
    if (showDeleteConfirm && existingTx != null) {
        WindowDialog(
            show = true,
            title = "删除账单",
            summary = "确定要删除这条记录吗？删除后将无法恢复。",
            onDismissRequest = { showDeleteConfirm = false }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showDeleteConfirm = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "删除",
                    onClick = {
                        viewModel.deleteTransaction(existingTx)
                        showDeleteConfirm = false
                        Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
                        onFinish()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Revoke Confirmation Dialog
    if (showRevokeConfirm && existingTx != null) {
        WindowDialog(
            show = true,
            title = "撤回账单",
            summary = "确定要撤回这条记录并还原关联资产余额吗？",
            onDismissRequest = { showRevokeConfirm = false }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showRevokeConfirm = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "撤回",
                    onClick = {
                        viewModel.revokeTransaction(existingTx, existingTx.assetId)
                        showRevokeConfirm = false
                        Toast.makeText(context, "已撤回并还原资产", Toast.LENGTH_SHORT).show()
                        onFinish()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
