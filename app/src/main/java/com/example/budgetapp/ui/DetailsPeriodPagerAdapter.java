package com.example.budgetapp.ui;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.budgetapp.R;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.miuix.MiuixViewStyler;
import com.example.budgetapp.miuix.MiuixWallpaperGlass;
import com.example.budgetapp.util.ThemeConfig;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 明细模块无限跟手翻页适配器（ViewPager2 + 跨页共享 RecycledViewPool + 后台 ±2 周期预取缓存）。
 * - 顶部「年/月/周 + 日期 + 概览」留在外部 AppBarLayout 中，横滑时纹丝不动
 * - 每页复用独立 DetailsAdapter + 共用同一个 sharedBillPool（零重复 inflate 账单卡片）
 * - 后台单线程按 Room 联合索引区间预取前后 ±2 周期，连滑 20+ 周期不卡顿
 */
public class DetailsPeriodPagerAdapter extends RecyclerView.Adapter<DetailsPeriodPagerAdapter.PeriodPageViewHolder> {

    public static final int CENTER_POSITION = 5000;
    public static final int TOTAL_PAGES = 10000;

    public static final class FilterSpec {
        public Integer type;
        public Float minAmount;
        public Float maxAmount;
        public String keyword;
        public String assetName;
        public Long startTime;
        public Long endTime;
        public Integer reimburseFilter; // null=全部, 1=仅待报销, 2=已抵扣/已报销
        public String tagFilter; // null/empty=不限, 非空=仅匹配含该场景标签的账单

        public static List<Transaction> applyExtraFilters(@NonNull List<Transaction> raw, Integer reimburseFilter, String tagFilter) {
            boolean hasReimburse = reimburseFilter != null;
            boolean hasTag = !TextUtils.isEmpty(tagFilter);
            if ((!hasReimburse && !hasTag) || raw.isEmpty()) return raw;
            List<Transaction> filtered = new ArrayList<>();
            for (Transaction tx : raw) {
                if (hasReimburse) {
                    if (reimburseFilter == 1) {
                        if (!(tx.type == 0 && tx.reimburseStatus == Transaction.REIMBURSE_PENDING)) continue;
                    } else if (reimburseFilter == 2) {
                        if (!(tx.type == 0 && (tx.reimburseStatus == Transaction.REIMBURSE_DONE || tx.hasReimbursement()))) continue;
                    }
                }
                if (hasTag && !com.example.budgetapp.util.TagManager.matchesTagFilter(tx, tagFilter)) {
                    continue;
                }
                filtered.add(tx);
            }
            return filtered;
        }

        public static List<Transaction> applyReimburseFilter(@NonNull List<Transaction> raw, Integer reimburseFilter) {
            return applyExtraFilters(raw, reimburseFilter, null);
        }

        public boolean isGlobalFilter() {
            // 仅当用户手动指定了自定义时间区间时锁定为单页；其余筛选仍保持按年/月/周自由左右滑动
            return startTime != null || endTime != null;
        }
    }

    public interface OnPageDataReadyListener {
        void onPageDataReady(int position, @NonNull List<Transaction> list);
    }

    private final Context appContext;
    private final DetailsAdapter.OnTransactionClickListener itemClickListener;
    private final OnPageDataReadyListener pageDataReadyListener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService prefetchExecutor = Executors.newSingleThreadExecutor();
    private final RecyclerView.RecycledViewPool sharedBillPool = new RecyclerView.RecycledViewPool();

    private final ConcurrentHashMap<Integer, List<Transaction>> pageCache = new ConcurrentHashMap<>();
    private final Set<Integer> inFlightPositions = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private volatile int cacheGeneration = 0;

    private int mode = 1; // 0=年, 1=月, 2=周
    private LocalDate anchorDate = LocalDate.now();
    private FilterSpec filterSpec = new FilterSpec();
    private List<AssetAccount> assetList = new ArrayList<>();
    private int bottomClearancePx = 0;

    public DetailsPeriodPagerAdapter(
            @NonNull Context context,
            int initialMode,
            @NonNull LocalDate initialAnchorDate,
            @NonNull DetailsAdapter.OnTransactionClickListener itemClickListener,
            @NonNull OnPageDataReadyListener pageDataReadyListener
    ) {
        this.appContext = context.getApplicationContext();
        this.mode = initialMode;
        this.anchorDate = initialAnchorDate;
        this.itemClickListener = itemClickListener;
        this.pageDataReadyListener = pageDataReadyListener;
        sharedBillPool.setMaxRecycledViews(0, 40);
        setHasStableIds(true);
    }

