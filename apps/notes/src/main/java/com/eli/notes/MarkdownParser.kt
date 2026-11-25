package com.eli.notes

internal data class SourceLine(
    val text: String,
    val ending: String
)

internal data class FenceOpener(
    val char: Char,
    val length: Int,
    val language: String?
)

sealed interface MarkdownBlock {
    data class Heading(
        val level: Int,
        val inlines: List<MarkdownInline>,
        val lineIndex: Int
    ) : MarkdownBlock

    data class Paragraph(
        val inlines: List<MarkdownInline>,
        val startLineIndex: Int
    ) : MarkdownBlock

    data class CodeBlock(
        val code: String,
        val language: String?,
        val startLineIndex: Int,
        val endLineIndex: Int,
        val isClosed: Boolean
    ) : MarkdownBlock

    data class Blockquote(
        val blocks: List<MarkdownBlock>,
        val startLineIndex: Int
    ) : MarkdownBlock

    data class BulletList(
        val items: List<BulletItem>
    ) : MarkdownBlock

    data class OrderedList(
        val items: List<OrderedItem>
    ) : MarkdownBlock

    data class ChecklistGroup(
        val items: List<ChecklistItem>
    ) : MarkdownBlock

    data class HorizontalRule(
        val lineIndex: Int
    ) : MarkdownBlock
}

data class BulletItem(
    val inlines: List<MarkdownInline>,
    val indentLevel: Int,
    val lineIndex: Int,
    val marker: Char
)

data class OrderedItem(
    val number: Int,
    val inlines: List<MarkdownInline>,
    val indentLevel: Int,
    val lineIndex: Int
)

data class ChecklistItem(
    val isChecked: Boolean,
    val inlines: List<MarkdownInline>,
    val indentLevel: Int,
    val lineIndex: Int,
    val marker: Char
)

sealed interface MarkdownInline {
    data class Text(val text: String) : MarkdownInline
    data class Bold(val children: List<MarkdownInline>) : MarkdownInline
    data class Italic(val children: List<MarkdownInline>) : MarkdownInline
    data class Code(val code: String) : MarkdownInline
    data class Link(val label: List<MarkdownInline>, val url: String) : MarkdownInline
}

data class ChecklistSummary(
    val checked: Int,
    val total: Int
) {
    val hasChecklists: Boolean get() = total > 0
    val progressFraction: Float get() = if (total > 0) checked.toFloat() / total else 0f
}

data class TextEditResult(
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int
)

enum class FormatAction {
    H1, H2, H3, BOLD, ITALIC, CODE, CHECKLIST, LINK, QUOTE
}

object MarkdownParser {
    private const val MAX_BLOCK_DEPTH = 16
    private const val MAX_INLINE_DEPTH = 8
    private const val ESCAPABLE_CHARS = "\\`*_{}[]()#+-.!"
    private val ALLOWED_URI_SCHEMES = setOf("http", "https", "mailto", "tel")

    internal fun splitLinesWithEndings(input: String): List<SourceLine> {
        if (input.isEmpty()) return emptyList()
        val result = mutableListOf<SourceLine>()
        var lineStart = 0
        var i = 0
        while (i < input.length) {
            when (input[i]) {
                '\r' -> {
                    val ending = if (i + 1 < input.length && input[i + 1] == '\n') "\r\n" else "\r"
                    result.add(SourceLine(input.substring(lineStart, i), ending))
                    i += ending.length
                    lineStart = i
                }
                '\n' -> {
                    result.add(SourceLine(input.substring(lineStart, i), "\n"))
                    i += 1
                    lineStart = i
                }
                else -> i += 1
            }
        }
        if (lineStart < input.length) {
            result.add(SourceLine(input.substring(lineStart), ""))
        }
        return result
    }

    internal fun matchFenceOpener(line: String): FenceOpener? {
        var idx = 0
        while (idx < line.length && idx < 3 && line[idx] == ' ') {
            idx++
        }
        if (idx >= line.length) return null
        val fenceChar = line[idx]
        if (fenceChar != '`' && fenceChar != '~') return null
        var fenceLen = 0
        while (idx + fenceLen < line.length && line[idx + fenceLen] == fenceChar) {
            fenceLen++
        }
        if (fenceLen < 3) return null
        val infoString = line.substring(idx + fenceLen).trim()
        if (fenceChar == '`' && infoString.contains('`')) return null
        return FenceOpener(
            char = fenceChar,
            length = fenceLen,
            language = infoString.ifBlank { null }
        )
    }

    internal fun isClosingFence(line: String, opener: FenceOpener): Boolean {
        var idx = 0
        while (idx < line.length && idx < 3 && line[idx] == ' ') {
            idx++
        }
        var count = 0
        while (idx + count < line.length && line[idx + count] == opener.char) {
            count++
        }
        if (count < opener.length) return false
        for (k in (idx + count) until line.length) {
            if (line[k] != ' ' && line[k] != '\t') return false
        }
        return true
    }

