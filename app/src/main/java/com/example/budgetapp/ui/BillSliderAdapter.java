package com.example.budgetapp.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.example.budgetapp.R;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.AssetIconHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class BillSliderAdapter extends RecyclerView.Adapter<BillSliderAdapter.BillViewHolder> {

    private List<Transaction> transactions = new ArrayList<>();
    private List<AssetAccount> assets = new ArrayList<>();
    private OnBillClickListener listener;
    private Context context;

    public interface OnBillClickListener {
        void onBillClick(Transaction transaction);
    }

    public BillSliderAdapter(OnBillClickListener listener) {
        this.listener = listener;
    }

    public void setTransactions(List<Transaction> transactions) {
        this.transactions = transactions != null ? transactions : new ArrayList<>();
        notifyDataSetChanged();
    }

    public void setAssets(List<AssetAccount> assets) {
        this.assets = assets != null ? assets : new ArrayList<>();
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public BillViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        this.context = parent.getContext();
        View view = LayoutInflater.from(context).inflate(R.layout.item_bill_card, parent, false);
        return new BillViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull BillViewHolder holder, int position) {
        Transaction transaction = transactions.get(position);

        // 【周期记账】判断是否为未生效账单
        boolean isUnsettled = !transaction.isSettled;

        // 分类名称
        holder.tvCategory.setText(transaction.category);

        // 二级分类
        String subCategory = transaction.subCategory;
        if (subCategory != null && !subCategory.isEmpty()) {
            holder.tvSubCategory.setVisibility(View.VISIBLE);
            holder.tvSubCategory.setText(subCategory);
        } else {
            holder.tvSubCategory.setVisibility(View.GONE);
        }

        // 金额处理
        double amount = transaction.amount;
        String amountText;
        int amountColor;
        if (transaction.type == 1) {
            // 收入
            amountText = String.format(Locale.getDefault(), "+%.2f", amount);
            amountColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.income_red);
        } else if (transaction.type == 0) {
            // 支出
            amountText = String.format(Locale.getDefault(), "-%.2f", amount);
            amountColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.expense_green);
        } else {
            // 其他类型
            amountText = String.format(Locale.getDefault(), "%.2f", amount);
            amountColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.text_primary);
        }
        holder.tvAmount.setText(amountText);
        
        // 【周期记账】未生效账单设置灰色
        if (isUnsettled) {
            int grayColor = context.getColor(android.R.color.darker_gray);
            holder.tvAmount.setTextColor(grayColor);
            holder.tvCategory.setTextColor(grayColor);
            holder.tvSubCategory.setTextColor(grayColor);
            holder.tvNote.setTextColor(grayColor);
            holder.tvRemark.setTextColor(grayColor);
            holder.tvAssetName.setTextColor(grayColor);
            holder.itemView.setAlpha(0.6f);
        } else {
            holder.tvAmount.setTextColor(amountColor);
            int textPrimary = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.text_primary);
            int textSecondary = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.text_secondary);
            holder.tvCategory.setTextColor(textPrimary);
            holder.tvSubCategory.setTextColor(textSecondary);
            holder.tvNote.setTextColor(textSecondary);
            holder.tvRemark.setTextColor(textSecondary);
            holder.itemView.setAlpha(1.0f);
        }

        // 备注
        String note = transaction.note;
        if (note != null && !note.isEmpty()) {
            holder.tvNote.setVisibility(View.VISIBLE);
            holder.tvNote.setText(note);
        } else {
            holder.tvNote.setVisibility(View.GONE);
        }

        // 记账卡片不显示「备注（可选）」(remark)
        String remark = transaction.remark;
        holder.tvRemark.setVisibility(View.GONE);
        holder.viewRemarkIndicator.setVisibility(View.GONE);

        // 资产信息
        if (transaction.assetId > 0) {
            AssetAccount asset = findAssetById(transaction.assetId);
            if (asset != null) {
                holder.llAssetInfo.setVisibility(View.VISIBLE);
                holder.tvAssetName.setText(asset.name);
                
                // 【周期记账】未生效账单的资产名称也是灰色
                if (!isUnsettled) {
                    // 已生效账单根据 remark 设置颜色(使用前面已定义的remark变量)
                    boolean hasRemarkOrPhoto = (remark != null && !remark.isEmpty()) || 
                                              (transaction.photoPath != null && !transaction.photoPath.isEmpty());
                    int statusColor = hasRemarkOrPhoto ? 
                        context.getColor(R.color.expense_green) : 
                        context.getColor(R.color.income_red);
                    holder.tvAssetName.setTextColor(statusColor);
                }
                // 未生效的颜色已在前面设置为灰色
                
                // 使用 AssetIconHelper 加载 SVG 图标
                AssetIconHelper.bindSvgIcon(holder.ivAssetIcon, asset.svgIcon);
            } else {
                holder.llAssetInfo.setVisibility(View.GONE);
            }
        } else {
            holder.llAssetInfo.setVisibility(View.GONE);
        }

        // 点击事件
        if (isUnsettled) {
            // 【周期记账】未生效账单禁用点击
            holder.itemView.setOnClickListener(null);
            holder.itemView.setClickable(false);
            holder.itemView.setEnabled(false);
            holder.itemView.setOnTouchListener((v, event) -> true);
        } else {
            // 正常账单可以点击
            holder.itemView.setClickable(true);
            holder.itemView.setEnabled(true);
            holder.itemView.setOnTouchListener(null);
            holder.itemView.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onBillClick(transaction);
                }
            });
        }

        // 自定义主题背景设置
        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(context)) {
            // Miuix 模式保持透明，透出外层卡片的实时毛玻璃（自定义壁纸）或 Miuix 卡片底色
            holder.itemView.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        } else {
            SharedPreferences prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
            boolean isCustomBg = prefs.getInt("theme_mode", -1) == 3;

            if (isCustomBg) {
                // 创建圆角矩形 Shape，使用 white 颜色（自动适配日间/夜间模式，与日历卡片一致）
                GradientDrawable shape = new GradientDrawable();
                shape.setShape(GradientDrawable.RECTANGLE);
                shape.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(
                        ContextCompat.getColor(context, R.color.white), 230));
                float radius = TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_DIP, 16, context.getResources().getDisplayMetrics());
                shape.setCornerRadius(radius);
                holder.itemView.setBackground(shape);
            } else {
                // 普通模式：白色背景
                holder.itemView.setBackgroundColor(ContextCompat.getColor(context, R.color.white));
            }
        }
    }

    private AssetAccount findAssetById(int assetId) {
        for (AssetAccount asset : assets) {
            if (asset.id == assetId) {
                return asset;
            }
        }
        return null;
    }

    @Override
    public int getItemCount() {
        return transactions.size();
    }

    static class BillViewHolder extends RecyclerView.ViewHolder {
        TextView tvCategory, tvSubCategory, tvAmount, tvNote, tvRemark;
        TextView tvAssetName;
        ImageView ivAssetIcon;
        LinearLayout llAssetInfo;
        View viewRemarkIndicator;

        BillViewHolder(View itemView) {
            super(itemView);
            tvCategory = itemView.findViewById(R.id.tv_bill_category);
            tvSubCategory = itemView.findViewById(R.id.tv_bill_sub_category);
            tvAmount = itemView.findViewById(R.id.tv_bill_amount);
            tvNote = itemView.findViewById(R.id.tv_bill_note);
            tvRemark = itemView.findViewById(R.id.tv_bill_remark);
            tvAssetName = itemView.findViewById(R.id.tv_asset_name);
            ivAssetIcon = itemView.findViewById(R.id.iv_asset_icon);
            llAssetInfo = itemView.findViewById(R.id.ll_asset_info);
            viewRemarkIndicator = itemView.findViewById(R.id.view_remark_indicator);
        }
    }

    /**
     * 卡片切换动画效果
     */
    public static class BillCardTransformer implements ViewPager2.PageTransformer {
        private static final float MIN_SCALE = 0.85f;
        private static final float MIN_ALPHA = 0.6f;

        @Override
        public void transformPage(@NonNull View page, float position) {
            if (position < -1 || position > 1) {
                // 页面完全不可见
                page.setAlpha(0f);
            } else if (position <= 0) {
                // 当前页面
                page.setAlpha(1f);
                page.setScaleX(1f);
                page.setScaleY(1f);
            } else {
                // 相邻页面（左侧滑入或右侧滑出）
                float scaleFactor = MIN_SCALE + (1 - MIN_SCALE) * (1 - position);
                float alphaFactor = MIN_ALPHA + (1 - MIN_ALPHA) * (1 - position);

                page.setAlpha(alphaFactor);
                page.setScaleX(scaleFactor);
                page.setScaleY(scaleFactor);
            }
        }
    }
}