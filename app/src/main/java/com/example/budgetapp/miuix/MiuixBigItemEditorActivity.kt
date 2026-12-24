package com.example.budgetapp.miuix

import android.app.Activity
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.BigItem
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 「我的大件」新建 / 编辑 / 退役 / 转卖独立页面（对齐「记一笔」Miuix 视觉语言）：
 * 顶部状态分段栏 + Hero 金额/名称/日期/备注一体卡 + 分类胶囊网格卡 + 预期周期/回血选项卡 + 底部玻璃操作栏。
 */
class MiuixBigItemEditorActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_ITEM_ID = "extra_big_item_id"

        @JvmStatic
        fun startForNew(context: Context) {
            context.startActivity(Intent(context, MiuixBigItemEditorActivity::class.java))
        }

        @JvmStatic
        fun startForNewFromBounds(context: Context, bounds: CardSourceBounds?) {
            val intent = Intent(context, MiuixBigItemEditorActivity::class.java).apply {
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            if (bounds != null && context is Activity) {
                CardSourceBounds.disableActivityTransition(context, isOpen = true)
            }
        }

        @JvmStatic
        fun startForEdit(context: Context, itemId: Int) {
            val intent = Intent(context, MiuixBigItemEditorActivity::class.java).apply {
                putExtra(EXTRA_ITEM_ID, itemId)
            }
            context.startActivity(intent)
        }

        fun startForEditFromBounds(context: Context, itemId: Int, bounds: CardSourceBounds?) {
            val intent = Intent(context, MiuixBigItemEditorActivity::class.java).apply {
                putExtra(EXTRA_ITEM_ID, itemId)
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            if (bounds != null && context is Activity) {
                CardSourceBounds.disableActivityTransition(context, isOpen = true)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)
        val itemId = intent.getIntExtra(EXTRA_ITEM_ID, -1)
        val viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val sourceBounds = CardSourceBounds.readFromIntent(intent)
        CardSourceBounds.disableActivityTransition(this, isOpen = true)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    finish()
                    CardSourceBounds.disableActivityTransition(this@MiuixBigItemEditorActivity, isOpen = false)
                }
            ) { controller ->
                MiuixBigItemEditorScreen(
                    itemId = itemId,
                    viewModel = viewModel,
                    onFinish = { controller.dismiss() }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MiuixBigItemEditorScreen(
    itemId: Int,
    viewModel: FinanceViewModel,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val isEdit = itemId > 0
    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd", Locale.CHINA) }
    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val showCurrency = remember { prefs.getBoolean("enable_currency", false) }
    val defaultSymbol = remember { prefs.getString("default_currency_symbol", "¥") ?: "¥" }
    val sym = if (showCurrency) defaultSymbol else ""

    val isSubCategoryEnabled = remember { CategoryManager.isSubCategoryEnabled(context) }
    val categories = remember {
        val raw = CategoryManager.getExpenseCategories(context)
        if (raw.isEmpty()) listOf("餐饮", "购物", "交通", "居家", "数码", "自定义") else raw
    }

    var existingItem by remember { mutableStateOf<BigItem?>(null) }
    var name by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(categories.firstOrNull { it != "自定义" } ?: "购物") }
    var selectedSubCategory by remember { mutableStateOf("") }
    var customCategoryText by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var purchaseDate by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var expectedMonthsText by remember { mutableStateOf("") }
    var status by remember { mutableIntStateOf(BigItem.STATUS_ACTIVE) }
    var retireDate by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var resalePriceText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(itemId) {
        if (itemId > 0) {
            val loaded = withContext(Dispatchers.IO) {
                AppDatabase.getDatabase(context).bigItemDao().getByIdSync(itemId)
            }
            if (loaded != null) {
                existingItem = loaded
                name = loaded.name.orEmpty()
                if (!loaded.category.isNullOrBlank()) {
                    if (categories.contains(loaded.category)) {
                        selectedCategory = loaded.category
                    } else if (categories.contains("自定义")) {
                        selectedCategory = "自定义"
                        customCategoryText = loaded.category
                    } else {
                        selectedCategory = loaded.category
                    }
                }
                selectedSubCategory = loaded.subCategory.orEmpty()
                priceText = String.format(Locale.US, "%.2f", loaded.purchasePrice)
                purchaseDate = if (loaded.purchaseDate > 0L) loaded.purchaseDate else System.currentTimeMillis()
                expectedMonthsText = if (loaded.expectedMonths > 0) loaded.expectedMonths.toString() else ""
                status = loaded.status
                retireDate = if (loaded.retireDate > 0L) loaded.retireDate else System.currentTimeMillis()
                resalePriceText = if (loaded.resalePrice > 0.004) String.format(Locale.US, "%.2f", loaded.resalePrice) else ""
                note = loaded.note.orEmpty()
            }
        }
    }

    // 实时预览日均成本
    val previewDailyCost = remember(priceText, purchaseDate, status, retireDate, resalePriceText) {
        val p = priceText.trim().toDoubleOrNull() ?: 0.0
        if (p <= 0.0) 0.0
        else {
            val temp = BigItem().apply {
                purchasePrice = p
                this.purchaseDate = purchaseDate
                this.status = status
                this.retireDate = if (status != BigItem.STATUS_ACTIVE) retireDate else 0L
                this.resalePrice = if (status == BigItem.STATUS_RESOLD) (resalePriceText.trim().toDoubleOrNull() ?: 0.0) else 0.0
            }
            temp.dailyCost
        }
    }

    fun pickDate(initialMs: Long, onPicked: (Long) -> Unit) {
        val cal = Calendar.getInstance().apply { timeInMillis = initialMs }
        MiuixDatePickerHelper.showDatePicker(
            context,
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        ) { y, m, d ->
            val picked = Calendar.getInstance().apply { set(y, m - 1, d, 12, 0, 0) }
            onPicked(picked.timeInMillis)
        }
    }

    fun sanitizeDecimal(raw: String): String {
        val sb = StringBuilder()
        var hasDot = false
        var decimals = 0
        for (c in raw) {
            when {
                c.isDigit() -> {
                    if (hasDot) {
                        if (decimals < 2) {
                            sb.append(c)
                            decimals++
                        }
                    } else {
                        sb.append(c)
                    }
                }
                c == '.' && !hasDot -> {
                    if (sb.isEmpty()) sb.append('0')
                    sb.append('.')
                    hasDot = true
                }
            }
        }
        return sb.toString()
    }

    fun saveItem() {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            Toast.makeText(context, "请输入大件名称", Toast.LENGTH_SHORT).show()
            return
        }
        val price = priceText.trim().toDoubleOrNull()
        if (price == null || price <= 0.0) {
            Toast.makeText(context, "请输入有效的购入价格", Toast.LENGTH_SHORT).show()
            return
        }
        val expMonths = expectedMonthsText.trim().toIntOrNull()?.coerceIn(0, 240) ?: 0
        val resale = if (status == BigItem.STATUS_RESOLD) {
            (resalePriceText.trim().toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
        } else 0.0

        val finalCategory = if (selectedCategory == "自定义") {
            customCategoryText.trim().ifEmpty { "其他" }
        } else {
            selectedCategory
        }
        val item = (existingItem ?: BigItem()).apply {
            this.name = trimmedName
            this.category = finalCategory
            this.subCategory = if (selectedCategory == "自定义") "" else selectedSubCategory
            this.purchasePrice = price
            this.purchaseDate = purchaseDate
            this.expectedMonths = expMonths
            this.status = status
            this.retireDate = if (status != BigItem.STATUS_ACTIVE) retireDate else 0L
            this.resalePrice = resale
            this.note = note.trim()
        }

        HapticUtils.confirm(hostView)
        if (isEdit && existingItem != null) {
            viewModel.updateBigItem(item)
            Toast.makeText(context, "已更新大件", Toast.LENGTH_SHORT).show()
        } else {
            viewModel.insertBigItem(item)
            Toast.makeText(context, "已添加到我的大件", Toast.LENGTH_SHORT).show()
        }
        onFinish()
    }

    MiuixAdaptiveScaffold(
        title = if (isEdit) "编辑大件" else "添加大件",
        onBack = onFinish
    ) { paddingValues, listState ->
        val dividerColor = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f)
        val chipUnselectedBg = MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f)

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
            // 1. 顶部服役状态分段栏（对齐记一笔顶部 Type 分段栏）
            item {
                MiuixSlidingTabRow(
                    tabs = listOf("服役中", "已退役", "已转卖"),
                    selectedTabIndex = status.coerceIn(0, 2),
                    onTabSelected = { idx ->
                        HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                        status = idx
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 2. Hero 卡片：大号购入价 + 内联名称/购入日期 + 内联备注（对齐记一笔 Hero 卡片）
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // 购入价格输入行
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showCurrency) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(chipUnselectedBg)
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = defaultSymbol,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                            }
                            BasicTextField(
                                value = priceText,
                                onValueChange = { priceText = sanitizeDecimal(it) },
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
                                        if (priceText.isEmpty()) {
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
                            if (previewDailyCost > 0.004) {
                                Text(
                                    text = String.format(Locale.CHINA, "%s%.2f/天", sym, previewDailyCost),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = dividerColor
                        )

                        // 内联名称 + 购入日期胶囊
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "名称",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.width(42.dp)
                            )
                            BasicTextField(
                                value = name,
                                onValueChange = { name = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                modifier = Modifier.weight(1f),
                                decorationBox = { innerTextField ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (name.isEmpty()) {
                                            Text(
                                                text = "如 MacBook Pro、健身年卡",
                                                fontSize = 14.5.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        innerTextField()
                                    }
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = dateFmt.format(Date(purchaseDate)),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(chipUnselectedBg)
                                    .clickable {
                                        HapticUtils.tap(hostView)
                                        pickDate(purchaseDate) { purchaseDate = it }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = dividerColor
                        )

                        // 内联备注输入行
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
                                value = note,
                                onValueChange = { note = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontSize = 14.5.sp,
                                    color = MiuixTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                modifier = Modifier.weight(1f),
                                decorationBox = { innerTextField ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (note.isEmpty()) {
                                            Text(
                                                text = "购入渠道、保修期等（可选）",
                                                fontSize = 14.5.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f)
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

            // 3. 分类选择卡片（与用户设置的一级/二级分类完全同步，点击一级内联展开二级胶囊）
            item {
                val inlineSubCategories = remember(isSubCategoryEnabled, selectedCategory) {
                    if (isSubCategoryEnabled && selectedCategory.isNotBlank() && selectedCategory != "自定义") {
                        CategoryManager.getSubCategories(context, selectedCategory)
                    } else {
                        emptyList()
                    }
                }
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, end = 4.dp, bottom = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "分类",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            if (selectedSubCategory.isNotBlank()) {
                                Text(
                                    text = "$selectedCategory · $selectedSubCategory",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.primary
                                )
                            }
                        }
                        val displayCats = remember(categories, selectedCategory) {
                            if (selectedCategory.isNotBlank() && selectedCategory != "自定义" && !categories.contains(selectedCategory)) {
                                listOf(selectedCategory) + categories
                            } else categories
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            displayCats.forEach { cat ->
                                val selected = cat == selectedCategory
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) MiuixTheme.colorScheme.primary else chipUnselectedBg)
                                        .clickable {
                                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                            if (selectedCategory != cat) {
                                                selectedCategory = cat
                                                selectedSubCategory = ""
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = cat,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) Color.White else MiuixTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        if (selectedCategory == "自定义") {
                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                            Spacer(modifier = Modifier.height(10.dp))
                            BasicTextField(
                                value = customCategoryText,
                                onValueChange = { customCategoryText = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(chipUnselectedBg)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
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

                        if (inlineSubCategories.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "二级分类（可选）",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                inlineSubCategories.forEach { sub ->
                                    val subSelected = sub == selectedSubCategory
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(
                                                if (subSelected) MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                else chipUnselectedBg
                                            )
                                            .clickable {
                                                HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                                selectedSubCategory = if (subSelected) "" else sub
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = sub,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (subSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (subSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. 预期周期 / 退役与转卖选项卡
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // 预期使用月数
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "预期周期",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                BasicTextField(
                                    value = expectedMonthsText,
                                    onValueChange = { raw -> expectedMonthsText = raw.filter { it.isDigit() }.take(3) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    textStyle = TextStyle(
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.primary
                                    ),
                                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .width(86.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(chipUnselectedBg)
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    decorationBox = { inner ->
                                        Box(contentAlignment = Alignment.CenterEnd) {
                                            if (expectedMonthsText.isEmpty()) {
                                                Text(
                                                    text = "不设期限",
                                                    fontSize = 13.sp,
                                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.6f)
                                                )
                                            }
                                            inner()
                                        }
                                    }
                                )
                                if (expectedMonthsText.isNotEmpty()) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "个月",
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("12" to "1年", "24" to "2年", "36" to "3年", "48" to "4年", "" to "不设").forEach { (v, label) ->
                                    val selected = expectedMonthsText == v
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(
                                                if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                else chipUnselectedBg
                                            )
                                            .clickable {
                                                HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                                expectedMonthsText = v
                                            }
                                            .padding(vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        if (status == BigItem.STATUS_RESOLD) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                thickness = 0.5.dp,
                                color = dividerColor
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "转卖回血",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.width(72.dp)
                                )
                                BasicTextField(
                                    value = resalePriceText,
                                    onValueChange = { resalePriceText = sanitizeDecimal(it) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    textStyle = TextStyle(
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.primary
                                    ),
                                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                    modifier = Modifier.weight(1f),
                                    decorationBox = { inner ->
                                        Box(contentAlignment = Alignment.CenterStart) {
                                            if (resalePriceText.isEmpty()) {
                                                Text(
                                                    text = "输入转卖金额（自动扣减净成本）",
                                                    fontSize = 14.sp,
                                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f)
                                                )
                                            }
                                            inner()
                                        }
                                    }
                                )
                            }
                        }

                        if (status != BigItem.STATUS_ACTIVE) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                thickness = 0.5.dp,
                                color = dividerColor
                            )
                            SuperArrow(
                                title = if (status == BigItem.STATUS_RESOLD) "转卖日期" else "退役日期",
                                summary = dateFmt.format(Date(retireDate)),
                                onClick = { pickDate(retireDate) { retireDate = it } }
                            )
                        }

                        val linkedTxId = existingItem?.linkedTransactionId ?: 0
                        if (linkedTxId > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                thickness = 0.5.dp,
                                color = dividerColor
                            )
                            SuperArrow(
                                title = "查看关联原账单",
                                summary = "跳转编辑或查看该笔消费记录",
                                onClick = { MiuixRecordEditorActivity.startForEdit(context, linkedTxId) }
                            )
                        }
                    }
                }
            }

            // 5. 底部操作按钮（对齐记一笔）
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MiuixGlassTextButton(
                        text = if (isEdit) "保存修改" else "保 存",
                        primary = true,
                        onClick = { saveItem() },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isEdit && existingItem != null) {
                        MiuixGlassTextButton(
                            text = "删除大件",
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        WindowDialog(
            show = showDeleteConfirm,
            title = "删除大件",
            summary = "确定要删除「${name.ifBlank { "该大件" }}」吗？仅删除大件卡片，不会影响原消费账单。",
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
                        val target = existingItem
                        if (target != null) {
                            viewModel.deleteBigItem(target)
                            Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
                        }
                        showDeleteConfirm = false
                        onFinish()
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
