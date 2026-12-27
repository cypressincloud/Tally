package com.example.budgetapp.miuix

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 供传统 XML Fragment（明细模块 / 预算模块）在 Miuix 主题下调用的原生 Miuix 悬浮窗桥接工具：
 * - 明细「高级筛选」：原生 Miuix `WindowBottomSheet`，支持下拉关闭、弹簧动效与输入法避让
 * - 预算「添加预算目标 / 编辑目标 / 设置预算」：原生 Miuix `WindowDialog`
 * - 自定义壁纸模式下，浮层本体与内部每一个控件（输入框、按钮、类型胶囊、日期选择框、开关行）均应用实时 GPU 高斯模糊
 */
object MiuixModuleDialogsHelper {

    interface DetailsFilterCallback {
        fun onApply(
            type: Int?,
            minAmount: Float?,
            maxAmount: Float?,
            category: String,
            assetName: String,
            startTime: Long?,
            endTime: Long?,
            reimburseFilter: Int?,
            tagFilter: String?
        )

        fun onApplyWithExtras(
            type: Int?,
            minAmount: Float?,
            maxAmount: Float?,
            category: String,
            assetName: String,
            startTime: Long?,
            endTime: Long?,
            reimburseFilter: Int?,
            tagFilter: String?,
            onlyWithPhoto: Boolean,
            onlyWithTag: Boolean
        ) {
            onApply(type, minAmount, maxAmount, category, assetName, startTime, endTime, reimburseFilter, tagFilter)
        }

        fun onReset()
    }

    interface AddGoalCallback {
        fun onSave(name: String, targetAmount: Double)
    }

    interface EditGoalCallback {
        fun onUpdate(name: String, targetAmount: Double, savedAmount: Double, isPriority: Boolean)
        fun onFinishGoal()
        fun onDeleteGoal()
    }

    interface BudgetAmountCallback {
        fun onSave(amount: Float)
    }

    private fun findActivity(context: Context): Activity? {
        var ctx: Context? = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    private fun sanitizeDecimalInput(raw: String, maxDecimals: Int = 2): String {
        val filtered = raw.filter { it.isDigit() || it == '.' }
        val dotIdx = filtered.indexOf('.')
        if (dotIdx < 0) return filtered
        val before = filtered.substring(0, dotIdx + 1)
        val after = filtered.substring(dotIdx + 1).replace(".", "").take(maxDecimals)
        return before + after
    }

    /**
     * 明细模块：高级筛选底部抽屉（原生 Miuix WindowBottomSheet + 全控件实时毛玻璃）
     */
    @JvmStatic
    @JvmOverloads
    fun showDetailsFilterSheet(
        context: Context,
        initialType: Int?,
        initialMinAmount: Float?,
        initialMaxAmount: Float?,
        initialCategory: String?,
        initialAssetName: String?,
        initialStartTime: Long?,
        initialEndTime: Long?,
        initialReimburseFilter: Int?,
        initialTagFilter: String?,
        callback: DetailsFilterCallback,
        initialOnlyWithPhoto: Boolean = false,
        initialOnlyWithTag: Boolean = false
    ) {
        val activity = findActivity(context) ?: return
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        var show by mutableStateOf(false)
        var dismissing = false
        var removed = false
        var pendingAfterDismiss: (() -> Unit)? = null

        lateinit var composeView: ComposeView
        fun finishCleanup() {
            if (removed) return
            removed = true
            composeView.disposeComposition()
            (composeView.parent as? ViewGroup)?.removeView(composeView)
            val action = pendingAfterDismiss
            pendingAfterDismiss = null
            action?.invoke()
        }

        fun dismissAndRemove(afterDismiss: (() -> Unit)? = null) {
            if (dismissing) return
            dismissing = true
            pendingAfterDismiss = afterDismiss
            show = false
            composeView.postDelayed({ finishCleanup() }, 420L)
        }

        composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                BudgetMiuixTheme {
                    LaunchedEffect(Unit) { show = true }
                    DetailsFilterSheetContent(
                        show = show,
                        context = activity,
                        initialType = initialType,
                        initialMinAmount = initialMinAmount,
                        initialMaxAmount = initialMaxAmount,
                        initialCategory = initialCategory.orEmpty(),
                        initialAssetName = initialAssetName.orEmpty(),
                        initialStartTime = initialStartTime,
                        initialEndTime = initialEndTime,
                        initialReimburseFilter = initialReimburseFilter,
                        initialTagFilter = initialTagFilter.orEmpty(),
                        initialOnlyWithPhoto = initialOnlyWithPhoto,
                        initialOnlyWithTag = initialOnlyWithTag,
                        onDismiss = { dismissAndRemove() },
                        onDismissFinished = { finishCleanup() },
                        onReset = {
                            dismissAndRemove { callback.onReset() }
                        },
                        onApply = { type, minAmt, maxAmt, cat, asset, startMs, endMs, reimburseF, tagF, onlyPhoto, onlyTag ->
                            dismissAndRemove {
                                callback.onApplyWithExtras(
                                    type, minAmt, maxAmt, cat, asset, startMs, endMs,
                                    reimburseF, tagF, onlyPhoto, onlyTag
                                )
                            }
                        }
                    )
                }
            }
        }

