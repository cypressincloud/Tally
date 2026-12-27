package com.example.budgetapp.miuix

import android.graphics.RenderNode
import android.os.Build
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yukonga.miuix.kmp.basic.TabRowColors
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.utils.overScrollVertical
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.ColorUtils
import com.example.budgetapp.util.ThemeConfig
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.composed
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.basic.TextButtonColors
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import top.yukonga.miuix.kmp.basic.SmallTitle as MiuixBaseSmallTitle
import top.yukonga.miuix.kmp.basic.TextButton as MiuixBaseTextButton
import top.yukonga.miuix.kmp.basic.TextField as MiuixBaseTextField
import top.yukonga.miuix.kmp.extra.BottomSheetDefaults as MiuixBottomSheetDefaults
import top.yukonga.miuix.kmp.extra.DialogDefaults as MiuixDialogDefaults
import top.yukonga.miuix.kmp.extra.SuperBottomSheet as MiuixSuperBottomSheet
import top.yukonga.miuix.kmp.extra.SuperDialog as MiuixSuperDialog
import top.yukonga.miuix.kmp.extra.WindowBottomSheet as MiuixNativeWindowBottomSheet
import top.yukonga.miuix.kmp.extra.WindowDialog as MiuixNativeWindowDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronBackward
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val LocalMiuixTopBarBlurProgress = compositionLocalOf { 0f }
private val LocalMiuixTopBarIsDark = compositionLocalOf { false }

@Composable
internal fun currentTopBarBlurProgress(): Float = LocalMiuixTopBarBlurProgress.current

@Composable
internal fun currentTopBarIsDark(): Boolean = LocalMiuixTopBarIsDark.current

private class MiuixDialogHostState {
    private var nextId = 1
    val activeIds = mutableStateListOf<Int>()

    fun allocateId(): Int = nextId++

    fun setVisible(id: Int, visible: Boolean) {
        if (visible) {
            if (id !in activeIds) activeIds.add(id)
        } else {
            activeIds.remove(id)
        }
    }
}

private val LocalMiuixDialogHost = compositionLocalOf<MiuixDialogHostState?> { null }

internal class MiuixPageCoordsHolder {
    var coords: LayoutCoordinates? = null
}

private val LocalMiuixWallpaperPageCoords = compositionLocalOf<MiuixPageCoordsHolder?> { null }
internal val LocalMiuixGlassRefreshTick = compositionLocalOf<androidx.compose.runtime.State<Int>?> { null }

/**
 * Reusable real-time 120fps GPU frosted glass Modifier for any Compose component
 * (cards, circular top-bar buttons, text fields, buttons, segmented bars).
 * No-op when Miuix custom-wallpaper mode is inactive.
 */
