package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.budgetapp.ui.AboutActivity
import com.example.budgetapp.ui.AiSettingActivity
import com.example.budgetapp.ui.AssistantManagerActivity
import com.example.budgetapp.ui.AutoAssetActivity
import com.example.budgetapp.ui.AutoRenewalActivity
import com.example.budgetapp.ui.AutoTrackLogActivity
import com.example.budgetapp.ui.BudgetManagementActivity
import com.example.budgetapp.ui.CategorySettingsActivity
import com.example.budgetapp.ui.CurrencySettingsActivity
import com.example.budgetapp.ui.DefaultPageActivity
import com.example.budgetapp.ui.PhotoBackupSettingsActivity
import com.example.budgetapp.ui.RecurringTransactionActivity
import com.example.budgetapp.ui.SecuritySettingsActivity
import com.example.budgetapp.ui.ThemeSettingsActivity
import com.example.budgetapp.ui.WebdavSettingsActivity
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch

interface MiuixSettingsCallbacks {
    fun onBackupAction(actionKey: String)
}

object MiuixSettingsEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity, callbacks: MiuixSettingsCallbacks) {
        activity.setContent {
            MiuixSettingsScreen(
                onBack = { activity.finish() },
                callbacks = callbacks
            )
        }
    }
}

@Composable
fun MiuixSettingsScreen(
    onBack: () -> Unit,
    callbacks: MiuixSettingsCallbacks
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }

    var colorMode by remember { mutableIntStateOf(ThemeConfig.getMiuixColorMode(context)) }
    var hideOvertime by remember { mutableStateOf(ThemeConfig.isHideOvertimeEnabled(context)) }
    var minimalist by remember { mutableStateOf(prefs.getBoolean("minimalist_mode", false)) }
    var singleLineRemark by remember { mutableStateOf(ThemeConfig.isSingleLineRemarkEnabled(context)) }
    var hapticEnabled by remember { mutableStateOf(com.example.budgetapp.util.HapticUtils.isEnabled(context)) }
    var hapticScopeVersion by remember { mutableIntStateOf(0) }
    val hapticScopes = remember { com.example.budgetapp.util.HapticUtils.Scope.values().toList() }
    val enabledHapticScopeCount = remember(hapticScopeVersion, hapticEnabled) {
        com.example.budgetapp.util.HapticUtils.getEnabledScopeCount(context)
    }
    var demoMode by remember { mutableStateOf(com.example.budgetapp.util.DemoModeManager.isDemoMode(context)) }
    var demoSwitching by remember { mutableStateOf(false) }
    val hostView = androidx.compose.ui.platform.LocalView.current

    val appPrefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val displayItems = remember(hideOvertime) {
        if (hideOvertime) listOf("结余", "收入", "支出") else listOf("结余", "收入", "支出", "加班")
    }
    val quickItems = remember { listOf("进入账单详情页", "直接进入记一笔", "直接进入AI记账助手") }
    var displayMode by remember {
        mutableIntStateOf(
            appPrefs.getInt("default_record_mode", 0)
                .let { if (hideOvertime && it >= 3) 0 else it }
                .coerceIn(0, displayItems.lastIndex)
        )
    }
    var quickMode by remember {
        mutableIntStateOf(appPrefs.getInt("quick_record_mode", 0).coerceIn(0, quickItems.lastIndex))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                colorMode = ThemeConfig.getMiuixColorMode(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val colorModeLabel = ThemeConfig.MIUIX_COLOR_MODE_LABELS.getOrElse(colorMode) { "跟随系统" }

    var subPage by remember { mutableIntStateOf(0) } // 0=主设置, 1=加班薪资标准, 2=数据备份与恢复, 3=振动控件细分
    var renderedSubPage by remember { mutableIntStateOf(0) }
    if (subPage != 0) {
        renderedSubPage = subPage
    }
    val mainParallax by animateFloatAsState(
        targetValue = if (subPage != 0) 1f else 0f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "settingsSubPageParallax"
    )
    BackHandler(enabled = subPage != 0) {
        hapticEnabled = com.example.budgetapp.util.HapticUtils.isEnabled(context)
        hapticScopeVersion++
        subPage = 0
    }

    // 主设置页始终保持在组合树中，退出子页时完整保留滚动位置与标题栏折叠状态
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = -size.width * 0.12f * mainParallax
                }
        ) {
            MiuixAdaptiveScaffold(
            title = "设置",
            onBack = onBack,
            colorMode = colorMode
        ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                item {
                    SmallTitle(text = "外观与体验")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperArrow(
                            title = "主题设置",
                            summary = "Miuix · $colorModeLabel",
                            onClick = { context.startActivity(Intent(context, ThemeSettingsActivity::class.java)) }
                        )
                        SuperArrow(
                            title = "应用默认页面设置",
                            onClick = { context.startActivity(Intent(context, DefaultPageActivity::class.java)) }
                        )
                        SuperDropdown(
                            title = "记账界面默认显示",
                            summary = displayItems[displayMode],
                            items = displayItems,
                            selectedIndex = displayMode,
                            onSelectedIndexChange = { idx ->
                                displayMode = idx
                                appPrefs.edit().putInt("default_record_mode", idx).apply()
                                Toast.makeText(context, "已设置为默认显示: ${displayItems[idx]}", Toast.LENGTH_SHORT).show()
                            }
                        )
                        SuperDropdown(
                            title = "快捷按钮设置",
                            summary = quickItems[quickMode],
                            items = quickItems,
                            selectedIndex = quickMode,
                            onSelectedIndexChange = { idx ->
                                quickMode = idx
                                appPrefs.edit().putInt("quick_record_mode", idx).apply()
                                Toast.makeText(context, "已设置为: ${quickItems[idx]}", Toast.LENGTH_SHORT).show()
                            }
                        )
                        SuperSwitch(
                            title = "振动",
                            summary = "开启点击、滑动与切换的触感反馈",
                            checked = hapticEnabled,
                            onCheckedChange = { checked ->
                                hapticEnabled = checked
                                com.example.budgetapp.util.HapticUtils.setEnabled(context, checked)
                                if (checked) {
                                    com.example.budgetapp.util.HapticUtils.toggle(hostView, true)
                                }
                            }
                        )
                        if (hapticEnabled) {
                            SuperArrow(
                                title = "振动控件细分",
                                summary = "已开启 $enabledHapticScopeCount/${hapticScopes.size} 项（导航栏、日历、选择器等）",
                                onClick = { subPage = 3 }
                            )
                        }
                        SuperSwitch(
                            title = "账单备注单行显示",
                            summary = "开启后账单列表中的长备注仅显示一行，超出以“...”省略",
                            checked = singleLineRemark,
                            onCheckedChange = { checked ->
                                singleLineRemark = checked
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                ThemeConfig.setSingleLineRemarkEnabled(context, checked)
                            }
                        )
                        SuperSwitch(
                            title = "隐藏加班",
                            summary = "开启后隐藏所有加班相关入口与统计",
                            checked = hideOvertime,
                            onCheckedChange = { checked ->
                                hideOvertime = checked
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                ThemeConfig.setHideOvertimeEnabled(context, checked)
                                if (checked && displayMode >= 3) {
                                    displayMode = 0
                                }
                                Toast.makeText(
                                    context,
                                    if (checked) "已隐藏加班元素" else "已显示加班元素",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        )
                        SuperSwitch(
                            title = "极简模式",
                            summary = "精简主界面视觉元素",
                            checked = minimalist,
                            onCheckedChange = { checked ->
                                minimalist = checked
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                prefs.edit().putBoolean("minimalist_mode", checked).apply()
                                Toast.makeText(
                                    context,
                                    if (checked) "极简模式已开启" else "极简模式已关闭",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        )
                    }
                }

                item {
                    SmallTitle(text = "记账与财务")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperArrow(
                            title = "分类预设设置",
                            onClick = { context.startActivity(Intent(context, CategorySettingsActivity::class.java)) }
                        )
                        SuperArrow(
                            title = "预算管理设置",
                            onClick = { context.startActivity(Intent(context, BudgetManagementActivity::class.java)) }
                        )
                        SuperArrow(
                            title = "资产设置",
                            onClick = { context.startActivity(Intent(context, AutoAssetActivity::class.java)) }
                        )
                        SuperArrow(
                            title = "货币单位设置",
                            onClick = { context.startActivity(Intent(context, CurrencySettingsActivity::class.java)) }
                        )
                        SuperArrow(
                            title = "周期记账设置",
                            onClick = { context.startActivity(Intent(context, RecurringTransactionActivity::class.java)) }
                        )
                        SuperArrow(
                            title = "自动续费设置",
                            onClick = { context.startActivity(Intent(context, AutoRenewalActivity::class.java)) }
                        )
                        if (!hideOvertime) {
                            SuperArrow(
                                title = "加班薪资标准",
                                onClick = { subPage = 1 }
                            )
                        }
                    }
                }

                item {
                    SmallTitle(text = "智能与自动化")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperArrow(
                            title = "AI 记账配置",
                            onClick = { context.startActivity(Intent(context, AiSettingActivity::class.java)) }
                        )
                        SuperArrow(
                            title = "记账助手设置",
                            onClick = { context.startActivity(Intent(context, AssistantManagerActivity::class.java)) }
                        )
                        SuperArrow(
                            title = "日志",
                            onClick = { context.startActivity(Intent(context, AutoTrackLogActivity::class.java)) }
                        )
                    }
                }

                item {
                    SmallTitle(text = "数据与安全")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperArrow(
                            title = "数据备份与恢复",
                            onClick = { subPage = 2 }
                        )
                        SuperArrow(
                            title = "WebDAV 云端备份",
                            onClick = { context.startActivity(Intent(context, WebdavSettingsActivity::class.java)) }
                        )
                        SuperArrow(
                            title = "照片备注设置",
                            onClick = { context.startActivity(Intent(context, PhotoBackupSettingsActivity::class.java)) }
                        )
                        SuperArrow(
                            title = "密码与生物识别",
                            onClick = { context.startActivity(Intent(context, SecuritySettingsActivity::class.java)) }
                        )
                        SuperSwitch(
                            title = "演示数据",
                            summary = "开启后使用虚拟数据覆盖显示，关闭后恢复原数据",
                            checked = demoMode,
                            enabled = !demoSwitching,
                            onCheckedChange = { checked ->
                                if (demoSwitching) return@SuperSwitch
                                demoSwitching = true
                                demoMode = checked
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                if (checked) {
                                    com.example.budgetapp.util.DemoModeManager.enableDemoMode(context) {
                                        demoSwitching = false
                                        Toast.makeText(context, "已切换至演示数据", Toast.LENGTH_SHORT).show()
                                        com.example.budgetapp.util.DemoModeManager.restartToMain(context)
                                    }
                                } else {
                                    com.example.budgetapp.util.DemoModeManager.disableDemoMode(context) {
                                        demoSwitching = false
                                        Toast.makeText(context, "已恢复原有数据", Toast.LENGTH_SHORT).show()
                                        com.example.budgetapp.util.DemoModeManager.restartToMain(context)
                                    }
                                }
                            }
                        )
                    }
                }

                item {
                    SmallTitle(text = "其他")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperArrow(
                            title = "关于",
                            onClick = { context.startActivity(Intent(context, AboutActivity::class.java)) }
                        )
                    }
                }
            }
        }
        }

        if (mainParallax > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.14f * mainParallax))
            )
        }

        AnimatedVisibility(
            visible = subPage != 0,
            enter = slideInHorizontally(
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                initialOffsetX = { fullWidth -> fullWidth }
            ) + fadeIn(animationSpec = tween(durationMillis = 160)),
            exit = slideOutHorizontally(
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                targetOffsetX = { fullWidth -> fullWidth }
            ) + fadeOut(animationSpec = tween(durationMillis = 180))
        ) {
            when (renderedSubPage) {
                1 -> MiuixOvertimeSettingsPage(onBack = { subPage = 0 })
                2 -> MiuixBackupRestorePage(
                    onBack = { subPage = 0 },
                    onAction = { key -> callbacks.onBackupAction(key) }
                )
                3 -> MiuixHapticSettingsPage(
                    onBack = {
                        hapticEnabled = com.example.budgetapp.util.HapticUtils.isEnabled(context)
                        hapticScopeVersion++
                        subPage = 0
                    }
                )
            }
        }
    }
}

