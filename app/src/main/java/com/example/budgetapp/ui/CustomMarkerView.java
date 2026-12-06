package com.example.budgetapp.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RenderNode;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.cardview.widget.CardView;
import androidx.core.graphics.ColorUtils;

import com.example.budgetapp.R;
import com.example.budgetapp.miuix.MiuixViewStyler;
import com.example.budgetapp.miuix.MiuixWallpaperGlass;
import com.example.budgetapp.util.ThemeConfig;
import com.github.mikephil.charting.charts.Chart;
import com.github.mikephil.charting.components.MarkerView;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.highlight.Highlight;
import com.github.mikephil.charting.utils.MPPointF;

import java.util.HashMap;
import java.util.Map;

public class CustomMarkerView extends MarkerView {
    private final TextView tvDate;
    private final TextView tvIncome;
    private final TextView tvExpense;
    private final TextView tvNet;
    private final CardView cardRoot;
    private final View dividerView;
    private final boolean isMiuixMode;
    private final boolean isMiuixCustomBg;
    private final RenderNode glassRenderNode;
    private final int[] chartLoc = new int[2];

    private String suffix = ""; // 单位 (月/日)
    private String[] customLabels = null; // 用于周视图 (周一, 周二...)

    // 数据源缓存
    private Map<Integer, Double> incomeMap = new HashMap<>();
    private Map<Integer, Double> expenseMap = new HashMap<>();

    public CustomMarkerView(Context context, int layoutResource) {
        super(context, layoutResource);
        tvDate = findViewById(R.id.tv_marker_date);
        tvIncome = findViewById(R.id.tv_marker_income);
        tvExpense = findViewById(R.id.tv_marker_expense);
        tvNet = findViewById(R.id.tv_marker_net);

        CardView foundCard = null;
        if (getChildCount() > 0 && getChildAt(0) instanceof CardView) {
            foundCard = (CardView) getChildAt(0);
        }
        cardRoot = foundCard;

        View foundDivider = null;
        if (cardRoot != null && cardRoot.getChildCount() > 0 && cardRoot.getChildAt(0) instanceof LinearLayout) {
            LinearLayout ll = (LinearLayout) cardRoot.getChildAt(0);
            for (int i = 0; i < ll.getChildCount(); i++) {
                View child = ll.getChildAt(i);
                if (!(child instanceof TextView)) {
                    foundDivider = child;
                    break;
                }
            }
        }
        dividerView = foundDivider;

        isMiuixMode = ThemeConfig.isMiuixMode(context);
        isMiuixCustomBg = isMiuixMode && ThemeConfig.isMiuixCustomBgActive(context);
        glassRenderNode = (isMiuixCustomBg && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                ? new RenderNode("miuix_chart_marker_glass")
                : null;

        if (isMiuixMode) {
            applyMiuixStyle(context);
        }
    }

    private void applyMiuixStyle(Context context) {
        MiuixViewStyler.Palette palette = MiuixViewStyler.resolvePalette(context);
        if (cardRoot != null) {
            if (isMiuixCustomBg) {
                cardRoot.setCardBackgroundColor(Color.TRANSPARENT);
                cardRoot.setCardElevation(0f);
            } else {
                cardRoot.setCardBackgroundColor(palette.getCardSurface());
                cardRoot.setCardElevation(TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_DIP, palette.isDark() ? 6f : 4f,
                        context.getResources().getDisplayMetrics()));
            }
        }
        if (tvDate != null) tvDate.setTextColor(palette.getOnSurface());
        if (tvIncome != null) tvIncome.setTextColor(palette.getIncomeRed());
        if (tvExpense != null) tvExpense.setTextColor(palette.getExpenseGreen());
        if (tvNet != null) tvNet.setTextColor(palette.getPrimary());
        if (dividerView != null) dividerView.setBackgroundColor(palette.getDividerLine());
    }

    // 关键方法：接收外部传入的数据源
    public void setSourceData(Map<Integer, Double> income, Map<Integer, Double> expense, String suffix, String[] customLabels) {
        this.incomeMap = income;
        this.expenseMap = expense;
        this.suffix = suffix;
        this.customLabels = customLabels;
    }

    @Override
    public void refreshContent(Entry e, Highlight highlight) {
        // e.getX() 得到的是 X 轴的索引 (1, 2, 3...)
        int index = (int) e.getX();

        // 1. 设置日期标题
        if (customLabels != null && index >= 1 && index < customLabels.length) {
            tvDate.setText(customLabels[index]); // 显示 "周一"
        } else {
            tvDate.setText(index + suffix); // 显示 "1月" 或 "15日"
        }

        // 2. 从 Map 中查找全部数据 (无论点击的是哪条线)
        double in = incomeMap.getOrDefault(index, 0.0);
        double out = expenseMap.getOrDefault(index, 0.0);
        double net = in - out;

        // 3. 设置数值显示 (【修改点】改为保留两位小数)
        tvIncome.setText(String.format("收入: +%.2f", in));
        tvExpense.setText(String.format("支出: -%.2f", out));

        String netSign = net >= 0 ? "+" : "";
        tvNet.setText(String.format("净收支: %s%.2f", netSign, net));

        super.refreshContent(e, highlight);
    }

    @Override
    public void draw(Canvas canvas, float posX, float posY) {
        if (!isMiuixCustomBg) {
            super.draw(canvas, posX, posY);
            return;
        }
        Chart<?> chart = getChartView();
        MPPointF offset = getOffsetForDrawingAtPoint(posX, posY);
        float drawX = posX + offset.x;
        float drawY = posY + offset.y;

        int saveId = canvas.save();
        canvas.translate(drawX, drawY);
        if (chart != null && getWidth() > 0 && getHeight() > 0) {
            chart.getLocationOnScreen(chartLoc);
            float screenX = chartLoc[0] + drawX;
            float screenY = chartLoc[1] + drawY;
            MiuixViewStyler.Palette palette = MiuixViewStyler.resolvePalette(getContext());
            float radiusPx = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP, 16f, getResources().getDisplayMetrics());
            int tintAlpha = palette.isDark() ? 168 : 188;
            int tintColor = ColorUtils.setAlphaComponent(palette.getCardSurface(), tintAlpha);
            MiuixWallpaperGlass.drawLiveGlassOnCanvas(
                    canvas,
                    chart,
                    glassRenderNode,
                    getWidth(),
                    getHeight(),
                    screenX,
                    screenY,
                    radiusPx,
                    tintColor,
                    palette.getGlassBorderColor(),
                    24f
            );
        }
        draw(canvas);
        canvas.restoreToCount(saveId);
    }

    @Override
    public MPPointF getOffset() {
        // 让气泡居中显示在点的上方
        return new MPPointF(-(getWidth() / 2f), -getHeight());
    }
}