        contentRoot.addView(
            composeView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @Composable
    private fun DetailsFilterSheetContent(
        show: Boolean,
        context: Context,
        initialType: Int?,
        initialMinAmount: Float?,
        initialMaxAmount: Float?,
        initialCategory: String,
        initialAssetName: String,
        initialStartTime: Long?,
        initialEndTime: Long?,
        initialReimburseFilter: Int?,
        initialTagFilter: String,
        initialOnlyWithPhoto: Boolean,
        initialOnlyWithTag: Boolean,
        onDismiss: () -> Unit,
        onDismissFinished: () -> Unit,
        onReset: () -> Unit,
        onApply: (Int?, Float?, Float?, String, String, Long?, Long?, Int?, String?, Boolean, Boolean) -> Unit
    ) {
        val hostView = LocalView.current
        val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
        val hideOvertime = remember(context) { ThemeConfig.isHideOvertimeEnabled(context) }
        val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()) }

        val typeOptions = remember(hideOvertime) {
            if (hideOvertime) {
                listOf(null to "全部", 0 to "支出", 1 to "收入")
            } else {
                listOf(null to "全部", 0 to "支出", 1 to "收入", 2 to "加班")
            }
        }

        var selectedType by remember {
            mutableStateOf(
                if (initialType == 2 && hideOvertime) null else initialType
            )
        }
        var minAmountText by remember {
            mutableStateOf(
                initialMinAmount?.toString()?.replace(Regex("\\.0$"), "") ?: ""
            )
        }
        var maxAmountText by remember {
            mutableStateOf(
                initialMaxAmount?.toString()?.replace(Regex("\\.0$"), "") ?: ""
            )
        }
        var categoryText by remember { mutableStateOf(initialCategory) }
        var assetText by remember { mutableStateOf(initialAssetName) }
        var startTime by remember { mutableStateOf(initialStartTime) }
        var endTime by remember { mutableStateOf(initialEndTime) }
        var selectedReimburseFilter by remember { mutableStateOf(initialReimburseFilter) }
        var tagFilterText by remember { mutableStateOf(initialTagFilter) }
        var onlyWithPhoto by remember { mutableStateOf(initialOnlyWithPhoto) }
        var onlyWithTag by remember { mutableStateOf(initialOnlyWithTag) }
        var assetNames by remember { mutableStateOf<List<String>>(emptyList()) }
        LaunchedEffect(context) {
            assetNames = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    com.example.budgetapp.database.AppDatabase.getDatabase(context.applicationContext)
                        .assetAccountDao()
                        .getAllAssetsSync()
                        .mapNotNull { it.name?.trim()?.takeIf { n -> n.isNotEmpty() } }
                        .distinct()
                }.getOrDefault(emptyList())
            }
        }
        val recentTags = remember(context) { com.example.budgetapp.util.TagManager.getRecentTags(context) }
        val reimburseOptions = remember {
            listOf(null to "全部", 1 to "仅待报销", 2 to "已抵扣")
        }

        fun pickDate(currentMillis: Long?, onPicked: (Long) -> Unit) {
            val cal = Calendar.getInstance()
            if (currentMillis != null) cal.timeInMillis = currentMillis
            MiuixDatePickerHelper.showDatePicker(
                context,
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH)
            ) { year, month, day ->
                val selected = Calendar.getInstance().apply {
                    set(year, month - 1, day, 0, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                onPicked(selected.timeInMillis)
            }
        }

        WindowBottomSheet(
            show = show,
            title = "高级筛选",
            onDismissRequest = onDismiss,
            onDismissFinished = onDismissFinished,
            endAction = {
                Text(
                    text = "重置",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            HapticUtils.tap(hostView)
                            onReset()
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. 账单类型
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "账单类型",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        typeOptions.forEach { (typeVal, label) ->
                            val selected = selectedType == typeVal
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .miuixDialogItemGlass(
                                        cornerRadius = 12.dp,
                                        fallbackBg = if (selected) {
                                            MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                        } else {
                                            MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                                        },
                                        highlighted = selected
                                    )
                                    .clickable {
                                        HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                        selectedType = typeVal
                                    }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = when {
                                        selected && isCustomBg -> androidx.compose.ui.graphics.Color.White
                                        selected -> MiuixTheme.colorScheme.primary
                                        else -> MiuixTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // 1b. 报销与退款状态
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "报销与退款状态",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Text(
                            text = "集中管理 ›",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    HapticUtils.tap(hostView)
                                    onDismiss()
                                    MiuixReimburseActivity.start(context)
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        reimburseOptions.forEach { (rVal, label) ->
                            val selected = selectedReimburseFilter == rVal
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .miuixDialogItemGlass(
                                        cornerRadius = 12.dp,
                                        fallbackBg = if (selected) {
                                            MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                        } else {
                                            MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                                        },
                                        highlighted = selected
                                    )
                                    .clickable {
                                        HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                        selectedReimburseFilter = rVal
                                    }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = when {
                                        selected && isCustomBg -> androidx.compose.ui.graphics.Color.White
                                        selected -> MiuixTheme.colorScheme.primary
                                        else -> MiuixTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // 1c. 场景标签筛选
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "场景标签（#）",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    if (recentTags.isNotEmpty()) {
                        androidx.compose.foundation.layout.FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            recentTags.take(10).forEach { tag ->
                                val selected = tagFilterText.equals(tag, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .miuixDialogItemGlass(
                                            cornerRadius = 10.dp,
                                            fallbackBg = if (selected) {
                                                MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                            } else {
                                                MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                                            },
                                            highlighted = selected
                                        )
                                        .clickable {
                                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                            tagFilterText = if (selected) "" else tag
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "#$tag",
                                        fontSize = 12.5.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = when {
                                            selected && isCustomBg -> androidx.compose.ui.graphics.Color.White
                                            selected -> MiuixTheme.colorScheme.primary
                                            else -> MiuixTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                            }
                        }
                    }
                    TextField(
                        value = tagFilterText,
                        onValueChange = { tagFilterText = it.replace("\n", "").trimStart('#') },
                        label = "输入或点选标签名",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // 1d. 快捷附加条件（带照片 / 带标签）
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "附加条件",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val photoSelected = onlyWithPhoto
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .miuixDialogItemGlass(
                                    cornerRadius = 12.dp,
                                    fallbackBg = if (photoSelected) {
                                        MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    } else {
                                        MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                                    },
                                    highlighted = photoSelected
                                )
                                .clickable {
                                    HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                    onlyWithPhoto = !onlyWithPhoto
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "仅看带照片",
                                fontSize = 13.5.sp,
                                fontWeight = if (photoSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = when {
                                    photoSelected && isCustomBg -> androidx.compose.ui.graphics.Color.White
                                    photoSelected -> MiuixTheme.colorScheme.primary
                                    else -> MiuixTheme.colorScheme.onSurface
                                }
                            )
                        }
                        val tagSelected = onlyWithTag
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .miuixDialogItemGlass(
                                    cornerRadius = 12.dp,
                                    fallbackBg = if (tagSelected) {
                                        MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    } else {
                                        MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                                    },
                                    highlighted = tagSelected
                                )
                                .clickable {
                                    HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                    onlyWithTag = !onlyWithTag
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "仅看带标签",
                                fontSize = 13.5.sp,
                                fontWeight = if (tagSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = when {
                                    tagSelected && isCustomBg -> androidx.compose.ui.graphics.Color.White
                                    tagSelected -> MiuixTheme.colorScheme.primary
                                    else -> MiuixTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }

                // 2. 金额区间（支持快捷预设 + 自定义上下限）
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "金额区间",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val presets = listOf(
                            Triple("> 50", "50", ""),
                            Triple("> 100", "100", ""),
                            Triple("> 500", "500", ""),
                            Triple("100~500", "100", "500")
                        )
                        presets.forEach { (label, pMin, pMax) ->
                            val selected = minAmountText == pMin && maxAmountText == pMax
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .miuixDialogItemGlass(
                                        cornerRadius = 10.dp,
                                        fallbackBg = if (selected) {
                                            MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                        } else {
                                            MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                                        },
                                        highlighted = selected
                                    )
                                    .clickable {
                                        HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                        if (selected) {
                                            minAmountText = ""
                                            maxAmountText = ""
                                        } else {
                                            minAmountText = pMin
                                            maxAmountText = pMax
                                        }
                                    }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = when {
                                        selected && isCustomBg -> androidx.compose.ui.graphics.Color.White
                                        selected -> MiuixTheme.colorScheme.primary
                                        else -> MiuixTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextField(
                            value = minAmountText,
                            onValueChange = { minAmountText = sanitizeDecimalInput(it) },
                            label = "最小金额",
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "—",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        TextField(
                            value = maxAmountText,
                            onValueChange = { maxAmountText = sanitizeDecimalInput(it) },
                            label = "最大金额",
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 3. 时间范围
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "时间范围",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        if (startTime != null || endTime != null) {
                            Text(
                                text = "清除时间",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        HapticUtils.tap(hostView)
                                        startTime = null
                                        endTime = null
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val startLabel = startTime?.let { dateFormat.format(Date(it)) } ?: "起始日期"
                        val endLabel = endTime?.let { dateFormat.format(Date(it)) } ?: "结束日期"
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .miuixDialogItemGlass(
                                    cornerRadius = 14.dp,
                                    fallbackBg = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                                    highlighted = startTime != null
                                )
                                .clickable {
                                    HapticUtils.tap(hostView)
                                    pickDate(startTime) { startTime = it }
                                }
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = startLabel,
                                fontSize = 14.sp,
                                fontWeight = if (startTime != null) FontWeight.Medium else FontWeight.Normal,
                                color = if (startTime != null) {
                                    MiuixTheme.colorScheme.onSurface
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "—",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .miuixDialogItemGlass(
                                    cornerRadius = 14.dp,
                                    fallbackBg = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                                    highlighted = endTime != null
                                )
                                .clickable {
                                    HapticUtils.tap(hostView)
                                    pickDate(endTime) { endTime = it }
                                }
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = endLabel,
                                fontSize = 14.sp,
                                fontWeight = if (endTime != null) FontWeight.Medium else FontWeight.Normal,
                                color = if (endTime != null) {
                                    MiuixTheme.colorScheme.onSurface
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // 4. 分类关键字
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "分类关键字",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    TextField(
                        value = categoryText,
                        onValueChange = { categoryText = it.replace("\n", "") },
                        label = "输入分类或备注关键字",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // 5. 资产筛选（支持点选常用账户 + 关键字输入）
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "资产筛选",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    if (assetNames.isNotEmpty()) {
                        androidx.compose.foundation.layout.FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            assetNames.take(10).forEach { name ->
                                val selected = assetText.equals(name, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .miuixDialogItemGlass(
                                            cornerRadius = 10.dp,
                                            fallbackBg = if (selected) {
                                                MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                            } else {
                                                MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                                            },
                                            highlighted = selected
                                        )
                                        .clickable {
                                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                            assetText = if (selected) "" else name
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = name,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = when {
                                            selected && isCustomBg -> androidx.compose.ui.graphics.Color.White
                                            selected -> MiuixTheme.colorScheme.primary
                                            else -> MiuixTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                            }
                        }
                    }
                    TextField(
                        value = assetText,
                        onValueChange = { assetText = it.replace("\n", "") },
                        label = "输入或点选资产名称",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                // 6. 底部按钮栏
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "重置",
                        onClick = {
                            HapticUtils.tap(hostView)
                            onReset()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "确认",
                        onClick = {
                            val minAmt = minAmountText.trim().takeIf { it.isNotEmpty() }?.toFloatOrNull()
                            val maxAmt = maxAmountText.trim().takeIf { it.isNotEmpty() }?.toFloatOrNull()
                            if (minAmountText.isNotBlank() && minAmt == null) {
                                HapticUtils.reject(hostView)
                                Toast.makeText(context, "最小金额格式有误", Toast.LENGTH_SHORT).show()
                                return@TextButton
                            }
                            if (maxAmountText.isNotBlank() && maxAmt == null) {
                                HapticUtils.reject(hostView)
                                Toast.makeText(context, "最大金额格式有误", Toast.LENGTH_SHORT).show()
                                return@TextButton
                            }
                            HapticUtils.confirm(hostView)
                            onApply(
                                selectedType,
                                minAmt,
                                maxAmt,
                                categoryText.trim(),
                                assetText.trim(),
                                startTime,
                                endTime,
                                selectedReimburseFilter,
                                com.example.budgetapp.util.TagManager.normalizeTag(tagFilterText).takeIf { it.isNotEmpty() },
                                onlyWithPhoto,
                                onlyWithTag
                            )
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    /**
     * 预算模块：添加预算目标弹窗（原生 Miuix WindowDialog + 全控件实时毛玻璃）
     */
    @JvmStatic
    fun showAddGoalDialog(
        context: Context,
        callback: AddGoalCallback
    ) {
        val activity = findActivity(context) ?: return
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        var show by mutableStateOf(false)
        var cleanedUp = false

        lateinit var composeView: ComposeView
        fun dismissAndRemove(afterDismiss: (() -> Unit)? = null) {
            if (!show && cleanedUp) return
            show = false
            if (!cleanedUp) {
                cleanedUp = true
                composeView.postDelayed({
                    (composeView.parent as? ViewGroup)?.removeView(composeView)
                    afterDismiss?.invoke()
                }, 320L)
            }
        }

        composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    LaunchedEffect(Unit) { show = true }
                    val hostView = LocalView.current
                    var name by remember { mutableStateOf("") }
                    var targetText by remember { mutableStateOf("") }

                    WindowDialog(
                        show = show,
                        title = "添加预算目标",
                        onDismissRequest = { dismissAndRemove() }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TextField(
                                value = name,
                                onValueChange = { name = it.replace("\n", "") },
                                label = "目标 (如: 旅游基金)",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextField(
                                value = targetText,
                                onValueChange = { targetText = sanitizeDecimalInput(it) },
                                label = "实现金额",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TextButton(
                                    text = "取消",
                                    onClick = { dismissAndRemove() },
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    text = "确认",
                                    onClick = {
                                        val cleanName = name.trim()
                                        val amt = targetText.trim().toDoubleOrNull()
                                        if (cleanName.isEmpty() || amt == null || amt <= 0.0) {
                                            HapticUtils.reject(hostView)
                                            Toast.makeText(activity, "请输入完整且有效的目标信息", Toast.LENGTH_SHORT).show()
                                            return@TextButton
                                        }
                                        HapticUtils.confirm(hostView)
                                        dismissAndRemove {
                                            callback.onSave(cleanName, amt)
                                        }
                                    },
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        contentRoot.addView(
            composeView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    /**
     * 预算模块：编辑存钱目标弹窗（原生 Miuix WindowBottomSheet + 全控件实时毛玻璃）
     */
    @JvmStatic
    fun showEditGoalDialog(
        context: Context,
        initialName: String,
        initialTargetAmount: Double,
        initialSavedAmount: Double,
        initialIsPriority: Boolean,
        callback: EditGoalCallback
    ) {
        val activity = findActivity(context) ?: return
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        var show by mutableStateOf(false)
        var dismissing = false
        var removed = false
        var pendingAfterDismiss: (() -> Unit)? = null

        lateinit var composeView: ComposeView
        fun finishCleanup() {
            if (removed) return
            removed = true
            composeView.disposeComposition()
            (composeView.parent as? ViewGroup)?.removeView(composeView)
            val action = pendingAfterDismiss
            pendingAfterDismiss = null
            action?.invoke()
        }

        fun dismissAndRemove(afterDismiss: (() -> Unit)? = null) {
            if (dismissing) return
            dismissing = true
            pendingAfterDismiss = afterDismiss
            show = false
            composeView.postDelayed({ finishCleanup() }, 420L)
        }

        composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                BudgetMiuixTheme {
                    LaunchedEffect(Unit) { show = true }
                    val hostView = LocalView.current
                    var name by remember { mutableStateOf(initialName) }
                    var targetText by remember {
                        mutableStateOf(initialTargetAmount.toString().replace(Regex("\\.0$"), ""))
                    }
                    var savedText by remember {
                        mutableStateOf(initialSavedAmount.toString().replace(Regex("\\.0$"), ""))
                    }
                    var isPriority by remember { mutableStateOf(initialIsPriority) }

                    WindowBottomSheet(
                        show = show,
                        title = "编辑预算目标",
                        onDismissRequest = { dismissAndRemove() },
                        onDismissFinished = { finishCleanup() }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TextField(
                                value = name,
                                onValueChange = { name = it.replace("\n", "") },
                                label = "目标名称",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextField(
                                value = targetText,
                                onValueChange = { targetText = sanitizeDecimalInput(it) },
                                label = "目标金额",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextField(
                                value = savedText,
                                onValueChange = { savedText = sanitizeDecimalInput(it) },
                                label = "已攒金额",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .miuixDialogItemGlass(
                                        cornerRadius = 14.dp,
                                        fallbackBg = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    )
                                    .clickable {
                                        val next = !isPriority
                                        HapticUtils.toggle(hostView, next)
                                        isPriority = next
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "设为优先目标",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "每月结余将优先计入该目标进度",
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = isPriority,
                                    onCheckedChange = { next ->
                                        HapticUtils.toggle(hostView, next)
                                        isPriority = next
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TextButton(
                                    text = "标记完成",
                                    onClick = {
                                        HapticUtils.confirm(hostView)
                                        dismissAndRemove { callback.onFinishGoal() }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    text = "保存修改",
                                    onClick = {
                                        val cleanName = name.trim()
                                        val tAmt = targetText.trim().toDoubleOrNull()
                                        val sAmt = savedText.trim().toDoubleOrNull()
                                        if (cleanName.isEmpty() || tAmt == null || sAmt == null) {
                                            HapticUtils.reject(hostView)
                                            Toast.makeText(activity, "数据格式有误", Toast.LENGTH_SHORT).show()
                                            return@TextButton
                                        }
                                        HapticUtils.confirm(hostView)
                                        dismissAndRemove {
                                            callback.onUpdate(cleanName, tAmt, sAmt, isPriority)
                                        }
                                    },
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            TextButton(
                                text = "删除目标",
                                onClick = {
                                    HapticUtils.tap(hostView)
                                    dismissAndRemove { callback.onDeleteGoal() }
                                },
                                colors = ButtonDefaults.textButtonColors(
                                    color = MiuixTheme.colorScheme.errorContainer,
                                    textColor = MiuixTheme.colorScheme.onErrorContainer
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }

        contentRoot.addView(
            composeView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    /**
     * 预算模块：设置月预算 / 修改分类预算弹窗（原生 Miuix WindowDialog + 全控件实时毛玻璃）
     */
    @JvmStatic
    fun showBudgetAmountDialog(
        context: Context,
        title: String,
        initialAmount: Float,
        allowZero: Boolean,
        callback: BudgetAmountCallback
    ) {
        val activity = findActivity(context) ?: return
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        var show by mutableStateOf(false)
        var cleanedUp = false

        lateinit var composeView: ComposeView
        fun dismissAndRemove(afterDismiss: (() -> Unit)? = null) {
            if (!show && cleanedUp) return
            show = false
            if (!cleanedUp) {
                cleanedUp = true
                composeView.postDelayed({
                    (composeView.parent as? ViewGroup)?.removeView(composeView)
                    afterDismiss?.invoke()
                }, 320L)
            }
        }

        composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    LaunchedEffect(Unit) { show = true }
                    val hostView = LocalView.current
                    var amountText by remember {
                        mutableStateOf(
                            if (initialAmount > 0f || allowZero) {
                                initialAmount.toString().replace(Regex("\\.0$"), "")
                            } else {
                                ""
                            }
                        )
                    }

                    WindowDialog(
                        show = show,
                        title = title,
                        onDismissRequest = { dismissAndRemove() }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TextField(
                                value = amountText,
                                onValueChange = { amountText = sanitizeDecimalInput(it) },
                                label = "输入预算金额",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TextButton(
                                    text = "取消",
                                    onClick = { dismissAndRemove() },
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    text = "保存",
                                    onClick = {
                                        val parsed = amountText.trim().toFloatOrNull()
                                        if (parsed == null || parsed < 0f) {
                                            HapticUtils.reject(hostView)
                                            Toast.makeText(activity, "请输入有效的金额", Toast.LENGTH_SHORT).show()
                                            return@TextButton
                                        }
                                        HapticUtils.confirm(hostView)
                                        dismissAndRemove { callback.onSave(parsed) }
                                    },
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        contentRoot.addView(
            composeView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }
}
