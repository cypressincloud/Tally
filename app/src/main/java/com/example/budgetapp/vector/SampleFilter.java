package com.example.budgetapp.vector;

import android.content.Context;

import com.example.budgetapp.util.CategoryManager;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 无效数据门禁（需求文档 FR-2.0）。
 *
 * 真实账单里有近三成记录的「记录标识」是
 *   04-11 00:31 manual / 03-21 12:35 auto / 03-23 11:44 shortcut
 * 这类"时间 + 来源标记、无任何语义内容"的脏数据，必须在向量化之前剔除。
 *
 * 判定关键：**不是"含 auto 就丢"，而是"剥掉标记后还剩不剩内容"**。
 *   03-17 11:20 auto 肯德基  → 保留，核心文本「肯德基」
 *   03-21 12:35 auto        → 剔除
 */
public final class SampleFilter {

    public enum Reason {
        OK,
        TYPE_UNSUPPORTED,
        FIXED_SCENE,
        CATEGORY_MISSING,
        MARKER_ONLY,
        TIME_ONLY,
        TOO_SHORT,
        PARSE_ERROR
    }

    /** 固定业务场景，不参与分类学习 */
    private static final Set<String> FIXED_SCENES = new HashSet<>(Arrays.asList(
            "转账", "借入", "借出", "资产互转", "自动续费"
    ));

    private SampleFilter() {
    }

    public static boolean isFixedScene(String category) {
        return category != null && FIXED_SCENES.contains(category.trim());
    }

    /**
     * @param note     原始「记录标识」
     * @param category 一级分类
     * @param type     0 支出 / 1 收入
     * @param outCore  出参：Reason.OK 时写入清洗后的核心文本
     */
    public static Reason check(Context ctx, String note, String category, int type, StringBuilder outCore) {
        if (outCore != null) outCore.setLength(0);

        if (type != 0 && type != 1) {
            return Reason.TYPE_UNSUPPORTED;
        }
        String cat = category == null ? "" : category.trim();
        if (isFixedScene(cat)) {
            return Reason.FIXED_SCENE;
        }
        if (!isCategoryValid(ctx, cat, type)) {
            return Reason.CATEGORY_MISSING;
        }

        String[] marker = new String[1];
        String stripped = TextNormalizer.stripPrefix(note, marker);
        boolean hasMarker = marker[0] != null;

        if (stripped.isEmpty()) {
            return hasMarker ? Reason.MARKER_ONLY : Reason.TIME_ONLY;
        }

        String core = TextNormalizer.clean(stripped);
        if (!TextNormalizer.isUsable(core)) {
            return Reason.TOO_SHORT;
        }
        if (outCore != null) {
            outCore.append(core);
        }
        return Reason.OK;
    }

    public static boolean isCategoryValid(Context ctx, String category, int type) {
        if (category == null || category.isEmpty()) return false;
        List<String> list = (type == 1)
                ? CategoryManager.getIncomeCategories(ctx)
                : CategoryManager.getExpenseCategories(ctx);
        return list != null && list.contains(category);
    }

    /**
     * 二级分类校验（FR-9.7b）：不合法时返回空串，**不剔除整条样本**。
     */
    public static String normalizeSub(Context ctx, String category, String sub) {
        if (sub == null) return "";
        String s = sub.trim();
        if (s.isEmpty()) return "";
        List<String> subs = CategoryManager.getSubCategories(ctx, category);
        return (subs != null && subs.contains(s)) ? s : "";
    }

    /** 跳过原因的展示文案 */
    public static String describe(Reason r) {
        switch (r) {
            case TYPE_UNSUPPORTED:
                return "类型不支持";
            case FIXED_SCENE:
                return "固定场景分类";
            case CATEGORY_MISSING:
                return "分类不存在";
            case MARKER_ONLY:
                return "仅来源标记";
            case TIME_ONLY:
                return "仅时间无内容";
            case TOO_SHORT:
                return "文本过短";
            case PARSE_ERROR:
                return "解析失败";
            default:
                return "有效";
        }
    }
}
