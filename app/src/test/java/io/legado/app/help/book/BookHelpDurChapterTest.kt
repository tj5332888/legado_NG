package io.legado.app.help.book

import io.legado.app.data.entities.BookChapter
import io.legado.app.receiver.NetworkReceiverTestApp
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
class BookHelpDurChapterTest {

    private fun chapter(title: String) = BookChapter(
        title = title,
        url = "u-$title-${title.hashCode()}",
        bookUrl = "https://book.test/b",
        index = 0,
    )

    @Test
    fun indexScalingFromOldToNewUsesNewOverOldRatio() {
        // 旧目录 400 章，读到索引 200（第201章）；新目录扩为 800 章且该章因前面插章移到了索引 400
        val newList = (0 until 800).map { i ->
            if (i == 400) chapter("第201章 风云再起") else chapter("番外故事$i")
        }
        val found = BookHelp.getDurChapter(
            oldDurChapterIndex = 200,
            oldDurChapterName = "第201章 风云再起",
            newChapterList = newList,
            oldChapterListSize = 400
        )
        // 正确比例 durIndex = 200*800/400 = 400，窗口 190..410 覆盖第 400 项；
        // 旧错误比例 durIndex = 200*400/800 = 100，窗口 90..210 完全漏掉第 400 项而回退返回 200
        assertEquals(400, found)
    }

    @Test
    fun boundaryAndDegenerateInputsSafe() {
        assertEquals(0, BookHelp.getDurChapter(0, "第1章", listOf(chapter("第1章")), 10))
        assertEquals(5, BookHelp.getDurChapter(5, "第6章", emptyList(), 10))
        val list = listOf(chapter("第一章"), chapter("第二章"), chapter("第三章"))
        assertEquals(2, BookHelp.getDurChapter(2, "第三章", list, 3))
        // 负数 oldChapterListSize 不除零不异常
        assertEquals(1, BookHelp.getDurChapter(1, "第二章", list, -1))
    }

    @Test
    fun nearbyExactTitleStillPreferredOverNumberAmbiguity() {
        val list = (0 until 30).map { chapter("第${it + 1}章 故事情节${it * 7}") }
        assertEquals(12, BookHelp.getDurChapter(10, "第13章 故事情节84", list, 30))
    }
}
