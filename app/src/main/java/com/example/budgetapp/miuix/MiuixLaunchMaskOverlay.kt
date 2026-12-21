package com.example.budgetapp.miuix

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import com.example.budgetapp.R
import com.example.budgetapp.util.ThemeConfig
import kotlin.math.hypot

/**
 * 零跳变冷启动遮罩动画：
 * - Android 12+ 直接原地操作系统的 SplashScreenView 与真实 iconView（不替换、不重绘图标），
 *   在第 0 帧 100% 杜绝 HyperOS 系统启动图标的尺寸/坐标跳变；
 * - 在 SplashScreenView 底层 (index 0) 插入纯正圆揭幕层，真实 iconView 在上层走硬件 RenderNode 缩放：
 *   柔和微缩 (1.0 -> 0.93) -> 顺势轻弹放大渐隐 -> 背后正圆丝滑揭开主界面 -> 结束后移除 SplashScreenView。
 */
object MiuixLaunchMaskHelper {
    const val PREF_KEY_LAUNCH_ANIM = "launch_mask_anim_enabled"
    private const val LIGHT_MASK_COLOR = 0xFF1677FF.toInt()
    private const val DARK_MASK_COLOR = 0xFF000000.toInt()

    @Volatile
    private var hasPlayedInProcess = false

    @JvmStatic
    fun isEnabled(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getBoolean(PREF_KEY_LAUNCH_ANIM, true)
    }

