package com.sikorokoro44.cloudopencode

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.sikorokoro44.cloudopencode.ui.MdPart
import com.sikorokoro44.cloudopencode.ui.highlightCode
import com.sikorokoro44.cloudopencode.ui.parseMarkdown
import com.sikorokoro44.cloudopencode.ui.renderInline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMarkdownTest {
    @Test
    fun markdownParsesHeadingsBulletsQuotesAndCode() {
        val parts = parseMarkdown(
            """
            # Title
            - first
            > quoted
            ```kotlin
            val answer = 42
            ```
            """.trimIndent(),
        )
        assertEquals(4, parts.size)
        assertEquals(MdPart.Heading(1, "Title"), parts[0])
        assertEquals(MdPart.Bullet("first"), parts[1])
        assertEquals(MdPart.Quote("quoted"), parts[2])
        assertEquals(MdPart.Code("kotlin", "val answer = 42"), parts[3])
    }

    @Test
    fun inlineFormattingProducesStyledSpans() {
        val text = renderInline("**bold** and `code` and *italic* and [link](https://example.com)")
        assertEquals("bold and code and italic and link (https://example.com)", text.text)
        assertTrue(text.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertTrue(text.spanStyles.any { it.item.fontFamily == FontFamily.Monospace })
        assertTrue(text.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
    }

    @Test
    fun codeHighlightingPreservesTheSourceText() {
        val source = "val answer = 42 // the answer"
        val highlighted = highlightCode(source)
        assertEquals(source, highlighted.text)
        assertTrue(highlighted.spanStyles.isNotEmpty())
    }
}
