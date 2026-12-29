package com.example.budgetapp.util;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import com.example.budgetapp.R;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;

import java.util.List;
import java.util.Locale;

/**
 * 传统 XML 记账弹窗（RecordFragment / DetailsFragment）的跨币种换算视图绑定器。
 * 支付币种与关联账户币种不同时自动显示，支持实时预览以及手动调整汇率或账户实际变动金额。
 */
public class CurrencyConversionBinder {

    private final Context context;
    private final View container;
    private final TextView tvTitle;
    private final TextView tvFetchRate;
    private final TextView tvRateLabel;
    private final TextView tvConvertedLabel;
    private final EditText etRate;
    private final EditText etConverted;

    private final EditText etAmount;
    private final Button btnCurrency;
    private final Spinner spAsset;
    private final List<AssetAccount> assetList;
    private final boolean isAssetEnabled;
    private final boolean isCurrencyEnabled;

    private boolean isSyncingText = false;
    private boolean userEdited = false;
    private boolean initializedExisting = false;
    private boolean forceHidden = false;
    private String lastPairKey = "";

    public void setForceHidden(boolean hidden) {
        this.forceHidden = hidden;
        refresh();
    }

    public CurrencyConversionBinder(
            Context context,
            View dialogView,
            EditText etAmount,
            Button btnCurrency,
            Spinner spAsset,
            List<AssetAccount> assetList,
            boolean isAssetEnabled,
            boolean isCurrencyEnabled,
            Transaction existingTransaction
    ) {
        this.context = context;
        this.etAmount = etAmount;
        this.btnCurrency = btnCurrency;
        this.spAsset = spAsset;
        this.assetList = assetList;
        this.isAssetEnabled = isAssetEnabled;
        this.isCurrencyEnabled = isCurrencyEnabled;

        this.container = dialogView.findViewById(R.id.ll_currency_conversion);
        this.tvTitle = dialogView.findViewById(R.id.tv_conversion_title);
        this.tvFetchRate = dialogView.findViewById(R.id.tv_fetch_rate);
        this.tvRateLabel = dialogView.findViewById(R.id.tv_rate_label);
        this.tvConvertedLabel = dialogView.findViewById(R.id.tv_converted_label);
        this.etRate = dialogView.findViewById(R.id.et_exchange_rate);
        this.etConverted = dialogView.findViewById(R.id.et_converted_amount);

        if (container == null || etRate == null || etConverted == null) {
            return;
        }

        if (existingTransaction != null && existingTransaction.assetId > 0) {
            double initRate = 0.0;
            if (existingTransaction.exchangeRate > 0.000001) {
                initRate = existingTransaction.exchangeRate;
            } else if (existingTransaction.assetAmount > 0.000001 && existingTransaction.amount > 0.000001) {
                initRate = existingTransaction.assetAmount / existingTransaction.amount;
            }
            if (initRate > 0.000001) {
                isSyncingText = true;
                etRate.setText(formatRate(initRate));
                double conv = existingTransaction.assetAmount > 0.000001
                        ? existingTransaction.assetAmount
                        : CurrencyConversionHelper.round2(existingTransaction.amount * initRate);
                etConverted.setText(String.format(Locale.US, "%.2f", conv));
                isSyncingText = false;
                initializedExisting = true;
            }
        }

        bindListeners();
    }

