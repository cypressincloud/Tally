package com.example.budgetapp.miuix

import android.os.Build
import android.view.RoundedCorner
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Fixed-duration critically damped spring curve matching Miuix's NavProgrammaticEasing
 * (response = 0.8, damping = 0.95) for HyperOS hierarchical slide-in/out transitions.
 */
internal object MiuixNavEasing : Easing {
    private val decay = 0.95 * (2.0 * PI / 0.8)
    private val frequency = (2.0 * PI / 0.8) * sqrt(1.0 - 0.95 * 0.95)

    private fun response(t: Double): Double =
        1.0 - exp(-decay * t) * (cos(frequency * t) + decay / frequency * sin(frequency * t))

    private val endValue = response(1.0)

    override fun transform(fraction: Float): Float {
        if (fraction <= 0f) return 0f
        if (fraction >= 1f) return 1f
        return (response(fraction.toDouble()) / endValue).toFloat().coerceIn(0f, 1f)
    }
}

private const val NAV_TRANSITION_DURATION_MS = 400
private const val NAV_PARALLAX_FACTOR = 0.22f
private const val NAV_DIM_MAX_ALPHA = 0.16f

@Immutable
internal data class MiuixNavEntry<T>(
    val id: Int,
    val route: T,
)

internal enum class MiuixNavDirection { IDLE, PUSH, POP }

@Stable
internal class MiuixNavStackState<T>(initialRoute: T) {
    private var nextId = 1
    val stack = mutableStateListOf(MiuixNavEntry(nextId++, initialRoute))

    var poppingEntry by mutableStateOf<MiuixNavEntry<T>?>(null)
        private set
    var direction by mutableStateOf(MiuixNavDirection.IDLE)
        private set
    var transitionId by mutableIntStateOf(0)
        private set

    val canPop: Boolean get() = stack.size > 1
    val currentRoute: T get() = stack.last().route

    fun push(route: T) {
        if (direction == MiuixNavDirection.POP) {
            poppingEntry = null
        }
        stack.add(MiuixNavEntry(nextId++, route))
        direction = MiuixNavDirection.PUSH
        transitionId++
    }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        poppingEntry = stack.removeAt(stack.lastIndex)
        direction = MiuixNavDirection.POP
        transitionId++
        return true
    }

    internal fun onTransitionFinished() {
        poppingEntry = null
        direction = MiuixNavDirection.IDLE
    }
}

@Composable
internal fun <T> rememberMiuixNavStackState(initialRoute: T): MiuixNavStackState<T> =
    remember { MiuixNavStackState(initialRoute) }

private fun Modifier.blockInputWhen(blocked: () -> Boolean): Modifier =
    pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (blocked()) {
                    event.changes.forEach { it.consume() }
                }
            }
        }
    }

/**
 * Single-window hierarchical navigation host with HyperOS-style parallax slide transitions.
 * Keeps lower pages mounted so scroll position and collapsible top bar state are preserved.
 */
