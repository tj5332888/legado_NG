package io.legado.app.data.dao

import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.ReadRecord
import io.legado.app.data.entities.RssSource
import io.legado.app.data.entities.SearchKeyword
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class SqlLikeSearchTest {

    @Test
    fun userSearchFieldsTreatWildcardsLiterally() = runBlocking {
        val tag = UUID.randomUUID().toString()
        val bookshelf = listOf(
            Book(bookUrl = "sql-bookshelf-$tag-1", name = "书 50%进度", author = "甲"),
            Book(bookUrl = "sql-bookshelf-$tag-2", name = "书 普通", author = "乙"),
        )
        val records = listOf(
            ReadRecord(deviceId = "sql-rec-$tag", bookName = "读 50%进度", readTime = 10),
            ReadRecord(deviceId = "sql-rec-$tag", bookName = "读 普通", readTime = 20),
        )
        val keywords = listOf(
            SearchKeyword(word = "sql-kw-$tag-50%", usage = 1),
            SearchKeyword(word = "sql-kw-$tag-plain", usage = 1),
        )
        val sources = listOf(
            BookSource(bookSourceUrl = "sql-src-$tag-1", bookSourceName = "源 100%", enabled = true),
            BookSource(bookSourceUrl = "sql-src-$tag-2", bookSourceName = "源 普通", enabled = true),
        )
        val rss = listOf(
            RssSource(sourceUrl = "sql-rss-$tag-1", sourceName = "订阅 a_b", enabled = true),
            RssSource(sourceUrl = "sql-rss-$tag-2", sourceName = "订阅 普通", enabled = true),
        )
        appDb.bookDao.insert(*bookshelf.toTypedArray())
        appDb.readRecordDao.insert(*records.toTypedArray())
        appDb.searchKeywordDao.insert(*keywords.toTypedArray())
        appDb.bookSourceDao.insert(*sources.toTypedArray())
        appDb.rssSourceDao.insert(*rss.toTypedArray())
        try {
            assertEquals(listOf("书 50%进度"), appDb.bookDao.flowSearch(" 50% ").first().map { it.name })
            assertEquals(listOf("读 50%进度"), appDb.readRecordDao.search("50%").map { it.bookName })
            assertEquals(listOf("sql-kw-$tag-50%"), appDb.searchKeywordDao.flowSearch("50%").first().map { it.word })
            assertEquals(listOf("源 100%"), appDb.bookSourceDao.flowSearch("100%").first().map { it.bookSourceName })
            assertEquals(listOf("源 100%"), appDb.bookSourceDao.search("100%").map { it.bookSourceName })
            assertEquals(listOf("源 100%"), appDb.bookSourceDao.flowSearchEnabled("100%").first().map { it.bookSourceName })
            assertEquals(listOf("订阅 a_b"), appDb.rssSourceDao.flowSearch("a_b").first().map { it.sourceName })
            assertEquals(listOf("订阅 a_b"), appDb.rssSourceDao.flowEnabled("a_b").first().map { it.sourceName })
        } finally {
            appDb.bookDao.delete(*bookshelf.toTypedArray())
            appDb.readRecordDao.delete(*records.toTypedArray())
            appDb.searchKeywordDao.delete(*keywords.toTypedArray())
            appDb.bookSourceDao.delete(*sources.toTypedArray())
            appDb.rssSourceDao.delete(*rss.toTypedArray())
        }
    }
}
