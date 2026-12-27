package com.example.budgetapp.miuix

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.Button
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.cardview.widget.CardView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.CompoundButtonCompat
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.example.budgetapp.MainActivity
import com.example.budgetapp.R
import com.example.budgetapp.util.ThemeConfig
import com.google.android.material.button.MaterialButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.tabs.TabLayout
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.Filter
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.icon.extended.Sort
import top.yukonga.miuix.kmp.icon.extended.Timer
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

internal val MiuixModuleTopBarHeight = 56.dp
internal val MiuixModuleTopBarContentOffset = 4.dp
internal val MiuixModuleTitleOpticalOffsetY = 3.dp
internal val MiuixModuleTitleStartPadding = 24.dp
internal val MiuixModuleContentTopSpacing = 16.dp
internal val MiuixTopBarActionSize = 42.dp
internal val MiuixTopBarActionIconSize = 24.dp
internal val MiuixTopBarActionEdgePadding = 14.dp
internal val MiuixTopBarActionSpacing = 6.dp
internal const val MIUIX_MODULE_TITLE_SIZE_SP = 28
internal const val MIUIX_MODULE_TITLE_WEIGHT = 600

object MiuixViewStyler {

    data class Palette(
        val isDark: Boolean,
        val isCustomBgActive: Boolean,
        val background: Int,
        val cardSurface: Int,
        val glassCardSurface: Int,
        val glassBorderColor: Int,
        val surfaceContainerHigh: Int,
        val primary: Int,
        val onPrimary: Int,
        val primaryContainer: Int,
        val secondaryContainer: Int,
        val onSecondaryContainer: Int,
        val error: Int,
        val errorContainer: Int,
        val onErrorContainer: Int,
        val onSurface: Int,
        val onSurfaceSecondary: Int,
        val onSurfaceVariantSummary: Int,
        val outline: Int,
        val dividerLine: Int,
        val incomeRed: Int,
        val expenseGreen: Int
    )

    @JvmStatic
    fun resolvePalette(context: Context): Palette {
        val colorMode = ThemeConfig.getMiuixColorMode(context)
        val isDark = ThemeConfig.isMiuixEffectiveDark(context)
        val isCustomBgActive = ThemeConfig.isMiuixCustomBgActive(context)
        val scheme = resolveMiuixColors(context, colorMode, isDark)
        val cardSurface = scheme.surfaceContainer.toArgb()
        val incomeRed = (if (isDark) FinanceColors.RedDark else FinanceColors.RedLight).toArgb()
        val expenseGreen = (if (isDark) FinanceColors.GreenDark else FinanceColors.GreenLight).toArgb()
        val glassCardSurface = ColorUtils.setAlphaComponent(
            cardSurface, if (isCustomBgActive) MiuixWallpaperGlass.NAV_GLASS_TINT_ALPHA else if (isDark) 184 else 198
        )
        val glassBorderColor = ColorUtils.setAlphaComponent(Color.WHITE, if (isDark) 48 else 192)

        return Palette(
            isDark = isDark,
            isCustomBgActive = isCustomBgActive,
            background = scheme.background.toArgb(),
            cardSurface = cardSurface,
            glassCardSurface = glassCardSurface,
            glassBorderColor = glassBorderColor,
            surfaceContainerHigh = scheme.surfaceContainerHigh.toArgb(),
            primary = scheme.primary.toArgb(),
            onPrimary = scheme.onPrimary.toArgb(),
            primaryContainer = scheme.primaryContainer.toArgb(),
            secondaryContainer = scheme.secondaryContainer.toArgb(),
            onSecondaryContainer = scheme.onSecondaryContainer.toArgb(),
            error = scheme.error.toArgb(),
            errorContainer = scheme.errorContainer.toArgb(),
            onErrorContainer = scheme.onErrorContainer.toArgb(),
            onSurface = scheme.onSurface.toArgb(),
            onSurfaceSecondary = scheme.onSurfaceSecondary.toArgb(),
            onSurfaceVariantSummary = scheme.onSurfaceVariantSummary.toArgb(),
            outline = scheme.outline.toArgb(),
            dividerLine = scheme.dividerLine.toArgb(),
            incomeRed = incomeRed,
            expenseGreen = expenseGreen
        )
    }

    @JvmStatic
    fun resolveColor(context: Context, @androidx.annotation.ColorRes resId: Int): Int {
        if (!ThemeConfig.isMiuixMode(context)) {
            return androidx.core.content.ContextCompat.getColor(context, resId)
        }
        val palette = resolvePalette(context)
        return when (resId) {
            R.color.app_blue, R.color.bottom_selected, R.color.ai_guide_link -> palette.primary
            R.color.income_red, R.color.budget_progress_exceed -> palette.incomeRed
            R.color.expense_green, R.color.budget_progress_safe -> palette.expenseGreen
            R.color.text_primary, R.color.black, R.color.cat_unselected_text, R.color.bottom_unselected -> palette.onSurface
            R.color.text_secondary, R.color.calendar_lunar_text, R.color.tab_unselected, R.color.icon_secondary -> palette.onSurfaceVariantSummary
            R.color.divider, R.color.divider_color -> palette.dividerLine
            R.color.cat_unselected_bg, R.color.input_bg, R.color.marker_bg -> palette.surfaceContainerHigh
            R.color.cat_selected_text, R.color.selector_text, R.color.text_white -> palette.onPrimary
            R.color.white, R.color.dialog_bg_floating -> palette.cardSurface
            R.color.app_background, R.color.bar_background, R.color.down_background -> palette.background
            else -> androidx.core.content.ContextCompat.getColor(context, resId)
        }
    }

    private fun remapLegacyColor(context: Context, color: Int, palette: Palette): Int? {
        val cAppBlue = androidx.core.content.ContextCompat.getColor(context, R.color.app_blue)
        val cBottomSel = androidx.core.content.ContextCompat.getColor(context, R.color.bottom_selected)
        val cIncomeRed = androidx.core.content.ContextCompat.getColor(context, R.color.income_red)
        val cBudgetExceed = androidx.core.content.ContextCompat.getColor(context, R.color.budget_progress_exceed)
        val cExpenseGreen = androidx.core.content.ContextCompat.getColor(context, R.color.expense_green)
        val cBudgetSafe = androidx.core.content.ContextCompat.getColor(context, R.color.budget_progress_safe)
        val cTextPrimary = androidx.core.content.ContextCompat.getColor(context, R.color.text_primary)
        val cBlack = androidx.core.content.ContextCompat.getColor(context, R.color.black)
        val cTextSecondary = androidx.core.content.ContextCompat.getColor(context, R.color.text_secondary)
        val cLunar = androidx.core.content.ContextCompat.getColor(context, R.color.calendar_lunar_text)
        val cIconSecondary = androidx.core.content.ContextCompat.getColor(context, R.color.icon_secondary)
        val cTabUnselected = androidx.core.content.ContextCompat.getColor(context, R.color.tab_unselected)
        return when (color) {
            cAppBlue, cBottomSel -> palette.primary
            cIncomeRed, cBudgetExceed -> palette.incomeRed
            cExpenseGreen, cBudgetSafe -> palette.expenseGreen
            cTextPrimary, cBlack -> palette.onSurface
            cTextSecondary, cLunar, cIconSecondary, cTabUnselected -> palette.onSurfaceVariantSummary
            else -> null
        }
    }

    private fun remapViewColors(view: View, palette: Palette) {
        val ctx = view.context ?: return
        when (view) {
            is android.widget.ProgressBar -> {
                val tint = view.progressTintList?.defaultColor
                if (tint != null) {
                    remapLegacyColor(ctx, tint, palette)?.let {
                        view.progressTintList = ColorStateList.valueOf(it)
                    }
                }
                if (view.progressBackgroundTintList == null) {
                    view.progressBackgroundTintList = ColorStateList.valueOf(palette.secondaryContainer)
                }
            }
            is ImageView -> {
                if (view !is FloatingActionButton) {
                    val tint = view.imageTintList?.defaultColor
                    if (tint != null) {
                        remapLegacyColor(ctx, tint, palette)?.let {
                            view.imageTintList = ColorStateList.valueOf(it)
                        }
                    }
                }
            }
            is TextView -> {
                if (view !is Button && view !is CompoundButton && view !is EditText) {
                    remapLegacyColor(ctx, view.currentTextColor, palette)?.let {
                        view.setTextColor(it)
                    }
                }
            }
            else -> {
                val bg = view.background
                if (bg is android.graphics.drawable.ColorDrawable) {
                    val cDivider = androidx.core.content.ContextCompat.getColor(ctx, R.color.divider)
                    val cDivider2 = androidx.core.content.ContextCompat.getColor(ctx, R.color.divider_color)
                    if (bg.color == cDivider || bg.color == cDivider2) {
                        view.setBackgroundColor(palette.dividerLine)
                    }
                }
            }
        }
    }

    @JvmStatic
    fun applySystemBars(activity: Activity) {
        val palette = resolvePalette(activity)
        val window = activity.window ?: return
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        val useLightBareText = if (palette.isCustomBgActive) {
            MiuixWallpaperGlass.shouldUseLightBareText(activity)
        } else {
            palette.isDark
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !useLightBareText
            isAppearanceLightNavigationBars = !palette.isDark
        }
    }

    private const val MIUIX_CARD_RADIUS_DP = 16f
    @JvmField
    val TAG_DETAILS_HEADER_KEY: Int = R.id.tag_details_header_view

    @JvmStatic
    fun applyToActivity(activity: Activity) {
        if (!ThemeConfig.isMiuixMode(activity)) return
        if (activity is MainActivity) return
        val contentParent = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val root = contentParent.getChildAt(0) ?: return
        // Skip activities already rendered via Miuix ComposeView
        if (root is ComposeView || hasComposeRoot(root)) return

        applySystemBars(activity)
        val palette = resolvePalette(activity)
        val radiusPx = dpToPx(activity, MIUIX_CARD_RADIUS_DP)
        val activeWallpaper = if (palette.isCustomBgActive) {
            MiuixWallpaperGlass.loadActiveWallpaperDrawable(activity)
        } else null
        if (activeWallpaper != null) {
            root.tag = "miuix_wallpaper_host"
            root.background = activeWallpaper
        } else {
            root.setBackgroundColor(palette.background)
        }
        styleViewTree(root, palette, radiusPx)
        applyTopBarBlurIfEligible(activity, root, palette)
    }

    private fun applyTopBarBlurIfEligible(context: Context, root: View, palette: Palette) {
        val linear = root as? LinearLayout ?: return
        if (linear.orientation != LinearLayout.VERTICAL || linear.childCount < 2) return
        val first = linear.getChildAt(0)
        val second = linear.getChildAt(1)
        if (second is ScrollView || second is NestedScrollView) {
            applyTopBarStyle(context, first, second as ViewGroup, palette)
        }
    }

    private fun hasComposeRoot(view: View): Boolean {
        if (view is ComposeView) return true
        if (view is ViewGroup && view.childCount == 1 && view.getChildAt(0) is ComposeView) {
            return true
        }
        return false
    }

