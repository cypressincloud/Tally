package com.example.budgetapp.ai;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Goal;
import com.example.budgetapp.database.RenewalItem;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.CategoryManager;

import java.text.SimpleDateFormat;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 本地账本数据摘要与定向检索器：
 * - 区分「记账」与「查账/问答」意图；
 * - 从当前活跃数据库（支持演示模式）汇总收支、预算、资产/负债/借出、目标、续费与定向明细，
 *   为 AI 查账提供 100% 真实的本地数据上下文。
 */
public final class LocalLedgerContextBuilder {

    private static final Pattern AMOUNT_NUMBER_PATTERN = Pattern.compile("\\d+(?:\\.\\d+)?");
    private static final Pattern RECENT_DAYS_PATTERN = Pattern.compile("(?:最近|近)\\s*(\\d{1,3})\\s*天");
    private static final Pattern RECENT_MONTHS_PATTERN = Pattern.compile("(?:最近|近)\\s*(\\d{1,2})\\s*个?月");
    private static final Pattern EXPLICIT_YEAR_MONTH_PATTERN = Pattern.compile("(20\\d{2})\\s*[年\\-/\\.]\\s*(1[0-2]|0?[1-9])\\s*月份?");
    private static final Pattern RELATIVE_YEAR_MONTH_PATTERN = Pattern.compile("(今年|本年|去年|上一年|前年)\\s*(1[0-2]|0?[1-9]|十二|十一|十|九|八|七|六|五|四|三|二|一)\\s*月份?");
    private static final Pattern STANDALONE_MONTH_PATTERN = Pattern.compile("(?<!\\d)(1[0-2]|0?[1-9]|十二|十一|十|九|八|七|六|五|四|三|二|一)\\s*月份?(?!\\s*[日号])");
    private static final Pattern EXPLICIT_YEAR_PATTERN = Pattern.compile("(20\\d{2})\\s*年");

    private static final String[] STRONG_QUERY_KEYWORDS = {
            "多少", "几笔", "几次", "查一下", "查下", "查询", "看看", "统计", "汇总",
            "分析", "对比", "比较", "环比", "同比", "占比", "排行", "最多", "最贵",
            "大额", "清单", "明细", "哪些", "预算", "还剩", "剩余", "余额", "总资产",
            "净资产", "资产情况", "负债情况", "借出情况", "消费习惯", "建议", "总结",
            "目标进度", "续费", "怎么样", "如何", "为什么", "有没有", "是否",
            "月份", "全年", "上半年", "下半年", "季度", "消费情况"
    };

    private static final String[] BOOKKEEPING_ACTION_WORDS = {
            "买了", "花了", "支出", "消费了", "付了", "转给", "收到", "收入", "入账",
            "工资", "发了", "报销", "充了", "充值", "打车", "吃了", "喝了", "还款"
    };

    private LocalLedgerContextBuilder() {}

