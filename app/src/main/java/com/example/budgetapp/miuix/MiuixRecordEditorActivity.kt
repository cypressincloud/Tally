package com.example.budgetapp.miuix

import android.app.Activity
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
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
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
import com.example.budgetapp.util.AmountExpressionHelper
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.HapticUtils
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
        val sourceBounds = CardSourceBounds.readFromIntent(intent)
        CardSourceBounds.disableActivityTransition(this, isOpen = true)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    finish()
                    CardSourceBounds.disableActivityTransition(this@MiuixRecordEditorActivity, isOpen = false)
                }
            ) { controller ->
                MiuixRecordEditorScreen(
                    editTxId = editTxId,
                    initialDate = initialDate,
                    viewModel = viewModel,
                    onFinish = { controller.dismiss() }
                )
            }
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
        fun startForNewFromBounds(context: Context, date: LocalDate, bounds: CardSourceBounds?) {
            val intent = Intent(context, MiuixRecordEditorActivity::class.java).apply {
                putExtra(EXTRA_TX_ID, -1)
                putExtra(EXTRA_EPOCH_DAY, date.toEpochDay())
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            if (bounds != null && context is Activity) {
                CardSourceBounds.disableActivityTransition(context, isOpen = true)
            }
        }

        @JvmStatic
        fun startForEdit(context: Context, transactionId: Int) {
            val intent = Intent(context, MiuixRecordEditorActivity::class.java).apply {
                putExtra(EXTRA_TX_ID, transactionId)
            }
            context.startActivity(intent)
        }

        @JvmStatic
        @JvmOverloads
        fun startForEditFromView(
            context: Context,
            transactionId: Int,
            anchorView: View?,
            cornerRadiusDp: Float = 16f
        ) {
            startForEditFromBounds(context, transactionId, CardSourceBounds.fromView(anchorView, cornerRadiusDp))
        }

        fun startForEditFromBounds(
            context: Context,
            transactionId: Int,
            bounds: CardSourceBounds?
        ) {
            val intent = Intent(context, MiuixRecordEditorActivity::class.java).apply {
                putExtra(EXTRA_TX_ID, transactionId)
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            if (bounds != null && context is Activity) {
                CardSourceBounds.disableActivityTransition(context, isOpen = true)
            }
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

/**
 * 轻量金额四则表达式清洗（+ / - / × / ÷），委托公共引擎 [AmountExpressionHelper]。
 */
internal fun sanitizeAmountExpression(input: String): String =
    AmountExpressionHelper.sanitize(input)

/**
 * 计算轻量四则金额表达式（如 "10+2×3" -> 16.0），非法、除零或非正数返回 null。
 */
internal fun evaluateAmountExpression(expr: String): Double? =
    AmountExpressionHelper.evaluateOrNull(expr)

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

    val existingTxLive = remember(editTxId) {
        if (editTxId > 0) viewModel.getTransactionByIdLive(editTxId)
        else androidx.lifecycle.MutableLiveData<Transaction?>(null)
    }
    val existingTx = existingTxLive.observeAsState(null).value
    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val allLedgers by viewModel.allLedgers.observeAsState(emptyList())
    val isEditMode = editTxId > 0
    val selectableLedgers = remember(allLedgers, isEditMode) {
        if (isEditMode) {
            allLedgers.filter { it.isNormalMode }
        } else {
            allLedgers.filter { !it.isArchived }
        }
    }
    val isMultiLedgerEnabled = remember(context) {
        com.example.budgetapp.util.LedgerManager.isMultiLedgerEnabled(context)
    }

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
    var typeTabIndex by remember { mutableIntStateOf(0) } // 0=支出, 1=收入, 2=负债, 3=借出, 4=转账
    var amountFieldValue by remember { mutableStateOf(TextFieldValue("")) }
    val amountText = amountFieldValue.text
    var transferFeeText by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(expenseCategories.firstOrNull() ?: "餐饮") }
    var selectedSubCategory by remember { mutableStateOf("") }
    var customCategoryText by remember { mutableStateOf("") }
    var targetObjectText by remember { mutableStateOf("") }
    var remarkText by remember { mutableStateOf("") }
    var photoPath by remember { mutableStateOf("") }
    var excludeFromBudget by remember { mutableStateOf(false) }
    var markPendingReimburse by remember { mutableStateOf(false) }
    var amortizeEnabled by remember { mutableStateOf(false) }
    var amortizeMonthsText by remember { mutableStateOf("12") }
    var syncToBigItem by remember { mutableStateOf(false) }
    var bigItemNameText by remember { mutableStateOf("") }
    var selectedTags by remember { mutableStateOf<List<String>>(emptyList()) }
    var showTagBar by remember { mutableStateOf(false) }
    var showNewTagDialog by remember { mutableStateOf(false) }
    var newTagInput by remember { mutableStateOf("") }
    var recentTags by remember { mutableStateOf(com.example.budgetapp.util.TagManager.getRecentTags(context)) }
    var currencySymbol by remember {
        mutableStateOf(prefs.getString("default_currency_symbol", "¥") ?: "¥")
    }
    var selectedAssetIndex by remember { mutableIntStateOf(0) }
    var selectedTargetAssetIndex by remember { mutableIntStateOf(0) }
    var selectedLedgerId by remember { mutableLongStateOf(com.example.budgetapp.util.LedgerManager.DEFAULT_LEDGER_ID) }
    var ledgerInitialized by remember { mutableStateOf(false) }
    val selectedLedgerEntity = remember(selectableLedgers, selectedLedgerId) {
        selectableLedgers.firstOrNull { it.id == selectedLedgerId }
    }
    val isAaLedgerSelected = !isEditMode && isMultiLedgerEnabled && (selectedLedgerEntity?.isAaMode == true)
    LaunchedEffect(isAaLedgerSelected) {
        if (isAaLedgerSelected && typeTabIndex != 0) {
            typeTabIndex = 0
            if (!expenseCategories.contains(selectedCategory)) {
                selectedCategory = expenseCategories.firstOrNull() ?: "餐饮"
                selectedSubCategory = ""
            }
        }
    }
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
    var showReimburseDialog by remember { mutableStateOf(false) }
    var showRevokeReimburseDialog by remember { mutableStateOf(false) }
    var showCurrencyDialog by remember { mutableStateOf(false) }
    var showPhotoActionDialog by remember { mutableStateOf(false) }
    var showFullPhotoPreview by remember { mutableStateOf(false) }

    // Pre-fill default ledger for new transaction
    LaunchedEffect(allLedgers, isEditMode) {
        if (!isEditMode && !ledgerInitialized && allLedgers.isNotEmpty()) {
            selectedLedgerId = com.example.budgetapp.util.LedgerManager.resolveInAppDefaultTargetLedgerId(
                context, allLedgers
            )
            ledgerInitialized = true
        }
    }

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
            2 -> 4
            3 -> 2
            4 -> 3
            else -> 0
        }
        val initAmtStr = String.format(Locale.US, "%.2f", tx.amount)
        amountFieldValue = TextFieldValue(initAmtStr, TextRange(initAmtStr.length))
        transferFeeText = if (tx.type == 2 && tx.transferFee > 0.004) {
            String.format(Locale.US, "%.2f", tx.transferFee)
        } else ""
        if (tx.type == 2 && tx.targetAssetId > 0) {
            val tIdx = selectableAssets.indexOfFirst { it.id == tx.targetAssetId }
            if (tIdx >= 0) selectedTargetAssetIndex = tIdx
        }
        timestampMillis = tx.date
        remarkText = ThemeConfig.extractEditableRemark(tx.note, tx.remark)
        photoPath = tx.photoPath ?: ""
        targetObjectText = tx.targetObject ?: ""
        excludeFromBudget = tx.excludeFromBudget
        markPendingReimburse = tx.type == 0 && tx.reimburseStatus == Transaction.REIMBURSE_PENDING
        amortizeEnabled = tx.type == 0 && tx.amortizeMonths >= 2
        if (tx.amortizeMonths >= 2) {
            amortizeMonthsText = tx.amortizeMonths.toString()
        }
        selectedTags = com.example.budgetapp.util.TagManager.parseTags(tx.tags)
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
        if (tx.ledgerId > 0L) {
            selectedLedgerId = tx.ledgerId
            ledgerInitialized = true
        }
    }

    val currentCategories = if (typeTabIndex == 1) incomeCategories else expenseCategories
    val formattedDateTime = remember(timestampMillis) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(timestampMillis))
    }

    var isSaving by remember { mutableStateOf(false) }
    var duplicateCandidateTx by remember { mutableStateOf<Transaction?>(null) }
    var pendingSaveCommit by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun performSave() {
        if (isSaving) return
        val amount = evaluateAmountExpression(amountText)
        if (amount == null || amount <= 0.0) {
            Toast.makeText(context, "请输入有效金额", Toast.LENGTH_SHORT).show()
            return
        }
        val txType = when (typeTabIndex) {
            1 -> 1
            2 -> 3
            3 -> 4
            4 -> 2
            else -> 0
        }
        val finalCategory = when (txType) {
            2 -> "资产互转"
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
        val targetAssetId = if (txType == 2 && isAssetEnabled && selectedTargetAssetIndex in selectableAssets.indices) {
            selectableAssets[selectedTargetAssetIndex].id
        } else 0
        if (txType == 2 && assetId > 0 && targetAssetId == assetId) {
            Toast.makeText(context, "转出账户与转入账户不能相同", Toast.LENGTH_SHORT).show()
            return
        }
        val transferFee = if (txType == 2) {
            (transferFeeText.trim().toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
        } else 0.0

        // AA 账本快捷入账分流：默认自己买单 + 全员均摊，不写入个人 transactions 与资产余额
        val liveTargetLedger = selectableLedgers.firstOrNull { it.id == selectedLedgerId }
        if (!isEditMode && isMultiLedgerEnabled && liveTargetLedger != null && liveTargetLedger.isAaMode) {
            if (txType != 0) {
                Toast.makeText(context, "AA 账本仅支持记录支出", Toast.LENGTH_SHORT).show()
                return
            }
            val appCtx = context.applicationContext
            val aaLedgerId = liveTargetLedger.id
            val aaSub = selectedSubCategory
            val aaRemark = remarkText.trim()
            com.example.budgetapp.util.HapticUtils.confirm(hostView)
            com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute {
                val res = try {
                    com.example.budgetapp.aa.AaQuickRecordHelper.insertQuickAaExpenseSync(
                        appCtx,
                        aaLedgerId,
                        amount,
                        finalCategory,
                        aaSub,
                        aaRemark.ifEmpty { finalCategory },
                        aaRemark,
                        timestampMillis
                    )
                } catch (e: Throwable) {
                    android.util.Log.e("MiuixRecordEditor", "insertQuickAaExpenseSync failed", e)
                    null
                }
                Handler(Looper.getMainLooper()).post {
                    if (res != null) {
                        val tip = String.format(
                            Locale.CHINA,
                            "[AA·%s] 已记入 %.2f（%s买单·%d人均摊）",
                            res.ledgerName, amount, res.payerName, res.memberCount
                        )
                        Toast.makeText(appCtx, tip, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(appCtx, "记入 AA 账本失败，请稍后重试", Toast.LENGTH_SHORT).show()
                    }
                    onFinish()
                }
            }
            return
        }

        val noteText = if (txType == 2) {
            val fromName = selectableAssets.firstOrNull { it.id == assetId }?.takeIf { it.id > 0 }?.name
            val toName = selectableAssets.firstOrNull { it.id == targetAssetId }?.takeIf { it.id > 0 }?.name
            val route = when {
                fromName != null && toName != null -> "$fromName -> $toName"
                fromName != null -> "$fromName 转出"
                toName != null -> "转入 $toName"
                else -> "资产互转"
            }
            val feePart = if (transferFee > 0.004) String.format(Locale.CHINA, " (手续费 %.2f)", transferFee) else ""
            val userRemark = remarkText.trim()
            if (userRemark.isNotEmpty()) "$route$feePart | 备注: $userRemark" else "$route$feePart"
        } else {
            SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(timestampMillis))
        }
        val newTx = Transaction(
            timestampMillis,
            txType,
            finalCategory,
            amount,
            noteText,
            remarkText.trim()
        ).apply {
            this.assetId = assetId
            this.targetAssetId = targetAssetId
            this.transferFee = transferFee
            this.currencySymbol = currencySymbol
            this.subCategory = if (txType == 0 || txType == 1) selectedSubCategory else ""
            this.targetObject = finalTarget
            this.excludeFromBudget = if (txType == 0) excludeFromBudget else false
            if (txType == 0) {
                val prevReimbursed = existingTx?.reimbursedAmount ?: 0.0
                val clampedReimbursed = prevReimbursed.coerceIn(0.0, amount)
                this.reimbursedAmount = clampedReimbursed
                this.reimburseTime = existingTx?.reimburseTime ?: 0L
                this.reimburseAssetId = existingTx?.reimburseAssetId ?: 0
                this.reimburseStatus = when {
                    amount - clampedReimbursed <= 0.005 && clampedReimbursed > 0.004 -> Transaction.REIMBURSE_DONE
                    markPendingReimburse -> Transaction.REIMBURSE_PENDING
                    clampedReimbursed > 0.004 -> Transaction.REIMBURSE_DONE
                    else -> Transaction.REIMBURSE_NONE
                }
            } else {
                this.reimburseStatus = Transaction.REIMBURSE_NONE
                this.reimbursedAmount = 0.0
                this.reimburseTime = 0L
                this.reimburseAssetId = 0
            }
            this.amortizeMonths = if (txType == 0 && amortizeEnabled) {
                (amortizeMonthsText.trim().toIntOrNull() ?: 12).coerceIn(2, 120)
            } else {
                0
            }
            val mergedTags = com.example.budgetapp.util.TagManager.mergeTagsWithRemark(selectedTags, remarkText)
            this.tags = com.example.budgetapp.util.TagManager.encodeTags(mergedTags)
            com.example.budgetapp.util.TagManager.recordUsedTags(context, mergedTags)
            this.photoPath = photoPath
            this.ledgerId = if (isMultiLedgerEnabled && selectedLedgerId > 0L) {
                selectedLedgerId
            } else if (existingTx != null && existingTx.ledgerId > 0L) {
                existingTx.ledgerId
            } else {
                com.example.budgetapp.util.LedgerManager.resolveInAppDefaultTargetLedgerId(context, allLedgers)
            }
            if (existingTx != null) {
                this.id = existingTx.id
                this.isSettled = existingTx.isSettled
                this.recurringRuleId = existingTx.recurringRuleId
                this.scheduledExecuteTime = existingTx.scheduledExecuteTime
            }
        }

        val commitSave: () -> Unit = {
            com.example.budgetapp.util.HapticUtils.tap(hostView)
            if (existingTx != null) {
                viewModel.updateTransactionWithAssetSync(existingTx, newTx)
                Toast.makeText(context, "已更新账单", Toast.LENGTH_SHORT).show()
            } else {
                val optionalBigItem = if (txType == 0 && !isAaLedgerSelected && syncToBigItem) {
                    val itemName = bigItemNameText.trim()
                        .ifEmpty { remarkText.trim() }
                        .ifEmpty { selectedSubCategory.ifBlank { finalCategory } }
                    com.example.budgetapp.database.BigItem(
                        itemName,
                        finalCategory,
                        amount,
                        timestampMillis,
                        if (amortizeEnabled) newTx.amortizeMonths else 0
                    ).apply {
                        this.subCategory = selectedSubCategory
                        this.note = remarkText.trim()
                    }
                } else null
                if (optionalBigItem != null) {
                    viewModel.addTransactionWithAssetSyncAndBigItem(newTx, optionalBigItem)
                } else {
                    viewModel.addTransactionWithAssetSync(newTx)
                }
                com.example.budgetapp.util.BookkeepingToastHelper.show(
                    context, "手动记账", newTx.type, newTx.amount, newTx.category, newTx.subCategory, newTx.remark
                )
            }
            onFinish()
        }

        if (existingTx == null && (txType == 0 || txType == 1) && !isAaLedgerSelected) {
            isSaving = true
            com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute {
                val dup = com.example.budgetapp.util.TransactionDedupEngine.findRecentManualDuplicateSync(
                    context, txType, amount, timestampMillis
                )
                Handler(Looper.getMainLooper()).post {
                    if (dup != null) {
                        isSaving = false
                        duplicateCandidateTx = dup
                        pendingSaveCommit = commitSave
                    } else {
                        commitSave()
                    }
                }
            }
        } else {
            isSaving = true
            commitSave()
        }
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
                    tabs = listOf("支出", "收入", "负债", "借出", "转账"),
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
                        val hasCalcOp = AmountExpressionHelper.hasOperator(amountText)
                        val isDivByZero = remember(amountText) {
                            hasCalcOp && AmountExpressionHelper.hasDivisionByZero(amountText)
                        }
                        val calcPreview = remember(amountText) {
                            if (hasCalcOp) AmountExpressionHelper.evaluateOrNull(amountText) else null
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 10.dp),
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
                                value = amountFieldValue,
                                onValueChange = { incoming ->
                                    val sanitized = AmountExpressionHelper.sanitize(incoming.text)
                                    val cursor = if (sanitized == incoming.text) {
                                        incoming.selection
                                    } else {
                                        val delta = sanitized.length - incoming.text.length
                                        val nextPos = (incoming.selection.end + delta).coerceIn(0, sanitized.length)
                                        TextRange(nextPos)
                                    }
                                    amountFieldValue = TextFieldValue(text = sanitized, selection = cursor)
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                textStyle = TextStyle(
                                    fontSize = if (hasCalcOp) 24.sp else 32.sp,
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

                        // 四则运算快捷条（+ − × ÷）+ 实时结果预览与「得出结果」
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 18.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val opBg = MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.10f else 0.06f)
                                val ops = listOf("+" to '+', "−" to '-', "×" to '×', "÷" to '÷')
                                ops.forEach { (label, opChar) ->
                                    Box(
                                        modifier = Modifier
                                            .size(width = 34.dp, height = 28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(opBg)
                                            .clickable {
                                                HapticUtils.tick(hostView, HapticUtils.Scope.CALCULATOR)
                                                val next = AmountExpressionHelper.appendOperator(amountText, opChar)
                                                amountFieldValue = TextFieldValue(
                                                    text = next,
                                                    selection = TextRange(next.length)
                                                )
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MiuixTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }

                            if (hasCalcOp) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = when {
                                            isDivByZero -> "除数不能为 0"
                                            calcPreview != null && calcPreview > 0.0 -> {
                                                val sym = if (isCurrencyEnabled) currencySymbol else "¥"
                                                String.format(Locale.US, "= %s%.2f", sym, calcPreview)
                                            }
                                            else -> "结果需大于 0"
                                        },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (!isDivByZero && calcPreview != null && calcPreview > 0.0) {
                                            MiuixTheme.colorScheme.primary
                                        } else {
                                            MiuixTheme.colorScheme.error
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!isDivByZero && calcPreview != null && calcPreview > 0.0) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                                .clickable {
                                                    HapticUtils.tick(hostView, HapticUtils.Scope.CALCULATOR)
                                                    val formatted = AmountExpressionHelper.formatResult(calcPreview)
                                                    amountFieldValue = TextFieldValue(
                                                        text = formatted,
                                                        selection = TextRange(formatted.length)
                                                    )
                                                }
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = "得出结果",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MiuixTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 跨币种自动换算实时预览
                        val crossCurrencyHint = remember(
                            isCurrencyEnabled,
                            isAssetEnabled,
                            currencySymbol,
                            selectedAssetIndex,
                            selectedTargetAssetIndex,
                            selectableAssets,
                            typeTabIndex,
                            amountText,
                            calcPreview
                        ) {
                            if (!isCurrencyEnabled || !isAssetEnabled) return@remember null
                            val evalAmt = (if (hasCalcOp) calcPreview else amountText.trim().toDoubleOrNull()) ?: 0.0
                            val txSym = currencySymbol.ifEmpty { "¥" }
                            val txCode = com.example.budgetapp.util.ExchangeRateManager.symbolToCurrencyCode(txSym)
                            val fromAsset = selectableAssets.getOrNull(selectedAssetIndex)?.takeIf { it.id > 0 }
                            val toAsset = if (typeTabIndex == 4) {
                                selectableAssets.getOrNull(selectedTargetAssetIndex)?.takeIf { it.id > 0 }
                            } else null

                            val parts = mutableListOf<String>()
                            if (fromAsset != null) {
                                val accSym = fromAsset.currencySymbol?.takeIf { it.isNotEmpty() } ?: "¥"
                                if (!com.example.budgetapp.util.ExchangeRateManager.isSameCurrency(txSym, accSym)) {
                                    val accCode = com.example.budgetapp.util.ExchangeRateManager.symbolToCurrencyCode(accSym)
                                    val rate = com.example.budgetapp.util.ExchangeRateManager.getEffectiveRateSync(context, txCode, accCode)
                                    val action = when (typeTabIndex) {
                                        1 -> "入账"
                                        4 -> "转出扣款"
                                        else -> "扣款"
                                    }
                                    val convertedText = if (evalAmt > 0.004) {
                                        String.format(Locale.CHINA, " %s%.2f", accSym, evalAmt * rate)
                                    } else ""
                                    parts.add(
                                        String.format(
                                            Locale.CHINA,
                                            "「%s」将按 1 %s ≈ %s %s %s%s",
                                            fromAsset.name,
                                            txCode,
                                            com.example.budgetapp.util.ExchangeRateManager.formatRate(rate),
                                            accCode,
                                            action,
                                            convertedText
                                        )
                                    )
                                }
                            }
                            if (toAsset != null) {
                                val toSym = toAsset.currencySymbol?.takeIf { it.isNotEmpty() } ?: "¥"
                                if (!com.example.budgetapp.util.ExchangeRateManager.isSameCurrency(txSym, toSym)) {
                                    val toCode = com.example.budgetapp.util.ExchangeRateManager.symbolToCurrencyCode(toSym)
                                    val rate = com.example.budgetapp.util.ExchangeRateManager.getEffectiveRateSync(context, txCode, toCode)
                                    val convertedText = if (evalAmt > 0.004) {
                                        String.format(Locale.CHINA, " %s%.2f", toSym, evalAmt * rate)
                                    } else ""
                                    parts.add(
                                        String.format(
                                            Locale.CHINA,
                                            "「%s」将按 1 %s ≈ %s %s 到账%s",
                                            toAsset.name,
                                            txCode,
                                            com.example.budgetapp.util.ExchangeRateManager.formatRate(rate),
                                            toCode,
                                            convertedText
                                        )
                                    )
                                }
                            }
                            parts.takeIf { it.isNotEmpty() }?.joinToString("\n")
                        }
                        if (crossCurrencyHint != null) {
                            Text(
                                text = crossCurrencyHint,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, bottom = 10.dp)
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
                                                text = "添加备注（可选，支持 #标签）",
                                                fontSize = 14.5.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.55f)
                                            )
                                        }
                                        innerTextField()
                                    }
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val tagBtnActive = showTagBar || selectedTags.isNotEmpty()
                            Text(
                                text = if (selectedTags.isEmpty()) "#" else "# ${selectedTags.size}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (tagBtnActive) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (tagBtnActive) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        else MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f)
                                    )
                                    .clickable {
                                        com.example.budgetapp.util.HapticUtils.tap(hostView, com.example.budgetapp.util.HapticUtils.Scope.TAB_FILTER)
                                        showTagBar = !showTagBar
                                    }
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }

                        if (showTagBar || selectedTags.isNotEmpty()) {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, bottom = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                selectedTags.forEach { tag ->
                                    Text(
                                        text = "#$tag ×",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f))
                                            .clickable {
                                                com.example.budgetapp.util.HapticUtils.tap(hostView, com.example.budgetapp.util.HapticUtils.Scope.TAB_FILTER)
                                                selectedTags = selectedTags - tag
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                if (showTagBar) {
                                    recentTags.filter { !selectedTags.contains(it) }.take(8).forEach { tag ->
                                        Text(
                                            text = "#$tag",
                                            fontSize = 11.5.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f))
                                                .clickable {
                                                    if (selectedTags.size >= 5) {
                                                        Toast.makeText(context, "单笔最多添加 5 个标签", Toast.LENGTH_SHORT).show()
                                                    } else {
                                                        com.example.budgetapp.util.HapticUtils.tap(hostView, com.example.budgetapp.util.HapticUtils.Scope.TAB_FILTER)
                                                        selectedTags = selectedTags + tag
                                                    }
                                                }
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    Text(
                                        text = "+ 新建标签",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.09f))
                                            .clickable {
                                                newTagInput = ""
                                                showNewTagDialog = true
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Category Grid (Expense / Income) OR Counterparty (Liability / Lend)
            if (typeTabIndex == 0 || typeTabIndex == 1) {
                item {
                    val chipUnselectedBg = MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f)
                    val dividerColor = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f)
                    val inlineSubCategories = remember(isSubCategoryEnabled, selectedCategory) {
                        if (isSubCategoryEnabled && selectedCategory.isNotEmpty() && selectedCategory != "自定义") {
                            CategoryManager.getSubCategories(context, selectedCategory)
                        } else {
                            emptyList()
                        }
                    }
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
                                                com.example.budgetapp.util.HapticUtils.tap(hostView)
                                                selectedSubCategory = ""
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
                                                    if (!isSelected) {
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

                            // 内联完整展示当前选中一级分类的全部二级分类（多行自然换行，无需弹窗或横滑）
                            AnimatedVisibility(visible = inlineSubCategories.isNotEmpty()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(top = 2.dp),
                                        thickness = 0.5.dp,
                                        color = dividerColor
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "$selectedCategory · 二级分类",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                        if (selectedSubCategory.isNotEmpty()) {
                                            Text(
                                                text = "取消二级",
                                                fontSize = 12.sp,
                                                color = MiuixTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable {
                                                        com.example.budgetapp.util.HapticUtils.tap(hostView)
                                                        selectedSubCategory = ""
                                                    }
                                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        inlineSubCategories.forEach { sub ->
                                            val isSubSelected = sub == selectedSubCategory
                                            val subShape = RoundedCornerShape(999.dp)
                                            Box(
                                                modifier = Modifier
                                                    .clip(subShape)
                                                    .background(
                                                        if (isSubSelected) {
                                                            MiuixTheme.colorScheme.primary.copy(alpha = if (isDark) 0.24f else 0.14f)
                                                        } else {
                                                            chipUnselectedBg
                                                        }
                                                    )
                                                    .then(
                                                        if (isSubSelected) {
                                                            Modifier.border(
                                                                width = 1.dp,
                                                                color = MiuixTheme.colorScheme.primary.copy(alpha = 0.72f),
                                                                shape = subShape
                                                            )
                                                        } else {
                                                            Modifier
                                                        }
                                                    )
                                                    .clickable {
                                                        com.example.budgetapp.util.HapticUtils.tap(
                                                            hostView,
                                                            com.example.budgetapp.util.HapticUtils.Scope.TAB_FILTER
                                                        )
                                                        selectedSubCategory = if (isSubSelected) "" else sub
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = sub,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = if (isSubSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (isSubSelected) {
                                                        MiuixTheme.colorScheme.primary
                                                    } else {
                                                        MiuixTheme.colorScheme.onSurface
                                                    },
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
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
            } else if (typeTabIndex == 4) {
                item {
                    val dividerColor = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f)
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (isAssetEnabled && selectableAssets.isNotEmpty()) {
                                SuperDropdown(
                                    title = "转出账户",
                                    items = selectableAssets.map { it.name },
                                    selectedIndex = selectedAssetIndex.coerceIn(0, selectableAssets.lastIndex),
                                    onSelectedIndexChange = { selectedAssetIndex = it }
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    thickness = 0.5.dp,
                                    color = dividerColor
                                )
                                SuperDropdown(
                                    title = "转入账户",
                                    items = selectableAssets.map { it.name },
                                    selectedIndex = selectedTargetAssetIndex.coerceIn(0, selectableAssets.lastIndex),
                                    onSelectedIndexChange = { selectedTargetAssetIndex = it }
                                )
                                if (selectedAssetIndex > 0 || selectedTargetAssetIndex > 0) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        Text(
                                            text = "⇄ 互换转出 / 转入",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    com.example.budgetapp.util.HapticUtils.tap(hostView)
                                                    val tmp = selectedAssetIndex
                                                    selectedAssetIndex = selectedTargetAssetIndex
                                                    selectedTargetAssetIndex = tmp
                                                }
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    thickness = 0.5.dp,
                                    color = dividerColor
                                )
                            }
                            Box(modifier = Modifier.padding(14.dp)) {
                                MiuixGlassTextField(
                                    value = transferFeeText,
                                    onValueChange = { transferFeeText = sanitizeDecimalAmount(it) },
                                    label = "手续费（可选，如提现费，从转出账户额外扣除）",
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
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
                    if (isMultiLedgerEnabled && selectableLedgers.isNotEmpty()) {
                        val selectedLedgerIdx = selectableLedgers.indexOfFirst { it.id == selectedLedgerId }.coerceAtLeast(0)
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = dividerColor
                        )
                        SuperDropdown(
                            title = "所属账本",
                            items = selectableLedgers.map { ledger ->
                                if (ledger.isAaMode) "${ledger.name} (AA)" else ledger.name
                            },
                            selectedIndex = selectedLedgerIdx,
                            onSelectedIndexChange = { idx ->
                                if (idx in selectableLedgers.indices) {
                                    selectedLedgerId = selectableLedgers[idx].id
                                    ledgerInitialized = true
                                }
                            }
                        )
                        if (isAaLedgerSelected) {
                            Text(
                                text = "AA 账本快捷记账：默认自己买单 · 全员均摊，仅记录支出且不直接变动个人资产余额",
                                fontSize = 12.sp,
                                color = Color(0xFFE66A2C),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                    }
                    if (typeTabIndex != 4 && !isAaLedgerSelected && isAssetEnabled && selectableAssets.isNotEmpty()) {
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
                    if (!isAaLedgerSelected && (isPhotoBackupEnabled || photoPath.isNotEmpty())) {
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
                    if (typeTabIndex == 0 && !isAaLedgerSelected) {
                        val isFullyReimbursed = existingTx != null && existingTx.hasReimbursement() && existingTx.remainingReimbursableAmount <= 0.004
                        if (!isFullyReimbursed) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                thickness = 0.5.dp,
                                color = dividerColor
                            )
                            SuperSwitch(
                                title = "标记为待报销",
                                summary = "开启后可在待报销清单中集中跟进与一键核销",
                                checked = markPendingReimburse,
                                onCheckedChange = { markPendingReimburse = it }
                            )
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = dividerColor
                        )
                        SuperSwitch(
                            title = "按月摊销",
                            summary = if (amortizeEnabled) {
                                val m = (amortizeMonthsText.trim().toIntOrNull() ?: 12).coerceIn(2, 120)
                                val parsedAmt = evaluateAmountExpression(amountText) ?: 0.0
                                if (parsedAmt > 0.0) {
                                    val sym = if (isCurrencyEnabled) currencySymbol else ""
                                    String.format(Locale.CHINA, "连续 %d 个月均摊，每月约 %s%.2f", m, sym, parsedAmt / m)
                                } else {
                                    "连续 $m 个月均摊，统计页切换「摊销视角」生效"
                                }
                            } else {
                                "大额消费均摊到后续各月，统计页切换「摊销视角」生效"
                            },
                            checked = amortizeEnabled,
                            onCheckedChange = { amortizeEnabled = it }
                        )
                        if (amortizeEnabled) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TextField(
                                    value = amortizeMonthsText,
                                    onValueChange = { raw -> amortizeMonthsText = raw.filter { it.isDigit() } },
                                    label = "摊销期数（月，2~120）",
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf("3" to "3个月", "6" to "6个月", "12" to "12个月", "24" to "24个月").forEach { (mVal, mLabel) ->
                                        val selected = amortizeMonthsText == mVal
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                    else MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                                                )
                                                .clickable { amortizeMonthsText = mVal }
                                                .padding(vertical = 7.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = mLabel,
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (!isEditMode) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                thickness = 0.5.dp,
                                color = dividerColor
                            )
                            SuperSwitch(
                                title = "同步加入「我的大件」",
                                summary = "自动创建大件卡片，实时追踪日均持有成本",
                                checked = syncToBigItem,
                                onCheckedChange = { syncToBigItem = it }
                            )
                            if (syncToBigItem) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                                ) {
                                    TextField(
                                        value = bigItemNameText,
                                        onValueChange = { bigItemNameText = it },
                                        label = "大件名称（留空默认取备注或分类）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                        if (isEditMode && existingTx != null && existingTx.type == 0) {
                            val sym = if (isCurrencyEnabled) currencySymbol else ""
                            if (existingTx.remainingReimbursableAmount > 0.004) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    thickness = 0.5.dp,
                                    color = dividerColor
                                )
                                SuperArrow(
                                    title = "报销 / 退款抵扣",
                                    summary = if (existingTx.hasReimbursement()) {
                                        String.format(
                                            Locale.CHINA,
                                            "已抵扣 %s%.2f · 剩余可抵 %s%.2f",
                                            sym, existingTx.reimbursedAmount, sym, existingTx.remainingReimbursableAmount
                                        )
                                    } else {
                                        "发起全额或部分抵扣，并同步入账到资产"
                                    },
                                    onClick = { showReimburseDialog = true }
                                )
                            }
                            if (existingTx.hasReimbursement()) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    thickness = 0.5.dp,
                                    color = dividerColor
                                )
                                SuperArrow(
                                    title = "撤销报销 / 退款抵扣",
                                    summary = String.format(
                                        Locale.CHINA,
                                        "清零已抵扣 %s%.2f 并回滚入账资产余额",
                                        sym, existingTx.reimbursedAmount
                                    ),
                                    onClick = { showRevokeReimburseDialog = true }
                                )
                            }
                        }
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

        // 新建场景标签弹窗
        WindowDialog(
            show = showNewTagDialog,
            title = "新建场景标签",
            onDismissRequest = { showNewTagDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = newTagInput,
                    onValueChange = { newTagInput = it.replace("\n", "") },
                    label = "输入标签名称（无需输入 #）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { showNewTagDialog = false },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "添加",
                        onClick = {
                            val norm = com.example.budgetapp.util.TagManager.normalizeTag(newTagInput)
                            if (norm.isEmpty()) {
                                Toast.makeText(context, "请输入标签名称", Toast.LENGTH_SHORT).show()
                                return@TextButton
                            }
                            if (selectedTags.size >= 5 && !selectedTags.contains(norm)) {
                                Toast.makeText(context, "单笔最多添加 5 个标签", Toast.LENGTH_SHORT).show()
                                return@TextButton
                            }
                            if (!selectedTags.contains(norm)) {
                                selectedTags = selectedTags + norm
                            }
                            com.example.budgetapp.util.TagManager.recordUsedTags(context, listOf(norm))
                            recentTags = com.example.budgetapp.util.TagManager.getRecentTags(context)
                            showNewTagDialog = false
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 报销 / 退款抵扣弹窗
        MiuixReimburseActionDialog(
            tx = if (showReimburseDialog) existingTx else null,
            assets = allAssets,
            showCurrency = isCurrencyEnabled,
            defaultSymbol = currencySymbol,
            onDismiss = { showReimburseDialog = false },
            onConfirm = { txId, deltaAmount, targetAssetId, reimburseTime ->
                viewModel.applyReimbursement(txId, deltaAmount, targetAssetId, reimburseTime) { ok ->
                    if (ok) {
                        Toast.makeText(
                            context,
                            "已抵扣 ${String.format(Locale.CHINA, "%.2f", deltaAmount)}",
                            Toast.LENGTH_SHORT
                        ).show()
                        onFinish()
                    } else {
                        Toast.makeText(context, "抵扣失败，请检查金额", Toast.LENGTH_SHORT).show()
                    }
                }
                showReimburseDialog = false
            }
        )

        // 撤销报销 / 退款抵扣确认弹窗
        MiuixRevokeReimburseDialog(
            tx = if (showRevokeReimburseDialog) existingTx else null,
            showCurrency = isCurrencyEnabled,
            defaultSymbol = currencySymbol,
            onDismiss = { showRevokeReimburseDialog = false },
            onConfirm = { txId, revertToPending ->
                viewModel.revokeReimbursement(txId, revertToPending) { ok ->
                    if (ok) {
                        Toast.makeText(context, "已撤销抵扣并回滚资产余额", Toast.LENGTH_SHORT).show()
                        onFinish()
                    }
                }
                showRevokeReimburseDialog = false
            }
        )

        // Sub-category picker dialog (原生 Miuix WindowDialog + 子项毛玻璃)
        var lastParentForSub by remember { mutableStateOf<String?>(null) }
        if (subCatPickerParent != null) lastParentForSub = subCatPickerParent
        val displayParentForSub = subCatPickerParent ?: lastParentForSub ?: ""
        val subs = remember(displayParentForSub) {
            if (displayParentForSub.isNotEmpty()) CategoryManager.getSubCategories(context, displayParentForSub)
            else emptyList()
        }
        WindowDialog(
            show = subCatPickerParent != null,
            title = "$displayParentForSub · 二级分类",
            summary = "选择细分分类（可跳过）",
            onDismissRequest = { subCatPickerParent = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    subs.forEach { sub ->
                        val isSelected = sub == selectedSubCategory
                        val pillTextColor = if (isSelected) {
                            MiuixTheme.colorScheme.onPrimary
                        } else {
                            MiuixTheme.colorScheme.onSurface
                        }
                        Box(
                            modifier = Modifier
                                .miuixDialogItemGlass(
                                    cornerRadius = 999.dp,
                                    fallbackBg = if (isSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh,
                                    highlighted = isSelected
                                )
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

        // Currency Picker Dialog (原生 Miuix WindowDialog，与货币单位设置页 AllCurrencies 保持完全一致)
        if (showCurrencyDialog) {
            var currencyQuery by remember { mutableStateOf("") }
            val filteredCurrencies = remember(currencyQuery) {
                val q = currencyQuery.trim().lowercase()
                if (q.isEmpty()) AllCurrencies else AllCurrencies.filter {
                    it.code.lowercase().contains(q) ||
                        it.name.lowercase().contains(q) ||
                        it.symbol.lowercase().contains(q)
                }
            }
            WindowDialog(
                show = showCurrencyDialog,
                title = "选择货币单位",
                onDismissRequest = { showCurrencyDialog = false }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextField(
                        value = currencyQuery,
                        onValueChange = { currencyQuery = it },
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
                            filteredCurrencies.forEach { item ->
                                val selected = item.symbol == currencySymbol
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) MiuixTheme.colorScheme.primary
                                            else MiuixTheme.colorScheme.secondaryContainer
                                        )
                                        .clickable {
                                            currencySymbol = item.symbol
                                            showCurrencyDialog = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "${item.symbol} ${item.name}",
                                        fontSize = 13.sp,
                                        color = if (selected) {
                                            MiuixTheme.colorScheme.onPrimary
                                        } else {
                                            MiuixTheme.colorScheme.onSecondaryContainer
                                        }
                                    )
                                }
                            }
                        }
                    }
                    TextButton(
                        text = "关闭",
                        onClick = { showCurrencyDialog = false },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Delete Confirmation Dialog (原生 Miuix WindowDialog)
        WindowDialog(
            show = showDeleteConfirm && existingTx != null,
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
                    colors = ButtonDefaults.textButtonColors(
                        color = MiuixTheme.colorScheme.errorContainer,
                        textColor = MiuixTheme.colorScheme.onErrorContainer
                    ),
                    onClick = {
                        val tx = existingTx ?: return@TextButton
                        viewModel.deleteTransaction(tx)
                        showDeleteConfirm = false
                        Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
                        onFinish()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Revoke Confirmation Dialog (原生 Miuix WindowDialog)
        WindowDialog(
            show = showRevokeConfirm && existingTx != null,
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
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val tx = existingTx ?: return@TextButton
                        viewModel.revokeTransaction(tx, tx.assetId)
                        showRevokeConfirm = false
                        Toast.makeText(context, "已撤回并还原资产", Toast.LENGTH_SHORT).show()
                        onFinish()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Photo Action Dialog (原生 Miuix WindowDialog)
        WindowDialog(
            show = showPhotoActionDialog,
            title = "添加照片备注",
            onDismissRequest = { showPhotoActionDialog = false }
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

        // 防重复记账确认弹窗（发现近期同类型同金额账单时提醒，不误杀连续消费）
        val dupTx = duplicateCandidateTx
        WindowDialog(
            show = dupTx != null,
            title = "发现疑似重复账单",
            summary = if (dupTx != null) {
                val timeStr = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(dupTx.date))
                val catStr = if (!dupTx.subCategory.isNullOrBlank()) "${dupTx.category} · ${dupTx.subCategory}" else (dupTx.category ?: "默认")
                val notePart = listOfNotNull(
                    dupTx.remark?.takeIf { it.isNotBlank() },
                    dupTx.note?.takeIf { it.isNotBlank() }
                ).firstOrNull()?.let { " · $it" } ?: ""
                "系统检测到 $timeStr 已有一笔同金额记录（$catStr$notePart，${String.format(Locale.CHINA, "%.2f", dupTx.amount)}），是否仍要记一笔？"
            } else "",
            onDismissRequest = {
                duplicateCandidateTx = null
                pendingSaveCommit = null
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "放弃本次",
                    onClick = {
                        duplicateCandidateTx = null
                        pendingSaveCommit = null
                        Toast.makeText(context, "防重复保护：已取消本次重复记账", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "仍要记一笔",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val action = pendingSaveCommit
                        duplicateCandidateTx = null
                        pendingSaveCommit = null
                        isSaving = true
                        action?.invoke()
                    },
                    modifier = Modifier.weight(1f)
                )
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
