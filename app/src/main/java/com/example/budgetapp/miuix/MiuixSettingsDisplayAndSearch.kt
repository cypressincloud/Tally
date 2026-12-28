package com.example.budgetapp.miuix

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.FrameLayout
import com.example.budgetapp.util.DemoModeManager
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Search
import top.yukonga.miuix.kmp.icon.basic.SearchCleanup
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

internal data class SettingsSearchItem(
    val title: String,
    val summary: String,
    val group: String,
    val keywords: String,
    val onClick: () -> Unit
)

internal fun buildSettingsSearchItems(
    hideOvertime: Boolean,
    multiLedgerEnabled: Boolean,
    localOnlyMode: Boolean = false,
    onNavigate: (MiuixSettingsRoute) -> Unit,
    onOpenAssistant: () -> Unit,
    onOpenA11yRules: () -> Unit,
    onOpenDuplicateCleanup: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onOpenOrEnableMultiLedger: () -> Unit
): List<SettingsSearchItem> = buildList {
    add(SettingsSearchItem("主题设置", "深浅色模式、莫奈取色、日/夜自定义壁纸与毛玻璃", "外观与体验", "zt bz bg theme wallpaper dark light monet 主题 壁纸 毛玻璃 暗黑 深色 浅色") {
        onNavigate(MiuixSettingsRoute.ThemeSettings)
    })
    add(SettingsSearchItem("界面与交互习惯", "默认显示、快捷按钮、备注单行、隐藏加班/体检报告、极简模式", "外观与体验", "jm jh xs display interaction 界面 交互 习惯 显示") {
        onNavigate(MiuixSettingsRoute.DisplayInteraction)
    })
    add(SettingsSearchItem("记账界面默认显示", "切换日历默认显示结余 / 收入 / 支出 / 加班", "界面与交互习惯", "mrxs default record mode 结余 收入 支出 日历 默认显示") {
        onNavigate(MiuixSettingsRoute.DisplayInteraction)
    })
    add(SettingsSearchItem("快捷按钮设置", "设置点击记账快捷按钮的默认行为", "界面与交互习惯", "kjan quick record button 快捷 按钮 记一笔") {
        onNavigate(MiuixSettingsRoute.DisplayInteraction)
    })
    add(SettingsSearchItem("启动动画", "冷启动时播放图标缩放穿透遮罩动画", "界面与交互习惯", "qddh splash launch mask 启动 动画 遮罩 开屏") {
        onNavigate(MiuixSettingsRoute.DisplayInteraction)
    })
    add(SettingsSearchItem("账单备注单行显示", "开启后长备注仅显示一行并以省略号截断", "界面与交互习惯", "bz dh remark single line 备注 单行 省略") {
        onNavigate(MiuixSettingsRoute.DisplayInteraction)
    })
    add(SettingsSearchItem("隐藏加班", "隐藏所有加班相关入口与统计", "界面与交互习惯", "ycjb overtime 隐藏 加班 工时") {
        onNavigate(MiuixSettingsRoute.DisplayInteraction)
    })
    add(SettingsSearchItem("隐藏财务体检报告", "隐藏统计页顶部的财务体检报告入口与月报提示", "界面与交互习惯", "yctj report 隐藏 财务 体检 报告 月报") {
        onNavigate(MiuixSettingsRoute.DisplayInteraction)
    })
    add(SettingsSearchItem("极简模式", "隐藏记账页右上角设置图标，改为长按底部统计进入", "界面与交互习惯", "jjms minimalist 极简 隐藏 设置 入口") {
        onNavigate(MiuixSettingsRoute.DisplayInteraction)
    })
    add(SettingsSearchItem("应用默认页面设置", "启动后默认进入的模块及明细页快捷按钮", "外观与体验", "mrym default page 启动 默认 页面 明细 快捷") {
        onNavigate(MiuixSettingsRoute.DefaultPage)
    })
    add(SettingsSearchItem("振动设置", "总开关及按控件细分的振动触感设置", "外观与体验", "zd cg haptic vibrate 振动 震动 触感 反馈 马达") {
        onNavigate(MiuixSettingsRoute.HapticSettings)
    })
    add(SettingsSearchItem("多账本设置", if (multiLedgerEnabled) "管理普通独立账本与多人 AA 账本" else "开启多账本与 AA 多人协同记账", "核心记账", "dzb aa ledger 多账本 账本 多人 协同 分摊") {
        onNavigate(MiuixSettingsRoute.MultiLedgerSettings)
    })
    add(SettingsSearchItem("分类预设设置", "自定义收支一级分类、二级分类与细分选项", "核心记账", "fl ys category 分类 二级分类 预设 类别") {
        onNavigate(MiuixSettingsRoute.CategorySettings)
    })
    add(SettingsSearchItem("标签管理设置", "管理常用 #场景标签、重命名与查看标签账单", "核心记账", "bq gl tag # 标签 场景 话题 重命名") {
        onNavigate(MiuixSettingsRoute.TagManagement)
    })
    add(SettingsSearchItem("预算管理设置", "配置月总预算、分类预算与日历预算色块", "核心记账", "ys budget 预算 限额 结余") {
        onNavigate(MiuixSettingsRoute.BudgetManagement)
    })
    add(SettingsSearchItem("资产设置", "自动资产关联规则、资产分类与默认支付账户", "核心记账", "zc asset 资产 银行卡 负债 账户 自动资产") {
        onNavigate(MiuixSettingsRoute.AutoAsset)
    })
    add(SettingsSearchItem("周期记账设置", "按日 / 周 / 月自动生成固定收支账单", "核心记账", "zqjz recurring 周期 定时 固定 房租 工资") {
        onNavigate(MiuixSettingsRoute.RecurringTransaction)
    })
    add(SettingsSearchItem("自动续费设置", "管理会员订阅扣款与到期提醒", "核心记账", "zdxf renewal 自动续费 订阅 会员 提醒") {
        onNavigate(MiuixSettingsRoute.AutoRenewal)
    })
    add(SettingsSearchItem("货币单位设置", "开启与切换默认货币符号与多币种显示", "核心记账", "hbdw currency 货币 币种 符号 人民币 美元") {
        onNavigate(MiuixSettingsRoute.CurrencySettings)
    })
    if (!hideOvertime) {
        add(SettingsSearchItem("加班薪资标准", "设置工作日与节假日加班时薪标准", "核心记账", "jbxz overtime rate 加班 时薪 薪资 工资") {
            onNavigate(MiuixSettingsRoute.OvertimeSettings)
        })
    }
    add(SettingsSearchItem("记账助手设置", "无障碍自动记账、监听应用选择与保活配置", "智能与自动化", "jzzs assistant auto track 记账助手 自动记账 无障碍 悬浮窗 监听") {
        onOpenAssistant()
    })
    if (!localOnlyMode) {
        add(SettingsSearchItem("AI 记账配置", "配置 OpenAI 兼容模型、文本/视觉/语音识账与分类规则", "智能与自动化", "ai llm gpt qwen deepseek 人工智能 模型 接口 key 语音 截图") {
            onNavigate(MiuixSettingsRoute.AiSetting)
        })
    }
    add(SettingsSearchItem("无障碍规则管理", "自定义应用页面触发条件、节点提取与规则集导入导出", "智能与自动化", "wza gz a11y rule 无障碍 规则 节点 锚点 正则 导入导出") {
        onOpenA11yRules()
    })
    add(SettingsSearchItem("防重复记账与清理", "跨通道智能合并、手动防重提醒与历史重复清理", "智能与自动化", "fcf ql duplicate 防重复 重复 去重 清理 合并") {
        onOpenDuplicateCleanup()
    })
    add(SettingsSearchItem("日志", "查看运行日志、无障碍节点快照抓取与按应用筛选", "智能与自动化", "rz log 日志 快照 抓取 调试") {
        onNavigate(MiuixSettingsRoute.AutoTrackLog)
    })
    add(SettingsSearchItem("纯本地模式", if (localOnlyMode) "已开启 · 已隐藏全部联网功能并暂停云端请求" else "隐藏所有需要联网的功能，完全离线运行", "数据与安全", "cbd lx dw local offline network 纯本地 本地 离线 断网 联网 隐私") {
        onNavigate(MiuixSettingsRoute.LocalOnlySettings)
    })
    if (!localOnlyMode) {
        add(SettingsSearchItem("WebDAV 云端备份", "配置坚果云等 WebDAV 服务器与自动云端同步", "数据与安全", "webdav dav cloud sync 云备份 同步 坚果云 网盘") {
            onNavigate(MiuixSettingsRoute.WebdavSettings)
        })
    }
    add(SettingsSearchItem("数据备份与恢复", "导出/导入 ZIP、Excel 与微信/支付宝/第三方账单", "数据与安全", "sjbf backup restore zip excel csv 备份 恢复 导出 导入 微信 支付宝 一木 蜜蜂 钱迹") {
        onNavigate(MiuixSettingsRoute.BackupRestore)
    })
    add(SettingsSearchItem("照片备注设置", "开启账单照片本地目录备份与路径管理", "数据与安全", "zpbz photo image 照片 图片 凭证 备份") {
        onNavigate(MiuixSettingsRoute.PhotoBackup)
    })
    add(SettingsSearchItem("密码与生物识别", "开启应用锁、指纹或面容解锁保护", "数据与安全", "mm swsb lock biometric 密码 指纹 面容 安全 锁") {
        onNavigate(MiuixSettingsRoute.SecuritySettings)
    })
    add(SettingsSearchItem("演示数据", "切换至全功能虚拟演示账本，退出后完整恢复真实数据", "数据与安全", "yssj demo sandbox 演示 数据 体验 沙盒") {
        onNavigate(MiuixSettingsRoute.DemoModeSettings)
    })
    add(SettingsSearchItem("新手引导", "重新查看功能介绍、手势速查与初始配置", "其他", "xsyd onboarding guide 新手 引导 教程 帮助 手势") {
        onOpenOnboarding()
    })
    add(SettingsSearchItem("关于与用户须知", "版本信息、用户须知、隐私政策、开源许可与捐赠支持", "其他", "gy about notice license donate 关于 用户须知 隐私 开源 许可 捐赠") {
        onNavigate(MiuixSettingsRoute.About)
    })
}