    @JvmStatic
    fun applyHyperOsGlassWindow(context: Context, window: Window?) {
        if (window == null || !ThemeConfig.isMiuixMode(context)) return
        window.setBackgroundDrawableResource(android.R.color.transparent)
        if (ThemeConfig.isMiuixCustomBgActive(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply {
                blurBehindRadius = dpToPx(context, 18f).toInt()
            }
        }
    }

    @JvmStatic
    fun applyHyperOsGlassLayoutParams(context: Context, params: WindowManager.LayoutParams) {
        if (ThemeConfig.isMiuixCustomBgActive(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            params.blurBehindRadius = dpToPx(context, 18f).toInt()
        }
    }

    @JvmStatic
    fun applyToViewTree(context: Context, root: View) {
        if (!ThemeConfig.isMiuixMode(context)) return
        val palette = resolvePalette(context)
        val dialogRadiusPx = dpToPx(context, 28f)
        styleViewTree(root, palette, dialogRadiusPx)

        val dialogCard: CardView? = when {
            root is CardView -> root
            else -> root.findViewById(R.id.window_card_content)
        }
        if (dialogCard != null) {
            dialogCard.radius = dialogRadiusPx
            if (palette.isCustomBgActive) {
                // Miuix custom-bg mode: HyperOS real-time frosted glass card
                MiuixWallpaperGlass.applyGlassToCardView(
                    card = dialogCard,
                    palette = palette,
                    radiusPx = dialogRadiusPx,
                    customTintAlpha = if (palette.isDark) 152 else 172,
                    blurRadiusDp = 28f
                )
                if (dialogCard.childCount > 0) {
                    dialogCard.getChildAt(0).foreground = null
                }
            } else {
                // Standard Miuix mode: solid WindowDialog card
                dialogCard.cardElevation = dpToPx(context, if (palette.isDark) 12f else 8f)
                dialogCard.setCardBackgroundColor(palette.cardSurface)
                if (dialogCard.childCount > 0) {
                    val inner = dialogCard.getChildAt(0)
                    if (palette.isDark) {
                        inner.foreground = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = dialogRadiusPx
                            setColor(Color.TRANSPARENT)
                            setStroke(
                                dpToPx(context, 0.8f).toInt().coerceAtLeast(1),
                                ColorUtils.setAlphaComponent(palette.outline, 90)
                            )
                        }
                    } else {
                        inner.foreground = null
                    }
                }
            }
            dialogCard.alpha = 0f
            dialogCard.scaleX = 0.94f
            dialogCard.scaleY = 0.94f
            dialogCard.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(200L)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
        } else if (palette.isCustomBgActive && root !is com.google.android.material.chip.ChipGroup) {
            // Non-CardView dialogs (e.g. AlertDialog / LinearLayout / ScrollView root)
            val existingBg = root.background
            if (existingBg !is MiuixWallpaperGlass.MiuixFrostedGlassDrawable) {
                root.background = MiuixWallpaperGlass.createGlassDrawable(
                    hostView = root,
                    palette = palette,
                    radii = FloatArray(8) { dialogRadiusPx },
                    drawBorder = true,
                    customTintAlpha = if (palette.isDark) 152 else 172
                )
            }
        }
    }

    @JvmStatic
    fun applyHyperOsGlassToCard(context: Context, card: CardView?) {
        if (card == null || !ThemeConfig.isMiuixMode(context)) return
        val palette = resolvePalette(context)
        val radiusPx = dpToPx(context, MIUIX_CARD_RADIUS_DP)
        styleCardView(card, palette, radiusPx)
    }

    private fun styleCardView(card: CardView, palette: Palette, radiusPx: Float) {
        card.radius = radiusPx
        card.cardElevation = 0f
        val bgColor = card.cardBackgroundColor.defaultColor
        val innerBg = if (card.childCount > 0) card.getChildAt(0).background else null
        val alreadyGlass = innerBg is MiuixWallpaperGlass.MiuixFrostedGlassDrawable
        if (alreadyGlass || (bgColor != Color.TRANSPARENT && isNeutralColor(bgColor))) {
            if (palette.isCustomBgActive) {
                MiuixWallpaperGlass.applyGlassToCardView(card, palette, radiusPx)
            } else {
                if (alreadyGlass && card.childCount > 0) {
                    card.getChildAt(0).background = null
                }
                card.setCardBackgroundColor(palette.cardSurface)
                card.foreground = null
            }
        }
    }

    @JvmStatic
    fun applyToFragmentRoot(context: Context, root: View) {
        if (!ThemeConfig.isMiuixMode(context)) return
        val palette = resolvePalette(context)
        val radiusPx = dpToPx(context, MIUIX_CARD_RADIUS_DP)

        root.setBackgroundColor(if (palette.isCustomBgActive) Color.TRANSPARENT else palette.background)
        styleViewTree(root, palette, radiusPx)

        // Apply layout-specific top (status bar) and bottom (nav bar) clearances once insets are known
        val applyInsets: (Int, Int) -> Unit = { statusBarTopPx, navBarBottomPx ->
            applyFragmentClearances(context, root, palette, statusBarTopPx, navBarBottomPx)
        }

        val rootInsets = ViewCompat.getRootWindowInsets(root)
            ?: (context as? android.app.Activity)?.window?.decorView?.let { ViewCompat.getRootWindowInsets(it) }
        val initialTop = rootInsets?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
        val initialBottom = rootInsets?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        applyInsets(initialTop, initialBottom)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            applyInsets(top, bottom)
            insets
        }
    }

    private fun applyFragmentClearances(
        context: Context,
        root: View,
        palette: Palette,
        statusBarTopPx: Int,
        navBarBottomPx: Int
    ) {
        val dp12 = dpToPx(context, 12f).toInt()
        val dp16 = dpToPx(context, 16f).toInt()
        val dp20 = dpToPx(context, 20f).toInt()
        // Floating pill height (62dp) + vertical margins (20dp) + breathing gap (8dp) = 90dp
        val floatingPillClearance = dpToPx(context, 90f).toInt() + navBarBottomPx

        val headerBg = if (palette.isCustomBgActive) Color.TRANSPARENT else palette.background
        // 1. RecordFragment: unify header backgrounds, offset below status bar, replace top-left menu icon with Miuix More, lift card_stats above floating bar, align FAB
        root.findViewById<View>(R.id.layout_top_bar)?.let { topBar ->
            topBar.setBackgroundColor(headerBg)
            val lp = topBar.layoutParams as? ViewGroup.MarginLayoutParams
            if (lp != null && lp.topMargin != statusBarTopPx) {
                lp.topMargin = statusBarTopPx
                topBar.layoutParams = lp
            }
        }
        root.findViewById<ImageButton>(R.id.btn_settings_menu)?.let { btnMenu ->
            attachMiuixRecordMenuButton(context, btnMenu)
        }
        root.findViewById<View>(R.id.tv_month_label)?.setBackgroundColor(headerBg)
        root.findViewById<View>(R.id.layout_week_header)?.setBackgroundColor(headerBg)

        if (palette.isCustomBgActive) {
            val useLightBare = MiuixWallpaperGlass.shouldUseLightBareText(context)
            root.findViewById<TextView>(R.id.tv_month_title)?.let { applyBareWallpaperText(it, useLightBare, false) }
            root.findViewById<TextView>(R.id.tv_month_label)?.let { applyBareWallpaperText(it, useLightBare, false) }
            root.findViewById<ImageView>(R.id.btn_prev_month)?.let { applyBareWallpaperIcon(it, useLightBare) }
            root.findViewById<ImageView>(R.id.btn_next_month)?.let { applyBareWallpaperIcon(it, useLightBare) }
            root.findViewById<ViewGroup>(R.id.layout_week_header)?.let { weekHeader ->
                for (i in 0 until weekHeader.childCount) {
                    (weekHeader.getChildAt(i) as? TextView)?.let { tv ->
                        applyBareWallpaperText(tv, useLightBare, true)
                    }
                }
            }
            root.findViewById<TextView>(R.id.tv_top_title)?.let { applyBareWallpaperText(it, useLightBare, false) }
            listOf(
                R.id.tv_list_title,
                R.id.tv_goals_title,
                R.id.tv_trend_title,
                R.id.tv_expense_title,
                R.id.tv_income_title,
                R.id.tv_summary_title,
                R.id.tv_income_summary_title,
                R.id.tv_overtime_title,
                R.id.tv_current_date_range,
                R.id.tv_statistics_summary
            ).forEach { id ->
                root.findViewById<TextView>(id)?.let { tv ->
                    if (!isInsideGlassCard(tv, root)) {
                        applyBareWallpaperText(tv, useLightBare, id == R.id.tv_statistics_summary)
                    }
                }
            }
            listOf(R.id.btn_prev, R.id.btn_next).forEach { id ->
                root.findViewById<ImageView>(id)?.let { iv ->
                    if (!isInsideGlassCard(iv, root)) {
                        applyBareWallpaperIcon(iv, useLightBare)
                    }
                }
            }
        }

        root.findViewById<View>(R.id.card_stats)?.let { cardStats ->
            val lp = cardStats.layoutParams as? ViewGroup.MarginLayoutParams
            if (lp != null) {
                lp.bottomMargin = floatingPillClearance
                lp.marginStart = dp16
                lp.marginEnd = dp16
                cardStats.layoutParams = lp
            }
        }

        root.findViewById<View>(R.id.btn_quick_record)?.let { fab ->
            val lp = fab.layoutParams as? ViewGroup.MarginLayoutParams
            if (lp != null) {
                lp.marginEnd = dp16
                lp.bottomMargin = dp12
                fab.layoutParams = lp
            }
            if (fab is FloatingActionButton) {
                MiuixWallpaperGlass.applyGlassToFab(fab, palette)
            }
        }

        root.findViewById<View>(R.id.calendar_pager)?.let { cal ->
            cal.setBackgroundColor(Color.TRANSPARENT)
        }

        // 2. AssetsFragment: move transfer & add FABs to top bar right with Miuix icons
        root.findViewById<View>(R.id.fab_container)?.let { fabContainer ->
            fabContainer.visibility = View.GONE
            val transferFab = root.findViewById<View>(R.id.fab_transfer_asset)
            val addFab = root.findViewById<View>(R.id.fab_add_asset)
            val actions = buildList<Triple<ImageVector, String, () -> Unit>> {
                if (transferFab != null) {
                    add(Triple(miuixTransferIcon(), "转移资产") { transferFab.performClick() })
                }
                if (addFab != null) {
                    add(Triple(MiuixIcons.Regular.Add, "添加资产") { addFab.performClick() })
                }
            }
            attachMiuixTopBarActions(context, root.findViewById(R.id.tv_top_title), palette, actions, statusBarTopPx)
        }
        root.findViewById<RecyclerView>(R.id.rv_assets_list)?.let { rv ->
            val targetBottom = floatingPillClearance + dp16
            rv.setPadding(rv.paddingLeft, rv.paddingTop, rv.paddingRight, targetBottom)
            rv.clipToPadding = false
        }

        // 3. BudgetFragment: move history & add-goal FABs to top bar right with Miuix icons
        root.findViewById<View>(R.id.fab_container_budget)?.let { fabContainer ->
            fabContainer.visibility = View.GONE
            val historyFab = root.findViewById<View>(R.id.btn_budget_history)
            val addGoalFab = root.findViewById<View>(R.id.btn_add_goal)
            val actions = buildList<Triple<ImageVector, String, () -> Unit>> {
                if (historyFab != null) {
                    add(Triple(miuixHistoryIcon(), "预算历史") { historyFab.performClick() })
                }
                if (addGoalFab != null) {
                    add(Triple(MiuixIcons.Regular.Add, "添加目标") { addGoalFab.performClick() })
                }
            }
            attachMiuixTopBarActions(context, root.findViewById(R.id.tv_top_title), palette, actions, statusBarTopPx)
        }
        root.findViewById<View>(R.id.card_month_summary)?.let { summary ->
            val params = summary.layoutParams as? ViewGroup.MarginLayoutParams
            val spacing = dpToPx(context, MiuixModuleContentTopSpacing.value).toInt()
            if (params != null && params.topMargin != spacing) {
                params.topMargin = spacing
                summary.layoutParams = params
            }
        }
        root.findViewById<ViewPager2>(R.id.vp_budget)?.let { vp ->
            root.findViewById<com.google.android.material.tabs.TabLayout>(R.id.tab_layout_budget)?.let { tabLayout ->
                if (tabLayout.visibility == View.VISIBLE) {
                    attachMiuixBudgetTabRow(context, tabLayout, vp)
                }
            }
        }

        // 4. DetailsFragment & StatsFragment: lift FAB, replace 年/月/周 RadioGroup with Miuix TabRow, and scroll cleanly behind floating glass pill
        val scrollClearance = floatingPillClearance + dp16
        root.findViewById<View>(R.id.root_layout_details)?.setBackgroundColor(headerBg)
        val detailsHeader = root.getTag(TAG_DETAILS_HEADER_KEY) as? View
        val detailsSearchRoot: View = detailsHeader ?: root
        if (detailsHeader != null && detailsHeader.tag != "miuix_details_header_styled") {
            detailsHeader.tag = "miuix_details_header_styled"
            styleViewTree(detailsHeader, palette, dp16.toFloat())
            if (palette.isCustomBgActive) {
                val useLightBare = MiuixWallpaperGlass.shouldUseLightBareText(context)
                detailsHeader.findViewById<TextView>(R.id.tv_current_date_range)?.let {
                    applyBareWallpaperText(it, useLightBare, false)
                }
                detailsHeader.findViewById<ImageView>(R.id.btn_prev)?.let { applyBareWallpaperIcon(it, useLightBare) }
                detailsHeader.findViewById<ImageView>(R.id.btn_next)?.let { applyBareWallpaperIcon(it, useLightBare) }
            }
        }
        val detailsFilterBtn = detailsSearchRoot.findViewById<View>(R.id.btn_filter)
        if (detailsFilterBtn != null) {
            detailsFilterBtn.visibility = View.GONE
        }
        detailsSearchRoot.findViewById<RadioGroup>(R.id.rg_time_mode)?.let { rg ->
            attachMiuixTimeTabRow(context, rg)
        }
        root.findViewById<RadioGroup>(R.id.rg_time_scope)?.let { rg ->
            attachMiuixTimeTabRow(context, rg)
        }
        val detailsFab = root.findViewById<View>(R.id.btn_quick_record_details)
        if (detailsFab != null) {
            detailsFab.visibility = View.GONE
        }
        val topTitleForBlur = root.findViewById<View>(R.id.tv_top_title)
        val existingBlurHolder = topTitleForBlur?.tag as? TopBarBlurHolder
        (root.findViewById<ViewGroup>(R.id.scroll_view_details)
            ?: existingBlurHolder?.scrollView?.takeIf { it.id == R.id.scroll_view_details })?.let { sv ->
            sv.setBackgroundColor(headerBg)
            if (sv is androidx.coordinatorlayout.widget.CoordinatorLayout) {
                sv.clipChildren = false
                sv.clipToPadding = false
                sv.findViewById<View>(R.id.appbar_details)?.setBackgroundColor(Color.TRANSPARENT)
                sv.findViewById<View>(R.id.vp_details_pages)?.let { vp ->
                    val listener = vp.getTag(R.id.tag_details_header_view)
                    if (listener is com.example.budgetapp.ui.DetailsPeriodPagerAdapter) {
                        listener.setBottomClearancePx(scrollClearance)
                    }
                }
            } else {
                sv.setPadding(sv.paddingLeft, sv.paddingTop, sv.paddingRight, scrollClearance)
                sv.clipToPadding = false
            }
            applyTopBarStyle(
                context = context,
                titleView = root.findViewById(R.id.tv_top_title),
                scrollView = sv,
                palette = palette,
                rightActionFab = detailsFab,
                statusBarTopPx = statusBarTopPx,
                secondaryActionView = detailsFilterBtn
            )
        }
        val statsSectionsBtn = root.findViewById<View>(R.id.btn_stats_sections)
        if (statsSectionsBtn != null) {
            statsSectionsBtn.visibility = View.GONE
        }
        (root.findViewById<ViewGroup>(R.id.scroll_view_stats)
            ?: existingBlurHolder?.scrollView?.takeIf { it.id == R.id.scroll_view_stats })?.let { sv ->
            sv.setBackgroundColor(headerBg)
            if (sv is androidx.coordinatorlayout.widget.CoordinatorLayout) {
                sv.clipChildren = false
                sv.clipToPadding = false
                sv.findViewById<View>(R.id.appbar_stats)?.setBackgroundColor(Color.TRANSPARENT)
                sv.findViewById<View>(R.id.vp_stats_pages)?.let { vp ->
                    val pagerAdapter = vp.getTag(R.id.tag_details_header_view)
                    if (pagerAdapter is com.example.budgetapp.ui.StatsFragment.StatsPeriodPagerAdapter) {
                        pagerAdapter.setBottomClearancePx(scrollClearance)
                    }
                }
            } else {
                sv.setPadding(sv.paddingLeft, sv.paddingTop, sv.paddingRight, scrollClearance)
                sv.clipToPadding = false
            }
            applyTopBarStyle(
                context = context,
                titleView = root.findViewById(R.id.tv_top_title),
                scrollView = sv,
                palette = palette,
                statusBarTopPx = statusBarTopPx,
                secondaryActionView = statsSectionsBtn
            )
        }
    }

