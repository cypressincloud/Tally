package com.example.budgetapp.miuix

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import androidx.cardview.widget.CardView
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import com.example.budgetapp.R
import com.example.budgetapp.util.ThemeConfig
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Real-time GPU frosted glass engine for Miuix custom background mode:
 * - On Android 12+ (API 31+): renders the live wallpaper layer behind each card/widget
 *   through a hardware [RenderNode] with [RenderEffect.createBlurEffect] (true Skia GPU
 *   Gaussian blur, scroll-locked to the exact window coordinates on every frame).
 * - On Android 8–11: falls back to a pre-blurred StackBlur wallpaper bitmap.
 */
object MiuixWallpaperGlass {

    @Volatile
    private var cachedKey: String? = null

    @Volatile
    private var cachedBlurredBitmap: Bitmap? = null

    @Volatile
    private var lastWallpaperRootRef: WeakReference<View>? = null

    @Volatile
    private var cachedWallpaperUri: String? = null

    @Volatile
    private var cachedWallpaperBitmap: Bitmap? = null

    @Volatile
    private var cachedTopDarkUri: String? = null

    @Volatile
    private var cachedTopDarkResult: Boolean = false

    /**
     * Sample the top 25% of the active custom wallpaper to determine whether bare text
     * placed directly over the wallpaper should be light (white) or dark (black).
     */
    @JvmStatic
    fun isActiveWallpaperTopDark(context: Context): Boolean {
        val uriStr = ThemeConfig.resolveActiveMiuixCustomBgUri(context)
            ?: return ThemeConfig.isMiuixEffectiveDark(context)
        if (uriStr == cachedTopDarkUri) {
            return cachedTopDarkResult
        }
        if (cachedWallpaperUri != uriStr || cachedWallpaperBitmap == null || cachedWallpaperBitmap?.isRecycled == true) {
            loadActiveWallpaperDrawable(context)
        }
        val bmp = cachedWallpaperBitmap
        if (bmp == null || bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) {
            return ThemeConfig.isMiuixEffectiveDark(context)
        }
        val w = bmp.width
        val topH = (bmp.height * 0.25f).toInt().coerceAtLeast(1)
        val cols = 24
        val rows = 8
        var lumSum = 0.0
        var count = 0
        for (r in 0 until rows) {
            val y = ((r + 0.5f) * topH / rows).toInt().coerceIn(0, topH - 1)
            for (c in 0 until cols) {
                val x = ((c + 0.5f) * w / cols).toInt().coerceIn(0, w - 1)
                lumSum += ColorUtils.calculateLuminance(bmp.getPixel(x, y))
                count++
            }
        }
        val avgLum = if (count > 0) lumSum / count else 0.5
        val isDarkTop = avgLum < 0.46
        cachedTopDarkUri = uriStr
        cachedTopDarkResult = isDarkTop
        return isDarkTop
    }

    /**
     * Effective bare-text polarity over custom wallpaper (honoring user's Auto / Dark / Light preference).
     */
    @JvmStatic
    fun shouldUseLightBareText(context: Context): Boolean {
        if (!ThemeConfig.isMiuixCustomBgActive(context)) {
            return ThemeConfig.isMiuixEffectiveDark(context)
        }
        return when (ThemeConfig.getMiuixCustomBgTextMode(context)) {
            ThemeConfig.MIUIX_BG_TEXT_DARK -> false
            ThemeConfig.MIUIX_BG_TEXT_LIGHT -> true
            else -> isActiveWallpaperTopDark(context)
        }
    }