    fun parse(markdown: String): List<MarkdownBlock> {
        if (markdown.isEmpty()) return emptyList()
        val lines = splitLinesWithEndings(markdown).map { it.text }
        return parseBlocksInternal(lines, baseLineIndex = 0, depth = 0)
    }

    private fun parseBlocksInternal(
        lines: List<String>,
        baseLineIndex: Int,
        depth: Int
    ): List<MarkdownBlock> {
        val blocks = mutableListOf<MarkdownBlock>()
        val paragraphLines = mutableListOf<String>()
        var paragraphStartLine = -1

        fun flushParagraph() {
            if (paragraphLines.isNotEmpty()) {
                val joined = paragraphLines.joinToString("\n")
                blocks.add(MarkdownBlock.Paragraph(parseInlines(joined), paragraphStartLine))
                paragraphLines.clear()
                paragraphStartLine = -1
            }
        }

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val globalLineIndex = baseLineIndex + i

            // 1. Code fence
            val opener = matchFenceOpener(line)
            if (opener != null) {
                flushParagraph()
                val fenceStart = globalLineIndex
                val fenceLines = mutableListOf<String>()
                var j = i + 1
                var closed = false
                var endLine = globalLineIndex
                while (j < lines.size) {
                    if (isClosingFence(lines[j], opener)) {
                        closed = true
                        endLine = baseLineIndex + j
                        break
                    }
                    fenceLines.add(lines[j])
                    endLine = baseLineIndex + j
                    j++
                }
                blocks.add(
                    MarkdownBlock.CodeBlock(
                        code = fenceLines.joinToString("\n"),
                        language = opener.language,
                        startLineIndex = fenceStart,
                        endLineIndex = endLine,
                        isClosed = closed
                    )
                )
                i = if (closed) j + 1 else lines.size
                continue
            }

            // 2. Blank line
            if (line.isBlank()) {
                flushParagraph()
                i++
                continue
            }

            // 3. Horizontal rule (before bullet list so - - - and * * * match HR)
            if (isHorizontalRule(line)) {
                flushParagraph()
                blocks.add(MarkdownBlock.HorizontalRule(globalLineIndex))
                i++
                continue
            }

            // 4. ATX Heading
            val headingMatch = matchHeading(line)
            if (headingMatch != null) {
                flushParagraph()
                blocks.add(
                    MarkdownBlock.Heading(
                        level = headingMatch.first,
                        inlines = parseInlines(headingMatch.second),
                        lineIndex = globalLineIndex
                    )
                )
                i++
                continue
            }

            // 5. Blockquote
            if (isBlockquoteLine(line)) {
                flushParagraph()
                val quoteStart = globalLineIndex
                val innerLines = mutableListOf<String>()
                var j = i
                while (j < lines.size && isBlockquoteLine(lines[j])) {
                    innerLines.add(stripBlockquotePrefix(lines[j]))
                    j++
                }
                val innerBlocks = if (depth >= MAX_BLOCK_DEPTH) {
                    listOf(
                        MarkdownBlock.Paragraph(
                            inlines = parseInlines(innerLines.joinToString("\n")),
                            startLineIndex = quoteStart
                        )
                    )
                } else {
                    parseBlocksInternal(innerLines, baseLineIndex = quoteStart, depth = depth + 1)
                }
                blocks.add(MarkdownBlock.Blockquote(innerBlocks, quoteStart))
                i = j
                continue
            }

            // 6. Checklist item (before bullet list)
            val checklistMatch = matchChecklistLine(line)
            if (checklistMatch != null) {
                flushParagraph()
                val item = ChecklistItem(
                    isChecked = checklistMatch.isChecked,
                    inlines = parseInlines(checklistMatch.content),
                    indentLevel = checklistMatch.indentLevel,
                    lineIndex = globalLineIndex,
                    marker = checklistMatch.marker
                )
                val last = blocks.lastOrNull()
                if (last is MarkdownBlock.ChecklistGroup) {
                    blocks[blocks.lastIndex] = last.copy(items = last.items + item)
                } else {
                    blocks.add(MarkdownBlock.ChecklistGroup(listOf(item)))
                }
                i++
                continue
            }

            // 7. Bullet list item
            val bulletMatch = matchBulletLine(line)
            if (bulletMatch != null) {
                flushParagraph()
                val item = BulletItem(
                    inlines = parseInlines(bulletMatch.content),
                    indentLevel = bulletMatch.indentLevel,
                    lineIndex = globalLineIndex,
                    marker = bulletMatch.marker
                )
                val last = blocks.lastOrNull()
                if (last is MarkdownBlock.BulletList) {
                    blocks[blocks.lastIndex] = last.copy(items = last.items + item)
                } else {
                    blocks.add(MarkdownBlock.BulletList(listOf(item)))
                }
                i++
                continue
            }

            // 8. Ordered list item
            val orderedMatch = matchOrderedLine(line)
            if (orderedMatch != null) {
                flushParagraph()
                val item = OrderedItem(
                    number = orderedMatch.number,
                    inlines = parseInlines(orderedMatch.content),
                    indentLevel = orderedMatch.indentLevel,
                    lineIndex = globalLineIndex
                )
                val last = blocks.lastOrNull()
                if (last is MarkdownBlock.OrderedList) {
                    blocks[blocks.lastIndex] = last.copy(items = last.items + item)
                } else {
                    blocks.add(MarkdownBlock.OrderedList(listOf(item)))
                }
                i++
                continue
            }

            // 9. Paragraph fallback
            if (paragraphLines.isEmpty()) {
                paragraphStartLine = globalLineIndex
            }
            paragraphLines.add(line)
            i++
        }