/**
 * 模糊搜索评分：支持多词空格拆分、连续子串匹配、拼音首字母/别名匹配与子序列模糊匹配。
 */
internal fun fuzzyMatchSettingScore(rawQuery: String, item: SettingsSearchItem): Int {
    val tokens = rawQuery.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return 0
    val title = item.title.lowercase(Locale.ROOT)
    val summary = item.summary.lowercase(Locale.ROOT)
    val keywords = item.keywords.lowercase(Locale.ROOT)
    val combined = "$title $summary $keywords ${item.group.lowercase(Locale.ROOT)}"

    var totalScore = 0
    for (token in tokens) {
        val tokenScore = when {
            title == token -> 120
            title.startsWith(token) -> 100
            title.contains(token) -> 85
            keywords.contains(token) -> 65
            summary.contains(token) -> 55
            else -> {
                val titleSub = subsequenceScore(token, title)
                val combSub = subsequenceScore(token, combined)
                maxOf(titleSub * 2, combSub)
            }
        }
        if (tokenScore <= 0) return 0
        totalScore += tokenScore
    }
    return totalScore
}

private fun subsequenceScore(needle: String, haystack: String): Int {
    if (needle.isEmpty() || needle.length > haystack.length) return 0
    var ni = 0
    var firstMatch = -1
    var lastMatch = -1
    for (hi in haystack.indices) {
        if (haystack[hi] == needle[ni]) {
            if (firstMatch < 0) firstMatch = hi
            lastMatch = hi
            ni++
            if (ni == needle.length) break
        }
    }
    if (ni < needle.length) return 0
    val span = (lastMatch - firstMatch + 1).coerceAtLeast(needle.length)
    val tightness = (needle.length * 25) / span
    return (15 + tightness).coerceIn(15, 45)
}

