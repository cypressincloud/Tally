package com.example.budgetapp.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.example.budgetapp.R;
import com.example.budgetapp.miuix.MiuixViewStyler;

import java.time.LocalDate;
import java.util.Collections;
import java.util.Map;

/**
 * GitHub 贡献格子风格的 365 天年度消费热力图（仅在统计模块「年」视图展示）。
 * 零嵌套 View，单次 Canvas 绘制 53×7 圆角格子，跟随莫奈主题主色分 4 档深浅着色。
 */
public class YearHeatmapView extends View {

    private int year = LocalDate.now().getYear();
    private Map<LocalDate, Double> dailyExpenses = Collections.emptyMap();
    private double maxDailyExpense = 0.0;

    private final Paint cellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF cellRect = new RectF();

    private int accentColor = 0xFF3482FF;
    private int emptyCellColor = 0x22808080;
    private int labelColor = 0xFF888888;

    public YearHeatmapView(Context context) {
        super(context);
        init(context);
    }

    public YearHeatmapView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public YearHeatmapView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        labelPaint.setTextSize(9.5f * density);
        labelPaint.setTextAlign(Paint.Align.LEFT);
        refreshThemeColors(context);
    }

    public void refreshThemeColors(Context context) {
        accentColor = MiuixViewStyler.resolveColor(context, R.color.app_blue);
        labelColor = MiuixViewStyler.resolveColor(context, R.color.text_secondary);
        boolean isDark = (context.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        emptyCellColor = isDark ? 0x26FFFFFF : 0x1A000000;
        labelPaint.setColor(labelColor);
    }

    public void setYearData(int year, Map<LocalDate, Double> dailyExpenses) {
        this.year = year;
        this.dailyExpenses = dailyExpenses != null ? dailyExpenses : Collections.emptyMap();
        double max = 0.0;
        for (Double v : this.dailyExpenses.values()) {
            if (v != null && v > max) max = v;
        }
        this.maxDailyExpense = max;
        refreshThemeColors(getContext());
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        float density = getResources().getDisplayMetrics().density;
        int padH = getPaddingLeft() + getPaddingRight();
        int usableW = Math.max(1, width - padH);
        float gap = 2f * density;
        int cols = 53;
        float cellSize = Math.max(3f * density, (usableW - gap * (cols - 1)) / cols);
        float labelH = 16f * density;
        int desiredH = Math.round(labelH + 7 * cellSize + 6 * gap + getPaddingTop() + getPaddingBottom());
        setMeasuredDimension(width, resolveSize(desiredH, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        int usableW = getWidth() - getPaddingLeft() - getPaddingRight();
        if (usableW <= 0) return;

        int cols = 53;
        float gap = 2f * density;
        float cellSize = Math.max(2f * density, (usableW - gap * (cols - 1)) / cols);
        float corner = Math.min(2.2f * density, cellSize * 0.3f);
        float labelH = 14f * density;
        float startX = getPaddingLeft();
        float startY = getPaddingTop() + labelH;

        LocalDate jan1 = LocalDate.of(year, 1, 1);
        LocalDate dec31 = LocalDate.of(year, 12, 31);
        int startDow = jan1.getDayOfWeek().getValue() - 1; // Mon = 0 .. Sun = 6

        int lastLabelMonth = -1;
        float lastLabelX = -100f;
        float minLabelGap = 24f * density;

        LocalDate cur = jan1;
        int dayIdx = 0;
        while (!cur.isAfter(dec31)) {
            int slot = startDow + dayIdx;
            int col = slot / 7;
            int row = slot % 7;
            if (col >= cols) break;

            float x = startX + col * (cellSize + gap);
            float y = startY + row * (cellSize + gap);

            // 月份刻度标签（1月..12月）
            if (cur.getDayOfMonth() == 1 && cur.getMonthValue() != lastLabelMonth) {
                if (x - lastLabelX >= minLabelGap) {
                    canvas.drawText(cur.getMonthValue() + "月", x, getPaddingTop() + 10f * density, labelPaint);
                    lastLabelX = x;
                }
                lastLabelMonth = cur.getMonthValue();
            }

            Double val = dailyExpenses.get(cur);
            double amount = val != null ? val : 0.0;
            cellPaint.setColor(resolveLevelColor(amount));
            cellRect.set(x, y, x + cellSize, y + cellSize);
            canvas.drawRoundRect(cellRect, corner, corner, cellPaint);

            cur = cur.plusDays(1);
            dayIdx++;
        }
    }

    private int resolveLevelColor(double amount) {
        if (amount <= 0.001 || maxDailyExpense <= 0.001) {
            return emptyCellColor;
        }
        double ratio = amount / maxDailyExpense;
        int alpha;
        if (ratio < 0.2) alpha = 72;
        else if (ratio < 0.45) alpha = 132;
        else if (ratio < 0.75) alpha = 192;
        else alpha = 255;
        return ColorUtils.setAlphaComponent(accentColor, alpha);
    }
}