@Composable
private fun MiuixHapticSettingsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val hostView = androidx.compose.ui.platform.LocalView.current
    var globalEnabled by remember { mutableStateOf(com.example.budgetapp.util.HapticUtils.isEnabled(context)) }
    var scopeVersion by remember { mutableIntStateOf(0) }
    val scopes = remember { com.example.budgetapp.util.HapticUtils.Scope.values().toList() }
    val enabledCount = remember(scopeVersion, globalEnabled) {
        com.example.budgetapp.util.HapticUtils.getEnabledScopeCount(context)
    }

    MiuixAdaptiveScaffold(
        title = "振动控件细分",
        onBack = onBack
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
                SmallTitle(text = "总开关")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "开启振动反馈",
                        summary = if (globalEnabled) "已开启 $enabledCount/${scopes.size} 类控件触感反馈" else "已关闭全部触感反馈",
                        checked = globalEnabled,
                        onCheckedChange = { checked ->
                            globalEnabled = checked
                            com.example.budgetapp.util.HapticUtils.setEnabled(context, checked)
                            if (checked) {
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, true)
                            }
                        }
                    )
                }
            }

            if (globalEnabled) {
                item {
                    SmallTitle(text = "按控件细分")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        scopes.forEach { scope ->
                            val checked = remember(scopeVersion, scope) {
                                com.example.budgetapp.util.HapticUtils.isScopeFlagEnabled(context, scope)
                            }
                            SuperSwitch(
                                title = scope.title,
                                summary = scope.summary,
                                checked = checked,
                                onCheckedChange = { enabled ->
                                    com.example.budgetapp.util.HapticUtils.setScopeEnabled(context, scope, enabled)
                                    scopeVersion++
                                    if (enabled) {
                                        com.example.budgetapp.util.HapticUtils.preview(hostView, scope)
                                    }
                                }
                            )
                        }
                    }
                }

                item {
                    TextButton(
                        text = if (enabledCount == scopes.size) "全部关闭" else "全部开启",
                        onClick = {
                            val target = enabledCount != scopes.size
                            scopes.forEach { s ->
                                com.example.budgetapp.util.HapticUtils.setScopeEnabled(context, s, target)
                            }
                            scopeVersion++
                            if (target) {
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, true)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}