fun Modifier.miuixLiveGlass(
    cornerRadius: Dp = 16.dp,
    isCircle: Boolean = false,
    tintBaseColor: Color? = null,
    tintAlpha: Int? = null,
    borderColor: Color? = null,
    blurRadiusDp: Float = MiuixWallpaperGlass.NAV_GLASS_BLUR_DP,
    enabled: Boolean = true
): Modifier = composed {
    val context = LocalContext.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    if (!enabled || !isCustomBg) return@composed this

    val hostView = LocalView.current
    val density = LocalDensity.current
    val palette = remember(context) { MiuixViewStyler.resolvePalette(context) }
    val fixedRadiusPx = with(density) { cornerRadius.toPx() }
    val resolvedBase = tintBaseColor?.toArgb() ?: palette.cardSurface
    val resolvedAlpha = (tintAlpha ?: MiuixWallpaperGlass.NAV_GLASS_TINT_ALPHA).coerceIn(0, 255)
    val resolvedTint = ColorUtils.setAlphaComponent(resolvedBase, resolvedAlpha)
    val (navBorderTop, navBorderBottom) = remember(palette) {
        MiuixWallpaperGlass.resolveNavGlassBorderColors(palette)
    }
    val resolvedBorderTop = borderColor?.toArgb() ?: navBorderTop
    val resolvedBorderBottom = borderColor?.toArgb() ?: navBorderBottom
    val renderNode = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RenderNode("miuix_live_glass_mod")
        } else null
    }
    val pageCoordsHolder = LocalMiuixWallpaperPageCoords.current
    val externalRefreshState = LocalMiuixGlassRefreshTick.current
    val myCoordsHolder = remember { MiuixPageCoordsHolder() }
    var positionTick by remember { mutableIntStateOf(0) }
    var lastPosX by remember { mutableFloatStateOf(Float.NaN) }
    var lastPosY by remember { mutableFloatStateOf(Float.NaN) }

    this
        .onGloballyPositioned { coords ->
            myCoordsHolder.coords = coords
            val pageCoords = pageCoordsHolder?.coords?.takeIf { it.isAttached }
            val pos = if (pageCoords != null &&
                pageCoords.findRootCoordinates() === coords.findRootCoordinates()
            ) {
                pageCoords.localPositionOf(coords, Offset.Zero)
            } else {
                coords.positionInWindow()
            }
            val dx = kotlin.math.abs(pos.x - lastPosX)
            val dy = kotlin.math.abs(pos.y - lastPosY)
            if (lastPosX.isNaN() || dx >= 0.5f || dy >= 0.5f) {
                lastPosX = pos.x
                lastPosY = pos.y
                positionTick++
            }
        }
        .drawBehind {
            // 读取 positionTick 仅订阅 Draw 阶段（零重组），确保 LazyColumn 上下滑动及新项入屏时立即重绘模糊采样区域
            @Suppress("UNUSED_VARIABLE")
            val tick = positionTick
            @Suppress("UNUSED_VARIABLE")
            val extTick = externalRefreshState?.value ?: 0
            val myCoords = myCoordsHolder.coords?.takeIf { it.isAttached } ?: return@drawBehind
            if (size.width <= 0.5f || size.height <= 0.5f) return@drawBehind
            val pageCoords = pageCoordsHolder?.coords?.takeIf { it.isAttached }
            val rPx = if (isCircle) size.minDimension * 0.5f else fixedRadiusPx

            if (pageCoords != null && pageCoords.findRootCoordinates() === myCoords.findRootCoordinates()) {
                val localPos = pageCoords.localPositionOf(myCoords, Offset.Zero)
                val hostW = pageCoords.size.width.toFloat()
                val hostH = pageCoords.size.height.toFloat()
                // 离屏卡片跳过 RenderNode 录制，降低横滑预加载页与滚出屏幕项的 GPU 模糊开销
                if (hostW > 0f && hostH > 0f &&
                    (localPos.x + size.width <= 0f || localPos.x >= hostW ||
                        localPos.y + size.height <= 0f || localPos.y >= hostH)
                ) {
                    return@drawBehind
                }
                MiuixWallpaperGlass.drawLiveGlassOnCanvas(
                    canvas = drawContext.canvas.nativeCanvas,
                    hostView = hostView,
                    renderNode = renderNode,
                    widthPx = size.width,
                    heightPx = size.height,
                    screenX = localPos.x,
                    screenY = localPos.y,
                    radiusPx = rPx,
                    tintColor = resolvedTint,
                    borderColor = resolvedBorderTop,
                    blurRadiusDp = MiuixWallpaperGlass.NAV_GLASS_BLUR_DP,
                    borderBottomColor = resolvedBorderBottom,
                    inWindowX = localPos.x,
                    inWindowY = localPos.y,
                    relativeToHost = true,
                    hostWidthPx = pageCoords.size.width,
                    hostHeightPx = pageCoords.size.height
                )
            } else {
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
                    radiusPx = rPx,
                    tintColor = resolvedTint,
                    borderColor = resolvedBorderTop,
                    blurRadiusDp = MiuixWallpaperGlass.NAV_GLASS_BLUR_DP,
                    borderBottomColor = resolvedBorderBottom,
                    inWindowX = winPos.x,
                    inWindowY = winPos.y,
                    relativeToHost = false
                )
            }
        }
}

/**
 * Drop-in package-level TextButton for all Miuix Compose pages:
 * Automatically renders real-time 120fps GPU Gaussian frosted glass in custom-wallpaper mode,
 * and delegates directly to standard Miuix TextButton in normal mode.
 */
@Composable
fun TextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: TextButtonColors = ButtonDefaults.textButtonColors(),
    cornerRadius: Dp = ButtonDefaults.CornerRadius,
    minWidth: Dp = ButtonDefaults.MinWidth,
    minHeight: Dp = ButtonDefaults.MinHeight,
    insideMargin: PaddingValues = ButtonDefaults.InsideMargin
) {
    val context = LocalContext.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    if (!isCustomBg) {
        MiuixBaseTextButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            colors = colors,
            cornerRadius = cornerRadius,
            minWidth = minWidth,
            minHeight = minHeight,
            insideMargin = insideMargin
        )
        return
    }
    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    val isPrimary = colors.color == MiuixTheme.colorScheme.primary
    val isErrorContainer = colors.color == MiuixTheme.colorScheme.errorContainer
    val baseColor = when {
        isPrimary -> MiuixTheme.colorScheme.primary
        isErrorContainer -> MiuixTheme.colorScheme.errorContainer
        else -> MiuixTheme.colorScheme.secondaryContainer
    }
    val alphaInt = when {
        isPrimary -> 204
        isErrorContainer -> if (isDark) 176 else 188
        else -> if (isDark) 128 else 152
    }
    val borderCol = if (isPrimary) {
        Color.White.copy(alpha = if (isDark) 0.28f else 0.65f)
    } else null
    MiuixBaseTextButton(
        text = text,
        onClick = onClick,
        modifier = modifier
            .miuixLiveGlass(
                cornerRadius = cornerRadius,
                tintBaseColor = baseColor,
                tintAlpha = alphaInt,
                borderColor = borderCol,
                blurRadiusDp = 22f
            )
            .clip(RoundedCornerShape(cornerRadius)),
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(
            color = Color.Transparent,
            disabledColor = Color.Transparent,
            textColor = colors.textColor,
            disabledTextColor = colors.disabledTextColor
        ),
        cornerRadius = cornerRadius,
        minWidth = minWidth,
        minHeight = minHeight,
        insideMargin = insideMargin
    )
}

/**
 * Drop-in package-level TextField for all Miuix Compose pages:
 * Automatically renders real-time 120fps GPU Gaussian frosted glass in custom-wallpaper mode,
 * and delegates directly to standard Miuix TextField in normal mode.
 */
