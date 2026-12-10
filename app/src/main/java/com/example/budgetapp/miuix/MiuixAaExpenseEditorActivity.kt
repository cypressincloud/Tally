package com.example.budgetapp.miuix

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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.aa.AaSplitCalculator
import com.example.budgetapp.database.SplitExpenseEntity
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * AA 记账独立编辑页面（全屏 Miuix 页面，替代悬浮窗）：
 * - 匹配用户自定义的一级 / 二级分类及自定义分类输入
 * - 支持均摊（EQUAL）、按金额（EXACT）、按权重（WEIGHT）三种整数分摊模式
 * - 支持编辑与删除已有 AA 账单
 */
class MiuixAaExpenseEditorActivity : ComponentActivity() {

    private lateinit var viewModel: FinanceViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixViewStyler.applySystemBars(this)

        val ledgerId = intent.getLongExtra(EXTRA_LEDGER_ID, -1L)
        val editExpenseId = intent.getStringExtra(EXTRA_EXPENSE_ID)
        if (ledgerId <= 0L) {
            Toast.makeText(this, "AA 账本不存在", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]

        setContent {
            MiuixAaExpenseEditorScreen(
                ledgerId = ledgerId,
                editExpenseId = editExpenseId,
                viewModel = viewModel,
                onFinish = { finish() }
            )
        }
    }

    companion object {
        private const val EXTRA_LEDGER_ID = "extra_ledger_id"
        private const val EXTRA_EXPENSE_ID = "extra_expense_id"

        @JvmStatic
        fun startForNew(context: Context, ledgerId: Long) {
            val intent = Intent(context, MiuixAaExpenseEditorActivity::class.java).apply {
                putExtra(EXTRA_LEDGER_ID, ledgerId)
            }
            context.startActivity(intent)
        }

        @JvmStatic
        fun startForEdit(context: Context, ledgerId: Long, expenseId: String) {
            val intent = Intent(context, MiuixAaExpenseEditorActivity::class.java).apply {
                putExtra(EXTRA_LEDGER_ID, ledgerId)
                putExtra(EXTRA_EXPENSE_ID, expenseId)
            }
            context.startActivity(intent)
        }
    }
}

private val AA_GREEN = Color(0xFF2E9E5B)
private val AA_ORANGE = Color(0xFFE66A2C)

