package com.example.budgetapp.miuix

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.example.budgetapp.R
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import java.text.DecimalFormat
import kotlin.math.abs
import kotlin.math.max

/**
 * 将项目内所有 Spinner 下拉框（控制中心磁贴 / 无障碍 / AI 悬浮窗及全部弹窗）统一为周期记账同款 Miuix SuperDropdown 浮层：
 * - 22dp 圆角卡片（自定义壁纸模式自动玻璃质感 + 细描边）
 * - 内容自适应宽度 + 左右边缘智能对齐（左侧控件左对齐、右侧控件右对齐，贴底悬浮窗自动向上弹出）
 * - 资产项采用「左图标与名称 + 右弱化余额 + 选中 ✓」分栏排布，层次清晰不挤占
 * - 48dp 舒展行高 + 14dp 选中态主色圆角高亮胶囊 + 锚点缩放淡入动效
 */
object MiuixDropdownPopupHelper {

    @SuppressLint("ClickableViewAccessibility")
    @JvmStatic
    fun attach(spinner: Spinner?) {
        if (spinner == null) return
        val touchSlop = ViewConfiguration.get(spinner.context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var moved = false

        spinner.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    moved = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) {
                        moved = true
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved && v.isEnabled) {
                        HapticUtils.tap(v, HapticUtils.Scope.BUTTON_ACTION)
                        show(spinner)
                    }
                    true
                }

