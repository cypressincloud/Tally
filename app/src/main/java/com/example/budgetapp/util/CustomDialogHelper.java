package com.example.budgetapp.util;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.example.budgetapp.R;

/**
 * 通用自定义弹窗，替代系统默认的 AlertDialog。
 *
 * 系统 AlertDialog 的标题/正文/按钮样式和应用内的圆角卡片风格不一致，
 * 这里统一成：28dp 圆角白卡 + 居中标题 + 灰色说明 + 双按钮。
 */
public final class CustomDialogHelper {

    private CustomDialogHelper() {
    }

    public static final class Builder {
        private final Context ctx;
        private String title;
        private String message;
        private String extra;
        private String cancelText = "取消";
        private String confirmText = "确定";
        private int confirmColor = -1;
        private int iconRes = 0;
        private Runnable onConfirm;
        private Runnable onCancel;
        private boolean cancelable = true;

        public Builder(Context ctx) {
            this.ctx = ctx;
        }

        public Builder title(String t) {
            this.title = t;
            return this;
        }

        public Builder message(String m) {
            this.message = m;
            return this;
        }

        /** 补充说明块（灰底圆角），用于放步骤、注意事项 */
        public Builder extra(String e) {
            this.extra = e;
            return this;
        }

        public Builder cancelText(String t) {
            this.cancelText = t;
            return this;
        }

        public Builder confirmText(String t) {
            this.confirmText = t;
            return this;
        }

        /** 确认按钮背景色，默认主题蓝 */
        public Builder confirmColor(int colorInt) {
            this.confirmColor = colorInt;
            return this;
        }

        public Builder confirmColorRes(int colorRes) {
            this.confirmColor = ContextCompat.getColor(ctx, colorRes);
            return this;
        }

        public Builder icon(int drawableRes) {
            this.iconRes = drawableRes;
            return this;
        }

        public Builder onConfirm(Runnable r) {
            this.onConfirm = r;
            return this;
        }

        public Builder onCancel(Runnable r) {
            this.onCancel = r;
            return this;
        }

        public Builder cancelable(boolean c) {
            this.cancelable = c;
            return this;
        }

        public AlertDialog show() {
            View view = LayoutInflater.from(ctx).inflate(R.layout.dialog_custom_confirm, null);

            AlertDialog dialog = new AlertDialog.Builder(ctx).setView(view).create();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }
            dialog.setCancelable(cancelable);
            dialog.setCanceledOnTouchOutside(cancelable);

            ImageView ivIcon = view.findViewById(R.id.iv_dialog_icon);
            TextView tvTitle = view.findViewById(R.id.tv_dialog_title);
            TextView tvMessage = view.findViewById(R.id.tv_dialog_message);
            TextView tvExtra = view.findViewById(R.id.tv_dialog_extra);
            Button btnCancel = view.findViewById(R.id.btn_dialog_cancel);
            Button btnConfirm = view.findViewById(R.id.btn_dialog_confirm);

            if (iconRes != 0) {
                ivIcon.setImageResource(iconRes);
                ivIcon.setVisibility(View.VISIBLE);
            } else {
                ivIcon.setVisibility(View.GONE);
            }

            if (title == null || title.isEmpty()) {
                tvTitle.setVisibility(View.GONE);
            } else {
                tvTitle.setText(title);
                tvTitle.setVisibility(View.VISIBLE);
            }

            if (message == null || message.isEmpty()) {
                tvMessage.setVisibility(View.GONE);
            } else {
                tvMessage.setText(message);
                tvMessage.setVisibility(View.VISIBLE);
            }

            if (extra == null || extra.isEmpty()) {
                tvExtra.setVisibility(View.GONE);
            } else {
                tvExtra.setText(extra);
                tvExtra.setVisibility(View.VISIBLE);
            }

            if (cancelText == null) {
                btnCancel.setVisibility(View.GONE);
            } else {
                btnCancel.setText(cancelText);
                btnCancel.setOnClickListener(v -> {
                    dialog.dismiss();
                    if (onCancel != null) onCancel.run();
                });
            }

            if (confirmColor != -1) {
                btnConfirm.setBackgroundTintList(ColorStateList.valueOf(confirmColor));
            }
            btnConfirm.setText(confirmText);
            btnConfirm.setOnClickListener(v -> {
                dialog.dismiss();
                if (onConfirm != null) onConfirm.run();
            });

            com.example.budgetapp.miuix.MiuixViewStyler.applyToViewTree(ctx, view);
            com.example.budgetapp.miuix.MiuixViewStyler.applyHyperOsGlassWindow(ctx, dialog.getWindow());
            dialog.show();
            return dialog;
        }
    }

    public static Builder builder(Context ctx) {
        return new Builder(ctx);
    }
}
