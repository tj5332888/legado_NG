package io.legado.app.help.tts

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadAloudTextRangeBoundsTest {

    private class FakePages(private val pages: List<String>) : ReadAloudPageText {
        override val size: Int get() = pages.size
        override val paragraphs: List<ReadAloudParagraph> get() = emptyList()
        override fun textAt(index: Int): String {
            if (index !in pages.indices) throw IndexOutOfBoundsException("bad page $index")
            return pages[index]
        }
    }

    @Test
    fun startPosOutOfBoundsClampedWithoutThrowing() {
        val pages = FakePages(listOf("abcdef", "ghijkl"))
        assertEquals("", pages.readTextRange(pageIndex = 0, pageSplit = false, startPos = 999))
        assertEquals("abcdef\nghijkl\n", pages.readTextRange(pageIndex = 0, pageSplit = true, startPos = -10))
        // 空拼接区间 + 非零 startPos 也不崩
        assertEquals("", pages.readTextRange(pageIndex = 5, pageSplit = false, startPos = 20))
    }

    @Test
    fun negativeOrOutOfRangePageIndexClampedSafely() {
        val pages = FakePages(listOf("abc", "def"))
        assertEquals("abc", pages.readTextRange(pageIndex = -3, pageSplit = false, startPos = 0, pageEndIndex = 0))
        assertEquals("", pages.readTextRange(pageIndex = 99, pageSplit = false, startPos = 0, pageEndIndex = 1))
    }

    @Test
    fun normalRangeAndPlaceholderReplacementGuardUnchanged() {
        val pages = FakePages(listOf("第一袮行", "第二行"))
        // pageSplit=true 且占位符替换为空格后拼接换行，从偏移 3（行字处）起读
        val r = pages.readTextRange(pageIndex = 0, pageSplit = true, startPos = 3, pageEndIndex = 1)
        assertEquals("行\n第二行\n", r)
    }
}