    private void bindListeners() {
        etAmount.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (container.getVisibility() != View.VISIBLE) return;
                recalculateConvertedFromRate();
            }
        });

        etRate.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (isSyncingText) return;
                userEdited = true;
                recalculateConvertedFromRate();
            }
        });

        etConverted.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (isSyncingText) return;
                userEdited = true;
                double amt = parseAmount(etAmount.getText().toString());
                double conv = parseDouble(s.toString());
                if (amt > 0.000001 && conv > 0.000001) {
                    isSyncingText = true;
                    etRate.setText(formatRate(conv / amt));
                    isSyncingText = false;
                }
            }
        });

        spAsset.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                refresh();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                refresh();
            }
        });

        if (tvFetchRate != null) {
            tvFetchRate.setOnClickListener(v -> {
                AssetAccount asset = getSelectedAsset();
                if (asset == null) return;
                String txSym = getTxCurrencySymbol();
                String assetSym = CurrencyConversionHelper.normalizeSymbol(asset.currencySymbol);
                userEdited = false;
                tvFetchRate.setEnabled(false);
                tvFetchRate.setText("获取中…");
                CurrencyConversionHelper.fetchRateAsync(context, txSym, assetSym, true, rate -> {
                    tvFetchRate.setEnabled(true);
                    tvFetchRate.setText("获取汇率");
                    applyRateToUi(rate);
                });
            });
        }
    }

    public void refresh() {
        if (container == null) return;
        AssetAccount asset = getSelectedAsset();
        if (forceHidden || !isAssetEnabled || (spAsset != null && spAsset.getVisibility() != View.VISIBLE)
                || asset == null || asset.id <= 0) {
            container.setVisibility(View.GONE);
            lastPairKey = "";
            return;
        }
        String txSym = getTxCurrencySymbol();
        String assetSym = CurrencyConversionHelper.normalizeSymbol(asset.currencySymbol);
        if (!CurrencyConversionHelper.isDifferentCurrency(txSym, assetSym)) {
            container.setVisibility(View.GONE);
            lastPairKey = "";
            return;
        }

        container.setVisibility(View.VISIBLE);
        if (tvFetchRate != null) {
            tvFetchRate.setVisibility(CurrencyConversionHelper.canFetchOnlineRate(context) ? View.VISIBLE : View.GONE);
        }
        if (tvTitle != null) {
            tvTitle.setText("跨币种换算 (" + txSym + " → " + assetSym + ")");
        }
        if (tvRateLabel != null) {
            tvRateLabel.setText("汇率 (1" + txSym + " = ?" + assetSym + ")");
        }
        if (tvConvertedLabel != null) {
            tvConvertedLabel.setText("账户实际金额 (" + assetSym + ")");
        }

        String pairKey = CurrencyConversionHelper.toCurrencyCode(txSym) + "->"
                + CurrencyConversionHelper.toCurrencyCode(assetSym);

        if (initializedExisting && lastPairKey.isEmpty()) {
            lastPairKey = pairKey;
            initializedExisting = false;
            return;
        }

        if (!pairKey.equals(lastPairKey)) {
            lastPairKey = pairKey;
            userEdited = false;
            CurrencyConversionHelper.fetchRateAsync(context, txSym, assetSym, false, rate -> {
                if (!userEdited) {
                    applyRateToUi(rate);
                }
            });
        }
    }

    public double resolveAssetAmount(double amount) {
        if (container == null || container.getVisibility() != View.VISIBLE) {
            return 0.0;
        }
        double rate = parseDouble(etRate.getText().toString());
        if (rate <= 0.000001) rate = 1.0;
        double conv = parseDouble(etConverted.getText().toString());
        if (conv <= 0.000001) {
            conv = CurrencyConversionHelper.round2(amount * rate);
        }
        return CurrencyConversionHelper.round2(conv);
    }

    public double resolveExchangeRate(double amount) {
        if (container == null || container.getVisibility() != View.VISIBLE) {
            return 0.0;
        }
        double rate = parseDouble(etRate.getText().toString());
        if (rate <= 0.000001) rate = 1.0;
        double conv = resolveAssetAmount(amount);
        return amount > 0.000001 && conv > 0.000001 ? (conv / amount) : rate;
    }

    public void applyToTransaction(Transaction tx) {
        if (tx == null) return;
        if (container == null || container.getVisibility() != View.VISIBLE) {
            tx.exchangeRate = 0.0;
            tx.assetAmount = 0.0;
            return;
        }
        tx.assetAmount = resolveAssetAmount(tx.amount);
        tx.exchangeRate = resolveExchangeRate(tx.amount);
    }

    private void applyRateToUi(double rate) {
        isSyncingText = true;
        etRate.setText(formatRate(rate));
        double amt = parseAmount(etAmount.getText().toString());
        if (amt > 0.000001) {
            etConverted.setText(String.format(Locale.US, "%.2f", CurrencyConversionHelper.round2(amt * rate)));
        } else {
            etConverted.setText("");
        }
        isSyncingText = false;
    }

    private void recalculateConvertedFromRate() {
        double amt = parseAmount(etAmount.getText().toString());
        double rate = parseDouble(etRate.getText().toString());
        isSyncingText = true;
        if (amt > 0.000001 && rate > 0.000001) {
            etConverted.setText(String.format(Locale.US, "%.2f", CurrencyConversionHelper.round2(amt * rate)));
        } else {
            etConverted.setText("");
        }
        isSyncingText = false;
    }

    private static double parseAmount(String s) {
        if (s == null || s.trim().isEmpty()) return 0.0;
        Double evaluated = AmountExpressionHelper.evaluateOrNull(s);
        if (evaluated != null && evaluated > 0.0) {
            return evaluated;
        }
        return parseDouble(s);
    }

    private AssetAccount getSelectedAsset() {
        if (!isAssetEnabled || spAsset == null || assetList == null) return null;
        int pos = spAsset.getSelectedItemPosition();
        if (pos >= 0 && pos < assetList.size()) {
            return assetList.get(pos);
        }
        return null;
    }

    private String getTxCurrencySymbol() {
        if (isCurrencyEnabled && btnCurrency != null) {
            return CurrencyConversionHelper.normalizeSymbol(btnCurrency.getText().toString());
        }
        return "¥";
    }

    private static double parseDouble(String s) {
        if (s == null || s.trim().isEmpty()) return 0.0;
        try {
            return Double.parseDouble(s.trim());
        } catch (Exception e) {
            return 0.0;
        }
    }

    private static String formatRate(double rate) {
        if (Math.abs(rate - Math.rint(rate)) < 0.00005) {
            return String.format(Locale.US, "%.0f", rate);
        }
        String s = String.format(Locale.US, "%.4f", rate);
        return s.replaceAll("0+$", "").replaceAll("\\.$", "");
    }
}
