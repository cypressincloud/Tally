package com.example.budgetapp.miuix

import android.app.Activity
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 供传统 XML Activity 调用 Miuix 风格确认弹窗的桥接工具：
 * - 自定义壁纸模式：实时 `miuixLiveGlass` 毛玻璃弹窗 + 玻璃化 `TextButton`
 * - 默认 Miuix 模式：浅灰（日间 `#F4F4F4`）/ 深色容器（夜间）卡片 + Miuix `TextButton`
 */
object MiuixDialogHelper {

    @JvmStatic
    fun showConfirmDialog(
        activity: Activity,
        title: String,
        summary: String,
        confirmText: String,
        cancelText: String,
        isDestructive: Boolean,
        onConfirm: Runnable
    ) {
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val isCustomBg = ThemeConfig.isMiuixCustomBgActive(activity)
        val isDark = ThemeConfig.isMiuixEffectiveDark(activity)
        var show by mutableStateOf(false)
        var cleanedUp = false

        lateinit var composeView: ComposeView
        fun dismissAndRemove() {
            if (!show && cleanedUp) return
            show = false
            if (!cleanedUp) {
                cleanedUp = true
                composeView.postDelayed({
                    (composeView.parent as? ViewGroup)?.removeView(composeView)
                }, 220L)
            }
        }

        composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    LaunchedEffect(Unit) { show = true }
                    BackHandler(enabled = show) { dismissAndRemove() }

                    AnimatedVisibility(
                        visible = show,
                        enter = fadeIn(tween(180)),
                        exit = fadeOut(tween(150))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = if (isDark) 0.48f else 0.30f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { dismissAndRemove() }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedVisibility(
                                visible = show,
                                enter = scaleIn(tween(200), initialScale = 0.94f) + fadeIn(tween(180)),
                                exit = scaleOut(tween(150), targetScale = 0.96f) + fadeOut(tween(150))
                            ) {
                                val shape = RoundedCornerShape(28.dp)
                                val surfaceModifier = if (isCustomBg) {
                                    Modifier.miuixLiveGlass(
                                        cornerRadius = 28.dp,
                                        tintAlpha = if (isDark) 156 else 188,
                                        blurRadiusDp = 28f
                                    )
                                } else {
                                    val solidBg = if (isDark) {
                                        MiuixTheme.colorScheme.surfaceContainer
                                    } else {
                                        Color(0xFFF4F4F4)
                                    }
                                    Modifier.background(solidBg)
                                }

                                Column(
                                    modifier = Modifier
                                        .padding(horizontal = 24.dp)
                                        .fillMaxWidth()
                                        .widthIn(max = 420.dp)
                                        .clip(shape)
                                        .then(surfaceModifier)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {}
                                        )
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = title,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (summary.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = summary,
                                            fontSize = 14.5.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(22.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        TextButton(
                                            text = cancelText,
                                            colors = if (!isCustomBg && !isDark) {
                                                ButtonDefaults.textButtonColors(
                                                    color = Color(0xFFE6E6E6),
                                                    textColor = MiuixTheme.colorScheme.onSurface
                                                )
                                            } else {
                                                ButtonDefaults.textButtonColors()
                                            },
                                            onClick = { dismissAndRemove() },
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            text = confirmText,
                                            colors = if (isDestructive) {
                                                ButtonDefaults.textButtonColors(
                                                    color = MiuixTheme.colorScheme.errorContainer,
                                                    textColor = MiuixTheme.colorScheme.onErrorContainer
                                                )
                                            } else {
                                                ButtonDefaults.textButtonColorsPrimary()
                                            },
                                            onClick = {
                                                dismissAndRemove()
                                                onConfirm.run()
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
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

    @JvmStatic
    fun showPhotoActionDialog(
        activity: Activity,
        onCamera: Runnable,
        onGallery: Runnable,
        onCancel: Runnable
    ) {
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val isCustomBg = ThemeConfig.isMiuixCustomBgActive(activity)
        val isDark = ThemeConfig.isMiuixEffectiveDark(activity)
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
                }, 200L)
            }
        }

        composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    LaunchedEffect(Unit) { show = true }
                    BackHandler(enabled = show) {
                        dismissAndRemove { onCancel.run() }
                    }

                    AnimatedVisibility(
                        visible = show,
                        enter = fadeIn(tween(180)),
                        exit = fadeOut(tween(150))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = if (isDark) 0.48f else 0.30f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { dismissAndRemove { onCancel.run() } }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedVisibility(
                                visible = show,
                                enter = scaleIn(tween(200), initialScale = 0.94f) + fadeIn(tween(180)),
                                exit = scaleOut(tween(150), targetScale = 0.96f) + fadeOut(tween(150))
                            ) {
                                val shape = RoundedCornerShape(28.dp)
                                val surfaceModifier = if (isCustomBg) {
                                    Modifier.miuixLiveGlass(
                                        cornerRadius = 28.dp,
                                        tintAlpha = if (isDark) 156 else 188,
                                        blurRadiusDp = 28f
                                    )
                                } else {
                                    val solidBg = if (isDark) {
                                        MiuixTheme.colorScheme.surfaceContainer
                                    } else {
                                        Color(0xFFF4F4F4)
                                    }
                                    Modifier.background(solidBg)
                                }
                                val neutralBtnColors = if (!isCustomBg && !isDark) {
                                    ButtonDefaults.textButtonColors(
                                        color = Color(0xFFE6E6E6),
                                        textColor = MiuixTheme.colorScheme.onSurface
                                    )
                                } else {
                                    ButtonDefaults.textButtonColors()
                                }

                                Column(
                                    modifier = Modifier
                                        .padding(horizontal = 24.dp)
                                        .fillMaxWidth()
                                        .widthIn(max = 420.dp)
                                        .clip(shape)
                                        .then(surfaceModifier)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {}
                                        )
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "添加照片备注",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    TextButton(
                                        text = "拍照",
                                        colors = ButtonDefaults.textButtonColorsPrimary(),
                                        onClick = { dismissAndRemove { onCamera.run() } },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextButton(
                                        text = "从相册选择",
                                        colors = neutralBtnColors,
                                        onClick = { dismissAndRemove { onGallery.run() } },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextButton(
                                        text = "取消",
                                        colors = neutralBtnColors,
                                        onClick = { dismissAndRemove { onCancel.run() } },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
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
