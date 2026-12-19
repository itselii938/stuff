package com.eli.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.eli.notes.MarkdownBlock
import com.eli.notes.MarkdownInline
import com.eli.notes.MarkdownParser
import com.eli.notes.data.DrawingStroke

@Composable
fun MarkdownPreview(
    markdown: String,
    onToggleChecklist: (lineIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
    strokes: List<DrawingStroke> = emptyList(),
    onLinkClick: ((String) -> Unit)? = null,
    emptyPlaceholder: String = "Nothing to preview"
) {
    val blocks = remember(markdown) { MarkdownParser.parse(markdown) }
    val uriHandler = LocalUriHandler.current
    val handleLink: (String) -> Unit = remember(uriHandler, onLinkClick) {
        { url ->
            if (MarkdownParser.isSafeLinkUri(url)) {
                if (onLinkClick != null) {
                    onLinkClick(url)
                } else {
                    runCatching { uriHandler.openUri(url) }
                }
            }
        }
    }

    if (blocks.isEmpty() && strokes.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp)
                .testTag("markdown_preview"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = emptyPlaceholder,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val scrollState = rememberScrollState()
    Box(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .testTag("markdown_preview")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            blocks.forEach { block ->
                RenderMarkdownBlock(
                    block = block,
                    onToggleChecklist = onToggleChecklist,
                    onSafeLinkClick = handleLink
                )
            }
            if (strokes.isNotEmpty()) {
                val maxStrokeY = (strokes.maxOfOrNull { s -> s.points.maxOfOrNull { it.y } ?: 0f } ?: 0f)
                Spacer(modifier = Modifier.height((maxStrokeY + 48f).dp))
            }
        }
        if (strokes.isNotEmpty()) {
            ReadOnlyMarkupOverlay(
                strokes = strokes,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}

@Composable
private fun RenderMarkdownBlock(
    block: MarkdownBlock,
    onToggleChecklist: (Int) -> Unit,
    onSafeLinkClick: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    when (block) {
        is MarkdownBlock.Heading -> {
            val style = when (block.level) {
                1 -> MaterialTheme.typography.headlineLarge
                2 -> MaterialTheme.typography.headlineSmall
                3 -> MaterialTheme.typography.titleLarge
                4 -> MaterialTheme.typography.titleMedium
                5 -> MaterialTheme.typography.titleSmall
                else -> MaterialTheme.typography.labelLarge
            }
            val color = if (block.level == 6) colorScheme.onSurfaceVariant else LocalContentColor.current
            val annotated = remember(block.inlines, colorScheme) {
                buildMarkdownAnnotatedString(block.inlines, colorScheme, onSafeLinkClick)
            }
            Text(
                text = annotated,
                style = style.copy(fontWeight = FontWeight.SemiBold),
                color = color,
                modifier = Modifier.padding(top = if (block.level <= 2) 6.dp else 2.dp)
            )
        }

        is MarkdownBlock.Paragraph -> {
            val annotated = remember(block.inlines, colorScheme) {
                buildMarkdownAnnotatedString(block.inlines, colorScheme, onSafeLinkClick)
            }
            Text(
                text = annotated,
                style = MaterialTheme.typography.bodyLarge
            )
        }

        is MarkdownBlock.CodeBlock -> {
            Surface(
                color = colorScheme.surfaceContainerHighest,
                shape = com.yilai.stuff.core.StuffRadii.smallShape,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (!block.language.isNullOrBlank()) {
                        Text(
                            text = block.language,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.primary,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                    Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        Text(
                            text = block.code,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            color = colorScheme.onSurface,
                            softWrap = false
                        )
                    }
                }
            }
        }

        is MarkdownBlock.Blockquote -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .fillMaxHeight()
                        .background(
                            color = colorScheme.primary.copy(alpha = 0.6f),
                            shape = com.yilai.stuff.core.StuffRadii.smallShape
                        )
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CompositionLocalProvider(LocalContentColor provides colorScheme.onSurfaceVariant) {
                        block.blocks.forEach { inner ->
                            RenderMarkdownBlock(
                                block = inner,
                                onToggleChecklist = onToggleChecklist,
                                onSafeLinkClick = onSafeLinkClick
                            )
                        }
                    }
                }
            }
        }

        is MarkdownBlock.BulletList -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                block.items.forEach { item ->
                    val annotated = remember(item.inlines, colorScheme) {
                        buildMarkdownAnnotatedString(item.inlines, colorScheme, onSafeLinkClick)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (item.indentLevel * 16).dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = if (item.indentLevel % 2 == 0) "•" else "◦",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = annotated,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        is MarkdownBlock.OrderedList -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                block.items.forEach { item ->
                    val annotated = remember(item.inlines, colorScheme) {
                        buildMarkdownAnnotatedString(item.inlines, colorScheme, onSafeLinkClick)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (item.indentLevel * 16).dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "${item.number}.",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = annotated,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        is MarkdownBlock.ChecklistGroup -> {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                block.items.forEach { item ->
                    val annotated = remember(item.inlines, colorScheme) {
                        buildMarkdownAnnotatedString(item.inlines, colorScheme, onSafeLinkClick)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (item.indentLevel * 20).dp)
                            .clickable { onToggleChecklist(item.lineIndex) }
                            .testTag("checklist_row_${item.lineIndex}")
                    ) {
                        Checkbox(
                            checked = item.isChecked,
                            onCheckedChange = { onToggleChecklist(item.lineIndex) },
                            modifier = Modifier.testTag("checklist_checkbox_${item.lineIndex}")
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = annotated,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                textDecoration = if (item.isChecked) TextDecoration.LineThrough else null
                            ),
                            color = if (item.isChecked) {
                                colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            } else {
                                LocalContentColor.current
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        is MarkdownBlock.HorizontalRule -> {
            HorizontalDivider(
                color = colorScheme.outlineVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
    }
}

private fun buildMarkdownAnnotatedString(
    inlines: List<MarkdownInline>,
    colorScheme: ColorScheme,
    onSafeLinkClick: (String) -> Unit
): AnnotatedString = buildAnnotatedString {
    fun appendInlines(nodes: List<MarkdownInline>) {
        for (node in nodes) {
            when (node) {
                is MarkdownInline.Text -> append(node.text)
                is MarkdownInline.Bold -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        appendInlines(node.children)
                    }
                }
                is MarkdownInline.Italic -> {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        appendInlines(node.children)
                    }
                }
                is MarkdownInline.Code -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = colorScheme.surfaceVariant,
                            color = colorScheme.onSurfaceVariant
                        )
                    ) {
                        append(node.code)
                    }
                }
                is MarkdownInline.Link -> {
                    if (MarkdownParser.isSafeLinkUri(node.url)) {
                        pushLink(
                            LinkAnnotation.Url(
                                url = node.url,
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = colorScheme.primary,
                                        textDecoration = TextDecoration.Underline
                                    )
                                ),
                                linkInteractionListener = { link ->
                                    (link as? LinkAnnotation.Url)?.url?.let(onSafeLinkClick)
                                }
                            )
                        )
                        appendInlines(node.label)
                        pop()
                    } else {
                        appendInlines(node.label)
                    }
                }
            }
        }
    }
    appendInlines(inlines)
}
