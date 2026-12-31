package io.legado.app.ui.book.read.page.entities

import io.legado.app.data.entities.BookChapter
import io.legado.app.model.webBook.computeTocLastCheckCount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class ReadAloudAndTocUpdateTest {

    @Test
    fun findLineIndexMatchesRealBoundariesAndRejectsOutOfRange() {
        val starts = listOf(0, 3, 5, 7)
        val lookup = { i: Int -> starts[i] }
        assertEquals(-1, findReadAloudLineIndex(4, 10, -1, lookup))
        assertEquals(-1, findReadAloudLineIndex(4, 10, 10, lookup))
        assertEquals(-1, findReadAloudLineIndex(0, 10, 0) { 0 })
        assertEquals(0, findReadAloudLineIndex(4, 10, 0, lookup))
        assertEquals(0, findReadAloudLineIndex(4, 10, 2, lookup))
        assertEquals(1, findReadAloudLineIndex(4, 10, 3, lookup))
        assertEquals(2, findReadAloudLineIndex(4, 10, 5, lookup))
        assertEquals(2, findReadAloudLineIndex(4, 10, 6, lookup))
        assertEquals(3, findReadAloudLineIndex(4, 10, 9, lookup))
    }

    @Test
    fun upPageAloudSpanUsesActualLineOffsetsNotTextLengthSum() {
        // 实际排版 stringBuilder 文本：两个独立成段的图片各追加 " \n"，textLine.text 为 "" 且 isParagraphEnd=true
        val sb = "ab\n \n \ncd\n"
        val page = TextPage(index = 0, text = sb, title = "标题")
        fun line(text: String, pagePos: Int, paraEnd: Boolean) = TextLine(
            text = text,
            chapterPosition = 100 + pagePos,
            pagePosition = pagePos,
            isParagraphEnd = paraEnd,
        )
        page.addLine(line("ab", 0, true))     // para 1 占偏移 0..3
        page.addLine(line("", 3, true))       // 图片段1 占偏移 3..5（" \n"）
        page.addLine(line("", 5, true))       // 图片段2 占偏移 5..7（" \n"）
        page.addLine(line("cd", 7, true))     // para 4 占偏移 7..10

        // 偏移 6 落在图片段2 的换行处，必须标记图片段2，而不是旧算法把后续段落起点算成 5 后误标到 "cd" 段
        page.upPageAloudSpan(6)
        assertEquals(listOf(false, false, true, false), page.lines.map { it.isReadAloud })

        // 偏移 7 才是 "cd" 段真实起点
        page.upPageAloudSpan(7)
        assertEquals(listOf(false, false, false, true), page.lines.map { it.isReadAloud })

        // 越界位置只清空不高亮任何行，空行表也不崩
        page.upPageAloudSpan(-1)
        assertFalse(page.lines.any { it.isReadAloud })
        val emptyPage = TextPage(index = 1, text = "", title = "")
        emptyPage.upPageAloudSpan(0)
        assertFalse(emptyPage.hasReadAloudSpan)
    }

    @Test
    fun computeTocLastCheckCountHandlesGrowthAndEqualLengthUrlSwap() {
        fun ch(url: String, vol: Boolean = false) = BookChapter(url = url, title = "t", isVolume = vol)
        val prev = listOf(ch("u1"), ch("u2"), ch("u3"))

        // 正常增加 3 -> 5
        val growth = computeTocLastCheckCount(3, 0, listOf(ch("u1"), ch("u2"), ch("u3"), ch("u4"), ch("u5")), prev)
        assertEquals(2 to true, growth)

        // 等长全部换 URL（3 -> 3 但 URL 全新）：原先漏报为 0
        val swapped = computeTocLastCheckCount(3, 0, listOf(ch("n1"), ch("n2"), ch("n3")), prev)
        assertEquals(3 to true, swapped)

        // 部分换 URL（只换 1 个，其余仍在旧集合）也算更新
        val partial = computeTocLastCheckCount(3, 0, listOf(ch("u1"), ch("u2"), ch("u3-new")), prev)
        assertEquals(1 to true, partial)

        // 等长但 URL 未变：不虚报更新
        val unchanged = computeTocLastCheckCount(3, 0, listOf(ch("u3"), ch("u1"), ch("u2")), prev)
        assertEquals(0 to false, unchanged)

        // 已有未读更新计数时保持原值不覆盖
        val keepExisting = computeTocLastCheckCount(3, 2, listOf(ch("n1"), ch("n2"), ch("n3")), prev)
        assertEquals(2 to false, keepExisting)

        // 首次入库无旧章节数据时不按换 URL 误报
        val noPrev = computeTocLastCheckCount(3, 0, listOf(ch("u1"), ch("u2"), ch("u3")), emptyList())
        assertEquals(0 to false, noPrev)

        // 卷名不计入正文 URL 比对
        val volMixed = computeTocLastCheckCount(2, 0, listOf(ch("卷一", true), ch("u1"), ch("n2")), listOf(ch("卷一", true), ch("u1"), ch("u2")))
        assertEquals(1 to true, volMixed)
        assertTrue(computeTocLastCheckCount(5, 0, listOf(ch("u1")), prev).first == 0)
    }
}
