package com.example.budgetapp.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import android.widget.RemoteViews
import com.example.budgetapp.R
import java.time.LocalDate
import java.util.concurrent.Executors

private val SUMMARY_WIDGET_EXECUTOR = Executors.newSingleThreadExecutor()

/**
 * 桌面小组件 7：今日收支 · 极简胶囊（2×1 / 1×2 Miuix 磨砂风）
 */
class MiuixTodayCompactWidget : AppWidgetProvider() {

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        SUMMARY_WIDGET_EXECUTOR.execute {
            try {
                val snap = MiuixWidgetEngine.loadTodaySummarySnapshot(context)
                val expText = MiuixWidgetEngine.formatExpenseSigned(snap.symbol, snap.todayExpense)
                val incText = if (snap.todayIncome > 0.005) {
                    "收 ${MiuixWidgetEngine.formatIncomeSigned(snap.symbol, snap.todayIncome)}"
                } else {
                    "今日 ${snap.todayCount} 笔"
                }

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_miuix_today_compact)
                    MiuixWidgetEngine.applyFrostedBackdrop(context, views, MiuixWidgetEngine.BackdropShape.COMPACT_2X1)
                    views.setTextViewText(R.id.tv_today_compact_exp, expText)
                    views.setTextViewText(R.id.tv_today_compact_inc, incText)
                    views.setOnClickPendingIntent(
                        R.id.widget_root,
                        MiuixWidgetEngine.openMainTabIntent(context, R.id.nav_record, 7001)
                    )
                    views.setOnClickPendingIntent(
                        R.id.btn_today_compact_add,
                        MiuixWidgetEngine.openQuickRecordIntent(context, 7002)
                    )
                    appWidgetManager.updateAppWidget(id, views)
                }
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * 桌面小组件 8：今日收支 · 方形卡片（2×2 Miuix 磨砂风）
 */
class MiuixTodaySquareWidget : AppWidgetProvider() {

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        SUMMARY_WIDGET_EXECUTOR.execute {
            try {
                val snap = MiuixWidgetEngine.loadTodaySummarySnapshot(context)
                val today = LocalDate.now()
                val dateText = "${today.monthValue}/${today.dayOfMonth}"
                val expText = MiuixWidgetEngine.formatExpenseSigned(snap.symbol, snap.todayExpense)
                val incText = MiuixWidgetEngine.formatIncomeSigned(snap.symbol, snap.todayIncome)
                val balText = MiuixWidgetEngine.formatBalanceSigned(snap.symbol, snap.todayBalance)

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_miuix_today_square)
                    MiuixWidgetEngine.applyFrostedBackdrop(context, views, MiuixWidgetEngine.BackdropShape.SQUARE_2X2)
                    views.setTextViewText(R.id.tv_today_sq_date, dateText)
                    views.setTextViewText(R.id.tv_today_sq_exp, expText)
                    views.setTextViewText(R.id.tv_today_sq_inc, incText)
                    views.setTextViewText(R.id.tv_today_sq_bal, balText)
                    views.setOnClickPendingIntent(
                        R.id.widget_root,
                        MiuixWidgetEngine.openMainTabIntent(context, R.id.nav_record, 8001)
                    )
                    appWidgetManager.updateAppWidget(id, views)
                }
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * 桌面小组件 9：今日收支 · 单行横条（4×1 / 1×4 Miuix 磨砂风）
 */
class MiuixTodayBarWidget : AppWidgetProvider() {

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        SUMMARY_WIDGET_EXECUTOR.execute {
            try {
                val snap = MiuixWidgetEngine.loadTodaySummarySnapshot(context)
                val expText = MiuixWidgetEngine.formatExpenseSigned(snap.symbol, snap.todayExpense)
                val incText = MiuixWidgetEngine.formatIncomeSigned(snap.symbol, snap.todayIncome)
                val balText = MiuixWidgetEngine.formatBalanceSigned(snap.symbol, snap.todayBalance)

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_miuix_today_bar)
                    MiuixWidgetEngine.applyFrostedBackdrop(context, views, MiuixWidgetEngine.BackdropShape.BAR_4X1)
                    views.setTextViewText(R.id.tv_today_bar_exp, expText)
                    views.setTextViewText(R.id.tv_today_bar_inc, incText)
                    views.setTextViewText(R.id.tv_today_bar_bal, balText)
                    views.setOnClickPendingIntent(
                        R.id.widget_root,
                        MiuixWidgetEngine.openMainTabIntent(context, R.id.nav_record, 9001)
                    )
                    views.setOnClickPendingIntent(
                        R.id.btn_today_bar_add,
                        MiuixWidgetEngine.openQuickRecordIntent(context, 9002)
                    )
                    appWidgetManager.updateAppWidget(id, views)
                }
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * 桌面小组件 10：今日收支 · 详情宽卡（4×2 / 2×4 Miuix 磨砂风）
 */
class MiuixTodayWideWidget : AppWidgetProvider() {

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        SUMMARY_WIDGET_EXECUTOR.execute {
            try {
                val snap = MiuixWidgetEngine.loadTodaySummarySnapshot(context)
                val today = LocalDate.now()
                val badge = "${today.monthValue}月${today.dayOfMonth}日 · ${snap.todayCount}笔"
                val expText = MiuixWidgetEngine.formatExpenseSigned(snap.symbol, snap.todayExpense)
                val incText = MiuixWidgetEngine.formatIncomeSigned(snap.symbol, snap.todayIncome)
                val balText = MiuixWidgetEngine.formatBalanceSigned(snap.symbol, snap.todayBalance)
                val monthFoot = "本月支出 ${MiuixWidgetEngine.formatCompact(snap.symbol, snap.monthExpense)} · 本月收入 ${MiuixWidgetEngine.formatCompact(snap.symbol, snap.monthIncome)}"

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_miuix_today_wide)
                    MiuixWidgetEngine.applyFrostedBackdrop(context, views, MiuixWidgetEngine.BackdropShape.WIDE_4X2)
                    views.setTextViewText(R.id.tv_today_wide_badge, badge)
                    views.setTextViewText(R.id.tv_today_wide_exp, expText)
                    views.setTextViewText(R.id.tv_today_wide_inc, incText)
                    views.setTextViewText(R.id.tv_today_wide_bal, balText)
                    views.setTextViewText(R.id.tv_today_wide_month_foot, monthFoot)
                    views.setOnClickPendingIntent(
                        R.id.widget_root,
                        MiuixWidgetEngine.openMainTabIntent(context, R.id.nav_record, 10001)
                    )
                    views.setOnClickPendingIntent(
                        R.id.btn_today_wide_add,
                        MiuixWidgetEngine.openQuickRecordIntent(context, 10002)
                    )
                    val isLocalOnly = com.example.budgetapp.util.LocalOnlyModeManager.isEnabled(context)
                    views.setViewVisibility(R.id.btn_today_wide_ai, if (isLocalOnly) android.view.View.GONE else android.view.View.VISIBLE)
                    if (!isLocalOnly) {
                        views.setOnClickPendingIntent(
                            R.id.btn_today_wide_ai,
                            MiuixWidgetEngine.openAiChatIntent(context, 10003)
                        )
                    }
                    appWidgetManager.updateAppWidget(id, views)
                }
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * 桌面小组件 11：本月收支 · 方形卡片（2×2 Miuix 磨砂风）
 */
class MiuixMonthSquareWidget : AppWidgetProvider() {

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        SUMMARY_WIDGET_EXECUTOR.execute {
            try {
                val snap = MiuixWidgetEngine.loadTodaySummarySnapshot(context)
                val today = LocalDate.now()
                val badge = "${today.monthValue}月"
                val balText = MiuixWidgetEngine.formatBalanceSigned(snap.symbol, snap.monthBalance)
                val expText = MiuixWidgetEngine.formatExpenseSigned(snap.symbol, snap.monthExpense)
                val incText = MiuixWidgetEngine.formatIncomeSigned(snap.symbol, snap.monthIncome)

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_miuix_month_square)
                    MiuixWidgetEngine.applyFrostedBackdrop(context, views, MiuixWidgetEngine.BackdropShape.SQUARE_2X2)
                    views.setTextViewText(R.id.tv_month_sq_badge, badge)
                    views.setTextViewText(R.id.tv_month_sq_bal, balText)
                    views.setTextViewText(R.id.tv_month_sq_exp, expText)
                    views.setTextViewText(R.id.tv_month_sq_inc, incText)
                    views.setOnClickPendingIntent(
                        R.id.widget_root,
                        MiuixWidgetEngine.openMainTabIntent(context, R.id.nav_stats, 11001)
                    )
                    appWidgetManager.updateAppWidget(id, views)
                }
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * 桌面小组件 12：本月收支 · 单行横条（4×1 / 1×4 Miuix 磨砂风）
 */
class MiuixMonthBarWidget : AppWidgetProvider() {

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        SUMMARY_WIDGET_EXECUTOR.execute {
            try {
                val snap = MiuixWidgetEngine.loadTodaySummarySnapshot(context)
                val expText = MiuixWidgetEngine.formatExpenseSigned(snap.symbol, snap.monthExpense)
                val incText = MiuixWidgetEngine.formatIncomeSigned(snap.symbol, snap.monthIncome)
                val balText = MiuixWidgetEngine.formatBalanceSigned(snap.symbol, snap.monthBalance)

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_miuix_month_bar)
                    MiuixWidgetEngine.applyFrostedBackdrop(context, views, MiuixWidgetEngine.BackdropShape.BAR_4X1)
                    views.setTextViewText(R.id.tv_month_bar_exp, expText)
                    views.setTextViewText(R.id.tv_month_bar_inc, incText)
                    views.setTextViewText(R.id.tv_month_bar_bal, balText)
                    views.setOnClickPendingIntent(
                        R.id.widget_root,
                        MiuixWidgetEngine.openMainTabIntent(context, R.id.nav_stats, 12001)
                    )
                    views.setOnClickPendingIntent(
                        R.id.btn_month_bar_add,
                        MiuixWidgetEngine.openQuickRecordIntent(context, 12002)
                    )
                    appWidgetManager.updateAppWidget(id, views)
                }
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}
