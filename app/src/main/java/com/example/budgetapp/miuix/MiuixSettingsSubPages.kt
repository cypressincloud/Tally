package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.text.TextStyle
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronBackward
import top.yukonga.miuix.kmp.utils.overScrollVertical
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import com.example.budgetapp.MyApplication
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.ui.AiGuideActivity
import com.example.budgetapp.ui.DefaultPageActivity
import com.example.budgetapp.ui.DonateActivity
import com.example.budgetapp.ui.OpenSourceLicenseActivity
import com.example.budgetapp.ui.PrivacyPolicyActivity
import com.example.budgetapp.ui.UserNoticeActivity
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.MonthlyBudget
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.YearMonth
import java.util.Calendar
import java.util.Locale

@Composable
private fun MiuixSubPageScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable (PaddingValues, LazyListState) -> Unit
) {
    MiuixAdaptiveScaffold(
        title = title,
        onBack = onBack,
        content = content
    )
}

// =====================================================================
// 1. DefaultPageActivity
// =====================================================================
object MiuixDefaultPageEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixDefaultPageScreen(onBack = { activity.finish() })
        }
    }
}

@Composable
internal fun MiuixDefaultPageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(DefaultPageActivity.PREF_NAME, Context.MODE_PRIVATE) }
    val pageLabels = remember { listOf("记账", "明细", "预算", "资产", "统计") }

    var selectedPage by remember {
        mutableIntStateOf(prefs.getInt(DefaultPageActivity.KEY_DEFAULT_PAGE, DefaultPageActivity.PAGE_RECORD).coerceIn(0, 4))
    }
    var showQuickButton by remember {
        mutableStateOf(prefs.getBoolean(DefaultPageActivity.KEY_DETAILS_QUICK_BUTTON, true))
    }
    MiuixSubPageScaffold(title = "应用默认页面设置", onBack = onBack) { paddingValues, listState ->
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
                SmallTitle(text = "启动默认页面")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperDropdown(
                        title = "打开应用时进入",
                        summary = pageLabels[selectedPage],
                        items = pageLabels,
                        selectedIndex = selectedPage,
                        onSelectedIndexChange = { idx ->
                            selectedPage = idx
                            prefs.edit().putInt(DefaultPageActivity.KEY_DEFAULT_PAGE, idx).apply()
                            Toast.makeText(context, "已设置默认页面为：${pageLabels[idx]}", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
            item {
                SmallTitle(text = "界面显示开关")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "明细模块快捷记账按钮",
                        summary = "在明细页面顶栏右上角显示快速记一笔按钮",
                        checked = showQuickButton,
                        onCheckedChange = { checked ->
                            showQuickButton = checked
                            prefs.edit().putBoolean(DefaultPageActivity.KEY_DETAILS_QUICK_BUTTON, checked).apply()
                        }
                    )
                }
            }
        }
    }
}

// =====================================================================
// 2. AboutActivity
// =====================================================================
object MiuixAboutEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity, viewModel: FinanceViewModel) {
        activity.setContent {
            MiuixAboutScreen(
                viewModel = viewModel,
                onBack = { activity.finish() }
            )
        }
    }
}

