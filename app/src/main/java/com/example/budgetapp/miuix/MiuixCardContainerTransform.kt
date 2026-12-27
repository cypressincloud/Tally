package com.example.budgetapp.miuix

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.view.RoundedCorner
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.budgetapp.util.ThemeConfig
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 内存级卡片快照暂存池：用于容器转场期间承载被点击卡片的“原来数据”上滑淡出 / 下滑淡入效果，
 * 避免通过 Intent 传递 Bitmap 触发 Binder 限制；最多保留 2 份，退出转场自动清理。
 */
private object CardSnapshotStore {
    private val idGen = AtomicLong(1L)
    private val cache = LinkedHashMap<String, Bitmap>(4, 0.75f, true)

    @Synchronized
    fun put(bitmap: Bitmap): String {
        val key = "card_snap_${idGen.getAndIncrement()}"
        cache[key] = bitmap
        while (cache.size > 2) {
            val oldestKey = cache.keys.firstOrNull() ?: break
            cache.remove(oldestKey)
        }
        return key
    }

    @Synchronized
    fun get(key: String?): Bitmap? {
        if (key.isNullOrEmpty()) return null
        return cache[key]?.takeIf { !it.isRecycled }
    }

    @Synchronized
    fun remove(key: String?) {
        if (!key.isNullOrEmpty()) {
            cache.remove(key)
        }
    }
}

/**
 * 被点击卡片在窗口坐标系中的矩形区域、圆角与可选内容快照，用于驱动 HyperOS 风格的共享容器一镜到底展开/收回动画。
 */
