package com.example.budgetapp.util;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.LedgerEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * 供悬浮窗 / 传统 XML 记账弹窗动态挂载轻量「所属账本」选择器的辅助类。
 * 仅在多账本开关开启时展示，且只列出物理账本（不含虚拟「总账本」）。
 */
public final class LedgerSpinnerHelper {

    public interface OnLedgerSelectedListener {
        void onLedgerSelected(@Nullable LedgerEntity ledger);
    }

    public static final class Binding {
        private final List<LedgerEntity> ledgers = new ArrayList<>();
        @Nullable
        private final Spinner spinner;
        private volatile long fallbackLedgerId;
        @Nullable
        private OnLedgerSelectedListener listener;

        Binding(@Nullable Spinner spinner, long fallbackLedgerId) {
            this.spinner = spinner;
            this.fallbackLedgerId = fallbackLedgerId;
            if (this.spinner != null) {
                this.spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                        if (listener != null) {
                            listener.onLedgerSelected(getSelectedLedger());
                        }
                    }

                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {
                    }
                });
            }
        }

        public void setOnLedgerSelectedListener(@Nullable OnLedgerSelectedListener listener) {
            this.listener = listener;
            if (listener != null && !ledgers.isEmpty()) {
                listener.onLedgerSelected(getSelectedLedger());
            }
        }

        @Nullable
        public LedgerEntity getSelectedLedger() {
            if (spinner != null && spinner.getVisibility() == View.VISIBLE) {
                int pos = spinner.getSelectedItemPosition();
                if (pos >= 0 && pos < ledgers.size()) {
                    return ledgers.get(pos);
                }
            }
            for (LedgerEntity l : ledgers) {
                if (l.id == fallbackLedgerId) return l;
            }
            return null;
        }

        public boolean isSelectedAaLedger() {
            LedgerEntity selected = getSelectedLedger();
            return selected != null && selected.isAaMode();
        }

        public long getSelectedLedgerId() {
            if (spinner != null && spinner.getVisibility() == View.VISIBLE) {
                int pos = spinner.getSelectedItemPosition();
                if (pos >= 0 && pos < ledgers.size()) {
                    return ledgers.get(pos).id;
                }
            }
            return fallbackLedgerId;
        }

        void updateData(List<LedgerEntity> list, long targetId) {
            ledgers.clear();
            if (list != null) {
                for (LedgerEntity l : list) {
                    // 列出所有未归档的普通账本与 AA 账本（AA 账本支持默认自己买单 + 全员均摊快捷入账）
                    if (l != null && !l.isArchived) {
                        ledgers.add(l);
                    }
                }
            }
            fallbackLedgerId = targetId > 0L ? targetId : LedgerManager.DEFAULT_LEDGER_ID;
            if (spinner == null) {
                if (listener != null) listener.onLedgerSelected(getSelectedLedger());
                return;
            }
            List<String> labels = new ArrayList<>();
            int selectedIdx = 0;
            boolean compactHorizontal = spinner.getParent() instanceof LinearLayout
                    && ((LinearLayout) spinner.getParent()).getOrientation() == LinearLayout.HORIZONTAL;
            for (int i = 0; i < ledgers.size(); i++) {
                LedgerEntity l = ledgers.get(i);
                String name = (l.name == null || l.name.trim().isEmpty()) ? "日常账本" : l.name.trim();
                if (compactHorizontal) {
                    labels.add(l.isAaMode() ? (name + " (AA)") : name);
                } else {
                    labels.add(l.isAaMode() ? ("账本: " + name + " (AA)") : ("账本: " + name));
                }
                if (l.id == fallbackLedgerId) {
                    selectedIdx = i;
                }
            }
            ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                    spinner.getContext(),
                    com.example.budgetapp.R.layout.item_spinner_asset,
                    com.example.budgetapp.R.id.tv_asset_name,
                    labels
            ) {
                private View bindItemView(int position, @Nullable View convertView, @NonNull ViewGroup parent, boolean isDropdown) {
                    View v = convertView;
                    if (v == null) {
                        v = android.view.LayoutInflater.from(getContext())
                                .inflate(com.example.budgetapp.R.layout.item_spinner_asset, parent, false);
                    }
                    View ivIcon = v.findViewById(com.example.budgetapp.R.id.iv_asset_icon);
                    if (ivIcon != null) {
                        ivIcon.setVisibility(View.GONE);
                    }
                    android.widget.TextView tv = v.findViewById(com.example.budgetapp.R.id.tv_asset_name);
                    if (tv != null) {
                        tv.setText(getItem(position));
                        boolean isSelected = isDropdown && position == spinner.getSelectedItemPosition();
                        int colorRes = isSelected
                                ? com.example.budgetapp.R.color.app_blue
                                : com.example.budgetapp.R.color.text_primary;
                        tv.setTextColor(com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(getContext(), colorRes));
                        tv.setTypeface(null, isSelected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
                    }
                    return v;
                }

                @NonNull
                @Override
                public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                    // ListPopupWindow 渲染下拉项时会调用 getView(parent instanceof ListView)
                    boolean inPopupList = parent instanceof android.widget.ListView;
                    return bindItemView(position, convertView, parent, inPopupList);
                }

                @Override
                public View getDropDownView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                    return bindItemView(position, convertView, parent, true);
                }
            };
            spinner.setAdapter(adapter);
            AssetSpinnerAdapter.limitDropDownHeight(spinner);
            if (selectedIdx >= 0 && selectedIdx < labels.size()) {
                spinner.setSelection(selectedIdx);
            }
            if (listener != null) {
                listener.onLedgerSelected(getSelectedLedger());
            }
        }
    }

    private LedgerSpinnerHelper() {
    }

    /**
     * 在 anchorView（通常为 spAsset）上方动态插入轻量账本 Spinner。
     *
     * @param themeCtx               用于创建 Spinner 的主题 Context
     * @param appCtx                 Application Context
     * @param anchorView             参考定位控件（插入到其同级容器的前一个位置）
     * @param preferActiveInApp      true=应用内入口（优先当前账本，总账本回退默认）；false=快捷/磁贴/悬浮窗入口（默认账本）
     * @param explicitInitialLedgerId 若 > 0，则直接预选该账本（编辑已有账单时使用）
     */
    @NonNull
    public static Binding attachAboveAnchor(
            @NonNull Context themeCtx,
            @NonNull Context appCtx,
            @Nullable View anchorView,
            boolean preferActiveInApp,
            long explicitInitialLedgerId
    ) {
        boolean enabled = LedgerManager.isMultiLedgerEnabled(appCtx);
        if (!enabled || anchorView == null || !(anchorView.getParent() instanceof ViewGroup)) {
            Binding binding = new Binding(null, LedgerManager.DEFAULT_LEDGER_ID);
            AppDatabase.databaseWriteExecutor.execute(() -> {
                long defId = LedgerManager.getDefaultLedgerIdSync(appCtx);
                binding.fallbackLedgerId = explicitInitialLedgerId > 0L ? explicitInitialLedgerId : defId;
            });
            return binding;
        }

        ViewGroup parent = (ViewGroup) anchorView.getParent();
        Spinner spLedger = new Spinner(themeCtx, Spinner.MODE_DROPDOWN);
        spLedger.setGravity(android.view.Gravity.CENTER_VERTICAL);
        if (anchorView.getBackground() != null && anchorView.getBackground().getConstantState() != null) {
            spLedger.setBackground(anchorView.getBackground().getConstantState().newDrawable(themeCtx.getResources()).mutate());
        } else {
            spLedger.setBackgroundResource(com.example.budgetapp.R.drawable.bg_input_field);
        }
        float density = themeCtx.getResources().getDisplayMetrics().density;
        int defaultPadH = (int) (12 * density);
        int padL = anchorView.getPaddingLeft() > 0 ? anchorView.getPaddingLeft() : defaultPadH;
        int padR = anchorView.getPaddingRight() > 0 ? anchorView.getPaddingRight() : defaultPadH;
        spLedger.setPadding(padL, anchorView.getPaddingTop(), padR, anchorView.getPaddingBottom());

        ViewGroup.LayoutParams lp;
        ViewGroup.LayoutParams anchorLp = anchorView.getLayoutParams();
        int defaultBottomMargin = (int) (16 * density);
        boolean horizontalRow = parent instanceof LinearLayout
                && ((LinearLayout) parent).getOrientation() == LinearLayout.HORIZONTAL;
        if (horizontalRow) {
            int h = (anchorLp != null && anchorLp.height > 0) ? anchorLp.height : (int) (40 * density);
            LinearLayout.LayoutParams dst = new LinearLayout.LayoutParams(0, h, 0.62f);
            dst.setMargins(0, 0, (int) (6 * density), 0);
            int compactPadH = (int) (8 * density);
            spLedger.setPadding(compactPadH, anchorView.getPaddingTop(), compactPadH, anchorView.getPaddingBottom());
            lp = dst;
        } else if (anchorLp instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams src = (LinearLayout.LayoutParams) anchorLp;
            LinearLayout.LayoutParams dst = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    src.height > 0 ? src.height : (int) (56 * density)
            );
            int bottomMargin = src.bottomMargin > 0 ? src.bottomMargin : defaultBottomMargin;
            dst.setMargins(src.leftMargin, src.topMargin, src.rightMargin, bottomMargin);
            lp = dst;
        } else {
            lp = new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (56 * density));
        }
        int index = parent.indexOfChild(anchorView);
        parent.addView(spLedger, Math.max(0, index), lp);
        com.example.budgetapp.miuix.MiuixViewStyler.styleSpinner(themeCtx, spLedger);

        Binding binding = new Binding(spLedger, LedgerManager.DEFAULT_LEDGER_ID);
        Handler mainHandler = new Handler(Looper.getMainLooper());

        AppDatabase.databaseWriteExecutor.execute(() -> {
            List<LedgerEntity> ledgers = AppDatabase.getDatabase(appCtx).ledgerDao().getAllLedgersSync();
            long targetId;
            if (explicitInitialLedgerId > 0L) {
                targetId = explicitInitialLedgerId;
            } else if (preferActiveInApp) {
                targetId = LedgerManager.resolveInAppDefaultTargetLedgerIdSync(appCtx);
            } else {
                targetId = LedgerManager.getDefaultLedgerIdSync(appCtx);
            }
            mainHandler.post(() -> binding.updateData(ledgers, targetId));
        });

        return binding;
    }
}
