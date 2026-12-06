package com.example.budgetapp.miuix

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.util.Log
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi
import com.example.budgetapp.R

/**
 * Miuix / Haze style progressive top-bar blur.
 *
 * Mirrors `Modifier.hazeEffect { blurRadius = 25.dp; progressive = verticalGradient(1f -> 0f) }`
 * + `HazeTint(background, alpha)` used by the Miuix Compose TopAppBar:
 *  1. content behind the bar is captured and blurred by the GPU (25dp),
 *  2. tinted with the background colour,
 *  3. revealed through a vertical gradient mask (fully blurred at the top, sharp at the bottom),
 *  4. all of it faded in with the scroll progress.
 */
class MiuixTopBarBlurView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var blurSourceView: View? = null
    private var blurRadiusPx: Float = 25f
    private var fadeScrollDistancePx: Float = 48f
    private var baseSurfaceColor: Int = Color.parseColor("#F7F7F7")
    private var customBgMode: Boolean = false
    private var scrollProgressProvider: (() -> Float)? = null
    private var isCapturing: Boolean = false
    private val myLocation = IntArray(2)
    private val sourceLocation = IntArray(2)
    private val bgLocation = IntArray(2)

    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tintPaint = Paint()
    private val maskPaint = Paint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }

    private val renderNode: RenderNode? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RenderNode("MiuixHazeTopBarBlur")
        } else {
            null
        }

    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        if (visibility == VISIBLE && isAttachedToWindow && blurSourceView != null) {
            invalidate()
        }
        true
    }

    init {
        setWillNotDraw(false)
    }

    fun bind(
        source: View,
        surfaceColor: Int,
        blurRadiusDp: Float = 25f,
        customBgMode: Boolean = false,
        scrollProgressProvider: (() -> Float)? = null
    ) {
        detachListener()
        blurSourceView = source
        baseSurfaceColor = surfaceColor
        this.customBgMode = customBgMode
        this.scrollProgressProvider = scrollProgressProvider
        val density = resources.displayMetrics.density
        blurRadiusPx = blurRadiusDp * density
        fadeScrollDistancePx = 28f * density
        if (scrollProgressProvider == null && source.viewTreeObserver.isAlive) {
            source.viewTreeObserver.addOnScrollChangedListener {
                if (isAttachedToWindow) invalidate()
            }
        }
        attachListener()
        updateEffects(width, height)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateEffects(w, h)
    }

    private fun resolveTintAlpha(): Float {
        if (!customBgMode) return 0.67f
        val isDark = androidx.core.graphics.ColorUtils.calculateLuminance(baseSurfaceColor) < 0.5
        return if (isDark) 0.30f else 0.36f
    }

    private fun updateEffects(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val rgb = baseSurfaceColor and 0x00FFFFFF

        // Vertical gradient mask: 1f (top) -> 0f (bottom), eased like Haze's verticalGradient
        maskPaint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(
                0xFF000000.toInt(),
                0xFF000000.toInt(),
                0xE6000000.toInt(),
                0x8C000000.toInt(),
                0x33000000.toInt(),
                0x00000000
            ),
            floatArrayOf(0f, 0.45f, 0.65f, 0.82f, 0.93f, 1f),
            Shader.TileMode.CLAMP
        )
        tintPaint.color = (((resolveTintAlpha() * 255f).toInt().coerceIn(0, 255)) shl 24) or rgb

        // Fallback scrim for devices without RenderEffect (API < 31)
        val topA = (resolveTintAlpha() * 255f).toInt().coerceIn(0, 255)
        scrimPaint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf((topA shl 24) or rgb, ((topA * 0.6f).toInt() shl 24) or rgb, 0x00000000),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            applyBlurEffect()
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun applyBlurEffect() {
        renderNode?.setRenderEffect(
            RenderEffect.createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP)
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attachListener()
    }

    override fun onDetachedFromWindow() {
        detachListener()
        super.onDetachedFromWindow()
    }

    private fun attachListener() {
        val src = blurSourceView ?: return
        if (src.viewTreeObserver.isAlive) {
            src.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
            src.viewTreeObserver.addOnPreDrawListener(preDrawListener)
        }
    }

    private fun detachListener() {
        val src = blurSourceView ?: return
        if (src.viewTreeObserver.isAlive) {
            src.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val source = blurSourceView ?: return

        val scrollProgress = (scrollProgressProvider?.invoke()
            ?: (source.scrollY / fadeScrollDistancePx)).coerceIn(0f, 1f)
        if (scrollProgress <= 0.005f) return

        val node = renderNode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            canvas.isHardwareAccelerated &&
            node != null &&
            !isCapturing
        ) {
            isCapturing = true
            try {
                val drawTarget: View = if (
                    (source is android.widget.ScrollView || source is androidx.core.widget.NestedScrollView) &&
                    source is android.view.ViewGroup &&
                    source.childCount > 0
                ) {
                    source.getChildAt(0)
                } else {
                    source
                }

                getLocationInWindow(myLocation)
                drawTarget.getLocationInWindow(sourceLocation)
                val dx = (sourceLocation[0] - myLocation[0]).toFloat()
                val dy = (sourceLocation[1] - myLocation[1]).toFloat()

                node.setPosition(0, 0, width, height)
                val rec = node.beginRecording(width, height)
                try {
                    var bgDrawn = false
                    if (customBgMode) {
                        val bgHost = rootView?.findViewWithTag<View>("miuix_wallpaper_host")
                            ?: rootView?.findViewById<View>(R.id.root_layout)
                            ?: rootView?.findViewById<View>(R.id.ai_chat_root)
                        val bgDrawable = bgHost?.background
                        if (bgHost != null && bgDrawable != null && bgHost.width > 0 && bgHost.height > 0) {
                            bgHost.getLocationInWindow(bgLocation)
                            val save = rec.save()
                            rec.translate(
                                (bgLocation[0] - myLocation[0]).toFloat(),
                                (bgLocation[1] - myLocation[1]).toFloat()
                            )
                            bgDrawable.setBounds(0, 0, bgHost.width, bgHost.height)
                            bgDrawable.draw(rec)
                            rec.restoreToCount(save)
                            bgDrawn = true
                        }
                    }
                    if (!bgDrawn) rec.drawColor(baseSurfaceColor)
                    rec.translate(dx, dy)
                    drawTarget.draw(rec)
                } finally {
                    node.endRecording()
                }

                // Blurred content + background tint, revealed through the progressive gradient mask,
                // faded in with scroll progress (Haze: alpha = scrollProgress).
                val layer = canvas.saveLayerAlpha(
                    0f, 0f, width.toFloat(), height.toFloat(),
                    (scrollProgress * 255f).toInt().coerceIn(0, 255)
                )
                canvas.drawRenderNode(node)
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), tintPaint)
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), maskPaint)
                canvas.restoreToCount(layer)
            } catch (t: Throwable) {
                Log.e("TopBarBlur", "draw failed", t)
            } finally {
                isCapturing = false
            }
            return
        }

        scrimPaint.alpha = (scrollProgress * 255f).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)
    }
}