data class CardSourceBounds(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val cornerRadiusDp: Float = 16f,
    val snapshotKey: String? = null,
    val pinSnapshotInPlace: Boolean = false,
    val startSurfaceColorArgb: Int? = null
) {
    fun writeToIntent(intent: Intent) {
        intent.putExtra(EXTRA_HAS_BOUNDS, true)
        intent.putExtra(EXTRA_LEFT, left)
        intent.putExtra(EXTRA_TOP, top)
        intent.putExtra(EXTRA_WIDTH, width)
        intent.putExtra(EXTRA_HEIGHT, height)
        intent.putExtra(EXTRA_RADIUS_DP, cornerRadiusDp)
        intent.putExtra(EXTRA_PIN_SNAPSHOT_IN_PLACE, pinSnapshotInPlace)
        if (startSurfaceColorArgb != null) {
            intent.putExtra(EXTRA_HAS_START_SURFACE_COLOR, true)
            intent.putExtra(EXTRA_START_SURFACE_COLOR_ARGB, startSurfaceColorArgb)
        }
        if (!snapshotKey.isNullOrEmpty()) {
            intent.putExtra(EXTRA_SNAPSHOT_KEY, snapshotKey)
        }
    }

    companion object {
        private const val TAG_HAZE_HOST = 0x48415A45

        /**
         * 标记包含 Haze（hazeSource / hazeEffect）的宿主 ComposeView：
         * 禁止对其执行软件 Canvas 的 hostView.draw(canvas) 离屏截图，避免污染 Haze 内部硬件 RenderEffect 导致标题栏掉模糊。
         */
        @JvmStatic
        fun markHazeHost(hostView: View?) {
            hostView?.setTag(TAG_HAZE_HOST, java.lang.Boolean.TRUE)
        }

        private fun isHazeHost(view: View?): Boolean {
            var cur: Any? = view
            while (cur is View) {
                if (cur.getTag(TAG_HAZE_HOST) == java.lang.Boolean.TRUE) return true
                cur = cur.parent
            }
            return false
        }

        private const val EXTRA_HAS_BOUNDS = "miuix_card_transform_has_bounds"
        private const val EXTRA_LEFT = "miuix_card_transform_left"
        private const val EXTRA_TOP = "miuix_card_transform_top"
        private const val EXTRA_WIDTH = "miuix_card_transform_width"
        private const val EXTRA_HEIGHT = "miuix_card_transform_height"
        private const val EXTRA_RADIUS_DP = "miuix_card_transform_radius_dp"
        private const val EXTRA_SNAPSHOT_KEY = "miuix_card_transform_snapshot_key"
        private const val EXTRA_PIN_SNAPSHOT_IN_PLACE = "miuix_card_transform_pin_snapshot_in_place"
        private const val EXTRA_HAS_START_SURFACE_COLOR = "miuix_card_transform_has_start_surface_color"
        private const val EXTRA_START_SURFACE_COLOR_ARGB = "miuix_card_transform_start_surface_color_argb"

        private fun captureViewSnapshot(view: View): String? = runCatching {
            if (isHazeHost(view)) return null
            val w = view.width
            val h = view.height
            if (w <= 0 || h <= 0 || w > 2400 || h > 2400) return null
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            view.draw(canvas)
            CardSnapshotStore.put(bmp)
        }.getOrNull()

        private fun captureComposeRegionSnapshot(hostView: View?, coords: LayoutCoordinates): String? = runCatching {
            if (hostView == null || !coords.isAttached) return null
            if (isHazeHost(hostView)) return null
            val rootRect = coords.boundsInRoot()
            val w = rootRect.width.roundToInt()
            val h = rootRect.height.roundToInt()
            if (w <= 0 || h <= 0 || w > 2400 || h > 2400) return null
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            // 先严格裁剪到目标卡片矩形，让 hostView.draw 直接剔除屏幕外无关节点，降低点击瞬间截屏耗时
            canvas.clipRect(0, 0, w, h)
            canvas.translate(-rootRect.left, -rootRect.top)
            hostView.draw(canvas)
            CardSnapshotStore.put(bmp)
        }.getOrNull()

        @JvmStatic
        @JvmOverloads
        fun fromView(view: View?, cornerRadiusDp: Float = 16f): CardSourceBounds? {
            if (view == null || view.width <= 0 || view.height <= 0) return null
            val loc = IntArray(2)
            view.getLocationInWindow(loc)
            val snapKey = captureViewSnapshot(view)
            return CardSourceBounds(
                left = loc[0],
                top = loc[1],
                width = view.width,
                height = view.height,
                cornerRadiusDp = cornerRadiusDp,
                snapshotKey = snapKey
            )
        }

        fun fromLayoutCoordinates(
            coords: LayoutCoordinates?,
            cornerRadiusDp: Float = 16f,
            hostView: View? = null,
            pinSnapshotInPlace: Boolean = false,
            startSurfaceColorArgb: Int? = null
        ): CardSourceBounds? {
            if (coords == null || !coords.isAttached) return null
            val rect = coords.boundsInWindow()
            val w = rect.width.roundToInt()
            val h = rect.height.roundToInt()
            if (w <= 0 || h <= 0) return null
            val snapKey = captureComposeRegionSnapshot(hostView, coords)
            return CardSourceBounds(
                left = rect.left.roundToInt(),
                top = rect.top.roundToInt(),
                width = w,
                height = h,
                cornerRadiusDp = cornerRadiusDp,
                snapshotKey = snapKey,
                pinSnapshotInPlace = pinSnapshotInPlace,
                startSurfaceColorArgb = startSurfaceColorArgb
            )
        }

        @JvmStatic
        fun readFromIntent(intent: Intent?): CardSourceBounds? {
            if (intent == null || !intent.getBooleanExtra(EXTRA_HAS_BOUNDS, false)) return null
            val w = intent.getIntExtra(EXTRA_WIDTH, 0)
            val h = intent.getIntExtra(EXTRA_HEIGHT, 0)
            if (w <= 0 || h <= 0) return null
            val hasStartColor = intent.getBooleanExtra(EXTRA_HAS_START_SURFACE_COLOR, false)
            return CardSourceBounds(
                left = intent.getIntExtra(EXTRA_LEFT, 0),
                top = intent.getIntExtra(EXTRA_TOP, 0),
                width = w,
                height = h,
                cornerRadiusDp = intent.getFloatExtra(EXTRA_RADIUS_DP, 16f),
                snapshotKey = intent.getStringExtra(EXTRA_SNAPSHOT_KEY),
                pinSnapshotInPlace = intent.getBooleanExtra(EXTRA_PIN_SNAPSHOT_IN_PLACE, false),
                startSurfaceColorArgb = if (hasStartColor) {
                    intent.getIntExtra(EXTRA_START_SURFACE_COLOR_ARGB, 0)
                } else null
            )
        }

        @JvmStatic
        fun disableActivityTransition(activity: Activity, isOpen: Boolean) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val type = if (isOpen) Activity.OVERRIDE_TRANSITION_OPEN else Activity.OVERRIDE_TRANSITION_CLOSE
                activity.overrideActivityTransition(type, 0, 0)
            } else {
                @Suppress("DEPRECATION")
                activity.overridePendingTransition(0, 0)
            }
        }
    }
}

