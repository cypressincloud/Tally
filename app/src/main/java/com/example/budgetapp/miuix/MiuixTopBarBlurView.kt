package com.example.budgetapp.miuix

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi
import com.example.budgetapp.R

/**
 * Miuix / HyperOS silky progressive gradient blur header backdrop.
 *
 * Uses Android's hardware GPU Gaussian blur ([RenderEffect.createBlurEffect]) chained with an
 * AGSL vertical feather shader on Android 13+ for ultra-smooth, zero-banding frosted glass,
 * dynamically fading in with [blurSourceView]'s scrollY so top content is never obscured at rest.
 */
class MiuixTopBarBlurView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var blurSourceView: View? = null
    private var blurRadiusPx: Float = 48f
    private var fadeScrollDistancePx: Float = 48f
    private var baseSurfaceColor: Int = Color.parseColor("#F7F7F7")
    private var customBgMode: Boolean = false
    private var scrollProgressProvider: (() -> Float)? = null
    private var isCapturing: Boolean = false
    private val myLocation = IntArray(2)
    private val sourceLocation = IntArray(2)
    private val bgLocation = IntArray(2)

    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val renderNode: RenderNode? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RenderNode("MiuixSilkyTopBarBlur")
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
        blurRadiusDp: Float = 22f,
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
        updateEffectsAndShaders(width, height)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateEffectsAndShaders(w, h)
    }

    private fun updateEffectsAndShaders(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return

        // Seamless status-bar tint: opaque-feathered in standard mode, sheer frosted in custom-bg mode
        val rgb = baseSurfaceColor and 0x00FFFFFF
        val c0 = ((if (customBgMode) 0x5A else 0xFF) shl 24) or rgb
        val c1 = ((if (customBgMode) 0x36 else 0xB8) shl 24) or rgb
        val c2 = ((if (customBgMode) 0x10 else 0x44) shl 24) or rgb
        val c3 = 0x00000000
        scrimPaint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(c0, c1, c2, c3),
            floatArrayOf(0f, 0.28f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            applySilkyFeatheredBlur(h.toFloat())
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            renderNode?.setRenderEffect(
                RenderEffect.createBlurEffect(
                    blurRadiusPx,
                    blurRadiusPx,
                    Shader.TileMode.CLAMP
                )
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun applySilkyFeatheredBlur(heightPx: Float) {
        val node = renderNode ?: return
        val gpuBlur = RenderEffect.createBlurEffect(
            blurRadiusPx,
            blurRadiusPx,
            Shader.TileMode.CLAMP
        )
        try {
            val featherShader = RuntimeShader(FEATHER_MASK_AGSL).apply {
                setFloatUniform("uHeight", heightPx)
            }
            val featherEffect = RenderEffect.createRuntimeShaderEffect(featherShader, "uInput")
            node.setRenderEffect(RenderEffect.createChainEffect(featherEffect, gpuBlur))
        } catch (_: Throwable) {
            node.setRenderEffect(gpuBlur)
        }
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

        // Fade smoothly based on scroll position: completely clear when scrolled back to top
        val scrollProgress = (scrollProgressProvider?.invoke()
            ?: (source.scrollY / fadeScrollDistancePx)).coerceIn(0f, 1f)
        if (scrollProgress <= 0.005f) {
            return
        }

        val node = renderNode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            canvas.isHardwareAccelerated &&
            node != null &&
            !isCapturing
        ) {
            isCapturing = true
            try {
                getLocationInWindow(myLocation)
                source.getLocationInWindow(sourceLocation)
                val dx = (sourceLocation[0] - myLocation[0] - source.scrollX).toFloat()
                val dy = (sourceLocation[1] - myLocation[1] - source.scrollY).toFloat()

                node.setPosition(0, 0, width, height)
                node.alpha = scrollProgress
                val recordingCanvas = node.beginRecording(width, height)
                try {
                    if (customBgMode) {
                        val bgHost = rootView?.findViewById<View>(R.id.root_layout)
                        val bgDrawable = bgHost?.background
                        if (bgHost != null && bgDrawable != null && bgHost.width > 0 && bgHost.height > 0) {
                            bgHost.getLocationInWindow(bgLocation)
                            val bgSave = recordingCanvas.save()
                            recordingCanvas.translate(
                                (bgLocation[0] - myLocation[0]).toFloat(),
                                (bgLocation[1] - myLocation[1]).toFloat()
                            )
                            bgDrawable.setBounds(0, 0, bgHost.width, bgHost.height)
                            bgDrawable.draw(recordingCanvas)
                            recordingCanvas.restoreToCount(bgSave)
                        } else {
                            recordingCanvas.drawColor(baseSurfaceColor)
                        }
                    } else {
                        recordingCanvas.drawColor(baseSurfaceColor)
                    }
                    recordingCanvas.translate(dx, dy)
                    source.draw(recordingCanvas)
                } finally {
                    node.endRecording()
                }

                canvas.drawRenderNode(node)
            } catch (_: Throwable) {
            } finally {
                isCapturing = false
            }
        }

        scrimPaint.alpha = (scrollProgress * 255f).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)
    }

    companion object {
        // Smooth vertical feathering applied AFTER Skia's multi-pass GPU Gaussian blur
        private const val FEATHER_MASK_AGSL = """
            uniform shader uInput;
            uniform float uHeight;

            half4 main(float2 coord) {
                half4 c = uInput.eval(coord);
                float t = clamp(coord.y / max(uHeight, 1.0), 0.0, 1.0);
                float alpha = 1.0 - smoothstep(0.48, 1.0, t);
                return c * half(alpha);
            }
        """

        private const val STATUS_BAR_FEATHER_AGSL = """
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
                    host.draw(rec)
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