@Composable
internal fun <T> MiuixNavStackHost(
    state: MiuixNavStackState<T>,
    modifier: Modifier = Modifier,
    onPoppedToRoot: () -> Unit = {},
    content: @Composable (route: T) -> Unit,
) {
    val progress = remember { Animatable(1f) }
    var activeTransitionId by remember { mutableIntStateOf(state.transitionId) }

    val readProgress: () -> Float = {
        if (activeTransitionId != state.transitionId) {
            when (state.direction) {
                MiuixNavDirection.PUSH -> 0f
                MiuixNavDirection.POP -> 1f
                MiuixNavDirection.IDLE -> 1f
            }
        } else {
            progress.value
        }
    }

    LaunchedEffect(state.transitionId) {
        val tid = state.transitionId
        when (state.direction) {
            MiuixNavDirection.PUSH -> {
                progress.snapTo(0f)
                activeTransitionId = tid
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = NAV_TRANSITION_DURATION_MS,
                        easing = MiuixNavEasing
                    )
                )
                state.onTransitionFinished()
            }
            MiuixNavDirection.POP -> {
                progress.snapTo(1f)
                activeTransitionId = tid
                progress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = NAV_TRANSITION_DURATION_MS,
                        easing = MiuixNavEasing
                    )
                )
                val returnedToRoot = state.stack.size == 1
                state.onTransitionFinished()
                if (returnedToRoot) onPoppedToRoot()
            }
            MiuixNavDirection.IDLE -> {
                progress.snapTo(1f)
                activeTransitionId = tid
            }
        }
    }

    BackHandler(enabled = state.canPop) {
        state.pop()
    }

    val view = LocalView.current
    val density = LocalDensity.current

    // 读取设备真实物理屏幕四角圆角（Android 12+ 精确硬件圆角，低版本优雅兜底），
    // 让设置页滑入/滑出转场期间的页面边缘完美贴合手机物理 R 角。
    val screenCornerRadiiPx = remember(view, density) {
        val defaultPx = with(density) { 38.dp.toPx() }
        val minPx = with(density) { 24.dp.toPx() }
        val maxPx = with(density) { 52.dp.toPx() }
        fun readCorner(position: Int, fallback: Float): Float {
            val hw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                view.rootWindowInsets?.getRoundedCorner(position)?.radius?.toFloat()?.takeIf { it > 0f }
            } else {
                null
            }
            return (hw ?: fallback).coerceIn(minPx, maxPx)
        }
        val tl = readCorner(RoundedCorner.POSITION_TOP_LEFT, defaultPx)
        val tr = readCorner(RoundedCorner.POSITION_TOP_RIGHT, tl)
        val br = readCorner(RoundedCorner.POSITION_BOTTOM_RIGHT, tl)
        val bl = readCorner(RoundedCorner.POSITION_BOTTOM_LEFT, tl)
        floatArrayOf(tl, tr, br, bl)
    }
    val screenCornerShape = remember(screenCornerRadiiPx) {
        RoundedCornerShape(
            topStart = screenCornerRadiiPx[0],
            topEnd = screenCornerRadiiPx[1],
            bottomEnd = screenCornerRadiiPx[2],
            bottomStart = screenCornerRadiiPx[3]
        )
    }
    val shadowVerticalInsetTopDp = remember(screenCornerRadiiPx, density) {
        with(density) { (screenCornerRadiiPx[0] * 0.55f).toDp() }
    }
    val shadowVerticalInsetBottomDp = remember(screenCornerRadiiPx, density) {
        with(density) { (screenCornerRadiiPx[3] * 0.55f).toDp() }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().clipToBounds()) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val dir = state.direction
        val stackSize = state.stack.size
        val popping = state.poppingEntry

        // Keep the popping entry in the same keyed loop as stack entries so Compose never
        // disposes and recreates the exiting page during POP (which would reset scroll state,
        // LiveData initial state, and wallpaper AndroidView and cause a visible flash).
        val isPopActive = dir == MiuixNavDirection.POP && popping != null
        val renderedEntries = if (isPopActive) {
            ArrayList<MiuixNavEntry<T>>(stackSize + 1).apply {
                addAll(state.stack)
                add(popping)
            }
        } else {
            state.stack
        }

        renderedEntries.forEachIndexed { index, entry ->
            key(entry.id) {
                val isPoppingTop = isPopActive && index == stackSize
                val isTop = !isPoppingTop && index == stackSize - 1
                val isUnderlay = when (dir) {
                    MiuixNavDirection.PUSH -> index == stackSize - 2
                    MiuixNavDirection.POP -> isTop && isPopActive
                    MiuixNavDirection.IDLE -> false
                }
                val isEnteringTop = dir == MiuixNavDirection.PUSH && isTop
                val isSlidingTop = isEnteringTop || isPoppingTop
                val isHiddenBelow = when (dir) {
                    MiuixNavDirection.PUSH -> index < stackSize - 2
                    MiuixNavDirection.POP -> !isPoppingTop && !isTop
                    MiuixNavDirection.IDLE -> !isTop
                }
                val isBlocked by androidx.compose.runtime.rememberUpdatedState(
                    isPoppingTop || !(dir == MiuixNavDirection.IDLE && isTop)
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val animValue = readProgress()
                            when {
                                isSlidingTop -> {
                                    translationX = widthPx * (1f - animValue)
                                    alpha = 1f
                                }
                                isUnderlay -> {
                                    translationX = -widthPx * NAV_PARALLAX_FACTOR * animValue
                                    alpha = 1f
                                }
                                isHiddenBelow -> {
                                    translationX = 0f
                                    alpha = 0f
                                }
                                else -> {
                                    translationX = 0f
                                    alpha = 1f
                                }
                            }
                        }
                        .blockInputWhen { isBlocked }
                ) {
                    // 仅在滑入/滑出转场期间开启与手机物理 R 角一致的硬件圆角裁剪，静止态自动关闭零开销；
                    // 景深阴影保留在外层，避免被内容层圆角裁切。
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                clip = isSlidingTop
                                if (isSlidingTop) {
                                    shape = screenCornerShape
                                }
                            }
                    ) {
                        content(entry.route)
                    }

                    // Subtle left-edge depth shadow on the incoming/popping page during transition.
                    if (isSlidingTop) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(top = shadowVerticalInsetTopDp, bottom = shadowVerticalInsetBottomDp)
                                .width(12.dp)
                                .graphicsLayer {
                                    val animValue = readProgress()
                                    translationX = -size.width
                                    alpha = if (isPoppingTop) {
                                        if (animValue > 0.001f) animValue else 0f
                                    } else {
                                        if (animValue < 0.999f) 1f - animValue * 0.5f else 0f
                                    }
                                }
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.08f)
                                        )
                                    )
                                )
                        )
                    }

                    // Dim scrim over the previous page as the new page slides over it.
                    if (isUnderlay) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val animValue = readProgress()
                                    alpha = if (animValue > 0.001f) NAV_DIM_MAX_ALPHA * animValue else 0f
                                }
                                .background(Color.Black)
                        )
                    }
                }
            }
        }
    }
}

