package com.example.budgetapp.miuix.record

import android.graphics.RenderNode
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.example.budgetapp.miuix.LocalMiuixGlassRefreshTick
import com.example.budgetapp.miuix.MiuixViewStyler
import com.example.budgetapp.miuix.MiuixWallpaperGlass
import kotlin.math.abs

/**
 * 纯 Compose drawBehind 实时毛玻璃底板（替代原 AndroidView + OnPreDrawListener 全树遍历）：
 * - 与预算/资产/明细/统计页共用同一套 MiuixWallpaperGlass GPU RenderNode 管线；
 * - 坐标变化在同帧 Draw 阶段同步采样（零重组、零 1 帧滞后），对 < 0.5px 微震荡节流并跳过离屏录制。
 */
@Composable
internal fun RecordWallpaperBackdrop(
    modifier: Modifier,
    cornerRadiusDp: Float = 0f,
    bottomCornerRadiusDp: Float = 0f,
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val density = LocalDensity.current
    val palette = remember(context) { MiuixViewStyler.resolvePalette(context) }
    val resolvedTint = remember(palette) {
        ColorUtils.setAlphaComponent(palette.cardSurface, MiuixWallpaperGlass.NAV_GLASS_TINT_ALPHA)
    }
    val (borderTop, borderBottom) = remember(palette, cornerRadiusDp) {
        if (cornerRadiusDp > 0f) {
            MiuixWallpaperGlass.resolveNavGlassBorderColors(palette)
        } else {
            0 to 0
        }
    }
    val radiusPx = with(density) { cornerRadiusDp.dp.toPx() }
    val renderNode = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RenderNode("miuix_record_live_glass")
        } else {
            null
        }
    }
    val externalRefreshState = LocalMiuixGlassRefreshTick.current
    var coordsRef by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var positionTick by remember { mutableIntStateOf(0) }
    var lastPosX by remember { mutableFloatStateOf(Float.NaN) }
    var lastPosY by remember { mutableFloatStateOf(Float.NaN) }

    val clipModifier = when {
        bottomCornerRadiusDp > 0.1f -> Modifier.clip(
            RoundedCornerShape(
                bottomStart = bottomCornerRadiusDp.dp,
                bottomEnd = bottomCornerRadiusDp.dp
            )
        )
        cornerRadiusDp > 0.1f -> Modifier.clip(RoundedCornerShape(cornerRadiusDp.dp))
        else -> Modifier
    }

    Box(
        modifier = modifier
            .then(clipModifier)
            .onGloballyPositioned { coords ->
                coordsRef = coords
                val pos = coords.positionInWindow()
                val dx = abs(pos.x - lastPosX)
                val dy = abs(pos.y - lastPosY)
                if (lastPosX.isNaN() || dx >= 0.5f || dy >= 0.5f) {
                    lastPosX = pos.x
                    lastPosY = pos.y
                    positionTick++
                }
            }
            .drawBehind {
                @Suppress("UNUSED_VARIABLE")
                val tick = positionTick
                @Suppress("UNUSED_VARIABLE")
                val extTick = externalRefreshState?.value ?: 0
                val myCoords = coordsRef?.takeIf { it.isAttached } ?: return@drawBehind
                if (size.width <= 0.5f || size.height <= 0.5f) return@drawBehind
                val winPos = myCoords.positionInWindow()
                val rootW = hostView.rootView.width.toFloat()
                val rootH = hostView.rootView.height.toFloat()
                if (rootW > 0f && rootH > 0f &&
                    (winPos.x + size.width <= 0f || winPos.x >= rootW ||
                        winPos.y + size.height <= 0f || winPos.y >= rootH)
                ) {
                    return@drawBehind
                }
                val scrPos = myCoords.positionOnScreen()
                MiuixWallpaperGlass.drawLiveGlassOnCanvas(
                    canvas = drawContext.canvas.nativeCanvas,
                    hostView = hostView,
                    renderNode = renderNode,
                    widthPx = size.width,
                    heightPx = size.height,
                    screenX = scrPos.x,
                    screenY = scrPos.y,
                    radiusPx = radiusPx,
                    tintColor = resolvedTint,
                    borderColor = borderTop,
                    blurRadiusDp = MiuixWallpaperGlass.NAV_GLASS_BLUR_DP,
                    borderBottomColor = borderBottom,
                    inWindowX = winPos.x,
                    inWindowY = winPos.y,
                    relativeToHost = false
                )
            }
    )
}

internal val LocalRecordWallpaper = compositionLocalOf { false }