    private fun isInsideGlassCard(view: View, stopAt: View): Boolean {
        var cur = view.parent
        while (cur is View && cur !== stopAt) {
            if (cur is CardView || cur.background is MiuixWallpaperGlass.MiuixFrostedGlassDrawable) {
                return true
            }
            cur = cur.parent
        }
        return false
    }

    @JvmStatic
    fun applyBareWallpaperText(tv: TextView, useLight: Boolean, isSecondary: Boolean) {
        if (useLight) {
            tv.setTextColor(if (isSecondary) Color.parseColor("#E0FFFFFF") else Color.parseColor("#F8FFFFFF"))
            val radius = dpToPx(tv.context, 3f)
            val dy = dpToPx(tv.context, 1f)
            tv.setShadowLayer(radius, 0f, dy, Color.parseColor("#66000000"))
        } else {
            tv.setTextColor(if (isSecondary) Color.parseColor("#C2222222") else Color.parseColor("#EB111111"))
            tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
        }
    }

    private fun applyBareWallpaperIcon(iv: ImageView, useLight: Boolean) {
        val tint = if (useLight) Color.parseColor("#F5FFFFFF") else Color.parseColor("#EB111111")
        iv.imageTintList = ColorStateList.valueOf(tint)
    }

    private val cachedTransferIcon: ImageVector by lazy {
        ImageVector.Builder(
            name = "MiuixTransfer",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            val stroke = SolidColor(androidx.compose.ui.graphics.Color.Black)
            // Top right-pointing arrow
            path(
                stroke = stroke,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 8.2f)
                lineTo(19.5f, 8.2f)
                moveTo(15.6f, 4.5f)
                lineTo(19.5f, 8.2f)
                lineTo(15.6f, 11.9f)
            }
            // Bottom left-pointing arrow
            path(
                stroke = stroke,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19.5f, 15.8f)
                lineTo(4.5f, 15.8f)
                moveTo(8.4f, 12.1f)
                lineTo(4.5f, 15.8f)
                lineTo(8.4f, 19.5f)
            }
        }.build()
    }

    private val cachedHistoryIcon: ImageVector by lazy {
        ImageVector.Builder(
            name = "MiuixHistory",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            val stroke = SolidColor(androidx.compose.ui.graphics.Color.Black)
            // Counter-clockwise history arc
            path(
                stroke = stroke,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.6f, 12.0f)
                arcTo(
                    horizontalEllipseRadius = 7.7f,
                    verticalEllipseRadius = 7.7f,
                    theta = 0f,
                    isMoreThanHalf = true,
                    isPositiveArc = false,
                    x1 = 6.7f,
                    y1 = 6.7f
                )
                lineTo(4.5f, 8.8f)
            }
            // Arrow head at top-left
            path(
                stroke = stroke,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 5.2f)
                lineTo(4.5f, 8.8f)
                lineTo(8.1f, 8.8f)
            }
            // Clock hands
            path(
                stroke = stroke,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12.3f, 8.2f)
                lineTo(12.3f, 12.3f)
                lineTo(15.4f, 14.1f)
            }
        }.build()
    }

    internal fun miuixTransferIcon(): ImageVector = cachedTransferIcon
    internal fun miuixHistoryIcon(): ImageVector = cachedHistoryIcon

    private fun attachMiuixRecordMenuButton(context: Context, btnMenu: ImageButton) {
        val parent = btnMenu.parent as? android.widget.RelativeLayout ?: return
        val existing = parent.findViewWithTag<View>("miuix_settings_menu_compose")
        val isMinimalist = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getBoolean("minimalist_mode", false)
        if (existing != null) {
            existing.visibility = if (isMinimalist) View.GONE else View.VISIBLE
            return
        }

        // Hide original hamburger drawable while preserving its click listener
        btnMenu.setImageDrawable(null)
        btnMenu.background = null

        val composeBtn = ComposeView(context).apply {
            tag = "miuix_settings_menu_compose"
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            layoutParams = android.widget.RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                addRule(android.widget.RelativeLayout.ALIGN_PARENT_END)
                addRule(android.widget.RelativeLayout.CENTER_VERTICAL)
                marginEnd = dpToPx(context, 10f).toInt()
            }
            visibility = if (isMinimalist) View.GONE else View.VISIBLE
            setContent {
                BudgetMiuixTheme {
                    MiuixTopBarCircleButton(
                        imageVector = MiuixIcons.Regular.More,
                        contentDescription = "菜单",
                        onClick = { btnMenu.performClick() }
                    )
                }
            }
        }
        parent.addView(composeBtn)
    }

    private fun attachMiuixTopBarActions(
        context: Context,
        titleView: View?,
        palette: Palette,
        actions: List<Triple<ImageVector, String, () -> Unit>>,
        statusBarTopPx: Int = 0
    ) {
        if (titleView == null || actions.isEmpty()) return
        val titleHeightPx = dpToPx(context, MiuixModuleTopBarHeight.value).toInt()
        if (titleView.tag == "miuix_header_actions_applied") {
            val headerHost = titleView.parent as? FrameLayout
            if (headerHost != null) {
                val targetH = statusBarTopPx + titleHeightPx
                if (headerHost.layoutParams.height != targetH || headerHost.paddingTop != statusBarTopPx) {
                    headerHost.layoutParams = headerHost.layoutParams.apply { height = targetH }
                    headerHost.setPadding(0, statusBarTopPx, 0, 0)
                }
            }
            return
        }
        val parent = titleView.parent as? LinearLayout ?: return
        val idx = parent.indexOfChild(titleView)
        if (idx < 0) return
        titleView.tag = "miuix_header_actions_applied"

        parent.removeView(titleView)

        val headerHost = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                statusBarTopPx + titleHeightPx
            )
            setPadding(0, statusBarTopPx, 0, 0)
            setBackgroundColor(if (palette.isCustomBgActive) Color.TRANSPARENT else palette.background)
        }
        titleView.setBackgroundColor(Color.TRANSPARENT)
        titleView.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            titleHeightPx
        )
        headerHost.addView(titleView)

        val actionsCompose = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                marginEnd = dpToPx(context, MiuixTopBarActionEdgePadding.value).roundToInt()
                topMargin = moduleActionTopInsetPx(context)
            }
            setContent {
                BudgetMiuixTheme {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(MiuixTopBarActionSpacing),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        actions.forEach { (icon, desc, onClick) ->
                            MiuixTopBarCircleButton(
                                imageVector = icon,
                                contentDescription = desc,
                                onClick = onClick
                            )
                        }
                    }
                }
            }
        }
        headerHost.addView(actionsCompose)
        parent.addView(headerHost, idx)
    }

    private data class TopBarBlurHolder(
        val hazeHost: MiuixHazeScrollHost,
        val titleView: View,
        val actionBtn: View?,
        val baseScrollPadTop: Int,
        val scrollView: ViewGroup
    )

    private fun applyTopBarStyle(
        context: Context,
        titleView: View?,
        scrollView: ViewGroup,
        palette: Palette,
        rightActionFab: View? = null,
        statusBarTopPx: Int = 0,
        secondaryActionView: View? = null
    ) {
        if (titleView == null) return
        val style = ThemeConfig.getMiuixTopBarStyle(context)
        val showRightAction = rightActionFab != null &&
            context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                .getBoolean("details_quick_button", true)
        val hasAnyAction = showRightAction || secondaryActionView != null
        val titleHeightPx = dpToPx(context, MiuixModuleTopBarHeight.value).toInt()

        if (style != ThemeConfig.MIUIX_TOPBAR_GRADIENT_BLUR) {
            val plainHeaderBg = if (palette.isCustomBgActive) Color.TRANSPARENT else palette.background
            if (titleView.tag == "miuix_topbar_plain_action_applied") {
                val headerHost = titleView.parent as? FrameLayout
                if (headerHost != null) {
                    headerHost.layoutParams = headerHost.layoutParams.apply { height = statusBarTopPx + titleHeightPx }
                    headerHost.setPadding(0, statusBarTopPx, 0, 0)
                }
                return
            }
            titleView.setBackgroundColor(plainHeaderBg)
            if (hasAnyAction) {
                val parent = titleView.parent as? LinearLayout ?: return
                val idx = parent.indexOfChild(titleView)
                if (idx >= 0) {
                    titleView.tag = "miuix_topbar_plain_action_applied"
                    parent.removeView(titleView)
                    val headerHost = FrameLayout(context).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            statusBarTopPx + titleHeightPx
                        )
                        setPadding(0, statusBarTopPx, 0, 0)
                        setBackgroundColor(plainHeaderBg)
                    }
                    titleView.layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        titleHeightPx
                    )
                    headerHost.addView(titleView)
                    val actionsRow = createTopBarActionRow(
                        context = context,
                        palette = palette,
                        filterView = secondaryActionView,
                        quickRecordFab = if (showRightAction) rightActionFab else null
                    )
                    headerHost.addView(actionsRow)
                    parent.addView(headerHost, idx)
                }
            } else {
                titleView.layoutParams = titleView.layoutParams.apply { height = statusBarTopPx + titleHeightPx }
                titleView.setPadding(titleView.paddingLeft, statusBarTopPx, titleView.paddingRight, titleView.paddingBottom)
            }
            return
        }
        val blurExtraPx = dpToPx(context, 60f).toInt()
        val actionTopOffsetPx = moduleActionTopInsetPx(context)
        // If already reparented, just update status-bar top offsets cleanly on inset changes
        val existingHolder = titleView.tag as? TopBarBlurHolder
        if (existingHolder != null) {
            titleView.background = null
            val targetPadTop = existingHolder.baseScrollPadTop + statusBarTopPx + titleHeightPx
            val coordinatorControlsHeader = scrollView.findViewById<View>(R.id.details_controls_header)
                ?: scrollView.findViewById<View>(R.id.stats_controls_header)
            if (scrollView is androidx.coordinatorlayout.widget.CoordinatorLayout && coordinatorControlsHeader != null) {
                if (scrollView.paddingTop != 0) {
                    scrollView.setPadding(scrollView.paddingLeft, 0, scrollView.paddingRight, scrollView.paddingBottom)
                }
                if (coordinatorControlsHeader.paddingTop != targetPadTop) {
                    coordinatorControlsHeader.setPadding(
                        coordinatorControlsHeader.paddingLeft,
                        targetPadTop,
                        coordinatorControlsHeader.paddingRight,
                        coordinatorControlsHeader.paddingBottom
                    )
                }
            } else if (scrollView.paddingTop != targetPadTop) {
                scrollView.setPadding(scrollView.paddingLeft, targetPadTop, scrollView.paddingRight, scrollView.paddingBottom)
            }
            existingHolder.hazeHost.barHeightPx.intValue = statusBarTopPx + blurExtraPx
            val titleLp = existingHolder.titleView.layoutParams as? FrameLayout.LayoutParams
            if (titleLp != null && titleLp.topMargin != statusBarTopPx) {
                titleLp.topMargin = statusBarTopPx
                existingHolder.titleView.layoutParams = titleLp
            }
            val btnLp = existingHolder.actionBtn?.layoutParams as? FrameLayout.LayoutParams
            val targetBtnTop = statusBarTopPx + actionTopOffsetPx
            if (btnLp != null && btnLp.topMargin != targetBtnTop) {
                btnLp.topMargin = targetBtnTop
                existingHolder.actionBtn.layoutParams = btnLp
            }
            return
        }
        val parent = titleView.parent as? LinearLayout ?: return
        if (scrollView.parent !== parent) return

        val titleIndex = parent.indexOfChild(titleView)
        if (titleIndex < 0) return

        val coordinatorControlsHeader = scrollView.findViewById<View>(R.id.details_controls_header)
            ?: scrollView.findViewById<View>(R.id.stats_controls_header)
        val isCoordinatorHeader = scrollView is androidx.coordinatorlayout.widget.CoordinatorLayout && coordinatorControlsHeader != null
        val baseScrollPadTop = if (isCoordinatorHeader) coordinatorControlsHeader.paddingTop else scrollView.paddingTop
        parent.removeView(titleView)
        parent.removeView(scrollView)

        val overlayHost = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Scroll content extends all the way underneath the top bar AND status bar so content glides behind both
        scrollView.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        if (isCoordinatorHeader) {
            scrollView.setPadding(scrollView.paddingLeft, 0, scrollView.paddingRight, scrollView.paddingBottom)
            coordinatorControlsHeader.setPadding(
                coordinatorControlsHeader.paddingLeft,
                baseScrollPadTop + statusBarTopPx + titleHeightPx,
                coordinatorControlsHeader.paddingRight,
                coordinatorControlsHeader.paddingBottom
            )
        } else {
            scrollView.setPadding(
                scrollView.paddingLeft,
                baseScrollPadTop + statusBarTopPx + titleHeightPx,
                scrollView.paddingRight,
                scrollView.paddingBottom
            )
        }
        scrollView.clipToPadding = false

        // Real Haze (same as Miuix settings pages): XML scroll content is the hazeSource,
        // a Compose hazeEffect draws the identical 25dp progressive vertical-gradient blur.
        val hazeHost = MiuixHazeScrollHost(
            context = context,
            scrollView = scrollView,
            bgColor = palette.background,
            isDark = palette.isDark,
            customBg = palette.isCustomBgActive,
            initialBarHeightPx = statusBarTopPx + blurExtraPx
        )
        hazeHost.composeView.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        overlayHost.addView(hazeHost.composeView)
        run {
            val hazeFadePx = dpToPx(context, 28f).coerceAtLeast(1f)
            val appBar = scrollView.findViewById<com.google.android.material.appbar.AppBarLayout>(R.id.appbar_details)
                ?: scrollView.findViewById<com.google.android.material.appbar.AppBarLayout>(R.id.appbar_stats)
            val rv = scrollView as? RecyclerView
            if (appBar != null) {
                appBar.addOnOffsetChangedListener(com.google.android.material.appbar.AppBarLayout.OnOffsetChangedListener { _, verticalOffset ->
                    hazeHost.progress.floatValue = (-verticalOffset / hazeFadePx).coerceIn(0f, 1f)
                })
            } else if (rv != null) {
                rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                        val offset = recyclerView.computeVerticalScrollOffset()
                        hazeHost.progress.floatValue = (offset / hazeFadePx).coerceIn(0f, 1f)
                    }
                })
            } else {
                val updateHazeProgress = android.view.ViewTreeObserver.OnScrollChangedListener {
                    hazeHost.progress.floatValue = (scrollView.scrollY / hazeFadePx).coerceIn(0f, 1f)
                }
                scrollView.viewTreeObserver.addOnScrollChangedListener(updateHazeProgress)
                scrollView.setOnScrollChangeListener { _, _, _, _, _ ->
                    hazeHost.progress.floatValue = (scrollView.scrollY / hazeFadePx).coerceIn(0f, 1f)
                }
            }
        }

        // Title sits cleanly below status bar over the blurred gradient backdrop
        titleView.background = null
        titleView.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            titleHeightPx,
            Gravity.TOP
        ).apply {
            topMargin = statusBarTopPx
        }
        overlayHost.addView(titleView)

        // Right-side action buttons (Filter + Quick Record) that morph into HyperOS circular solid pills on scroll
        var createdActionBtn: View? = null
        if (hasAnyAction) {
            val actionsRow = createTopBarActionRow(
                context = context,
                palette = palette,
                filterView = secondaryActionView,
                quickRecordFab = if (showRightAction) rightActionFab else null
            )
            (actionsRow.layoutParams as? FrameLayout.LayoutParams)?.topMargin = statusBarTopPx + actionTopOffsetPx
            createdActionBtn = actionsRow
            overlayHost.addView(actionsRow)
            val fadeRangePx = dpToPx(context, 28f).coerceAtLeast(1f)
            val strokePx = dpToPx(context, 0.6f).toInt().coerceAtLeast(1)
            val maxElevationPx = dpToPx(context, 4f)
            val appBarForPills = scrollView.findViewById<com.google.android.material.appbar.AppBarLayout>(R.id.appbar_details)
                ?: scrollView.findViewById<com.google.android.material.appbar.AppBarLayout>(R.id.appbar_stats)
            val rvForPills = scrollView as? RecyclerView
            val updatePillsWithOffset: (Int) -> Unit = { offset ->
                val progress = (offset / fadeRangePx).coerceIn(0f, 1f)
                val bgAlpha = ((if (palette.isDark) 0.94f else 0.96f) * 255f * progress).toInt().coerceIn(0, 255)
                val borderAlpha = ((if (palette.isDark) 0.35f else 0.28f) * 255f * progress).toInt().coerceIn(0, 255)
                for (i in 0 until actionsRow.childCount) {
                    val child = actionsRow.getChildAt(i)
                    val pillBg = child.background as? GradientDrawable
                    pillBg?.setColor(ColorUtils.setAlphaComponent(palette.cardSurface, bgAlpha))
                    pillBg?.setStroke(strokePx, ColorUtils.setAlphaComponent(palette.outline, borderAlpha))
                    child.elevation = maxElevationPx * progress
                }
            }
            val updatePills: () -> Unit = {
                val offset = rvForPills?.computeVerticalScrollOffset() ?: scrollView.scrollY
                updatePillsWithOffset(offset)
            }
            updatePills()
            if (appBarForPills != null) {
                appBarForPills.addOnOffsetChangedListener(com.google.android.material.appbar.AppBarLayout.OnOffsetChangedListener { _, verticalOffset ->
                    updatePillsWithOffset(-verticalOffset)
                })
            } else if (rvForPills != null) {
                rvForPills.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                        updatePills()
                    }
                })
            } else {
                scrollView.viewTreeObserver.addOnScrollChangedListener(updatePills)
            }
        }

        titleView.tag = TopBarBlurHolder(hazeHost, titleView, createdActionBtn, baseScrollPadTop, scrollView)
        parent.addView(overlayHost, titleIndex)
    }

    private fun attachMiuixListTopBlur(
        context: Context,
        listView: View,
        palette: Palette
    ) {
        if (ThemeConfig.getMiuixTopBarStyle(context) != ThemeConfig.MIUIX_TOPBAR_GRADIENT_BLUR) return
        if (listView.tag == "miuix_list_top_blur_applied") return
        val parent = listView.parent as? LinearLayout ?: return
        val idx = parent.indexOfChild(listView)
        if (idx < 0) return
        listView.tag = "miuix_list_top_blur_applied"

        val originalLp = listView.layoutParams
        parent.removeView(listView)

        val host = FrameLayout(context).apply {
            layoutParams = originalLp
        }
        listView.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        host.addView(listView)

        val fadeRangePx = dpToPx(context, 28f).coerceAtLeast(1f)
        val blurHeightPx = dpToPx(context, 64f).toInt()
        val blurView = MiuixTopBarBlurView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                blurHeightPx,
                Gravity.TOP
            )
            isClickable = false
            isFocusable = false
        }

        val progressProvider: () -> Float = when (listView) {
            is RecyclerView -> {
                { (listView.computeVerticalScrollOffset() / fadeRangePx).coerceIn(0f, 1f) }
            }
            is ViewPager2 -> {
                {
                    val activeRv = findActiveBudgetRecyclerView(listView)
                    val offset = activeRv?.computeVerticalScrollOffset() ?: 0
                    (offset / fadeRangePx).coerceIn(0f, 1f)
                }
            }
            else -> {
                { (listView.scrollY / fadeRangePx).coerceIn(0f, 1f) }
            }
        }

        blurView.bind(
            source = listView,
            surfaceColor = palette.background,
            blurRadiusDp = 25f,
            customBgMode = palette.isCustomBgActive,
            scrollProgressProvider = progressProvider
        )
        if (listView is RecyclerView) {
            listView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    blurView.invalidate()
                }
            })
        }
        host.addView(blurView)
        parent.addView(host, idx)
    }

    private fun findActiveBudgetRecyclerView(vp: ViewPager2): RecyclerView? {
        val pagerRv = vp.getChildAt(0) as? RecyclerView ?: return null
        val holder = pagerRv.findViewHolderForAdapterPosition(vp.currentItem) ?: return null
        return findFirstNestedRecyclerView(holder.itemView)
    }

    private fun findFirstNestedRecyclerView(view: View): RecyclerView? {
        if (view is RecyclerView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findFirstNestedRecyclerView(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun attachMiuixDetailsFilterButton(context: Context, btnFilter: ImageButton) {
        val parent = btnFilter.parent as? ViewGroup ?: return
        if (btnFilter.tag == "miuix_filter_icon_applied") return
        btnFilter.tag = "miuix_filter_icon_applied"

        val idx = parent.indexOfChild(btnFilter)
        if (idx < 0) return

        val composeBtn = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            layoutParams = LinearLayout.LayoutParams(
                dpToPx(context, 42f).toInt(),
                dpToPx(context, 42f).toInt()
            ).apply {
                marginEnd = dpToPx(context, 6f).toInt()
            }
            setContent {
                BudgetMiuixTheme {
                    IconButton(
                        onClick = { btnFilter.performClick() },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Regular.Filter,
                            contentDescription = "筛选",
                            tint = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }
        btnFilter.visibility = View.GONE
        parent.addView(composeBtn, idx)
    }

    private fun moduleActionTopInsetPx(context: Context): Int {
        val titleHeight = dpToPx(context, MiuixModuleTopBarHeight.value).roundToInt()
        val actionHeight = dpToPx(context, MiuixTopBarActionSize.value).roundToInt()
        return ((titleHeight - actionHeight) / 2f).roundToInt() + moduleTopBarContentOffsetPx(context)
    }

    private fun createTopBarActionRow(
        context: Context,
        palette: Palette,
        filterView: View?,
        quickRecordFab: View?
    ): LinearLayout {
        val sizePx = dpToPx(context, MiuixTopBarActionSize.value).roundToInt()
        val iconSizePx = dpToPx(context, MiuixTopBarActionIconSize.value).roundToInt()
        val iconInsetPx = ((sizePx - iconSizePx) / 2f).roundToInt()
        val gapPx = dpToPx(context, MiuixTopBarActionSpacing.value).roundToInt()
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                marginEnd = dpToPx(context, MiuixTopBarActionEdgePadding.value).roundToInt()
                topMargin = moduleActionTopInsetPx(context)
            }
        }
        fun buildPillBtn(
            icon: ImageVector,
            desc: String,
            marginEnd: Int,
            onClick: () -> Unit,
            onLongClick: (() -> Boolean)? = null
        ): FrameLayout {
            val btn = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(sizePx, sizePx).apply {
                    this.marginEnd = marginEnd
                }
                contentDescription = desc
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
                if (onLongClick != null) {
                    isLongClickable = true
                    setOnLongClickListener { onLongClick() }
                }
            }
            btn.background = if (palette.isCustomBgActive) {
                MiuixWallpaperGlass.createUniformGlassDrawable(
                    hostView = btn,
                    palette = palette,
                    radiusDp = MiuixTopBarActionSize.value / 2f,
                    drawBorder = true
                )
            } else {
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.TRANSPARENT)
                }
            }
            val iconCompose = ComposeView(context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                layoutParams = FrameLayout.LayoutParams(
                    iconSizePx,
                    iconSizePx,
                    Gravity.TOP or Gravity.START
                ).apply {
                    topMargin = iconInsetPx
                    marginStart = iconInsetPx
                }
                isClickable = false
                isFocusable = false
                setContent {
                    BudgetMiuixTheme {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.size(MiuixTopBarActionIconSize)
                        )
                    }
                }
            }
            btn.addView(iconCompose)
            return btn
        }
        if (filterView != null) {
            val isStatsSections = filterView.id == R.id.btn_stats_sections
            if (isStatsSections) {
                val hideReport = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                    .getBoolean("hide_financial_report", false)
                val reportBtn = buildPillBtn(
                    icon = MiuixStatsSectionDialogHelper.FinancialReportIcon,
                    desc = "财务体检报告",
                    marginEnd = gapPx,
                    onClick = { MiuixFinancialReportActivity.start(context) }
                ).apply {
                    tag = "miuix_financial_report_btn"
                    visibility = if (hideReport) View.GONE else View.VISIBLE
                }
                row.addView(reportBtn)
            }
            row.addView(
                buildPillBtn(
                    icon = if (isStatsSections) MiuixStatsSectionDialogHelper.StatsSectionsIcon else MiuixIcons.Regular.Filter,
                    desc = if (isStatsSections) "统计板块管理" else "筛选",
                    marginEnd = if (quickRecordFab != null) gapPx else 0,
                    onClick = { filterView.performClick() }
                )
            )
        }
        if (quickRecordFab != null) {
            row.addView(
                buildPillBtn(
                    icon = MiuixIcons.Regular.Add,
                    desc = "记一笔",
                    marginEnd = 0,
                    onClick = { quickRecordFab.performClick() },
                    onLongClick = { quickRecordFab.performLongClick() }
                )
            )
        }
        return row
    }

    @JvmStatic
    fun syncFinancialReportVisibility(root: View?) {
        if (root == null) return
        val hideReport = root.context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getBoolean("hide_financial_report", false)
        root.findViewWithTag<View>("miuix_financial_report_btn")?.visibility =
            if (hideReport) View.GONE else View.VISIBLE
    }

    private fun createTopBarQuickRecordButton(
        context: Context,
        palette: Palette,
        delegateFab: View,
        blurDriven: Boolean
    ): View {
        val sizePx = dpToPx(context, 38f).toInt()
        val marginEndPx = dpToPx(context, 14f).toInt()
        val topMarginPx = dpToPx(context, 9f).toInt()
        val circleBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
        }
        val container = FrameLayout(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                sizePx,
                sizePx,
                if (blurDriven) Gravity.TOP or Gravity.END else Gravity.CENTER_VERTICAL or Gravity.END
            ).apply {
                marginEnd = marginEndPx
                if (blurDriven) topMargin = topMarginPx
            }
            background = circleBg
            contentDescription = "记一笔"
            isClickable = true
            isFocusable = true
            isLongClickable = true
            setOnClickListener { delegateFab.performClick() }
            setOnLongClickListener { delegateFab.performLongClick() }
        }
        val iconCompose = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
            isClickable = false
            isFocusable = false
            setContent {
                BudgetMiuixTheme {
                    Icon(
                        imageVector = MiuixIcons.Regular.Add,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
        container.addView(iconCompose)
        return container
    }

    private fun attachMiuixBudgetTabRow(
        context: Context,
        tabLayout: com.google.android.material.tabs.TabLayout,
        viewPager: ViewPager2
    ) {
        val parent = tabLayout.parent as? ViewGroup ?: return
        if (tabLayout.tag == "miuix_budget_tab_replaced" || parent.findViewWithTag<View>("miuix_budget_tab_row") != null) return
        tabLayout.tag = "miuix_budget_tab_replaced"

        val idx = parent.indexOfChild(tabLayout)
        if (idx < 0) return

        val dp16 = dpToPx(context, 16f).toInt()
        val dp8 = dpToPx(context, 8f).toInt()
        val palette = resolvePalette(context)
        val selectedState = androidx.compose.runtime.mutableIntStateOf(viewPager.currentItem.coerceIn(0, 1))

        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                selectedState.intValue = position.coerceIn(0, 1)
            }
        })

        val composeView = ComposeView(context).apply {
            tag = "miuix_budget_tab_row"
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp16
                marginEnd = dp16
                bottomMargin = dp8
            }
            if (palette.isCustomBgActive) {
                background = MiuixWallpaperGlass.createUniformGlassDrawable(
                    hostView = this,
                    palette = palette,
                    radiusDp = 16f,
                    drawBorder = true,
                )
            }
            setContent {
                val view = androidx.compose.ui.platform.LocalView.current
                BudgetMiuixTheme {
                    MiuixSlidingTabRow(
                        tabs = listOf("详细预算", "存储目标"),
                        modifier = Modifier.fillMaxWidth(),
                        useHostGlassBackground = palette.isCustomBgActive,
                        selectedTabIndex = selectedState.intValue,
                        onTabSelected = { newIndex ->
                            // Haptic already triggered once by MiuixSlidingTabRow
                            selectedState.intValue = newIndex
                            if (viewPager.currentItem != newIndex) {
                                viewPager.setCurrentItem(newIndex, true)
                            }
                        }
                    )
                }
            }
        }

        tabLayout.visibility = View.GONE
        parent.addView(composeView, idx)
    }

    private fun attachMiuixTimeTabRow(context: Context, radioGroup: RadioGroup) {
        val parent = radioGroup.parent as? ViewGroup ?: return
        // Avoid adding twice when insets re-dispatch or styleViewTree re-runs
        if (radioGroup.tag == "miuix_tab_replaced" || parent.findViewWithTag<View>("miuix_time_tab_row") != null) return
        radioGroup.tag = "miuix_tab_replaced"

        val rgIndex = parent.indexOfChild(radioGroup)
        if (rgIndex < 0) return

        val initialIndex = when (radioGroup.checkedRadioButtonId) {
            R.id.rb_year -> 0
            R.id.rb_month -> 1
            R.id.rb_week -> 2
            else -> 1
        }

        val dp16 = dpToPx(context, 16f).toInt()
        val palette = resolvePalette(context)
        val composeView = ComposeView(context).apply {
            tag = "miuix_time_tab_row"
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp16
                marginEnd = dp16
                topMargin = dp16
            }
            if (palette.isCustomBgActive) {
                background = MiuixWallpaperGlass.createUniformGlassDrawable(
                    hostView = this,
                    palette = palette,
                    radiusDp = 16f,
                    drawBorder = true,
                )
            }
            setContent {
                var selectedIdx by remember { mutableIntStateOf(initialIndex) }
                BudgetMiuixTheme {
                    MiuixSlidingTabRow(
                        tabs = listOf("年", "月", "周"),
                        selectedTabIndex = selectedIdx,
                        onTabSelected = { idx ->
                            selectedIdx = idx
                            // Haptic already triggered once by MiuixSlidingTabRow
                            val targetId = when (idx) {
                                0 -> R.id.rb_year
                                2 -> R.id.rb_week
                                else -> R.id.rb_month
                            }
                            if (radioGroup.checkedRadioButtonId != targetId) {
                                radioGroup.check(targetId)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        useHostGlassBackground = palette.isCustomBgActive
                    )
                }
            }
        }

        radioGroup.visibility = View.GONE
        parent.addView(composeView, rgIndex)
    }

    private fun styleViewTree(
        view: View,
        palette: Palette,
        cardRadiusPx: Float
    ) {
        when (view) {
            is CardView -> {
                styleCardView(view, palette, cardRadiusPx)
            }
            is RecyclerView -> {
                if (view.getTag(R.id.tag_miuix_rv_styled) != true) {
                    view.setTag(R.id.tag_miuix_rv_styled, true)
                    val itemRadiusPx = dpToPx(view.context, MIUIX_CARD_RADIUS_DP)
                    view.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
                        override fun onChildViewAttachedToWindow(child: View) {
                            styleCardCornersOnly(child, palette, itemRadiusPx)
                        }
                        override fun onChildViewDetachedFromWindow(child: View) {}
                    })
                    MiuixWallpaperGlass.refreshOnScroll(view)
                    for (i in 0 until view.childCount) {
                        styleCardCornersOnly(view.getChildAt(i), palette, itemRadiusPx)
                    }
                }
            }
            is ScrollView, is NestedScrollView -> {
                if (palette.isCustomBgActive && view.getTag(R.id.tag_miuix_rv_styled) != true) {
                    view.setTag(R.id.tag_miuix_rv_styled, true)
                    var scrollX = view.scrollX
                    var scrollY = view.scrollY
                    view.viewTreeObserver.addOnScrollChangedListener {
                        // Offscreen pager pages share this observer. Refresh only the page that moved.
                        if (view.isShown && (scrollX != view.scrollX || scrollY != view.scrollY)) {
                            scrollX = view.scrollX
                            scrollY = view.scrollY
                            MiuixWallpaperGlass.invalidateGlassChildren(view)
                        }
                    }
                }
            }
            is FloatingActionButton -> {
                val isSecondaryMini = view.id == R.id.fab_transfer_asset || view.id == R.id.btn_budget_history
                if (isSecondaryMini) {
                    view.backgroundTintList = ColorStateList.valueOf(palette.cardSurface)
                    view.imageTintList = ColorStateList.valueOf(palette.primary)
                } else {
                    view.backgroundTintList = ColorStateList.valueOf(palette.primary)
                    view.imageTintList = ColorStateList.valueOf(palette.onPrimary)
                }
            }
            is TabLayout -> {
                view.setSelectedTabIndicatorColor(palette.primary)
                view.setTabTextColors(palette.onSurfaceVariantSummary, palette.primary)
            }
            is SwitchCompat -> {
                val checkedStates = arrayOf(
                    intArrayOf(android.R.attr.state_checked),
                    intArrayOf(-android.R.attr.state_checked)
                )
                view.trackTintList = ColorStateList(checkedStates, intArrayOf(palette.primary, palette.secondaryContainer))
                view.thumbTintList = ColorStateList.valueOf(palette.onPrimary)
            }
            is EditText -> {
                styleMiuixEditText(view, palette)
            }
            is com.google.android.material.chip.Chip -> {
                view.setEnsureMinTouchTargetSize(false)
                view.chipCornerRadius = dpToPx(view.context, 13f)
                view.chipMinHeight = dpToPx(view.context, 36f)
                view.chipStartPadding = dpToPx(view.context, 10f)
                view.chipEndPadding = dpToPx(view.context, 10f)
                view.textSize = 14f
                val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                if (palette.isCustomBgActive) {
                    val checkedBg = ColorUtils.setAlphaComponent(
                        palette.primary,
                        if (palette.isDark) 216 else 226
                    )
                    val defaultBg = ColorUtils.setAlphaComponent(
                        palette.onSurface,
                        if (palette.isDark) 28 else 16
                    )
                    view.chipBackgroundColor = ColorStateList(states, intArrayOf(checkedBg, defaultBg))
                    view.setTextColor(ColorStateList(states, intArrayOf(palette.onPrimary, palette.onSurface)))
                    view.chipStrokeColor = ColorStateList.valueOf(palette.glassBorderColor)
                    view.chipStrokeWidth = dpToPx(view.context, 0.8f)
                } else {
                    view.chipBackgroundColor = ColorStateList(states, intArrayOf(palette.primary, palette.secondaryContainer))
                    view.setTextColor(ColorStateList(states, intArrayOf(palette.onPrimary, palette.onSurface)))
                    view.chipStrokeWidth = 0f
                }
            }
            is Spinner -> {
                styleMiuixSpinner(view, palette)
            }
            is RadioGroup -> {
                styleMiuixSegmentRadioGroupIfEligible(view, palette)
            }
            is RadioButton -> {
                if (view.buttonDrawable == null) {
                    val parentIsTrack = (view.parent as? RadioGroup)?.tag == "miuix_segment_track"
                    styleMiuixSegmentRadio(view, palette, insideTrack = parentIsTrack)
                } else {
                    val checkedStates = arrayOf(
                        intArrayOf(android.R.attr.state_checked),
                        intArrayOf(-android.R.attr.state_checked)
                    )
                    CompoundButtonCompat.setButtonTintList(
                        view,
                        ColorStateList(checkedStates, intArrayOf(palette.primary, palette.onSurfaceVariantSummary))
                    )
                }
            }
            is CheckBox -> {
                val checkedStates = arrayOf(
                    intArrayOf(android.R.attr.state_checked),
                    intArrayOf(-android.R.attr.state_checked)
                )
                CompoundButtonCompat.setButtonTintList(
                    view,
                    ColorStateList(checkedStates, intArrayOf(palette.primary, palette.onSurfaceVariantSummary))
                )
            }
            is Button -> {
                if (view !is CompoundButton) {
                    styleMiuixButton(view, palette)
                }
            }
            is TextView -> {
                when (view.id) {
                    R.id.tv_dialog_title -> {
                        view.setTextColor(palette.onSurface)
                        view.typeface = miuixTypeface(500)
                    }
                    R.id.tv_category_hint, R.id.tv_window_category_hint, R.id.tv_dialog_date -> {
                        view.setTextColor(palette.onSurfaceVariantSummary)
                    }
                    R.id.tv_revoke -> {
                        val rPill = dpToPx(view.context, 12f)
                        val padH = dpToPx(view.context, 12f).toInt()
                        val padV = dpToPx(view.context, 6f).toInt()
                        view.setTextColor(palette.onSecondaryContainer)
                        view.typeface = miuixTypeface(500)
                        view.setPadding(padH, padV, padH, padV)
                        view.background = if (palette.isCustomBgActive) {
                            MiuixWallpaperGlass.createTintedGlassDrawable(
                                hostView = view,
                                baseColor = palette.secondaryContainer,
                                tintAlpha = if (palette.isDark) 128 else 150,
                                borderColor = palette.glassBorderColor,
                                radiusDp = 12f,
                                drawBorder = true
                            )
                        } else {
                            GradientDrawable().apply {
                                shape = GradientDrawable.RECTANGLE
                                cornerRadius = rPill
                                setColor(palette.secondaryContainer)
                            }
                        }
                    }
                    else -> {
                        remapViewColors(view, palette)
                    }
                }
                styleMiuixTypography(view)
            }
            else -> {
                remapViewColors(view, palette)
            }
        }

        // Normalize rounded GradientDrawable card containers (preserving per-corner radii on grouped list items)
        if (view is ViewGroup && view !is CardView && view !is RadioGroup && view !is Spinner) {
            normalizeGradientCardBackground(view, palette, cardRadiusPx)
        }

        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                styleViewTree(view.getChildAt(i), palette, cardRadiusPx)
            }
        }
    }

    private data class AiChatTopBarHolder(
        val hazeHost: MiuixHazeScrollHost,
        val topBarOverlay: FrameLayout,
        val rv: RecyclerView,
        val smallBarHeightPx: Int,
        val largeTitleHeightPx: Int,
        val blurExtraPx: Int,
        val baseRvPadTop: Int,
        val syncScroll: () -> Unit
    )

    @JvmStatic
    fun updateAiChatTopInset(activity: Activity, statusBarTopPx: Int) {
        if (!ThemeConfig.isMiuixMode(activity)) return
        val root = activity.findViewById<View>(R.id.ai_chat_root) ?: return
        val holder = root.getTag(R.id.tag_miuix_rv_styled) as? AiChatTopBarHolder ?: return
        holder.topBarOverlay.setPadding(0, statusBarTopPx, 0, 0)
        holder.hazeHost.barHeightPx.intValue = statusBarTopPx + holder.smallBarHeightPx + holder.blurExtraPx
        val desiredRvPadTop = statusBarTopPx + holder.smallBarHeightPx + holder.largeTitleHeightPx + holder.baseRvPadTop
        if (holder.rv.paddingTop != desiredRvPadTop) {
            holder.rv.setPadding(
                holder.rv.paddingLeft,
                desiredRvPadTop,
                holder.rv.paddingRight,
                holder.rv.paddingBottom
            )
        }
        holder.rv.post { holder.syncScroll() }
    }

    @JvmStatic
    fun applyToAiChatActivity(activity: Activity) {
        if (!ThemeConfig.isMiuixMode(activity)) return
        applySystemBars(activity)
        val palette = resolvePalette(activity)

        val root = activity.findViewById<LinearLayout>(R.id.ai_chat_root) ?: return
        val activeWallpaper = if (palette.isCustomBgActive) {
            MiuixWallpaperGlass.loadActiveWallpaperDrawable(activity)
        } else null
        if (activeWallpaper != null) {
            root.background = activeWallpaper
        } else {
            root.setBackgroundColor(palette.background)
        }

        // Collapsing Miuix TopAppBar (large title below back button -> centered small title on scroll)
        // + real Haze 25dp progressive vertical-gradient top-bar blur over rv_chat
        val rv = activity.findViewById<RecyclerView>(R.id.rv_chat)
        val topNav = activity.findViewById<LinearLayout>(R.id.layout_top_nav)
        if (rv != null && root.getTag(R.id.tag_miuix_rv_styled) !is AiChatTopBarHolder) {
            if (activeWallpaper != null) {
                rv.setBackgroundColor(Color.TRANSPARENT)
            } else {
                rv.setBackgroundColor(Color.TRANSPARENT)
            }
            rv.clipToPadding = false
            val baseRvPadTop = rv.paddingTop
            val smallBarHeightPx = dpToPx(activity, 56f).toInt()
            val largeTitleHeightPx = dpToPx(activity, 52f).toInt()
            val blurExtraPx = dpToPx(activity, 14f).toInt()
            val collapseRangePx = largeTitleHeightPx.toFloat().coerceAtLeast(1f)
            val hazeFadePx = dpToPx(activity, 28f).coerceAtLeast(1f)
            val initialStatusTop = run {
                val resId = activity.resources.getIdentifier("status_bar_height", "dimen", "android")
                if (resId > 0) activity.resources.getDimensionPixelSize(resId) else dpToPx(activity, 32f).toInt()
            }

            // Detach rv from root and host it inside MiuixHazeScrollHost
            val rvIndex = root.indexOfChild(rv).coerceAtLeast(0)
            (rv.parent as? ViewGroup)?.removeView(rv)
            rv.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            rv.setPadding(
                rv.paddingLeft,
                initialStatusTop + smallBarHeightPx + largeTitleHeightPx + baseRvPadTop,
                rv.paddingRight,
                rv.paddingBottom
            )

            val overlayHost = FrameLayout(activity).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            }

            val hazeHost = MiuixHazeScrollHost(
                context = activity,
                scrollView = rv,
                bgColor = palette.background,
                isDark = palette.isDark,
                customBg = activeWallpaper != null,
                initialBarHeightPx = initialStatusTop + smallBarHeightPx + blurExtraPx
            )
            hazeHost.composeView.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            overlayHost.addView(hazeHost.composeView)

            // Build Miuix collapsing TopAppBar overlay
            val titleText = topNav?.findViewById<TextView>(R.id.tv_title)?.text?.toString()
                ?.takeIf { it.isNotBlank() } ?: "AI 记账助手"
            val topBarOverlay = FrameLayout(activity).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP
                )
                setPadding(0, initialStatusTop, 0, 0)
                clipChildren = false
                clipToPadding = false
            }

            val actionRow = FrameLayout(activity).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    smallBarHeightPx,
                    Gravity.TOP
                )
                val hPad = dpToPx(activity, 14f).toInt()
                setPadding(hPad, 0, hPad, 0)
                clipChildren = false
                clipToPadding = false
            }

            val btnSize = dpToPx(activity, 42f).toInt()
            val btnPad = dpToPx(activity, 9f).toInt()
            val solidPillStrokePx = dpToPx(activity, 0.6f).toInt().coerceAtLeast(1)
            val solidPillMaxElevationPx = dpToPx(activity, 4f)
            val solidPillButtons = mutableListOf<Pair<ImageButton, GradientDrawable>>()
            fun setupTopBarButtonBg(btn: ImageButton) {
                if (activeWallpaper != null) {
                    btn.background = MiuixWallpaperGlass.createUniformGlassDrawable(
                        hostView = btn,
                        palette = palette,
                        radiusDp = 21f,
                        drawBorder = true,
                        customTintAlpha = if (palette.isDark) 132 else 160
                    )
                } else {
                    val pillDrawable = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.TRANSPARENT)
                        setStroke(solidPillStrokePx, Color.TRANSPARENT)
                    }
                    btn.background = pillDrawable
                    btn.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                    btn.elevation = 0f
                    solidPillButtons.add(btn to pillDrawable)
                }
            }

            val backBtn = ImageButton(activity).apply {
                layoutParams = FrameLayout.LayoutParams(btnSize, btnSize, Gravity.START or Gravity.CENTER_VERTICAL)
                setImageResource(R.drawable.ic_miuix_back)
                imageTintList = ColorStateList.valueOf(palette.onSurface)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(btnPad, btnPad, btnPad, btnPad)
                contentDescription = "返回"
                setOnClickListener {
                    com.example.budgetapp.util.HapticUtils.tick(it, com.example.budgetapp.util.HapticUtils.Scope.BUTTON_ACTION)
                    activity.finish()
                }
                setupTopBarButtonBg(this)
            }
            actionRow.addView(backBtn)

            val smallTitle = TextView(activity).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
                text = titleText
                setTextColor(palette.onSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                typeface = miuixTypeface(500)
                alpha = 0f
                if (activeWallpaper != null) {
                    applyBareWallpaperText(this, MiuixWallpaperGlass.shouldUseLightBareText(activity), false)
                }
            }
            actionRow.addView(smallTitle)

            val rightActions = LinearLayout(activity).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.END or Gravity.CENTER_VERTICAL
                )
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                clipChildren = false
                clipToPadding = false
            }

            val clearHistoryBtn = topNav?.findViewById<ImageButton>(R.id.btn_clear_history)
            if (clearHistoryBtn != null) {
                (clearHistoryBtn.parent as? ViewGroup)?.removeView(clearHistoryBtn)
                clearHistoryBtn.layoutParams = LinearLayout.LayoutParams(btnSize, btnSize).apply {
                    marginEnd = dpToPx(activity, 8f).toInt()
                }
                clearHistoryBtn.setPadding(btnPad, btnPad, btnPad, btnPad)
                clearHistoryBtn.setImageResource(R.drawable.ic_miuix_delete)
                clearHistoryBtn.imageTintList = ColorStateList.valueOf(palette.onSurface)
                clearHistoryBtn.scaleType = ImageView.ScaleType.CENTER_INSIDE
                setupTopBarButtonBg(clearHistoryBtn)
                rightActions.addView(clearHistoryBtn)
            }

            val settingsBtn = topNav?.findViewById<ImageButton>(R.id.btn_ai_settings)
            if (settingsBtn != null) {
                (settingsBtn.parent as? ViewGroup)?.removeView(settingsBtn)
                settingsBtn.layoutParams = LinearLayout.LayoutParams(btnSize, btnSize)
                settingsBtn.setPadding(btnPad, btnPad, btnPad, btnPad)
                settingsBtn.setImageResource(R.drawable.ic_miuix_settings)
                settingsBtn.imageTintList = ColorStateList.valueOf(palette.onSurface)
                settingsBtn.scaleType = ImageView.ScaleType.CENTER_INSIDE
                setupTopBarButtonBg(settingsBtn)
                rightActions.addView(settingsBtn)
            }
            actionRow.addView(rightActions)

            val largeTitle = TextView(activity).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    largeTitleHeightPx,
                    Gravity.TOP or Gravity.START
                ).apply {
                    topMargin = smallBarHeightPx
                    marginStart = dpToPx(activity, 20f).toInt()
                }
                gravity = Gravity.CENTER_VERTICAL
                text = titleText
                setTextColor(palette.onSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
                typeface = miuixTypeface(500)
                if (activeWallpaper != null) {
                    applyBareWallpaperText(this, MiuixWallpaperGlass.shouldUseLightBareText(activity), false)
                }
            }

            topBarOverlay.addView(largeTitle)
            topBarOverlay.addView(actionRow)
            overlayHost.addView(topBarOverlay)

            // Hide legacy topNav now that its controls live in the Miuix collapsing bar
            topNav?.visibility = View.GONE
            root.addView(overlayHost, rvIndex)

            var lastSolidPillBlurP = -1f
            val syncScroll: () -> Unit = {
                val lm = rv.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager
                val firstPos = lm?.findFirstVisibleItemPosition() ?: RecyclerView.NO_POSITION
                val exactScrollY = when {
                    firstPos == 0 -> {
                        val firstView = lm?.findViewByPosition(0)
                        if (firstView != null) (rv.paddingTop - firstView.top).coerceAtLeast(0) else 0
                    }
                    firstPos > 0 -> collapseRangePx.toInt()
                    else -> 0
                }
                val p = (exactScrollY / collapseRangePx).coerceIn(0f, 1f)
                val blurP = (exactScrollY / hazeFadePx).coerceIn(0f, 1f)
                hazeHost.progress.floatValue = blurP
                largeTitle.translationY = -exactScrollY.toFloat().coerceAtMost(collapseRangePx)
                largeTitle.alpha = (1f - p * 1.45f).coerceIn(0f, 1f)
                smallTitle.alpha = ((p - 0.50f) / 0.50f).coerceIn(0f, 1f)

                if (solidPillButtons.isNotEmpty() && kotlin.math.abs(blurP - lastSolidPillBlurP) > 0.002f) {
                    lastSolidPillBlurP = blurP
                    val bgAlpha = ((if (palette.isDark) 0.94f else 0.96f) * blurP * 255f).toInt().coerceIn(0, 255)
                    val borderAlpha = ((if (palette.isDark) 0.35f else 0.28f) * blurP * 255f).toInt().coerceIn(0, 255)
                    val fillColor = ColorUtils.setAlphaComponent(palette.cardSurface, bgAlpha)
                    val strokeColor = ColorUtils.setAlphaComponent(palette.outline, borderAlpha)
                    val elev = solidPillMaxElevationPx * blurP
                    solidPillButtons.forEach { (btn, drawable) ->
                        drawable.setColor(fillColor)
                        drawable.setStroke(solidPillStrokePx, strokeColor)
                        btn.elevation = elev
                    }
                }
            }

            rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    syncScroll()
                    if (activeWallpaper != null && (dx != 0 || dy != 0)) {
                        MiuixWallpaperGlass.invalidateGlassChildren(recyclerView)
                    }
                }
            })
            rv.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                syncScroll()
            }

            root.setTag(
                R.id.tag_miuix_rv_styled,
                AiChatTopBarHolder(
                    hazeHost = hazeHost,
                    topBarOverlay = topBarOverlay,
                    rv = rv,
                    smallBarHeightPx = smallBarHeightPx,
                    largeTitleHeightPx = largeTitleHeightPx,
                    blurExtraPx = blurExtraPx,
                    baseRvPadTop = baseRvPadTop,
                    syncScroll = syncScroll
                )
            )
            rv.post { syncScroll() }
        }

        // Bottom input bar: Miuix surface (or real-time frosted glass in custom-bg mode) + rounded TextField + circular primary send button
        val bottomBar = activity.findViewById<LinearLayout>(R.id.layout_bottom_input)
        if (bottomBar != null) {
            val topR = dpToPx(activity, 20f)
            val barRadii = floatArrayOf(topR, topR, topR, topR, 0f, 0f, 0f, 0f)
            bottomBar.background = if (activeWallpaper != null) {
                MiuixWallpaperGlass.createGlassDrawable(
                    hostView = bottomBar,
                    palette = palette,
                    radii = barRadii,
                    drawBorder = true,
                    customTintAlpha = if (palette.isDark) 148 else 168
                )
            } else {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadii = barRadii
                    setColor(palette.cardSurface)
                }
            }
            val actionIconBgColor = ColorUtils.setAlphaComponent(
                palette.onSurface,
                if (palette.isDark) 24 else 12
            )
            bottomBar.findViewById<ImageButton>(R.id.btn_voice_input)?.let { btn ->
                btn.setImageResource(R.drawable.ic_miuix_mic)
                btn.imageTintList = ColorStateList.valueOf(palette.onSurface)
                btn.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(actionIconBgColor)
                }
            }
            bottomBar.findViewById<ImageButton>(R.id.btn_image_input)?.let { btn ->
                btn.setImageResource(R.drawable.ic_miuix_image)
                btn.imageTintList = ColorStateList.valueOf(palette.onSurface)
                btn.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(actionIconBgColor)
                }
            }
            bottomBar.findViewById<EditText>(R.id.et_chat_input)?.let { et ->
                if (et.hint.isNullOrEmpty()) {
                    et.hint = "输入账单描述、语音或发截图..."
                }
                styleMiuixEditText(et, palette)
            }
            bottomBar.findViewById<ImageButton>(R.id.btn_send)?.let { send ->
                send.setImageResource(R.drawable.ic_miuix_send)
                send.background = if (activeWallpaper != null) {
                    MiuixWallpaperGlass.createTintedGlassDrawable(
                        hostView = send,
                        baseColor = palette.primary,
                        tintAlpha = 216,
                        borderColor = ColorUtils.setAlphaComponent(Color.WHITE, if (palette.isDark) 72 else 170),
                        radiusDp = 20f,
                        drawBorder = true
                    )
                } else {
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(palette.primary)
                    }
                }
                send.imageTintList = ColorStateList.valueOf(palette.onPrimary)
            }
        }

        // Voice recording overlay card
        val voiceOverlay = activity.findViewById<FrameLayout>(R.id.voice_recording_overlay)
        if (voiceOverlay != null && voiceOverlay.childCount > 0) {
            val card = voiceOverlay.getChildAt(0)
            val r28 = dpToPx(activity, 28f)
            card.backgroundTintList = null
            card.background = if (activeWallpaper != null) {
                MiuixWallpaperGlass.createGlassDrawable(
                    hostView = card,
                    palette = palette,
                    radii = FloatArray(8) { r28 },
                    drawBorder = true,
                    customTintAlpha = if (palette.isDark) 152 else 172
                )
            } else {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = r28
                    setColor(palette.cardSurface)
                }
            }
            voiceOverlay.findViewById<ImageView>(R.id.iv_recording_icon)?.let { iv ->
                iv.setImageResource(R.drawable.ic_miuix_mic)
                iv.imageTintList = ColorStateList.valueOf(palette.primary)
            }
            voiceOverlay.findViewById<TextView>(R.id.tv_recording_hint)?.let { tv ->
                tv.setTextColor(palette.onSurface)
                tv.typeface = miuixTypeface(500)
            }
            voiceOverlay.findViewById<TextView>(R.id.tv_cancel_hint)?.let { tv ->
                tv.setTextColor(palette.primary)
                tv.typeface = miuixTypeface(500)
            }
        }
    }

    @JvmStatic
    fun styleAiChatBubble(itemView: View, isMine: Boolean) {
        val ctx = itemView.context ?: return
        if (!ThemeConfig.isMiuixMode(ctx)) return
        val palette = resolvePalette(ctx)
        val r = dpToPx(ctx, 18f)
        val smallR = dpToPx(ctx, 5f)

        itemView.findViewById<TextView>(R.id.tv_chat_text)?.let { tv ->
            val radii = if (isMine) {
                floatArrayOf(r, r, smallR, smallR, r, r, r, r)
            } else {
                floatArrayOf(smallR, smallR, r, r, r, r, r, r)
            }
            tv.background = if (palette.isCustomBgActive) {
                if (isMine) {
                    MiuixWallpaperGlass.createTintedGlassDrawable(
                        hostView = tv,
                        baseColor = palette.primary,
                        tintAlpha = 188,
                        borderColor = ColorUtils.setAlphaComponent(Color.WHITE, if (palette.isDark) 72 else 180),
                        radiusDp = 18f,
                        drawBorder = true
                    )
                } else {
                    MiuixWallpaperGlass.createGlassDrawable(
                        hostView = tv,
                        palette = palette,
                        radii = radii,
                        drawBorder = true,
                        customTintAlpha = if (palette.isDark) 136 else 160
                    )
                }
            } else {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadii = radii
                    setColor(if (isMine) palette.primary else palette.cardSurface)
                }
            }
            tv.setTextColor(if (isMine) palette.onPrimary else palette.onSurface)
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            tv.typeface = miuixTypeface(400)
        }
        itemView.findViewById<ImageButton>(R.id.btn_refresh)?.let { btn ->
            btn.setImageResource(R.drawable.ic_miuix_refresh)
            btn.imageTintList = ColorStateList.valueOf(
                ColorUtils.setAlphaComponent(
                    palette.onSurfaceVariantSummary,
                    if (palette.isDark) 130 else 108
                )
            )
        }
    }

    @JvmStatic
    fun styleEditTextIfMiuix(editText: EditText) {
        val ctx = editText.context ?: return
        if (!ThemeConfig.isMiuixMode(ctx)) return
        styleMiuixEditText(editText, resolvePalette(ctx))
    }

    private fun styleCardCornersOnly(view: View, palette: Palette, cardRadiusPx: Float) {
        if (view is CardView) {
            styleCardView(view, palette, cardRadiusPx)
        } else if (view is EditText) {
            styleMiuixEditText(view, palette)
        } else if (view is TextView && view !is Button && view !is CompoundButton) {
            remapViewColors(view, palette)
            styleMiuixTypography(view)
        } else if (view is ViewGroup && view !is RadioGroup && view !is Spinner) {
            normalizeGradientCardBackground(view, palette, cardRadiusPx)
        } else {
            remapViewColors(view, palette)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                styleCardCornersOnly(view.getChildAt(i), palette, cardRadiusPx)
            }
        }
    }

    private fun miuixTypeface(weight: Int): Typeface {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(Typeface.SANS_SERIF, weight, false)
        } else {
            if (weight >= 500) Typeface.create("sans-serif-medium", Typeface.NORMAL)
            else Typeface.SANS_SERIF
        }
    }

    @JvmStatic
    fun moduleTopBarContentOffsetPx(context: Context): Int =
        if (ThemeConfig.isMiuixMode(context)) {
            dpToPx(context, MiuixModuleTopBarContentOffset.value).roundToInt()
        } else 0

    @JvmStatic
    fun applyModuleTitleTypography(title: TextView, compact: Boolean) {
        if (!ThemeConfig.isMiuixMode(title.context)) return
        title.gravity = Gravity.CENTER_VERTICAL or (if (compact) Gravity.CENTER_HORIZONTAL else Gravity.START)
        val start = if (compact) 0 else dpToPx(title.context, MiuixModuleTitleStartPadding.value).toInt()
        title.setPaddingRelative(start, title.paddingTop, title.paddingEnd, title.paddingBottom)
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 19f else MIUIX_MODULE_TITLE_SIZE_SP.toFloat())
        title.typeface = miuixTypeface(if (compact) 500 else MIUIX_MODULE_TITLE_WEIGHT)
        title.translationY = moduleTopBarContentOffsetPx(title.context) +
            dpToPx(title.context, MiuixModuleTitleOpticalOffsetY.value)
    }

    /**
     * Normalize TextView font size & weight to Miuix typography standards while preserving
     * the original project's visual hierarchy (and keeping compact calendar cells <= 11sp untouched).
     */
    private fun styleMiuixTypography(tv: TextView) {
        if (tv.getTag(R.id.tag_miuix_text_styled) == true) return
        tv.setTag(R.id.tag_miuix_text_styled, true)

        val scaledDensity = tv.resources.displayMetrics.scaledDensity.coerceAtLeast(1f)
        val currentSp = tv.textSize / scaledDensity
        val wasBold = tv.typeface?.isBold == true

        // Preserve compact calendar cell text (<= 11sp) so 7-column calendar cells never clip/wrap
        if (currentSp <= 11.2f) {
            if (wasBold) tv.typeface = miuixTypeface(500)
            return
        }

        if (tv.id == R.id.tv_top_title) {
            applyModuleTitleTypography(tv, compact = false)
            return
        }
        if (tv.id == R.id.tv_month_title) {
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            tv.typeface = miuixTypeface(500)
            return
        }

        val targetSp = when {
            currentSp >= 28f -> 30f
            currentSp >= 22f -> 22f
            currentSp >= 19.5f -> 19f
            currentSp >= 17.5f -> 17f
            currentSp >= 15f -> 16f
            currentSp >= 13.8f -> 14f
            currentSp >= 12.4f -> 13f
            else -> 12f
        }
        val targetWeight = when {
            currentSp >= 28f -> 600
            wasBold -> 500
            else -> 400
        }

        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, targetSp)
        tv.typeface = miuixTypeface(targetWeight)
        tv.fontFeatureSettings = "tnum"
    }

    private val MONEY_NUM_REGEX = Regex("-?\\d+(?:\\.\\d+)?")

    /**
     * 为 Hero 总金额 / 统计概览数字提供 180–220ms 的平滑过渡动画并强制启用等宽数字 (tnum)。
     */
    @JvmStatic
    @JvmOverloads
    fun setAnimatedMoneyText(
        tv: TextView?,
        newText: CharSequence,
        durationMs: Long = 200L
    ) {
        if (tv == null) return
        tv.fontFeatureSettings = "tnum"
        val oldText = tv.text?.toString() ?: ""
        val target = newText.toString()
        if (oldText == target) return
        if (oldText.isEmpty() || !tv.isAttachedToWindow || !tv.isShown) {
            tv.text = newText
            return
        }
        (tv.getTag(R.id.tag_money_anim) as? android.animation.ValueAnimator)?.cancel()
        val oldMatch = MONEY_NUM_REGEX.find(oldText)
        val newMatch = MONEY_NUM_REGEX.find(target)
        val oldVal = oldMatch?.value?.toDoubleOrNull()
        val newVal = newMatch?.value?.toDoubleOrNull()
        if (oldVal != null && newVal != null && kotlin.math.abs(newVal - oldVal) >= 0.005) {
            val prefix = target.substring(0, newMatch.range.first)
            val suffix = target.substring(newMatch.range.last + 1)
            val decimals = newMatch.value.substringAfter('.', "").length
            val fmt = if (decimals > 0) "%.${decimals}f" else "%.0f"
            val animator = android.animation.ValueAnimator.ofFloat(oldVal.toFloat(), newVal.toFloat()).apply {
                duration = durationMs
                interpolator = DecelerateInterpolator(1.6f)
                addUpdateListener { anim ->
                    val v = (anim.animatedValue as Float).toDouble()
                    tv.text = prefix + String.format(java.util.Locale.US, fmt, v) + suffix
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        tv.text = newText
                    }
                })
            }
            tv.setTag(R.id.tag_money_anim, animator)
            animator.start()
        } else {
            tv.animate().cancel()
            tv.alpha = 0.55f
            tv.text = newText
            tv.animate()
                .alpha(1f)
                .setDuration(180L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private fun normalizeGradientCardBackground(view: View, palette: Palette, cardRadiusPx: Float) {
        val bg = view.background as? GradientDrawable ?: return
        if (bg.shape != GradientDrawable.RECTANGLE) return
        val fillColor = bg.color?.defaultColor ?: Color.TRANSPARENT
        if (fillColor == Color.TRANSPARENT || !isNeutralColor(fillColor)) return

        val mutated = bg.mutate() as GradientDrawable
        val existingRadii = bg.cornerRadii
        val radii8: FloatArray
        val isAllRounded: Boolean
        if (existingRadii != null && existingRadii.size == 8) {
            radii8 = FloatArray(8) { idx ->
                if (existingRadii[idx] > 0f) cardRadiusPx else 0f
            }
            mutated.cornerRadii = radii8
            isAllRounded = existingRadii.all { it > 0f }
        } else if (bg.cornerRadius > 0f) {
            radii8 = FloatArray(8) { cardRadiusPx }
            mutated.cornerRadius = cardRadiusPx
            isAllRounded = true
        } else {
            radii8 = FloatArray(8) { 0f }
            isAllRounded = false
        }
        if (palette.isCustomBgActive) {
            view.background = MiuixWallpaperGlass.createGlassDrawable(
                hostView = view,
                palette = palette,
                radii = radii8,
                drawBorder = isAllRounded
            )
        } else {
            mutated.setColor(palette.cardSurface)
            view.background = mutated
        }
    }

    private fun styleMiuixButton(button: Button, palette: Palette) {
        val text = button.text?.toString()?.trim().orEmpty()
        val idName = try {
            if (button.id != View.NO_ID) button.resources.getResourceEntryName(button.id).lowercase() else ""
        } catch (_: Exception) {
            ""
        }

        // All secondary/destructive/cancel/close/revoke/delete buttons uniformly use Miuix "取消" neutral secondary style
        val isSecondaryForced = text.contains("取消") || text.contains("关闭") ||
            text.contains("撤回") || text.contains("删除") || text.contains("清空") ||
            text.contains("清除") || text.contains("重置") || text.contains("注销") ||
            idName.contains("cancel") || idName.contains("close") ||
            idName.contains("revoke") || idName.contains("delete") || idName.contains("clear")

        val isPrimary = !isSecondaryForced && (
            text.contains("确定") || text.contains("确认") || text.contains("保存") ||
                text.contains("添加") || text.contains("新增") || text.contains("提交") ||
                text.contains("记一笔") || text.contains("完成") || text.contains("上传") ||
                text.contains("授权") || text.contains("立即") || text.contains("创建") ||
                text.contains("开始") || text.contains("去设置") ||
                idName.contains("confirm") || idName.contains("save") || idName.contains("submit") ||
                idName.contains("grant") || idName.contains("upload") || idName.contains("add")
            )

        val bgColor: Int
        val fgColor: Int
        val rippleColor: Int
        if (isPrimary) {
            bgColor = palette.primary
            fgColor = palette.onPrimary
            rippleColor = ColorUtils.setAlphaComponent(palette.onPrimary, 51)
        } else {
            bgColor = palette.secondaryContainer
            fgColor = palette.onSecondaryContainer
            rippleColor = ColorUtils.setAlphaComponent(palette.onSurface, if (palette.isDark) 38 else 24)
        }

        val radiusPx = dpToPx(button.context, 16f)
        button.isAllCaps = false
        button.elevation = 0f
        button.stateListAnimator = null
        button.setTextColor(fgColor)
        button.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

        if (button is MaterialButton && !palette.isCustomBgActive) {
            button.cornerRadius = radiusPx.toInt()
            button.strokeWidth = 0
            button.backgroundTintList = ColorStateList.valueOf(bgColor)
            button.rippleColor = ColorStateList.valueOf(rippleColor)
            if (button.icon != null) {
                button.iconTint = ColorStateList.valueOf(fgColor)
            }
        } else {
            val bgDrawable: Drawable = if (palette.isCustomBgActive) {
                val glassAlpha = if (isPrimary) 172 else if (palette.isDark) 120 else 144
                val borderCol = if (isPrimary) {
                    ColorUtils.setAlphaComponent(Color.WHITE, if (palette.isDark) 82 else 180)
                } else {
                    palette.glassBorderColor
                }
                MiuixWallpaperGlass.createTintedGlassDrawable(
                    hostView = button,
                    baseColor = bgColor,
                    tintAlpha = glassAlpha,
                    borderColor = borderCol,
                    radiusDp = 16f,
                    drawBorder = true
                )
            } else {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = radiusPx
                    setColor(bgColor)
                }
            }
            val maskDrawable = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setColor(Color.WHITE)
            }
            button.backgroundTintList = null
            button.background = RippleDrawable(ColorStateList.valueOf(rippleColor), bgDrawable, maskDrawable)
            if (button is MaterialButton && button.icon != null) {
                button.iconTint = ColorStateList.valueOf(fgColor)
            }
        }
    }

    private fun styleMiuixEditText(editText: EditText, palette: Palette) {
        if (editText.getTag(R.id.tag_miuix_text_styled) == true) return
        editText.setTag(R.id.tag_miuix_text_styled, true)

        val ctx = editText.context
        val radiusPx = dpToPx(ctx, 16f)
        val strokePx = dpToPx(ctx, 1.8f).toInt().coerceAtLeast(1)

        val defaultPadH = dpToPx(ctx, 16f).toInt()
        val defaultPadV = dpToPx(ctx, 12f).toInt()
        val padL = if (editText.paddingLeft > 0) editText.paddingLeft else defaultPadH
        val padT = if (editText.paddingTop > 0) editText.paddingTop else defaultPadV
        val padR = if (editText.paddingRight > 0) editText.paddingRight else defaultPadH
        val padB = if (editText.paddingBottom > 0) editText.paddingBottom else defaultPadV

        val inputFill = if (palette.isCustomBgActive) {
            ColorUtils.setAlphaComponent(palette.secondaryContainer, if (palette.isDark) 132 else 156)
        } else {
            palette.secondaryContainer
        }
        val focusedBg: Drawable = if (palette.isCustomBgActive) {
            MiuixWallpaperGlass.createTintedGlassDrawable(
                hostView = editText,
                baseColor = palette.secondaryContainer,
                tintAlpha = if (palette.isDark) 120 else 144,
                borderColor = palette.primary,
                radiusDp = 16f,
                drawBorder = true
            )
        } else {
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setColor(inputFill)
                setStroke(strokePx, palette.primary)
            }
        }
        val normalBg: Drawable = if (palette.isCustomBgActive) {
            MiuixWallpaperGlass.createTintedGlassDrawable(
                hostView = editText,
                baseColor = palette.secondaryContainer,
                tintAlpha = if (palette.isDark) 120 else 144,
                borderColor = palette.glassBorderColor,
                radiusDp = 16f,
                drawBorder = true
            )
        } else {
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setColor(inputFill)
            }
        }
        val selector = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focusedBg)
            addState(intArrayOf(), normalBg)
        }

        editText.backgroundTintList = null
        editText.background = selector
        editText.setPadding(padL, padT, padR, padB)
        editText.setTextColor(palette.onSurface)
        editText.setHintTextColor(palette.onSurfaceVariantSummary)
        editText.typeface = miuixTypeface(400)
    }

    @JvmStatic
    fun styleSpinner(context: Context, spinner: Spinner?) {
        if (spinner == null || !ThemeConfig.isMiuixMode(context)) return
        styleMiuixSpinner(spinner, resolvePalette(context))
    }

    @JvmStatic
    fun createDropdownPopupBackground(context: Context): Drawable? {
        if (!ThemeConfig.isMiuixMode(context)) return null
        val palette = resolvePalette(context)
        val radiusPx = dpToPx(context, 16f)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            if (palette.isCustomBgActive) {
                setColor(ColorUtils.setAlphaComponent(palette.cardSurface, if (palette.isDark) 224 else 238))
                setStroke(dpToPx(context, 1f).toInt().coerceAtLeast(1), palette.glassBorderColor)
            } else {
                setColor(palette.cardSurface)
                setStroke(dpToPx(context, 0.8f).toInt().coerceAtLeast(1), palette.outline)
            }
        }
    }

    private fun styleMiuixSpinner(spinner: Spinner, palette: Palette) {
        val ctx = spinner.context
        val radiusPx = dpToPx(ctx, 16f)
        val padL = spinner.paddingLeft
        val padT = spinner.paddingTop
        val padR = spinner.paddingRight
        val padB = spinner.paddingBottom

        spinner.backgroundTintList = null
        spinner.background = if (palette.isCustomBgActive) {
            MiuixWallpaperGlass.createTintedGlassDrawable(
                hostView = spinner,
                baseColor = palette.secondaryContainer,
                tintAlpha = if (palette.isDark) 118 else 142,
                borderColor = palette.glassBorderColor,
                radiusDp = 16f,
                drawBorder = true
            )
        } else {
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setColor(palette.secondaryContainer)
            }
        }
        spinner.setPadding(padL, padT, padR, padB)
        MiuixDropdownPopupHelper.attach(spinner)
        spinner.setPopupBackgroundDrawable(
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                if (palette.isCustomBgActive) {
                    setColor(ColorUtils.setAlphaComponent(palette.cardSurface, if (palette.isDark) 216 else 234))
                    setStroke(dpToPx(ctx, 1f).toInt().coerceAtLeast(1), palette.glassBorderColor)
                } else {
                    setColor(palette.cardSurface)
                    setStroke(dpToPx(ctx, 0.8f).toInt().coerceAtLeast(1), palette.outline)
                }
            }
        )
    }

    private class MiuixSlidingSegmentTrackDrawable(
        private val group: RadioGroup,
        trackColor: Int,
        pillColor: Int,
        private val trackRadiusPx: Float,
        private val pillRadiusPx: Float,
        borderColor: Int = Color.TRANSPARENT,
        borderWidthPx: Float = 0f,
        private val trackUnderlay: Drawable? = null
    ) : Drawable() {
        private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = trackColor
        }
        private val borderPaint = if (borderWidthPx > 0f && Color.alpha(borderColor) > 0) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = borderWidthPx
                color = borderColor
            }
        } else null
        private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = pillColor
        }
        private val trackRect = RectF()
        private val pillRect = RectF()
        private var initialized = false
        private var lastCheckedId = View.NO_ID
        private var animator: ValueAnimator? = null

        fun snapToChecked() {
            val target = findCheckedChild() ?: return
            if (target.width <= 0 || target.height <= 0) return
            animator?.cancel()
            animator = null
            pillRect.set(
                target.left.toFloat(),
                target.top.toFloat(),
                target.right.toFloat(),
                target.bottom.toFloat()
            )
            initialized = true
            lastCheckedId = target.id
            invalidateSelf()
        }

        fun animateToChild(target: RadioButton) {
            if (target.visibility != View.VISIBLE || target.width <= 0 || target.height <= 0) return
            val targetLeft = target.left.toFloat()
            val targetTop = target.top.toFloat()
            val targetRight = target.right.toFloat()
            val targetBottom = target.bottom.toFloat()

            if (!initialized) {
                pillRect.set(targetLeft, targetTop, targetRight, targetBottom)
                initialized = true
                lastCheckedId = target.id
                invalidateSelf()
                return
            }
            if (lastCheckedId == target.id && animator == null) {
                if (pillRect.left != targetLeft || pillRect.right != targetRight) {
                    pillRect.set(targetLeft, targetTop, targetRight, targetBottom)
                    invalidateSelf()
                }
                return
            }

            lastCheckedId = target.id
            animator?.cancel()
            val startLeft = pillRect.left
            val startRight = pillRect.right
            val startTop = pillRect.top
            val startBottom = pillRect.bottom

            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 260L
                interpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
                addUpdateListener { va ->
                    val f = va.animatedValue as Float
                    pillRect.set(
                        startLeft + (targetLeft - startLeft) * f,
                        startTop + (targetTop - startTop) * f,
                        startRight + (targetRight - startRight) * f,
                        startBottom + (targetBottom - startBottom) * f
                    )
                    invalidateSelf()
                }
                start()
            }
        }

        fun isAnimating(): Boolean = animator?.isRunning == true

        private fun findCheckedChild(): RadioButton? {
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i) as? RadioButton ?: continue
                if (child.isChecked && child.visibility == View.VISIBLE) return child
            }
            return null
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            if (trackUnderlay != null) {
                trackUnderlay.bounds = b
                trackUnderlay.draw(canvas)
            } else {
                trackRect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
                canvas.drawRoundRect(trackRect, trackRadiusPx, trackRadiusPx, trackPaint)
                borderPaint?.let { bp ->
                    val inset = bp.strokeWidth * 0.5f
                    trackRect.inset(inset, inset)
                    canvas.drawRoundRect(trackRect, trackRadiusPx, trackRadiusPx, bp)
                }
            }
            if (initialized && pillRect.width() > 0f && pillRect.height() > 0f) {
                canvas.drawRoundRect(pillRect, pillRadiusPx, pillRadiusPx, pillPaint)
            }
        }

        override fun setAlpha(alpha: Int) {
            trackPaint.alpha = alpha
            pillPaint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            trackPaint.colorFilter = colorFilter
            pillPaint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private class RadioCheckedObserverDrawable(
        private val onChecked: () -> Unit
    ) : Drawable() {
        private var wasChecked = false

        override fun isStateful(): Boolean = true

        override fun onStateChange(state: IntArray): Boolean {
            val isChecked = state.contains(android.R.attr.state_checked)
            if (isChecked && !wasChecked) {
                onChecked()
            }
            wasChecked = isChecked
            return false
        }

        override fun draw(canvas: Canvas) {}
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private fun styleMiuixSegmentRadioGroupIfEligible(group: RadioGroup, palette: Palette) {
        if (group.orientation != LinearLayout.HORIZONTAL || group.childCount < 2) return
        var allSegmented = true
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child !is RadioButton || child.buttonDrawable != null) {
                allSegmented = false
                break
            }
        }
        if (!allSegmented) return

        val ctx = group.context
        val pad = dpToPx(ctx, 3.5f).toInt()
        val trackCol = if (palette.isCustomBgActive) {
            ColorUtils.setAlphaComponent(palette.secondaryContainer, if (palette.isDark) 108 else 132)
        } else {
            palette.secondaryContainer
        }
        val pillCol = if (palette.isCustomBgActive) {
            ColorUtils.setAlphaComponent(palette.primary, if (palette.isDark) 176 else 204)
        } else {
            palette.primary
        }
        val trackUnderlay: Drawable? = if (palette.isCustomBgActive) {
            MiuixWallpaperGlass.createTintedGlassDrawable(
                hostView = group,
                baseColor = palette.secondaryContainer,
                tintAlpha = if (palette.isDark) 120 else 144,
                borderColor = palette.glassBorderColor,
                radiusDp = 15f,
                drawBorder = true
            )
        } else null
        val trackDrawable = MiuixSlidingSegmentTrackDrawable(
            group = group,
            trackColor = trackCol,
            pillColor = pillCol,
            trackRadiusPx = dpToPx(ctx, 15f),
            pillRadiusPx = dpToPx(ctx, 12f),
            borderColor = if (palette.isCustomBgActive) palette.glassBorderColor else Color.TRANSPARENT,
            borderWidthPx = if (palette.isCustomBgActive) dpToPx(ctx, 0.9f) else 0f,
            trackUnderlay = trackUnderlay
        )
        group.tag = "miuix_segment_track"
        group.background = trackDrawable
        group.setPadding(pad, pad, pad, pad)
        group.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (!trackDrawable.isAnimating()) {
                trackDrawable.snapToChecked()
            }
        }
        for (i in 0 until group.childCount) {
            val lp = group.getChildAt(i).layoutParams as? ViewGroup.MarginLayoutParams
            if (lp != null) {
                lp.marginStart = 0
                lp.marginEnd = 0
                lp.leftMargin = 0
                lp.rightMargin = 0
                group.getChildAt(i).layoutParams = lp
            }
        }
    }

    private fun styleMiuixSegmentRadio(radio: RadioButton, palette: Palette, insideTrack: Boolean = false) {
        val ctx = radio.context
        val radiusPx = dpToPx(ctx, if (insideTrack) 12f else 14f)

        val textColors = ColorStateList(
            arrayOf(
                intArrayOf(android.R.attr.state_checked),
                intArrayOf(-android.R.attr.state_checked)
            ),
            intArrayOf(palette.onPrimary, palette.onSecondaryContainer)
        )

        radio.backgroundTintList = null
        val trackDrawable = if (insideTrack) {
            (radio.parent as? RadioGroup)?.background as? MiuixSlidingSegmentTrackDrawable
        } else null
        if (trackDrawable != null) {
            radio.background = RadioCheckedObserverDrawable {
                trackDrawable.animateToChild(radio)
            }
        } else {
            val checkedBg: Drawable = if (palette.isCustomBgActive) {
                MiuixWallpaperGlass.createTintedGlassDrawable(
                    hostView = radio,
                    baseColor = palette.primary,
                    tintAlpha = if (palette.isDark) 192 else 212,
                    borderColor = ColorUtils.setAlphaComponent(Color.WHITE, if (palette.isDark) 82 else 180),
                    radiusDp = if (insideTrack) 12f else 14f,
                    drawBorder = true
                )
            } else {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = radiusPx
                    setColor(palette.primary)
                }
            }
            val uncheckedBg: Drawable = if (palette.isCustomBgActive && !insideTrack) {
                MiuixWallpaperGlass.createTintedGlassDrawable(
                    hostView = radio,
                    baseColor = palette.secondaryContainer,
                    tintAlpha = if (palette.isDark) 118 else 142,
                    borderColor = palette.glassBorderColor,
                    radiusDp = 14f,
                    drawBorder = true
                )
            } else {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = radiusPx
                    setColor(if (insideTrack) Color.TRANSPARENT else palette.secondaryContainer)
                }
            }
            val selector = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_checked), checkedBg)
                addState(intArrayOf(), uncheckedBg)
            }
            radio.background = selector
        }
        radio.setTextColor(textColors)
        radio.textSize = 14f
        radio.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun isNeutralColor(color: Int): Boolean {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        val maxDiff = maxOf(kotlin.math.abs(r - g), kotlin.math.abs(g - b), kotlin.math.abs(r - b))
        return maxDiff <= 18
    }

    private fun dpToPx(context: Context, dp: Float): Float {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            context.resources.displayMetrics
        )
    }
}
