package com.example.budgetapp.ai;

import android.text.TextUtils;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 全局 AI 隐私脱敏与账单文本清洗工具类。
 * 所有发送到云端 AI 模型的用户文本、账单备注、查账上下文与迁移样本均须经过本类脱敏，
 * 避免手机号、身份证号、银行卡号、邮箱及敏感收款人姓名随请求外泄。
 */
public final class AiPrivacySanitizer {

    // 11 位中国大陆手机号（避免误伤长订单号或小数金额）
    private static final Pattern PHONE_PATTERN = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");

    // 18 位中国大陆身份证号
    private static final Pattern ID_CARD_PATTERN = Pattern.compile(
            "(?<!\\d)[1-9]\\d{5}(?:19|20)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])\\d{3}[\\dXx](?!\\d)"
    );

    // 16~19 位银行卡号（不误伤普通 4 位尾号）
    private static final Pattern BANK_CARD_PATTERN = Pattern.compile("(?<!\\d)\\d{16,19}(?!\\d)");

    // 常见电子邮箱
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"
    );

    // 转账抓屏模式："待邱培轩13670358139确认收款" / "待张三确认收款"
    private static final Pattern WAIT_RECEIVE_PATTERN = Pattern.compile("待[^\\s,，。；;]{1,24}?确认收款");

    // 括号内脱敏人名后缀："(**侠)"、"（**运）"
    private static final Pattern MASKED_PERSON_SUFFIX = Pattern.compile("[\\(（]\\*{1,4}[^)）]{0,8}[\\)）]");

    // 记录标识前置时间戳："12-13 14:41 塔斯汀中国汉堡"
    private static final Pattern NOTE_TIMESTAMP_PREFIX = Pattern.compile("^\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}\\s*");

    // AA 转入备注："AA·烧鹅·打车（总金额 10.7）"
    private static final Pattern AA_REMARK_PATTERN = Pattern.compile(
            "^AA·[^·]+·(.+?)(?:[（(]总金额[^)）]*[)）])?$"
    );

    private AiPrivacySanitizer() {
    }

    /**
     * 对即将发往云端 AI 的任意文本执行隐私脱敏。
     * 保留金额、日期、商户名与分类语义，仅替换敏感个人身份信息（PII）。
     */
    public static String sanitizeForCloudAi(String input) {
        if (TextUtils.isEmpty(input)) {
            return input == null ? "" : input;
        }
        String result = input;
        result = WAIT_RECEIVE_PATTERN.matcher(result).replaceAll("个人转账");
        result = ID_CARD_PATTERN.matcher(result).replaceAll("[ID]");
        result = BANK_CARD_PATTERN.matcher(result).replaceAll("[CARD]");
        result = PHONE_PATTERN.matcher(result).replaceAll("[PHONE]");
        result = EMAIL_PATTERN.matcher(result).replaceAll("[EMAIL]");
        result = MASKED_PERSON_SUFFIX.matcher(result).replaceAll("");
        return result.trim();
    }

    /**
     * 判断文本是否为无实际语义的自动/手动占位符。
     */
    public static boolean isPlaceholderText(String text) {
        if (text == null) return true;
        String t = text.trim().toLowerCase(Locale.ROOT);
        return t.isEmpty()
                || "auto".equals(t)
                || "manual".equals(t)
                || "shortcut".equals(t)
                || "自动".equals(t)
                || "手动".equals(t);
    }

    /**
     * 从账单的 remark（备注）与 note（记录标识）中提取干净、已脱敏的商户/消费核心词。
     * 若两者均为占位符或空，则返回空字符串。
     */
    public static String extractCleanMerchantText(String remark, String note) {
        String candidate = "";
        if (!isPlaceholderText(remark)) {
            candidate = remark.trim();
        } else if (!TextUtils.isEmpty(note)) {
            String stripped = NOTE_TIMESTAMP_PREFIX.matcher(note.trim()).replaceFirst("").trim();
            if (!isPlaceholderText(stripped)) {
                candidate = stripped;
            }
        }
        if (candidate.isEmpty()) {
            return "";
        }

        Matcher aaMatcher = AA_REMARK_PATTERN.matcher(candidate);
        if (aaMatcher.matches()) {
            String core = aaMatcher.group(1);
            if (!TextUtils.isEmpty(core)) {
                candidate = core.trim();
            }
        }

        String sanitized = sanitizeForCloudAi(candidate);
        return isPlaceholderText(sanitized) ? "" : sanitized;
    }
}
