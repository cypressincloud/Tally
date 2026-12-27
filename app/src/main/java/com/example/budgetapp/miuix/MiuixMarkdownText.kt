package com.example.budgetapp.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Immutable
sealed class MarkdownBlock {
    @Immutable
    data class Heading(val level: Int, val text: String) : MarkdownBlock()

    @Immutable
    data class Paragraph(val text: String) : MarkdownBlock()

    @Immutable
    data class BulletItem(val indentLevel: Int, val text: String) : MarkdownBlock()

    @Immutable
    data class OrderedItem(val indentLevel: Int, val number: String, val text: String) : MarkdownBlock()

    @Immutable
    data class Quote(val text: String) : MarkdownBlock()

    @Immutable
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock()

    @Immutable
    data class Table(
        val headers: List<String>,
        val alignments: List<TableAlign>,
        val rows: List<List<String>>
    ) : MarkdownBlock()

    @Immutable
    data object HorizontalRule : MarkdownBlock()
}

enum class TableAlign {
    LEFT,
    CENTER,
    RIGHT
}

@Immutable
sealed class MarkdownInlineToken {
    data class Plain(val text: String) : MarkdownInlineToken()
    data class Bold(val text: String) : MarkdownInlineToken()
    data class Italic(val text: String) : MarkdownInlineToken()
    data class BoldItalic(val text: String) : MarkdownInlineToken()
    data class Strikethrough(val text: String) : MarkdownInlineToken()
    data class InlineCode(val code: String) : MarkdownInlineToken()
    data class Link(val label: String, val url: String) : MarkdownInlineToken()
}

/**
 * 轻量级纯 Kotlin Markdown 解析器，面向 AI 记账助手流式与完整回复：
 * - 支持标题（# ~ ####）、无序/有序列表（含缩进）、引用块、围栏代码块、表格（含列对齐）、分隔线；
 * - 支持行内加粗、斜体、加粗斜体、删除线、行内代码、链接；
 * - 对流式输出中的未闭合标记（如尚未闭合的 ** 或 ```）安全降级，绝不抛异常或吞字。
 */
object MiuixMarkdownParser {
    private val HEADING_REGEX = Regex("^(#{1,6})\\s+(.+)$")
    private val HR_REGEX = Regex("^\\s*(?:([-*_])\\s*){3,}$")
    private val BULLET_REGEX = Regex("^(\\s*)[-*+•]\\s+(.+)$")
    private val ORDERED_REGEX = Regex("^(\\s*)(\\d+)\\.\\s+(.+)$")
    private val QUOTE_REGEX = Regex("^\\s*>\\s?(.*)$")
    private val FENCE_START_REGEX = Regex("^\\s*```([A-Za-z0-9_+\\-#.]*)\\s*$")
    private val FENCE_END_REGEX = Regex("^\\s*```\\s*$")
    private val TABLE_DIVIDER_CELL_REGEX = Regex("^:?-{2,}:?$")

    fun parseBlocks(markdown: String): List<MarkdownBlock> {
        if (markdown.isEmpty()) return emptyList()
        val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // 1. 围栏代码块 ```lang ... ```
            val fenceMatch = FENCE_START_REGEX.matchEntire(line)
            if (fenceMatch != null) {
                val lang = fenceMatch.groupValues[1].trim()
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !FENCE_END_REGEX.matches(lines[i])) {
                    codeLines.add(lines[i])
                    i++
                }
                if (i < lines.size && FENCE_END_REGEX.matches(lines[i])) {
                    i++
                }
                blocks.add(MarkdownBlock.CodeBlock(lang, codeLines.joinToString("\n")))
                continue
            }

            // 2. 分隔线 --- / *** / ___
            if (HR_REGEX.matches(line)) {
                blocks.add(MarkdownBlock.HorizontalRule)
                i++
                continue
            }

            // 3. 标题 # ~ ######
            val headingMatch = HEADING_REGEX.matchEntire(trimmed)
            if (headingMatch != null) {
                val level = headingMatch.groupValues[1].length.coerceIn(1, 6)
                val title = headingMatch.groupValues[2].trim().trimEnd('#').trim()
                blocks.add(MarkdownBlock.Heading(level, title))
                i++
                continue
            }