    @JvmStatic
    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean(PREF_KEY_LAUNCH_ANIM, enabled)
            .apply()
    }

    @JvmStatic
    fun installOnColdStart(
        activity: Activity,
        isColdStart: Boolean,
        isDirectQuickAction: Boolean
    ) {
        if (!isColdStart || hasPlayedInProcess || isDirectQuickAction || !isEnabled(activity)) {
            return
        }
        hasPlayedInProcess = true

        val isDark = ThemeConfig.isMiuixEffectiveDark(activity)
        val maskColor = if (isDark) DARK_MASK_COLOR else LIGHT_MASK_COLOR

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                activity.splashScreen.setOnExitAnimationListener { splashScreenView ->
                    if (activity.isFinishing || activity.isDestroyed) {
                        splashScreenView.remove()
                        return@setOnExitAnimationListener
                    }

                    val iconView = splashScreenView.iconView
                    val dm = activity.resources.displayMetrics
                    var cx = splashScreenView.width.takeIf { it > 0 }?.times(0.5f) ?: (dm.widthPixels * 0.5f)
                    var cy = splashScreenView.height.takeIf { it > 0 }?.times(0.5f) ?: (dm.heightPixels * 0.5f)
                    if (iconView != null && iconView.width > 0 && iconView.height > 0) {
                        cx = iconView.x + iconView.width * 0.5f
                        cy = iconView.y + iconView.height * 0.5f
                    }

                    // 直接在 SplashScreenView 底层插入正圆揭幕画布，保留系统真实 iconView 在顶层零跳变动画
                    val backdropMask = CircularMaskBackdropView(activity, maskColor, cx, cy)
                    splashScreenView.addView(
                        backdropMask,
                        0,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                    splashScreenView.setBackgroundColor(Color.TRANSPARENT)

                    val contentRoot = activity.findViewById<View>(R.id.root_layout)
                    // 顺延 1 个 VSync 待首帧落盘后开播，保证全程满帧丝滑
                    splashScreenView.postOnAnimation {
                        playUnifiedReveal(
                            iconView = iconView,
                            backdropMask = backdropMask,
                            contentRoot = contentRoot,
                            onFinished = {
                                try {
                                    splashScreenView.remove()
                                } catch (_: Throwable) {
                                }
                            }
                        )
                    }
                }
                return
            } catch (_: Throwable) {
            }
        }

        // Android 11 及以下兜底：整屏正圆揭幕
        val decor = activity.window?.decorView as? ViewGroup ?: return
        val dm = activity.resources.displayMetrics
        val backdropMask = CircularMaskBackdropView(
            activity, maskColor, dm.widthPixels * 0.5f, dm.heightPixels * 0.5f
        )
        decor.addView(
            backdropMask,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        backdropMask.postOnAnimation {
            val contentRoot = activity.findViewById<View>(R.id.root_layout)
            playUnifiedReveal(
                iconView = null,
                backdropMask = backdropMask,
                contentRoot = contentRoot,
                onFinished = { decor.removeView(backdropMask) }
            )
        }
    }

    private fun playUnifiedReveal(
        iconView: View?,
        backdropMask: CircularMaskBackdropView,
        contentRoot: View?,
        onFinished: () -> Unit
    ) {
        val revealEase = PathInterpolator(0.32f, 0.0f, 0.14f, 1.0f)

        contentRoot?.let {
            it.scaleX = 0.975f
            it.scaleY = 0.975f
        }

        // 单条标准三次 Anticipate 弹性曲线 u(p)=p²*(2.1p-1.1)：
        // 0->0.35 柔和轻收至 0.94x（初速度为 0、真实 iconView 硬件缩放零跳变），
        // 0.35->1.0 顺势弹出放大至 1.85x 并柔和淡出，同时底层正圆视窗丝滑扩散揭开主界面
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 450L
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val p = anim.animatedValue as Float
                val u = p * p * (2.1f * p - 1.1f)
                val iconScale = 1f + 0.85f * u

                iconView?.let { iv ->
                    iv.scaleX = iconScale
                    iv.scaleY = iconScale
                }

                if (p < 0.34f) {
                    backdropMask.setProgress(0f, 1f)
                    iconView?.alpha = 1f
                } else {
                    val rp = ((p - 0.34f) / 0.66f).coerceIn(0f, 1f)
                    val eased = revealEase.getInterpolation(rp)
                    val maskAlpha = if (rp < 0.86f) 1f else (1f - (rp - 0.86f) / 0.14f).coerceIn(0f, 1f)
                    backdropMask.setProgress(eased, maskAlpha)
                    iconView?.alpha = (1f - ((rp - 0.06f) / 0.45f)).coerceIn(0f, 1f)

                    contentRoot?.let { root ->
                        val cs = 0.975f + 0.025f * eased
                        root.scaleX = cs
                        root.scaleY = cs
                    }
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    contentRoot?.let { root ->
                        root.scaleX = 1f
                        root.scaleY = 1f
                    }
                    onFinished()
                }

                override fun onAnimationCancel(animation: Animator) {
                    contentRoot?.let { root ->
                        root.scaleX = 1f
                        root.scaleY = 1f
                    }
                    onFinished()
                }
            })
            start()
        }
    }
}

private class CircularMaskBackdropView(
    context: Context,
    maskColor: Int,
    private val centerX: Float,
    private val centerY: Float
) : View(context) {

    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = maskColor
        style = Paint.Style.FILL
    }

    private val clearCirclePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.TRANSPARENT
        style = Paint.Style.FILL
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }

    private var revealFraction = 0f
    private var maskAlpha = 1f

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun setProgress(reveal: Float, alpha: Float) {
        if (revealFraction != reveal || maskAlpha != alpha) {
            revealFraction = reveal
            maskAlpha = alpha
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cx = if (centerX > 0f) centerX else w * 0.5f
        val cy = if (centerY > 0f) centerY else h * 0.5f

        val saved = canvas.saveLayer(0f, 0f, w, h, null)
        maskPaint.alpha = (maskAlpha * 255f).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 0f, w, h, maskPaint)

        if (revealFraction > 0.001f) {
            val maxR = hypot(maxOf(cx, w - cx).toDouble(), maxOf(cy, h - cy).toDouble()).toFloat() * 1.04f
            canvas.drawCircle(cx, cy, maxR * revealFraction, clearCirclePaint)
        }
        canvas.restoreToCount(saved)
    }
}
