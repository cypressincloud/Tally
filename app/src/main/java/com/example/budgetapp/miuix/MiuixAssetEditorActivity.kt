package com.example.budgetapp.miuix

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.service.DailyInterestService
import com.example.budgetapp.util.AssetCategoryManager
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.util.CreditCardBillingHelper
import com.example.budgetapp.util.CurrencyUtils
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.ColorPalette
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import kotlin.math.pow

/**
 * Full-screen Miuix page for creating or editing an asset account ("添加资产" / "修改资产").
 */
class MiuixAssetEditorActivity : ComponentActivity() {

    private lateinit var viewModel: FinanceViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixViewStyler.applySystemBars(this)

        viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val editAssetId = intent.getIntExtra(EXTRA_ASSET_ID, -1)
        val initType = intent.getIntExtra(EXTRA_INIT_TYPE, 0)
        val preloadedAsset = consumePendingEditAsset(editAssetId)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)
        CardSourceBounds.disableActivityTransition(this, isOpen = true)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    finish()
                    CardSourceBounds.disableActivityTransition(this@MiuixAssetEditorActivity, isOpen = false)
                }
            ) { controller ->
                MiuixAssetEditorScreen(
                    editAssetId = editAssetId,
                    initType = initType,
                    preloadedAsset = preloadedAsset,
                    viewModel = viewModel,
                    onFinish = { controller.dismiss() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_ASSET_ID = "extra_asset_id"
        const val EXTRA_INIT_TYPE = "extra_init_type"

        @Volatile
        private var pendingEditAsset: AssetAccount? = null

        private fun consumePendingEditAsset(assetId: Int): AssetAccount? {
            if (assetId <= 0) return null
            val candidate = pendingEditAsset
            if (candidate != null && candidate.id == assetId) {
                pendingEditAsset = null
                return candidate
            }
            return null
        }

        @JvmStatic
        fun startForNew(context: Context, initType: Int) {
            pendingEditAsset = null
            val intent = Intent(context, MiuixAssetEditorActivity::class.java).apply {
                putExtra(EXTRA_ASSET_ID, -1)
                putExtra(EXTRA_INIT_TYPE, initType)
            }
            context.startActivity(intent)
        }

        @JvmStatic
        fun startForNewFromBounds(context: Context, initType: Int, bounds: CardSourceBounds?) {
            pendingEditAsset = null
            val intent = Intent(context, MiuixAssetEditorActivity::class.java).apply {
                putExtra(EXTRA_ASSET_ID, -1)
                putExtra(EXTRA_INIT_TYPE, initType)
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            if (bounds != null && context is Activity) {
                CardSourceBounds.disableActivityTransition(context, isOpen = true)
            }
        }

        @JvmStatic
        fun startForEdit(context: Context, assetId: Int) {
            pendingEditAsset = null
            val intent = Intent(context, MiuixAssetEditorActivity::class.java).apply {
                putExtra(EXTRA_ASSET_ID, assetId)
            }
            context.startActivity(intent)
        }

        @JvmStatic
        @JvmOverloads
        fun startForEditFromView(
            context: Context,
            assetId: Int,
            anchorView: android.view.View?,
            cornerRadiusDp: Float = 16f
        ) {
            pendingEditAsset = null
            val bounds = CardSourceBounds.fromView(anchorView, cornerRadiusDp)
            val intent = Intent(context, MiuixAssetEditorActivity::class.java).apply {
                putExtra(EXTRA_ASSET_ID, assetId)
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            if (bounds != null && context is Activity) {
                CardSourceBounds.disableActivityTransition(context, isOpen = true)
            }
        }

        @JvmStatic
        @JvmOverloads
        fun startForEditFromView(
            context: Context,
            account: AssetAccount,
            anchorView: android.view.View?,
            cornerRadiusDp: Float = 16f
        ) {
            pendingEditAsset = account
            val bounds = CardSourceBounds.fromView(anchorView, cornerRadiusDp)
            val intent = Intent(context, MiuixAssetEditorActivity::class.java).apply {
                putExtra(EXTRA_ASSET_ID, account.id)
                putExtra(EXTRA_INIT_TYPE, account.type)
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            if (bounds != null && context is Activity) {
                CardSourceBounds.disableActivityTransition(context, isOpen = true)
            }
        }

        @JvmStatic
        fun startForEditFromBounds(
            context: Context,
            account: AssetAccount,
            bounds: CardSourceBounds?
        ) {
            pendingEditAsset = account
            val intent = Intent(context, MiuixAssetEditorActivity::class.java).apply {
                putExtra(EXTRA_ASSET_ID, account.id)
                putExtra(EXTRA_INIT_TYPE, account.type)
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            if (bounds != null && context is Activity) {
                CardSourceBounds.disableActivityTransition(context, isOpen = true)
            }
        }
    }
}

private fun assetTypeToTabIndex(type: Int): Int = when (type) {
    0 -> 0 // 资产
    3 -> 1 // 理财
    1 -> 2 // 负债
    2 -> 3 // 借出
    4 -> 4 // 分期
    else -> 0
}

private fun tabIndexToAssetType(index: Int): Int = when (index) {
    0 -> 0 // 资产
    1 -> 3 // 理财
    2 -> 1 // 负债
    3 -> 2 // 借出
    4 -> 4 // 分期
    else -> 0
}

private fun sanitizeAssetDecimal(input: String): String {
    val sb = StringBuilder()
    var hasDot = false
    for (ch in input) {
        if (ch in '0'..'9') {
            sb.append(ch)
        } else if (ch == '.' && !hasDot) {
            hasDot = true
            if (sb.isEmpty()) sb.append('0')
            sb.append(ch)
        }
    }
    return sb.toString()
}

private fun sanitizeSignedDecimal(input: String): String {
    val sb = StringBuilder()
    var hasDot = false
    for ((i, ch) in input.withIndex()) {
        if (ch == '-' && i == 0) {
            sb.append(ch)
        } else if (ch in '0'..'9') {
            sb.append(ch)
        } else if (ch == '.' && !hasDot) {
            hasDot = true
            if (sb.isEmpty() || sb.toString() == "-") sb.append('0')
            sb.append(ch)
        }
    }
    return sb.toString()
}

@Composable
private fun MiuixAssetEditorScreen(
    editAssetId: Int,
    initType: Int,
    preloadedAsset: AssetAccount?,
    viewModel: FinanceViewModel,
    onFinish: () -> Unit
) {
    val isEdit = editAssetId > 0
    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val existing = remember(allAssets, editAssetId, preloadedAsset) {
        if (isEdit) allAssets.firstOrNull { it.id == editAssetId } ?: preloadedAsset else null
    }

    // 编辑模式下若尚未拿到资产对象（无预加载且 LiveData 首帧未回包），先占位等待，
    // 避免以空字符串与默认“资产”Tab 首帧渲染后再触发输入框提示词上浮与 Tab 滑动。
    if (isEdit && existing == null) {
        MiuixAdaptiveScaffold(
            title = "修改资产",
            onBack = onFinish
        ) { _, _ -> }
        return
    }

    MiuixAssetEditorForm(
        isEdit = isEdit,
        initType = initType,
        existing = existing,
        viewModel = viewModel,
        onFinish = onFinish
    )
}

@Composable
private fun MiuixAssetEditorForm(
    isEdit: Boolean,
    initType: Int,
    existing: AssetAccount?,
    viewModel: FinanceViewModel,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current

    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val isCurrencyEnabled = remember { prefs.getBoolean("enable_currency", false) }
    val isAssetCategoryEnabled = remember { AssetCategoryManager.isEnabled(context) }
    val assetCategories = remember {
        buildList {
            add("未分类")
            addAll(AssetCategoryManager.getCategories(context))
        }
    }
    val typeTabs = remember { listOf("资产", "理财", "负债", "借出", "分期") }
    val colorOptions = remember { listOf("默认颜色", "红色背景", "绿色背景", "自定义") }
    val depositTypeOptions = remember { listOf("定期", "活期") }
    val interestTypeOptions = remember { listOf("单利", "复利") }
    val currencyDisplays = remember { CurrencyUtils.CURRENCY_DISPLAY.toList() }
    val currencySymbols = remember { CurrencyUtils.CURRENCY_SYMBOLS.toList() }

    val initialHex = remember(existing?.id) {
        val raw = existing?.customColorHex?.trim().orEmpty()
        if (raw.isEmpty()) "#3482FF" else if (raw.startsWith("#")) raw else "#$raw"
    }
    val initialColor = remember(initialHex) {
        try {
            Color(AndroidColor.parseColor(initialHex))
        } catch (_: Exception) {
            Color(0xFF3482FF)
        }
    }

    // 首帧即使用已有资产数据初始化全部表单状态，确保类型 Tab 一步到位、输入框提示词静止不跳动
    var selectedTabIndex by remember(existing?.id) {
        mutableIntStateOf(assetTypeToTabIndex(existing?.type ?: initType))
    }
    var name by remember(existing?.id) { mutableStateOf(existing?.name ?: "") }
    var amountText by remember(existing?.id) {
        mutableStateOf(if (existing != null) String.format(Locale.US, "%.2f", existing.amount) else "")
    }
    var currencyIndex by remember(existing?.id) {
        val sym = existing?.currencySymbol?.takeIf { it.isNotEmpty() } ?: "¥"
        mutableIntStateOf(currencySymbols.indexOf(sym).coerceAtLeast(0))
    }
    var isIncludedInTotal by remember(existing?.id) {
        mutableStateOf(existing?.isIncludedInTotal ?: (initType == 0))
    }
    var categoryIndex by remember(existing?.id) {
        val idx = if (isAssetCategoryEnabled && !existing?.assetCategory.isNullOrEmpty()) {
            assetCategories.indexOf(existing?.assetCategory).coerceAtLeast(0)
        } else 0
        mutableIntStateOf(idx)
    }
    var colorIndex by remember(existing?.id) {
        mutableIntStateOf((existing?.colorType ?: 0).coerceIn(0, colorOptions.lastIndex))
    }
    var customColorHex by remember(existing?.id) { mutableStateOf(initialHex) }
    var selectedCustomColor by remember(existing?.id) { mutableStateOf(initialColor) }
    var svgIcon by remember(existing?.id) {
        mutableStateOf(AssetIconHelper.normalizeSvg(existing?.svgIcon))
    }
    val showIconDialog = remember { mutableStateOf(false) }
    var draftSvgIcon by remember { mutableStateOf("") }

    // 理财字段
    var depositTypeIndex by remember(existing?.id) {
        mutableIntStateOf(if (existing?.type == 3 && !existing.isFixedTerm) 1 else 0)
    }
    var interestTypeIndex by remember(existing?.id) {
        mutableIntStateOf(if (existing?.type == 3 && existing.isCompoundInterest) 1 else 0)
    }
    var durationText by remember(existing?.id) {
        mutableStateOf(if (existing?.type == 3 && existing.durationMonths > 0) existing.durationMonths.toString() else "")
    }
    var rateText by remember(existing?.id) {
        mutableStateOf(if (existing?.type == 3 && existing.interestRate > 0.0) existing.interestRate.toString() else "")
    }
    var depositDateMillis by remember(existing?.id) {
        mutableLongStateOf(if (existing?.type == 3 && existing.depositDate > 0L) existing.depositDate else System.currentTimeMillis())
    }

    // 分期字段
    var totalInstallmentsText by remember(existing?.id) {
        mutableStateOf(if (existing?.type == 4 && existing.totalInstallments > 0) existing.totalInstallments.toString() else "")
    }
    var installmentAmountText by remember(existing?.id) {
        mutableStateOf(
            if (existing?.type == 4 && existing.installmentAmount > 0.0) {
                String.format(Locale.US, "%.2f", existing.installmentAmount)
            } else ""
        )
    }

    // 负债 / 借出 / 分期 可选文字描述与多张图片备注
    var noteText by remember(existing?.id) { mutableStateOf(existing?.noteText ?: "") }
    var photoPaths by remember(existing?.id) {
        mutableStateOf(existing?.photoPathsList?.filter { File(it).exists() } ?: emptyList())
    }

    // 负债（type == 1）可选信用账单与还款日设置
    val hasCreditConfig = existing?.type == 1 && existing.hasCreditBillingConfig()
    var creditBillingEnabled by remember(existing?.id) { mutableStateOf(hasCreditConfig) }
    var creditLimitText by remember(existing?.id) {
        mutableStateOf(
            if (hasCreditConfig && existing != null && existing.creditLimit > 0.0) {
                String.format(Locale.US, "%.2f", existing.creditLimit)
            } else ""
        )
    }
    val dayOfMonthOptions = remember { (1..31).map { if (it >= 29) "每月 ${it} 日（小月取月末）" else "每月 ${it} 日" } }
    var billingDayIndex by remember(existing?.id) {
        mutableIntStateOf(if (hasCreditConfig && existing != null) (existing.billingDay - 1).coerceIn(0, 30) else 0)
    }
    var repaymentDayType by remember(existing?.id) {
        mutableIntStateOf(
            if (hasCreditConfig && existing?.repaymentDayType == CreditCardBillingHelper.REPAY_TYPE_DAYS_AFTER_BILL) {
                CreditCardBillingHelper.REPAY_TYPE_DAYS_AFTER_BILL
            } else {
                CreditCardBillingHelper.REPAY_TYPE_FIXED_DAY
            }
        )
    }
    var fixedRepayDayIndex by remember(existing?.id) {
        mutableIntStateOf(
            if (hasCreditConfig && existing != null && repaymentDayType == CreditCardBillingHelper.REPAY_TYPE_FIXED_DAY) {
                (existing.repaymentDayValue - 1).coerceIn(0, 30)
            } else 9
        )
    }
    var offsetRepayDaysText by remember(existing?.id) {
        mutableStateOf(
            if (hasCreditConfig && existing != null && repaymentDayType == CreditCardBillingHelper.REPAY_TYPE_DAYS_AFTER_BILL) {
                existing.repaymentDayValue.coerceIn(1, 60).toString()
            } else "20"
        )
    }
    var repayHighlightHex by remember(existing?.id) {
        mutableStateOf(
            if (hasCreditConfig && existing != null) CreditCardBillingHelper.resolveRepaymentHighlightHex(existing)
            else CreditCardBillingHelper.DEFAULT_HIGHLIGHT_HEX
        )
    }
    var billHighlightHex by remember(existing?.id) {
        mutableStateOf(
            if (hasCreditConfig && existing != null) CreditCardBillingHelper.resolveBillingHighlightHex(existing)
            else CreditCardBillingHelper.DEFAULT_BILLING_HIGHLIGHT_HEX
        )
    }

    val multiPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val saved = mutableListOf<String>()
        val photoDir = File(context.filesDir, "asset_photos").apply { mkdirs() }
        uris.forEachIndexed { idx, uri ->
            copyUriToAssetPhoto(context, uri, photoDir, idx)?.let { saved.add(it) }
        }
        if (saved.isNotEmpty()) {
            photoPaths = photoPaths + saved
            HapticUtils.confirm(hostView)
        } else {
            Toast.makeText(context, "图片读取失败，请重试", Toast.LENGTH_SHORT).show()
        }
    }

    val showDeleteDialog = remember { mutableStateOf(false) }

    val currentType = tabIndexToAssetType(selectedTabIndex)
    val typeLabel = typeTabs[selectedTabIndex]
    val pageTitle = (if (isEdit) "修改" else "添加") + typeLabel
    val selectedCurrencySymbol = if (isCurrencyEnabled) currencySymbols.getOrElse(currencyIndex) { "¥" } else "¥"

    val nameLabel = when (currentType) {
        0 -> "资产名称"
        3 -> "理财产品或银行名称"
        1 -> "负债对象"
        2 -> "借款对象"
        4 -> "分期对象"
        else -> "账户名称"
    }
    val amountLabel = when (currentType) {
        0 -> "资产金额"
        3 -> "理财本金"
        1 -> "负债金额"
        2 -> "借出金额"
        else -> "金额"
    }

    val expectedReturn = remember(amountText, durationText, rateText, interestTypeIndex) {
        val principal = amountText.toDoubleOrNull()
        val months = durationText.toIntOrNull()
        val annualRate = rateText.toDoubleOrNull()?.div(100.0)
        if (principal != null && months != null && annualRate != null) {
            if (interestTypeIndex == 1) {
                principal * (1.0 + annualRate / 12.0).pow(months.toDouble())
            } else {
                principal + principal * annualRate * (months / 12.0)
            }
        } else {
            0.0
        }
    }

    val installmentTotal = remember(totalInstallmentsText, installmentAmountText) {
        val periods = totalInstallmentsText.toIntOrNull() ?: 0
        val perAmount = installmentAmountText.toDoubleOrNull() ?: 0.0
        periods * perAmount
    }

    val sdfDate = remember { SimpleDateFormat("yyyy-MM-dd", Locale.CHINA) }

    MiuixAdaptiveScaffold(
        title = pageTitle,
        onBack = onFinish
    ) { innerPadding, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 资产类型切换
            item {
                MiuixSlidingTabRow(
                    tabs = typeTabs,
                    selectedTabIndex = selectedTabIndex,
                    onTabSelected = { idx ->
                        HapticUtils.tick(hostView)
                        selectedTabIndex = idx
                        if (!isEdit) {
                            isIncludedInTotal = (idx == 0)
                        }
                    }
                )
            }

            // 2. 基本信息
            item {
                SmallTitle(text = "基本信息")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TextField(
                            value = name,
                            onValueChange = { name = it },
                            label = nameLabel,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (currentType != 4) {
                            TextField(
                                value = amountText,
                                onValueChange = { amountText = sanitizeSignedDecimal(it) },
                                label = "$amountLabel ($selectedCurrencySymbol)",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            TextField(
                                value = totalInstallmentsText,
                                onValueChange = { s -> totalInstallmentsText = s.filter { it.isDigit() } },
                                label = "总期数（月）",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextField(
                                value = installmentAmountText,
                                onValueChange = { installmentAmountText = sanitizeAssetDecimal(it) },
                                label = "每期还款金额 ($selectedCurrencySymbol)",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "分期总金额",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Text(
                                    text = "$selectedCurrencySymbol${String.format(Locale.US, "%.2f", installmentTotal)}",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    if (isCurrencyEnabled) {
                        SuperDropdown(
                            title = "货币单位",
                            items = currencyDisplays,
                            selectedIndex = currencyIndex,
                            onSelectedIndexChange = { currencyIndex = it }
                        )
                    }
                }
            }

            // 3. 理财详情
            if (currentType == 3) {
                item {
                    SmallTitle(text = "理财详情")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperDropdown(
                            title = "存款类型",
                            items = depositTypeOptions,
                            selectedIndex = depositTypeIndex,
                            onSelectedIndexChange = { depositTypeIndex = it }
                        )
                        SuperDropdown(
                            title = "计息方式",
                            items = interestTypeOptions,
                            selectedIndex = interestTypeIndex,
                            onSelectedIndexChange = { interestTypeIndex = it }
                        )
                        SuperArrow(
                            title = "存入时间",
                            summary = sdfDate.format(Date(depositDateMillis)),
                            onClick = {
                                val ld = Instant.ofEpochMilli(depositDateMillis)
                                    .atZone(ZoneId.systemDefault())
                                    .toLocalDate()
                                MiuixDatePickerHelper.showDatePicker(
                                    context,
                                    ld.year,
                                    ld.monthValue,
                                    ld.dayOfMonth
                                ) { y, m, d ->
                                    depositDateMillis = LocalDate.of(y, m, d)
                                        .atStartOfDay(ZoneId.systemDefault())
                                        .toInstant()
                                        .toEpochMilli()
                                }
                            }
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TextField(
                                value = durationText,
                                onValueChange = { s -> durationText = s.filter { it.isDigit() } },
                                label = "存储时长（月）",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextField(
                                value = rateText,
                                onValueChange = { rateText = sanitizeAssetDecimal(it) },
                                label = "年利率（%）",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "预计结算资产",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Text(
                                    text = "$selectedCurrencySymbol${String.format(Locale.US, "%.2f", expectedReturn)}",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            // 3.4 负债专属：信用卡 / 花呗 / 白条 账单日与还款日设置
            if (currentType == 1) {
                item {
                    SmallTitle(text = "信用账单与还款日（选填）")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SuperSwitch(
                                title = "启用账单日 / 还款日提醒",
                                summary = "适用于信用卡、花呗、白条等，在日历上高亮标注还款日",
                                checked = creditBillingEnabled,
                                onCheckedChange = {
                                    HapticUtils.tap(hostView, HapticUtils.Scope.SWITCH_TOGGLE)
                                    creditBillingEnabled = it
                                }
                            )
                            if (creditBillingEnabled) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    TextField(
                                        value = creditLimitText,
                                        onValueChange = { creditLimitText = sanitizeAssetDecimal(it) },
                                        label = "信用额度（选填，用于展示可用额度与使用率）",
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    SuperDropdown(
                                        title = "每月账单日",
                                        items = dayOfMonthOptions,
                                        selectedIndex = billingDayIndex.coerceIn(0, 30),
                                        onSelectedIndexChange = { billingDayIndex = it }
                                    )
                                    MiuixSlidingTabRow(
                                        tabs = listOf("每月固定还款日", "账单日后 N 天"),
                                        selectedTabIndex = repaymentDayType,
                                        onTabSelected = {
                                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                            repaymentDayType = it
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (repaymentDayType == CreditCardBillingHelper.REPAY_TYPE_FIXED_DAY) {
                                        SuperDropdown(
                                            title = "每月还款日",
                                            items = dayOfMonthOptions,
                                            selectedIndex = fixedRepayDayIndex.coerceIn(0, 30),
                                            onSelectedIndexChange = { fixedRepayDayIndex = it }
                                        )
                                    } else {
                                        TextField(
                                            value = offsetRepayDaysText,
                                            onValueChange = { input ->
                                                offsetRepayDaysText = input.filter { it.isDigit() }.take(2)
                                            },
                                            label = "账单日后顺延天数（如 20，范围 1~60）",
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    Text(
                                        text = "日历还款日高亮颜色",
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CreditCardBillingHelper.PRESET_HIGHLIGHT_COLORS.forEach { (hex, _) ->
                                            val isPicked = repayHighlightHex.equals(hex, ignoreCase = true)
                                            val parsed = try {
                                                Color(AndroidColor.parseColor(hex))
                                            } catch (_: Exception) {
                                                Color(0xFFFF9500)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(parsed)
                                                    .then(
                                                        if (isPicked) {
                                                            Modifier.border(
                                                                2.5.dp,
                                                                MiuixTheme.colorScheme.onSurface,
                                                                CircleShape
                                                            )
                                                        } else {
                                                            Modifier
                                                        }
                                                    )
                                                    .clickable {
                                                        HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                                        repayHighlightHex = hex
                                                    }
                                            )
                                        }
                                    }
                                    TextField(
                                        value = repayHighlightHex,
                                        onValueChange = { repayHighlightHex = it.trim().take(9) },
                                        label = "还款日自定义色值 HEX（如 #FF9500）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Text(
                                        text = "日历账单日高亮颜色",
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CreditCardBillingHelper.PRESET_HIGHLIGHT_COLORS.forEach { (hex, _) ->
                                            val isPicked = billHighlightHex.equals(hex, ignoreCase = true)
                                            val parsed = try {
                                                Color(AndroidColor.parseColor(hex))
                                            } catch (_: Exception) {
                                                Color(0xFF3478F6)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(parsed)
                                                    .then(
                                                        if (isPicked) {
                                                            Modifier.border(
                                                                2.5.dp,
                                                                MiuixTheme.colorScheme.onSurface,
                                                                CircleShape
                                                            )
                                                        } else {
                                                            Modifier
                                                        }
                                                    )
                                                    .clickable {
                                                        HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                                        billHighlightHex = hex
                                                    }
                                            )
                                        }
                                    }
                                    TextField(
                                        value = billHighlightHex,
                                        onValueChange = { billHighlightHex = it.trim().take(9) },
                                        label = "账单日自定义色值 HEX（如 #3478F6）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3.5 负债 / 借出 / 分期：可选文字描述与多张图片备注
            if (currentType == 1 || currentType == 2 || currentType == 4) {
                item {
                    SmallTitle(text = "备注与凭证（选填）")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TextField(
                                value = noteText,
                                onValueChange = { noteText = it },
                                label = "文字描述（如约定还款日、借条说明等）",
                                singleLine = false,
                                maxLines = 5,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "图片备注 (${photoPaths.size} 张)",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Text(
                                    text = "+ 添加图片",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            HapticUtils.tap(hostView)
                                            multiPhotoLauncher.launch("image/*")
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }

                            if (photoPaths.isNotEmpty()) {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    itemsIndexed(photoPaths) { idx, path ->
                                        val thumb = remember(path) { loadThumbnailBitmap(path, 240) }
                                        Box(
                                            modifier = Modifier
                                                .size(78.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(MiuixTheme.colorScheme.secondaryContainer)
                                        ) {
                                            if (thumb != null) {
                                                Image(
                                                    bitmap = thumb.asImageBitmap(),
                                                    contentDescription = "凭证图片 ${idx + 1}",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(4.dp)
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Black.copy(alpha = 0.62f))
                                                    .clickable {
                                                        HapticUtils.tick(hostView)
                                                        photoPaths = photoPaths.toMutableList().apply { removeAt(idx) }
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "×",
                                                    fontSize = 13.sp,
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold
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

            // 4. 外观与分类
            item {
                SmallTitle(text = "外观与统计")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "计入总资产",
                        summary = "开启后将纳入顶部资产汇总统计",
                        checked = isIncludedInTotal,
                        onCheckedChange = {
                            HapticUtils.toggle(hostView, it)
                            isIncludedInTotal = it
                        }
                    )
                    if (isAssetCategoryEnabled) {
                        SuperDropdown(
                            title = "资产分类",
                            items = assetCategories,
                            selectedIndex = categoryIndex.coerceIn(0, assetCategories.lastIndex),
                            onSelectedIndexChange = { categoryIndex = it }
                        )
                    }
                    SuperDropdown(
                        title = "卡片颜色",
                        items = colorOptions,
                        selectedIndex = colorIndex,
                        onSelectedIndexChange = { colorIndex = it }
                    )
                    if (colorIndex == 3) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ColorPalette(
                                color = selectedCustomColor,
                                onColorChanged = { newColor ->
                                    selectedCustomColor = newColor
                                    customColorHex = String.format(
                                        Locale.US,
                                        "#%06X",
                                        newColor.toArgb() and 0xFFFFFF
                                    )
                                },
                                showPreview = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    SuperArrow(
                        title = "账户图标",
                        summary = if (svgIcon.isNotEmpty()) "已设置自定义 SVG 图标" else "未设置",
                        onClick = {
                            HapticUtils.tap(hostView)
                            draftSvgIcon = svgIcon
                            showIconDialog.value = true
                        }
                    )
                }
            }

            // 5. 操作按钮
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = if (isEdit) "保存修改" else "保存账户",
                        onClick = {
                            val trimmedName = name.trim()
                            if (trimmedName.isEmpty()) {
                                HapticUtils.reject(hostView)
                                Toast.makeText(context, "请输入名称", Toast.LENGTH_SHORT).show()
                                return@TextButton
                            }

                            var amount = 0.0
                            if (currentType != 4) {
                                val parsed = amountText.trim().toDoubleOrNull()
                                if (parsed == null) {
                                    HapticUtils.reject(hostView)
                                    Toast.makeText(context, "请输入有效的金额", Toast.LENGTH_SHORT).show()
                                    return@TextButton
                                }
                                amount = parsed
                            }

                            var finalCustomHex = ""
                            if (colorIndex == 3) {
                                val normalized = customColorHex.trim().let {
                                    if (it.isEmpty()) "" else if (it.startsWith("#")) it else "#$it"
                                }
                                if (normalized.isNotEmpty()) {
                                    try {
                                        AndroidColor.parseColor(normalized)
                                        finalCustomHex = normalized
                                    } catch (_: Exception) {
                                        HapticUtils.reject(hostView)
                                        Toast.makeText(context, "自定义色值格式不正确（示例：#4A90E2）", Toast.LENGTH_SHORT).show()
                                        return@TextButton
                                    }
                                }
                            }

                            val accountToSave = existing ?: AssetAccount(trimmedName, amount, currentType)
                            accountToSave.name = trimmedName
                            accountToSave.amount = amount
                            accountToSave.type = currentType
                            accountToSave.currencySymbol = selectedCurrencySymbol
                            accountToSave.updateTime = System.currentTimeMillis()
                            accountToSave.isIncludedInTotal = isIncludedInTotal
                            accountToSave.svgIcon = svgIcon
                            accountToSave.assetCategory = if (isAssetCategoryEnabled && categoryIndex > 0) {
                                assetCategories.getOrElse(categoryIndex) { "" }
                            } else {
                                ""
                            }
                            accountToSave.colorType = colorIndex
                            accountToSave.customColorHex = finalCustomHex
                            if (currentType == 1 || currentType == 2 || currentType == 4) {
                                accountToSave.noteText = noteText.trim()
                                accountToSave.setPhotoPathsList(photoPaths)
                            } else {
                                accountToSave.noteText = ""
                                accountToSave.setPhotoPathsList(emptyList())
                            }

                            if (currentType == 1 && creditBillingEnabled) {
                                val parsedLimit = creditLimitText.trim().toDoubleOrNull() ?: 0.0
                                val repayVal = if (repaymentDayType == CreditCardBillingHelper.REPAY_TYPE_DAYS_AFTER_BILL) {
                                    offsetRepayDaysText.trim().toIntOrNull()?.coerceIn(1, 60) ?: 20
                                } else {
                                    fixedRepayDayIndex + 1
                                }
                                val rawHex = repayHighlightHex.trim()
                                val normalizedHex = if (rawHex.isEmpty()) {
                                    CreditCardBillingHelper.DEFAULT_HIGHLIGHT_HEX
                                } else if (rawHex.startsWith("#")) rawHex else "#$rawHex"
                                val rawBillHex = billHighlightHex.trim()
                                val normalizedBillHex = if (rawBillHex.isEmpty()) {
                                    CreditCardBillingHelper.DEFAULT_BILLING_HIGHLIGHT_HEX
                                } else if (rawBillHex.startsWith("#")) rawBillHex else "#$rawBillHex"
                                try {
                                    AndroidColor.parseColor(normalizedHex)
                                    AndroidColor.parseColor(normalizedBillHex)
                                } catch (_: Exception) {
                                    HapticUtils.reject(hostView)
                                    Toast.makeText(context, "高亮色值格式不正确（示例：#FF9500）", Toast.LENGTH_SHORT).show()
                                    return@TextButton
                                }
                                accountToSave.creditLimit = parsedLimit.coerceAtLeast(0.0)
                                accountToSave.billingDay = billingDayIndex + 1
                                accountToSave.repaymentDayType = repaymentDayType
                                accountToSave.repaymentDayValue = repayVal
                                accountToSave.repaymentHighlightColor = CreditCardBillingHelper.encodeHighlightColors(
                                    normalizedHex,
                                    normalizedBillHex
                                )
                            } else {
                                accountToSave.creditLimit = 0.0
                                accountToSave.billingDay = 0
                                accountToSave.repaymentDayType = 0
                                accountToSave.repaymentDayValue = 0
                                accountToSave.repaymentHighlightColor = ""
                            }

                            if (currentType == 3) {
                                accountToSave.isFixedTerm = (depositTypeIndex == 0)
                                accountToSave.isCompoundInterest = (interestTypeIndex == 1)
                                accountToSave.depositDate = depositDateMillis
                                val months = durationText.trim().toIntOrNull() ?: 0
                                val annualRate = rateText.trim().toDoubleOrNull() ?: 0.0
                                accountToSave.durationMonths = months
                                accountToSave.interestRate = annualRate
                                accountToSave.expectedReturn = if (months > 0 && annualRate > 0.0) {
                                    if (accountToSave.isCompoundInterest) {
                                        amount * (1.0 + (annualRate / 100.0) / 12.0).pow(months.toDouble())
                                    } else {
                                        amount + amount * (annualRate / 100.0) * (months / 12.0)
                                    }
                                } else {
                                    amount
                                }
                            }

                            if (currentType == 4) {
                                val periods = totalInstallmentsText.trim().toIntOrNull()
                                val perAmount = installmentAmountText.trim().toDoubleOrNull()
                                if (periods == null || periods <= 0 || perAmount == null || perAmount <= 0.0) {
                                    HapticUtils.reject(hostView)
                                    Toast.makeText(context, "请输入有效的分期信息", Toast.LENGTH_SHORT).show()
                                    return@TextButton
                                }
                                accountToSave.totalInstallments = periods
                                accountToSave.installmentAmount = perAmount
                                accountToSave.amount = accountToSave.totalAmount
                                if (existing == null || existing.paidInstallments.isNullOrEmpty()) {
                                    accountToSave.paidInstallments = "[]"
                                }
                            }

                            if (existing == null) {
                                viewModel.addAsset(accountToSave)
                            } else {
                                viewModel.updateAsset(accountToSave)
                            }

                            if (currentType == 3 && !accountToSave.isFixedTerm && accountToSave.interestRate > 0) {
                                DailyInterestService.scheduleAlarm(context)
                            }

                            HapticUtils.confirm(hostView)
                            onFinish()
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isEdit && existing != null) {
                        TextButton(
                            text = "删除账户",
                            onClick = {
                                HapticUtils.tap(hostView)
                                showDeleteDialog.value = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        WindowDialog(
            show = showIconDialog.value,
            title = if (name.trim().isEmpty()) "设置账户图标" else "设置图标 · ${name.trim()}",
            onDismissRequest = { showIconDialog.value = false }
        ) {
            val normalizedDraft = remember(draftSvgIcon) { AssetIconHelper.normalizeSvg(draftSvgIcon) }
            val previewValid = remember(normalizedDraft) {
                normalizedDraft.isNotEmpty() && AssetIconHelper.createSvgDrawable(context, normalizedDraft) != null
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // 实时 SVG 预览区
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MiuixTheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        if (previewValid) {
                            AndroidView(
                                modifier = Modifier.size(28.dp),
                                factory = { ctx -> android.widget.ImageView(ctx) },
                                update = { iv -> AssetIconHelper.bindSvgIcon(iv, normalizedDraft) }
                            )
                        } else {
                            Text(
                                text = "SVG",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = when {
                                previewValid -> "预览正常"
                                normalizedDraft.isNotEmpty() -> "SVG 解析失败"
                                else -> "未设置图标"
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = when {
                                previewValid -> FinanceColors.expenseGreen
                                normalizedDraft.isNotEmpty() -> FinanceColors.incomeRed
                                else -> MiuixTheme.colorScheme.onSurface
                            }
                        )
                        Text(
                            text = when {
                                previewValid -> "将按固定尺寸等比缩放显示"
                                normalizedDraft.isNotEmpty() -> "请检查 SVG 代码是否完整"
                                else -> "粘贴 SVG 代码即可实时预览"
                            },
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }

                TextField(
                    value = draftSvgIcon,
                    onValueChange = { draftSvgIcon = it },
                    label = "SVG 图标代码",
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "获取图标",
                        onClick = {
                            HapticUtils.tap(hostView)
                            try {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://www.iconfont.cn/?spm=a313x.user_detail.i3.d4d0a486a.25553a81auY3Jo")
                                )
                                context.startActivity(intent)
                            } catch (_: Exception) {
                                Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "清空",
                        onClick = {
                            HapticUtils.tap(hostView)
                            draftSvgIcon = ""
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { showIconDialog.value = false },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "保存",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            if (normalizedDraft.isNotEmpty() && !previewValid) {
                                HapticUtils.reject(hostView)
                                Toast.makeText(context, "SVG 解析失败，请检查代码", Toast.LENGTH_SHORT).show()
                                return@TextButton
                            }
                            HapticUtils.confirm(hostView)
                            svgIcon = normalizedDraft
                            showIconDialog.value = false
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        WindowDialog(
            show = showDeleteDialog.value && existing != null,
            title = "删除账户",
            summary = "确定要删除记录「${existing?.name.orEmpty()}」吗？相关账单记录可能无法正确显示。",
            onDismissRequest = { showDeleteDialog.value = false }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showDeleteDialog.value = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "删除",
                    onClick = {
                        val target = existing ?: return@TextButton
                        HapticUtils.confirm(hostView)
                        viewModel.deleteAsset(target)
                        showDeleteDialog.value = false
                        onFinish()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        color = MiuixTheme.colorScheme.errorContainer,
                        textColor = MiuixTheme.colorScheme.onErrorContainer
                    ),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}


private fun copyUriToAssetPhoto(context: Context, uri: Uri, dir: File, index: Int): String? {
    return try {
        val raw = context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input)
        } ?: return null
        val maxSide = 1600
        val scaled = if (raw.width > maxSide || raw.height > maxSide) {
            val ratio = minOf(maxSide.toFloat() / raw.width, maxSide.toFloat() / raw.height)
            Bitmap.createScaledBitmap(
                raw,
                (raw.width * ratio).toInt().coerceAtLeast(1),
                (raw.height * ratio).toInt().coerceAtLeast(1),
                true
            ).also { if (it !== raw) raw.recycle() }
        } else {
            raw
        }
        val outFile = File(dir, "asset_${System.currentTimeMillis()}_$index.jpg")
        FileOutputStream(outFile).use { fos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, fos)
        }
        scaled.recycle()
        outFile.absolutePath
    } catch (_: Throwable) {
        null
    }
}

internal fun loadThumbnailBitmap(path: String, reqSize: Int): Bitmap? {
    return try {
        val file = File(path)
        if (!file.exists()) return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var sample = 1
        while (opts.outWidth / sample > reqSize * 2 || opts.outHeight / sample > reqSize * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(path, decodeOpts)
    } catch (_: Throwable) {
        null
    }
}
