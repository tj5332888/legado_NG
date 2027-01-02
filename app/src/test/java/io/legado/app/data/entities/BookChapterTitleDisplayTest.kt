package io.legado.app.data.entities

import org.junit.Assert.assertEquals
import org.junit.Test

class BookChapterTitleDisplayTest {

    private fun display(title: String): String =
        BookChapter(title = title).getDisplayTitle(replaceRules = null, useReplace = false, chineseConvert = false)

    @Test
    fun displayTitleTrimsLeadingTrailingWhitespaceAndLineBreaks() {
        assertEquals("第一章　标题", display("  \n第一章　标题\t \n"))
        assertEquals("第一章 标题", display("\u3000第一章 标题\u3000"))
        assertEquals("", display("　  \n"))
    }

    @Test
    fun normalTitlesStayUnchanged() {
        assertEquals("第一章 雪夜来袭", display("第一章 雪夜来袭"))
        assertEquals("楔子", display("楔子"))
    }
}