/**
 * 静息态 Miuix 胶囊搜索入口（位于「设置」大标题下方），记录自身窗口纵坐标供聚焦上滑过渡对齐。
 */
@Composable
internal fun MiuixSettingsSearchBarPlaceholder(
    onActivate: () -> Unit,
    onPositionedTopInWindow: (Float) -> Unit,
    hiddenForSearch: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    val isDark = ThemeConfig.isMiuixEffectiveDark(context)

    val pillBg = if (isCustomBg) {
        Color.Transparent
    } else if (isDark) {
        MiuixTheme.colorScheme.surfaceContainerHigh
    } else {
        Color(0xFFEAEAEA)
    }
    val hintColor = if (isDark) {
        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.42f)
    } else {
        Color(0xFF969696)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .onGloballyPositioned { coords ->
                val y = coords.positionInWindow().y
                if (y > 0f) onPositionedTopInWindow(y)
            }
            .graphicsLayer { alpha = if (hiddenForSearch) 0f else 1f }
            .clip(CircleShape)
            .miuixLiveGlass(cornerRadius = 23.dp, isCircle = false)
            .background(pillBg)
            .clickable(enabled = !hiddenForSearch, onClick = onActivate)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = MiuixIcons.Basic.Search,
            contentDescription = "搜索",
            tint = hintColor,
            modifier = Modifier.size(23.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = "搜索设置项",
            fontSize = 15.5.sp,
            color = hintColor
        )
    }
}

