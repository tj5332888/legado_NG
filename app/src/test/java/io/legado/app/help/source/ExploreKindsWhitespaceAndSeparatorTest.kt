package io.legado.app.help.source

import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.RssSource
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class ExploreKindsWhitespaceAndSeparatorTest {

    @Test
    fun exploreKindsSkipsEmptySeparatorFragmentsAndTrimsFields() = runBlocking {
        val key = "https://explore-clean-" + UUID.randomUUID() + ".test"
        val source = BookSource(
            bookSourceName = "分类源",
            bookSourceUrl = key,
            exploreUrl = "玄幻 :: https://a.com/xh?next=1::2 &&  && 武侠::https://a.com/wx\n&&",
        )
        val kinds = source.exploreKinds()
        assertEquals(2, kinds.size)
        assertEquals("玄幻", kinds[0].title)
        assertEquals("https://a.com/xh?next=1::2", kinds[0].url)
        assertEquals("武侠", kinds[1].title)
        assertEquals("https://a.com/wx", kinds[1].url)

        // 前导分隔符不产生前置空白项，索引稳定
        val lead = source.copy(exploreUrl = "&&玄幻::https://a.com/xh").exploreKinds()
        assertEquals(1, lead.size)
        assertEquals("玄幻", lead[0].title)

        // 动态 JS 返回空字符串时返回空列表，而不是一个空标题占位项
        val emptyJs = source.copy(exploreUrl = "@js:''").exploreKinds()
        assertTrue(emptyJs.isEmpty())
    }

    @Test
    fun rssSortUrlsTrimsNameAndUrlAroundDelimiters() = runBlocking {
        val rss = RssSource(
            sourceUrl = "https://rss-sort.test",
            sourceName = "订阅排序",
            sortUrl = " 玄幻 :: https://rss.test/a?k=1::2 &&  武侠::https://rss.test/b  ",
        )
        val list = rss.sortUrls()
        assertEquals(listOf("玄幻" to "https://rss.test/a?k=1::2", "武侠" to "https://rss.test/b"), list)
    }
}
