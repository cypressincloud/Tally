package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.ui.PhotoActionActivity
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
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

@OptIn(ExperimentalLayoutApi::class)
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
    val isPhotoBackupEnabled = remember { prefs.getBoolean("enable_photo_backup", false) }
    val isSubCategoryEnabled = remember { CategoryManager.isSubCategoryEnabled(context) }
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    val isDark = remember(context) { ThemeConfig.isMiuixEffectiveDark(context) }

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
    var photoPath by remember { mutableStateOf("") }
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

    // Sub-category picker & dialog states
    var subCatPickerParent by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showRevokeConfirm by remember { mutableStateOf(false) }
    var showCurrencyDialog by remember { mutableStateOf(false) }
    var showPhotoActionDialog by remember { mutableStateOf(false) }
    var showFullPhotoPreview by remember { mutableStateOf(false) }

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
        remarkText = ThemeConfig.extractEditableRemark(tx.note, tx.remark)
        photoPath = tx.photoPath ?: ""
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
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(timestampMillis))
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
            this.photoPath = photoPath
            if (existingTx != null) {
                this.id = existingTx.id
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
            com.example.budgetapp.util.BookkeepingToastHelper.show(
                context, "手动记账", newTx.type, newTx.amount, newTx.category, newTx.subCategory, newTx.remark
            )
        }
        onFinish()
    }

    fun launchPhotoAction(actionType: Int) {
        val intent = Intent(context, PhotoActionActivity::class.java).apply {
            putExtra(PhotoActionActivity.EXTRA_ACTION_TYPE, actionType)
            putExtra(
                PhotoActionActivity.EXTRA_RECEIVER,
                object : ResultReceiver(Handler(Looper.getMainLooper())) {
                    override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                        if (resultCode == 1 && resultData != null) {
                            val uri = resultData.getString(PhotoActionActivity.KEY_RESULT_URI) ?: ""
                            if (uri.isNotEmpty()) {
                                photoPath = uri
                            }
                        }
                    }
                }
            )
        }
        context.startActivity(intent)
    }

    fun launchPhotoPicker() {
        showPhotoActionDialog = true
    }

    fun removeCurrentPhoto() {
        val path = photoPath
        if (path.isNotEmpty()) {
            try {
                if (path.startsWith("content://")) {
                    val doc = DocumentFile.fromSingleUri(context, Uri.parse(path))
                    if (doc != null && doc.exists()) doc.delete()
                } else {
                    val f = File(path)
                    if (f.exists()) f.delete()
                }
            } catch (_: Exception) {
            }
        }
        photoPath = ""
        Toast.makeText(context, "已移除照片备注", Toast.LENGTH_SHORT).show()
    }

    val photoBitmap by produceState<Bitmap?>(initialValue = null, key1 = photoPath) {
        value = if (photoPath.isBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                loadBitmapFromPathOrUri(context, photoPath)
            }
        }
    }

    MiuixAdaptiveScaffold(
        title = if (isEditMode) "编辑账单" else "记一笔",
        onBack = onFinish
    ) { paddingValues, listState ->
        Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 6.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Type Segmented Selector
            item {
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

            // 2. Hero Card: Amount + Inline Remark
            item {
                val dividerColor = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f)
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Amount hero input
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isCurrencyEnabled) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f))
                                        .clickable { showCurrencyDialog = true }
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = currencySymbol,
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                            }
                            BasicTextField(
                                value = amountText,
                                onValueChange = { amountText = sanitizeDecimalAmount(it) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                textStyle = TextStyle(
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                modifier = Modifier.weight(1f),
                                decorationBox = { innerTextField ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (amountText.isEmpty()) {
                                            Text(
                                                text = "0.00",
                                                fontSize = 32.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.35f)
                                            )
                                        }
                                        innerTextField()
                                    }
                                }
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = dividerColor
                        )

                        // Inline remark input
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "备注",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.width(42.dp)
                            )
                            BasicTextField(
                                value = remarkText,
                                onValueChange = { remarkText = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontSize = 14.5.sp,
                                    color = MiuixTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                modifier = Modifier.weight(1f),
                                decorationBox = { innerTextField ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (remarkText.isEmpty()) {
                                            Text(
                                                text = "添加备注（可选）",
                                                fontSize = 14.5.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.55f)
                                            )
                                        }
                                        innerTextField()
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // 3. Category Grid (Expense / Income) OR Counterparty (Liability / Lend)
            if (typeTabIndex == 0 || typeTabIndex == 1) {
                item {
                    val chipUnselectedBg = MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f)
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "分类",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                if (selectedSubCategory.isNotEmpty()) {
                                    Text(
                                        text = "$selectedCategory · $selectedSubCategory",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                            .clickable {
                                                if (isSubCategoryEnabled && selectedCategory != "自定义") {
                                                    val subs = CategoryManager.getSubCategories(context, selectedCategory)
                                                    if (subs.isNotEmpty()) subCatPickerParent = selectedCategory
                                                }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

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
                                            chipUnselectedBg
                                        }
                                        val fgColor = if (isSelected) {
                                            MiuixTheme.colorScheme.onPrimary
                                        } else {
                                            MiuixTheme.colorScheme.onSurface
                                        }
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(36.dp)
                                                .clip(RoundedCornerShape(11.dp))
                                                .background(bgColor)
                                                .clickable {
                                                    com.example.budgetapp.util.HapticUtils.tap(hostView)
                                                    if (isSelected) {
                                                        if (isSubCategoryEnabled && cat != "自定义") {
                                                            val subs = CategoryManager.getSubCategories(context, cat)
                                                            if (subs.isNotEmpty()) {
                                                                subCatPickerParent = cat
                                                            }
                                                        }
                                                    } else {
                                                        selectedCategory = cat
                                                        selectedSubCategory = ""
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
                                Spacer(modifier = Modifier.height(2.dp))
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
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.padding(14.dp)) {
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

            // 4. Unified Options Card: Date/Time, Asset, Photo Remark, Budget Switch
            item {
                val dividerColor = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f)
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperArrow(
                        title = "日期与时间",
                        endActions = {
                            Text(
                                text = formattedDateTime,
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        },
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
                    if (isAssetEnabled && selectableAssets.isNotEmpty()) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = dividerColor
                        )
                        SuperDropdown(
                            title = "关联资产账户",
                            items = selectableAssets.map { it.name },
                            selectedIndex = selectedAssetIndex.coerceIn(0, selectableAssets.lastIndex),
                            onSelectedIndexChange = { selectedAssetIndex = it }
                        )
                    }
                    if (isPhotoBackupEnabled || photoPath.isNotEmpty()) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = dividerColor
                        )
                        if (photoPath.isEmpty()) {
                            SuperArrow(
                                title = "照片备注",
                                endActions = {
                                    Text(
                                        text = "添加",
                                        fontSize = 14.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                },
                                onClick = { launchPhotoPicker() }
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "照片备注",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MiuixTheme.colorScheme.secondaryContainer)
                                        .clickable { showFullPhotoPreview = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    val bmp = photoBitmap
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "照片备注预览",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = "查看",
                                            fontSize = 11.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                }
                                Text(
                                    text = "更换",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { launchPhotoPicker() }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                                Text(
                                    text = "删除",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.error,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { removeCurrentPhoto() }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    if (isBudgetFeatureEnabled && typeTabIndex == 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = dividerColor
                        )
                        SuperSwitch(
                            title = "不计入本月预算",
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

        // Sub-category picker dialog (in-window glassmorphic)
        val parentForSub = subCatPickerParent
        if (parentForSub != null) {
            BackHandler { subCatPickerParent = null }
            val subs = remember(parentForSub) { CategoryManager.getSubCategories(context, parentForSub) }
            MiuixEditorGlassDialog(
                title = "$parentForSub · 二级分类",
                summary = "选择细分分类（可跳过）",
                isCustomBg = isCustomBg,
                isDark = isDark,
                onDismiss = { subCatPickerParent = null }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        subs.forEach { sub ->
                            val isSelected = sub == selectedSubCategory
                            val pillBg = if (isSelected) {
                                MiuixTheme.colorScheme.primary
                            } else if (isCustomBg) {
                                MiuixTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (isDark) 0.55f else 0.72f)
                            } else {
                                MiuixTheme.colorScheme.surfaceContainerHigh
                            }
                            val pillTextColor = if (isSelected) {
                                MiuixTheme.colorScheme.onPrimary
                            } else {
                                MiuixTheme.colorScheme.onSurface
                            }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(pillBg)
                                    .clickable {
                                        com.example.budgetapp.util.HapticUtils.tap(
                                            hostView,
                                            com.example.budgetapp.util.HapticUtils.Scope.TAB_FILTER
                                        )
                                        selectedSubCategory = sub
                                        subCatPickerParent = null
                                    }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = sub,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = pillTextColor,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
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

        // Currency Picker Dialog (in-window glassmorphic)
        if (showCurrencyDialog) {
            BackHandler { showCurrencyDialog = false }
            val symbols = remember { listOf("¥", "$", "€", "£", "HK$", "NT$", "₩", "₽") }
            MiuixEditorGlassDialog(
                title = "选择货币单位",
                summary = null,
                isCustomBg = isCustomBg,
                isDark = isDark,
                onDismiss = { showCurrencyDialog = false }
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

        // Delete Confirmation Dialog (in-window glassmorphic)
        if (showDeleteConfirm && existingTx != null) {
            BackHandler { showDeleteConfirm = false }
            MiuixEditorGlassDialog(
                title = "删除账单",
                summary = "确定要删除这条记录吗？删除后将无法恢复。",
                isCustomBg = isCustomBg,
                isDark = isDark,
                onDismiss = { showDeleteConfirm = false }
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
                        colors = ButtonDefaults.textButtonColors(
                            color = MiuixTheme.colorScheme.errorContainer,
                            textColor = MiuixTheme.colorScheme.onErrorContainer
                        ),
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

        // Revoke Confirmation Dialog (in-window glassmorphic)
        if (showRevokeConfirm && existingTx != null) {
            BackHandler { showRevokeConfirm = false }
            MiuixEditorGlassDialog(
                title = "撤回账单",
                summary = "确定要撤回这条记录并还原关联资产余额吗？",
                isCustomBg = isCustomBg,
                isDark = isDark,
                onDismiss = { showRevokeConfirm = false }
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
                        colors = ButtonDefaults.textButtonColorsPrimary(),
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

        // Photo Action Dialog (in-window glassmorphic)
        if (showPhotoActionDialog) {
            BackHandler { showPhotoActionDialog = false }
            MiuixEditorGlassDialog(
                title = "添加照片备注",
                summary = null,
                isCustomBg = isCustomBg,
                isDark = isDark,
                onDismiss = { showPhotoActionDialog = false }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = "拍照",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            showPhotoActionDialog = false
                            launchPhotoAction(PhotoActionActivity.ACTION_CAMERA)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        text = "从相册选择",
                        onClick = {
                            showPhotoActionDialog = false
                            launchPhotoAction(PhotoActionActivity.ACTION_GALLERY)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        text = "取消",
                        onClick = { showPhotoActionDialog = false },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Full-screen photo preview overlay
        if (showFullPhotoPreview && photoBitmap != null) {
            BackHandler { showFullPhotoPreview = false }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.88f))
                    .clickable { showFullPhotoPreview = false },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = photoBitmap!!.asImageBitmap(),
                    contentDescription = "照片备注大图",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                )
            }
        }
        }
    }
}

@Composable
private fun MiuixEditorGlassDialog(
    title: String,
    summary: String?,
    isCustomBg: Boolean,
    isDark: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (isDark) 0.48f else 0.30f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        val shape = RoundedCornerShape(28.dp)
        val surfaceMod = if (isCustomBg) {
            Modifier.miuixLiveGlass(
                cornerRadius = 28.dp,
                tintAlpha = if (isDark) 156 else 188,
                blurRadiusDp = 28f
            )
        } else {
            val solidBg = if (isDark) MiuixTheme.colorScheme.surfaceContainer else Color(0xFFF4F4F4)
            Modifier.background(solidBg)
        }
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .clip(shape)
                .then(surfaceMod)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            if (!summary.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = summary,
                    fontSize = 13.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            content()
        }
    }
}

private fun loadBitmapFromPathOrUri(context: Context, pathOrUri: String): Bitmap? {
    return try {
        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
        if (pathOrUri.startsWith("content://") || pathOrUri.startsWith("file://")) {
            context.contentResolver.openInputStream(Uri.parse(pathOrUri))?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        } else {
            BitmapFactory.decodeFile(pathOrUri, opts)
        }
    } catch (_: Exception) {
        null
    }
}
