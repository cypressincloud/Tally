package com.example.budgetapp.service;

import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.budgetapp.R;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.ui.CategoryAdapter;
import com.example.budgetapp.ui.PhotoActionActivity;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.CategoryManager;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class QuickAddTileService extends TileService {

    private boolean isWindowShowing = false;
    private View windowRootView; // 【新增】持有悬浮窗根视图引用
    private List<AssetAccount> loadedAssets = new ArrayList<>();
    private String selectedSubCategory = null;

    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(Tile.STATE_INACTIVE);
            tile.updateTile();
        }
    }

    @Override
    public void onClick() {
        super.onClick();
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(Tile.STATE_ACTIVE);
            tile.updateTile();
        }

        if (isLocked()) {
            unlockAndRun(this::checkPermissionAndShowWindow);
        } else {
            checkPermissionAndShowWindow();
        }
    }

    private void checkPermissionAndShowWindow() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "需要悬浮窗权限才能使用快捷记账", Toast.LENGTH_LONG).show();
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
            intent.setData(Uri.parse("package:" + getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (Build.VERSION.SDK_INT >= 34) {
                PendingIntent pendingIntent = PendingIntent.getActivity(
                        this,
                        0,
                        intent,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
                );
                startActivityAndCollapse(pendingIntent);
            } else {
                startActivityAndCollapse(intent);
            }
            return;
        }
        showConfirmWindow();
    }

    private void showConfirmWindow() {
        if (isWindowShowing) return;
        selectedSubCategory = null;

        try {
            WindowManager windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
            WindowManager.LayoutParams params = new WindowManager.LayoutParams();

            params.type = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ?
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
            params.format = PixelFormat.TRANSLUCENT;
            params.width = WindowManager.LayoutParams.MATCH_PARENT;
            params.height = WindowManager.LayoutParams.MATCH_PARENT;
            params.flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            params.dimAmount = 0.5f;
            com.example.budgetapp.miuix.MiuixQuickOverlayController.configureLayoutParams(this, params);

            ContextThemeWrapper themeContext = new ContextThemeWrapper(this, R.style.Theme_BudgetApp);
            LayoutInflater inflater = LayoutInflater.from(themeContext);
            View floatView = inflater.inflate(R.layout.window_confirm_transaction, null);

            this.windowRootView = floatView;
            android.widget.FrameLayout windowContentRoot = floatView.findViewById(R.id.window_root);

            View rootView = floatView.findViewById(R.id.window_root);
            if (rootView != null) {
                rootView.setOnClickListener(v -> closeWindow(windowManager, floatView));
            }
            View cardContent = floatView.findViewById(R.id.window_card_content);
            if (cardContent != null) {
                cardContent.setOnClickListener(v -> { /* 拦截 */ });
            }

            isWindowShowing = true;

            EditText etAmount = floatView.findViewById(R.id.et_window_amount);
            RadioGroup rgType = floatView.findViewById(R.id.rg_window_type);
            RecyclerView rvCategory = floatView.findViewById(R.id.rv_window_category);
            TextView tvCategoryHint = floatView.findViewById(R.id.tv_window_category_hint);
            EditText etCategory = floatView.findViewById(R.id.et_window_category);
            EditText etRemark = floatView.findViewById(R.id.et_window_remark);
            Spinner spAsset = floatView.findViewById(R.id.sp_asset);
            Button btnCurrency = floatView.findViewById(R.id.btn_window_currency);

            // ================= 【新增】不计入预算逻辑开始 =================
            ImageView ivExcludeBudget = floatView.findViewById(R.id.iv_window_exclude_budget);
            SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
            boolean isBudgetFeatureEnabled = prefs.getBoolean("is_budget_enabled", false);
            final boolean[] isExcludedFromBudget = { false }; // 悬浮窗默认计入预算

            if (isBudgetFeatureEnabled && ivExcludeBudget != null) {
                ivExcludeBudget.setVisibility(View.VISIBLE);

                Runnable updateDotUi = () -> {
                    if (isExcludedFromBudget[0]) {
                        ivExcludeBudget.setColorFilter(ContextCompat.getColor(this, R.color.app_blue));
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
                    Toast.makeText(this, isExcludedFromBudget[0] ? "该笔账单将不计入预算" : "该笔账单正常计入预算", Toast.LENGTH_SHORT).show();
                });
            } else if (ivExcludeBudget != null) {
                ivExcludeBudget.setVisibility(View.GONE);
            }
            // ================= 【新增】不计入预算逻辑结束 =================

            Button btnSave = floatView.findViewById(R.id.btn_window_save);
            Button btnCancel = floatView.findViewById(R.id.btn_window_cancel);

            Button btnTakePhoto = floatView.findViewById(R.id.btn_window_take_photo);
            Button btnViewPhoto = floatView.findViewById(R.id.btn_window_view_photo);

            EditText etTarget = floatView.findViewById(R.id.et_window_target);
            View cardCategory = floatView.findViewById(R.id.card_window_category);
            View layoutLedgerAssetRow = floatView.findViewById(R.id.layout_ledger_asset_row);
            View layoutTransfer = floatView.findViewById(R.id.layout_window_transfer);
            Spinner spTransferFrom = floatView.findViewById(R.id.sp_window_transfer_from);
            Spinner spTransferTo = floatView.findViewById(R.id.sp_window_transfer_to);
            TextView btnTransferSwap = floatView.findViewById(R.id.btn_window_transfer_swap);
            EditText etTransferFee = floatView.findViewById(R.id.et_window_transfer_fee);
            final List<AssetAccount> transferAssets = new ArrayList<>();

            etAmount.setText("");
            etAmount.requestFocus();
            rgType.check(R.id.rb_window_expense);

            boolean isCurrencyEnabled = prefs.getBoolean("enable_currency", false);
            boolean isPhotoBackupEnabled = prefs.getBoolean("enable_photo_backup", false);
            final String[] currentPhotoPath = {null};

            if (isCurrencyEnabled) {
                btnCurrency.setVisibility(View.VISIBLE);
                String defaultSymbol = prefs.getString("default_currency_symbol", "¥");
                btnCurrency.setText(defaultSymbol);
                btnCurrency.setOnClickListener(v -> {
                    com.example.budgetapp.util.CurrencyUtils.showCurrencyDialog(themeContext, btnCurrency, true);
                });
            } else {
                btnCurrency.setVisibility(View.GONE);
            }

            if (isPhotoBackupEnabled) {
                btnTakePhoto.setVisibility(View.VISIBLE);
                btnTakePhoto.setOnClickListener(v -> {
                    showLocalPhotoDialog(themeContext, windowContentRoot, actionType -> {
                        hideWindowAndStartPhotoActivity(actionType, null, currentPhotoPath);
                    });
                });

                btnViewPhoto.setOnClickListener(v -> {
                    if (currentPhotoPath[0] != null) {
                        hideWindowAndStartPhotoActivity(PhotoActionActivity.ACTION_VIEW, currentPhotoPath[0], currentPhotoPath);
                    }
                });
            }

            List<String> expenseCategories = CategoryManager.getExpenseCategories(this);
            List<String> incomeCategories = CategoryManager.getIncomeCategories(this);

// 动态判断：如果是详细分类，则使用弹性流式布局；否则恢复 5 列网格布局
            boolean isDetailed = com.example.budgetapp.util.CategoryManager.isDetailedCategoryEnabled(this);
            if (isDetailed) {
                com.google.android.flexbox.FlexboxLayoutManager flexboxLayoutManager = new com.google.android.flexbox.FlexboxLayoutManager(themeContext);
                flexboxLayoutManager.setFlexWrap(com.google.android.flexbox.FlexWrap.WRAP);
                flexboxLayoutManager.setFlexDirection(com.google.android.flexbox.FlexDirection.ROW);
                flexboxLayoutManager.setJustifyContent(com.google.android.flexbox.JustifyContent.FLEX_START);
                rvCategory.setLayoutManager(flexboxLayoutManager);
            } else {
                rvCategory.setLayoutManager(new GridLayoutManager(themeContext, 5));
            }

            final String[] selectedCategory = {expenseCategories.isEmpty() ? "自定义" : expenseCategories.get(0)};

            Runnable updateCategoryHint = () -> {
                if (tvCategoryHint == null) return;
                int checked = rgType.getCheckedRadioButtonId();
                if (checked == R.id.rb_window_liability || checked == R.id.rb_window_loan) {
                    tvCategoryHint.setVisibility(View.GONE);
                    return;
                }
                String cat = selectedCategory[0];
                if (cat == null || cat.trim().isEmpty()) {
                    tvCategoryHint.setVisibility(View.GONE);
                } else {
                    String hint = (selectedSubCategory != null && !selectedSubCategory.trim().isEmpty())
                            ? (cat + " - " + selectedSubCategory)
                            : cat;
                    tvCategoryHint.setText(hint);
                    tvCategoryHint.setVisibility(View.VISIBLE);
                }
            };
            updateCategoryHint.run();

            CategoryAdapter categoryAdapter = new CategoryAdapter(themeContext, expenseCategories, selectedCategory[0], cat -> {
                selectedCategory[0] = cat;
                selectedSubCategory = null;
                if ("自定义".equals(cat)) {
                    etCategory.setVisibility(View.VISIBLE);
                    etCategory.requestFocus();
                } else {
                    etCategory.setVisibility(View.GONE);
                }
                updateCategoryHint.run();
            });

            categoryAdapter.setOnCategoryLongClickListener(cat -> {
                if (CategoryManager.isSubCategoryEnabled(this) && !"自定义".equals(cat)) {
                    if (!cat.equals(selectedCategory[0])) {
                        categoryAdapter.setSelectedCategory(cat);
                        selectedCategory[0] = cat;
                        selectedSubCategory = null;
                        etCategory.setVisibility(View.GONE);
                        updateCategoryHint.run();
                    }
                    showSubCategoryDialog(themeContext, cat, categoryAdapter, updateCategoryHint);
                    return true;
                }
                return false;
            });

            rvCategory.setAdapter(categoryAdapter);

            rgType.setOnCheckedChangeListener((group, checkedId) -> {
                boolean isTransfer = (checkedId == R.id.rb_window_transfer);
                if (cardCategory != null) cardCategory.setVisibility(isTransfer ? View.GONE : View.VISIBLE);
                if (layoutLedgerAssetRow != null) layoutLedgerAssetRow.setVisibility(isTransfer ? View.GONE : View.VISIBLE);
                if (layoutTransfer != null) layoutTransfer.setVisibility(isTransfer ? View.VISIBLE : View.GONE);
                if (ivExcludeBudget != null && isBudgetFeatureEnabled) {
                    ivExcludeBudget.setVisibility(isTransfer ? View.GONE : View.VISIBLE);
                }
                if (isTransfer) {
                    selectedCategory[0] = "资产互转";
                    selectedSubCategory = null;
                    updateCategoryHint.run();
                    return;
                }
                if (checkedId == R.id.rb_window_income) {
                    rvCategory.setVisibility(View.VISIBLE);
                    etTarget.setVisibility(View.GONE);
                    categoryAdapter.updateData(incomeCategories);
                    String first = incomeCategories.isEmpty() ? "自定义" : incomeCategories.get(0);
                    categoryAdapter.setSelectedCategory(first);
                    selectedCategory[0] = first;
                    selectedSubCategory = null;
                    etCategory.setVisibility("自定义".equals(first) ? View.VISIBLE : View.GONE);
                } else if (checkedId == R.id.rb_window_expense) {
                    rvCategory.setVisibility(View.VISIBLE);
                    etTarget.setVisibility(View.GONE);
                    categoryAdapter.updateData(expenseCategories);
                    String first = expenseCategories.isEmpty() ? "自定义" : expenseCategories.get(0);
                    categoryAdapter.setSelectedCategory(first);
                    selectedCategory[0] = first;
                    selectedSubCategory = null;
                    etCategory.setVisibility("自定义".equals(first) ? View.VISIBLE : View.GONE);
                } else if (checkedId == R.id.rb_window_liability) {
                    rvCategory.setVisibility(View.GONE);
                    etCategory.setVisibility(View.GONE);
                    etTarget.setVisibility(View.VISIBLE);
                    etTarget.setHint("负债对象");
                    selectedCategory[0] = "借入"; // 负债对应资金流入(借入)
                } else if (checkedId == R.id.rb_window_loan) {
                    rvCategory.setVisibility(View.GONE);
                    etCategory.setVisibility(View.GONE);
                    etTarget.setVisibility(View.VISIBLE);
                    etTarget.setHint("借出对象");
                    selectedCategory[0] = "借出"; // 借出对应资金流出
                }
                updateCategoryHint.run();
            });

            final long[] selectedTime = { System.currentTimeMillis() };

            AssistantConfig config = new AssistantConfig(this);
            boolean isAssetEnabled = config.isAssetsEnabled();

            final com.example.budgetapp.util.AssetSpinnerAdapter transferFromAdapter =
                    spTransferFrom != null ? new com.example.budgetapp.util.AssetSpinnerAdapter(themeContext) : null;
            final com.example.budgetapp.util.AssetSpinnerAdapter transferToAdapter =
                    spTransferTo != null ? new com.example.budgetapp.util.AssetSpinnerAdapter(themeContext) : null;
            if (spTransferFrom != null && transferFromAdapter != null) {
                spTransferFrom.setAdapter(transferFromAdapter);
                com.example.budgetapp.util.AssetSpinnerAdapter.limitDropDownHeight(spTransferFrom);
            }
            if (spTransferTo != null && transferToAdapter != null) {
                spTransferTo.setAdapter(transferToAdapter);
                com.example.budgetapp.util.AssetSpinnerAdapter.limitDropDownHeight(spTransferTo);
            }
            if (btnTransferSwap != null && spTransferFrom != null && spTransferTo != null) {
                btnTransferSwap.setOnClickListener(v -> {
                    com.example.budgetapp.util.HapticUtils.tap(v);
                    int f = spTransferFrom.getSelectedItemPosition();
                    int t = spTransferTo.getSelectedItemPosition();
                    if (f >= 0 && t >= 0) {
                        spTransferFrom.setSelection(t);
                        spTransferTo.setSelection(f);
                    }
                });
            }

            final com.example.budgetapp.util.AssetSpinnerAdapter adapter =
                    isAssetEnabled ? new com.example.budgetapp.util.AssetSpinnerAdapter(themeContext) : null;
            if (isAssetEnabled) {
                spAsset.setVisibility(View.VISIBLE);
                spAsset.setAdapter(adapter);
                com.example.budgetapp.util.AssetSpinnerAdapter.limitDropDownHeight(spAsset);
            } else {
                spAsset.setVisibility(View.GONE);
            }

            final com.example.budgetapp.util.CurrencyConversionBinder conversionBinder =
                    new com.example.budgetapp.util.CurrencyConversionBinder(
                            this, floatView, etAmount, btnCurrency, spAsset,
                            loadedAssets, isAssetEnabled, isCurrencyEnabled, null
                    );
            if (isCurrencyEnabled && btnCurrency != null) {
                btnCurrency.setOnClickListener(v ->
                        com.example.budgetapp.util.CurrencyUtils.showCurrencyDialog(
                                themeContext, btnCurrency, true, conversionBinder::refresh));
            }

            AppDatabase.databaseWriteExecutor.execute(() -> {
                List<AssetAccount> assets = AppDatabase.getDatabase(this).assetAccountDao().getAssetsByTypeSync(0);
                List<AssetAccount> liabilities = AppDatabase.getDatabase(this).assetAccountDao().getAssetsByTypeSync(1);

                loadedAssets.clear();
                AssetAccount noAsset = new AssetAccount("不关联资产", 0, 0);
                noAsset.id = 0;
                loadedAssets.add(noAsset);

                transferAssets.clear();
                if (assets != null) {
                    loadedAssets.addAll(assets);
                    transferAssets.addAll(assets);
                }
                if (liabilities != null) {
                    loadedAssets.addAll(liabilities);
                    transferAssets.addAll(liabilities);
                }

                int defaultAssetId = config.getDefaultAssetId();
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (adapter != null) {
                        adapter.clear();
                        adapter.addAll(loadedAssets);
                        adapter.notifyDataSetChanged();
                        if (defaultAssetId != -1) {
                            for (int i = 0; i < loadedAssets.size(); i++) {
                                if (loadedAssets.get(i).id == defaultAssetId) {
                                    spAsset.setSelection(i);
                                    break;
                                }
                            }
                        }
                        conversionBinder.refresh();
                    }
                    if (transferFromAdapter != null && transferToAdapter != null) {
                        transferFromAdapter.clear();
                        transferFromAdapter.addAll(transferAssets);
                        transferFromAdapter.notifyDataSetChanged();
                        transferToAdapter.clear();
                        transferToAdapter.addAll(transferAssets);
                        transferToAdapter.notifyDataSetChanged();
                        int fromIdx = 0;
                        if (defaultAssetId > 0) {
                            for (int i = 0; i < transferAssets.size(); i++) {
                                if (transferAssets.get(i).id == defaultAssetId) {
                                    fromIdx = i;
                                    break;
                                }
                            }
                        }
                        if (!transferAssets.isEmpty()) {
                            spTransferFrom.setSelection(fromIdx);
                            int toIdx = (transferAssets.size() > 1) ? ((fromIdx == 0) ? 1 : 0) : 0;
                            spTransferTo.setSelection(toIdx);
                        }
                    }
                });
            });

            long initialAaTakeoverId = com.example.budgetapp.aa.AaQuickRecordHelper.getTakeoverLedgerId(getApplicationContext());
            final com.example.budgetapp.util.LedgerSpinnerHelper.Binding ledgerBinding =
                    com.example.budgetapp.util.LedgerSpinnerHelper.attachAboveAnchor(
                            themeContext, getApplicationContext(), spAsset, false, initialAaTakeoverId
                    );
            ledgerBinding.setOnLedgerSelectedListener(selectedLedger -> {
                boolean isAa = selectedLedger != null && selectedLedger.isAaMode();
                if (isAa) {
                    if (rgType.getCheckedRadioButtonId() != R.id.rb_window_expense) {
                        rgType.check(R.id.rb_window_expense);
                    }
                    spAsset.setVisibility(View.GONE);
                    conversionBinder.setForceHidden(true);
                    btnSave.setText("记入 AA");
                } else {
                    spAsset.setVisibility(isAssetEnabled ? View.VISIBLE : View.GONE);
                    conversionBinder.setForceHidden(rgType.getCheckedRadioButtonId() == R.id.rb_window_transfer);
                    btnSave.setText("保存");
                }
            });

            btnSave.setOnClickListener(v -> {
                String amountStr = etAmount.getText().toString();
                if (amountStr.isEmpty()) {
                    Toast.makeText(this, "请输入金额", Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    Double evaluated = com.example.budgetapp.util.AmountExpressionHelper.evaluateOrNull(amountStr);
                    if (evaluated == null || evaluated <= 0.0) {
                        String msg = com.example.budgetapp.util.AmountExpressionHelper.hasDivisionByZero(amountStr)
                                ? "除数不能为 0" : "请输入有效金额";
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    double finalAmount = evaluated;
                    String finalNote = com.example.budgetapp.miuix.MiuixQuickOverlayController.formatNoteTimestamp(selectedTime[0]);
                    String finalRemark = etRemark.getText().toString().trim();

                    int checkedId = rgType.getCheckedRadioButtonId();
                    int finalType = 0;
                    if (checkedId == R.id.rb_window_income) finalType = 1;
                    else if (checkedId == R.id.rb_window_transfer) finalType = 2;
                    else if (checkedId == R.id.rb_window_liability) finalType = 3;
                    else if (checkedId == R.id.rb_window_loan) finalType = 4;

                    String finalCat = selectedCategory[0];
                    String targetObject = null;
                    int liabilityLoanType = -1;
                    int targetAssetId = 0;
                    double transferFee = 0.0;

                    int assetId = 0;
                    if (finalType == 2) {
                        finalCat = "资产互转";
                        if (transferAssets.size() < 2) {
                            Toast.makeText(this, "请先在资产页添加至少两个账户", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        int fPos = spTransferFrom != null ? spTransferFrom.getSelectedItemPosition() : -1;
                        int tPos = spTransferTo != null ? spTransferTo.getSelectedItemPosition() : -1;
                        if (fPos < 0 || fPos >= transferAssets.size() || tPos < 0 || tPos >= transferAssets.size()) {
                            Toast.makeText(this, "请选择转出和转入账户", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        AssetAccount fromAcc = transferAssets.get(fPos);
                        AssetAccount toAcc = transferAssets.get(tPos);
                        if (fromAcc.id == toAcc.id) {
                            Toast.makeText(this, "转出和转入账户不能相同", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        assetId = fromAcc.id;
                        targetAssetId = toAcc.id;
                        if (etTransferFee != null) {
                            String feeStr = etTransferFee.getText().toString().trim();
                            if (!feeStr.isEmpty()) {
                                try {
                                    transferFee = Math.max(0.0, Double.parseDouble(feeStr));
                                } catch (Exception ignored) {
                                    Toast.makeText(this, "手续费格式错误", Toast.LENGTH_SHORT).show();
                                    return;
                                }
                            }
                        }
                        if (finalRemark.isEmpty()) {
                            finalRemark = fromAcc.name + " → " + toAcc.name;
                        }
                    } else if (checkedId == R.id.rb_window_liability) {
                        targetObject = etTarget.getText().toString().trim();
                        if (targetObject.isEmpty()) { Toast.makeText(this, "请输入负债对象", Toast.LENGTH_SHORT).show(); return; }
                        liabilityLoanType = 1; // 1代表负债资产
                    } else if (checkedId == R.id.rb_window_loan) {
                        targetObject = etTarget.getText().toString().trim();
                        if (targetObject.isEmpty()) { Toast.makeText(this, "请输入借出对象", Toast.LENGTH_SHORT).show(); return; }
                        liabilityLoanType = 2; // 2代表借出资产
                    } else if ("自定义".equals(finalCat)) {
                        String customInput = etCategory.getText().toString().trim();
                        if (!customInput.isEmpty()) {
                            finalCat = customInput;
                        } else {
                            Toast.makeText(this, "请输入自定义分类", Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }

                    if (finalType != 2 && isAssetEnabled) {
                        int selectedPos = spAsset.getSelectedItemPosition();
                        if (selectedPos >= 0 && selectedPos < loadedAssets.size()) {
                            assetId = loadedAssets.get(selectedPos).id;
                        }
                    }

                    String symbol = isCurrencyEnabled ? btnCurrency.getText().toString() : "¥";
                    long selectedLedgerId = finalType == 2 ? 0L : ledgerBinding.getSelectedLedgerId();
                    boolean isAaSelected = finalType != 2 && ledgerBinding.isSelectedAaLedger();
                    if (isAaSelected && finalType != 0) {
                        Toast.makeText(this, "AA 账本仅支持记录支出", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    // 【修改】加上最后的 isExcludedFromBudget[0]、selectedLedgerId、selectedTime[0]、targetAssetId、transferFee 以及跨币种汇率/折算金额
                    double resolvedRate = finalType != 2 ? conversionBinder.resolveExchangeRate(finalAmount) : 0.0;
                    double resolvedAssetAmount = finalType != 2 ? conversionBinder.resolveAssetAmount(finalAmount) : 0.0;
                    saveToDatabase(finalAmount, finalType, finalCat, finalType == 2 ? "" : selectedSubCategory, finalNote, finalRemark, assetId, symbol, currentPhotoPath[0], targetObject, liabilityLoanType, finalType != 2 && isExcludedFromBudget[0], selectedLedgerId, selectedTime[0], targetAssetId, transferFee, resolvedRate, resolvedAssetAmount);
                    closeWindow(windowManager, floatView);
                    if (!isAaSelected) {
                        com.example.budgetapp.util.BookkeepingToastHelper.show(
                                this, "快捷磁贴记账", finalType, finalAmount, finalCat, finalType == 2 ? "" : selectedSubCategory, finalRemark);
                    }
                } catch (Exception e) {
                    Toast.makeText(this, "金额格式错误", Toast.LENGTH_SHORT).show();
                }
            });

            btnCancel.setOnClickListener(v -> closeWindow(windowManager, floatView));
            com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(this, floatView);
            com.example.budgetapp.miuix.MiuixQuickOverlayController.attach(
                    themeContext,
                    floatView,
                    false,
                    selectedTime[0],
                    ts -> selectedTime[0] = ts,
                    selectedSubCategory,
                    sub -> {
                        selectedSubCategory = sub;
                        updateCategoryHint.run();
                    }
            );
            windowManager.addView(floatView, params);

        } catch (Exception e) {
            e.printStackTrace();
        }
    }
    // --- 新增辅助方法 START ---

    interface PhotoActionResult {
        void onAction(int type);
    }

    private void showLocalPhotoDialog(Context context, android.widget.FrameLayout root, PhotoActionResult listener) {
        View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_photo_action, root, false);
        com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(context, dialogView);
        
        // 背景遮罩
        View mask = new View(context);
        mask.setBackgroundColor(Color.parseColor("#80000000"));
        mask.setOnClickListener(v -> {
            root.removeView(mask);
            root.removeView(dialogView);
        });
        
        android.widget.FrameLayout.LayoutParams params = new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT, 
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT);
        root.addView(mask, params);

        android.view.ViewGroup.LayoutParams lp = dialogView.getLayoutParams();
        android.widget.FrameLayout.LayoutParams dialogParams = new android.widget.FrameLayout.LayoutParams(
                lp.width,
                lp.height);
        dialogParams.gravity = Gravity.CENTER;
        root.addView(dialogView, dialogParams);

        // 绑定事件
        dialogView.findViewById(R.id.btn_action_camera).setOnClickListener(v -> {
            root.removeView(mask);
            root.removeView(dialogView);
            listener.onAction(PhotoActionActivity.ACTION_CAMERA);
        });

        dialogView.findViewById(R.id.btn_action_gallery).setOnClickListener(v -> {
            root.removeView(mask);
            root.removeView(dialogView);
            listener.onAction(PhotoActionActivity.ACTION_GALLERY);
        });

        dialogView.findViewById(R.id.btn_action_cancel).setOnClickListener(v -> {
            root.removeView(mask);
            root.removeView(dialogView);
        });
    }

    private void hideWindowAndStartPhotoActivity(int actionType, String uri, String[] currentPhotoPathRef) {
        // 1. 隐藏悬浮窗
        if (windowRootView != null) windowRootView.setVisibility(View.GONE);

        Intent intent = new Intent(this, PhotoActionActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra(PhotoActionActivity.EXTRA_ACTION_TYPE, actionType);
        if (uri != null) {
            intent.putExtra(PhotoActionActivity.EXTRA_IMAGE_URI, uri);
        }
        
        intent.putExtra(PhotoActionActivity.EXTRA_RECEIVER, new ResultReceiver(new Handler(Looper.getMainLooper())) {
            @Override
            protected void onReceiveResult(int resultCode, Bundle resultData) {
                // 2. 恢复悬浮窗
                if (windowRootView != null) windowRootView.setVisibility(View.VISIBLE);
                
                if (resultCode == 1 && resultData != null) {
                    String resultUri = resultData.getString(PhotoActionActivity.KEY_RESULT_URI);
                    if (currentPhotoPathRef != null) {
                        currentPhotoPathRef[0] = resultUri;
                    }
                    if (resultUri != null && windowRootView != null) {
                        Button btnView = windowRootView.findViewById(R.id.btn_window_view_photo);
                        if (btnView != null) btnView.setVisibility(View.VISIBLE);
                    }
                }
            }
        });
        startActivity(intent);
    }
    // --- 新增辅助方法 END ---

    private void showSubCategoryDialog(Context context, String parentCategory, CategoryAdapter adapter, Runnable onSelectionChanged) {
        // ... (保持之前的二级分类 Dialog 逻辑不变) ...
        // ... 为节省篇幅，此处省略，逻辑与之前提交的完全一致，请保留原代码 ...
        // 提示：一定要记得在这里设置 dialog.getWindow().setType(...)
        
        // 1. 获取数据
        List<String> subCats = CategoryManager.getSubCategories(this, parentCategory);

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        View subCatView = LayoutInflater.from(context).inflate(R.layout.dialog_select_sub_category, null);
        builder.setView(subCatView);

        AlertDialog subCatDialog = builder.create();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            subCatDialog.getWindow().setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        } else {
            subCatDialog.getWindow().setType(WindowManager.LayoutParams.TYPE_PHONE);
        }

        subCatDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        com.example.budgetapp.miuix.MiuixViewStyler.applyHyperOsGlassWindow(context, subCatDialog.getWindow());
        com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(context, subCatView);

        TextView tvTitle = subCatView.findViewById(R.id.tv_title);
        tvTitle.setText(parentCategory + " - 选择细分");

        ChipGroup cgSubCategories = subCatView.findViewById(R.id.cg_sub_categories);
        TextView tvEmpty = subCatView.findViewById(R.id.tv_empty);
        View nsvContainer = subCatView.findViewById(R.id.nsv_container);
        Button btnCancel = subCatView.findViewById(R.id.btn_cancel);

        if (subCats.isEmpty()) {
            cgSubCategories.setVisibility(View.GONE);
            tvEmpty.setVisibility(View.VISIBLE);
            nsvContainer.setMinimumHeight(150);
        } else {
            cgSubCategories.setVisibility(View.VISIBLE);
            tvEmpty.setVisibility(View.GONE);

            int bgDefault = ContextCompat.getColor(context, R.color.cat_unselected_bg);
            int bgChecked = ContextCompat.getColor(context, R.color.app_blue);
            int textDefault = ContextCompat.getColor(context, R.color.text_primary);
            int textChecked = ContextCompat.getColor(context, R.color.cat_selected_text);

            int[][] states = new int[][] { new int[] { android.R.attr.state_checked }, new int[] { } };
            ColorStateList bgStateList = new ColorStateList(states, new int[] { bgChecked, bgDefault });
            ColorStateList textStateList = new ColorStateList(states, new int[] { textChecked, textDefault });

            for (String subCatName : subCats) {
                Chip chip = new Chip(context);
                chip.setText(subCatName);
                chip.setCheckable(true);
                chip.setClickable(true);
                chip.setChipBackgroundColor(bgStateList);
                chip.setTextColor(textStateList);
                chip.setChipStrokeWidth(0);
                chip.setCheckedIconVisible(false);

                if (subCatName.equals(selectedSubCategory)) {
                    chip.setChecked(true);
                }

                chip.setOnClickListener(v -> {
                    if (subCatName.equals(selectedSubCategory)) {
                        selectedSubCategory = null;
                        Toast.makeText(this, "已取消细分", Toast.LENGTH_SHORT).show();
                    } else {
                        selectedSubCategory = subCatName;
                        Toast.makeText(this, "已选择: " + subCatName, Toast.LENGTH_SHORT).show();
                    }
                    if (adapter != null) {
                        adapter.setSelectedCategory(parentCategory);
                    }
                    if (onSelectionChanged != null) {
                        onSelectionChanged.run();
                    }
                    subCatDialog.dismiss();
                });
                cgSubCategories.addView(chip);
            }
            com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(context, cgSubCategories);
        }
        btnCancel.setOnClickListener(v -> subCatDialog.dismiss());
        subCatDialog.show();
    }

    private void closeWindow(WindowManager wm, View view) {
        try {
            if (view != null && wm != null) wm.removeView(view);
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            isWindowShowing = false;
            windowRootView = null; // 清理引用
        }
    }

    private void saveToDatabase(double amount, int type, String category, String subCategory, String note, String remark, int assetId, String currencySymbol, String photoPath, String targetObject, int liabilityLoanType, boolean excludeFromBudget, long ledgerId, long txTime, int targetAssetId, double transferFee, double exchangeRate, double assetAmount) {
        final long finalTxTime = txTime > 0L ? txTime : System.currentTimeMillis();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            AppDatabase db = AppDatabase.getDatabase(getApplicationContext());
            if (ledgerId > 0L) {
                com.example.budgetapp.database.LedgerEntity targetLedger = db.ledgerDao().getLedgerByIdSync(ledgerId);
                if (targetLedger != null && targetLedger.isAaMode() && type == 0) {
                    com.example.budgetapp.aa.AaQuickRecordHelper.QuickAaInsertResult res =
                            com.example.budgetapp.aa.AaQuickRecordHelper.insertQuickAaExpenseSync(
                                    getApplicationContext(),
                                    ledgerId,
                                    amount,
                                    category,
                                    subCategory,
                                    note,
                                    remark,
                                    finalTxTime
                            );
                    if (res != null) {
                        String tip = String.format(
                                Locale.CHINA,
                                "[AA·%s] 已记入 %.2f（%s买单·%d人均摊）",
                                res.getLedgerName(), amount, res.getPayerName(), res.getMemberCount()
                        );
                        new Handler(Looper.getMainLooper()).post(() ->
                                Toast.makeText(getApplicationContext(), tip, Toast.LENGTH_SHORT).show()
                        );
                    }
                    return;
                }
            }

            Transaction t = new Transaction();
            t.date = finalTxTime;
            t.type = type;
            t.category = category;
            t.subCategory = subCategory;
            t.amount = amount;
            t.note = note;
            t.remark = remark;
            t.assetId = assetId;
            t.targetAssetId = type == 2 ? targetAssetId : 0;
            t.transferFee = type == 2 ? Math.max(0.0, transferFee) : 0.0;
            t.currencySymbol = currencySymbol;
            if (exchangeRate > 0.000001) t.exchangeRate = exchangeRate;
            if (assetAmount > 0.000001) t.assetAmount = assetAmount;
            t.photoPath = photoPath;
            t.targetObject = targetObject;

            t.excludeFromBudget = excludeFromBudget;
            t.ledgerId = ledgerId > 0L
                    ? ledgerId
                    : com.example.budgetapp.util.LedgerManager.getDefaultLedgerIdSync(getApplicationContext());

            com.example.budgetapp.util.TagManager.autoPopulateTagsIfNeeded(this, t);
            AssetAccount resolvedPrimaryAsset = assetId != 0
                    ? db.assetAccountDao().getAssetByIdSync(assetId)
                    : null;
            double primaryAssetDelta = resolvedPrimaryAsset != null
                    ? com.example.budgetapp.util.CurrencyConversionHelper.ensureAssetAmountResolved(
                            getApplicationContext(), t, resolvedPrimaryAsset)
                    : amount;
            db.transactionDao().insert(t);

            // 1. 同步影响【对方资产】（负债/借出对象）
            if (targetObject != null && !targetObject.isEmpty() && liabilityLoanType != -1) {
                // 负债借入或借出：增加对应账户金额
                List<AssetAccount> targets = db.assetAccountDao().getAssetsByTypeSync(liabilityLoanType);
                AssetAccount existingTarget = null;
                if (targets != null) {
                    for (AssetAccount a : targets) {
                        if (a.name.equals(targetObject)) {
                            existingTarget = a;
                            break;
                        }
                    }
                }
                if (existingTarget != null) {
                    existingTarget.amount += amount; // 无论负债还是借出，账户总额都增加
                    db.assetAccountDao().update(existingTarget);
                } else {
                    AssetAccount newTarget = new AssetAccount(targetObject, 0, liabilityLoanType);
                    newTarget.amount = amount;
                    db.assetAccountDao().insert(newTarget);
                }
            } else if (type == 0 && remark != null && !remark.isEmpty()) {
                // 支出还款：检查备注是否匹配负债账户名称
                AssetAccount liabilityAccount = db.assetAccountDao().getAssetByNameAndType(remark, 1);
                if (liabilityAccount != null) {
                    liabilityAccount.amount -= amount;
                    if (liabilityAccount.amount <= 0) {
                        liabilityAccount.amount = 0;
                    }
                    db.assetAccountDao().update(liabilityAccount);
                }
            } else if (type == 1 && remark != null && !remark.isEmpty()) {
                // 收入收款：检查备注是否匹配借出账户名称
                AssetAccount lentAccount = db.assetAccountDao().getAssetByNameAndType(remark, 2);
                if (lentAccount != null) {
                    lentAccount.amount -= amount;
                    if (lentAccount.amount <= 0) {
                        lentAccount.amount = 0;
                    }
                    db.assetAccountDao().update(lentAccount);
                }
            }

            // 2. 同步影响【己方资产】（使用的支付/收款账户；转账为双向同步）
            if (type == 2) {
                if (resolvedPrimaryAsset != null) {
                    double feeDelta = transferFee > 0.0
                            ? com.example.budgetapp.util.CurrencyConversionHelper.round2(
                                    transferFee * (t.exchangeRate > 0.000001 ? t.exchangeRate : 1.0))
                            : 0.0;
                    double outDelta = primaryAssetDelta + feeDelta;
                    if (resolvedPrimaryAsset.type == 0) resolvedPrimaryAsset.amount -= outDelta;
                    else if (resolvedPrimaryAsset.type == 1 || resolvedPrimaryAsset.type == 2) resolvedPrimaryAsset.amount += outDelta;
                    db.assetAccountDao().update(resolvedPrimaryAsset);
                }
                if (targetAssetId != 0 && targetAssetId != assetId) {
                    AssetAccount toAsset = db.assetAccountDao().getAssetByIdSync(targetAssetId);
                    if (toAsset != null) {
                        double inDelta = com.example.budgetapp.util.CurrencyConversionHelper.convertAmountSync(
                                getApplicationContext(), amount, t.currencySymbol, toAsset.currencySymbol);
                        if (toAsset.type == 0) toAsset.amount += inDelta;
                        else if (toAsset.type == 1 || toAsset.type == 2) toAsset.amount = Math.max(0.0, toAsset.amount - inDelta);
                        db.assetAccountDao().update(toAsset);
                    }
                }
            } else if (resolvedPrimaryAsset != null) {
                if (resolvedPrimaryAsset.type == 0) {
                    if (type == 1) resolvedPrimaryAsset.amount += primaryAssetDelta;
                    else resolvedPrimaryAsset.amount -= primaryAssetDelta;
                } else if (resolvedPrimaryAsset.type == 1 || resolvedPrimaryAsset.type == 2) {
                    if (type == 1) resolvedPrimaryAsset.amount -= primaryAssetDelta;
                    else resolvedPrimaryAsset.amount += primaryAssetDelta;
                }
                db.assetAccountDao().update(resolvedPrimaryAsset);
            }

            // 👇👇👇 一键刷新所有桌面小组件 👇👇👇
            com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(getApplicationContext());
            
            // 触发 WebDAV 自动同步
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplicationContext());

        }); // 这里是 execute 的结尾大括号
    }
}