/**
 * Always-on naturally feathered status-bar frosted blur overlay for Miuix custom background mode.
 * Blurs the live wallpaper behind the status bar and feathers smoothly downward into the header
 * so status-bar icons stay legible with zero hard horizontal edge.
 */
class MiuixStatusBarBlurView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var wallpaperHost: View? = null
    private var tintColor: Int = Color.BLACK
    private var blurRadiusPx: Float = 36f
    private var isCapturing: Boolean = false
    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val myLoc = IntArray(2)
    private val bgLoc = IntArray(2)

    private val renderNode: RenderNode? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RenderNode("MiuixStatusBarBlur")
        } else {
            null
        }

    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        if (visibility == VISIBLE && isAttachedToWindow && wallpaperHost != null) {
            invalidate()
        }
        true
    }

    init {
        setWillNotDraw(false)
        isClickable = false
        isFocusable = false
    }

    fun bind(host: View, surfaceColor: Int, blurRadiusDp: Float = 18f) {
        detachListener()
        wallpaperHost = host
        tintColor = surfaceColor
        blurRadiusPx = blurRadiusDp * resources.displayMetrics.density
        attachListener()
        updateEffects(width, height)
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attachListener()
    }

    override fun onDetachedFromWindow() {
        detachListener()
        super.onDetachedFromWindow()
    }

    private fun attachListener() {
        val h = wallpaperHost ?: return
        if (h.viewTreeObserver.isAlive) {
            h.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
            h.viewTreeObserver.addOnPreDrawListener(preDrawListener)
        }
    }

    private fun detachListener() {
        val h = wallpaperHost ?: return
        if (h.viewTreeObserver.isAlive) {
            h.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateEffects(w, h)
    }

    private fun updateEffects(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val rgb = tintColor and 0x00FFFFFF
        val c0 = (0x44 shl 24) or rgb
        val c1 = (0x20 shl 24) or rgb
        val c2 = 0x00000000
        scrimPaint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(c0, c1, c2),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val node = renderNode ?: return
            val gpuBlur = RenderEffect.createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP)
            try {
                val shader = RuntimeShader(STATUS_FEATHER_AGSL).apply {
                    setFloatUniform("uHeight", h.toFloat())
                }
                val feather = RenderEffect.createRuntimeShaderEffect(shader, "uInput")
                node.setRenderEffect(RenderEffect.createChainEffect(feather, gpuBlur))
            } catch (_: Throwable) {
                node.setRenderEffect(gpuBlur)
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            renderNode?.setRenderEffect(
                RenderEffect.createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP)
            )
        }
    }

    private fun isDescendantOf(ancestor: View): Boolean {
        var p = parent
        while (p is View) {
            if (p === ancestor) return true
            p = p.parent
        }
        return false
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val host = wallpaperHost ?: return
        if (host.width <= 0 || host.height <= 0) return

        val node = renderNode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            canvas.isHardwareAccelerated &&
            node != null &&
            !isCapturing
        ) {
            isCapturing = true
            try {
                getLocationInWindow(myLoc)
                host.getLocationInWindow(bgLoc)
                val dx = (bgLoc[0] - myLoc[0]).toFloat()
                val dy = (bgLoc[1] - myLoc[1]).toFloat()

                node.setPosition(0, 0, width, height)
                val rec = node.beginRecording(width, height)
                try {
                    rec.translate(dx, dy)
                    if (this === host || isDescendantOf(host)) {
                        host.background?.let { bg ->
                            bg.setBounds(0, 0, host.width, host.height)
                            bg.draw(rec)
                        }
                    } else {
                        host.draw(rec)
                    }
                } finally {
                    node.endRecording()
                }
                canvas.drawRenderNode(node)
            } catch (_: Throwable) {
            } finally {
                isCapturing = false
            }
        }

        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)
    }

    companion object {
        private const val STATUS_FEATHER_AGSL = """
            uniform shader uInput;
            uniform float uHeight;

            half4 main(float2 coord) {
                half4 c = uInput.eval(coord);
                float t = clamp(coord.y / max(uHeight, 1.0), 0.0, 1.0);
                float alpha = 1.0 - smoothstep(0.28, 1.0, t);
                return c * half(alpha);
            }
        """
    }
}
