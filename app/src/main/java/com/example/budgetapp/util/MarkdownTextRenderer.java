package com.example.budgetapp.util;

import android.content.Context;
import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.QuoteSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.UnderlineSpan;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.example.budgetapp.R;
import com.example.budgetapp.miuix.MiuixViewStyler;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 轻量级 Markdown -> Spannable 渲染器，用于在 AI 对话气泡中优雅展示标题、加粗、列表、引用、行内代码、表格等格式。
 */
public final class MarkdownTextRenderer {

    private static final Pattern HEADING_PATTERN = Pattern.compile("^(?:\\*{2}|__)?(#{1,6})\\s*(.+?)(?:\\*{2}|__)?$");
    private static final Pattern UNORDERED_LIST_PATTERN = Pattern.compile("^(\\s*)[-*+]\\s+(.+)$");
    private static final Pattern ORDERED_LIST_PATTERN = Pattern.compile("^(\\s*)(\\d+[.、])\\s+(.+)$");
    private static final Pattern HR_PATTERN = Pattern.compile("^\\s*([-*_]){3,}\\s*$");
    private static final Pattern TABLE_SEP_PATTERN = Pattern.compile("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)+\\|?\\s*$");

    // 行内样式按优先级匹配：行内代码、链接、粗斜体、加粗、删除线、斜体
    private static final Pattern INLINE_PATTERN = Pattern.compile(
            "`([^`]+)`" +
                    "|\\[([^\\]]+)\\]\\(([^)]+)\\)" +
                    "|\\*\\*\\*(.+?)\\*\\*\\*" +
                    "|\\*\\*(.+?)\\*\\*" +
                    "|__(.+?)__" +
                    "|~~(.+?)~~" +
                    "|(?<!\\*)\\*(?!\\s)([^*\\n]+?)(?<!\\s)\\*(?!\\*)"
    );

    private MarkdownTextRenderer() {}