internal sealed interface MiuixSettingsRoute {
    data object Root : MiuixSettingsRoute
    data object ThemeSettings : MiuixSettingsRoute
    data object DisplayInteraction : MiuixSettingsRoute
    data object DefaultPage : MiuixSettingsRoute
    data object HapticSettings : MiuixSettingsRoute
    data object HyperIslandSettings : MiuixSettingsRoute
    data object MultiLedgerSettings : MiuixSettingsRoute
    data object DemoModeSettings : MiuixSettingsRoute
    data object LocalOnlySettings : MiuixSettingsRoute
    data object CategorySettings : MiuixSettingsRoute
    data object TagManagement : MiuixSettingsRoute
    data object BudgetManagement : MiuixSettingsRoute
    data object AutoAsset : MiuixSettingsRoute
    data object AssetCategorySettings : MiuixSettingsRoute
    data object CurrencySettings : MiuixSettingsRoute
    data object RecurringTransaction : MiuixSettingsRoute
    data object AutoRenewal : MiuixSettingsRoute
    data object OvertimeSettings : MiuixSettingsRoute
    data object AiSetting : MiuixSettingsRoute
    data class AiModelManager(val modelType: String = "") : MiuixSettingsRoute
    data object AiCategoryRule : MiuixSettingsRoute
    data object AiGuide : MiuixSettingsRoute
    data object AutoTrackLog : MiuixSettingsRoute
    data object BackupRestore : MiuixSettingsRoute
    data object WebdavSettings : MiuixSettingsRoute
    data object PhotoBackup : MiuixSettingsRoute
    data object SecuritySettings : MiuixSettingsRoute
    data object About : MiuixSettingsRoute
    data object UserNotice : MiuixSettingsRoute
    data object PrivacyPolicy : MiuixSettingsRoute
    data object OpenSourceLicense : MiuixSettingsRoute
    data object Donate : MiuixSettingsRoute
    data object KeywordSetting : MiuixSettingsRoute
}

internal val LocalMiuixSettingsNavigator = compositionLocalOf<((MiuixSettingsRoute) -> Unit)?> { null }
