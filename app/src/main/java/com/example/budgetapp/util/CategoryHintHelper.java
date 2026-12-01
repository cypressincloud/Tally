package com.example.budgetapp.util;

import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

/**
 * 「记一笔」标题下的分类提示。
 *
 * 只选一级 → 「购物」
 * 一级 + 二级 → 「购物 - 日用」
 * 自定义 → 显示用户输入的名字，没输入则显示「自定义」
 */
public final class CategoryHintHelper {

    private CategoryHintHelper() {
    }

    public static void refresh(TextView tv, String category, String subCategory, EditText etCustom) {
        if (tv == null) return;
        String label;
        if ("自定义".equals(category)) {
            String custom = etCustom != null ? etCustom.getText().toString().trim() : "";
            label = custom.isEmpty() ? "自定义" : custom;
        } else {
            label = category == null ? "" : category.trim();
            if (subCategory != null && !subCategory.trim().isEmpty()) {
                label = label + " - " + subCategory.trim();
            }
        }
        if (label.isEmpty()) {
            tv.setVisibility(View.GONE);
        } else {
            tv.setText(label);
            tv.setVisibility(View.VISIBLE);
        }
    }

    /** 加一个输入监听，自定义分类输入时实时刷新 */
    public static void bindCustomWatcher(EditText etCustom, Runnable refreshAction) {
        if (etCustom == null || refreshAction == null) return;
        etCustom.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                refreshAction.run();
            }
        });
    }
}