    public static CharSequence render(@NonNull Context context, String markdown) {
        if (markdown == null || markdown.isEmpty()) {
            return "";
        }

        int accentColor;
        int secondaryColor;
        int codeBgColor;
        int dividerColor;

        if (ThemeConfig.isMiuixMode(context)) {
            MiuixViewStyler.Palette pal = MiuixViewStyler.resolvePalette(context);
            accentColor = pal.getPrimary();
            secondaryColor = pal.getOnSurfaceSecondary();
            codeBgColor = ColorUtils.setAlphaComponent(pal.getOnSurface(), pal.isDark() ? 32 : 18);
            dividerColor = pal.getDividerLine();
        } else {
            accentColor = ContextCompat.getColor(context, R.color.app_blue);
            secondaryColor = ContextCompat.getColor(context, R.color.text_secondary);
            codeBgColor = ColorUtils.setAlphaComponent(
                    ContextCompat.getColor(context, R.color.text_primary), 20);
            dividerColor = ContextCompat.getColor(context, R.color.divider);
        }

        float density = context.getResources().getDisplayMetrics().density;
        int indentUnit = Math.round(14f * density);

        String normalized = markdown.replace("\r\n", "\n").replace("\r", "\n");
        String[] lines = normalized.split("\n", -1);

        SpannableStringBuilder out = new SpannableStringBuilder();
        boolean inCodeBlock = false;
        List<String> tableHeaders = null;

        for (int i = 0; i < lines.length; i++) {
            String rawLine = lines[i];
            String trimmed = rawLine.trim();

            // 围栏代码块 ```
            if (trimmed.startsWith("```")) {
                inCodeBlock = !inCodeBlock;
                continue;
            }
            if (inCodeBlock) {
                if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') {
                    out.append('\n');
                }
                int start = out.length();
                out.append(rawLine);
                int end = out.length();
                if (end > start) {
                    out.setSpan(new TypefaceSpan("monospace"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new RelativeSizeSpan(0.90f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new BackgroundColorSpan(codeBgColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (i < lines.length - 1) {
                    out.append('\n');
                }
                continue;
            }

            // Markdown 表格处理
            if (isTableRow(trimmed)) {
                if (TABLE_SEP_PATTERN.matcher(trimmed).matches()) {
                    continue;
                }
                List<String> cells = splitTableCells(trimmed);
                boolean nextIsSep = (i + 1 < lines.length) && TABLE_SEP_PATTERN.matcher(lines[i + 1].trim()).matches();
                if (nextIsSep) {
                    tableHeaders = cells;
                    continue;
                }
                appendNewLineIfNeeded(out);
                int lineStart = out.length();
                out.append("• ");
                if (tableHeaders != null && tableHeaders.size() == cells.size() && cells.size() >= 2) {
                    // 首列作为项名加粗，其余列以「表头: 值」拼接
                    int headStart = out.length();
                    appendInline(out, cells.get(0), accentColor, codeBgColor);
                    out.setSpan(new StyleSpan(Typeface.BOLD), headStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    for (int c = 1; c < cells.size(); c++) {
                        String val = cells.get(c);
                        if (val.isEmpty()) continue;
                        out.append("  ");
                        String h = tableHeaders.get(c);
                        if (!h.isEmpty()) {
                            int labelStart = out.length();
                            out.append(h).append("：");
                            out.setSpan(new ForegroundColorSpan(secondaryColor), labelStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        }
                        appendInline(out, val, accentColor, codeBgColor);
                    }
                } else {
                    for (int c = 0; c < cells.size(); c++) {
                        if (c > 0) out.append("  ·  ");
                        appendInline(out, cells.get(c), accentColor, codeBgColor);
                    }
                }
                out.setSpan(new LeadingMarginSpan.Standard(0, indentUnit), lineStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            } else {
                tableHeaders = null;
            }

            // 空行：合并连续空行，用半行高留白保持清爽段落呼吸感
            if (trimmed.isEmpty()) {
                appendSectionGap(out);
                continue;
            }

            // 水平分割线
            if (HR_PATTERN.matcher(trimmed).matches()) {
                appendNewLineIfNeeded(out);
                int start = out.length();
                out.append("────────────");
                out.setSpan(new ForegroundColorSpan(dividerColor), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }

            // 标题 # ~ ######（同时兼容模型误包 **### 标题** 或省略空格的 ###标题）
            Matcher headingMatcher = HEADING_PATTERN.matcher(trimmed);
            if (headingMatcher.matches()) {
                appendSectionGap(out);
                appendNewLineIfNeeded(out);
                int level = headingMatcher.group(1).length();
                String titleText = headingMatcher.group(2).replaceFirst("^#+\\s*", "").trim();
                int start = out.length();
                appendInline(out, titleText, accentColor, codeBgColor);
                int end = out.length();
                float scale = level == 1 ? 1.18f : (level == 2 ? 1.11f : (level == 3 ? 1.05f : 1.02f));
                out.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new RelativeSizeSpan(scale), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }

            // 引用块 >
            if (trimmed.startsWith(">")) {
                appendNewLineIfNeeded(out);
                String quoteText = trimmed.replaceFirst("^>+\\s*", "");
                int start = out.length();
                appendInline(out, quoteText, accentColor, codeBgColor);
                int end = out.length();
                if (end > start) {
                    out.setSpan(new QuoteSpan(accentColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new ForegroundColorSpan(secondaryColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                continue;
            }

            // 无序列表 - / * / +
            Matcher ulMatcher = UNORDERED_LIST_PATTERN.matcher(rawLine);
            if (ulMatcher.matches()) {
                appendNewLineIfNeeded(out);
                int spaces = ulMatcher.group(1).length();
                boolean nested = spaces >= 2;
                int lineStart = out.length();
                out.append(nested ? "◦ " : "• ");
                out.setSpan(new ForegroundColorSpan(accentColor), lineStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                appendInline(out, ulMatcher.group(2), accentColor, codeBgColor);
                int firstIndent = nested ? indentUnit : 0;
                int restIndent = nested ? indentUnit * 2 : indentUnit;
                out.setSpan(new LeadingMarginSpan.Standard(firstIndent, restIndent), lineStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }

            // 有序列表 1. / 2.
            Matcher olMatcher = ORDERED_LIST_PATTERN.matcher(rawLine);
            if (olMatcher.matches()) {
                int spaces = olMatcher.group(1).length();
                boolean nested = spaces >= 2;
                if (!nested) {
                    appendSectionGap(out);
                }
                appendNewLineIfNeeded(out);
                String num = olMatcher.group(2);
                String body = olMatcher.group(3);
                int lineStart = out.length();
                out.append(num).append(" ");
                out.setSpan(new StyleSpan(Typeface.BOLD), lineStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(accentColor), lineStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                int bodyStart = out.length();
                appendInline(out, body, accentColor, codeBgColor);
                // 若顶层有序项看起来像简短小标题（不含句号且字数较短），整行加粗提升扫读层次
                if (!nested && body.length() <= 24 && !body.contains("。") && !body.contains("**")) {
                    out.setSpan(new StyleSpan(Typeface.BOLD), bodyStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                int firstIndent = nested ? indentUnit : 0;
                int restIndent = nested ? indentUnit * 2 : Math.round(18f * density);
                out.setSpan(new LeadingMarginSpan.Standard(firstIndent, restIndent), lineStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }

            // 普通段落行
            appendNewLineIfNeeded(out);
            appendInline(out, rawLine, accentColor, codeBgColor);
        }

        // 去掉末尾多余换行
        while (out.length() > 0 && out.charAt(out.length() - 1) == '\n') {
            out.delete(out.length() - 1, out.length());
        }
        return out;
    }

    private static void appendInline(SpannableStringBuilder out, String text, int accentColor, int codeBgColor) {
        Matcher m = INLINE_PATTERN.matcher(text);
        int lastEnd = 0;
        while (m.find()) {
            if (m.start() > lastEnd) {
                out.append(text, lastEnd, m.start());
            }
            int spanStart = out.length();
            if (m.group(1) != null) {
                // `code`
                out.append(" ").append(m.group(1)).append(" ");
                int spanEnd = out.length();
                out.setSpan(new TypefaceSpan("monospace"), spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new RelativeSizeSpan(0.92f), spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new BackgroundColorSpan(codeBgColor), spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(2) != null) {
                // [label](url)
                out.append(m.group(2));
                int spanEnd = out.length();
                out.setSpan(new ForegroundColorSpan(accentColor), spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new UnderlineSpan(), spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(4) != null) {
                // ***bold italic***
                out.append(m.group(4));
                out.setSpan(new StyleSpan(Typeface.BOLD_ITALIC), spanStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(5) != null || m.group(6) != null) {
                // **bold** or __bold__
                String boldText = m.group(5) != null ? m.group(5) : m.group(6);
                appendInline(out, boldText, accentColor, codeBgColor);
                out.setSpan(new StyleSpan(Typeface.BOLD), spanStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(7) != null) {
                // ~~strike~~
                out.append(m.group(7));
                out.setSpan(new StrikethroughSpan(), spanStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(8) != null) {
                // *italic*
                out.append(m.group(8));
                out.setSpan(new StyleSpan(Typeface.ITALIC), spanStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            lastEnd = m.end();
        }
        if (lastEnd < text.length()) {
            out.append(text, lastEnd, text.length());
        }
    }

    private static void appendSectionGap(SpannableStringBuilder out) {
        if (out.length() == 0 || endsWithDoubleNewLine(out)) return;
        if (out.charAt(out.length() - 1) != '\n') {
            out.append('\n');
        }
        int gapStart = out.length();
        out.append('\n');
        out.setSpan(new RelativeSizeSpan(0.45f), gapStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static void appendNewLineIfNeeded(SpannableStringBuilder out) {
        if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') {
            out.append('\n');
        }
    }

    private static boolean endsWithDoubleNewLine(SpannableStringBuilder out) {
        int len = out.length();
        return len >= 2 && out.charAt(len - 1) == '\n' && out.charAt(len - 2) == '\n';
    }

    private static boolean isTableRow(String trimmed) {
        if (!trimmed.contains("|")) return false;
        int pipes = 0;
        for (int i = 0; i < trimmed.length(); i++) {
            if (trimmed.charAt(i) == '|') pipes++;
        }
        return pipes >= 2;
    }

    private static List<String> splitTableCells(String trimmed) {
        String inner = trimmed;
        if (inner.startsWith("|")) inner = inner.substring(1);
        if (inner.endsWith("|")) inner = inner.substring(0, inner.length() - 1);
        String[] parts = inner.split("\\|", -1);
        List<String> cells = new ArrayList<>(parts.length);
        for (String p : parts) {
            cells.add(p.trim());
        }
        return cells;
    }
}
