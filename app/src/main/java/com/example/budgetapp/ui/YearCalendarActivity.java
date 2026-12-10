package com.example.budgetapp.ui;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.example.budgetapp.R;
import com.example.budgetapp.database.AppDatabase;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class YearCalendarActivity extends AppCompatActivity {

    private static final int CENTER_POSITION = 5000;
    private static final int TOTAL_PAGES = 10000;

    private int anchorYear;
    private int currentYear;
    private ViewPager2 vpYearPager;
    private TextView tvTitle;
    private YearPagePagerAdapter pagerAdapter;

    // 跨年页共享的小日历日期回收池 & 月份卡片回收池
    private final RecyclerView.RecycledViewPool dayViewPool = new RecyclerView.RecycledViewPool();
    private final RecyclerView.RecycledViewPool monthViewPool = new RecyclerView.RecycledViewPool();

    // 后台单线程预取 ±2 年有数据的月份列表
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
    private final ConcurrentHashMap<Integer, List<Integer>> yearMonthsCache = new ConcurrentHashMap<>();
    private final Set<Integer> inFlightYears = Collections.newSetFromMap(new ConcurrentHashMap<>());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);

        setContentView(R.layout.activity_year_calendar);

        View mainLayout = findViewById(R.id.main_layout);
        ViewCompat.setOnApplyWindowInsetsListener(mainLayout, (v, windowInsets) -> {
            androidx.core.graphics.Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(0, insets.top, 0, insets.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        dayViewPool.setMaxRecycledViews(0, 120);
        monthViewPool.setMaxRecycledViews(0, 48);

        anchorYear = getIntent().getIntExtra("year", LocalDate.now().getYear());
        currentYear = anchorYear;

        tvTitle = findViewById(R.id.tv_year_title);
        tvTitle.setText(String.valueOf(currentYear));

        vpYearPager = findViewById(R.id.vp_year_pager);
        vpYearPager.setOffscreenPageLimit(1);
        if (vpYearPager.getChildAt(0) instanceof RecyclerView) {
            RecyclerView innerRv = (RecyclerView) vpYearPager.getChildAt(0);
            innerRv.setOverScrollMode(View.OVER_SCROLL_NEVER);
            innerRv.setItemAnimator(null);
        }

        pagerAdapter = new YearPagePagerAdapter();
        vpYearPager.setAdapter(pagerAdapter);
        vpYearPager.setCurrentItem(CENTER_POSITION, false);

        vpYearPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            private boolean pendingPrefetch = false;

            @Override
            public void onPageSelected(int position) {
                int newYear = anchorYear + (position - CENTER_POSITION);
                if (newYear != currentYear) {
                    currentYear = newYear;
                    tvTitle.setText(String.valueOf(currentYear));
                    if (vpYearPager.getScrollState() == ViewPager2.SCROLL_STATE_IDLE) {
                        prefetchAround(currentYear);
                    } else {
                        pendingPrefetch = true;
                    }
                }
            }

            @Override
            public void onPageScrollStateChanged(int state) {
                RecyclerView innerRv = (vpYearPager.getChildAt(0) instanceof RecyclerView)
                        ? (RecyclerView) vpYearPager.getChildAt(0) : null;
                if (state == ViewPager2.SCROLL_STATE_DRAGGING || state == ViewPager2.SCROLL_STATE_SETTLING) {
                    if (innerRv != null) {
                        for (int i = 0; i < innerRv.getChildCount(); i++) {
                            View page = innerRv.getChildAt(i);
                            if (page.getLayerType() != View.LAYER_TYPE_HARDWARE) {
                                page.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                            }
                        }
                    }
                } else if (state == ViewPager2.SCROLL_STATE_IDLE) {
                    if (innerRv != null) {
                        for (int i = 0; i < innerRv.getChildCount(); i++) {
                            View page = innerRv.getChildAt(i);
                            if (page.getLayerType() != View.LAYER_TYPE_NONE) {
                                page.setLayerType(View.LAYER_TYPE_NONE, null);
                            }
                        }
                    }
                    if (pendingPrefetch) {
                        pendingPrefetch = false;
                        prefetchAround(currentYear);
                    }
                }
            }
        });

        prefetchAround(currentYear);
    }

    private void prefetchAround(int centerYear) {
        final int[] offsets = {0, -1, 1, -2, 2};
        for (int off : offsets) {
            final int targetYear = centerYear + off;
            if (yearMonthsCache.containsKey(targetYear) || !inFlightYears.add(targetYear)) {
                continue;
            }
            dbExecutor.execute(() -> {
                try {
                    ZoneId zoneId = ZoneId.systemDefault();
                    long start = LocalDate.of(targetYear, 1, 1).atStartOfDay(zoneId).toInstant().toEpochMilli();
                    long end = LocalDate.of(targetYear, 12, 31).atTime(LocalTime.MAX).atZone(zoneId).toInstant().toEpochMilli();
                    long effectiveLedgerId = com.example.budgetapp.util.LedgerManager.getEffectiveLedgerId(getApplicationContext());
                    List<Integer> monthsWithData = AppDatabase.getDatabase(getApplicationContext())
                            .transactionDao()
                            .getMonthsWithDataByLedgerSync(start, end, effectiveLedgerId);
                    yearMonthsCache.put(targetYear, monthsWithData != null ? monthsWithData : Collections.emptyList());
                    int pos = CENTER_POSITION + (targetYear - anchorYear);
                    if (!isFinishing() && !isDestroyed()) {
                        runOnUiThread(() -> {
                            if (pagerAdapter != null && pos >= 0 && pos < TOTAL_PAGES) {
                                pagerAdapter.notifyItemChanged(pos);
                            }
                        });
                    }
                } catch (Exception ignored) {
                } finally {
                    inFlightYears.remove(targetYear);
                }
            });
        }
    }

    private class YearPagePagerAdapter extends RecyclerView.Adapter<YearPagePagerAdapter.YearPageViewHolder> {

        YearPagePagerAdapter() {
            setHasStableIds(true);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getItemCount() {
            return TOTAL_PAGES;
        }

        @NonNull
        @Override
        public YearPageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            float density = parent.getResources().getDisplayMetrics().density;
            int padH = Math.round(4f * density);

            RecyclerView rv = new RecyclerView(parent.getContext());
            rv.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
            ));
            rv.setPadding(padH, 0, padH, 0);
            rv.setClipToPadding(false);
            rv.setOverScrollMode(View.OVER_SCROLL_NEVER);
            rv.setHasFixedSize(true);
            rv.setNestedScrollingEnabled(false);
            rv.setItemAnimator(null);
            rv.setRecycledViewPool(monthViewPool);

            GridLayoutManager lm = new GridLayoutManager(parent.getContext(), 3) {
                @Override
                public boolean canScrollVertically() {
                    return false;
                }
            };
            rv.setLayoutManager(lm);

            YearCalendarAdapter monthAdapter = new YearCalendarAdapter(anchorYear, Collections.emptyList(), dayViewPool);
            monthAdapter.setOnMonthClickListener((y, m) -> {
                Intent resultIntent = new Intent();
                resultIntent.putExtra("year", y);
                resultIntent.putExtra("month", m);
                setResult(RESULT_OK, resultIntent);
                finish();
            });
            rv.setAdapter(monthAdapter);
            return new YearPageViewHolder(rv, monthAdapter);
        }

        @Override
        public void onBindViewHolder(@NonNull YearPageViewHolder holder, int position) {
            int year = anchorYear + (position - CENTER_POSITION);
            List<Integer> months = yearMonthsCache.get(year);
            if (months == null) {
                months = Collections.emptyList();
                prefetchAround(year);
            }
            holder.monthAdapter.updateYear(year, months);
        }

        class YearPageViewHolder extends RecyclerView.ViewHolder {
            final YearCalendarAdapter monthAdapter;

            YearPageViewHolder(@NonNull View itemView, @NonNull YearCalendarAdapter monthAdapter) {
                super(itemView);
                this.monthAdapter = monthAdapter;
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        dbExecutor.shutdownNow();
    }
}
