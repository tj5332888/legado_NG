package io.legado.app.help.book

import io.legado.app.data.entities.BookChapter
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = io.legado.app.ui.design.theme.InterfaceFontTestApplication::class)
class BookDurChapterRestoreTest {

    private fun chapterList(count: Int): ArrayList<BookChapter> =
        ArrayList((1..count).map {
            BookChapter(bookUrl = "https://t/", url = "u$it", title = "第${it}章 标题内容$it", index = it - 1)
        })

    @Test
    fun zeroNumberChapterWithUnmatchedTitleFallsBackToOldIndex() {
        val list = chapterList(100)
        // 旧目录在第 50 章读到了编号为 0 的章（第0章，常见于楔子/序章编号），新目录已没有匹配标题
        val result = BookHelp.getDurChapter(50, "第0章 独特楔子明月清风", list, 100)
        assertEquals("第0章 标题不匹配时必须回退原索引 50，而不是因 newNum 初值 0 碰巧相等返回任意 newIndex",
            50, result)
    }

    @Test
    fun unchangedListRestoresExactPositionGuard() {
        val list = chapterList(100)
        assertEquals(50, BookHelp.getDurChapter(50, list[50].title, list, 100))
        assertEquals(99, BookHelp.getDurChapter(99, list[99].title, list, 100))
    }

    @Test
    fun nonNumberedChapterWithUnmatchedTitleFallsBackGuard() {
        val list = chapterList(100)
        // 无编号章节（stringToInt 返回 -1）在未匹配时原本就回退原索引，作为一致性守卫
        assertEquals(50, BookHelp.getDurChapter(50, "序章", list, 100))
    }
}
