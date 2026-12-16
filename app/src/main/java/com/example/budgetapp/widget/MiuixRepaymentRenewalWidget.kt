package com.example.budgetapp.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.example.budgetapp.R
import java.util.concurrent.Executors

/**
 * 桌面小组件 3：近期信用卡还款 / 自动续费倒计时（4×2 Miuix 磨砂风，宽裕双行列表）
 */
class MiuixRepaymentRenewalWidget : AppWidgetProvider() {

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
                val symbol = MiuixWidgetEngine.getCurrencySymbol(context)
                val items = MiuixWidgetEngine.loadUpcomingObligations(context)
                val warnColor = ContextCompat.getColor(context, R.color.widget_warn)
                val dangerColor = ContextCompat.getColor(context, R.color.widget_danger)
                val accentColor = ContextCompat.getColor(context, R.color.widget_accent)

                val rowIds = intArrayOf(R.id.row_obligation_1, R.id.row_obligation_2)
                val dotIds = intArrayOf(R.id.tv_ob1_dot, R.id.tv_ob2_dot)
                val titleIds = intArrayOf(R.id.tv_ob1_title, R.id.tv_ob2_title)
                val subIds = intArrayOf(R.id.tv_ob1_sub, R.id.tv_ob2_sub)
                val amountIds = intArrayOf(R.id.tv_ob1_amount, R.id.tv_ob2_amount)
                val daysIds = intArrayOf(R.id.tv_ob1_days, R.id.tv_ob2_days)

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_miuix_repayment_renewal)
                    MiuixWidgetEngine.applyFrostedBackdrop(context, views, MiuixWidgetEngine.BackdropShape.WIDE_4X2)
                    views.setTextViewText(R.id.tv_obligation_count, if (items.size > 2) "共 ${items.size} 项" else "${items.size} 项")

                    if (items.isEmpty()) {
                        views.setViewVisibility(R.id.tv_obligation_empty, View.VISIBLE)
                        for (rowId in rowIds) views.setViewVisibility(rowId, View.GONE)
                    } else {
                        views.setViewVisibility(R.id.tv_obligation_empty, View.GONE)
                        for (i in 0 until 2) {
                            if (i < items.size) {
                                val ob = items[i]
                                views.setViewVisibility(rowIds[i], View.VISIBLE)
                                views.setTextColor(dotIds[i], ob.dotColor)
                                views.setTextViewText(titleIds[i], ob.title)
                                views.setTextViewText(subIds[i], "${ob.dueDateText} · ${ob.typeLabel}")
                                views.setTextViewText(amountIds[i], MiuixWidgetEngine.formatCompact(symbol, ob.amount))

                                val daysLabel = when (ob.daysUntil) {
                                    0 -> "今天"
                                    1 -> "明天"
                                    else -> "${ob.daysUntil}天后"
                                }
                                views.setTextViewText(daysIds[i], daysLabel)
                                val pillColor = when {
                                    ob.daysUntil <= 1 -> dangerColor
                                    ob.daysUntil <= 5 -> warnColor
                                    else -> accentColor
                                }
                                views.setTextColor(daysIds[i], pillColor)
                                views.setInt(
                                    daysIds[i],
                                    "setBackgroundResource",
                                    if (ob.daysUntil <= 5) R.drawable.bg_miuix_widget_badge_warn else R.drawable.bg_miuix_widget_badge
                                )
                            } else {
                                views.setViewVisibility(rowIds[i], View.GONE)
                            }
                        }
                    }

                    views.setOnClickPendingIntent(
                        R.id.widget_root,
                        MiuixWidgetEngine.openMainTabIntent(context, R.id.nav_assets, 3001)
                    )
                    views.setOnClickPendingIntent(
                        R.id.btn_open_renewals,
                        MiuixWidgetEngine.openAutoRenewalIntent(context, 3002)
                    )
                    views.setOnClickPendingIntent(
                        R.id.btn_refresh_obligations,
                        MiuixWidgetEngine.refreshWidgetIntent(context, MiuixRepaymentRenewalWidget::class.java, 3003)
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