    @JvmStatic
    fun loadActiveWallpaperDrawable(context: Context): Drawable? {
        val uriStr = ThemeConfig.resolveActiveMiuixCustomBgUri(context) ?: return null
        val cachedBmp = cachedWallpaperBitmap
        if (uriStr == cachedWallpaperUri && cachedBmp != null && !cachedBmp.isRecycled) {
            return android.graphics.drawable.BitmapDrawable(context.resources, cachedBmp)
        }
        return try {
            val uri = Uri.parse(uriStr)
            val dm = context.resources.displayMetrics
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
            var sample = 1
            val reqW = dm.widthPixels.coerceAtLeast(1080)
            val reqH = dm.heightPixels.coerceAtLeast(1920)
            while (opts.outWidth / (sample * 2) >= reqW && opts.outHeight / (sample * 2) >= reqH) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
            if (bmp != null) {
                cachedWallpaperUri = uriStr
                cachedWallpaperBitmap = bmp
                android.graphics.drawable.BitmapDrawable(context.resources, bmp)
            } else {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    Drawable.createFromStream(stream, uri.toString())
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    @JvmStatic
    fun clearCache() {
        cachedKey = null
        cachedBlurredBitmap = null
        cachedWallpaperUri = null
        cachedWallpaperBitmap = null
        cachedTopDarkUri = null
    }

    @JvmStatic
    fun getBlurredWallpaper(context: Context): Bitmap? {
        val uriStr = ThemeConfig.resolveActiveMiuixCustomBgUri(context) ?: return null
        val dm = context.resources.displayMetrics
        val key = "$uriStr|${dm.widthPixels}x${dm.heightPixels}"
        if (key == cachedKey && cachedBlurredBitmap != null && !cachedBlurredBitmap!!.isRecycled) {
            return cachedBlurredBitmap
        }
        return try {
            val uri = Uri.parse(uriStr)
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
            val targetW = max(180, dm.widthPixels / 4)
            val targetH = max(320, dm.heightPixels / 4)
            var sample = 1
            while (opts.outWidth / (sample * 2) >= targetW && opts.outHeight / (sample * 2) >= targetH) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            val scaled = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            Canvas(scaled).drawBitmap(
                decoded, null, Rect(0, 0, targetW, targetH), Paint(Paint.FILTER_BITMAP_FLAG)
            )
            decoded.recycle()

            val radius = (NAV_GLASS_BLUR_DP * dm.density * targetW / dm.widthPixels.coerceAtLeast(1))
                .toInt().coerceAtLeast(1)
            fastStackBlur(scaled, radius)

            cachedKey = key
            cachedBlurredBitmap = scaled
            scaled
        } catch (_: Exception) {
            null
        }
    }

    const val NAV_GLASS_BLUR_DP: Float = 25f
    const val NAV_GLASS_TINT_ALPHA: Int = 171 // 0.67f, matching MiuixFloatingNavBar

    // Main tabs share a static wallpaper. A single blurred texture also works when Haze
    // records a scrolling view hierarchy into its own render target.
    private fun drawMainWallpaperBlur(
        canvas: Canvas,
        view: View,
        windowX: Float,
        windowY: Float,
        hostLocation: IntArray,
        destination: RectF,
        paint: Paint
    ): Boolean {
        val root = view.rootView ?: return false
        if (root.findViewById<View>(R.id.nav_host_fragment) == null) return false
        val host = root.findViewById<View>(R.id.root_layout) ?: return false
        if (host.width <= 0 || host.height <= 0) return false
        val wallpaper = getBlurredWallpaper(view.context) ?: return false
        host.getLocationInWindow(hostLocation)
        val left = hostLocation[0] - windowX
        val top = hostLocation[1] - windowY
        destination.set(left, top, left + host.width, top + host.height)
        canvas.drawBitmap(wallpaper, null, destination, paint)
        return true
    }

    @JvmStatic
    fun resolveNavGlassBorderColors(palette: MiuixViewStyler.Palette): Pair<Int, Int> {
        return if (palette.isDark) {
            ColorUtils.setAlphaComponent(palette.outline, 115) to
                ColorUtils.setAlphaComponent(palette.outline, 31)
        } else {
            ColorUtils.setAlphaComponent(palette.cardSurface, 235) to
                ColorUtils.setAlphaComponent(palette.outline, 115)
        }
    }

    /**
     * Apply real-time GPU frosted glass to a [CardView].
     * Note: CardView overrides setBackground() as a no-op, so we clear cardBackgroundColor
     * and apply [MiuixFrostedGlassDrawable] onto its first child container (clipped by CardView radius).
     */
    @JvmStatic
    @JvmOverloads
    fun applyGlassToCardView(
        card: CardView,
        palette: MiuixViewStyler.Palette,
        radiusPx: Float,
        customTintAlpha: Int? = null,
        blurRadiusDp: Float = NAV_GLASS_BLUR_DP
    ) {
        card.radius = radiusPx
        card.cardElevation = 0f
        card.setCardBackgroundColor(Color.TRANSPARENT)
        card.foreground = null

        var target: View = if (card.childCount > 0) card.getChildAt(0) else card
        while (target is CardView && target.childCount > 0) {
            target.radius = radiusPx
            target.cardElevation = 0f
            target.setCardBackgroundColor(Color.TRANSPARENT)
            target.foreground = null
            target = target.getChildAt(0)
        }
        val radii = FloatArray(8) { radiusPx }
        val tintAlpha = customTintAlpha ?: NAV_GLASS_TINT_ALPHA
        val tint = ColorUtils.setAlphaComponent(palette.cardSurface, tintAlpha)
        val (borderTop, borderBottom) = resolveNavGlassBorderColors(palette)
        val strokePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 1f, card.resources.displayMetrics
        ).coerceAtLeast(1f)
        target.background = MiuixFrostedGlassDrawable(
            hostView = target,
            radii = radii,
            tintColor = tint,
            borderColor = borderTop,
            borderBottomColor = borderBottom,
            borderWidthPx = strokePx,
            drawBorder = true,
            blurRadiusDp = blurRadiusDp
        )
    }

    @JvmStatic
    @JvmOverloads
    fun createGlassDrawable(
        hostView: View,
        palette: MiuixViewStyler.Palette,
        radii: FloatArray,
        drawBorder: Boolean = true,
        customTintAlpha: Int? = null
    ): Drawable {
        val alpha = customTintAlpha ?: NAV_GLASS_TINT_ALPHA
        val tint = ColorUtils.setAlphaComponent(palette.cardSurface, alpha)
        val (borderTop, borderBottom) = resolveNavGlassBorderColors(palette)
        val strokePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 1f, hostView.resources.displayMetrics
        ).coerceAtLeast(1f)
        return MiuixFrostedGlassDrawable(
            hostView = hostView,
            radii = radii,
            tintColor = tint,
            borderColor = borderTop,
            borderBottomColor = borderBottom,
            borderWidthPx = strokePx,
            drawBorder = drawBorder,
            blurRadiusDp = NAV_GLASS_BLUR_DP
        )
    }

    @JvmStatic
    fun createUniformGlassDrawable(
        hostView: View,
        palette: MiuixViewStyler.Palette,
        radiusDp: Float,
        drawBorder: Boolean = true,
        customTintAlpha: Int? = null
    ): Drawable {
        val r = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, radiusDp, hostView.resources.displayMetrics
        )
        return createGlassDrawable(
            hostView = hostView,
            palette = palette,
            radii = FloatArray(8) { r },
            drawBorder = drawBorder,
            customTintAlpha = customTintAlpha
        )
    }

