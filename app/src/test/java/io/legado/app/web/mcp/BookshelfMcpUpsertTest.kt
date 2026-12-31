package io.legado.app.web.mcp

import com.google.gson.JsonParser
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class BookshelfMcpUpsertTest {

    private fun chapters(bookUrl: String, n: Int) = (0 until n).map { i ->
        BookChapter(url = "$bookUrl#ch$i", title = "第${i + 1}章", bookUrl = bookUrl, index = i, baseUrl = bookUrl)
    }

    @Test
    fun mcpUpsertSameBookUrlPreservesChaptersAndOmittedFields() {
        val url = "https://mcp-upsert.test/same-url-book"
        val original = Book(
            bookUrl = url,
            name = "MCP原地更新测试书",
            author = "作者甲",
            origin = "https://mcp-upsert.test/source",
            originName = "测试源",
        ).apply {
            group = 77L
            durChapterIndex = 3
            durChapterPos = 456
            customTag = "原标签"
        }
        try {
            appDb.bookDao.upsert(original)
            appDb.bookChapterDao.delByBook(url)
            appDb.bookChapterDao.insert(*chapters(url, 4).toTypedArray())

            val args = JsonParser.parseString(
                """{"book":{"bookUrl":"$url","name":"MCP原地更新测试书","author":"作者甲","customTag":"新标签"}}"""
            ).asJsonObject
            val res = BookshelfMcpTools.call("bookshelf_book_upsert", args)
            assertNotNull(res)
            assertEquals(true, res!!["ok"])

            val after = appDb.bookDao.getBook(url)!!
            assertEquals("新标签", after.customTag)
            assertEquals("未传入的 group 应保留，不被 Gson 默认值 0 覆盖", 77L, after.group)
            assertEquals("未传入的阅读进度应保留", 3, after.durChapterIndex)
            assertEquals(456, after.durChapterPos)
            assertEquals("原地 upsert 绝不能触发级联删除目录章节", 4, appDb.bookChapterDao.getChapterList(url).size)
        } finally {
            appDb.bookDao.getBook(url)?.let { appDb.bookDao.delete(it) }
            appDb.bookChapterDao.delByBook(url)
        }
    }

    @Test
    fun mcpUpsertChangedBookUrlReplacesOldRowAndMigratesChapters() {
        val oldUrl = "https://mcp-upsert.test/old-url"
        val newUrl = "https://mcp-upsert.test/new-url"
        val oldBook = Book(
            bookUrl = oldUrl,
            name = "MCP换URL测试书",
            author = "作者乙",
            origin = "https://mcp-upsert.test/source",
            originName = "测试源",
        ).apply {
            group = 33L
            durChapterIndex = 2
            durChapterPos = 88
        }
        try {
            appDb.bookDao.upsert(oldBook)
            appDb.bookChapterDao.delByBook(oldUrl)
            appDb.bookChapterDao.insert(*chapters(oldUrl, 3).toTypedArray())

            val args = JsonParser.parseString(
                """{"book":{"bookUrl":"$newUrl","name":"MCP换URL测试书","author":"作者乙"}}"""
            ).asJsonObject
            val res = BookshelfMcpTools.call("bookshelf_book_upsert", args)
            assertEquals(true, res!!["ok"])
            val data = res["normalized_data"] as Map<*, *>
            assertEquals(oldUrl, data["replaced_book_url"])
            assertEquals(false, data["created"])

            assertNull("旧 bookUrl 行必须被替换掉，不能新旧两本并存", appDb.bookDao.getBook(oldUrl))
            val newRow = appDb.bookDao.getBook(newUrl)!!
            assertEquals(33L, newRow.group)
            assertEquals(2, newRow.durChapterIndex)
            assertEquals("章节应迁移到新 bookUrl 下而不丢失", 3, appDb.bookChapterDao.getChapterList(newUrl).size)
            assertEquals(0, appDb.bookChapterDao.getChapterList(oldUrl).size)
        } finally {
            appDb.bookDao.getBook(oldUrl)?.let { appDb.bookDao.delete(it) }
            appDb.bookDao.getBook(newUrl)?.let { appDb.bookDao.delete(it) }
            appDb.bookChapterDao.delByBook(oldUrl)
            appDb.bookChapterDao.delByBook(newUrl)
        }
        assertTrue(appDb.bookChapterDao.getChapterList(newUrl).isEmpty())
    }
}