        flushParagraph()
        return blocks
    }

    private fun isHorizontalRule(line: String): Boolean {
        var idx = 0
        while (idx < line.length && idx < 3 && line[idx] == ' ') {
            idx++
        }
        if (idx >= line.length) return false
        val marker = line[idx]
        if (marker != '-' && marker != '*' && marker != '_') return false
        var count = 0
        while (idx < line.length) {
            val ch = line[idx]
            when {
                ch == marker -> count++
                ch == ' ' || ch == '\t' -> Unit
                else -> return false
            }
            idx++
        }
        return count >= 3
    }

    private fun matchHeading(line: String): Pair<Int, String>? {
        var idx = 0
        while (idx < line.length && idx < 3 && line[idx] == ' ') {
            idx++
        }
        var level = 0
        while (idx + level < line.length && line[idx + level] == '#') {
            level++
        }
        if (level !in 1..6) return null
        val afterHashes = idx + level
        if (afterHashes < line.length && line[afterHashes] != ' ' && line[afterHashes] != '\t') {
            return null
        }
        var content = if (afterHashes < line.length) {
            line.substring(afterHashes).trimStart(' ', '\t')
        } else {
            ""
        }
        content = content.trimEnd(' ', '\t')
        // Strip optional closing ATX hashes: `## Title ##` -> `Title`, `## ###` -> ``
        if (content.endsWith('#')) {
            var end = content.length
            while (end > 0 && content[end - 1] == '#') {
                end--
            }
            if (end == 0) {
                content = ""
            } else if (content[end - 1] == ' ' || content[end - 1] == '\t') {
                content = content.substring(0, end).trimEnd(' ', '\t')
            }
        }
        return level to content
    }

    private fun isBlockquoteLine(line: String): Boolean {
        var idx = 0
        while (idx < line.length && idx < 3 && line[idx] == ' ') {
            idx++
        }
        return idx < line.length && line[idx] == '>'
    }

    private fun stripBlockquotePrefix(line: String): String {
        var idx = 0
        while (idx < line.length && idx < 3 && line[idx] == ' ') {
            idx++
        }
        if (idx < line.length && line[idx] == '>') {
            idx++
            if (idx < line.length && (line[idx] == ' ' || line[idx] == '\t')) {
                idx++
            }
        }
        return line.substring(idx)
    }

    private data class ParsedChecklist(
        val isChecked: Boolean,
        val content: String,
        val indentLevel: Int,
        val marker: Char,
        val stateCharIndex: Int
    )

    private fun matchChecklistLine(line: String, allowQuotePrefix: Boolean = false): ParsedChecklist? {
        var idx = 0
        if (allowQuotePrefix) {
            while (true) {
                var probe = idx
                var spaces = 0
                while (probe < line.length && spaces < 3 && line[probe] == ' ') {
                    probe++
                    spaces++
                }
                if (probe < line.length && line[probe] == '>') {
                    probe++
                    if (probe < line.length && (line[probe] == ' ' || line[probe] == '\t')) {
                        probe++
                    }
                    idx = probe
                } else {
                    break
                }
            }
        }

        var indentCols = 0
        while (idx < line.length && (line[idx] == ' ' || line[idx] == '\t')) {
            indentCols += if (line[idx] == '\t') 2 else 1
            idx++
        }
        if (idx >= line.length) return null
        val marker = line[idx]
        if (marker != '-' && marker != '*' && marker != '+') return null
        idx++
        var gap = 0
        while (idx < line.length && (line[idx] == ' ' || line[idx] == '\t')) {
            gap++
            idx++
        }
        if (gap == 0) return null
        if (idx + 2 >= line.length) return null
        if (line[idx] != '[') return null
        val stateChar = line[idx + 1]
        if (stateChar != ' ' && stateChar != 'x' && stateChar != 'X') return null
        if (line[idx + 2] != ']') return null
        val stateCharIndex = idx + 1
        val afterBracket = idx + 3
        if (afterBracket < line.length && line[afterBracket] != ' ' && line[afterBracket] != '\t') {
            return null
        }
        val content = if (afterBracket < line.length) {
            line.substring(afterBracket).trimStart(' ', '\t')
        } else {
            ""
        }
        return ParsedChecklist(
            isChecked = stateChar == 'x' || stateChar == 'X',
            content = content,
            indentLevel = (indentCols / 2).coerceAtMost(8),
            marker = marker,
            stateCharIndex = stateCharIndex
        )
    }

    private data class ParsedBullet(
        val content: String,
        val indentLevel: Int,
        val marker: Char
    )

    private fun matchBulletLine(line: String): ParsedBullet? {
        var idx = 0
        var indentCols = 0
        while (idx < line.length && (line[idx] == ' ' || line[idx] == '\t')) {
            indentCols += if (line[idx] == '\t') 2 else 1
            idx++
        }
        if (idx >= line.length) return null
        val marker = line[idx]
        if (marker != '-' && marker != '*' && marker != '+') return null
        idx++
        var gap = 0
        while (idx < line.length && (line[idx] == ' ' || line[idx] == '\t')) {
            gap++
            idx++
        }
        if (gap == 0) return null
        return ParsedBullet(
            content = line.substring(idx),
            indentLevel = (indentCols / 2).coerceAtMost(8),
            marker = marker
        )
    }

    private data class ParsedOrdered(
        val number: Int,
        val content: String,
        val indentLevel: Int
    )

    private fun matchOrderedLine(line: String): ParsedOrdered? {
        var idx = 0
        var indentCols = 0
        while (idx < line.length && (line[idx] == ' ' || line[idx] == '\t')) {
            indentCols += if (line[idx] == '\t') 2 else 1
            idx++
        }
        val numStart = idx
        while (idx < line.length && line[idx] in '0'..'9' && idx - numStart < 9) {
            idx++
        }
        if (idx == numStart) return null
        if (idx >= line.length || line[idx] != '.') return null
        val number = line.substring(numStart, idx).toIntOrNull() ?: return null
        idx++
        var gap = 0
        while (idx < line.length && (line[idx] == ' ' || line[idx] == '\t')) {
            gap++
            idx++
        }
        if (gap == 0) return null
        return ParsedOrdered(
            number = number,
            content = line.substring(idx),
            indentLevel = (indentCols / 2).coerceAtMost(8)
        )
    }

    fun parseInlines(input: String, depth: Int = 0): List<MarkdownInline> {
        if (input.isEmpty()) return emptyList()
        if (depth >= MAX_INLINE_DEPTH) return listOf(MarkdownInline.Text(input))

        val out = mutableListOf<MarkdownInline>()
        val textBuf = StringBuilder()

        fun flushText() {
            if (textBuf.isNotEmpty()) {
                val str = textBuf.toString()
                val last = out.lastOrNull()
                if (last is MarkdownInline.Text) {
                    out[out.lastIndex] = MarkdownInline.Text(last.text + str)
                } else {
                    out.add(MarkdownInline.Text(str))
                }
                textBuf.clear()
            }
        }

        var i = 0
        while (i < input.length) {
            val ch = input[i]

            // 1. Backslash escape
            if (ch == '\\' && i + 1 < input.length && input[i + 1] in ESCAPABLE_CHARS) {
                textBuf.append(input[i + 1])
                i += 2
                continue
            }

            // 2. Inline code (highest precedence)
            if (ch == '`') {
                var tickCount = 0
                while (i + tickCount < input.length && input[i + tickCount] == '`') {
                    tickCount++
                }
                val closeStart = findMatchingBacktickRun(input, i + tickCount, tickCount)
                if (closeStart != -1) {
                    flushText()
                    var raw = input.substring(i + tickCount, closeStart)
                    if (raw.length >= 2 &&
                        raw.startsWith(' ') &&
                        raw.endsWith(' ') &&
                        raw.any { it != ' ' }
                    ) {
                        raw = raw.substring(1, raw.length - 1)
                    }
                    out.add(MarkdownInline.Code(raw))
                    i = closeStart + tickCount
                    continue
                } else {
                    repeat(tickCount) { textBuf.append('`') }
                    i += tickCount
                    continue
                }
            }

            // 3. Links [label](url)
            if (ch == '[') {
                val linkMatch = tryParseLink(input, i)
                if (linkMatch != null) {
                    flushText()
                    out.add(
                        MarkdownInline.Link(
                            label = parseInlines(linkMatch.label, depth + 1),
                            url = linkMatch.url
                        )
                    )
                    i = linkMatch.nextIndex
                    continue
                }
                textBuf.append('[')
                i++
                continue
            }

            // 4. Bold (** or __)
            if ((ch == '*' || ch == '_') && i + 1 < input.length && input[i + 1] == ch) {
                val canOpen = ch == '*' || i == 0 || !input[i - 1].isLetterOrDigit()
                if (canOpen) {
                    val closeIdx = findClosingDoubleDelimiter(input, i + 2, ch)
                    if (closeIdx != -1) {
                        flushText()
                        val inner = input.substring(i + 2, closeIdx)
                        out.add(MarkdownInline.Bold(parseInlines(inner, depth + 1)))
                        i = closeIdx + 2
                        continue
                    }
                }
                // Check if single italic might apply on '*' if double failed? For `**unclosed` keep literal `**`
                if (ch == '_' || (i + 2 >= input.length || input[i + 2] != '*')) {
                    textBuf.append(ch).append(ch)
                    i += 2
                    continue
                }
            }

            // 5. Italic (* or _)
            if (ch == '*' || ch == '_') {
                val canOpen = i + 1 < input.length &&
                    !input[i + 1].isWhitespace() &&
                    (ch == '*' || i == 0 || !input[i - 1].isLetterOrDigit())
                if (canOpen) {
                    val closeIdx = findClosingSingleDelimiter(input, i + 1, ch)
                    if (closeIdx != -1) {
                        flushText()
                        val inner = input.substring(i + 1, closeIdx)
                        out.add(MarkdownInline.Italic(parseInlines(inner, depth + 1)))
                        i = closeIdx + 1
                        continue
                    }
                }
                textBuf.append(ch)
                i++
                continue
            }

            textBuf.append(ch)
            i++
        }

        flushText()
        return out
    }

    private fun findMatchingBacktickRun(input: String, start: Int, tickCount: Int): Int {
        var k = start
        while (k < input.length) {
            if (input[k] == '`') {
                var run = 0
                while (k + run < input.length && input[k + run] == '`') {
                    run++
                }
                if (run == tickCount) return k
                k += run
            } else {
                k++
            }
        }
        return -1
    }

    private data class LinkMatch(val label: String, val url: String, val nextIndex: Int)

    private fun tryParseLink(input: String, startIndex: Int): LinkMatch? {
        var k = startIndex + 1
        var bracketDepth = 1
        var closeBracket = -1
        while (k < input.length) {
            val c = input[k]
            when {
                c == '\\' && k + 1 < input.length -> k += 2
                c == '`' -> {
                    var ticks = 0
                    while (k + ticks < input.length && input[k + ticks] == '`') ticks++
                    val closeTicks = findMatchingBacktickRun(input, k + ticks, ticks)
                    k = if (closeTicks != -1) closeTicks + ticks else k + ticks
                }
                c == '[' -> {
                    bracketDepth++
                    k++
                }
                c == ']' -> {
                    bracketDepth--
                    if (bracketDepth == 0) {
                        closeBracket = k
                        break
                    }
                    k++
                }
                else -> k++
            }
        }
        if (closeBracket == -1) return null
        if (closeBracket + 1 >= input.length || input[closeBracket + 1] != '(') return null

        val urlStart = closeBracket + 2
        var p = urlStart
        var parenDepth = 1
        var closeParen = -1
        while (p < input.length) {
            val c = input[p]
            when {
                c == '\n' || c == '\r' || c.isWhitespace() -> return null
                c == '\\' && p + 1 < input.length -> p += 2
                c == '(' -> {
                    parenDepth++
                    p++
                }
                c == ')' -> {
                    parenDepth--
                    if (parenDepth == 0) {
                        closeParen = p
                        break
                    }
                    p++
                }
                else -> p++
            }
        }
        if (closeParen == -1) return null

        val label = input.substring(startIndex + 1, closeBracket)
        val url = input.substring(urlStart, closeParen).trim()
        if (label.isEmpty() || url.isEmpty()) return null
        return LinkMatch(label = label, url = url, nextIndex = closeParen + 1)
    }

    private fun findClosingDoubleDelimiter(input: String, searchStart: Int, ch: Char): Int {
        var k = searchStart
        while (k < input.length) {
            val c = input[k]
            when {
                c == '\\' && k + 1 < input.length -> k += 2
                c == '`' -> {
                    var ticks = 0
                    while (k + ticks < input.length && input[k + ticks] == '`') ticks++
                    val closeTicks = findMatchingBacktickRun(input, k + ticks, ticks)
                    k = if (closeTicks != -1) closeTicks + ticks else k + ticks
                }
                c == ch -> {
                    var run = 0
                    while (k + run < input.length && input[k + run] == ch) run++
                    if (run >= 2) {
                        val candidateClose = if (ch == '*' && run >= 3) k + run - 2 else k
                        val canClose = candidateClose > searchStart &&
                            !input.substring(searchStart, candidateClose).isBlank() &&
                            (ch == '*' || candidateClose + 2 >= input.length || !input[candidateClose + 2].isLetterOrDigit())
                        if (canClose) return candidateClose
                    }
                    k += run
                }
                else -> k++
            }
        }
        return -1
    }

    private fun findClosingSingleDelimiter(input: String, searchStart: Int, ch: Char): Int {
        var k = searchStart
        while (k < input.length) {
            val c = input[k]
            when {
                c == '\\' && k + 1 < input.length -> k += 2
                c == '`' -> {
                    var ticks = 0
                    while (k + ticks < input.length && input[k + ticks] == '`') ticks++
                    val closeTicks = findMatchingBacktickRun(input, k + ticks, ticks)
                    k = if (closeTicks != -1) closeTicks + ticks else k + ticks
                }
                c == ch -> {
                    var run = 0
                    while (k + run < input.length && input[k + run] == ch) run++
                    if (run == 1 || (ch == '*' && run % 2 == 1)) {
                        val candidateClose = k + run - 1
                        val canClose = candidateClose > searchStart &&
                            !input[candidateClose - 1].isWhitespace() &&
                            (ch == '*' || candidateClose + 1 >= input.length || !input[candidateClose + 1].isLetterOrDigit())
                        if (canClose) return candidateClose
                    }
                    k += run
                }
                else -> k++
            }
        }
        return -1
    }

    fun isSafeLinkUri(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.any { it.isISOControl() || it.isWhitespace() }) return false
        val colonIdx = trimmed.indexOf(':')
        if (colonIdx <= 0) return false
        val scheme = trimmed.substring(0, colonIdx).lowercase()
        if (scheme !in ALLOWED_URI_SCHEMES) return false
        return when (scheme) {
            "http", "https" -> {
                val rest = trimmed.substring(colonIdx + 1)
                rest.startsWith("//") && rest.length > 2 && rest[2] != '/'
            }
            "mailto", "tel" -> trimmed.length > colonIdx + 1
            else -> false
        }
    }

    fun toggleChecklistAtLine(markdown: String, lineIndex: Int): String {
        if (markdown.isEmpty() || lineIndex < 0) return markdown
        val lines = splitLinesWithEndings(markdown)
        if (lineIndex !in lines.indices) return markdown

        var activeFence: FenceOpener? = null
        for (k in 0..lineIndex) {
            val text = lines[k].text
            if (activeFence == null) {
                val opener = matchFenceOpener(text)
                if (opener != null) {
                    activeFence = opener
                    if (k == lineIndex) return markdown
                }
            } else {
                if (k == lineIndex) return markdown
                if (isClosingFence(text, activeFence)) {
                    activeFence = null
                }
            }
        }

        val targetLine = lines[lineIndex]
        val parsed = matchChecklistLine(targetLine.text, allowQuotePrefix = true) ?: return markdown
        val oldChar = targetLine.text[parsed.stateCharIndex]
        val newChar = if (oldChar == ' ') 'x' else ' '
        val updatedText = buildString(targetLine.text.length) {
            append(targetLine.text, 0, parsed.stateCharIndex)
            append(newChar)
            append(targetLine.text, parsed.stateCharIndex + 1, targetLine.text.length)
        }

        return buildString(markdown.length) {
            lines.forEachIndexed { index, sourceLine ->
                append(if (index == lineIndex) updatedText else sourceLine.text)
                append(sourceLine.ending)
            }
        }
    }

    fun summarizeChecklists(markdown: String): ChecklistSummary {
        if (markdown.isEmpty()) return ChecklistSummary(0, 0)
        val lines = splitLinesWithEndings(markdown)
        var activeFence: FenceOpener? = null
        var checked = 0
        var total = 0

        for (sourceLine in lines) {
            val text = sourceLine.text
            if (activeFence == null) {
                val opener = matchFenceOpener(text)
                if (opener != null) {
                    activeFence = opener
                    continue
                }
                val parsed = matchChecklistLine(text, allowQuotePrefix = true)
                if (parsed != null) {
                    total++
                    if (parsed.isChecked) checked++
                }
            } else {
                if (isClosingFence(text, activeFence)) {
                    activeFence = null
                }
            }
        }

        return ChecklistSummary(checked = checked, total = total)
    }
}

