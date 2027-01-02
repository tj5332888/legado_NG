package io.legado.app.model.webBook

import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class BookChapterListMetadataTest {

    @Test
    fun tocRefreshKeepsChapterVariablesAndTitleImagesWhenWordCountDisabled() = runBlocking {
        val bookUrl = "https://toc-metadata.test/" + UUID.randomUUID()
        val book = Book(
            bookUrl = bookUrl,
            name = "目录元数据测试",
            origin = "https://toc-metadata.test/source",
            totalChapterNum = 1,
        )
        appDb.bookDao.insert(book)
        val originalCountWords = AppConfig.tocCountWords
        try {
            val old = arrayListOf(
                BookChapter(
                    bookUrl = bookUrl,
                    url = "/chapter/1",
                    title = "第一章 旧标题",
                    index = 0,
                    baseUrl = "https://toc-metadata.test/book",
                    wordCount = "1234字",
                    variable = """{"titleIcon":"kept"}""",
                    imgUrl = "https://toc-metadata.test/title.png",
                ),
                BookChapter(
                    bookUrl = bookUrl,
                    url = "/chapter/2",
                    title = "第二章 旧标题",
                    index = 1,
                    baseUrl = "https://toc-metadata.test/book",
                    variable = """{"lyric":"kept"}""",
                ),
            )
            appDb.bookChapterDao.insert(*old.toTypedArray())

            AppConfig.tocCountWords = false
            val incoming = arrayListOf(
                BookChapter(
                    bookUrl = bookUrl,
                    url = "/chapter/1",
                    title = "第一章 新标题",
                    index = 0,
                    baseUrl = "https://toc-metadata.test/book",
                ),
                BookChapter(
                    bookUrl = bookUrl,
                    url = "/chapter/2",
                    title = "第二章 新标题",
                    index = 1,
                    baseUrl = "https://toc-metadata.test/book",
                ),
            )

            BookChapterList.updateBookTocInfo(book, incoming)

            assertEquals("关闭目录字数统计后刷新目录仍需继承章节变量", """{"titleIcon":"kept"}""", incoming[0].variable)
            assertEquals("标题段评图/封面地址不能因刷新目录丢失", "https://toc-metadata.test/title.png", incoming[0].imgUrl)
            assertEquals("1234字", incoming[0].wordCount)
            assertEquals("""{"lyric":"kept"}""", incoming[1].variable)
            assertNull(incoming[1].imgUrl)
        } finally {
            AppConfig.tocCountWords = originalCountWords
            appDb.bookDao.delete(book)
        }
    }
}