    public void setBottomClearancePx(int px) {
        if (this.bottomClearancePx == px) return;
        this.bottomClearancePx = px;
        notifyDataSetChanged();
    }

    public void setAssets(List<AssetAccount> assets) {
        this.assetList = assets != null ? new ArrayList<>(assets) : new ArrayList<>();
        notifyDataSetChanged();
    }

    public boolean isGlobalFilterActive() {
        return filterSpec != null && filterSpec.isGlobalFilter();
    }

    @Override
    public int getItemCount() {
        return isGlobalFilterActive() ? 1 : TOTAL_PAGES;
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    public LocalDate getDateForPosition(int position) {
        if (isGlobalFilterActive()) return anchorDate;
        int offset = position - CENTER_POSITION;
        if (mode == 0) return anchorDate.plusYears(offset);
        if (mode == 2) return anchorDate.plusWeeks(offset);
        return anchorDate.plusMonths(offset);
    }

    public int getPositionForDate(@NonNull LocalDate targetDate) {
        if (isGlobalFilterActive()) return 0;
        long diff;
        if (mode == 0) {
            diff = targetDate.getYear() - anchorDate.getYear();
        } else if (mode == 2) {
            LocalDate anchorMon = anchorDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            LocalDate targetMon = targetDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            diff = ChronoUnit.WEEKS.between(anchorMon, targetMon);
        } else {
            diff = (targetDate.getYear() - anchorDate.getYear()) * 12L
                    + (targetDate.getMonthValue() - anchorDate.getMonthValue());
        }
        int pos = CENTER_POSITION + (int) diff;
        return Math.max(0, Math.min(TOTAL_PAGES - 1, pos));
    }

    public int getCenterPosition() {
        return isGlobalFilterActive() ? 0 : CENTER_POSITION;
    }

    /**
     * 切换年/月/周、日期选择器跳页或筛选条件变更时重置锚点并清空缓存。
     */
    public void resetConfig(int newMode, @NonNull LocalDate newAnchorDate, @NonNull FilterSpec newFilter) {
        this.mode = newMode;
        this.anchorDate = newAnchorDate;
        this.filterSpec = newFilter;
        invalidateCacheAndReload(getCenterPosition());
    }

    /**
     * 数据库发生增删改时调用：清空缓存并重新加载当前页与邻近页。
     */
    public void invalidateCacheAndReload(int currentPosition) {
        cacheGeneration++;
        pageCache.clear();
        inFlightPositions.clear();
        notifyDataSetChanged();
        prefetchAround(currentPosition);
    }

    public List<Transaction> getCachedPageData(int position) {
        return pageCache.get(position);
    }

    /**
     * 若当前页由 LiveData 推送最新数据，做内容对比：未变化则跳过，有变化则更新该页并重预取邻页。
     */
    public void onCurrentPageLiveUpdated(int position, @NonNull List<Transaction> newList) {
        List<Transaction> existing = pageCache.get(position);
        if (existing != null && sameTransactionList(existing, newList)) {
            return;
        }
        cacheGeneration++;
        pageCache.clear();
        inFlightPositions.clear();
        pageCache.put(position, newList);
        notifyItemChanged(position);
        pageDataReadyListener.onPageDataReady(position, newList);
        prefetchAround(position);
    }

    private static boolean sameTransactionList(List<Transaction> a, List<Transaction> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            Transaction t1 = a.get(i);
            Transaction t2 = b.get(i);
            if (t1.id != t2.id
                    || t1.date != t2.date
                    || Double.compare(t1.amount, t2.amount) != 0
                    || t1.reimburseStatus != t2.reimburseStatus
                    || Double.compare(t1.reimbursedAmount, t2.reimbursedAmount) != 0
                    || !TextUtils.equals(t1.tags, t2.tags)
                    || t1.type != t2.type
                    || t1.assetId != t2.assetId
                    || !TextUtils.equals(t1.category, t2.category)
                    || !TextUtils.equals(t1.subCategory, t2.subCategory)
                    || !TextUtils.equals(t1.note, t2.note)
                    || !TextUtils.equals(t1.remark, t2.remark)) {
                return false;
            }
        }
        return true;
    }