private fun sanitizeAaDecimal(input: String, maxDecimals: Int = 2): String {
    val filtered = input.filter { it.isDigit() || it == '.' }
    val dotIdx = filtered.indexOf('.')
    if (dotIdx < 0) return filtered
    val before = filtered.substring(0, dotIdx + 1)
    val after = filtered.substring(dotIdx + 1).replace(".", "").take(maxDecimals)
    return before + after
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MiuixAaExpenseEditorScreen(
    ledgerId: Long,
    editExpenseId: String?,
    viewModel: FinanceViewModel,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val colorMode = remember { ThemeConfig.getMiuixColorMode(context) }
    val isDark = remember(context) { ThemeConfig.isMiuixEffectiveDark(context) }
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    val currency = remember {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("enable_currency", false)) {
            prefs.getString("default_currency_symbol", "¥") ?: "¥"
        } else {
            ""
        }
    }

    val expenseCategories = remember { CategoryManager.getExpenseCategories(context) }
    val isSubCategoryEnabled = remember { CategoryManager.isSubCategoryEnabled(context) }

    val ledger by viewModel.getLedgerByIdLive(ledgerId).observeAsState()
    val members by viewModel.getAaActiveMembers(ledgerId).observeAsState(emptyList())
    val expenses by viewModel.getAaActiveExpenses(ledgerId).observeAsState(emptyList())

    val isEditMode = !editExpenseId.isNullOrBlank()
    val existingExpense = remember(editExpenseId, expenses) {
        if (isEditMode) expenses.firstOrNull { it.expenseId == editExpenseId } else null
    }

    // 表单状态（使用不可变集合，确保每次点击立即触发重组）
    var amountText by remember { mutableStateOf("") }
    var titleText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(expenseCategories.firstOrNull() ?: "餐饮") }
    var selectedSubCategory by remember { mutableStateOf("") }
    var customCategoryText by remember { mutableStateOf("") }
    var payerId by remember { mutableStateOf("") }
    var splitMode by remember { mutableStateOf(SplitExpenseEntity.MODE_EQUAL) }
    var expenseDateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    var selectedMemberIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var exactInputs by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var weightInputs by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    var initializedFromExisting by remember { mutableStateOf(false) }
    var membersBootstrapped by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // 1. 新建模式下首次拿到成员列表时，默认全选参与 & 默认当前视角为买单人
    LaunchedEffect(members, ledger?.myMemberId, isEditMode) {
        if (!isEditMode && !membersBootstrapped && members.isNotEmpty()) {
            val defaultPayer = ledger?.myMemberId?.takeIf { id -> members.any { it.memberId == id } }
                ?: members.first().memberId
            payerId = defaultPayer
            selectedMemberIds = members.map { it.memberId }.toSet()
            exactInputs = members.associate { it.memberId to "" }
            weightInputs = members.associate { it.memberId to "1" }
            membersBootstrapped = true
        }
    }

    // 2. 编辑模式下回填已有账单数据
    LaunchedEffect(existingExpense, members) {
        val exp = existingExpense ?: return@LaunchedEffect
        if (initializedFromExisting || members.isEmpty()) return@LaunchedEffect
        initializedFromExisting = true
        membersBootstrapped = true

        amountText = AaSplitCalculator.formatCentsFixed(exp.totalAmount)
        titleText = exp.title
        noteText = exp.note
        expenseDateMillis = if (exp.expenseDate > 0L) exp.expenseDate else System.currentTimeMillis()
        splitMode = exp.splitMode.ifBlank { SplitExpenseEntity.MODE_EQUAL }
        payerId = exp.payerId.takeIf { id -> members.any { it.memberId == id } }
            ?: members.first().memberId

        if (expenseCategories.contains(exp.category)) {
            selectedCategory = exp.category
            selectedSubCategory = exp.subCategory
            customCategoryText = ""
        } else if (expenseCategories.contains("自定义")) {
            selectedCategory = "自定义"
            selectedSubCategory = ""
            customCategoryText = exp.category
        } else {
            selectedCategory = exp.category.ifBlank { expenseCategories.firstOrNull() ?: "餐饮" }
            selectedSubCategory = exp.subCategory
        }

        val parsedShares = AaSplitCalculator.parseShares(exp.sharesJson)
        selectedMemberIds = members
            .filter { (parsedShares[it.memberId] ?: 0L) > 0L }
            .map { it.memberId }
            .toSet()
        exactInputs = members.associate { m ->
            val c = parsedShares[m.memberId] ?: 0L
            m.memberId to if (c > 0L) AaSplitCalculator.formatCentsFixed(c) else ""
        }
        weightInputs = members.associate { m ->
            val c = parsedShares[m.memberId] ?: 0L
            m.memberId to if (c > 0L) "1" else "0"
        }
    }

    val totalCents = AaSplitCalculator.parseYuanToCents(amountText) ?: 0L
    val currentSubCategories = remember(selectedCategory, isSubCategoryEnabled) {
        if (isSubCategoryEnabled && selectedCategory != "自定义") {
            CategoryManager.getSubCategories(context, selectedCategory)
        } else {
            emptyList()
        }
    }

    val previewShares: Map<String, Long> = when (splitMode) {
        SplitExpenseEntity.MODE_EQUAL -> {
            val orderedIds = members.filter { selectedMemberIds.contains(it.memberId) }.map { it.memberId }
            AaSplitCalculator.splitEqual(totalCents, orderedIds)
        }
        SplitExpenseEntity.MODE_EXACT -> {
            val map = LinkedHashMap<String, Long>()
            for (m in members) {
                val c = AaSplitCalculator.parseNonNegativeYuanToCents(exactInputs[m.memberId]) ?: 0L
                if (c > 0L) map[m.memberId] = c
            }
            map
        }
        SplitExpenseEntity.MODE_WEIGHT -> {
            val weights = LinkedHashMap<String, Double>()
            for (m in members) {
                val w = weightInputs[m.memberId]?.trim()?.toDoubleOrNull() ?: 0.0
                if (w > 0.0) weights[m.memberId] = w
            }
            AaSplitCalculator.splitByWeights(totalCents, weights)
        }
        else -> emptyMap()
    }

    val exactSumCents = previewShares.values.sum()
    val exactDiffCents = totalCents - exactSumCents

    val dateTimeFormatter = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    val formattedDateTime = remember(expenseDateMillis) {
        dateTimeFormatter.format(Date(expenseDateMillis))
    }
    val dividerColor = MiuixTheme.colorScheme.outline.copy(alpha = 0.22f)
    val chipUnselectedBg = MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f)

    fun saveExpense() {
        val cents = AaSplitCalculator.parseYuanToCents(amountText)
        if (cents == null || cents <= 0L) {
            HapticUtils.reject(hostView)
            Toast.makeText(context, "请输入大于 0 的金额", Toast.LENGTH_SHORT).show()
            return
        }
        if (payerId.isBlank()) {
            HapticUtils.reject(hostView)
            Toast.makeText(context, "请选择买单人", Toast.LENGTH_SHORT).show()
            return
        }
        if (previewShares.isEmpty()) {
            HapticUtils.reject(hostView)
            Toast.makeText(context, "请至少选择 1 位分摊成员", Toast.LENGTH_SHORT).show()
            return
        }
        if (splitMode == SplitExpenseEntity.MODE_EXACT && exactSumCents != cents) {
            HapticUtils.reject(hostView)
            Toast.makeText(context, "各成员分摊金额之和必须等于总金额", Toast.LENGTH_SHORT).show()
            return
        }

        val finalCategory = if (selectedCategory == "自定义") {
            customCategoryText.trim().ifEmpty { "其他" }
        } else {
            selectedCategory.ifBlank { "其他" }
        }
        val finalSubCategory = if (selectedCategory == "自定义") "" else selectedSubCategory.trim()
        val finalTitle = titleText.trim().ifEmpty {
            if (finalSubCategory.isNotEmpty()) finalSubCategory else finalCategory
        }
        val sharesJson = AaSplitCalculator.serializeShares(previewShares)

        val entity = if (existingExpense != null) {
            SplitExpenseEntity().apply {
                expenseId = existingExpense.expenseId
                this.ledgerId = existingExpense.ledgerId
                totalAmount = cents
                title = finalTitle
                category = finalCategory
                subCategory = finalSubCategory
                note = noteText.trim()
                this.payerId = payerId
                this.splitMode = splitMode
                this.sharesJson = sharesJson
                expenseDate = expenseDateMillis
                updatedAt = System.currentTimeMillis()
                isDeleted = false
            }
        } else {
            SplitExpenseEntity(
                ledgerId,
                cents,
                finalTitle,
                finalCategory,
                noteText.trim(),
                payerId,
                splitMode,
                sharesJson,
                expenseDateMillis
            ).apply {
                subCategory = finalSubCategory
            }
        }

        HapticUtils.confirm(hostView)
        viewModel.upsertAaExpense(entity)
        Toast.makeText(
            context,
            if (isEditMode) "已更新 AA 账单" else "已记入 AA 账单",
            Toast.LENGTH_SHORT
        ).show()
        onFinish()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        MiuixAdaptiveScaffold(
            title = if (isEditMode) "编辑 AA 账单" else "记一笔 AA",
            onBack = onFinish,
            colorMode = colorMode,
            actions = {
                if (isEditMode && existingExpense != null) {
                    MiuixTopBarCircleButton(
                        imageVector = MiuixIcons.Regular.Delete,
                        contentDescription = "删除账单",
                        onClick = {
                            HapticUtils.tap(hostView)
                            showDeleteConfirm = true
                        },
                        modifier = Modifier.padding(end = MiuixTopBarActionEdgePadding)
                    )
                }
            }
        ) { paddingValues, listState ->
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = paddingValues.calculateTopPadding() + 10.dp,
                    bottom = paddingValues.calculateBottomPadding() + 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. 金额 + 项目名称 + 备注卡片
                item(key = "card_amount") {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (currency.isNotEmpty()) {
                                    Text(
                                        text = currency,
                                        fontSize = 28.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MiuixTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                BasicTextField(
                                    value = amountText,
                                    onValueChange = { amountText = sanitizeAaDecimal(it, 2) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    textStyle = TextStyle(
                                        fontSize = 30.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MiuixTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                    modifier = Modifier.weight(1f),
                                    decorationBox = { inner ->
                                        Box(contentAlignment = Alignment.CenterStart) {
                                            if (amountText.isEmpty()) {
                                                Text(
                                                    text = "0.00",
                                                    fontSize = 30.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.4f)
                                                )
                                            }
                                            inner()
                                        }
                                    }
                                )
                            }

                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                thickness = 0.5.dp,
                                color = dividerColor
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "项目",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.width(48.dp)
                                )
                                BasicTextField(
                                    value = titleText,
                                    onValueChange = { titleText = it.replace("\n", "").take(24) },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontSize = 14.5.sp,
                                        color = MiuixTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                    modifier = Modifier.weight(1f),
                                    decorationBox = { inner ->
                                        Box(contentAlignment = Alignment.CenterStart) {
                                            if (titleText.isEmpty()) {
                                                Text(
                                                    text = "例如：晚饭、油费、门票（留空自动用分类）",
                                                    fontSize = 14.sp,
                                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.55f)
                                                )
                                            }
                                            inner()
                                        }
                                    }
                                )
                            }

                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                thickness = 0.5.dp,
                                color = dividerColor
                            )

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
                                    modifier = Modifier.width(48.dp)
                                )
                                BasicTextField(
                                    value = noteText,
                                    onValueChange = { noteText = it.replace("\n", "").take(60) },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontSize = 14.5.sp,
                                        color = MiuixTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                    modifier = Modifier.weight(1f),
                                    decorationBox = { inner ->
                                        Box(contentAlignment = Alignment.CenterStart) {
                                            if (noteText.isEmpty()) {
                                                Text(
                                                    text = "添加备注（可选）",
                                                    fontSize = 14.sp,
                                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.55f)
                                                )
                                            }
                                            inner()
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // 2. 用户自定义一级 + 二级分类卡片
                item(key = "card_category") {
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
                                val badgeText = if (selectedSubCategory.isNotEmpty()) {
                                    "$selectedCategory · $selectedSubCategory"
                                } else {
                                    selectedCategory
                                }
                                Text(
                                    text = badgeText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }

                            // 一级分类 4 列网格
                            expenseCategories.chunked(4).forEach { rowCats ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowCats.forEach { cat ->
                                        val isSelected = selectedCategory == cat
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(36.dp)
                                                .clip(RoundedCornerShape(11.dp))
                                                .background(
                                                    if (isSelected) MiuixTheme.colorScheme.primary
                                                    else chipUnselectedBg
                                                )
                                                .clickable {
                                                    HapticUtils.tap(hostView)
                                                    if (selectedCategory != cat) {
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
                                                color = if (isSelected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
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

                            // 自定义分类输入
                            if (selectedCategory == "自定义") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(chipUnselectedBg)
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    BasicTextField(
                                        value = customCategoryText,
                                        onValueChange = { customCategoryText = it.replace("\n", "").take(12) },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontSize = 14.sp,
                                            color = MiuixTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                        modifier = Modifier.fillMaxWidth(),
                                        decorationBox = { inner ->
                                            Box(contentAlignment = Alignment.CenterStart) {
                                                if (customCategoryText.isEmpty()) {
                                                    Text(
                                                        text = "输入自定义分类名称",
                                                        fontSize = 14.sp,
                                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.55f)
                                                    )
                                                }
                                                inner()
                                            }
                                        }
                                    )
                                }
                            }

                            // 二级分类横向流式标签（匹配用户自定义二级分类）
                            if (currentSubCategories.isNotEmpty()) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 2.dp),
                                    thickness = 0.5.dp,
                                    color = dividerColor
                                )
                                Text(
                                    text = "$selectedCategory · 二级分类",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                )
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val noneSelected = selectedSubCategory.isEmpty()
                                    SubCatPill(
                                        text = "不选",
                                        selected = noneSelected,
                                        unselectedBg = chipUnselectedBg,
                                        onClick = {
                                            HapticUtils.tap(hostView)
                                            selectedSubCategory = ""
                                        }
                                    )
                                    currentSubCategories.forEach { sub ->
                                        SubCatPill(
                                            text = sub,
                                            selected = selectedSubCategory == sub,
                                            unselectedBg = chipUnselectedBg,
                                            onClick = {
                                                HapticUtils.tap(hostView)
                                                selectedSubCategory = if (selectedSubCategory == sub) "" else sub
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. 买单人 & 日期时间卡片
                item(key = "card_payer_date") {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "谁买的单",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    members.forEach { m ->
                                        val isPayer = payerId == m.memberId
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (isPayer) MiuixTheme.colorScheme.primary
                                                    else chipUnselectedBg
                                                )
                                                .clickable {
                                                    HapticUtils.tap(hostView)
                                                    payerId = m.memberId
                                                }
                                                .padding(horizontal = 14.dp, vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = m.nickname.ifBlank { "成员" },
                                                fontSize = 13.5.sp,
                                                fontWeight = if (isPayer) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (isPayer) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                thickness = 0.5.dp,
                                color = dividerColor
                            )

                            SuperArrow(
                                title = "消费时间",
                                endActions = {
                                    Text(
                                        text = formattedDateTime,
                                        fontSize = 14.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                },
                                onClick = {
                                    val cal = Calendar.getInstance().apply { timeInMillis = expenseDateMillis }
                                    MiuixDatePickerHelper.showDatePicker(
                                        context,
                                        cal.get(Calendar.YEAR),
                                        cal.get(Calendar.MONTH) + 1,
                                        cal.get(Calendar.DAY_OF_MONTH)
                                    ) { y, m, d ->
                                        cal.set(Calendar.YEAR, y)
                                        cal.set(Calendar.MONTH, m - 1)
                                        cal.set(Calendar.DAY_OF_MONTH, d)
                                        expenseDateMillis = cal.timeInMillis
                                        MiuixDatePickerHelper.showTimePicker(
                                            context,
                                            cal.get(Calendar.HOUR_OF_DAY),
                                            cal.get(Calendar.MINUTE)
                                        ) { h, min ->
                                            cal.set(Calendar.HOUR_OF_DAY, h)
                                            cal.set(Calendar.MINUTE, min)
                                            expenseDateMillis = cal.timeInMillis
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                // 4. 分摊方式 & 参与人员明细卡片
                item(key = "card_split") {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // 分摊方式切换栏
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    SplitExpenseEntity.MODE_EQUAL to "均摊",
                                    SplitExpenseEntity.MODE_EXACT to "按金额",
                                    SplitExpenseEntity.MODE_WEIGHT to "按权重"
                                ).forEach { (modeVal, label) ->
                                    val active = splitMode == modeVal
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (active) MiuixTheme.colorScheme.primary
                                                else chipUnselectedBg
                                            )
                                            .clickable {
                                                HapticUtils.tap(hostView)
                                                splitMode = modeVal
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 13.5.sp,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (active) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            // 参与成员小标题 + 快捷辅助操作
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "参与人员与分摊 (${previewShares.size}/${members.size})",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                when (splitMode) {
                                    SplitExpenseEntity.MODE_EQUAL -> {
                                        val allSelected = selectedMemberIds.size == members.size && members.isNotEmpty()
                                        Text(
                                            text = if (allSelected) "取消全选" else "全选",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    HapticUtils.tap(hostView)
                                                    selectedMemberIds = if (allSelected) {
                                                        emptySet()
                                                    } else {
                                                        members.map { it.memberId }.toSet()
                                                    }
                                                }
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    SplitExpenseEntity.MODE_EXACT -> {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (totalCents > 0L) {
                                                val diffLabel = when {
                                                    exactDiffCents == 0L -> "已分完"
                                                    exactDiffCents > 0L -> "剩 $currency${AaSplitCalculator.formatCents(exactDiffCents)}"
                                                    else -> "超 $currency${AaSplitCalculator.formatCents(-exactDiffCents)}"
                                                }
                                                Text(
                                                    text = diffLabel,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = if (exactDiffCents == 0L) AA_GREEN else AA_ORANGE
                                                )
                                                Text(
                                                    text = "均分填入",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MiuixTheme.colorScheme.primary,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                                        .clickable {
                                                            HapticUtils.tap(hostView)
                                                            val eq = AaSplitCalculator.splitEqual(
                                                                totalCents,
                                                                members.map { it.memberId }
                                                            )
                                                            exactInputs = members.associate { m ->
                                                                val c = eq[m.memberId] ?: 0L
                                                                m.memberId to if (c > 0L) AaSplitCalculator.formatCentsFixed(c) else ""
                                                            }
                                                        }
                                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                    SplitExpenseEntity.MODE_WEIGHT -> {
                                        Text(
                                            text = "重置为 1 份",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    HapticUtils.tap(hostView)
                                                    weightInputs = members.associate { it.memberId to "1" }
                                                }
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            // 成员列表行
                            members.forEach { m ->
                                val mid = m.memberId
                                val shareCents = previewShares[mid] ?: 0L
                                when (splitMode) {
                                    SplitExpenseEntity.MODE_EQUAL -> {
                                        val checked = selectedMemberIds.contains(mid)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(
                                                    if (checked) MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
                                                    else chipUnselectedBg
                                                )
                                                .border(
                                                    width = if (checked) 1.dp else 0.dp,
                                                    color = if (checked) MiuixTheme.colorScheme.primary.copy(alpha = 0.35f) else Color.Transparent,
                                                    shape = RoundedCornerShape(12.dp)
                                                )
                                                .clickable {
                                                    HapticUtils.tap(hostView)
                                                    selectedMemberIds = if (checked) {
                                                        selectedMemberIds - mid
                                                    } else {
                                                        selectedMemberIds + mid
                                                    }
                                                }
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(20.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            if (checked) MiuixTheme.colorScheme.primary
                                                            else Color.Transparent
                                                        )
                                                        .border(
                                                            width = 1.5.dp,
                                                            color = if (checked) MiuixTheme.colorScheme.primary
                                                            else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f),
                                                            shape = CircleShape
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (checked) {
                                                        Text(
                                                            text = "✓",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MiuixTheme.colorScheme.onPrimary
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = m.nickname.ifBlank { "成员" },
                                                    fontSize = 15.sp,
                                                    fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = MiuixTheme.colorScheme.onSurface
                                                )
                                            }
                                            Text(
                                                text = if (checked) {
                                                    if (totalCents > 0L) "$currency${AaSplitCalculator.formatCents(shareCents)}"
                                                    else "已参与"
                                                } else {
                                                    "不参与"
                                                },
                                                fontSize = 14.sp,
                                                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (checked) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            )
                                        }
                                    }
                                    SplitExpenseEntity.MODE_EXACT -> {
                                        val valStr = exactInputs[mid] ?: ""
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(chipUnselectedBg)
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = m.nickname.ifBlank { "成员" },
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MiuixTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Row(
                                                modifier = Modifier
                                                    .width(126.dp)
                                                    .clip(RoundedCornerShape(9.dp))
                                                    .background(MiuixTheme.colorScheme.surface)
                                                    .border(
                                                        width = 1.dp,
                                                        color = dividerColor,
                                                        shape = RoundedCornerShape(9.dp)
                                                    )
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (currency.isNotEmpty()) {
                                                    Text(
                                                        text = currency,
                                                        fontSize = 13.sp,
                                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                }
                                                BasicTextField(
                                                    value = valStr,
                                                    onValueChange = { input ->
                                                        exactInputs = exactInputs + (mid to sanitizeAaDecimal(input, 2))
                                                    },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    textStyle = TextStyle(
                                                        fontSize = 14.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MiuixTheme.colorScheme.onSurface,
                                                        textAlign = TextAlign.End
                                                    ),
                                                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                                    modifier = Modifier.weight(1f),
                                                    decorationBox = { inner ->
                                                        Box(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            contentAlignment = Alignment.CenterEnd
                                                        ) {
                                                            if (valStr.isEmpty()) {
                                                                Text(
                                                                    text = "0.00",
                                                                    fontSize = 14.sp,
                                                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f)
                                                                )
                                                            }
                                                            inner()
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    SplitExpenseEntity.MODE_WEIGHT -> {
                                        val wStr = weightInputs[mid] ?: "1"
                                        val wNum = wStr.trim().toDoubleOrNull() ?: 0.0
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(chipUnselectedBg)
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = m.nickname.ifBlank { "成员" },
                                                    fontSize = 14.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MiuixTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (shareCents > 0L) "应摊 $currency${AaSplitCalculator.formatCents(shareCents)}" else "不参与",
                                                    fontSize = 12.sp,
                                                    color = if (shareCents > 0L) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
                                                )
                                            }
                                            // 减一份
                                            Box(
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .clip(CircleShape)
                                                    .background(MiuixTheme.colorScheme.surface)
                                                    .clickable {
                                                        HapticUtils.tap(hostView)
                                                        val next = (wNum - 1.0).coerceAtLeast(0.0)
                                                        val formatted = if (next % 1.0 == 0.0) next.toInt().toString() else next.toString()
                                                        weightInputs = weightInputs + (mid to formatted)
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "−",
                                                    fontSize = 16.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MiuixTheme.colorScheme.onSurface
                                                )
                                            }
                                            // 权重输入
                                            Box(
                                                modifier = Modifier
                                                    .width(54.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(MiuixTheme.colorScheme.surface)
                                                    .border(1.dp, dividerColor, RoundedCornerShape(8.dp))
                                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                BasicTextField(
                                                    value = wStr,
                                                    onValueChange = { input ->
                                                        weightInputs = weightInputs + (mid to sanitizeAaDecimal(input, 1))
                                                    },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    textStyle = TextStyle(
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MiuixTheme.colorScheme.onSurface,
                                                        textAlign = TextAlign.Center
                                                    ),
                                                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                            // 加一份
                                            Box(
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .clip(CircleShape)
                                                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f))
                                                    .clickable {
                                                        HapticUtils.tap(hostView)
                                                        val next = wNum + 1.0
                                                        val formatted = if (next % 1.0 == 0.0) next.toInt().toString() else next.toString()
                                                        weightInputs = weightInputs + (mid to formatted)
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "+",
                                                    fontSize = 16.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MiuixTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 5. 底部保存按钮
                item(key = "card_save_btn") {
                    TextButton(
                        text = if (isEditMode) "保存修改" else "保存 AA 账单",
                        onClick = { saveExpense() },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    )
                }
            }
            // 删除确认弹窗（原生 Miuix WindowDialog + 自定义壁纸实时毛玻璃）
            WindowDialog(
                show = showDeleteConfirm && existingExpense != null,
                title = "删除 AA 账单",
                summary = "确定要删除这笔 AA 账单吗？删除后将从行程结算中移除。",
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
                        text = "确认删除",
                        onClick = {
                            val target = existingExpense ?: return@TextButton
                            HapticUtils.confirm(hostView)
                            viewModel.softDeleteAaExpense(target.expenseId)
                            Toast.makeText(context, "已删除账单", Toast.LENGTH_SHORT).show()
                            showDeleteConfirm = false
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
}

@Composable
private fun SubCatPill(
    text: String,
    selected: Boolean,
    unselectedBg: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) MiuixTheme.colorScheme.primary else unselectedBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}