object MarkdownFormatter {
    fun apply(
        text: String,
        selectionStart: Int,
        selectionEnd: Int,
        action: FormatAction
    ): TextEditResult = when (action) {
        FormatAction.H1 -> toggleHeading(text, selectionStart, selectionEnd, level = 1)
        FormatAction.H2 -> toggleHeading(text, selectionStart, selectionEnd, level = 2)
        FormatAction.H3 -> toggleHeading(text, selectionStart, selectionEnd, level = 3)
        FormatAction.BOLD -> toggleWrap(text, selectionStart, selectionEnd, "**", "**")
        FormatAction.ITALIC -> toggleWrap(text, selectionStart, selectionEnd, "*", "*")
        FormatAction.CODE -> toggleWrap(text, selectionStart, selectionEnd, "`", "`")
        FormatAction.CHECKLIST -> toggleChecklistPrefix(text, selectionStart, selectionEnd)
        FormatAction.LINK -> insertLink(text, selectionStart, selectionEnd)
        FormatAction.QUOTE -> toggleQuotePrefix(text, selectionStart, selectionEnd)
    }

    fun toggleWrap(
        text: String,
        selStart: Int,
        selEnd: Int,
        prefix: String,
        suffix: String
    ): TextEditResult {
        val min = minOf(selStart, selEnd).coerceIn(0, text.length)
        val max = maxOf(selStart, selEnd).coerceIn(0, text.length)

        if (min == max) {
            val updated = text.substring(0, min) + prefix + suffix + text.substring(max)
            val cursor = min + prefix.length
            return TextEditResult(updated, cursor, cursor)
        }

        val selected = text.substring(min, max)
        val hasOuterPrefix = min >= prefix.length && text.substring(min - prefix.length, min) == prefix
        val hasOuterSuffix = max + suffix.length <= text.length && text.substring(max, max + suffix.length) == suffix
        val outerIsItalicInsideBold = prefix == "*" && suffix == "*" &&
            min >= 2 && text.substring(min - 2, min) == "**" &&
            max + 2 <= text.length && text.substring(max, max + 2) == "**"

        if (hasOuterPrefix && hasOuterSuffix && !outerIsItalicInsideBold) {
            val updated = text.substring(0, min - prefix.length) +
                selected +
                text.substring(max + suffix.length)
            return TextEditResult(updated, min - prefix.length, max - prefix.length)
        }

        val innerIsItalicInsideBold = prefix == "*" && suffix == "*" &&
            selected.startsWith("**") && selected.endsWith("**")
        if (selected.length > prefix.length + suffix.length &&
            selected.startsWith(prefix) &&
            selected.endsWith(suffix) &&
            !innerIsItalicInsideBold
        ) {
            val unwrapped = selected.substring(prefix.length, selected.length - suffix.length)
            val updated = text.substring(0, min) + unwrapped + text.substring(max)
            return TextEditResult(updated, min, min + unwrapped.length)
        }

        val updated = text.substring(0, min) + prefix + selected + suffix + text.substring(max)
        return TextEditResult(updated, min + prefix.length, max + prefix.length)
    }

