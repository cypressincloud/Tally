package com.example.budgetapp.miuix

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.method.DigitsKeyListener
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.budgetapp.R
import com.example.budgetapp.ui.CategoryAdapter
import com.example.budgetapp.util.AmountExpressionHelper
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

fun interface OnOverlayTimestampChangedListener {
    fun onTimestampChanged(timestampMillis: Long)
}

fun interface OnOverlaySubCategoryPickedListener {
    fun onSubCategoryPicked(subCategory: String?)
}

/**
 * 统一管理应用外悬浮记账窗（控制中心磁贴 / 无障碍自动记账 / 小爱 AI 兜底悬浮窗）的 Miuix 视觉与交互：
 * - 贴合应用内 MiuixRecordEditorActivity 设计语言：
 *   顶部收支分段条 → Hero Card（大字金额 + 分割线 + 内联备注与时间选择胶囊）→
 *   分类子卡片（常驻展开，5 列紧凑圆角全称胶囊，20 类仅占 ~150dp）→ 账本+资产并排 → 永久吸底保存栏。
 * - 点击时间胶囊原地弹出 Miuix 滚轮日期时间选择浮层，零滑动、零 BadTokenException。
 */
object MiuixQuickOverlayController {

    private const val PICKER_OVERLAY_TAG = "miuix_overlay_datetime_picker"

