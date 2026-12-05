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
        node.setRenderEffect(
            RenderEffect.createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP)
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

            node.setPosition(0, 0, width, height)
            val recordingCanvas = node.beginRecording(width, height)
            try {
                recordingCanvas.translate(dx, dy)
                source.draw(recordingCanvas)
            } finally {
                node.endRecording()
            }
            canvas.drawRenderNode(node)
        } catch (_: Throwable) {
            // Gracefully fall back to translucent glass fill drawn by Compose overlay
        } finally {
            isCapturing = false
        }
    }
}
