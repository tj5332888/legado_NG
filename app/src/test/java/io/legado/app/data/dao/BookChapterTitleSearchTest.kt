package io.legado.app.data.dao

import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class BookChapterTitleSearchTest {

    @Test
    fun titleSearchTreatsLikeWildcardsLiterallyAndTrimsQuery() {
        val bookUrl = "https://chapter-search.test/" + UUID.randomUUID()
        val book = Book(bookUrl = bookUrl, name = "目录搜索测试", origin = "https://chapter-search.test/source")
        appDb.bookDao.insert(book)
        try {
            val chapters = listOf(
                BookChapter(bookUrl = bookUrl, url = "/u-percent", title = "第1章 50%进度", index = 0),
                BookChapter(bookUrl = bookUrl, url = "/u-plain", title = "第2章 普通标题", index = 1),
                BookChapter(bookUrl = bookUrl, url = "/u-underscore", title = "第3章 a_b 标题", index = 2),
                BookChapter(bookUrl = bookUrl, url = "/u-x", title = "第4章 axb 标题", index = 3),
            )
            appDb.bookChapterDao.insert(*chapters.toTypedArray())

            val dao = appDb.bookChapterDao
            assertEquals(listOf("/u-percent"), dao.searchPage(bookUrl, "%", 0, 10).map { it.url })
            assertEquals(listOf("/u-underscore"), dao.searchPage(bookUrl, "_", 0, 10).map { it.url })
            assertEquals(listOf("/u-percent"), dao.searchPage(bookUrl, "  50%  ", 0, 10).map { it.url })
            assertEquals(listOf("/u-percent"), dao.search(bookUrl, "%").map { it.url })
            assertEquals(1, dao.getChapterCount(bookUrl, "%"))
            assertEquals(listOf("/u-percent"), dao.searchPageDescending(bookUrl, "%", 0, 10).map { it.url })
            assertEquals(listOf("/u-plain"), dao.searchPage(bookUrl, "普通", 0, 10).map { it.url })
        } finally {
            appDb.bookDao.delete(book)
        }
    }
}
