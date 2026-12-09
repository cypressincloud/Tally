package com.example.budgetapp.miuix

import android.content.Intent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.MainActivity
import com.example.budgetapp.util.ThemeConfig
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

object MiuixThemeSettingsEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixThemeSettingsScreen(
                onBack = { activity.finish() },
                onSwitchOutOfMiuix = {
                    val intent = Intent(activity, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    }
                    activity.startActivity(intent)
                    activity.finish()
                }
            )
        }
    }
}

@Composable
fun MiuixThemeSettingsScreen(
    onBack: () -> Unit,
    onSwitchOutOfMiuix: () -> Unit
) {
    val context = LocalContext.current
    val themeModeItems = remember {
        listOf("跟随系统", "日间模式", "夜间模式", "自定义主题", "Miuix")
    }
    val colorModeItems = remember {
        ThemeConfig.MIUIX_COLOR_MODE_LABELS.toList()
    }
    val topBarStyleItems = remember {
        ThemeConfig.MIUIX_TOPBAR_STYLE_LABELS.toList()
    }

    var selectedThemeIndex by remember {
        mutableIntStateOf(
            when (ThemeConfig.getThemeMode(context)) {
                AppCompatDelegate.MODE_NIGHT_NO -> 1
                AppCompatDelegate.MODE_NIGHT_YES -> 2
                ThemeConfig.THEME_MODE_CUSTOM_BG -> 3
                ThemeConfig.THEME_MODE_MIUIX -> 4
                else -> 0
            }
        )
    }

    var selectedColorMode by remember {
        mutableIntStateOf(ThemeConfig.getMiuixColorMode(context))
    }

    var selectedTopBarStyle by remember {
        mutableIntStateOf(ThemeConfig.getMiuixTopBarStyle(context))
    }

    var customBgEnabled by remember {
        mutableStateOf(ThemeConfig.isMiuixCustomBgEnabled(context))
    }
    var dayBgUri by remember {
        mutableStateOf(ThemeConfig.getMiuixCustomBgDayUri(context))
    }
    var nightBgUri by remember {
        mutableStateOf(ThemeConfig.getMiuixCustomBgNightUri(context))
    }
    var customBgTextMode by remember {
        mutableIntStateOf(ThemeConfig.getMiuixCustomBgTextMode(context))
    }
    val customBgTextModeItems = remember { listOf("自动识别", "深色文字", "浅色文字") }
    var pickingTarget by remember { mutableIntStateOf(0) } // 1 = day, 2 = night

    val pickBgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                val uriStr = uri.toString()
                MiuixWallpaperGlass.clearCache()
                if (pickingTarget == 1) {
                    ThemeConfig.setMiuixCustomBgDayUri(context, uriStr)
                    dayBgUri = uriStr
                    Toast.makeText(context, "日间壁纸已保存", Toast.LENGTH_SHORT).show()
                } else if (pickingTarget == 2) {
                    ThemeConfig.setMiuixCustomBgNightUri(context, uriStr)
                    nightBgUri = uriStr
                    Toast.makeText(context, "夜间壁纸已保存", Toast.LENGTH_SHORT).show()
                }
                ThemeConfig.applyNightMode(context)
            } catch (_: SecurityException) {
                Toast.makeText(context, "获取图片权限失败", Toast.LENGTH_SHORT).show()
            }
        }
    }

    MiuixAdaptiveScaffold(
        title = "主题设置",
        onBack = onBack,
        colorMode = selectedColorMode,
        topBarStyleOverride = selectedTopBarStyle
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
                    SmallTitle(text = "主题模式")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperDropdown(
                            title = "界面主题",
                            summary = "切换传统界面或 Miuix (HyperOS) 风格界面",
                            items = themeModeItems,
                            selectedIndex = selectedThemeIndex,
                            onSelectedIndexChange = { index ->
                                selectedThemeIndex = index
                                val newMode = when (index) {
                                    1 -> AppCompatDelegate.MODE_NIGHT_NO
                                    2 -> AppCompatDelegate.MODE_NIGHT_YES
                                    3 -> ThemeConfig.THEME_MODE_CUSTOM_BG
                                    4 -> ThemeConfig.THEME_MODE_MIUIX
                                    else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                                }
                                ThemeConfig.setThemeMode(context, newMode)
                                ThemeConfig.applyNightMode(context)
                                if (newMode != ThemeConfig.THEME_MODE_MIUIX) {
                                    onSwitchOutOfMiuix()
                                }
                            }
                        )
                    }
                }

                item {
                    SmallTitle(text = "Miuix 外观配置")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperDropdown(
                            title = "深浅色与 Monet 取色",
                            summary = colorModeItems.getOrElse(selectedColorMode) { "跟随系统" },
                            items = colorModeItems,
                            selectedIndex = selectedColorMode,
                            onSelectedIndexChange = { index ->
                                selectedColorMode = index
                                ThemeConfig.setMiuixColorMode(context, index)
                                ThemeConfig.applyNightMode(context)
                            }
                        )
                        SuperDropdown(
                            title = "标题栏背景样式",
                            summary = topBarStyleItems.getOrElse(selectedTopBarStyle) { "渐变模糊" },
                            items = topBarStyleItems,
                            selectedIndex = selectedTopBarStyle,
                            onSelectedIndexChange = { index ->
                                selectedTopBarStyle = index
                                ThemeConfig.setMiuixTopBarStyle(context, index)
                            }
                        )
                    }
                }

                item {
                    SmallTitle(text = "自定义背景")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperSwitch(
                            title = "开启自定义背景",
                            summary = "支持分别设置日间/夜间壁纸",
                            checked = customBgEnabled,
                            onCheckedChange = { checked ->
                                customBgEnabled = checked
                                ThemeConfig.setMiuixCustomBgEnabled(context, checked)
                                ThemeConfig.applyNightMode(context)
                            }
                        )
                        if (customBgEnabled) {
                            SuperArrow(
                                title = "日间背景壁纸",
                                summary = if (dayBgUri != null) "已设置（点击更换）" else "未设置（点击选择图片）",
                                onClick = {
                                    pickingTarget = 1
                                    pickBgLauncher.launch(arrayOf("image/*"))
                                }
                            )
                            SuperArrow(
                                title = "夜间背景壁纸",
                                summary = if (nightBgUri != null) "已设置（点击更换）" else "未设置（点击选择图片）",
                                onClick = {
                                    pickingTarget = 2
                                    pickBgLauncher.launch(arrayOf("image/*"))
                                }
                            )
                            SuperDropdown(
                                title = "背景裸露文字颜色",
                                summary = "自动根据壁纸明暗切换，也可手动指定黑/白字",
                                items = customBgTextModeItems,
                                selectedIndex = customBgTextMode.coerceIn(0, customBgTextModeItems.lastIndex),
                                onSelectedIndexChange = { idx ->
                                    customBgTextMode = idx
                                    ThemeConfig.setMiuixCustomBgTextMode(context, idx)
                                    val act = context as? android.app.Activity
                                    if (act != null) {
                                        MiuixViewStyler.applySystemBars(act)
                                    }
                                }
                            )
                            if (dayBgUri != null || nightBgUri != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (dayBgUri != null) {
                                        TextButton(
                                            text = "清除日间壁纸",
                                            onClick = {
                                                ThemeConfig.setMiuixCustomBgDayUri(context, null)
                                                dayBgUri = null
                                                ThemeConfig.applyNightMode(context)
                                                Toast.makeText(context, "已清除日间壁纸", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (nightBgUri != null) {
                                        TextButton(
                                            text = "清除夜间壁纸",
                                            onClick = {
                                                ThemeConfig.setMiuixCustomBgNightUri(context, null)
                                                nightBgUri = null
                                                ThemeConfig.applyNightMode(context)
                                                Toast.makeText(context, "已清除夜间壁纸", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "仅设置一张壁纸时全天使用该壁纸，主题配色仍跟随深浅色与 Monet 设置。设置两张壁纸时随深浅色切换。",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                            )
                        }
                    }
                }

                item {
                    SmallTitle(text = "Miuix 视觉预览")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "HyperOS / Miuix 设计语言",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "保留原有主界面布局与全部功能，底栏替换为澎湃风格悬浮导航栏（FloatingNavigationBar），并应用 Miuix 圆角卡片、设置分组列表、深浅色与系统 Monet 动态取色。",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    text = "立即体验主界面",
                                    onClick = {
                                        val intent = Intent(context, MainActivity::class.java).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                        }
                                        context.startActivity(intent)
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.textButtonColorsPrimary()
                                )
                            }
                        }
                    }
                }
            }
        }
}