            // 4. 表格：当前行含 '|' 且下一行是合法分隔行
            if (i + 1 < lines.size && looksLikeTableRow(line)) {
                val alignments = parseTableAlignments(lines[i + 1])
                if (alignments != null) {
                    val headers = splitTableRow(line)
                    val colCount = maxOf(headers.size, alignments.size)
                    val normalizedHeaders = normalizeCells(headers, colCount)
                    val normalizedAligns = List(colCount) { idx ->
                        alignments.getOrElse(idx) { TableAlign.LEFT }
                    }
                    val rows = mutableListOf<List<String>>()
                    i += 2
                    while (i < lines.size && lines[i].isNotBlank() && looksLikeTableRow(lines[i])) {
                        rows.add(normalizeCells(splitTableRow(lines[i]), colCount))
                        i++
                    }
                    blocks.add(MarkdownBlock.Table(normalizedHeaders, normalizedAligns, rows))
                    continue
                }
            }

            // 5. 引用块 > ...（合并连续引用行）
            val quoteMatch = QUOTE_REGEX.matchEntire(line)
            if (quoteMatch != null) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size) {
                    val qm = QUOTE_REGEX.matchEntire(lines[i]) ?: break
                    quoteLines.add(qm.groupValues[1])
                    i++
                }
                blocks.add(MarkdownBlock.Quote(quoteLines.joinToString("\n").trim()))
                continue
            }

            // 6. 无序列表 - / * / + / •
            val bulletMatch = BULLET_REGEX.matchEntire(line)
            if (bulletMatch != null) {
                val indent = (bulletMatch.groupValues[1].length / 2).coerceIn(0, 2)
                blocks.add(MarkdownBlock.BulletItem(indent, bulletMatch.groupValues[2].trim()))
                i++
                continue
            }

            // 7. 有序列表 1. / 2.
            val orderedMatch = ORDERED_REGEX.matchEntire(line)
            if (orderedMatch != null) {
                val indent = (orderedMatch.groupValues[1].length / 2).coerceIn(0, 2)
                blocks.add(
                    MarkdownBlock.OrderedItem(
                        indentLevel = indent,
                        number = orderedMatch.groupValues[2],
                        text = orderedMatch.groupValues[3].trim()
                    )
                )
                i++
                continue
            }

            // 8. 普通段落（合并连续非结构行）
            val paraLines = mutableListOf<String>()
            while (i < lines.size) {
                val cur = lines[i]
                val curTrim = cur.trim()
                if (curTrim.isEmpty()) break
                if (paraLines.isNotEmpty() && isBlockStarter(lines, i)) break
                paraLines.add(curTrim)
                i++
            }
            if (paraLines.isNotEmpty()) {
                blocks.add(MarkdownBlock.Paragraph(paraLines.joinToString("\n")))
            }
        }

        return blocks
    }

    private fun isBlockStarter(lines: List<String>, index: Int): Boolean {
        val line = lines[index]
        val trimmed = line.trim()
        if (FENCE_START_REGEX.matches(line)) return true
        if (HR_REGEX.matches(line)) return true
        if (HEADING_REGEX.matches(trimmed)) return true
        if (QUOTE_REGEX.matches(line)) return true
        if (BULLET_REGEX.matches(line)) return true
        if (ORDERED_REGEX.matches(line)) return true
        if (index + 1 < lines.size && looksLikeTableRow(line) && parseTableAlignments(lines[index + 1]) != null) {
            return true
        }
        return false
    }

    private fun looksLikeTableRow(line: String): Boolean {
        val trimmed = line.trim()
        return trimmed.contains('|') && trimmed.length >= 3
    }

    private fun splitTableRow(line: String): List<String> {
        var s = line.trim()
        if (s.startsWith('|')) s = s.substring(1)
        if (s.endsWith('|')) s = s.substring(0, s.length - 1)
        return s.split('|').map { it.trim() }
    }

    private fun parseTableAlignments(line: String): List<TableAlign>? {
        if (!looksLikeTableRow(line)) return null
        val cells = splitTableRow(line)
        if (cells.isEmpty()) return null
        val aligns = mutableListOf<TableAlign>()
        for (cell in cells) {
            val c = cell.replace(" ", "")
            if (!TABLE_DIVIDER_CELL_REGEX.matches(c)) return null
            val starts = c.startsWith(':')
            val ends = c.endsWith(':')
            aligns.add(
                when {
                    starts && ends -> TableAlign.CENTER
                    ends -> TableAlign.RIGHT
                    else -> TableAlign.LEFT
                }
            )
        }
        return aligns
    }

    private fun normalizeCells(cells: List<String>, targetSize: Int): List<String> {
        return List(targetSize) { idx -> cells.getOrElse(idx) { "" } }
    }

    /**
     * 行内语法分词器：支持 `code`、[label](url)、***bi***、**bold**、__bold__、~~strike~~、*italic*。
     * 未闭合标记按纯文本回退，确保流式打字机效果不闪烁不吞字。
     */
    fun parseInline(text: String): List<MarkdownInlineToken> {
        if (text.isEmpty()) return emptyList()
        val tokens = mutableListOf<MarkdownInlineToken>()
        val plain = StringBuilder()
        var i = 0
        val n = text.length

        fun flushPlain() {
            if (plain.isNotEmpty()) {
                tokens.add(MarkdownInlineToken.Plain(plain.toString()))
                plain.clear()
            }
        }

        while (i < n) {
            val ch = text[i]

            // 反斜杠转义（如 \* \_ \`）
            if (ch == '\\' && i + 1 < n && text[i + 1] in "\\`*_{}[]()#+-.!~|") {
                plain.append(text[i + 1])
                i += 2
                continue
            }

            // 行内代码 `code`
            if (ch == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flushPlain()
                    tokens.add(MarkdownInlineToken.InlineCode(text.substring(i + 1, end)))
                    i = end + 1
                    continue
                }
            }

            // 链接 [label](url)
            if (ch == '[') {
                val closeBracket = text.indexOf(']', i + 1)
                if (closeBracket > i + 1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = text.substring(i + 1, closeBracket)
                        val url = text.substring(closeBracket + 2, closeParen).trim()
                        if (url.isNotEmpty() && !url.contains('\n')) {
                            flushPlain()
                            tokens.add(MarkdownInlineToken.Link(label, url))
                            i = closeParen + 1
                            continue
                        }
                    }
                }
            }

            // 加粗斜体 ***text***
            if (text.startsWith("***", i)) {
                val end = text.indexOf("***", i + 3)
                if (end > i + 3) {
                    val inner = text.substring(i + 3, end)
                    if (!inner.startsWith(' ') && !inner.endsWith(' ')) {
                        flushPlain()
                        tokens.add(MarkdownInlineToken.BoldItalic(inner))
                        i = end + 3
                        continue
                    }
                }
            }

            // 加粗 **text**
            if (text.startsWith("**", i)) {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    val inner = text.substring(i + 2, end)
                    if (inner.isNotBlank()) {
                        flushPlain()
                        tokens.add(MarkdownInlineToken.Bold(inner))
                        i = end + 2
                        continue
                    }
                }
            }

            // 加粗 __text__
            if (text.startsWith("__", i)) {
                val end = text.indexOf("__", i + 2)
                if (end > i + 2) {
                    val inner = text.substring(i + 2, end)
                    if (inner.isNotBlank()) {
                        flushPlain()
                        tokens.add(MarkdownInlineToken.Bold(inner))
                        i = end + 2
                        continue
                    }
                }
            }

            // 删除线 ~~text~~
            if (text.startsWith("~~", i)) {
                val end = text.indexOf("~~", i + 2)
                if (end > i + 2) {
                    val inner = text.substring(i + 2, end)
                    if (inner.isNotBlank()) {
                        flushPlain()
                        tokens.add(MarkdownInlineToken.Strikethrough(inner))
                        i = end + 2
                        continue
                    }
                }
            }

            // 斜体 *text*（避免误匹配乘号如 "2 * 3"）
            if (ch == '*' && !text.startsWith("**", i)) {
                val nextOk = i + 1 < n && !text[i + 1].isWhitespace()
                if (nextOk) {
                    val end = findSingleAsteriskEnd(text, i + 1)
                    if (end > i + 1 && !text[end - 1].isWhitespace()) {
                        flushPlain()
                        tokens.add(MarkdownInlineToken.Italic(text.substring(i + 1, end)))
                        i = end + 1
                        continue
                    }
                }
            }

            plain.append(ch)
            i++
        }

        flushPlain()
        return tokens
    }

    private fun findSingleAsteriskEnd(text: String, start: Int): Int {
        var idx = start
        while (idx < text.length) {
            if (text[idx] == '\n') return -1
            if (text[idx] == '*') {
                val prevStar = idx > 0 && text[idx - 1] == '*'
                val nextStar = idx + 1 < text.length && text[idx + 1] == '*'
                if (!prevStar && !nextStar) return idx
            }
            idx++
        }
        return -1
    }
}