    /**
     * 判断用户输入是否为「查账 / 统计 / 问答」意图。
     */
    public static boolean isQueryIntent(String rawText) {
        if (rawText == null) return false;
        String text = rawText.trim();
        if (text.isEmpty()) return false;

        // 明确带问号，基本属于查账或咨询
        if (text.endsWith("?") || text.endsWith("？")) {
            return true;
        }

        boolean hasStrongQuery = false;
        for (String kw : STRONG_QUERY_KEYWORDS) {
            if (text.contains(kw)) {
                hasStrongQuery = true;
                break;
            }
        }
        if (hasStrongQuery) {
            return true;
        }

        // 无强查询词时：如果包含数字金额 + 记账动词，视为记账；如果完全不含数字且以疑问/查询语气开头，视为查账
        boolean hasNumber = AMOUNT_NUMBER_PATTERN.matcher(text).find();
        if (!hasNumber) {
            if (text.startsWith("查") || text.startsWith("看") || text.startsWith("问")
                    || text.contains("本月") || text.contains("上月") || text.contains("这周")
                    || text.contains("本周") || text.contains("今天") || text.contains("今年")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 在后台线程构建面向本次提问的本地账本上下文。
     */
    public static String buildContextForQuestion(Context context, String question) {
        AppDatabase db = AppDatabase.getDatabase(context);
        List<Transaction> allTxs = db.transactionDao().getAllTransactionsSync();
        List<AssetAccount> allAssets = db.assetAccountDao().getAllAssetsSync();
        List<Goal> allGoals = db.goalDao().getAllGoalsSync();
        if (allTxs == null) allTxs = Collections.emptyList();
        if (allAssets == null) allAssets = Collections.emptyList();
        if (allGoals == null) allGoals = Collections.emptyList();

        Map<Integer, String> assetNameMap = new HashMap<>();
        for (AssetAccount a : allAssets) {
            assetNameMap.put(a.id, a.name != null ? a.name : "");
        }

        LocalDate today = LocalDate.now();
        YearMonth currYm = YearMonth.from(today);
        YearMonth lastYm = currYm.minusMonths(1);
        ZoneId zone = ZoneId.systemDefault();

        long currStart = currYm.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli();
        long currEnd = currYm.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1;
        long lastStart = lastYm.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli();
        long lastEnd = currStart - 1;

        StringBuilder sb = new StringBuilder();
        int daysInMonth = currYm.lengthOfMonth();
        int elapsedDays = today.getDayOfMonth();
        int remainingDays = Math.max(0, daysInMonth - elapsedDays);
        sb.append("【当前日期】").append(today).append("（").append(dayOfWeekCn(today.getDayOfWeek()))
                .append("，本月已过 ").append(elapsedDays).append("/").append(daysInMonth)
                .append(" 天，剩余 ").append(remainingDays).append(" 天）\n\n");

        // 1. 本月与上月汇总
        appendMonthSummary(sb, "本月（" + currYm + "）", allTxs, currStart, currEnd);
        appendMonthSummary(sb, "上月（" + lastYm + "）", allTxs, lastStart, lastEnd);

        // 1.5 如果用户提问指定了其他月份或整年，补充对应区间的完整汇总
        List<YearMonth> targetMonths = extractTargetYearMonths(question, today);
        for (YearMonth ym : targetMonths) {
            if (!ym.equals(currYm) && !ym.equals(lastYm)) {
                long ymStart = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli();
                long ymEnd = ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1;
                appendMonthSummary(sb, "指定月份（" + ym + "）", allTxs, ymStart, ymEnd);
            }
        }
        Integer targetYear = targetMonths.isEmpty() ? extractTargetYear(question, today) : null;
        if (targetYear != null) {
            long yStart = LocalDate.of(targetYear, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli();
            long yEnd = LocalDate.of(targetYear + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli() - 1;
            appendMonthSummary(sb, targetYear + "年全年", allTxs, yStart, yEnd);
        }

        // 1.6 附带历史各月收支总览（最多最近 12 个有数据的月份），便于跨月对比与定位
        appendMonthlyOverview(sb, allTxs, zone);

        // 2. 预算情况
        appendBudgetSummary(sb, context, today, allTxs, currStart, currEnd);

        // 3. 资产 / 理财 / 负债 / 分期 / 借出汇总
        appendAssetsSummary(sb, allAssets);

        // 4. 储蓄目标 & 自动续费
        appendGoalsAndRenewals(sb, context, allGoals);

        // 5. 按提问时间范围与关键词定向检索明细（最多 50 条）
        appendMatchedTransactions(sb, question, today, targetMonths, targetYear, allTxs, assetNameMap);

        return sb.toString();
    }

    private static void appendMonthSummary(StringBuilder sb, String label, List<Transaction> txs, long start, long end) {
        double expense = 0;
        double income = 0;
        double overtime = 0;
        int expenseCount = 0;
        int incomeCount = 0;
        Map<String, Double> catExpense = new HashMap<>();

        for (Transaction t : txs) {
            if (!t.isSettled || t.date < start || t.date > end) continue;
            if (t.type == 2 || "资产互转".equals(t.category)) continue;
            if (t.type == 0) {
                expense += t.amount;
                expenseCount++;
                String cat = !TextUtils.isEmpty(t.category) ? t.category : "其他";
                Double prev = catExpense.get(cat);
                catExpense.put(cat, (prev != null ? prev : 0.0) + t.amount);
            } else if (t.type == 1) {
                if ("加班".equals(t.category)) {
                    overtime += t.amount;
                } else {
                    income += t.amount;
                    incomeCount++;
                }
            }
        }

        sb.append("【").append(label).append("汇总】\n");
        sb.append(String.format(Locale.US,
                "总支出: ¥%.2f (%d笔) | 总收入: ¥%.2f (%d笔) | 结余: ¥%.2f | 加班收入: ¥%.2f\n",
                expense, expenseCount, income, incomeCount, income - expense, overtime));

        if (!catExpense.isEmpty()) {
            List<Map.Entry<String, Double>> sorted = new ArrayList<>(catExpense.entrySet());
            sorted.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
            sb.append("支出分类排行: ");
            int limit = Math.min(8, sorted.size());
            for (int i = 0; i < limit; i++) {
                Map.Entry<String, Double> e = sorted.get(i);
                double pct = expense > 0 ? (e.getValue() * 100.0 / expense) : 0.0;
                if (i > 0) sb.append("、");
                sb.append(String.format(Locale.US, "%s ¥%.2f(%.1f%%)", e.getKey(), e.getValue(), pct));
            }
            sb.append("\n");
        }
        sb.append("\n");
    }

    private static void appendBudgetSummary(StringBuilder sb, Context context, LocalDate today,
                                            List<Transaction> txs, long currStart, long currEnd) {
        SharedPreferences prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        boolean enabled = prefs.getBoolean("is_budget_enabled", false);
        if (!enabled) {
            sb.append("【本月预算】未开启预算功能\n\n");
            return;
        }
        boolean detailed = prefs.getBoolean("is_detailed_budget_enabled", false);
        float monthlyBudget = 0f;
        Map<String, Float> catBudgets = new LinkedHashMap<>();

        if (detailed) {
            List<String> cats = CategoryManager.getExpenseCategories(context);
            for (String c : cats) {
                float limit = prefs.getFloat("budget_cat_" + c, 0f);
                if (limit > 0f) {
                    monthlyBudget += limit;
                    catBudgets.put(c, limit);
                }
            }
        } else {
            float def = prefs.getFloat("monthly_budget", 0f);
            String key = "budget_" + today.getYear() + "_" + today.getMonthValue();
            monthlyBudget = prefs.getFloat(key, def);
        }

        double spentForBudget = 0;
        Map<String, Double> catSpent = new HashMap<>();
        for (Transaction t : txs) {
            if (!t.isSettled || t.type != 0 || t.excludeFromBudget || "资产互转".equals(t.category)) continue;
            if (t.date >= currStart && t.date <= currEnd) {
                spentForBudget += t.amount;
                String cat = t.category != null ? t.category : "";
                Double prev = catSpent.get(cat);
                catSpent.put(cat, (prev != null ? prev : 0.0) + t.amount);
            }
        }

        double remaining = monthlyBudget - spentForBudget;
        int remainDays = Math.max(1, today.lengthOfMonth() - today.getDayOfMonth() + 1);
        double dailyAvail = remaining > 0 ? (remaining / remainDays) : 0.0;

        sb.append("【本月预算】\n");
        sb.append(String.format(Locale.US,
                "总预算: ¥%.2f | 已用: ¥%.2f | 剩余: ¥%.2f | 本月剩余%d天日均可用: ¥%.2f\n",
                monthlyBudget, spentForBudget, remaining, remainDays, dailyAvail));

        if (!catBudgets.isEmpty()) {
            sb.append("分类预算进度: ");
            int i = 0;
            for (Map.Entry<String, Float> e : catBudgets.entrySet()) {
                double used = catSpent.containsKey(e.getKey()) ? catSpent.get(e.getKey()) : 0.0;
                if (i++ > 0) sb.append("；");
                sb.append(String.format(Locale.US, "%s 已用¥%.2f/¥%.2f%s",
                        e.getKey(), used, e.getValue(), used > e.getValue() ? "(已超支)" : ""));
            }
            sb.append("\n");
        }
        sb.append("\n");
    }

    private static void appendAssetsSummary(StringBuilder sb, List<AssetAccount> assets) {
        double totalAsset = 0, totalInvest = 0, totalLiability = 0, totalLent = 0;
        StringBuilder details = new StringBuilder();
        for (AssetAccount a : assets) {
            String sym = !TextUtils.isEmpty(a.currencySymbol) ? a.currencySymbol : "¥";
            if (a.type == 0) {
                totalAsset += a.amount;
                details.append(String.format(Locale.US, "- [资产] %s: %s%.2f\n", a.name, sym, a.amount));
            } else if (a.type == 3) {
                totalInvest += a.amount;
                details.append(String.format(Locale.US, "- [理财] %s: %s%.2f (年化%.2f%%)\n", a.name, sym, a.amount, a.interestRate));
            } else if (a.type == 1) {
                totalLiability += a.amount;
                details.append(String.format(Locale.US, "- [负债] %s: 待还 %s%.2f\n", a.name, sym, a.amount));
            } else if (a.type == 4) {
                double rem = a.getRemainingAmount();
                totalLiability += rem;
                details.append(String.format(Locale.US, "- [分期] %s: 剩余待还 %s%.2f (%d/%d期, 每期%s%.2f)\n",
                        a.name, sym, rem, a.getPaidInstallmentsList().size(), a.totalInstallments, sym, a.installmentAmount));
            } else if (a.type == 2) {
                totalLent += a.amount;
                details.append(String.format(Locale.US, "- [借出] %s: 待收回 %s%.2f\n", a.name, sym, a.amount));
            }
        }
        double netWorth = totalAsset + totalInvest + totalLent - totalLiability;
        sb.append("【资产与负债总览】\n");
        sb.append(String.format(Locale.US,
                "普通资产: ¥%.2f | 理财: ¥%.2f | 借出待收: ¥%.2f | 负债含分期: ¥%.2f | 净资产: ¥%.2f\n",
                totalAsset, totalInvest, totalLent, totalLiability, netWorth));
        sb.append(details).append("\n");
    }

    private static void appendGoalsAndRenewals(StringBuilder sb, Context context, List<Goal> goals) {
        if (!goals.isEmpty()) {
            sb.append("【储蓄目标】\n");
            for (Goal g : goals) {
                double pct = g.targetAmount > 0 ? (g.savedAmount * 100.0 / g.targetAmount) : 0;
                sb.append(String.format(Locale.US, "- %s: ¥%.2f / ¥%.2f (%.1f%%)%s\n",
                        g.name, g.savedAmount, g.targetAmount, pct, g.isFinished ? " [已完成]" : (g.isPriority ? " [优先]" : "")));
            }
            sb.append("\n");
        }
        List<RenewalItem> renewals = new AssistantConfig(context).getRenewalList();
        if (renewals != null && !renewals.isEmpty()) {
            sb.append("【自动续费项目】\n");
            for (RenewalItem r : renewals) {
                sb.append(String.format(Locale.US, "- %s: ¥%.2f (%s)\n", r.object, r.amount, r.period));
            }
            sb.append("\n");
        }
    }

    private static void appendMonthlyOverview(StringBuilder sb, List<Transaction> allTxs, ZoneId zone) {
        Map<YearMonth, double[]> map = new HashMap<>(); // [expense, income, count]
        for (Transaction t : allTxs) {
            if (!t.isSettled || t.type == 2 || "资产互转".equals(t.category)) continue;
            LocalDate d = java.time.Instant.ofEpochMilli(t.date).atZone(zone).toLocalDate();
            YearMonth ym = YearMonth.from(d);
            double[] stat = map.get(ym);
            if (stat == null) {
                stat = new double[3];
                map.put(ym, stat);
            }
            if (t.type == 0) {
                stat[0] += t.amount;
                stat[2] += 1;
            } else if (t.type == 1) {
                stat[1] += t.amount;
                stat[2] += 1;
            }
        }
        if (map.isEmpty()) return;
        List<YearMonth> months = new ArrayList<>(map.keySet());
        months.sort(Comparator.reverseOrder());
        sb.append("【各月收支总览（近 ").append(Math.min(12, months.size())).append(" 个有记录月份）】\n");
        int limit = Math.min(12, months.size());
        for (int i = 0; i < limit; i++) {
            YearMonth ym = months.get(i);
            double[] stat = map.get(ym);
            sb.append(String.format(Locale.US, "- %s: 支出 ¥%.2f | 收入 ¥%.2f (%d笔)\n",
                    ym, stat[0], stat[1], (int) stat[2]));
        }
        sb.append("\n");
    }

    private static List<YearMonth> extractTargetYearMonths(String question, LocalDate today) {
        List<YearMonth> result = new ArrayList<>();
        if (question == null || question.trim().isEmpty()) return result;
        String q = question.trim();

        // 1. 显式 YYYY年M月 / YYYY-MM
        Matcher m1 = EXPLICIT_YEAR_MONTH_PATTERN.matcher(q);
        while (m1.find()) {
            try {
                int y = Integer.parseInt(m1.group(1));
                int m = Integer.parseInt(m1.group(2));
                YearMonth ym = YearMonth.of(y, m);
                if (!result.contains(ym)) result.add(ym);
            } catch (Exception ignored) {}
        }

        // 2. 相对年份 + 月份（今年4月 / 去年10月 / 前年3月）
        Matcher m2 = RELATIVE_YEAR_MONTH_PATTERN.matcher(q);
        while (m2.find()) {
            String rel = m2.group(1);
            int m = parseChineseOrArabicMonth(m2.group(2));
            if (m >= 1 && m <= 12) {
                int y = today.getYear();
                if ("去年".equals(rel) || "上一年".equals(rel)) y -= 1;
                else if ("前年".equals(rel)) y -= 2;
                YearMonth ym = YearMonth.of(y, m);
                if (!result.contains(ym)) result.add(ym);
            }
        }

        // 3. 仅提到月份（如「4月份」「四月」），若前两步尚未匹配则按就近原则推断年份
        if (result.isEmpty()) {
            Matcher m3 = STANDALONE_MONTH_PATTERN.matcher(q);
            while (m3.find()) {
                int m = parseChineseOrArabicMonth(m3.group(1));
                if (m >= 1 && m <= 12) {
                    int y = (m <= today.getMonthValue()) ? today.getYear() : (today.getYear() - 1);
                    YearMonth ym = YearMonth.of(y, m);
                    if (!result.contains(ym)) result.add(ym);
                }
            }
        }
        return result;
    }

    private static Integer extractTargetYear(String question, LocalDate today) {
        if (question == null) return null;
        Matcher ym = EXPLICIT_YEAR_PATTERN.matcher(question);
        if (ym.find()) {
            try {
                return Integer.parseInt(ym.group(1));
            } catch (Exception ignored) {}
        }
        if (question.contains("去年") || question.contains("上一年")) {
            return today.getYear() - 1;
        }
        if (question.contains("前年")) {
            return today.getYear() - 2;
        }
        if (question.contains("今年") || question.contains("本年") || question.contains("全年")) {
            return today.getYear();
        }
        return null;
    }

    private static int parseChineseOrArabicMonth(String token) {
        if (token == null) return -1;
        switch (token.trim()) {
            case "一": return 1;
            case "二": return 2;
            case "三": return 3;
            case "四": return 4;
            case "五": return 5;
            case "六": return 6;
            case "七": return 7;
            case "八": return 8;
            case "九": return 9;
            case "十": return 10;
            case "十一": return 11;
            case "十二": return 12;
            default:
                try {
                    return Integer.parseInt(token.trim());
                } catch (Exception e) {
                    return -1;
                }
        }
    }

    private static void appendMatchedTransactions(StringBuilder sb, String question, LocalDate today,
                                                  List<YearMonth> targetMonths, Integer targetYear,
                                                  List<Transaction> allTxs, Map<Integer, String> assetNameMap) {
        ZoneId zone = ZoneId.systemDefault();
        String q = question != null ? question.trim() : "";

        // 1. 解析时间窗口（优先精确月份，再看相对天数/周/月/年）
        LocalDate startDate;
        LocalDate endDate = today.plusDays(1); // exclusive
        Matcher recentMatcher = RECENT_DAYS_PATTERN.matcher(q);
        Matcher recentMonthsMatcher = RECENT_MONTHS_PATTERN.matcher(q);
        if (!targetMonths.isEmpty()) {
            YearMonth minYm = Collections.min(targetMonths);
            YearMonth maxYm = Collections.max(targetMonths);
            startDate = minYm.atDay(1);
            endDate = maxYm.plusMonths(1).atDay(1);
        } else if (recentMatcher.find()) {
            int days = Math.max(1, Math.min(365, Integer.parseInt(recentMatcher.group(1))));
            startDate = today.minusDays(days - 1L);
        } else if (recentMonthsMatcher.find()) {
            int months = Math.max(1, Math.min(24, Integer.parseInt(recentMonthsMatcher.group(1))));
            startDate = YearMonth.from(today).minusMonths(months - 1L).atDay(1);
        } else if (q.contains("近半年") || q.contains("最近半年")) {
            startDate = YearMonth.from(today).minusMonths(5).atDay(1);
        } else if (q.contains("今天") || q.contains("今日")) {
            startDate = today;
        } else if (q.contains("昨天") || q.contains("昨日")) {
            startDate = today.minusDays(1);
            endDate = today;
        } else if (q.contains("本周") || q.contains("这周")) {
            startDate = today.with(DayOfWeek.MONDAY);
        } else if (q.contains("上周")) {
            startDate = today.minusWeeks(1).with(DayOfWeek.MONDAY);
            endDate = today.with(DayOfWeek.MONDAY);
        } else if (q.contains("上月") || q.contains("上个月")) {
            YearMonth last = YearMonth.from(today).minusMonths(1);
            startDate = last.atDay(1);
            endDate = last.plusMonths(1).atDay(1);
        } else if (targetYear != null) {
            startDate = LocalDate.of(targetYear, 1, 1);
            endDate = LocalDate.of(targetYear + 1, 1, 1);
        } else if (q.contains("本月") || q.contains("这个月")) {
            startDate = YearMonth.from(today).atDay(1);
            endDate = YearMonth.from(today).plusMonths(1).atDay(1);
        } else {
            // 默认覆盖上月+本月
            startDate = YearMonth.from(today).minusMonths(1).atDay(1);
            endDate = YearMonth.from(today).plusMonths(1).atDay(1);
        }

        long startMs = startDate.atStartOfDay(zone).toInstant().toEpochMilli();
        long endMs = endDate.atStartOfDay(zone).toInstant().toEpochMilli() - 1;

        List<Transaction> inRange = new ArrayList<>();
        for (Transaction t : allTxs) {
            if (!t.isSettled) continue;
            if (t.date >= startMs && t.date <= endMs) {
                inRange.add(t);
            }
        }

        // 若用户询问大额/最贵，按金额降序；否则按时间降序
        boolean sortByAmount = q.contains("大额") || q.contains("最贵") || q.contains("最高") || q.contains("最多");
        if (sortByAmount) {
            inRange.sort((a, b) -> Double.compare(b.amount, a.amount));
        } else {
            inRange.sort(Comparator.comparingLong((Transaction t) -> t.date).reversed());
        }

        SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
        sb.append("【相关账单明细（").append(startDate).append(" 至 ").append(endDate.minusDays(1))
                .append("，共 ").append(inRange.size()).append(" 笔，展示前 ")
                .append(Math.min(50, inRange.size())).append(" 笔）】\n");

        int maxItems = Math.min(50, inRange.size());
        for (int i = 0; i < maxItems; i++) {
            Transaction t = inRange.get(i);
            String typeStr = t.type == 1 ? "收入" : (t.type == 2 ? "转账" : "支出");
            String catStr = TextUtils.isEmpty(t.subCategory) ? t.category : (t.category + "/" + t.subCategory);
            String assetStr = t.assetId > 0 ? assetNameMap.getOrDefault(t.assetId, "") : "";
            String rawNoteStr = !TextUtils.isEmpty(t.remark) ? t.remark : (t.note != null ? t.note : "");
            String noteStr = AiPrivacySanitizer.sanitizeForCloudAi(rawNoteStr);
            sb.append(String.format(Locale.US, "%s | %s | %s | ¥%.2f | %s | %s\n",
                    sdf.format(new Date(t.date)), typeStr, catStr, t.amount, assetStr, noteStr));
        }
    }

    private static String dayOfWeekCn(DayOfWeek dow) {
        switch (dow) {
            case MONDAY: return "星期一";
            case TUESDAY: return "星期二";
            case WEDNESDAY: return "星期三";
            case THURSDAY: return "星期四";
            case FRIDAY: return "星期五";
            case SATURDAY: return "星期六";
            default: return "星期日";
        }
    }
}
