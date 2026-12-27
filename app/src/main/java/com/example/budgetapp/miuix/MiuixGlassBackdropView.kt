package com.example.budgetapp.miuix

import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi

/**
 * Hardware-accelerated live frosted-glass backdrop view (Android 12+ RenderNode + RenderEffect).
 * Captures the underlying [blurSourceView] in real time and renders a clipped blurred capsule behind
 * the HyperOS-style floating navigation bar.
 */
class MiuixGlassBackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var blurSourceView: View? = null
    private var blurRadiusPx: Float = 42f
    private var isCapturing: Boolean = false
    private val myLocation = IntArray(2)
    private val sourceLocation = IntArray(2)

    companion object {
        // 0.375x 降采样录制 + 同比缩放高斯半径：视觉观感一致，但 GPU 像素填充开销直降 ~86%
        private const val DOWNSAMPLE_SCALE = 0.375f
    }

    private val renderNode: RenderNode? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RenderNode("MiuixGlassBackdrop")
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
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val r = view.height / 2f
                outline.setRoundRect(0, 0, view.width, view.height, r)
            }
        }
    }

    fun bindBlurSource(source: View, blurRadiusDp: Float = 22f) {
        detachPreDrawListener()
        blurSourceView = source
        blurRadiusPx = blurRadiusDp * resources.displayMetrics.density
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            applyRenderEffect()
        }
        attachPreDrawListener()
        invalidate()
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun applyRenderEffect() {
        val node = renderNode ?: return
        val scaledRadius = (blurRadiusPx * DOWNSAMPLE_SCALE).coerceAtLeast(1f)
        node.setRenderEffect(
            RenderEffect.createBlurEffect(scaledRadius, scaledRadius, Shader.TileMode.CLAMP)
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attachPreDrawListener()
    }

    override fun onDetachedFromWindow() {
        detachPreDrawListener()
        super.onDetachedFromWindow()
    }

    private fun attachPreDrawListener() {
        val src = blurSourceView ?: return
        if (src.viewTreeObserver.isAlive) {
            src.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
            src.viewTreeObserver.addOnPreDrawListener(preDrawListener)
        }
    }

    private fun detachPreDrawListener() {
        val src = blurSourceView ?: return
        if (src.viewTreeObserver.isAlive) {
            src.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !canvas.isHardwareAccelerated) {
            return
        }
        val source = blurSourceView ?: return
        val node = renderNode ?: return
        if (isCapturing || width <= 0 || height <= 0) return

        isCapturing = true
        try {
            getLocationInWindow(myLocation)
            source.getLocationInWindow(sourceLocation)
            val dx = (sourceLocation[0] - myLocation[0]).toFloat()
            val dy = (sourceLocation[1] - myLocation[1]).toFloat()

            val scaledW = (width * DOWNSAMPLE_SCALE).toInt().coerceAtLeast(1)
            val scaledH = (height * DOWNSAMPLE_SCALE).toInt().coerceAtLeast(1)
            node.setPosition(0, 0, scaledW, scaledH)
            val recordingCanvas = node.beginRecording(scaledW, scaledH)
            try {
                recordingCanvas.scale(DOWNSAMPLE_SCALE, DOWNSAMPLE_SCALE)
                recordingCanvas.translate(dx, dy)
                source.draw(recordingCanvas)
            } finally {
                node.endRecording()
            }
            val saveCount = canvas.save()
            canvas.scale(width.toFloat() / scaledW.toFloat(), height.toFloat() / scaledH.toFloat())
            canvas.drawRenderNode(node)
            canvas.restoreToCount(saveCount)
        } catch (_: Throwable) {
            // Gracefully fall back to translucent glass fill drawn by Compose overlay
        } finally {
            isCapturing = false
        }
    }
}
