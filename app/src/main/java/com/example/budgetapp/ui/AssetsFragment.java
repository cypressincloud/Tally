package com.example.budgetapp.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.budgetapp.R;
import android.util.Log;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.AssetCategoryManager;
import com.example.budgetapp.util.AssetIconHelper;
import com.example.budgetapp.util.CurrencyUtils;
import com.example.budgetapp.viewmodel.FinanceViewModel;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class AssetsFragment extends Fragment {

    private FinanceViewModel viewModel;
    private AssistantConfig config;
    private TextView tvTotalAssets, tvTotalLiability, tvTotalLent, tvTotalPendingReimburse, tvListTitle;
    private LinearLayout layoutAssets, layoutLiability, layoutLent;
    private HorizontalScrollView hsvAssetCategoryFilter;
    private ChipGroup cgAssetCategoryFilter;
    private RecyclerView rvAssets;
    private AssetAdapter adapter;
    private List<AssetAccount> allAccounts = new ArrayList<>();
    private String selectedAssetCategoryFilter = "全部";

    // 0: 资产, 1: 负债, 2: 借出
    private int currentType = 0;
    private int currentMainTab = 0; // 0: 我的资产, 1: 我的大件
    private com.example.budgetapp.miuix.MiuixBigItemsHost.Controller bigItemsTabController;
    private com.example.budgetapp.miuix.assets.MiuixAssetsPage miuixAssetsPage;

    // FAB 滚动隐藏相关
    private LinearLayout fabContainer;
    private FabScrollListener fabScrollListener;
    private FabGestureListener fabGestureListener;
    private boolean isFabVisible = true;
    private boolean isFabAnimating = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        config = new AssistantConfig(requireContext());
        viewModel = new ViewModelProvider(requireActivity()).get(FinanceViewModel.class);
        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
            miuixAssetsPage = new com.example.budgetapp.miuix.assets.MiuixAssetsPage(requireActivity(), viewModel);
            return miuixAssetsPage.getView();
        }

        View view = inflater.inflate(R.layout.fragment_assets, container, false);

        initViews(view);

        viewModel.getAllAssets().observe(getViewLifecycleOwner(), list -> {
            this.allAccounts = list;
            updateUI();
        });

        return view;
    }

    private void initViews(View view) {
        tvTotalAssets = view.findViewById(R.id.tv_total_assets);
        tvTotalLiability = view.findViewById(R.id.tv_total_liability);
        tvTotalLent = view.findViewById(R.id.tv_total_lent);
        tvTotalPendingReimburse = view.findViewById(R.id.tv_total_pending_reimburse);
        tvListTitle = view.findViewById(R.id.tv_list_title);

        layoutAssets = view.findViewById(R.id.layout_assets);
        layoutLiability = view.findViewById(R.id.layout_liability);
        layoutLent = view.findViewById(R.id.layout_lent);
        hsvAssetCategoryFilter = view.findViewById(R.id.hsv_asset_category_filter);
        cgAssetCategoryFilter = view.findViewById(R.id.cg_asset_category_filter);

        rvAssets = view.findViewById(R.id.rv_assets_list);
        rvAssets.setLayoutManager(new LinearLayoutManager(getContext()));

        adapter = new AssetAdapter(
                account -> showAddOrEditDialog(account, account.type),
                account -> {
                    // 【修改】允许资产(0)和负债(1)设为默认支付项
                    if (account.type == 0 || account.type == 1) {
                        int currentDefaultId = config.getDefaultAssetId();
                        if (currentDefaultId == account.id) {
                            config.setDefaultAssetId(-1);
                            adapter.setDefaultId(-1);
                            Toast.makeText(getContext(), "已取消默认支付项", Toast.LENGTH_SHORT).show();
                        } else {
                            config.setDefaultAssetId(account.id);
                            adapter.setDefaultId(account.id);
                            Toast.makeText(getContext(), "已设为默认支付项", Toast.LENGTH_SHORT).show();
                        }
                    } else {
                        Toast.makeText(getContext(), "仅支持将资产或负债设为默认支付项", Toast.LENGTH_SHORT).show();
                    }
                }
        );
        rvAssets.setAdapter(adapter);

        view.findViewById(R.id.fab_add_asset).setOnClickListener(v -> {
            // 添加触摸振动反馈
            com.example.budgetapp.util.HapticUtils.tap(v);
            if (currentMainTab == 1) {
                com.example.budgetapp.miuix.MiuixBigItemEditorActivity.startForNew(requireContext());
                return;
            }
            showAddOrEditDialog(null, currentType);
        });

        // 🌟 补齐转移按钮的点击监听
        View fabTransfer = view.findViewById(R.id.fab_transfer_asset);
        if (fabTransfer != null) {
            fabTransfer.setOnClickListener(v -> {
                com.example.budgetapp.util.HapticUtils.tap(v);
                if (allAccounts == null || allAccounts.size() < 2) {
                    Toast.makeText(getContext(), "至少需要两个资产账户才能进行转移", Toast.LENGTH_SHORT).show();
                    return;
                }
                showTransferDialog();
            });
        }

        // 新增转移按钮监听
        view.findViewById(R.id.fab_transfer_asset).setOnClickListener(v -> {
            com.example.budgetapp.util.HapticUtils.tap(v);
            if (allAccounts == null || allAccounts.size() < 2) {
                Toast.makeText(getContext(), "至少需要两个资产账户才能进行转移", Toast.LENGTH_SHORT).show();
                return;
            }
            showTransferDialog();
        });

        layoutAssets.setOnClickListener(v -> switchType(0));
        layoutLiability.setOnClickListener(v -> switchType(1));
        layoutLent.setOnClickListener(v -> switchType(2));
        View layoutPendingReimburse = view.findViewById(R.id.layout_pending_reimburse);
        if (layoutPendingReimburse != null) {
            layoutPendingReimburse.setOnClickListener(v -> {
                com.example.budgetapp.util.HapticUtils.tap(v);
                com.example.budgetapp.miuix.MiuixReimburseActivity.start(requireContext());
            });
        }
        viewModel.getPendingReimburseTransactionsLive().observe(getViewLifecycleOwner(), pendingList -> {
            if (tvTotalPendingReimburse == null || getContext() == null) return;
            double pendingSum = 0.0;
            if (pendingList != null) {
                for (com.example.budgetapp.database.Transaction tx : pendingList) {
                    pendingSum += tx.getPendingReimburseAmount();
                }
            }
            SharedPreferences p = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
            boolean enableCurrency = p.getBoolean("enable_currency", false);
            String sym = enableCurrency ? p.getString("default_currency_symbol", "¥") : "";
            tvTotalPendingReimburse.setText(String.format(java.util.Locale.CHINA, "%s%.2f", sym, pendingSum));
        });

        // 长按「负债」/「借出」进入专属卡片总览与关联账单页（Miuix 与传统主题通用）
        layoutLiability.setOnLongClickListener(v -> {
            com.example.budgetapp.util.HapticUtils.longPress(v);
            com.example.budgetapp.miuix.MiuixDebtLentActivity.start(
                    requireContext(),
                    com.example.budgetapp.miuix.MiuixDebtLentActivity.MODE_LIABILITY
            );
            return true;
        });
        layoutLent.setOnLongClickListener(v -> {
            com.example.budgetapp.util.HapticUtils.longPress(v);
            com.example.budgetapp.miuix.MiuixDebtLentActivity.start(
                    requireContext(),
                    com.example.budgetapp.miuix.MiuixDebtLentActivity.MODE_LENT
            );
            return true;
        });

        // 初始化顶部双 Tab（我的资产 | 我的大件）与我的大件视图
        androidx.compose.ui.platform.ComposeView tabCompose = view.findViewById(R.id.compose_assets_tab_row);
        androidx.compose.ui.platform.ComposeView bigItemsCompose = view.findViewById(R.id.compose_big_items_pane);
        View assetsPane = view.findViewById(R.id.ll_assets_pane);
        if (tabCompose != null && bigItemsCompose != null && assetsPane != null) {
            bigItemsTabController = com.example.budgetapp.miuix.MiuixBigItemsHost.attach(
                    tabCompose,
                    bigItemsCompose,
                    assetsPane,
                    viewModel,
                    tabIdx -> currentMainTab = tabIdx
            );
        }

        // 初始化 FAB 容器和滚动监听器
        fabContainer = view.findViewById(R.id.fab_container);
        fabScrollListener = new FabScrollListener();
        rvAssets.addOnScrollListener(fabScrollListener);
        
        // 添加手势监听器（即使列表内容少也能响应滑动）
        fabGestureListener = new FabGestureListener();
        rvAssets.addOnItemTouchListener(fabGestureListener);
    }

    // 🌟 补齐完整的资产转移弹窗渲染与数据处理逻辑 (分别提示转出/转入)
    private void showTransferDialog() {
        if (getContext() != null && com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
            com.example.budgetapp.miuix.MiuixAssetTransferActivity.start(requireContext());
            return;
        }
        List<AssetAccount> latest = viewModel != null ? viewModel.getAllAssets().getValue() : null;
        if (latest != null) {
            allAccounts = latest;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        View view = LayoutInflater.from(getContext()).inflate(R.layout.dialog_transfer_asset, null);
        com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(requireContext(), view);
        builder.setView(view);
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        android.widget.Spinner spinnerFrom = view.findViewById(R.id.spinner_from_account);
        android.widget.Spinner spinnerTo = view.findViewById(R.id.spinner_to_account);
        EditText etAmount = view.findViewById(R.id.et_transfer_amount);
        EditText etDiscount = view.findViewById(R.id.et_transfer_discount);
        EditText etNote = view.findViewById(R.id.et_transfer_note);
        Button btnCancel = view.findViewById(R.id.btn_cancel);
        Button btnConfirm = view.findViewById(R.id.btn_confirm);
        
        // 【新增】货币转换提示标签（动态创建）
        TextView tvConversionHint = new TextView(getContext());
        tvConversionHint.setTextSize(12);
        tvConversionHint.setTextColor(com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.text_secondary));
        tvConversionHint.setPadding(16, 8, 16, 8);
        tvConversionHint.setVisibility(View.GONE);
        
        // 将其添加到金额输入框下方
        ViewGroup parent = (ViewGroup) etAmount.getParent();
        int index = parent.indexOfChild(etAmount);
        parent.addView(tvConversionHint, index + 1);
        final TextView finalTvConversionHint = tvConversionHint;

        // 🌟 1. 分别为“转出”和“转入”创建数据列表，并插入专属提示词
        List<String> fromAccountNames = new ArrayList<>();
        List<String> toAccountNames = new ArrayList<>();
        fromAccountNames.add("请选择转出账户");
        toAccountNames.add("请选择转入账户");

        for (AssetAccount acc : allAccounts) {
            String symbol = (acc.currencySymbol != null && !acc.currencySymbol.isEmpty()) ? acc.currencySymbol : "¥";
            String accountDisplay = acc.name + " (" + symbol + String.format("%.2f", acc.amount) + ")";
            fromAccountNames.add(accountDisplay);
            toAccountNames.add(accountDisplay);
        }

        // 🌟 2. 抽象出一个创建适配器的方法，让第 0 项（提示词）变成浅色且不可点击
        android.widget.ArrayAdapter<String> fromAdapter = createHintAdapter(fromAccountNames);
        android.widget.ArrayAdapter<String> toAdapter = createHintAdapter(toAccountNames);

        spinnerFrom.setAdapter(fromAdapter);
        spinnerTo.setAdapter(toAdapter);

        // 默认显示为第0项（即提示词）
        spinnerFrom.setSelection(0);
        spinnerTo.setSelection(0);
        
        // 【新增】监听账户选择和金额输入，实时显示货币转换提示
        android.widget.AdapterView.OnItemSelectedListener accountChangeListener = new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                updateCurrencyConversionHint(spinnerFrom, spinnerTo, etAmount, finalTvConversionHint);
            }
            
            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {
                finalTvConversionHint.setVisibility(View.GONE);
            }
        };
        
        spinnerFrom.setOnItemSelectedListener(accountChangeListener);
        spinnerTo.setOnItemSelectedListener(accountChangeListener);
        
        etAmount.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateCurrencyConversionHint(spinnerFrom, spinnerTo, etAmount, finalTvConversionHint);
            }
            
            @Override
            public void afterTextChanged(android.text.Editable s) {}
        });

        btnCancel.setOnClickListener(v -> dialog.dismiss());

        btnConfirm.setOnClickListener(v -> {
            int fromIndex = spinnerFrom.getSelectedItemPosition();
            int toIndex = spinnerTo.getSelectedItemPosition();

            // 拦截未选择的情况 (索引为 0 代表选中的是提示词)
            if (fromIndex == 0 || toIndex == 0) {
                Toast.makeText(getContext(), "请选择转出和转入账户", Toast.LENGTH_SHORT).show();
                return;
            }

            if (fromIndex == toIndex) {
                Toast.makeText(getContext(), "转出和转入账户不能相同", Toast.LENGTH_SHORT).show();
                return;
            }

            String amountStr = etAmount.getText().toString().trim();
            if (amountStr.isEmpty()) {
                Toast.makeText(getContext(), "请输入转账金额", Toast.LENGTH_SHORT).show();
                return;
            }

            double amount;
            try {
                amount = Double.parseDouble(amountStr);
                if (amount <= 0) {
                    Toast.makeText(getContext(), "转账金额必须大于0", Toast.LENGTH_SHORT).show();
                    return;
                }
            } catch (NumberFormatException e) {
                Toast.makeText(getContext(), "金额格式不正确", Toast.LENGTH_SHORT).show();
                return;
            }

            // 【新增】：解析优惠金额
            double discount = 0;
            String discountStr = etDiscount.getText().toString().trim();
            if (!discountStr.isEmpty()) {
                try {
                    discount = Double.parseDouble(discountStr);
                    if (discount < 0) {
                        Toast.makeText(getContext(), "优惠金额不能为负数", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (discount >= amount) {
                        Toast.makeText(getContext(), "优惠金额不能大于或等于转账金额", Toast.LENGTH_SHORT).show();
                        return;
                    }
                } catch (NumberFormatException e) {
                    Toast.makeText(getContext(), "优惠金额格式不正确", Toast.LENGTH_SHORT).show();
                    return;
                }
            }

            // 获取实际账户时，索引需要减 1（因为第 0 项是虚拟的提示词）
            AssetAccount fromAccount = allAccounts.get(fromIndex - 1);
            AssetAccount toAccount = allAccounts.get(toIndex - 1);
            String note = etNote.getText().toString().trim();

            viewModel.transferAsset(fromAccount, toAccount, amount, discount, note);
            Toast.makeText(getContext(), "资产转移成功", Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });

        dialog.show();
    }

    // 🌟 辅助方法：生成带有浅色提示词特效的 ArrayAdapter
    private android.widget.ArrayAdapter<String> createHintAdapter(List<String> dataList) {
        android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<String>(
                getContext(),
                R.layout.item_spinner_dropdown,
                dataList
        ) {
            @Override
            public boolean isEnabled(int position) {
                return position != 0; // 禁用第 0 项点击
            }

            @Override
            public View getDropDownView(int position, View convertView, @NonNull ViewGroup parent) {
                View v = super.getDropDownView(position, convertView, parent);
                TextView tv = (TextView) v;
                if (position == 0) {
                    tv.setTextColor(com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(getContext(), R.color.text_secondary));
                } else {
                    tv.setTextColor(com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(getContext(), R.color.text_primary));
                }
                return v;
            }

            @NonNull
            @Override
            public View getView(int position, View convertView, @NonNull ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                TextView tv = (TextView) v;
                if (position == 0) {
                    tv.setTextColor(com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(getContext(), R.color.text_secondary));
                } else {
                    tv.setTextColor(com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(getContext(), R.color.text_primary));
                }
                return v;
            }
        };
        adapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        return adapter;
    }
    
    /**
     * 【新增】更新货币转换提示
     */
    private void updateCurrencyConversionHint(android.widget.Spinner spinnerFrom, 
                                              android.widget.Spinner spinnerTo, 
                                              EditText etAmount, 
                                              TextView tvHint) {
        // 检查是否启用了货币功能和统一货币模式
        SharedPreferences prefs = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        boolean isCurrencyEnabled = prefs.getBoolean("enable_currency", false);
        boolean singleCurrencyMode = prefs.getBoolean("single_currency_mode", false);
        
        if (!isCurrencyEnabled || !singleCurrencyMode) {
            tvHint.setVisibility(View.GONE);
            return;
        }
        
        int fromIndex = spinnerFrom.getSelectedItemPosition();
        int toIndex = spinnerTo.getSelectedItemPosition();
        
        // 如果任一账户未选择，隐藏提示
        if (fromIndex == 0 || toIndex == 0) {
            tvHint.setVisibility(View.GONE);
            return;
        }
        
        AssetAccount fromAccount = allAccounts.get(fromIndex - 1);
        AssetAccount toAccount = allAccounts.get(toIndex - 1);
        
        String fromSymbol = (fromAccount.currencySymbol != null && !fromAccount.currencySymbol.isEmpty()) 
            ? fromAccount.currencySymbol : "¥";
        String toSymbol = (toAccount.currencySymbol != null && !toAccount.currencySymbol.isEmpty()) 
            ? toAccount.currencySymbol : "¥";
        
        String fromCode = getCurrencyCode(fromSymbol);
        String toCode = getCurrencyCode(toSymbol);
        
        // 如果是相同货币，隐藏提示
        if (fromCode.equals(toCode)) {
            tvHint.setVisibility(View.GONE);
            return;
        }
        
        // 获取输入金额
        String amountStr = etAmount.getText().toString().trim();
        if (amountStr.isEmpty()) {
            tvHint.setVisibility(View.GONE);
            return;
        }
        
        try {
            double amount = Double.parseDouble(amountStr);
            if (amount <= 0) {
                tvHint.setVisibility(View.GONE);
                return;
            }
            
            // 异步获取汇率并显示转换后金额
            com.example.budgetapp.util.ExchangeRateManager rateManager = 
                new com.example.budgetapp.util.ExchangeRateManager(getContext());
            
            rateManager.getExchangeRate(fromCode, toCode, new com.example.budgetapp.util.ExchangeRateManager.ExchangeRateCallback() {
                @Override
                public void onSuccess(double rate) {
                    if (getActivity() != null) {
                        getActivity().runOnUiThread(() -> {
                            double convertedAmount = amount * rate;
                            String hint = String.format("💱 汇率转换: %s%.2f ≈ %s%.2f (汇率: 1:%s)", 
                                fromSymbol, amount, toSymbol, convertedAmount, String.format("%.4f", rate));
                            tvHint.setText(hint);
                            tvHint.setVisibility(View.VISIBLE);
                        });
                    }
                }
                
                @Override
                public void onError(String error) {
                    if (getActivity() != null) {
                        getActivity().runOnUiThread(() -> {
                            tvHint.setText("⚠️ 汇率获取失败，将使用缓存汇率");
                            tvHint.setVisibility(View.VISIBLE);
                        });
                    }
                }
            });
        } catch (NumberFormatException e) {
            tvHint.setVisibility(View.GONE);
        }
    }

    private void updateAssetCategoryFilterBar() {
        if (getContext() == null || hsvAssetCategoryFilter == null || cgAssetCategoryFilter == null) {
            return;
        }

        boolean enabled = AssetCategoryManager.isEnabled(requireContext());
        boolean shouldShow = enabled && currentType == 0;
        if (!shouldShow) {
            selectedAssetCategoryFilter = "全部";
            hsvAssetCategoryFilter.setVisibility(View.GONE);
            cgAssetCategoryFilter.removeAllViews();
            return;
        }

        hsvAssetCategoryFilter.setVisibility(View.VISIBLE);
        cgAssetCategoryFilter.removeAllViews();

        List<String> categories = AssetCategoryManager.getCategories(requireContext());
        if (!"全部".equals(selectedAssetCategoryFilter) && !categories.contains(selectedAssetCategoryFilter)) {
            selectedAssetCategoryFilter = "全部";
        }

        addAssetCategoryChip("全部");
        for (String category : categories) {
            addAssetCategoryChip(category);
        }
    }

    private void addAssetCategoryChip(String label) {
        if (getContext() == null || cgAssetCategoryFilter == null) {
            return;
        }

        int bgDefault = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.cat_unselected_bg);
        int bgChecked = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.app_blue);
        int textDefault = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.text_primary);
        int textChecked = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.cat_selected_text);
        int[][] states = new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}};

        Chip chip = new Chip(requireContext());
        chip.setText(label);
        chip.setCheckable(true);
        chip.setClickable(true);
        chip.setChipBackgroundColor(new ColorStateList(states, new int[]{bgChecked, bgDefault}));
        chip.setTextColor(new ColorStateList(states, new int[]{textChecked, textDefault}));
        chip.setChipStrokeWidth(0);
        chip.setCheckedIconVisible(false);
        chip.setChecked(label.equals(selectedAssetCategoryFilter));
        chip.setOnClickListener(v -> {
            selectedAssetCategoryFilter = label;
            refreshList();
        if (bigItemsTabController != null) {
            bigItemsTabController.notifyVisible();
        }
        });
        cgAssetCategoryFilter.addView(chip);
    }

    private void switchType(int type) {
        if (bigItemsTabController != null) {
            bigItemsTabController.setFirstTabTitle(type == 1 ? "我的负债" : (type == 2 ? "我的借出" : "我的资产"));
            if (currentMainTab != 0) {
                bigItemsTabController.selectTab(0);
            }
        }
        if (currentType != type) {
            currentType = type;
            refreshList();
        if (bigItemsTabController != null) {
            bigItemsTabController.notifyVisible();
        }
        }
    }

    private void updateUI() {
        if (allAccounts == null) return;

        SharedPreferences prefs = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        boolean isCurrencyEnabled = prefs.getBoolean("enable_currency", false);

        if (!isCurrencyEnabled) {
            // ================== 单一币种逻辑 ==================
            double totalAsset = 0;
            double totalLiability = 0;
            double totalLent = 0;

            for (AssetAccount acc : allAccounts) {
                // 1. 统计各自的分类总额（不论是否计入总资产，面板上的负债/借出总额应如实显示）
                if (acc.type == 1 || acc.type == 4) {
                    totalLiability += acc.amount; // 负债和分期都计入负债统计
                } else if (acc.type == 2) {
                    totalLent += acc.amount;
                }

                // 2. 统计顶部的大字"总资产"（根据是否勾选了计入总资产来加减）
                if (acc.isIncludedInTotal) {
                    if (acc.type == 0 || acc.type == 3) {
                        totalAsset += acc.amount; // 资产和理财
                    } else if (acc.type == 2) {
                        totalAsset += acc.amount; // 借出
                    } else if (acc.type == 1 || acc.type == 4) {
                        totalAsset -= acc.amount; // 负债和分期（减少总资产）
                    }
                }
            }

            // 恢复默认大字体
            tvTotalAssets.setTextSize(30);
            com.example.budgetapp.miuix.MiuixViewStyler.setAnimatedMoneyText(tvTotalAssets, String.format("%.2f", totalAsset));
            com.example.budgetapp.miuix.MiuixViewStyler.setAnimatedMoneyText(tvTotalLiability, String.format("%.2f", totalLiability));
            com.example.budgetapp.miuix.MiuixViewStyler.setAnimatedMoneyText(tvTotalLent, String.format("%.2f", totalLent));

        } else {
                        // ================== 多币种逻辑 ==================
            boolean singleCurrencyMode = prefs.getBoolean("single_currency_mode", false);
            String defaultCode = prefs.getString("default_currency_code", "CNY");
            String defaultSymbol = prefs.getString("default_currency_symbol", "¥");

            if (singleCurrencyMode) {
                // ===== 统一货币模式：将所有币种按汇率转换为默认币种 =====
                // 显示加载状态
                tvTotalAssets.setText(defaultSymbol + " 计算中...");
                tvTotalLiability.setText(defaultSymbol + " 计算中...");
                tvTotalLent.setText(defaultSymbol + " 计算中...");
                
                // 使用汇率管理器异步获取汇率并计算
                com.example.budgetapp.util.ExchangeRateManager rateManager = 
                    new com.example.budgetapp.util.ExchangeRateManager(getContext());
                
                // 收集所有需要转换的货币
                Map<String, Double> assetAmounts = new HashMap<>();
                Map<String, Double> liabilityAmounts = new HashMap<>();
                Map<String, Double> lentAmounts = new HashMap<>();
                
                for (AssetAccount acc : allAccounts) {
                    String currencyCode = getCurrencyCode(acc.currencySymbol);
                    
                    // 分类统计
                    if (acc.type == 1 || acc.type == 4) {
                        liabilityAmounts.put(currencyCode, 
                            liabilityAmounts.getOrDefault(currencyCode, 0.0) + acc.amount);
                    } else if (acc.type == 2) {
                        lentAmounts.put(currencyCode, 
                            lentAmounts.getOrDefault(currencyCode, 0.0) + acc.amount);
                    }
                    
                    // 总资产统计
                    if (acc.isIncludedInTotal) {
                        double currentAmount = assetAmounts.getOrDefault(currencyCode, 0.0);
                        if (acc.type == 0 || acc.type == 3 || acc.type == 2) {
                            assetAmounts.put(currencyCode, currentAmount + acc.amount);
                        } else if (acc.type == 1 || acc.type == 4) {
                            assetAmounts.put(currencyCode, currentAmount - acc.amount);
                        }
                    }
                }
                
                // 异步转换总资产
                rateManager.convertAmounts(assetAmounts, defaultCode, new com.example.budgetapp.util.ExchangeRateManager.ConvertCallback() {
                    @Override
                    public void onSuccess(double convertedAmount) {
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(() -> {
                                tvTotalAssets.setTextSize(30);
                                com.example.budgetapp.miuix.MiuixViewStyler.setAnimatedMoneyText(tvTotalAssets, defaultSymbol + String.format("%.2f", convertedAmount));
                            });
                        }
                    }
                    
                    @Override
                    public void onError(String error) {
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(() -> {
                                tvTotalAssets.setText(defaultSymbol + " 网络错误");
                                Toast.makeText(getContext(), "汇率获取失败: " + error, Toast.LENGTH_SHORT).show();
                            });
                        }
                    }
                });
                
                // 异步转换负债
                rateManager.convertAmounts(liabilityAmounts, defaultCode, new com.example.budgetapp.util.ExchangeRateManager.ConvertCallback() {
                    @Override
                    public void onSuccess(double convertedAmount) {
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(() -> {
                                com.example.budgetapp.miuix.MiuixViewStyler.setAnimatedMoneyText(tvTotalLiability, defaultSymbol + String.format("%.2f", convertedAmount));
                            });
                        }
                    }
                    
                    @Override
                    public void onError(String error) {
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(() -> {
                                tvTotalLiability.setText(defaultSymbol + " -");
                            });
                        }
                    }
                });
                
                // 异步转换借出
                rateManager.convertAmounts(lentAmounts, defaultCode, new com.example.budgetapp.util.ExchangeRateManager.ConvertCallback() {
                    @Override
                    public void onSuccess(double convertedAmount) {
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(() -> {
                                com.example.budgetapp.miuix.MiuixViewStyler.setAnimatedMoneyText(tvTotalLent, defaultSymbol + String.format("%.2f", convertedAmount));
                            });
                        }
                    }
                    
                    @Override
                    public void onError(String error) {
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(() -> {
                                tvTotalLent.setText(defaultSymbol + " -");
                            });
                        }
                    }
                });

            } else {
                // ===== 原有分币种显示逻辑 =====
            Map<String, Double> assetMap = new TreeMap<>();
            Map<String, Double> liabilityMap = new TreeMap<>();
            Map<String, Double> lentMap = new TreeMap<>();

            for (AssetAccount acc : allAccounts) {
                String symbol = (acc.currencySymbol != null && !acc.currencySymbol.isEmpty()) ? acc.currencySymbol : "¥";

                // 1. 统计各自的分类总额
                if (acc.type == 1 || acc.type == 4) {
                    liabilityMap.put(symbol, liabilityMap.getOrDefault(symbol, 0.0) + acc.amount);
                } else if (acc.type == 2) {
                    lentMap.put(symbol, lentMap.getOrDefault(symbol, 0.0) + acc.amount);
                }

                // 2. 统计顶部的大学"总资产"
                if (acc.isIncludedInTotal) {
                double currentTotal = assetMap.getOrDefault(symbol, 0.0);
                if (acc.type == 0 || acc.type == 3) {
                    currentTotal += acc.amount; // 资产和理财
                } else if (acc.type == 2) {
                    currentTotal += acc.amount; // 借出
                } else if (acc.type == 1 || acc.type == 4) {
                    currentTotal -= acc.amount; // 负债和分期
                }
                assetMap.put(symbol, currentTotal);
                }
            }

            // 如果包含多个币种，缩小字体以容纳更多内容
            if (assetMap.size() > 1) {
                tvTotalAssets.setTextSize(20);
            } else {
                tvTotalAssets.setTextSize(30);
            }

            com.example.budgetapp.miuix.MiuixViewStyler.setAnimatedMoneyText(tvTotalAssets, formatMultiCurrency(assetMap));
            com.example.budgetapp.miuix.MiuixViewStyler.setAnimatedMoneyText(tvTotalLiability, formatMultiCurrency(liabilityMap));
            com.example.budgetapp.miuix.MiuixViewStyler.setAnimatedMoneyText(tvTotalLent, formatMultiCurrency(lentMap));
            }
        }

        refreshList();
        if (bigItemsTabController != null) {
            bigItemsTabController.notifyVisible();
        }
    }

