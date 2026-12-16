package com.yilai.ai.ui

import com.yilai.stuff.core.StuffRadii
import android.content.ClipData
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Rich markdown renderer for chat text: headings, bullet/numbered lists, blockquotes,
 * horizontal rules, fenced code blocks (with language tag + copy button + horizontal scroll),
 * and inline bold/italic/code/clickable links.
 */
private sealed interface MarkdownBlock {
    data class Heading(val level: Int, val inner: String) : MarkdownBlock
    data class Paragraph(val inner: String) : MarkdownBlock
    data class Quote(val inner: String) : MarkdownBlock
    data class Bullets(val items: List<String>) : MarkdownBlock
    data class Numbered(val items: List<Pair<String, String>>) : MarkdownBlock
    data class Code(val language: String, val body: String) : MarkdownBlock
    data object Rule : MarkdownBlock
}

private val headingRegex = Regex("^(#{1,4})\\s+(.*)$")
private val bulletRegex = Regex("^\\s*[-*+]\\s+(.*)$")
private val numberedRegex = Regex("^\\s*(\\d+)[.)]\\s+(.*)$")
private val quoteRegex = Regex("^\\s*>\\s?(.*)$")
private val ruleRegex = Regex("^\\s*(?:---|\\*\\*\\*|___)\\s*$")

private fun parseMarkdownBlocks(source: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    val lines = source.replace("\r\n", "\n").split("\n")
    val paragraph = StringBuilder()
    val quote = StringBuilder()
    val bullets = mutableListOf<String>()
    val numbered = mutableListOf<Pair<String, String>>()
    var inCode = false
    var codeLang = ""
    val code = StringBuilder()

    fun flushParagraph() {
        if (paragraph.isNotBlank()) {
            blocks.add(MarkdownBlock.Paragraph(paragraph.toString().trim()))
        }
        paragraph.clear()
    }

    fun flushQuote() {
        if (quote.isNotBlank()) {
            blocks.add(MarkdownBlock.Quote(quote.toString().trim()))
        }
        quote.clear()
    }

    fun flushLists() {
        if (bullets.isNotEmpty()) {
            blocks.add(MarkdownBlock.Bullets(bullets.toList()))
            bullets.clear()
        }
        if (numbered.isNotEmpty()) {
            blocks.add(MarkdownBlock.Numbered(numbered.toList()))
            numbered.clear()
        }
    }

    for (line in lines) {
        val trimmedStart = line.trimStart()
        if (trimmedStart.startsWith("```")) {
            if (inCode) {
                blocks.add(MarkdownBlock.Code(codeLang, code.toString().trimEnd('\n')))
                code.clear()
                codeLang = ""
                inCode = false
            } else {
                flushParagraph(); flushQuote(); flushLists()
                codeLang = trimmedStart.removePrefix("```").trim()
                inCode = true
            }
            continue
        }
        if (inCode) {
            code.appendLine(line)
            continue
        }

        if (ruleRegex.matches(line)) {
            flushParagraph(); flushQuote(); flushLists()
            blocks.add(MarkdownBlock.Rule)
            continue
        }

        val heading = headingRegex.find(line)
        val bullet = bulletRegex.find(line)
        val numberedMatch = numberedRegex.find(line)
        val quoteMatch = quoteRegex.find(line)

        when {
            heading != null -> {
                flushParagraph(); flushQuote(); flushLists()
                blocks.add(
                    MarkdownBlock.Heading(
                        heading.groupValues[1].length,
                        heading.groupValues[2].trim(),
                    ),
                )
            }
            quoteMatch != null -> {
                flushParagraph(); flushLists()
                if (quote.isNotEmpty()) quote.append('\n')
                quote.append(quoteMatch.groupValues[1].trim())
            }
            bullet != null -> {
                flushParagraph(); flushQuote()
                if (numbered.isNotEmpty()) flushLists()
                bullets.add(bullet.groupValues[1].trim())
            }
            numberedMatch != null -> {
                flushParagraph(); flushQuote()
                if (bullets.isNotEmpty()) flushLists()
                numbered.add(numberedMatch.groupValues[1] to numberedMatch.groupValues[2].trim())
            }
            line.isBlank() -> {
                flushParagraph(); flushQuote(); flushLists()
            }
            else -> {
                flushQuote(); flushLists()
                if (paragraph.isNotEmpty()) paragraph.append('\n')
                paragraph.append(line.trimEnd())
            }
        }
    }
    if (inCode) blocks.add(MarkdownBlock.Code(codeLang, code.toString().trimEnd('\n')))
    flushParagraph(); flushQuote(); flushLists()
    return blocks
}

private fun Char.isWordChar(): Boolean = isLetterOrDigit()

