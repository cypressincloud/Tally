package com.example.budgetapp.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.documentfile.provider.DocumentFile;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.budgetapp.R;
import com.example.budgetapp.MainActivity;
import com.example.budgetapp.ai.AiConfig;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.viewmodel.FinanceViewModel;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.text.SimpleDateFormat;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import android.widget.NumberPicker;
import android.text.Editable;
import com.google.android.material.bottomsheet.BottomSheetDialog;

public class DetailsFragment extends Fragment {

    private FinanceViewModel viewModel;
    private com.google.android.material.appbar.AppBarLayout appBarDetails;
    private androidx.viewpager2.widget.ViewPager2 vpDetailsPages;
    private DetailsPeriodPagerAdapter pagerAdapter;
    private TextView tvTopTitle;
    private TextView tvStatisticsSummary;
    private View detailsHeaderView;
    private boolean isTopBarCollapsed = false;
    private List<Transaction> allTransactions = new ArrayList<>();
    private List<AssetAccount> assetList = new ArrayList<>();
    private TextView tvDateRange;

    // 🌟 修改点：使用常规的 List 替代 PagingData
    private androidx.lifecycle.LiveData<List<Transaction>> currentFilteredDataLive;

    private GestureDetector gestureDetector;
    private LocalDate selectedDate = LocalDate.now();
    private int currentMode = 1; // 0:年, 1:月, 2:周
    
    // 手势处理相关变量（参考统计模块）
    private float touchStartX, touchStartY;
    private boolean isDirectionLocked = false;
    private boolean isHorizontalSwipe = false;
    private int touchSlop;
    private boolean hasHorizontalSwipeOccurred = false; // 标记是否发生了横向滑动

    private static final String PREFS_NAME = "details_prefs";
    private static final String KEY_TIME_MODE = "time_mode";

    private final SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
    private final SimpleDateFormat displayDateFormat = new SimpleDateFormat("MM月dd日 EEEE", Locale.getDefault());

    // FAB 滚动隐藏相关
    private FloatingActionButton btnQuickRecord;
    private FabScrollListener fabScrollListener;
    private FabGestureListener fabGestureListener;
    private boolean isFabVisible = true;
    private boolean isFabAnimating = false;
    
    // 快捷按钮相关（照搬自RecordFragment）
    private AlertDialog currentDetailDialog;
    private TextView currentDetailSummaryTextView;
    private TransactionListAdapter currentDetailAdapter;
    private List<AssetAccount> cachedAssets = new ArrayList<>();
    private AssistantConfig assistantConfig;

    // 参考统计模块的手势处理实现（优化方向锁定，防止冲突）
    private void setupFollowHandSwipe(ViewGroup scrollView) {
        touchSlop = android.view.ViewConfiguration.get(requireContext()).getScaledTouchSlop();
        gestureDetector = new GestureDetector(requireContext(), new SwipeGestureListener());

        scrollView.setOnTouchListener((v, event) -> {
            gestureDetector.onTouchEvent(event);
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    touchStartX = event.getX();
                    touchStartY = event.getY();
                    isDirectionLocked = false;
                    isHorizontalSwipe = false;
                    hasHorizontalSwipeOccurred = false; // 重置标志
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
                                hasHorizontalSwipeOccurred = true; // 标记发生了横向滑动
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
                    // 延迟重置标志，确保点击事件能检查到
                    scrollView.postDelayed(() -> hasHorizontalSwipeOccurred = false, 100);
                    break;
            }
            return isDirectionLocked && isHorizontalSwipe; // 横向滑动时拦截事件
        });

        // 列表横向滑动已交由 ViewPager2 原生处理
    }

    // 参考统计模块的滑动手势监听器（降低阈值提高灵敏度）
    private class SwipeGestureListener extends GestureDetector.SimpleOnGestureListener {
        private static final int SWIPE_THRESHOLD = 80;  // 降低距离阈值（原140）
        private static final int SWIPE_VELOCITY_THRESHOLD = 100;  // 降低速度阈值（原200）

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
                    if (diffX > 0) changeDate(-1, -1);
                    else changeDate(1, 1);
                    return true;
                }
            }
            return false;
        }
    }

    private void finishSwipeAnimation(int offset) {
        changeDate(offset, offset);
    }

    private static class FilterCriteria {
        Float minAmount, maxAmount;
        String category, assetName;
        Integer type;
        Integer reimburseFilter; // null=全部, 1=仅待报销, 2=已抵扣/已报销
        String tagFilter; // null/empty=不限, 非空=按 #场景标签 筛选
        Long startTime, endTime; // 添加时间筛选字段
        void clear() {
            minAmount = null;
            maxAmount = null;
            category = null;
            assetName = null;
            type = null;
            reimburseFilter = null;
            tagFilter = null;
            startTime = null;
            endTime = null;
        }
    }
    private final FilterCriteria currentFilter = new FilterCriteria();
    private com.example.budgetapp.miuix.details.MiuixDetailsPage miuixDetailsPage;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
            viewModel = new ViewModelProvider(requireActivity()).get(FinanceViewModel.class);
            miuixDetailsPage = new com.example.budgetapp.miuix.details.MiuixDetailsPage(requireActivity(), viewModel);
            return miuixDetailsPage.getView();
        }
        View view = inflater.inflate(R.layout.fragment_details, container, false);

        tvTopTitle = view.findViewById(R.id.tv_top_title);
        appBarDetails = view.findViewById(R.id.appbar_details);
        vpDetailsPages = view.findViewById(R.id.vp_details_pages);
        detailsHeaderView = view.findViewById(R.id.details_controls_header);

        tvDateRange = view.findViewById(R.id.tv_current_date_range);

        tvDateRange.setOnClickListener(v -> {
            com.example.budgetapp.util.HapticUtils.tap(v, com.example.budgetapp.util.HapticUtils.Scope.CALENDAR);
            showCustomDatePicker();
        });

        RadioGroup rgTimeMode = view.findViewById(R.id.rg_time_mode);
        ImageButton btnPrev = view.findViewById(R.id.btn_prev);
        ImageButton btnNext = view.findViewById(R.id.btn_next);
        ImageButton btnFilter = view.findViewById(R.id.btn_filter);

        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        currentMode = prefs.getInt(KEY_TIME_MODE, 1);
        if (currentMode == 0) rgTimeMode.check(R.id.rb_year);
        else if (currentMode == 2) rgTimeMode.check(R.id.rb_week);
        else rgTimeMode.check(R.id.rb_month);

        rgTimeMode.setOnCheckedChangeListener((group, checkedId) -> {
            int newMode = currentMode;
            if (checkedId == R.id.rb_year) newMode = 0;
            else if (checkedId == R.id.rb_month) newMode = 1;
            else if (checkedId == R.id.rb_week) newMode = 2;
            if (newMode == currentMode && pagerAdapter != null) return;
            currentMode = newMode;
            prefs.edit().putInt(KEY_TIME_MODE, currentMode).apply();
            updateDateRangeDisplay();
            // 与 MiuixSlidingTabRow 胶囊滑块动画错峰，避免第 0 帧掉帧
            if (pendingModeSwitchRunnable != null && vpDetailsPages != null) {
                vpDetailsPages.removeCallbacks(pendingModeSwitchRunnable);
            }
            pendingModeSwitchRunnable = () -> {
                pendingModeSwitchRunnable = null;
                if (!isAdded()) return;
                processAndDisplayData(0);
            };
            if (vpDetailsPages != null) {
                vpDetailsPages.postDelayed(pendingModeSwitchRunnable, 120L);
            } else {
                pendingModeSwitchRunnable.run();
            }
        });

        btnPrev.setOnClickListener(v -> changeDate(-1, -1));
        btnNext.setOnClickListener(v -> changeDate(1, 1));
        btnFilter.setOnClickListener(v -> showFilterDialog());

        tvStatisticsSummary = view.findViewById(R.id.tv_statistics_summary);

        pagerAdapter = new DetailsPeriodPagerAdapter(
                requireContext(),
                currentMode,
                selectedDate,
                t -> {
                    boolean isTransfer = (t.type == 2) || "资产互转".equals(t.category);
                    if (isTransfer) {
                        showDeleteTransferDialog(t);
                        return;
                    }
                    LocalDate date = java.time.Instant.ofEpochMilli(t.date).atZone(ZoneId.systemDefault()).toLocalDate();
                    showAddOrEditDialog(t, date);
                },
                (pos, model) -> {
                    if (isAdded() && vpDetailsPages != null && vpDetailsPages.getCurrentItem() == pos) {
                        updateStatisticsSummary(model);
                    }
                }
        );
        int defaultBottomClearance = Math.round(104f * getResources().getDisplayMetrics().density);
        pagerAdapter.setBottomClearancePx(defaultBottomClearance);
        vpDetailsPages.setTag(R.id.tag_details_header_view, pagerAdapter);
        vpDetailsPages.setOffscreenPageLimit(1);
        if (vpDetailsPages.getChildAt(0) instanceof RecyclerView) {
            RecyclerView innerRv = (RecyclerView) vpDetailsPages.getChildAt(0);
            innerRv.setOverScrollMode(View.OVER_SCROLL_NEVER);
            innerRv.setItemAnimator(null);
        }
        vpDetailsPages.setAdapter(pagerAdapter);
        vpDetailsPages.setCurrentItem(pagerAdapter.getCenterPosition(), false);

        vpDetailsPages.registerOnPageChangeCallback(new androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            private boolean pendingLiveSync = false;

            @Override
            public void onPageSelected(int position) {
                if (pagerAdapter == null) return;
                selectedDate = pagerAdapter.getDateForPosition(position);
                updateDateRangeDisplay();

                DetailsPeriodPagerAdapter.DetailsPageModel cached = pagerAdapter.getCachedPageModel(position);
                if (cached != null) {
                    updateStatisticsSummary(cached);
                }

                // 选项 B：保持顶部控制栏当前收起/展开状态，只切换下方账单列表
                if (vpDetailsPages.getChildAt(0) instanceof RecyclerView) {
                    RecyclerView innerPagerRv = (RecyclerView) vpDetailsPages.getChildAt(0);
                    RecyclerView.ViewHolder vh = innerPagerRv.findViewHolderForAdapterPosition(position);
                    if (vh instanceof DetailsPeriodPagerAdapter.PeriodPageViewHolder) {
                        ((DetailsPeriodPagerAdapter.PeriodPageViewHolder) vh).recyclerView.scrollToPosition(0);
                    }
                }

                if (vpDetailsPages.getScrollState() == androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_IDLE) {
                    observeCurrentPageLive(position);
                    pagerAdapter.prefetchAround(position);
                } else {
                    pendingLiveSync = true;
                }
            }

            @Override
            public void onPageScrollStateChanged(int state) {
                if (vpDetailsPages == null) return;
                RecyclerView innerRv = (vpDetailsPages.getChildAt(0) instanceof RecyclerView)
                        ? (RecyclerView) vpDetailsPages.getChildAt(0) : null;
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
                        int pos = vpDetailsPages.getCurrentItem();
                        observeCurrentPageLive(pos);
                        if (pagerAdapter != null) {
                            pagerAdapter.prefetchAround(pos);
                        }
                    }
                    vpDetailsPages.post(() -> {
                        if (vpDetailsPages != null) {
                            com.example.budgetapp.miuix.MiuixWallpaperGlass.invalidateGlassChildren(vpDetailsPages);
                        }
                    });
                }
            }
        });

        // 监听 AppBar 收起/展开：收起后顶栏标题平滑切换为当前时间周期，并联动传统模式 FAB 显隐
        if (appBarDetails != null) {
            final int collapseThresholdPx = Math.round(72f * getResources().getDisplayMetrics().density);
            appBarDetails.addOnOffsetChangedListener((appBar, verticalOffset) -> {
                if (com.example.budgetapp.util.ThemeConfig.isMiuixCustomBgActive(appBar.getContext())
                        && vpDetailsPages != null) {
                    com.example.budgetapp.miuix.MiuixWallpaperGlass.invalidateGlassChildren(vpDetailsPages);
                }
                boolean collapsed = Math.abs(verticalOffset) > collapseThresholdPx;
                if (collapsed != isTopBarCollapsed) {
                    isTopBarCollapsed = collapsed;
                    updateTopTitleText(true);
                }
                if (verticalOffset < -40) hideFab();
                else showFab();
            });
        }

        // 初始化 AssistantConfig
        assistantConfig = new AssistantConfig(requireContext());

        // 初始化快捷按钮（完全照搬RecordFragment）
        btnQuickRecord = view.findViewById(R.id.btn_quick_record_details);
        SharedPreferences appPrefs = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        boolean showQuickButton = appPrefs.getBoolean("details_quick_button", true);

        if (showQuickButton && btnQuickRecord != null) {
            btnQuickRecord.setVisibility(
                    com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext()) ? View.GONE : View.VISIBLE
            );

            // 点击事件（完全照搬RecordFragment）
            btnQuickRecord.setOnClickListener(v -> {
                com.example.budgetapp.util.HapticUtils.tap(v);
                int quickMode = appPrefs.getInt("quick_record_mode", 0);
                if (quickMode == 1) {
                    showAddOrEditDialog(null, LocalDate.now());
                } else if (quickMode == 2) {
                    // 直接进入AI记账助手
                    AiConfig config = AiConfig.load(requireContext());
                    if (config.isEnabledAndReady()) {
                        startActivity(new Intent(requireContext(), com.example.budgetapp.ui.AiChatActivity.class));
                    } else {
                        Toast.makeText(requireContext(), "请先在设置中启用 AI 记账，并至少填写 Base URL、API Key、文本模型。", Toast.LENGTH_LONG).show();
                    }
                } else {
                    showDateDetailDialog(LocalDate.now());
                }
            });

            // 长按事件（完全照搬RecordFragment）
            btnQuickRecord.setOnLongClickListener(v -> {
                AiConfig config = AiConfig.load(requireContext());
                if (config.isEnabledAndReady()) {
                    startActivity(new Intent(requireContext(), com.example.budgetapp.ui.AiChatActivity.class));
                    return true;
                } else {
                    Toast.makeText(requireContext(), "请先在设置中启用 AI 记账，并至少填写 Base URL、API Key、文本模型。", Toast.LENGTH_LONG).show();
                    return false;
                }
            });

            // 初始化滚动监听器