@Composable
fun TextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    label: String = "",
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    cornerRadius: Dp = 16.dp
) {
    val context = LocalContext.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    val resolvedTextStyle = MiuixTheme.textStyles.main.copy(
        color = if (isDark) Color.White else MiuixTheme.colorScheme.onSurface
    )
    if (!isCustomBg) {
        MiuixBaseTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            readOnly = readOnly,
            label = label,
            textStyle = resolvedTextStyle,
            singleLine = singleLine,
            maxLines = maxLines,
            minLines = minLines,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            cornerRadius = cornerRadius
        )
        return
    }
    MiuixBaseTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.miuixLiveGlass(
            cornerRadius = cornerRadius,
            tintBaseColor = MiuixTheme.colorScheme.secondaryContainer,
            tintAlpha = if (isDark) 118 else 142,
            blurRadiusDp = 20f
        ),
        enabled = enabled,
        readOnly = readOnly,
        label = label,
        textStyle = resolvedTextStyle,
        backgroundColor = Color.Transparent,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        cornerRadius = cornerRadius
    )
}

/**
 * Miuix TextButton with real-time GPU frosted glass backing in custom-wallpaper mode.
 */
@Composable
fun MiuixGlassTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false
) {
    TextButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        colors = if (primary) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors()
    )
}

/**
 * Miuix TextField with real-time GPU frosted glass backing in custom-wallpaper mode.
 */
@Composable
fun MiuixGlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = label,
        singleLine = singleLine,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions
    )
}

/**
 * Reusable Miuix card for secondary/tertiary pages:
 * - In Miuix custom-wallpaper mode: draws real-time 120fps GPU Gaussian frosted glass
 *   aligned pixel-for-pixel with the live wallpaper behind the Activity.
 * - In standard Miuix mode: renders a native Miuix [Card].
 */
@Composable
fun MiuixSubPageCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    insideMargin: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val context = LocalContext.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    if (!isCustomBg) {
        Card(
            modifier = modifier,
            cornerRadius = cornerRadius,
            insideMargin = insideMargin,
            content = content
        )
        return
    }

    Column(
        modifier = modifier
            .miuixLiveGlass(cornerRadius = cornerRadius, blurRadiusDp = 24f)
            .clip(RoundedCornerShape(cornerRadius))
            .padding(insideMargin),
        content = content
    )
}

/**
 * HyperOS / Miuix top bar icon button (back arrow, '+' action, etc.):
 * - In custom-wallpaper mode: real-time 120fps GPU frosted glass circular pill.
 * - In standard mode: transparent at rest, morphs smoothly into a circular solid pill on scroll.
 */
@Composable
fun MiuixTopBarCircleButton(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    val progress = LocalMiuixTopBarBlurProgress.current
    val isDark = LocalMiuixTopBarIsDark.current || ThemeConfig.isMiuixEffectiveDark(context)
    val interactionSource = remember { MutableInteractionSource() }
    val icon: @Composable () -> Unit = {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(MiuixTopBarActionIconSize)
        )
    }
    val wrappedOnClick: () -> Unit = {
        com.example.budgetapp.util.HapticUtils.tick(hostView, com.example.budgetapp.util.HapticUtils.Scope.BUTTON_ACTION)
        onClick()
    }
    val button: @Composable () -> Unit = {
        Box(
            Modifier
                .size(MiuixTopBarActionSize)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = wrappedOnClick,
                    onLongClickLabel = onLongClickLabel,
                    onLongClick = if (onLongClick != null) {
                        {
                            com.example.budgetapp.util.HapticUtils.longPress(hostView)
                            onLongClick()
                        }
                    } else null
                ),
            contentAlignment = Alignment.Center
        ) { icon() }
    }

    if (isCustomBg) {
        Box(
            modifier = modifier
                .size(MiuixTopBarActionSize)
                .miuixLiveGlass(isCircle = true)
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            button()
        }
        return
    }

    val pillBgColor = MiuixTheme.colorScheme.surfaceContainer.copy(
        alpha = (if (isDark) 0.94f else 0.96f) * progress
    )
    val pillBorderColor = MiuixTheme.colorScheme.outline.copy(
        alpha = (if (isDark) 0.35f else 0.28f) * progress
    )

    Box(
        modifier = modifier
            .size(MiuixTopBarActionSize)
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
        button()
    }
}