    fun toggleHeading(
        text: String,
        selStart: Int,
        selEnd: Int,
        level: Int
    ): TextEditResult {
        val clampedLevel = level.coerceIn(1, 6)
        val min = minOf(selStart, selEnd).coerceIn(0, text.length)
        val max = maxOf(selStart, selEnd).coerceIn(0, text.length)

        val lineStart = text.lastIndexOf('\n', (min - 1).coerceAtLeast(0)).let { idx ->
            if (min == 0 || idx == -1) 0 else idx + 1
        }
        val lineEnd = text.indexOf('\n', lineStart).let { if (it == -1) text.length else it }
        val line = text.substring(lineStart, lineEnd)

        var indentEnd = 0
        while (indentEnd < line.length && (line[indentEnd] == ' ' || line[indentEnd] == '\t')) {
            indentEnd++
        }
        var hashCount = 0
        while (indentEnd + hashCount < line.length && line[indentEnd + hashCount] == '#') {
            hashCount++
        }
        val hasHeadingPrefix = hashCount in 1..6 &&
            (indentEnd + hashCount == line.length ||
                line[indentEnd + hashCount] == ' ' ||
                line[indentEnd + hashCount] == '\t')

        val newPrefix = "#".repeat(clampedLevel) + " "
        val replacementLine: String
        val delta: Int

        if (hasHeadingPrefix) {
            var contentStart = indentEnd + hashCount
            while (contentStart < line.length && (line[contentStart] == ' ' || line[contentStart] == '\t')) {
                contentStart++
            }
            val oldPrefixLen = contentStart - indentEnd
            if (hashCount == clampedLevel) {
                // Toggle off
                replacementLine = line.substring(0, indentEnd) + line.substring(contentStart)
                delta = -oldPrefixLen
            } else {
                // Replace level
                replacementLine = line.substring(0, indentEnd) + newPrefix + line.substring(contentStart)
                delta = newPrefix.length - oldPrefixLen
            }
        } else {
            replacementLine = line.substring(0, indentEnd) + newPrefix + line.substring(indentEnd)
            delta = newPrefix.length
        }

        val updated = text.substring(0, lineStart) + replacementLine + text.substring(lineEnd)
        val newStart = (min + delta).coerceIn(lineStart, lineStart + replacementLine.length)
        val newEnd = (max + delta).coerceIn(lineStart, lineStart + replacementLine.length)
        return TextEditResult(updated, newStart, newEnd)
    }

