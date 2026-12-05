package com.example.budgetapp.miuix

import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronBackward
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val LocalMiuixTopBarBlurProgress = compositionLocalOf { 0f }
private val LocalMiuixTopBarIsDark = compositionLocalOf { false }

/**
 * HyperOS / Miuix top bar icon button (back arrow, '+' action, etc.):
 * - Transparent at rest when the top bar is unblurred.
 * - Morphs smoothly into a circular solid pill with subtle border & shadow as the top bar blurs on scroll.
 */
@Composable
fun MiuixTopBarCircleButton(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = LocalMiuixTopBarBlurProgress.current
    val isDark = LocalMiuixTopBarIsDark.current
    val pillBgColor = MiuixTheme.colorScheme.surfaceContainer.copy(
        alpha = (if (isDark) 0.94f else 0.96f) * progress
    )
    val pillBorderColor = MiuixTheme.colorScheme.outline.copy(
        alpha = (if (isDark) 0.35f else 0.28f) * progress
    )

    Box(
        modifier = modifier
            .size(38.dp)
            .shadow(
                elevation = (4f * progress).dp,
                shape = CircleShape,
                ambientColor = Color.Black.copy(alpha = 0.14f * progress),
                spotColor = Color.Black.copy(alpha = 0.16f * progress)
            )
            .clip(CircleShape)
            .background(pillBgColor)
            .border(0.6.dp, pillBorderColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(38.dp)
        ) {
            Icon(
                imageVector = imageVector,
                contentDescription = contentDescription,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Unified Miuix Scaffold for all Compose Settings & sub-pages:
 * - Uses the exact same real GPU Gaussian + AGSL feather progressive blur ([MiuixTopBarBlurView])
 *   as Details/Stats, starting at y = 0 for full status-bar immersion.
 * - Dynamically measures SmallTopAppBar height so content never overlaps the header.
 * - Morphs the back button into a HyperOS circular solid pill when the title bar blurs on scroll.
 */
@Composable
fun MiuixAdaptiveScaffold(
    title: String,
    onBack: () -> Unit,
    colorMode: Int? = null,
    topBarStyleOverride: Int? = null,
    listState: LazyListState = rememberLazyListState(),
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues, LazyListState) -> Unit
) {
    val context = LocalContext.current
    val resolvedTopBarStyle = topBarStyleOverride ?: ThemeConfig.getMiuixTopBarStyle(context)
    val useGradientBlur = resolvedTopBarStyle == ThemeConfig.MIUIX_TOPBAR_GRADIENT_BLUR
    val density = LocalDensity.current
    val fadeRangePx = with(density) { 28.dp.toPx() }
    val statusBarTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val measuredTopBarHeightState = remember {
        mutableIntStateOf(with(density) { (statusBarTopDp + 56.dp).roundToPx() })
    }
    val measuredTopBarHeightPx = measuredTopBarHeightState.intValue
    val blurHeightPx = measuredTopBarHeightPx + with(density) { 24.dp.roundToPx() }

    val scrollProgress by remember(listState, fadeRangePx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / fadeRangePx).coerceIn(0f, 1f)
            }
        }
    }

    BudgetMiuixTheme(miuixColorMode = colorMode) {
        val bgColor = MiuixTheme.colorScheme.background
        val bgArgb = bgColor.toArgb()
        val isDark = isMiuixDarkTheme(colorMode ?: ThemeConfig.getMiuixColorMode(context))

        if (!useGradientBlur) {
            Scaffold(
                topBar = {
                    CompositionLocalProvider(
                        LocalMiuixTopBarBlurProgress provides 0f,
                        LocalMiuixTopBarIsDark provides isDark
                    ) {
                        SmallTopAppBar(
                            title = title,
                            navigationIcon = {
                                MiuixTopBarCircleButton(
                                    imageVector = MiuixIcons.Regular.ChevronBackward,
                                    contentDescription = "返回",
                                    onClick = onBack,
                                    modifier = Modifier.padding(start = 14.dp)
                                )
                            },
                            actions = actions
                        )
                    }
                },
                floatingActionButton = floatingActionButton
            ) { innerPadding ->
                content(innerPadding, listState)
            }
        } else {
            Scaffold(
                floatingActionButton = floatingActionButton
            ) { innerPadding ->
                val blurViewHolder = remember { arrayOfNulls<MiuixTopBarBlurView>(1) }

                LaunchedEffect(scrollProgress) {
                    blurViewHolder[0]?.invalidate()
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    // Sibling AndroidView host: child 0 = scrollable Compose content, child 1 = real MiuixTopBarBlurView at y=0
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                val contentCv = ComposeView(ctx).apply {
                                    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                                    layoutParams = FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    setContent {
                                        val innerDensity = LocalDensity.current
                                        val dynamicTopDp = with(innerDensity) { measuredTopBarHeightState.intValue.toDp() }
                                        BudgetMiuixTheme(miuixColorMode = colorMode) {
                                            content(
                                                PaddingValues(
                                                    top = dynamicTopDp,
                                                    bottom = innerPadding.calculateBottomPadding()
                                                ),
                                                listState
                                            )
                                        }
                                    }
                                }
                                addView(contentCv)

                                val blurView = MiuixTopBarBlurView(ctx).apply {
                                    layoutParams = FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        blurHeightPx,
                                        Gravity.TOP
                                    )
                                    bind(
                                        source = contentCv,
                                        surfaceColor = bgArgb,
                                        blurRadiusDp = 22f,
                                        scrollProgressProvider = { scrollProgress }
                                    )
                                }
                                blurViewHolder[0] = blurView
                                addView(blurView)
                            }
                        },
                        update = { host ->
                            val contentCv = host.getChildAt(0) as? ComposeView
                            val blurView = host.getChildAt(1) as? MiuixTopBarBlurView
                            if (blurView != null && contentCv != null) {
                                val lp = blurView.layoutParams as? FrameLayout.LayoutParams
                                if (lp != null && lp.height != blurHeightPx) {
                                    lp.height = blurHeightPx
                                    blurView.layoutParams = lp
                                }
                                blurView.bind(
                                    source = contentCv,
                                    surfaceColor = bgArgb,
                                    blurRadiusDp = 22f,
                                    scrollProgressProvider = { scrollProgress }
                                )
                            }
                        }
                    )

                    // Transparent SmallTopAppBar with HyperOS circular solid pill buttons when blurred
                    CompositionLocalProvider(
                        LocalMiuixTopBarBlurProgress provides scrollProgress,
                        LocalMiuixTopBarIsDark provides isDark
                    ) {
                        SmallTopAppBar(
                            title = title,
                            color = Color.Transparent,
                            navigationIcon = {
                                MiuixTopBarCircleButton(
                                    imageVector = MiuixIcons.Regular.ChevronBackward,
                                    contentDescription = "返回",
                                    onClick = onBack,
                                    modifier = Modifier.padding(start = 14.dp)
                                )
                            },
                            actions = actions,
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .onSizeChanged { size ->
                                    if (size.height > 0 && size.height != measuredTopBarHeightState.intValue) {
                                        measuredTopBarHeightState.intValue = size.height
                                    }
                                }
                        )
                    }
                }
            }
        }
    }
}