                else -> true
            }
        }
    }

    @JvmStatic
    fun show(spinner: Spinner) {
        val adapter = spinner.adapter ?: return
        val count = adapter.count
        if (count <= 0) return

        val context = spinner.context
        val density = context.resources.displayMetrics.density
        val scaledDensity = context.resources.displayMetrics.scaledDensity
        val screenWidth = context.resources.displayMetrics.widthPixels
        val screenHeight = context.resources.displayMetrics.heightPixels
        fun dp(v: Int): Int = (v * density + 0.5f).toInt()

        val isMiuix = ThemeConfig.isMiuixMode(context)
        val palette = if (isMiuix) MiuixViewStyler.resolvePalette(context) else null
        val isDark = palette?.isDark ?: ((context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES)
        val isCustomBg = palette?.isCustomBgActive == true

        val primaryColor = palette?.primary ?: ContextCompat.getColor(context, R.color.app_blue)
        val cardBgColor = if (palette != null) {
            if (isCustomBg) {
                ColorUtils.setAlphaComponent(palette.cardSurface, if (isDark) 232 else 244)
            } else {
                palette.cardSurface
            }
        } else {
            ContextCompat.getColor(context, R.color.app_background)
        }
        val textPrimary = palette?.onSurface ?: ContextCompat.getColor(context, R.color.text_primary)
        val textSecondary = palette?.onSurfaceSecondary ?: Color.parseColor("#888888")
        val selectedRowBg = ColorUtils.setAlphaComponent(primaryColor, if (isDark) 52 else 28)
        val rippleColor = ColorUtils.setAlphaComponent(textPrimary, if (isDark) 26 else 18)
        val strokeColor = if (isCustomBg && palette != null) {
            palette.glassBorderColor
        } else {
            palette?.outline ?: ColorUtils.setAlphaComponent(textPrimary, 24)
        }

        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val isCurrencyEnabled = prefs.getBoolean("enable_currency", false)
        val decimalFormat = DecimalFormat("#,##0.00")
        val selectedPos = spinner.selectedItemPosition

        // 预测量最长选项宽度，让弹窗宽度自然贴合内容（账本紧凑、资产舒展）
        val titlePaint = Paint().apply {
            textSize = 14.5f * scaledDensity
            typeface = Typeface.DEFAULT_BOLD
        }
        val subPaint = Paint().apply {
            textSize = 12.5f * scaledDensity
        }
        var measuredMaxRowWidth = 0f
        for (i in 0 until count) {
            val item = adapter.getItem(i)
            val rowW = if (item is AssetAccount) {
                val nameW = titlePaint.measureText(item.name ?: "不关联资产")
                val iconW = if (!item.svgIcon.isNullOrEmpty()) dp(28).toFloat() else 0f
                val balW = if (item.id != 0) {
                    val sym = if (isCurrencyEnabled && !item.currencySymbol.isNullOrEmpty()) item.currencySymbol else ""
                    subPaint.measureText("$sym${decimalFormat.format(item.amount)}") + dp(14)
                } else 0f
                iconW + nameW + balW + dp(66)
            } else {
                titlePaint.measureText(item?.toString()?.trim().orEmpty()) + dp(66)
            }
            if (rowW > measuredMaxRowWidth) measuredMaxRowWidth = rowW
        }

        val minWidthPx = max(spinner.width, dp(164))
        val maxWidthPx = (screenWidth - dp(32)).coerceAtMost(dp(300)).coerceAtLeast(minWidthPx)
        val finalWidth = measuredMaxRowWidth.toInt().coerceIn(minWidthPx, maxWidthPx)

        // 外层圆角浮层卡片（对齐 Miuix SuperDropdown）
        val cardRadius = dp(22).toFloat()
        val card = CardView(context).apply {
            radius = cardRadius
            cardElevation = dp(12).toFloat()
            setCardBackgroundColor(Color.TRANSPARENT)
            useCompatPadding = false
        }

        val innerWrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = cardRadius
                setColor(cardBgColor)
                setStroke(dp(1), strokeColor)
            }
        }

        val listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(7), dp(7), dp(7), dp(7))
        }

        lateinit var popupWindow: PopupWindow

        for (i in 0 until count) {
            val item = adapter.getItem(i)
            val isSelected = i == selectedPos

            val rowShape = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14).toFloat()
                setColor(if (isSelected) selectedRowBg else Color.TRANSPARENT)
            }
            val maskShape = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14).toFloat()
                setColor(Color.WHITE)
            }

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, dp(14), 0)
                background = RippleDrawable(ColorStateList.valueOf(rippleColor), rowShape, maskShape)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(48)
                ).apply {
                    if (i > 0) topMargin = dp(2)
                }
                setOnClickListener { v ->
                    HapticUtils.tap(v, HapticUtils.Scope.TAB_FILTER)
                    spinner.setSelection(i)
                    popupWindow.dismiss()
                }
            }

            if (item is AssetAccount) {
                if (!item.svgIcon.isNullOrEmpty()) {
                    val ivIcon = ImageView(context).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                            marginEnd = dp(10)
                        }
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }
                    AssetIconHelper.bindSvgIcon(ivIcon, item.svgIcon)
                    if (ivIcon.visibility == View.VISIBLE) {
                        row.addView(ivIcon)
                    }
                }

                val tvName = TextView(context).apply {
                    text = item.name ?: "不关联资产"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(if (isSelected) primaryColor else textPrimary)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                row.addView(tvName)

                if (item.id != 0) {
                    val sym = if (isCurrencyEnabled && !item.currencySymbol.isNullOrEmpty()) item.currencySymbol else ""
                    val tvBalance = TextView(context).apply {
                        text = "$sym${decimalFormat.format(item.amount)}"
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                        setTextColor(if (isSelected) ColorUtils.setAlphaComponent(primaryColor, 200) else textSecondary)
                        maxLines = 1
                        setPadding(dp(10), 0, 0, 0)
                    }
                    row.addView(tvBalance)
                }
            } else {
                val tvLabel = TextView(context).apply {
                    text = item?.toString()?.trim().orEmpty()
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(if (isSelected) primaryColor else textPrimary)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                row.addView(tvLabel)
            }

            if (isSelected) {
                val tvCheck = TextView(context).apply {
                    text = "✓"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(primaryColor)
                    setPadding(dp(8), 0, 0, 0)
                }
                row.addView(tvCheck)
            }

            listContainer.addView(row)
        }

        val maxHeightPx = dp(296)
        val scrollView = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(
                listContainer,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }

        val estimatedHeight = dp(14) + count * dp(50)
        val finalHeight = estimatedHeight.coerceAtMost(maxHeightPx)

        innerWrapper.addView(
            scrollView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, finalHeight)
        )
        card.addView(
            innerWrapper,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        popupWindow = PopupWindow(card, finalWidth, ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            isOutsideTouchable = true
            isFocusable = true
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            elevation = dp(14).toFloat()
        }

        // 智能定位：
        // - 纵向：下方够高则向下展开，否则向上展开（贴底悬浮窗干净向上弹出）
        // - 横向：触发器在左半屏则左对齐，在右半屏则右对齐（贴合触发按钮边缘）
        val loc = IntArray(2)
        spinner.getLocationOnScreen(loc)
        val anchorX = loc[0]
        val anchorY = loc[1]
        val anchorCenterX = anchorX + spinner.width / 2
        val alignRight = anchorCenterX > screenWidth / 2

        val spaceBelow = screenHeight - (anchorY + spinner.height)
        val gap = dp(6)
        val showAbove = spaceBelow < finalHeight + dp(24) && anchorY > finalHeight + dp(24)

        val rawX = if (alignRight) (anchorX + spinner.width - finalWidth) else anchorX
        val x = rawX.coerceIn(dp(12), (screenWidth - finalWidth - dp(12)).coerceAtLeast(dp(12)))
        val y = if (showAbove) {
            (anchorY - finalHeight - gap).coerceAtLeast(dp(24))
        } else {
            anchorY + spinner.height + gap
        }

        // 从锚点角落柔和缩放淡入（对齐 Miuix SuperDropdown 动效）
        card.alpha = 0f
        card.scaleX = 0.92f
        card.scaleY = 0.92f
        card.pivotX = if (alignRight) finalWidth.toFloat() else 0f
        card.pivotY = if (showAbove) finalHeight.toFloat() else 0f

        popupWindow.showAtLocation(spinner, Gravity.NO_GRAVITY, x, y)
        card.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(155L)
            .setInterpolator(DecelerateInterpolator())
            .start()

        if (selectedPos > 3) {
            scrollView.post {
                scrollView.scrollTo(0, ((selectedPos - 2) * dp(50)).coerceAtLeast(0))
            }
        }
    }
}
