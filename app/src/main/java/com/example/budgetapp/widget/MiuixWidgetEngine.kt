package com.example.budgetapp.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import com.example.budgetapp.MainActivity
import com.example.budgetapp.R
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.BigItem
import com.example.budgetapp.database.RenewalItem
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.MiuixFinancialReportActivity
import com.example.budgetapp.miuix.MiuixRecordEditorActivity
import com.example.budgetapp.miuix.MiuixReimburseActivity
import com.example.budgetapp.miuix.MiuixWallpaperGlass
import com.example.budgetapp.ui.AiChatActivity
import com.example.budgetapp.ui.AutoRenewalActivity
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.CreditCardBillingHelper
import com.example.budgetapp.util.ThemeConfig
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Miuix 磨砂风桌面小组件共享数据引擎、Canvas 绘图器与交互 PendingIntent 工厂。
 */
object MiuixWidgetEngine {

    const val EXTRA_WIDGET_TARGET_TAB = "extra_widget_target_tab"
    const val EXTRA_WIDGET_ACTION = "extra_widget_action"

    const val ACTION_OPEN_TAB = "tab"
    const val ACTION_QUICK_RECORD = "quick_record"
    const val ACTION_AI_CHAT = "ai_chat"
    const val ACTION_REIMBURSE = "reimburse"
    const val ACTION_AUTO_RENEWAL = "auto_renewal"
    const val ACTION_FINANCIAL_REPORT = "financial_report"

    data class BudgetSnapshot(
        val symbol: String,
        val monthlyBudget: Double,
        val monthExpense: Double,
        val todayExpense: Double,
        val remainingBudget: Double,
        val todaySafeSpend: Double,
        val todayLimit: Double,
        val todayExceeded: Boolean,
        val monthExceeded: Boolean,
        val monthUsedPercent: Int,
        val remainingDays: Int,
        val hasBudget: Boolean
    )

    data class UpcomingObligation(
        val title: String,
        val typeLabel: String,
        val amount: Double,
        val daysUntil: Int,
        val dueDateText: String,
        val dotColor: Int,
        val isCreditCard: Boolean
    )

    data class PanoramaSnapshot(
        val symbol: String,
        val todayExpense: Double,
        val todayIncome: Double,
        val monthExpense: Double,
        val monthIncome: Double,
        val monthBalance: Double,
        val last7DaysExpense: DoubleArray,
        val last7DaysLabels: Array<String>
    )

    data class AssetsReimburseSnapshot(
        val symbol: String,
        val netAssets: Double,
        val totalAssets: Double,
        val totalLiabilities: Double,
        val pendingReimburseCount: Int,
        val pendingReimburseAmount: Double,
        val activeBigItemCount: Int,
        val activeBigItemDailyCost: Double
    )

    data class TodaySummarySnapshot(
        val symbol: String,
        val todayExpense: Double,
        val todayIncome: Double,
        val todayBalance: Double,
        val todayCount: Int,
        val monthExpense: Double,
        val monthIncome: Double,
        val monthBalance: Double
    )

    fun isDarkMode(context: Context): Boolean {
        // 桌面小组件跟随系统桌面的日夜间模式，优先读取系统 Configuration，避免被 App 内强制主题覆盖
        val sysMode = Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (sysMode == Configuration.UI_MODE_NIGHT_YES) return true
        if (sysMode == Configuration.UI_MODE_NIGHT_NO) return false
        val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    /**
     * 动态绑定支持系统日/夜间模式自动反色的文字颜色：
     * Android 12+ 使用 RemoteViews.setColorStateList 传 colorResId，
     * 桌面切换深浅色时 Launcher 原生重解析 values / values-night，永不出现黑底黑字或白底白字。
     */
    fun setDynamicTextColor(context: Context, views: RemoteViews, viewId: Int, @ColorRes colorResId: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setColorStateList(viewId, "setTextColor", colorResId)
        } else {
            views.setTextColor(viewId, ContextCompat.getColor(context, colorResId))
        }
    }