/**
 * Unified Miuix Scaffold for all Compose Settings & secondary/tertiary sub-pages:
 * - Automatically adapts to Miuix custom-wallpaper mode (live wallpaper backdrop + translucent
 *   frosted glass cards + wallpaper-aware GPU top bar progressive blur).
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
    customBackdrop: (@Composable (Float) -> Unit)? = null,
    hideExpandedLargeTitle: Boolean = false,
    content: @Composable (PaddingValues, LazyListState) -> Unit
) {
    val context = LocalContext.current
    val resolvedTopBarStyle = topBarStyleOverride ?: ThemeConfig.getMiuixTopBarStyle(context)
    val useGradientBlur = resolvedTopBarStyle == ThemeConfig.MIUIX_TOPBAR_GRADIENT_BLUR
    val isCustomBg = remember(context, colorMode) { ThemeConfig.isMiuixCustomBgActive(context) }
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    // 使用无过冲临界阻尼（DampingRatioNoBouncy），防止标题收起/展开停稳时出现多余回弹
    val settleCollapse: suspend (Float) -> Unit = { target ->
        val start = scrollBehavior.state.heightOffset
        if (kotlin.math.abs(start - target) > 0.5f) {
            animate(
                initialValue = start,
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
                    stiffness = 420f
                )
            ) { value, _ ->
                scrollBehavior.state.heightOffset = value
            }
        }
    }

    val titleCollapseConnection = remember(scrollBehavior, listState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                val limit = scrollBehavior.state.heightOffsetLimit
                if (limit >= 0f || dy == 0f) return Offset.Zero
                val current = scrollBehavior.state.heightOffset
                // 上划（含自然惯性）：先顺滑收起大标题，剩余位移/惯性无缝交给列表继续滚动
                if (dy < 0f && current > limit) {
                    val newOffset = (current + dy).coerceIn(limit, 0f)
                    val consumedY = newOffset - current
                    scrollBehavior.state.heightOffset = newOffset
                    return Offset(0f, consumedY)
                }
                // 列表已在顶部时下划（含自然惯性）：直接顺滑展开大标题
                if (dy > 0f && current < 0f &&
                    listState.firstVisibleItemIndex == 0 &&
                    listState.firstVisibleItemScrollOffset == 0
                ) {
                    val newOffset = (current + dy).coerceIn(limit, 0f)
                    val consumedY = newOffset - current
                    scrollBehavior.state.heightOffset = newOffset
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                val dy = available.y
                val limit = scrollBehavior.state.heightOffsetLimit
                if (limit >= 0f || dy <= 0f) return Offset.Zero
                val current = scrollBehavior.state.heightOffset
                // 列表滑回顶部后的剩余下拉位移/惯性：一气呵成展开大标题
                if (current < 0f) {
                    val newOffset = (current + dy).coerceIn(limit, 0f)
                    val consumedY = newOffset - current
                    scrollBehavior.state.heightOffset = newOffset
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            // 不在 onPreFling 中阻塞列表的自然惯性滑动，让 LazyColumn 原生减速曲线全程驱动 onPreScroll/onPostScroll
            override suspend fun onPreFling(available: Velocity): Velocity = Velocity.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val limit = scrollBehavior.state.heightOffsetLimit
                if (limit >= 0f) return Velocity.Zero
                val current = scrollBehavior.state.heightOffset
                // 仅当自然惯性完全停稳且标题停在半折叠状态时，做一次无回弹的轻柔归位
                if (current < 0f && current > limit) {
                    val target = if (scrollBehavior.state.collapsedFraction >= 0.45f) limit else 0f
                    settleCollapse(target)
                }
                return Velocity.Zero
            }
        }
    }

    val scrollProgress by remember(scrollBehavior) {
        derivedStateOf {
            scrollBehavior.state.collapsedFraction.coerceIn(0f, 1f)
        }
    }

    // 同步程序化滚动（如 AI 记账助手 scrollToItem / animateScrollToItem）与大标题折叠状态，
    // 防止消息自动滚到底部后大标题仍停留在展开态而与正文重叠
    LaunchedEffect(
        listState.firstVisibleItemIndex,
        listState.firstVisibleItemScrollOffset,
        scrollBehavior.state.heightOffsetLimit
    ) {
        val limit = scrollBehavior.state.heightOffsetLimit
        if (limit >= 0f) return@LaunchedEffect
        val isScrolled = listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        if (isScrolled && scrollBehavior.state.heightOffset > limit + 0.5f) {
            val targetOffset = if (listState.firstVisibleItemIndex > 0) {
                limit
            } else {
                (-listState.firstVisibleItemScrollOffset.toFloat()).coerceIn(limit, 0f)
            }
            if (targetOffset < scrollBehavior.state.heightOffset) {
                scrollBehavior.state.heightOffset = targetOffset
            }
        }
    }

    BudgetMiuixTheme(miuixColorMode = colorMode) {
        val baseScheme = MiuixTheme.colorScheme
        val bgColor = baseScheme.background
        val isDark = isMiuixDarkTheme(colorMode ?: ThemeConfig.getMiuixColorMode(context))
        val effectiveScheme = if (isCustomBg) {
            baseScheme.copy(
                primary = baseScheme.primary.copy(alpha = 0.88f),
                surfaceContainer = baseScheme.surfaceContainer.copy(alpha = if (isDark) 0.68f else 0.74f),
                surfaceContainerHigh = baseScheme.surfaceContainerHigh.copy(alpha = if (isDark) 0.56f else 0.64f),
                secondaryContainer = baseScheme.secondaryContainer.copy(alpha = if (isDark) 0.52f else 0.60f),
                surfaceVariant = baseScheme.surfaceVariant.copy(alpha = if (isDark) 0.56f else 0.64f)
            )
        } else {
            baseScheme
        }

        MiuixTheme(colors = effectiveScheme) {
            val hazeState = remember { HazeState() }
            val dialogHost = remember { MiuixDialogHostState() }
            val pageCoordsHolder = remember { MiuixPageCoordsHolder() }
            val hazeStyle = remember(bgColor, isCustomBg, isDark, scrollProgress, customBackdrop != null) {
                val tintAlpha = if (isCustomBg || customBackdrop != null) {
                    (if (isDark) 0.30f else 0.36f) * scrollProgress
                } else {
                    0.67f * scrollProgress
                }
                HazeStyle(
                    backgroundColor = bgColor,
                    tint = HazeTint(bgColor.copy(alpha = tintAlpha))
                )
            }

            val scaffoldHostView = LocalView.current
            DisposableEffect(scaffoldHostView) {
                CardSourceBounds.markHazeHost(scaffoldHostView)
                onDispose { }
            }

            CompositionLocalProvider(LocalMiuixWallpaperPageCoords provides pageCoordsHolder) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { pageCoordsHolder.coords = it }
            ) {
                // Full-screen background + scrollable content wrapped as Haze source
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(state = hazeState)
                ) {
                    if (customBackdrop != null) {
                        customBackdrop(scrollProgress)
                    } else if (isCustomBg) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                FrameLayout(ctx).apply {
                                    tag = "miuix_wallpaper_host"
                                    background = MiuixWallpaperGlass.loadActiveWallpaperDrawable(ctx)
                                }
                            },
                            update = { host ->
                                if (host.background == null) {
                                    host.background = MiuixWallpaperGlass.loadActiveWallpaperDrawable(host.context)
                                }
                            }
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(bgColor)
                        )
                    }

                    Scaffold(
                        containerColor = Color.Transparent,
                        topBar = {
                            // Invisible spacer TopAppBar to reserve exact Miuix TopAppBar height for innerPadding
                            TopAppBar(
                                title = "",
                                color = Color.Transparent,
                                scrollBehavior = scrollBehavior
                            )
                        },
                        floatingActionButton = floatingActionButton
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(titleCollapseConnection)
                        ) {
                            CompositionLocalProvider(LocalMiuixDialogHost provides dialogHost) {
                                content(innerPadding, listState)
                            }
                        }
                    }
                }

                // Official Miuix TopAppBar with Haze progressive vertical gradient blur
                CompositionLocalProvider(
                    LocalMiuixTopBarBlurProgress provides scrollProgress,
                    LocalMiuixTopBarIsDark provides isDark
                ) {
                    val hasActiveDialog = dialogHost.activeIds.isNotEmpty()
                    val topBarDialogAlpha by animateFloatAsState(
                        targetValue = if (hasActiveDialog) 0.42f else 1f,
                        animationSpec = tween(durationMillis = 250),
                        label = "miuixTopBarDialogAlpha"
                    )
                    val topBarModifier = (if (useGradientBlur) {
                        Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .hazeEffect(state = hazeState, style = hazeStyle) {
                                blurEnabled = scrollProgress > 0.01f
                                blurRadius = 25.dp
                                noiseFactor = 0f
                                alpha = scrollProgress
                                progressive = HazeProgressive.verticalGradient(
                                    startIntensity = 1f,
                                    endIntensity = 0f
                                )
                            }
                    } else if (isCustomBg) {
                        Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .hazeEffect(
                                state = hazeState,
                                style = HazeStyle(
                                    backgroundColor = bgColor,
                                    tint = HazeTint(bgColor.copy(alpha = if (isDark) 0.48f else 0.56f))
                                )
                            ) {
                                blurRadius = 24.dp
                                noiseFactor = 0f
                            }
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .background(bgColor)
                    }).alpha(topBarDialogAlpha)

                    val bareTitleColor = if (isCustomBg) {
                        miuixBareWallpaperTextColor(isSecondary = false)
                    } else {
                        MiuixTheme.colorScheme.onSurface
                    }
                    val bareTitleShadow = if (isCustomBg) miuixBareWallpaperShadow() else null
                    val baseColors = MiuixTheme.colorScheme
                    val baseTextStyles = MiuixTheme.textStyles
                    val topBarTextStyles = remember(baseTextStyles, bareTitleShadow) {
                        if (bareTitleShadow != null) {
                            baseTextStyles.copy(main = baseTextStyles.main.copy(shadow = bareTitleShadow))
                        } else {
                            baseTextStyles
                        }
                    }
                    MiuixTheme(colors = baseColors, textStyles = topBarTextStyles) {
                        TopAppBar(
                            title = title,
                            titleColor = bareTitleColor,
                            largeTitleColor = if (hideExpandedLargeTitle) Color.Transparent else bareTitleColor,
                            color = Color.Transparent,
                            scrollBehavior = scrollBehavior,
                            modifier = topBarModifier,
                            navigationIcon = {
                                MiuixTheme(colors = baseColors, textStyles = baseTextStyles) {
                                    MiuixTopBarCircleButton(
                                        imageVector = MiuixIcons.Regular.ChevronBackward,
                                        contentDescription = "返回",
                                        onClick = onBack,
                                        modifier = Modifier
                                            .graphicsLayer { translationY = MiuixModuleTopBarContentOffset.toPx() }
                                            .padding(start = MiuixTopBarActionEdgePadding)
                                    )
                                }
                            },
                            actions = {
                                MiuixTheme(colors = baseColors, textStyles = baseTextStyles) {
                                    androidx.compose.foundation.layout.Row(
                                        modifier = Modifier.graphicsLayer {
                                            translationY = MiuixModuleTopBarContentOffset.toPx()
                                        },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        actions()
                                    }
                                }
                            }
                        )
                    }
                }
            }
            }
        }
    }
}

/**
 * 与明细模块 `MiuixViewStyler.applyBareWallpaperText` 完全一致的裸露壁纸文字颜色：
 * - 浅色模式：主文字 `#F8FFFFFF`，次文字 `#E0FFFFFF`
 * - 深色模式：主文字 `#EB111111`，次文字 `#C2222222`
 */
