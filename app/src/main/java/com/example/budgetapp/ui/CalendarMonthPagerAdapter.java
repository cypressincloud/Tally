package com.example.budgetapp.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import com.example.budgetapp.R;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.RenewalItem;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.miuix.MiuixViewStyler;
import com.example.budgetapp.miuix.MiuixWallpaperGlass;
import com.example.budgetapp.util.CreditCardBillingHelper;
import com.example.budgetapp.util.MonthlyBudget;
import com.example.budgetapp.util.HapticUtils;
import com.example.budgetapp.util.ThemeConfig;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 无限左右跟手滑动日历月页适配器（ViewPager2 + 纯 6x7 LinearLayout ViewHolder 复用 + 后台 ±2 月预取缓存）。
 * - 4/5/6 行自然切换，每行 weight=1 自动均分总高度（与小米日历一致，5 行更宽松且高度严丝合缝对齐 6 行）
 * - 首尾非本月日期浅灰展示（与小米日历一致）
 * - 全程仅复用 3~4 个月页 ViewHolder，零重复 inflate、零嵌套 RecyclerView
 * - 每日金额汇总 O(1) 查表 + 农历静态缓存 + 后台单线程预取前后 ±2 个月，连续快滑 50 个月不掉帧
 */
public class CalendarMonthPagerAdapter extends RecyclerView.Adapter<CalendarMonthPagerAdapter.MonthPageViewHolder> {

    public static final int CENTER_POSITION = 5000;
    public static final int TOTAL_PAGES = 10000;

    private static final Pattern OVERTIME_HOURS_PATTERN = Pattern.compile("时长:\\s*([0-9.]+)\\s*小时");
    private static final ConcurrentHashMap<LocalDate, String> LUNAR_CACHE = new ConcurrentHashMap<>();