@Composable
internal fun MiuixAboutScreen(viewModel: FinanceViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val navigator = LocalMiuixSettingsNavigator.current
    val statsSummary by viewModel.transactionStatsSummaryLive.observeAsState(
        viewModel.transactionStatsSummaryLive.value
    )
    val versionName = remember {
        try {
            "v" + context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (_: Exception) {
            "未知"
        }
    }
    val statsNumbers = remember(statsSummary) {
        val summary = statsSummary
        val count = summary?.count ?: 0
        val earliest = summary?.earliestDate
        if (count <= 0 || earliest == null || earliest <= 0L) {
            0L to 0
        } else {
            val today = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val start = Calendar.getInstance().apply {
                timeInMillis = earliest
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val days = ((today.timeInMillis - start.timeInMillis) / (1000L * 60 * 60 * 24)).coerceAtLeast(0L) + 1L
            days to count
        }
    }

    MiuixAdaptiveScaffold(
        title = "关于",
        onBack = onBack
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 8.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "about_brand_card") {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            androidx.compose.foundation.Image(
                                painter = androidx.compose.ui.res.painterResource(id = com.example.budgetapp.R.drawable.ic_launcher_background),
                                contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            androidx.compose.foundation.Image(
                                painter = androidx.compose.ui.res.painterResource(id = com.example.budgetapp.R.drawable.ic_launcher_foreground),
                                contentDescription = "柏芸记账",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = 1.48f
                                        scaleY = 1.48f
                                    }
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "柏芸记账",
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = versionName,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.5.dp)
                                .background(MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.6f))
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        if (statsNumbers.second <= 0) {
                            Text(
                                text = "开始记下你的第一笔账单吧",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "${statsNumbers.first} 天",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "已坚持记账",
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(width = 0.5.dp, height = 28.dp)
                                        .background(MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.7f))
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "${statsNumbers.second} 笔",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "累计记录账单",
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "about_guides") {
                SmallTitle(text = "使用指南")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperArrow(
                        title = "新手引导",
                        summary = "重新查看功能指南与快捷手势提示",
                        onClick = {
                            MiuixOnboardingActivity.start(context, true)
                        }
                    )
                    SuperArrow(
                        title = "用户须知",
                        summary = "功能说明与默认配置",
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.UserNotice)
                                ?: context.startActivity(Intent(context, UserNoticeActivity::class.java))
                        }
                    )
                    SuperArrow(
                        title = "AI 记账使用指南",
                        summary = "API 配置与使用技巧",
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.AiGuide)
                                ?: context.startActivity(Intent(context, AiGuideActivity::class.java))
                        }
                    )
                }
            }

            item(key = "about_project") {
                SmallTitle(text = "项目与支持")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperArrow(
                        title = "隐私政策",
                        summary = "本地存储与数据安全说明",
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.PrivacyPolicy)
                                ?: context.startActivity(Intent(context, PrivacyPolicyActivity::class.java))
                        }
                    )
                    SuperArrow(
                        title = "GitHub 开源地址",
                        summary = "github.com/cypressincloud/Tally",
                        onClick = {
                            try {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/cypressincloud/Tally"))
                                )
                            } catch (_: Exception) {
                                Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    SuperArrow(
                        title = "开源许可",
                        summary = "Miuix、Room、MPAndroidChart 等",
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.OpenSourceLicense)
                                ?: context.startActivity(Intent(context, OpenSourceLicenseActivity::class.java))
                        }
                    )
                    SuperArrow(
                        title = "赞赏与支持",
                        summary = "请开发者喝杯咖啡",
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.Donate)
                                ?: context.startActivity(Intent(context, DonateActivity::class.java))
                        }
                    )
                }
            }
        }
    }
}

// =====================================================================
// 3. PhotoBackupSettingsActivity
// =====================================================================
class MiuixPhotoBackupController(
    private val pathState: MutableState<String>
) {
    fun updatePath(path: String) {
        pathState.value = path
    }
}

object MiuixPhotoBackupEntry {
    @JvmStatic
    fun attach(
        activity: ComponentActivity,
        initialPath: String,
        onPickFolder: Runnable
    ): MiuixPhotoBackupController {
        val pathState = mutableStateOf(initialPath)
        activity.setContent {
            MiuixPhotoBackupScreen(
                pathText = pathState.value,
                onPickFolder = { onPickFolder.run() },
                onBack = { activity.finish() }
            )
        }
        return MiuixPhotoBackupController(pathState)
    }

