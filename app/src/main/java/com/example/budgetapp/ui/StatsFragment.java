package com.example.budgetapp.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.text.InputFilter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.budgetapp.R;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.viewmodel.FinanceViewModel;
import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.charts.PieChart;
import com.github.mikephil.charting.components.Legend;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.data.PieData;
import com.github.mikephil.charting.data.PieDataSet;
import com.github.mikephil.charting.data.PieEntry;
import com.github.mikephil.charting.formatter.ValueFormatter;
import com.github.mikephil.charting.highlight.Highlight;
import com.github.mikephil.charting.listener.OnChartValueSelectedListener;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.text.SimpleDateFormat;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class StatsFragment extends Fragment {

    private FinanceViewModel viewModel;
    private TextView tvTopTitle;
    private com.google.android.material.appbar.AppBarLayout appBarStats;
    private androidx.viewpager2.widget.ViewPager2 vpStatsPages;
    private StatsPeriodPagerAdapter statsPagerAdapter;
    private boolean isTopBarCollapsed = false;
    private LineChart lineChart;
    private PieChart expensePieChart;
    private PieChart incomePieChart;
    private TextView tvIncomeTitle;
    private LinearLayout layoutTrend;
    private LinearLayout layoutExpense;
    private LinearLayout layoutSummary;
    private RadioGroup rgTimeScope;
    private TextView tvDateRange;
    private TextView tvSummaryTitle;
    private TextView tvSummaryContent;
    private View dividerOvertime;
    private TextView tvOvertimeContent;
    private ViewGroup scrollView;
    private GestureDetector gestureDetector;
    private float touchStartX, touchStartY;
    private boolean isDirectionLocked = false;
    private boolean isHorizontalSwipe = false;
    private int touchSlop;
    private int currentMode = 2; // 0=Year, 1=Month, 2=Week
    private LocalDate selectedDate = LocalDate.now();
    private List<Transaction> allTransactions = new ArrayList<>();
    private boolean isAmortizeViewEnabled = false;
    private List<AssetAccount> assetList = new ArrayList<>();
    private CustomMarkerView markerView;
    private LinearLayout cardSummary;

    // 新增状态变量，用于记录当前打开的弹窗
    private AlertDialog currentCategoryDetailDialog;
    private TransactionListAdapter currentCategoryDetailAdapter;
    private String currentDetailCategory;
    private int currentDetailType;
    private ChipGroup currentDetailChipGroup;
    private View currentDetailHsvSubCategories;
    private List<Transaction> currentDetailBaseList;

    // --- 新增：用于显示分类/二级分类的汇总金额 ---
    private TextView currentDetailSummaryTextView;
    private View dividerIncome;
    private TextView tvIncomeSummaryTitle;
    private TextView tvIncomeSummaryContent;
    private com.example.budgetapp.miuix.stats.MiuixStatsPage miuixStatsPage;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
            viewModel = new ViewModelProvider(requireActivity()).get(FinanceViewModel.class);
            miuixStatsPage = new com.example.budgetapp.miuix.stats.MiuixStatsPage(requireActivity(), viewModel);
            return miuixStatsPage.getView();
        }
        View view = inflater.inflate(R.layout.fragment_stats, container, false);
        initViews(view);
        viewModel = new ViewModelProvider(requireActivity()).get(FinanceViewModel.class);
        viewModel.getAllAssets().observe(getViewLifecycleOwner(), assets -> {
            this.assetList = assets;
        });
        viewModel.getEffectiveLedgerId().observe(getViewLifecycleOwner(), ledgerId -> {
            if (statsPagerAdapter != null && vpStatsPages != null) {
                statsPagerAdapter.resetConfig(currentMode, selectedDate);
                vpStatsPages.setCurrentItem(StatsPeriodPagerAdapter.CENTER_POSITION, false);
                observedRangePos = -1;
                observeCurrentRangeTransactions();
            }
        });
        setupListeners(view);
        setupStatsPager();
        updateDateRangeDisplay();
        return view;
    }

    private androidx.lifecycle.LiveData<List<Transaction>> currentRangeLive;
    private long observedRangeStart = -1L;
    private long observedRangeEnd = -1L;
    private int observedRangePos = -1;

    private boolean observeCurrentRangeTransactions() {
        if (viewModel == null || !isAdded() || statsPagerAdapter == null || vpStatsPages == null) return false;
        int pos = vpStatsPages.getCurrentItem();
        long[] range = statsPagerAdapter.getTimeRangeForPosition(pos);
        long startMillis = range[0];
        long endMillis = range[1];
        if (currentRangeLive != null && startMillis == observedRangeStart && endMillis == observedRangeEnd && pos == observedRangePos) {
            return false;
        }
        if (currentRangeLive != null) {
            currentRangeLive.removeObservers(getViewLifecycleOwner());
        }
        observedRangeStart = startMillis;
        observedRangeEnd = endMillis;
        observedRangePos = pos;
        currentRangeLive = viewModel.getSettledTransactionsByRangeLive(startMillis, endMillis);
        final int targetPos = pos;
        final LocalDate targetDate = statsPagerAdapter.getDateForPosition(pos);
        final int targetMode = currentMode;
        final boolean useAmortize = isAmortizeViewEnabled && targetMode != 2;
        if (useAmortize) {
            currentRangeLive.observe(getViewLifecycleOwner(), list -> {
                List<Transaction> safe = list != null ? list : new ArrayList<>();
                Context appCtx = getContext() != null ? getContext().getApplicationContext() : null;
                if (appCtx == null) return;
                com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
                    long effectiveLedgerId = com.example.budgetapp.util.LedgerManager.getEffectiveLedgerId(appCtx);
                    List<Transaction> amortizedAll = com.example.budgetapp.database.AppDatabase.getDatabase(appCtx)
                            .transactionDao()
                            .getAmortizedExpenseTransactionsByLedgerSync(effectiveLedgerId);
                    List<Transaction> expanded = com.example.budgetapp.util.AmortizationHelper.applyAmortizationView(
                            safe,
                            amortizedAll != null ? amortizedAll : Collections.emptyList(),
                            targetMode,
                            targetDate
                    );
                    if (getActivity() != null) {
                        getActivity().runOnUiThread(() -> {
                            if (!isAdded()) return;
                            this.allTransactions = expanded;
                            if (statsPagerAdapter != null && vpStatsPages != null && vpStatsPages.getCurrentItem() == targetPos) {
                                statsPagerAdapter.onCurrentPageLiveUpdated(targetPos, expanded);
                            }
                            if (currentCategoryDetailDialog != null && currentCategoryDetailDialog.isShowing()) {
                                updateCategoryDetailDialogData();
                            }
                        });
                    }
                });
            });
            return true;
        }
        currentRangeLive.observe(getViewLifecycleOwner(), list -> {
            List<Transaction> safe = list != null ? list : new ArrayList<>();
            this.allTransactions = safe;
            if (statsPagerAdapter != null && vpStatsPages != null && vpStatsPages.getCurrentItem() == targetPos) {
                statsPagerAdapter.onCurrentPageLiveUpdated(targetPos, safe);
            }
            if (currentCategoryDetailDialog != null && currentCategoryDetailDialog.isShowing()) {
                updateCategoryDetailDialogData();
            }
        });
        return true;
    }

    private void initViews(View view) {
        tvTopTitle = view.findViewById(R.id.tv_top_title);
        appBarStats = view.findViewById(R.id.appbar_stats);
        vpStatsPages = view.findViewById(R.id.vp_stats_pages);
        rgTimeScope = view.findViewById(R.id.rg_time_scope);
        tvDateRange = view.findViewById(R.id.tv_current_date_range);
        scrollView = view.findViewById(R.id.scroll_view_stats);
        setupMonthlyReportBanner(view);
        touchSlop = ViewConfiguration.get(requireContext()).getScaledTouchSlop();
    }

    private void setupMonthlyReportBanner(View root) {
        LinearLayout banner = root.findViewById(R.id.ll_monthly_report_banner);
        TextView tvText = root.findViewById(R.id.tv_monthly_report_banner);
        TextView btnClose = root.findViewById(R.id.btn_dismiss_report_banner);
        if (banner == null || tvText == null || btnClose == null || getContext() == null) return;
        boolean hideReport = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                .getBoolean("hide_financial_report", false);
        if (hideReport) {
            banner.setVisibility(View.GONE);
            return;
        }
        int[] target = com.example.budgetapp.util.FinancialReportGenerator.getMonthlyPromptTarget(requireContext());
        if (target == null) {
            banner.setVisibility(View.GONE);
            return;
        }
        int targetYear = target[0];
        int targetMonth = target[1];
        tvText.setText(targetMonth + " 月财务体检报告已生成，点击查看 ›");
        Context ctx = requireContext();
        int accent = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.app_blue);
        tvText.setTextColor(accent);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(14f * getResources().getDisplayMetrics().density);
        bg.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(accent, 28));
        banner.setBackground(bg);
        banner.setVisibility(View.VISIBLE);
        banner.setOnClickListener(v -> {
            com.example.budgetapp.util.HapticUtils.tap(v);
            com.example.budgetapp.util.FinancialReportGenerator.markMonthlyPromptDismissed(ctx);
            banner.setVisibility(View.GONE);
            com.example.budgetapp.miuix.MiuixFinancialReportActivity.start(ctx, false, targetYear, targetMonth);
        });
        btnClose.setOnClickListener(v -> {
            com.example.budgetapp.util.HapticUtils.tap(v);
            com.example.budgetapp.util.FinancialReportGenerator.markMonthlyPromptDismissed(ctx);
            banner.setVisibility(View.GONE);
        });
    }

    private void setupStatsPager() {
        if (vpStatsPages == null || getContext() == null) return;
        statsPagerAdapter = new StatsPeriodPagerAdapter(requireContext(), currentMode, selectedDate);
        int defaultBottomClearance = Math.round(104f * getResources().getDisplayMetrics().density);
        statsPagerAdapter.setBottomClearancePx(defaultBottomClearance);
        vpStatsPages.setTag(R.id.tag_details_header_view, statsPagerAdapter);
        vpStatsPages.setOffscreenPageLimit(1);
        if (vpStatsPages.getChildAt(0) instanceof RecyclerView) {
            RecyclerView innerRv = (RecyclerView) vpStatsPages.getChildAt(0);
            innerRv.setOverScrollMode(View.OVER_SCROLL_NEVER);
            innerRv.setItemAnimator(null);
            com.example.budgetapp.miuix.MiuixWallpaperGlass.refreshOnScroll(innerRv);
        }
        vpStatsPages.setAdapter(statsPagerAdapter);
        vpStatsPages.setCurrentItem(StatsPeriodPagerAdapter.CENTER_POSITION, false);

        vpStatsPages.registerOnPageChangeCallback(new androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            private boolean pendingLiveSync = false;

            @Override
            public void onPageSelected(int position) {
                if (statsPagerAdapter == null) return;
                selectedDate = statsPagerAdapter.getDateForPosition(position);
                updateDateRangeDisplayTextOnly();

                List<Transaction> cached = statsPagerAdapter.getCachedPageData(position);
                if (cached != null) {
                    allTransactions = cached;
                }

                // 选项 B：保持顶部控制栏当前收起/展开状态，仅重置新页内部滚动位置
                if (vpStatsPages.getChildAt(0) instanceof RecyclerView) {
                    RecyclerView innerPagerRv = (RecyclerView) vpStatsPages.getChildAt(0);
                    RecyclerView.ViewHolder vh = innerPagerRv.findViewHolderForAdapterPosition(position);
                    if (vh instanceof StatsPageViewHolder) {
                        ((StatsPageViewHolder) vh).nsvPage.scrollTo(0, 0);
                    }
                }

                if (vpStatsPages.getScrollState() == androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_IDLE) {
                    observeCurrentRangeTransactions();
                    statsPagerAdapter.prefetchAround(position);
                } else {
                    pendingLiveSync = true;
                }
            }

            @Override
            public void onPageScrollStateChanged(int state) {
                if (vpStatsPages == null) return;
                RecyclerView innerRv = (vpStatsPages.getChildAt(0) instanceof RecyclerView)
                        ? (RecyclerView) vpStatsPages.getChildAt(0) : null;
                if (state == androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_DRAGGING
                        || state == androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_SETTLING) {
                    if (innerRv != null) {
                        for (int i = 0; i < innerRv.getChildCount(); i++) {
                            View page = innerRv.getChildAt(i);
                            if (page.getLayerType() != View.LAYER_TYPE_HARDWARE) {
                                page.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                            }
                        }
                    }
                } else if (state == androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_IDLE) {
                    if (innerRv != null) {
                        for (int i = 0; i < innerRv.getChildCount(); i++) {
                            View page = innerRv.getChildAt(i);
                            if (page.getLayerType() != View.LAYER_TYPE_NONE) {
                                page.setLayerType(View.LAYER_TYPE_NONE, null);
                            }
                        }
                    }
                    if (pendingLiveSync) {
                        pendingLiveSync = false;
                        observeCurrentRangeTransactions();
                        if (statsPagerAdapter != null) {
                            statsPagerAdapter.prefetchAround(vpStatsPages.getCurrentItem());
                        }
                    }
                    vpStatsPages.post(() -> {
                        if (vpStatsPages != null) {
                            com.example.budgetapp.miuix.MiuixWallpaperGlass.invalidateGlassChildren(vpStatsPages);
                        }
                    });
                }
            }
        });

        // 监听 AppBar 收起/展开：收起后顶栏标题从「统计」平滑切换为当前时间周期（参考明细模块）
        if (appBarStats != null) {
            final int collapseThresholdPx = Math.round(72f * getResources().getDisplayMetrics().density);
            appBarStats.addOnOffsetChangedListener((appBar, verticalOffset) -> {
                if (com.example.budgetapp.util.ThemeConfig.isMiuixCustomBgActive(appBar.getContext())) {
                    com.example.budgetapp.miuix.MiuixWallpaperGlass.invalidateGlassChildren(appBar);
                    if (vpStatsPages != null) {
                        com.example.budgetapp.miuix.MiuixWallpaperGlass.invalidateGlassChildren(vpStatsPages);
                    }
                }
                boolean collapsed = Math.abs(verticalOffset) > collapseThresholdPx;
                if (collapsed != isTopBarCollapsed) {
                    isTopBarCollapsed = collapsed;
                    updateTopTitleText(true);
                }
            });
        }

        statsPagerAdapter.prefetchAround(StatsPeriodPagerAdapter.CENTER_POSITION);
    }

    private Runnable pendingModeSwitchRunnable;

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && miuixStatsPage != null) {
            miuixStatsPage.refresh();
        }
    }

    @Override
    public void onDestroyView() {
        miuixStatsPage = null;
        if (pendingModeSwitchRunnable != null && vpStatsPages != null) {
            vpStatsPages.removeCallbacks(pendingModeSwitchRunnable);
            pendingModeSwitchRunnable = null;
        }
        if (statsPagerAdapter != null) {
            statsPagerAdapter.shutdown();
        }
        super.onDestroyView();
    }

    // 【修改】showCategoryDetailDialog 方法
    private void showCategoryDetailDialog(String category, int type) {
        showCategoryDetailDialog(category, type, null);
    }

    private void showCategoryDetailDialog(String category, int type, @Nullable ArrayList<String> mergedCategories) {
        if (allTransactions == null) return;
        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
            com.example.budgetapp.miuix.MiuixCategoryListActivity.start(
                    requireContext(), category, type, currentMode, selectedDate, mergedCategories);
            return;
        }

        // 记录状态以便后续即时刷新
        currentDetailCategory = category;
        currentDetailType = type;

        String dateRangeStr = "";
        ZoneId zone = ZoneId.systemDefault();
        if (currentMode == 0) {
            dateRangeStr = selectedDate.format(DateTimeFormatter.ofPattern("yyyy年"));
        } else if (currentMode == 1) {
            dateRangeStr = selectedDate.format(DateTimeFormatter.ofPattern("yyyy年MM月"));
        } else {
            LocalDate startOfWeek = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            LocalDate endOfWeek = selectedDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("M.d");
            dateRangeStr = startOfWeek.format(fmt) + " - " + endOfWeek.format(fmt);
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext());
        View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_transaction_list, null);
        com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(requireContext(), dialogView);
        builder.setView(dialogView);
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        com.example.budgetapp.miuix.MiuixViewStyler.applyHyperOsGlassWindow(requireContext(), dialog.getWindow());

        currentCategoryDetailDialog = dialog;

        // --- 新增：绑定汇总 TextView ---
        currentDetailSummaryTextView = dialogView.findViewById(R.id.tv_dialog_summary);

        TextView tvTitle = dialogView.findViewById(R.id.tv_dialog_title);
        String typeStr = (type == 1) ? "收入" : "消费";
        tvTitle.setText(dateRangeStr + " " + category + " - " + typeStr + "清单");

        RecyclerView rv = dialogView.findViewById(R.id.rv_detail_list);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));

        TransactionListAdapter adapter = new TransactionListAdapter(t -> {
            LocalDate date = Instant.ofEpochMilli(t.date).atZone(ZoneId.systemDefault()).toLocalDate();
            showAddOrEditDialog(t, date);
            // 核心修复点：这里移除 dialog.dismiss()，修改完毕后不再关闭当前弹窗
        });

        adapter.setAssets(assetList);
        currentCategoryDetailAdapter = adapter;
        rv.setAdapter(adapter);

        currentDetailHsvSubCategories = dialogView.findViewById(R.id.hsv_sub_categories);
        currentDetailChipGroup = dialogView.findViewById(R.id.cg_dialog_sub_categories);

        // 初始化加载数据
        updateCategoryDetailDialogData();

        // 隐藏不必要的按钮
        View btnOvertime = dialogView.findViewById(R.id.btn_add_overtime);
        View btnAdd = dialogView.findViewById(R.id.btn_add_transaction);
        if (btnOvertime != null) btnOvertime.setVisibility(View.GONE);
        if (btnAdd != null) btnAdd.setVisibility(View.GONE);

        Button btnClose = dialogView.findViewById(R.id.btn_close_dialog);
        if (btnClose != null) btnClose.setOnClickListener(v -> dialog.dismiss());

        dialog.setOnDismissListener(d -> {
            currentCategoryDetailDialog = null;
            currentCategoryDetailAdapter = null;
            currentDetailChipGroup = null;
            currentDetailHsvSubCategories = null;
            currentDetailBaseList = null;

            // --- 新增：清空引用 ---
            currentDetailSummaryTextView = null;
        });

        dialog.show();
    }

    // 新增：提取的实时刷新数据和二级分类胶囊方法
    private void updateCategoryDetailDialogData() {
        if (currentCategoryDetailAdapter == null || allTransactions == null) return;
        long startMillis;
        long endMillis;
        ZoneId zone = ZoneId.systemDefault();

        if (currentMode == 0) {
            LocalDate start = LocalDate.of(selectedDate.getYear(), 1, 1);
            startMillis = start.atStartOfDay(zone).toInstant().toEpochMilli();
            endMillis = start.plusYears(1).atStartOfDay(zone).toInstant().toEpochMilli();
        } else if (currentMode == 1) {
            LocalDate start = LocalDate.of(selectedDate.getYear(), selectedDate.getMonthValue(), 1);
            startMillis = start.atStartOfDay(zone).toInstant().toEpochMilli();
            endMillis = start.plusMonths(1).atStartOfDay(zone).toInstant().toEpochMilli();
        } else {
            LocalDate startOfWeek = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            LocalDate endOfWeek = selectedDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
            startMillis = startOfWeek.atStartOfDay(zone).toInstant().toEpochMilli();
            endMillis = endOfWeek.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        }

        Map<String, Double> categorySums = new HashMap<>();
        double totalScopeAmount = 0;
        for (Transaction t : allTransactions) {
            if (t.date >= startMillis && t.date < endMillis && t.type == currentDetailType) {
                if (currentDetailType == 1 && "加班".equals(t.category)) continue;
                categorySums.put(t.category, categorySums.getOrDefault(t.category, 0.0) + t.getEffectiveAmount());
                totalScopeAmount += t.getEffectiveAmount();
            }
        }
        double threshold = totalScopeAmount * 0.05;

        List<Transaction> baseList = new ArrayList<>();
        for (Transaction t : allTransactions) {
            if (t.date >= startMillis && t.date < endMillis && t.type == currentDetailType) {
                if (currentDetailType == 1 && "加班".equals(t.category)) continue;

                boolean isMatch = false;
                if ("其他".equals(currentDetailCategory)) {
                    Double catSum = categorySums.get(t.category);
                    if (catSum != null && catSum < threshold) {
                        isMatch = true;
                    } else if ("其他".equals(t.category)) {
                        isMatch = true;
                    }
                } else {
                    if (t.category.equals(currentDetailCategory)) {
                        isMatch = true;
                    }
                }

                if (isMatch) {
                    baseList.add(t);
                }
            }
        }

        currentDetailBaseList = baseList;

        // 保存刷新前选中的二级分类，防止刷新时跳回"全部"
        String selectedSubCat = null;
        if (currentDetailChipGroup != null) {
            int checkedId = currentDetailChipGroup.getCheckedChipId();
            if (checkedId != View.NO_ID) {
                Chip checkedChip = currentDetailChipGroup.findViewById(checkedId);
                if (checkedChip != null) {
                    selectedSubCat = checkedChip.getText().toString();
                }
            }
        }

        if (CategoryManager.isSubCategoryEnabled(requireContext()) && currentDetailChipGroup != null) {
            Set<String> subCats = new HashSet<>();
            for (Transaction t : baseList) {
                if (t.subCategory != null && !t.subCategory.isEmpty()) {
                    subCats.add(t.subCategory);
                }
            }

            if (!subCats.isEmpty()) {
                currentDetailHsvSubCategories.setVisibility(View.VISIBLE);
                currentDetailChipGroup.removeAllViews();

                int bgDefault = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.cat_unselected_bg);
                int bgChecked = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.app_blue);
                int textDefault = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.text_primary);
                int textChecked = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.cat_selected_text);
                int[][] states = new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}};
                ColorStateList bgStateList = new ColorStateList(states, new int[]{bgChecked, bgDefault});
                ColorStateList textStateList = new ColorStateList(states, new int[]{textChecked, textDefault});

                for (String subCat : subCats) {
                    Chip chip = new Chip(requireContext());
                    chip.setText(subCat);
                    chip.setCheckable(true);
                    chip.setClickable(true);
                    chip.setChipBackgroundColor(bgStateList);
                    chip.setTextColor(textStateList);
                    chip.setChipStrokeWidth(0);
                    chip.setCheckedIconVisible(false);

                    if (subCat.equals(selectedSubCat)) {
                        chip.setChecked(true);
                    }

                    chip.setOnClickListener(v -> applySubCategoryFilter());
                    currentDetailChipGroup.addView(chip);
                }
            } else {
                currentDetailHsvSubCategories.setVisibility(View.GONE);
            }
        }

        applySubCategoryFilter();
    }

    private void applySubCategoryFilter() {
        if (currentCategoryDetailAdapter == null || currentDetailBaseList == null) return;
        List<Transaction> filteredList = new ArrayList<>();

        if (currentDetailChipGroup != null && CategoryManager.isSubCategoryEnabled(requireContext())) {
            int checkedId = currentDetailChipGroup.getCheckedChipId();
            if (checkedId == View.NO_ID) {
                filteredList.addAll(currentDetailBaseList);
            } else {
                Chip checkedChip = currentDetailChipGroup.findViewById(checkedId);
                if (checkedChip != null) {
                    String subCat = checkedChip.getText().toString();
                    for (Transaction t : currentDetailBaseList) {
                        if (subCat.equals(t.subCategory)) {
                            filteredList.add(t);
                        }
                    }
                } else {
                    filteredList.addAll(currentDetailBaseList);
                }
            }
        } else {
            filteredList.addAll(currentDetailBaseList);
        }

        currentCategoryDetailAdapter.setTransactions(filteredList);

        // ================= 新增：动态计算并更新汇总金额（支持多币种） =================
        if (currentDetailSummaryTextView != null) {
            if (filteredList.isEmpty()) {
                currentDetailSummaryTextView.setVisibility(View.GONE);
            } else {
                currentDetailSummaryTextView.setVisibility(View.VISIBLE);
                
                // 检查是否启用多币种
                SharedPreferences prefs = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
                boolean isCurrencyEnabled = prefs.getBoolean("enable_currency", false);
                
                SpannableStringBuilder ssb = new SpannableStringBuilder();
                int colorMain = (currentDetailType == 0) 
                    ? com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.expense_green)
                    : com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.income_red);
                int colorSecondary = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.text_secondary);
                
                if (!isCurrencyEnabled) {
                    // ===== 单一币种模式 =====
                    double totalAmount = 0;
                    for (Transaction t : filteredList) {
                        totalAmount += t.getEffectiveAmount();
                    }
                    
                    int count = filteredList.size();
                    double average = totalAmount / count;
                    
                    String typeStr = (currentDetailType == 0) ? "支出" : "收入";
                    String mainStr = String.format(Locale.CHINA, "%s %.2f", typeStr, totalAmount);
                    int start = ssb.length();
                    ssb.append(mainStr);
                    ssb.setSpan(new ForegroundColorSpan(colorMain), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    ssb.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    
                    String countStr = String.format(Locale.CHINA, "  共 %d 条", count);
                    start = ssb.length();
                    ssb.append(countStr);
                    ssb.setSpan(new ForegroundColorSpan(colorSecondary), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    
                    String avgStr = String.format(Locale.CHINA, "  平均 %.2f", average);
                    start = ssb.length();
                    ssb.append(avgStr);
                    ssb.setSpan(new ForegroundColorSpan(colorSecondary), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    
                } else {
                    // ===== 多币种模式 =====
                    // 按货币符号分组统计
                    Map<String, Double> currencyTotals = new java.util.TreeMap<>();
                    for (Transaction t : filteredList) {
                        // 获取交易关联的资产账户货币
                        String symbol = "¥"; // 默认人民币
                        if (t.assetId != 0 && assetList != null) {
                            for (AssetAccount asset : assetList) {
                                if (asset.id == t.assetId) {
                                    if (asset.currencySymbol != null && !asset.currencySymbol.isEmpty()) {
                                        symbol = asset.currencySymbol;
                                    }
                                    break;
                                }
                            }
                        }
                        currencyTotals.put(symbol, currencyTotals.getOrDefault(symbol, 0.0) + t.getEffectiveAmount());
                    }
                    
                    int count = filteredList.size();
                    String typeStr = (currentDetailType == 0) ? "支出" : "收入";
                    
                    // 显示各币种总额
                    boolean first = true;
                    for (Map.Entry<String, Double> entry : currencyTotals.entrySet()) {
                        if (!first) {
                            ssb.append("  ");
                        }
                        String amountStr = String.format(Locale.CHINA, "%s %s%.2f", 
                            first ? typeStr : "", entry.getKey(), entry.getValue());
                        int start = ssb.length();
                        ssb.append(amountStr);
                        ssb.setSpan(new ForegroundColorSpan(colorMain), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        if (first) {
                            ssb.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        }
                        first = false;
                    }
                    
                    // 显示总条数
                    String countStr = String.format(Locale.CHINA, "  共 %d 条", count);
                    int start = ssb.length();
                    ssb.append(countStr);
                    ssb.setSpan(new ForegroundColorSpan(colorSecondary), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    
                    // 显示各币种平均值
                    ssb.append("  平均 ");
                    first = true;
                    for (Map.Entry<String, Double> entry : currencyTotals.entrySet()) {
                        // 计算该币种的交易数量
                        int currencyCount = 0;
                        for (Transaction t : filteredList) {
                            String symbol = "¥";
                            if (t.assetId != 0 && assetList != null) {
                                for (AssetAccount asset : assetList) {
                                    if (asset.id == t.assetId) {
                                        if (asset.currencySymbol != null && !asset.currencySymbol.isEmpty()) {
                                            symbol = asset.currencySymbol;
                                        }
                                        break;
                                    }
                                }
                            }
                            if (symbol.equals(entry.getKey())) {
                                currencyCount++;
                            }
                        }
                        
                        double average = entry.getValue() / currencyCount;
                        if (!first) {
                            ssb.append("/");
                        }
                        String avgStr = String.format(Locale.CHINA, "%s%.2f", entry.getKey(), average);
                        start = ssb.length();
                        ssb.append(avgStr);
                        ssb.setSpan(new ForegroundColorSpan(colorSecondary), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        first = false;
                    }
                }
                
                currentDetailSummaryTextView.setText(ssb);
            }
        }
        // ==========================================================

    }
    private void showAddOrEditDialog(Transaction existingTransaction, LocalDate date) {
        if (getContext() == null) return;
        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
            if (existingTransaction != null) {
                com.example.budgetapp.miuix.MiuixRecordEditorActivity.startForEdit(requireContext(), existingTransaction.id);
            } else {
                com.example.budgetapp.miuix.MiuixRecordEditorActivity.startForNew(requireContext(), date != null ? date : LocalDate.now());
            }
            return;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_add_transaction, null);
        com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(requireContext(), dialogView);
        builder.setView(dialogView);
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        com.example.budgetapp.miuix.MiuixViewStyler.applyHyperOsGlassWindow(requireContext(), dialog.getWindow());

        TextView tvDate = dialogView.findViewById(R.id.tv_dialog_date);
        final TextView tvCategoryHint = dialogView.findViewById(R.id.tv_category_hint);
        RadioGroup rgType = dialogView.findViewById(R.id.rg_type);
        RecyclerView rvCategory = dialogView.findViewById(R.id.rv_category);
        EditText etAmount = dialogView.findViewById(R.id.et_amount);
        EditText etCustomCategory = dialogView.findViewById(R.id.et_custom_category);
        EditText etRemark = dialogView.findViewById(R.id.et_remark);
        EditText etNote = dialogView.findViewById(R.id.et_note);
        Spinner spAsset = dialogView.findViewById(R.id.sp_asset);

        Button btnSave = dialogView.findViewById(R.id.btn_save);
        Button btnDelete = dialogView.findViewById(R.id.btn_delete);
        TextView tvRevoke = dialogView.findViewById(R.id.tv_revoke);

        etAmount.setFilters(new InputFilter[]{new DecimalDigitsInputFilter(2)});

        List<String> expenseCategories = CategoryManager.getExpenseCategories(getContext());
        List<String> incomeCategories = CategoryManager.getIncomeCategories(getContext());

        // 动态判断：如果是详细分类，则使用弹性流式布局；否则恢复 5 列网格布局
        boolean isDetailed = com.example.budgetapp.util.CategoryManager.isDetailedCategoryEnabled(getContext());
        if (isDetailed) {
            com.google.android.flexbox.FlexboxLayoutManager flexboxLayoutManager = new com.google.android.flexbox.FlexboxLayoutManager(getContext());
            // 设置自然换行
            flexboxLayoutManager.setFlexWrap(com.google.android.flexbox.FlexWrap.WRAP);
            // 设置主轴方向为水平
            flexboxLayoutManager.setFlexDirection(com.google.android.flexbox.FlexDirection.ROW);
            // 设置左对齐
            flexboxLayoutManager.setJustifyContent(com.google.android.flexbox.JustifyContent.FLEX_START);

            rvCategory.setLayoutManager(flexboxLayoutManager);
        } else {
            rvCategory.setLayoutManager(new GridLayoutManager(getContext(), 5));
        }

        final boolean[] isExpense = {true}; // 默认支出
        final String[] selectedCategory = {expenseCategories.isEmpty() ? "自定义" : expenseCategories.get(0)};
        final String[] selectedSubCategory = {""}; // 【新增】保存选中的二级分类

        CategoryAdapter categoryAdapter = new CategoryAdapter(getContext(), expenseCategories, selectedCategory[0], category -> {
            selectedCategory[0] = category;
            selectedSubCategory[0] = ""; // 【新增】切换主分类时清空二级分类
            if ("自定义".equals(category)) {
                etCustomCategory.setVisibility(View.VISIBLE);
                etCustomCategory.requestFocus();
            } else {
                etCustomCategory.setVisibility(View.GONE);
            }
            com.example.budgetapp.util.CategoryHintHelper.refresh(
                    tvCategoryHint, selectedCategory[0], selectedSubCategory[0], etCustomCategory);
        });

        // 【新增】长按显示二级分类逻辑
        categoryAdapter.setOnCategoryLongClickListener(category -> {
            if (CategoryManager.isSubCategoryEnabled(getContext()) && !"自定义".equals(category)) {

                // 长按时立刻选中该一级分类并重置状态
                if (!category.equals(selectedCategory[0])) {
                    categoryAdapter.setSelectedCategory(category);
                    selectedCategory[0] = category;
                    selectedSubCategory[0] = "";
                    etCustomCategory.setVisibility(View.GONE);
                }

                List<String> subCats = CategoryManager.getSubCategories(getContext(), category);
                AlertDialog.Builder subBuilder = new AlertDialog.Builder(getContext());
                View subCatView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_select_sub_category, null);
                subBuilder.setView(subCatView);
                AlertDialog subCatDialog = subBuilder.create();

                if (subCatDialog.getWindow() != null) {
                    subCatDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                }

                TextView tvTitle = subCatView.findViewById(R.id.tv_title);
                tvTitle.setText(category + " - 选择细分");
                ChipGroup cgSubCategories = subCatView.findViewById(R.id.cg_sub_categories);
                Button btnCancel = subCatView.findViewById(R.id.btn_cancel);
                TextView tvEmpty = subCatView.findViewById(R.id.tv_empty);
                View nsvContainer = subCatView.findViewById(R.id.nsv_container);

                if (subCats.isEmpty()) {
                    cgSubCategories.setVisibility(View.GONE);
                    tvEmpty.setVisibility(View.VISIBLE);
                    nsvContainer.setMinimumHeight(150);
                } else {
                    cgSubCategories.setVisibility(View.VISIBLE);
                    tvEmpty.setVisibility(View.GONE);

                    String currentSelectedSub = selectedSubCategory[0];
                    int bgDefault = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(getContext(), R.color.cat_unselected_bg);
                    int bgChecked = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(getContext(), R.color.app_blue);
                    int textDefault = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(getContext(), R.color.text_primary);
                    int textChecked = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(getContext(), R.color.cat_selected_text);

                    int[][] states = new int[][] { new int[] { android.R.attr.state_checked }, new int[] { } };
                    ColorStateList bgStateList = new ColorStateList(states, new int[] { bgChecked, bgDefault });
                    ColorStateList textStateList = new ColorStateList(states, new int[] { textChecked, textDefault });

                    for (String subCatName : subCats) {
                        Chip chip = new Chip(getContext());
                        chip.setText(subCatName);
                        chip.setCheckable(true);
                        chip.setClickable(true);
                        chip.setChipBackgroundColor(bgStateList);
                        chip.setTextColor(textStateList);
                        chip.setChipStrokeWidth(0);
                        chip.setCheckedIconVisible(false);

                        if (subCatName.equals(currentSelectedSub)) {
                            chip.setChecked(true);
                        }

                        chip.setOnClickListener(v -> {
                            if (subCatName.equals(selectedSubCategory[0])) {
                                selectedSubCategory[0] = null;
                                Toast.makeText(getContext(), "已取消细分", Toast.LENGTH_SHORT).show();
                            } else {
                                selectedSubCategory[0] = subCatName;
                                Toast.makeText(getContext(), "已选择: " + subCatName, Toast.LENGTH_SHORT).show();
                            }
                            categoryAdapter.setSelectedCategory(category);
                            selectedCategory[0] = category;
                            etCustomCategory.setVisibility(View.GONE);
                            com.example.budgetapp.util.CategoryHintHelper.refresh(
                                    tvCategoryHint, selectedCategory[0], selectedSubCategory[0], etCustomCategory);
                            subCatDialog.dismiss();
                        });
                        cgSubCategories.addView(chip);
                    }
                }
                btnCancel.setOnClickListener(v -> subCatDialog.dismiss());
                subCatDialog.show();
                return true;
            }
            return false;
        });

        rvCategory.setAdapter(categoryAdapter);

        // === 资产配置 ===
        AssistantConfig config = new AssistantConfig(requireContext());
        boolean isAssetEnabled = config.isAssetsEnabled();

        List<AssetAccount> assetList = new ArrayList<>();
        ArrayAdapter<String> adapter = new ArrayAdapter<>(getContext(), R.layout.item_spinner_dropdown);

        if (isAssetEnabled) {
            spAsset.setVisibility(View.VISIBLE);
            AssetAccount noAsset = new AssetAccount("不关联资产", 0, 0);
            noAsset.id = 0;
            assetList.add(noAsset);

            adapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
            spAsset.setAdapter(adapter);

            viewModel.getAllAssets().observe(getViewLifecycleOwner(), assets -> {
                assetList.clear();
                assetList.add(noAsset);
                if (assets != null) {
                    for (AssetAccount a : assets) {
                        if (a.type == 0) {
                            assetList.add(a);
                        }
                    }
                }
                List<String> names = new ArrayList<>();
                for (AssetAccount a : assetList) {
                    names.add(a.name);
                }
                adapter.clear();
                adapter.addAll(names);
                adapter.notifyDataSetChanged();

                if (existingTransaction != null && existingTransaction.assetId != 0) {
                    for (int i = 0; i < assetList.size(); i++) {
                        if (assetList.get(i).id == existingTransaction.assetId) {
                            spAsset.setSelection(i);
                            break;
                        }
                    }
                } else if (existingTransaction == null) {
                    int defaultAssetId = config.getDefaultAssetId();
                    if (defaultAssetId != -1) {
                        for (int i = 0; i < assetList.size(); i++) {
                            if (assetList.get(i).id == defaultAssetId) {
                                spAsset.setSelection(i);
                                break;
                            }
                        }
                    }
                }
            });
        } else {
            spAsset.setVisibility(View.GONE);
        }

        final java.util.Calendar calendar = java.util.Calendar.getInstance();
        if (existingTransaction != null) {
            calendar.setTimeInMillis(existingTransaction.date);
        } else {
            calendar.setTimeInMillis(System.currentTimeMillis());
            calendar.set(java.util.Calendar.YEAR, date.getYear());
            calendar.set(java.util.Calendar.MONTH, date.getMonthValue() - 1);
            calendar.set(java.util.Calendar.DAY_OF_MONTH, date.getDayOfMonth());
        }

        Runnable updateDateDisplay = () -> {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);
            tvDate.setText(sdf.format(calendar.getTime()));
        };
        updateDateDisplay.run();

        tvDate.setClickable(false);
        tvDate.setFocusable(false);

        rgType.setOnCheckedChangeListener((g, id) -> {
            boolean switchToExpense = (id == R.id.rb_expense);
            isExpense[0] = switchToExpense;

            List<String> targetCategories = switchToExpense ? expenseCategories : incomeCategories;
            String defaultCat = targetCategories.isEmpty() ? "自定义" : targetCategories.get(0);

            categoryAdapter.updateData(targetCategories);
            categoryAdapter.setSelectedCategory(defaultCat);
            selectedCategory[0] = defaultCat;

            if ("自定义".equals(defaultCat)) {
                etCustomCategory.setVisibility(View.VISIBLE);
            } else {
                etCustomCategory.setVisibility(View.GONE);
            }
            com.example.budgetapp.util.CategoryHintHelper.refresh(
                    tvCategoryHint, selectedCategory[0], selectedSubCategory[0], etCustomCategory);
        });

        com.example.budgetapp.util.CategoryHintHelper.bindCustomWatcher(etCustomCategory, () ->
                com.example.budgetapp.util.CategoryHintHelper.refresh(
                        tvCategoryHint, selectedCategory[0], selectedSubCategory[0], etCustomCategory));

        if (existingTransaction != null) {
            btnSave.setText("保存修改");
            etAmount.setText(String.valueOf(existingTransaction.amount));
            if (existingTransaction.remark != null) etRemark.setText(existingTransaction.remark);
            if (existingTransaction.note != null) etNote.setText(existingTransaction.note);

            // 【新增】回显二级分类
            if (existingTransaction.subCategory != null) {
                selectedSubCategory[0] = existingTransaction.subCategory;
            }

            if (existingTransaction.type == 1) {
                rgType.check(R.id.rb_income);
                isExpense[0] = false;
                categoryAdapter.updateData(incomeCategories);
            } else {
                rgType.check(R.id.rb_expense);
                isExpense[0] = true;
                categoryAdapter.updateData(expenseCategories);
            }

            String currentCat = existingTransaction.category;
            List<String> currentList = isExpense[0] ? expenseCategories : incomeCategories;

            if (currentList.contains(currentCat)) {
                categoryAdapter.setSelectedCategory(currentCat);
                selectedCategory[0] = currentCat;
                etCustomCategory.setVisibility(View.GONE);
            } else {
                categoryAdapter.setSelectedCategory("自定义");
                selectedCategory[0] = "自定义";
                etCustomCategory.setVisibility(View.VISIBLE);
                etCustomCategory.setText(currentCat);
            }

            btnDelete.setVisibility(View.VISIBLE);
            btnDelete.setOnClickListener(v -> {
                new AlertDialog.Builder(getContext()).setTitle("确认删除").setMessage("确定要删除这条记录吗？").setPositiveButton("删除", (d, w) -> {
                    viewModel.deleteTransaction(existingTransaction);
                    dialog.dismiss();
                }).setNegativeButton("取 消", null).show();
            });

            tvRevoke.setVisibility(View.VISIBLE);
            tvRevoke.setOnClickListener(v -> {
                showRevokeDialog(existingTransaction, dialog);
            });

        } else {
            btnSave.setText("保 存");
            btnDelete.setVisibility(View.GONE);
            tvRevoke.setVisibility(View.GONE);
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
            etNote.setText(noteSdf.format(calendar.getTime()) + " manual");
        }

        btnSave.setOnClickListener(v -> {
            String amountStr = etAmount.getText().toString();
            if (!amountStr.isEmpty()) {
                double amount = Double.parseDouble(amountStr);
                int type = rgType.getCheckedRadioButtonId() == R.id.rb_income ? 1 : 0;

                String category = selectedCategory[0];
                if ("自定义".equals(category)) {
                    category = etCustomCategory.getText().toString().trim();
                    if (category.isEmpty()) {
                        Toast.makeText(getContext(), "请输入自定义分类", Toast.LENGTH_SHORT).show();
                        return;
                    }
                }

                String userRemark = etRemark.getText().toString().trim();
                String noteContent = etNote.getText().toString().trim();
                long ts = calendar.getTimeInMillis();

                int selectedAssetId = 0;
                if (isAssetEnabled) {
                    int selectedPos = spAsset.getSelectedItemPosition();
                    if (selectedPos >= 0 && selectedPos < assetList.size()) {
                        selectedAssetId = assetList.get(selectedPos).id;
                    }
                }

                // 【修改】保存时带上二级分类数据
                if (existingTransaction == null) {
                    Transaction t = new Transaction(ts, type, category, amount, noteContent, userRemark);
                    t.assetId = selectedAssetId;
                    t.subCategory = selectedSubCategory[0]; // 【新增】保存二级分类
                    // 【修复】使用带资产同步的方法，支持负债/借出还款逻辑
                    viewModel.addTransactionWithAssetSync(t);
                    com.example.budgetapp.util.BookkeepingToastHelper.show(
                            getContext(), "手动记账", t.type, t.amount, t.category, t.subCategory, t.remark);
                } else {
                    Transaction updateT = new Transaction(ts, type, category, amount, noteContent, userRemark);
                    updateT.id = existingTransaction.id;
                    updateT.assetId = selectedAssetId;
                    updateT.subCategory = selectedSubCategory[0]; // 【新增】更新二级分类
                    // 【修复】使用带资产同步的方法
                    viewModel.updateTransactionWithAssetSync(existingTransaction, updateT);
                }
                dialog.dismiss();
            }
        });

        // ========== 新增：弹窗关闭时强制回收软键盘 ==========
        dialog.setOnDismissListener(d -> {
            if (getContext() != null) {
                android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) getContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                // 确保视图和 Token 不为空，执行强制隐藏
                if (imm != null && dialogView != null && dialogView.getWindowToken() != null) {
                    imm.hideSoftInputFromWindow(dialogView.getWindowToken(), 0);
                }
            }
        });
        // ===================================================

        // 打开时先渲染一次当前分类
        com.example.budgetapp.util.CategoryHintHelper.refresh(
                tvCategoryHint, selectedCategory[0], selectedSubCategory[0], etCustomCategory);

        dialog.show();
    }

    private void showRevokeDialog(Transaction transaction, AlertDialog parentDialog) {
        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext());
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_revoke_transaction, null);
        builder.setView(view);
        AlertDialog revokeDialog = builder.create();
        if (revokeDialog.getWindow() != null) revokeDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        Spinner spRevokeAsset = view.findViewById(R.id.sp_revoke_asset);
        Button btnCancel = view.findViewById(R.id.btn_revoke_cancel);
        Button btnConfirm = view.findViewById(R.id.btn_revoke_confirm);

        List<AssetAccount> assetList = new ArrayList<>();
        AssetAccount noAsset = new AssetAccount("不关联资产", 0, 0);
        noAsset.id = 0;

        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(), R.layout.item_spinner_dropdown);
        adapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        spRevokeAsset.setAdapter(adapter);

        viewModel.getAllAssets().observe(getViewLifecycleOwner(), assets -> {
            assetList.clear();
            assetList.add(noAsset);
            if (assets != null) {
                for (AssetAccount a : assets) {
                    if (a.type == 0) {
                        assetList.add(a);
                    }
                }
            }
            List<String> names = new ArrayList<>();
            for (AssetAccount a : assetList) {
                names.add(a.name);
            }
            adapter.clear();
            adapter.addAll(names);
            adapter.notifyDataSetChanged();

            int targetIndex = 0;
            if (transaction.assetId != 0) {
                for (int i = 0; i < assetList.size(); i++) {
                    if (assetList.get(i).id == transaction.assetId) {
                        targetIndex = i;
                        break;
                    }
                }
            }
            spRevokeAsset.setSelection(targetIndex);
        });

        btnCancel.setOnClickListener(v -> revokeDialog.dismiss());

        btnConfirm.setOnClickListener(v -> {
            int selectedPos = spRevokeAsset.getSelectedItemPosition();
            if (selectedPos >= 0 && selectedPos < assetList.size()) {
                AssetAccount selectedAsset = assetList.get(selectedPos);
                viewModel.revokeTransaction(transaction, selectedAsset.id);
                android.widget.Toast.makeText(getContext(), "已撤回", android.widget.Toast.LENGTH_SHORT).show();
                revokeDialog.dismiss();
                if (parentDialog != null && parentDialog.isShowing()) {
                    parentDialog.dismiss();
                }
            }
        });

        revokeDialog.show();
    }

    private static class DecimalDigitsInputFilter implements InputFilter {
        private final Pattern mPattern;
        public DecimalDigitsInputFilter(int digitsAfterZero) {
            mPattern = Pattern.compile("[0-9]*+((\\.[0-9]{0," + (digitsAfterZero - 1) + "})?)||(\\.)?");
        }
        @Override
        public CharSequence filter(CharSequence source, int start, int end, android.text.Spanned dest, int dstart, int dend) {
            String replacement = source.subSequence(start, end).toString();
            String newVal = dest.subSequence(0, dstart).toString() + replacement + dest.subSequence(dend, dest.length()).toString();
            Matcher matcher = mPattern.matcher(newVal);
            if (!matcher.matches()) {
                if (newVal.contains(".")) {
                    int index = newVal.indexOf(".");
                    if (newVal.length() - index - 1 > 2) return "";
                }
            }
            return null;
        }
    }

    // ... 其他辅助方法保持不变 (setupGestures, setupListeners, changeDate 等)
    private void setupGestures() {
        if (scrollView == null) return;
        touchSlop = ViewConfiguration.get(requireContext()).getScaledTouchSlop();
        gestureDetector = new GestureDetector(requireContext(), new SwipeGestureListener());

        scrollView.setOnTouchListener((v, event) -> {
            gestureDetector.onTouchEvent(event);
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    touchStartX = event.getX();
                    touchStartY = event.getY();
                    isDirectionLocked = false;
                    isHorizontalSwipe = false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!isDirectionLocked) {
                        float dx = Math.abs(event.getX() - touchStartX);
                        float dy = Math.abs(event.getY() - touchStartY);
                        // 更早锁定方向（降低阈值到50%）
                        if (dx > touchSlop * 0.5f || dy > touchSlop * 0.5f) {
                            isDirectionLocked = true;
                            // 横向滑动距离只需大于纵向1.2倍即可识别为横向
                            if (dx > dy * 1.2f) {
                                isHorizontalSwipe = true;
                                // 通知父视图不要拦截触摸事件
                                scrollView.requestDisallowInterceptTouchEvent(true);
                            } else {
                                isHorizontalSwipe = false;
                            }
                        }
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    isDirectionLocked = false;
                    isHorizontalSwipe = false;
                    scrollView.requestDisallowInterceptTouchEvent(false);
                    break;
            }
            return isDirectionLocked && isHorizontalSwipe;
        });

        // 给图表添加触摸监听器，让它们也能响应横向滑动
        View.OnTouchListener chartTouchListener = (v, event) -> {
            gestureDetector.onTouchEvent(event);
            return false;
        };

        if (lineChart != null) lineChart.setOnTouchListener(chartTouchListener);
        if (expensePieChart != null) expensePieChart.setOnTouchListener(chartTouchListener);
        if (incomePieChart != null) incomePieChart.setOnTouchListener(chartTouchListener);
    }

    private class SwipeGestureListener extends GestureDetector.SimpleOnGestureListener {
        private static final int SWIPE_THRESHOLD = 80;  // 降低距离阈值
        private static final int SWIPE_VELOCITY_THRESHOLD = 100;  // 降低速度阈值

        @Override
        public boolean onDown(@NonNull MotionEvent e) { 
            return true; 
        }
        
        @Override
        public boolean onFling(@Nullable MotionEvent e1, @NonNull MotionEvent e2, float velocityX, float velocityY) {
            if (e1 == null || e2 == null) return false;
            float diffX = e2.getX() - e1.getX();
            float diffY = e2.getY() - e1.getY();

            // 只要横向滑动距离大于纵向，就可能触发翻页
            if (Math.abs(diffX) > Math.abs(diffY) * 1.2f) {
                if (Math.abs(diffX) > SWIPE_THRESHOLD && Math.abs(velocityX) > SWIPE_VELOCITY_THRESHOLD) {
                    if (diffX > 0) changeDate(-1);
                    else changeDate(1);
                    return true;
                }
            }
            return false;
        }
    }

    private static final String STATS_PREFS = "stats_section_prefs";
    private static final String KEY_SEC_OVERVIEW = "show_overview";
    private static final String KEY_SEC_TREND = "show_trend";
    private static final String KEY_SEC_EXPENSE_PIE = "show_expense_pie";
    private static final String KEY_SEC_INCOME_PIE = "show_income_pie";
    private static final String KEY_SEC_TOP_EXPENSES = "show_top_expenses";
    private static final String KEY_SEC_FREQUENT_PLACES = "show_frequent_places";
    private static final String KEY_SEC_TAGS = "show_tags";
    private static final String KEY_SEC_HABITS = "show_habits";
    private static final String KEY_SEC_SUMMARY = "show_summary";

    private static final Pattern LEADING_TIME_PREFIX = Pattern.compile("^(?:\\d{4}[-/])?\\d{1,2}[-/]\\d{1,2}\\s+\\d{1,2}:\\d{2}(?::\\d{2})?\\s*");

    private boolean isSectionEnabled(String key) {
        if (getContext() == null) return true;
        return requireContext().getSharedPreferences(STATS_PREFS, Context.MODE_PRIVATE).getBoolean(key, true);
    }

    private void showSectionManagerDialog() {
        if (getContext() == null) return;
        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
            com.example.budgetapp.miuix.MiuixStatsSectionDialogHelper.show(requireContext(), () -> {
                if (statsPagerAdapter != null) {
                    statsPagerAdapter.notifyDataSetChanged();
                }
            });
            return;
        }
        final String[] keys = {
                KEY_SEC_OVERVIEW,
                KEY_SEC_TREND,
                KEY_SEC_EXPENSE_PIE,
                KEY_SEC_INCOME_PIE,
                KEY_SEC_TOP_EXPENSES,
                KEY_SEC_FREQUENT_PLACES,
                KEY_SEC_TAGS,
                KEY_SEC_HABITS,
                KEY_SEC_SUMMARY
        };
        final String[] labels = {
                "周期环比概览",
                "收支趋势",
                "支出构成",
                "收入构成",
                "单笔大额 Top 5",
                "高频去处 Top 5",
                "消费习惯（热力图 / 时段）",
                "周期总结"
        };
        SharedPreferences sp = requireContext().getSharedPreferences(STATS_PREFS, Context.MODE_PRIVATE);
        final boolean[] checked = new boolean[keys.length];
        for (int i = 0; i < keys.length; i++) {
            checked[i] = sp.getBoolean(keys[i], true);
        }

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle("统计板块管理")
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> {
                    checked[which] = isChecked;
                    sp.edit().putBoolean(keys[which], isChecked).apply();
                    if (statsPagerAdapter != null) {
                        statsPagerAdapter.notifyDataSetChanged();
                    }
                })
                .setPositiveButton("完成", null)
                .setNeutralButton("恢复默认", (d, w) -> {
                    SharedPreferences.Editor ed = sp.edit();
                    for (String k : keys) ed.putBoolean(k, true);
                    ed.apply();
                    if (statsPagerAdapter != null) {
                        statsPagerAdapter.notifyDataSetChanged();
                    }
                })
                .create();
        com.example.budgetapp.miuix.MiuixViewStyler.applyHyperOsGlassWindow(requireContext(), dialog.getWindow());
        dialog.show();
    }

    private void setupListeners(View view) {
        ImageButton btnPrev = view.findViewById(R.id.btn_prev);
        ImageButton btnNext = view.findViewById(R.id.btn_next);
        View btnSections = view.findViewById(R.id.btn_stats_sections);
        if (btnSections != null) {
            btnSections.setOnClickListener(v -> {
                com.example.budgetapp.util.HapticUtils.tap(v, com.example.budgetapp.util.HapticUtils.Scope.BUTTON_ACTION);
                showSectionManagerDialog();
            });
        }

        rgTimeScope.setOnCheckedChangeListener((group, checkedId) -> {
            int newMode = currentMode;
            if (checkedId == R.id.rb_year) newMode = 0;
            else if (checkedId == R.id.rb_month) newMode = 1;
            else if (checkedId == R.id.rb_week) newMode = 2;
            if (newMode == currentMode && statsPagerAdapter != null) return;
            currentMode = newMode;
            updateDateRangeDisplay();

            // 与 MiuixSlidingTabRow 胶囊滑块动画错峰，避免第 0 帧掉帧
            if (pendingModeSwitchRunnable != null && vpStatsPages != null) {
                vpStatsPages.removeCallbacks(pendingModeSwitchRunnable);
            }
            pendingModeSwitchRunnable = () -> {
                pendingModeSwitchRunnable = null;
                if (!isAdded()) return;
                resetStatsPagerToCurrentDate();
                observedRangePos = -1;
                observeCurrentRangeTransactions();
            };
            if (vpStatsPages != null) {
                vpStatsPages.postDelayed(pendingModeSwitchRunnable, 120L);
            } else {
                pendingModeSwitchRunnable.run();
            }
        });

        btnPrev.setOnClickListener(v -> {
            com.example.budgetapp.util.HapticUtils.tap(v, com.example.budgetapp.util.HapticUtils.Scope.CALENDAR);
            changeDate(-1);
        });

        btnNext.setOnClickListener(v -> {
            com.example.budgetapp.util.HapticUtils.tap(v, com.example.budgetapp.util.HapticUtils.Scope.CALENDAR);
            changeDate(1);
        });
        tvDateRange.setOnClickListener(v -> {
            com.example.budgetapp.util.HapticUtils.tap(v, com.example.budgetapp.util.HapticUtils.Scope.CALENDAR);
            showCustomDatePicker();
        });
    }

    private void resetStatsPagerToCurrentDate() {
        if (statsPagerAdapter != null && vpStatsPages != null) {
            statsPagerAdapter.resetConfig(currentMode, selectedDate);
            vpStatsPages.setCurrentItem(StatsPeriodPagerAdapter.CENTER_POSITION, false);
        }
    }

    private void changeDate(int offset) {
        if (vpStatsPages != null && statsPagerAdapter != null) {
            int targetPos = vpStatsPages.getCurrentItem() + offset;
            if (targetPos >= 0 && targetPos < statsPagerAdapter.getItemCount()) {
                vpStatsPages.setCurrentItem(targetPos, true);
            }
        }
    }

    /**
     * 提取的纯数据逻辑更新方法
     */
    private void performDateUpdate(int offset) {
        if (currentMode == 0) selectedDate = selectedDate.plusYears(offset);
        else if (currentMode == 1) selectedDate = selectedDate.plusMonths(offset);
        else selectedDate = selectedDate.plusWeeks(offset);

        updateDateRangeDisplay();
        refreshData();
    }

    private String getCompactPeriodTitle() {
        if (currentMode == 0) {
            return selectedDate.format(DateTimeFormatter.ofPattern("yyyy年"));
        } else if (currentMode == 1) {
            return selectedDate.format(DateTimeFormatter.ofPattern("yyyy年MM月"));
        } else {
            WeekFields weekFields = WeekFields.of(Locale.CHINA);
            return String.format(
                    Locale.CHINA,
                    "%s 第%d周",
                    selectedDate.format(DateTimeFormatter.ofPattern("yyyy年M月")),
                    selectedDate.get(weekFields.weekOfMonth())
            );
        }
    }

    private void updateTopTitleText(boolean animate) {
        if (tvTopTitle == null) return;
        String target = isTopBarCollapsed ? getCompactPeriodTitle() : "统计";
        CharSequence current = tvTopTitle.getText();
        if (current != null && target.contentEquals(current)) return;

        final float titleOffset = com.example.budgetapp.miuix.MiuixViewStyler.moduleTopBarContentOffsetPx(tvTopTitle.getContext());
        tvTopTitle.animate().cancel();
        if (!animate) {
            com.example.budgetapp.miuix.MiuixViewStyler.applyModuleTitleTypography(tvTopTitle, isTopBarCollapsed);
            tvTopTitle.setText(target);
            tvTopTitle.setAlpha(1f);
            tvTopTitle.setTranslationY(titleOffset);
            return;
        }
        final float slidePx = 6f * getResources().getDisplayMetrics().density;
        final boolean toPeriod = isTopBarCollapsed;
        tvTopTitle.animate()
                .alpha(0f)
                .translationY(titleOffset + (toPeriod ? -slidePx : slidePx))
                .setDuration(110)
                .withEndAction(() -> {
                    if (tvTopTitle == null) return;
                    com.example.budgetapp.miuix.MiuixViewStyler.applyModuleTitleTypography(tvTopTitle, toPeriod);
                    tvTopTitle.setText(target);
                    tvTopTitle.setTranslationY(titleOffset + (toPeriod ? slidePx : -slidePx));
                    tvTopTitle.animate()
                            .alpha(1f)
                            .translationY(titleOffset)
                            .setDuration(140)
                            .start();
                })
                .start();
    }

    private void updateDateRangeDisplayTextOnly() {
        if (currentMode == 0) {
            tvDateRange.setText(selectedDate.format(DateTimeFormatter.ofPattern("yyyy年")));
        } else if (currentMode == 1) {
            tvDateRange.setText(selectedDate.format(DateTimeFormatter.ofPattern("yyyy年MM月")));
        } else {
            WeekFields weekFields = WeekFields.of(Locale.CHINA);
            String yearMonthStr = selectedDate.format(DateTimeFormatter.ofPattern("yyyy年M月"));
            int weekOfMonth = selectedDate.get(weekFields.weekOfMonth());

            LocalDate startOfWeek = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            LocalDate endOfWeek = selectedDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));

            DateTimeFormatter rangeFormatter = DateTimeFormatter.ofPattern("M月d日");
            String startStr = startOfWeek.format(rangeFormatter);
            String endStr = endOfWeek.format(rangeFormatter);

            String title = String.format(Locale.CHINA, "%s 第%d周", yearMonthStr, weekOfMonth);
            String subtitle = String.format(Locale.CHINA, "%s - %s", startStr, endStr);

            SpannableStringBuilder ssb = new SpannableStringBuilder();
            ssb.append(title);
            ssb.append("\n");

            int startSubtitle = ssb.length();
            ssb.append(subtitle);

            if (getContext() != null) {
                int secondaryColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.text_secondary);
                ssb.setSpan(new ForegroundColorSpan(secondaryColor), startSubtitle, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new AbsoluteSizeSpan(13, true), startSubtitle, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            tvDateRange.setText(ssb);
        }
        updateTopTitleText(false);
    }

    private boolean updateDateRangeDisplay() {
        updateDateRangeDisplayTextOnly();
        return observeCurrentRangeTransactions();
    }

    private void showCustomDatePicker() {
        if (getContext() == null) return;
        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(getContext())) {
            com.example.budgetapp.miuix.MiuixDatePickerHelper.showDatePicker(
                    getContext(),
                    selectedDate.getYear(),
                    selectedDate.getMonthValue(),
                    selectedDate.getDayOfMonth(),
                    (year, month, day) -> {
                        selectedDate = LocalDate.of(year, month, day);
                        resetStatsPagerToCurrentDate();
                        updateDateRangeDisplay();
                    }
            );
            return;
        }
        final BottomSheetDialog dialog = new BottomSheetDialog(getContext());
        dialog.setContentView(R.layout.dialog_bottom_date_picker);
        dialog.setOnShowListener(dialogInterface -> {
            BottomSheetDialog bottomSheetDialog = (BottomSheetDialog) dialogInterface;
            View bottomSheet = bottomSheetDialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) bottomSheet.setBackgroundResource(android.R.color.transparent);
        });
        int curYear = selectedDate.getYear();
        int curMonth = selectedDate.getMonthValue();
        int curDay = selectedDate.getDayOfMonth();
        NumberPicker npYear = dialog.findViewById(R.id.np_year);
        NumberPicker npMonth = dialog.findViewById(R.id.np_month);
        NumberPicker npDay = dialog.findViewById(R.id.np_day);
        TextView tvPreview = dialog.findViewById(R.id.tv_date_preview);
        Button btnCancel = dialog.findViewById(R.id.btn_cancel);
        Button btnConfirm = dialog.findViewById(R.id.btn_confirm);
        if (npYear == null || npMonth == null || npDay == null || btnConfirm == null || btnCancel == null) return;
        npYear.setMinValue(2000);
        npYear.setMaxValue(2050);
        npYear.setValue(curYear);
        npMonth.setMinValue(1);
        npMonth.setMaxValue(12);
        npMonth.setValue(curMonth);
        npDay.setMinValue(1);
        int maxDays = YearMonth.of(curYear, curMonth).lengthOfMonth();
        npDay.setMaxValue(maxDays);
        npDay.setValue(curDay);
        NumberPicker.OnValueChangeListener dateChangeListener = (picker, oldVal, newVal) -> {
            // 新增：在数值发生变化（即滚动）时触发清脆的滴答振动
            com.example.budgetapp.util.HapticUtils.tap(picker, com.example.budgetapp.util.HapticUtils.Scope.PICKER);

            int y = npYear.getValue();
            int m = npMonth.getValue();
            int newMaxDays = YearMonth.of(y, m).lengthOfMonth();
            if (npDay.getMaxValue() != newMaxDays) {
                int currentD = npDay.getValue();
                npDay.setMaxValue(newMaxDays);
                if (currentD > newMaxDays) npDay.setValue(newMaxDays);
            }
            updatePreviewText(tvPreview, y, m, npDay.getValue());
        };
        npYear.setOnValueChangedListener(dateChangeListener);
        npMonth.setOnValueChangedListener(dateChangeListener);
        npDay.setOnValueChangedListener(dateChangeListener);
        updatePreviewText(tvPreview, curYear, curMonth, curDay);
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            int year = npYear.getValue();
            int month = npMonth.getValue();
            int day = npDay.getValue();
            selectedDate = LocalDate.of(year, month, day);
            resetStatsPagerToCurrentDate();
            updateDateRangeDisplay();
            dialog.dismiss();
        });
        dialog.show();
    }

    private void updatePreviewText(TextView tv, int year, int month, int day) {
        if (tv == null) return;
        try {
            LocalDate date = LocalDate.of(year, month, day);
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", Locale.CHINA);
            tv.setText(date.format(formatter));
        } catch (Exception e) {
            tv.setText(year + "年" + month + "月" + day + "日");
        }
    }

    private void refreshData() {
        if (allTransactions == null) return;
        if (currentMode == 0) processYearlyData();
        else if (currentMode == 1) processMonthlyData();
        else processWeeklyData();
    }

    private void processYearlyData() {
        int year = selectedDate.getYear();
        aggregateData(t -> {
            LocalDate date = Instant.ofEpochMilli(t.date).atZone(ZoneId.systemDefault()).toLocalDate();
            return date.getYear() == year ? date.getMonthValue() : -1;
        }, 12, "月", null);
    }

    private void processMonthlyData() {
        int year = selectedDate.getYear();
        int month = selectedDate.getMonthValue();
        int daysInMonth = selectedDate.lengthOfMonth();
        aggregateData(t -> {
            LocalDate date = Instant.ofEpochMilli(t.date).atZone(ZoneId.systemDefault()).toLocalDate();
            return (date.getYear() == year && date.getMonthValue() == month) ? date.getDayOfMonth() : -1;
        }, daysInMonth, "日", null);
    }

    private void processWeeklyData() {
        LocalDate startOfWeek = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate endOfWeek = selectedDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
        aggregateData(t -> {
            LocalDate date = Instant.ofEpochMilli(t.date).atZone(ZoneId.systemDefault()).toLocalDate();
            if (!date.isBefore(startOfWeek) && !date.isAfter(endOfWeek)) {
                return date.getDayOfWeek().getValue();
            }
            return -1;
        }, 7, "", new String[]{"", "周一", "周二", "周三", "周四", "周五", "周六", "周日"});
    }

    interface IndexExtractor { int getIndex(Transaction t); }

    private void aggregateData(IndexExtractor extractor, int maxX, String suffix, String[] customLabels) {
        Map<Integer, Double> incomeMap = new HashMap<>();
        Map<Integer, Double> expenseMap = new HashMap<>();
        Map<String, Double> expensePieCats = new HashMap<>();
        Map<String, Double> incomePieCats = new HashMap<>();

        for (Transaction t : allTransactions) {
            int index = extractor.getIndex(t);
            if (index != -1) {
                if (t.type == 1) { // 收入
                    if (!"加班".equals(t.category)) {
                        incomeMap.put(index, incomeMap.getOrDefault(index, 0.0) + t.amount);
                        incomePieCats.put(t.category, incomePieCats.getOrDefault(t.category, 0.0) + t.amount);
                    }
                } else if (t.type == 0) { // 🌟 严格限制只有 type == 0 才是支出，完美隔离 type == 2
                    expenseMap.put(index, expenseMap.getOrDefault(index, 0.0) + t.getEffectiveAmount());
                    expensePieCats.put(t.category, expensePieCats.getOrDefault(t.category, 0.0) + t.getEffectiveAmount());
                }
            }
        }
        updateCharts(incomeMap, expenseMap, expensePieCats, incomePieCats, maxX, suffix, customLabels);
    }

    private void updateCharts(Map<Integer, Double> incomeMap, Map<Integer, Double> expenseMap,
                              Map<String, Double> expensePieMap, Map<String, Double> incomePieMap,
                              int maxX, String suffix, String[] customLabels) {
        updateAboveFoldCharts(incomeMap, expenseMap, expensePieMap, maxX, suffix, customLabels);
        updateBelowFoldCharts(expensePieMap, incomePieMap);
    }

    private void updateAboveFoldCharts(Map<Integer, Double> incomeMap, Map<Integer, Double> expenseMap,
                                       Map<String, Double> expensePieMap,
                                       int maxX, String suffix, String[] customLabels) {

        boolean hasTrendData = !incomeMap.isEmpty() || !expenseMap.isEmpty();
        if (layoutTrend != null) {
            layoutTrend.setVisibility(hasTrendData ? View.VISIBLE : View.GONE);
        }

        if (hasTrendData) {
            List<Entry> inEntries = new ArrayList<>();
            List<Entry> outEntries = new ArrayList<>();
            List<Entry> netEntries = new ArrayList<>();

            for (int i = 1; i <= maxX; i++) {
                double in = incomeMap.getOrDefault(i, 0.0);
                double out = expenseMap.getOrDefault(i, 0.0);

                if (incomeMap.containsKey(i)) inEntries.add(new Entry(i, (float) in));
                if (expenseMap.containsKey(i)) outEntries.add(new Entry(i, (float) out));
                if (incomeMap.containsKey(i) || expenseMap.containsKey(i)) {
                    netEntries.add(new Entry(i, (float) (in - out)));
                }
            }

            LineDataSet setIn = createLineDataSet(inEntries, "收入", R.color.income_red);
            LineDataSet setOut = createLineDataSet(outEntries, "支出", R.color.expense_green);
            LineDataSet setNet = createLineDataSet(netEntries, "净收支", R.color.app_blue);
            setNet.enableDashedLine(10f, 5f, 0f);

            LineData lineData = new LineData(setIn, setOut, setNet);
            lineChart.setData(lineData);

            XAxis xAxis = lineChart.getXAxis();
            xAxis.setAxisMinimum(1f);
            xAxis.setAxisMaximum((float) maxX);

            if (maxX <= 12) xAxis.setLabelCount(maxX);
            else xAxis.setLabelCount(6);

            xAxis.setValueFormatter(new ValueFormatter() {
                @Override
                public String getFormattedValue(float value) {
                    int index = (int) value;
                    if (index < 1 || index > maxX) return "";
                    if (customLabels != null) {
                        if (index >= 1 && index < customLabels.length) return customLabels[index];
                        return "";
                    }
                    return index + suffix;
                }
            });

            if (markerView != null) {
                markerView.setSourceData(incomeMap, expenseMap, customLabels != null ? "" : suffix, customLabels);
            }

            lineChart.invalidate();
        }

        boolean hasExpenseData = !expensePieMap.isEmpty();
        if (layoutExpense != null) {
            layoutExpense.setVisibility(hasExpenseData ? View.VISIBLE : View.GONE);
        }
        if (hasExpenseData) {
            updateSinglePieChart(expensePieChart, expensePieMap);
        }
    }

    private void updateBelowFoldCharts(Map<String, Double> expensePieMap, Map<String, Double> incomePieMap) {
        double totalIncome = 0;
        for (Double val : incomePieMap.values()) totalIncome += val;

        if (totalIncome > 0) {
            tvIncomeTitle.setVisibility(View.VISIBLE);
            incomePieChart.setVisibility(View.VISIBLE);
            updateSinglePieChart(incomePieChart, incomePieMap);
        } else {
            tvIncomeTitle.setVisibility(View.GONE);
            incomePieChart.setVisibility(View.GONE);
        }

        double totalExpense = 0;
        for (Double val : expensePieMap.values()) totalExpense += val;
        updateSummarySection(expensePieMap, totalExpense, incomePieMap, totalIncome); // 新调用，把收入数据也传进去
    }

    private void updateSinglePieChart(PieChart chart, Map<String, Double> pieMap) {
        List<PieEntry> finalEntries = new ArrayList<>();
        List<Integer> finalColors = new ArrayList<>();

        double totalAmount = 0;
        for (Double val : pieMap.values()) totalAmount += val;

        double threshold = totalAmount * 0.05;
        double otherAmount = 0;
        ArrayList<String> otherCategories = new ArrayList<>();

        List<Map.Entry<String, Double>> largeEntries = new ArrayList<>();
        for (Map.Entry<String, Double> entry : pieMap.entrySet()) {
            if (entry.getValue() >= threshold) {
                largeEntries.add(entry);
            } else {
                otherAmount += entry.getValue();
                otherCategories.add(entry.getKey());
            }
        }

        List<Integer> generatedColors = com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())
                ? generateMiuixChartColors(largeEntries.size())
                : generateThemeColors(largeEntries.size());

        for (int i = 0; i < largeEntries.size(); i++) {
            Map.Entry<String, Double> entry = largeEntries.get(i);
            finalEntries.add(new PieEntry(entry.getValue().floatValue(), entry.getKey()));
            finalColors.add(generatedColors.get(i));
        }

        if (otherAmount > 0) {
            finalEntries.add(new PieEntry((float) otherAmount, "其他", otherCategories));
            finalColors.add(Color.LTGRAY);
        }

        PieDataSet pieSet = new PieDataSet(finalEntries, "");
        pieSet.setColors(finalColors);

        int primaryTextColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.text_primary);
        int secondaryLineColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.text_secondary);

        pieSet.setYValuePosition(PieDataSet.ValuePosition.OUTSIDE_SLICE);
        pieSet.setXValuePosition(PieDataSet.ValuePosition.OUTSIDE_SLICE);
        pieSet.setValueLineColor(secondaryLineColor);
        pieSet.setValueLineWidth(1.0f);
        pieSet.setSliceSpace(2f);
        pieSet.setValueLinePart1OffsetPercentage(80.f);
        pieSet.setValueLinePart1Length(0.35f);
        pieSet.setValueLinePart2Length(0.45f);
        pieSet.setValueLineVariableLength(true);

        pieSet.setValueTextSize(11f);
        pieSet.setValueTextColor(primaryTextColor);

        pieSet.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return value < 5.0f ? "" : String.format(Locale.US, "%.1f%%", value);
            }
        });

        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
            com.example.budgetapp.miuix.MiuixViewStyler.Palette palette =
                    com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(requireContext());
            int miuixText = palette.getOnSurface();
            int miuixLine = palette.getOutline();
            pieSet.setValueLineColor(miuixLine);
            pieSet.setSliceSpace(3f);
            pieSet.setValueTextColor(miuixText);
            pieSet.setValueTextSize(11f);
            chart.setCenterTextColor(miuixText);
            chart.setEntryLabelColor(miuixText);
            chart.getLegend().setTextColor(miuixText);
            chart.getLegend().setForm(Legend.LegendForm.CIRCLE);
            chart.getLegend().setFormSize(8f);
            chart.getLegend().setXEntrySpace(12f);
        }

        PieData pieData = new PieData(pieSet);
        pieData.setValueTextSize(11f);
        pieData.setValueTextColor(primaryTextColor);

        chart.setData(pieData);
        chart.setUsePercentValues(true);
        chart.setMinAngleForSlices(10f);
        chart.setExtraOffsets(25f, 10f, 25f, 10f);
        chart.setCenterTextColor(primaryTextColor);
        chart.getLegend().setTextColor(primaryTextColor);

        chart.invalidate();
    }

    // 更新方法签名，增加 incomePieMap 和 totalIncomeAmount 两个参数
    private void updateSummarySection(Map<String, Double> pieMap, double totalAmount, Map<String, Double> incomePieMap, double totalIncomeAmount) {
        String scopeStr;
        if (currentMode == 0) scopeStr = "本年";
        else if (currentMode == 1) scopeStr = "本月";
        else scopeStr = "本周";
        tvSummaryTitle.setText(scopeStr + "消费");

        LocalDate startOfPeriod;
        LocalDate endOfPeriod;
        if (currentMode == 0) {
            startOfPeriod = selectedDate.with(TemporalAdjusters.firstDayOfYear());
            endOfPeriod = selectedDate.with(TemporalAdjusters.lastDayOfYear());
        } else if (currentMode == 1) {
            startOfPeriod = selectedDate.with(TemporalAdjusters.firstDayOfMonth());
            endOfPeriod = selectedDate.with(TemporalAdjusters.lastDayOfMonth());
        } else {
            startOfPeriod = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            endOfPeriod = selectedDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
        }

        boolean hideOvertime = getContext() != null && com.example.budgetapp.util.ThemeConfig.isHideOvertimeEnabled(getContext());
        boolean hasOvertime = !hideOvertime && checkHasOvertime(startOfPeriod, endOfPeriod);
        boolean hasExpense = !pieMap.isEmpty() && totalAmount > 0;
        boolean hasIncome = !incomePieMap.isEmpty() && totalIncomeAmount > 0; // 检查是否有收入

        // 如果三个数据都没有，隐藏整个总结面板
        if (!hasExpense && !hasOvertime && !hasIncome) {
            if (layoutSummary != null) layoutSummary.setVisibility(View.GONE);
            return;
        }

        if (layoutSummary != null) layoutSummary.setVisibility(View.VISIBLE);

        if (dividerOvertime != null) dividerOvertime.setVisibility(View.GONE);
        if (tvOvertimeContent != null) tvOvertimeContent.setVisibility(View.GONE);

        // --- 原有的消费展示逻辑（保持不变）---
        if (!hasExpense) {
            tvSummaryContent.setText("暂无消费记录");
        } else {
            List<Map.Entry<String, Double>> sortedEntries = new ArrayList<>(pieMap.entrySet());
            Collections.sort(sortedEntries, (e1, e2) -> Double.compare(e2.getValue(), e1.getValue()));

            SpannableStringBuilder ssb = new SpannableStringBuilder();
            String[] prefixes = {"最多是", "其次是", "然后是"};

            int yellowColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.app_blue);
            int greenColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.expense_green);
            int redColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.income_red);

            int count = Math.min(sortedEntries.size(), 3);
            for (int i = 0; i < count; i++) {
                if (i > 0) ssb.append("\n");

                Map.Entry<String, Double> e = sortedEntries.get(i);
                double percent = (e.getValue() / totalAmount) * 100;

                ssb.append(prefixes[i]);

                String category = e.getKey();
                int startCat = ssb.length();
                ssb.append(category);
                ssb.setSpan(new ForegroundColorSpan(yellowColor), startCat, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                ssb.append(", ");
                ssb.append("占比");

                String percentStr = String.format(Locale.CHINA, "%.1f%%", percent);
                int startPer = ssb.length();
                ssb.append(percentStr);
                ssb.setSpan(new ForegroundColorSpan(greenColor), startPer, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                ssb.append(", ");
                ssb.append("消费");

                String amountStr = String.format(Locale.CHINA, "%.2f", e.getValue());
                int startAmt = ssb.length();
                ssb.append(amountStr);
                ssb.setSpan(new ForegroundColorSpan(redColor), startAmt, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                ssb.append("元");
            }

            ssb.append("\n");

            long days = 1;
            LocalDate today = LocalDate.now();

            if (!today.isBefore(startOfPeriod) && !today.isAfter(endOfPeriod)) {
                days = ChronoUnit.DAYS.between(startOfPeriod, today) + 1;
            } else {
                days = ChronoUnit.DAYS.between(startOfPeriod, endOfPeriod) + 1;
            }
            if (days < 1) days = 1;
            double dailyAvg = totalAmount / days;

            ssb.append("共计消费");
            String totalStr = String.format(Locale.CHINA, "%.2f", totalAmount);
            int startTotal = ssb.length();
            ssb.append(totalStr);
            ssb.setSpan(new ForegroundColorSpan(redColor), startTotal, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

            ssb.append("元, ");
            ssb.append("日均消费");

            String avgStr = String.format(Locale.CHINA, "%.2f", dailyAvg);
            int startAvg = ssb.length();
            ssb.append(avgStr);
            ssb.setSpan(new ForegroundColorSpan(redColor), startAvg, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ssb.append("元");

            tvSummaryContent.setText(ssb);
        }

        // --- 新增：收入展示逻辑 ---
        if (hasIncome) {
            if (dividerIncome != null) dividerIncome.setVisibility(View.VISIBLE);
            if (tvIncomeSummaryTitle != null) {
                tvIncomeSummaryTitle.setVisibility(View.VISIBLE);
                tvIncomeSummaryTitle.setText(scopeStr + "收入");
            }
            if (tvIncomeSummaryContent != null) {
                tvIncomeSummaryContent.setVisibility(View.VISIBLE);

                List<Map.Entry<String, Double>> sortedIncome = new ArrayList<>(incomePieMap.entrySet());
                Collections.sort(sortedIncome, (e1, e2) -> Double.compare(e2.getValue(), e1.getValue()));

                SpannableStringBuilder incomeSsb = new SpannableStringBuilder();
                String[] prefixes = {"最多是", "其次是", "然后是"};

                int yellowColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.app_blue);
                int greenColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.expense_green);
                int redColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.income_red);

                int count = Math.min(sortedIncome.size(), 3);
                for (int i = 0; i < count; i++) {
                    if (i > 0) incomeSsb.append("\n");

                    Map.Entry<String, Double> e = sortedIncome.get(i);
                    double percent = (e.getValue() / totalIncomeAmount) * 100;

                    incomeSsb.append(prefixes[i]);

                    int startCat = incomeSsb.length();
                    incomeSsb.append(e.getKey());
                    incomeSsb.setSpan(new ForegroundColorSpan(yellowColor), startCat, incomeSsb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                    incomeSsb.append(", 占比");

                    String percentStr = String.format(Locale.CHINA, "%.1f%%", percent);
                    int startPer = incomeSsb.length();
                    incomeSsb.append(percentStr);
                    incomeSsb.setSpan(new ForegroundColorSpan(greenColor), startPer, incomeSsb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                    incomeSsb.append(", 收入");

                    String amountStr = String.format(Locale.CHINA, "%.2f", e.getValue());
                    int startAmt = incomeSsb.length();
                    incomeSsb.append(amountStr);
                    incomeSsb.setSpan(new ForegroundColorSpan(redColor), startAmt, incomeSsb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                    incomeSsb.append("元");
                }

                incomeSsb.append("\n共计收入");
                String totalIncStr = String.format(Locale.CHINA, "%.2f", totalIncomeAmount);
                int startTotal = incomeSsb.length();
                incomeSsb.append(totalIncStr);
                incomeSsb.setSpan(new ForegroundColorSpan(redColor), startTotal, incomeSsb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                incomeSsb.append("元"); // 结尾直接去掉日均计算

                // ======== 新增：计算并显示本年/本月结余 ========
                if (currentMode == 0 || currentMode == 1) {
                    // 结余 = 总收入 - 总支出
                    double balance = totalIncomeAmount - totalAmount;
                    String balanceLabel = (currentMode == 0) ? ", 本年结余" : ", 本月结余";
                    incomeSsb.append(balanceLabel);

                    String balanceStr = String.format(Locale.CHINA, "%.2f", balance);
                    int startBalance = incomeSsb.length();
                    incomeSsb.append(balanceStr);

                    // 结余为正用红色（收入色），为负用绿色（支出色），可以根据需要修改颜色
                    int balanceColor = balance >= 0 ? redColor : greenColor;
                    incomeSsb.setSpan(new ForegroundColorSpan(balanceColor), startBalance, incomeSsb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                    incomeSsb.append("元");
                }
                // ======== 结束新增 ========

                tvIncomeSummaryContent.setText(incomeSsb);
            }
        } else {
            // 如果没有收入，隐藏相关的视图
            if (dividerIncome != null) dividerIncome.setVisibility(View.GONE);
            if (tvIncomeSummaryTitle != null) tvIncomeSummaryTitle.setVisibility(View.GONE);
            if (tvIncomeSummaryContent != null) tvIncomeSummaryContent.setVisibility(View.GONE);
        }

        // --- 原有的加班逻辑（保持不变）---
        if (hasOvertime) {
            calculateAndShowOvertime(startOfPeriod, endOfPeriod, scopeStr);
        }
    }
    private boolean checkHasOvertime(LocalDate start, LocalDate end) {
        long startMillis = start.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long endMillis = end.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        for (Transaction t : allTransactions) {
            if (t.date >= startMillis && t.date < endMillis && t.type == 1 && "加班".equals(t.category)) {
                return true;
            }
        }
        return false;
    }

    private void calculateAndShowOvertime(LocalDate start, LocalDate end, String scopeStr) {
        long startMillis = start.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long endMillis = end.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();

        double totalOvertimeHours = 0;
        double weekdayOvertimeHours = 0;
        double holidayOvertimeHours = 0;
        double totalOvertimeIncome = 0;

        Pattern pattern = Pattern.compile("时长:\\s*([0-9.]+)\\s*小时");

        for (Transaction t : allTransactions) {
            if (t.date >= startMillis && t.date < endMillis && t.type == 1 && "加班".equals(t.category)) {
                totalOvertimeIncome += t.amount;

                if (t.note != null) {
                    Matcher matcher = pattern.matcher(t.note);
                    if (matcher.find()) {
                        try {
                            double hours = Double.parseDouble(matcher.group(1));
                            totalOvertimeHours += hours;

                            LocalDate transDate = Instant.ofEpochMilli(t.date).atZone(ZoneId.systemDefault()).toLocalDate();
                            DayOfWeek dayOfWeek = transDate.getDayOfWeek();
                            if (dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY) {
                                holidayOvertimeHours += hours;
                            } else {
                                weekdayOvertimeHours += hours;
                            }
                        } catch (NumberFormatException e) {
                            // ignore error
                        }
                    }
                }
            }
        }

        SpannableStringBuilder ssb = new SpannableStringBuilder();
        int redColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.income_red);
        int primaryColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.text_primary);

        String title = scopeStr + "加班";
        int startTitle = ssb.length();
        ssb.append(title);
        ssb.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), startTitle, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ssb.setSpan(new AbsoluteSizeSpan(16, true), startTitle, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ssb.setSpan(new ForegroundColorSpan(primaryColor), startTitle, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        ssb.append("\n");

        ssb.append("共计");
        String totalHoursStr = String.format(Locale.CHINA, "%.1f", totalOvertimeHours);
        int startTotalH = ssb.length();
        ssb.append(totalHoursStr);
        ssb.setSpan(new ForegroundColorSpan(redColor), startTotalH, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        ssb.append("小时, 共计获得");
        String amountStr = String.format(Locale.CHINA, "%.2f", totalOvertimeIncome);
        int startAmount = ssb.length();
        ssb.append(amountStr);
        ssb.setSpan(new ForegroundColorSpan(redColor), startAmount, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        ssb.append("元\n");

        ssb.append("工作日加班");
        String weekdayHoursStr = String.format(Locale.CHINA, "%.1f", weekdayOvertimeHours);
        int startWeekday = ssb.length();
        ssb.append(weekdayHoursStr);
        ssb.setSpan(new ForegroundColorSpan(redColor), startWeekday, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        ssb.append("小时, 节假日加班");
        String holidayHoursStr = String.format(Locale.CHINA, "%.1f", holidayOvertimeHours);
        int startHoliday = ssb.length();
        ssb.append(holidayHoursStr);
        ssb.setSpan(new ForegroundColorSpan(redColor), startHoliday, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ssb.append("小时");

        if (currentMode == 1) {
            AssistantConfig config = new AssistantConfig(requireContext());
            float baseSalary = config.getMonthlyBaseSalary();
            if (baseSalary > 0) {
                double totalSalary = baseSalary + totalOvertimeIncome;
                ssb.append("\n");
                ssb.append("本月工资");
                String salaryStr = String.format(Locale.CHINA, "%.2f", totalSalary);
                int startSalary = ssb.length();
                ssb.append(salaryStr);
                ssb.setSpan(new ForegroundColorSpan(redColor), startSalary, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.append("元");
            }
        }

        tvOvertimeContent.setText(ssb);

        if (dividerOvertime != null) dividerOvertime.setVisibility(View.VISIBLE);
        if (tvOvertimeContent != null) tvOvertimeContent.setVisibility(View.VISIBLE);
    }

    private List<Integer> generateThemeColors(int count) {
        List<Integer> colors = new ArrayList<>();
        int uiMode = getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        boolean isNightMode = uiMode == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        float goldenRatio = 0.618033988749895f;
        float currentHue = (float) (Math.random() * 360f);
        int generated = 0;
        int iter = 0;
        while (generated < count && iter < 1000) {
            float h = (currentHue + (iter * goldenRatio * 360f)) % 360f;
            iter++;
            boolean isGreen = (h >= 80f && h < 160f);
            boolean isCyan = (h >= 160f && h < 200f);
            boolean isPurple = (h >= 250f && h < 320f);
            if (isGreen || isCyan || isPurple) { continue; }
            float s, v;
            if (isNightMode) { s = 0.40f + (generated % 3) * 0.1f; v = 0.70f + (generated % 2) * 0.15f; } else { s = 0.35f + (generated % 3) * 0.1f; v = 0.80f + (generated % 2) * 0.15f; }
            colors.add(Color.HSVToColor(new float[]{h, s, v}));
            generated++;
        }
        while (colors.size() < count) { colors.add(Color.LTGRAY); }
        return colors;
    }

    private List<Integer> generateMiuixChartColors(int count) {
        com.example.budgetapp.miuix.MiuixViewStyler.Palette palette =
                com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(requireContext());
        int[] base = new int[]{
                palette.getPrimary(),
                Color.parseColor("#FF6B6B"),
                Color.parseColor("#26A69A"),
                Color.parseColor("#FFA726"),
                Color.parseColor("#AB47BC"),
                Color.parseColor("#42A5F5"),
                Color.parseColor("#66BB6A"),
                Color.parseColor("#EC407A"),
                Color.parseColor("#5C6BC0"),
                Color.parseColor("#26C6DA")
        };
        List<Integer> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(base[i % base.length]);
        }
        return list;
    }

    private LineDataSet createLineDataSet(List<Entry> entries, String label, int colorResId) {
        LineDataSet set = new LineDataSet(entries, label);
        boolean isMiuix = com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext());
        int themeHighlightColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.app_blue);
        set.setHighLightColor(themeHighlightColor);
        set.setHighlightLineWidth(1.2f);
        int color = ContextCompat.getColor(requireContext(), colorResId);
        if (isMiuix) {
            com.example.budgetapp.miuix.MiuixViewStyler.Palette palette =
                    com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(requireContext());
            if (colorResId == R.color.app_blue) {
                color = palette.getPrimary();
            } else if (colorResId == R.color.income_red) {
                color = palette.getIncomeRed();
            } else if (colorResId == R.color.expense_green) {
                color = palette.getExpenseGreen();
            }
            set.setColor(color);
            set.setCircleColor(color);
            set.setCircleRadius(3.2f);
            set.setDrawCircleHole(true);
            set.setCircleHoleRadius(1.6f);
            set.setCircleHoleColor(palette.getCardSurface());
            set.setLineWidth(2.4f);
            set.setDrawValues(false);
            set.setMode(LineDataSet.Mode.HORIZONTAL_BEZIER);
            set.setCubicIntensity(0.18f);
            set.setDrawFilled(true);
            int topAlpha = palette.isDark() ? 0x38 : 0x28;
            int topColor = (color & 0x00FFFFFF) | (topAlpha << 24);
            android.graphics.drawable.GradientDrawable fill = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{topColor, Color.TRANSPARENT}
            );
            set.setFillDrawable(fill);
            return set;
        }
        set.setColor(color);
        set.setCircleColor(color);
        set.setLineWidth(2f);
        set.setDrawValues(false);
        set.setMode(LineDataSet.Mode.LINEAR);
        return set;
    }

    private void setupLineChart() {
        boolean isMiuix = com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext());
        int textColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.text_primary);
        if (isMiuix) {
            com.example.budgetapp.miuix.MiuixViewStyler.Palette palette =
                    com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(requireContext());
            textColor = palette.getOnSurfaceVariantSummary();
            int gridColor = palette.getDividerLine();
            lineChart.getAxisLeft().setDrawAxisLine(false);
            lineChart.getAxisLeft().setGridColor(gridColor);
            lineChart.getAxisLeft().enableGridDashedLine(10f, 8f, 0f);
            lineChart.getXAxis().setDrawGridLines(false);
            lineChart.getXAxis().setDrawAxisLine(false);
            lineChart.getLegend().setForm(Legend.LegendForm.CIRCLE);
            lineChart.getLegend().setFormSize(8f);
            lineChart.getLegend().setXEntrySpace(14f);
        }
        lineChart.getDescription().setEnabled(false);
        lineChart.getAxisRight().setEnabled(false);
        lineChart.getAxisLeft().setTextColor(textColor);
        XAxis xAxis = lineChart.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setGranularity(1f);
        xAxis.setTextColor(textColor);
        lineChart.getLegend().setTextColor(textColor);
        lineChart.setExtraBottomOffset(10f);
        lineChart.setDragEnabled(false);
        lineChart.setScaleEnabled(false);
        lineChart.setHighlightPerDragEnabled(false);
        if (getContext() != null) {
            markerView = new CustomMarkerView(getContext(), R.layout.view_chart_marker);
            markerView.setChartView(lineChart);
            lineChart.setMarker(markerView);
        }
    }

    private void setupPieCharts() {
        initPieChartStyle(expensePieChart, 0);
        initPieChartStyle(incomePieChart, 1);
    }

    private void initPieChartStyle(PieChart chart, int type) {
        if (chart == null) return;
        boolean isMiuix = com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext());
        int textColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.text_primary);
        chart.getDescription().setEnabled(false);
        if (isMiuix) {
            chart.setHoleRadius(58f);
            chart.setTransparentCircleRadius(62f);
            chart.setTransparentCircleAlpha(25);
        } else {
            chart.setHoleRadius(40f);
            chart.setTransparentCircleRadius(0);
        }
        // 【修改这里】：将中心圆洞完全变透明，让底层你新加的半透明卡片色透出来
        chart.setHoleColor(Color.TRANSPARENT);
        chart.setEntryLabelColor(textColor);
        chart.setEntryLabelTextSize(10f);
        chart.setRotationEnabled(false);
        Legend l = chart.getLegend();
        l.setTextColor(textColor);
        l.setVerticalAlignment(Legend.LegendVerticalAlignment.BOTTOM);
        l.setHorizontalAlignment(Legend.LegendHorizontalAlignment.CENTER);
        l.setOrientation(Legend.LegendOrientation.HORIZONTAL);
        l.setDrawInside(false);
        chart.setOnChartValueSelectedListener(new OnChartValueSelectedListener() {
            @Override
            public void onValueSelected(Entry e, Highlight h) {
                PieEntry pe = (PieEntry) e;
                String category = pe.getLabel();
                @SuppressWarnings("unchecked")
                ArrayList<String> merged = (pe.getData() instanceof ArrayList)
                        ? (ArrayList<String>) pe.getData()
                        : null;
                showCategoryDetailDialog(category, type, merged);
            }
            @Override
            public void onNothingSelected() { }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (miuixStatsPage != null) {
            miuixStatsPage.refresh();
            return;
        }
        SharedPreferences prefs = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        boolean isCustomBg = prefs.getInt("theme_mode", -1) == 3;
        updateFragmentTransparency(isCustomBg);
        View rootView = getView();
        if (rootView != null) {
            com.example.budgetapp.miuix.MiuixViewStyler.syncFinancialReportVisibility(rootView);
            setupMonthlyReportBanner(rootView);
        }
        if (statsPagerAdapter != null) {
            statsPagerAdapter.notifyDataSetChanged();
        }
    }

    private void updateFragmentTransparency(boolean isCustomBg) {
        View view = getView();
        if (view == null) return;

        TextView tvTopTitle = view.findViewById(R.id.tv_top_title);
        RadioGroup rgTimeMode = view.findViewById(R.id.rg_time_scope); // 注意你xml里叫 rg_time_scope

        // 【修改】获取三个图表和总结卡片
        View chartLine = view.findViewById(R.id.chart_line);
        View chartPie = view.findViewById(R.id.chart_pie);
        View chartPieIncome = view.findViewById(R.id.chart_pie_income);
        View cardSummary = view.findViewById(R.id.card_summary);

        if (isCustomBg) {
            // 1. 基础大背景全透明，完全透出底层自定义图片
            view.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            if (tvTopTitle != null) tvTopTitle.setBackgroundColor(android.graphics.Color.TRANSPARENT);

            // 2. 年月日切换栏：外框 90% 透明度，选中块 80% 透明度
            if (rgTimeMode != null) {
                if (rgTimeMode.getBackground() != null) {
                    rgTimeMode.getBackground().mutate().setAlpha(230);
                }
                for (int i = 0; i < rgTimeMode.getChildCount(); i++) {
                    View child = rgTimeMode.getChildAt(i);
                    if (child.getBackground() != null) {
                        child.getBackground().mutate().setAlpha(242);
                    }
                }
            }
        } else {
            // ================= 恢复系统默认模式 =================
            boolean miuixBlurTopBar = com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())
                    && com.example.budgetapp.util.ThemeConfig.getMiuixTopBarStyle(requireContext())
                    == com.example.budgetapp.util.ThemeConfig.MIUIX_TOPBAR_GRADIENT_BLUR;
            if (!com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
                view.setBackgroundResource(R.color.bar_background);
            }
            if (tvTopTitle != null) {
                if (miuixBlurTopBar) {
                    tvTopTitle.setBackground(null);
                } else if (!com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
                    tvTopTitle.setBackgroundResource(R.color.bar_background);
                }
            }

            if (rgTimeMode != null) {
                if (rgTimeMode.getBackground() != null) rgTimeMode.getBackground().mutate().setAlpha(255);
                for (int i = 0; i < rgTimeMode.getChildCount(); i++) {
                    View child = rgTimeMode.getChildAt(i);
                    if (child.getBackground() != null) child.getBackground().mutate().setAlpha(255);
                }
            }
        }

        // 3. 刷新翻页器中所有已创建图表页的背景（普通/毛玻璃）
        if (statsPagerAdapter != null) {
            statsPagerAdapter.notifyDataSetChanged();
        }
    }

    private void bindStatsPageViewHolder(StatsPageViewHolder vh, int position, StatsPageModel model) {
        if (!isAdded() || getContext() == null || model == null) return;
        vh.cancelDeferredBind();
        final int bindGen = vh.bindGeneration;

        if (model.transactions.isEmpty()) {
            vh.layoutOverview.setVisibility(View.GONE);
            vh.layoutTrend.setVisibility(View.GONE);
            vh.layoutExpense.setVisibility(View.GONE);
            vh.tvIncomeTitle.setVisibility(View.GONE);
            vh.incomePieChart.setVisibility(View.GONE);
            vh.layoutTopExpenses.setVisibility(View.GONE);
            vh.layoutFrequentPlaces.setVisibility(View.GONE);
            if (vh.layoutTags != null) vh.layoutTags.setVisibility(View.GONE);
            vh.layoutHabits.setVisibility(View.GONE);
            vh.layoutSummary.setVisibility(View.GONE);
            vh.cardStatsEmpty.setVisibility(View.VISIBLE);
            return;
        }

        LocalDate savedDate = this.selectedDate;
        List<Transaction> savedTx = this.allTransactions;

        LocalDate periodDate = model.periodDate;
        List<Transaction> safeTx = model.transactions;
        this.selectedDate = periodDate;
        this.allTransactions = safeTx;
        this.layoutTrend = vh.layoutTrend;
        this.layoutExpense = vh.layoutExpense;
        this.lineChart = vh.lineChart;
        this.expensePieChart = vh.expensePieChart;
        this.markerView = vh.markerView;

        // 第 1 帧（首屏可见区）：仅绑定「周期概览 + 趋势折线图 + 支出饼图」，极致缩短首次切 Tab 与切模式耗时
        bindOverviewSection(vh, position, model);
        updateAboveFoldCharts(
                model.incomeMap,
                model.expenseMap,
                model.expensePieCats,
                model.maxX,
                model.suffix,
                model.customLabels
        );
        if (!isSectionEnabled(KEY_SEC_TREND)) vh.layoutTrend.setVisibility(View.GONE);
        if (!isSectionEnabled(KEY_SEC_EXPENSE_PIE)) vh.layoutExpense.setVisibility(View.GONE);
        vh.cardStatsEmpty.setVisibility(View.GONE);

        this.selectedDate = savedDate;
        this.allTransactions = savedTx;

        // 第 2 帧（首屏外板块分帧懒绑定）：错峰 55ms 绑定收入饼图、大额 Top5、高频去处、场景标签、消费习惯与文字总结
        vh.pendingDeferredBind = () -> {
            vh.pendingDeferredBind = null;
            if (!isAdded() || getContext() == null || vh.bindGeneration != bindGen) return;

            LocalDate prevDate = this.selectedDate;
            List<Transaction> prevTx = this.allTransactions;
            this.selectedDate = model.periodDate;
            this.allTransactions = model.transactions;
            this.layoutSummary = vh.layoutSummary;
            this.incomePieChart = vh.incomePieChart;
            this.tvIncomeTitle = vh.tvIncomeTitle;
            this.tvSummaryTitle = vh.tvSummaryTitle;
            this.tvSummaryContent = vh.tvSummaryContent;
            this.dividerIncome = vh.dividerIncome;
            this.tvIncomeSummaryTitle = vh.tvIncomeSummaryTitle;
            this.tvIncomeSummaryContent = vh.tvIncomeSummaryContent;
            this.dividerOvertime = vh.dividerOvertime;
            this.tvOvertimeContent = vh.tvOvertimeContent;
            this.cardSummary = vh.cardSummary;

            updateBelowFoldCharts(model.expensePieCats, model.incomePieCats);
            if (!isSectionEnabled(KEY_SEC_INCOME_PIE)) {
                vh.tvIncomeTitle.setVisibility(View.GONE);
                vh.incomePieChart.setVisibility(View.GONE);
            }
            if (!isSectionEnabled(KEY_SEC_SUMMARY)) vh.layoutSummary.setVisibility(View.GONE);

            bindTopExpensesSection(vh, model);
            bindFrequentPlacesSection(vh, model);
            bindTagsSection(vh, model);
            bindHabitsSection(vh, model);

            boolean allEmpty = (vh.layoutOverview.getVisibility() != View.VISIBLE)
                    && (vh.layoutTrend.getVisibility() != View.VISIBLE)
                    && (vh.layoutExpense.getVisibility() != View.VISIBLE)
                    && (vh.incomePieChart.getVisibility() != View.VISIBLE)
                    && (vh.layoutTopExpenses.getVisibility() != View.VISIBLE)
                    && (vh.layoutFrequentPlaces.getVisibility() != View.VISIBLE)
                    && (vh.layoutTags == null || vh.layoutTags.getVisibility() != View.VISIBLE)
                    && (vh.layoutHabits.getVisibility() != View.VISIBLE)
                    && (vh.layoutSummary.getVisibility() != View.VISIBLE);
            vh.cardStatsEmpty.setVisibility(allEmpty ? View.VISIBLE : View.GONE);

            this.selectedDate = prevDate;
            this.allTransactions = prevTx;
        };
        vh.itemView.postDelayed(vh.pendingDeferredBind, 55L);
    }

    private void bindOverviewSection(StatsPageViewHolder vh, int position, StatsPageModel model) {
        if (!isSectionEnabled(KEY_SEC_OVERVIEW) || model.transactions.isEmpty()) {
            vh.layoutOverview.setVisibility(View.GONE);
            return;
        }
        LocalDate periodDate = model.periodDate;
        double expense = model.totalExpense;
        double income = model.totalIncome;
        if (expense <= 0.001 && income <= 0.001) {
            vh.layoutOverview.setVisibility(View.GONE);
            return;
        }
        vh.layoutOverview.setVisibility(View.VISIBLE);

        if (vh.tvStatsAmortizeToggle != null) {
            if (currentMode == 2) {
                // 使用 INVISIBLE 占位，保证「周」与「月 / 年」的周期概览卡片高度完全一致，切换时不上下跳动
                vh.tvStatsAmortizeToggle.setVisibility(View.INVISIBLE);
                vh.tvStatsAmortizeToggle.setClickable(false);
                vh.tvStatsAmortizeToggle.setEnabled(false);
            } else {
                vh.tvStatsAmortizeToggle.setVisibility(View.VISIBLE);
                vh.tvStatsAmortizeToggle.setClickable(true);
                vh.tvStatsAmortizeToggle.setEnabled(true);
                Context ctx = requireContext();
                int accent = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.app_blue);
                int muted = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.text_secondary);
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setCornerRadius(10f * getResources().getDisplayMetrics().density);
                if (isAmortizeViewEnabled) {
                    bg.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(accent, 38));
                    vh.tvStatsAmortizeToggle.setTextColor(accent);
                    vh.tvStatsAmortizeToggle.setText("摊销视角 ⇄");
                } else {
                    bg.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(muted, 24));
                    vh.tvStatsAmortizeToggle.setTextColor(muted);
                    vh.tvStatsAmortizeToggle.setText("现金流视角 ⇄");
                }
                vh.tvStatsAmortizeToggle.setBackground(bg);
                vh.tvStatsAmortizeToggle.setOnClickListener(v -> {
                    com.example.budgetapp.util.HapticUtils.tap(v);
                    isAmortizeViewEnabled = !isAmortizeViewEnabled;
                    Toast.makeText(
                            ctx,
                            isAmortizeViewEnabled ? "已切换至摊销视角（大额按月均摊）" : "已切换至现金流视角",
                            Toast.LENGTH_SHORT
                    ).show();
                    observedRangeStart = -1L;
                    observedRangeEnd = -1L;
                    observedRangePos = -1;
                    if (statsPagerAdapter != null && vpStatsPages != null) {
                        int curPos = vpStatsPages.getCurrentItem();
                        LocalDate curDate = statsPagerAdapter.getDateForPosition(curPos);
                        statsPagerAdapter.resetConfig(currentMode, curDate);
                        vpStatsPages.setCurrentItem(StatsPeriodPagerAdapter.CENTER_POSITION, false);
                        observeCurrentRangeTransactions();
                        statsPagerAdapter.prefetchAround(StatsPeriodPagerAdapter.CENTER_POSITION);
                    }
                });
            }
        }

        double balance = income - expense;
        LocalDate start;
        LocalDate end;
        String prevLabel;
        if (currentMode == 0) {
            start = LocalDate.of(periodDate.getYear(), 1, 1);
            end = LocalDate.of(periodDate.getYear(), 12, 31);
            prevLabel = "较去年";
        } else if (currentMode == 1) {
            start = periodDate.withDayOfMonth(1);
            end = periodDate.withDayOfMonth(periodDate.lengthOfMonth());
            prevLabel = "较上月";
        } else {
            start = periodDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            end = periodDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
            prevLabel = "较上周";
        }
        LocalDate today = LocalDate.now();
        long days = (!today.isBefore(start) && !today.isAfter(end))
                ? ChronoUnit.DAYS.between(start, today) + 1
                : ChronoUnit.DAYS.between(start, end) + 1;
        if (days < 1) days = 1;
        double dailyAvg = expense / days;

        int colorExpense = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.expense_green);
        int colorIncome = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.income_red);
        int colorSecondary = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.text_secondary);

        vh.tvOverviewExpense.setText(String.format(Locale.CHINA, "%.2f", expense));
        vh.tvOverviewExpense.setTextColor(colorExpense);
        vh.tvOverviewIncome.setText(String.format(Locale.CHINA, "%.2f", income));
        vh.tvOverviewIncome.setTextColor(colorIncome);
        vh.tvOverviewBalance.setText(String.format(Locale.CHINA, "%s%.2f", balance >= 0 ? "+" : "", balance));
        vh.tvOverviewBalance.setTextColor(balance >= 0 ? colorIncome : colorExpense);
        vh.tvOverviewDailyAvg.setText(String.format(Locale.CHINA, "%.2f", dailyAvg));

        // 环比上周期（直接读取后台预聚合模型的 O(1) 汇总，无需遍历上周期账单）
        StatsPageModel prevModel = statsPagerAdapter != null ? statsPagerAdapter.getCachedPageModel(position - 1) : null;
        if (prevModel != null) {
            double prevExp = prevModel.totalExpense;
            double prevInc = prevModel.totalIncome;
            if (prevExp > 0.01) {
                double pct = ((expense - prevExp) / prevExp) * 100.0;
                int momColor = pct <= 0 ? colorExpense : colorIncome;
                vh.tvOverviewExpenseMom.setVisibility(View.VISIBLE);
                vh.tvOverviewExpenseMom.setText(String.format(Locale.CHINA, "%s %s%.1f%% %s",
                        prevLabel, pct >= 0 ? "+" : "", pct, pct >= 0 ? "↑" : "↓"));
                vh.tvOverviewExpenseMom.setTextColor(momColor);
                applyMomPillBackground(vh.tvOverviewExpenseMom, momColor);
            } else {
                vh.tvOverviewExpenseMom.setVisibility(View.GONE);
            }
            if (prevInc > 0.01) {
                double pct = ((income - prevInc) / prevInc) * 100.0;
                int momColor = pct >= 0 ? colorIncome : colorExpense;
                vh.tvOverviewIncomeMom.setVisibility(View.VISIBLE);
                vh.tvOverviewIncomeMom.setText(String.format(Locale.CHINA, "%s %s%.1f%% %s",
                        prevLabel, pct >= 0 ? "+" : "", pct, pct >= 0 ? "↑" : "↓"));
                vh.tvOverviewIncomeMom.setTextColor(momColor);
                applyMomPillBackground(vh.tvOverviewIncomeMom, momColor);
            } else {
                vh.tvOverviewIncomeMom.setVisibility(View.GONE);
            }
        } else {
            vh.tvOverviewExpenseMom.setVisibility(View.GONE);
            vh.tvOverviewIncomeMom.setVisibility(View.GONE);
            vh.tvOverviewExpenseMom.setTextColor(colorSecondary);
        }
    }

    private void applyMomPillBackground(TextView tv, int color) {
        float d = getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(6f * d);
        bg.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(color, 28));
        tv.setBackground(bg);
        tv.setPadding(Math.round(6f * d), Math.round(2f * d), Math.round(6f * d), Math.round(2f * d));
    }

    private void bindTopExpensesSection(StatsPageViewHolder vh, StatsPageModel model) {
        if (!isSectionEnabled(KEY_SEC_TOP_EXPENSES)) {
            vh.layoutTopExpenses.setVisibility(View.GONE);
            return;
        }
        List<Transaction> expenses = model.topExpenses;
        if (expenses.isEmpty()) {
            vh.layoutTopExpenses.setVisibility(View.GONE);
            return;
        }
        int count = expenses.size();
        vh.layoutTopExpenses.setVisibility(View.VISIBLE);
        vh.llTopExpensesContainer.removeAllViews();

        Context ctx = requireContext();
        float density = getResources().getDisplayMetrics().density;
        int primaryColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.app_blue);
        int textPrimary = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.text_primary);
        int textSecondary = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.text_secondary);
        int expenseGreen = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.expense_green);
        int dividerColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.divider);
        DateTimeFormatter timeFmt = DateTimeFormatter.ofPattern("MM-dd HH:mm");

        for (int i = 0; i < count; i++) {
            final Transaction t = expenses.get(i);
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(0, Math.round(10f * density), 0, Math.round(10f * density));
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(v -> {
                com.example.budgetapp.util.HapticUtils.tap(v, com.example.budgetapp.util.HapticUtils.Scope.BUTTON_ACTION);
                if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(v.getContext())) {
                    com.example.budgetapp.miuix.MiuixRecordEditorActivity.startForEditFromView(
                            v.getContext(), t.id, v, 14f);
                } else {
                    LocalDate d = Instant.ofEpochMilli(t.date).atZone(ZoneId.systemDefault()).toLocalDate();
                    showAddOrEditDialog(t, d);
                }
            });

            // 排名小圆标
            TextView tvRank = new TextView(ctx);
            int badgeSize = Math.round(22f * density);
            LinearLayout.LayoutParams rankLp = new LinearLayout.LayoutParams(badgeSize, badgeSize);
            rankLp.setMarginEnd(Math.round(10f * density));
            tvRank.setLayoutParams(rankLp);
            tvRank.setGravity(android.view.Gravity.CENTER);
            tvRank.setText(String.valueOf(i + 1));
            tvRank.setTextSize(11f);
            tvRank.setTypeface(null, android.graphics.Typeface.BOLD);
            android.graphics.drawable.GradientDrawable badgeBg = new android.graphics.drawable.GradientDrawable();
            badgeBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            badgeBg.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(primaryColor, i == 0 ? 220 : (i == 1 ? 150 : 90)));
            tvRank.setBackground(badgeBg);
            tvRank.setTextColor(i <= 1 ? Color.WHITE : textPrimary);
            row.addView(tvRank);

            // 中间分类与备注时间
            LinearLayout mid = new LinearLayout(ctx);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvTitle = new TextView(ctx);
            String catTitle = t.category != null ? t.category : "其他";
            if (t.subCategory != null && !t.subCategory.trim().isEmpty()) {
                catTitle = catTitle + " · " + t.subCategory.trim();
            }
            tvTitle.setText(catTitle);
            tvTitle.setTextSize(14f);
            tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
            tvTitle.setTextColor(textPrimary);
            tvTitle.setSingleLine(true);
            tvTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mid.addView(tvTitle);

            TextView tvSub = new TextView(ctx);
            String timeStr = Instant.ofEpochMilli(t.date).atZone(ZoneId.systemDefault()).toLocalDateTime().format(timeFmt);
            String note = (t.remark != null && !t.remark.trim().isEmpty())
                    ? t.remark.trim()
                    : (t.note != null ? t.note.trim() : "");
            String cleanedTopNote = LEADING_TIME_PREFIX.matcher(note).replaceFirst("").trim();
            tvSub.setText(cleanedTopNote.isEmpty() ? timeStr : (timeStr + " · " + cleanedTopNote));
            tvSub.setTextSize(11.5f);
            tvSub.setTextColor(textSecondary);
            tvSub.setSingleLine(true);
            tvSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mid.addView(tvSub);
            row.addView(mid);

            // 右侧金额
            TextView tvAmt = new TextView(ctx);
            tvAmt.setText(String.format(Locale.CHINA, "-%.2f", t.getEffectiveAmount()));
            tvAmt.setTextSize(15f);
            tvAmt.setTypeface(null, android.graphics.Typeface.BOLD);
            tvAmt.setTextColor(expenseGreen);
            tvAmt.setPadding(Math.round(8f * density), 0, 0, 0);
            row.addView(tvAmt);

            vh.llTopExpensesContainer.addView(row);

            if (i < count - 1) {
                View div = new View(ctx);
                div.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
                div.setBackgroundColor(dividerColor);
                vh.llTopExpensesContainer.addView(div);
            }
        }
    }

    private static String extractMerchantName(Transaction t) {
        String raw = (t.remark != null && !t.remark.trim().isEmpty())
                ? t.remark.trim()
                : (t.note != null ? t.note.trim() : "");
        if (raw.isEmpty()) return "";
        String cleaned = LEADING_TIME_PREFIX.matcher(raw).replaceFirst("").trim();
        // 清理 AA 分摊备注末尾的「（总金额 xxx）」及重复段（如 AA·羊肉火锅·羊肉火锅 -> AA·羊肉火锅）
        cleaned = cleaned.replaceFirst("\\s*[（(]总金额[^）)]*[）)]\\s*$", "").trim();
        if (cleaned.startsWith("AA·")) {
            String[] parts = cleaned.split("·");
            if (parts.length == 3 && parts[1].equals(parts[2])) {
                cleaned = parts[0] + "·" + parts[1];
            }
        }
        if (cleaned.isEmpty() || "平账".equals(cleaned) || "资产互转".equals(cleaned) || "自动续费".equals(cleaned)) {
            return "";
        }
        return cleaned;
    }

    private void bindTagsSection(StatsPageViewHolder vh, StatsPageModel model) {
        if (vh.layoutTags == null || vh.llTagsContainer == null) return;
        if (!isSectionEnabled(KEY_SEC_TAGS)) {
            vh.layoutTags.setVisibility(View.GONE);
            return;
        }
        List<TagStat> topTags = model.topTags;
        if (topTags.isEmpty()) {
            vh.layoutTags.setVisibility(View.GONE);
            return;
        }
        int count = topTags.size();
        vh.layoutTags.setVisibility(View.VISIBLE);
        vh.llTagsContainer.removeAllViews();

        Context ctx = requireContext();
        float density = getResources().getDisplayMetrics().density;
        int primaryColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.app_blue);
        int textPrimary = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.text_primary);
        int textSecondary = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.text_secondary);
        int expColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.expense_green);
        int dividerColor = androidx.core.graphics.ColorUtils.setAlphaComponent(textSecondary, 35);

        for (int i = 0; i < count; i++) {
            final TagStat stat = topTags.get(i);
            final String tagName = stat.tag;
            int times = stat.count;
            double totalExp = stat.total;

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(0, Math.round(11 * density), 0, Math.round(11 * density));
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(v -> {
                com.example.budgetapp.util.HapticUtils.tap(v);
                com.example.budgetapp.miuix.MiuixTagDetailActivity.start(requireContext(), tagName);
            });

            TextView tvTag = new TextView(ctx);
            tvTag.setText("#" + tagName);
            tvTag.setTextSize(14f);
            tvTag.setTextColor(primaryColor);
            tvTag.setTypeface(null, android.graphics.Typeface.BOLD);
            tvTag.setSingleLine(true);
            tvTag.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams lpTag = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            row.addView(tvTag, lpTag);

            TextView tvCount = new TextView(ctx);
            tvCount.setText(times + " 笔");
            tvCount.setTextSize(12f);
            tvCount.setTextColor(textSecondary);
            tvCount.setPadding(Math.round(8 * density), 0, Math.round(10 * density), 0);
            row.addView(tvCount);

            TextView tvAmt = new TextView(ctx);
            tvAmt.setText(totalExp > 0.004 ? String.format(Locale.CHINA, "-%.2f", totalExp) : "0.00");
            tvAmt.setTextSize(14f);
            tvAmt.setTextColor(totalExp > 0.004 ? expColor : textPrimary);
            tvAmt.setTypeface(null, android.graphics.Typeface.BOLD);
            row.addView(tvAmt);

            vh.llTagsContainer.addView(row);

            if (i < count - 1) {
                View div = new View(ctx);
                div.setBackgroundColor(dividerColor);
                vh.llTagsContainer.addView(div, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(0.5f * density))));
            }
        }
    }

    private void bindFrequentPlacesSection(StatsPageViewHolder vh, StatsPageModel model) {
        if (!isSectionEnabled(KEY_SEC_FREQUENT_PLACES)) {
            vh.layoutFrequentPlaces.setVisibility(View.GONE);
            return;
        }
        List<PlaceStat> topPlaces = model.topPlaces;
        if (topPlaces.isEmpty()) {
            vh.layoutFrequentPlaces.setVisibility(View.GONE);
            return;
        }

        int count = topPlaces.size();
        vh.layoutFrequentPlaces.setVisibility(View.VISIBLE);
        vh.llFrequentPlacesContainer.removeAllViews();

        Context ctx = requireContext();
        float density = getResources().getDisplayMetrics().density;
        int primaryColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.app_blue);
        int textPrimary = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.text_primary);
        int textSecondary = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.text_secondary);
        int expenseGreen = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.expense_green);
        int dividerColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.divider);

        for (int i = 0; i < count; i++) {
            PlaceStat ps = topPlaces.get(i);
            String place = ps.name;
            int visits = ps.count;
            double total = ps.total;
            double avg = visits > 0 ? total / visits : 0.0;

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(0, Math.round(9f * density), 0, Math.round(9f * density));

            // 次数小圆标
            TextView tvBadge = new TextView(ctx);
            int badgeSize = Math.round(22f * density);
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(badgeSize, badgeSize);
            badgeLp.setMarginEnd(Math.round(10f * density));
            tvBadge.setLayoutParams(badgeLp);
            tvBadge.setGravity(android.view.Gravity.CENTER);
            tvBadge.setText(String.valueOf(i + 1));
            tvBadge.setTextSize(11f);
            tvBadge.setTypeface(null, android.graphics.Typeface.BOLD);
            android.graphics.drawable.GradientDrawable badgeBg = new android.graphics.drawable.GradientDrawable();
            badgeBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            badgeBg.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(primaryColor, i == 0 ? 220 : (i == 1 ? 150 : 90)));
            tvBadge.setBackground(badgeBg);
            tvBadge.setTextColor(i <= 1 ? Color.WHITE : textPrimary);
            row.addView(tvBadge);

            // 中间商户名 + 消费次数与均单
            LinearLayout mid = new LinearLayout(ctx);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvPlace = new TextView(ctx);
            tvPlace.setText(place);
            tvPlace.setTextSize(14f);
            tvPlace.setTypeface(null, android.graphics.Typeface.BOLD);
            tvPlace.setTextColor(textPrimary);
            tvPlace.setSingleLine(true);
            tvPlace.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mid.addView(tvPlace);

            TextView tvMeta = new TextView(ctx);
            tvMeta.setText(String.format(Locale.CHINA, "消费 %d 次 · 均单 %.2f 元", visits, avg));
            tvMeta.setTextSize(11.5f);
            tvMeta.setTextColor(textSecondary);
            tvMeta.setSingleLine(true);
            mid.addView(tvMeta);
            row.addView(mid);

            // 右侧累计金额
            TextView tvTotal = new TextView(ctx);
            tvTotal.setText(String.format(Locale.CHINA, "-%.2f", total));
            tvTotal.setTextSize(15f);
            tvTotal.setTypeface(null, android.graphics.Typeface.BOLD);
            tvTotal.setTextColor(expenseGreen);
            tvTotal.setPadding(Math.round(8f * density), 0, 0, 0);
            row.addView(tvTotal);

            vh.llFrequentPlacesContainer.addView(row);

            if (i < count - 1) {
                View div = new View(ctx);
                div.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
                div.setBackgroundColor(dividerColor);
                div.setAlpha(0.45f);
                vh.llFrequentPlacesContainer.addView(div);
            }
        }
    }

    private void bindHabitsSection(StatsPageViewHolder vh, StatsPageModel model) {
        if (!isSectionEnabled(KEY_SEC_HABITS)) {
            vh.layoutHabits.setVisibility(View.GONE);
            return;
        }
        double totalExpense = model.habitTotalExpense;
        if (totalExpense <= 0.001) {
            vh.layoutHabits.setVisibility(View.GONE);
            return;
        }

        vh.layoutHabits.setVisibility(View.VISIBLE);
        Context ctx = requireContext();

        if (model.mode == 0) {
            // 年视图：GitHub 贡献格子风格 365 天年度消费热力图
            vh.tvHabitsTitle.setText("年度消费热力图");
            vh.yearHeatmapView.setVisibility(View.VISIBLE);
            vh.tvHeatmapSummary.setVisibility(View.VISIBLE);
            vh.llTimeSlotsContainer.setVisibility(View.GONE);
            vh.tvHabitsInsight.setVisibility(View.GONE);

            Map<LocalDate, Double> dailyMap = model.yearDailyMap;
            double maxDay = model.yearMaxDay;
            vh.yearHeatmapView.setYearData(model.periodDate.getYear(), dailyMap);
            vh.tvHeatmapSummary.setText(String.format(Locale.CHINA,
                    "全年有消费记录 %d 天 · 单日最高 %.2f 元", dailyMap.size(), maxDay));
        } else {
            // 月 / 周视图：消费时段分布（早 / 午 / 晚 / 深夜）
            vh.tvHabitsTitle.setText("消费时段分布");
            vh.yearHeatmapView.setVisibility(View.GONE);
            vh.tvHeatmapSummary.setVisibility(View.GONE);
            vh.llTimeSlotsContainer.setVisibility(View.VISIBLE);
            vh.tvHabitsInsight.setVisibility(View.VISIBLE);

            double[] slotSums = model.slotSums;
            int[] slotCounts = model.slotCounts;
            final String[] slotNames = {"早晨 (05-11)", "午间 (11-15)", "晚间 (15-22)", "深夜 (22-05)"};

            vh.llTimeSlotsContainer.removeAllViews();
            float density = getResources().getDisplayMetrics().density;
            int accent = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.app_blue);
            int textPrimary = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.text_primary);
            int textSecondary = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.text_secondary);
            int trackBgColor = androidx.core.graphics.ColorUtils.setAlphaComponent(accent, 34);

            int peakIdx = 0;
            for (int i = 1; i < 4; i++) {
                if (slotSums[i] > slotSums[peakIdx]) peakIdx = i;
            }

            for (int i = 0; i < 4; i++) {
                double pct = (slotSums[i] / totalExpense) * 100.0;
                LinearLayout item = new LinearLayout(ctx);
                item.setOrientation(LinearLayout.VERTICAL);
                if (i > 0) {
                    LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    itemLp.topMargin = Math.round(10f * density);
                    item.setLayoutParams(itemLp);
                }

                LinearLayout header = new LinearLayout(ctx);
                header.setOrientation(LinearLayout.HORIZONTAL);
                TextView tvName = new TextView(ctx);
                tvName.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                tvName.setText(slotNames[i]);
                tvName.setTextSize(13f);
                tvName.setTextColor(textPrimary);
                header.addView(tvName);

                TextView tvVal = new TextView(ctx);
                tvVal.setText(String.format(Locale.CHINA, "%.2f 元 (%.1f%%)", slotSums[i], pct));
                tvVal.setTextSize(12f);
                tvVal.setTextColor(textSecondary);
                header.addView(tvVal);
                item.addView(header);

                // 横向圆角进度条
                LinearLayout barTrack = new LinearLayout(ctx);
                LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.round(7f * density));
                trackLp.topMargin = Math.round(5f * density);
                barTrack.setLayoutParams(trackLp);
                android.graphics.drawable.GradientDrawable trackBg = new android.graphics.drawable.GradientDrawable();
                trackBg.setCornerRadius(4f * density);
                trackBg.setColor(trackBgColor);
                barTrack.setBackground(trackBg);

                float fillWeight = Math.max(0.001f, (float) (pct / 100.0));
                View fill = new View(ctx);
                fill.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, fillWeight));
                android.graphics.drawable.GradientDrawable fillBg = new android.graphics.drawable.GradientDrawable();
                fillBg.setCornerRadius(4f * density);
                fillBg.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(accent, i == peakIdx ? 240 : 150));
                fill.setBackground(fillBg);
                barTrack.addView(fill);

                if (fillWeight < 1f) {
                    View rem = new View(ctx);
                    rem.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f - fillWeight));
                    barTrack.addView(rem);
                }
                item.addView(barTrack);
                vh.llTimeSlotsContainer.addView(item);
            }

            double peakPct = (slotSums[peakIdx] / totalExpense) * 100.0;
            vh.tvHabitsInsight.setText(String.format(Locale.CHINA,
                    "%s消费最集中，共 %d 笔，占总支出的 %.1f%%",
                    slotNames[peakIdx].substring(0, 2), slotCounts[peakIdx], peakPct));
        }
    }

    final class StatsPageViewHolder extends RecyclerView.ViewHolder {
        final androidx.core.widget.NestedScrollView nsvPage;
        final View cardStatsEmpty;
        final TextView tvEmpty;
        final LinearLayout layoutOverview;
        final LinearLayout cardOverview;
        final TextView tvStatsAmortizeToggle;
        final TextView tvOverviewExpense;
        final TextView tvOverviewExpenseMom;
        final TextView tvOverviewIncome;
        final TextView tvOverviewIncomeMom;
        final TextView tvOverviewBalance;
        final TextView tvOverviewDailyAvg;
        final LinearLayout layoutTrend;
        final LinearLayout layoutExpense;
        final LinearLayout layoutTopExpenses;
        final LinearLayout cardTopExpenses;
        final LinearLayout llTopExpensesContainer;
        final TextView tvTopExpensesTitle;
        final LinearLayout layoutFrequentPlaces;
        final LinearLayout cardFrequentPlaces;
        final LinearLayout llFrequentPlacesContainer;
        final TextView tvFrequentPlacesTitle;
        final LinearLayout layoutTags;
        final LinearLayout cardTags;
        final LinearLayout llTagsContainer;
        final TextView tvTagsTitle;
        final LinearLayout layoutHabits;
        final LinearLayout cardHabits;
        final TextView tvHabitsTitle;
        final YearHeatmapView yearHeatmapView;
        final TextView tvHeatmapSummary;
        final LinearLayout llTimeSlotsContainer;
        final TextView tvHabitsInsight;
        final LinearLayout layoutSummary;
        final LineChart lineChart;
        final PieChart expensePieChart;
        final PieChart incomePieChart;
        final TextView tvIncomeTitle;
        final TextView tvSummaryTitle;
        final TextView tvSummaryContent;
        final View dividerIncome;
        final TextView tvIncomeSummaryTitle;
        final TextView tvIncomeSummaryContent;
        final View dividerOvertime;
        final TextView tvOvertimeContent;
        final LinearLayout cardSummary;
        CustomMarkerView markerView;
        int appliedThemeKey = -1;
        Runnable pendingDeferredBind;
        int bindGeneration = 0;

        void cancelDeferredBind() {
            bindGeneration++;
            if (pendingDeferredBind != null) {
                itemView.removeCallbacks(pendingDeferredBind);
                pendingDeferredBind = null;
            }
        }

        StatsPageViewHolder(@NonNull View root) {
            super(root);
            nsvPage = root.findViewById(R.id.nsv_stats_page);
            cardStatsEmpty = root.findViewById(R.id.card_stats_empty);
            tvEmpty = root.findViewById(R.id.tv_stats_empty);
            layoutOverview = root.findViewById(R.id.layout_overview_section);
            cardOverview = root.findViewById(R.id.card_overview);
            tvStatsAmortizeToggle = root.findViewById(R.id.tv_stats_amortize_toggle);
            tvOverviewExpense = root.findViewById(R.id.tv_overview_expense);
            tvOverviewExpenseMom = root.findViewById(R.id.tv_overview_expense_mom);
            tvOverviewIncome = root.findViewById(R.id.tv_overview_income);
            tvOverviewIncomeMom = root.findViewById(R.id.tv_overview_income_mom);
            tvOverviewBalance = root.findViewById(R.id.tv_overview_balance);
            tvOverviewDailyAvg = root.findViewById(R.id.tv_overview_daily_avg);
            layoutTrend = root.findViewById(R.id.layout_trend_section);
            layoutExpense = root.findViewById(R.id.layout_expense_section);
            layoutTopExpenses = root.findViewById(R.id.layout_top_expenses_section);
            cardTopExpenses = root.findViewById(R.id.card_top_expenses);
            llTopExpensesContainer = root.findViewById(R.id.ll_top_expenses_container);
            tvTopExpensesTitle = root.findViewById(R.id.tv_top_expenses_title);
            layoutFrequentPlaces = root.findViewById(R.id.layout_frequent_places_section);
            cardFrequentPlaces = root.findViewById(R.id.card_frequent_places);
            llFrequentPlacesContainer = root.findViewById(R.id.ll_frequent_places_container);
            tvFrequentPlacesTitle = root.findViewById(R.id.tv_frequent_places_title);
            layoutTags = root.findViewById(R.id.layout_tags_section);
            cardTags = root.findViewById(R.id.card_tags);
            llTagsContainer = root.findViewById(R.id.ll_tags_container);
            tvTagsTitle = root.findViewById(R.id.tv_tags_title);
            layoutHabits = root.findViewById(R.id.layout_habits_section);
            cardHabits = root.findViewById(R.id.card_habits);
            tvHabitsTitle = root.findViewById(R.id.tv_habits_title);
            yearHeatmapView = root.findViewById(R.id.view_year_heatmap);
            tvHeatmapSummary = root.findViewById(R.id.tv_heatmap_summary);
            llTimeSlotsContainer = root.findViewById(R.id.ll_time_slots_container);
            tvHabitsInsight = root.findViewById(R.id.tv_habits_insight);
            layoutSummary = root.findViewById(R.id.layout_summary_section);
            lineChart = root.findViewById(R.id.chart_line);
            expensePieChart = root.findViewById(R.id.chart_pie);
            incomePieChart = root.findViewById(R.id.chart_pie_income);
            tvIncomeTitle = root.findViewById(R.id.tv_income_title);
            tvSummaryTitle = root.findViewById(R.id.tv_summary_title);
            tvSummaryContent = root.findViewById(R.id.tv_summary_content);
            dividerIncome = root.findViewById(R.id.divider_income);
            tvIncomeSummaryTitle = root.findViewById(R.id.tv_income_summary_title);
            tvIncomeSummaryContent = root.findViewById(R.id.tv_income_summary_content);
            dividerOvertime = root.findViewById(R.id.divider_overtime);
            tvOvertimeContent = root.findViewById(R.id.tv_overtime_content);
            cardSummary = root.findViewById(R.id.card_summary);
        }
    }

    static final class PlaceStat {
        final String name;
        final int count;
        final double total;
        PlaceStat(String name, int count, double total) {
            this.name = name;
            this.count = count;
            this.total = total;
        }
    }

    static final class TagStat {
        final String tag;
        final int count;
        final double total;
        TagStat(String tag, int count, double total) {
            this.tag = tag;
            this.count = count;
            this.total = total;
        }
    }

    /**
     * 后台线程单次遍历预聚合的不可变统计页数据模型：
     * 包含趋势图、收支饼图、总收支、大额 Top5、高频去处 Top5、场景标签 Top5、热力图/时段分布，
     * 主线程 bind 时零全量遍历、零排序、零正则清洗。
     */
    static final class StatsPageModel {
        final List<Transaction> transactions;
        final int mode;
        final LocalDate periodDate;
        final int maxX;
        final String suffix;
        final String[] customLabels;
        final Map<Integer, Double> incomeMap;
        final Map<Integer, Double> expenseMap;
        final Map<String, Double> expensePieCats;
        final Map<String, Double> incomePieCats;
        final double totalExpense;
        final double totalIncome;
        final double habitTotalExpense;
        final List<Transaction> topExpenses;
        final List<PlaceStat> topPlaces;
        final List<TagStat> topTags;
        final Map<LocalDate, Double> yearDailyMap;
        final double yearMaxDay;
        final double[] slotSums;
        final int[] slotCounts;

        StatsPageModel(
                List<Transaction> transactions,
                int mode,
                LocalDate periodDate,
                int maxX,
                String suffix,
                String[] customLabels,
                Map<Integer, Double> incomeMap,
                Map<Integer, Double> expenseMap,
                Map<String, Double> expensePieCats,
                Map<String, Double> incomePieCats,
                double totalExpense,
                double totalIncome,
                double habitTotalExpense,
                List<Transaction> topExpenses,
                List<PlaceStat> topPlaces,
                List<TagStat> topTags,
                Map<LocalDate, Double> yearDailyMap,
                double yearMaxDay,
                double[] slotSums,
                int[] slotCounts
        ) {
            this.transactions = transactions;
            this.mode = mode;
            this.periodDate = periodDate;
            this.maxX = maxX;
            this.suffix = suffix;
            this.customLabels = customLabels;
            this.incomeMap = incomeMap;
            this.expenseMap = expenseMap;
            this.expensePieCats = expensePieCats;
            this.incomePieCats = incomePieCats;
            this.totalExpense = totalExpense;
            this.totalIncome = totalIncome;
            this.habitTotalExpense = habitTotalExpense;
            this.topExpenses = topExpenses;
            this.topPlaces = topPlaces;
            this.topTags = topTags;
            this.yearDailyMap = yearDailyMap;
            this.yearMaxDay = yearMaxDay;
            this.slotSums = slotSums;
            this.slotCounts = slotCounts;
        }
    }

    private static final android.util.LruCache<String, StatsPageModel> SHARED_STATS_PAGE_CACHE =
            new android.util.LruCache<>(36);

    private static String buildSharedStatsCacheKey(long ledgerId, boolean amortize, int mode, @NonNull LocalDate d) {
        String amortTag = (amortize && mode != 2) ? "A" : "C";
        String periodTag;
        if (mode == 0) {
            periodTag = "Y_" + d.getYear();
        } else if (mode == 2) {
            LocalDate mon = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            periodTag = "W_" + mon.getYear() + "_" + mon.getDayOfYear();
        } else {
            periodTag = "M_" + d.getYear() + "_" + d.getMonthValue();
        }
        return ledgerId + "|" + amortTag + "|" + periodTag;
    }

    /**
     * 供首页首帧绘制完毕后的 IdleHandler 调用：在后台线程池静默预热统计模块当月缓存，
     * 用户首次点击底部「统计」Tab 时直接命中内存缓存秒出图。
     */
    public static void warmCurrentPeriodAsync(@NonNull Context context) {
        final Context appCtx = context.getApplicationContext();
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                LocalDate today = LocalDate.now();
                int defaultMode = 1; // 默认月视图
                long ledgerId = com.example.budgetapp.util.LedgerManager.getEffectiveLedgerId(appCtx);
                String key = buildSharedStatsCacheKey(ledgerId, false, defaultMode, today);
                synchronized (SHARED_STATS_PAGE_CACHE) {
                    if (SHARED_STATS_PAGE_CACHE.get(key) != null) return;
                }
                ZoneId zone = ZoneId.systemDefault();
                long start = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli();
                long end = today.withDayOfMonth(today.lengthOfMonth()).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L;
                List<Transaction> result = com.example.budgetapp.database.AppDatabase.getDatabase(appCtx)
                        .transactionDao()
                        .getFilteredTransactionsByLedgerSync(start, end, null, null, null, null, null, ledgerId);
                List<Transaction> safe = result != null ? result : Collections.emptyList();
                StatsPageModel model = computeStatsPageModel(defaultMode, today, safe);
                synchronized (SHARED_STATS_PAGE_CACHE) {
                    if (SHARED_STATS_PAGE_CACHE.get(key) == null) {
                        SHARED_STATS_PAGE_CACHE.put(key, model);
                    }
                }
            } catch (Exception ignored) {
            }
        });
    }

    private static StatsPageModel computeStatsPageModel(int targetMode, @NonNull LocalDate periodDate, @NonNull List<Transaction> rawTx) {
        List<Transaction> safeTx = Collections.unmodifiableList(new ArrayList<>(rawTx));
        ZoneId zone = ZoneId.systemDefault();

        int maxX;
        String suffix;
        String[] customLabels;
        int targetYear = periodDate.getYear();
        int targetMonth = periodDate.getMonthValue();
        LocalDate startOfWeek = null;
        LocalDate endOfWeek = null;
        if (targetMode == 0) {
            maxX = 12;
            suffix = "月";
            customLabels = null;
        } else if (targetMode == 1) {
            maxX = periodDate.lengthOfMonth();
            suffix = "日";
            customLabels = null;
        } else {
            maxX = 7;
            suffix = "";
            customLabels = new String[]{"", "周一", "周二", "周三", "周四", "周五", "周六", "周日"};
            startOfWeek = periodDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            endOfWeek = periodDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
        }

        Map<Integer, Double> incomeMap = new HashMap<>();
        Map<Integer, Double> expenseMap = new HashMap<>();
        Map<String, Double> expensePieCats = new HashMap<>();
        Map<String, Double> incomePieCats = new HashMap<>();

        double totalExpense = 0.0;
        double totalIncome = 0.0;
        double habitTotalExpense = 0.0;

        List<Transaction> expenseList = new ArrayList<>();
        Map<String, int[]> placeCountMap = new HashMap<>();
        Map<String, Double> placeSumMap = new HashMap<>();
        Map<String, int[]> tagCountMap = new HashMap<>();
        Map<String, Double> tagSumMap = new HashMap<>();
        Map<LocalDate, Double> yearDailyMap = targetMode == 0 ? new HashMap<>() : Collections.emptyMap();
        double yearMaxDay = 0.0;
        double[] slotSums = new double[4];
        int[] slotCounts = new int[4];

        for (Transaction t : safeTx) {
            java.time.ZonedDateTime zdt = Instant.ofEpochMilli(t.date).atZone(zone);
            LocalDate d = zdt.toLocalDate();

            int idx = -1;
            if (targetMode == 0) {
                if (d.getYear() == targetYear) idx = d.getMonthValue();
            } else if (targetMode == 1) {
                if (d.getYear() == targetYear && d.getMonthValue() == targetMonth) idx = d.getDayOfMonth();
            } else {
                if (!d.isBefore(startOfWeek) && !d.isAfter(endOfWeek)) idx = d.getDayOfWeek().getValue();
            }

            if (t.type == 1) {
                if (!"加班".equals(t.category)) {
                    totalIncome += t.amount;
                    if (idx != -1) {
                        incomeMap.put(idx, incomeMap.getOrDefault(idx, 0.0) + t.amount);
                        incomePieCats.put(t.category, incomePieCats.getOrDefault(t.category, 0.0) + t.amount);
                    }
                }
            } else if (t.type == 0) {
                double eff = t.getEffectiveAmount();
                totalExpense += eff;
                if (idx != -1) {
                    expenseMap.put(idx, expenseMap.getOrDefault(idx, 0.0) + eff);
                    expensePieCats.put(t.category, expensePieCats.getOrDefault(t.category, 0.0) + eff);
                }
                if (eff > 0.004) {
                    habitTotalExpense += eff;
                    expenseList.add(t);

                    String place = extractMerchantName(t);
                    if (!place.isEmpty()) {
                        int[] cnt = placeCountMap.get(place);
                        if (cnt == null) {
                            placeCountMap.put(place, new int[]{1});
                            placeSumMap.put(place, eff);
                        } else {
                            cnt[0]++;
                            placeSumMap.put(place, placeSumMap.getOrDefault(place, 0.0) + eff);
                        }
                    }

                    if (targetMode == 0) {
                        double next = yearDailyMap.getOrDefault(d, 0.0) + eff;
                        yearDailyMap.put(d, next);
                        if (next > yearMaxDay) yearMaxDay = next;
                    } else {
                        int hour = zdt.getHour();
                        int sIdx;
                        if (hour >= 5 && hour < 11) sIdx = 0;
                        else if (hour >= 11 && hour < 15) sIdx = 1;
                        else if (hour >= 15 && hour < 22) sIdx = 2;
                        else sIdx = 3;
                        slotSums[sIdx] += eff;
                        slotCounts[sIdx]++;
                    }
                }
            }

            if (t.hasTags()) {
                List<String> tagList = com.example.budgetapp.util.TagManager.parseTags(t.tags);
                if (!tagList.isEmpty()) {
                    double contribution = (t.type == 0) ? t.getEffectiveAmount() : 0.0;
                    for (String tag : tagList) {
                        int[] cnt = tagCountMap.get(tag);
                        if (cnt == null) {
                            tagCountMap.put(tag, new int[]{1});
                            tagSumMap.put(tag, contribution);
                        } else {
                            cnt[0]++;
                            tagSumMap.put(tag, tagSumMap.getOrDefault(tag, 0.0) + contribution);
                        }
                    }
                }
            }
        }

        Collections.sort(expenseList, (a, b) -> Double.compare(b.getEffectiveAmount(), a.getEffectiveAmount()));
        List<Transaction> topExpenses = expenseList.size() > 5
                ? new ArrayList<>(expenseList.subList(0, 5))
                : expenseList;

        List<String> placeKeys = new ArrayList<>(placeCountMap.keySet());
        Collections.sort(placeKeys, (a, b) -> {
            int cmp = Integer.compare(placeCountMap.get(b)[0], placeCountMap.get(a)[0]);
            if (cmp != 0) return cmp;
            return Double.compare(placeSumMap.getOrDefault(b, 0.0), placeSumMap.getOrDefault(a, 0.0));
        });
        List<PlaceStat> topPlaces = new ArrayList<>(Math.min(5, placeKeys.size()));
        for (int i = 0; i < Math.min(5, placeKeys.size()); i++) {
            String p = placeKeys.get(i);
            topPlaces.add(new PlaceStat(p, placeCountMap.get(p)[0], placeSumMap.getOrDefault(p, 0.0)));
        }

        List<String> tagKeys = new ArrayList<>(tagCountMap.keySet());
        Collections.sort(tagKeys, (a, b) -> {
            int cmp = Double.compare(tagSumMap.getOrDefault(b, 0.0), tagSumMap.getOrDefault(a, 0.0));
            if (cmp != 0) return cmp;
            return Integer.compare(tagCountMap.get(b)[0], tagCountMap.get(a)[0]);
        });
        List<TagStat> topTags = new ArrayList<>(Math.min(5, tagKeys.size()));
        for (int i = 0; i < Math.min(5, tagKeys.size()); i++) {
            String tg = tagKeys.get(i);
            topTags.add(new TagStat(tg, tagCountMap.get(tg)[0], tagSumMap.getOrDefault(tg, 0.0)));
        }

        return new StatsPageModel(
                safeTx, targetMode, periodDate, maxX, suffix, customLabels,
                incomeMap, expenseMap, expensePieCats, incomePieCats,
                totalExpense, totalIncome, habitTotalExpense,
                topExpenses, topPlaces, topTags,
                yearDailyMap, yearMaxDay, slotSums, slotCounts
        );
    }

    public final class StatsPeriodPagerAdapter extends RecyclerView.Adapter<StatsPageViewHolder> {
        static final int CENTER_POSITION = 5000;
        static final int TOTAL_PAGES = 10000;

        private final Context appContext;
        private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        private final java.util.concurrent.ExecutorService prefetchExecutor = java.util.concurrent.Executors.newSingleThreadExecutor();
        // 共享按 (ledgerId, amortize, mode, periodKey) 分桶的 LRU 缓存：支持首页空闲预热 + 切换年/月/周零清空
        private final android.util.LruCache<String, StatsPageModel> pageCache = SHARED_STATS_PAGE_CACHE;
        private final Set<String> inFlightKeys = Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
        private final Set<StatsPageViewHolder> attachedHolders = new java.util.HashSet<>();
        private Runnable pendingNeighborPrefetch;
        private volatile int cacheGeneration = 0;

        private int mode;
        private LocalDate anchorDate;
        private int bottomClearancePx = 0;

        StatsPeriodPagerAdapter(@NonNull Context context, int initialMode, @NonNull LocalDate initialDate) {
            this.appContext = context.getApplicationContext();
            this.mode = initialMode;
            this.anchorDate = initialDate;
            setHasStableIds(true);
        }

        public void setBottomClearancePx(int px) {
            if (this.bottomClearancePx == px) return;
            this.bottomClearancePx = px;
            for (StatsPageViewHolder h : attachedHolders) {
                h.nsvPage.setPadding(0, 0, 0, bottomClearancePx);
            }
        }

        @Override
        public int getItemCount() {
            return TOTAL_PAGES;
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        LocalDate getDateForPosition(int position) {
            int offset = position - CENTER_POSITION;
            if (mode == 0) return anchorDate.plusYears(offset);
            if (mode == 1) return anchorDate.plusMonths(offset);
            return anchorDate.plusWeeks(offset);
        }

        private String buildCacheKey(int position) {
            long ledgerId = com.example.budgetapp.util.LedgerManager.getEffectiveLedgerId(appContext);
            return buildSharedStatsCacheKey(ledgerId, isAmortizeViewEnabled, mode, getDateForPosition(position));
        }

        long[] getTimeRangeForPosition(int position) {
            LocalDate d = getDateForPosition(position);
            ZoneId zone = ZoneId.systemDefault();
            LocalDate startDate;
            LocalDate endDate;
            if (mode == 0) {
                startDate = LocalDate.of(d.getYear(), 1, 1);
                endDate = LocalDate.of(d.getYear(), 12, 31);
            } else if (mode == 1) {
                startDate = d.withDayOfMonth(1);
                endDate = d.withDayOfMonth(d.lengthOfMonth());
            } else {
                startDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                endDate = d.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
            }
            return new long[]{
                    startDate.atStartOfDay(zone).toInstant().toEpochMilli(),
                    endDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
            };
        }

        /**
         * 切换年/月/周或跳日期时更新锚点：
         * - 保留按 (mode, periodKey) 分桶的 LRU 缓存（来回切换直接命中）
         * - 不调用 notifyDataSetChanged() 重建整棵 MPAndroidChart View 树，而是直接定向重绑已挂载的 ViewHolder
         */
        void resetConfig(int newMode, @NonNull LocalDate newAnchorDate) {
            cancelNeighborPrefetch();
            this.mode = newMode;
            this.anchorDate = newAnchorDate;
            rebindAttachedHolders(true);
            prefetchAround(CENTER_POSITION);
        }

        StatsPageModel getCachedPageModel(int position) {
            String key = buildCacheKey(position);
            synchronized (pageCache) {
                return pageCache.get(key);
            }
        }

        List<Transaction> getCachedPageData(int position) {
            StatsPageModel m = getCachedPageModel(position);
            return m != null ? m.transactions : null;
        }

        void onCurrentPageLiveUpdated(int position, @NonNull List<Transaction> newList) {
            final String key = buildCacheKey(position);
            StatsPageModel existing;
            synchronized (pageCache) {
                existing = pageCache.get(key);
            }
            if (existing != null && sameList(existing.transactions, newList)) {
                return;
            }
            // 仅当该周期原本已有缓存且内容发生实质变化（增删改账单）时才失效其他周期缓存；
            // 首次切换到某模式触发的 LiveData 回调不应清空其他模式的缓存！
            final boolean isRealMutation = (existing != null);
            if (isRealMutation) {
                cancelNeighborPrefetch();
            }
            final int gen = isRealMutation ? ++cacheGeneration : cacheGeneration;
            final int targetMode = mode;
            final LocalDate targetDate = getDateForPosition(position);
            final List<Transaction> snapshot = new ArrayList<>(newList);
            prefetchExecutor.execute(() -> {
                StatsPageModel model = computeStatsPageModel(targetMode, targetDate, snapshot);
                synchronized (pageCache) {
                    if (isRealMutation) {
                        pageCache.evictAll();
                    }
                    pageCache.put(key, model);
                }
                if (isRealMutation) {
                    inFlightKeys.clear();
                }
                mainHandler.post(() -> {
                    if (gen != cacheGeneration || !isAdded()) return;
                    if (key.equals(buildCacheKey(position))) {
                        rebindHolderAtPosition(position, model);
                    }
                    if (isRealMutation) {
                        prefetchAround(position);
                    }
                });
            });
        }

        private void cancelNeighborPrefetch() {
            if (pendingNeighborPrefetch != null) {
                mainHandler.removeCallbacks(pendingNeighborPrefetch);
                pendingNeighborPrefetch = null;
            }
        }

        private void rebindAttachedHolders(boolean keepCurrentOnMiss) {
            for (StatsPageViewHolder h : new ArrayList<>(attachedHolders)) {
                int pos = h.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos < TOTAL_PAGES) {
                    bindHolderInternal(h, pos, keepCurrentOnMiss);
                }
            }
        }

        private void rebindHolderAtPosition(int position, @NonNull StatsPageModel model) {
            for (StatsPageViewHolder h : attachedHolders) {
                if (h.getBindingAdapterPosition() == position) {
                    bindStatsPageViewHolder(h, position, model);
                    return;
                }
            }
        }

        private void refreshOverviewOnlyAtPosition(int position) {
            StatsPageModel model = getCachedPageModel(position);
            if (model == null) return;
            for (StatsPageViewHolder h : attachedHolders) {
                if (h.getBindingAdapterPosition() == position) {
                    bindOverviewSection(h, position, model);
                    return;
                }
            }
        }

        private boolean sameList(List<Transaction> a, List<Transaction> b) {
            if (a.size() != b.size()) return false;
            for (int i = 0; i < a.size(); i++) {
                Transaction t1 = a.get(i);
                Transaction t2 = b.get(i);
                if (t1.id != t2.id || t1.date != t2.date || Double.compare(t1.amount, t2.amount) != 0 || t1.reimburseStatus != t2.reimburseStatus || Double.compare(t1.reimbursedAmount, t2.reimbursedAmount) != 0 || !android.text.TextUtils.equals(t1.tags, t2.tags)
                        || t1.type != t2.type || !android.text.TextUtils.equals(t1.category, t2.category)) {
                    return false;
                }
            }
            return true;
        }

        void prefetchAround(int centerPos) {
            cancelNeighborPrefetch();
            // 第 1 步：立即只加载当前页（offset = 0）
            fetchPositionAsync(centerPos);
            // 第 2 步：错峰 240ms 后静默预取相邻 {-1, +1} 页，彻底告别 5 页并发查询与 ±2 年重负载
            final int scheduledGen = cacheGeneration;
            final int scheduledMode = mode;
            final LocalDate scheduledAnchor = anchorDate;
            pendingNeighborPrefetch = () -> {
                if (scheduledGen != cacheGeneration || scheduledMode != mode || !java.util.Objects.equals(scheduledAnchor, anchorDate)) {
                    return;
                }
                fetchPositionAsync(centerPos - 1);
                fetchPositionAsync(centerPos + 1);
            };
            mainHandler.postDelayed(pendingNeighborPrefetch, 240L);
        }

        private void fetchPositionAsync(final int pos) {
            if (pos < 0 || pos >= TOTAL_PAGES) return;
            final String key = buildCacheKey(pos);
            synchronized (pageCache) {
                if (pageCache.get(key) != null) return;
            }
            if (!inFlightKeys.add(key)) return;

            final int gen = cacheGeneration;
            final int targetMode = mode;
            final boolean amortize = isAmortizeViewEnabled && targetMode != 2;
            final LocalDate targetDate = getDateForPosition(pos);
            final long[] range = getTimeRangeForPosition(pos);
            prefetchExecutor.execute(() -> {
                try {
                    if (gen != cacheGeneration) return;
                    long effectiveLedgerId = com.example.budgetapp.util.LedgerManager.getEffectiveLedgerId(appContext);
                    List<Transaction> result = com.example.budgetapp.database.AppDatabase.getDatabase(appContext)
                            .transactionDao()
                            .getFilteredTransactionsByLedgerSync(range[0], range[1], null, null, null, null, null, effectiveLedgerId);
                    List<Transaction> safe = result != null ? result : Collections.emptyList();
                    if (amortize) {
                        List<Transaction> amortizedAll = com.example.budgetapp.database.AppDatabase.getDatabase(appContext)
                                .transactionDao()
                                .getAmortizedExpenseTransactionsByLedgerSync(effectiveLedgerId);
                        safe = com.example.budgetapp.util.AmortizationHelper.applyAmortizationView(
                                safe,
                                amortizedAll != null ? amortizedAll : Collections.emptyList(),
                                targetMode,
                                targetDate
                        );
                    }
                    // 在后台线程单次遍历完成全部统计板块与图表数据预聚合
                    final StatsPageModel model = computeStatsPageModel(targetMode, targetDate, safe);
                    if (gen != cacheGeneration) return;
                    synchronized (pageCache) {
                        pageCache.put(key, model);
                    }
                    mainHandler.post(() -> {
                        if (gen != cacheGeneration || !isAdded()) return;
                        if (key.equals(buildCacheKey(pos))) {
                            rebindHolderAtPosition(pos, model);
                            // 若刚加载完上一周期，仅轻量刷新下一周期概览卡片的环比涨跌（无需重画整页图表）
                            if (pos + 1 < TOTAL_PAGES) {
                                refreshOverviewOnlyAtPosition(pos + 1);
                            }
                        }
                    });
                } catch (Exception ignored) {
                } finally {
                    inFlightKeys.remove(key);
                }
            });
        }

        void shutdown() {
            cancelNeighborPrefetch();
            prefetchExecutor.shutdownNow();
        }

        @NonNull
        @Override
        public StatsPageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View pageRoot = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_stats_page, parent, false);
            com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(parent.getContext(), pageRoot);
            // applyToViewTree 会把根视图当成弹窗容器套一层大毛玻璃，这里必须清除外层底色，只保留每个独立板块各自的毛玻璃卡片
            pageRoot.setBackground(null);
            if (pageRoot instanceof ViewGroup && ((ViewGroup) pageRoot).getChildCount() > 0) {
                ((ViewGroup) pageRoot).getChildAt(0).setBackground(null);
            }

            StatsPageViewHolder vh = new StatsPageViewHolder(pageRoot);
            vh.nsvPage.setPadding(0, 0, 0, bottomClearancePx);

            // 初始化本页复用的折线图与饼图样式（仅执行一次，后续翻页零重建）
            LineChart savedLine = StatsFragment.this.lineChart;
            PieChart savedExp = StatsFragment.this.expensePieChart;
            PieChart savedInc = StatsFragment.this.incomePieChart;
            CustomMarkerView savedMarker = StatsFragment.this.markerView;

            StatsFragment.this.lineChart = vh.lineChart;
            StatsFragment.this.expensePieChart = vh.expensePieChart;
            StatsFragment.this.incomePieChart = vh.incomePieChart;
            setupLineChart();
            setupPieCharts();
            vh.markerView = StatsFragment.this.markerView;

            StatsFragment.this.lineChart = savedLine;
            StatsFragment.this.expensePieChart = savedExp;
            StatsFragment.this.incomePieChart = savedInc;
            StatsFragment.this.markerView = savedMarker;

            applyPageVisualTheme(vh);
            vh.appliedThemeKey = computeThemeKey(parent.getContext());
            return vh;
        }

        private void applyPageVisualTheme(StatsPageViewHolder vh) {
            Context ctx = vh.itemView.getContext();
            SharedPreferences prefs = ctx.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
            boolean isCustomBg = prefs.getInt("theme_mode", -1) == 3;
            boolean isMiuixCustomBg = com.example.budgetapp.util.ThemeConfig.isMiuixCustomBgActive(ctx);
            if (isMiuixCustomBg || isCustomBg) {
                applyGlassOrSolidBackground(vh.cardStatsEmpty, isCustomBg, false);
            } else if (vh.cardStatsEmpty != null) {
                // 默认主题下与记账模块「当日暂无账单」统一：无背景卡片，仅居中提示文案
                vh.cardStatsEmpty.setBackground(null);
                vh.cardStatsEmpty.setPadding(0, 0, 0, 0);
            }
            applyGlassOrSolidBackground(vh.cardOverview, isCustomBg, false);
            applyGlassOrSolidBackground(vh.lineChart, isCustomBg, true);
            applyGlassOrSolidBackground(vh.expensePieChart, isCustomBg, true);
            applyGlassOrSolidBackground(vh.incomePieChart, isCustomBg, true);
            applyGlassOrSolidBackground(vh.cardTopExpenses, isCustomBg, false);
            applyGlassOrSolidBackground(vh.cardFrequentPlaces, isCustomBg, false);
            applyGlassOrSolidBackground(vh.cardTags, isCustomBg, false);
            applyGlassOrSolidBackground(vh.cardHabits, isCustomBg, false);
            applyGlassOrSolidBackground(vh.cardSummary, isCustomBg, false);

            if (com.example.budgetapp.util.ThemeConfig.isMiuixCustomBgActive(ctx)) {
                boolean useLightBare = com.example.budgetapp.miuix.MiuixWallpaperGlass.shouldUseLightBareText(ctx);
                int bareColor = useLightBare ? Color.WHITE : 0xFF1A1A1A;
                int bareMuted = useLightBare ? 0xCCFFFFFF : 0xB3000000;
                TextView tvTrend = vh.itemView.findViewById(R.id.tv_trend_title);
                TextView tvExp = vh.itemView.findViewById(R.id.tv_expense_title);
                TextView tvSumSec = vh.itemView.findViewById(R.id.tv_summary_section_title);
                if (tvTrend != null) tvTrend.setTextColor(bareColor);
                if (tvExp != null) tvExp.setTextColor(bareColor);
                if (vh.tvIncomeTitle != null) vh.tvIncomeTitle.setTextColor(bareColor);
                if (vh.tvTopExpensesTitle != null) vh.tvTopExpensesTitle.setTextColor(bareColor);
                if (vh.tvFrequentPlacesTitle != null) vh.tvFrequentPlacesTitle.setTextColor(bareColor);
                if (vh.tvTagsTitle != null) vh.tvTagsTitle.setTextColor(bareColor);
                if (vh.tvHabitsTitle != null) vh.tvHabitsTitle.setTextColor(bareColor);
                if (tvSumSec != null) tvSumSec.setTextColor(bareColor);
                vh.tvEmpty.setTextColor(com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(ctx, R.color.text_secondary));
            }
        }

        private int computeThemeKey(Context ctx) {
            SharedPreferences prefs = ctx.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
            int legacyMode = prefs.getInt("theme_mode", -1);
            boolean miuixCustomBg = com.example.budgetapp.util.ThemeConfig.isMiuixCustomBgActive(ctx);
            boolean dark = com.example.budgetapp.util.ThemeConfig.isMiuixEffectiveDark(ctx);
            return (legacyMode * 7) + (miuixCustomBg ? 2 : 0) + (dark ? 1 : 0);
        }

        @Override
        public void onViewAttachedToWindow(@NonNull StatsPageViewHolder holder) {
            super.onViewAttachedToWindow(holder);
            attachedHolders.add(holder);
        }

        @Override
        public void onViewDetachedFromWindow(@NonNull StatsPageViewHolder holder) {
            holder.cancelDeferredBind();
            attachedHolders.remove(holder);
            super.onViewDetachedFromWindow(holder);
        }

        @Override
        public void onBindViewHolder(@NonNull StatsPageViewHolder holder, int position) {
            bindHolderInternal(holder, position, false);
        }

        private void bindHolderInternal(@NonNull StatsPageViewHolder holder, int position, boolean keepCurrentOnMiss) {
            if (holder.nsvPage.getPaddingBottom() != bottomClearancePx) {
                holder.nsvPage.setPadding(0, 0, 0, bottomClearancePx);
            }
            int themeKey = computeThemeKey(holder.itemView.getContext());
            if (holder.appliedThemeKey != themeKey) {
                applyPageVisualTheme(holder);
                holder.appliedThemeKey = themeKey;
            }

            StatsPageModel cached = getCachedPageModel(position);
            if (cached == null) {
                if (!keepCurrentOnMiss) {
                    holder.layoutOverview.setVisibility(View.GONE);
                    holder.layoutTrend.setVisibility(View.GONE);
                    holder.layoutExpense.setVisibility(View.GONE);
                    holder.tvIncomeTitle.setVisibility(View.GONE);
                    holder.incomePieChart.setVisibility(View.GONE);
                    holder.layoutTopExpenses.setVisibility(View.GONE);
                    holder.layoutFrequentPlaces.setVisibility(View.GONE);
                    if (holder.layoutTags != null) holder.layoutTags.setVisibility(View.GONE);
                    holder.layoutHabits.setVisibility(View.GONE);
                    holder.layoutSummary.setVisibility(View.GONE);
                    holder.cardStatsEmpty.setVisibility(View.GONE);
                }
                fetchPositionAsync(position);
            } else {
                bindStatsPageViewHolder(holder, position, cached);
            }
        }
    }

    // 【修改】动态控制卡片背景，并增加内边距 (Padding) 的处理
    private void applyGlassOrSolidBackground(View targetView, boolean isCustomBg, boolean isChart) {
        if (targetView == null) return;

        // 将 16dp 转换为像素 (px)
        int padding16 = (int) android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_DIP, 16, getResources().getDisplayMetrics());

        if (com.example.budgetapp.util.ThemeConfig.isMiuixCustomBgActive(requireContext())) {
            com.example.budgetapp.miuix.MiuixViewStyler.Palette palette =
                    com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(requireContext());
            targetView.setBackground(
                    com.example.budgetapp.miuix.MiuixWallpaperGlass.createUniformGlassDrawable(
                            targetView, palette, 16f, true, null
                    )
            );
            if (isChart) {
                targetView.setPadding(padding16, padding16, padding16, padding16);
            }
            return;
        }

        if (isCustomBg) {
            // 生成 16dp 圆角、90%透明度的浅灰背景
            android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
            shape.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
            float radius = android.util.TypedValue.applyDimension(
                    android.util.TypedValue.COMPLEX_UNIT_DIP, 16, getResources().getDisplayMetrics());
            shape.setCornerRadius(radius);

            int lightGray = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.white);
            shape.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(lightGray, 230));

            targetView.setBackground(shape);

            // 🌟 【新增】：开启背景时，给图表和总结卡片都加上 16dp 的内边距
            targetView.setPadding(padding16, padding16, padding16, padding16);

        } else {
            // ================= 恢复普通模式 =================
            if (isChart) {
                // 如果是图表，普通模式下清除背景（保持透明）
                targetView.setBackground(null);

                // 🌟 【新增】：清除背景的同时移除内边距，让图表恢复原本撑满的尺寸
                targetView.setPadding(0, 0, 0, 0);
            } else {
                // 如果是总结卡片，普通模式下恢复默认的 assets_field
                targetView.setBackgroundResource(R.drawable.assets_field);

                // 🌟 【新增】：总结卡片在普通模式下原本就需要 16dp 的内边距
                targetView.setPadding(padding16, padding16, padding16, padding16);
            }
        }
    }

    private void applyThemeBackground() {
        View view = getView();
        if (view == null) return;

        SharedPreferences prefs = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        TextView tvTopTitle = view.findViewById(R.id.tv_top_title);

        if (prefs.getInt("theme_mode", -1) == 3) {
            view.setBackgroundColor(Color.TRANSPARENT);
            if (tvTopTitle != null) tvTopTitle.setBackgroundColor(Color.TRANSPARENT);
        } else {
            view.setBackgroundResource(R.color.bar_background);
            if (tvTopTitle != null) tvTopTitle.setBackgroundResource(R.color.bar_background);
        }
    }

}
