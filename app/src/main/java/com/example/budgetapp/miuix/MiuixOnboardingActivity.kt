package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.budgetapp.MainActivity
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.ui.AiSettingActivity
import com.example.budgetapp.ui.AssistantManagerActivity
import com.example.budgetapp.ui.SettingsActivity
import com.example.budgetapp.ui.WebdavSettingsActivity
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.CategoryPresetDefinitions
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.ThemeConfig
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 首次进入的 5 页引导欢迎页：
 * 1. 欢迎与外观定调（深浅色模式、Monet 动态取色、隐藏加班）
 * 2. 记账基础偏好与预设分类勾选（二级分类、月度预算、极简模式、多账本、默认收支分类预览）
 * 3. 记账方式（手动与磁贴、AI 记账助手、自动记账）
 * 4. 核心隐藏交互速查
 * 5. 数据归属与快捷起航
 */
class MiuixOnboardingActivity : ComponentActivity() {

    companion object {
        const val KEY_ONBOARDING_COMPLETED = "onboarding_completed_v1"
        private const val EXTRA_FROM_SETTINGS = "extra_from_settings"

        @JvmStatic
        fun isCompleted(context: Context): Boolean {
            return context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ONBOARDING_COMPLETED, false)
        }

        @JvmStatic
        fun markCompleted(context: Context) {
            context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ONBOARDING_COMPLETED, true)
                .apply()
        }

        @JvmStatic
        @JvmOverloads
        fun start(context: Context, fromSettings: Boolean = false) {
            val intent = Intent(context, MiuixOnboardingActivity::class.java).apply {
                putExtra(EXTRA_FROM_SETTINGS, fromSettings)
            }
            context.startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT

        val fromSettings = intent.getBooleanExtra(EXTRA_FROM_SETTINGS, false)

        setContent {
            OnboardingRootScreen(
                fromSettings = fromSettings,
                onFinish = {
                    markCompleted(this)
                    // 完成或重看新手引导后，开启主界面轻量气泡提示
                    MiuixCoachMarkHelper.resetAll(this)
                    if (!fromSettings) {
                        val intent = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        startActivity(intent)
                    }
                    finish()
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OnboardingRootScreen(
    fromSettings: Boolean,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 5 })

    // 第 1 页状态：色彩模式与基础开关（实时预览）
    var colorMode by remember { mutableIntStateOf(ThemeConfig.getMiuixColorMode(context)) }
    var hideOvertime by remember { mutableStateOf(ThemeConfig.isHideOvertimeEnabled(context)) }

    // 第 2 页状态：预设分类与基础开关（与设置内 CategoryPresetDefinitions 同步）
    var presetCatEnabled by remember { mutableStateOf(CategoryManager.isPresetCategoryEnabled(context)) }
    var categoriesModified by remember { mutableStateOf(false) }
    val allDefaultExpense = remember {
        CategoryPresetDefinitions.getPresetExpenseCategories()
            .filter { it != CategoryPresetDefinitions.CUSTOM_CATEGORY }
    }
    val allDefaultIncome = remember {
        CategoryPresetDefinitions.getPresetIncomeCategories()
            .filter { it != CategoryPresetDefinitions.CUSTOM_CATEGORY }
    }
    val selectedExpenseCats = remember {
        mutableStateListOf<String>().apply {
            val current = CategoryManager.getExpenseCategories(context)
                .filter { it != CategoryPresetDefinitions.CUSTOM_CATEGORY }
            if (current.isNotEmpty()) addAll(current) else addAll(allDefaultExpense)
        }
    }
    val selectedIncomeCats = remember {
        mutableStateListOf<String>().apply {
            val current = CategoryManager.getIncomeCategories(context)
                .filter { it != CategoryPresetDefinitions.CUSTOM_CATEGORY }
            if (current.isNotEmpty()) addAll(current) else addAll(allDefaultIncome)
        }
    }
    var subCatEnabled by remember { mutableStateOf(CategoryManager.isSubCategoryEnabled(context)) }
    var budgetEnabled by remember { mutableStateOf(prefs.getBoolean("is_budget_enabled", false)) }
    var budgetText by remember {
        val saved = prefs.getFloat("monthly_budget", 0f)
        mutableStateOf(if (saved > 0f) saved.toInt().toString() else "")
    }
    var minimalistMode by remember { mutableStateOf(prefs.getBoolean("minimalist_mode", false)) }
    var multiLedgerEnabled by remember { mutableStateOf(LedgerManager.isMultiLedgerEnabled(context)) }
    var showMinimalistConfirmDialog by remember { mutableStateOf(false) }
    var showMultiLedgerTipDialog by remember { mutableStateOf(false) }

    // 第 3 页状态：AI 记账开关
    val initialAi = remember { AiConfig.load(context) }
    var aiEnabled by remember { mutableStateOf(initialAi.enabled) }
    var aiShowPresets by remember { mutableStateOf(AiConfig.isShowPresetQuestionsEnabled(context)) }

    fun persistCategories() {
        if (!categoriesModified && fromSettings) return
        val exp = selectedExpenseCats.toMutableList()
        if (exp.isEmpty()) exp.add("餐饮")
        if (!exp.contains(CategoryPresetDefinitions.CUSTOM_CATEGORY)) {
            exp.add(CategoryPresetDefinitions.CUSTOM_CATEGORY)
        }
        CategoryManager.saveExpenseCategories(context, exp)

        val inc = selectedIncomeCats.toMutableList()
        if (inc.isEmpty()) inc.add("工资")
        if (!inc.contains(CategoryPresetDefinitions.CUSTOM_CATEGORY)) {
            inc.add(CategoryPresetDefinitions.CUSTOM_CATEGORY)
        }
        CategoryManager.saveIncomeCategories(context, inc)

        if (presetCatEnabled) {
            (exp + inc).distinct().forEach { cat ->
                val presetSubs = CategoryPresetDefinitions.getPresetSubCategories(cat)
                if (presetSubs.isNotEmpty() && CategoryManager.getSubCategories(context, cat).isEmpty()) {
                    CategoryManager.saveSubCategories(context, cat, presetSubs)
                }
            }
        }
    }

    fun saveAllAndFinish() {
        persistCategories()
        val budgetVal = budgetText.trim().toFloatOrNull() ?: 0f
        if (budgetEnabled && budgetVal > 0f) {
            prefs.edit()
                .putBoolean("is_budget_enabled", true)
                .putFloat("monthly_budget", budgetVal)
                .apply()
        }
        onFinish()
    }

    BudgetMiuixTheme(miuixColorMode = colorMode) {
        val bgColor = MiuixTheme.colorScheme.background
        val cardColor = MiuixTheme.colorScheme.surfaceContainer

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // 顶部栏：步骤计数 + 跳过
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${pagerState.currentPage + 1} / 5",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Text(
                    text = if (fromSettings) "关闭" else "跳过",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            saveAllAndFinish()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            // 5 页内容
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { page ->
                when (page) {
                    0 -> OnboardingPageWelcome(
                        cardColor = cardColor,
                        colorMode = colorMode,
                        onSelectColorMode = { mode ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                            colorMode = mode
                            ThemeConfig.setMiuixColorMode(context, mode)
                            ThemeConfig.applyNightMode(context)
                        },
                        hideOvertime = hideOvertime,
                        onHideOvertimeChange = { checked ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.SWITCH_TOGGLE)
                            hideOvertime = checked
                            ThemeConfig.setHideOvertimeEnabled(context, checked)
                        }
                    )

                    1 -> OnboardingPageBasics(
                        cardColor = cardColor,
                        presetCatEnabled = presetCatEnabled,
                        onPresetCatChange = { checked ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.SWITCH_TOGGLE)
                            presetCatEnabled = checked
                            categoriesModified = true
                            CategoryManager.setPresetCategoryEnabled(context, checked)
                            if (checked) {
                                selectedExpenseCats.clear()
                                selectedExpenseCats.addAll(allDefaultExpense)
                                selectedIncomeCats.clear()
                                selectedIncomeCats.addAll(allDefaultIncome)
                            }
                        },
                        allExpenseOptions = (allDefaultExpense + selectedExpenseCats).distinct(),
                        selectedExpenseCats = selectedExpenseCats,
                        onToggleExpenseCat = { cat ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                            categoriesModified = true
                            if (selectedExpenseCats.contains(cat)) {
                                if (selectedExpenseCats.size > 1) selectedExpenseCats.remove(cat)
                                else Toast.makeText(context, "至少保留 1 个支出分类", Toast.LENGTH_SHORT).show()
                            } else {
                                selectedExpenseCats.add(cat)
                            }
                        },
                        allIncomeOptions = (allDefaultIncome + selectedIncomeCats).distinct(),
                        selectedIncomeCats = selectedIncomeCats,
                        onToggleIncomeCat = { cat ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                            categoriesModified = true
                            if (selectedIncomeCats.contains(cat)) {
                                if (selectedIncomeCats.size > 1) selectedIncomeCats.remove(cat)
                                else Toast.makeText(context, "至少保留 1 个收入分类", Toast.LENGTH_SHORT).show()
                            } else {
                                selectedIncomeCats.add(cat)
                            }
                        },
                        subCatEnabled = subCatEnabled,
                        onSubCatChange = { checked ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.SWITCH_TOGGLE)
                            subCatEnabled = checked
                            CategoryManager.setSubCategoryEnabled(context, checked)
                        },
                        budgetEnabled = budgetEnabled,
                        onBudgetChange = { checked ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.SWITCH_TOGGLE)
                            budgetEnabled = checked
                            prefs.edit().putBoolean("is_budget_enabled", checked).apply()
                        },
                        budgetText = budgetText,
                        onBudgetTextChange = { budgetText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                        minimalistMode = minimalistMode,
                        onMinimalistChange = { checked ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.SWITCH_TOGGLE)
                            if (checked) {
                                showMinimalistConfirmDialog = true
                            } else {
                                minimalistMode = false
                                prefs.edit().putBoolean("minimalist_mode", false).apply()
                            }
                        },
                        multiLedgerEnabled = multiLedgerEnabled,
                        onMultiLedgerChange = { checked ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.SWITCH_TOGGLE)
                            multiLedgerEnabled = checked
                            LedgerManager.setMultiLedgerEnabled(context, checked)
                            if (checked) {
                                showMultiLedgerTipDialog = true
                            }
                        }
                    )

                    2 -> OnboardingPageRecordingModes(
                        cardColor = cardColor,
                        aiEnabled = aiEnabled,
                        onAiEnabledChange = { checked ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.SWITCH_TOGGLE)
                            aiEnabled = checked
                            val cfg = AiConfig.load(context)
                            cfg.enabled = checked
                            cfg.save(context)
                        },
                        aiShowPresets = aiShowPresets,
                        onAiShowPresetsChange = { checked ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.SWITCH_TOGGLE)
                            aiShowPresets = checked
                            AiConfig.setShowPresetQuestionsEnabled(context, checked)
                        },
                        onOpenAiSettings = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            context.startActivity(Intent(context, AiSettingActivity::class.java))
                        },
                        onOpenAutoTrack = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            context.startActivity(Intent(context, AssistantManagerActivity::class.java))
                        }
                    )

                    3 -> OnboardingPageInteractions(
                        cardColor = cardColor
                    )

                    else -> OnboardingPageReady(
                        cardColor = cardColor,
                        onOpenBackupImport = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            context.startActivity(Intent(context, SettingsActivity::class.java))
                        },
                        onOpenWebDav = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            context.startActivity(Intent(context, WebdavSettingsActivity::class.java))
                        }
                    )
                }
            }

            // 底部指示器 + 上一步 / 下一步 / 开始记账
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(5) { idx ->
                        val active = idx == pagerState.currentPage
                        val width by animateDpAsState(targetValue = if (active) 22.dp else 7.dp, label = "dotW")
                        val color by animateColorAsState(
                            targetValue = if (active) MiuixTheme.colorScheme.primary
                            else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.28f),
                            label = "dotC"
                        )
                        Box(
                            modifier = Modifier
                                .height(7.dp)
                                .width(width)
                                .clip(CircleShape)
                                .background(color)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (pagerState.currentPage > 0) {
                        TextButton(
                            text = "上一步",
                            onClick = {
                                HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    val isLast = pagerState.currentPage == 4
                    TextButton(
                        text = if (isLast) "开始记账" else "下一步",
                        onClick = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            if (isLast) {
                                saveAllAndFinish()
                            } else {
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                }
                            }
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(if (pagerState.currentPage > 0) 1.4f else 1f)
                    )
                }
            }

            // 启用极简模式二次确认弹窗：明确告知开启后如何进入设置页
            WindowDialog(
                show = showMinimalistConfirmDialog,
                title = "确认启用极简模式？",
                summary = "开启后将隐藏记账页右上角的设置按钮，让首页更简洁。",
                onDismissRequest = { showMinimalistConfirmDialog = false }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val tipText = parseMarkdownAnnotatedString(
                        markdown = "以后需要进入设置页面时，请 **长按底部导航栏的「统计」图标** 即可直达设置。",
                        accentColor = MiuixTheme.colorScheme.primary,
                        mutedColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        codeBgColor = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    )
                    Text(
                        text = tipText,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TextButton(
                            text = "取消",
                            onClick = { showMinimalistConfirmDialog = false },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "确认开启",
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            onClick = {
                                minimalistMode = true
                                prefs.edit().putBoolean("minimalist_mode", true).apply()
                                HapticUtils.confirm(hostView)
                                showMinimalistConfirmDialog = false
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 开启多账本提示弹窗：明确告知入口手势
            WindowDialog(
                show = showMultiLedgerTipDialog,
                title = "多账本已开启",
                summary = "支持普通独立账本与 AA 多人协同账本",
                onDismissRequest = { showMultiLedgerTipDialog = false }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val tipText = parseMarkdownAnnotatedString(
                        markdown = "进入主页后，**长按底部导航栏的「记账」图标** 即可随时切换账本、新建普通账本，或创建 / 加入 AA 多人端到端加密账本。",
                        accentColor = MiuixTheme.colorScheme.primary,
                        mutedColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        codeBgColor = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    )
                    Text(
                        text = tipText,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    TextButton(
                        text = "我知道了",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = { showMultiLedgerTipDialog = false },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingPageHeader(
    badge: String,
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 18.dp)
    ) {
        Text(
            text = badge,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.primary,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = title,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
    }
}

@Composable
private fun OnboardingCard(
    cardColor: Color,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(cardColor)
            .padding(16.dp)
    ) {
        content()
    }
}

@Composable
private fun OnboardingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun OnboardingPillOption(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    val bg = if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
    else MiuixTheme.colorScheme.surface.copy(alpha = 0.5f)
    val borderColor = if (selected) MiuixTheme.colorScheme.primary
    else MiuixTheme.colorScheme.outline.copy(alpha = 0.25f)
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun OnboardingPageWelcome(
    cardColor: Color,
    colorMode: Int,
    onSelectColorMode: (Int) -> Unit,
    hideOvertime: Boolean,
    onHideOvertimeChange: (Boolean) -> Unit
) {
    val baseMode = colorMode % 3
    val monetEnabled = colorMode >= 3

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OnboardingPageHeader(
            badge = "欢迎使用柏芸记账",
            title = "先挑一个顺眼的外观",
            subtitle = "本地优先、轻量高效的个人账本。你可以先确定深浅色与取色偏好，稍后还可在主题设置中配置日夜间双壁纸。"
        )

        OnboardingCard(cardColor) {
            Text(
                text = "深浅色模式",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OnboardingPillOption(
                    text = "跟随系统",
                    selected = baseMode == ThemeConfig.MIUIX_COLOR_SYSTEM,
                    onClick = { onSelectColorMode(if (monetEnabled) ThemeConfig.MIUIX_COLOR_MONET_SYSTEM else ThemeConfig.MIUIX_COLOR_SYSTEM) },
                    modifier = Modifier.weight(1f)
                )
                OnboardingPillOption(
                    text = "浅色",
                    selected = baseMode == ThemeConfig.MIUIX_COLOR_LIGHT,
                    onClick = { onSelectColorMode(if (monetEnabled) ThemeConfig.MIUIX_COLOR_MONET_LIGHT else ThemeConfig.MIUIX_COLOR_LIGHT) },
                    modifier = Modifier.weight(1f)
                )
                OnboardingPillOption(
                    text = "深色",
                    selected = baseMode == ThemeConfig.MIUIX_COLOR_DARK,
                    onClick = { onSelectColorMode(if (monetEnabled) ThemeConfig.MIUIX_COLOR_MONET_DARK else ThemeConfig.MIUIX_COLOR_DARK) },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))
            OnboardingSwitchRow(
                title = "Monet 动态取色",
                subtitle = "跟随系统或自定义壁纸自动提取主题配色",
                checked = monetEnabled,
                onCheckedChange = { enabled ->
                    onSelectColorMode(if (enabled) baseMode + 3 else baseMode)
                }
            )
        }

        OnboardingCard(cardColor) {
            OnboardingSwitchRow(
                title = "隐藏加班模块",
                subtitle = "如果你不需要记录加班工资与工时，开启后日历和统计界面会更简洁",
                checked = hideOvertime,
                onCheckedChange = onHideOvertimeChange
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnboardingPageBasics(
    cardColor: Color,
    presetCatEnabled: Boolean,
    onPresetCatChange: (Boolean) -> Unit,
    allExpenseOptions: List<String>,
    selectedExpenseCats: List<String>,
    onToggleExpenseCat: (String) -> Unit,
    allIncomeOptions: List<String>,
    selectedIncomeCats: List<String>,
    onToggleIncomeCat: (String) -> Unit,
    subCatEnabled: Boolean,
    onSubCatChange: (Boolean) -> Unit,
    budgetEnabled: Boolean,
    onBudgetChange: (Boolean) -> Unit,
    budgetText: String,
    onBudgetTextChange: (String) -> Unit,
    minimalistMode: Boolean,
    onMinimalistChange: (Boolean) -> Unit,
    multiLedgerEnabled: Boolean,
    onMultiLedgerChange: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OnboardingPageHeader(
            badge = "记账偏好",
            title = "定制你的分类与习惯",
            subtitle = "点击下方胶囊可自由勾选常用预设分类，之后随时可以在「分类预设设置」中增删。"
        )

        OnboardingCard(cardColor) {
            OnboardingSwitchRow(
                title = "启用预设分类",
                subtitle = "与设置内标准预设分类同步（支出 20 类 / 收入 10 类），记账时可快捷点选",
                checked = presetCatEnabled,
                onCheckedChange = onPresetCatChange
            )

            AnimatedVisibility(visible = presetCatEnabled) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    Text(
                        text = "默认支出分类（点击勾选）",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        allExpenseOptions.forEach { cat ->
                            CategoryChipItem(
                                label = cat,
                                selected = selectedExpenseCats.contains(cat),
                                onClick = { onToggleExpenseCat(cat) }
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "默认收入分类（点击勾选）",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        allIncomeOptions.forEach { cat ->
                            CategoryChipItem(
                                label = cat,
                                selected = selectedIncomeCats.contains(cat),
                                onClick = { onToggleIncomeCat(cat) }
                            )
                        }
                    }
                }
            }
        }

        OnboardingCard(cardColor) {
            OnboardingSwitchRow(
                title = "启用二级分类",
                subtitle = "支持更细致的子类归档（如 餐饮 → 外卖 / 食堂 / 奶茶）",
                checked = subCatEnabled,
                onCheckedChange = onSubCatChange
            )
            OnboardingSwitchRow(
                title = "启用月度预算",
                subtitle = "开启后日历格子会按每日预算显示红绿达标状态",
                checked = budgetEnabled,
                onCheckedChange = onBudgetChange
            )
            AnimatedVisibility(visible = budgetEnabled) {
                TextField(
                    value = budgetText,
                    onValueChange = onBudgetTextChange,
                    label = "初始月总预算（可选，如 2000）",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 8.dp)
                )
            }
            OnboardingSwitchRow(
                title = "极简模式",
                subtitle = "隐藏记账页右上角设置入口，改为长按底部「统计」进入设置",
                checked = minimalistMode,
                onCheckedChange = onMinimalistChange
            )
            OnboardingSwitchRow(
                title = "多账本（含 AA 行程账本）",
                subtitle = "开启后长按底部「记账」图标可切换账本或创建多人 AA 行程账单",
                checked = multiLedgerEnabled,
                onCheckedChange = onMultiLedgerChange
            )
        }
    }
}

@Composable
private fun CategoryChipItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    val bg = if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
    else MiuixTheme.colorScheme.surface.copy(alpha = 0.55f)
    val border = if (selected) MiuixTheme.colorScheme.primary
    else MiuixTheme.colorScheme.outline.copy(alpha = 0.25f)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(0.8.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun OnboardingPageRecordingModes(
    cardColor: Color,
    aiEnabled: Boolean,
    onAiEnabledChange: (Boolean) -> Unit,
    aiShowPresets: Boolean,
    onAiShowPresetsChange: (Boolean) -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenAutoTrack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OnboardingPageHeader(
            badge = "记账方式",
            title = "选择你喜欢的记账入口",
            subtitle = "所有高级记账能力均为可选，按需开启，不强行索要任何系统权限。"
        )

        OnboardingCard(cardColor) {
            Text(
                text = "手动记账 & 控制中心磁贴",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "开箱即用。你还可以把柏芸记账的「快速记账」磁贴添加到系统下拉控制中心，随时随地一键记账。",
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }

        OnboardingCard(cardColor) {
            OnboardingSwitchRow(
                title = "启用 AI 记账助手",
                subtitle = "支持一句话记账、账单截图识图、语音输入以及本机账本问答",
                checked = aiEnabled,
                onCheckedChange = onAiEnabledChange
            )
            AnimatedVisibility(visible = aiEnabled) {
                Column {
                    OnboardingSwitchRow(
                        title = "显示 AI 预设问题",
                        subtitle = "进入 AI 记账助手时显示快捷提问胶囊",
                        checked = aiShowPresets,
                        onCheckedChange = onAiShowPresetsChange
                    )
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        text = "去配置 AI 模型与 API Key",
                        onClick = onOpenAiSettings,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        OnboardingCard(cardColor) {
            Text(
                text = "自动记账（无障碍 / 系统接管）",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "支持通过无障碍服务监听微信/支付宝消费通知自动入账，或接入系统自动记账通道（两者互斥，随时可切换）。",
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Spacer(Modifier.height(10.dp))
            TextButton(
                text = "稍后或现在去配置自动记账",
                onClick = onOpenAutoTrack,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun OnboardingPageInteractions(
    cardColor: Color
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OnboardingPageHeader(
            badge = "功能与手势速查",
            title = "这些地方都能点、能滑、能长按",
            subtitle = "一页掌握核心交互与进阶功能，进入主页后也会有轻量的气泡引导。"
        )

        InteractionMarkdownCard(
            cardColor = cardColor,
            section = "记账日历 & 当日详情",
            markdown = """
                - **三态手势日历**：上下拖拽可在 `周历 / 标准月历 / 拉伸月历` 间丝滑切换，左右跟手滑动切换月份。
                - **一镜到底当日详情**：单击日期查看概览，**再点一次已选中日期** 即可同页展开当日详情并补记账单或记录加班。
                - **年视图与快速跳转**：点击左上角 **`X月`** 进入年视图，点击顶栏右侧日期按钮快速跳转指定日期。
                - **快捷记账与 AI 助手**：点击底部 **`收入 / 支出 / 结余`** 切换日历显示维度；**长按顶栏「+」按钮** 直达 AI 记账助手。
            """.trimIndent()
        )

        InteractionMarkdownCard(
            cardColor = cardColor,
            section = "明细、统计与体检报告",
            markdown = """
                - **跟手切周期**：明细与统计页均支持左右跟手滑动切换 `年 / 月 / 周`，上滑收起控制栏后顶栏自动显示当前周期。
                - **饼图下钻与板块定制**：点击饼图扇区直接查看该分类消费清单；点击统计页右上角 **4 宫格图标** 自由开关统计板块。
                - **财务体检报告**：统计页顶栏可生成月度 / 年度财务体检报告，支持左右滑切期与长图分享（可在设置中隐藏）。
            """.trimIndent()
        )

        InteractionMarkdownCard(
            cardColor = cardColor,
            section = "资产、大件与预算",
            markdown = """
                - **左右滑切子页**：预算页可左右滑动切换 `详细预算 / 存储目标`，资产页可左右滑动切换 `我的资产 / 我的大件`。
                - **默认资产与信用详情**：**长按资产卡片** 可设为默认支付账户；**长按负债 / 借出** 卡片进入专属明细与凭证页；点击预算页「月总预算」可直接改额度。
                - **我的大件**：记一笔时可勾选同步加入大件，自动计算服役中 / 已退役的日均成本。
            """.trimIndent()
        )

        InteractionMarkdownCard(
            cardColor = cardColor,
            section = "标签、防重、小组件与多账本",
            markdown = """
                - **`#场景标签`**：备注中输入 `#川西游` 等标签自动归档，进入 `设置 → 标签管理设置` 可集中新增、重命名与跨分类汇总。
                - **自动化与防重复**：支持无障碍自定义规则集导入导出，以及跨通道实时防重复保护与历史重复账单清理。
                - **桌面小组件与多账本**：桌面可添加 `今日可花 / 预算进度 / 收支全景 / 信用还贷` 磨砂小组件；开启多账本后，**长按底部「记账」** 切换账本或创建 AA 协同账本。
            """.trimIndent()
        )
    }
}

@Composable
private fun InteractionMarkdownCard(
    cardColor: Color,
    section: String,
    markdown: String
) {
    val parsed = parseMarkdownAnnotatedString(
        markdown = markdown,
        accentColor = MiuixTheme.colorScheme.primary,
        mutedColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        codeBgColor = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    )
    OnboardingCard(cardColor) {
        Text(
            text = section,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.primary
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = parsed,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            color = MiuixTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun OnboardingPageReady(
    cardColor: Color,
    onOpenBackupImport: () -> Unit,
    onOpenWebDav: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OnboardingPageHeader(
            badge = "准备就绪",
            title = "数据完全属于你",
            subtitle = "所有账单默认保存在手机本地数据库，无广告、无需注册账号，支持随时离线使用与完整导出。"
        )

        OnboardingCard(cardColor) {
            Text(
                text = "从其他记账 App 迁移",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "支持导入主流记账软件、Excel 表格及柏芸记账本地 ZIP 备份，老账单无缝衔接。",
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Spacer(Modifier.height(10.dp))
            TextButton(
                text = "前往设置 → 数据备份与恢复",
                onClick = onOpenBackupImport,
                modifier = Modifier.fillMaxWidth()
            )
        }

        OnboardingCard(cardColor) {
            Text(
                text = "WebDAV 云端自动备份",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "接入坚果云等 WebDAV 服务，每次记账后在后台静默同步，换机不丢账。",
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Spacer(Modifier.height(10.dp))
            TextButton(
                text = "配置 WebDAV 云端备份",
                onClick = onOpenWebDav,
                modifier = Modifier.fillMaxWidth()
            )
        }

        OnboardingCard(cardColor) {
            Text(
                text = "想先看看满载数据时的图表效果？",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "进入主页后可在「设置 → 演示数据」一键体验趋势图、365 天年度热力图与高频去处排行，体验完随时一键清空。",
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
    }
}
