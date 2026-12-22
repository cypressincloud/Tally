package com.example.budgetapp.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.example.budgetapp.R;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.AssetIconHelper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// 恢复为标准的 RecyclerView.Adapter
public class DetailsAdapter extends RecyclerView.Adapter<DetailsAdapter.ViewHolder> {

    private List<Transaction> transactions = new ArrayList<>();
    private Map<Integer, AssetAccount> assetMap = new HashMap<>();
    private OnTransactionClickListener listener;
    private OnTransactionCardClickListener cardClickListener;
    private OnTransactionClickListener longClickListener;

    private final SimpleDateFormat displayFormat = new SimpleDateFormat("MM月dd日 EEEE", Locale.CHINA);
    private final SimpleDateFormat compareFormat = new SimpleDateFormat("yyyyMMdd", Locale.CHINA);
    private final SimpleDateFormat noteTimeFormat = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);

    public interface OnTransactionClickListener {
        void onTransactionClick(Transaction transaction);
    }

    public interface OnTransactionCardClickListener {
        void onTransactionCardClick(Transaction transaction, View cardView);
    }

    public void setOnTransactionClickListener(OnTransactionClickListener listener) {
        this.listener = listener;
    }

    public void setOnTransactionCardClickListener(OnTransactionCardClickListener listener) {
        this.cardClickListener = listener;
    }

    public void setOnTransactionLongClickListener(OnTransactionClickListener listener) {
        longClickListener = listener;
    }

    // 使用 DiffUtil 增量刷新，避免大数据量下 notifyDataSetChanged 整屏重建
    public void setTransactions(List<Transaction> newList) {
        setTransactions(newList, false);
    }

    /**
     * 切换周期/模式时可传 replaceAll=true 直接替换引用并轻量重绑可见项，避免主线程 DiffUtil 卡顿。
     */
    public void setTransactions(List<Transaction> newList, boolean replaceAll) {
        final List<Transaction> oldItems = this.transactions;
        final List<Transaction> nextItems = newList == null ? Collections.emptyList() : newList;
        if (oldItems == nextItems) {
            return;
        }
        if (replaceAll || oldItems.isEmpty() || nextItems.isEmpty() || oldItems.size() > 200 || nextItems.size() > 200) {
            this.transactions = nextItems;
            notifyDataSetChanged();
            return;
        }
        final String[] oldDays = new String[oldItems.size()];
        for (int i = 0; i < oldItems.size(); i++) {
            oldDays[i] = compareFormat.format(new Date(oldItems.get(i).date));
        }
        final String[] newDays = new String[nextItems.size()];
        for (int i = 0; i < nextItems.size(); i++) {
            newDays[i] = compareFormat.format(new Date(nextItems.get(i).date));
        }
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return oldItems.size();
            }

            @Override
            public int getNewListSize() {
                return nextItems.size();
            }

            @Override
            public boolean areItemsTheSame(int oldPos, int newPos) {
                return oldItems.get(oldPos).id == nextItems.get(newPos).id;
            }

            @Override
            public boolean areContentsTheSame(int oldPos, int newPos) {
                Transaction o = oldItems.get(oldPos);
                Transaction n = nextItems.get(newPos);
                // 同组首尾位置变化也需要刷新圆角与日期头
                boolean oTop = (oldPos == 0 || !oldDays[oldPos].equals(oldDays[oldPos - 1]));
                boolean nTop = (newPos == 0 || !newDays[newPos].equals(newDays[newPos - 1]));
                boolean oBot = (oldPos == oldItems.size() - 1 || !oldDays[oldPos].equals(oldDays[oldPos + 1]));
                boolean nBot = (newPos == nextItems.size() - 1 || !newDays[newPos].equals(newDays[newPos + 1]));
                return oTop == nTop && oBot == nBot
                        && o.date == n.date
                        && o.type == n.type
                        && Double.compare(o.amount, n.amount) == 0
                        && o.reimburseStatus == n.reimburseStatus
                        && Double.compare(o.reimbursedAmount, n.reimbursedAmount) == 0
                        && TextUtils.equals(o.tags, n.tags)
                        && o.assetId == n.assetId
                        && o.isSettled == n.isSettled
                        && TextUtils.equals(o.category, n.category)
                        && TextUtils.equals(o.subCategory, n.subCategory)
                        && TextUtils.equals(o.note, n.note)
                        && TextUtils.equals(o.remark, n.remark)
                        && TextUtils.equals(o.photoPath, n.photoPath);
            }
        }, false);
        this.transactions = nextItems;
        diff.dispatchUpdatesTo(this);
    }

    private int lastAssetHash = 0;

    public void setAssets(List<AssetAccount> assets) {
        int hash = 1;
        if (assets != null) {
            for (AssetAccount a : assets) {
                hash = 31 * hash + a.id;
                hash = 31 * hash + (a.name != null ? a.name.hashCode() : 0);
            }
        }
        if (hash == lastAssetHash && (!assetMap.isEmpty() || assets == null || assets.isEmpty())) {
            return;
        }
        lastAssetHash = hash;
        assetMap.clear();
        if (assets != null) {
            for (AssetAccount asset : assets) assetMap.put(asset.id, asset);
        }
        if (!transactions.isEmpty()) {
            notifyDataSetChanged();
        }
    }

    private int dpToPx(Context context, int dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density);
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return createTransactionRow(parent.getContext(), true);
    }

    @NonNull
    public ViewHolder createTransactionRow(@NonNull Context context, boolean includeDateHeader) {
        // 动态创建一个 LinearLayout 包裹器，避免修改 XML
        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView tvHeader = null;
        if (includeDateHeader) {
            tvHeader = new TextView(context);
            tvHeader.setTextSize(13);
            tvHeader.setPadding(dpToPx(context, 20), dpToPx(context, 16),
                    dpToPx(context, 20), dpToPx(context, 8));
            tvHeader.setVisibility(View.GONE);
            wrapper.addView(tvHeader);
        }

        // 加载原本的卡片布局
        View cardView = LayoutInflater.from(context).inflate(R.layout.item_transaction_detail, wrapper, false);

        wrapper.addView(cardView);

        return new ViewHolder(wrapper, tvHeader, cardView);
    }

    private float swipeTranslationX = 0f;
    private float swipeAlpha = 1f;

    public void setSwipeTransform(float translationX, float alpha) {
        this.swipeTranslationX = translationX;
        this.swipeAlpha = alpha;
    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder holder) {
        super.onViewRecycled(holder);
        holder.itemView.setTranslationX(0f);
        holder.itemView.setAlpha(1f);
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull ViewHolder holder) {
        super.onViewDetachedFromWindow(holder);
        holder.itemView.setTranslationX(0f);
        holder.itemView.setAlpha(1f);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        if (position < 0 || position >= transactions.size()) return;
        holder.itemView.setTranslationX(swipeTranslationX);
        holder.itemView.setAlpha(swipeAlpha);

        Transaction current = transactions.get(position);

        // ================= 1. 动态头部逻辑 =================
        Transaction previous = position > 0 ? transactions.get(position - 1) : null;
        Transaction next = position < getItemCount() - 1 ? transactions.get(position + 1) : null;

        String currentDateStr = compareFormat.format(new Date(current.date));
        String previousDateStr = previous != null ? compareFormat.format(new Date(previous.date)) : "";
        String nextDateStr = next != null ? compareFormat.format(new Date(next.date)) : "";

        // 判断当前元素是否处于一天的顶部或底部
        boolean isTop = (previous == null || !currentDateStr.equals(previousDateStr));
        boolean isBottom = (next == null || !currentDateStr.equals(nextDateStr));
        AssetAccount asset = current.assetId == 0 ? null : assetMap.get(current.assetId);
        bindTransactionRow(holder, current, asset, isTop, isBottom);
    }

    public void bindTransactionRow(
            @NonNull ViewHolder holder, @NonNull Transaction current, AssetAccount assetAccount,
            boolean isTop, boolean isBottom
    ) {
        Context context = holder.itemView.getContext();
        SharedPreferences prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        boolean isCustomBg = prefs.getInt("theme_mode", -1) == 3;
        boolean showCurrency = prefs.getBoolean("enable_currency", false);

        TextView dateHeader = holder.tvHeader;
        if (dateHeader != null) {
            dateHeader.setVisibility(isTop ? View.VISIBLE : View.GONE);
            if (isTop) {
                dateHeader.setText(displayFormat.format(new Date(current.date)));
                if (com.example.budgetapp.util.ThemeConfig.isMiuixCustomBgActive(context)) {
                    boolean useLightBare = com.example.budgetapp.miuix.MiuixWallpaperGlass.shouldUseLightBareText(context);
                    com.example.budgetapp.miuix.MiuixViewStyler.applyBareWallpaperText(dateHeader, useLightBare, true);
                } else {
                    dateHeader.setShadowLayer(0f, 0f, 0f, android.graphics.Color.TRANSPARENT);
                    dateHeader.setTextColor(com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.text_secondary));
                }
            }
        }

        // ================= 2. 完美还原动态圆角与间距 =================
        android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
        shape.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        float radius = dpToPx(context, 16);

        float[] radii;
        if (isTop && isBottom) radii = new float[]{radius, radius, radius, radius, radius, radius, radius, radius};
        else if (isTop) radii = new float[]{radius, radius, radius, radius, 0, 0, 0, 0};
        else if (isBottom) radii = new float[]{0, 0, 0, 0, radius, radius, radius, radius};
        else radii = new float[]{0, 0, 0, 0, 0, 0, 0, 0};

        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(context)) {
            com.example.budgetapp.miuix.MiuixViewStyler.Palette palette =
                    com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(context);
            if (palette.isCustomBgActive()) {
                holder.cardView.setBackground(
                        com.example.budgetapp.miuix.MiuixWallpaperGlass.createGlassDrawable(
                                holder.cardView, palette, radii, isTop && isBottom, null
                        )
                );
            } else {
                shape.setCornerRadii(radii);
                shape.setColor(palette.getCardSurface());
                holder.cardView.setBackground(shape);
            }
        } else {
            shape.setCornerRadii(radii);
            int surfaceColor = ContextCompat.getColor(context, R.color.white);
            if (isCustomBg) surfaceColor = androidx.core.graphics.ColorUtils.setAlphaComponent(surfaceColor, 230);
            shape.setColor(surfaceColor);
            holder.cardView.setBackground(shape);
        }

        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) holder.cardView.getLayoutParams();
        params.setMargins(dpToPx(context, 16), isTop && dateHeader != null ? dpToPx(context, 4) : 0,
                dpToPx(context, 16), isBottom && dateHeader != null ? dpToPx(context, 12) : 0);
        holder.cardView.setLayoutParams(params);

        // ================= 3. 数据绑定 =================
        String symbol = (current.currencySymbol != null && !current.currencySymbol.isEmpty()) ? current.currencySymbol : "¥";
        double shownAmount = (current.type == 0) ? current.getEffectiveAmount() : current.amount;
        String amountStr = String.format(Locale.CHINA, "%.2f", shownAmount);
        String displayAmount = showCurrency ? (symbol + " " + amountStr) : amountStr;

        // 【周期记账】判断是否为未生效账单
        boolean isUnsettled = !current.isSettled;
        
        // 调试日志
        android.util.Log.d("DetailsAdapter", "Transaction ID=" + current.id + 
                ", category=" + current.category + 
                ", isSettled=" + current.isSettled + 
                ", isUnsettled=" + isUnsettled);
        
        if (isUnsettled) {
            // 未生效账单：全部使用浅灰色，禁用点击
            int grayColor = context.getColor(android.R.color.darker_gray);
            holder.tvAmount.setTextColor(grayColor);
            holder.tvDate.setTextColor(grayColor); // 分类
            holder.tvSubCategory.setTextColor(grayColor); // 二级分类
            holder.tvNote.setTextColor(grayColor); // 备注
            holder.tvAssetName.setTextColor(grayColor); // 资产名称
            holder.cardView.setAlpha(0.6f); // 整体半透明
            
            // 彻底禁用点击事件：在多个层级禁用
            holder.itemView.setClickable(false);
            holder.itemView.setEnabled(false);
            holder.itemView.setOnClickListener(null);
            holder.cardView.setClickable(false);
            holder.cardView.setEnabled(false);
            holder.cardView.setOnClickListener(null);
            holder.cardView.setOnLongClickListener(null);
            holder.cardView.setLongClickable(false);
            
            // 阻止触摸事件传播
            holder.itemView.setOnTouchListener((v, event) -> true);
        } else {
            // 已生效账单：正常颜色和点击
            holder.cardView.setAlpha(1.0f);
            holder.itemView.setClickable(true);
            holder.itemView.setEnabled(true);
            holder.itemView.setOnTouchListener(null);
            holder.cardView.setClickable(true);
            holder.cardView.setEnabled(true);
            
            // 设置金额颜色
            int amountColor = current.type == 2 ? R.color.app_blue
                    : current.type == 1 ? R.color.income_red
                    : (current.hasReimbursement() && current.getEffectiveAmount() <= 0.004 ? R.color.text_secondary : R.color.expense_green);
            holder.tvAmount.setTextColor(com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, amountColor));
            
            // 恢复其他文字的正常颜色
            int textColorPrimary = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.text_primary);
            int textColorSecondary = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.text_secondary);
            holder.tvDate.setTextColor(textColorPrimary); // 分类
            holder.tvSubCategory.setTextColor(textColorSecondary); // 二级分类
            holder.tvNote.setTextColor(textColorSecondary); // 备注
            
            // 设置点击事件
            holder.cardView.setOnClickListener(v -> {
                if (cardClickListener != null) {
                    cardClickListener.onTransactionCardClick(current, holder.cardView);
                } else if (listener != null) {
                    listener.onTransactionClick(current);
                }
            });
            holder.cardView.setOnLongClickListener(longClickListener == null ? null : v -> {
                longClickListener.onTransactionClick(current);
                return true;
            });
            holder.cardView.setLongClickable(longClickListener != null);
        }

        if (current.type == 2) {
            holder.tvAmount.setText("⇄ " + displayAmount);
        } else if (current.type == 1) {
            holder.tvAmount.setText("+" + displayAmount);
        } else {
            holder.tvAmount.setText((current.hasReimbursement() && shownAmount <= 0.004) ? displayAmount : ("-" + displayAmount));
        }

        holder.tvDate.setText(current.category); // 注意原XML中ID是tv_detail_date，但存的是分类名

        String reimburseBadge = null;
        int reimburseBadgeColor = 0;
        if (current.type == 0 && current.reimburseStatus == Transaction.REIMBURSE_PENDING) {
            reimburseBadge = current.hasReimbursement()
                    ? String.format(Locale.CHINA, "待报销·已抵%.2f", current.reimbursedAmount)
                    : "待报销";
            reimburseBadgeColor = android.graphics.Color.parseColor("#FF9500");
        } else if (current.hasReimbursement()) {
            reimburseBadge = current.getEffectiveAmount() <= 0.004
                    ? String.format(Locale.CHINA, "已报销·原%.2f", current.amount)
                    : String.format(Locale.CHINA, "已抵%.2f·原%.2f", current.reimbursedAmount, current.amount);
            reimburseBadgeColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.app_blue);
        }

        String transferFeeBadge = (current.type == 2 && current.transferFee > 0.004)
                ? String.format(Locale.CHINA, "手续费 %s%.2f", showCurrency ? symbol : "", current.transferFee)
                : null;
        java.util.List<String> tagList = com.example.budgetapp.util.TagManager.parseTags(current.tags);
        if (!TextUtils.isEmpty(current.subCategory) || reimburseBadge != null || transferFeeBadge != null || !tagList.isEmpty()) {
            android.text.SpannableStringBuilder ssb = new android.text.SpannableStringBuilder();
            if (!TextUtils.isEmpty(current.subCategory)) {
                ssb.append(current.subCategory);
            }
            if (transferFeeBadge != null) {
                if (ssb.length() > 0) ssb.append(" · ");
                int start = ssb.length();
                ssb.append(transferFeeBadge);
                if (!isUnsettled) {
                    int feeColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.app_blue);
                    ssb.setSpan(new android.text.style.ForegroundColorSpan(feeColor), start, ssb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            if (!tagList.isEmpty()) {
                int tagColor = com.example.budgetapp.miuix.MiuixViewStyler.resolveColor(context, R.color.app_blue);
                int showCount = Math.min(2, tagList.size());
                for (int i = 0; i < showCount; i++) {
                    if (ssb.length() > 0) ssb.append(" ");
                    int start = ssb.length();
                    ssb.append("#").append(tagList.get(i));
                    if (!isUnsettled) {
                        ssb.setSpan(new android.text.style.ForegroundColorSpan(tagColor), start, ssb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                }
                if (tagList.size() > 2) {
                    ssb.append(" +").append(String.valueOf(tagList.size() - 2));
                }
            }
            if (reimburseBadge != null) {
                if (ssb.length() > 0) ssb.append(" · ");
                int start = ssb.length();
                ssb.append(reimburseBadge);
                if (!isUnsettled) {
                    ssb.setSpan(new android.text.style.ForegroundColorSpan(reimburseBadgeColor), start, ssb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            holder.tvSubCategory.setText(ssb);
            holder.tvSubCategory.setVisibility(View.VISIBLE);
        } else {
            holder.tvSubCategory.setVisibility(View.GONE);
        }

        boolean unifiedRemarkMode = com.example.budgetapp.util.ThemeConfig.isUnifiedRemarkMode(context);
        boolean singleLineRemark = com.example.budgetapp.util.ThemeConfig.isSingleLineRemarkEnabled(context);
        if (singleLineRemark) {
            holder.tvNote.setMaxLines(1);
            holder.tvNote.setEllipsize(TextUtils.TruncateAt.END);
        } else {
            holder.tvNote.setMaxLines(Integer.MAX_VALUE);
            holder.tvNote.setEllipsize(null);
        }

        if (unifiedRemarkMode) {
            String timeStr = noteTimeFormat.format(new Date(current.date));
            String cleanRemark = com.example.budgetapp.util.ThemeConfig.extractEditableRemark(current.note, current.remark);
            String combined = cleanRemark.isEmpty() ? timeStr : (timeStr + " " + cleanRemark);
            holder.tvNote.setVisibility(View.VISIBLE);
            holder.tvNote.setText(combined);
        } else if (!TextUtils.isEmpty(current.note)) {
            holder.tvNote.setVisibility(View.VISIBLE);
            holder.tvNote.setText(current.note);
        } else {
            holder.tvNote.setVisibility(View.GONE);
        }

        String assetName = assetAccount == null ? null : assetAccount.name;
        AssetAccount targetAssetAccount = (current.type == 2 && current.targetAssetId > 0)
                ? assetMap.get(current.targetAssetId)
                : null;
        if (assetName != null && targetAssetAccount != null && targetAssetAccount.name != null) {
            assetName = assetName + " → " + targetAssetAccount.name;
        }
        boolean hasRemarkOrPhoto = !TextUtils.isEmpty(current.remark) || !TextUtils.isEmpty(current.photoPath);
        int statusColor = hasRemarkOrPhoto ? context.getColor(R.color.expense_green) : context.getColor(R.color.income_red);

        if (assetAccount != null && assetName != null) {
            holder.viewIndicator.setVisibility(View.GONE);
            holder.llAssetInfo.setVisibility(View.VISIBLE);
            holder.tvAssetName.setText(assetName);
            
            // 【周期记账】未生效账单的资产名称也要是灰色
            if (!current.isSettled) {
                holder.tvAssetName.setTextColor(context.getColor(android.R.color.darker_gray));
            } else if (unifiedRemarkMode) {
                holder.tvAssetName.setTextColor(
                        com.example.budgetapp.util.ThemeConfig.resolveAssetDisplayColor(context, assetAccount)
                );
            } else {
                holder.tvAssetName.setTextColor(statusColor);
            }
            
            // 显示资产图标
            if (AssetIconHelper.bindSvgIcon(holder.ivAssetIcon, assetAccount.svgIcon)) {
                holder.ivAssetIcon.setVisibility(View.VISIBLE);
            } else {
                holder.ivAssetIcon.setVisibility(View.GONE);
            }
        } else {
            holder.llAssetInfo.setVisibility(View.GONE);
            holder.viewIndicator.setVisibility(View.VISIBLE);
            holder.viewIndicator.setBackgroundColor(statusColor);
        }
    }

    // 🌟 新增：标准 Adapter 必须实现的方法
    @Override
    public int getItemCount() {
        return transactions.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvHeader;
        View cardView;
        TextView tvDate, tvSubCategory, tvAmount, tvNote, tvAssetName;
        View viewIndicator;
        android.widget.ImageView ivAssetIcon;
        android.widget.LinearLayout llAssetInfo;

        ViewHolder(View wrapper, TextView header, View card) {
            super(wrapper);
            tvHeader = header;
            cardView = card;
            tvDate = card.findViewById(R.id.tv_detail_date);
            tvSubCategory = card.findViewById(R.id.tv_detail_sub_category);
            tvAmount = card.findViewById(R.id.tv_detail_amount);
            tvNote = card.findViewById(R.id.tv_detail_note);
            tvAssetName = card.findViewById(R.id.tv_asset_name);
            viewIndicator = card.findViewById(R.id.view_remark_indicator);
            ivAssetIcon = card.findViewById(R.id.iv_asset_icon);
            llAssetInfo = card.findViewById(R.id.ll_asset_info);
        }
    }
}
