package com.example.budgetapp.vector;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 账单文本清洗（需求文档 FR-2）。
 *
 * 目标：把
 *   "11-28 14:32 星巴克咖啡 付款成功 35.00元"
 * 变成
 *   "星巴克咖啡"
 *
 * 顺序很重要：先剥时间/来源标记，再做模板词过滤，否则 manual 之类会被当普通词残留。
 */
public final class TextNormalizer {

    /** 时间前缀：11-28 14:32 / 2026年11月28日 */
    private static final Pattern TIME_PREFIX = Pattern.compile(
            "^\\s*(?:\\d{1,2}-\\d{1,2}\\s+\\d{1,2}:\\d{1,2}|\\d{4}年\\d{1,2}月\\d{1,2}日)\\s*");

    /** 来源标记：auto / shortcut / manual */
    private static final Pattern SOURCE_MARK = Pattern.compile(
            "^(auto|shortcut|manual)\\b\\s*", Pattern.CASE_INSENSITIVE);

    /** 金额：35.00元 / ¥35 / ￥35.5 */
    private static final Pattern AMOUNT = Pattern.compile(
            "[-+]?\\d+(?:\\.\\d+)?\\s*元|[¥￥]\\s*\\d+(?:\\.\\d+)?");

    /** 单号/尾号/长数字串 */
    private static final Pattern ORDER_NO = Pattern.compile(
            "(?:订单号|交易单号|商家订单号|商户订单号)\\s*[:：]?\\s*[A-Za-z0-9]{6,}");
    private static final Pattern TAIL_NO = Pattern.compile("尾号\\s*\\d{4}");
    private static final Pattern LONG_DIGITS = Pattern.compile("\\d{15,}");

    /** 手机号脱敏（FR-2.0.5） */
    private static final Pattern PHONE = Pattern.compile("1[3-9]\\d{9}");

    /**
     * 支付流程模板词。只放"纯流程噪声"，不放业务词。
     *
     * 注意（D8）：签约开通 / 处理中 / 现金抵价券 / 抖省省消费 **不在此列**，
     * 它们隐含渠道信息，按需求文档要求保留。
     */
    private static final String[] TEMPLATE_WORDS = {
            "支付成功", "付款成功", "交易成功", "支付完成", "付款完成",
            "付款方式", "支付方式", "账单详情", "交易详情", "交易记录",
            "商家订单号", "商户订单号", "交易订单号", "订单号",
            "商品说明", "收款方", "付款方", "当前状态",
            "已存入零钱", "对方已收钱", "对方已收款",
            "支付时间", "创建时间", "交易时间", "到账时间",
            "支付金额", "实付金额", "合计", "小计",
            "银行卡", "储蓄卡", "信用卡", "余额", "零钱"
    };

    private TextNormalizer() {
    }

    /** 只剥时间前缀与来源标记，供 SampleFilter 判定用 */
    public static String stripPrefix(String raw, String[] outMarker) {
        if (raw == null) return "";
        String s = TIME_PREFIX.matcher(raw).replaceFirst("");
        java.util.regex.Matcher m = SOURCE_MARK.matcher(s);
        String marker = null;
        if (m.find()) {
            marker = m.group(1).toLowerCase();
            s = s.substring(m.end());
        }
        if (outMarker != null && outMarker.length > 0) {
            outMarker[0] = marker;
        }
        return s.trim();
    }

    /**
     * 完整清洗，返回送进 BGE 的核心文本。
     * 输入应已剥离时间与来源标记（可重复调用，幂等）。
     */
    public static String clean(String raw) {
        if (raw == null) return "";
        String s = raw;

        s = TIME_PREFIX.matcher(s).replaceFirst("");
        s = SOURCE_MARK.matcher(s).replaceFirst("");

        // 手机号脱敏
        s = PHONE.matcher(s).replaceAll("***");

        // 金额、单号
        s = ORDER_NO.matcher(s).replaceAll(" ");
        s = AMOUNT.matcher(s).replaceAll(" ");
        s = TAIL_NO.matcher(s).replaceAll(" ");
        s = LONG_DIGITS.matcher(s).replaceAll(" ");

        // 全角转半角
        s = toHalfWidth(s);

        // 模板词
        for (String w : TEMPLATE_WORDS) {
            if (s.contains(w)) {
                s = s.replace(w, " ");
            }
        }

        // 只保留中文、字母、数字与少量连接符
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (isKeep(c)) {
                sb.append(c);
            } else {
                sb.append(' ');
            }
        }

        // 合并空白
        String out = sb.toString().replaceAll("\\s+", " ").trim();
        if (out.length() > VectorConfig.MAX_TEXT_LEN) {
            out = out.substring(0, VectorConfig.MAX_TEXT_LEN).trim();
        }
        return out;
    }

    /** 核心文本 + 备注 合并清洗（CSV 导入用） */
    public static String clean(String note, String remark) {
        String a = note == null ? "" : note;
        String b = remark == null ? "" : remark;
        if (b.isEmpty()) return clean(a);
        if (a.isEmpty()) return clean(b);
        return clean(a + " " + b);
    }

    /** 有效样本判定：长度 >= MIN_TEXT_LEN */
    public static boolean isUsable(String core) {
        return core != null && core.trim().length() >= VectorConfig.MIN_TEXT_LEN;
    }

    /** 粗略分词：仅用于调试与日志，不参与推理 */
    public static List<String> roughTokens(String core) {
        List<String> out = new ArrayList<>();
        if (core == null) return out;
        for (String part : core.split("\\s+")) {
            if (!part.isEmpty()) out.add(part);
        }
        return out;
    }

    private static boolean isKeep(char c) {
        if (c >= 0x4E00 && c <= 0x9FFF) return true;   // CJK
        if (c >= 'a' && c <= 'z') return true;
        if (c >= 'A' && c <= 'Z') return true;
        if (c >= '0' && c <= '9') return true;
        return c == '-' || c == '_' || c == '*';
    }

    private static String toHalfWidth(String s) {
        char[] chars = s.toCharArray();
        for (int i = 0; i < chars.length; i++) {
            if (chars[i] == 0x3000) {
                chars[i] = ' ';
            } else if (chars[i] > 0xFF00 && chars[i] < 0xFF5F) {
                chars[i] = (char) (chars[i] - 0xFEE0);
            }
        }
        return new String(chars);
    }
}
