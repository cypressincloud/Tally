package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Help
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.KeywordSettingActivity
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.RecurringRule
import com.example.budgetapp.database.RenewalItem
import com.example.budgetapp.ui.AiCategoryRuleActivity
import com.example.budgetapp.ui.AiGuideActivity
import com.example.budgetapp.ui.AiModelManagerActivity
import com.example.budgetapp.ui.AiPromptEditorActivity
import com.example.budgetapp.ui.VectorLearningActivity
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.RecurringTransactionManager
import com.example.budgetapp.util.ScreenshotAutoSaveManager
import com.example.budgetapp.util.ShizukuManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.vector.VectorConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import com.example.budgetapp.xiaoai.XiaoAiHookConfig
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.FloatingActionButton
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Calendar
import java.util.Locale

// =====================================================================
// 1. AiSettingActivity (AI 记账配置)
// =====================================================================
object MiuixAiSettingEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixAiSettingScreen(onBack = { activity.finish() })
        }
    }
}

@Composable
internal fun MiuixAiSettingScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val navigator = LocalMiuixSettingsNavigator.current
    val initial = remember { AiConfig.load(context) }
    val screenshotMgr = remember { ScreenshotAutoSaveManager(context) }
    val appPrefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }

    var enabled by remember { mutableStateOf(initial.enabled) }
    var silentRecording by remember { mutableStateOf(AiConfig.isSilentAiRecordingEnabled(context)) }
    var screenshotAutoSave by remember { mutableStateOf(screenshotMgr.isEnabled) }
    var saveChatHistory by remember {
        mutableStateOf(com.example.budgetapp.ai.AiChatHistoryManager.isSaveHistoryEnabled(context))
    }
    var showPresetQuestions by remember {
        mutableStateOf(AiConfig.isShowPresetQuestionsEnabled(context))
    }

    var baseUrl by remember { mutableStateOf(initial.baseUrl ?: "") }
    var apiKey by remember { mutableStateOf(initial.apiKey ?: "") }

    var textModel by remember { mutableStateOf(initial.textModel ?: "") }
    var textBaseUrl by remember { mutableStateOf(initial.textBaseUrl ?: "") }
    var textApiKey by remember { mutableStateOf(initial.textApiKey ?: "") }

    var visionModel by remember { mutableStateOf(initial.visionModel ?: "") }
    var visionBaseUrl by remember { mutableStateOf(initial.visionBaseUrl ?: "") }
    var visionApiKey by remember { mutableStateOf(initial.visionApiKey ?: "") }

    var audioModel by remember { mutableStateOf(initial.audioModel ?: "") }
    var audioBaseUrl by remember { mutableStateOf(initial.audioBaseUrl ?: "") }
    var audioApiKey by remember { mutableStateOf(initial.audioApiKey ?: "") }

    var selectedModelTab by remember { mutableIntStateOf(0) } // 0=文本, 1=视觉, 2=音频
    var showProfilePicker by remember { mutableStateOf(false) }

    MiuixAdaptiveScaffold(
        title = "AI 记账配置",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Help,
                contentDescription = "配置指南",
                onClick = {
                    navigator?.invoke(MiuixSettingsRoute.AiGuide)
                        ?: context.startActivity(Intent(context, AiGuideActivity::class.java))
                },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 12.dp,
                bottom = paddingValues.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                item {
                    SmallTitle(text = "功能开关")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperSwitch(
                            title = "启用 AI 记账",
                            summary = "通过文本、图片或语音智能解析账单",
                            checked = enabled,
                            onCheckedChange = { enabled = it }
                        )
                        SuperSwitch(
                            title = "AI 静默记账",
                            summary = "解析完成后自动入账，无需每次弹窗确认",
                            checked = silentRecording,
                            onCheckedChange = {
                                silentRecording = it
                                AiConfig.setSilentAiRecordingEnabled(context, it)
                            }
                        )
                        SuperSwitch(
                            title = "截图自动保存为照片备注",
                            summary = "AI 识图记账时自动保存原截图到照片备注目录",
                            checked = screenshotAutoSave,
                            onCheckedChange = {
                                screenshotAutoSave = it
                                screenshotMgr.isEnabled = it
                            }
                        )
                        SuperSwitch(
                            title = "保存对话历史记录",
                            summary = "开启后自动保存 AI 记账助手对话，默认不保存",
                            checked = saveChatHistory,
                            onCheckedChange = {
                                saveChatHistory = it
                                com.example.budgetapp.ai.AiChatHistoryManager.setSaveHistoryEnabled(context, it)
                            }
                        )
                        SuperSwitch(
                            title = "显示预设问题",
                            summary = "进入 AI 记账助手时显示快捷提问胶囊，关闭后界面更简洁",
                            checked = showPresetQuestions,
                            onCheckedChange = {
                                showPresetQuestions = it
                                AiConfig.setShowPresetQuestionsEnabled(context, it)
                            }
                        )
                    }
                }

                item {
                    val stripBreaks: (String) -> String = { it.replace("\r", "").replace("\n", "") }
                    SmallTitle(text = "默认连接信息")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TextField(
                                value = baseUrl,
                                onValueChange = { baseUrl = stripBreaks(it) },
                                label = "Base URL (如 https://api.openai.com/v1)",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextField(
                                value = apiKey,
                                onValueChange = { apiKey = stripBreaks(it) },
                                label = "API Key",
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                item {
                    val stripBreaks: (String) -> String = { it.replace("\r", "").replace("\n", "") }
                    SmallTitle(text = "模型配置（可单独设置 API 地址与 Key）")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MiuixSlidingTabRow(
                                tabs = listOf("文本模型", "视觉模型", "音频模型"),
                                selectedTabIndex = selectedModelTab,
                                onTabSelected = { selectedModelTab = it }
                            )

                            when (selectedModelTab) {
                                0 -> {
                                    TextField(
                                        value = textModel,
                                        onValueChange = { textModel = stripBreaks(it) },
                                        label = "文本模型名称（必填）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextField(
                                        value = textBaseUrl,
                                        onValueChange = { textBaseUrl = stripBreaks(it) },
                                        label = "独立 API 地址（留空使用默认）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextField(
                                        value = textApiKey,
                                        onValueChange = { textApiKey = stripBreaks(it) },
                                        label = "独立 API Key（留空使用默认）",
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                1 -> {
                                    TextField(
                                        value = visionModel,
                                        onValueChange = { visionModel = stripBreaks(it) },
                                        label = "视觉模型名称（截图记账必填）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextField(
                                        value = visionBaseUrl,
                                        onValueChange = { visionBaseUrl = stripBreaks(it) },
                                        label = "独立 API 地址（留空使用默认）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextField(
                                        value = visionApiKey,
                                        onValueChange = { visionApiKey = stripBreaks(it) },
                                        label = "独立 API Key（留空使用默认）",
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                else -> {
                                    TextField(
                                        value = audioModel,
                                        onValueChange = { audioModel = stripBreaks(it) },
                                        label = "音频模型名称（可选，用于语音）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextField(
                                        value = audioBaseUrl,
                                        onValueChange = { audioBaseUrl = stripBreaks(it) },
                                        label = "独立 API 地址（留空使用默认）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextField(
                                        value = audioApiKey,
                                        onValueChange = { audioApiKey = stripBreaks(it) },
                                        label = "独立 API Key（留空使用默认）",
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TextButton(
                                    text = "选择预设",
                                    onClick = { showProfilePicker = true },
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    text = "保存 AI 配置",
                                    onClick = {
                                        val cfg = AiConfig.load(context).apply {
                                            this.enabled = enabled
                                            this.baseUrl = AiConfig.sanitizeSingleLine(baseUrl)
                                            this.apiKey = AiConfig.sanitizeSingleLine(apiKey)
                                            this.textModel = AiConfig.sanitizeSingleLine(textModel)
                                            this.textBaseUrl = AiConfig.sanitizeSingleLine(textBaseUrl)
                                            this.textApiKey = AiConfig.sanitizeSingleLine(textApiKey)
                                            this.visionModel = AiConfig.sanitizeSingleLine(visionModel)
                                            this.visionBaseUrl = AiConfig.sanitizeSingleLine(visionBaseUrl)
                                            this.visionApiKey = AiConfig.sanitizeSingleLine(visionApiKey)
                                            this.audioModel = AiConfig.sanitizeSingleLine(audioModel)
                                            this.audioBaseUrl = AiConfig.sanitizeSingleLine(audioBaseUrl)
                                            this.audioApiKey = AiConfig.sanitizeSingleLine(audioApiKey)
                                        }
                                        if (cfg.enabled && !cfg.isTextReady()) {
                                            Toast.makeText(context, "启用 AI 记账前请先填写文本模型与连接信息", Toast.LENGTH_LONG).show()
                                        } else {
                                            cfg.save(context)
                                            Toast.makeText(context, "AI 配置已保存", Toast.LENGTH_SHORT).show()
                                            onBack()
                                        }
                                    },
                                    modifier = Modifier.weight(1.4f),
                                    colors = ButtonDefaults.textButtonColorsPrimary()
                                )
                            }
                        }
                    }
                }

                item {
                    SmallTitle(text = "进阶配置")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperArrow(
                            title = "模型预设管理",
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.AiModelManager())
                                    ?: context.startActivity(Intent(context, AiModelManagerActivity::class.java))
                            }
                        )
                        SuperArrow(
                            title = "AI 分类关键字规则",
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.AiCategoryRule)
                                    ?: context.startActivity(Intent(context, AiCategoryRuleActivity::class.java))
                            }
                        )
                        SuperArrow(
                            title = "AI 识别提示词编辑",
                            onClick = { context.startActivity(Intent(context, AiPromptEditorActivity::class.java)) }
                        )
                        SuperArrow(
                            title = "AI 记账配置指南",
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.AiGuide)
                                    ?: context.startActivity(Intent(context, AiGuideActivity::class.java))
                            }
                        )
                    }
                }
            }
        }

    val currentModelType = when (selectedModelTab) {
        1 -> "vision"
        2 -> "audio"
        else -> "text"
    }
    val currentModelTitle = when (selectedModelTab) {
        1 -> "视觉模型预设"
        2 -> "音频模型预设"
        else -> "文本模型预设"
    }
    WindowDialog(
        show = showProfilePicker,
        title = currentModelTitle,
        onDismissRequest = { showProfilePicker = false }
    ) {
        val profiles = remember(showProfilePicker, currentModelType) {
            com.example.budgetapp.ai.AiModelProfile.loadProfilesByType(context, currentModelType)
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (profiles.isEmpty()) {
                Text(
                    text = "暂无已保存的$currentModelTitle",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            } else {
                profiles.forEach { p ->
                    SuperArrow(
                        title = p.name.orEmpty(),
                        summary = p.modelName.orEmpty(),
                        onClick = {
                            when (selectedModelTab) {
                                0 -> {
                                    textModel = p.modelName.orEmpty()
                                    textBaseUrl = p.baseUrl.orEmpty()
                                    textApiKey = p.apiKey.orEmpty()
                                }
                                1 -> {
                                    visionModel = p.modelName.orEmpty()
                                    visionBaseUrl = p.baseUrl.orEmpty()
                                    visionApiKey = p.apiKey.orEmpty()
                                }
                                else -> {
                                    audioModel = p.modelName.orEmpty()
                                    audioBaseUrl = p.baseUrl.orEmpty()
                                    audioApiKey = p.apiKey.orEmpty()
                                }
                            }
                            Toast.makeText(context, "已应用配置：${p.name}", Toast.LENGTH_SHORT).show()
                            showProfilePicker = false
                        }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showProfilePicker = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "管理预设",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        showProfilePicker = false
                        navigator?.invoke(MiuixSettingsRoute.AiModelManager(currentModelType))
                            ?: context.startActivity(
                                Intent(context, AiModelManagerActivity::class.java)
                                    .putExtra("model_type", currentModelType)
                            )
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

// =====================================================================
// 2. AssistantManagerActivity (记账助手设置)
// =====================================================================
object MiuixAssistantManagerEntry {
    @JvmStatic
    fun attach(
        activity: ComponentActivity,
        onToggleShizuku: java.util.function.Consumer<Boolean>
    ) {
        activity.setContent {
            MiuixAssistantManagerScreen(
                onToggleShizuku = { checked -> onToggleShizuku.accept(checked) },
                onBack = { activity.finish() }
            )
        }
    }
}

@Composable
private fun MiuixAssistantManagerScreen(
    onToggleShizuku: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val config = remember { AssistantConfig(context) }
    val assistantSp = remember { context.getSharedPreferences("assistant_settings", Context.MODE_PRIVATE) }

    var autoTrack by remember { mutableStateOf(config.isEnabled) }
    var assetsEnabled by remember { mutableStateOf(config.isAssetsEnabled) }
    var detailsEnabled by remember { mutableStateOf(config.isDetailsEnabled) }
    var vectorEnabled by remember { mutableStateOf(VectorConfig.isEnabled(context)) }
    var xiaoAiEnabled by remember { mutableStateOf(XiaoAiHookConfig.isEnabled(context)) }
    var xiaoAiAutoBk by remember { mutableStateOf(XiaoAiHookConfig.isAutoBookkeepingEnabled(context)) }
    var xiaoAiFallbackAi by remember { mutableStateOf(XiaoAiHookConfig.isFallbackAiEnabled(context)) }
    var xiaoAiFallbackSilent by remember { mutableStateOf(XiaoAiHookConfig.isFallbackAiSilent(context)) }
    var shizukuEnabled by remember { mutableStateOf(assistantSp.getBoolean("shizuku_keep_alive_enabled", false)) }
    val shizukuStatus = remember(shizukuEnabled) {
        when {
            ShizukuManager.hasShizukuPermission() -> "Shizuku 已授权"
            else -> "未授权或未运行"
        }
    }

    MiuixAdaptiveScaffold(
        title = "记账助手设置",
        onBack = onBack
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 12.dp,
                bottom = paddingValues.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                item {
                    SmallTitle(text = "核心模块")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperSwitch(
                            title = "无障碍自动记账",
                            summary = if (xiaoAiEnabled && xiaoAiAutoBk) {
                                "已由小爱自动记账接管（开启本项将自动停用小爱自动记账接管）"
                            } else {
                                "监听微信/支付宝等支付页面自动弹出记账"
                            },
                            checked = autoTrack,
                            onCheckedChange = {
                                autoTrack = it
                                config.isEnabled = it
                                if (it && xiaoAiAutoBk) {
                                    xiaoAiAutoBk = false
                                    XiaoAiHookConfig.setAutoBookkeepingEnabled(context, false)
                                    Toast.makeText(context, "已开启无障碍自动记账，并自动停用小爱自动记账接管", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        SuperSwitch(
                            title = "显示资产模块",
                            summary = "在底部导航栏显示资产管理页",
                            checked = assetsEnabled,
                            onCheckedChange = {
                                assetsEnabled = it
                                config.isAssetsEnabled = it
                            }
                        )
                        SuperSwitch(
                            title = "显示明细模块",
                            summary = "在底部导航栏显示账单明细页",
                            checked = detailsEnabled,
                            onCheckedChange = {
                                detailsEnabled = it
                                config.isDetailsEnabled = it
                            }
                        )
                    }
                }

                item {
                    SmallTitle(text = "智能增强与保活")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperSwitch(
                            title = "本地向量智能分类",
                            summary = "离线语义模型自动预测账单分类",
                            checked = vectorEnabled,
                            onCheckedChange = {
                                vectorEnabled = it
                                VectorConfig.setEnabled(context, it)
                            }
                        )
                        if (vectorEnabled) {
                            var presetSeedEnabled by remember { mutableStateOf(VectorConfig.isPresetSeedEnabled(context)) }
                            SuperSwitch(
                                title = "内置中文消费预训练库",
                                summary = "冷启动自动识别国内常见品牌与账单；优先级始终低于本机账单，修改历史账单会强纠正",
                                checked = presetSeedEnabled,
                                onCheckedChange = {
                                    presetSeedEnabled = it
                                    VectorConfig.setPresetSeedEnabled(context, it)
                                    com.example.budgetapp.vector.CategoryVectorStore.get(context).invalidateAll()
                                }
                            )
                        }
                        SuperArrow(
                            title = "向量学习与样本管理",
                            onClick = { context.startActivity(Intent(context, VectorLearningActivity::class.java)) }
                        )
                        SuperSwitch(
                            title = "澎湃 OS 小爱 AI 记账劫持",
                            summary = "需在 LSPosed 中启用本模块并勾选小爱/钱包",
                            checked = xiaoAiEnabled,
                            onCheckedChange = {
                                xiaoAiEnabled = it
                                XiaoAiHookConfig.setEnabled(context, it)
                            }
                        )
                        if (xiaoAiEnabled) {
                            SuperSwitch(
                                title = "接管小爱自动记账",
                                summary = "同步微信/支付宝/短信/美团等自动记账；开启后将自动停用本应用无障碍自动记账，避免重复",
                                checked = xiaoAiAutoBk,
                                onCheckedChange = {
                                    xiaoAiAutoBk = it
                                    XiaoAiHookConfig.setAutoBookkeepingEnabled(context, it)
                                    if (it && autoTrack) {
                                        autoTrack = false
                                        config.isEnabled = false
                                        Toast.makeText(context, "已开启小爱自动记账接管，并自动停用本应用无障碍自动记账", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )
                            val localOnlyMode = com.example.budgetapp.util.LocalOnlyModeManager.isLocalOnly
                            if (!localOnlyMode) {
                                SuperSwitch(
                                    title = "未触发小爱记账时转内置 AI",
                                    summary = "三指上滑未命中原生记账时，自动把截图交给项目内 AI 识别",
                                    checked = xiaoAiFallbackAi,
                                    onCheckedChange = {
                                        xiaoAiFallbackAi = it
                                        XiaoAiHookConfig.setFallbackAiEnabled(context, it)
                                    }
                                )
                                if (xiaoAiFallbackAi) {
                                    SuperSwitch(
                                        title = "重定向 AI 静默入库",
                                        summary = "关闭时即时弹出记账确认悬浮窗；开启后直接后台静默入账",
                                        checked = xiaoAiFallbackSilent,
                                        onCheckedChange = {
                                            xiaoAiFallbackSilent = it
                                            XiaoAiHookConfig.setFallbackAiSilent(context, it)
                                        }
                                    )
                                }
                            }
                        }
                        SuperSwitch(
                            title = "Shizuku 无障碍保活",
                            summary = shizukuStatus,
                            checked = shizukuEnabled,
                            onCheckedChange = {
                                shizukuEnabled = it
                                assistantSp.edit().putBoolean("shizuku_keep_alive_enabled", it).apply()
                                onToggleShizuku(it)
                            }
                        )
                    }
                }

                item {
                    SmallTitle(text = "关键字与系统权限")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperArrow(
                            title = "收支关键字管理",
                            onClick = { context.startActivity(Intent(context, KeywordSettingActivity::class.java)) }
                        )
                        SuperArrow(
                            title = "系统无障碍服务设置",
                            onClick = {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                } catch (_: Exception) {
                                    Toast.makeText(context, "无法打开无障碍设置", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        SuperArrow(
                            title = "系统悬浮窗权限设置",
                            onClick = {
                                try {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                    )
                                } catch (_: Exception) {
                                    Toast.makeText(context, "无法打开悬浮窗设置", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
            }
        }
}

// =====================================================================
// 3. AutoRenewalActivity (自动续费设置)
// =====================================================================
object MiuixAutoRenewalEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixAutoRenewalScreen(onBack = { activity.finish() })
        }
    }
}

@Composable
internal fun MiuixAutoRenewalScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val config = remember { AssistantConfig(context) }
    var itemsList by remember { mutableStateOf(config.renewalList) }
    var showDialog by remember { mutableStateOf(false) }
    var editIndex by remember { mutableIntStateOf(-1) }

    MiuixAdaptiveScaffold(
        title = "自动续费设置",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Add,
                contentDescription = "添加续费提醒",
                onClick = {
                    editIndex = -1
                    showDialog = true
                },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 88.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                item {
                    SmallTitle(text = "订阅与续费项目 (${itemsList.size})")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        if (itemsList.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 36.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "暂无续费提醒，点击右上角「+」添加",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                itemsList.forEachIndexed { idx, item ->
                                    val periodDesc = when (item.period) {
                                        "Year" -> "每年 ${item.month}月${item.day}日"
                                        "Custom" -> "每 ${item.durationValue} ${item.durationUnit}（起算 ${item.year}-${item.month}-${item.day}）"
                                        else -> "每月 ${item.day} 日"
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                editIndex = idx
                                                showDialog = true
                                            }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.`object` ?: "未命名订阅",
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MiuixTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = periodDesc,
                                                fontSize = 13.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            )
                                        }
                                        val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                                        Text(
                                            text = if (isMasked) com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
                                            else "¥${String.format(Locale.US, "%.2f", item.amount)}",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.error
                                        )
                                        IconButton(onClick = {
                                            val next = itemsList.toMutableList().apply { removeAt(idx) }
                                            config.saveRenewalList(next)
                                            itemsList = next
                                        }) {
                                            Icon(
                                                MiuixIcons.Regular.Delete,
                                                contentDescription = "删除",
                                                tint = MiuixTheme.colorScheme.error
                                            )
                                        }
                                    }
                                    if (idx < itemsList.lastIndex) {
                                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val editing = itemsList.getOrNull(editIndex)
            val cal = Calendar.getInstance()
            var name by remember { mutableStateOf("") }
            var amount by remember { mutableStateOf("") }
            var periodIdx by remember { mutableIntStateOf(0) }
            var monthStr by remember { mutableStateOf((cal.get(Calendar.MONTH) + 1).toString()) }
            var dayStr by remember { mutableStateOf(cal.get(Calendar.DAY_OF_MONTH).toString()) }
            LaunchedEffect(showDialog, editIndex) {
                if (showDialog) {
                    val item = itemsList.getOrNull(editIndex)
                    val c = Calendar.getInstance()
                    name = item?.`object` ?: ""
                    amount = item?.let { String.format(Locale.US, "%.2f", it.amount) } ?: ""
                    periodIdx = when (item?.period) {
                        "Year" -> 1
                        "Custom" -> 2
                        else -> 0
                    }
                    monthStr = (item?.month ?: (c.get(Calendar.MONTH) + 1)).toString()
                    dayStr = (item?.day ?: c.get(Calendar.DAY_OF_MONTH)).toString()
                }
            }

            WindowDialog(
                show = showDialog,
                title = if (editing == null) "新增续费提醒" else "修改续费提醒",
                onDismissRequest = { showDialog = false }
            ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        TabRow(
                            tabs = listOf("每月", "每年", "自定义"),
                            selectedTabIndex = periodIdx,
                            onTabSelected = { periodIdx = it }
                        )
                        TextField(
                            value = name,
                            onValueChange = { name = it },
                            label = "项目名称（如：Apple Music、视频会员）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextField(
                            value = amount,
                            onValueChange = { if (it.isEmpty() || it.matches(Regex("^\\d*\\.?\\d{0,2}$"))) amount = it },
                            label = "续费金额 (¥)",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            if (periodIdx != 0) {
                                TextField(
                                    value = monthStr,
                                    onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) monthStr = it },
                                    label = "月份 (1-12)",
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            TextField(
                                value = dayStr,
                                onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) dayStr = it },
                                label = "日期 (1-31)",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextButton(text = "取消", onClick = { showDialog = false }, modifier = Modifier.weight(1f))
                            TextButton(
                                text = "保存",
                                onClick = {
                                    val amt = amount.toFloatOrNull()
                                    if (name.isBlank() || amt == null || amt <= 0f) {
                                        Toast.makeText(context, "请填写有效名称和金额", Toast.LENGTH_SHORT).show()
                                        return@TextButton
                                    }
                                    val saveItem = editing ?: RenewalItem()
                                    saveItem.`object` = name.trim()
                                    saveItem.amount = amt
                                    saveItem.period = when (periodIdx) {
                                        1 -> "Year"
                                        2 -> "Custom"
                                        else -> "Month"
                                    }
                                    saveItem.year = cal.get(Calendar.YEAR)
                                    saveItem.month = (monthStr.toIntOrNull() ?: 1).coerceIn(1, 12)
                                    saveItem.day = (dayStr.toIntOrNull() ?: 1).coerceIn(1, 31)
                                    if (periodIdx == 2) {
                                        saveItem.durationValue = saveItem.durationValue.coerceAtLeast(1)
                                        if (saveItem.durationUnit.isNullOrEmpty()) saveItem.durationUnit = "Month"
                                    }
                                    val next = itemsList.toMutableList()
                                    if (editIndex < 0) next.add(saveItem) else next[editIndex] = saveItem
                                    config.saveRenewalList(next)
                                    itemsList = next
                                    showDialog = false
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                }
        }
}

// =====================================================================
// 4. RecurringTransactionActivity (周期记账设置)
// =====================================================================
object MiuixRecurringTransactionEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity, viewModel: FinanceViewModel) {
        activity.setContent {
            MiuixRecurringTransactionScreen(
                viewModel = viewModel,
                onBack = { activity.finish() }
            )
        }
    }
}

@Composable
internal fun MiuixRecurringTransactionScreen(
    viewModel: FinanceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.getDatabase(context) }
    val rules by db.recurringRuleDao().allRules.observeAsState(emptyList())
    val assets by viewModel.allAssets.observeAsState(emptyList())
    val assetMap = remember(assets) { assets.associateBy { it.id } }

    var showDialog by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<RecurringRule?>(null) }

    MiuixAdaptiveScaffold(
        title = "周期记账设置",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Regular.Add,
                contentDescription = "新增周期规则",
                onClick = {
                    editingRule = null
                    showDialog = true
                },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 88.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                item {
                    SmallTitle(text = "周期记账规则 (${rules.size})")
                }
                if (rules.isEmpty()) {
                    item {
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 36.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "暂无周期记账规则，点击右上角「+」添加",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                    }
                } else {
                    items(rules, key = { it.id }) { rule ->
                        val unitLabel = when (rule.periodUnit) {
                            "DAY" -> "天"
                            "WEEK" -> "周"
                            "YEAR" -> "年"
                            else -> "月"
                        }
                        val sym = rule.currencySymbol?.takeIf { it.isNotEmpty() } ?: "¥"
                        val sign = if (rule.type == 1) "+" else "-"
                        val accName = assetMap[rule.assetId]?.name
                        val summary = buildString {
                            append("每 ${rule.periodInterval} $unitLabel · ${rule.triggerTime ?: "00:00"}")
                            if (!accName.isNullOrBlank()) append(" · $accName")
                            if (!rule.note.isNullOrBlank()) append(" · ${rule.note}")
                        }
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                                SuperSwitch(
                                    title = if (isMasked) "${rule.category ?: "未分类"}  ****"
                                    else "${rule.category ?: "未分类"}  $sign$sym${String.format(Locale.US, "%.2f", rule.amount)}",
                                    summary = summary,
                                    checked = rule.isEnabled,
                                    onCheckedChange = { checked ->
                                        AppDatabase.databaseWriteExecutor.execute {
                                            rule.isEnabled = checked
                                            db.recurringRuleDao().update(rule)
                                            if (checked) {
                                                val cal = Calendar.getInstance()
                                                RecurringTransactionManager.generateMonthlyRecurringTransactions(
                                                    context, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1
                                                )
                                            }
                                        }
                                    }
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        text = "编辑",
                                        onClick = {
                                            editingRule = rule
                                            showDialog = true
                                        }
                                    )
                                    Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                                    TextButton(
                                        text = "删除",
                                        onClick = {
                                            AppDatabase.databaseWriteExecutor.execute {
                                                db.recurringRuleDao().delete(rule)
                                            }
                                            Toast.makeText(context, "已删除规则", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val editing = editingRule
            val selectableAssets = remember(assets) {
                assets.filter { it.type == 0 || it.type == 1 }
            }
            val assetLabels = remember(selectableAssets) {
                listOf("不关联资产") + selectableAssets.map { acc ->
                    if (acc.type == 1) "${acc.name}（负债）" else acc.name
                }
            }
            var typeIdx by remember { mutableIntStateOf(0) }
            val cats = remember(typeIdx) {
                if (typeIdx == 0) CategoryManager.getExpenseCategories(context)
                else CategoryManager.getIncomeCategories(context)
            }
            var catIdx by remember(typeIdx) {
                mutableIntStateOf(cats.indexOf(editingRule?.category).coerceAtLeast(0))
            }
            var assetIdx by remember { mutableIntStateOf(0) }
            var amountStr by remember { mutableStateOf("") }
            val unitKeys = listOf("DAY", "WEEK", "MONTH", "YEAR")
            val unitLabels = listOf("天", "周", "月", "年")
            var unitIdx by remember { mutableIntStateOf(2) }
            var intervalStr by remember { mutableStateOf("1") }
            var noteStr by remember { mutableStateOf("") }
            LaunchedEffect(showDialog, editingRule, selectableAssets) {
                if (showDialog) {
                    val r = editingRule
                    val nextType = if (r?.type == 1) 1 else 0
                    typeIdx = nextType
                    val nextCats = if (nextType == 0) CategoryManager.getExpenseCategories(context)
                    else CategoryManager.getIncomeCategories(context)
                    catIdx = nextCats.indexOf(r?.category).coerceAtLeast(0)
                    val targetAssetId = if (r != null) r.assetId else AssistantConfig(context).defaultAssetId
                    val foundAssetIdx = selectableAssets.indexOfFirst { it.id == targetAssetId }
                    assetIdx = if (foundAssetIdx >= 0) foundAssetIdx + 1 else 0
                    amountStr = r?.let { String.format(Locale.US, "%.2f", it.amount) } ?: ""
                    unitIdx = unitKeys.indexOf(r?.periodUnit).let { if (it >= 0) it else 2 }
                    intervalStr = (r?.periodInterval ?: 1).toString()
                    noteStr = r?.note ?: ""
                }
            }

            WindowDialog(
                show = showDialog,
                title = if (editing == null) "新增周期记账" else "编辑周期记账",
                onDismissRequest = { showDialog = false }
            ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TabRow(
                            tabs = listOf("支出", "收入"),
                            selectedTabIndex = typeIdx,
                            onTabSelected = { typeIdx = it }
                        )
                        TextField(
                            value = amountStr,
                            onValueChange = { if (it.isEmpty() || it.matches(Regex("^\\d*\\.?\\d{0,2}$"))) amountStr = it },
                            label = "金额 (¥)",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            if (cats.isNotEmpty()) {
                                SuperDropdown(
                                    title = "分类",
                                    items = cats,
                                    selectedIndex = catIdx.coerceIn(0, cats.lastIndex),
                                    onSelectedIndexChange = { catIdx = it }
                                )
                            }
                            SuperDropdown(
                                title = "关联资产",
                                items = assetLabels,
                                selectedIndex = assetIdx.coerceIn(0, assetLabels.lastIndex),
                                onSelectedIndexChange = { assetIdx = it }
                            )
                            SuperDropdown(
                                title = "周期单位",
                                items = unitLabels,
                                selectedIndex = unitIdx,
                                onSelectedIndexChange = { unitIdx = it }
                            )
                        }
                        TextField(
                            value = intervalStr,
                            onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) intervalStr = it },
                            label = "间隔步长（如：1 表示每1${unitLabels[unitIdx]}）",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextField(
                            value = noteStr,
                            onValueChange = { noteStr = it },
                            label = "备注（选填）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextButton(text = "取消", onClick = { showDialog = false }, modifier = Modifier.weight(1f))
                            TextButton(
                                text = "保存",
                                onClick = {
                                    val amt = amountStr.toDoubleOrNull()
                                    if (amt == null || amt <= 0.0) {
                                        Toast.makeText(context, "请输入有效金额", Toast.LENGTH_SHORT).show()
                                        return@TextButton
                                    }
                                    val rule = editing ?: RecurringRule().apply {
                                        startDate = System.currentTimeMillis()
                                        currencySymbol = "¥"
                                    }
                                    rule.type = typeIdx
                                    rule.amount = amt
                                    rule.category = cats.getOrElse(catIdx) { "其他" }
                                    rule.assetId = if (assetIdx <= 0) 0 else selectableAssets.getOrNull(assetIdx - 1)?.id ?: 0
                                    rule.periodUnit = unitKeys[unitIdx]
                                    rule.periodInterval = (intervalStr.toIntOrNull() ?: 1).coerceAtLeast(1)
                                    rule.note = noteStr.trim()
                                    AppDatabase.databaseWriteExecutor.execute {
                                        if (editing == null) {
                                            val newId = db.recurringRuleDao().insert(rule)
                                            rule.id = newId.toInt()
                                        } else {
                                            db.recurringRuleDao().update(rule)
                                            // 同步更新该规则尚未生效的预生成账单的关联资产与金额
                                            val unsettled = db.transactionDao().getUnsettledTransactionsByRuleSync(rule.id)
                                            unsettled?.forEach { tx ->
                                                tx.assetId = rule.assetId
                                                tx.amount = rule.amount
                                                tx.category = rule.category
                                                tx.type = rule.type
                                                db.transactionDao().update(tx)
                                            }
                                        }
                                        if (rule.isEnabled) {
                                            val cal = Calendar.getInstance()
                                            RecurringTransactionManager.generateMonthlyRecurringTransactions(
                                                context, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1
                                            )
                                        }
                                    }
                                    showDialog = false
                                    Toast.makeText(context, "周期规则已保存", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                }
        }
}
