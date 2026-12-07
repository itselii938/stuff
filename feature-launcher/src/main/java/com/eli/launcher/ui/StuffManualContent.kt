package com.eli.launcher.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The manual is markdown shipped as an asset, so editing
 * `feature-launcher/src/main/assets/stuff-manual.md` and rebuilding is the whole workflow.
 * The renderer deliberately understands only headings, bullets, numbered steps, rules and
 * paragraphs: that is all a manual needs, and a bigger parser would rot.
 */
internal fun readStuffManual(context: Context): String = runCatching {
    context.assets.open("stuff-manual.md").bufferedReader().use { it.readText() }
}.getOrElse {
    "# Stuff manual\n\nThe manual is missing from this build."
}

private sealed interface ManualBlock {
    data class Heading(val level: Int, val text: String) : ManualBlock
    data class Bullet(val text: String) : ManualBlock
    data class Step(val number: String, val text: String) : ManualBlock
    data class Paragraph(val text: String) : ManualBlock
    data object Rule : ManualBlock
}

private val numberedPattern = Regex("^(\\d+)[.)]\\s+(.*)$")

private fun cleanInline(raw: String): String = raw
    .replace("**", "")
    .replace("__", "")
    .replace(Regex("`([^`]*)`"), "$1")
    .replace(Regex("\\[([^\\]]*)]\\(([^)]*)\\)"), "$1")
    .trim()

private fun parseManual(markdown: String): List<ManualBlock> {
    val blocks = mutableListOf<ManualBlock>()
    val paragraph = StringBuilder()

    fun flushParagraph() {
        val text = paragraph.toString().trim()
        if (text.isNotEmpty()) blocks += ManualBlock.Paragraph(cleanInline(text))
        paragraph.clear()
    }

    markdown.lines().forEach { rawLine ->
        val line = rawLine.trimEnd()
        val trimmed = line.trim()
        when {
            trimmed.isEmpty() -> flushParagraph()
            trimmed == "---" || trimmed == "***" -> {
                flushParagraph()
                blocks += ManualBlock.Rule
            }
            trimmed.startsWith("### ") -> {
                flushParagraph()
                blocks += ManualBlock.Heading(3, cleanInline(trimmed.removePrefix("### ")))
            }
            trimmed.startsWith("## ") -> {
                flushParagraph()
                blocks += ManualBlock.Heading(2, cleanInline(trimmed.removePrefix("## ")))
            }
            trimmed.startsWith("# ") -> {
                flushParagraph()
                blocks += ManualBlock.Heading(1, cleanInline(trimmed.removePrefix("# ")))
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                flushParagraph()
                blocks += ManualBlock.Bullet(cleanInline(trimmed.drop(2)))
            }
            numberedPattern.matches(trimmed) -> {
                flushParagraph()
                val match = numberedPattern.find(trimmed)!!
                blocks += ManualBlock.Step(match.groupValues[1], cleanInline(match.groupValues[2]))
            }
            else -> {
                if (paragraph.isNotEmpty()) paragraph.append(' ')
                paragraph.append(trimmed)
            }
        }
    }
    flushParagraph()
    return blocks
}

@Composable
internal fun StuffManualContent(
    contentPadding: PaddingValues,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val blocks = remember { parseManual(readStuffManual(context)) }

    BackHandler { onClose() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        item(key = "manual-header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onClose() }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to About",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "About Stuff",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item(key = "manual-spacer") { Spacer(Modifier.height(4.dp)) }

        itemsIndexed(
            items = blocks,
            key = { index, _ -> "manual-$index" }
        ) { _, block ->
            when (block) {
                is ManualBlock.Heading -> Text(
                    text = block.text,
                    fontSize = when (block.level) {
                        1 -> 24.sp
                        2 -> 18.sp
                        else -> 15.sp
                    },
                    lineHeight = when (block.level) {
                        1 -> 30.sp
                        2 -> 24.sp
                        else -> 21.sp
                    },
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(
                        top = if (block.level == 1) 6.dp else 14.dp,
                        bottom = 2.dp
                    )
                )

                is ManualBlock.Paragraph -> Text(
                    text = block.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
                )

                is ManualBlock.Bullet -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "•",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = block.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
                    )
                }

                is ManualBlock.Step -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${block.number}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(20.dp)
                    )
                    Text(
                        text = block.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
                    )
                }

                ManualBlock.Rule -> HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                )
            }
        }

        item(key = "manual-footer") { Spacer(Modifier.height(28.dp)) }
    }
}

/** The tile that sits above the details section in About. */
@Composable
internal fun StuffManualTile(onOpen: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable { onOpen() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Stuff manual",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "How every part of Stuff works",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}
