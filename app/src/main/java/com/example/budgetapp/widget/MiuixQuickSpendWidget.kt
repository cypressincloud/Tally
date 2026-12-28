package com.example.budgetapp.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.example.budgetapp.R
import java.time.LocalDate
import java.util.concurrent.Executors

/**
 * 桌面小组件 1：今日可花 + 快捷记一笔 / AI 记账（4×2 Miuix 磨砂风）
 */
class MiuixQuickSpendWidget : AppWidgetProvider() {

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
                val today = LocalDate.now()
                val dateBadge = "${today.monthValue}月${today.dayOfMonth}日"

                val titleText = if (snap.hasBudget) {
                    if (snap.todayExceeded) "今日已超支" else "今日可安心花"
                } else {
                    "今日净支出"
                }
                val heroText = when {
                    !snap.hasBudget -> MiuixWidgetEngine.formatMoney(snap.symbol, snap.todayExpense)
                    snap.todayExceeded -> MiuixWidgetEngine.formatMoney(snap.symbol, snap.todayExpense - snap.todayLimit)
                    else -> MiuixWidgetEngine.formatMoney(snap.symbol, snap.todaySafeSpend)
                }
                val subText = if (snap.hasBudget) {
                    "今日已花 ${MiuixWidgetEngine.formatCompact(snap.symbol, snap.todayExpense)} · 剩 ${snap.remainingDays} 天"
                } else {
                    "本月已花 ${MiuixWidgetEngine.formatCompact(snap.symbol, snap.monthExpense)} · 点此设预算"
                }
                val progress = if (snap.hasBudget && snap.todayLimit > 0.01) {
                    ((snap.todayExpense / snap.todayLimit) * 100.0).toInt().coerceIn(0, 100)
                } else {
                    0
                }
                val lightBarBitmap = MiuixWidgetEngine.renderCapsuleProgressBitmap(
                    progress = progress,
                    isExceeded = snap.todayExceeded,
                    isDark = false
                )
                val darkBarBitmap = MiuixWidgetEngine.renderCapsuleProgressBitmap(
                    progress = progress,
                    isExceeded = snap.todayExceeded,
                    isDark = true
                )

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_miuix_quick_spend)
                    MiuixWidgetEngine.applyFrostedBackdrop(context, views, MiuixWidgetEngine.BackdropShape.WIDE_4X2)
                    views.setTextViewText(R.id.tv_quick_spend_title, titleText)
                    views.setTextViewText(R.id.tv_quick_spend_date, dateBadge)
                    views.setTextViewText(R.id.tv_quick_spend_hero, heroText)
                    MiuixWidgetEngine.setDynamicTextColor(
                        context,
                        views,
                        R.id.tv_quick_spend_hero,
                        if (snap.todayExceeded) R.color.widget_danger else R.color.widget_text_primary
                    )
                    views.setTextViewText(R.id.tv_quick_spend_sub, subText)
                    MiuixWidgetEngine.setDayNightBitmap(
                        context,
                        views,
                        R.id.iv_quick_spend_bar,
                        lightBarBitmap,
                        darkBarBitmap
                    )

                    views.setOnClickPendingIntent(
                        R.id.widget_root,
                        MiuixWidgetEngine.openMainTabIntent(context, if (snap.hasBudget) R.id.nav_record else R.id.nav_budget, 1001)
                    )
                    views.setOnClickPendingIntent(
                        R.id.btn_widget_quick_add,
                        MiuixWidgetEngine.openQuickRecordIntent(context, 1002)
                    )
                    val isLocalOnly = com.example.budgetapp.util.LocalOnlyModeManager.isEnabled(context)
                    views.setViewVisibility(R.id.btn_widget_quick_ai, if (isLocalOnly) android.view.View.GONE else android.view.View.VISIBLE)
                    if (!isLocalOnly) {
                        views.setOnClickPendingIntent(
                            R.id.btn_widget_quick_ai,
                            MiuixWidgetEngine.openAiChatIntent(context, 1003)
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

    companion object {
        private val EXECUTOR = Executors.newSingleThreadExecutor()
    }
}