    fun toggleChecklistPrefix(
        text: String,
        selStart: Int,
        selEnd: Int
    ): TextEditResult = transformSelectedLines(text, selStart, selEnd) { lines ->
        val allChecklists = lines.all { isChecklistRawLine(it) }
        lines.map { line ->
            val indent = leadingIndent(line)
            val rest = line.substring(indent.length)
            if (allChecklists) {
                indent + stripChecklistRawPrefix(rest)
            } else if (isChecklistRawLine(line)) {
                line
            } else if (isBulletRawPrefix(rest)) {
                indent + "- [ ] " + rest.substring(2)
            } else {
                indent + "- [ ] " + rest
            }
        }
    }

    fun toggleQuotePrefix(
        text: String,
        selStart: Int,
        selEnd: Int
    ): TextEditResult = transformSelectedLines(text, selStart, selEnd) { lines ->
        val nonEmpty = lines.filter { it.isNotBlank() }
        val allQuoted = nonEmpty.isNotEmpty() && nonEmpty.all { it.trimStart(' ', '\t').startsWith('>') }
        lines.map { line ->
            if (allQuoted) {
                val indent = leadingIndent(line)
                val rest = line.substring(indent.length)
                if (rest.startsWith("> ")) {
                    indent + rest.substring(2)
                } else if (rest.startsWith(">")) {
                    indent + rest.substring(1)
                } else {
                    line
                }
            } else {
                "> $line"
            }
        }
    }

