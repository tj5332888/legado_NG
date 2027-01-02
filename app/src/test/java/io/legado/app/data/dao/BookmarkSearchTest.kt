package io.legado.app.data.dao

import io.legado.app.data.appDb
import io.legado.app.data.entities.Bookmark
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
class BookmarkSearchTest {

    @Test
    fun bookmarkSearchStaysInsideBookAndTreatsLikeWildcardsLiterally() = runBlocking {
        val tag = UUID.randomUUID().toString()
        val bookA = "书A-$tag"
        val bookB = "书B-$tag"
        val author = "作者-$tag"
        val dao = appDb.bookmarkDao
        val marks = listOf(
            Bookmark(time = 1, bookName = bookA, bookAuthor = author, chapterIndex = 0,
                chapterName = "第一章 50%进度", content = "笔记甲"),
            Bookmark(time = 2, bookName = bookA, bookAuthor = author, chapterIndex = 1,
                chapterName = "第二章 a_b", content = "笔记乙"),
            Bookmark(time = 3, bookName = bookA, bookAuthor = author, chapterIndex = 2,
                chapterName = "第三章 普通", content = "进度 100%"),
            Bookmark(time = 4, bookName = bookB, bookAuthor = author, chapterIndex = 0,
                chapterName = "别书章节", content = "别书里提到 50%进度"),
        )
        dao.insert(*marks.toTypedArray())
        try {
            // AND/OR 优先级修复：搜书 A 的笔记不得把书 B 中同关键词的笔记混入
            assertEquals(listOf(1L), dao.search(bookA, author, "50%").map { it.time })
            assertEquals(listOf(1L), dao.flowSearch(bookA, author, "50%").first().map { it.time })
            assertEquals(listOf(3L), dao.search(bookA, author, "100%").map { it.time })
            assertEquals(listOf(2L), dao.search(bookA, author, "a_b").map { it.time })
            assertEquals(listOf(1L), dao.search(bookA, author, " 笔记甲 ").map { it.time })
            // 同书内章节名与笔记内容都能命中
            assertEquals(listOf(2L), dao.search(bookA, author, "笔记乙").map { it.time })
            assertEquals(listOf(1L), dao.search(bookA, author, "第一章").map { it.time })
            assertEquals(listOf(4L), dao.search(bookB, author, "50%").map { it.time })
        } finally {
            dao.delete(*marks.toTypedArray())
        }
    }
}