/**
 * 容器转场控制句柄：页面内返回按钮、保存/删除回调调用 `dismiss()` 即可先执行反向收回动画再 finish。
 */
class CardTransformController(
    private val onRequestDismiss: () -> Unit
) {
    fun dismiss() = onRequestDismiss()
}

/**
 * HyperOS 风格卡片容器一镜到底展开 / 收回转场包裹器：
 * - 当 [sourceBounds] 非空时，从卡片精确位置与圆角以临界阻尼弹簧平滑展开铺满全屏，底层压暗；
 * - 退出时（系统返回 / 顶栏返回 / 保存 / 删除）平滑反向收回至原卡片矩形与圆角后回调 [onDismissed]；
 * - 内容层固定按全屏尺寸布局一次，展开/收回期间仅做 GPU 裁剪与缩放淡入淡出，保证 120fps 零重排卡顿。
 */
@Composable
fun MiuixCardExpandContainer(
    sourceBounds: CardSourceBounds?,
    onDismissed: () -> Unit,
    content: @Composable (CardTransformController) -> Unit
) {
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    val dismissing = remember { java.util.concurrent.atomic.AtomicBoolean(false) }

    val triggerDismiss: () -> Unit = remember(onDismissed, sourceBounds) {
        {
            if (dismissing.compareAndSet(false, true)) {
                scope.launch {
                    progress.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = 0.96f,
                            stiffness = when {
                                sourceBounds == null -> 420f
                                sourceBounds.pinSnapshotInPlace -> 360f
                                else -> 480f
                            }
                        )
                    )
                    onDismissed()
                }
            }
        }
    }

    val controller = remember(triggerDismiss) { CardTransformController(triggerDismiss) }

    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = when {
                    sourceBounds == null -> 0.92f
                    sourceBounds.pinSnapshotInPlace -> 0.94f
                    else -> 0.90f
                },
                stiffness = when {
                    sourceBounds == null -> 380f
                    sourceBounds.pinSnapshotInPlace -> 340f
                    else -> 380f
                }
            )
        )
    }

    BackHandler(enabled = true) {
        triggerDismiss()
    }

    if (sourceBounds == null) {
        // 无卡片锚点时（如点击「记一笔」/「添加资产」/「添加大件」）：
        // progress.value 仅在 drawBehind / graphicsLayer 阶段读取，动画全程零重组
        BudgetMiuixTheme {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val fullW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val p = progress.value.coerceIn(0f, 1f)
                            if (p > 0.001f) {
                                drawRect(Color.Black.copy(alpha = 0.22f * p))
                            }
                        }
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = progress.value.coerceIn(0f, 1f)
                            translationX = fullW * (1f - p)
                        }
                ) {
                    content(controller)
                }
            }
        }
        return
    }

    BudgetMiuixTheme {
        val context = LocalContext.current
        val view = LocalView.current
        val isCustomBg = remember(context) { ThemeConfig.isMiuixCustomBgActive(context) }
        val density = LocalDensity.current
        val surfaceBg = MiuixTheme.colorScheme.background
        val cardSurface = MiuixTheme.colorScheme.surfaceContainer

        val snapshotImageBitmap = remember(sourceBounds.snapshotKey) {
            CardSnapshotStore.get(sourceBounds.snapshotKey)?.asImageBitmap()
        }
        val blurredGlassBitmap = remember(context, isCustomBg) {
            if (!isCustomBg) {
                null
            } else {
                MiuixWallpaperGlass.getBlurredWallpaper(context)
                    ?.takeIf { !it.isRecycled }
                    ?.asImageBitmap()
            }
        }
        val glassTintColor = remember(context, isCustomBg, cardSurface) {
            if (!isCustomBg) {
                Color.Transparent
            } else {
                val palette = MiuixViewStyler.resolvePalette(context)
                Color(palette.cardSurface).copy(
                    alpha = (MiuixWallpaperGlass.NAV_GLASS_TINT_ALPHA / 255f).coerceIn(0.18f, 0.72f)
                )
            }
        }
        DisposableEffect(sourceBounds.snapshotKey) {
            onDispose {
                CardSnapshotStore.remove(sourceBounds.snapshotKey)
            }
        }

        // 读取设备屏幕物理圆角（HyperOS 展开/收起全程由卡片圆角平滑过渡至屏幕大圆角）
        val screenCornerRadiusPx = remember(view, density) {
            val defaultPx = with(density) { 38.dp.toPx() }
            val minPx = with(density) { 30.dp.toPx() }
            val maxPx = with(density) { 48.dp.toPx() }
            val hwPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                view.rootWindowInsets
                    ?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)
                    ?.radius
                    ?.toFloat()
                    ?.takeIf { it > 0f }
            } else {
                null
            }
            (hwPx ?: defaultPx).coerceIn(minPx, maxPx)
        }
        val startCornerRadiusPx = remember(sourceBounds.cornerRadiusDp, sourceBounds.pinSnapshotInPlace, density) {
            val minDp = if (sourceBounds.pinSnapshotInPlace) 12f else 16f
            with(density) { sourceBounds.cornerRadiusDp.coerceAtLeast(minDp).dp.toPx() }
        }
        val isCircleOrPillAnchor = sourceBounds.pinSnapshotInPlace && sourceBounds.cornerRadiusDp >= 20f
        val snapshotExtraLiftPx = remember(density, isCustomBg) {
            with(density) { (if (isCustomBg) 10.dp else 24.dp).toPx() }
        }
        val sourceWidthDp = remember(sourceBounds.width, density) {
            with(density) { sourceBounds.width.toDp() }
        }
        val sourceHeightDp = remember(sourceBounds.height, density) {
            with(density) { sourceBounds.height.toDp() }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val fullW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val fullH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
            val scrimMaxAlpha = if (isCustomBg) 0.18f else 0.28f
            val snapSpan = if (isCustomBg) 0.24f else 0.38f
            val contentStart = if (isCustomBg || sourceBounds.pinSnapshotInPlace) 0.18f else 0.12f
            val contentSpan = if (isCustomBg) 0.28f else if (sourceBounds.pinSnapshotInPlace) 0.26f else 0.32f
            val startPortalSurface = when {
                sourceBounds.startSurfaceColorArgb != null -> Color(sourceBounds.startSurfaceColorArgb)
                sourceBounds.pinSnapshotInPlace -> surfaceBg
                else -> cardSurface
            }

            // 预计算中心扩散几何常量，避免每帧重复计算
            val cx = sourceBounds.left + sourceBounds.width * 0.5f
            val cy = sourceBounds.top + sourceBounds.height * 0.5f
            val startHalfW = sourceBounds.width * 0.5f
            val startHalfH = sourceBounds.height * 0.5f
            val maxDist = hypot(
                maxOf(cx, fullW - cx).toDouble(),
                maxOf(cy, fullH - cy).toDouble()
            ).toFloat()

            fun computeContentAlpha(p: Float): Float {
                val t = ((p - contentStart) / contentSpan).coerceIn(0f, 1f)
                return t * t * (3f - 2f * t)
            }

            fun computeSnapshotAlpha(p: Float): Float {
                val t = (p / snapSpan).coerceIn(0f, 1f)
                return 1f - t * t * (3f - 2f * t)
            }

            // 1. 底层柔和暗色蒙层：在 Draw 阶段读取 progress.value，全程零重组
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val p = progress.value.coerceIn(0f, 1f)
                        if (p > 0.001f) {
                            drawRect(Color.Black.copy(alpha = scrimMaxAlpha * p))
                        }
                    }
            )

            // 2. 共享容器视口裁剪与背景色过渡：progress.value 全部下沉至 graphicsLayer / drawBehind，
            //    确保展开与收回 120Hz 全程 0 次重组、0 次重新布局、content(controller) 完全跳过重组
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = progress.value.coerceIn(0f, 1f)
                        val isAnimating = p < 0.998f
                        clip = isAnimating
                        if (isAnimating) {
                            val curLeft: Float
                            val curTop: Float
                            val curRight: Float
                            val curBottom: Float
                            val curRadiusPx: Float
                            if (sourceBounds.pinSnapshotInPlace) {
                                val d = maxDist * p.pow(1.18f)
                                val rawLeft = cx - (startHalfW + d)
                                val rawTop = cy - (startHalfH + d)
                                val rawRight = cx + (startHalfW + d)
                                val rawBottom = cy + (startHalfH + d)
                                val settleT = ((p - 0.72f) / 0.28f).coerceIn(0f, 1f)
                                val settle = settleT * settleT * (3f - 2f * settleT)
                                curLeft = rawLeft * (1f - settle)
                                curTop = rawTop * (1f - settle)
                                curRight = rawRight + (fullW - rawRight) * settle
                                curBottom = rawBottom + (fullH - rawBottom) * settle
                                val bloomRadius = if (isCircleOrPillAnchor) {
                                    minOf(startHalfW + d, startHalfH + d)
                                } else {
                                    startCornerRadiusPx + d * 0.35f
                                }
                                curRadiusPx = bloomRadius * (1f - settle) + screenCornerRadiusPx * settle
                            } else {
                                curLeft = (sourceBounds.left * (1f - p)).coerceIn(0f, fullW)
                                curTop = (sourceBounds.top * (1f - p)).coerceIn(0f, fullH)
                                curRight = (curLeft + sourceBounds.width + (fullW - sourceBounds.width) * p).coerceIn(curLeft, fullW)
                                curBottom = (curTop + sourceBounds.height + (fullH - sourceBounds.height) * p).coerceIn(curTop, fullH)
                                curRadiusPx = startCornerRadiusPx + (screenCornerRadiusPx - startCornerRadiusPx) * p
                            }
                            val maxR = minOf(curRight - curLeft, curBottom - curTop) * 0.5f
                            val clampedR = curRadiusPx.coerceIn(0f, maxR.coerceAtLeast(0f))
                            shape = PortalRoundedRectShape(curLeft, curTop, curRight, curBottom, clampedR)
                        }
                    }
                    .drawBehind {
                        if (!isCustomBg) {
                            val p = progress.value.coerceIn(0f, 1f)
                            val colorP = if (sourceBounds.pinSnapshotInPlace) {
                                ((p - 0.18f) / 0.50f).coerceIn(0f, 1f)
                            } else {
                                p
                            }
                            drawRect(lerp(startPortalSurface, surfaceBg, colorP))
                        }
                    }
            ) {
                if (isCustomBg) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = progress.value.coerceIn(0f, 1f)
                                alpha = if (p < 0.998f) (1f - computeContentAlpha(p)).coerceIn(0f, 1f) else 0f
                            }
                    ) {
                        if (blurredGlassBitmap != null) {
                            Image(
                                bitmap = blurredGlassBitmap,
                                contentDescription = null,
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(glassTintColor)
                        )
                    }
                }

                // 目标编辑页内容层（仅在 graphicsLayer 阶段读 progress，整段转场期间目标页零重组）
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = computeContentAlpha(progress.value.coerceIn(0f, 1f))
                        }
                ) {
                    content(controller)
                }

                // 原来数据层：仅在 graphicsLayer 阶段更新位移与透明度，零重组
                if (snapshotImageBitmap != null) {
                    if (sourceBounds.pinSnapshotInPlace) {
                        Image(
                            bitmap = snapshotImageBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .offset { IntOffset(sourceBounds.left, sourceBounds.top) }
                                .size(width = sourceWidthDp, height = sourceHeightDp)
                                .clip(RoundedCornerShape(sourceBounds.cornerRadiusDp.dp))
                                .graphicsLayer {
                                    alpha = computeSnapshotAlpha(progress.value.coerceIn(0f, 1f))
                                }
                        )
                    } else {
                        Image(
                            bitmap = snapshotImageBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .size(width = sourceWidthDp, height = sourceHeightDp)
                                .graphicsLayer {
                                    val p = progress.value.coerceIn(0f, 1f)
                                    val curLeft = sourceBounds.left * (1f - p)
                                    val curTop = sourceBounds.top * (1f - p)
                                    val curW = (sourceBounds.width + (fullW - sourceBounds.width) * p).coerceAtLeast(1f)
                                    val snapT = (p / snapSpan).coerceIn(0f, 1f)
                                    translationX = curLeft + (curW - sourceBounds.width) * 0.5f
                                    translationY = curTop - snapshotExtraLiftPx * snapT
                                    alpha = 1f - snapT * snapT * (3f - 2f * snapT)
                                }
                        )
                    }
                }
            }
        }
    }
}

