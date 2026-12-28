package com.example.budgetapp.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.example.budgetapp.R
import java.time.LocalDate
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * 桌面小组件 2：本月预算环形进度条（2×2 Miuix 磨砂风）
 */
class MiuixBudgetRingWidget : AppWidgetProvider() {

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        EXECUTOR.execute {
            try {
                val snap = MiuixWidgetEngine.loadBudgetSnapshot(context)
                val lightRingBitmap = MiuixWidgetEngine.renderBudgetRingBitmap(
                    usedPercent = snap.monthUsedPercent,
                    hasBudget = snap.hasBudget,
                    isDark = false
                )
                val darkRingBitmap = MiuixWidgetEngine.renderBudgetRingBitmap(
                    usedPercent = snap.monthUsedPercent,
                    hasBudget = snap.hasBudget,
                    isDark = true
                )
                val monthBadge = "${LocalDate.now().monthValue}月"

                val remainText = when {
                    !snap.hasBudget -> "点击设置预算"
                    snap.monthExceeded -> "超支 ${MiuixWidgetEngine.formatCompact(snap.symbol, abs(snap.remainingBudget))}"
                    else -> "余 ${MiuixWidgetEngine.formatCompact(snap.symbol, snap.remainingBudget)}"
                }
                val totalText = if (snap.hasBudget) {
                    "已用 ${MiuixWidgetEngine.formatCompact(snap.symbol, snap.monthExpense)} / ${MiuixWidgetEngine.formatCompact(snap.symbol, snap.monthlyBudget)}"
                } else {
                    "本月已花 ${MiuixWidgetEngine.formatCompact(snap.symbol, snap.monthExpense)}"
                }

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_miuix_budget_ring)
                    MiuixWidgetEngine.applyFrostedBackdrop(context, views, MiuixWidgetEngine.BackdropShape.SQUARE_2X2)
                    views.setTextViewText(R.id.tv_ring_month_badge, monthBadge)
                    MiuixWidgetEngine.setDayNightBitmap(
                        context,
                        views,
                        R.id.iv_budget_ring,
                        lightRingBitmap,
                        darkRingBitmap
                    )
                    views.setTextViewText(R.id.tv_ring_remain, remainText)
                    MiuixWidgetEngine.setDynamicTextColor(
                        context,
                        views,
                        R.id.tv_ring_remain,
                        if (snap.monthExceeded) R.color.widget_danger else R.color.widget_text_primary
                    )
                    views.setTextViewText(R.id.tv_ring_total, totalText)

                    views.setOnClickPendingIntent(
                        R.id.widget_root,
                        MiuixWidgetEngine.openMainTabIntent(context, R.id.nav_budget, 2001)
                    )
                    appWidgetManager.updateAppWidget(id, views)
                }
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val EXECUTOR = Executors.newSingleThreadExecutor()
    }
}
