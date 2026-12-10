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

    public static final class Binding {
        private final List<LedgerEntity> ledgers = new ArrayList<>();
        @Nullable
        private final Spinner spinner;
        private volatile long fallbackLedgerId;

        Binding(@Nullable Spinner spinner, long fallbackLedgerId) {
            this.spinner = spinner;
            this.fallbackLedgerId = fallbackLedgerId;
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
                    // 普通记账选择器仅列出普通物理账本，AA 账本走专属行程页
                    if (l != null && l.isNormalMode()) {
                        ledgers.add(l);
                    }
                }
            }
            fallbackLedgerId = targetId > 0L ? targetId : LedgerManager.DEFAULT_LEDGER_ID;
            if (spinner == null) return;
            List<String> labels = new ArrayList<>();
            int selectedIdx = 0;
            for (int i = 0; i < ledgers.size(); i++) {
                LedgerEntity l = ledgers.get(i);
                String name = (l.name == null || l.name.trim().isEmpty()) ? "日常账本" : l.name.trim();
                labels.add(l.isAaMode() ? ("账本: " + name + " (AA)") : ("账本: " + name));
                if (l.id == fallbackLedgerId) {
                    selectedIdx = i;
                }
            }
            ArrayAdapter<String> adapter = new ArrayAdapter<>(
                    spinner.getContext(),
                    android.R.layout.simple_spinner_item,
                    labels
            );
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spinner.setAdapter(adapter);
            if (selectedIdx >= 0 && selectedIdx < labels.size()) {
                spinner.setSelection(selectedIdx);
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
        Spinner spLedger = new Spinner(themeCtx);
        if (anchorView.getBackground() != null && anchorView.getBackground().getConstantState() != null) {
            spLedger.setBackground(anchorView.getBackground().getConstantState().newDrawable(themeCtx.getResources()).mutate());
        }
        int padH = anchorView.getPaddingLeft();
        int padV = Math.max(anchorView.getPaddingTop(), (int) (8 * themeCtx.getResources().getDisplayMetrics().density));
        spLedger.setPadding(padH, padV, anchorView.getPaddingRight(), padV);

        ViewGroup.LayoutParams lp;
        ViewGroup.LayoutParams anchorLp = anchorView.getLayoutParams();
        if (anchorLp instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams src = (LinearLayout.LayoutParams) anchorLp;
            LinearLayout.LayoutParams dst = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    src.height > 0 ? src.height : ViewGroup.LayoutParams.WRAP_CONTENT
            );
            dst.setMargins(src.leftMargin, src.topMargin, src.rightMargin, (int) (8 * themeCtx.getResources().getDisplayMetrics().density));
            lp = dst;
        } else {
            lp = new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        int index = parent.indexOfChild(anchorView);
        parent.addView(spLedger, Math.max(0, index), lp);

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
