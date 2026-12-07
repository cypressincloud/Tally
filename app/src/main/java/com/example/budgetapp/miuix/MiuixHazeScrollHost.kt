package com.example.budgetapp.miuix

import android.content.Context
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource

/**
 * Hosts a legacy XML scroll container as a Haze source and draws the exact same
 * `hazeEffect { blurRadius = 25.dp; progressive = verticalGradient(1f -> 0f) }` top-bar blur
 * used by the Miuix Compose settings pages, so XML modules (Details / Stats) get a pixel-identical,
 * silky progressive blur instead of a hand-rolled approximation.
 */
class MiuixHazeScrollHost(
    context: Context,
    scrollView: View,
    bgColor: Int,
    isDark: Boolean,
    customBg: Boolean,
    initialBarHeightPx: Int
) {
    val progress = mutableFloatStateOf(0f)
    val barHeightPx = mutableIntStateOf(initialBarHeightPx)

    val composeView: ComposeView = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            val hazeState = remember { HazeState() }
            val bg = Color(bgColor)
            val p = progress.floatValue
            val tintAlpha = (if (customBg) (if (isDark) 0.30f else 0.36f) else 0.67f) * p
            val style = HazeStyle(
                // Custom wallpaper: never underlay the (dark) theme background, otherwise any source
                // area not covered by wallpaper/content turns into a solid black block in night mode.
                backgroundColor = if (customBg) Color.Transparent else bg,
                tint = HazeTint(bg.copy(alpha = tintAlpha))
            )
            val barDp = with(LocalDensity.current) { barHeightPx.intValue.toDp() }

            Box(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.fillMaxSize().hazeSource(state = hazeState)) {
                    if (!customBg) {
                        Box(modifier = Modifier.fillMaxSize().background(bg))
                    } else {
                        // Custom wallpaper: mirror ONLY inside the top blur strip when blur is active
                        // so the underlying root_layout wallpaper never shifts on ViewPager2 swipes.
                        AndroidView(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(barDp)
                                .align(Alignment.TopCenter),
                            factory = { ctx ->
                                MiuixWallpaperMirrorView(ctx).apply {
                                    mirrorEnabled = p > 0.01f
                                }
                            },
                            update = { mirror ->
                                mirror.mirrorEnabled = p > 0.01f
                            }
                        )
                    }
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { scrollView }
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(barDp)
                        .align(Alignment.TopCenter)
                        .hazeEffect(state = hazeState, style = style) {
                            blurEnabled = p > 0.01f
                            blurRadius = 25.dp
                            noiseFactor = 0f
                            alpha = p
                            progressive = HazeProgressive.verticalGradient(
                                startIntensity = 1f,
                                endIntensity = 0f
                            )
                        }
                )
            }
        }
    }
}