    @JvmStatic
    fun formatNoteTimestamp(millis: Long): String {
        val ts = if (millis > 0L) millis else System.currentTimeMillis()
        return SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(ts))
    }

    @JvmStatic
    fun configureLayoutParams(context: Context, params: WindowManager.LayoutParams) {
        params.gravity = Gravity.BOTTOM
        params.y = 0
        @Suppress("DEPRECATION")
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        MiuixViewStyler.applyHyperOsGlassLayoutParams(context, params)
    }

    @JvmStatic
    @JvmOverloads
    fun attach(
        context: Context,
        floatView: View,
        isAutoDetected: Boolean,
        initialTimestampMillis: Long = System.currentTimeMillis(),
        onTimestampChanged: OnOverlayTimestampChangedListener? = null,
        initialSubCategory: String? = null,
        onSubCategoryPicked: OnOverlaySubCategoryPickedListener? = null
    ) {
        attachInternal(
            context,
            floatView,
            isAutoDetected,
            initialTimestampMillis,
            onTimestampChanged,
            initialSubCategory,
            onSubCategoryPicked
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachInternal(
        context: Context,
        floatView: View,
        isAutoDetected: Boolean,
        initialTimestampMillis: Long,
        onTimestampChanged: OnOverlayTimestampChangedListener?,
        initialSubCategory: String?,
        onSubCategoryPicked: OnOverlaySubCategoryPickedListener?
    ) {
        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density + 0.5f).toInt()

        var selectedTimestamp = if (initialTimestampMillis > 0L) initialTimestampMillis else System.currentTimeMillis()

        val rootView = floatView.findViewById<FrameLayout>(R.id.window_root)
        val cardContent = floatView.findViewById<View>(R.id.window_card_content)
        val dragArea = floatView.findViewById<View>(R.id.layout_window_drag_area)
        val dragHandle = floatView.findViewById<View>(R.id.view_window_drag_handle)
        val btnCancel = floatView.findViewById<View>(R.id.btn_window_cancel)
        val cardHero = floatView.findViewById<View>(R.id.card_window_hero)
        val cardCategory = floatView.findViewById<ViewGroup>(R.id.card_window_category)
        val heroDivider = floatView.findViewById<View>(R.id.view_window_hero_divider)
        val subCatDivider = floatView.findViewById<View>(R.id.view_window_subcat_divider)
        val hsvSubCategories = floatView.findViewById<View>(R.id.hsv_window_subcategories)
        val layoutSubCategories = floatView.findViewById<LinearLayout>(R.id.layout_window_subcategories)
        val tvCurrencyPrefix = floatView.findViewById<TextView>(R.id.tv_window_currency_prefix)
        val btnCurrency = floatView.findViewById<Button>(R.id.btn_window_currency)
        val tvRemarkLabel = floatView.findViewById<TextView>(R.id.tv_window_remark_label)
        val tvCategoryLabel = floatView.findViewById<TextView>(R.id.tv_window_category_label)
        val tvCategoryHint = floatView.findViewById<TextView>(R.id.tv_window_category_hint)
        val tvTimePicker = floatView.findViewById<TextView>(R.id.tv_window_time_picker)
        val rvCategory = floatView.findViewById<RecyclerView>(R.id.rv_window_category)
        val etAmount = floatView.findViewById<EditText>(R.id.et_window_amount)
        val etRemark = floatView.findViewById<EditText>(R.id.et_window_remark)
        val tvTagToggle = floatView.findViewById<TextView>(R.id.tv_window_tag_toggle)
        val hsvTags = floatView.findViewById<android.widget.HorizontalScrollView>(R.id.hsv_window_tags)
        val llTags = floatView.findViewById<LinearLayout>(R.id.ll_window_tags)
        val ledgerAssetRow = floatView.findViewById<LinearLayout>(R.id.layout_ledger_asset_row)

        // 1. 适配系统导航栏与软键盘底部安全边距
        if (rootView != null) {
            val baseStart = rootView.paddingStart
            val baseTop = rootView.paddingTop
            val baseEnd = rootView.paddingEnd
            val baseBottom = rootView.paddingBottom
            ViewCompat.setOnApplyWindowInsetsListener(rootView) { v, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
                v.setPaddingRelative(baseStart, baseTop + bars.top, baseEnd, baseBottom + bars.bottom)
                insets
            }
            rootView.requestApplyInsets()
        }

        // 2. 应用内同款 Miuix 色板与子卡片样式
        val isMiuix = ThemeConfig.isMiuixMode(context)
        val palette = if (isMiuix) MiuixViewStyler.resolvePalette(context) else null
        val primaryColor = palette?.primary ?: ContextCompat.getColor(context, R.color.app_blue)
        val onPrimaryColor = palette?.onPrimary ?: Color.WHITE
        val surfaceSecondary = palette?.secondaryContainer ?: ContextCompat.getColor(context, R.color.input_bg)
        val surfaceCard = palette?.cardSurface ?: ContextCompat.getColor(context, R.color.app_background)
        val textPrimary = palette?.onSurface ?: ContextCompat.getColor(context, R.color.text_primary)
        val textSecondary = palette?.onSurfaceSecondary ?: Color.parseColor("#888888")
        val dividerColor = palette?.dividerLine ?: Color.parseColor("#22888888")
        val subCardBg = if (palette != null) {
            ColorUtils.setAlphaComponent(
                palette.onSurface,
                if (palette.isDark) 18 else 11
            )
        } else {
            ContextCompat.getColor(context, R.color.input_bg)
        }

        fun makeSubCardBg(): GradientDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(18).toFloat()
            setColor(subCardBg)
            if (palette != null && palette.isCustomBgActive) {
                setStroke(dp(1), ColorUtils.setAlphaComponent(palette.glassBorderColor, 140))
            }
        }

        // 无痕「#场景标签」快选条（默认收起零占位，点击 # 展开常用标签）
        if (tvTagToggle != null && hsvTags != null && llTags != null && etRemark != null) {
            val recentTags = com.example.budgetapp.util.TagManager.getRecentTags(context)
            fun styleTagToggle(active: Boolean) {
                tvTagToggle.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(9).toFloat()
                    setColor(
                        if (active) ColorUtils.setAlphaComponent(primaryColor, 36)
                        else ColorUtils.setAlphaComponent(textPrimary, if (palette?.isDark == true) 22 else 14)
                    )
                }
                tvTagToggle.setTextColor(if (active) primaryColor else textSecondary)
            }

            fun refreshTagChips() {
                llTags.removeAllViews()
                val curText = etRemark.text?.toString().orEmpty()
                val usedInText = com.example.budgetapp.util.TagManager.extractTagsFromText(curText)
                val chipsToShow = if (recentTags.isEmpty()) listOf("日常", "聚餐", "出行", "网购") else recentTags.take(10)
                chipsToShow.forEach { tag ->
                    val active = usedInText.any { it.equals(tag, ignoreCase = true) }
                    val chip = TextView(context).apply {
                        text = "#$tag"
                        textSize = 11.5f
                        setTextColor(if (active) primaryColor else textSecondary)
                        setPadding(dp(9), dp(4), dp(9), dp(4))
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = dp(8).toFloat()
                            setColor(
                                if (active) ColorUtils.setAlphaComponent(primaryColor, 36)
                                else ColorUtils.setAlphaComponent(textPrimary, if (palette?.isDark == true) 22 else 14)
                            )
                        }
                        setOnClickListener {
                            val current = etRemark.text?.toString().orEmpty()
                            val token = "#$tag"
                            val updated = if (current.contains(token)) {
                                current.replace(token, "").replace(Regex("\\s{2,}"), " ").trim()
                            } else {
                                if (current.isBlank()) "$token " else "$current $token"
                            }
                            etRemark.setText(updated)
                            etRemark.setSelection(updated.length)
                            refreshTagChips()
                        }
                    }
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = dp(6) }
                    llTags.addView(chip, lp)
                }
            }

            styleTagToggle(false)
            tvTagToggle.setOnClickListener {
                val show = hsvTags.visibility != View.VISIBLE
                hsvTags.visibility = if (show) View.VISIBLE else View.GONE
                styleTagToggle(show)
                if (show) refreshTagChips()
            }
        }

        if (dragHandle != null) {
            dragHandle.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(2).toFloat()
                setColor(ColorUtils.setAlphaComponent(textSecondary, 75))
            }
        }
        cardHero?.background = makeSubCardBg()
        cardCategory?.background = makeSubCardBg()
        val cardTransfer = floatView.findViewById<View>(R.id.layout_window_transfer)
        cardTransfer?.background = makeSubCardBg()
        floatView.findViewById<View>(R.id.view_window_transfer_divider_1)
            ?.setBackgroundColor(ColorUtils.setAlphaComponent(dividerColor, 130))
        floatView.findViewById<View>(R.id.view_window_transfer_divider_2)
            ?.setBackgroundColor(ColorUtils.setAlphaComponent(dividerColor, 130))
        floatView.findViewById<TextView>(R.id.tv_window_transfer_from_label)?.setTextColor(textSecondary)
        floatView.findViewById<TextView>(R.id.tv_window_transfer_to_label)?.setTextColor(textSecondary)
        floatView.findViewById<TextView>(R.id.tv_window_transfer_fee_label)?.setTextColor(textSecondary)
        floatView.findViewById<View>(R.id.sp_window_transfer_from)?.background = null
        floatView.findViewById<View>(R.id.sp_window_transfer_to)?.background = null
        floatView.findViewById<EditText>(R.id.et_window_transfer_fee)?.apply {
            background = null
            setTextColor(textPrimary)
            setHintTextColor(ColorUtils.setAlphaComponent(textSecondary, 135))
        }
        floatView.findViewById<TextView>(R.id.btn_window_transfer_swap)?.apply {
            setTextColor(primaryColor)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(ColorUtils.setAlphaComponent(primaryColor, if (palette?.isDark == true) 38 else 26))
            }
        }
        heroDivider?.setBackgroundColor(ColorUtils.setAlphaComponent(dividerColor, 130))
        subCatDivider?.setBackgroundColor(ColorUtils.setAlphaComponent(dividerColor, 120))

        // 金额与备注输入框保持无边框内联样式（与 MiuixRecordEditorActivity 一致）
        etAmount?.background = null
        etAmount?.setTextColor(textPrimary)
        etAmount?.setHintTextColor(ColorUtils.setAlphaComponent(textSecondary, 110))
        etRemark?.background = null
        etRemark?.setTextColor(textPrimary)
        etRemark?.setHintTextColor(ColorUtils.setAlphaComponent(textSecondary, 135))

        // 悬浮窗金额四则运算工具条（+ − × ÷）+ 实时结果预览与「得出结果」（对齐应用内记一笔）
        if (etAmount != null && cardHero is LinearLayout) {
            val calcBarTag = "miuix_overlay_calc_bar"
            if (cardHero.findViewWithTag<View>(calcBarTag) == null) {
                val isDark = palette?.isDark == true
                val errorColor = Color.parseColor(if (isDark) "#FFFF6B6B" else "#FFEB3B42")
                val opBgColor = ColorUtils.setAlphaComponent(textPrimary, if (isDark) 26 else 16)
                val resolveBtnBg = ColorUtils.setAlphaComponent(primaryColor, 32)
                val appPrefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

                // 允许四则运算符同时保持弹出数字键盘
                etAmount.keyListener = DigitsKeyListener.getInstance("0123456789.+-×÷*/")
                etAmount.setRawInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)

                val calcBar = LinearLayout(context).apply {
                    tag = calcBarTag
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14), 0, dp(14), dp(8))
                }

                val opsContainer = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }

                val tvPreview = TextView(context).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTypeface(null, Typeface.BOLD)
                    maxLines = 1
                    visibility = View.GONE
                    setPadding(dp(8), 0, dp(6), 0)
                }

                val tvApply = TextView(context).apply {
                    text = "得出结果"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(primaryColor)
                    setPadding(dp(8), dp(3), dp(8), dp(3))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(7).toFloat()
                        setColor(resolveBtnBg)
                    }
                    visibility = View.GONE
                }

                fun resolveCurrencySymbol(): String {
                    val currencyEnabled = appPrefs.getBoolean("enable_currency", false)
                    if (!currencyEnabled) return "¥"
                    val btnSym = btnCurrency?.text?.toString()?.trim().orEmpty()
                    if (btnSym.isNotEmpty()) return btnSym
                    return appPrefs.getString("default_currency_symbol", "¥") ?: "¥"
                }

                val tvCrossCurrencyHint = TextView(context).apply {
                    tag = "miuix_overlay_cross_currency_hint"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(primaryColor)
                    setLineSpacing(dp(2).toFloat(), 1f)
                    setPadding(dp(14), 0, dp(14), dp(8))
                    visibility = View.GONE
                }

                val spAssetView = floatView.findViewById<android.widget.Spinner>(R.id.sp_asset)
                val spTransferFromView = floatView.findViewById<android.widget.Spinner>(R.id.sp_window_transfer_from)
                val spTransferToView = floatView.findViewById<android.widget.Spinner>(R.id.sp_window_transfer_to)
                val rgTypeView = floatView.findViewById<android.widget.RadioGroup>(R.id.rg_window_type)

                val assistantCfg = com.example.budgetapp.util.AssistantConfig(context)

                fun updateCrossCurrencyHint() {
                    val currencyEnabled = appPrefs.getBoolean("enable_currency", false)
                    val assetEnabled = assistantCfg.isAssetsEnabled
                    if (!currencyEnabled || !assetEnabled) {
                        tvCrossCurrencyHint.visibility = View.GONE
                        return
                    }
                    val rawAmtText = etAmount.text?.toString().orEmpty()
                    val evalAmt = if (AmountExpressionHelper.hasOperator(rawAmtText)) {
                        AmountExpressionHelper.evaluateOrNull(rawAmtText) ?: 0.0
                    } else {
                        rawAmtText.trim().toDoubleOrNull() ?: 0.0
                    }
                    val txSym = resolveCurrencySymbol().ifEmpty { "¥" }
                    val txCode = com.example.budgetapp.util.ExchangeRateManager.symbolToCurrencyCode(txSym)

                    val checkedId = rgTypeView?.checkedRadioButtonId ?: View.NO_ID
                    val isTransfer = checkedId == R.id.rb_window_transfer
                    val isIncome = checkedId == R.id.rb_window_income

                    val fromAsset = if (isTransfer) {
                        (spTransferFromView?.selectedItem as? com.example.budgetapp.database.AssetAccount)?.takeIf { it.id > 0 }
                    } else {
                        (spAssetView?.selectedItem as? com.example.budgetapp.database.AssetAccount)?.takeIf { it.id > 0 }
                    }
                    val toAsset = if (isTransfer) {
                        (spTransferToView?.selectedItem as? com.example.budgetapp.database.AssetAccount)?.takeIf { it.id > 0 }
                    } else null

                    val parts = mutableListOf<String>()
                    if (fromAsset != null) {
                        val accSym = fromAsset.currencySymbol?.takeIf { it.isNotEmpty() } ?: "¥"
                        if (!com.example.budgetapp.util.ExchangeRateManager.isSameCurrency(txSym, accSym)) {
                            val accCode = com.example.budgetapp.util.ExchangeRateManager.symbolToCurrencyCode(accSym)
                            val rate = com.example.budgetapp.util.ExchangeRateManager.getEffectiveRateSync(context, txCode, accCode)
                            val action = when {
                                isIncome -> "入账"
                                isTransfer -> "转出扣款"
                                else -> "扣款"
                            }
                            val convertedText = if (evalAmt > 0.004) {
                                String.format(Locale.CHINA, " %s%.2f", accSym, evalAmt * rate)
                            } else ""
                            parts.add(
                                String.format(
                                    Locale.CHINA,
                                    "「%s」将按 1 %s ≈ %s %s %s%s",
                                    fromAsset.name,
                                    txCode,
                                    com.example.budgetapp.util.ExchangeRateManager.formatRate(rate),
                                    accCode,
                                    action,
                                    convertedText
                                )
                            )
                        }
                    }
                    if (toAsset != null) {
                        val toSym = toAsset.currencySymbol?.takeIf { it.isNotEmpty() } ?: "¥"
                        if (!com.example.budgetapp.util.ExchangeRateManager.isSameCurrency(txSym, toSym)) {
                            val toCode = com.example.budgetapp.util.ExchangeRateManager.symbolToCurrencyCode(toSym)
                            val rate = com.example.budgetapp.util.ExchangeRateManager.getEffectiveRateSync(context, txCode, toCode)
                            val convertedText = if (evalAmt > 0.004) {
                                String.format(Locale.CHINA, " %s%.2f", toSym, evalAmt * rate)
                            } else ""
                            parts.add(
                                String.format(
                                    Locale.CHINA,
                                    "「%s」将按 1 %s ≈ %s %s 到账%s",
                                    toAsset.name,
                                    txCode,
                                    com.example.budgetapp.util.ExchangeRateManager.formatRate(rate),
                                    toCode,
                                    convertedText
                                )
                            )
                        }
                    }
                    if (parts.isNotEmpty()) {
                        tvCrossCurrencyHint.text = parts.joinToString("\n")
                        tvCrossCurrencyHint.visibility = View.VISIBLE
                    } else {
                        tvCrossCurrencyHint.visibility = View.GONE
                    }
                }

                fun updateCalcPreview(text: String) {
                    val hasOp = AmountExpressionHelper.hasOperator(text)
                    etAmount.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (hasOp) 21f else 26f)
                    if (!hasOp) {
                        tvPreview.visibility = View.GONE
                        tvApply.visibility = View.GONE
                        updateCrossCurrencyHint()
                        return
                    }
                    val divZero = AmountExpressionHelper.hasDivisionByZero(text)
                    val value = AmountExpressionHelper.evaluateOrNull(text)
                    tvPreview.visibility = View.VISIBLE
                    if (divZero) {
                        tvPreview.text = "除数不能为 0"
                        tvPreview.setTextColor(errorColor)
                        tvApply.visibility = View.GONE
                    } else if (value != null && value > 0.0) {
                        tvPreview.text = String.format(Locale.US, "= %s%.2f", resolveCurrencySymbol(), value)
                        tvPreview.setTextColor(primaryColor)
                        tvApply.visibility = View.VISIBLE
                    } else {
                        tvPreview.text = "结果需大于 0"
                        tvPreview.setTextColor(errorColor)
                        tvApply.visibility = View.GONE
                    }
                    updateCrossCurrencyHint()
                }

                var isSanitizing = false
                etAmount.addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) {
                        if (isSanitizing) return
                        val raw = s?.toString().orEmpty()
                        val sanitized = AmountExpressionHelper.sanitize(raw)
                        if (sanitized != raw) {
                            isSanitizing = true
                            val oldEnd = etAmount.selectionEnd.coerceAtLeast(0)
                            val delta = sanitized.length - raw.length
                            val nextCursor = (oldEnd + delta).coerceIn(0, sanitized.length)
                            etAmount.setText(sanitized)
                            etAmount.setSelection(nextCursor)
                            isSanitizing = false
                        }
                        updateCalcPreview(sanitized)
                    }
                })

                val ops = listOf("+" to '+', "−" to '-', "×" to '×', "÷" to '÷')
                ops.forEachIndexed { idx, (label, opChar) ->
                    val btn = TextView(context).apply {
                        text = label
                        gravity = Gravity.CENTER
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(primaryColor)
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = dp(7).toFloat()
                            setColor(opBgColor)
                        }
                        setOnClickListener {
                            HapticUtils.tick(this, HapticUtils.Scope.CALCULATOR)
                            val next = AmountExpressionHelper.appendOperator(etAmount.text?.toString(), opChar)
                            isSanitizing = true
                            etAmount.setText(next)
                            etAmount.setSelection(next.length)
                            etAmount.requestFocus()
                            isSanitizing = false
                            updateCalcPreview(next)
                        }
                    }
                    val lp = LinearLayout.LayoutParams(dp(30), dp(24)).apply {
                        if (idx > 0) marginStart = dp(5)
                    }
                    opsContainer.addView(btn, lp)
                }

                tvApply.setOnClickListener {
                    val value = AmountExpressionHelper.evaluateOrNull(etAmount.text?.toString())
                    if (value != null && value > 0.0) {
                        HapticUtils.tick(it, HapticUtils.Scope.CALCULATOR)
                        val formatted = AmountExpressionHelper.formatResult(value)
                        isSanitizing = true
                        etAmount.setText(formatted)
                        etAmount.setSelection(formatted.length)
                        etAmount.requestFocus()
                        isSanitizing = false
                        updateCalcPreview(formatted)
                    }
                }

                calcBar.addView(opsContainer)
                val spacer = View(context)
                calcBar.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))
                calcBar.addView(tvPreview)
                calcBar.addView(tvApply)

                val dividerIndex = if (heroDivider != null) cardHero.indexOfChild(heroDivider) else -1
                if (dividerIndex >= 0) {
                    cardHero.addView(calcBar, dividerIndex)
                    cardHero.addView(tvCrossCurrencyHint, dividerIndex + 1)
                } else {
                    cardHero.addView(calcBar)
                    cardHero.addView(tvCrossCurrencyHint)
                }

                // 监听币种切换、资产切换与收支类型切换，实时刷新跨币种汇率换算提示
                btnCurrency?.addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) {
                        updateCalcPreview(etAmount.text?.toString().orEmpty())
                    }
                })
                fun wrapSpinnerForHint(spinner: android.widget.Spinner?) {
                    if (spinner == null) return
                    val prev = spinner.onItemSelectedListener
                    spinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(
                            parent: android.widget.AdapterView<*>?,
                            view: View?,
                            position: Int,
                            id: Long
                        ) {
                            prev?.onItemSelected(parent, view, position, id)
                            updateCrossCurrencyHint()
                        }

                        override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {
                            prev?.onNothingSelected(parent)
                            updateCrossCurrencyHint()
                        }
                    }
                }
                wrapSpinnerForHint(spAssetView)
                wrapSpinnerForHint(spTransferFromView)
                wrapSpinnerForHint(spTransferToView)
                if (rgTypeView != null) {
                    for (i in 0 until rgTypeView.childCount) {
                        rgTypeView.getChildAt(i)?.setOnTouchListener { _, event ->
                            if (event.action == MotionEvent.ACTION_UP) {
                                rgTypeView.post { updateCrossCurrencyHint() }
                            }
                            false
                        }
                    }
                }
                updateCalcPreview(etAmount.text?.toString().orEmpty())
                floatView.postDelayed({ updateCrossCurrencyHint() }, 200L)
            }
        }

        // 与应用内 MiuixRecordEditorActivity 统一：仅当设置中开启「货币单位」时才显示可切换币种按钮，关闭时不显示货币前缀
        tvCurrencyPrefix?.visibility = View.GONE
        if (btnCurrency != null && btnCurrency.visibility == View.VISIBLE) {
            btnCurrency.setTextColor(primaryColor)
        }

        tvRemarkLabel?.setTextColor(textSecondary)
        tvCategoryLabel?.setTextColor(textSecondary)
        tvCategoryLabel?.text = "分类"

        if (tvCategoryHint != null) {
            tvCategoryHint.setTextColor(primaryColor)
            tvCategoryHint.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(8).toFloat()
                setColor(ColorUtils.setAlphaComponent(primaryColor, 30))
            }
        }

        if (tvTimePicker != null) {
            tvTimePicker.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(10).toFloat()
                setColor(ColorUtils.setAlphaComponent(textPrimary, if (palette?.isDark == true) 22 else 14))
            }
            tvTimePicker.setTextColor(textSecondary)
        }

        fun updateTimePillText() {
            tvTimePicker?.text = formatNoteTimestamp(selectedTimestamp)
        }
        updateTimePillText()

        // 3. 分类网格改为应用内同款 5 列紧凑全称圆角胶囊（20 类 = 4 行 ~152dp，全部常驻展开、0 滑动）
        //    同时支持点选一级分类时，在下方优雅内联展开该一级分类对应的二级分类横向小胶囊
        val subCatEnabled = CategoryManager.isSubCategoryEnabled(context)
        var lastRenderedParentCat: String? = null
        var activeSubCat: String? = initialSubCategory?.takeIf { it.isNotBlank() }

        fun renderInlineSubCategories(animate: Boolean) {
            if (!subCatEnabled || layoutSubCategories == null || hsvSubCategories == null) {
                subCatDivider?.visibility = View.GONE
                hsvSubCategories?.visibility = View.GONE
                return
            }
            val adapter = rvCategory?.adapter as? CategoryAdapter
            val parentCat = adapter?.selectedCategory
            val showCategoryGrid = rvCategory?.visibility == View.VISIBLE
            if (!showCategoryGrid || parentCat.isNullOrBlank() || parentCat == "自定义") {
                if (hsvSubCategories.visibility == View.VISIBLE) {
                    if (animate && cardCategory != null) {
                        TransitionManager.beginDelayedTransition(cardCategory, AutoTransition().apply { duration = 150L })
                    }
                    subCatDivider?.visibility = View.GONE
                    hsvSubCategories.visibility = View.GONE
                }
                lastRenderedParentCat = null
                return
            }

            if (lastRenderedParentCat != null && lastRenderedParentCat != parentCat) {
                activeSubCat = null
            }
            val subs = CategoryManager.getSubCategories(context, parentCat)
            lastRenderedParentCat = parentCat

            if (subs.isEmpty()) {
                if (hsvSubCategories.visibility == View.VISIBLE) {
                    if (animate && cardCategory != null) {
                        TransitionManager.beginDelayedTransition(cardCategory, AutoTransition().apply { duration = 150L })
                    }
                    subCatDivider?.visibility = View.GONE
                    hsvSubCategories.visibility = View.GONE
                }
                return
            }

            if (animate && cardCategory != null) {
                TransitionManager.beginDelayedTransition(cardCategory, AutoTransition().apply { duration = 160L })
            }
            subCatDivider?.visibility = View.VISIBLE
            hsvSubCategories.visibility = View.VISIBLE
            layoutSubCategories.removeAllViews()

            subs.forEachIndexed { index, sub ->
                val isSelected = sub == activeSubCat
                val chip = TextView(context).apply {
                    text = sub
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(if (isSelected) primaryColor else textSecondary)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setPadding(dp(10), 0, dp(10), 0)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(9).toFloat()
                        if (isSelected) {
                            setColor(ColorUtils.setAlphaComponent(primaryColor, if (palette?.isDark == true) 54 else 34))
                            setStroke(dp(1), ColorUtils.setAlphaComponent(primaryColor, 170))
                        } else {
                            setColor(ColorUtils.setAlphaComponent(textPrimary, if (palette?.isDark == true) 20 else 12))
                        }
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        dp(26)
                    ).apply {
                        if (index > 0) marginStart = dp(6)
                    }
                    setOnClickListener { v ->
                        HapticUtils.tap(v, HapticUtils.Scope.TAB_FILTER)
                        activeSubCat = if (activeSubCat == sub) null else sub
                        onSubCategoryPicked?.onSubCategoryPicked(activeSubCat)
                        renderInlineSubCategories(animate = false)
                    }
                }
                layoutSubCategories.addView(chip)
            }
        }

        if (rvCategory != null) {
            rvCategory.layoutManager = GridLayoutManager(context, 5)
            val adapter = rvCategory.adapter
            if (adapter is CategoryAdapter) {
                adapter.setCompactPillMode(true)
            }
            val maxCatHeight = dp(196)
            fun clampCategoryHeight() {
                val count = rvCategory.adapter?.itemCount ?: 0
                val targetH = if (count > 25) maxCatHeight else ViewGroup.LayoutParams.WRAP_CONTENT
                if (rvCategory.layoutParams.height != targetH) {
                    rvCategory.layoutParams = rvCategory.layoutParams.apply { height = targetH }
                }
            }
            rvCategory.adapter?.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                override fun onChanged() {
                    rvCategory.post {
                        clampCategoryHeight()
                        renderInlineSubCategories(animate = true)
                    }
                }
            })
            rvCategory.post {
                clampCategoryHeight()
                renderInlineSubCategories(animate = false)
            }
            cardCategory?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                if (rvCategory.visibility != View.VISIBLE && hsvSubCategories?.visibility == View.VISIBLE) {
                    subCatDivider?.visibility = View.GONE
                    hsvSubCategories.visibility = View.GONE
                }
            }
            rvCategory.setOnTouchListener { v, event ->
                if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_MOVE) {
                    if (v.canScrollVertically(1) || v.canScrollVertically(-1)) {
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                false
            }
        }

        // 4. 若账本与资产都未显示，自动隐藏合并行避免空白
        fun syncLedgerAssetRowVisibility() {
            if (ledgerAssetRow == null) return
            var anyVisible = false
            for (i in 0 until ledgerAssetRow.childCount) {
                if (ledgerAssetRow.getChildAt(i).visibility == View.VISIBLE) {
                    anyVisible = true
                    break
                }
            }
            ledgerAssetRow.visibility = if (anyVisible) View.VISIBLE else View.GONE
        }

        // 5. 自动记账场景（无障碍 / AI）已识别好金额，默认不弹软键盘，方便直接核对后一键点「确认保存」
        if (isAutoDetected) {
            etAmount?.clearFocus()
        }

        // 6. 点击时间选择胶囊 → 弹出同款 Miuix 滚轮日期时间选择悬浮窗（与项目应用内样式及玻璃模糊完全统一）
        tvTimePicker?.setOnClickListener { v ->
            HapticUtils.tap(v, HapticUtils.Scope.BUTTON_ACTION)
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(floatView.windowToken, 0)
            showOverlayDateTimePicker(
                context = context,
                initialMillis = selectedTimestamp,
                palette = palette,
                surfaceCard = surfaceCard,
                surfaceSecondary = surfaceSecondary,
                primaryColor = primaryColor,
                onPrimaryColor = onPrimaryColor,
                textPrimary = textPrimary,
                textSecondary = textSecondary
            ) { pickedMillis ->
                selectedTimestamp = pickedMillis
                updateTimePillText()
                onTimestampChanged?.onTimestampChanged(pickedMillis)
            }
        }

        if (cardContent != null && dragArea != null) {
            attachSwipeToDismiss(cardContent, dragArea) {
                btnCancel?.performClick()
            }
        }

        floatView.post { syncLedgerAssetRowVisibility() }
        floatView.postDelayed({ syncLedgerAssetRowVisibility() }, 260L)
    }

    /**
     * 弹出与项目应用内 MiuixDatePickerHelper 视觉及玻璃模糊完全统一的「日期 / 时间」滚轮悬浮窗。
     * 使用 TYPE_APPLICATION_OVERLAY Dialog + applyHyperOsGlassWindow + applyGlassToCardView，
     * 同时支持返回键关闭与硬件背景模糊。
     */
    private fun showOverlayDateTimePicker(
        context: Context,
        initialMillis: Long,
        palette: MiuixViewStyler.Palette?,
        surfaceCard: Int,
        surfaceSecondary: Int,
        primaryColor: Int,
        onPrimaryColor: Int,
        textPrimary: Int,
        textSecondary: Int,
        onPicked: (Long) -> Unit
    ) {
        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density + 0.5f).toInt()
        val isCustomBg = palette?.isCustomBgActive == true
        val isDark = palette?.isDark == true

        val cal = Calendar.getInstance().apply { timeInMillis = initialMillis }
        var year = cal.get(Calendar.YEAR).coerceIn(2000, 2050)
        var month = cal.get(Calendar.MONTH) + 1 // 1..12
        var day = cal.get(Calendar.DAY_OF_MONTH)
        var hour = cal.get(Calendar.HOUR_OF_DAY)
        var minute = cal.get(Calendar.MINUTE)
        var showingDateTab = true

        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)

        val outer = FrameLayout(context).apply {
            setPadding(dp(12), dp(12), dp(12), dp(14))
            setOnClickListener { dialog.dismiss() }
        }

        val radiusPx = dp(28).toFloat()
        val card = CardView(context).apply {
            radius = radiusPx
            cardElevation = if (isCustomBg) 0f else dp(if (isDark) 12 else 8).toFloat()
            setCardBackgroundColor(surfaceCard)
            isClickable = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }

        val sheet = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(20))
        }

        // 顶部可下滑关闭区域（拖拽条 + 标题 + 预览）
        val dragHeader = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // 顶部拖拽条
        val handle = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(2).toFloat()
                setColor(ColorUtils.setAlphaComponent(textSecondary, 75))
            }
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(10)
            }
        }
        dragHeader.addView(handle)

        // 居中标题 + 右上角「此刻」
        val header = RelativeLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val tvTitle = TextView(context).apply {
            text = "选择日期与时间"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTypeface(null, Typeface.BOLD)
            setTextColor(textPrimary)
            layoutParams = RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                addRule(RelativeLayout.CENTER_IN_PARENT)
            }
        }
        val tvNow = TextView(context).apply {
            text = "此刻"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryColor)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(10).toFloat()
                setColor(ColorUtils.setAlphaComponent(primaryColor, 30))
            }
            layoutParams = RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                addRule(RelativeLayout.ALIGN_PARENT_END)
                addRule(RelativeLayout.CENTER_VERTICAL)
            }
        }
        header.addView(tvTitle)
        header.addView(tvNow)
        dragHeader.addView(header)

        // 居中日期时间实时预览（与 MiuixDatePickerHelper 一致）
        val tvPreview = TextView(context).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(textSecondary)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(5)
                bottomMargin = dp(12)
            }
        }
        dragHeader.addView(tvPreview)
        sheet.addView(dragHeader)
        attachSwipeToDismiss(card, dragHeader) { dialog.dismiss() }

        val effectivePrimary = if (isCustomBg) {
            ColorUtils.setAlphaComponent(primaryColor, 224)
        } else {
            primaryColor
        }
        val effectiveSecondary = if (isCustomBg) {
            ColorUtils.setAlphaComponent(surfaceSecondary, if (isDark) 143 else 163)
        } else {
            surfaceSecondary
        }

        val tabContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14).toFloat()
                setColor(effectiveSecondary)
                if (isCustomBg) {
                    setStroke(dp(1), ColorUtils.setAlphaComponent(palette.glassBorderColor, 140))
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(12)
            }
        }
        val tabDate = TextView(context).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setPadding(0, dp(8), 0, dp(8))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val tabTime = TextView(context).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setPadding(0, dp(8), 0, dp(8))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        tabContainer.addView(tabDate)
        tabContainer.addView(tabTime)
        sheet.addView(tabContainer)

        fun styleNumberPicker(np: NumberPicker) {
            np.descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
            np.wrapSelectorWheel = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                np.textColor = textPrimary
                np.textSize = dp(18).toFloat()
                np.selectionDividerHeight = 0
            }
        }

        val dateWheelRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(168)
            )
        }
        val npYear = NumberPicker(context).apply {
            minValue = 2000
            maxValue = 2050
            value = year
            wrapSelectorWheel = false
            setFormatter { "${it}年" }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.3f)
        }
        val npMonth = NumberPicker(context).apply {
            minValue = 1
            maxValue = 12
            value = month
            setFormatter { String.format(Locale.CHINA, "%02d月", it) }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        val npDay = NumberPicker(context).apply {
            minValue = 1
            maxValue = maxDaysInMonth(year, month)
            value = day.coerceIn(1, maxValue)
            setFormatter { String.format(Locale.CHINA, "%02d日", it) }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        styleNumberPicker(npYear)
        styleNumberPicker(npMonth)
        styleNumberPicker(npDay)
        dateWheelRow.addView(npYear)
        dateWheelRow.addView(npMonth)
        dateWheelRow.addView(npDay)
        sheet.addView(dateWheelRow)

        val timeWheelRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(168)
            )
        }
        val npHour = NumberPicker(context).apply {
            minValue = 0
            maxValue = 23
            value = hour
            setFormatter { String.format(Locale.CHINA, "%02d时", it) }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        val npMinute = NumberPicker(context).apply {
            minValue = 0
            maxValue = 59
            value = minute
            setFormatter { String.format(Locale.CHINA, "%02d分", it) }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        styleNumberPicker(npHour)
        styleNumberPicker(npMinute)
        timeWheelRow.addView(npHour)
        timeWheelRow.addView(npMinute)
        sheet.addView(timeWheelRow)

        val weekdayLabels = arrayOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")

        fun refreshTabs() {
            val previewCal = Calendar.getInstance().apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month - 1)
                set(Calendar.DAY_OF_MONTH, day.coerceIn(1, maxDaysInMonth(year, month)))
            }
            val wk = weekdayLabels[(previewCal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)]
            tvPreview.text = String.format(
                Locale.CHINA, "%d年%02d月%02d日 %s · %02d:%02d",
                year, month, day, wk, hour, minute
            )
            tabDate.text = String.format(Locale.CHINA, "%d-%02d-%02d", year, month, day)
            tabTime.text = String.format(Locale.CHINA, "%02d:%02d", hour, minute)

            val activeBg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(11).toFloat()
                setColor(effectivePrimary)
            }
            if (showingDateTab) {
                tabDate.background = activeBg
                tabDate.setTextColor(onPrimaryColor)
                tabDate.setTypeface(null, Typeface.BOLD)
                tabTime.background = null
                tabTime.setTextColor(textSecondary)
                tabTime.setTypeface(null, Typeface.NORMAL)
                dateWheelRow.visibility = View.VISIBLE
                timeWheelRow.visibility = View.GONE
            } else {
                tabTime.background = activeBg
                tabTime.setTextColor(onPrimaryColor)
                tabTime.setTypeface(null, Typeface.BOLD)
                tabDate.background = null
                tabDate.setTextColor(textSecondary)
                tabDate.setTypeface(null, Typeface.NORMAL)
                dateWheelRow.visibility = View.GONE
                timeWheelRow.visibility = View.VISIBLE
            }
        }

        npYear.setOnValueChangedListener { picker, _, newVal ->
            HapticUtils.tick(picker)
            year = newVal
            val maxD = maxDaysInMonth(year, month)
            npDay.maxValue = maxD
            if (day > maxD) {
                day = maxD
                npDay.value = day
            }
            refreshTabs()
        }
        npMonth.setOnValueChangedListener { picker, _, newVal ->
            HapticUtils.tick(picker)
            month = newVal
            val maxD = maxDaysInMonth(year, month)
            npDay.maxValue = maxD
            if (day > maxD) {
                day = maxD
                npDay.value = day
            }
            refreshTabs()
        }
        npDay.setOnValueChangedListener { picker, _, newVal ->
            HapticUtils.tick(picker)
            day = newVal
            refreshTabs()
        }
        npHour.setOnValueChangedListener { picker, _, newVal ->
            HapticUtils.tick(picker)
            hour = newVal
            refreshTabs()
        }
        npMinute.setOnValueChangedListener { picker, _, newVal ->
            HapticUtils.tick(picker)
            minute = newVal
            refreshTabs()
        }

        tabDate.setOnClickListener { v ->
            HapticUtils.tap(v, HapticUtils.Scope.TAB_FILTER)
            showingDateTab = true
            refreshTabs()
        }
        tabTime.setOnClickListener { v ->
            HapticUtils.tap(v, HapticUtils.Scope.TAB_FILTER)
            showingDateTab = false
            refreshTabs()
        }
        tvNow.setOnClickListener { v ->
            HapticUtils.tap(v, HapticUtils.Scope.BUTTON_ACTION)
            val now = Calendar.getInstance()
            year = now.get(Calendar.YEAR).coerceIn(2000, 2050)
            month = now.get(Calendar.MONTH) + 1
            day = now.get(Calendar.DAY_OF_MONTH)
            hour = now.get(Calendar.HOUR_OF_DAY)
            minute = now.get(Calendar.MINUTE)
            npYear.value = year
            npMonth.value = month
            npDay.maxValue = maxDaysInMonth(year, month)
            npDay.value = day
            npHour.value = hour
            npMinute.value = minute
            refreshTabs()
        }

        refreshTabs()

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(16)
            }
        }
        val btnCancel = TextView(context).apply {
            text = "取消"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(textPrimary)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(effectiveSecondary)
                if (isCustomBg) {
                    setStroke(dp(1), ColorUtils.setAlphaComponent(palette.glassBorderColor, 140))
                }
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                marginEnd = dp(10)
            }
            setOnClickListener { v ->
                HapticUtils.tap(v, HapticUtils.Scope.BUTTON_ACTION)
                dialog.dismiss()
            }
        }
        val btnConfirm = TextView(context).apply {
            text = "确定"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(null, Typeface.BOLD)
            setTextColor(onPrimaryColor)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(effectivePrimary)
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f)
            setOnClickListener { v ->
                HapticUtils.confirm(v)
                val outCal = Calendar.getInstance().apply {
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, month - 1)
                    set(Calendar.DAY_OF_MONTH, day)
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                dialog.dismiss()
                onPicked(outCal.timeInMillis)
            }
        }
        btnRow.addView(btnCancel)
        btnRow.addView(btnConfirm)
        sheet.addView(btnRow)

        card.addView(sheet)
        if (isCustomBg) {
            MiuixWallpaperGlass.applyGlassToCardView(
                card = card,
                palette = palette,
                radiusPx = radiusPx,
                customTintAlpha = if (isDark) 152 else 172,
                blurRadiusDp = 28f
            )
            if (card.childCount > 0) {
                card.getChildAt(0).foreground = null
            }
        }
        outer.addView(card)
        dialog.setContentView(outer)

        dialog.window?.let { win ->
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            win.setType(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }
            )
            win.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
            win.setGravity(Gravity.BOTTOM)
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            win.attributes = win.attributes.apply {
                dimAmount = 0.45f
            }
            MiuixViewStyler.applyHyperOsGlassWindow(context, win)
        }

        // 适配系统底部导航栏安全区
        ViewCompat.setOnApplyWindowInsetsListener(outer) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(12), dp(12), dp(12), dp(14) + nav.bottom)
            insets
        }
        dialog.show()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachSwipeToDismiss(
        cardView: View,
        dragTarget: View,
        onDismiss: () -> Unit
    ) {
        val density = cardView.resources.displayMetrics.density
        val dismissDistancePx = 72f * density
        val dismissVelocityPx = 900f * density
        val touchSlop = ViewConfiguration.get(cardView.context).scaledTouchSlop

        var downRawY = 0f
        var dragging = false
        var velocityTracker: VelocityTracker? = null

        dragTarget.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cardView.animate().cancel()
                    downRawY = event.rawY
                    dragging = false
                    velocityTracker?.recycle()
                    velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    velocityTracker?.addMovement(event)
                    val dy = event.rawY - downRawY
                    if (!dragging && dy > touchSlop) {
                        dragging = true
                        val imm = v.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                        imm?.hideSoftInputFromWindow(v.windowToken, 0)
                    }
                    if (dragging) {
                        val clampedDy = dy.coerceAtLeast(0f)
                        cardView.translationY = clampedDy
                        val progress = (clampedDy / (cardView.height.coerceAtLeast(1) * 0.9f)).coerceIn(0f, 1f)
                        cardView.alpha = 1f - 0.35f * progress
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    velocityTracker?.addMovement(event)
                    velocityTracker?.computeCurrentVelocity(1000)
                    val yVel = velocityTracker?.yVelocity ?: 0f
                    velocityTracker?.recycle()
                    velocityTracker = null

                    val dy = (event.rawY - downRawY).coerceAtLeast(0f)
                    if (dragging && event.actionMasked == MotionEvent.ACTION_UP &&
                        (dy >= dismissDistancePx || yVel >= dismissVelocityPx)
                    ) {
                        HapticUtils.tap(v, HapticUtils.Scope.BUTTON_ACTION)
                        val exitY = (cardView.height.takeIf { it > 0 }?.toFloat() ?: (360f * density)) + 40f * density
                        cardView.animate()
                            .translationY(exitY)
                            .alpha(0f)
                            .setDuration(180L)
                            .setInterpolator(DecelerateInterpolator())
                            .withEndAction { onDismiss() }
                            .start()
                    } else if (cardView.translationY != 0f || cardView.alpha != 1f) {
                        cardView.animate()
                            .translationY(0f)
                            .alpha(1f)
                            .setDuration(200L)
                            .setInterpolator(DecelerateInterpolator())
                            .start()
                    }
                    dragging = false
                    true
                }

                else -> false
            }
        }
    }

    private fun maxDaysInMonth(year: Int, month: Int): Int {
        val c = Calendar.getInstance()
        c.set(Calendar.YEAR, year)
        c.set(Calendar.MONTH, month - 1)
        c.set(Calendar.DAY_OF_MONTH, 1)
        return c.getActualMaximum(Calendar.DAY_OF_MONTH)
    }
}
