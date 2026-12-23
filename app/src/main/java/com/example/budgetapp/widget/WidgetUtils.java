package com.example.budgetapp.widget;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

public class WidgetUtils {
    // 一键刷新全部 12 款 Miuix 磨砂风桌面小组件
    public static void updateAllWidgets(Context context) {
        if (context == null) return;
        try {
            Context appCtx = context.getApplicationContext();
            Class<?>[] widgetClasses = {
                    MiuixQuickSpendWidget.class,
                    MiuixBudgetRingWidget.class,
                    MiuixRepaymentRenewalWidget.class,
                    MiuixPanoramaWidget.class,
                    MiuixAssetsReimburseWidget.class,
                    MiuixQuickBarWidget.class,
                    MiuixTodayCompactWidget.class,
                    MiuixTodaySquareWidget.class,
                    MiuixTodayBarWidget.class,
                    MiuixTodayWideWidget.class,
                    MiuixMonthSquareWidget.class,
                    MiuixMonthBarWidget.class
            };

            AppWidgetManager manager = AppWidgetManager.getInstance(appCtx);
            for (Class<?> cls : widgetClasses) {
                int[] ids = manager.getAppWidgetIds(new ComponentName(appCtx, cls));
                if (ids == null || ids.length == 0) continue;
                Intent intent = new Intent(appCtx, cls);
                intent.setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
                intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids);
                appCtx.sendBroadcast(intent);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