/**
 * 聚焦态全屏搜索浮层（1:1 复刻 HyperOS 系统设置聚焦搜索上滑 / 下滑还原动效）：
 * - 通过 [onProgressChange] 将进度同步回底层设置页，让「设置」大标题与列表同步向上轻移并淡出；
 * - 搜索框从原位按舒缓弹簧曲线上滑至状态栏下方，60ms 后再唤起输入法，避免首帧被键盘弹出抢占掉帧；
 * - 返回/关闭时先收起键盘并完整播放反向弹簧下滑，同时底层设置页同步回落显现。
 */
@Composable
internal fun MiuixSettingsFocusedSearchOverlay(
    restingTopInWindow: Float,
    query: String,
    onQueryChange: (String) -> Unit,
    results: List<SettingsSearchItem>,
    onProgressChange: (Float) -> Unit,
    onDismissFinished: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val progress = remember { Animatable(0f) }
    var isClosing by remember { mutableStateOf(false) }
    var focusedBarBaseTopInWindow by remember { mutableFloatStateOf(Float.NaN) }

    val triggerDismiss: () -> Unit = remember(onDismissFinished) {
        {
            if (!isClosing) {
                isClosing = true
                focusManager.clearFocus()
                keyboardController?.hide()
                scope.launch {
                    progress.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = 0.94f,
                            stiffness = 280f
                        )
                    )
                    onProgressChange(0f)
                    onDismissFinished()
                }
            }
        }
    }

    BackHandler(enabled = true) {
        triggerDismiss()
    }

    LaunchedEffect(Unit) {
        launch {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.92f,
                    stiffness = 260f
                )
            )
        }
        // 延迟 70ms 唤起输入法，让搜索框上滑的前几帧完全满帧丝滑不被 IME 启动阻塞
        delay(70)
        if (!isClosing) {
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    val p = progress.value.coerceIn(0f, 1f)
    onProgressChange(p)

    val backdropAlpha = ((p / 0.72f).coerceIn(0f, 1f)).let { t -> t * t * (3f - 2f * t) }
    val closeBtnT = ((p - 0.18f) / 0.70f).coerceIn(0f, 1f).let { t -> t * t * (3f - 2f * t) }
    val fallbackSlidePx = with(density) { 84.dp.toPx() }
    val deltaY = if (restingTopInWindow > 0f && !focusedBarBaseTopInWindow.isNaN()) {
        (restingTopInWindow - focusedBarBaseTopInWindow).coerceIn(0f, with(density) { 260.dp.toPx() })
    } else {
        fallbackSlidePx
    }
    val barTranslationY = deltaY * (1f - p)

    val pillBg = if (isCustomBg) {
        Color.Transparent
    } else if (isDark) {
        MiuixTheme.colorScheme.surfaceContainerHigh
    } else {
        Color(0xFFEAEAEA)
    }
    val hintColor = if (isDark) {
        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.42f)
    } else {
        Color(0xFF969696)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
    ) {
        // 1. 柔和淡入淡出的全屏背景层（自定义壁纸模式下无缝覆盖同源壁纸）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = backdropAlpha }
                .background(if (isCustomBg) Color.Transparent else MiuixTheme.colorScheme.background)
        ) {
            if (isCustomBg) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            background = MiuixWallpaperGlass.loadActiveWallpaperDrawable(ctx)
                        }
                    }
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // 2. 顶栏锚点容器（不随 translationY 移动，精准测量静止落点纵坐标）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp)
                    .onGloballyPositioned { coords ->
                        val y = coords.positionInWindow().y
                        if (y > 0f) focusedBarBaseTopInWindow = y
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { translationY = barTranslationY },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(CircleShape)
                            .miuixLiveGlass(cornerRadius = 23.dp, isCircle = false)
                            .background(pillBg)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Basic.Search,
                            contentDescription = "搜索",
                            tint = hintColor,
                            modifier = Modifier.size(23.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "搜索设置项",
                                    fontSize = 15.5.sp,
                                    color = hintColor
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { onQueryChange(it.replace("\n", "")) },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontSize = 15.5.sp,
                                    color = MiuixTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                            )
                        }
                        if (query.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = MiuixIcons.Basic.SearchCleanup,
                                contentDescription = "清空搜索",
                                tint = hintColor,
                                modifier = Modifier
                                    .size(21.dp)
                                    .clip(CircleShape)
                                    .clickable { onQueryChange("") }
                            )
                        }
                    }

                    // 右侧 46dp 圆形 X 按钮槽位：宽度随 p 平滑展开/收起，图标原地中心缩放淡入淡出
                    Layout(
                        content = {
                            Box(
                                modifier = Modifier
                                    .padding(start = 10.dp)
                                    .graphicsLayer {
                                        alpha = closeBtnT
                                        val s = 0.72f + 0.28f * closeBtnT
                                        scaleX = s
                                        scaleY = s
                                        transformOrigin = TransformOrigin.Center
                                    }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .miuixLiveGlass(cornerRadius = 23.dp, isCircle = true)
                                        .background(pillBg)
                                        .clickable {
                                            HapticUtils.tap(hostView)
                                            triggerDismiss()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = MiuixIcons.Regular.Close,
                                        contentDescription = "关闭搜索",
                                        tint = MiuixTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    ) { measurables, constraints ->
                        val placeable = measurables[0].measure(constraints.copy(minWidth = 0))
                        val animatedWidth = (placeable.width * p).roundToInt().coerceAtLeast(0)
                        layout(animatedWidth, placeable.height) {
                            if (closeBtnT > 0.01f) {
                                placeable.placeRelative(0, 0)
                            }
                        }
                    }
                }
            }

            // 3. 内容区：仅在此处施加 imePadding，避免键盘弹出导致顶栏重新布局抖动
            if (query.isNotBlank()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding()
                        .graphicsLayer {
                            alpha = backdropAlpha
                            translationY = with(density) { 16.dp.toPx() } * (1f - p)
                        },
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 4.dp,
                        bottom = 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "focused_search_results") {
                        SmallTitle(text = "搜索结果（${results.size}）")
                        if (results.isEmpty()) {
                            MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "未找到相关设置项",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "试试搜索关键词，如「壁纸」「预算」「防重复」「备份」「极简」",
                                        fontSize = 12.5.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                results.forEach { item ->
                                    SuperArrow(
                                        title = item.title,
                                        summary = "${item.group} · ${item.summary}",
                                        onClick = {
                                            HapticUtils.tap(hostView)
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                            onProgressChange(0f)
                                            onDismissFinished()
                                            item.onClick()
                                        }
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

/**
 * 「界面与交互习惯」二级页：集中收纳显示微调与极简模式等个性化选项，保持主设置页简洁清晰。
 */
@Composable
internal fun MiuixDisplayInteractionPage(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val appPrefs = remember(context) { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }

    var launchMaskAnim by remember { mutableStateOf(MiuixLaunchMaskHelper.isEnabled(context)) }
    var hideOvertime by remember { mutableStateOf(ThemeConfig.isHideOvertimeEnabled(context)) }
    var hideFinancialReport by remember { mutableStateOf(appPrefs.getBoolean("hide_financial_report", false)) }
    var singleLineRemark by remember { mutableStateOf(ThemeConfig.isSingleLineRemarkEnabled(context)) }
    var minimalist by remember { mutableStateOf(appPrefs.getBoolean("minimalist_mode", false)) }
    var showMinimalistConfirmDialog by remember { mutableStateOf(false) }

    val displayItems = remember(hideOvertime) {
        if (hideOvertime) listOf("结余", "收入", "支出") else listOf("结余", "收入", "支出", "加班")
    }
    val localOnlyMode = com.example.budgetapp.util.LocalOnlyModeManager.isLocalOnly
    val quickItems = remember(localOnlyMode) {
        if (localOnlyMode) listOf("进入账单详情页", "直接进入记一笔")
        else listOf("进入账单详情页", "直接进入记一笔", "直接进入AI记账助手")
    }
    var displayMode by remember(hideOvertime) {
        mutableIntStateOf(
            appPrefs.getInt("default_record_mode", 0)
                .let { if (hideOvertime && it >= 3) 0 else it }
                .coerceIn(0, displayItems.lastIndex)
        )
    }
    var quickMode by remember(localOnlyMode) {
        mutableIntStateOf(appPrefs.getInt("quick_record_mode", 0).coerceIn(0, quickItems.lastIndex))
    }

    MiuixAdaptiveScaffold(
        title = "界面与交互习惯",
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
            item {
                SmallTitle(text = "记账与快捷操作")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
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
                }
            }

            item {
                SmallTitle(text = "界面显示与简化")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "启动动画",
                        summary = "冷启动时播放图标缩放穿透遮罩动画（浅色蓝底，深色纯黑底）",
                        checked = launchMaskAnim,
                        onCheckedChange = { checked ->
                            launchMaskAnim = checked
                            HapticUtils.toggle(hostView, checked)
                            MiuixLaunchMaskHelper.setEnabled(context, checked)
                        }
                    )
                    SuperSwitch(
                        title = "账单备注单行显示",
                        summary = "开启后账单列表中的长备注仅显示一行，超出以“...”省略",
                        checked = singleLineRemark,
                        onCheckedChange = { checked ->
                            singleLineRemark = checked
                            HapticUtils.toggle(hostView, checked)
                            ThemeConfig.setSingleLineRemarkEnabled(context, checked)
                        }
                    )
                    SuperSwitch(
                        title = "隐藏加班",
                        summary = "开启后隐藏所有加班相关入口与统计",
                        checked = hideOvertime,
                        onCheckedChange = { checked ->
                            hideOvertime = checked
                            HapticUtils.toggle(hostView, checked)
                            ThemeConfig.setHideOvertimeEnabled(context, checked)
                            if (checked && displayMode >= 3) {
                                displayMode = 0
                                appPrefs.edit().putInt("default_record_mode", 0).apply()
                            }
                            Toast.makeText(
                                context,
                                if (checked) "已隐藏加班元素" else "已显示加班元素",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    )
                    SuperSwitch(
                        title = "隐藏财务体检报告",
                        summary = "开启后隐藏统计模块顶部的财务体检报告入口与月报提示",
                        checked = hideFinancialReport,
                        onCheckedChange = { checked ->
                            hideFinancialReport = checked
                            HapticUtils.toggle(hostView, checked)
                            appPrefs.edit().putBoolean("hide_financial_report", checked).apply()
                        }
                    )
                    SuperSwitch(
                        title = "极简模式",
                        summary = "开启后隐藏记账页设置按钮，改为长按底部「统计」进入设置",
                        checked = minimalist,
                        onCheckedChange = { checked ->
                            HapticUtils.toggle(hostView, checked)
                            if (checked) {
                                showMinimalistConfirmDialog = true
                            } else {
                                minimalist = false
                                appPrefs.edit().putBoolean("minimalist_mode", false).apply()
                                Toast.makeText(context, "极简模式已关闭", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    var privacyMaskFeature by remember {
                        mutableStateOf(com.example.budgetapp.util.PrivacyMaskManager.isFeatureEnabled(context))
                    }
                    SuperSwitch(
                        title = "一键隐私遮罩",
                        summary = "开启后双击首页顶栏区域，静默隐藏或恢复全应用金额",
                        checked = privacyMaskFeature,
                        onCheckedChange = { checked ->
                            privacyMaskFeature = checked
                            HapticUtils.toggle(hostView, checked)
                            com.example.budgetapp.util.PrivacyMaskManager.setFeatureEnabled(context, checked)
                        }
                    )
                }
            }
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
                        minimalist = true
                        appPrefs.edit().putBoolean("minimalist_mode", true).apply()
                        HapticUtils.confirm(hostView)
                        showMinimalistConfirmDialog = false
                        Toast.makeText(context, "极简模式已开启，长按底部「统计」可进入设置", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * 「多账本设置」二级页：集成多账本总开关、账本管理入口与使用说明。
 */
@Composable
internal fun MiuixMultiLedgerSettingsPage(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    var enabled by remember { mutableStateOf(LedgerManager.isMultiLedgerEnabled(context)) }
    var showEnableHintDialog by remember { mutableStateOf(false) }

    MiuixAdaptiveScaffold(
        title = "多账本设置",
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
            item {
                SmallTitle(text = "功能开关")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "开启多账本",
                        summary = if (enabled) "已开启 · 长按底部「记账」图标可随时切换" else "关闭时仅显示默认账本，开启后支持普通独立账本与 AA 多人账本",
                        checked = enabled,
                        onCheckedChange = { checked ->
                            enabled = checked
                            HapticUtils.toggle(hostView, checked)
                            LedgerManager.setMultiLedgerEnabled(context, checked)
                            if (checked) {
                                showEnableHintDialog = true
                            } else {
                                Toast.makeText(context, "多账本已关闭，已自动汇总显示总账本", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    if (enabled) {
                        SuperArrow(
                            title = "管理账本与 AA 账本",
                            summary = "新建普通账本、创建或加入多人端到端加密 AA 账本",
                            onClick = {
                                HapticUtils.tap(hostView)
                                MiuixLedgerManagerActivity.start(context)
                            }
                        )
                    }
                }
            }

            item {
                val guide = parseMarkdownAnnotatedString(
                    markdown = """
                        - **快速切换**：开启后，在主页 **长按底部导航栏的「记账」图标** 即可弹出账本切换与管理入口。
                        - **普通独立账本**：支持按用途拆分日常、装修、副业等账本，并可自定义是否计入「总账本」汇总。
                        - **AA 多人协同账本**：支持均摊 / 按金额 / 按权重分摊与免账号端到端加密云同步，强制不计入个人「总账本」，互不干扰。
                    """.trimIndent(),
                    accentColor = MiuixTheme.colorScheme.primary,
                    mutedColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    codeBgColor = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                )
                SmallTitle(text = "使用说明")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = guide,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }

    WindowDialog(
        show = showEnableHintDialog,
        title = "已开启多账本",
        summary = "长按底部导航栏「记账」图标，即可随时切换或管理账本。现在去管理账本吗？",
        onDismissRequest = { showEnableHintDialog = false }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(
                text = "知道了",
                onClick = { showEnableHintDialog = false },
                modifier = Modifier.weight(1f)
            )
            TextButton(
                text = "去管理账本",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    showEnableHintDialog = false
                    MiuixLedgerManagerActivity.start(context)
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * 「演示数据」二级页：集成演示模式开关、重置演示数据与安全隔离说明。
 */
@Composable
internal fun MiuixDemoModeSettingsPage(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    var demoMode by remember { mutableStateOf(DemoModeManager.isDemoMode(context)) }
    var switching by remember { mutableStateOf(false) }

    MiuixAdaptiveScaffold(
        title = "演示数据",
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
            item {
                SmallTitle(text = "沙盒开关")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "启用演示数据",
                        summary = if (demoMode) "当前正在使用独立演示数据库，关闭后完整恢复真实数据" else "开启后切换至独立虚拟账本，用于体验全模块功能或截图展示",
                        checked = demoMode,
                        enabled = !switching,
                        onCheckedChange = { checked ->
                            if (switching) return@SuperSwitch
                            switching = true
                            demoMode = checked
                            HapticUtils.toggle(hostView, checked)
                            if (checked) {
                                DemoModeManager.enableDemoMode(context) {
                                    switching = false
                                    Toast.makeText(context, "已切换至演示数据", Toast.LENGTH_SHORT).show()
                                    DemoModeManager.restartToMain(context)
                                }
                            } else {
                                DemoModeManager.disableDemoMode(context) {
                                    switching = false
                                    Toast.makeText(context, "已恢复原有数据", Toast.LENGTH_SHORT).show()
                                    DemoModeManager.restartToMain(context)
                                }
                            }
                        }
                    )
                    if (demoMode) {
                        SuperArrow(
                            title = "重新生成演示数据",
                            summary = "清空当前演示库改动并重新写入最新演示样本",
                            onClick = {
                                if (switching) return@SuperArrow
                                switching = true
                                HapticUtils.tap(hostView)
                                DemoModeManager.enableDemoMode(context) {
                                    switching = false
                                    Toast.makeText(context, "已重置为最新演示数据", Toast.LENGTH_SHORT).show()
                                    DemoModeManager.restartToMain(context)
                                }
                            }
                        )
                    }
                }
            }

            item {
                val desc = parseMarkdownAnnotatedString(
                    markdown = """
                        - **数据完全隔离**：演示数据运行在独立数据库 `budget_demo_database` 中，会自动备份并还原您的预算、分类与标签配置，**绝不污染真实账单**。
                        - **全功能覆盖**：包含上月/本月/下月与当日多笔账单、5 类资产与信用账单/还款日、凭证图片、4 件「我的大件」、储蓄目标、待报销与退款抵扣、`#场景标签`、大额摊销、周期记账、自动续费以及防重复清理测试样本。
                    """.trimIndent(),
                    accentColor = MiuixTheme.colorScheme.primary,
                    mutedColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    codeBgColor = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                )
                SmallTitle(text = "演示内容与安全说明")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = desc,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * 「纯本地模式」二级页：统一管理纯本地模式开关、开启确认弹窗与隐藏功能说明。
 */
@Composable
internal fun MiuixLocalOnlySettingsPage(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val localOnlyMode = com.example.budgetapp.util.LocalOnlyModeManager.isLocalOnly
    var showConfirmDialog by remember { mutableStateOf(false) }

    MiuixAdaptiveScaffold(
        title = "纯本地模式",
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
            item {
                SmallTitle(text = "功能开关")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "开启纯本地模式",
                        summary = if (localOnlyMode) "已开启 · 已隐藏全部联网功能并暂停后台请求" else "关闭状态 · 所有本地与联网功能均正常显示",
                        checked = localOnlyMode,
                        onCheckedChange = { checked ->
                            HapticUtils.toggle(hostView, checked)
                            if (checked) {
                                showConfirmDialog = true
                            } else {
                                com.example.budgetapp.util.LocalOnlyModeManager.setEnabled(context, false)
                                Toast.makeText(context, "已关闭纯本地模式，联网功能已恢复", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }

            item {
                val desc = parseMarkdownAnnotatedString(
                    markdown = """
                        开启后将隐藏所有需要联网的功能入口，并在底层拦截后台联网请求：
                        - **AI 记账助手与 AI 配置**：隐藏设置入口、长按「记一笔」召唤 AI、快捷按钮 AI 选项、小组件 AI 按钮、小爱转内置 AI 与 AA 结算 AI 分类导入。
                        - **WebDAV 云端备份**：隐藏 WebDAV 设置入口，并暂停后台自动上传同步。
                        - **AA 账本多人云端同步**：隐藏「加入 AA 账本」与「多人同步」云端协作入口（单机 AA 账本仍可离线使用）。
                        - **在线实时汇率**：隐藏统一货币在线汇率换算开关，不再联网拉取汇率。
                    """.trimIndent(),
                    accentColor = MiuixTheme.colorScheme.primary,
                    mutedColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    codeBgColor = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                )
                SmallTitle(text = "隐藏范围与离线说明")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = desc,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }

    WindowDialog(
        show = showConfirmDialog,
        title = "确认开启纯本地模式？",
        summary = "开启后应用将隐藏所有需要联网的功能入口，并停止后台自动联网请求：",
        onDismissRequest = { showConfirmDialog = false }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val detailText = parseMarkdownAnnotatedString(
                markdown = """
                    - **AI 记账助手与 AI 配置**：隐藏设置入口、长按「记一笔」召唤 AI、快捷按钮 AI 选项、小组件 AI 按钮、小爱转内置 AI 与 AA 结算 AI 分类导入
                    - **WebDAV 云端备份**：隐藏 WebDAV 设置入口，并暂停后台自动上传同步
                    - **AA 账本多人云端同步**：隐藏「加入 AA 账本」与「多人同步」云端协作入口（本地单机 AA 账本仍可离线使用）
                    - **在线实时汇率**：隐藏统一货币在线汇率换算开关，不再联网拉取汇率

                    您可以随时关闭此开关恢复全部功能。
                """.trimIndent(),
                accentColor = MiuixTheme.colorScheme.primary,
                mutedColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                codeBgColor = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
            )
            Text(
                text = detailText,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MiuixTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showConfirmDialog = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "确认开启",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        com.example.budgetapp.util.LocalOnlyModeManager.setEnabled(context, true)
                        HapticUtils.confirm(hostView)
                        showConfirmDialog = false
                        Toast.makeText(context, "纯本地模式已开启", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