    /**
     * 为 Canvas 离屏绘制的矢量图绑定日/夜间双态 Bitmap：
     * Android 12+ 通过 RemoteViews.setIcon(light, dark) 一次下发两套位图，
     * 系统切换夜间模式时桌面瞬间自动切换，无需等待进程唤醒。
     */
    fun setDayNightBitmap(
        context: Context,
        views: RemoteViews,
        viewId: Int,
        lightBitmap: Bitmap,
        darkBitmap: Bitmap
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setIcon(
                viewId,
                "setImageIcon",
                Icon.createWithBitmap(lightBitmap),
                Icon.createWithBitmap(darkBitmap)
            )
        } else {
            views.setImageViewBitmap(viewId, if (isDarkMode(context)) darkBitmap else lightBitmap)
        }
    }

    fun getCurrencySymbol(context: Context): String {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean("enable_currency", false)
        return if (enabled) {
            prefs.getString("default_currency_symbol", "¥") ?: "¥"
        } else {
            ""
        }
    }

    fun formatMoney(symbol: String, amount: Double): String {
        return String.format(Locale.CHINA, "%s%.2f", symbol, amount)
    }

    fun formatCompact(symbol: String, amount: Double): String {
        val absVal = abs(amount)
        val sign = if (amount < -0.004) "-" else ""
        return when {
            absVal >= 100_000.0 -> String.format(Locale.CHINA, "%s%s%.1f万", sign, symbol, absVal / 10_000.0)
            absVal >= 10_000.0 -> String.format(Locale.CHINA, "%s%s%.2f万", sign, symbol, absVal / 10_000.0)
            absVal >= 1_000.0 -> String.format(Locale.CHINA, "%s%s%.0f", sign, symbol, absVal)
            else -> String.format(Locale.CHINA, "%s%s%.2f", sign, symbol, absVal)
        }
    }

    fun formatExpenseSigned(symbol: String, amount: Double): String {
        return if (amount < 0.005) {
            formatCompact(symbol, 0.0)
        } else {
            "-${formatCompact(symbol, amount)}"
        }
    }

    fun formatIncomeSigned(symbol: String, amount: Double): String {
        return if (amount < 0.005) {
            formatCompact(symbol, 0.0)
        } else {
            "+${formatCompact(symbol, amount)}"
        }
    }

    fun formatBalanceSigned(symbol: String, amount: Double): String {
        return when {
            amount > 0.005 -> "+${formatCompact(symbol, amount)}"
            amount < -0.005 -> formatCompact(symbol, amount)
            else -> formatCompact(symbol, 0.0)
        }
    }

    fun loadTodaySummarySnapshot(context: Context): TodaySummarySnapshot {
        val appCtx = context.applicationContext
        val db = AppDatabase.getDatabase(appCtx)
        val symbol = getCurrencySymbol(appCtx)

        val today = LocalDate.now()
        val ym = YearMonth.from(today)
        val zone = ZoneId.systemDefault()
        val startOfMonth = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val startOfToday = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val endOfToday = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L

        val todayExp = db.transactionDao().getTotalAmountByTypeSync(startOfToday, endOfToday, 0) ?: 0.0
        val todayInc = db.transactionDao().getTotalAmountByTypeSync(startOfToday, endOfToday, 1) ?: 0.0
        val todayCount = db.transactionDao().getMinimalTransactionsSync(startOfToday, endOfToday).orEmpty().size
        val monthExp = db.transactionDao().getTotalAmountByTypeSync(startOfMonth, endOfToday, 0) ?: 0.0
        val monthInc = db.transactionDao().getTotalAmountByTypeSync(startOfMonth, endOfToday, 1) ?: 0.0

        return TodaySummarySnapshot(
            symbol = symbol,
            todayExpense = todayExp,
            todayIncome = todayInc,
            todayBalance = todayInc - todayExp,
            todayCount = todayCount,
            monthExpense = monthExp,
            monthIncome = monthInc,
            monthBalance = monthInc - monthExp
        )
    }

    fun loadBudgetSnapshot(context: Context): BudgetSnapshot {
        val appCtx = context.applicationContext
        val db = AppDatabase.getDatabase(appCtx)
        val prefs = appCtx.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val symbol = getCurrencySymbol(appCtx)

        val today = LocalDate.now()
        val ym = YearMonth.from(today)
        val daysInMonth = ym.lengthOfMonth()
        val remainingDays = max(1, daysInMonth - today.dayOfMonth + 1)

        val isDetailed = prefs.getBoolean("is_detailed_budget_enabled", false)
        var monthlyBudget = 0.0
        if (isDetailed) {
            val cats = CategoryManager.getExpenseCategories(appCtx)
            for (cat in cats) {
                monthlyBudget += prefs.getFloat("budget_cat_$cat", 0f).toDouble()
            }
        } else {
            val defaultBudget = prefs.getFloat("monthly_budget", 0f)
            val monthKey = "budget_${today.year}_${today.monthValue}"
            monthlyBudget = prefs.getFloat(monthKey, defaultBudget).toDouble()
        }

        val zone = ZoneId.systemDefault()
        val startOfMonth = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val startOfToday = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val endOfToday = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L

        val monthExp = db.transactionDao().getTotalAmountByTypeSync(startOfMonth, endOfToday, 0) ?: 0.0
        val todayExp = db.transactionDao().getTotalAmountByTypeSync(startOfToday, endOfToday, 0) ?: 0.0

        val hasBudget = monthlyBudget > 0.01
        val remainingBudget = monthlyBudget - monthExp
        // 今日起始可用预算均摊到剩余天数
        val spentBeforeToday = max(0.0, monthExp - todayExp)
        val availableAtStartOfToday = max(0.0, monthlyBudget - spentBeforeToday)
        val todayLimit = if (hasBudget) availableAtStartOfToday / remainingDays.toDouble() else 0.0
        val todaySafeSpend = if (hasBudget) max(0.0, todayLimit - todayExp) else 0.0
        val todayExceeded = hasBudget && todayExp > todayLimit + 0.004
        val monthExceeded = hasBudget && monthExp > monthlyBudget + 0.004
        val monthUsedPct = if (hasBudget) ((monthExp / monthlyBudget) * 100.0).toInt().coerceAtLeast(0) else 0

        return BudgetSnapshot(
            symbol = symbol,
            monthlyBudget = monthlyBudget,
            monthExpense = monthExp,
            todayExpense = todayExp,
            remainingBudget = remainingBudget,
            todaySafeSpend = todaySafeSpend,
            todayLimit = todayLimit,
            todayExceeded = todayExceeded,
            monthExceeded = monthExceeded,
            monthUsedPercent = monthUsedPct,
            remainingDays = remainingDays,
            hasBudget = hasBudget
        )
    }

    fun loadUpcomingObligations(context: Context): List<UpcomingObligation> {
        val appCtx = context.applicationContext
        val db = AppDatabase.getDatabase(appCtx)
        val today = LocalDate.now()
        val list = ArrayList<UpcomingObligation>()

        // 1. 信用卡 / 花呗 / 白条 还款日
        val accounts = db.assetAccountDao().getAllAssetsSync().orEmpty()
        val creditAccounts = accounts.filter { it.hasCreditBillingConfig() }
        if (creditAccounts.isNotEmpty()) {
            val allTx = db.transactionDao().getAllTransactionsSync().orEmpty()
            for (acc in creditAccounts) {
                val summary = CreditCardBillingHelper.computeAccountSummary(acc, allTx, today)
                val dueAmount = if (summary.statementDue > 0.01) summary.statementDue else summary.totalDebt
                list.add(
                    UpcomingObligation(
                        title = acc.name ?: "信用账户",
                        typeLabel = if (summary.statementDue > 0.01) "本期应还" else "信用还款",
                        amount = dueAmount,
                        daysUntil = summary.daysUntilRepayment,
                        dueDateText = "${summary.nextRepaymentDate.monthValue}月${summary.nextRepaymentDate.dayOfMonth}日",
                        dotColor = CreditCardBillingHelper.resolveHighlightColorInt(acc),
                        isCreditCard = true
                    )
                )
            }
        }

        // 2. 自动续费项目
        val renewals = AssistantConfig(appCtx).renewalList.orEmpty()
        for (item in renewals) {
            val nextDate = computeNextRenewalDate(item, today) ?: continue
            val daysUntil = ChronoUnit.DAYS.between(today, nextDate).toInt().coerceAtLeast(0)
            list.add(
                UpcomingObligation(
                    title = if (!item.`object`.isNullOrBlank()) item.`object` else "自动续费",
                    typeLabel = "自动续费",
                    amount = item.amount.toDouble(),
                    daysUntil = daysUntil,
                    dueDateText = "${nextDate.monthValue}月${nextDate.dayOfMonth}日",
                    dotColor = 0xFF7B61FF.toInt(),
                    isCreditCard = false
                )
            )
        }

        return list.sortedWith(compareBy<UpcomingObligation> { it.daysUntil }.thenByDescending { it.amount })
    }

    private fun computeNextRenewalDate(item: RenewalItem, today: LocalDate): LocalDate? {
        return try {
            val period = item.period ?: "Month"
            when (period) {
                "Month" -> {
                    val ym = YearMonth.from(today)
                    val d = item.day.coerceIn(1, ym.lengthOfMonth())
                    val candidate = ym.atDay(d)
                    if (!candidate.isBefore(today)) {
                        candidate
                    } else {
                        val nextYm = ym.plusMonths(1)
                        nextYm.atDay(item.day.coerceIn(1, nextYm.lengthOfMonth()))
                    }
                }
                "Year" -> {
                    val m = item.month.coerceIn(1, 12)
                    val ym = YearMonth.of(today.year, m)
                    val candidate = ym.atDay(item.day.coerceIn(1, ym.lengthOfMonth()))
                    if (!candidate.isBefore(today)) {
                        candidate
                    } else {
                        val nextYm = YearMonth.of(today.year + 1, m)
                        nextYm.atDay(item.day.coerceIn(1, nextYm.lengthOfMonth()))
                    }
                }
                else -> {
                    val startYear = if (item.year > 1970) item.year else today.year
                    val m = item.month.coerceIn(1, 12)
                    val ym = YearMonth.of(startYear, m)
                    var cursor = ym.atDay(item.day.coerceIn(1, ym.lengthOfMonth()))
                    val step = max(1, item.durationValue)
                    val unit = item.durationUnit ?: "Month"
                    var guard = 0
                    while (cursor.isBefore(today) && guard < 400) {
                        cursor = when (unit) {
                            "Day" -> cursor.plusDays(step.toLong())
                            "Week" -> cursor.plusWeeks(step.toLong())
                            "Year" -> cursor.plusYears(step.toLong())
                            else -> cursor.plusMonths(step.toLong())
                        }
                        guard++
                    }
                    cursor
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun loadPanoramaSnapshot(context: Context): PanoramaSnapshot {
        val appCtx = context.applicationContext
        val db = AppDatabase.getDatabase(appCtx)
        val symbol = getCurrencySymbol(appCtx)

        val today = LocalDate.now()
        val ym = YearMonth.from(today)
        val zone = ZoneId.systemDefault()
        val startOfMonth = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val startOfToday = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val endOfToday = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L

        val todayExp = db.transactionDao().getTotalAmountByTypeSync(startOfToday, endOfToday, 0) ?: 0.0
        val todayInc = db.transactionDao().getTotalAmountByTypeSync(startOfToday, endOfToday, 1) ?: 0.0
        val monthExp = db.transactionDao().getTotalAmountByTypeSync(startOfMonth, endOfToday, 0) ?: 0.0
        val monthInc = db.transactionDao().getTotalAmountByTypeSync(startOfMonth, endOfToday, 1) ?: 0.0

        val start7 = today.minusDays(6).atStartOfDay(zone).toInstant().toEpochMilli()
        val recentTx = db.transactionDao().getMinimalTransactionsSync(start7, endOfToday).orEmpty()

        val bars = DoubleArray(7)
        val labels = Array(7) { "" }
        val dayStarts = LongArray(7)
        val weekNames = arrayOf("一", "二", "三", "四", "五", "六", "日")
        for (i in 0 until 7) {
            val d = today.minusDays((6 - i).toLong())
            dayStarts[i] = d.atStartOfDay(zone).toInstant().toEpochMilli()
            labels[i] = if (i == 6) "今" else weekNames[d.dayOfWeek.value - 1]
        }

        for (tx in recentTx) {
            if (tx.type != 0) continue
            for (i in 6 downTo 0) {
                if (tx.date >= dayStarts[i]) {
                    bars[i] += tx.amount
                    break
                }
            }
        }

        return PanoramaSnapshot(
            symbol = symbol,
            todayExpense = todayExp,
            todayIncome = todayInc,
            monthExpense = monthExp,
            monthIncome = monthInc,
            monthBalance = monthInc - monthExp,
            last7DaysExpense = bars,
            last7DaysLabels = labels
        )
    }

    fun loadAssetsReimburseSnapshot(context: Context): AssetsReimburseSnapshot {
        val appCtx = context.applicationContext
        val db = AppDatabase.getDatabase(appCtx)
        val symbol = getCurrencySymbol(appCtx)

        val accounts = db.assetAccountDao().getAllAssetsSync().orEmpty()
        var totalAssets = 0.0
        var totalLiabilities = 0.0
        for (acc in accounts) {
            when (acc.type) {
                1 -> totalLiabilities += acc.amount
                else -> totalAssets += acc.amount
            }
        }
        val netAssets = totalAssets - totalLiabilities

        val allTx = db.transactionDao().getAllTransactionsSync().orEmpty()
        var pendingCount = 0
        var pendingAmount = 0.0
        for (tx in allTx) {
            if (tx.isSettled && tx.type == 0 && tx.reimburseStatus == Transaction.REIMBURSE_PENDING) {
                val p = tx.pendingReimburseAmount
                if (p > 0.004) {
                    pendingCount++
                    pendingAmount += p
                }
            }
        }

        val bigItems = db.bigItemDao().getAllBigItemsSync().orEmpty()
        var activeCount = 0
        var dailyCostSum = 0.0
        for (item in bigItems) {
            if (item.status == BigItem.STATUS_ACTIVE) {
                activeCount++
                dailyCostSum += item.dailyCost
            }
        }

        return AssetsReimburseSnapshot(
            symbol = symbol,
            netAssets = netAssets,
            totalAssets = totalAssets,
            totalLiabilities = totalLiabilities,
            pendingReimburseCount = pendingCount,
            pendingReimburseAmount = pendingAmount,
            activeBigItemCount = activeCount,
            activeBigItemDailyCost = dailyCostSum
        )
    }

    // ================= 默认纯色卡片背景 =================

    enum class BackdropShape(val widthPx: Int, val heightPx: Int, val radiusPx: Float) {
        WIDE_4X2(560, 248, 44f),
        SQUARE_2X2(300, 300, 48f),
        BAR_4X1(560, 116, 42f),
        COMPACT_2X1(280, 116, 40f)
    }

    /**
     * 统一使用默认纯色 Miuix 卡片背景，不再叠加模糊或自定义壁纸底图。
     */
    fun applyFrostedBackdrop(context: Context, views: RemoteViews, shape: BackdropShape) {
        views.setViewVisibility(R.id.iv_widget_blur_bg, View.GONE)
        views.setInt(R.id.layout_widget_content, "setBackgroundResource", R.drawable.bg_miuix_widget_card)
    }

    // ================= Canvas 高清矢量绘图 =================

    fun renderCapsuleProgressBitmap(
        progress: Int,
        isExceeded: Boolean,
        isDark: Boolean
    ): Bitmap {
        val width = 480
        val height = 22
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val r = height / 2f

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) 0x2EFFFFFF else 0x24141B29
        }
        canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), r, r, trackPaint)

        val clamped = progress.coerceIn(0, 100)
        if (clamped > 0) {
            val fillW = max(height.toFloat(), width * (clamped / 100f))
            val startColor = when {
                isExceeded -> 0xFFFF7875.toInt()
                clamped >= 80 -> 0xFFFFB84D.toInt()
                else -> 0xFF4B9EFF.toInt()
            }
            val endColor = when {
                isExceeded -> 0xFFEB3B42.toInt()
                clamped >= 80 -> 0xFFF08C00.toInt()
                else -> 0xFF28C78E.toInt()
            }
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, fillW, 0f, startColor, endColor, Shader.TileMode.CLAMP)
            }
            canvas.drawRoundRect(RectF(0f, 0f, fillW, height.toFloat()), r, r, fillPaint)
        }
        return bmp
    }

    fun renderBudgetRingBitmap(
        usedPercent: Int,
        hasBudget: Boolean,
        isDark: Boolean
    ): Bitmap {
        val size = 300
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val cx = size / 2f
        val cy = size / 2f
        val stroke = 20f
        val radius = cx - stroke - 8f
        val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)

        // 背景圆环轨道
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = if (isDark) 0x2BFFFFFF else 0x20182640
        }
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)

        // 进度弧（抗锯齿 + 圆角端帽 + 渐变）
        if (hasBudget) {
            val clamped = usedPercent.coerceIn(0, 100)
            val sweep = (clamped / 100f) * 360f
            val colors = when {
                usedPercent >= 100 -> intArrayOf(0xFFFF7875.toInt(), 0xFFEB3B42.toInt(), 0xFFFF7875.toInt())
                usedPercent >= 80 -> intArrayOf(0xFFFFB84D.toInt(), 0xFFF08C00.toInt(), 0xFFFFB84D.toInt())
                else -> intArrayOf(0xFF4B9EFF.toInt(), 0xFF28C78E.toInt(), 0xFF4B9EFF.toInt())
            }
            val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
                shader = SweepGradient(cx, cy, colors, null)
            }
            canvas.save()
            canvas.rotate(-90f, cx, cy)
            if (sweep > 0f) {
                canvas.drawArc(rect, 0f, max(8f, sweep), false, arcPaint)
            }
            canvas.restore()
        }

        // 中央百分比主文字
        val centerText = when {
            !hasBudget -> "--"
            usedPercent >= 100 -> "超支"
            else -> "${usedPercent}%"
        }
        val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = if (usedPercent >= 100 && hasBudget) 52f else 62f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = when {
                !hasBudget -> if (isDark) 0xFFC2CBE0.toInt() else 0xFF525D70.toInt()
                usedPercent >= 100 -> if (isDark) 0xFFFF6B6B.toInt() else 0xFFEB3B42.toInt()
                else -> if (isDark) 0xFFF6F8FC.toInt() else 0xFF0E131D.toInt()
            }
        }
        canvas.drawText(centerText, cx, cy + 12f, mainPaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 26f
            color = if (isDark) 0xFFAEB8CC.toInt() else 0xFF5A6578.toInt()
        }
        val subText = if (!hasBudget) "未设预算" else if (usedPercent >= 100) "已用 ${usedPercent}%" else "已使用"
        canvas.drawText(subText, cx, cy + 52f, subPaint)

        return bmp
    }

    fun renderSevenDayBarsBitmap(
        values: DoubleArray,
        labels: Array<String>,
        isDark: Boolean
    ): Bitmap {
        val width = 640
        val height = 128
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val maxVal = max(1.0, values.maxOrNull() ?: 1.0)
        val count = min(7, values.size)
        val slotW = width / count.toFloat()
        val barW = slotW * 0.28f
        val topPad = 10f
        val bottomLabelH = 30f
        val maxBarH = height - topPad - bottomLabelH

        // 底部极淡基线
        val baseLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) 0x1AFFFFFF else 0x18141B29
            strokeWidth = 2f
        }
        val baseY = height - bottomLabelH + 2f
        canvas.drawLine(slotW * 0.25f, baseY, width - slotW * 0.25f, baseY, baseLinePaint)

        val emptyBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) 0x26FFFFFF else 0x20141B29
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 23f
        }

        for (i in 0 until count) {
            val cx = slotW * i + slotW / 2f
            val v = values[i]
            val ratio = (v / maxVal).toFloat().coerceIn(0f, 1f)
            val barH = if (v > 0.004) max(14f, maxBarH * ratio) else 8f
            val left = cx - barW / 2f
            val right = cx + barW / 2f
            val bottom = height - bottomLabelH
            val top = bottom - barH
            val radius = barW / 2f

            val paint = if (v <= 0.004) {
                emptyBarPaint
            } else if (i == count - 1) {
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, top, 0f, bottom,
                        0xFF56A0FF.toInt(), 0xFF2B7BFF.toInt(),
                        Shader.TileMode.CLAMP
                    )
                }
            } else {
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, top, 0f, bottom,
                        if (isDark) 0x8C8BB8FF.toInt() else 0x853482FF.toInt(),
                        if (isDark) 0x455E94FF else 0x403482FF,
                        Shader.TileMode.CLAMP
                    )
                }
            }
            canvas.drawRoundRect(RectF(left, top, right, bottom), radius, radius, paint)

            labelPaint.color = if (i == count - 1) {
                if (isDark) 0xFF66A6FF.toInt() else 0xFF2B7BFF.toInt()
            } else if (isDark) {
                0xFFB3BDD2.toInt()
            } else {
                0xFF545F73.toInt()
            }
            labelPaint.typeface = if (i == count - 1) {
                Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            } else {
                Typeface.DEFAULT
            }
            canvas.drawText(labels.getOrElse(i) { "" }, cx, height - 4f, labelPaint)
        }

        return bmp
    }

    // ================= 交互 PendingIntent 工厂（统一经由 exported MainActivity 路由，确保澎湃 OS 100% 可打开） =================

    private const val PI_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun buildMainRouterIntent(
        context: Context,
        action: String,
        reqCode: Int,
        tabResId: Int = 0
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            this.action = Intent.ACTION_VIEW
            data = Uri.parse("budgetapp://widget/$action/$reqCode")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_WIDGET_ACTION, action)
            if (tabResId != 0) {
                putExtra(EXTRA_WIDGET_TARGET_TAB, tabResId)
            }
        }
        return PendingIntent.getActivity(context, reqCode, intent, PI_FLAGS)
    }

    fun openMainTabIntent(context: Context, tabResId: Int, reqCode: Int): PendingIntent {
        return buildMainRouterIntent(context, ACTION_OPEN_TAB, reqCode, tabResId)
    }

    fun openQuickRecordIntent(context: Context, reqCode: Int): PendingIntent {
        return buildMainRouterIntent(context, ACTION_QUICK_RECORD, reqCode)
    }

    fun openAiChatIntent(context: Context, reqCode: Int): PendingIntent {
        return buildMainRouterIntent(context, ACTION_AI_CHAT, reqCode)
    }

    fun openReimburseIntent(context: Context, reqCode: Int): PendingIntent {
        return buildMainRouterIntent(context, ACTION_REIMBURSE, reqCode)
    }

    fun openAutoRenewalIntent(context: Context, reqCode: Int): PendingIntent {
        return buildMainRouterIntent(context, ACTION_AUTO_RENEWAL, reqCode)
    }

    fun openFinancialReportIntent(context: Context, reqCode: Int): PendingIntent {
        return buildMainRouterIntent(context, ACTION_FINANCIAL_REPORT, reqCode)
    }

    fun refreshWidgetIntent(context: Context, cls: Class<*>, reqCode: Int): PendingIntent {
        val intent = Intent(context, cls).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
            data = Uri.parse("budgetapp://widget/refresh/$reqCode")
            val ids = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, cls))
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        }
        return PendingIntent.getBroadcast(context, reqCode, intent, PI_FLAGS)
    }
}