    @JvmStatic
    fun resolveDisplayPath(context: Context, uriStr: String): String {
        if (uriStr.isEmpty()) return "未设置"
        return try {
            val uri = Uri.parse(uriStr)
            val file = DocumentFile.fromTreeUri(context, uri)
            file?.name ?: uriStr
        } catch (_: Exception) {
            "路径失效"
        }
    }
}

@Composable
internal fun MiuixPhotoBackupScreen(
    pathText: String,
    onPickFolder: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("enable_photo_backup", false)) }

    MiuixSubPageScaffold(title = "照片备注设置", onBack = onBack) { paddingValues, listState ->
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
                SmallTitle(text = "照片存储配置")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "启用照片备注备份",
                        summary = "记账时附带的照片将自动保存到指定目录",
                        checked = enabled,
                        onCheckedChange = { checked ->
                            enabled = checked
                            prefs.edit().putBoolean("enable_photo_backup", checked).apply()
                            if (checked && prefs.getString("photo_backup_uri", "").isNullOrEmpty()) {
                                Toast.makeText(context, "请先设置照片存储路径", Toast.LENGTH_LONG).show()
                            }
                        }
                    )
                    SuperArrow(
                        title = "选择存储目录",
                        summary = pathText,
                        onClick = onPickFolder
                    )
                }
            }
        }
    }
}

// =====================================================================
// 4. SecuritySettingsActivity
// =====================================================================
class MiuixSecurityController(
    private val biometricState: MutableState<Boolean>
) {
    fun setBiometricChecked(checked: Boolean) {
        biometricState.value = checked
    }
}

object MiuixSecurityEntry {
    @JvmStatic
    fun attach(
        activity: ComponentActivity,
        onRequestEnableBiometric: Runnable
    ): MiuixSecurityController {
        val prefs = activity.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE)
        val biometricState = mutableStateOf(prefs.getBoolean("biometric_enabled", false))
        activity.setContent {
            MiuixSecurityScreen(
                biometricState = biometricState,
                onRequestEnableBiometric = { onRequestEnableBiometric.run() },
                onBack = { activity.finish() }
            )
        }
        return MiuixSecurityController(biometricState)
    }
}