    fun insertLink(
        text: String,
        selStart: Int,
        selEnd: Int
    ): TextEditResult {
        val min = minOf(selStart, selEnd).coerceIn(0, text.length)
        val max = maxOf(selStart, selEnd).coerceIn(0, text.length)
        if (min == max) {
            val snippet = "[text](https://)"
            val updated = text.substring(0, min) + snippet + text.substring(max)
            return TextEditResult(updated, min + 1, min + 5)
        }
        val selected = text.substring(min, max)
        return if (selected.startsWith("http://", ignoreCase = true) ||
            selected.startsWith("https://", ignoreCase = true)
        ) {
            val snippet = "[link]($selected)"
            val updated = text.substring(0, min) + snippet + text.substring(max)
            TextEditResult(updated, min + 1, min + 5)
        } else {
            val snippet = "[$selected](https://)"
            val updated = text.substring(0, min) + snippet + text.substring(max)
            val urlStart = min + 1 + selected.length + 2
            TextEditResult(updated, urlStart, urlStart + "https://".length)
        }
    }

    private fun transformSelectedLines(
        text: String,
        selStart: Int,
        selEnd: Int,
        transform: (List<String>) -> List<String>
    ): TextEditResult {
        val min = minOf(selStart, selEnd).coerceIn(0, text.length)
        val max = maxOf(selStart, selEnd).coerceIn(0, text.length)

        val blockStart = if (min == 0) 0 else text.lastIndexOf('\n', min - 1).let { if (it == -1) 0 else it + 1 }
        val effectiveEnd = if (max > min && max > 0 && text[max - 1] == '\n') max - 1 else max
        val blockEnd = text.indexOf('\n', effectiveEnd).let { if (it == -1) text.length else it }

        val segment = text.substring(blockStart, blockEnd)
        val originalLines = segment.split('\n')
        val transformedLines = transform(originalLines)
        val replacement = transformedLines.joinToString("\n")

        val updated = text.substring(0, blockStart) + replacement + text.substring(blockEnd)
        val newSelStart: Int
        val newSelEnd: Int
        if (originalLines.size == 1 && min == max) {
            val delta = replacement.length - segment.length
            newSelStart = (min + delta).coerceIn(blockStart, blockStart + replacement.length)
            newSelEnd = newSelStart
        } else {
            newSelStart = blockStart
            newSelEnd = blockStart + replacement.length
        }
        return TextEditResult(updated, newSelStart, newSelEnd)
    }

