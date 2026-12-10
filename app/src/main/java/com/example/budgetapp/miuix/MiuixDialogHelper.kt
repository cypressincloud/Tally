package com.example.budgetapp.miuix

import android.app.Activity
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 供传统 XML Activity 调用原生 Miuix 风格弹窗的桥接工具：
 * - 统一委托包级 `WindowDialog`（底层使用 Miuix 开源库原生弹窗动效 + 底部悬浮大圆角）
 * - 自定义壁纸模式下弹窗本体与内部所有 `TextButton` 均自动应用实时 GPU 高斯模糊 (`miuixLiveGlass`)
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
                    WindowDialog(
                        show = show,
                        title = title,
                        summary = summary.ifEmpty { null },
                        onDismissRequest = { dismissAndRemove() }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TextButton(
                                text = cancelText,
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
                    WindowDialog(
                        show = show,
                        title = "添加照片备注",
                        onDismissRequest = { dismissAndRemove { onCancel.run() } }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextButton(
                                text = "拍照",
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = { dismissAndRemove { onCamera.run() } },
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextButton(
                                text = "从相册选择",
                                onClick = { dismissAndRemove { onGallery.run() } },
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextButton(
                                text = "取消",
                                onClick = { dismissAndRemove { onCancel.run() } },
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
}
