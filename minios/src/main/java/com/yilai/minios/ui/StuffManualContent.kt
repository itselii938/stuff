package com.yilai.minios.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * The manual is markdown shipped as an asset (`minios/src/main/assets/stuff-manual.md`).
 * Supports headings with optional `{#slug}` anchors, bullets, numbered steps, rules,
 * paragraphs, in-manual search, and `stuff://settings/<SECTION>` deep links.
 */
internal fun readStuffManual(context: Context): String = runCatching {
    context.assets.open("stuff-manual.md").bufferedReader().use { it.readText() }
}.getOrElse {
    "# Stuff manual\n\nThe manual is missing from this build."
}

internal data class ManualDeepLink(val label: String, val target: String)

internal sealed interface ManualBlock {
    val sectionAnchor: String?
    val searchableText: String

    data class Heading(
        val level: Int,
        val text: String,
        val anchor: String?,
        override val sectionAnchor: String?,
    ) : ManualBlock {
        override val searchableText: String get() = text
    }

    data class Bullet(
        val text: String,
        override val sectionAnchor: String?,
    ) : ManualBlock {
        override val searchableText: String get() = text
    }

    data class Step(
        val number: String,
        val text: String,
        override val sectionAnchor: String?,
    ) : ManualBlock {
        override val searchableText: String get() = text
    }

    data class Paragraph(
        val text: String,
        val links: List<ManualDeepLink>,
        override val sectionAnchor: String?,
    ) : ManualBlock {
        override val searchableText: String get() = text
    }

    data class Rule(override val sectionAnchor: String?) : ManualBlock {
        override val searchableText: String get() = ""
    }
}

private val numberedPattern = Regex("^(\\d+)[.)]\\s+(.*)$")
private val anchorSuffixPattern = Regex("\\s*\\{#([a-z0-9_-]+)\\}\\s*$")
private val linkPattern = Regex("\\[([^\\]]+)\\]\\(([^)]+)\\)")

private fun cleanInline(raw: String): String = raw
    .replace("**", "")
    .replace("__", "")
    .replace(Regex("`([^`]*)`"), "$1")
    .replace(linkPattern, "$1")
    .trim()

private fun extractStuffLinks(raw: String): List<ManualDeepLink> =
    linkPattern.findAll(raw)
        .mapNotNull { match ->
            val label = match.groupValues[1].trim()
            val url = match.groupValues[2].trim()
            if (url.startsWith("stuff://")) ManualDeepLink(label, url) else null
        }
        .toList()

internal fun parseManual(markdown: String): List<ManualBlock> {
    val blocks = mutableListOf<ManualBlock>()
    val paragraph = StringBuilder()
    var currentSectionAnchor: String? = null

    fun flushParagraph() {
        val raw = paragraph.toString().trim()
        if (raw.isNotEmpty()) {
            blocks += ManualBlock.Paragraph(
                text = cleanInline(raw),
                links = extractStuffLinks(raw),
                sectionAnchor = currentSectionAnchor
            )
        }
        paragraph.clear()
    }

    markdown.lines().forEach { rawLine ->
        val trimmed = rawLine.trim()
        when {
            trimmed.isEmpty() -> flushParagraph()
            trimmed == "---" || trimmed == "***" -> {
                flushParagraph()
                blocks += ManualBlock.Rule(currentSectionAnchor)
            }
            trimmed.startsWith("### ") -> {
                flushParagraph()
                val rawTitle = trimmed.removePrefix("### ")
                val anchor = anchorSuffixPattern.find(rawTitle)?.groupValues?.get(1)
                val title = cleanInline(rawTitle.replace(anchorSuffixPattern, ""))
                blocks += ManualBlock.Heading(3, title, anchor, currentSectionAnchor)
            }
            trimmed.startsWith("## ") -> {
                flushParagraph()
                val rawTitle = trimmed.removePrefix("## ")
                val anchor = anchorSuffixPattern.find(rawTitle)?.groupValues?.get(1)
                currentSectionAnchor = anchor
                val title = cleanInline(rawTitle.replace(anchorSuffixPattern, ""))
                blocks += ManualBlock.Heading(2, title, anchor, currentSectionAnchor)
            }
            trimmed.startsWith("# ") -> {
                flushParagraph()
                val rawTitle = trimmed.removePrefix("# ")
                val anchor = anchorSuffixPattern.find(rawTitle)?.groupValues?.get(1)
                val title = cleanInline(rawTitle.replace(anchorSuffixPattern, ""))
                blocks += ManualBlock.Heading(1, title, anchor, null)
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                flushParagraph()
                blocks += ManualBlock.Bullet(cleanInline(trimmed.drop(2)), currentSectionAnchor)
            }
            numberedPattern.matches(trimmed) -> {
                flushParagraph()
                val match = numberedPattern.find(trimmed)!!
                blocks += ManualBlock.Step(match.groupValues[1], cleanInline(match.groupValues[2]), currentSectionAnchor)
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

internal fun filterManualBlocks(blocks: List<ManualBlock>, query: String): List<ManualBlock> {
    val q = query.trim()
    if (q.isBlank()) return blocks
    val matchingAnchors = blocks
        .filter { it.searchableText.contains(q, ignoreCase = true) }
        .mapNotNull { it.sectionAnchor }
        .toSet()
    return blocks.filter { block ->
        when {
            block is ManualBlock.Heading && block.level == 1 -> true
            block.sectionAnchor != null && block.sectionAnchor in matchingAnchors ->
                block is ManualBlock.Heading || block.searchableText.contains(q, ignoreCase = true)
            else -> block.searchableText.contains(q, ignoreCase = true)
        }
    }
}

@Composable
internal fun StuffManualContent(
    contentPadding: PaddingValues,
    initialAnchor: String? = null,
    onDeepLink: (String) -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val allBlocks = remember { parseManual(readStuffManual(context)) }
    val sections = remember(allBlocks) {
        allBlocks.filterIsInstance<ManualBlock.Heading>()
            .filter { it.level == 2 && !it.anchor.isNullOrBlank() }
    }
    var searchQuery by remember { mutableStateOf("") }
    val visibleBlocks = remember(allBlocks, searchQuery) {
        filterManualBlocks(allBlocks, searchQuery)
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(initialAnchor, allBlocks) {
        if (!initialAnchor.isNullOrBlank()) {
            searchQuery = ""
            val idx = allBlocks.indexOfFirst { it is ManualBlock.Heading && it.anchor == initialAnchor }
            if (idx >= 0) {
                // Header item + search bar + chips row = +3
                listState.scrollToItem(idx + 3)
            }
        }
    }

    BackHandler { onClose() }

    LazyColumn(
        state = listState,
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

        item(key = "manual-search") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search manual",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(22.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        item(key = "manual-sections") {
            if (searchQuery.isBlank() && sections.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sections.forEach { sec ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                val idx = visibleBlocks.indexOf(sec)
                                if (idx >= 0) {
                                    scope.launch { listState.animateScrollToItem(idx + 3) }
                                }
                            },
                            label = { Text(sec.text, fontSize = 12.sp) }
                        )
                    }
                }
            } else {
                Spacer(Modifier.height(4.dp))
            }
        }

        itemsIndexed(
            items = visibleBlocks,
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

                is ManualBlock.Paragraph -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = block.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
                    )
                    if (block.links.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            block.links.forEach { link ->
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    modifier = Modifier.clickable { onDeepLink(link.target) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "Open ${link.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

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

                is ManualBlock.Rule -> HorizontalDivider(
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
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}
