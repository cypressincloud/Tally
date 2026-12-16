package com.example.budgetapp.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.example.budgetapp.R
import java.util.concurrent.Executors

/**
 * 桌面小组件 5：净资产 · 待报销 · 大件日均（4×2 Miuix 磨砂风）
 */
class MiuixAssetsReimburseWidget : AppWidgetProvider() {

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
                val snap = MiuixWidgetEngine.loadAssetsReimburseSnapshot(context)
                val breakdown = "资产 ${MiuixWidgetEngine.formatCompact(snap.symbol, snap.totalAssets)} · 负债 ${MiuixWidgetEngine.formatCompact(snap.symbol, snap.totalLiabilities)}"
                val dailyText = "${MiuixWidgetEngine.formatMoney(snap.symbol, snap.activeBigItemDailyCost)}/天"

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_miuix_assets_reimburse)
                    MiuixWidgetEngine.applyFrostedBackdrop(context, views, MiuixWidgetEngine.BackdropShape.WIDE_4X2)
                    views.setTextViewText(R.id.tv_assets_breakdown, breakdown)
                    views.setTextViewText(R.id.tv_assets_net_hero, MiuixWidgetEngine.formatMoney(snap.symbol, snap.netAssets))
                    views.setTextViewText(R.id.tv_widget_reimburse_amount, MiuixWidgetEngine.formatMoney(snap.symbol, snap.pendingReimburseAmount))
                    views.setTextViewText(R.id.tv_widget_reimburse_count, "${snap.pendingReimburseCount} 笔待核销")
                    views.setTextViewText(R.id.tv_widget_big_item_daily, dailyText)
                    views.setTextViewText(R.id.tv_widget_big_item_count, "${snap.activeBigItemCount} 件服役中")

                    views.setOnClickPendingIntent(
                        R.id.widget_root,
                        MiuixWidgetEngine.openMainTabIntent(context, R.id.nav_assets, 5001)
                    )
                    views.setOnClickPendingIntent(
                        R.id.card_widget_reimburse,
                        MiuixWidgetEngine.openReimburseIntent(context, 5002)
                    )
                    views.setOnClickPendingIntent(
                        R.id.card_widget_big_items,
                        MiuixWidgetEngine.openMainTabIntent(context, R.id.nav_assets, 5003)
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