private String formatMultiCurrency(Map<String, Double> map) {
        if (map.isEmpty()) return "0.00";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Double> entry : map.entrySet()) {
            if (sb.length() > 0) sb.append("  "); // 使用两个空格分隔，增加可读性
            sb.append(entry.getKey()).append(String.format("%.2f", entry.getValue()));
        }
        return sb.toString();
    }

    private void refreshList() {
        updateAssetCategoryFilterBar();

        // 读取"总资产显示所有资产"开关状态
        SharedPreferences assetPrefs = requireContext().getSharedPreferences("asset_display_prefs", Context.MODE_PRIVATE);
        boolean showAllAssets = assetPrefs.getBoolean("show_all_assets_in_total", false);
        
        List<AssetAccount> filteredList = new ArrayList<>();
        
        if (currentType == 0 && showAllAssets) {
            // 开关开启时，在"我的资产"页面显示所有类型的资产
            for (AssetAccount acc : allAccounts) {
                if ("全部".equals(selectedAssetCategoryFilter)
                        || selectedAssetCategoryFilter.equals(acc.assetCategory)) {
                    filteredList.add(acc);
                }
            }
        } else {
            // 开关关闭时，按原有逻辑筛选
            for (AssetAccount acc : allAccounts) {
                // 当选中资产(0)时，同时显示普通资产(0)和理财(3)
                if (currentType == 0 && (acc.type == 0 || acc.type == 3)) {
                    if ("全部".equals(selectedAssetCategoryFilter)
                            || selectedAssetCategoryFilter.equals(acc.assetCategory)) {
                        filteredList.add(acc);
                    }
                } 
                // 【新增】当选中负债(1)时，同时显示普通负债(1)和分期(4)
                else if (currentType == 1 && (acc.type == 1 || acc.type == 4)) {
                    filteredList.add(acc);
                }
                else if (acc.type == currentType) {
                    filteredList.add(acc);
                }
            }
        }

        // 【新增排序逻辑】
        // 当处于“我的资产”页面时，将理财(type=3)沉底，普通资产(type=0)置顶
        if (currentType == 0) {
            java.util.Collections.sort(filteredList, new java.util.Comparator<AssetAccount>() {
                @Override
                public int compare(AssetAccount o1, AssetAccount o2) {
                    return Integer.compare(o1.type, o2.type);
                }
            });
        }

        adapter.setDefaultId(config.getDefaultAssetId());
        adapter.setData(filteredList);

        if (currentType == 0) {
            tvListTitle.setText("我的资产");
        } else if (currentType == 1) {
            tvListTitle.setText("我的负债");
        } else {
            tvListTitle.setText("我的借出");
        }
    }

    private void showDatePickerDialog(long currentDateMillis, java.util.function.Consumer<Long> onDateSelected) {
        if (getContext() == null) return;
        java.time.LocalDate baseDate = java.time.Instant.ofEpochMilli(currentDateMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(getContext())) {
            com.example.budgetapp.miuix.MiuixDatePickerHelper.showDatePicker(
                    getContext(),
                    baseDate.getYear(),
                    baseDate.getMonthValue(),
                    baseDate.getDayOfMonth(),
                    (year, month, day) -> {
                        java.time.LocalDate selected = java.time.LocalDate.of(year, month, day);
                        long millis = selected.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
                        onDateSelected.accept(millis);
                    }
            );
            return;
        }
        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(getContext());
        dialog.setContentView(R.layout.dialog_bottom_date_picker);

        dialog.setOnShowListener(d -> {
            View bottomSheet = ((com.google.android.material.bottomsheet.BottomSheetDialog) d).findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) bottomSheet.setBackgroundResource(android.R.color.transparent);
        });

        android.widget.NumberPicker npYear = dialog.findViewById(R.id.np_year);
        android.widget.NumberPicker npMonth = dialog.findViewById(R.id.np_month);
        android.widget.NumberPicker npDay = dialog.findViewById(R.id.np_day);
        TextView tvPreview = dialog.findViewById(R.id.tv_date_preview);
        Button btnCancel = dialog.findViewById(R.id.btn_cancel);
        Button btnConfirm = dialog.findViewById(R.id.btn_confirm);

        npYear.setMinValue(2000);
        npYear.setMaxValue(2050);
        npYear.setValue(baseDate.getYear());

        npMonth.setMinValue(1);
        npMonth.setMaxValue(12);
        npMonth.setValue(baseDate.getMonthValue());

        npDay.setMinValue(1);
        npDay.setMaxValue(java.time.YearMonth.of(baseDate.getYear(), baseDate.getMonthValue()).lengthOfMonth());
        npDay.setValue(baseDate.getDayOfMonth());

        android.widget.NumberPicker.OnValueChangeListener listener = (picker, oldVal, newVal) -> {
            int maxDays = java.time.YearMonth.of(npYear.getValue(), npMonth.getValue()).lengthOfMonth();
            if (npDay.getMaxValue() != maxDays) {
                npDay.setMaxValue(maxDays);
                if (npDay.getValue() > maxDays) npDay.setValue(maxDays);
            }
            try {
                java.time.LocalDate d = java.time.LocalDate.of(npYear.getValue(), npMonth.getValue(), npDay.getValue());
                tvPreview.setText(d.format(java.time.format.DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", java.util.Locale.CHINA)));
            } catch (Exception ignored) {}
        };

        npYear.setOnValueChangedListener(listener);
        npMonth.setOnValueChangedListener(listener);
        npDay.setOnValueChangedListener(listener);

        try {
            tvPreview.setText(baseDate.format(java.time.format.DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", java.util.Locale.CHINA)));
        } catch (Exception ignored) {}

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            java.time.LocalDate selected = java.time.LocalDate.of(npYear.getValue(), npMonth.getValue(), npDay.getValue());
            long millis = selected.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
            onDateSelected.accept(millis);
            dialog.dismiss();
        });
        dialog.show();
    }

    private void showAddOrEditDialog(AssetAccount existing, int initType) {
        if (getContext() != null && com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
            if (existing == null) {
                com.example.budgetapp.miuix.MiuixAssetEditorActivity.startForNew(requireContext(), initType);
            } else {
                com.example.budgetapp.miuix.MiuixAssetEditorActivity.startForEdit(requireContext(), existing.id);
            }
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        View view = LayoutInflater.from(getContext()).inflate(R.layout.dialog_add_asset, null);
        com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(requireContext(), view);
        builder.setView(view);
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        TextView tvTitle = view.findViewById(R.id.tv_dialog_title);
        // 【修改】将 RadioGroup 改为 Spinner
        android.widget.Spinner spinnerType = view.findViewById(R.id.spinner_asset_type);
        EditText etName = view.findViewById(R.id.et_asset_name);
        EditText etAmount = view.findViewById(R.id.et_asset_amount);
        Button btnCurrency = view.findViewById(R.id.btn_currency);
        Button btnCancel = view.findViewById(R.id.btn_cancel);
        Button btnSave = view.findViewById(R.id.btn_save);
        Button btnDelete = view.findViewById(R.id.btn_delete);

        // 【新增】图标相关控件
        android.widget.ImageView ivAssetIconPreview = view.findViewById(R.id.iv_asset_icon_preview);
        TextView tvAssetIconStatus = view.findViewById(R.id.tv_asset_icon_status);
        Button btnAssetIconEditor = view.findViewById(R.id.btn_asset_icon_editor);

        // 【新增】分期输入表单控件
        LinearLayout layoutInstallment = view.findViewById(R.id.layout_installment_fields);
        EditText etTotalInstallments = view.findViewById(R.id.et_total_installments);
        EditText etInstallmentAmount = view.findViewById(R.id.et_installment_amount);
        TextView tvTotalAmountDisplay = view.findViewById(R.id.tv_total_amount_display);

        // 【新增 1】初始化 Spinner
        android.widget.Spinner spinnerInclude = view.findViewById(R.id.spinner_include_in_total);
        android.widget.ArrayAdapter<String> includeAdapter = new android.widget.ArrayAdapter<>(
                getContext(),
                R.layout.item_spinner_dropdown,
                new String[]{"计入总资产", "不计入总资产"}
        );
        includeAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        spinnerInclude.setAdapter(includeAdapter);

        // 【修改】初始化颜色 Spinner，增加“自定义”
        android.widget.Spinner spinnerColor = view.findViewById(R.id.spinner_asset_color);
        android.widget.ArrayAdapter<String> colorAdapter = new android.widget.ArrayAdapter<>(
                getContext(),
                R.layout.item_spinner_dropdown,
                new String[]{"默认颜色", "红色背景", "绿色背景", "自定义"} // <-- 新增自定义
        );
        colorAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        spinnerColor.setAdapter(colorAdapter);

        android.widget.Spinner spinnerAssetCategory = view.findViewById(R.id.spinner_asset_category);
        boolean isAssetCategoryEnabled = AssetCategoryManager.isEnabled(requireContext());
        List<String> assetCategories = new ArrayList<>();
        assetCategories.add("资产分类：未分类");
        assetCategories.addAll(AssetCategoryManager.getCategories(requireContext()));
        android.widget.ArrayAdapter<String> assetCategoryAdapter = new android.widget.ArrayAdapter<>(
                getContext(),
                R.layout.item_spinner_dropdown,
                assetCategories
        );
        assetCategoryAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        spinnerAssetCategory.setAdapter(assetCategoryAdapter);
        spinnerAssetCategory.setVisibility(isAssetCategoryEnabled ? View.VISIBLE : View.GONE);

        // 用来临时保存用户在弹窗中输入的颜色
        final String[] tempCustomColor = {existing != null && existing.customColorHex != null ? existing.customColorHex : ""};
        final String[] tempSvgIcon = {existing != null ? AssetIconHelper.normalizeSvg(existing.svgIcon) : ""};

        // 【新增】初始化图标预览和编辑器
        updateAssetIconPreview(ivAssetIconPreview, tvAssetIconStatus, tempSvgIcon[0]);
        btnAssetIconEditor.setOnClickListener(v -> AssetIconHelper.showSvgEditorDialog(
                requireContext(),
                etName.getText().toString().trim(),
                tempSvgIcon[0],
                svgCode -> {
                    tempSvgIcon[0] = svgCode;
                    updateAssetIconPreview(ivAssetIconPreview, tvAssetIconStatus, tempSvgIcon[0]);
                }
        ));

        spinnerColor.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            boolean isFirstInit = true; // 防止回显数据时自动触发弹窗
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (isFirstInit) { isFirstInit = false; return; }
                if (position == 3) { // 选择了“自定义”
                    showCustomColorDialog(tempCustomColor[0], new OnColorInputListener() {
                        @Override
                        public void onColorSet(String hexColor) {
                            tempCustomColor[0] = hexColor;
                        }
                        @Override
                        public void onCancel() {
                            spinnerColor.setSelection(0); // 取消则退回“默认”
                        }
                    });
                }
            }
            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });

        // 理财专用的控件 (更新为 Spinner 和 EditText)
        LinearLayout layoutInvestment = view.findViewById(R.id.layout_investment_details);
        android.widget.Spinner spinnerDepositType = view.findViewById(R.id.spinner_deposit_type);
        android.widget.Spinner spinnerInterestType = view.findViewById(R.id.spinner_interest_type);
        EditText etDuration = view.findViewById(R.id.et_duration);
        EditText etRate = view.findViewById(R.id.et_interest_rate);
        EditText etDepositDate = view.findViewById(R.id.et_deposit_date); // 新增存入时间控件
        EditText etExpected = view.findViewById(R.id.et_expected_total);

        // 初始化下拉框的数据 (应用统一的下拉样式 R.layout.item_spinner_dropdown)
        android.widget.ArrayAdapter<String> depositAdapter = new android.widget.ArrayAdapter<>(
                getContext(),
                R.layout.item_spinner_dropdown,
                new String[]{"定期", "活期"}
        );
        depositAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        spinnerDepositType.setAdapter(depositAdapter);

        android.widget.ArrayAdapter<String> interestAdapter = new android.widget.ArrayAdapter<>(
                getContext(),
                R.layout.item_spinner_dropdown,
                new String[]{"单利", "复利"}
        );
        interestAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        spinnerInterestType.setAdapter(interestAdapter);

        SharedPreferences prefs = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        boolean isCurrencyEnabled = prefs.getBoolean("enable_currency", false);

        if (isCurrencyEnabled) {
            btnCurrency.setVisibility(View.VISIBLE);
            if (existing != null && existing.currencySymbol != null && !existing.currencySymbol.isEmpty()) {
                btnCurrency.setText(existing.currencySymbol);
            } else {
                btnCurrency.setText("¥");
            }
            btnCurrency.setOnClickListener(v -> CurrencyUtils.showCurrencyDialog(getContext(), btnCurrency, false));
        } else {
            btnCurrency.setVisibility(View.GONE);
        }

        // 处理存入时间的逻辑
        final long[] currentDepositMillis = {System.currentTimeMillis()};
        java.text.SimpleDateFormat sdfDate = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA);

        // 初始化已有数据
        if (existing != null) {
            etName.setText(existing.name);
            etAmount.setText(String.format("%.2f", existing.amount)); // 修改为保留两位小数
            btnCancel.setVisibility(View.GONE);
            btnDelete.setVisibility(View.VISIBLE);

            // 【新增 2】回显是否计入总资产 (0:计入, 1:不计入)
            spinnerInclude.setSelection(existing.isIncludedInTotal ? 0 : 1);

            // ========== 新增代码：回显颜色选择 ==========
            spinnerColor.setSelection(existing.colorType);
            // ===========================================

            if (isAssetCategoryEnabled && existing.assetCategory != null && !existing.assetCategory.isEmpty()) {
                int selectedIndex = assetCategories.indexOf(existing.assetCategory);
                if (selectedIndex >= 0) {
                    spinnerAssetCategory.setSelection(selectedIndex);
                }
            }

            // 回显理财数据
            if (existing.type == 3) {
                spinnerDepositType.setSelection(existing.isFixedTerm ? 0 : 1);
                spinnerInterestType.setSelection(existing.isCompoundInterest ? 1 : 0);
                etDuration.setText(String.valueOf(existing.durationMonths));
                etRate.setText(String.valueOf(existing.interestRate));
                if (existing.depositDate > 0) {
                    currentDepositMillis[0] = existing.depositDate;
                }
                etExpected.setText(String.format("预计结算资产: %.2f", existing.expectedReturn));
            }

            // 【新增】回显分期数据
            if (existing != null && existing.type == 4) {
                etTotalInstallments.setText(String.valueOf(existing.totalInstallments));
                etInstallmentAmount.setText(String.format("%.2f", existing.installmentAmount));
            }

        } else {
            btnCancel.setVisibility(View.VISIBLE);
            btnDelete.setVisibility(View.GONE);
        }

        // 无论新增还是修改，初始化显示存入时间
        etDepositDate.setText("存入时间: " + sdfDate.format(new java.util.Date(currentDepositMillis[0])));

        // 呼出日期选择器
        etDepositDate.setOnClickListener(v -> {
            showDatePickerDialog(currentDepositMillis[0], newMillis -> {
                currentDepositMillis[0] = newMillis;
                etDepositDate.setText("存入时间: " + sdfDate.format(new java.util.Date(currentDepositMillis[0])));
            });
        });

        // 动态计算理财预期收益的逻辑
        Runnable calculateExpected = () -> {
            try {
                String amountStr = etAmount.getText().toString().trim();
                String durationStr = etDuration.getText().toString().trim();
                String rateStr = etRate.getText().toString().trim();

                if (!amountStr.isEmpty() && !durationStr.isEmpty() && !rateStr.isEmpty()) {
                    double principal = Double.parseDouble(amountStr);
                    double annualRate = Double.parseDouble(rateStr) / 100.0;
                    int months = Integer.parseInt(durationStr);

                    double expected = 0;
                    // 判断是否选择复利（1 为复利，0 为单利）
                    if (spinnerInterestType.getSelectedItemPosition() == 1) {
                        expected = principal * Math.pow(1 + (annualRate / 12.0), months);
                    } else {
                        expected = principal + (principal * annualRate * (months / 12.0));
                    }

                    etExpected.setText(String.format("预计结算资产: %.2f", expected));
                } else {
                    etExpected.setText("预计结算资产: 0.00");
                }
            } catch (Exception e) {
                etExpected.setText("预计结算资产: 0.00");
            }
        };

        // 监听本金、时长、利率的输入变化
        android.text.TextWatcher watcher = new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) { calculateExpected.run(); }
        };
        etAmount.addTextChangedListener(watcher);
        etDuration.addTextChangedListener(watcher);
        etRate.addTextChangedListener(watcher);

        // 监听下拉框选项变化
        android.widget.AdapterView.OnItemSelectedListener spinnerListener = new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                calculateExpected.run();
            }
            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        };
        spinnerDepositType.setOnItemSelectedListener(spinnerListener);
        spinnerInterestType.setOnItemSelectedListener(spinnerListener);

        // 【新增】分期金额自动计算
        android.text.TextWatcher installmentWatcher = new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(android.text.Editable s) {
                try {
                    int periods = etTotalInstallments.getText().toString().isEmpty() ? 0
                            : Integer.parseInt(etTotalInstallments.getText().toString());
                    double amount = etInstallmentAmount.getText().toString().isEmpty() ? 0.0
                            : Double.parseDouble(etInstallmentAmount.getText().toString());
                    double total = periods * amount;
                    tvTotalAmountDisplay.setText(String.format("总金额：¥%.2f", total));
                } catch (Exception e) {
                    tvTotalAmountDisplay.setText("总金额：¥0.00");
                }
            }
        };
        etTotalInstallments.addTextChangedListener(installmentWatcher);
        etInstallmentAmount.addTextChangedListener(installmentWatcher);

        // 【修改】切换资产类型时的 UI 更新（改为 Spinner 逻辑）
        Runnable updateLabels = () -> {
            int selectedPosition = spinnerType.getSelectedItemPosition();
            // 0:资产, 1:理财, 2:负债, 3:借出, 4:分期
            String titleSuffix = "";
            String nameHint = "";
            String amountHint = "";
            layoutInvestment.setVisibility(View.GONE);
            layoutInstallment.setVisibility(View.GONE);
            etAmount.setVisibility(View.VISIBLE);

            if (selectedPosition == 0) { // 资产
                titleSuffix = "资产";
                nameHint = "资产名称";
                amountHint = "资产金额";
            } else if (selectedPosition == 1) { // 理财
                titleSuffix = "理财";
                nameHint = "理财产品或银行名称";
                amountHint = "理财本金";
                layoutInvestment.setVisibility(View.VISIBLE);
                calculateExpected.run();
            } else if (selectedPosition == 2) { // 负债
                titleSuffix = "负债";
                nameHint = "负债对象";
                amountHint = "负债金额";
            } else if (selectedPosition == 3) { // 借出
                titleSuffix = "借出";
                nameHint = "借款对象";
                amountHint = "借出金额";
            } else if (selectedPosition == 4) { // 分期
                titleSuffix = "分期";
                nameHint = "分期对象";
                amountHint = "";
                layoutInstallment.setVisibility(View.VISIBLE);
                etAmount.setVisibility(View.GONE); // 隐藏普通金额输入
            }

            if (existing == null) {
                if (selectedPosition == 0) { // 资产
                    spinnerInclude.setSelection(0);
                } else {
                    spinnerInclude.setSelection(1);
                }
            }

            tvTitle.setText((existing == null ? "添加" : "修改") + titleSuffix);
            etName.setHint(nameHint);
            etAmount.setHint(amountHint);
        };

        // 【修改】Spinner 选择监听
        spinnerType.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                updateLabels.run();
            }
            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });

        // 【修改】设置初始选中项（type -> spinner position）
        int targetType = (existing != null) ? existing.type : initType;
        int spinnerPosition = 0;
        if (targetType == 0) spinnerPosition = 0;      // 资产
        else if (targetType == 1) spinnerPosition = 2; // 负债
        else if (targetType == 2) spinnerPosition = 3; // 借出
        else if (targetType == 3) spinnerPosition = 1; // 理财
        else if (targetType == 4) spinnerPosition = 4; // 分期
        spinnerType.setSelection(spinnerPosition);

        updateLabels.run();

        btnCancel.setOnClickListener(v -> dialog.dismiss());

        btnDelete.setOnClickListener(v -> {
            AlertDialog.Builder delBuilder = new AlertDialog.Builder(getContext());
            View delView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_confirm_delete, null);
            delBuilder.setView(delView);
            AlertDialog delDialog = delBuilder.create();
            if (delDialog.getWindow() != null) delDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

            TextView tvMsg = delView.findViewById(R.id.tv_dialog_message);
            tvMsg.setText("确定要删除记录 “" + existing.name + "” 吗？\n相关记录可能无法正确显示。");

            delView.findViewById(R.id.btn_dialog_cancel).setOnClickListener(dv -> delDialog.dismiss());
            delView.findViewById(R.id.btn_dialog_confirm).setOnClickListener(dv -> {
                viewModel.deleteAsset(existing);
                delDialog.dismiss();
                dialog.dismiss();
            });

            delDialog.show();
        });

        btnSave.setOnClickListener(v -> {
            String name = etName.getText().toString().trim();
            if (name.isEmpty()) {
                Toast.makeText(getContext(), "请输入名称", Toast.LENGTH_SHORT).show();
                return;
            }

            // 【修改】获取选中的类型（spinner position -> type）
            int selectedPosition = spinnerType.getSelectedItemPosition();
            int finalType = 0;
            if (selectedPosition == 0) finalType = 0;      // 资产
            else if (selectedPosition == 1) finalType = 3; // 理财
            else if (selectedPosition == 2) finalType = 1; // 负债
            else if (selectedPosition == 3) finalType = 2; // 借出
            else if (selectedPosition == 4) finalType = 4; // 分期

            // 【修改】分期类型不需要验证 amount 字段
            double amount = 0;
            if (finalType != 4) {
                String amountStr = etAmount.getText().toString().trim();
                if (amountStr.isEmpty()) {
                    Toast.makeText(getContext(), "请输入金额", Toast.LENGTH_SHORT).show();
                    return;
                }
                try { 
                    amount = Double.parseDouble(amountStr); 
                } catch (NumberFormatException e) { 
                    Toast.makeText(getContext(), "金额格式不正确", Toast.LENGTH_SHORT).show();
                    return; 
                }
            }

            String symbol = isCurrencyEnabled ? btnCurrency.getText().toString() : "¥";

            AssetAccount accountToSave = (existing == null) ? new AssetAccount(name, amount, finalType) : existing;
            accountToSave.name = name;
            accountToSave.amount = amount;
            accountToSave.type = finalType;
            accountToSave.currencySymbol = symbol;
            accountToSave.updateTime = System.currentTimeMillis();

            // 【新增 4】保存是否计入总资产的选项
            accountToSave.isIncludedInTotal = (spinnerInclude.getSelectedItemPosition() == 0);
            accountToSave.svgIcon = tempSvgIcon[0];
            accountToSave.assetCategory = (isAssetCategoryEnabled && spinnerAssetCategory.getSelectedItemPosition() > 0)
                    ? assetCategories.get(spinnerAssetCategory.getSelectedItemPosition())
                    : "";

            // ========== 新增代码：保存颜色选择 ==========
            accountToSave.colorType = spinnerColor.getSelectedItemPosition();
            accountToSave.customColorHex = tempCustomColor[0]; // <--- 【新增】
            // ===========================================

            if (finalType == 3) {
                // 读取 Spinner 状态
                accountToSave.isFixedTerm = spinnerDepositType.getSelectedItemPosition() == 0;
                accountToSave.isCompoundInterest = spinnerInterestType.getSelectedItemPosition() == 1;
                accountToSave.depositDate = currentDepositMillis[0]; // 保存存入时间

                try {
                    accountToSave.durationMonths = Integer.parseInt(etDuration.getText().toString().trim());
                    double annualRate = Double.parseDouble(etRate.getText().toString().trim());
                    accountToSave.interestRate = annualRate;

                    if (accountToSave.isCompoundInterest) {
                        accountToSave.expectedReturn = amount * Math.pow(1 + ((annualRate / 100.0) / 12.0), accountToSave.durationMonths);
                    } else {
                        accountToSave.expectedReturn = amount + (amount * (annualRate / 100.0) * (accountToSave.durationMonths / 12.0));
                    }
                } catch (Exception e) {
                    accountToSave.durationMonths = 0;
                    accountToSave.interestRate = 0.0;
                    accountToSave.expectedReturn = amount;
                }
            }

            // 【新增】保存分期数据
            if (finalType == 4) {
                try {
                    accountToSave.totalInstallments = Integer.parseInt(etTotalInstallments.getText().toString());
                    accountToSave.installmentAmount = Double.parseDouble(etInstallmentAmount.getText().toString());
                    accountToSave.amount = accountToSave.getTotalAmount(); // 总金额
                    accountToSave.paidInstallments = "[]"; // 初始为空
                } catch (Exception e) {
                    Toast.makeText(getContext(), "请输入有效的分期信息", Toast.LENGTH_SHORT).show();
                    return;
                }
            }

            if (existing == null) viewModel.addAsset(accountToSave);
            else viewModel.updateAsset(accountToSave);

            
            // 如果是活期理财，自动安排每日计息
            if (finalType == 3 && !accountToSave.isFixedTerm && accountToSave.interestRate > 0) {
                com.example.budgetapp.service.DailyInterestService.scheduleAlarm(getContext());
            }

dialog.dismiss();
        });

        dialog.show();
    }
    // --- Adapter ---
    private static class AssetAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int TYPE_NORMAL = 0;
        private static final int TYPE_INVESTMENT = 3;

        private List<AssetAccount> data = new ArrayList<>();
        private final OnItemClickListener listener;
        private final OnItemLongClickListener longListener;
        private int defaultAssetId = -1;

        interface OnItemClickListener {
            void onClick(AssetAccount account);
        }

        interface OnItemLongClickListener {
            void onLongClick(AssetAccount account);
        }

        AssetAdapter(OnItemClickListener listener, OnItemLongClickListener longListener) {
            this.listener = listener;
            this.longListener = longListener;
        }

        void setData(List<AssetAccount> data) {
            this.data = data;
            notifyDataSetChanged();
        }

        void setDefaultId(int id) {
            this.defaultAssetId = id;
            notifyDataSetChanged();
        }

        @Override
        public int getItemViewType(int position) {
            return data.get(position).type == 3 ? TYPE_INVESTMENT : TYPE_NORMAL;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == TYPE_INVESTMENT) {
                View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_asset_investment, parent, false);
                return new InvestmentVH(v);
            } else {
                View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_asset_detail, parent, false);
                return new NormalVH(v);
            }
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            AssetAccount item = data.get(position);
            Context context = holder.itemView.getContext();
            SharedPreferences prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
            boolean isCurrencyEnabled = prefs.getBoolean("enable_currency", false);

            // 【关键修复：一定要在这里声明 isCustomBg】
            boolean isCustomBg = prefs.getInt("theme_mode", -1) == 3;

            String symbol = (item.currencySymbol != null && !item.currencySymbol.isEmpty()) ? item.currencySymbol : "¥";

            if (holder instanceof NormalVH) {
                NormalVH normalHolder = (NormalVH) holder;
                normalHolder.tvName.setText(item.name);
                AssetIconHelper.bindSvgIcon(normalHolder.ivIcon, item.svgIcon);

                // 获取货币单位开启状态 (保持与 AssetsFragment 其它地方一致)
                String displaySymbol = isCurrencyEnabled ? symbol : ""; // 如果没开启，则为空字符串

                if (item.type == 4) {
                    // 1. 右侧主金额：剩余待还总额
                    String remainingAmountStr = String.format("%.2f", item.getRemainingAmount());
                    normalHolder.tvAmount.setText(displaySymbol + remainingAmountStr);
                    normalHolder.tvAmount.setTextSize(18);

                    // 2. 左下角副标题：还款进度与每期金额 (注意这里的 displaySymbol)
                    String installmentInfo = String.format("还剩 %d/%d 期 | %s%.2f/期",
                            item.getRemainingInstallments(),
                            item.totalInstallments,
                            displaySymbol, // 只有开启时才会显示符号
                            item.installmentAmount);

                    normalHolder.tvNote.setText(installmentInfo);
                    normalHolder.tvNote.setVisibility(View.VISIBLE);
                    normalHolder.tvNote.setTextSize(12);
                    normalHolder.tvNote.setPadding(0, 4, 0, 0);
                } else {
                    // 普通资产/负债...
                    String amountStr = String.format("%.2f", item.amount);
                    normalHolder.tvAmount.setText(displaySymbol + amountStr);
                    normalHolder.tvAmount.setTextSize(18);
                    if (item.assetCategory != null && !item.assetCategory.isEmpty()) {
                        normalHolder.tvNote.setText(item.assetCategory);
                        normalHolder.tvNote.setVisibility(View.VISIBLE);
                        normalHolder.tvNote.setTextSize(12);
                        normalHolder.tvNote.setPadding(0, 4, 0, 0);
                    } else {
                        normalHolder.tvNote.setVisibility(View.GONE);
                    }
                }
                // ================= UI 布局优化结束 =================

                boolean isDefault = (item.id == defaultAssetId);
                // 只要 colorType 大于 0，都算自定义颜色
                boolean isCustomColor = (item.colorType == 1 || item.colorType == 2 || item.colorType == 3);
                normalHolder.itemView.setSelected(isDefault);

                // ========== 背景颜色和圆角处理 ==========
                boolean isMiuixGlass = com.example.budgetapp.util.ThemeConfig.isMiuixCustomBgActive(context);
                int highlightedText = Color.WHITE;
                if (isDefault) {
                    if (isMiuixGlass) {
                        com.example.budgetapp.miuix.MiuixViewStyler.Palette palette =
                                com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(context);
                        highlightedText = palette.getOnPrimary();
                        normalHolder.itemView.setBackground(
                                com.example.budgetapp.miuix.MiuixWallpaperGlass.createTintedGlassDrawable(
                                        normalHolder.itemView,
                                        palette.getPrimary(),
                                        com.example.budgetapp.miuix.MiuixWallpaperGlass.NAV_GLASS_TINT_ALPHA,
                                        palette.getGlassBorderColor(),
                                        16f,
                                        true
                                )
                        );
                    } else if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(context)) {
                        com.example.budgetapp.miuix.MiuixViewStyler.Palette palette =
                                com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(context);
                        highlightedText = palette.getOnPrimary();
                        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                        bg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
                        bg.setCornerRadius(16f * context.getResources().getDisplayMetrics().density);
                        bg.setColor(palette.getPrimary());
                        normalHolder.itemView.setBackground(bg);
                    } else {
                        normalHolder.itemView.setBackgroundResource(R.drawable.selector_asset_bg);
                    }
                } else if (isCustomColor) {
                    int bgColor = android.graphics.Color.TRANSPARENT;
                    boolean parseSuccess = true;

                    if (item.colorType == 1) {
                        bgColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.income_red);
                    } else if (item.colorType == 2) {
                        bgColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.expense_green);
                    } else if (item.colorType == 3) {
                        try {
                            bgColor = android.graphics.Color.parseColor(item.customColorHex); // 解析HEX
                        } catch (Exception e) {
                            parseSuccess = false; // 如果解析失败(如旧数据脏了)，回退到默认
                        }
                    }

                    if (parseSuccess) {
                        if (isMiuixGlass) {
                            if (androidx.core.graphics.ColorUtils.calculateLuminance(bgColor) > 0.40) {
                                highlightedText = 0xFF111111;
                            }
                            com.example.budgetapp.miuix.MiuixViewStyler.Palette palette =
                                    com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(context);
                            normalHolder.itemView.setBackground(
                                    com.example.budgetapp.miuix.MiuixWallpaperGlass.createTintedGlassDrawable(
                                            normalHolder.itemView,
                                            bgColor,
                                            com.example.budgetapp.miuix.MiuixWallpaperGlass.NAV_GLASS_TINT_ALPHA,
                                            palette.getGlassBorderColor(),
                                            16f,
                                            true
                                    )
                            );
                        } else {
                            android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
                            gd.setColor(bgColor);
                            float radius = 12f * context.getResources().getDisplayMetrics().density;
                            gd.setCornerRadius(radius);
                            normalHolder.itemView.setBackground(gd);
                        }
                    } else {
                        normalHolder.itemView.setBackgroundResource(R.drawable.selector_asset_bg);
                    }
                } else {
                    if (isMiuixGlass) {
                        com.example.budgetapp.miuix.MiuixViewStyler.Palette palette =
                                com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(context);
                        normalHolder.itemView.setBackground(
                                com.example.budgetapp.miuix.MiuixWallpaperGlass.createUniformGlassDrawable(
                                        normalHolder.itemView, palette, 16f, true, null
                                )
                        );
                    } else {
                        normalHolder.itemView.setBackgroundResource(R.drawable.selector_asset_bg);
                    }
                }

                // ========== 字体反色处理 ==========
                if (isDefault || isCustomColor) {
                    normalHolder.tvName.setTextColor(highlightedText);
                    normalHolder.tvAmount.setTextColor(highlightedText);
                    normalHolder.tvNote.setTextColor(androidx.core.graphics.ColorUtils.setAlphaComponent(highlightedText, 204));
                } else {
                    // 恢复默认字体颜色
                    try {
                        normalHolder.tvName.setTextColor(context.getColor(R.color.text_primary));
                    } catch (Exception e) {
                        normalHolder.tvName.setTextColor(Color.BLACK);
                    }

                    // 副标题使用次要文字颜色
                    try {
                        normalHolder.tvNote.setTextColor(context.getColor(R.color.text_secondary));
                    } catch (Exception e) {
                        normalHolder.tvNote.setTextColor(Color.parseColor("#888888"));
                    }

                    // 分期与负债使用同一颜色。
                    int amountColor = item.type == 0 ? R.color.app_blue
                            : (item.type == 1 || item.type == 4) ? R.color.expense_green : R.color.income_red;
                    normalHolder.tvAmount.setTextColor(com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, amountColor));
                }

                // 【应用透明度】Miuix 实时玻璃自行控制叠色透明度，跳过旧版 setAlpha
                if (!isMiuixGlass) {
                    android.graphics.drawable.Drawable bg = normalHolder.itemView.getBackground();
                    if (bg != null) {
                        bg.mutate().setAlpha(isCustomBg ? 230 : 255);
                    }
                }
            }
            else if (holder instanceof InvestmentVH) {
                InvestmentVH invHolder = (InvestmentVH) holder;
                String typeStr = item.isFixedTerm ? "定期" : "活期";
                String interestModeStr = item.isCompoundInterest ? "复利" : "单利";

                String depositStr = "--";
                String settlementStr = "--";
                if (item.depositDate > 0) {
                    java.time.LocalDate dDate = java.time.Instant.ofEpochMilli(item.depositDate).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
                    depositStr = dDate.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd"));
                    java.time.LocalDate sDate = dDate.plusMonths(item.durationMonths);
                    settlementStr = sDate.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd"));
                }

                String info = String.format("%s (%s | %s)\n本金: %s%.2f\n存入: %s | 结算: %s\n周期: %d个月 | 年化: %.2f%%\n预计结算: %s%.2f",
                        item.name, typeStr, interestModeStr, symbol, item.amount, depositStr, settlementStr, item.durationMonths, item.interestRate, symbol, item.expectedReturn);

                invHolder.tvInfo.setText(info);
                AssetIconHelper.bindSvgIcon(invHolder.ivIcon, item.svgIcon);

                boolean isDefault = (item.id == defaultAssetId);
                boolean isCustomColor = (item.colorType == 1 || item.colorType == 2 || item.colorType == 3);
                invHolder.itemView.setSelected(isDefault);

                // ========== 字体反色处理 ==========
                if (isDefault || isCustomColor) {
                    invHolder.tvInfo.setTextColor(android.graphics.Color.WHITE);
                } else {
                    invHolder.tvInfo.setTextColor(com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.text_primary));
                }

                // ========== 背景颜色和透明度处理 ==========
                if (invHolder.itemView instanceof androidx.cardview.widget.CardView) {
                    androidx.cardview.widget.CardView card = (androidx.cardview.widget.CardView) invHolder.itemView;
                    int surfaceColor = androidx.core.content.ContextCompat.getColor(context, R.color.white);

                    if (item.colorType == 1) {
                        surfaceColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.income_red);
                    } else if (item.colorType == 2) {
                        surfaceColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.expense_green);
                    } else if (item.colorType == 3) {
                        try {
                            surfaceColor = android.graphics.Color.parseColor(item.customColorHex);
                        } catch (Exception e) {
                            // 解析失败保留原来的白色 surfaceColor
                        }
                    }

                    if (com.example.budgetapp.util.ThemeConfig.isMiuixCustomBgActive(context)) {
                        com.example.budgetapp.miuix.MiuixViewStyler.Palette palette =
                                com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(context);
                        float r16 = android.util.TypedValue.applyDimension(
                                android.util.TypedValue.COMPLEX_UNIT_DIP, 16f, context.getResources().getDisplayMetrics());
                        if (item.colorType == 0) {
                            com.example.budgetapp.miuix.MiuixWallpaperGlass.applyGlassToCardView(card, palette, r16);
                        } else {
                            card.setRadius(r16);
                            card.setCardElevation(0f);
                            card.setCardBackgroundColor(android.graphics.Color.TRANSPARENT);
                            View inner = card.getChildCount() > 0 ? card.getChildAt(0) : card;
                            inner.setBackground(
                                    com.example.budgetapp.miuix.MiuixWallpaperGlass.createTintedGlassDrawable(
                                            inner, surfaceColor, 178, palette.getGlassBorderColor(), 16f, true
                                    )
                            );
                        }
                    } else {
                        card.setCardBackgroundColor(isCustomBg ?
                                androidx.core.graphics.ColorUtils.setAlphaComponent(surfaceColor, 230) : surfaceColor);
                    }
                }
            }

            holder.itemView.setOnClickListener(v -> {
                // 【新增】分期类型点击跳转到详情页面
                if (item.type == 4) {
                    com.example.budgetapp.miuix.MiuixInstallmentDetailActivity.start(
                            v.getContext(), item.id);
                } else if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(v.getContext())) {
                    com.example.budgetapp.util.HapticUtils.tap(v, com.example.budgetapp.util.HapticUtils.Scope.BUTTON_ACTION);
                    com.example.budgetapp.miuix.MiuixAssetEditorActivity.startForEditFromView(
                            v.getContext(), item, v, 16f);
                } else {
                    listener.onClick(item);
                }
            });
            holder.itemView.setOnLongClickListener(v -> {
                longListener.onLongClick(item);
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return data.size();
        }

        // 普通资产/负债/借出 ViewHolder
        static class NormalVH extends RecyclerView.ViewHolder {
            ImageView ivIcon;
            TextView tvName, tvAmount, tvNote;
            NormalVH(View v) {
                super(v);
                ivIcon = v.findViewById(R.id.iv_asset_icon);
                tvName = v.findViewById(R.id.tv_detail_date);
                tvAmount = v.findViewById(R.id.tv_detail_amount);
                tvNote = v.findViewById(R.id.tv_detail_note);
            }
        }

        // 理财卡片 ViewHolder
        static class InvestmentVH extends RecyclerView.ViewHolder {
            ImageView ivIcon;
            TextView tvInfo;
            InvestmentVH(View v) {
                super(v);
                ivIcon = v.findViewById(R.id.iv_investment_asset_icon);
                // 对应 item_asset_investment.xml 中的 TextView ID
                tvInfo = v.findViewById(R.id.tv_investment_info);
            }
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && miuixAssetsPage != null) {
            miuixAssetsPage.refresh();
            return;
        }
        if (!hidden && bigItemsTabController != null) {
            bigItemsTabController.notifyVisible();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (miuixAssetsPage != null) {
            miuixAssetsPage.refresh();
            return;
        }
        SharedPreferences prefs = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        boolean isCustomBg = prefs.getInt("theme_mode", -1) == 3;
        updateFragmentTransparency(isCustomBg);
        refreshList();
        if (bigItemsTabController != null) {
            bigItemsTabController.notifyVisible();
        }
        
        // 重置 FAB 按钮状态
        if (fabContainer != null) {
            if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
                fabContainer.setVisibility(View.GONE);
            } else {
                fabContainer.setVisibility(View.VISIBLE);
                fabContainer.setAlpha(1f);
                fabContainer.setTranslationY(0f);
                isFabVisible = true;
                isFabAnimating = false;
            }
        }
    }

    @Override
    public void onDestroyView() {
        miuixAssetsPage = null;
        // 移除监听器，防止内存泄漏
        if (rvAssets != null && fabScrollListener != null) {
            rvAssets.removeOnScrollListener(fabScrollListener);
        }
        if (rvAssets != null && fabGestureListener != null) {
            rvAssets.removeOnItemTouchListener(fabGestureListener);
        }
        // 清空引用
        fabScrollListener = null;
        fabGestureListener = null;
        fabContainer = null;
        super.onDestroyView();
    }

    private void updateFragmentTransparency(boolean isCustomBg) {
        View view = getView();
        if (view == null) return;

        TextView tvTopTitle = view.findViewById(R.id.tv_top_title);
        androidx.cardview.widget.CardView cardAssetsSummary = view.findViewById(R.id.card_assets_summary);
        com.google.android.material.floatingactionbutton.FloatingActionButton fabAddAsset = view.findViewById(R.id.fab_add_asset);
        com.google.android.material.floatingactionbutton.FloatingActionButton fabTransferAsset = view.findViewById(R.id.fab_transfer_asset);

        if (isCustomBg) {
            // 1. 基础背景全透明
            view.setBackgroundColor(Color.TRANSPARENT);
            if (tvTopTitle != null) tvTopTitle.setBackgroundColor(Color.TRANSPARENT);

            // 2. 顶部总计卡片：90%透明度 (230)
            if (cardAssetsSummary != null) {
                int surfaceColor = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.white);
                int translucentSurface = androidx.core.graphics.ColorUtils.setAlphaComponent(surfaceColor, 230);
                cardAssetsSummary.setCardBackgroundColor(translucentSurface);
            }

            // 3. 添加资产按钮：90%透明度
            if (fabAddAsset != null) {
                int fabColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.app_blue);
                int translucentFab = androidx.core.graphics.ColorUtils.setAlphaComponent(fabColor, 230);
                fabAddAsset.setBackgroundTintList(android.content.res.ColorStateList.valueOf(translucentFab));
            }

            if (fabTransferAsset != null) {
                int whiteColor = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.white);
                fabTransferAsset.setBackgroundTintList(android.content.res.ColorStateList.valueOf(androidx.core.graphics.ColorUtils.setAlphaComponent(whiteColor, 230)));
            }

        } else if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
            com.example.budgetapp.miuix.MiuixViewStyler.Palette palette =
                    com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(requireContext());
            int bg = palette.isCustomBgActive() ? Color.TRANSPARENT : palette.getBackground();
            view.setBackgroundColor(bg);
            if (tvTopTitle != null) tvTopTitle.setBackgroundColor(Color.TRANSPARENT);
            com.example.budgetapp.miuix.MiuixViewStyler.applyHyperOsGlassToCard(requireContext(), cardAssetsSummary);
        } else {
            // ================= 恢复系统默认模式 =================
            view.setBackgroundResource(R.color.bar_background);
            if (tvTopTitle != null) tvTopTitle.setBackgroundResource(R.color.bar_background);

            if (cardAssetsSummary != null) {
                cardAssetsSummary.setCardBackgroundColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.white));
            }
            if (fabAddAsset != null) {
                fabAddAsset.setBackgroundTintList(android.content.res.ColorStateList.valueOf(com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.app_blue)));
            }

            fabAddAsset.setBackgroundTintList(android.content.res.ColorStateList.valueOf(com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(requireContext(), R.color.app_blue)));

            if (fabTransferAsset != null) {
                int transferColor = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.transfer_fab_bg);
                fabTransferAsset.setBackgroundTintList(android.content.res.ColorStateList.valueOf(transferColor));
            }

        }

        // 通知列表刷新，以便更新列表项的透明度
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void applyThemeBackground() {
        View view = getView();
        if (view == null) return;

        SharedPreferences prefs = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        TextView tvTopTitle = view.findViewById(R.id.tv_top_title);

        if (prefs.getInt("theme_mode", -1) == 3) {
            view.setBackgroundColor(Color.TRANSPARENT);
            if (tvTopTitle != null) tvTopTitle.setBackgroundColor(Color.TRANSPARENT);
        } else if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(requireContext())) {
            com.example.budgetapp.miuix.MiuixViewStyler.Palette palette =
                    com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(requireContext());
            int bg = palette.isCustomBgActive() ? Color.TRANSPARENT : palette.getBackground();
            view.setBackgroundColor(bg);
            if (tvTopTitle != null) tvTopTitle.setBackgroundColor(Color.TRANSPARENT);
        } else {
            view.setBackgroundResource(R.color.bar_background);
            if (tvTopTitle != null) tvTopTitle.setBackgroundResource(R.color.bar_background);
        }
    }

    private interface OnColorInputListener {
        void onColorSet(String hexColor);
        void onCancel();
    }

    // ========== 统一 UI 风格版：自定义颜色弹窗 ==========
    private void showCustomColorDialog(String currentColor, OnColorInputListener listener) {
        if (getContext() == null) return;

        android.app.AlertDialog.Builder builder = new android.app.AlertDialog.Builder(getContext());
        View view = android.view.LayoutInflater.from(getContext()).inflate(R.layout.dialog_custom_color, null);
        com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(requireContext(), view);
        builder.setView(view);
        android.app.AlertDialog dialog = builder.create();

        // 设置弹窗背景透明，以显示 CardView 的圆角
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        }

        android.widget.EditText etHex = view.findViewById(R.id.et_color_hex);
        android.widget.GridLayout glPalette = view.findViewById(R.id.gl_palette);
        android.widget.Button btnCancel = view.findViewById(R.id.btn_cancel);
        android.widget.Button btnConfirm = view.findViewById(R.id.btn_confirm);

        // 回显历史颜色
        if (currentColor != null && !currentColor.isEmpty()) {
            etHex.setText(currentColor);
        }

        // 预设 Material Design 常用颜色卡 (20种)
        String[] paletteColors = {
                "#F44336", "#E91E63", "#9C27B0", "#673AB7", "#3F51B5",
                "#2196F3", "#03A9F4", "#00BCD4", "#009688", "#4CAF50",
                "#8BC34A", "#CDDC39", "#FFEB3B", "#FFC107", "#FF9800",
                "#FF5722", "#795548", "#9E9E9E", "#607D8B", "#000000"
        };

        // 动态计算色块尺寸 (为了完美塞进固定宽度的弹窗，调小了一点点)
        float density = getResources().getDisplayMetrics().density;
        int size = (int) (38 * density);   // 圆圈大小 38dp
        int margin = (int) (6 * density);  // 圆圈间距 6dp

        for (String colorHex : paletteColors) {
            android.view.View colorView = new android.view.View(getContext());
            android.widget.GridLayout.LayoutParams params = new android.widget.GridLayout.LayoutParams();
            params.width = size;
            params.height = size;
            params.setMargins(margin, margin, margin, margin);
            colorView.setLayoutParams(params);

            // 绘制圆形色块
            android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
            gd.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            gd.setColor(android.graphics.Color.parseColor(colorHex));
            gd.setStroke((int)(1 * density), android.graphics.Color.parseColor("#E0E0E0")); // 浅色边框防对比度过低
            colorView.setBackground(gd);

            // 点击动画及输入框联动
            colorView.setOnClickListener(v -> {
                etHex.setText(colorHex);
                v.animate().scaleX(1.2f).scaleY(1.2f).setDuration(100).withEndAction(() ->
                        v.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                ).start();
            });

            glPalette.addView(colorView);
        }

        btnCancel.setOnClickListener(v -> {
            listener.onCancel();
            dialog.dismiss();
        });

        btnConfirm.setOnClickListener(v -> {
            String input = etHex.getText().toString().trim();
            if (!input.isEmpty() && !input.startsWith("#")) {
                input = "#" + input;
            }
            try {
                android.graphics.Color.parseColor(input);
                listener.onColorSet(input);
                dialog.dismiss();
            } catch (Exception e) {
                android.widget.Toast.makeText(getContext(), "颜色格式不正确，请使用如 #FF0000", android.widget.Toast.LENGTH_SHORT).show();
            }
        });

        dialog.setOnCancelListener(d -> listener.onCancel());
        dialog.show();
    }
    // ==========================================================

    // ========== FAB 滚动隐藏功能 ==========
    
    /**
     * 隐藏 FAB 按钮（带动画）
     */
    private void hideFab() {
        if (!isFabVisible || isFabAnimating || fabContainer == null) return;
        
        isFabAnimating = true;
        fabContainer.animate()
                .translationY(fabContainer.getHeight() + 20) // 向下滑出屏幕
                .alpha(0f)
                .setDuration(200)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> {
                    fabContainer.setVisibility(View.GONE);
                    isFabVisible = false;
                    isFabAnimating = false;
                })
                .start();
    }
    
    /**
     * 显示 FAB 按钮（带动画）
     */
    private void showFab() {
        if (getContext() != null && com.example.budgetapp.util.ThemeConfig.isMiuixMode(getContext())) return;
        if (isFabVisible || isFabAnimating || fabContainer == null) return;
        
        isFabAnimating = true;
        fabContainer.setVisibility(View.VISIBLE);
        fabContainer.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(200)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .withEndAction(() -> {
                    isFabVisible = true;
                    isFabAnimating = false;
                })
                .start();
    }
    
    /**
     * FAB 滚动监听器内部类
     * 监听 RecyclerView 的滚动事件，根据滚动方向自动显示/隐藏浮动按钮
     */
    private class FabScrollListener extends RecyclerView.OnScrollListener {
        @Override
        public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
            super.onScrolled(recyclerView, dx, dy);
            
            // 向上滚动（dy > 0）隐藏按钮
            if (dy > 0) {
                hideFab();
            }
            // 向下滚动（dy < 0）显示按钮
            else if (dy < 0) {
                showFab();
            }
        }
    }
    
    /**
     * FAB 手势监听器内部类
     * 监听触摸手势，即使列表内容少不需要滚动，也能响应上下滑动手势
     */
    private class FabGestureListener implements RecyclerView.OnItemTouchListener {
        private android.view.GestureDetector gestureDetector;
        
        FabGestureListener() {
            gestureDetector = new android.view.GestureDetector(getContext(), new android.view.GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onScroll(android.view.MotionEvent e1, android.view.MotionEvent e2, float distanceX, float distanceY) {
                    // distanceY > 0 表示向上滑动，< 0 表示向下滑动
                    if (distanceY > 0) {
                        // 向上滑动，隐藏按钮
                        hideFab();
                    } else if (distanceY < 0) {
                        // 向下滑动，显示按钮
                        showFab();
                    }
                    return false;
                }
            });
        }
        
        @Override
        public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull android.view.MotionEvent e) {
            gestureDetector.onTouchEvent(e);
            return false;
        }
        
        @Override
        public void onTouchEvent(@NonNull RecyclerView rv, @NonNull android.view.MotionEvent e) {
        }
        
        @Override
        public void onRequestDisallowInterceptTouchEvent(boolean disallowIntercept) {
        }
    }

    private void updateAssetIconPreview(android.widget.ImageView imageView, TextView statusView, String svgCode) {
        if (AssetIconHelper.bindSvgIcon(imageView, svgCode)) {
            statusView.setText("已设置 SVG 图标");
        } else {
            statusView.setText(AssetIconHelper.hasSvgIcon(svgCode) ? "SVG 无法解析" : "未设置图标");
        }
    }

    /**
     * 将货币符号转换为货币代码
     * @param symbol 货币符号（如 "¥", "$", "€"）
     * @return 货币代码（如 "CNY", "USD", "EUR"）
     */
    private String getCurrencyCode(String symbol) {
        if (symbol == null || symbol.isEmpty()) {
            return "CNY"; // 默认人民币
        }
        
        // 符号到代码的映射
        Map<String, String> symbolToCode = new HashMap<>();
        symbolToCode.put("¥", "CNY");
        symbolToCode.put("$", "USD");
        symbolToCode.put("€", "EUR");
        symbolToCode.put("£", "GBP");
        symbolToCode.put("HK$", "HKD");
        symbolToCode.put("NT$", "TWD");
        symbolToCode.put("JP¥", "JPY");
        symbolToCode.put("₩", "KRW");
        symbolToCode.put("C$", "CAD");
        symbolToCode.put("A$", "AUD");
        symbolToCode.put("S$", "SGD");
        symbolToCode.put("NZ$", "NZD");
        symbolToCode.put("₹", "INR");
        symbolToCode.put("₽", "RUB");
        symbolToCode.put("฿", "THB");
        symbolToCode.put("₫", "VND");
        symbolToCode.put("₱", "PHP");
        symbolToCode.put("R$", "BRL");
        symbolToCode.put("Rp", "IDR");
        symbolToCode.put("RM", "MYR");
        symbolToCode.put("CHF", "CHF");
        symbolToCode.put("₺", "TRY");
        symbolToCode.put("₪", "ILS");
        symbolToCode.put("kr", "SEK"); // 瑞典克朗（默认）
        symbolToCode.put("zł", "PLN");
        symbolToCode.put("Kč", "CZK");
        symbolToCode.put("Ft", "HUF");
        symbolToCode.put("lei", "RON");
        symbolToCode.put("лв", "BGN");
        symbolToCode.put("RSD", "RSD");
        symbolToCode.put("BYN", "BYN");
        symbolToCode.put("₴", "UAH");
        symbolToCode.put("L", "MDL");
        symbolToCode.put("Lek", "ALL");
        symbolToCode.put("KM", "BAM");
        symbolToCode.put("den", "MKD");
        symbolToCode.put("₾", "GEL");
        symbolToCode.put("֏", "AMD");
        symbolToCode.put("₼", "AZN");
        symbolToCode.put("KD", "KWD");
        symbolToCode.put("SR", "SAR");
        symbolToCode.put("DH", "AED");
        symbolToCode.put("R", "ZAR");
        symbolToCode.put("₦", "NGN");
        symbolToCode.put("E£", "EGP");
        
        return symbolToCode.getOrDefault(symbol, "CNY");
    }

}