//            fabScrollListener = new FabScrollListener();
//            recyclerView.addOnScrollListener(fabScrollListener);
            android.util.Log.d("DetailsFragment", "FAB scroll listener added to recyclerView");

            // 添加手势监听器（即使列表内容少也能响应滑动）
//            fabGestureListener = new FabGestureListener();
//            recyclerView.addOnItemTouchListener(fabGestureListener);
            android.util.Log.d("DetailsFragment", "FAB gesture listener added to recyclerView");
        } else if (btnQuickRecord != null) {
            btnQuickRecord.setVisibility(View.GONE);
        }

        viewModel = new ViewModelProvider(requireActivity()).get(FinanceViewModel.class);
        processAndDisplayData(0);

        viewModel.getAllAssets().observe(getViewLifecycleOwner(), assets -> {
            this.assetList = assets;
            this.cachedAssets = assets; // 同时更新cachedAssets供快捷按钮使用
            if (pagerAdapter != null) {
                pagerAdapter.setAssets(assets);
            }
        });

        viewModel.getEffectiveLedgerId().observe(getViewLifecycleOwner(), ledgerId -> {
            if (pagerAdapter != null && vpDetailsPages != null) {
                pagerAdapter.invalidateCacheAndReload(vpDetailsPages.getCurrentItem());
            }
        });

        updateDateRangeDisplay();
        return view;
    }

    private void showDeleteTransferDialog(Transaction transaction) {
        if (getContext() == null) return;
        android.app.AlertDialog.Builder builder = new android.app.AlertDialog.Builder(getContext());
        android.view.View view = android.view.LayoutInflater.from(getContext()).inflate(R.layout.dialog_confirm_delete, null);
        builder.setView(view);
        android.app.AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        }

        android.widget.TextView tvMsg = view.findViewById(R.id.tv_dialog_message);
        if (tvMsg != null) {
            tvMsg.setText("确定要删除这条资产转移记录吗？");
        }

        view.findViewById(R.id.btn_dialog_cancel).setOnClickListener(v -> dialog.dismiss());
        view.findViewById(R.id.btn_dialog_confirm).setOnClickListener(v -> {
            viewModel.deleteTransaction(transaction);
            android.widget.Toast.makeText(getContext(), "转移记录已删除", android.widget.Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });
        dialog.show();
    }

    private void changeDate(int offset, int direction) {
        if (vpDetailsPages != null && pagerAdapter != null && !pagerAdapter.isGlobalFilterActive()) {
            int targetPos = vpDetailsPages.getCurrentItem() + offset;
            if (targetPos >= 0 && targetPos < pagerAdapter.getItemCount()) {
                vpDetailsPages.setCurrentItem(targetPos, true);
            }
        }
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
        String target = isTopBarCollapsed ? getCompactPeriodTitle() : "明细";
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

    private void updateDateRangeDisplay() {
        if (currentMode == 0) {
            tvDateRange.setText(selectedDate.format(DateTimeFormatter.ofPattern("yyyy年")));
        } else if (currentMode == 1) {
            tvDateRange.setText(selectedDate.format(DateTimeFormatter.ofPattern("yyyy年MM月")));
        } else {
            WeekFields weekFields = WeekFields.of(Locale.CHINA);
            String title = String.format(Locale.CHINA, "%s 第%d周", selectedDate.format(DateTimeFormatter.ofPattern("yyyy年M月")), selectedDate.get(weekFields.weekOfMonth()));
            LocalDate start = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            LocalDate end = selectedDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
            String subtitle = String.format(Locale.CHINA, "%s - %s", start.format(DateTimeFormatter.ofPattern("M月d日")), end.format(DateTimeFormatter.ofPattern("M月d日")));

            SpannableStringBuilder ssb = new SpannableStringBuilder(title + "\n" + subtitle);
            int startSub = title.length() + 1;
            if (getContext() != null) {
                ssb.setSpan(new ForegroundColorSpan(com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.text_secondary)), startSub, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new AbsoluteSizeSpan(13, true), startSub, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            tvDateRange.setText(ssb);
        }
        updateTopTitleText(false);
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
                        updateDateRangeDisplay();
                        processAndDisplayData(0);
                    }
            );
            return;
        }

        final BottomSheetDialog dialog = new BottomSheetDialog(getContext());
        dialog.setContentView(R.layout.dialog_bottom_date_picker);

        dialog.setOnShowListener(dialogInterface -> {
            BottomSheetDialog bottomSheetDialog = (BottomSheetDialog) dialogInterface;
            View bottomSheet = bottomSheetDialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) {
                bottomSheet.setBackgroundResource(android.R.color.transparent);
            }
        });

        NumberPicker npYear = dialog.findViewById(R.id.np_year);
        NumberPicker npMonth = dialog.findViewById(R.id.np_month);
        NumberPicker npDay = dialog.findViewById(R.id.np_day);
        TextView tvPreview = dialog.findViewById(R.id.tv_date_preview);
        Button btnCancel = dialog.findViewById(R.id.btn_cancel);
        Button btnConfirm = dialog.findViewById(R.id.btn_confirm);

        if (npYear == null || npMonth == null || npDay == null || btnConfirm == null || btnCancel == null) return;

        int curYear = selectedDate.getYear();
        int curMonth = selectedDate.getMonthValue();
        int curDay = selectedDate.getDayOfMonth();

        npYear.setMinValue(2000);
        npYear.setMaxValue(2050);
        npYear.setValue(curYear);

        npMonth.setMinValue(1);
        npMonth.setMaxValue(12);
        npMonth.setValue(curMonth);

        npDay.setMinValue(1);
        int maxDays = java.time.YearMonth.of(curYear, curMonth).lengthOfMonth();
        npDay.setMaxValue(maxDays);
        npDay.setValue(curDay);

        NumberPicker.OnValueChangeListener dateChangeListener = (picker, oldVal, newVal) -> {
            com.example.budgetapp.util.HapticUtils.tap(picker, com.example.budgetapp.util.HapticUtils.Scope.PICKER);
            int y = npYear.getValue();
            int m = npMonth.getValue();
            int newMaxDays = java.time.YearMonth.of(y, m).lengthOfMonth();
            if (npDay.getMaxValue() != newMaxDays) {
                npDay.setMaxValue(newMaxDays);
                if (npDay.getValue() > newMaxDays) npDay.setValue(newMaxDays);
            }
            updatePreviewText(tvPreview, y, m, npDay.getValue());
        };

        npYear.setOnValueChangedListener(dateChangeListener);
        npMonth.setOnValueChangedListener(dateChangeListener);
        npDay.setOnValueChangedListener(dateChangeListener);

        updatePreviewText(tvPreview, curYear, curMonth, curDay);

        btnCancel.setOnClickListener(v -> dialog.dismiss());

        btnConfirm.setOnClickListener(v -> {
            com.example.budgetapp.util.HapticUtils.tap(v);
            int year = npYear.getValue();
            int month = npMonth.getValue();
            int day = npDay.getValue();

            selectedDate = LocalDate.of(year, month, day);
            updateDateRangeDisplay();
            processAndDisplayData(0);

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

    /**
     * 显示日期选择器，选择完日期后自动弹出时间选择器
     */
    private void showTransactionDatePicker(java.util.Calendar calendar, Runnable updateDisplay) {
        if (getContext() == null) return;

        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(getContext())) {
            com.example.budgetapp.miuix.MiuixDatePickerHelper.showDatePicker(
                    getContext(),
                    calendar.get(java.util.Calendar.YEAR),
                    calendar.get(java.util.Calendar.MONTH) + 1,
                    calendar.get(java.util.Calendar.DAY_OF_MONTH),
                    (year, month, day) -> {
                        calendar.set(java.util.Calendar.YEAR, year);
                        calendar.set(java.util.Calendar.MONTH, month - 1);
                        calendar.set(java.util.Calendar.DAY_OF_MONTH, day);
                        showTransactionTimePicker(calendar, updateDisplay);
                    }
            );
            return;
        }

        final BottomSheetDialog dialog = new BottomSheetDialog(getContext());
        dialog.setContentView(R.layout.dialog_bottom_date_picker);

        dialog.setOnShowListener(dialogInterface -> {
            View bottomSheet = ((BottomSheetDialog) dialogInterface).findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) bottomSheet.setBackgroundResource(android.R.color.transparent);
        });

        NumberPicker npYear = dialog.findViewById(R.id.np_year);
        NumberPicker npMonth = dialog.findViewById(R.id.np_month);
        NumberPicker npDay = dialog.findViewById(R.id.np_day);
        TextView tvPreview = dialog.findViewById(R.id.tv_date_preview);
        Button btnCancel = dialog.findViewById(R.id.btn_cancel);
        Button btnConfirm = dialog.findViewById(R.id.btn_confirm);

        if (npYear == null || npMonth == null || npDay == null || btnConfirm == null || btnCancel == null) return;

        int curYear = calendar.get(java.util.Calendar.YEAR);
        int curMonth = calendar.get(java.util.Calendar.MONTH) + 1;
        int curDay = calendar.get(java.util.Calendar.DAY_OF_MONTH);

        npYear.setMinValue(2000);
        npYear.setMaxValue(2050);
        npYear.setValue(curYear);

        npMonth.setMinValue(1);
        npMonth.setMaxValue(12);
        npMonth.setValue(curMonth);

        npDay.setMinValue(1);
        int maxDays = java.time.YearMonth.of(curYear, curMonth).lengthOfMonth();
        npDay.setMaxValue(maxDays);
        npDay.setValue(curDay);

        NumberPicker.OnValueChangeListener dateChangeListener = (picker, oldVal, newVal) -> {
            com.example.budgetapp.util.HapticUtils.tap(picker, com.example.budgetapp.util.HapticUtils.Scope.PICKER);
            int y = npYear.getValue();
            int m = npMonth.getValue();
            int newMaxDays = java.time.YearMonth.of(y, m).lengthOfMonth();
            if (npDay.getMaxValue() != newMaxDays) {
                npDay.setMaxValue(newMaxDays);
                if (npDay.getValue() > newMaxDays) npDay.setValue(newMaxDays);
            }
            updatePreviewText(tvPreview, y, m, npDay.getValue());
        };

        npYear.setOnValueChangedListener(dateChangeListener);
        npMonth.setOnValueChangedListener(dateChangeListener);
        npDay.setOnValueChangedListener(dateChangeListener);
        updatePreviewText(tvPreview, curYear, curMonth, curDay);

        btnCancel.setOnClickListener(v -> dialog.dismiss());

        btnConfirm.setOnClickListener(v -> {
            com.example.budgetapp.util.HapticUtils.tap(v);
            calendar.set(java.util.Calendar.YEAR, npYear.getValue());
            calendar.set(java.util.Calendar.MONTH, npMonth.getValue() - 1);
            calendar.set(java.util.Calendar.DAY_OF_MONTH, npDay.getValue());
            dialog.dismiss();
            showTransactionTimePicker(calendar, updateDisplay);
        });

        dialog.show();
    }

    /**
     * 显示时间选择器（小时 + 分钟）
     */
    private void showTransactionTimePicker(java.util.Calendar calendar, Runnable updateDisplay) {
        if (getContext() == null) return;

        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(getContext())) {
            com.example.budgetapp.miuix.MiuixDatePickerHelper.showTimePicker(
                    getContext(),
                    calendar.get(java.util.Calendar.HOUR_OF_DAY),
                    calendar.get(java.util.Calendar.MINUTE),
                    (hour, minute) -> {
                        calendar.set(java.util.Calendar.HOUR_OF_DAY, hour);
                        calendar.set(java.util.Calendar.MINUTE, minute);
                        calendar.set(java.util.Calendar.SECOND, 0);
                        updateDisplay.run();
                    }
            );
            return;
        }

        final BottomSheetDialog dialog = new BottomSheetDialog(getContext());
        dialog.setContentView(R.layout.dialog_bottom_time_picker);

        dialog.setOnShowListener(dialogInterface -> {
            View bottomSheet = ((BottomSheetDialog) dialogInterface).findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) bottomSheet.setBackgroundResource(android.R.color.transparent);
        });

        NumberPicker npHour = dialog.findViewById(R.id.np_hour);
        NumberPicker npMinute = dialog.findViewById(R.id.np_minute);
        TextView tvPreview = dialog.findViewById(R.id.tv_time_preview);
        Button btnCancel = dialog.findViewById(R.id.btn_cancel);
        Button btnConfirm = dialog.findViewById(R.id.btn_confirm);

        if (npHour == null || npMinute == null || btnConfirm == null || btnCancel == null) return;

        int curHour = calendar.get(java.util.Calendar.HOUR_OF_DAY);
        int curMinute = calendar.get(java.util.Calendar.MINUTE);

        npHour.setMinValue(0);
        npHour.setMaxValue(23);
        npHour.setValue(curHour);
        npHour.setFormatter(value -> String.format(Locale.CHINA, "%02d", value));

        npMinute.setMinValue(0);
        npMinute.setMaxValue(59);
        npMinute.setValue(curMinute);
        npMinute.setFormatter(value -> String.format(Locale.CHINA, "%02d", value));

        Runnable updateTimePreview = () -> {
            if (tvPreview != null) {
                tvPreview.setText(String.format(Locale.CHINA, "%02d:%02d", npHour.getValue(), npMinute.getValue()));
            }
        };
        updateTimePreview.run();

        npHour.setOnValueChangedListener((picker, oldVal, newVal) -> {
            com.example.budgetapp.util.HapticUtils.tap(picker, com.example.budgetapp.util.HapticUtils.Scope.PICKER);
            updateTimePreview.run();
        });
        npMinute.setOnValueChangedListener((picker, oldVal, newVal) -> {
            com.example.budgetapp.util.HapticUtils.tap(picker, com.example.budgetapp.util.HapticUtils.Scope.PICKER);
            updateTimePreview.run();
        });

        btnCancel.setOnClickListener(v -> dialog.dismiss());

        btnConfirm.setOnClickListener(v -> {
            com.example.budgetapp.util.HapticUtils.tap(v);
            calendar.set(java.util.Calendar.HOUR_OF_DAY, npHour.getValue());
            calendar.set(java.util.Calendar.MINUTE, npMinute.getValue());
            calendar.set(java.util.Calendar.SECOND, 0);
            updateDisplay.run();
            dialog.dismiss();
        });

        dialog.show();
    }

    private DetailsPeriodPagerAdapter.FilterSpec buildFilterSpec() {
        DetailsPeriodPagerAdapter.FilterSpec spec = new DetailsPeriodPagerAdapter.FilterSpec();
        spec.type = currentFilter.type;
        spec.minAmount = currentFilter.minAmount;
        spec.maxAmount = currentFilter.maxAmount;
        String keyword = "";
        if (!TextUtils.isEmpty(currentFilter.category)) keyword += currentFilter.category + " ";
        keyword = keyword.trim();
        spec.keyword = keyword.isEmpty() ? null : keyword;
        spec.assetName = !TextUtils.isEmpty(currentFilter.assetName) ? currentFilter.assetName.trim() : null;
        spec.startTime = currentFilter.startTime;
        spec.endTime = currentFilter.endTime;
        spec.reimburseFilter = currentFilter.reimburseFilter;
        spec.tagFilter = currentFilter.tagFilter;
        return spec;
    }

    private void observeCurrentPageLive(int position) {
        if (viewModel == null || pagerAdapter == null || !isAdded()) return;
        if (currentFilteredDataLive != null) {
            currentFilteredDataLive.removeObservers(getViewLifecycleOwner());
        }
        long[] range = pagerAdapter.getTimeRangeForPosition(position);
        DetailsPeriodPagerAdapter.FilterSpec spec = buildFilterSpec();
        currentFilteredDataLive = viewModel.getFilteredTransactions(
                range[0], range[1],
                spec.type,
                spec.minAmount,
                spec.maxAmount,
                spec.keyword,
                spec.assetName
        );
        final int targetPos = position;
        final Integer reimburseFilter = spec.reimburseFilter;
        final String tagFilter = spec.tagFilter;
        currentFilteredDataLive.observe(getViewLifecycleOwner(), list -> {
            if (list != null && pagerAdapter != null && vpDetailsPages != null && vpDetailsPages.getCurrentItem() == targetPos) {
                List<Transaction> effectiveList = DetailsPeriodPagerAdapter.FilterSpec.applyExtraFilters(list, reimburseFilter, tagFilter);
                pagerAdapter.onCurrentPageLiveUpdated(targetPos, effectiveList);
                DetailsPeriodPagerAdapter.DetailsPageModel cached = pagerAdapter.getCachedPageModel(targetPos);
                if (cached != null) {
                    updateStatisticsSummary(cached);
                } else {
                    updateStatisticsSummary(effectiveList);
                }
            }
        });
    }

    private void processAndDisplayData(int direction) {
        if (pagerAdapter == null || vpDetailsPages == null) return;
        DetailsPeriodPagerAdapter.FilterSpec spec = buildFilterSpec();
        pagerAdapter.resetConfig(currentMode, selectedDate, spec);
        int centerPos = pagerAdapter.getCenterPosition();
        vpDetailsPages.setCurrentItem(centerPos, false);
        if (appBarDetails != null) {
            appBarDetails.setExpanded(true, false);
        }
        observeCurrentPageLive(centerPos);
    }

    private long[] getTimeRange() {
        // 如果筛选器中设置了自定义时间范围，优先使用
        if (currentFilter.startTime != null && currentFilter.endTime != null) {
            return new long[]{currentFilter.startTime, currentFilter.endTime + 86400000L - 1}; // 结束时间加一天减1毫秒（到23:59:59.999）
        }
        if (currentFilter.startTime != null) {
            // 只设置了起始时间，结束时间使用当前时间
            return new long[]{currentFilter.startTime, System.currentTimeMillis()};
        }
        if (currentFilter.endTime != null) {
            // 只设置了结束时间，起始时间使用2000年1月1日
            return new long[]{946656000000L, currentFilter.endTime + 86400000L - 1}; // 2000-01-01 00:00:00
        }
        
        // 如果有其他筛选条件（类型、金额、分类、资产），则默认显示全部时间范围
        boolean hasOtherFilters = currentFilter.type != null || 
                                  currentFilter.minAmount != null || 
                                  currentFilter.maxAmount != null || 
                                  !TextUtils.isEmpty(currentFilter.category) || 
                                  !TextUtils.isEmpty(currentFilter.assetName) || currentFilter.reimburseFilter != null || !TextUtils.isEmpty(currentFilter.tagFilter);
        
        if (hasOtherFilters) {
            // 有其他筛选条件时，返回全部时间范围（2000年至今）
            return new long[]{946656000000L, 4102444800000L}; // 2000-01-01 ~ 2100-01-01（兼容未来日期账单）
        }
        
        // 没有任何筛选条件，使用原有的年/月/周逻辑
        ZoneId zone = ZoneId.systemDefault();
        if (currentMode == 0) return new long[]{selectedDate.with(TemporalAdjusters.firstDayOfYear()).atStartOfDay(zone).toInstant().toEpochMilli(), selectedDate.with(TemporalAdjusters.lastDayOfYear()).atTime(23,59,59).atZone(zone).toInstant().toEpochMilli()};
        if (currentMode == 2) return new long[]{selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(zone).toInstant().toEpochMilli(), selectedDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).atTime(23,59,59).atZone(zone).toInstant().toEpochMilli()};
        return new long[]{selectedDate.with(TemporalAdjusters.firstDayOfMonth()).atStartOfDay(zone).toInstant().toEpochMilli(), selectedDate.with(TemporalAdjusters.lastDayOfMonth()).atTime(23,59,59).atZone(zone).toInstant().toEpochMilli()};
    }

    /**
     * 更新统计信息摘要（优先使用后台预聚合模型，主线程 O(1) 渲染）
     */
    private void updateStatisticsSummary(DetailsPeriodPagerAdapter.DetailsPageModel model) {
        if (tvStatisticsSummary == null || model == null || !isAdded()) {
            return;
        }
        renderStatisticsSummary(model.billCount, model.totalIncome, model.totalExpense);
    }

    private void updateStatisticsSummary(List<Transaction> transactions) {
        if (tvStatisticsSummary == null || transactions == null || !isAdded()) {
            return;
        }
        DetailsPeriodPagerAdapter.DetailsPageModel model = DetailsPeriodPagerAdapter.DetailsPageModel.from(transactions);
        renderStatisticsSummary(model.billCount, model.totalIncome, model.totalExpense);
    }

    private void renderStatisticsSummary(int count, double totalIncome, double totalExpense) {
        double balance = totalIncome - totalExpense;

        // 使用 SpannableStringBuilder 实现不同颜色
        SpannableStringBuilder ssb = new SpannableStringBuilder();
        int colorSecondary = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.text_secondary);
        int colorExpense = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.expense_green);
        int colorIncome = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.income_red);
        int colorBalance = balance >= 0 
            ? com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.income_red) 
            : com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.expense_green);

        // 账单条数
        String countStr = String.format(Locale.CHINA, "账单 %d 条  ", count);
        int start = ssb.length();
        ssb.append(countStr);
        ssb.setSpan(new ForegroundColorSpan(colorSecondary), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        // 支出
        String expenseStr = String.format(Locale.CHINA, "支出 %.2f  ", totalExpense);
        start = ssb.length();
        ssb.append(expenseStr);
        ssb.setSpan(new ForegroundColorSpan(colorExpense), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        // 收入
        String incomeStr = String.format(Locale.CHINA, "收入 %.2f  ", totalIncome);
        start = ssb.length();
        ssb.append(incomeStr);
        ssb.setSpan(new ForegroundColorSpan(colorIncome), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        // 结余
        String balanceStr = String.format(Locale.CHINA, "结余 %.2f", balance);
        start = ssb.length();
        ssb.append(balanceStr);
        ssb.setSpan(new ForegroundColorSpan(colorBalance), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        tvStatisticsSummary.setText(ssb);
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
        Button btnCurrency = dialogView.findViewById(R.id.btn_currency);

        EditText etCustomCategory = dialogView.findViewById(R.id.et_custom_category);
        EditText etRemark = dialogView.findViewById(R.id.et_remark);
        EditText etNote = dialogView.findViewById(R.id.et_note);
        Spinner spAsset = dialogView.findViewById(R.id.sp_asset);

        Button btnSave = dialogView.findViewById(R.id.btn_save);
        Button btnDelete = dialogView.findViewById(R.id.btn_delete);
        TextView tvRevoke = dialogView.findViewById(R.id.tv_revoke);

        com.google.android.material.button.MaterialButton btnTakePhoto = dialogView.findViewById(R.id.btn_take_photo);
        com.google.android.material.button.MaterialButton btnViewPhoto = dialogView.findViewById(R.id.btn_view_photo);

        etAmount.setFilters(new InputFilter[]{new DecimalDigitsInputFilter(2)});

        SharedPreferences prefs = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        boolean isCurrencyEnabled = prefs.getBoolean("enable_currency", false);
        boolean isPhotoBackupEnabled = prefs.getBoolean("enable_photo_backup", false);

        // ================= 不计入预算逻辑开始 =================
        ImageView ivExcludeBudget = dialogView.findViewById(R.id.iv_exclude_budget);
        boolean isBudgetFeatureEnabled = prefs.getBoolean("is_budget_enabled", false);
        final boolean[] isExcludedFromBudget = {
                existingTransaction != null && existingTransaction.excludeFromBudget
        };

        if (isBudgetFeatureEnabled && ivExcludeBudget != null) {
            ivExcludeBudget.setVisibility(View.VISIBLE);
            Runnable updateDotUi = () -> {
                if (isExcludedFromBudget[0]) {
                    ivExcludeBudget.setColorFilter(com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(getContext(), R.color.app_blue));
                    ivExcludeBudget.setImageResource(R.drawable.ic_dot_filled);
                } else {
                    ivExcludeBudget.setColorFilter(android.graphics.Color.parseColor("#888888"));
                    ivExcludeBudget.setImageResource(R.drawable.ic_dot_outline);
                }
            };
            updateDotUi.run();

            ivExcludeBudget.setOnClickListener(v -> {
                com.example.budgetapp.util.HapticUtils.tap(v);
                isExcludedFromBudget[0] = !isExcludedFromBudget[0];
                updateDotUi.run();
                Toast.makeText(getContext(), isExcludedFromBudget[0] ? "该笔账单将不计入预算" : "该笔账单正常计入预算", Toast.LENGTH_SHORT).show();
            });
        } else if (ivExcludeBudget != null) {
            ivExcludeBudget.setVisibility(View.GONE);
        }
        // ================= 不计入预算逻辑结束 =================
        if (isCurrencyEnabled) {
            btnCurrency.setVisibility(View.VISIBLE);
            if (existingTransaction != null && existingTransaction.currencySymbol != null && !existingTransaction.currencySymbol.isEmpty()) {
                btnCurrency.setText(existingTransaction.currencySymbol);
            } else {
                String defaultSymbol = prefs.getString("default_currency_symbol", "¥");
                btnCurrency.setText(defaultSymbol);
            }
            btnCurrency.setOnClickListener(v -> showCurrencySelectDialog(btnCurrency));
        } else {
            btnCurrency.setVisibility(View.GONE);
        }

        final String[] currentPhotoPath = { existingTransaction != null ? existingTransaction.photoPath : "" };

        Runnable updatePhotoButtons = () -> {
            if (currentPhotoPath[0] != null && !currentPhotoPath[0].isEmpty()) {
                btnViewPhoto.setVisibility(View.VISIBLE);
            } else {
                btnViewPhoto.setVisibility(View.GONE);
            }
        };

        if (isPhotoBackupEnabled) {
            btnTakePhoto.setVisibility(View.VISIBLE);
            updatePhotoButtons.run();

            btnTakePhoto.setOnClickListener(v -> {
                Intent intent = new Intent(requireContext(), PhotoActionActivity.class);
                intent.putExtra(PhotoActionActivity.EXTRA_RECEIVER, new android.os.ResultReceiver(new android.os.Handler(android.os.Looper.getMainLooper())) {
                    @Override
                    protected void onReceiveResult(int resultCode, Bundle resultData) {
                        if (resultCode == 1 && resultData != null) {
                            String uri = resultData.getString(PhotoActionActivity.KEY_RESULT_URI);
                            currentPhotoPath[0] = uri;
                            updatePhotoButtons.run();

                            if (existingTransaction != null) {
                                existingTransaction.photoPath = uri;
                                viewModel.updateTransaction(existingTransaction);
                                Toast.makeText(getContext(), "照片已添加并保存", Toast.LENGTH_SHORT).show();
                            }
                        }
                    }
                });
                startActivity(intent);
            });

            btnViewPhoto.setOnClickListener(v -> {
                if (currentPhotoPath[0] != null && !currentPhotoPath[0].isEmpty()) {
                    showPhotoDialog(currentPhotoPath[0]);
                }
            });

            btnViewPhoto.setOnLongClickListener(v -> {
                android.app.AlertDialog.Builder deleteBuilder = new android.app.AlertDialog.Builder(getContext());
                View deleteView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_delete_photo, null);
                deleteBuilder.setView(deleteView);
                android.app.AlertDialog deleteDialog = deleteBuilder.create();
                if (deleteDialog.getWindow() != null) deleteDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

                deleteView.findViewById(R.id.btn_cancel_delete).setOnClickListener(view -> deleteDialog.dismiss());
                deleteView.findViewById(R.id.btn_confirm_delete).setOnClickListener(view -> {
                    if (currentPhotoPath[0] != null && !currentPhotoPath[0].isEmpty()) {
                        try {
                            Uri uri = Uri.parse(currentPhotoPath[0]);
                            DocumentFile file = DocumentFile.fromSingleUri(requireContext(), uri);
                            if (file != null && file.exists()) file.delete();
                        } catch (Exception e) {}
                    }
                    currentPhotoPath[0] = "";
                    updatePhotoButtons.run();
                    if (existingTransaction != null) {
                        existingTransaction.photoPath = "";
                        viewModel.updateTransaction(existingTransaction);
                    }
                    deleteDialog.dismiss();
                });
                deleteDialog.show();
                return true;
            });
        } else {
            btnTakePhoto.setVisibility(View.GONE);
            btnViewPhoto.setVisibility(View.GONE);
        }

        List<String> expenseCategories = CategoryManager.getExpenseCategories(getContext());
        List<String> incomeCategories = CategoryManager.getIncomeCategories(getContext());

        boolean isDetailed = com.example.budgetapp.util.CategoryManager.isDetailedCategoryEnabled(getContext());
        if (isDetailed) {
            com.google.android.flexbox.FlexboxLayoutManager flexboxLayoutManager = new com.google.android.flexbox.FlexboxLayoutManager(getContext());
            flexboxLayoutManager.setFlexWrap(com.google.android.flexbox.FlexWrap.WRAP);
            flexboxLayoutManager.setFlexDirection(com.google.android.flexbox.FlexDirection.ROW);
            flexboxLayoutManager.setJustifyContent(com.google.android.flexbox.JustifyContent.FLEX_START);
            rvCategory.setLayoutManager(flexboxLayoutManager);
        } else {
            rvCategory.setLayoutManager(new GridLayoutManager(getContext(), 5));
        }

        final boolean[] isExpense = {true};
        final String[] selectedCategory = {expenseCategories.isEmpty() ? "自定义" : expenseCategories.get(0)};
        final String[] selectedSubCategory = {""};

        CategoryAdapter categoryAdapter = new CategoryAdapter(getContext(), expenseCategories, selectedCategory[0], category -> {
            selectedCategory[0] = category;
            selectedSubCategory[0] = "";
            if ("自定义".equals(category)) {
                etCustomCategory.setVisibility(View.VISIBLE);
                etCustomCategory.requestFocus();
            } else {
                etCustomCategory.setVisibility(View.GONE);
            }
            com.example.budgetapp.util.CategoryHintHelper.refresh(
                    tvCategoryHint, selectedCategory[0], selectedSubCategory[0], etCustomCategory);
        });

        categoryAdapter.setOnCategoryLongClickListener(category -> {
            if (CategoryManager.isSubCategoryEnabled(getContext()) && !"自定义".equals(category)) {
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
                if (subCatDialog.getWindow() != null) subCatDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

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

                        if (subCatName.equals(currentSelectedSub)) chip.setChecked(true);

                        chip.setOnClickListener(v -> {
                            if (subCatName.equals(selectedSubCategory[0])) {
                                selectedSubCategory[0] = null;
                            } else {
                                selectedSubCategory[0] = subCatName;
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

        if (existingTransaction != null && existingTransaction.subCategory != null) {
            selectedSubCategory[0] = existingTransaction.subCategory;
        }

        AssistantConfig config = new AssistantConfig(requireContext());
        boolean isAssetEnabled = config.isAssetsEnabled();

        List<AssetAccount> localAssetList = new ArrayList<>();
        com.example.budgetapp.util.AssetSpinnerAdapter assetAdapter = new com.example.budgetapp.util.AssetSpinnerAdapter(getContext());
        final AssetAccount noAsset = new AssetAccount("不关联资产", 0, 0);
        noAsset.id = 0;

        if (isAssetEnabled) {
            spAsset.setVisibility(View.VISIBLE);
            localAssetList.add(noAsset);

            spAsset.setAdapter(assetAdapter);
            com.example.budgetapp.util.AssetSpinnerAdapter.limitDropDownHeight(spAsset);
        }

        final com.example.budgetapp.util.CurrencyConversionBinder conversionBinder =
                new com.example.budgetapp.util.CurrencyConversionBinder(
                        requireContext(), dialogView, etAmount, btnCurrency, spAsset,
                        localAssetList, isAssetEnabled, isCurrencyEnabled, existingTransaction
                );
        if (isCurrencyEnabled) {
            btnCurrency.setOnClickListener(v ->
                    com.example.budgetapp.util.CurrencyUtils.showCurrencyDialog(
                            getContext(), btnCurrency, false, conversionBinder::refresh));
        }

        if (isAssetEnabled) {
            viewModel.getAllAssets().observe(getViewLifecycleOwner(), assets -> {
                localAssetList.clear();
                localAssetList.add(noAsset);
                if (assets != null) {
                    for (AssetAccount a : assets) {
                        if (a.type == 0 || a.type == 1 || a.type == 2) localAssetList.add(a);
                    }
                }
                assetAdapter.clear();
                assetAdapter.addAll(localAssetList);
                assetAdapter.notifyDataSetChanged();

                if (existingTransaction != null && existingTransaction.assetId != 0) {
                    for (int i = 0; i < localAssetList.size(); i++) {
                        if (localAssetList.get(i).id == existingTransaction.assetId) {
                            spAsset.setSelection(i);
                            break;
                        }
                    }
                } else if (existingTransaction == null) {
                    // 【新增】新建记录时，自动选择默认资产
                    int defaultAssetId = config.getDefaultAssetId();
                    if (defaultAssetId != -1) {
                        for (int i = 0; i < localAssetList.size(); i++) {
                            if (localAssetList.get(i).id == defaultAssetId) {
                                spAsset.setSelection(i);
                                break;
                            }
                        }
                    }
                }
                conversionBinder.refresh();
            });
        } else {
            spAsset.setVisibility(View.GONE);
        }

        final java.util.Calendar calendar = java.util.Calendar.getInstance();
        if (existingTransaction != null) {
            calendar.setTimeInMillis(existingTransaction.date);
        } else {
            // 【新增】新建记录时，使用当前时间，但日期设置为传入的date参数
            calendar.setTimeInMillis(System.currentTimeMillis());
            calendar.set(java.util.Calendar.YEAR, date.getYear());
            calendar.set(java.util.Calendar.MONTH, date.getMonthValue() - 1);
            calendar.set(java.util.Calendar.DAY_OF_MONTH, date.getDayOfMonth());
        }
        Runnable updateDateDisplay = () -> {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy年MM月dd日 HH:mm", Locale.CHINA);
            tvDate.setText(sdf.format(calendar.getTime()));
        };
        updateDateDisplay.run();

        // 点击日期可修改
        tvDate.setClickable(true);
        tvDate.setFocusable(true);
        tvDate.setOnClickListener(v -> showTransactionDatePicker(calendar, updateDateDisplay));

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
                AlertDialog.Builder delBuilder = new AlertDialog.Builder(getContext());
                View delView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_confirm_delete, null);
                delBuilder.setView(delView);
                AlertDialog delDialog = delBuilder.create();
                if (delDialog.getWindow() != null) delDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

                TextView tvMsg = delView.findViewById(R.id.tv_dialog_message);
                if (tvMsg != null) tvMsg.setText("确定要删除这条记录吗？\n删除后将无法恢复。");

                delView.findViewById(R.id.btn_dialog_cancel).setOnClickListener(dv -> delDialog.dismiss());
                delView.findViewById(R.id.btn_dialog_confirm).setOnClickListener(dv -> {
                    viewModel.deleteTransaction(existingTransaction);
                    delDialog.dismiss();
                    dialog.dismiss();
                });
                delDialog.show();
            });

            tvRevoke.setVisibility(View.VISIBLE);
            tvRevoke.setOnClickListener(v -> {
                String amountStr = etAmount.getText().toString();
                if (amountStr.isEmpty()) {
                    Toast.makeText(getContext(), "金额不能为空", Toast.LENGTH_SHORT).show();
                    return;
                }

                Transaction tempTx = new Transaction();
                tempTx.id = existingTransaction.id;
                tempTx.amount = Double.parseDouble(amountStr);
                tempTx.type = rgType.getCheckedRadioButtonId() == R.id.rb_income ? 1 : 0;
                tempTx.photoPath = currentPhotoPath[0];

                int selectedAssetId = 0;
                if (isAssetEnabled) {
                    int selectedPos = spAsset.getSelectedItemPosition();
                    if (selectedPos >= 0 && selectedPos < localAssetList.size()) {
                        selectedAssetId = localAssetList.get(selectedPos).id;
                    }
                }
                tempTx.assetId = selectedAssetId;

                showRevokeDialog(tempTx, dialog);
            });
        } else {
            // 【新增】新建记录时，自动在备注字段填充默认时间标识
            btnSave.setText("保 存");
            btnDelete.setVisibility(View.GONE);
            tvRevoke.setVisibility(View.GONE);
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
            etNote.setText(noteSdf.format(calendar.getTime()));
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
                    if (selectedPos >= 0 && selectedPos < localAssetList.size()) {
                        selectedAssetId = localAssetList.get(selectedPos).id;
                    }
                }

                String currencySymbol = isCurrencyEnabled ? btnCurrency.getText().toString() : "¥";

                if (existingTransaction != null) {
                    Transaction updateT = new Transaction(ts, type, category, amount, noteContent, userRemark);
                    updateT.id = existingTransaction.id;
                    updateT.assetId = selectedAssetId;
                    updateT.currencySymbol = currencySymbol;
                    conversionBinder.applyToTransaction(updateT);
                    updateT.subCategory = selectedSubCategory[0];
                    updateT.photoPath = currentPhotoPath[0];
                    updateT.excludeFromBudget = isExcludedFromBudget[0];

                    viewModel.updateTransactionWithAssetSync(existingTransaction, updateT);
                } else {
                    // 新增交易
                    Transaction newT = new Transaction(ts, type, category, amount, noteContent, userRemark);
                    newT.assetId = selectedAssetId;
                    newT.currencySymbol = currencySymbol;
                    conversionBinder.applyToTransaction(newT);
                    newT.subCategory = selectedSubCategory[0];
                    newT.photoPath = currentPhotoPath[0];
                    newT.excludeFromBudget = isExcludedFromBudget[0];

                    viewModel.addTransactionWithAssetSync(newT);
                    com.example.budgetapp.util.BookkeepingToastHelper.show(
                            getContext(), "手动记账", newT.type, newT.amount, newT.category, newT.subCategory, newT.remark);
                }
                dialog.dismiss();
            }
        });

        dialog.setOnDismissListener(d -> {
            if (getContext() != null) {
                android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) getContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                if (imm != null && dialogView != null && dialogView.getWindowToken() != null) {
                    imm.hideSoftInputFromWindow(dialogView.getWindowToken(), 0);
                }
            }
        });

        // 打开时先渲染一次当前分类
        com.example.budgetapp.util.CategoryHintHelper.refresh(
                tvCategoryHint, selectedCategory[0], selectedSubCategory[0], etCustomCategory);

        dialog.show();
    }

    private void showPhotoDialog(String uriStr) {
        if (getContext() == null || uriStr == null) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        android.widget.ImageView iv = new android.widget.ImageView(getContext());
        try {
            iv.setImageURI(android.net.Uri.parse(uriStr));
            iv.setAdjustViewBounds(true);
            iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            builder.setView(iv);
            builder.show();
        } catch (Exception e) {
            Toast.makeText(getContext(), "无法加载图片", Toast.LENGTH_SHORT).show();
        }
    }

    private void showCurrencySelectDialog(Button btn) {
        com.example.budgetapp.util.CurrencyUtils.showCurrencyDialog(getContext(), btn, false);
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

        List<AssetAccount> localAssetList = new ArrayList<>();
        AssetAccount noAsset = new AssetAccount("不关联资产", 0, 0);
        noAsset.id = 0;

        com.example.budgetapp.util.AssetSpinnerAdapter assetAdapter = new com.example.budgetapp.util.AssetSpinnerAdapter(requireContext());
        spRevokeAsset.setAdapter(assetAdapter);
        com.example.budgetapp.util.AssetSpinnerAdapter.limitDropDownHeight(spRevokeAsset);

        viewModel.getAllAssets().observe(getViewLifecycleOwner(), assets -> {
            localAssetList.clear();
            localAssetList.add(noAsset);
            if (assets != null) {
                for (AssetAccount a : assets) {
                    if (a.type == 0 || a.type == 1) localAssetList.add(a);
                }
            }
            assetAdapter.clear();
            assetAdapter.addAll(localAssetList);
            assetAdapter.notifyDataSetChanged();

            int targetIndex = 0;
            if (transaction.assetId != 0) {
                for (int i = 0; i < localAssetList.size(); i++) {
                    if (localAssetList.get(i).id == transaction.assetId) {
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
            if (selectedPos >= 0 && selectedPos < localAssetList.size()) {
                AssetAccount selectedAsset = localAssetList.get(selectedPos);

                viewModel.revokeTransaction(transaction, selectedAsset.id);

                if (transaction.photoPath != null && !transaction.photoPath.isEmpty()) {
                    try {
                        Uri uri = Uri.parse(transaction.photoPath);
                        DocumentFile file = DocumentFile.fromSingleUri(requireContext(), uri);
                        if (file != null && file.exists()) file.delete();
                    } catch (Exception e) {}
                }

                String msg = selectedAsset.id == 0 ? "已撤回记录（无资产变动）" : "已撤回并退回至 " + selectedAsset.name;
                Toast.makeText(getContext(), msg, Toast.LENGTH_SHORT).show();
                revokeDialog.dismiss();
                if (parentDialog != null && parentDialog.isShowing()) parentDialog.dismiss();
            }
        });

        revokeDialog.show();
    }

    private void showFilterDialog() {
        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
            com.example.budgetapp.miuix.MiuixModuleDialogsHelper.showDetailsFilterSheet(
                    requireContext(),
                    currentFilter.type,
                    currentFilter.minAmount,
                    currentFilter.maxAmount,
                    currentFilter.category,
                    currentFilter.assetName,
                    currentFilter.startTime,
                    currentFilter.endTime,
                    currentFilter.reimburseFilter,
                    currentFilter.tagFilter,
                    new com.example.budgetapp.miuix.MiuixModuleDialogsHelper.DetailsFilterCallback() {
                        @Override
                        public void onApply(
                                Integer type,
                                Float minAmount,
                                Float maxAmount,
                                String category,
                                String assetName,
                                Long startTime,
                                Long endTime,
                                Integer reimburseFilter,
                                String tagFilter
                        ) {
                            currentFilter.type = type;
                            currentFilter.minAmount = minAmount;
                            currentFilter.maxAmount = maxAmount;
                            currentFilter.category = category;
                            currentFilter.assetName = assetName;
                            currentFilter.startTime = startTime;
                            currentFilter.endTime = endTime;
                            currentFilter.reimburseFilter = reimburseFilter;
                            currentFilter.tagFilter = tagFilter;
                            processAndDisplayData(0);
                        }

                        @Override
                        public void onReset() {
                            currentFilter.clear();
                            processAndDisplayData(0);
                        }
                    }
            );
            return;
        }
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_details_filter, null);
        com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(requireContext(), v);
        AlertDialog dialog = new AlertDialog.Builder(getContext()).setView(v).create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);

        EditText etMin = v.findViewById(R.id.et_min_amount);
        EditText etMax = v.findViewById(R.id.et_max_amount);
        EditText etCategory = v.findViewById(R.id.et_category);
        EditText etAsset = v.findViewById(R.id.et_asset);
        TextView btnStartDate = v.findViewById(R.id.btn_start_date);
        TextView btnEndDate = v.findViewById(R.id.btn_end_date);

        Spinner spType = v.findViewById(R.id.sp_filter_type);
        boolean hideOvertime = com.example.budgetapp.util.ThemeConfig.isHideOvertimeEnabled(requireContext());
        String[] types = hideOvertime ? new String[]{"全部", "支出", "收入"} : new String[]{"全部", "支出", "收入", "加班"};
        ArrayAdapter<String> typeAdapter = new ArrayAdapter<>(requireContext(), R.layout.item_spinner_dropdown, types);
        typeAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        spType.setAdapter(typeAdapter);

        // 数据回显
        if (currentFilter.minAmount != null) {
            etMin.setText(String.valueOf(currentFilter.minAmount).replaceAll("\\.0$", ""));
        }
        if (currentFilter.maxAmount != null) {
            etMax.setText(String.valueOf(currentFilter.maxAmount).replaceAll("\\.0$", ""));
        }
        if (!TextUtils.isEmpty(currentFilter.category)) {
            etCategory.setText(currentFilter.category);
            etCategory.setSelection(currentFilter.category.length());
        }
        if (!TextUtils.isEmpty(currentFilter.assetName)) {
            etAsset.setText(currentFilter.assetName);
        }

        if (currentFilter.type == null) {
            spType.setSelection(0);
        } else if (currentFilter.type == 0) {
            spType.setSelection(1);
        } else if (currentFilter.type == 1) {
            spType.setSelection(2);
        } else if (currentFilter.type == 2 && !hideOvertime) {
            spType.setSelection(3);
        } else {
            spType.setSelection(0);
        }

        // 时间回显
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        if (currentFilter.startTime != null) {
            btnStartDate.setText(dateFormat.format(new java.util.Date(currentFilter.startTime)));
        }
        if (currentFilter.endTime != null) {
            btnEndDate.setText(dateFormat.format(new java.util.Date(currentFilter.endTime)));
        }

        // 起始时间选择
        btnStartDate.setOnClickListener(view -> {
            showDateTimePicker(currentFilter.startTime, selectedMillis -> {
                currentFilter.startTime = selectedMillis;
                btnStartDate.setText(dateFormat.format(new java.util.Date(selectedMillis)));
            });
        });

        // 结束时间选择
        btnEndDate.setOnClickListener(view -> {
            showDateTimePicker(currentFilter.endTime, selectedMillis -> {
                currentFilter.endTime = selectedMillis;
                btnEndDate.setText(dateFormat.format(new java.util.Date(selectedMillis)));
            });
        });

        v.findViewById(R.id.btn_apply).setOnClickListener(view -> {
            String minStr = etMin.getText().toString();
            String maxStr = etMax.getText().toString();

            currentFilter.minAmount = minStr.isEmpty() ? null : Float.parseFloat(minStr);
            currentFilter.maxAmount = maxStr.isEmpty() ? null : Float.parseFloat(maxStr);
            currentFilter.category = etCategory.getText().toString().trim();
            currentFilter.assetName = etAsset.getText().toString().trim();

            int selectedPos = spType.getSelectedItemPosition();
            if (selectedPos == 1) {
                currentFilter.type = 0;
            } else if (selectedPos == 2) {
                currentFilter.type = 1;
            } else if (selectedPos == 3) {
                currentFilter.type = 2;
            } else {
                currentFilter.type = null;
            }

            processAndDisplayData(0);
            dialog.dismiss();
        });

        v.findViewById(R.id.btn_reset).setOnClickListener(view -> {
            currentFilter.clear();
            processAndDisplayData(0);
            dialog.dismiss();
        });

        dialog.show();
    }

    /**
     * 显示日期时间选择器
     */
    private void showDateTimePicker(Long currentMillis, java.util.function.Consumer<Long> onDateSelected) {
        java.util.Calendar calendar = java.util.Calendar.getInstance();
        if (currentMillis != null) {
            calendar.setTimeInMillis(currentMillis);
        }

        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
            com.example.budgetapp.miuix.MiuixDatePickerHelper.showDatePicker(
                    requireContext(),
                    calendar.get(java.util.Calendar.YEAR),
                    calendar.get(java.util.Calendar.MONTH) + 1,
                    calendar.get(java.util.Calendar.DAY_OF_MONTH),
                    (year, month, day) -> {
                        java.util.Calendar selected = java.util.Calendar.getInstance();
                        selected.set(year, month - 1, day, 0, 0, 0);
                        selected.set(java.util.Calendar.MILLISECOND, 0);
                        onDateSelected.accept(selected.getTimeInMillis());
                    }
            );
            return;
        }

        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(requireContext());
        dialog.setContentView(R.layout.dialog_bottom_date_picker);

        dialog.setOnShowListener(d -> {
            View bottomSheet = ((com.google.android.material.bottomsheet.BottomSheetDialog) d).findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) bottomSheet.setBackgroundResource(android.R.color.transparent);
        });

        NumberPicker npYear = dialog.findViewById(R.id.np_year);
        NumberPicker npMonth = dialog.findViewById(R.id.np_month);
        NumberPicker npDay = dialog.findViewById(R.id.np_day);
        TextView tvPreview = dialog.findViewById(R.id.tv_date_preview);
        Button btnCancel = dialog.findViewById(R.id.btn_cancel);
        Button btnConfirm = dialog.findViewById(R.id.btn_confirm);

        npYear.setMinValue(2000);
        npYear.setMaxValue(2050);
        npYear.setValue(calendar.get(java.util.Calendar.YEAR));

        npMonth.setMinValue(1);
        npMonth.setMaxValue(12);
        npMonth.setValue(calendar.get(java.util.Calendar.MONTH) + 1);

        npDay.setMinValue(1);
        int maxDay = calendar.getActualMaximum(java.util.Calendar.DAY_OF_MONTH);
        npDay.setMaxValue(maxDay);
        npDay.setValue(calendar.get(java.util.Calendar.DAY_OF_MONTH));

        java.util.function.BiConsumer<Integer, Integer> updateDayRange = (year, month) -> {
            java.util.Calendar temp = java.util.Calendar.getInstance();
            temp.set(year, month - 1, 1);
            int maxDays = temp.getActualMaximum(java.util.Calendar.DAY_OF_MONTH);
            if (npDay.getMaxValue() != maxDays) {
                npDay.setMaxValue(maxDays);
                if (npDay.getValue() > maxDays) npDay.setValue(maxDays);
            }
        };

        NumberPicker.OnValueChangeListener listener = (picker, oldVal, newVal) -> {
            updateDayRange.accept(npYear.getValue(), npMonth.getValue());
            updatePreview(tvPreview, npYear.getValue(), npMonth.getValue(), npDay.getValue());
        };

        npYear.setOnValueChangedListener(listener);
        npMonth.setOnValueChangedListener(listener);
        npDay.setOnValueChangedListener(listener);

        updatePreview(tvPreview, npYear.getValue(), npMonth.getValue(), npDay.getValue());

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            java.util.Calendar selected = java.util.Calendar.getInstance();
            selected.set(npYear.getValue(), npMonth.getValue() - 1, npDay.getValue(), 0, 0, 0);
            selected.set(java.util.Calendar.MILLISECOND, 0);
            onDateSelected.accept(selected.getTimeInMillis());
            dialog.dismiss();
        });

        dialog.show();
    }

    private void updatePreview(TextView tvPreview, int year, int month, int day) {
        if (tvPreview != null) {
            tvPreview.setText(String.format(Locale.getDefault(), "%d年%02d月%02d日", year, month, day));
        }
    }

    class DecimalDigitsInputFilter implements InputFilter {
        private final Pattern mPattern;
        public DecimalDigitsInputFilter(int digitsAfterZero) {
            mPattern = Pattern.compile("[0-9]*+((\\.[0-9]{0," + (digitsAfterZero - 1) + "})?)||(\\.)?");
        }
        @Override
        public CharSequence filter(CharSequence source, int start, int end, Spanned dest, int dstart, int dend) {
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

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && miuixDetailsPage != null) {
            miuixDetailsPage.refresh();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (miuixDetailsPage != null) {
            miuixDetailsPage.refresh();
            return;
        }
        SharedPreferences prefs = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        boolean isCustomBg = prefs.getInt("theme_mode", -1) == 3;
        updateFragmentTransparency(isCustomBg);

        // 重置 FAB 按钮状态
        if (btnQuickRecord != null && btnQuickRecord.getVisibility() == View.VISIBLE) {
            isFabVisible = true;
            isFabAnimating = false;
            btnQuickRecord.setTranslationY(0f);
            btnQuickRecord.setAlpha(1f);
        }
    }

    private Runnable pendingModeSwitchRunnable;

    @Override
    public void onDestroyView() {
        miuixDetailsPage = null;
        if (pendingModeSwitchRunnable != null && vpDetailsPages != null) {
            vpDetailsPages.removeCallbacks(pendingModeSwitchRunnable);
            pendingModeSwitchRunnable = null;
        }
        if (pagerAdapter != null) {
            pagerAdapter.shutdown();
        }
        // 清空引用
        fabScrollListener = null;
        fabGestureListener = null;
        btnQuickRecord = null;
        super.onDestroyView();
    }

    private void updateFragmentTransparency(boolean isCustomBg) {
        View view = getView();
        if (view == null) return;

        // 获取外层 FrameLayout (getView() 返回的就是根视图)
        View frameLayout = view;
        View rootLayout = view.findViewById(R.id.root_layout_details);
        TextView tvTopTitle = view.findViewById(R.id.tv_top_title);
        View headerHost = detailsHeaderView != null ? detailsHeaderView : view;
        RadioGroup rgTimeMode = headerHost.findViewById(R.id.rg_time_mode);
        View scrollView = view.findViewById(R.id.scroll_view_details);
        View recyclerDetails = view.findViewById(R.id.vp_details_pages);
        com.google.android.material.floatingactionbutton.FloatingActionButton btnQuickRecord = view.findViewById(R.id.btn_quick_record_details);
        TextView tvStatisticsSummary = headerHost.findViewById(R.id.tv_statistics_summary);
        View btnPrev = headerHost.findViewById(R.id.btn_prev);
        android.widget.LinearLayout llTimeControls = btnPrev != null ? (android.widget.LinearLayout) btnPrev.getParent() : null;

        if (isCustomBg) {
            // ================= 自定义背景模式 =================
            // 1. 基础大背景全透明，完全透出底层自定义图片
            if (frameLayout != null) frameLayout.setBackgroundColor(Color.TRANSPARENT);
            if (rootLayout != null) rootLayout.setBackgroundColor(Color.TRANSPARENT);
            if (tvTopTitle != null) tvTopTitle.setBackgroundColor(Color.TRANSPARENT);
            if (scrollView != null) scrollView.setBackgroundColor(Color.TRANSPARENT);
            if (recyclerDetails != null) recyclerDetails.setBackgroundColor(Color.TRANSPARENT);
            if (llTimeControls != null) llTimeControls.setBackgroundColor(Color.TRANSPARENT);

            // 2. 年月周切换栏：外框 90% 透明度，选中块 95% 透明度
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

            // 3. 统计信息文本：添加半透明圆角背景
            if (tvStatisticsSummary != null && tvStatisticsSummary.getVisibility() == View.VISIBLE) {
                android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
                shape.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
                float radius = android.util.TypedValue.applyDimension(
                        android.util.TypedValue.COMPLEX_UNIT_DIP, 12, getResources().getDisplayMetrics());
                shape.setCornerRadius(radius);
                int surfaceColor = ContextCompat.getColor(requireContext(), R.color.white);
                int translucentSurface = androidx.core.graphics.ColorUtils.setAlphaComponent(surfaceColor, 230);
                shape.setColor(translucentSurface);
                
                // 添加内边距
                int padding8dp = (int) android.util.TypedValue.applyDimension(
                        android.util.TypedValue.COMPLEX_UNIT_DIP, 8, getResources().getDisplayMetrics());
                tvStatisticsSummary.setBackground(shape);
                tvStatisticsSummary.setPadding(padding8dp, padding8dp, padding8dp, padding8dp);
            }

            // 4. 快捷记账按钮：90% 透明度 (230) + 去除阴影
            if (btnQuickRecord != null) {
                int fabColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.app_blue);
                int translucentFab = androidx.core.graphics.ColorUtils.setAlphaComponent(fabColor, 230);
                btnQuickRecord.setBackgroundTintList(ColorStateList.valueOf(translucentFab));
                btnQuickRecord.setCompatElevation(0f);
            }

        } else {
            // ================= 恢复普通系统/日间/夜间模式 =================
            boolean isMiuix = com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext());
            boolean isMiuixCustomBg = com.example.budgetapp.util.ThemeConfig.isMiuixCustomBgActive(requireContext());
            boolean miuixBlurTopBar = isMiuix && !isMiuixCustomBg
                    && com.example.budgetapp.util.ThemeConfig.getMiuixTopBarStyle(requireContext())
                    == com.example.budgetapp.util.ThemeConfig.MIUIX_TOPBAR_GRADIENT_BLUR;
            if (isMiuixCustomBg) {
                if (frameLayout != null) frameLayout.setBackgroundColor(Color.TRANSPARENT);
                if (rootLayout != null) rootLayout.setBackgroundColor(Color.TRANSPARENT);
                if (recyclerDetails != null) recyclerDetails.setBackgroundColor(Color.TRANSPARENT);
            } else if (!isMiuix) {
                if (frameLayout != null) frameLayout.setBackgroundResource(R.color.bar_background);
                if (rootLayout != null) rootLayout.setBackgroundResource(R.color.bar_background);
                if (recyclerDetails != null) recyclerDetails.setBackgroundResource(R.color.bar_background);
            }
            if (tvTopTitle != null) {
                if (miuixBlurTopBar || isMiuixCustomBg) {
                    tvTopTitle.setBackground(null);
                } else if (!isMiuix) {
                    tvTopTitle.setBackgroundResource(R.color.bar_background);
                }
            }
            if (scrollView != null) scrollView.setBackgroundColor(Color.TRANSPARENT);
            if (llTimeControls != null) llTimeControls.setBackgroundColor(Color.TRANSPARENT);

            if (rgTimeMode != null) {
                if (rgTimeMode.getBackground() != null) {
                    rgTimeMode.getBackground().mutate().setAlpha(255);
                }
                for (int i = 0; i < rgTimeMode.getChildCount(); i++) {
                    View child = rgTimeMode.getChildAt(i);
                    if (child.getBackground() != null) {
                        child.getBackground().mutate().setAlpha(255);
                    }
                }
            }

            // 恢复统计信息文本（Miuix 自定义背景模式下使用澎湃玻璃卡片）
            if (tvStatisticsSummary != null) {
                if (com.example.budgetapp.util.ThemeConfig.isMiuixCustomBgActive(requireContext())) {
                    com.example.budgetapp.miuix.MiuixViewStyler.Palette palette =
                            com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(requireContext());
                    int padH = (int) android.util.TypedValue.applyDimension(
                            android.util.TypedValue.COMPLEX_UNIT_DIP, 14, getResources().getDisplayMetrics());
                    int padV = (int) android.util.TypedValue.applyDimension(
                            android.util.TypedValue.COMPLEX_UNIT_DIP, 10, getResources().getDisplayMetrics());
                    tvStatisticsSummary.setBackground(
                            com.example.budgetapp.miuix.MiuixWallpaperGlass.createUniformGlassDrawable(
                                    tvStatisticsSummary, palette, 16f, true, null
                            )
                    );
                    tvStatisticsSummary.setPadding(padH, padV, padH, padV);
                } else {
                    tvStatisticsSummary.setBackground(null);
                    int margin16dp = (int) android.util.TypedValue.applyDimension(
                            android.util.TypedValue.COMPLEX_UNIT_DIP, 16, getResources().getDisplayMetrics());
                    int margin4dp = (int) android.util.TypedValue.applyDimension(
                            android.util.TypedValue.COMPLEX_UNIT_DIP, 4, getResources().getDisplayMetrics());
                    int margin8dp = (int) android.util.TypedValue.applyDimension(
                            android.util.TypedValue.COMPLEX_UNIT_DIP, 8, getResources().getDisplayMetrics());
                    ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) tvStatisticsSummary.getLayoutParams();
                    params.leftMargin = margin16dp;
                    params.rightMargin = margin16dp;
                    params.topMargin = margin4dp;
                    params.bottomMargin = margin8dp;
                    tvStatisticsSummary.setLayoutParams(params);
                    tvStatisticsSummary.setPadding(0, 0, 0, 0);
                }
            }

            // 恢复快捷记账按钮：100% 不透明 + 去除阴影（统一去阴影风格）
            if (btnQuickRecord != null) {
                int fabColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.app_blue);
                btnQuickRecord.setBackgroundTintList(ColorStateList.valueOf(fabColor));
                btnQuickRecord.setCompatElevation(0f);
            }
        }

        // 刷新翻页列表以应用列表项的背景变化
        if (pagerAdapter != null) pagerAdapter.notifyDataSetChanged();
    }

    private void applyThemeBackground() {
        View view = getView();
        if (view == null) return;

        SharedPreferences appPrefs = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        TextView tvTopTitle = view.findViewById(R.id.tv_top_title);
        View recyclerDetails = view.findViewById(R.id.scroll_view_details);

        if (appPrefs.getInt("theme_mode", -1) == 3) {
            view.setBackgroundColor(Color.TRANSPARENT);
            if (tvTopTitle != null) tvTopTitle.setBackgroundColor(Color.TRANSPARENT);
            if (recyclerDetails != null) recyclerDetails.setBackgroundColor(Color.TRANSPARENT);
        } else {
            view.setBackgroundResource(R.color.bar_background);
            if (tvTopTitle != null) tvTopTitle.setBackgroundResource(R.color.bar_background);
            if (recyclerDetails != null) recyclerDetails.setBackgroundResource(R.color.bar_background);
        }
    }

    /**
     * 显示 FAB 按钮
     */
    private void showFab() {
        if (getContext() != null && com.example.budgetapp.util.ThemeConfig.isMiuixMode(getContext())) {
            return;
        }
        if (btnQuickRecord != null && !btnQuickRecord.isShown()) {
            btnQuickRecord.show();
        }
    }

    /**
     * 隐藏 FAB 按钮
     */
    private void hideFab() {
        if (btnQuickRecord != null && btnQuickRecord.isShown()) {
            btnQuickRecord.hide();
        }
    }
    /**
     * 监听 RecyclerView 的滚动事件，根据滚动方向自动显示/隐藏浮动按钮
     */
    private class FabScrollListener extends RecyclerView.OnScrollListener {
        @Override
        public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
            super.onScrolled(recyclerView, dx, dy);
            android.util.Log.d("DetailsFragment", "onScrolled: dy=" + dy + ", isFabVisible=" + isFabVisible);
            if (dy > 5) {
                // 向下滚动，隐藏按钮
                android.util.Log.d("DetailsFragment", "Calling hideFab()");
                hideFab();
            } else if (dy < -5) {
                // 向上滚动，显示按钮
                android.util.Log.d("DetailsFragment", "Calling showFab()");
                showFab();
            }
        }
    }

    /**
     * 监听触摸手势，即使列表内容少不需要滚动，也能响应上下滑动手势
     */
    private class FabGestureListener implements RecyclerView.OnItemTouchListener {
        private android.view.GestureDetector gestureDetector;

        FabGestureListener() {
            gestureDetector = new android.view.GestureDetector(getContext(), new android.view.GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
                    if (Math.abs(distanceY) > Math.abs(distanceX)) {
                        if (distanceY > 5) {
                            // 向下滑动，隐藏按钮
                            hideFab();
                        } else if (distanceY < -5) {
                            // 向上滑动，显示按钮
                            showFab();
                        }
                    }
                    return false;
                }
            });
        }

        @Override
        public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
            gestureDetector.onTouchEvent(e);
            return false;
        }

        @Override
        public void onTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
        }

        @Override
        public void onRequestDisallowInterceptTouchEvent(boolean disallowIntercept) {
        }
    }

    /**
     * 显示单日详情对话框（完全照搬自RecordFragment）
     */
    private void showDateDetailDialog(LocalDate date) {
        AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_transaction_list, null);
        com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(requireContext(), dialogView);
        builder.setView(dialogView);
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        com.example.budgetapp.miuix.MiuixViewStyler.applyHyperOsGlassWindow(requireContext(), dialog.getWindow());

        currentDetailDialog = dialog;

        TextView tvTitle = dialogView.findViewById(R.id.tv_dialog_title);
        if (tvTitle != null) {
            tvTitle.setText(date.format(DateTimeFormatter.ofPattern("yyyy年MM月dd日", Locale.CHINA)));
        }

        currentDetailSummaryTextView = dialogView.findViewById(R.id.tv_dialog_summary);

        RecyclerView rvList = dialogView.findViewById(R.id.rv_detail_list);
        rvList.setLayoutManager(new LinearLayoutManager(getContext()));

        TransactionListAdapter listAdapter = new TransactionListAdapter(transaction -> {
            if ("PREVIEW_BILL".equals(transaction.remark)) {
                Toast.makeText(getContext(), "待扣费账单：到达日期后将自动执行", Toast.LENGTH_SHORT).show();
                return;
            }

            boolean isTransfer = (transaction.type == 2) || "资产互转".equals(transaction.category);
            if (isTransfer) {
                showDeleteTransferDialogFromQuickButton(transaction);
                return;
            }

            LocalDate transDate = Instant.ofEpochMilli(transaction.date).atZone(ZoneId.systemDefault()).toLocalDate();
            showAddOrEditDialog(transaction, transDate);
        });

        listAdapter.setAssets(cachedAssets);
        currentDetailAdapter = listAdapter;
        rvList.setAdapter(listAdapter);

        updateDetailDialogData(date);

        dialogView.findViewById(R.id.btn_add_transaction).setOnClickListener(v -> showAddOrEditDialog(null, date));
        View btnAddOvertime = dialogView.findViewById(R.id.btn_add_overtime);
        if (com.example.budgetapp.util.ThemeConfig.isHideOvertimeEnabled(requireContext())) {
            btnAddOvertime.setVisibility(View.GONE);
        } else {
            btnAddOvertime.setOnClickListener(v -> { dialog.dismiss(); showOvertimeDialog(date); });
        }
        dialogView.findViewById(R.id.btn_close_dialog).setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> {
            currentDetailAdapter = null;
            currentDetailDialog = null;
            currentDetailSummaryTextView = null;
        });
        dialog.show();
    }

    /**
     * 显示删除资产转移记录对话框（从快捷按钮调用）
     */
    private void showDeleteTransferDialogFromQuickButton(Transaction transaction) {
        if (getContext() == null) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        View view = LayoutInflater.from(getContext()).inflate(R.layout.dialog_confirm_delete, null);
        com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(requireContext(), view);
        builder.setView(view);
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        com.example.budgetapp.miuix.MiuixViewStyler.applyHyperOsGlassWindow(requireContext(), dialog.getWindow());

        TextView tvMsg = view.findViewById(R.id.tv_dialog_message);
        if (tvMsg != null) {
            tvMsg.setText("确定要删除这条资产转移记录吗？");
        }

        view.findViewById(R.id.btn_dialog_cancel).setOnClickListener(v -> dialog.dismiss());
        view.findViewById(R.id.btn_dialog_confirm).setOnClickListener(v -> {
            viewModel.deleteTransaction(transaction);
            Toast.makeText(getContext(), "转移记录已删除", Toast.LENGTH_SHORT).show();
            dialog.dismiss();

            if (currentDetailDialog != null && currentDetailDialog.isShowing()) {
                updateDetailDialogData(LocalDate.now());
            }
        });
        dialog.show();
    }

    private androidx.lifecycle.LiveData<List<Transaction>> detailDialogDayLive;

    /**
     * 更新单日详情对话框数据（按单日区间查询，并在切换/重开时移除旧监听防止观察者累积泄漏）
     */
    private void updateDetailDialogData(LocalDate date) {
        if (currentDetailAdapter == null || viewModel == null || !isAdded()) return;
        if (detailDialogDayLive != null) {
            detailDialogDayLive.removeObservers(getViewLifecycleOwner());
        }
        long dayStartMs = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long dayEndExclusiveMs = date.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        detailDialogDayLive = viewModel.getFilteredTransactions(dayStartMs, dayEndExclusiveMs - 1L, null, null, null, null, null);
        detailDialogDayLive.observe(getViewLifecycleOwner(), rangeList -> {
            List<Transaction> dayList = rangeList != null ? new ArrayList<>(rangeList) : new ArrayList<>();

            // 添加自动续费预览
            List<com.example.budgetapp.database.RenewalItem> renewals = assistantConfig.getRenewalList();
            for (com.example.budgetapp.database.RenewalItem item : renewals) {
                if (isRenewalDate(item, date)) {
                    String objectName = item.object;
                    boolean alreadyExecuted = dayList.stream().anyMatch(t ->
                            "自动续费".equals(t.category) && objectName.equals(t.note));

                    if (!alreadyExecuted) {
                        Transaction preview = new Transaction();
                        preview.amount = item.amount;
                        preview.type = 0;
                        preview.category = "自动续费";
                        preview.note = objectName;
                        preview.remark = "PREVIEW_BILL";
                        preview.date = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
                        dayList.add(preview);
                    }
                }
            }

            // 更新汇总信息
            if (currentDetailSummaryTextView != null) {
                double dayIncome = 0;
                double dayExpense = 0;

                for (Transaction t : dayList) {
                    if ("PREVIEW_BILL".equals(t.remark)) continue;

                    boolean isTransfer = (t.type == 2) || "资产互转".equals(t.category);
                    if (isTransfer) continue;

                    if (t.type == 1) {
                        dayIncome += t.amount;
                    } else if (t.type == 0) {
                        dayExpense += t.getEffectiveAmount();
                    }
                }

                if (dayIncome == 0 && dayExpense == 0) {
                    currentDetailSummaryTextView.setVisibility(View.GONE);
                } else {
                    currentDetailSummaryTextView.setVisibility(View.VISIBLE);
                    double dayBalance = dayIncome - dayExpense;

                    int colorExpense = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(getContext(), R.color.expense_green);
                    int colorIncome = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(getContext(), R.color.income_red);
                    int colorBalance = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(getContext(), R.color.app_blue);

                    android.text.SpannableStringBuilder ssb = new android.text.SpannableStringBuilder();

                    if (dayExpense > 0) {
                        String expStr = String.format(Locale.CHINA, "支出: %.2f", dayExpense);
                        int start = ssb.length();
                        ssb.append(expStr);
                        ssb.setSpan(new android.text.style.ForegroundColorSpan(colorExpense), start, ssb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        ssb.append("    ");
                    }
                    if (dayIncome > 0) {
                        String incStr = String.format(Locale.CHINA, "收入: %.2f", dayIncome);
                        int start = ssb.length();
                        ssb.append(incStr);
                        ssb.setSpan(new android.text.style.ForegroundColorSpan(colorIncome), start, ssb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        ssb.append("    ");
                    }
                    String balStr = String.format(Locale.CHINA, "结余: %.2f", dayBalance);
                    int startBal = ssb.length();
                    ssb.append(balStr);
                    ssb.setSpan(new android.text.style.ForegroundColorSpan(colorBalance), startBal, ssb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                    currentDetailSummaryTextView.setText(ssb);
                }
            }
            currentDetailAdapter.setTransactions(dayList);
        });
    }

    /**
     * 显示加班记录对话框（完全照搬自RecordFragment）
     */
    private void showOvertimeDialog(LocalDate date) {
        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext());
        View view = getLayoutInflater().inflate(R.layout.dialog_add_overtime, null);
        com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(requireContext(), view);
        builder.setView(view);
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        com.example.budgetapp.miuix.MiuixViewStyler.applyHyperOsGlassWindow(requireContext(), dialog.getWindow());

        EditText etRate = view.findViewById(R.id.et_hourly_rate);
        EditText etDuration = view.findViewById(R.id.et_duration);
        TextView tvResult = view.findViewById(R.id.tv_calculated_amount);
        Button btnSave = view.findViewById(R.id.btn_save_overtime);
        Button btnCancel = view.findViewById(R.id.btn_cancel_overtime);

        float defaultRate = 0f;
        DayOfWeek day = date.getDayOfWeek();
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) {
            defaultRate = assistantConfig.getHolidayOvertimeRate();
        } else {
            defaultRate = assistantConfig.getWeekdayOvertimeRate();
        }

        if (defaultRate > 0) {
            etRate.setText(String.valueOf(defaultRate));
        }

        etRate.setFilters(new InputFilter[]{new DecimalDigitsInputFilter(2)});

        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                calculateOvertime(etRate, etDuration, tvResult);
            }
        };
        etRate.addTextChangedListener(watcher);
        etDuration.addTextChangedListener(watcher);

        btnSave.setOnClickListener(v -> {
            String rateStr = etRate.getText().toString();
            String durationStr = etDuration.getText().toString();
            if (!rateStr.isEmpty() && !durationStr.isEmpty()) {
                double rate = Double.parseDouble(rateStr);
                double duration = Double.parseDouble(durationStr);
                double amount = rate * duration;

                Transaction t = new Transaction();
                t.date = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
                t.type = 2;
                t.category = "加班";
                t.amount = amount;
                t.note = String.format(Locale.CHINA, "时薪%.2f × %.1f小时", rate, duration);
                viewModel.addTransaction(t);

                Toast.makeText(getContext(), "加班记录已添加", Toast.LENGTH_SHORT).show();
                dialog.dismiss();
            }
        });

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    /**
     * 计算加班费用
     */
    private void calculateOvertime(EditText etRate, EditText etDuration, TextView tvResult) {
        String rateStr = etRate.getText().toString();
        String durationStr = etDuration.getText().toString();
        if (!rateStr.isEmpty() && !durationStr.isEmpty()) {
            try {
                double rate = Double.parseDouble(rateStr);
                double duration = Double.parseDouble(durationStr);
                double amount = rate * duration;
                tvResult.setText(String.format(Locale.CHINA, "计算结果: %.2f", amount));
            } catch (Exception e) {
                tvResult.setText("计算结果: --");
            }
        } else {
            tvResult.setText("计算结果: --");
        }
    }

    /**
     * 判断是否为续费日期（完全照搬自RecordFragment）
     */
    private boolean isRenewalDate(com.example.budgetapp.database.RenewalItem item, LocalDate targetDate) {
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

            if (targetDate.isBefore(startDate)) {
                return false;
            }

            int value = item.durationValue > 0 ? item.durationValue : 1;

            if ("Day".equals(item.durationUnit)) {
                long days = java.time.temporal.ChronoUnit.DAYS.between(startDate, targetDate);
                return days % value == 0;
            } else if ("Week".equals(item.durationUnit)) {
                long days = java.time.temporal.ChronoUnit.DAYS.between(startDate, targetDate);
                return days % (7L * value) == 0;
            } else if ("Month".equals(item.durationUnit)) {
                int diffMonths = (targetDate.getYear() - startDate.getYear()) * 12 + (targetDate.getMonthValue() - startDate.getMonthValue());
                if (diffMonths >= 0 && diffMonths % value == 0) {
                    return startDate.plusMonths(diffMonths).equals(targetDate);
                }
                return false;
            } else if ("Year".equals(item.durationUnit)) {
                int diffYears = targetDate.getYear() - startDate.getYear();
                if (diffYears >= 0 && diffYears % value == 0) {
                    return startDate.plusYears(diffYears).equals(targetDate);
                }
                return false;
            }
        }
        return false;
    }
}
