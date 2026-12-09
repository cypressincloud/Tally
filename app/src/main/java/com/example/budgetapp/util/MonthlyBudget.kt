package com.example.budgetapp.util

import android.content.Context
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

object MonthlyBudget {
    const val KEY_RECORD_DATE_BACKGROUND = "budget_miuix_date_background"
    const val KEY_RECORD_CARD = "budget_miuix_record_card"

    @JvmStatic
    fun resolve(context: Context, month: YearMonth): Float {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("is_budget_enabled", false)) return 0f

        val startTime = prefs.getLong("budget_start_time", 0)
        if (startTime > 0) {
            val startMonth = YearMonth.from(Instant.ofEpochMilli(startTime).atZone(ZoneId.systemDefault()))
            if (month.isBefore(startMonth)) return 0f
        }

        if (!prefs.getBoolean("is_detailed_budget_enabled", false)) {
            return prefs.getFloat(
                "budget_${month.year}_${month.monthValue}", prefs.getFloat("monthly_budget", 0f)
            )
        }
        var total = 0f
        for (category in CategoryManager.getExpenseCategories(context)) {
            total += prefs.getFloat("budget_cat_$category", 0f)
        }
        return total
    }
}