@Composable
internal fun MiuixSecurityScreen(
    biometricState: MutableState<Boolean>,
    onRequestEnableBiometric: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }
    var hasPassword by remember { mutableStateOf(!prefs.getString("app_password", "").isNullOrEmpty()) }
    val showPwdDialog = remember { mutableStateOf(false) }

    MiuixSubPageScaffold(title = "密码与生物识别", onBack = onBack) { paddingValues, listState ->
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
                SmallTitle(text = "应用锁")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperArrow(
                        title = if (hasPassword) "修改应用密码" else "设置应用密码",
                        summary = if (hasPassword) "已设置密码保护" else "未设置密码",
                        onClick = { showPwdDialog.value = true }
                    )
                    SuperSwitch(
                        title = "生物识别登录",
                        summary = if (hasPassword) "使用指纹或面容快速解锁" else "请先设置应用密码",
                        checked = biometricState.value && hasPassword,
                        enabled = hasPassword,
                        onCheckedChange = { checked ->
                            if (checked) {
                                onRequestEnableBiometric()
                            } else {
                                biometricState.value = false
                                prefs.edit().putBoolean("biometric_enabled", false).apply()
                                Toast.makeText(context, "生物识别已关闭", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }
        }

        var pwdInput by remember { mutableStateOf("") }
        LaunchedEffect(showPwdDialog.value) {
            if (showPwdDialog.value) pwdInput = ""
        }
        WindowDialog(
            show = showPwdDialog.value,
            title = if (hasPassword) "修改应用密码" else "设置应用密码",
            onDismissRequest = { showPwdDialog.value = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = pwdInput,
                    onValueChange = { pwdInput = it },
                    label = "输入至少 4 位密码",
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (hasPassword) {
                        TextButton(
                            text = "清除密码",
                            onClick = {
                                prefs.edit().remove("app_password").putBoolean("biometric_enabled", false).apply()
                                hasPassword = false
                                biometricState.value = false
                                showPwdDialog.value = false
                                Toast.makeText(context, "密码已清除，生物识别已自动关闭", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        TextButton(
                            text = "取消",
                            onClick = { showPwdDialog.value = false },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    TextButton(
                        text = "确定",
                        onClick = {
                            if (pwdInput.length >= 4) {
                                prefs.edit().putString("app_password", pwdInput).apply()
                                MyApplication.isUnlocked = true
                                hasPassword = true
                                showPwdDialog.value = false
                                Toast.makeText(context, "密码设置成功", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "密码长度不能少于4位", Toast.LENGTH_SHORT).show()
                            }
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
// 5. BudgetManagementActivity
// =====================================================================
object MiuixBudgetManagementEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixBudgetManagementScreen(onBack = { activity.finish() })
        }
    }
}

@Composable
internal fun MiuixBudgetManagementScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }

    var isBudgetEnabled by remember { mutableStateOf(prefs.getBoolean("is_budget_enabled", false)) }
    var isDetailedEnabled by remember { mutableStateOf(prefs.getBoolean("is_detailed_budget_enabled", false)) }
    var showBudgetDates by remember { mutableStateOf(prefs.getBoolean(MonthlyBudget.KEY_RECORD_DATE_BACKGROUND, true)) }
    var showBudgetCard by remember { mutableStateOf(prefs.getBoolean(MonthlyBudget.KEY_RECORD_CARD, true)) }

    val initialMonthly = remember { prefs.getFloat("monthly_budget", 0f) }
    var monthlyText by remember {
        mutableStateOf(if (initialMonthly > 0f) initialMonthly.toString() else "")
    }

    val categories = remember {
        CategoryManager.getExpenseCategories(context).filter { it != "自定义" }
    }
    val categoryMap = remember {
        mutableStateMapOf<String, String>().apply {
            categories.forEach { cat ->
                val v = prefs.getFloat("budget_cat_$cat", 0f)
                put(cat, if (v > 0f) v.toString() else "")
            }
        }
    }

    val effectiveMonthly = if (isDetailedEnabled) {
        categories.sumOf { categoryMap[it]?.toDoubleOrNull() ?: 0.0 }
    } else {
        monthlyText.toDoubleOrNull() ?: 0.0
    }
    val dailyAvg = effectiveMonthly / YearMonth.now().lengthOfMonth()

    MiuixSubPageScaffold(title = "预算管理设置", onBack = onBack) { paddingValues, listState ->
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
                SmallTitle(text = "预算开关")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "启用预算模块",
                        summary = "在底栏显示预算页并跟踪月度支出",
                        checked = isBudgetEnabled,
                        onCheckedChange = {
                            isBudgetEnabled = it
                            prefs.edit().putBoolean("is_budget_enabled", it).apply()
                        }
                    )
                    SuperSwitch(
                        title = "启用分类详细预算",
                        summary = "按消费分类分别设定月度限额",
                        checked = isDetailedEnabled,
                        onCheckedChange = {
                            isDetailedEnabled = it
                            prefs.edit().putBoolean("is_detailed_budget_enabled", it).apply()
                        }
                    )
                    SuperSwitch(
                        title = "日历预算底色",
                        summary = "未超支显示绿色，超支显示红色",
                        checked = showBudgetDates,
                        onCheckedChange = {
                            showBudgetDates = it
                            prefs.edit().putBoolean(MonthlyBudget.KEY_RECORD_DATE_BACKGROUND, it).apply()
                        }
                    )
                    SuperSwitch(
                        title = "记账页显示预算卡片",
                        summary = "在农历下方显示所选日期的预算进度",
                        checked = showBudgetCard,
                        onCheckedChange = {
                            showBudgetCard = it
                            prefs.edit().putBoolean(MonthlyBudget.KEY_RECORD_CARD, it).apply()
                        }
                    )
                }
            }

            if (isBudgetEnabled) {
                item {
                    val isMasked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                    SmallTitle(
                        text = if (isDetailedEnabled) {
                            if (isMasked) "分类月预算 · 合计 ****"
                            else "分类月预算 · 合计 ¥${String.format(Locale.US, "%.2f", effectiveMonthly)}"
                        } else {
                            if (isMasked) "月度总预算 · 日均 ****"
                            else "月度总预算 · 日均 ¥${String.format(Locale.US, "%.2f", dailyAvg)}"
                        }
                    )
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (!isDetailedEnabled) {
                                TextField(
                                    value = monthlyText,
                                    onValueChange = { if (it.isEmpty() || it.matches(Regex("^\\d*\\.?\\d{0,2}$"))) monthlyText = it },
                                    label = "每月总预算 (¥)",
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                categories.forEach { cat ->
                                    TextField(
                                        value = categoryMap[cat] ?: "",
                                        onValueChange = { input ->
                                            if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                                categoryMap[cat] = input
                                            }
                                        },
                                        label = "$cat 月预算 (¥)",
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            TextButton(
                                text = "保存预算设置",
                                onClick = {
                                    if (isDetailedEnabled) {
                                        var sum = 0f
                                        val editor = prefs.edit()
                                        categories.forEach { cat ->
                                            val v = categoryMap[cat]?.toFloatOrNull() ?: 0f
                                            editor.putFloat("budget_cat_$cat", v)
                                            sum += v
                                        }
                                        editor.putFloat("monthly_budget", sum).apply()
                                        Toast.makeText(context, "详细分类预算已保存\n月总额更新为: $sum", Toast.LENGTH_SHORT).show()
                                        onBack()
                                    } else {
                                        val v = monthlyText.toFloatOrNull()
                                        if (v == null) {
                                            Toast.makeText(context, "请输入有效的金额", Toast.LENGTH_SHORT).show()
                                        } else {
                                            prefs.edit().putFloat("monthly_budget", v).apply()
                                            Toast.makeText(context, "全局预算设置已保存", Toast.LENGTH_SHORT).show()
                                            onBack()
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                }
            }
        }
    }
}

// =====================================================================
// 6. WebdavSettingsActivity
// =====================================================================
object MiuixWebdavEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixWebdavScreen(activity = activity, onBack = { activity.finish() })
        }
    }
}

@Composable
internal fun MiuixWebdavScreen(activity: ComponentActivity, onBack: () -> Unit) {
    val prefs = remember { activity.getSharedPreferences("webdav_prefs", Context.MODE_PRIVATE) }
    var url by remember { mutableStateOf(prefs.getString("webdav_url", "") ?: "") }
    var username by remember { mutableStateOf(prefs.getString("webdav_username", "") ?: "") }
    val initialPwdRes = remember {
        com.example.budgetapp.util.SecurePrefsHelper.readSecret(prefs, "webdav_password")
    }
    var password by remember { mutableStateOf(initialPwdRes.value) }
    var autoSync by remember { mutableStateOf(prefs.getBoolean("webdav_auto_sync", false)) }
    var lastBackupTime by remember { mutableStateOf(prefs.getLong("webdav_last_backup_time", 0L)) }
    var syncDirty by remember { mutableStateOf(com.example.budgetapp.BackupManager.isAutoSyncDirty(activity)) }
    var lastError by remember { mutableStateOf(com.example.budgetapp.BackupManager.getLastAutoSyncError(activity)) }
    var isUploading by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }
    var showSyncConfirm by remember { mutableStateOf(false) }

    val isPlainHttp = remember(url) {
        url.trim().lowercase().startsWith("http://")
    }

    val lastBackupLabel = remember(lastBackupTime, syncDirty, lastError) {
        val base = if (lastBackupTime == 0L) "暂无备份记录" else {
            val diffMin = (System.currentTimeMillis() - lastBackupTime) / (1000L * 60)
            when {
                diffMin < 1 -> "上次备份：刚刚"
                diffMin < 60 -> "上次备份：$diffMin 分钟前"
                diffMin < 1440 -> "上次备份：${diffMin / 60} 小时前"
                else -> "上次备份：${diffMin / 1440} 天前"
            }
        }
        when {
            lastError.isNotBlank() && syncDirty -> "$base · 上次同步失败（点此补传）：$lastError"
            syncDirty -> "$base · 有未同步改动（点此立即补传）"
            lastError.isNotBlank() -> "$base · 提示：$lastError"
            else -> base
        }
    }

    MiuixSubPageScaffold(title = "WebDAV 云端备份", onBack = onBack) { paddingValues, listState ->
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
                SmallTitle(text = "服务器配置")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val stripBreaks: (String) -> String = { it.replace("\r", "").replace("\n", "") }
                        TextField(
                            value = url,
                            onValueChange = { url = stripBreaks(it) },
                            label = "WebDAV 服务器地址",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (isPlainHttp) {
                            Text(
                                text = "⚠️ 当前为 http:// 明文连接，备份包含 AI Key 与账号密码，强烈建议改用 https://",
                                fontSize = 12.sp,
                                color = Color(0xFFD97706)
                            )
                        }
                        TextField(
                            value = username,
                            onValueChange = { username = stripBreaks(it) },
                            label = "用户名",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextField(
                            value = password,
                            onValueChange = { password = stripBreaks(it) },
                            label = "应用密码",
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            text = "保存配置",
                            onClick = {
                                val cleanUrl = com.example.budgetapp.ai.AiConfig.sanitizeSingleLine(url)
                                val cleanUser = com.example.budgetapp.ai.AiConfig.sanitizeSingleLine(username)
                                val cleanPwd = com.example.budgetapp.ai.AiConfig.sanitizeSingleLine(password)
                                if (cleanUrl.isBlank() || cleanUser.isBlank() || (cleanPwd.isBlank() && !initialPwdRes.decryptFailed)) {
                                    Toast.makeText(activity, "请填写完整配置信息", Toast.LENGTH_SHORT).show()
                                } else {
                                    val editor = prefs.edit()
                                        .putString("webdav_url", cleanUrl)
                                        .putString("webdav_username", cleanUser)
                                        .putBoolean("webdav_auto_sync", autoSync)
                                    if (cleanPwd.isNotEmpty() || !initialPwdRes.decryptFailed) {
                                        com.example.budgetapp.util.SecurePrefsHelper.putSecret(editor, "webdav_password", cleanPwd)
                                    }
                                    editor.apply()
                                    val tip = if (cleanUrl.lowercase().startsWith("http://")) {
                                        "WebDAV 配置已保存（建议改用 https:// 以保护隐私）"
                                    } else {
                                        "WebDAV 配置已保存"
                                    }
                                    Toast.makeText(activity, tip, Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "同步选项")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "自动同步",
                        summary = "记账或资产变动后静默上传到 WebDAV",
                        checked = autoSync,
                        onCheckedChange = {
                            autoSync = it
                            prefs.edit().putBoolean("webdav_auto_sync", it).apply()
                        }
                    )
                    SuperArrow(
                        title = "备份状态",
                        summary = lastBackupLabel,
                        onClick = {
                            if (syncDirty && autoSync) {
                                com.example.budgetapp.BackupManager.flushPendingAutoUploadIfNeeded(activity)
                                Toast.makeText(activity, "已触发后台补传", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }

            item {
                SmallTitle(text = "手动操作")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TextButton(
                            text = if (isUploading) "打包上传中..." else "上传数据到云端",
                            enabled = !isUploading && !isSyncing,
                            onClick = {
                                if (url.isBlank() || username.isBlank() || password.isBlank()) {
                                    Toast.makeText(activity, "请先填写并保存 WebDAV 配置", Toast.LENGTH_SHORT).show()
                                    return@TextButton
                                }
                                isUploading = true
                                val u = url.trim(); val usr = username.trim(); val pwd = password.trim()
                                val appCtx = activity.applicationContext
                                com.example.budgetapp.util.AppExecutors.runOnNetwork {
                                    try {
                                        val db = AppDatabase.getDatabase(appCtx)
                                        val txs = db.transactionDao().getAllTransactionsSync()
                                        val assets = db.assetAccountDao().getAllAssetsSync()
                                        val goals = db.goalDao().getAllGoalsSync()
                                        com.example.budgetapp.BackupManager.uploadToWebDAV(appCtx, u, usr, pwd, txs, assets, goals)
                                        activity.runOnUiThread {
                                            if (activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                                            val now = System.currentTimeMillis()
                                            prefs.edit().putLong("webdav_last_backup_time", now).apply()
                                            lastBackupTime = now
                                            syncDirty = false
                                            lastError = ""
                                            isUploading = false
                                            Toast.makeText(activity, "✅ 备份数据已成功上传至 WebDAV！", Toast.LENGTH_LONG).show()
                                        }
                                    } catch (e: Exception) {
                                        activity.runOnUiThread {
                                            if (activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                                            isUploading = false
                                            Toast.makeText(activity, "❌ 上传失败: ${e.message}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                        TextButton(
                            text = if (isSyncing) "下载同步中..." else "从云端同步覆盖本地",
                            enabled = !isUploading && !isSyncing,
                            onClick = {
                                if (url.isBlank() || username.isBlank() || password.isBlank()) {
                                    Toast.makeText(activity, "请先填写并保存 WebDAV 配置", Toast.LENGTH_SHORT).show()
                                } else {
                                    showSyncConfirm = true
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        WindowDialog(
            show = showSyncConfirm,
            title = "同步数据确认",
            summary = "从 WebDAV 同步数据将会覆盖本地现有的所有账单、资产和分类设置，是否继续？",
            onDismissRequest = { showSyncConfirm = false }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showSyncConfirm = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "确认同步",
                    onClick = {
                        showSyncConfirm = false
                        isSyncing = true
                        val u = url.trim(); val usr = username.trim(); val pwd = password.trim()
                        val appCtx = activity.applicationContext
                        com.example.budgetapp.util.AppExecutors.runOnNetwork {
                            try {
                                val data = com.example.budgetapp.BackupManager.downloadFromWebDAV(appCtx, u, usr, pwd)
                                val db = AppDatabase.getDatabase(appCtx)
                                com.example.budgetapp.BackupManager.runWithAutoSyncSuppressed {
                                    db.runInTransaction {
                                        db.transactionDao().deleteAll()
                                        db.goalDao().deleteAll()
                                        db.assetAccountDao().getAllAssetsSync()?.forEach {
                                            db.assetAccountDao().delete(it)
                                        }
                                        if (!data.records.isNullOrEmpty()) {
                                            db.transactionDao().insertAll(data.records)
                                        }
                                        data.assets?.forEach { db.assetAccountDao().insert(it) }
                                        if (!data.goals.isNullOrEmpty()) {
                                            db.goalDao().insertAll(data.goals)
                                        }
                                    }
                                }
                                activity.runOnUiThread {
                                    if (activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                                    syncDirty = false
                                    lastError = ""
                                    isSyncing = false
                                    Toast.makeText(
                                        activity,
                                        "✅ 数据同步成功！请重启应用生效（新设备需重填 AI Key 与 WebDAV 密码）。",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            } catch (e: Exception) {
                                activity.runOnUiThread {
                                    if (activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                                    isSyncing = false
                                    Toast.makeText(activity, "❌ 同步失败: ${e.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary()
                )
            }
        }
    }
}