@Composable
fun miuixBareWallpaperTextColor(isSecondary: Boolean = false): Color {
    val context = LocalContext.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    if (!isCustomBg) {
        return if (isSecondary) {
            MiuixTheme.colorScheme.onSurfaceVariantSummary
        } else {
            MiuixTheme.colorScheme.onSurface
        }
    }
    val useLightBare = MiuixWallpaperGlass.shouldUseLightBareText(context)
    return if (useLightBare) {
        if (isSecondary) Color(0xE0FFFFFF) else Color(0xF8FFFFFF)
    } else {
        if (isSecondary) Color(0xC2222222) else Color(0xEB111111)
    }
}

/**
 * 与明细模块 `MiuixViewStyler.applyBareWallpaperText` 完全一致的裸露浅色文字阴影：
 * `radius = 3dp`, `dy = 1dp`, `color = #66000000`；非自定义背景或深色文字时返回 `null`。
 */
@Composable
fun miuixBareWallpaperShadow(): Shadow? {
    val context = LocalContext.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    if (!isCustomBg || !MiuixWallpaperGlass.shouldUseLightBareText(context)) return null
    val density = LocalDensity.current
    return remember(density) {
        Shadow(
            color = Color(0x66000000),
            offset = Offset(0f, with(density) { 1.dp.toPx() }),
            blurRadius = with(density) { 3.dp.toPx() }
        )
    }
}

