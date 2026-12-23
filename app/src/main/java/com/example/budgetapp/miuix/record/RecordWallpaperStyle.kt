package com.example.budgetapp.miuix.record

import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.budgetapp.miuix.MiuixViewStyler
import com.example.budgetapp.miuix.MiuixWallpaperGlass
import kotlin.math.roundToInt

@Composable
internal fun RecordWallpaperBackdrop(
    modifier: Modifier,
    cornerRadiusDp: Float = 0f,
    bottomCornerRadiusDp: Float = 0f,
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            View(context).apply {
                background = MiuixWallpaperGlass.createUniformGlassDrawable(
                    this, MiuixViewStyler.resolvePalette(context), cornerRadiusDp,
                    drawBorder = cornerRadiusDp > 0f
                )
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        val dp = (view.tag as? Float) ?: 0f
                        val rPx = (dp * view.resources.displayMetrics.density).roundToInt().coerceAtLeast(0)
                        if (rPx > 0 && view.width > 0 && view.height > 0) {
                            // 仅裁剪底部左右圆角，顶部保持平直，避免 AndroidView 忽略 Compose graphicsLayer 圆角裁剪
                            outline.setRoundRect(0, -rPx, view.width, view.height, rPx.toFloat())
                        } else {
                            outline.setRect(0, 0, view.width, view.height)
                        }
                    }
                }
            }
        },
        update = { view ->
            val prev = (view.tag as? Float) ?: -1f
            if (prev != bottomCornerRadiusDp) {
                view.tag = bottomCornerRadiusDp
                view.clipToOutline = bottomCornerRadiusDp > 0.1f
                view.invalidateOutline()
            }
        }
    )
}

internal val LocalRecordWallpaper = compositionLocalOf { false }

