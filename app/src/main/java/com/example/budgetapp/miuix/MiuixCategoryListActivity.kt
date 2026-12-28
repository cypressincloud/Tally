package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Date
import java.util.Locale

/**
 * Full-screen Miuix page opened when tapping a slice on StatsFragment's expense/income pie chart.
 */
class MiuixCategoryListActivity : ComponentActivity() {

    private lateinit var viewModel: FinanceViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixViewStyler.applySystemBars(this)

        viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val category = intent.getStringExtra(EXTRA_CATEGORY) ?: ""
        val mergedCategories = intent.getStringArrayListExtra(EXTRA_CATEGORIES)?.toList().orEmpty()
        val type = intent.getIntExtra(EXTRA_TYPE, 0)
        val timeMode = intent.getIntExtra(EXTRA_TIME_MODE, 1)
        val epochDay = intent.getLongExtra(EXTRA_EPOCH_DAY, LocalDate.now().toEpochDay())
        val selectedDate = LocalDate.ofEpochDay(epochDay)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    finish()
                    CardSourceBounds.disableActivityTransition(this, isOpen = false)
                }
            ) { controller ->
                MiuixCategoryListScreen(
                    category = category,
                    mergedCategories = mergedCategories,
                    type = type,
                    timeMode = timeMode,
                    selectedDate = selectedDate,
                    viewModel = viewModel,
                    onBack = { controller.dismiss() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_CATEGORY = "extra_category"
        const val EXTRA_CATEGORIES = "extra_categories"
        const val EXTRA_TYPE = "extra_type"
        const val EXTRA_TIME_MODE = "extra_time_mode"
        const val EXTRA_EPOCH_DAY = "extra_epoch_day"

        private fun findActivity(context: Context?): android.app.Activity? {
            var cur = context
            while (cur is android.content.ContextWrapper) {
                if (cur is android.app.Activity) return cur
                cur = cur.baseContext
            }
            return cur as? android.app.Activity
        }

        @JvmStatic
        @JvmOverloads
        fun start(
            context: Context,
            category: String,
            type: Int,
            timeMode: Int,
            selectedDate: LocalDate,
            mergedCategories: ArrayList<String>? = null
        ) {
            startFromBounds(context, category, type, timeMode, selectedDate, mergedCategories, null)
        }

        @JvmStatic
        @JvmOverloads
        fun startFromBounds(
            context: Context,
            category: String,
            type: Int,
            timeMode: Int,
            selectedDate: LocalDate,
            mergedCategories: ArrayList<String>? = null,
            bounds: CardSourceBounds? = null
        ) {
            val intent = Intent(context, MiuixCategoryListActivity::class.java).apply {
                putExtra(EXTRA_CATEGORY, category)
                if (!mergedCategories.isNullOrEmpty()) {
                    putStringArrayListExtra(EXTRA_CATEGORIES, mergedCategories)
                }
                putExtra(EXTRA_TYPE, type)
                putExtra(EXTRA_TIME_MODE, timeMode)
                putExtra(EXTRA_EPOCH_DAY, selectedDate.toEpochDay())
                bounds?.writeToIntent(this)
            }
            context.startActivity(intent)
            findActivity(context)?.let { act ->
                CardSourceBounds.disableActivityTransition(act, isOpen = true)
            }
        }
    }
}

@Composable
private fun MiuixCategoryListScreen(
    category: String,
    mergedCategories: List<String>,
    type: Int,
    timeMode: Int,
    selectedDate: LocalDate,
    viewModel: FinanceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val assetMap = remember(allAssets) { allAssets.associateBy { it.id } }

    val (startDate, endDate, dateRangeStr) = remember(timeMode, selectedDate) {
        when (timeMode) {
            0 -> {
                val s = LocalDate.of(selectedDate.year, 1, 1)
                val e = LocalDate.of(selectedDate.year, 12, 31)
                Triple(s, e, selectedDate.format(DateTimeFormatter.ofPattern("yyyy年")))
            }
            1 -> {
                val s = selectedDate.withDayOfMonth(1)
                val e = selectedDate.withDayOfMonth(selectedDate.lengthOfMonth())
                Triple(s, e, selectedDate.format(DateTimeFormatter.ofPattern("yyyy年MM月")))
            }
            else -> {
                val s = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val e = selectedDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                val fmt = DateTimeFormatter.ofPattern("M.d")
                Triple(s, e, "${s.format(fmt)} - ${e.format(fmt)}")
            }
        }
    }

    val rangeTransactionsLive = remember(startDate, endDate) {
        val zone = ZoneId.systemDefault()
        val startMs = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = endDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        viewModel.observeTransactionsInRange(startMs, endMs)
    }
    val allTransactions by rangeTransactionsLive.observeAsState(emptyList())

    val isMergedOther = mergedCategories.isNotEmpty()
    val mergedCategorySet = remember(mergedCategories) { mergedCategories.toSet() }

    val baseList = remember(allTransactions, category, mergedCategorySet, type, startDate, endDate) {
        val zone = ZoneId.systemDefault()
        allTransactions.filter { tx ->
            if (tx.type != type) return@filter false
            if (tx.category == "资产互转") return@filter false
            if (tx.effectiveAmount <= 0.0) return@filter false
            val txCat = tx.category?.takeIf { it.isNotBlank() } ?: "其他"
            val catMatched = if (mergedCategorySet.isNotEmpty()) {
                txCat in mergedCategorySet
            } else {
                txCat == category
            }
            if (!catMatched) return@filter false
            val txDate = Instant.ofEpochMilli(tx.date).atZone(zone).toLocalDate()
            !txDate.isBefore(startDate) && !txDate.isAfter(endDate)
        }.sortedByDescending { it.date }
    }

    val filterChips = remember(baseList, isMergedOther) {
        if (isMergedOther) {
            baseList.mapNotNull { it.category?.takeIf { s -> s.isNotBlank() } }.distinct()
        } else {
            baseList.mapNotNull { it.subCategory?.takeIf { s -> s.isNotBlank() } }.distinct()
        }
    }
    var selectedFilter by remember { mutableStateOf<String?>(null) }

    val filteredList = remember(baseList, selectedFilter, isMergedOther) {
        val sel = selectedFilter
        if (sel == null) baseList
        else if (isMergedOther) baseList.filter { it.category == sel }
        else baseList.filter { it.subCategory == sel }
    }

    val totalAmount = remember(filteredList) { filteredList.sumOf { it.effectiveAmount } }
    val avgAmount = remember(filteredList, totalAmount) {
        if (filteredList.isEmpty()) 0.0 else totalAmount / filteredList.size
    }

    val appPrefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val enableCurrency = remember { appPrefs.getBoolean("enable_currency", false) }
    val defaultCurrencySymbol = remember { appPrefs.getString("default_currency_symbol", "¥") ?: "¥" }
    val summarySym = if (enableCurrency) defaultCurrencySymbol else ""

    val accentColor = if (type == 1) FinanceColors.incomeRed else FinanceColors.expenseGreen
    val typeLabel = if (type == 1) "收入清单" else "消费清单"
    val amountPrefix = if (type == 1) "+" else "-"

    MiuixAdaptiveScaffold(
        title = "$category · $typeLabel",
        onBack = onBack
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Summary Card
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "$dateRangeStr · $category",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Text(
                                text = "共 ${filteredList.size} 笔",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                        Text(
                            text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                            else String.format(Locale.CHINA, "%s%s%.2f", amountPrefix, summarySym, totalAmount),
                            fontSize = 30.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accentColor,
                            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isMasked) "笔均 ****"
                            else String.format(Locale.CHINA, "笔均 %s%.2f", summarySym, avgAmount),
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            // 2. Sub-category / merged-category filter chips (when present)
            if (filterChips.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SubCategoryChip(
                            label = "全部",
                            selected = selectedFilter == null,
                            onClick = {
                                com.example.budgetapp.util.HapticUtils.tap(hostView)
                                selectedFilter = null
                            }
                        )
                        filterChips.forEach { chip ->
                            SubCategoryChip(
                                label = chip,
                                selected = selectedFilter == chip,
                                onClick = {
                                    com.example.budgetapp.util.HapticUtils.tap(hostView)
                                    selectedFilter = if (selectedFilter == chip) null else chip
                                }
                            )
                        }
                    }
                }
            }

            // 3. Transaction list
            item {
                SmallTitle(text = if (type == 1) "收入明细" else "消费明细")
                if (filteredList.isEmpty()) {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp, horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "该分类下暂无记录",
                                fontSize = 15.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                } else {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        filteredList.forEachIndexed { idx, tx ->
                            val rowSym = if (enableCurrency) {
                                if (!tx.currencySymbol.isNullOrEmpty()) tx.currencySymbol else defaultCurrencySymbol
                            } else {
                                ""
                            }
                            CategoryBillRow(
                                tx = tx,
                                asset = assetMap[tx.assetId],
                                currencySymbol = rowSym,
                                amountPrefix = amountPrefix,
                                amountColor = accentColor,
                                onClick = { bounds ->
                                    MiuixRecordEditorActivity.startForEditFromBounds(context, tx.id, bounds)
                                }
                            )
                            if (idx < filteredList.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubCategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    val isDark = ThemeConfig.isMiuixEffectiveDark(context)

    val chipModifier = if (isCustomBg) {
        val baseColor = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainer
        val alphaInt = if (selected) 204 else if (isDark) 132 else 156
        val borderCol = if (selected) Color.White.copy(alpha = if (isDark) 0.28f else 0.65f) else null
        Modifier
            .miuixLiveGlass(
                cornerRadius = 14.dp,
                tintBaseColor = baseColor,
                tintAlpha = alphaInt,
                borderColor = borderCol,
                blurRadiusDp = 22f
            )
            .clip(RoundedCornerShape(14.dp))
    } else {
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.surfaceContainer
            )
    }

    Box(
        modifier = chipModifier
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun CategoryBillRow(
    tx: Transaction,
    asset: AssetAccount?,
    currencySymbol: String,
    amountPrefix: String,
    amountColor: Color,
    onClick: (CardSourceBounds?) -> Unit
) {
    var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val dateTimeText = remember(tx.date) {
        SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(tx.date))
    }
    val symbol = currencySymbol
    val cleanedNote = remember(tx.remark, tx.note) {
        val raw = when {
            !tx.remark.isNullOrBlank() -> tx.remark.trim()
            !tx.note.isNullOrBlank() -> tx.note.trim()
            else -> ""
        }
        raw.replace(Regex("^(?:\\d{4}[-/])?\\d{1,2}[-/]\\d{1,2}\\s+\\d{1,2}:\\d{2}(?::\\d{2})?\\s*"), "").trim()
    }
    val subtitleParts = buildList {
        add(dateTimeText)
        if (cleanedNote.isNotEmpty()) add(cleanedNote)
    }

    val hostView = androidx.compose.ui.platform.LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { rowCoords = it }
            .clickable { onClick(CardSourceBounds.fromLayoutCoordinates(rowCoords, 16f, hostView)) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = tx.category ?: "未分类",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!tx.subCategory.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tx.subCategory,
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MiuixTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            if (subtitleParts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitleParts.joinToString(" · "),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
            Text(
                text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                else String.format(Locale.CHINA, "%s%s%.2f", amountPrefix, symbol, tx.effectiveAmount),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = amountColor,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
            )
            if (asset != null) {
                Spacer(modifier = Modifier.height(3.dp))
                val redColor = FinanceColors.incomeRed
                val greenColor = FinanceColors.expenseGreen
                val defaultAssetColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
                val assetColor = remember(asset.colorType, asset.customColorHex, redColor, greenColor, defaultAssetColor) {
                    when (asset.colorType) {
                        1 -> redColor
                        2 -> greenColor
                        3 -> {
                            val raw = asset.customColorHex?.trim().orEmpty()
                            if (raw.isNotEmpty()) {
                                val normalized = if (raw.startsWith("#")) raw else "#$raw"
                                try {
                                    Color(android.graphics.Color.parseColor(normalized))
                                } catch (_: Exception) {
                                    defaultAssetColor
                                }
                            } else {
                                defaultAssetColor
                            }
                        }
                        else -> defaultAssetColor
                    }
                }
                val hasSvg = AssetIconHelper.hasSvgIcon(asset.svgIcon)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasSvg) {
                        AndroidView(
                            modifier = Modifier.size(14.dp),
                            factory = { ctx -> android.widget.ImageView(ctx) },
                            update = { iv -> AssetIconHelper.bindSvgIcon(iv, asset.svgIcon) }
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = asset.name,
                        fontSize = 11.sp,
                        fontWeight = if (asset.colorType != 0) FontWeight.Medium else FontWeight.Normal,
                        color = assetColor
                    )
                }
            }
        }
    }
}