/**
 * Package-level drop-in replacement for Miuix `SmallTitle` that adapts bare-on-wallpaper
 * section titles to the user's custom-wallpaper bare-text color setting (Auto / Dark / Light),
 * adding the exact same shadow as DetailsFragment when light text is active.
 */
@Composable
fun SmallTitle(
    text: String,
    modifier: Modifier = Modifier,
    textColor: Color = Color.Unspecified,
    insideMargin: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
) {
    val context = LocalContext.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    if (!isCustomBg || textColor != Color.Unspecified) {
        MiuixBaseSmallTitle(
            text = text,
            modifier = modifier,
            textColor = if (textColor != Color.Unspecified) textColor else MiuixTheme.colorScheme.onBackgroundVariant,
            insideMargin = insideMargin
        )
        return
    }
    val resolvedColor = miuixBareWallpaperTextColor(isSecondary = true)
    val shadow = miuixBareWallpaperShadow()
    Text(
        text = text,
        style = TextStyle(
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = resolvedColor,
            shadow = shadow
        ),
        modifier = modifier.padding(insideMargin)
    )
}

/**
 * Package-level drop-in replacement for Miuix `TabRow` that automatically renders
 * our sliding-pill + live-glass `MiuixSlidingTabRow` across all Miuix screens.
 */
@Composable
fun TabRow(
    tabs: List<String>,
    selectedTabIndex: Int,
    modifier: Modifier = Modifier,
    colors: TabRowColors = TabRowDefaults.tabRowColors(),
    onTabSelected: (Int) -> Unit
) {
    MiuixSlidingTabRow(
        tabs = tabs,
        selectedTabIndex = selectedTabIndex,
        onTabSelected = onTabSelected,
        modifier = modifier
    )
}

/**
 * Package-level drop-in replacement for Miuix `WindowDialog`:
 * - Custom wallpaper mode: renders real-time GPU Gaussian frosted glass (`miuixLiveGlass`)
 *   using the live wallpaper host, plus proper dark/light theme via `BudgetMiuixTheme`.
 * - Default Miuix mode: renders Miuix light-gray (`#F4F4F4`) or dark `surfaceContainer` card.
 */
@Composable
fun WindowDialog(
    show: MutableState<Boolean>,
    title: String? = null,
    summary: String? = null,
    onDismissRequest: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    WindowDialog(
        show = show.value,
        title = title,
        summary = summary,
        onDismissRequest = {
            if (onDismissRequest != null) {
                onDismissRequest()
            } else {
                show.value = false
            }
        },
        content = content
    )
}