    @JvmStatic
    fun createTintedGlassDrawable(
        hostView: View,
        baseColor: Int,
        tintAlpha: Int,
        borderColor: Int,
        radiusDp: Float,
        drawBorder: Boolean = true
    ): Drawable {
        val r = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, radiusDp, hostView.resources.displayMetrics
        )
        val strokePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 1f, hostView.resources.displayMetrics
        ).coerceAtLeast(1f)
        val palette = MiuixViewStyler.resolvePalette(hostView.context)
        val useNavGradient = borderColor == palette.glassBorderColor
        val (bTop, bBottom) = if (useNavGradient) {
            resolveNavGlassBorderColors(palette)
        } else {
            borderColor to borderColor
        }
        return MiuixFrostedGlassDrawable(
            hostView = hostView,
            radii = FloatArray(8) { r },
            tintColor = ColorUtils.setAlphaComponent(baseColor, tintAlpha.coerceIn(0, 255)),
            borderColor = bTop,
            borderBottomColor = bBottom,
            borderWidthPx = strokePx,
            drawBorder = drawBorder,
            blurRadiusDp = NAV_GLASS_BLUR_DP
        )
    }

    /**
     * Give a FloatingActionButton real-time GPU frosted glass (since FAB ignores setBackground).
     * Inserts a circular real-time blur backdrop view directly behind the FAB inside its RelativeLayout parent.
     */
    @JvmStatic
    fun applyGlassToFab(fab: com.google.android.material.floatingactionbutton.FloatingActionButton?, palette: MiuixViewStyler.Palette) {
        if (fab == null) return
        val parent = fab.parent as? android.widget.RelativeLayout ?: return
        val existingTag = "miuix_fab_glass_backdrop"
        var backdrop: View? = null
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (child.tag == existingTag) {
                backdrop = child
                break
            }
        }
        if (!palette.isCustomBgActive) {
            if (backdrop != null) parent.removeView(backdrop)
            fab.backgroundTintList = android.content.res.ColorStateList.valueOf(palette.primary)
            fab.imageTintList = android.content.res.ColorStateList.valueOf(palette.onPrimary)
            return
        }

        val fabIndex = parent.indexOfChild(fab)
        if (backdrop == null) {
            val lp = android.widget.RelativeLayout.LayoutParams(
                TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 56f, fab.resources.displayMetrics).toInt(),
                TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 56f, fab.resources.displayMetrics).toInt()
            ).apply {
                addRule(android.widget.RelativeLayout.ALIGN_START, fab.id)
                addRule(android.widget.RelativeLayout.ALIGN_TOP, fab.id)
                addRule(android.widget.RelativeLayout.ALIGN_END, fab.id)
                addRule(android.widget.RelativeLayout.ALIGN_BOTTOM, fab.id)
            }
            backdrop = View(fab.context).apply {
                tag = existingTag
                layoutParams = lp
                isClickable = false
                isFocusable = false
            }
            parent.addView(backdrop, fabIndex)
        }
        backdrop.visibility = fab.visibility
        val (borderTop, borderBottom) = resolveNavGlassBorderColors(palette)
        val radiusPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 16f, fab.resources.displayMetrics
        )
        fab.shapeAppearanceModel = fab.shapeAppearanceModel.toBuilder()
            .setAllCornerSizes(radiusPx)
            .build()
        val strokePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 1f, fab.resources.displayMetrics
        ).coerceAtLeast(1f)
        backdrop.background = MiuixFrostedGlassDrawable(
            hostView = backdrop,
            radii = FloatArray(8) { radiusPx },
            tintColor = ColorUtils.setAlphaComponent(palette.primary, NAV_GLASS_TINT_ALPHA),
            borderColor = borderTop,
            borderBottomColor = borderBottom,
            borderWidthPx = strokePx,
            drawBorder = true,
            blurRadiusDp = NAV_GLASS_BLUR_DP
        )
        fab.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.TRANSPARENT)
        fab.imageTintList = android.content.res.ColorStateList.valueOf(palette.onPrimary)
        fab.compatElevation = 0f
    }

    /**
     * Real-time GPU frosted glass Drawable:
     * - API 31+: Uses a hardware [RenderNode] + [RenderEffect.createBlurEffect] to blur the
     *   exact live region of `root_layout`'s wallpaper background directly on the GPU.
     * - API < 31: Draws the matching crop of the StackBlur cached wallpaper bitmap.
     */
    class MiuixFrostedGlassDrawable(
        hostView: View,
        private val radii: FloatArray,
        private val tintColor: Int,
        private val borderColor: Int,
        private val borderWidthPx: Float,
        private val drawBorder: Boolean,
        private val blurRadiusDp: Float = NAV_GLASS_BLUR_DP,
        private val borderBottomColor: Int = borderColor
    ) : Drawable() {

        private val hostRef = WeakReference(hostView)
        private val clipPath = Path()
        private val rectF = RectF()
        private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val baseTintAlpha = Color.alpha(tintColor)
        private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = tintColor
        }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = borderColor
            strokeWidth = borderWidthPx
        }
        private var cachedBorderShaderH: Float = -1f
        private val viewLoc = IntArray(2)
        private var sampledScreenX = Int.MIN_VALUE
        private var sampledScreenY = Int.MIN_VALUE
        private val bgLoc = IntArray(2)
        private val dstRect = Rect()
        private val wallpaperDestination = RectF()

        private val blurNode: RenderNode? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RenderNode("MiuixRealTimeGlass")
        } else {
            null
        }

        private fun findWallpaperHost(view: View): View? {
            val root = view.rootView
            val mainRoot = root?.findViewWithTag<View>("miuix_wallpaper_host")
                ?: root?.findViewById<View>(R.id.root_layout)
                ?: root?.findViewById<View>(R.id.ai_chat_root)
            if (mainRoot != null && mainRoot.background != null) {
                lastWallpaperRootRef = WeakReference(mainRoot)
                return mainRoot
            }
            // Fallback for Dialog / WindowManager floating windows sitting above MainActivity
            val cachedRoot = lastWallpaperRootRef?.get()
            if (cachedRoot != null && cachedRoot.isAttachedToWindow && cachedRoot.background != null) {
                return cachedRoot
            }
            return null
        }

        override fun draw(canvas: Canvas) {
            val view = hostRef.get() ?: return
            val b = bounds
            if (b.isEmpty) return

            rectF.set(b)
            clipPath.reset()
            clipPath.addRoundRect(rectF, radii, Path.Direction.CW)

            val save = canvas.save()
            canvas.clipPath(clipPath)

            view.getLocationInWindow(viewLoc)
            sampledScreenX = viewLoc[0]
            sampledScreenY = viewLoc[1]
            val drewBlur = drawMainWallpaperBlur(
                canvas, view, viewLoc[0].toFloat(), viewLoc[1].toFloat(), bgLoc, wallpaperDestination, bmpPaint
            ) || drawRealTimeGpuBlur(canvas, view, b)
            if (!drewBlur) {
                val blurred = getBlurredWallpaper(view.context)
                if (blurred != null && !blurred.isRecycled) {
                    view.getLocationInWindow(viewLoc)
                    val dm = view.resources.displayMetrics
                    val screenW = dm.widthPixels.coerceAtLeast(1)
                    val screenH = dm.heightPixels.coerceAtLeast(1)
                    dstRect.set(-viewLoc[0], -viewLoc[1], -viewLoc[0] + screenW, -viewLoc[1] + screenH)
                    canvas.drawBitmap(blurred, null, dstRect, bmpPaint)
                }
            }

            canvas.drawRect(rectF, tintPaint)
            canvas.restoreToCount(save)

            if (drawBorder && borderWidthPx > 0f) {
                val half = borderWidthPx * 0.5f
                rectF.inset(half, half)
                if (borderBottomColor != borderColor && cachedBorderShaderH != rectF.height()) {
                    cachedBorderShaderH = rectF.height()
                    borderPaint.shader = LinearGradient(
                        0f, rectF.top, 0f, rectF.bottom,
                        borderColor, borderBottomColor,
                        Shader.TileMode.CLAMP
                    )
                }
                clipPath.reset()
                clipPath.addRoundRect(rectF, radii, Path.Direction.CW)
                canvas.drawPath(clipPath, borderPaint)
            }
        }

        internal fun invalidateIfMoved() {
            val view = hostRef.get() ?: return
            view.getLocationInWindow(viewLoc)
            if (viewLoc[0] != sampledScreenX || viewLoc[1] != sampledScreenY) {
                sampledScreenX = viewLoc[0]
                sampledScreenY = viewLoc[1]
                invalidateSelf()
            }
        }

        private fun drawRealTimeGpuBlur(canvas: Canvas, view: View, b: Rect): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !canvas.isHardwareAccelerated) return false
            val node = blurNode ?: return false
            val bgHost = findWallpaperHost(view) ?: return false
            val bgDrawable = bgHost.background ?: return false
            if (bgHost.width <= 0 || bgHost.height <= 0) return false

            val blurPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, blurRadiusDp, view.resources.displayMetrics
            )
            // Expand recording region slightly so edge pixels blur cleanly with zero border bleeding
            val pad = blurPx.toInt().coerceAtMost(64)
            val nodeW = b.width() + pad * 2
            val nodeH = b.height() + pad * 2
            if (nodeW <= 0 || nodeH <= 0) return false

            if (view.rootView === bgHost.rootView) {
                view.getLocationInWindow(viewLoc)
                bgHost.getLocationInWindow(bgLoc)
            } else {
                view.getLocationOnScreen(viewLoc)
                bgHost.getLocationOnScreen(bgLoc)
            }
            val dx = (bgLoc[0] - (viewLoc[0] + b.left) + pad).toFloat()
            val dy = (bgLoc[1] - (viewLoc[1] + b.top) + pad).toFloat()

            node.setPosition(0, 0, nodeW, nodeH)
            node.setRenderEffect(
                RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
            )
            val rec = node.beginRecording(nodeW, nodeH)
            try {
                rec.translate(dx, dy)
                bgDrawable.setBounds(0, 0, bgHost.width, bgHost.height)
                bgDrawable.draw(rec)
            } finally {
                node.endRecording()
            }

            canvas.save()
            canvas.translate(b.left - pad.toFloat(), b.top - pad.toFloat())
            canvas.drawRenderNode(node)
            canvas.restore()
            return true
        }

        override fun setAlpha(alpha: Int) {
            tintPaint.alpha = (baseTintAlpha * alpha.coerceIn(0, 255) / 255)
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            bmpPaint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /**
     * Draw a live GPU frosted glass rounded rectangle directly onto a Compose [Canvas]
     * (via `drawContext.canvas.nativeCanvas`) aligned to exact screen coordinates.
     */
    @JvmStatic
    @JvmOverloads
    fun drawLiveGlassOnCanvas(
        canvas: Canvas,
        hostView: View,
        renderNode: RenderNode?,
        widthPx: Float,
        heightPx: Float,
        screenX: Float,
        screenY: Float,
        radiusPx: Float,
        tintColor: Int,
        borderColor: Int,
        blurRadiusDp: Float = NAV_GLASS_BLUR_DP,
        borderBottomColor: Int = borderColor,
        inWindowX: Float = screenX,
        inWindowY: Float = screenY,
        relativeToHost: Boolean = false,
        hostWidthPx: Int = 0,
        hostHeightPx: Int = 0
    ) {
        val w = widthPx.toInt()
        val h = heightPx.toInt()
        if (w <= 0 || h <= 0) return

        val rectF = RectF(0f, 0f, widthPx, heightPx)
        val clipPath = Path().apply { addRoundRect(rectF, radiusPx, radiusPx, Path.Direction.CW) }

        val save = canvas.save()
        canvas.clipPath(clipPath)

        var drewLive = false
        if (relativeToHost) {
            // 参照记账模块（drawMainWallpaperBlur）：静态自定义壁纸统一采样单张预模糊纹理，
            // 避免在 Haze 录制滚动子树（hazeSource）时嵌套 RenderNode + RenderEffect 导致上下滑动丢模糊。
            val blurred = getBlurredWallpaper(hostView.context)
            if (blurred != null && !blurred.isRecycled) {
                val dm = hostView.resources.displayMetrics
                val hostW = if (hostWidthPx > 0) hostWidthPx.toFloat() else dm.widthPixels.coerceAtLeast(1).toFloat()
                val hostH = if (hostHeightPx > 0) hostHeightPx.toFloat() else dm.heightPixels.coerceAtLeast(1).toFloat()
                val dst = RectF(-inWindowX, -inWindowY, -inWindowX + hostW, -inWindowY + hostH)
                canvas.drawBitmap(blurred, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                drewLive = true
            }
        } else if (drawMainWallpaperBlur(
                canvas, hostView, inWindowX, inWindowY, IntArray(2), RectF(),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
        ) {
            drewLive = true
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            canvas.isHardwareAccelerated &&
            renderNode != null
        ) {
            val bgHost = hostView.rootView?.findViewWithTag<View>("miuix_wallpaper_host")
                ?: hostView.rootView?.findViewById<View>(R.id.root_layout)
                ?: hostView.rootView?.findViewById<View>(R.id.ai_chat_root)
                ?: lastWallpaperRootRef?.get()
            if (bgHost != null && bgHost.background != null) {
                lastWallpaperRootRef = WeakReference(bgHost)
            }
            val bgDrawable = bgHost?.background
                ?: if (relativeToHost) loadActiveWallpaperDrawable(hostView.context) else null
            val resolvedHostW = when {
                relativeToHost && hostWidthPx > 0 -> hostWidthPx
                bgHost != null && bgHost.width > 0 -> bgHost.width
                else -> hostView.resources.displayMetrics.widthPixels
            }
            val resolvedHostH = when {
                relativeToHost && hostHeightPx > 0 -> hostHeightPx
                bgHost != null && bgHost.height > 0 -> bgHost.height
                else -> hostView.resources.displayMetrics.heightPixels
            }
            if (bgDrawable != null && resolvedHostW > 0 && resolvedHostH > 0) {
                val blurPx = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP, blurRadiusDp, hostView.resources.displayMetrics
                )
                val pad = blurPx.toInt().coerceAtMost(64)
                val nodeW = w + pad * 2
                val nodeH = h + pad * 2
                val dx: Float
                val dy: Float
                if (relativeToHost) {
                    dx = -inWindowX + pad
                    dy = -inWindowY + pad
                } else if (bgHost != null && bgHost.rootView === hostView.rootView) {
                    val bgLoc = IntArray(2)
                    bgHost.getLocationInWindow(bgLoc)
                    dx = bgLoc[0] - inWindowX + pad
                    dy = bgLoc[1] - inWindowY + pad
                } else if (bgHost != null) {
                    val bgLoc = IntArray(2)
                    bgHost.getLocationOnScreen(bgLoc)
                    dx = bgLoc[0] - screenX + pad
                    dy = bgLoc[1] - screenY + pad
                } else {
                    dx = -inWindowX + pad
                    dy = -inWindowY + pad
                }

                try {
                    renderNode.setPosition(0, 0, nodeW, nodeH)
                    renderNode.setRenderEffect(
                        RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                    )
                    val rec = renderNode.beginRecording(nodeW, nodeH)
                    try {
                        rec.translate(dx, dy)
                        bgDrawable.setBounds(0, 0, resolvedHostW, resolvedHostH)
                        bgDrawable.draw(rec)
                    } finally {
                        renderNode.endRecording()
                    }
                    canvas.save()
                    canvas.translate(-pad.toFloat(), -pad.toFloat())
                    canvas.drawRenderNode(renderNode)
                    canvas.restore()
                    drewLive = true
                } catch (_: Throwable) {
                }
            }
        }

        if (!drewLive) {
            val blurred = getBlurredWallpaper(hostView.context)
            if (blurred != null && !blurred.isRecycled) {
                val dm = hostView.resources.displayMetrics
                val fallbackW = if (relativeToHost && hostWidthPx > 0) hostWidthPx else dm.widthPixels.coerceAtLeast(1)
                val fallbackH = if (relativeToHost && hostHeightPx > 0) hostHeightPx else dm.heightPixels.coerceAtLeast(1)
                val ox = if (relativeToHost) inWindowX.toInt() else inWindowX.toInt()
                val oy = if (relativeToHost) inWindowY.toInt() else inWindowY.toInt()
                val dst = Rect(-ox, -oy, -ox + fallbackW, -oy + fallbackH)
                canvas.drawBitmap(blurred, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            }
        }

        val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = tintColor
        }
        canvas.drawRect(rectF, tintPaint)
        canvas.restoreToCount(save)

        val strokePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 1f, hostView.resources.displayMetrics
        ).coerceAtLeast(1f)
        rectF.inset(strokePx * 0.5f, strokePx * 0.5f)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = borderColor
            strokeWidth = strokePx
            if (borderBottomColor != borderColor) {
                shader = LinearGradient(
                    0f, rectF.top, 0f, rectF.bottom,
                    borderColor, borderBottomColor,
                    Shader.TileMode.CLAMP
                )
            }
        }
        canvas.drawRoundRect(rectF, radiusPx, radiusPx, borderPaint)
    }

    /**
     * Invalidate all visible glass children inside a scrolling container so their
     * window-locked GPU blur updates smoothly on every scroll frame.
     */
    private fun containsFrostedGlass(drawable: Drawable?): Boolean {
        if (drawable == null) return false
        if (drawable is MiuixFrostedGlassDrawable) return true
        if (drawable is android.graphics.drawable.DrawableWrapper) {
            return containsFrostedGlass(drawable.drawable)
        }
        if (drawable is android.graphics.drawable.LayerDrawable) {
            for (i in 0 until drawable.numberOfLayers) {
                if (containsFrostedGlass(drawable.getDrawable(i))) return true
            }
        }
        return false
    }

    private val composeGlassInvalidators = java.util.WeakHashMap<View, () -> Unit>()

    @JvmStatic
    fun registerComposeGlassInvalidator(view: View, onInvalidate: () -> Unit) {
        synchronized(composeGlassInvalidators) {
            composeGlassInvalidators[view] = onInvalidate
        }
    }

    @JvmStatic
    fun invalidateGlassChildren(parent: View) {
        if (containsFrostedGlass(parent.background)) {
            parent.invalidate()
        }
        val composeCallback = synchronized(composeGlassInvalidators) { composeGlassInvalidators[parent] }
        composeCallback?.invoke()
        if (parent is ViewGroup) {
            for (i in 0 until parent.childCount) {
                invalidateGlassChildren(parent.getChildAt(i))
            }
        }
    }

    internal fun invalidateMovedGlassChildren(view: View) {
        if (view.visibility != View.VISIBLE) return
        (view.background as? MiuixFrostedGlassDrawable)?.invalidateIfMoved()
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                invalidateMovedGlassChildren(view.getChildAt(i))
            }
        }
    }

    @JvmStatic
    fun refreshOnScroll(recyclerView: RecyclerView) {
        if (!ThemeConfig.isMiuixCustomBgActive(recyclerView.context) ||
            recyclerView.getTag(R.id.tag_miuix_glass_scroll) == true
        ) return
        recyclerView.setTag(R.id.tag_miuix_glass_scroll, true)
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dx != 0 || dy != 0) invalidateGlassChildren(rv)
            }
        })
    }

    private fun fastStackBlur(bitmap: Bitmap, radius: Int) {
        if (radius < 1) return
        val w = bitmap.width
        val h = bitmap.height
        val pix = IntArray(w * h)
        bitmap.getPixels(pix, 0, w, 0, 0, w, h)
        val wm = w - 1; val hm = h - 1; val wh = w * h; val div = radius + radius + 1
        val r = IntArray(wh); val g = IntArray(wh); val b = IntArray(wh)
        val vmin = IntArray(max(w, h))
        var divsum = (div + 1) shr 1; divsum *= divsum
        val dv = IntArray(256 * divsum) { it / divsum }
        val stack = Array(div) { IntArray(3) }; val r1 = radius + 1
        var yw = 0; var yi = 0
        for (y in 0 until h) {
            var rinsum = 0; var ginsum = 0; var binsum = 0
            var routsum = 0; var goutsum = 0; var boutsum = 0
            var rsum = 0; var gsum = 0; var bsum = 0
            for (i in -radius..radius) {
                val p = pix[yi + min(wm, max(i, 0))]
                val sir = stack[i + radius]
                sir[0] = (p and 0xff0000) shr 16; sir[1] = (p and 0x00ff00) shr 8; sir[2] = p and 0x0000ff
                val rbs = r1 - abs(i)
                rsum += sir[0] * rbs; gsum += sir[1] * rbs; bsum += sir[2] * rbs
                if (i > 0) { rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2] }
                else { routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2] }
            }
            var sp = radius
            for (x in 0 until w) {
                r[yi] = dv[rsum]; g[yi] = dv[gsum]; b[yi] = dv[bsum]
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                var sir = stack[(sp - radius + div) % div]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (y == 0) vmin[x] = min(x + radius + 1, wm)
                val p = pix[yw + vmin[x]]
                sir[0] = (p and 0xff0000) shr 16; sir[1] = (p and 0x00ff00) shr 8; sir[2] = p and 0x0000ff
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                sp = (sp + 1) % div; sir = stack[sp]
                routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                rinsum -= sir[0]; ginsum -= sir[1]; binsum -= sir[2]
                yi++
            }
            yw += w
        }
        for (x in 0 until w) {
            var rinsum = 0; var ginsum = 0; var binsum = 0
            var routsum = 0; var goutsum = 0; var boutsum = 0
            var rsum = 0; var gsum = 0; var bsum = 0
            var yp = -radius * w
            for (i in -radius..radius) {
                yi = max(0, yp) + x; val sir = stack[i + radius]
                sir[0] = r[yi]; sir[1] = g[yi]; sir[2] = b[yi]
                val rbs = r1 - abs(i)
                rsum += r[yi] * rbs; gsum += g[yi] * rbs; bsum += b[yi] * rbs
                if (i > 0) { rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2] }
                else { routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2] }
                if (i < hm) yp += w
            }
            yi = x; var sp = radius
            for (y in 0 until h) {
                pix[yi] = (0xff000000.toInt()) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                var sir = stack[(sp - radius + div) % div]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (x == 0) vmin[y] = min(y + r1, hm) * w
                val p = x + vmin[y]
                sir[0] = r[p]; sir[1] = g[p]; sir[2] = b[p]
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                sp = (sp + 1) % div; sir = stack[sp]
                routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                rinsum -= sir[0]; ginsum -= sir[1]; binsum -= sir[2]
                yi += w
            }
        }
        bitmap.setPixels(pix, 0, w, 0, 0, w, h)
    }
}
