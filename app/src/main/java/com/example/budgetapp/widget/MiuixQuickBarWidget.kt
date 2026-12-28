package com.example.budgetapp.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.example.budgetapp.R
import java.util.concurrent.Executors

/**
 * 桌面小组件 6：极简记账工具条（4×1 Miuix 磨砂风）
 */
class MiuixQuickBarWidget : AppWidgetProvider() {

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
                val todayText = MiuixWidgetEngine.formatExpenseSigned(snap.symbol, snap.todayExpense)

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_miuix_quick_bar)
                    MiuixWidgetEngine.applyFrostedBackdrop(context, views, MiuixWidgetEngine.BackdropShape.BAR_4X1)
                    views.setTextViewText(R.id.tv_bar_today_exp, todayText)

                    views.setOnClickPendingIntent(
                        R.id.widget_root,
                        MiuixWidgetEngine.openMainTabIntent(context, R.id.nav_record, 6001)
                    )
                    views.setOnClickPendingIntent(
                        R.id.btn_bar_add,
                        MiuixWidgetEngine.openQuickRecordIntent(context, 6002)
                    )
                    val isLocalOnly = com.example.budgetapp.util.LocalOnlyModeManager.isEnabled(context)
                    views.setViewVisibility(R.id.btn_bar_ai, if (isLocalOnly) android.view.View.GONE else android.view.View.VISIBLE)
                    if (!isLocalOnly) {
                        views.setOnClickPendingIntent(
                            R.id.btn_bar_ai,
                            MiuixWidgetEngine.openAiChatIntent(context, 6003)
                        )
                    }
                    views.setOnClickPendingIntent(
                        R.id.btn_bar_report,
                        MiuixWidgetEngine.openFinancialReportIntent(context, 6004)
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