/**
 * 轻量圆角视口裁剪 Shape：仅在 graphicsLayer 阶段创建，驱动 RenderNode 硬件裁剪，不触发 Compose 重组。
 */
private data class PortalRoundedRectShape(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val radius: Float
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        return Outline.Rounded(
            RoundRect(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                cornerRadius = CornerRadius(radius, radius)
            )
        )
    }
}

/**
 * 为传统 XML Activity（如 AiChatActivity）包裹 MiuixCardExpandContainer，复用同一套容器展开/收回与原地快照动画。
 */
object MiuixCardViewTransformHelper {
    @JvmStatic
    fun wrapActivityContent(
        activity: androidx.activity.ComponentActivity,
        onControllerReady: java.util.function.Consumer<CardTransformController>,
        onDismissed: Runnable
    ) {
        val contentParent = activity.findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        if (contentParent.childCount <= 0) return
        val existingChild = contentParent.getChildAt(0) ?: return
        contentParent.removeView(existingChild)

        val sourceBounds = CardSourceBounds.readFromIntent(activity.intent)
        val composeView = androidx.compose.ui.platform.ComposeView(activity).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
            setContent {
                MiuixCardExpandContainer(
                    sourceBounds = sourceBounds,
                    onDismissed = { onDismissed.run() }
                ) { controller ->
                    onControllerReady.accept(controller)
                    androidx.compose.ui.viewinterop.AndroidView(
                        factory = {
                            existingChild.apply {
                                addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                                    override fun onViewAttachedToWindow(v: View) {
                                        v.post {
                                            androidx.core.view.ViewCompat.requestApplyInsets(v)
                                            v.requestLayout()
                                        }
                                    }

                                    override fun onViewDetachedFromWindow(v: View) = Unit
                                })
                                post {
                                    androidx.core.view.ViewCompat.requestApplyInsets(this)
                                    requestLayout()
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        contentParent.addView(composeView)
    }
}
