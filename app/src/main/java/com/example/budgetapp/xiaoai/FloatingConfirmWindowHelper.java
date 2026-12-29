package com.example.budgetapp.xiaoai;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.R;
import com.example.budgetapp.ai.TransactionDraft;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.ui.CategoryAdapter;
import com.example.budgetapp.util.AssetSpinnerAdapter;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.CurrencyUtils;
import com.example.budgetapp.util.HapticUtils;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Queue;

/**
 * 复用无障碍/磁贴同款 `window_confirm_transaction` 悬浮确认窗，
 * 供澎湃 OS 小爱兜底重定向 AI 记账即时弹出，无需离开当前应用。
 */
public final class FloatingConfirmWindowHelper {

    private static final String TAG = "FloatingConfirmWindow";
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final Queue<TransactionDraft> DRAFT_QUEUE = new ArrayDeque<>();
    private static boolean isShowing = false;

    private FloatingConfirmWindowHelper() {}

    public static boolean canShowOverlay(Context context) {
        if (context == null) return false;
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context);
    }

    public static void showDrafts(Context context, List<TransactionDraft> drafts) {
        if (context == null || drafts == null || drafts.isEmpty()) return;
        final Context appCtx = context.getApplicationContext();
        MAIN_HANDLER.post(() -> {
            for (TransactionDraft d : drafts) {
                if (d != null && d.amount > 0) {
                    DRAFT_QUEUE.offer(d);
                }
            }
            if (!isShowing) {
                showNext(appCtx);
            }
        });
    }

    private static void showNext(Context appCtx) {
        TransactionDraft draft = DRAFT_QUEUE.poll();
        if (draft == null) {
            isShowing = false;
            return;
        }
        if (!canShowOverlay(appCtx)) {
            DRAFT_QUEUE.clear();
            isShowing = false;
            return;
        }
        showSingleDraft(appCtx, draft);
    }

    private static void showSingleDraft(Context appCtx, TransactionDraft draft) {
        try {
            WindowManager wm = (WindowManager) appCtx.getSystemService(Context.WINDOW_SERVICE);
            if (wm == null) {
                showNext(appCtx);
                return;
            }

            WindowManager.LayoutParams params = new WindowManager.LayoutParams();
            params.type = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            params.format = PixelFormat.TRANSLUCENT;
            params.width = WindowManager.LayoutParams.MATCH_PARENT;
            params.height = WindowManager.LayoutParams.MATCH_PARENT;
            params.flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            params.dimAmount = 0.5f;
            com.example.budgetapp.miuix.MiuixQuickOverlayController.configureLayoutParams(appCtx, params);

            ContextThemeWrapper themeCtx = new ContextThemeWrapper(appCtx, R.style.Theme_BudgetApp);
            View floatView = LayoutInflater.from(themeCtx).inflate(R.layout.window_confirm_transaction, null);

            isShowing = true;

            Runnable dismissAndNext = () -> {
                try {
                    wm.removeView(floatView);
                } catch (Throwable ignored) {
                }
                isShowing = false;
                MAIN_HANDLER.postDelayed(() -> showNext(appCtx), 120L);
            };

            View rootView = floatView.findViewById(R.id.window_root);
            if (rootView != null) {
                rootView.setOnClickListener(v -> dismissAndNext.run());
            }
            View cardContent = floatView.findViewById(R.id.window_card_content);
            if (cardContent != null) {
                cardContent.setOnClickListener(v -> { /* 拦截穿透 */ });
            }

            EditText etAmount = floatView.findViewById(R.id.et_window_amount);
            TextView tvCategoryHint = floatView.findViewById(R.id.tv_window_category_hint);
            RadioGroup rgType = floatView.findViewById(R.id.rg_window_type);
            RecyclerView rvCategory = floatView.findViewById(R.id.rv_window_category);
            EditText etCategory = floatView.findViewById(R.id.et_window_category);
            EditText etRemark = floatView.findViewById(R.id.et_window_remark);
            Spinner spAsset = floatView.findViewById(R.id.sp_asset);
            Button btnCurrency = floatView.findViewById(R.id.btn_window_currency);
            ImageView ivExcludeBudget = floatView.findViewById(R.id.iv_window_exclude_budget);
            Button btnSave = floatView.findViewById(R.id.btn_window_save);
            Button btnCancel = floatView.findViewById(R.id.btn_window_cancel);
            Button btnTakePhoto = floatView.findViewById(R.id.btn_window_take_photo);
            Button btnViewPhoto = floatView.findViewById(R.id.btn_window_view_photo);
            EditText etTarget = floatView.findViewById(R.id.et_window_target);

            if (btnTakePhoto != null) btnTakePhoto.setVisibility(View.GONE);
            if (btnViewPhoto != null) btnViewPhoto.setVisibility(View.GONE);

            SharedPreferences prefs = appCtx.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
            boolean isBudgetEnabled = prefs.getBoolean("is_budget_enabled", false);
            final boolean[] isExcluded = {draft.excludeFromBudget};

            if (isBudgetEnabled && ivExcludeBudget != null) {
                ivExcludeBudget.setVisibility(View.VISIBLE);
                Runnable updateDot = () -> {
                    if (isExcluded[0]) {
                        ivExcludeBudget.setColorFilter(ContextCompat.getColor(themeCtx, R.color.app_blue));
                        ivExcludeBudget.setImageResource(R.drawable.ic_dot_filled);
                    } else {
                        ivExcludeBudget.setColorFilter(Color.parseColor("#888888"));
                        ivExcludeBudget.setImageResource(R.drawable.ic_dot_outline);
                    }
                };
                updateDot.run();
                ivExcludeBudget.setOnClickListener(v -> {
                    HapticUtils.tap(v);
                    isExcluded[0] = !isExcluded[0];
                    updateDot.run();
                    Toast.makeText(appCtx, isExcluded[0] ? "该笔账单将不计入预算" : "该笔账单正常计入预算", Toast.LENGTH_SHORT).show();
                });
            } else if (ivExcludeBudget != null) {
                ivExcludeBudget.setVisibility(View.GONE);
            }

            boolean isCurrencyEnabled = prefs.getBoolean("enable_currency", false);
            if (isCurrencyEnabled && btnCurrency != null) {
                btnCurrency.setVisibility(View.VISIBLE);
                String sym = !TextUtils.isEmpty(draft.currencySymbol)
                        ? draft.currencySymbol
                        : prefs.getString("default_currency_symbol", "¥");
                btnCurrency.setText(sym);
                btnCurrency.setOnClickListener(v -> CurrencyUtils.showCurrencyDialog(themeCtx, btnCurrency, true));
            } else if (btnCurrency != null) {
                btnCurrency.setVisibility(View.GONE);
            }

            // 预填金额
            etAmount.setText(String.format(Locale.US, "%.2f", draft.amount));

            // 预填分类与二级分类
            List<String> expenseCats = CategoryManager.getExpenseCategories(appCtx);
            List<String> incomeCats = CategoryManager.getIncomeCategories(appCtx);
            boolean isIncome = draft.type == 1;
            List<String> initialCats = isIncome ? incomeCats : expenseCats;

            String initCat = (!TextUtils.isEmpty(draft.category) && initialCats.contains(draft.category))
                    ? draft.category
                    : (initialCats.isEmpty() ? "自定义" : initialCats.get(0));
            final String[] selectedCategory = {initCat};
            final String[] selectedSubCategory = {TextUtils.isEmpty(draft.subCategory) ? null : draft.subCategory};

            Runnable updateCategoryHint = () -> {
                if (tvCategoryHint == null) return;
                String cat = selectedCategory[0];
                String sub = selectedSubCategory[0];
                if (TextUtils.isEmpty(cat) || "自定义".equals(cat)) {
                    tvCategoryHint.setVisibility(View.GONE);
                } else if (!TextUtils.isEmpty(sub)) {
                    tvCategoryHint.setText(cat + " - " + sub);
                    tvCategoryHint.setVisibility(View.VISIBLE);
                } else {
                    tvCategoryHint.setText(cat);
                    tvCategoryHint.setVisibility(View.VISIBLE);
                }
            };
            updateCategoryHint.run();

            rvCategory.setLayoutManager(new GridLayoutManager(themeCtx, 5));
            CategoryAdapter categoryAdapter = new CategoryAdapter(themeCtx, initialCats, selectedCategory[0], cat -> {
                selectedCategory[0] = cat;
                selectedSubCategory[0] = null;
                updateCategoryHint.run();
                if ("自定义".equals(cat)) {
                    etCategory.setVisibility(View.VISIBLE);
                    etCategory.requestFocus();
                } else {
                    etCategory.setVisibility(View.GONE);
                }
            });
            categoryAdapter.setOnCategoryLongClickListener(cat -> {
                if (CategoryManager.isSubCategoryEnabled(appCtx) && !"自定义".equals(cat)) {
                    if (!cat.equals(selectedCategory[0])) {
                        categoryAdapter.setSelectedCategory(cat);
                        selectedCategory[0] = cat;
                        selectedSubCategory[0] = null;
                        etCategory.setVisibility(View.GONE);
                        updateCategoryHint.run();
                    }
                    showSubCategoryDialog(themeCtx, appCtx, cat, selectedSubCategory, categoryAdapter, updateCategoryHint);
                    return true;
                }
                return false;
            });
            rvCategory.setAdapter(categoryAdapter);

            View cardCategory = floatView.findViewById(R.id.card_window_category);
            View layoutLedgerAssetRow = floatView.findViewById(R.id.layout_ledger_asset_row);
            View layoutTransfer = floatView.findViewById(R.id.layout_window_transfer);
            Spinner spTransferFrom = floatView.findViewById(R.id.sp_window_transfer_from);
            Spinner spTransferTo = floatView.findViewById(R.id.sp_window_transfer_to);
            TextView btnTransferSwap = floatView.findViewById(R.id.btn_window_transfer_swap);
            EditText etTransferFee = floatView.findViewById(R.id.et_window_transfer_fee);
            final List<AssetAccount> transferAssets = new ArrayList<>();

            boolean isInitialTransfer = draft.isTransfer || draft.type == 2;
            rgType.check(isInitialTransfer ? R.id.rb_window_transfer : (isIncome ? R.id.rb_window_income : R.id.rb_window_expense));
            if (isInitialTransfer) {
                if (cardCategory != null) cardCategory.setVisibility(View.GONE);
                if (layoutLedgerAssetRow != null) layoutLedgerAssetRow.setVisibility(View.GONE);
                if (layoutTransfer != null) layoutTransfer.setVisibility(View.VISIBLE);
                if (etTransferFee != null && draft.transferFee > 0) {
                    etTransferFee.setText(String.format(Locale.CHINA, "%.2f", draft.transferFee));
                }
            }
            etCategory.setVisibility(!isInitialTransfer && "自定义".equals(initCat) ? View.VISIBLE : View.GONE);

            rgType.setOnCheckedChangeListener((group, checkedId) -> {
                boolean isTransfer = (checkedId == R.id.rb_window_transfer);
                if (cardCategory != null) cardCategory.setVisibility(isTransfer ? View.GONE : View.VISIBLE);
                if (layoutLedgerAssetRow != null) layoutLedgerAssetRow.setVisibility(isTransfer ? View.GONE : View.VISIBLE);
                if (layoutTransfer != null) layoutTransfer.setVisibility(isTransfer ? View.VISIBLE : View.GONE);
                if (isTransfer) {
                    selectedCategory[0] = "资产互转";
                    selectedSubCategory[0] = null;
                    updateCategoryHint.run();
                    return;
                }
                if (checkedId == R.id.rb_window_income) {
                    rvCategory.setVisibility(View.VISIBLE);
                    etTarget.setVisibility(View.GONE);
                    categoryAdapter.updateData(incomeCats);
                    String first = incomeCats.isEmpty() ? "自定义" : incomeCats.get(0);
                    categoryAdapter.setSelectedCategory(first);
                    selectedCategory[0] = first;
                    selectedSubCategory[0] = null;
                    etCategory.setVisibility("自定义".equals(first) ? View.VISIBLE : View.GONE);
                    updateCategoryHint.run();
                } else if (checkedId == R.id.rb_window_expense) {
                    rvCategory.setVisibility(View.VISIBLE);
                    etTarget.setVisibility(View.GONE);
                    categoryAdapter.updateData(expenseCats);
                    String first = expenseCats.isEmpty() ? "自定义" : expenseCats.get(0);
                    categoryAdapter.setSelectedCategory(first);
                    selectedCategory[0] = first;
                    selectedSubCategory[0] = null;
                    etCategory.setVisibility("自定义".equals(first) ? View.VISIBLE : View.GONE);
                    updateCategoryHint.run();
                } else if (checkedId == R.id.rb_window_liability) {
                    rvCategory.setVisibility(View.GONE);
                    etCategory.setVisibility(View.GONE);
                    etTarget.setVisibility(View.VISIBLE);
                    etTarget.setHint("负债对象");
                    selectedCategory[0] = "借入";
                    selectedSubCategory[0] = null;
                    updateCategoryHint.run();
                } else if (checkedId == R.id.rb_window_loan) {
                    rvCategory.setVisibility(View.GONE);
                    etCategory.setVisibility(View.GONE);
                    etTarget.setVisibility(View.VISIBLE);
                    etTarget.setHint("借出对象");
                    selectedCategory[0] = "借出";
                    selectedSubCategory[0] = null;
                    updateCategoryHint.run();
                }
            });

            // 预填时间与备注（备注统一填入备注输入框，不再显示旧「记录标识」框，保存时仍保留时间戳到 note）
            final long[] selectedTime = { draft.date > 0L ? draft.date : System.currentTimeMillis() };
            String initialRemark = com.example.budgetapp.util.ThemeConfig.extractEditableRemark(draft.note, "");
            if (etRemark != null) {
                etRemark.setText(initialRemark != null ? initialRemark : "");
            }

            // 预填资产列表 & 多账本轻量选择器（若 draft 指定了 AA 接管账本则直接预选，允许自由切换）
            AssistantConfig config = new AssistantConfig(appCtx);
            final List<AssetAccount> loadedAssets = new ArrayList<>();
            final AssetSpinnerAdapter transferFromAdapter = spTransferFrom != null ? new AssetSpinnerAdapter(themeCtx) : null;
            final AssetSpinnerAdapter transferToAdapter = spTransferTo != null ? new AssetSpinnerAdapter(themeCtx) : null;
            if (spTransferFrom != null && transferFromAdapter != null) {
                spTransferFrom.setAdapter(transferFromAdapter);
                AssetSpinnerAdapter.limitDropDownHeight(spTransferFrom);
            }
            if (spTransferTo != null && transferToAdapter != null) {
                spTransferTo.setAdapter(transferToAdapter);
                AssetSpinnerAdapter.limitDropDownHeight(spTransferTo);
            }
            if (btnTransferSwap != null && spTransferFrom != null && spTransferTo != null) {
                btnTransferSwap.setOnClickListener(v -> {
                    HapticUtils.tap(v);
                    int f = spTransferFrom.getSelectedItemPosition();
                    int t = spTransferTo.getSelectedItemPosition();
                    if (f >= 0 && t >= 0) {
                        spTransferFrom.setSelection(t);
                        spTransferTo.setSelection(f);
                    }
                });
            }

            final AssetSpinnerAdapter spinnerAdapter = (config.isAssetsEnabled() && spAsset != null) ? new AssetSpinnerAdapter(themeCtx) : null;
            if (spinnerAdapter != null) {
                spAsset.setVisibility(View.VISIBLE);
                spAsset.setAdapter(spinnerAdapter);
                AssetSpinnerAdapter.limitDropDownHeight(spAsset);
            } else if (spAsset != null) {
                spAsset.setVisibility(View.GONE);
            }

            final com.example.budgetapp.util.CurrencyConversionBinder conversionBinder =
                    new com.example.budgetapp.util.CurrencyConversionBinder(
                            appCtx, floatView, etAmount, btnCurrency, spAsset,
                            loadedAssets, config.isAssetsEnabled(), isCurrencyEnabled, null
                    );
            conversionBinder.setForceHidden(draft.type == 2);
            if (isCurrencyEnabled && btnCurrency != null) {
                btnCurrency.setOnClickListener(v ->
                        CurrencyUtils.showCurrencyDialog(themeCtx, btnCurrency, true, conversionBinder::refresh));
            }

            AppDatabase.databaseWriteExecutor.execute(() -> {
                List<AssetAccount> assets = AppDatabase.getDatabase(appCtx).assetAccountDao().getAssetsByTypeSync(0);
                List<AssetAccount> liabilities = AppDatabase.getDatabase(appCtx).assetAccountDao().getAssetsByTypeSync(1);
                loadedAssets.clear();
                AssetAccount none = new AssetAccount("不关联资产", 0, 0);
                none.id = 0;
                loadedAssets.add(none);
                transferAssets.clear();
                if (assets != null) {
                    loadedAssets.addAll(assets);
                    transferAssets.addAll(assets);
                }
                if (liabilities != null) {
                    loadedAssets.addAll(liabilities);
                    transferAssets.addAll(liabilities);
                }

                int targetAssetId = draft.assetId > 0 ? draft.assetId : config.getDefaultAssetId();
                int initFromId = draft.fromAssetId > 0 ? draft.fromAssetId : targetAssetId;
                int initToId = draft.toAssetId;
                MAIN_HANDLER.post(() -> {
                    if (spinnerAdapter != null) {
                        spinnerAdapter.clear();
                        spinnerAdapter.addAll(loadedAssets);
                        spinnerAdapter.notifyDataSetChanged();
                        if (targetAssetId > 0) {
                            for (int i = 0; i < loadedAssets.size(); i++) {
                                if (loadedAssets.get(i).id == targetAssetId) {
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
                        if (!transferAssets.isEmpty()) {
                            int fIdx = 0;
                            for (int i = 0; i < transferAssets.size(); i++) {
                                if (transferAssets.get(i).id == initFromId) { fIdx = i; break; }
                            }
                            int tIdx = transferAssets.size() > 1 ? (fIdx == 0 ? 1 : 0) : 0;
                            if (initToId > 0) {
                                for (int i = 0; i < transferAssets.size(); i++) {
                                    if (transferAssets.get(i).id == initToId) { tIdx = i; break; }
                                }
                            }
                            spTransferFrom.setSelection(fIdx);
                            spTransferTo.setSelection(tIdx);
                        }
                    }
                });
            });

            final com.example.budgetapp.util.LedgerSpinnerHelper.Binding ledgerBinding =
                    com.example.budgetapp.util.LedgerSpinnerHelper.attachAboveAnchor(
                            themeCtx, appCtx, spAsset, false, draft.ledgerId
                    );
            ledgerBinding.setOnLedgerSelectedListener(selectedLedger -> {
                boolean isAa = selectedLedger != null && selectedLedger.isAaMode();
                if (isAa) {
                    if (rgType.getCheckedRadioButtonId() != R.id.rb_window_expense) {
                        rgType.check(R.id.rb_window_expense);
                    }
                    if (spAsset != null) spAsset.setVisibility(View.GONE);
                    conversionBinder.setForceHidden(true);
                    btnSave.setText("记入 AA");
                } else {
                    if (spAsset != null) {
                        spAsset.setVisibility(config.isAssetsEnabled() ? View.VISIBLE : View.GONE);
                    }
                    conversionBinder.setForceHidden(rgType.getCheckedRadioButtonId() == R.id.rb_window_transfer);
                    btnSave.setText("保存");
                }
            });

            btnCancel.setOnClickListener(v -> {
                HapticUtils.tap(v);
                dismissAndNext.run();
            });

            btnSave.setOnClickListener(v -> {
                String amountStr = etAmount.getText().toString().trim();
                if (amountStr.isEmpty()) {
                    HapticUtils.reject(v);
                    Toast.makeText(appCtx, "请输入金额", Toast.LENGTH_SHORT).show();
                    return;
                }
                double finalAmount;
                try {
                    Double evaluated = com.example.budgetapp.util.AmountExpressionHelper.evaluateOrNull(amountStr);
                    if (evaluated == null || evaluated <= 0) {
                        HapticUtils.reject(v);
                        String msg = com.example.budgetapp.util.AmountExpressionHelper.hasDivisionByZero(amountStr)
                                ? "除数不能为 0" : "金额必须大于 0";
                        Toast.makeText(appCtx, msg, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    finalAmount = evaluated;
                } catch (Exception e) {
                    HapticUtils.reject(v);
                    Toast.makeText(appCtx, "金额格式不正确", Toast.LENGTH_SHORT).show();
                    return;
                }

                int checkedId = rgType.getCheckedRadioButtonId();
                int finalType = 0;
                String finalCat = selectedCategory[0];
                String targetObj = "";
                int selectedAssetId = 0;
                int transferTargetId = 0;
                double transferFeeVal = 0.0;
                String finalRemark = etRemark != null ? etRemark.getText().toString().trim() : "";

                if (checkedId == R.id.rb_window_transfer) {
                    finalType = 2;
                    finalCat = "资产互转";
                    if (transferAssets.size() < 2) {
                        HapticUtils.reject(v);
                        Toast.makeText(appCtx, "请先在资产页添加至少两个账户", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    int fPos = spTransferFrom != null ? spTransferFrom.getSelectedItemPosition() : -1;
                    int tPos = spTransferTo != null ? spTransferTo.getSelectedItemPosition() : -1;
                    if (fPos < 0 || fPos >= transferAssets.size() || tPos < 0 || tPos >= transferAssets.size()) {
                        HapticUtils.reject(v);
                        Toast.makeText(appCtx, "请选择转出和转入账户", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    AssetAccount fromAcc = transferAssets.get(fPos);
                    AssetAccount toAcc = transferAssets.get(tPos);
                    if (fromAcc.id == toAcc.id) {
                        HapticUtils.reject(v);
                        Toast.makeText(appCtx, "转出和转入账户不能相同", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    selectedAssetId = fromAcc.id;
                    transferTargetId = toAcc.id;
                    if (etTransferFee != null) {
                        String feeStr = etTransferFee.getText().toString().trim();
                        if (!feeStr.isEmpty()) {
                            try {
                                transferFeeVal = Math.max(0.0, Double.parseDouble(feeStr));
                            } catch (Exception ignored) {
                                HapticUtils.reject(v);
                                Toast.makeText(appCtx, "手续费格式不正确", Toast.LENGTH_SHORT).show();
                                return;
                            }
                        }
                    }
                    if (finalRemark.isEmpty()) {
                        finalRemark = fromAcc.name + " → " + toAcc.name;
                    }
                } else if (checkedId == R.id.rb_window_income) {
                    finalType = 1;
                } else if (checkedId == R.id.rb_window_liability) {
                    finalType = 1;
                    finalCat = "借入";
                    targetObj = etTarget.getText().toString().trim();
                } else if (checkedId == R.id.rb_window_loan) {
                    finalType = 0;
                    finalCat = "借出";
                    targetObj = etTarget.getText().toString().trim();
                }
                if (finalType != 2 && "自定义".equals(finalCat)) {
                    String custom = etCategory.getText().toString().trim();
                    finalCat = custom.isEmpty() ? "其他" : custom;
                }

                if (finalType != 2 && config.isAssetsEnabled() && spAsset != null && spAsset.getSelectedItemPosition() >= 0
                        && spAsset.getSelectedItemPosition() < loadedAssets.size()) {
                    selectedAssetId = loadedAssets.get(spAsset.getSelectedItemPosition()).id;
                }
                String finalSymbol = (isCurrencyEnabled && btnCurrency != null)
                        ? btnCurrency.getText().toString()
                        : "¥";
                String finalNote = com.example.budgetapp.miuix.MiuixQuickOverlayController.formatNoteTimestamp(selectedTime[0]);
                final long finalTxTime = selectedTime[0];
                String finalSub = (finalType == 2 || selectedSubCategory[0] == null) ? "" : selectedSubCategory[0];

                final int txType = finalType;
                final String txCat = finalCat;
                final int assetId = selectedAssetId;
                final int transferTargetIdFinal = transferTargetId;
                final double transferFeeFinal = transferFeeVal;
                final String finalRemarkCopy = finalRemark;
                final String targetObjectFinal = targetObj;
                final boolean excludeBudgetFinal = finalType != 2 && isExcluded[0];
                final long selectedLedgerIdFinal = finalType == 2 ? 0L : ledgerBinding.getSelectedLedgerId();
                final boolean isAaTargetFinal = finalType != 2 && ledgerBinding.isSelectedAaLedger();

                if (isAaTargetFinal && txType != 0) {
                    HapticUtils.reject(v);
                    Toast.makeText(appCtx, "AA 账本仅支持记录支出，请切换为支出或普通账本", Toast.LENGTH_SHORT).show();
                    return;
                }

                final double resolvedRateFinal = txType != 2 ? conversionBinder.resolveExchangeRate(finalAmount) : 0.0;
                final double resolvedAssetAmountFinal = txType != 2 ? conversionBinder.resolveAssetAmount(finalAmount) : 0.0;

                AppDatabase.databaseWriteExecutor.execute(() -> {
                    if (isAaTargetFinal) {
                        com.example.budgetapp.aa.AaQuickRecordHelper.QuickAaInsertResult res =
                                com.example.budgetapp.aa.AaQuickRecordHelper.insertQuickAaExpenseSync(
                                        appCtx,
                                        selectedLedgerIdFinal,
                                        finalAmount,
                                        txCat,
                                        finalSub,
                                        finalNote,
                                        finalRemarkCopy,
                                        finalTxTime
                                );
                        if (res != null) {
                            String tip = String.format(
                                    Locale.CHINA,
                                    "[AA·%s] 已记入 %.2f（%s买单·%d人均摊）",
                                    res.getLedgerName(), finalAmount, res.getPayerName(), res.getMemberCount()
                            );
                            MAIN_HANDLER.post(() -> Toast.makeText(appCtx, tip, Toast.LENGTH_SHORT).show());
                        }
                        return;
                    }
                    AppDatabase db = AppDatabase.getDatabase(appCtx);
                    Transaction tx = new Transaction();
                    tx.date = finalTxTime;
                    tx.type = txType;
                    tx.amount = finalAmount;
                    tx.category = txCat;
                    tx.subCategory = finalSub;
                    tx.note = finalNote;
                    tx.remark = finalRemarkCopy;
                    tx.assetId = assetId;
                    tx.targetAssetId = txType == 2 ? transferTargetIdFinal : 0;
                    tx.transferFee = txType == 2 ? Math.max(0.0, transferFeeFinal) : 0.0;
                    tx.currencySymbol = finalSymbol;
                    if (resolvedRateFinal > 0.000001) tx.exchangeRate = resolvedRateFinal;
                    if (resolvedAssetAmountFinal > 0.000001) tx.assetAmount = resolvedAssetAmountFinal;
                    tx.excludeFromBudget = excludeBudgetFinal;
                    tx.targetObject = targetObjectFinal;
                    tx.photoPath = "";
                    tx.ledgerId = selectedLedgerIdFinal > 0L
                            ? selectedLedgerIdFinal
                            : com.example.budgetapp.util.LedgerManager.getDefaultLedgerIdSync(appCtx);

                    AssetAccount primaryAcc = assetId > 0
                            ? db.assetAccountDao().getAssetByIdSync(assetId)
                            : null;
                    double primaryDelta = primaryAcc != null
                            ? com.example.budgetapp.util.CurrencyConversionHelper.ensureAssetAmountResolved(
                                    appCtx, tx, primaryAcc)
                            : finalAmount;
                    db.transactionDao().insert(tx);
                    if (txType == 2) {
                        if (primaryAcc != null) {
                            double feeDelta = transferFeeFinal > 0.0
                                    ? com.example.budgetapp.util.CurrencyConversionHelper.round2(
                                            transferFeeFinal * (tx.exchangeRate > 0.000001 ? tx.exchangeRate : 1.0))
                                    : 0.0;
                            double outDelta = primaryDelta + feeDelta;
                            if (primaryAcc.type == 0) primaryAcc.amount -= outDelta;
                            else if (primaryAcc.type == 1 || primaryAcc.type == 2) primaryAcc.amount += outDelta;
                            primaryAcc.updateTime = System.currentTimeMillis();
                            db.assetAccountDao().update(primaryAcc);
                        }
                        if (transferTargetIdFinal > 0 && transferTargetIdFinal != assetId) {
                            AssetAccount toAcc = db.assetAccountDao().getAssetByIdSync(transferTargetIdFinal);
                            if (toAcc != null) {
                                double inDelta = com.example.budgetapp.util.CurrencyConversionHelper.convertAmountSync(
                                        appCtx, finalAmount, tx.currencySymbol, toAcc.currencySymbol);
                                if (toAcc.type == 0) toAcc.amount += inDelta;
                                else if (toAcc.type == 1 || toAcc.type == 2) toAcc.amount = Math.max(0.0, toAcc.amount - inDelta);
                                toAcc.updateTime = System.currentTimeMillis();
                                db.assetAccountDao().update(toAcc);
                            }
                        }
                    } else if (primaryAcc != null) {
                        if (txType == 1) primaryAcc.amount += primaryDelta;
                        else if (txType == 0) primaryAcc.amount -= primaryDelta;
                        primaryAcc.updateTime = System.currentTimeMillis();
                        db.assetAccountDao().update(primaryAcc);
                    }
                    BackupManager.triggerAutoUploadIfEnabled(appCtx);
                });

                HapticUtils.confirm(v);
                if (!isAaTargetFinal) {
                    com.example.budgetapp.util.BookkeepingToastHelper.show(
                            appCtx, "AI记账", txType, finalAmount, txCat, finalSub, finalRemarkCopy);
                }
                dismissAndNext.run();
            });

            try {
                com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(themeCtx, floatView);
                com.example.budgetapp.miuix.MiuixQuickOverlayController.attach(
                        themeCtx,
                        floatView,
                        true,
                        selectedTime[0],
                        ts -> selectedTime[0] = ts,
                        selectedSubCategory[0],
                        sub -> {
                            selectedSubCategory[0] = sub;
                            updateCategoryHint.run();
                        }
                );
            } catch (Throwable styleErr) {
                Log.w(TAG, "applyToViewTree in overlay failed, continuing with base layout", styleErr);
            }
            wm.addView(floatView, params);
        } catch (Throwable t) {
            Log.e(TAG, "showSingleDraft failed", t);
            com.example.budgetapp.util.AutoTrackLogManager.addLog(
                    XiaoAiHookConfig.TARGET_VOICEASSIST_PKG,
                    "[悬浮确认窗异常] " + t.getClass().getSimpleName() + ": " + t.getMessage()
            );
            com.example.budgetapp.util.AutoTrackLogManager.saveLogsToDisk(appCtx);
            isShowing = false;
            showNext(appCtx);
        }
    }

    private static void showSubCategoryDialog(
            Context themeCtx,
            Context appCtx,
            String parentCategory,
            String[] selectedSubRef,
            CategoryAdapter adapter,
            Runnable onUpdated
    ) {
        AlertDialog.Builder builder = new AlertDialog.Builder(themeCtx);
        View dialogView = LayoutInflater.from(themeCtx).inflate(R.layout.dialog_select_sub_category, null);
        builder.setView(dialogView);
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setType(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE);
            com.example.budgetapp.miuix.MiuixViewStyler.applyHyperOsGlassWindow(themeCtx, dialog.getWindow());
        }
        com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(themeCtx, dialogView);

        TextView tvTitle = dialogView.findViewById(R.id.tv_title);
        ChipGroup cg = dialogView.findViewById(R.id.cg_sub_categories);
        TextView tvEmpty = dialogView.findViewById(R.id.tv_empty);
        NestedScrollView nsv = dialogView.findViewById(R.id.nsv_container);
        Button btnCancel = dialogView.findViewById(R.id.btn_cancel);

        tvTitle.setText(parentCategory + " - 选择细分");
        List<String> subs = CategoryManager.getSubCategories(appCtx, parentCategory);
        if (subs == null || subs.isEmpty()) {
            cg.setVisibility(View.GONE);
            tvEmpty.setVisibility(View.VISIBLE);
            nsv.setMinimumHeight(150);
        } else {
            cg.setVisibility(View.VISIBLE);
            tvEmpty.setVisibility(View.GONE);
            int bgDefault = ContextCompat.getColor(themeCtx, R.color.cat_unselected_bg);
            int bgChecked = ContextCompat.getColor(themeCtx, R.color.app_blue);
            int textDefault = ContextCompat.getColor(themeCtx, R.color.text_primary);
            int textChecked = ContextCompat.getColor(themeCtx, R.color.cat_selected_text);
            int[][] states = new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}};
            ColorStateList bgList = new ColorStateList(states, new int[]{bgChecked, bgDefault});
            ColorStateList textList = new ColorStateList(states, new int[]{textChecked, textDefault});

            for (String sub : subs) {
                Chip chip = new Chip(themeCtx);
                chip.setText(sub);
                chip.setCheckable(true);
                chip.setClickable(true);
                chip.setChipBackgroundColor(bgList);
                chip.setTextColor(textList);
                chip.setChipStrokeWidth(0);
                chip.setCheckedIconVisible(false);
                if (sub.equals(selectedSubRef[0])) {
                    chip.setChecked(true);
                }
                chip.setOnClickListener(v -> {
                    selectedSubRef[0] = sub.equals(selectedSubRef[0]) ? null : sub;
                    if (adapter != null) adapter.setSelectedCategory(parentCategory);
                    if (onUpdated != null) onUpdated.run();
                    dialog.dismiss();
                });
                cg.addView(chip);
            }
            com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(themeCtx, cg);
        }
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }
}