/** Renders `**bold**`, `*italic*`, `_italic_` (word-bounded), `` `code` `` and `[label](url)` spans. */
private fun inlineMarkdown(
    raw: String,
    codeColor: Color,
    codeBgColor: Color,
    linkColor: Color,
): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < raw.length) {
        val ch = raw[i]
        when {
            raw.startsWith("**", i) -> {
                val end = raw.indexOf("**", i + 2)
                if (end == -1) {
                    append(ch)
                    i++
                } else {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        append(inlineMarkdown(raw.substring(i + 2, end), codeColor, codeBgColor, linkColor))
                    }
                    i = end + 2
                }
            }
            ch == '`' -> {
                val end = raw.indexOf('`', i + 1)
                if (end == -1) {
                    append(ch)
                    i++
                } else {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            color = codeColor,
                            background = codeBgColor,
                            fontSize = 13.5.sp,
                        ),
                    ) {
                        append(" ${raw.substring(i + 1, end)} ")
                    }
                    i = end + 1
                }
            }
            ch == '[' -> {
                val close = raw.indexOf(']', i + 1)
                val open = if ((close != -1) && (raw.getOrNull(close + 1) == '(')) close + 1 else -1
                val endParen = if (open != -1) raw.indexOf(')', open + 1) else -1
                if ((close != -1) && (open != -1) && (endParen != -1)) {
                    val label = raw.substring(i + 1, close)
                    val url = raw.substring(open + 1, endParen).trim()
                    if (url.isNotEmpty()) {
                        withLink(
                            LinkAnnotation.Url(
                                url = url,
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = linkColor,
                                        fontWeight = FontWeight.Medium,
                                        textDecoration = TextDecoration.Underline,
                                    ),
                                ),
                            ),
                        ) {
                            append(label)
                        }
                    } else {
                        append(label)
                    }
                    i = endParen + 1
                } else {
                    append(ch)
                    i++
                }
            }
            (ch == '*') || (ch == '_') -> {
                // Prevent snake_case identifiers (e.g. foo_bar_baz) from becoming italics.
                val prevIsWord = (i > 0) && raw[i - 1].isWordChar()
                val nextIsSpace = ((i + 1) >= raw.length) || (raw[i + 1].isWhitespace())
                val end = if (!prevIsWord && !nextIsSpace) raw.indexOf(ch, i + 1) else -1
                val afterEndIsWord = (end != -1) && ((end + 1) < raw.length) && (raw[end + 1].isWordChar())
                if ((end == -1) || ((ch == '_') && afterEndIsWord)) {
                    append(ch)
                    i++
                } else {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(raw.substring(i + 1, end))
                    }
                    i = end + 1
                }
            }
            else -> {
                append(ch)
                i++
            }
        }
    }
}

@Composable
fun MarkdownText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 15.5.sp,
    isUserBubble: Boolean = false,
) {
    val blocks = remember(text) { parseMarkdownBlocks(text) }
    val codeColor = if (isUserBubble) color else MaterialTheme.colorScheme.tertiary
    val codeBgColor = if (isUserBubble) {
        Color.Black.copy(alpha = 0.18f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.75f)
    }
    val linkColor = if (isUserBubble) Color.White else MaterialTheme.colorScheme.secondary
    val lineHeight = (fontSize.value * 1.48f).sp

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> Text(
                    text = inlineMarkdown(block.inner, codeColor, codeBgColor, linkColor),
                    color = color,
                    fontSize = when (block.level) {
                        1 -> (fontSize.value + 5f).sp
                        2 -> (fontSize.value + 3f).sp
                        3 -> (fontSize.value + 1.5f).sp
                        else -> fontSize
                    },
                    lineHeight = when (block.level) {
                        1 -> (fontSize.value + 11f).sp
                        2 -> (fontSize.value + 8f).sp
                        else -> lineHeight
                    },
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 2.dp),
                )

                is MarkdownBlock.Paragraph -> Text(
                    text = inlineMarkdown(block.inner, codeColor, codeBgColor, linkColor),
                    color = color,
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                )

                is MarkdownBlock.Quote -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(vertical = 2.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .clip(StuffRadii.smallShape)
                            .background(
                                if (isUserBubble) color.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            ),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = inlineMarkdown(block.inner, codeColor, codeBgColor, linkColor),
                        color = color.copy(alpha = 0.88f),
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        fontStyle = FontStyle.Italic,
                    )
                }

                is MarkdownBlock.Bullets -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    block.items.forEach { item ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = "•",
                                color = if (isUserBubble) color.copy(alpha = 0.85f) else MaterialTheme.colorScheme.primary,
                                fontSize = fontSize,
                                lineHeight = lineHeight,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(18.dp),
                            )
                            Text(
                                text = inlineMarkdown(item, codeColor, codeBgColor, linkColor),
                                color = color,
                                fontSize = fontSize,
                                lineHeight = lineHeight,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                is MarkdownBlock.Numbered -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    block.items.forEach { (num, item) ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = "$num.",
                                color = if (isUserBubble) color.copy(alpha = 0.85f) else MaterialTheme.colorScheme.primary,
                                fontSize = (fontSize.value - 0.5f).sp,
                                lineHeight = lineHeight,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.width(24.dp),
                            )
                            Text(
                                text = inlineMarkdown(item, codeColor, codeBgColor, linkColor),
                                color = color,
                                fontSize = fontSize,
                                lineHeight = lineHeight,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                is MarkdownBlock.Code -> CodeBlockCard(
                    language = block.language,
                    code = block.body,
                    fontSize = (fontSize.value - 1.5f).sp,
                )

                MarkdownBlock.Rule -> HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                )
            }
        }
    }
}

@Composable
private fun CodeBlockCard(
    language: String,
    code: String,
    fontSize: TextUnit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(value = false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600.milliseconds)
            copied = false
        }
    }

    val containerBg = MaterialTheme.colorScheme.surfaceContainerLowest
    val headerBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(StuffRadii.mediumShape)
            .border(1.dp, borderColor, StuffRadii.mediumShape)
            .background(containerBg),
    ) {
        // Header bar with language badge + copy button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerBg)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = language.ifEmpty { "code" }.lowercase(),
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .clip(StuffRadii.smallShape)
                    .clickable {
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Code", code)))
                        }
                        copied = true
                    }
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = "Copy code",
                    tint = if (copied) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = if (copied) "Copied" else "Copy",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (copied) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Horizontally scrollable code body so lines don't ugly-wrap
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                text = code,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = fontSize,
                lineHeight = (fontSize.value * 1.45f).sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}
