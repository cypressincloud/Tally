package com.example.budgetapp.util

import android.content.Context
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/**
 * 全局「一键隐私遮罩」状态管理器：
 * - [featureEnabled] 由「设置 → 显示与交互 → 一键隐私遮罩」控制，默认关闭；
 * - [isMasked] 由五大主模块顶栏眼睛按钮一键切换，使用 Compose Snapshot State 驱动全应用实时生效。
 */
object PrivacyMaskManager {
    private const val PREFS_NAME = "app_prefs"
    private const val KEY_FEATURE_ENABLED = "privacy_mask_feature_enabled"
    private const val KEY_MASK_ACTIVE = "privacy_mask_active"

    const val MASK_TEXT = "****"

    @Volatile
    private var initialized = false

    var featureEnabled by mutableStateOf(false)
        private set

    var isMasked by mutableStateOf(false)
        private set

    @JvmStatic
    fun ensureInit(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val feat = sp.getBoolean(KEY_FEATURE_ENABLED, false)
            featureEnabled = feat
            isMasked = feat && sp.getBoolean(KEY_MASK_ACTIVE, false)
            initialized = true
        }
    }

    @JvmStatic
    fun isFeatureEnabled(context: Context): Boolean {
        ensureInit(context)
        return featureEnabled
    }

    @JvmStatic
    fun setFeatureEnabled(context: Context, enabled: Boolean) {
        ensureInit(context)
        featureEnabled = enabled
        val ed = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        ed.putBoolean(KEY_FEATURE_ENABLED, enabled)
        if (!enabled) {
            isMasked = false
            ed.putBoolean(KEY_MASK_ACTIVE, false)
        }
        ed.apply()
    }

    @JvmStatic
    fun toggleMasked(context: Context): Boolean {
        ensureInit(context)
        val next = !isMasked
        isMasked = next
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MASK_ACTIVE, next)
            .apply()
        return next
    }

    fun mask(raw: String): String = if (isMasked) MASK_TEXT else raw

    fun maskWithPrefix(prefix: String, raw: String): String =
        if (isMasked) "$prefix$MASK_TEXT" else raw

    /**
     * 顶栏区域静默双击隐私遮罩修饰符：无水波纹、无震动，仅在开启「一键隐私遮罩」开关时响应双击切换。
     */
    fun Modifier.privacyMaskDoubleTap(context: Context): Modifier =
        this.pointerInput(context) {
            detectTapGestures(
                onDoubleTap = {
                    if (isFeatureEnabled(context)) {
                        toggleMasked(context)
                    }
                }
            )
        }

    /** 24dp 1.8dp 描边眼睛图标（可见状态，与顶栏其他 Miuix 图标风格一致） */
    val EyeOpenIcon: ImageVector by lazy {
        ImageVector.Builder(
            name = "MiuixPrivacyEyeOpen",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            val stroke = SolidColor(Color.Black)
            path(
                stroke = stroke,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(2.5f, 12f)
                curveTo(4.8f, 7.6f, 8.2f, 5.5f, 12f, 5.5f)
                curveTo(15.8f, 5.5f, 19.2f, 7.6f, 21.5f, 12f)
                curveTo(19.2f, 16.4f, 15.8f, 18.5f, 12f, 18.5f)
                curveTo(8.2f, 18.5f, 4.8f, 16.4f, 2.5f, 12f)
                close()
            }
            path(
                stroke = stroke,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15f, 12f)
                arcTo(3f, 3f, 0f, true, true, 9f, 12f)
                arcTo(3f, 3f, 0f, true, true, 15f, 12f)
                close()
            }
        }.build()
    }

    /** 24dp 1.8dp 描边闭眼/斜杠图标（隐私遮罩已开启状态） */
    val EyeClosedIcon: ImageVector by lazy {
        ImageVector.Builder(
            name = "MiuixPrivacyEyeClosed",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            val stroke = SolidColor(Color.Black)
            path(
                stroke = stroke,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 3f)
                lineTo(21f, 21f)
            }
            path(
                stroke = stroke,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(10.6f, 5.7f)
                curveTo(11.1f, 5.57f, 11.55f, 5.5f, 12f, 5.5f)
                curveTo(15.8f, 5.5f, 19.2f, 7.6f, 21.5f, 12f)
                curveTo(20.6f, 13.7f, 19.4f, 15.1f, 18f, 16.2f)
                moveTo(14.5f, 18.1f)
                curveTo(13.7f, 18.37f, 12.86f, 18.5f, 12f, 18.5f)
                curveTo(8.2f, 18.5f, 4.8f, 16.4f, 2.5f, 12f)
                curveTo(3.55f, 10.0f, 4.95f, 8.45f, 6.6f, 7.35f)
            }
        }.build()
    }
}
