package io.legado.app.model.rss

import io.legado.app.data.entities.RssSource
import io.legado.app.model.analyzeRule.RuleData
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class RssParserByRuleBaseUrlTest {

    private val body = """
        <html><body>
          <div class="card"><span class="t">文章一</span><a class="lk" href="post/1.html">阅读</a><i class="c">img/cover.jpg</i></div>
          <div class="card"><span class="t">文章二</span><a class="lk" href="post/2.html">阅读</a></div>
        </body></html>
    """.trimIndent()

    private fun makeSource() = RssSource(
        sourceUrl = "https://config-source.example.com/root",
        sourceName = "测试RSS",
        ruleArticles = "div.card",
        ruleTitle = "span.t@text",
        ruleLink = "a.lk@href",
        ruleImage = "i.c@text",
        ruleDescription = null
    )

    @Test
    fun relativeImageUsesFeedRedirectBaseNotSourceConfigRoot() = runBlocking {
        val source = makeSource()
        val (list, _) = RssParserByRule.parseXML(
            sortName = "分类",
            sortUrl = "https://origin.example.com/list/feed",
            redirectUrl = "https://cdn.example.com/dir/feed.xml",
            body = body,
            rssSource = source,
            ruleData = RuleData()
        )
        assertEquals(2, list.size)
        assertEquals("https://cdn.example.com/dir/img/cover.jpg", list[0].image)
        assertNull("无封面元素的文章不应把 baseUrl 当封面", list[1].image)
    }

    @Test
    fun relativeImageFallsBackToSortUrlWhenRedirectUrlBlank() = runBlocking {
        val source = makeSource()
        val (list, _) = RssParserByRule.parseXML(
            sortName = "分类",
            sortUrl = "https://origin.example.com/list/feed",
            redirectUrl = "",
            body = body,
            rssSource = source,
            ruleData = RuleData()
        )
        assertEquals(2, list.size)
        assertEquals("https://origin.example.com/list/img/cover.jpg", list[0].image)
    }
}