@Composable
fun WindowDialog(
    show: Boolean,
    title: String? = null,
    summary: String? = null,
    onDismissRequest: (() -> Unit)? = null,
    onDismissFinished: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    val isDark = remember(context) { ThemeConfig.isMiuixEffectiveDark(context) }
    val dialogHost = LocalMiuixDialogHost.current

    // Miuix 内部将外部 modifier 放在 graphicsLayer 动画层外侧（modifier.graphicsLayer { ... }）；
    // 因此自定义背景模式下必须将 miuixLiveGlass 放到 content 内侧，才能与原生进退场/缩放/返回动画完全同步，
    // 彻底消除点击空白处关闭时毛玻璃背景僵在原地随后生硬闪没的问题。
    val resolvedBgColor = if (isCustomBg) Color.Transparent else MiuixDialogDefaults.backgroundColor()
    val resolvedInsideMargin = if (isCustomBg) DpSize(0.dp, 0.dp) else MiuixDialogDefaults.insideMargin
    val hostTitle = if (isCustomBg) null else title
    val hostSummary = if (isCustomBg) null else summary
    val dialogTitleColor = MiuixDialogDefaults.titleColor()
    val dialogSummaryColor = MiuixDialogDefaults.summaryColor()
    val wrappedContent: @Composable () -> Unit = if (isCustomBg) {
        {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .miuixLiveGlass(
                        cornerRadius = 32.dp,
                        tintAlpha = if (isDark) 156 else 188,
                        blurRadiusDp = 28f
                    )
                    .padding(
                        horizontal = MiuixDialogDefaults.insideMargin.width,
                        vertical = MiuixDialogDefaults.insideMargin.height
                    )
            ) {
                title?.let {
                    Text(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        text = it,
                        fontSize = MiuixTheme.textStyles.title4.fontSize,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        color = dialogTitleColor
                    )
                }
                summary?.let {
                    Text(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        text = it,
                        fontSize = MiuixTheme.textStyles.body1.fontSize,
                        textAlign = TextAlign.Center,
                        color = dialogSummaryColor
                    )
                }
                content()
            }
        }
    } else {
        content
    }

    if (dialogHost != null) {
        val entryId = remember { dialogHost.allocateId() }
        DisposableEffect(dialogHost, entryId, show) {
            dialogHost.setVisible(entryId, show)
            onDispose {
                dialogHost.setVisible(entryId, false)
            }
        }
        // 在 MiuixAdaptiveScaffold 内使用原生 Miuix SuperDialog（挂载于 Scaffold 的 MiuixPopupHost）：
        // 1. 原生 HyperOS 底部大圆角悬浮（宽屏居中）+ 弹簧进退场动画 + 输入法自动避让
        // 2. 弹窗内的 SuperDropdown 按 PopupHost 栈序叠在弹窗上方，绝不被遮挡
        MiuixSuperDialog(
            show = show,
            title = hostTitle,
            summary = hostSummary,
            backgroundColor = resolvedBgColor,
            insideMargin = resolvedInsideMargin,
            onDismissRequest = onDismissRequest,
            onDismissFinished = onDismissFinished,
            content = wrappedContent
        )
        return
    }

    MiuixNativeWindowDialog(
        show = show,
        title = hostTitle,
        summary = hostSummary,
        backgroundColor = resolvedBgColor,
        insideMargin = resolvedInsideMargin,
        onDismissRequest = onDismissRequest,
        onDismissFinished = onDismissFinished,
        content = wrappedContent
    )
}

/**
 * Package-level drop-in replacement for Miuix `WindowBottomSheet`:
 * - Custom wallpaper mode: real-time GPU Gaussian frosted glass (`miuixLiveGlass`) matching HyperOS.
 * - Default Miuix mode: native Miuix `SuperBottomSheet` (inside `MiuixAdaptiveScaffold`) or `WindowBottomSheet`.
 */
@Composable
fun WindowBottomSheet(
    show: Boolean,
    title: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    endAction: (@Composable () -> Unit)? = null,
    allowDismiss: Boolean = true,
    onDismissRequest: (() -> Unit)? = null,
    onDismissFinished: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    val isDark = remember(context) { ThemeConfig.isMiuixEffectiveDark(context) }
    val dialogHost = LocalMiuixDialogHost.current
    val density = LocalDensity.current

    // 同 WindowDialog：将 miuixLiveGlass 移入 Miuix BottomSheetColumn 的 graphicsLayer 内侧，
    // 通过向上贴齐原生空 DragHandleArea (24dp) + 空 TitleAndActionsRow (18dp) = 42dp，
    // 让毛玻璃背景与抽屉内容在进场、点击空白关闭、下拉手势与返回手势中 100% 同步滑动。
    val resolvedBgColor = if (isCustomBg) Color.Transparent else MiuixBottomSheetDefaults.backgroundColor()
    val resolvedInsideMargin = if (isCustomBg) DpSize(0.dp, 0.dp) else MiuixBottomSheetDefaults.insideMargin
    val resolvedDragHandleColor = if (isCustomBg) Color.Transparent else MiuixBottomSheetDefaults.dragHandleColor()
    val hostTitle = if (isCustomBg) null else title
    val hostStartAction = if (isCustomBg) null else startAction
    val hostEndAction = if (isCustomBg) null else endAction
    val sheetHandleColor = MiuixBottomSheetDefaults.dragHandleColor()
    val headerOverlapPx = with(density) { 42.dp.roundToPx() }
    val wrappedContent: @Composable () -> Unit = if (isCustomBg) {
        {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val reportedHeight = (placeable.height - headerOverlapPx).coerceAtLeast(0)
                        layout(placeable.width, reportedHeight) {
                            placeable.place(0, -headerOverlapPx)
                        }
                    }
                    .miuixLiveGlass(
                        cornerRadius = 28.dp,
                        tintAlpha = if (isDark) 156 else 188,
                        blurRadiusDp = 28f
                    )
                    .padding(horizontal = MiuixBottomSheetDefaults.insideMargin.width)
                    .padding(bottom = MiuixBottomSheetDefaults.insideMargin.height)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(45.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(sheetHandleColor)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 12.dp)
                ) {
                    Box(modifier = Modifier.align(Alignment.CenterStart)) {
                        startAction?.invoke()
                    }
                    title?.let {
                        Text(
                            text = it,
                            modifier = Modifier.align(Alignment.Center),
                            fontSize = MiuixTheme.textStyles.title4.fontSize,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                    }
                    Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                        endAction?.invoke()
                    }
                }
                content()
            }
        }
    } else {
        content
    }

    if (dialogHost != null) {
        val entryId = remember { dialogHost.allocateId() }
        DisposableEffect(dialogHost, entryId, show) {
            dialogHost.setVisible(entryId, show)
            onDispose {
                dialogHost.setVisible(entryId, false)
            }
        }
        MiuixSuperBottomSheet(
            show = show,
            title = hostTitle,
            startAction = hostStartAction,
            endAction = hostEndAction,
            backgroundColor = resolvedBgColor,
            insideMargin = resolvedInsideMargin,
            dragHandleColor = resolvedDragHandleColor,
            allowDismiss = allowDismiss,
            onDismissRequest = onDismissRequest,
            onDismissFinished = onDismissFinished,
            content = wrappedContent
        )
        return
    }

    MiuixNativeWindowBottomSheet(
        show = show,
        title = hostTitle,
        startAction = hostStartAction,
        endAction = hostEndAction,
        backgroundColor = resolvedBgColor,
        insideMargin = resolvedInsideMargin,
        dragHandleColor = resolvedDragHandleColor,
        allowDismiss = allowDismiss,
        onDismissRequest = onDismissRequest,
        onDismissFinished = onDismissFinished,
        content = wrappedContent
    )
}