@Composable
fun MiuixMarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = MiuixTheme.colorScheme.onSurface,
    fontSize: TextUnit = 14.sp,
    lineHeight: TextUnit = 21.sp,
) {
    val colors = MiuixTheme.colorScheme
    val blocks = remember(markdown) { MiuixMarkdownParser.parseBlocks(markdown) }
    val codeBgColor = colors.secondaryContainer.copy(alpha = 0.72f)
    val codeTextColor = colors.onSurface
    val linkColor = colors.primary
    val quoteBarColor = colors.primary.copy(alpha = 0.75f)
    val quoteBgColor = colors.secondaryContainer.copy(alpha = 0.42f)
    val mutedColor = colors.onSurfaceVariantSummary

    if (blocks.isEmpty()) {
        Text(
            text = markdown,
            fontSize = fontSize,
            lineHeight = lineHeight,
            color = textColor,
            modifier = modifier
        )
        return
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val headingSize = when (block.level) {
                        1 -> 17.sp
                        2 -> 16.sp
                        3 -> 15.sp
                        else -> 14.5.sp
                    }
                    val headingLineHeight = when (block.level) {
                        1 -> 24.sp
                        2 -> 23.sp
                        3 -> 22.sp
                        else -> 21.sp
                    }
                    val annotated = remember(block.text, codeBgColor, codeTextColor, linkColor) {
                        buildInlineAnnotatedString(
                            text = block.text,
                            codeBg = codeBgColor,
                            codeFg = codeTextColor,
                            linkColor = linkColor,
                            baseWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = annotated,
                        fontSize = headingSize,
                        lineHeight = headingLineHeight,
                        fontWeight = FontWeight.Bold,
                        color = textColor,
                        modifier = Modifier.padding(top = if (index == 0) 0.dp else 4.dp)
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    val annotated = remember(block.text, codeBgColor, codeTextColor, linkColor) {
                        buildInlineAnnotatedString(
                            text = block.text,
                            codeBg = codeBgColor,
                            codeFg = codeTextColor,
                            linkColor = linkColor
                        )
                    }
                    Text(
                        text = annotated,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        color = textColor
                    )
                }

                is MarkdownBlock.BulletItem -> {
                    val annotated = remember(block.text, codeBgColor, codeTextColor, linkColor) {
                        buildInlineAnnotatedString(
                            text = block.text,
                            codeBg = codeBgColor,
                            codeFg = codeTextColor,
                            linkColor = linkColor
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 14).dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = if (block.indentLevel == 0) "•" else "◦",
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary,
                            modifier = Modifier.width(14.dp)
                        )
                        Text(
                            text = annotated,
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            color = textColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.OrderedItem -> {
                    val annotated = remember(block.text, codeBgColor, codeTextColor, linkColor) {
                        buildInlineAnnotatedString(
                            text = block.text,
                            codeBg = codeBgColor,
                            codeFg = codeTextColor,
                            linkColor = linkColor
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 14).dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "${block.number}.",
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                            modifier = Modifier.widthIn(min = 20.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = annotated,
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            color = textColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.Quote -> {
                    val annotated = remember(block.text, codeBgColor, codeTextColor, linkColor) {
                        buildInlineAnnotatedString(
                            text = block.text,
                            codeBg = codeBgColor,
                            codeFg = codeTextColor,
                            linkColor = linkColor
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(10.dp))
                            .background(quoteBgColor)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(quoteBarColor)
                        )
                        Text(
                            text = annotated,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            color = mutedColor,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                is MarkdownBlock.CodeBlock -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(codeBgColor)
                            .border(
                                0.5.dp,
                                colors.outline.copy(alpha = 0.22f),
                                RoundedCornerShape(10.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (block.language.isNotEmpty()) {
                            Text(
                                text = block.language,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = mutedColor
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = block.code,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                fontFamily = FontFamily.Monospace,
                                color = codeTextColor
                            )
                        }
                    }
                }

                is MarkdownBlock.Table -> {
                    MarkdownTableView(
                        table = block,
                        textColor = textColor,
                        codeBgColor = codeBgColor,
                        codeTextColor = codeTextColor,
                        linkColor = linkColor
                    )
                }

                MarkdownBlock.HorizontalRule -> {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        thickness = 0.6.dp,
                        color = colors.outline.copy(alpha = 0.3f)
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownTableView(
    table: MarkdownBlock.Table,
    textColor: Color,
    codeBgColor: Color,
    codeTextColor: Color,
    linkColor: Color
) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    val borderColor = colors.outline.copy(alpha = 0.25f)
    val headerBg = colors.secondaryContainer.copy(alpha = 0.6f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(0.6.dp, borderColor, shape)
            .horizontalScroll(rememberScrollState())
    ) {
        Column {
            // 表头
            Row(
                modifier = Modifier
                    .background(headerBg)
                    .padding(vertical = 7.dp, horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                table.headers.forEachIndexed { colIdx, cell ->
                    val align = table.alignments.getOrElse(colIdx) { TableAlign.LEFT }
                    val annotated = remember(cell, codeBgColor, codeTextColor, linkColor) {
                        buildInlineAnnotatedString(
                            text = cell,
                            codeBg = codeBgColor,
                            codeFg = codeTextColor,
                            linkColor = linkColor,
                            baseWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = annotated,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor,
                        textAlign = align.toComposeAlign(),
                        modifier = Modifier
                            .widthIn(min = 64.dp, max = 160.dp)
                            .padding(horizontal = 6.dp)
                    )
                }
            }

            // 数据行
            table.rows.forEach { row ->
                HorizontalDivider(thickness = 0.5.dp, color = borderColor)
                Row(
                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    row.forEachIndexed { colIdx, cell ->
                        val align = table.alignments.getOrElse(colIdx) { TableAlign.LEFT }
                        val annotated = remember(cell, codeBgColor, codeTextColor, linkColor) {
                            buildInlineAnnotatedString(
                                text = cell,
                                codeBg = codeBgColor,
                                codeFg = codeTextColor,
                                linkColor = linkColor
                            )
                        }
                        Text(
                            text = annotated,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = textColor,
                            textAlign = align.toComposeAlign(),
                            modifier = Modifier
                                .widthIn(min = 64.dp, max = 160.dp)
                                .padding(horizontal = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun TableAlign.toComposeAlign(): TextAlign = when (this) {
    TableAlign.LEFT -> TextAlign.Start
    TableAlign.CENTER -> TextAlign.Center
    TableAlign.RIGHT -> TextAlign.End
}

private fun buildInlineAnnotatedString(
    text: String,
    codeBg: Color,
    codeFg: Color,
    linkColor: Color,
    baseWeight: FontWeight? = null
): AnnotatedString {
    val tokens = MiuixMarkdownParser.parseInline(text)
    return buildAnnotatedString {
        tokens.forEach { token ->
            when (token) {
                is MarkdownInlineToken.Plain -> append(token.text)
                is MarkdownInlineToken.Bold -> {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(token.text)
                    pop()
                }
                is MarkdownInlineToken.Italic -> {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic, fontWeight = baseWeight))
                    append(token.text)
                    pop()
                }
                is MarkdownInlineToken.BoldItalic -> {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic))
                    append(token.text)
                    pop()
                }
                is MarkdownInlineToken.Strikethrough -> {
                    pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                    append(token.text)
                    pop()
                }
                is MarkdownInlineToken.InlineCode -> {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.5.sp,
                            color = codeFg,
                            background = codeBg
                        )
                    )
                    append(" ${token.code} ")
                    pop()
                }
                is MarkdownInlineToken.Link -> {
                    pushStyle(
                        SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    append(token.label)
                    pop()
                }
            }
        }
    }
}