    public static final class DailySummary {
        public double balanceSum;
        public double incomeSum;
        public double expenseSum;
        public double overtimeAmount;
        public double overtimeHours;
        public boolean hasBalance;
        public boolean hasIncome;
        public boolean hasExpense;
        public boolean hasOvertime;

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof DailySummary)) return false;
            DailySummary that = (DailySummary) o;
            return Double.compare(that.balanceSum, balanceSum) == 0
                    && Double.compare(that.incomeSum, incomeSum) == 0
                    && Double.compare(that.expenseSum, expenseSum) == 0
                    && Double.compare(that.overtimeAmount, overtimeAmount) == 0
                    && Double.compare(that.overtimeHours, overtimeHours) == 0
                    && hasBalance == that.hasBalance
                    && hasIncome == that.hasIncome
                    && hasExpense == that.hasExpense
                    && hasOvertime == that.hasOvertime;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(balanceSum, incomeSum, expenseSum, overtimeAmount, overtimeHours,
                    hasBalance, hasIncome, hasExpense, hasOvertime);
        }
    }

    public interface OnDateClickListener {
        void onDateClick(LocalDate date, boolean isCurrentMonth);
    }

    private final Context appContext;
    private final YearMonth anchorMonth;
    private final OnDateClickListener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService prefetchExecutor = Executors.newSingleThreadExecutor();

    private final ConcurrentHashMap<YearMonth, Map<LocalDate, DailySummary>> monthSummaryCache = new ConcurrentHashMap<>();
    private final Set<YearMonth> inFlightMonths = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private volatile int cacheGeneration = 0;

    private List<RenewalItem> renewalItems = new ArrayList<>();
    private List<AssetAccount> creditAccounts = new ArrayList<>();
    private LocalDate selectedDate;
    private int filterMode = 0;

    public CalendarMonthPagerAdapter(@NonNull Context context, @NonNull YearMonth anchorMonth, @NonNull OnDateClickListener listener) {
        this.appContext = context.getApplicationContext();
        this.anchorMonth = anchorMonth;
        this.listener = listener;
        setHasStableIds(true);
    }

    public YearMonth getMonthForPosition(int position) {
        return anchorMonth.plusMonths(position - CENTER_POSITION);
    }

    public int getPositionForMonth(YearMonth month) {
        long diff = ChronoUnit.MONTHS.between(anchorMonth, month);
        int pos = CENTER_POSITION + (int) diff;
        return Math.max(0, Math.min(TOTAL_PAGES - 1, pos));
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public int getItemCount() {
        return TOTAL_PAGES;
    }

    public void setRenewalItems(List<RenewalItem> items) {
        this.renewalItems = items != null ? new ArrayList<>(items) : new ArrayList<>();
        notifyVisiblePages(null);
    }

    public void setCreditAccounts(List<AssetAccount> accounts, YearMonth center) {
        List<AssetAccount> filtered = new ArrayList<>();
        if (accounts != null) {
            for (AssetAccount a : accounts) {
                if (a != null && a.hasCreditBillingConfig()) {
                    filtered.add(a);
                }
            }
        }
        this.creditAccounts = filtered;
        notifyDataSetChanged();
    }

    public void setFilterMode(int mode) {
        if (this.filterMode == mode) return;
        this.filterMode = mode;
        notifyDataSetChanged();
    }

    public void setSelectedDate(LocalDate newDate, YearMonth currentMonth) {
        LocalDate oldDate = this.selectedDate;
        this.selectedDate = newDate;
        if (oldDate != null) {
            YearMonth oldYm = YearMonth.from(oldDate);
            notifyItemChanged(getPositionForMonth(oldYm));
        }
        if (newDate != null) {
            YearMonth newYm = YearMonth.from(newDate);
            notifyItemChanged(getPositionForMonth(newYm));
            if (currentMonth != null && !currentMonth.equals(newYm)) {
                notifyItemChanged(getPositionForMonth(currentMonth));
            }
        }
    }

    /**
     * 当当前月 LiveData 发射时调用：
     * - 若与缓存数据完全一致（普通左右翻页触发 setDateRange），直接跳过，零重建零重绘！
     * - 仅在真正发生账单增删改时才更新当前月并使邻近月失效重取。
     */
    public void onCurrentMonthDataUpdated(@NonNull YearMonth currentMonth, @NonNull List<Transaction> transactions) {
        Map<LocalDate, DailySummary> newMap = buildDailySummaryMap(transactions);
        Map<LocalDate, DailySummary> existing = monthSummaryCache.get(currentMonth);
        if (existing != null && existing.equals(newMap)) {
            return;
        }
        cacheGeneration++;
        monthSummaryCache.clear();
        inFlightMonths.clear();
        monthSummaryCache.put(currentMonth, newMap);
        notifyItemChanged(getPositionForMonth(currentMonth));
        prefetchAround(currentMonth);
    }

    /**
     * 切换账本时强制清空全部月份缓存并重新预取。
     */
    public void invalidateCacheAndPrefetch(@NonNull YearMonth center) {
        cacheGeneration++;
        monthSummaryCache.clear();
        inFlightMonths.clear();
        notifyDataSetChanged();
        prefetchAround(center);
    }

    /**
     * 后台滑动窗口预取 [center - 3 .. center + 3] 共 7 个月的数据，连续快滑多月始终命中内存缓存。
     */
    public void prefetchAround(@NonNull YearMonth center) {
        final int gen = cacheGeneration;
        final int[] offsets = {0, -1, 1, -2, 2, -3, 3};
        for (int off : offsets) {
            YearMonth target = center.plusMonths(off);
            if (monthSummaryCache.containsKey(target) || !inFlightMonths.add(target)) {
                continue;
            }
            prefetchExecutor.execute(() -> {
                try {
                    if (gen != cacheGeneration) return;
                    LocalDate firstDay = target.atDay(1);
                    int leading = firstDay.getDayOfWeek().getValue() - 1;
                    LocalDate gridStart = firstDay.minusDays(leading);
                    int totalSlots = leading + target.lengthOfMonth();
                    int rows = (totalSlots + 6) / 7;
                    LocalDate gridEndExclusive = gridStart.plusDays(rows * 7L);

                    ZoneId zone = ZoneId.systemDefault();
                    long startMillis = gridStart.atStartOfDay(zone).toInstant().toEpochMilli();
                    long endMillis = gridEndExclusive.atStartOfDay(zone).toInstant().toEpochMilli() - 1L;

                    long effectiveLedgerId = com.example.budgetapp.util.LedgerManager.getEffectiveLedgerId(appContext);
                    List<Transaction> list = AppDatabase.getDatabase(appContext)
                            .transactionDao()
                            .getTransactionsByRangeAndLedgerSync(startMillis, endMillis, effectiveLedgerId);
                    Map<LocalDate, DailySummary> map = buildDailySummaryMap(list);
                    // 同时预热该月农历缓存，避免主线程首次渲染计算农历
                    for (int i = 0; i < rows * 7; i++) {
                        getLunarText(gridStart.plusDays(i));
                    }
                    if (gen != cacheGeneration) return;
                    monthSummaryCache.put(target, map);
                    int pos = getPositionForMonth(target);
                    mainHandler.post(() -> {
                        if (gen == cacheGeneration) {
                            notifyItemChanged(pos);
                        }
                    });
                } catch (Exception ignored) {
                } finally {
                    inFlightMonths.remove(target);
                }
            });
        }
    }

    public void shutdown() {
        prefetchExecutor.shutdownNow();
    }

    private void notifyVisiblePages(YearMonth center) {
        if (center == null) {
            notifyDataSetChanged();
        } else {
            int pos = getPositionForMonth(center);
            notifyItemRangeChanged(Math.max(0, pos - 1), 3);
        }
    }

    private static Map<LocalDate, DailySummary> buildDailySummaryMap(List<Transaction> transactions) {
        if (transactions == null || transactions.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<LocalDate, DailySummary> map = new HashMap<>();
        ZoneId zone = ZoneId.systemDefault();
        for (Transaction t : transactions) {
            if (!t.isSettled) continue;
            if (t.type == 2 || "资产互转".equals(t.category)) continue;

            LocalDate date = Instant.ofEpochMilli(t.date).atZone(zone).toLocalDate();
            DailySummary s = map.get(date);
            if (s == null) {
                s = new DailySummary();
                map.put(date, s);
            }
            if (t.type == 0) {
                s.expenseSum += t.amount;
                s.hasExpense = true;
                s.balanceSum -= t.amount;
                s.hasBalance = true;
            } else if (t.type == 1) {
                if ("加班".equals(t.category)) {
                    s.overtimeAmount += t.amount;
                    s.hasOvertime = true;
                    if (t.note != null) {
                        Matcher m = OVERTIME_HOURS_PATTERN.matcher(t.note);
                        if (m.find()) {
                            try {
                                s.overtimeHours += Double.parseDouble(m.group(1));
                            } catch (NumberFormatException ignored) {
                            }
                        }
                    }
                } else {
                    s.incomeSum += t.amount;
                    s.hasIncome = true;
                    s.balanceSum += t.amount;
                    s.hasBalance = true;
                }
            }
        }
        return map;
    }

    public static String getLunarText(LocalDate date) {
        String cached = LUNAR_CACHE.get(date);
        if (cached != null) return cached;
        String netText = "";
        try {
            com.nlf.calendar.Solar solar = com.nlf.calendar.Solar.fromYmd(
                    date.getYear(), date.getMonthValue(), date.getDayOfMonth());
            com.nlf.calendar.Lunar lunar = solar.getLunar();
            String festival = "";
            if (lunar.getFestivals() != null && !lunar.getFestivals().isEmpty()) {
                festival = lunar.getFestivals().get(0);
            } else if (solar.getFestivals() != null && !solar.getFestivals().isEmpty()) {
                festival = solar.getFestivals().get(0);
            } else if (lunar.getJieQi() != null && !lunar.getJieQi().isEmpty()) {
                festival = lunar.getJieQi();
            }
            if (festival != null && !festival.isEmpty()) {
                netText = festival;
            } else if (lunar.getDay() == 1) {
                netText = lunar.getMonthInChinese() + "月";
            } else {
                netText = lunar.getDayInChinese();
            }
            if (netText.length() > 3) {
                netText = netText.substring(0, 3) + "...";
            }
        } catch (Exception ignored) {
        }
        LUNAR_CACHE.put(date, netText);
        return netText;
    }

    private static int getThemeColor(Context context, int attr) {
        TypedValue typedValue = new TypedValue();
        if (context.getTheme().resolveAttribute(attr, typedValue, true)) {
            if (typedValue.resourceId != 0) {
                return context.getColor(typedValue.resourceId);
            }
            return typedValue.data;
        }
        return Color.GRAY;
    }

    public static boolean isRenewalDate(RenewalItem item, LocalDate targetDate) {
        if ("Month".equals(item.period)) {
            return targetDate.getDayOfMonth() == item.day;
        } else if ("Year".equals(item.period)) {
            return targetDate.getMonthValue() == item.month && targetDate.getDayOfMonth() == item.day;
        } else if ("Custom".equals(item.period)) {
            int startYear = item.year > 2000 ? item.year : targetDate.getYear();
            LocalDate startDate;
            try {
                startDate = LocalDate.of(startYear, item.month, item.day);
            } catch (Exception e) {
                return false;
            }
            if (targetDate.isBefore(startDate)) return false;
            int value = item.durationValue > 0 ? item.durationValue : 1;
            if ("Day".equals(item.durationUnit)) {
                return ChronoUnit.DAYS.between(startDate, targetDate) % value == 0;
            } else if ("Week".equals(item.durationUnit)) {
                return ChronoUnit.DAYS.between(startDate, targetDate) % (7L * value) == 0;
            } else if ("Month".equals(item.durationUnit)) {
                int diffMonths = (targetDate.getYear() - startDate.getYear()) * 12
                        + (targetDate.getMonthValue() - startDate.getMonthValue());
                return diffMonths >= 0 && diffMonths % value == 0
                        && startDate.plusMonths(diffMonths).equals(targetDate);
            } else if ("Year".equals(item.durationUnit)) {
                int diffYears = targetDate.getYear() - startDate.getYear();
                return diffYears >= 0 && diffYears % value == 0
                        && startDate.plusYears(diffYears).equals(targetDate);
            }
        }
        return false;
    }

    @NonNull
    @Override
    public MonthPageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context context = parent.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        int padH = Math.round(8f * density);
        int padV = Math.round(2f * density);

        LinearLayout pageRoot = new LinearLayout(context);
        pageRoot.setOrientation(LinearLayout.VERTICAL);
        pageRoot.setPadding(padH, padV, padH, padV);
        pageRoot.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        LayoutInflater inflater = LayoutInflater.from(context);
        LinearLayout[] rows = new LinearLayout[6];
        View[] spacers = new View[5];
        CellRefs[] cells = new CellRefs[42];

        for (int r = 0; r < 6; r++) {
            if (r > 0) {
                View spacer = new View(context);
                spacer.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
                ));
                spacers[r - 1] = spacer;
                pageRoot.addView(spacer);
            }
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));
            rows[r] = row;

            for (int c = 0; c < 7; c++) {
                View cellView = inflater.inflate(R.layout.item_calendar_day, row, false);
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                );
                cellView.setLayoutParams(cellLp);
                if (cellView instanceof LinearLayout) {
                    ((LinearLayout) cellView).setGravity(Gravity.CENTER);
                }

                CellRefs refs = new CellRefs(cellView);
                cellView.setOnClickListener(v -> {
                    if (refs.boundDate != null) {
                        HapticUtils.tap(v, HapticUtils.Scope.CALENDAR);
                        listener.onDateClick(refs.boundDate, refs.boundIsCurrentMonth);
                    }
                });
                cells[r * 7 + c] = refs;
                row.addView(cellView);
            }
            pageRoot.addView(row);
        }

        return new MonthPageViewHolder(pageRoot, rows, spacers, cells);
    }

    @Override
    public void onBindViewHolder(@NonNull MonthPageViewHolder holder, int position) {
        YearMonth month = getMonthForPosition(position);
        Context context = holder.itemView.getContext();

        // 若该月尚未入缓存，立即异步触发预取
        Map<LocalDate, DailySummary> summaryMap = monthSummaryCache.get(month);
        if (summaryMap == null) {
            summaryMap = Collections.emptyMap();
            prefetchAround(month);
        }

        LocalDate firstDay = month.atDay(1);
        int leadingDays = firstDay.getDayOfWeek().getValue() - 1; // 周一 = 0
        int daysInMonth = month.lengthOfMonth();
        int totalSlots = leadingDays + daysInMonth;
        int rowCount = (totalSlots + 6) / 7; // 自然 4 / 5 / 6 行
        LocalDate gridStart = firstDay.minusDays(leadingDays);

        // 5x7 与 6x7 首尾对齐均分高度；4x7 顶部对齐且第 5 行占位不可见、只保留 3 个行间 spacer，比 5x7 稍微更宽松一些
        for (int r = 0; r < 6; r++) {
            if (r < rowCount) {
                holder.rows[r].setVisibility(View.VISIBLE);
            } else if (rowCount == 4 && r == 4) {
                holder.rows[r].setVisibility(View.INVISIBLE);
            } else {
                holder.rows[r].setVisibility(View.GONE);
            }
            if (r > 0) {
                holder.spacers[r - 1].setVisibility(r < rowCount ? View.VISIBLE : View.GONE);
            }
        }
        // 清理不可见行的点击数据引用
        for (int i = rowCount * 7; i < 42; i++) {
            holder.cells[i].boundDate = null;
        }

        // 预取本页共用颜色与配置（每页只查一次，不在 42 个格子里重复查）
        boolean isMiuix = ThemeConfig.isMiuixMode(context);
        boolean isMiuixGlass = ThemeConfig.isMiuixCustomBgActive(context);
        SharedPreferences prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        boolean isCustomBg = prefs.getInt("theme_mode", -1) == 3 || isMiuixGlass;

        int colorPrimaryText = isMiuix
                ? MiuixViewStyler.resolveColor(context, R.color.text_primary)
                : getThemeColor(context, android.R.attr.textColorPrimary);
        int colorSecondaryText = isMiuix
                ? MiuixViewStyler.resolveColor(context, R.color.text_secondary)
                : getThemeColor(context, android.R.attr.textColorSecondary);
        int themeColor = MiuixViewStyler.resolveColor(context, R.color.app_blue);
        int incomeRed = MiuixViewStyler.resolveColor(context, R.color.income_red);
        int expenseGreen = MiuixViewStyler.resolveColor(context, R.color.expense_green);
        int lunarColor = MiuixViewStyler.resolveColor(context, R.color.calendar_lunar_text);
        int whiteSurface = ContextCompat.getColor(context, R.color.white);
        int budgetExceedColor = ContextCompat.getColor(context, R.color.budget_exceed_bg);
        int budgetSafeColor = ContextCompat.getColor(context, R.color.budget_safe_bg);
        MiuixViewStyler.Palette palette = isMiuixGlass ? MiuixViewStyler.resolvePalette(context) : null;

        float monthlyBudget = MonthlyBudget.resolve(context, month);
        boolean isBudgetEnabled = monthlyBudget > 0f;
        LocalDate today = LocalDate.now();
        float density = context.getResources().getDisplayMetrics().density;
        int insetH = Math.round(4f * density);
        int insetV = Math.round(3f * density);
        float radius11 = 11.5f * density;
        int stroke15 = Math.max(1, Math.round(1.5f * density));

        Map<Integer, List<AssetAccount>> repaymentMap = CreditCardBillingHelper.getRepaymentMapForMonth(
                month.getYear(), month.getMonthValue(), creditAccounts);
        Map<Integer, List<AssetAccount>> billingMap = CreditCardBillingHelper.getBillingMapForMonth(
                month.getYear(), month.getMonthValue(), creditAccounts);

        int visibleCells = rowCount * 7;
        for (int i = 0; i < visibleCells; i++) {
            LocalDate date = gridStart.plusDays(i);
            boolean isCurrentMonth = date.getYear() == month.getYear() && date.getMonth() == month.getMonth();
            CellRefs cell = holder.cells[i];
            cell.boundDate = date;
            cell.boundIsCurrentMonth = isCurrentMonth;
            List<AssetAccount> dayRepayAccounts = isCurrentMonth ? repaymentMap.get(date.getDayOfMonth()) : null;
            List<AssetAccount> dayBillAccounts = isCurrentMonth ? billingMap.get(date.getDayOfMonth()) : null;

            bindCell(
                    cell, date, isCurrentMonth, today, summaryMap.get(date), dayRepayAccounts, dayBillAccounts,
                    colorPrimaryText, colorSecondaryText, themeColor, incomeRed, expenseGreen,
                    lunarColor, whiteSurface, budgetExceedColor, budgetSafeColor,
                    isMiuixGlass, isCustomBg, palette,
                    isBudgetEnabled, monthlyBudget, insetH, insetV, radius11, stroke15
            );
        }
    }

    private void bindCell(
            CellRefs cell,
            LocalDate date,
            boolean isCurrentMonth,
            LocalDate today,
            DailySummary summary,
            List<AssetAccount> dayRepayAccounts,
            List<AssetAccount> dayBillAccounts,
            int colorPrimaryText,
            int colorSecondaryText,
            int themeColor,
            int incomeRed,
            int expenseGreen,
            int lunarColor,
            int whiteSurface,
            int budgetExceedColor,
            int budgetSafeColor,
            boolean isMiuixGlass,
            boolean isCustomBg,
            MiuixViewStyler.Palette palette,
            boolean isBudgetEnabled,
            float monthlyBudget,
            int insetH,
            int insetV,
            float radius11,
            int stroke15
    ) {
        Context context = cell.root.getContext();
        cell.tvDay.setText(String.valueOf(date.getDayOfMonth()));

        int defaultDayColor;
        if (isCurrentMonth) {
            cell.tvDay.setAlpha(1.0f);
            DayOfWeek dow = date.getDayOfWeek();
            boolean isWeekend = dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY;
            defaultDayColor = isWeekend ? themeColor : colorPrimaryText;
        } else {
            cell.tvDay.setAlpha(0.32f);
            defaultDayColor = colorSecondaryText;
        }

        // O(1) 提取当日展示数值
        double dailySum = 0;
        double dailyHours = 0;
        double dailyExpenseForBudget = summary != null ? summary.expenseSum : 0;
        if (summary != null) {
            switch (filterMode) {
                case 0:
                    dailySum = summary.balanceSum;
                    break;
                case 1:
                    dailySum = summary.incomeSum;
                    break;
                case 2:
                    dailySum = summary.expenseSum;
                    break;
                case 3:
                    dailySum = summary.overtimeAmount;
                    break;
                case 4:
                    dailyHours = summary.overtimeHours;
                    dailySum = summary.overtimeAmount;
                    break;
            }
        }

        String netText;
        int defaultNetColor;
        if (Math.abs(dailySum) > 0.001 || dailyHours > 0) {
            if (filterMode == 4) {
                netText = String.format(Locale.US, "%.1fh", dailyHours);
                defaultNetColor = Color.parseColor("#2196F3");
            } else {
                netText = String.format(Locale.US, "%.2f", dailySum);
                if (netText.length() > 6) {
                    int dotIdx = netText.indexOf('.');
                    if (dotIdx >= 0) netText = netText.substring(0, dotIdx);
                }
                if (filterMode == 2) {
                    defaultNetColor = expenseGreen;
                } else if (filterMode == 3) {
                    defaultNetColor = Color.parseColor("#FF9800");
                } else {
                    defaultNetColor = dailySum > 0 ? incomeRed : expenseGreen;
                }
            }
        } else {
            netText = getLunarText(date);
            defaultNetColor = lunarColor;
        }

        boolean isToday = date.equals(today);
        boolean isSelected = date.equals(selectedDate);
        boolean isRenewalDay = false;
        for (int r = 0; r < renewalItems.size(); r++) {
            if (isRenewalDate(renewalItems.get(r), date)) {
                isRenewalDay = true;
                break;
            }
        }

        int padL = cell.root.getPaddingLeft();
        int padT = cell.root.getPaddingTop();
        int padR = cell.root.getPaddingRight();
        int padB = cell.root.getPaddingBottom();

        boolean isRepaymentDay = dayRepayAccounts != null && !dayRepayAccounts.isEmpty();
        boolean isBillingDay = dayBillAccounts != null && !dayBillAccounts.isEmpty();
        int repayHighlightColor = isRepaymentDay
                ? CreditCardBillingHelper.resolveHighlightColorInt(dayRepayAccounts.get(0))
                : 0;
        int billHighlightColor = isBillingDay
                ? CreditCardBillingHelper.resolveBillingHighlightColorInt(dayBillAccounts.get(0))
                : 0;

        // 计算背景状态签名：若与该复用格子上次一致则直接跳过 setBackground，避免每页创建 42 个 Drawable
        int bgKind;
        if (isSelected) {
            bgKind = isCurrentMonth ? 1 : 2;
        } else if (isToday) {
            bgKind = isCurrentMonth ? 3 : 4;
        } else if (isRepaymentDay) {
            bgKind = 10;
        } else if (isBillingDay) {
            bgKind = 11;
        } else if (isRenewalDay) {
            bgKind = 5;
        } else if (isBudgetEnabled && isCurrentMonth && !date.isAfter(today)) {
            double dailyBudget = monthlyBudget / date.lengthOfMonth();
            bgKind = (dailyExpenseForBudget > dailyBudget) ? 6 : 7;
        } else {
            bgKind = isCurrentMonth ? 8 : 9;
        }
        int themeSig = (isMiuixGlass ? 2 : (isCustomBg ? 1 : 0))
                + (palette != null && palette.isDark() ? 10 : 0)
                + (themeColor * 31)
                + (repayHighlightColor * 17)
                + (billHighlightColor * 13);
        int bgKey = bgKind * 1000003 ^ themeSig;
        boolean needUpdateBg = (cell.lastBgKey != bgKey);

        if (isSelected) {
            if (needUpdateBg) {
                GradientDrawable border = new GradientDrawable();
                border.setShape(GradientDrawable.RECTANGLE);
                border.setCornerRadius(radius11);
                border.setStroke(stroke15, themeColor);
                if (isMiuixGlass && palette != null) {
                    Drawable glass = MiuixWallpaperGlass.createUniformGlassDrawable(
                            cell.root, palette, 11f, false,
                            isCurrentMonth ? (palette.isDark() ? 130 : 150) : (palette.isDark() ? 90 : 110)
                    );
                    border.setColor(Color.TRANSPARENT);
                    cell.root.setBackground(new InsetDrawable(new LayerDrawable(new Drawable[]{glass, border}), insetH, insetV, insetH, insetV));
                } else if (isCustomBg) {
                    border.setColor(ColorUtils.setAlphaComponent(whiteSurface, isCurrentMonth ? 230 : 153));
                    cell.root.setBackground(new InsetDrawable(border, insetH, insetV, insetH, insetV));
                } else {
                    border.setColor(Color.TRANSPARENT);
                    cell.root.setBackground(new InsetDrawable(border, insetH, insetV, insetH, insetV));
                }
            }
            cell.tvDay.setTextColor(defaultDayColor);
            cell.root.setSelected(true);
        } else if (isToday) {
            if (needUpdateBg) {
                if (isMiuixGlass && palette != null) {
                    Drawable glass = MiuixWallpaperGlass.createTintedGlassDrawable(
                            cell.root, palette.getPrimary(), isCurrentMonth ? 185 : 115,
                            palette.getGlassBorderColor(), 11f, true
                    );
                    cell.root.setBackground(new InsetDrawable(glass, insetH, insetV, insetH, insetV));
                } else {
                    cell.root.setBackgroundResource(R.drawable.bg_calendar_today);
                    Drawable bg = cell.root.getBackground();
                    if (bg != null) {
                        bg = bg.mutate();
                        bg.setTint(themeColor);
                        bg.setAlpha(isCustomBg ? (isCurrentMonth ? 230 : 153) : 255);
                    }
                }
            }
            cell.tvDay.setTextColor(Color.WHITE);
            cell.tvDay.setAlpha(isCurrentMonth ? 1.0f : 0.35f);
            cell.root.setSelected(false);
        } else if (isRepaymentDay) {
            if (needUpdateBg) {
                GradientDrawable fill = new GradientDrawable();
                fill.setShape(GradientDrawable.RECTANGLE);
                fill.setCornerRadius(radius11);
                if (isMiuixGlass && palette != null) {
                    Drawable glass = MiuixWallpaperGlass.createUniformGlassDrawable(
                            cell.root, palette, 11f, false, palette.isDark() ? 115 : 136
                    );
                    fill.setColor(ColorUtils.setAlphaComponent(repayHighlightColor, palette.isDark() ? 68 : 48));
                    cell.root.setBackground(new InsetDrawable(new LayerDrawable(new Drawable[]{glass, fill}), insetH, insetV, insetH, insetV));
                } else {
                    boolean dark = ThemeConfig.isMiuixEffectiveDark(context);
                    fill.setColor(ColorUtils.setAlphaComponent(repayHighlightColor, dark ? 64 : 44));
                    cell.root.setBackground(new InsetDrawable(fill, insetH, insetV, insetH, insetV));
                }
            }
            cell.tvDay.setTextColor(defaultDayColor);
            cell.root.setSelected(false);
        } else if (isBillingDay) {
            if (needUpdateBg) {
                GradientDrawable fill = new GradientDrawable();
                fill.setShape(GradientDrawable.RECTANGLE);
                fill.setCornerRadius(radius11);
                if (isMiuixGlass && palette != null) {
                    Drawable glass = MiuixWallpaperGlass.createUniformGlassDrawable(
                            cell.root, palette, 11f, false, palette.isDark() ? 115 : 136
                    );
                    fill.setColor(ColorUtils.setAlphaComponent(billHighlightColor, palette.isDark() ? 64 : 42));
                    cell.root.setBackground(new InsetDrawable(new LayerDrawable(new Drawable[]{glass, fill}), insetH, insetV, insetH, insetV));
                } else {
                    boolean dark = ThemeConfig.isMiuixEffectiveDark(context);
                    fill.setColor(ColorUtils.setAlphaComponent(billHighlightColor, dark ? 58 : 38));
                    cell.root.setBackground(new InsetDrawable(fill, insetH, insetV, insetH, insetV));
                }
            }
            cell.tvDay.setTextColor(defaultDayColor);
            cell.root.setSelected(false);
        } else if (isRenewalDay) {
            if (needUpdateBg) {
                if (isMiuixGlass && palette != null) {
                    Drawable glass = MiuixWallpaperGlass.createUniformGlassDrawable(
                            cell.root, palette, 11f, false, palette.isDark() ? 115 : 136
                    );
                    GradientDrawable border = new GradientDrawable();
                    border.setShape(GradientDrawable.RECTANGLE);
                    border.setCornerRadius(radius11);
                    border.setColor(Color.TRANSPARENT);
                    border.setStroke(stroke15, incomeRed);
                    cell.root.setBackground(new InsetDrawable(new LayerDrawable(new Drawable[]{glass, border}), insetH, insetV, insetH, insetV));
                } else {
                    cell.root.setBackgroundResource(R.drawable.bg_selected_date);
                    Drawable bg = cell.root.getBackground();
                    if (bg != null) bg.mutate().setTint(incomeRed);
                }
            }
            cell.tvDay.setTextColor(defaultDayColor);
            cell.root.setSelected(false);
        } else if (isBudgetEnabled && isCurrentMonth && !date.isAfter(today)) {
            if (needUpdateBg) {
                boolean isExceed = (bgKind == 6);
                if (isMiuixGlass && palette != null) {
                    int tintColor = isExceed ? budgetExceedColor : budgetSafeColor;
                    Drawable glass = MiuixWallpaperGlass.createTintedGlassDrawable(
                            cell.root, tintColor, palette.isDark() ? 150 : 165,
                            palette.getGlassBorderColor(), 11f, true
                    );
                    cell.root.setBackground(new InsetDrawable(glass, insetH, insetV, insetH, insetV));
                } else {
                    cell.root.setBackgroundResource(isExceed ? R.drawable.bg_budget_exceed : R.drawable.bg_budget_safe);
                    Drawable bg = cell.root.getBackground();
                    if (bg != null) bg.mutate().setAlpha(isCustomBg ? 230 : 255);
                }
            }
            cell.tvDay.setTextColor(defaultDayColor);
            cell.root.setSelected(false);
        } else {
            if (needUpdateBg) {
                if (isMiuixGlass && palette != null) {
                    int fillAlpha = isCurrentMonth
                            ? (palette.isDark() ? 115 : 136)
                            : (palette.isDark() ? 72 : 90);
                    Drawable glass = MiuixWallpaperGlass.createUniformGlassDrawable(
                            cell.root, palette, 11f, true, fillAlpha
                    );
                    cell.root.setBackground(new InsetDrawable(glass, insetH, insetV, insetH, insetV));
                } else if (isCustomBg) {
                    GradientDrawable shape = new GradientDrawable();
                    shape.setShape(GradientDrawable.RECTANGLE);
                    shape.setCornerRadius(radius11);
                    shape.setColor(ColorUtils.setAlphaComponent(whiteSurface, isCurrentMonth ? 230 : 153));
                    cell.root.setBackground(new InsetDrawable(shape, insetH, insetV, insetH, insetV));
                } else {
                    cell.root.setBackground(null);
                }
            }
            cell.tvDay.setTextColor(defaultDayColor);
            cell.root.setSelected(false);
        }

        if (needUpdateBg) {
            cell.lastBgKey = bgKey;
            cell.root.setPadding(padL, padT, padR, padB);
        }

        if (Math.abs(dailySum) <= 0.001 && dailyHours <= 0 && isCurrentMonth) {
            if (isRepaymentDay && isBillingDay) {
                netText = "账/还";
                defaultNetColor = repayHighlightColor;
            } else if (isRepaymentDay) {
                netText = "还款";
                defaultNetColor = repayHighlightColor;
            } else if (isBillingDay) {
                netText = "账单";
                defaultNetColor = billHighlightColor;
            }
        }

        cell.tvNet.setText(netText);
        if (!netText.isEmpty()) {
            cell.tvNet.setTextColor((isToday && !isSelected) ? Color.WHITE : defaultNetColor);
            cell.tvNet.setAlpha(isCurrentMonth ? 1.0f : 0.32f);
        }
    }

    static final class CellRefs {
        final View root;
        final TextView tvDay;
        final TextView tvNet;
        LocalDate boundDate;
        boolean boundIsCurrentMonth;
        int lastBgKey = Integer.MIN_VALUE;

        CellRefs(View root) {
            this.root = root;
            this.tvDay = root.findViewById(R.id.tv_day);
            this.tvNet = root.findViewById(R.id.tv_net_amount);
        }
    }

    static final class MonthPageViewHolder extends RecyclerView.ViewHolder {
        final LinearLayout[] rows;
        final View[] spacers;
        final CellRefs[] cells;

        MonthPageViewHolder(@NonNull View itemView, LinearLayout[] rows, View[] spacers, CellRefs[] cells) {
            super(itemView);
            this.rows = rows;
            this.spacers = spacers;
            this.cells = cells;
        }
    }
}
