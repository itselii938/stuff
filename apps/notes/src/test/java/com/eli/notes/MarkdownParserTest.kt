package com.eli.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun parseHeadings_levels1To6_andTrailingHashesStripped() {
        val md = """
            # Heading 1
            ## Heading 2 ##
            ### Heading 3
            #### Heading 4
            ##### Heading 5
            ###### Heading 6
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertEquals(6, blocks.size)
        for (level in 1..6) {
            val h = blocks[level - 1] as MarkdownBlock.Heading
            assertEquals(level, h.level)
            assertEquals(listOf(MarkdownInline.Text("Heading $level")), h.inlines)
            assertEquals(level - 1, h.lineIndex)
        }
    }

    @Test
    fun parseHeadings_hashtagWithoutSpaceAndLevel7_stayParagraph() {
        val md = "#hashtag\n####### Seven hashes"
        val blocks = MarkdownParser.parse(md)
        assertEquals(1, blocks.size)
        assertTrue(blocks[0] is MarkdownBlock.Paragraph)
    }

    @Test
    fun parseCodeBlock_backtickAndTilde_withAndWithoutLanguage() {
        val md = """
            ```kotlin
            fun hello() = println("hi")
            # not a heading
            - [ ] not a checklist
            ```
            ~~~
            plain tilde block
            ~~~
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertEquals(2, blocks.size)

        val kotlinBlock = blocks[0] as MarkdownBlock.CodeBlock
        assertEquals("kotlin", kotlinBlock.language)
        assertTrue(kotlinBlock.isClosed)
        assertEquals(0, kotlinBlock.startLineIndex)
        assertEquals(4, kotlinBlock.endLineIndex)
        assertTrue(kotlinBlock.code.contains("- [ ] not a checklist"))

        val tildeBlock = blocks[1] as MarkdownBlock.CodeBlock
        assertNull(tildeBlock.language)
        assertTrue(tildeBlock.isClosed)
        assertEquals("plain tilde block", tildeBlock.code)
    }

    @Test
    fun parseCodeBlock_backtickInfoStringWithBacktick_staysParagraph() {
        val md = "```inline```"
        val blocks = MarkdownParser.parse(md)
        assertEquals(1, blocks.size)
        val p = blocks[0] as MarkdownBlock.Paragraph
        assertEquals(listOf(MarkdownInline.Code("inline")), p.inlines)
    }

    @Test
    fun parseCodeBlock_unclosedAtEof_gracefulIsClosedFalse() {
        val md = "```python\nprint(1)\nprint(2)"
        val blocks = MarkdownParser.parse(md)
        assertEquals(1, blocks.size)
        val cb = blocks[0] as MarkdownBlock.CodeBlock
        assertEquals("python", cb.language)
        assertFalse(cb.isClosed)
        assertEquals("print(1)\nprint(2)", cb.code)
    }

    @Test
    fun parseBlockquote_singleMultiAndNested_preservesInnerLineIndices() {
        val md = """
            Intro
            > Quote line 1
            > - [ ] Quoted task
            > > Nested quote
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertEquals(2, blocks.size)
        val quote = blocks[1] as MarkdownBlock.Blockquote
        assertEquals(1, quote.startLineIndex)
        assertEquals(3, quote.blocks.size)

        val p = quote.blocks[0] as MarkdownBlock.Paragraph
        assertEquals(1, p.startLineIndex)

        val cg = quote.blocks[1] as MarkdownBlock.ChecklistGroup
        assertEquals(1, cg.items.size)
        assertEquals(2, cg.items[0].lineIndex)
        assertFalse(cg.items[0].isChecked)

        val nested = quote.blocks[2] as MarkdownBlock.Blockquote
        assertEquals(3, nested.startLineIndex)
    }

    @Test
    fun parseBlockquote_deeplyNested25Levels_noStackOverflow() {
        val md = "> ".repeat(25) + "deep text"
        val blocks = MarkdownParser.parse(md)
        assertEquals(1, blocks.size)
        assertTrue(blocks[0] is MarkdownBlock.Blockquote)
    }

    @Test
    fun parseBulletAndOrderedLists_withIndentation() {
        val md = """
            - item A
              * nested B
            + item C

            1. first
              2. second
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertEquals(2, blocks.size)

        val bullets = blocks[0] as MarkdownBlock.BulletList
        assertEquals(3, bullets.items.size)
        assertEquals(0, bullets.items[0].indentLevel)
        assertEquals('-', bullets.items[0].marker)
        assertEquals(1, bullets.items[1].indentLevel)
        assertEquals('*', bullets.items[1].marker)
        assertEquals('+', bullets.items[2].marker)

        val ordered = blocks[1] as MarkdownBlock.OrderedList
        assertEquals(2, ordered.items.size)
        assertEquals(1, ordered.items[0].number)
        assertEquals(2, ordered.items[1].number)
        assertEquals(1, ordered.items[1].indentLevel)
    }

    @Test
    fun parseChecklist_markersAndIndentation_recordsExactZeroBasedLineIndex() {
        val md = """
            # Tasks
            - [ ] First
              * [x] Nested done
            + [X] Uppercase done
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertEquals(2, blocks.size)
        val group = blocks[1] as MarkdownBlock.ChecklistGroup
        assertEquals(3, group.items.size)

        assertFalse(group.items[0].isChecked)
        assertEquals(0, group.items[0].indentLevel)
        assertEquals(1, group.items[0].lineIndex)

        assertTrue(group.items[1].isChecked)
        assertEquals(1, group.items[1].indentLevel)
        assertEquals(2, group.items[1].lineIndex)

        assertTrue(group.items[2].isChecked)
        assertEquals('+', group.items[2].marker)
        assertEquals(3, group.items[2].lineIndex)
    }

    @Test
    fun parseHorizontalRules_dashesAsterisksUnderscores_notConfusedWithLists() {
        val md = """
            ---
            * * *
            ___
            - list item
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertEquals(4, blocks.size)
        assertTrue(blocks[0] is MarkdownBlock.HorizontalRule)
        assertTrue(blocks[1] is MarkdownBlock.HorizontalRule)
        assertTrue(blocks[2] is MarkdownBlock.HorizontalRule)
        assertTrue(blocks[3] is MarkdownBlock.BulletList)
    }

    @Test
    fun parseParagraphs_blankLinesSeparateBlocks_emptyInputReturnsEmpty() {
        assertTrue(MarkdownParser.parse("").isEmpty())
        val blocks = MarkdownParser.parse("Line 1\nLine 2\n\nSecond paragraph")
        assertEquals(2, blocks.size)
        val p1 = blocks[0] as MarkdownBlock.Paragraph
        assertEquals(listOf(MarkdownInline.Text("Line 1\nLine 2")), p1.inlines)
        assertEquals(0, p1.startLineIndex)
        val p2 = blocks[1] as MarkdownBlock.Paragraph
        assertEquals(3, p2.startLineIndex)
    }

    @Test
    fun parseInlines_boldAndItalic_asteriskAndUnderscore() {
        val inlines = MarkdownParser.parseInlines("**bold** __also__ *italic* _too_")
        assertEquals(
            listOf(
                MarkdownInline.Bold(listOf(MarkdownInline.Text("bold"))),
                MarkdownInline.Text(" "),
                MarkdownInline.Bold(listOf(MarkdownInline.Text("also"))),
                MarkdownInline.Text(" "),
                MarkdownInline.Italic(listOf(MarkdownInline.Text("italic"))),
                MarkdownInline.Text(" "),
                MarkdownInline.Italic(listOf(MarkdownInline.Text("too")))
            ),
            inlines
        )
    }

    @Test
    fun parseInlines_snakeCaseIdentifiers_notParsedAsItalic() {
        val inlines = MarkdownParser.parseInlines("use snake_case_identifier and my_var_name")
        assertEquals(
            listOf(MarkdownInline.Text("use snake_case_identifier and my_var_name")),
            inlines
        )
    }

    @Test
    fun parseInlines_boldItalicCombined_noLeftoverAsterisks() {
        val inlines = MarkdownParser.parseInlines("***both***")
        assertEquals(
            listOf(
                MarkdownInline.Bold(
                    listOf(MarkdownInline.Italic(listOf(MarkdownInline.Text("both"))))
                )
            ),
            inlines
        )
    }

    @Test
    fun parseInlines_inlineCodePrecedence_ignoresMarkersAndLinksInside() {
        val inlines = MarkdownParser.parseInlines("`**not bold** and [not](https://a.b)`")
        assertEquals(
            listOf(MarkdownInline.Code("**not bold** and [not](https://a.b)")),
            inlines
        )
    }

    @Test
    fun parseInlines_multiBacktickCodeSpan_preservesInnerBacktick() {
        val inlines = MarkdownParser.parseInlines("``code with ` inside``")
        assertEquals(listOf(MarkdownInline.Code("code with ` inside")), inlines)
    }

    @Test
    fun parseInlines_links_standardAndParensInUrl_andFormattedLabel() {
        val inlines = MarkdownParser.parseInlines(
            "[**Kotlin** wiki](https://en.wikipedia.org/wiki/Kotlin_(programming_language))"
        )
        assertEquals(
            listOf(
                MarkdownInline.Link(
                    label = listOf(
                        MarkdownInline.Bold(listOf(MarkdownInline.Text("Kotlin"))),
                        MarkdownInline.Text(" wiki")
                    ),
                    url = "https://en.wikipedia.org/wiki/Kotlin_(programming_language)"
                )
            ),
            inlines
        )
    }

    @Test
    fun parseInlines_malformedAndUnclosedSyntax_preservesAllCharsWithoutCrash() {
        val cases = listOf(
            "**unclosed",
            "__unclosed",
            "*unclosed",
            "_unclosed",
            "`unclosed",
            "[broken](",
            "[broken](https://a",
            "[]()",
            "****"
        )
        for (input in cases) {
            val parsed = MarkdownParser.parseInlines(input)
            assertEquals(input, flattenText(parsed))
        }
    }

    @Test
    fun isSafeLinkUri_allowsHttpHttpsMailtoTel() {
        assertTrue(MarkdownParser.isSafeLinkUri("https://example.com/path?a=1"))
        assertTrue(MarkdownParser.isSafeLinkUri("http://localhost:8080"))
        assertTrue(MarkdownParser.isSafeLinkUri("mailto:user@example.com"))
        assertTrue(MarkdownParser.isSafeLinkUri("tel:+15551234"))
    }

    @Test
    fun isSafeLinkUri_rejectsJavascriptDataFileContentIntentAndBlank() {
        val unsafe = listOf(
            "",
            "   ",
            "javascript:alert(1)",
            "JAVASCRIPT:alert(1)",
            "data:text/html,<script>",
            "file:///etc/passwd",
            "content://com.eli.notes/1",
            "intent://scan/#Intent",
            "https:///triple-slash",
            "example.com/no-scheme"
        )
        for (url in unsafe) {
            assertFalse("Expected unsafe: $url", MarkdownParser.isSafeLinkUri(url))
        }
    }

    @Test
    fun toggleChecklistAtLine_uncheckedToChecked_andCheckedToUnchecked_andUppercaseX() {
        val md = "- [ ] Buy milk\n- [x] Walk dog\n- [X] Read book"
        val step1 = MarkdownParser.toggleChecklistAtLine(md, 0)
        assertEquals("- [x] Buy milk\n- [x] Walk dog\n- [X] Read book", step1)

        val step2 = MarkdownParser.toggleChecklistAtLine(step1, 1)
        assertEquals("- [x] Buy milk\n- [ ] Walk dog\n- [X] Read book", step2)

        val step3 = MarkdownParser.toggleChecklistAtLine(step2, 2)
        assertEquals("- [x] Buy milk\n- [ ] Walk dog\n- [ ] Read book", step3)
    }

    @Test
    fun toggleChecklistAtLine_preservesLeadingIndentMarkerAndTrailingText() {
        val md = "    * [ ]   Nested task with **bold**  "
        val toggled = MarkdownParser.toggleChecklistAtLine(md, 0)
        assertEquals("    * [x]   Nested task with **bold**  ", toggled)
    }

    @Test
    fun toggleChecklistAtLine_emptyTaskText_togglesCleanly() {
        val md = "- [ ]"
        val toggled = MarkdownParser.toggleChecklistAtLine(md, 0)
        assertEquals("- [x]", toggled)
    }

    @Test
    fun toggleChecklistAtLine_insideBacktickOrTildeCodeFence_isNoOp() {
        val md = """
            ```md
            - [ ] Inside backtick fence
            ```
            ~~~
            - [ ] Inside tilde fence
            ~~~
            - [ ] Real task
        """.trimIndent()

        assertEquals(md, MarkdownParser.toggleChecklistAtLine(md, 0))
        assertEquals(md, MarkdownParser.toggleChecklistAtLine(md, 1))
        assertEquals(md, MarkdownParser.toggleChecklistAtLine(md, 2))
        assertEquals(md, MarkdownParser.toggleChecklistAtLine(md, 4))

        val toggledReal = MarkdownParser.toggleChecklistAtLine(md, 6)
        assertTrue(toggledReal.endsWith("- [x] Real task"))
    }

    @Test
    fun toggleChecklistAtLine_preservesCrLfAndLineCount() {
        val md = "# Title\r\n- [ ] One\r\n- [x] Two\r\n"
        val toggled = MarkdownParser.toggleChecklistAtLine(md, 1)
        assertEquals("# Title\r\n- [x] One\r\n- [x] Two\r\n", toggled)
    }

    @Test
    fun toggleChecklistAtLine_outOfBoundsOrNonChecklistLine_isNoOp() {
        val md = "# Title\nPlain text"
        assertEquals(md, MarkdownParser.toggleChecklistAtLine(md, -1))
        assertEquals(md, MarkdownParser.toggleChecklistAtLine(md, 5))
        assertEquals(md, MarkdownParser.toggleChecklistAtLine(md, 0))
        assertEquals(md, MarkdownParser.toggleChecklistAtLine(md, 1))
        assertEquals("", MarkdownParser.toggleChecklistAtLine("", 0))
    }

    @Test
    fun summarizeChecklists_mixedCheckedUncheckedAndNested_countsCorrectly() {
        val md = """
            - [ ] Open
              * [x] Done nested
            + [X] Done upper
            > - [ ] Quoted open
        """.trimIndent()
        val summary = MarkdownParser.summarizeChecklists(md)
        assertEquals(ChecklistSummary(checked = 2, total = 4), summary)
        assertTrue(summary.hasChecklists)
        assertEquals(0.5f, summary.progressFraction, 0.001f)
    }

    @Test
    fun summarizeChecklists_ignoresChecklistsInsideFencedCodeBlocks() {
        val md = """
            ```
            - [ ] Ignored 1
            - [x] Ignored 2
            ```
            - [x] Counted
        """.trimIndent()
        assertEquals(ChecklistSummary(checked = 1, total = 1), MarkdownParser.summarizeChecklists(md))
    }

    @Test
    fun summarizeChecklists_noChecklists_returnsZero() {
        val summary = MarkdownParser.summarizeChecklists("# Just text\n- bullet")
        assertEquals(ChecklistSummary(0, 0), summary)
        assertFalse(summary.hasChecklists)
        assertEquals(0f, summary.progressFraction, 0.001f)
    }

    @Test
    fun formatter_boldItalicCode_emptyAndSelectedAndUnwrap() {
        val emptyBold = MarkdownFormatter.apply("hello ", 6, 6, FormatAction.BOLD)
        assertEquals("hello ****", emptyBold.text)
        assertEquals(8, emptyBold.selectionStart)

        val wrapBold = MarkdownFormatter.apply("hello world", 6, 11, FormatAction.BOLD)
        assertEquals("hello **world**", wrapBold.text)
        assertEquals(8, wrapBold.selectionStart)
        assertEquals(13, wrapBold.selectionEnd)

        val unwrapBold = MarkdownFormatter.apply(wrapBold.text, wrapBold.selectionStart, wrapBold.selectionEnd, FormatAction.BOLD)
        assertEquals("hello world", unwrapBold.text)
        assertEquals(6, unwrapBold.selectionStart)
        assertEquals(11, unwrapBold.selectionEnd)

        val wrapItalic = MarkdownFormatter.apply("word", 0, 4, FormatAction.ITALIC)
        assertEquals("*word*", wrapItalic.text)

        val wrapCode = MarkdownFormatter.apply("code", 0, 4, FormatAction.CODE)
        assertEquals("`code`", wrapCode.text)
    }

    @Test
    fun formatter_headingsH1ToH3_insertReplaceAndToggleOff() {
        val h1 = MarkdownFormatter.apply("Title", 5, 5, FormatAction.H1)
        assertEquals("# Title", h1.text)

        val h2 = MarkdownFormatter.apply(h1.text, h1.selectionStart, h1.selectionEnd, FormatAction.H2)
        assertEquals("## Title", h2.text)

        val h3 = MarkdownFormatter.apply(h2.text, h2.selectionStart, h2.selectionEnd, FormatAction.H3)
        assertEquals("### Title", h3.text)

        val off = MarkdownFormatter.apply(h3.text, h3.selectionStart, h3.selectionEnd, FormatAction.H3)
        assertEquals("Title", off.text)
    }

    @Test
    fun formatter_checklist_insertConvertBulletAndToggleOff() {
        val added = MarkdownFormatter.apply("Task", 0, 4, FormatAction.CHECKLIST)
        assertEquals("- [ ] Task", added.text)

        val converted = MarkdownFormatter.apply("- Bullet", 0, 8, FormatAction.CHECKLIST)
        assertEquals("- [ ] Bullet", converted.text)

        val toggledOff = MarkdownFormatter.apply(added.text, added.selectionStart, added.selectionEnd, FormatAction.CHECKLIST)
        assertEquals("Task", toggledOff.text)
    }

    @Test
    fun formatter_quote_singleAndMultilineToggle() {
        val quoted = MarkdownFormatter.apply("Line 1\nLine 2", 0, 13, FormatAction.QUOTE)
        assertEquals("> Line 1\n> Line 2", quoted.text)

        val unquoted = MarkdownFormatter.apply(quoted.text, quoted.selectionStart, quoted.selectionEnd, FormatAction.QUOTE)
        assertEquals("Line 1\nLine 2", unquoted.text)
    }

    @Test
    fun formatter_link_emptySelectedLabelAndSelectedUrl() {
        val empty = MarkdownFormatter.apply("", 0, 0, FormatAction.LINK)
        assertEquals("[text](https://)", empty.text)
        assertEquals(1, empty.selectionStart)
        assertEquals(5, empty.selectionEnd)

        val label = MarkdownFormatter.apply("Docs", 0, 4, FormatAction.LINK)
        assertEquals("[Docs](https://)", label.text)
        assertEquals(7, label.selectionStart)
        assertEquals(15, label.selectionEnd)

        val url = MarkdownFormatter.apply("https://kotlinlang.org", 0, 22, FormatAction.LINK)
        assertEquals("[link](https://kotlinlang.org)", url.text)
        assertEquals(1, url.selectionStart)
        assertEquals(5, url.selectionEnd)
    }

    @Test
    fun parse_adversarialUnclosedMarkers2000Chars_completesFastWithoutHang() {
        val adversarial = "**a *b _c `[d]( ".repeat(125)
        val startNs = System.nanoTime()
        val blocks = MarkdownParser.parse(adversarial)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        assertTrue(blocks.isNotEmpty())
        assertTrue("Took too long: ${elapsedMs}ms", elapsedMs < 1500L)
    }

    private fun flattenText(inlines: List<MarkdownInline>): String = buildString {
        for (node in inlines) {
            when (node) {
                is MarkdownInline.Text -> append(node.text)
                is MarkdownInline.Bold -> append("**").append(flattenText(node.children)).append("**")
                is MarkdownInline.Italic -> append("*").append(flattenText(node.children)).append("*")
                is MarkdownInline.Code -> append("`").append(node.code).append("`")
                is MarkdownInline.Link -> append("[").append(flattenText(node.label)).append("](").append(node.url).append(")")
            }
        }
    }
}