/**
 * 弹窗/抽屉内部子控件（选项行、胶囊、信息条、卡片）统一毛玻璃修饰符：
 * - 自定义壁纸模式：实时 GPU 高斯模糊 (`miuixLiveGlass`) + 半透明着色，让悬浮窗内每一个控件都呈现毛玻璃层次。
 * - 普通 Miuix 模式：直接渲染 `fallbackBg` 实色背景。
 */
fun Modifier.miuixDialogItemGlass(
    cornerRadius: Dp = 12.dp,
    fallbackBg: Color = Color.Unspecified,
    tintBaseColor: Color? = null,
    tintAlpha: Int? = null,
    highlighted: Boolean = false
): Modifier = composed {
    val context = LocalContext.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    val isDark = remember(context) { ThemeConfig.isMiuixEffectiveDark(context) }
    val shape = RoundedCornerShape(cornerRadius)

    if (!isCustomBg) {
        val resolvedBg = if (fallbackBg != Color.Unspecified) {
            fallbackBg
        } else if (highlighted) {
            MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
        } else {
            MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f)
        }
        return@composed this
            .clip(shape)
            .background(resolvedBg)
    }

    val resolvedBase = tintBaseColor ?: if (highlighted) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.secondaryContainer
    }
    val resolvedAlpha = tintAlpha ?: if (highlighted) {
        if (isDark) 156 else 168
    } else {
        if (isDark) 108 else 132
    }
    val borderCol = if (highlighted) {
        MiuixTheme.colorScheme.primary.copy(alpha = if (isDark) 0.55f else 0.45f)
    } else null

    this
        .miuixLiveGlass(
            cornerRadius = cornerRadius,
            tintBaseColor = resolvedBase,
            tintAlpha = resolvedAlpha,
            borderColor = borderCol,
            blurRadiusDp = 20f
        )
        .clip(shape)
}

/**
 * 全项目统一的底部悬浮主操作按钮：
 * - 自定义壁纸模式：实时 GPU 毛玻璃胶囊 + 主色轻染色 + 柔和玻璃高光边框；
 * - 默认主题模式：底部柔和渐隐底托遮罩 + 轻透主色悬浮胶囊，避免滚动卡片在按钮边缘生硬截断。
 */
@Composable
fun MiuixFloatingBottomPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val context = LocalContext.current
    val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    val shape = RoundedCornerShape(18.dp)
    val bgBase = MiuixTheme.colorScheme.background
    val primary = MiuixTheme.colorScheme.primary

    val scrimModifier = if (isCustomBg) {
        Modifier
    } else {
        Modifier.background(
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.35f to bgBase.copy(alpha = 0.82f),
                    1.0f to bgBase.copy(alpha = 0.96f)
                )
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(scrimModifier)
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)
    ) {
        if (isCustomBg) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .miuixLiveGlass(
                        cornerRadius = 18.dp,
                        blurRadiusDp = 26f
                    )
                    .clip(shape)
                    .background(primary.copy(alpha = if (enabled) 0.36f else 0.18f))
                    .border(
                        width = 0.6.dp,
                        color = Color.White.copy(alpha = if (isDark) 0.22f else 0.55f),
                        shape = shape
                    )
                    .clickable(enabled = enabled, onClick = onClick)
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = if (enabled) 1f else 0.65f)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(primary.copy(alpha = if (enabled) 0.92f else 0.45f))
                    .border(
                        width = 0.6.dp,
                        color = Color.White.copy(alpha = if (isDark) 0.16f else 0.28f),
                        shape = shape
                    )
                    .clickable(enabled = enabled, onClick = onClick)
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onPrimary.copy(alpha = if (enabled) 1f else 0.72f)
                )
            }
        }
    }
}
