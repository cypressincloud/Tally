package com.example.budgetapp.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.example.budgetapp.R
import java.time.LocalDate
import java.util.concurrent.Executors

/**
 * 桌面小组件 4：收支全景 + 近7天柱状图（4×2 Miuix 磨砂风）
 */
class MiuixPanoramaWidget : AppWidgetProvider() {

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
                val snap = MiuixWidgetEngine.loadPanoramaSnapshot(context)
                val lightBarsBitmap = MiuixWidgetEngine.renderSevenDayBarsBitmap(
                    values = snap.last7DaysExpense,
                    labels = snap.last7DaysLabels,
                    isDark = false
                )
                val darkBarsBitmap = MiuixWidgetEngine.renderSevenDayBarsBitmap(
                    values = snap.last7DaysExpense,
                    labels = snap.last7DaysLabels,
                    isDark = true
                )
                val monthTag = "${LocalDate.now().monthValue}月 · 近7天"
                val balSign = if (snap.monthBalance >= 0) "+" else ""

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_miuix_panorama)
                    MiuixWidgetEngine.applyFrostedBackdrop(context, views, MiuixWidgetEngine.BackdropShape.WIDE_4X2)
                    views.setTextViewText(R.id.tv_pano_month_tag, monthTag)
                    views.setTextViewText(R.id.tv_pano_today_exp, MiuixWidgetEngine.formatExpenseSigned(snap.symbol, snap.todayExpense))
                    views.setTextViewText(R.id.tv_pano_month_exp, MiuixWidgetEngine.formatExpenseSigned(snap.symbol, snap.monthExpense))
                    views.setTextViewText(R.id.tv_pano_month_balance, "$balSign${MiuixWidgetEngine.formatCompact(snap.symbol, snap.monthBalance)}")
                    MiuixWidgetEngine.setDayNightBitmap(
                        context,
                        views,
                        R.id.iv_pano_bars,
                        lightBarsBitmap,
                        darkBarsBitmap
                    )

                    views.setOnClickPendingIntent(
                        R.id.widget_root,
                        MiuixWidgetEngine.openMainTabIntent(context, R.id.nav_stats, 4001)
                    )
                    views.setOnClickPendingIntent(
                        R.id.btn_pano_quick_add,
                        MiuixWidgetEngine.openQuickRecordIntent(context, 4002)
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