    public long[] getTimeRangeForPosition(int position) {
        FilterSpec f = this.filterSpec;
        if (f != null) {
            if (f.startTime != null && f.endTime != null) {
                return new long[]{f.startTime, f.endTime + 86400000L - 1L};
            }
            if (f.startTime != null) {
                return new long[]{f.startTime, System.currentTimeMillis()};
            }
            if (f.endTime != null) {
                return new long[]{946656000000L, f.endTime + 86400000L - 1L};
            }
            if (f.isGlobalFilter()) {
                return new long[]{946656000000L, 4102444800000L};
            }
        }
        LocalDate d = getDateForPosition(position);
        ZoneId zone = ZoneId.systemDefault();
        if (mode == 0) {
            return new long[]{
                    d.with(TemporalAdjusters.firstDayOfYear()).atStartOfDay(zone).toInstant().toEpochMilli(),
                    d.with(TemporalAdjusters.lastDayOfYear()).atTime(23, 59, 59, 999_000_000).atZone(zone).toInstant().toEpochMilli()
            };
        }
        if (mode == 2) {
            return new long[]{
                    d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(zone).toInstant().toEpochMilli(),
                    d.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).atTime(23, 59, 59, 999_000_000).atZone(zone).toInstant().toEpochMilli()
            };
        }
        return new long[]{
                d.with(TemporalAdjusters.firstDayOfMonth()).atStartOfDay(zone).toInstant().toEpochMilli(),
                d.with(TemporalAdjusters.lastDayOfMonth()).atTime(23, 59, 59, 999_000_000).atZone(zone).toInstant().toEpochMilli()
        };
    }

    public void prefetchAround(int centerPos) {
        final int gen = cacheGeneration;
        final FilterSpec f = this.filterSpec;
        final int[] offsets = isGlobalFilterActive() ? new int[]{0} : new int[]{0, -1, 1, -2, 2};
        for (int off : offsets) {
            final int pos = centerPos + off;
            if (pos < 0 || pos >= getItemCount()) continue;
            if (pageCache.containsKey(pos) || !inFlightPositions.add(pos)) continue;

            final long[] range = getTimeRangeForPosition(pos);
            prefetchExecutor.execute(() -> {
                try {
                    if (gen != cacheGeneration) return;
                    long effectiveLedgerId = com.example.budgetapp.util.LedgerManager.getEffectiveLedgerId(appContext);
                    List<Transaction> result = AppDatabase.getDatabase(appContext)
                            .transactionDao()
                            .getFilteredTransactionsByLedgerSync(
                                    range[0], range[1],
                                    f != null ? f.type : null,
                                    f != null ? f.minAmount : null,
                                    f != null ? f.maxAmount : null,
                                    f != null ? f.keyword : null,
                                    f != null ? f.assetName : null,
                                    effectiveLedgerId
                            );
                    List<Transaction> raw = result != null ? result : Collections.emptyList();
                    final List<Transaction> safe = FilterSpec.applyExtraFilters(
                            raw,
                            f != null ? f.reimburseFilter : null,
                            f != null ? f.tagFilter : null
                    );
                    if (gen != cacheGeneration) return;
                    pageCache.put(pos, safe);
                    mainHandler.post(() -> {
                        if (gen == cacheGeneration) {
                            notifyItemChanged(pos);
                            pageDataReadyListener.onPageDataReady(pos, safe);
                        }
                    });
                } catch (Exception ignored) {
                } finally {
                    inFlightPositions.remove(pos);
                }
            });
        }
    }

    public void shutdown() {
        prefetchExecutor.shutdownNow();
    }

    @NonNull
    @Override
    public PeriodPageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context context = parent.getContext();

        FrameLayout container = new FrameLayout(context);
        container.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        RecyclerView rv = new RecyclerView(context);
        rv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        rv.setLayoutManager(new LinearLayoutManager(context));
        rv.setRecycledViewPool(sharedBillPool);
        rv.setItemAnimator(null);
        rv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        rv.setClipToPadding(false);
        MiuixWallpaperGlass.refreshOnScroll(rv);
        rv.setPadding(0, 0, 0, bottomClearancePx);

        DetailsAdapter detailsAdapter = new DetailsAdapter();
        detailsAdapter.setOnTransactionClickListener(itemClickListener);
        detailsAdapter.setOnTransactionCardClickListener((tx, cardView) -> {
            boolean isTransfer = (tx.type == 2) || "资产互转".equals(tx.category);
            if (!isTransfer && ThemeConfig.isMiuixMode(cardView.getContext())) {
                com.example.budgetapp.util.HapticUtils.tap(cardView, com.example.budgetapp.util.HapticUtils.Scope.BUTTON_ACTION);
                com.example.budgetapp.miuix.MiuixRecordEditorActivity.startForEditFromView(
                        cardView.getContext(), tx.id, cardView, 16f);
            } else if (itemClickListener != null) {
                itemClickListener.onTransactionClick(tx);
            }
        });
        detailsAdapter.setAssets(assetList);
        rv.setAdapter(detailsAdapter);

        float density = context.getResources().getDisplayMetrics().density;
        int dp16 = Math.round(16f * density);
        int dp12 = Math.round(12f * density);
        int dp56 = Math.round(56f * density);

        FrameLayout emptyCard = new FrameLayout(context);
        FrameLayout.LayoutParams emptyLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp56,
                Gravity.TOP
        );
        emptyLp.setMargins(dp16, dp12, dp16, 0);
        emptyCard.setLayoutParams(emptyLp);
        emptyCard.setVisibility(View.GONE);

        if (ThemeConfig.isMiuixCustomBgActive(context)) {
            MiuixViewStyler.Palette palette = MiuixViewStyler.resolvePalette(context);
            emptyCard.setBackground(MiuixWallpaperGlass.createUniformGlassDrawable(
                    emptyCard, palette, 16f, true, null
            ));
        } else if (ThemeConfig.isMiuixMode(context)) {
            // 默认主题下与记账模块「当日暂无账单」统一：无背景卡片，仅居中提示文案
            emptyCard.setBackground(null);
        } else {
            boolean isCustomBg = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                    .getInt("theme_mode", -1) == 3;
            if (isCustomBg) {
                int surfaceColor = androidx.core.content.ContextCompat.getColor(context, R.color.white);
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
                bg.setCornerRadius(16f * density);
                bg.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(surfaceColor, 230));
                emptyCard.setBackground(bg);
            } else {
                emptyCard.setBackground(null);
            }
        }

        TextView tvEmpty = new TextView(context);
        FrameLayout.LayoutParams tvEmptyLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
        );
        tvEmpty.setLayoutParams(tvEmptyLp);
        tvEmpty.setText("该周期暂无账单");
        tvEmpty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tvEmpty.setTextColor(MiuixViewStyler.resolveColor(context, R.color.text_secondary));
        emptyCard.addView(tvEmpty);

        container.addView(rv);
        container.addView(emptyCard);
        return new PeriodPageViewHolder(container, rv, detailsAdapter, emptyCard);
    }

    @Override
    public void onBindViewHolder(@NonNull PeriodPageViewHolder holder, int position) {
        if (holder.recyclerView.getPaddingBottom() != bottomClearancePx) {
            holder.recyclerView.setPadding(0, 0, 0, bottomClearancePx);
        }
        holder.detailsAdapter.setAssets(assetList);

        List<Transaction> cached = pageCache.get(position);
        if (cached == null) {
            holder.detailsAdapter.setTransactions(Collections.emptyList());
            holder.tvEmpty.setVisibility(View.GONE);
            prefetchAround(position);
        } else {
            holder.detailsAdapter.setTransactions(cached);
            holder.tvEmpty.setVisibility(cached.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    static final class PeriodPageViewHolder extends RecyclerView.ViewHolder {
        final RecyclerView recyclerView;
        final DetailsAdapter detailsAdapter;
        final View tvEmpty;

        PeriodPageViewHolder(
                @NonNull View itemView,
                @NonNull RecyclerView recyclerView,
                @NonNull DetailsAdapter detailsAdapter,
                @NonNull View tvEmpty
        ) {
            super(itemView);
            this.recyclerView = recyclerView;
            this.detailsAdapter = detailsAdapter;
            this.tvEmpty = tvEmpty;
        }
    }
}