    private fun leadingIndent(line: String): String {
        var idx = 0
        while (idx < line.length && (line[idx] == ' ' || line[idx] == '\t')) idx++
        return line.substring(0, idx)
    }

    private fun isChecklistRawLine(line: String): Boolean {
        val trimmed = line.trimStart(' ', '\t')
        return trimmed.length >= 5 &&
            (trimmed[0] == '-' || trimmed[0] == '*' || trimmed[0] == '+') &&
            trimmed[1] == ' ' &&
            trimmed[2] == '[' &&
            (trimmed[3] == ' ' || trimmed[3] == 'x' || trimmed[3] == 'X') &&
            trimmed[4] == ']' &&
            (trimmed.length == 5 || trimmed[5] == ' ' || trimmed[5] == '\t')
    }

    private fun stripChecklistRawPrefix(trimmed: String): String {
        if (trimmed.length < 5) return trimmed
        return if (trimmed.length > 5 && (trimmed[5] == ' ' || trimmed[5] == '\t')) {
            trimmed.substring(6)
        } else {
            trimmed.substring(5)
        }
    }

    private fun isBulletRawPrefix(trimmed: String): Boolean {
        return trimmed.length >= 2 &&
            (trimmed[0] == '-' || trimmed[0] == '*' || trimmed[0] == '+') &&
            trimmed[1] == ' '
    }
}
