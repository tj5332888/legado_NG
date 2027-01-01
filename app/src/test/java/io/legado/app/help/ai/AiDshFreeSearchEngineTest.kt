package io.legado.app.help.ai

import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Base64

class AiDshFreeSearchEngineTest {

    private fun fakeClient(handler: (Request) -> Pair<Int, String>): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val (code, body) = handler(req)
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Fake")
                .body(body.toResponseBody("text/html; charset=utf-8".toMediaType()))
                .build()
        }.build()

    private fun bingCkUrl(target: String): String {
        val u = "a1" + Base64.getUrlEncoder().withoutPadding().encodeToString(target.toByteArray(Charsets.UTF_8))
        return "https://www.bing.com/ck/a?pt=1&u=$u"
    }

    @Test
    fun urlUnwrapAndRelevanceFilterMatchDshFreeSearch() {
        val ddg = AiFreeSearchEngine.extractDdgUrl("//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fa%3Fx%3D1%2B2&rut=abc")
        assertEquals("https://example.com/a?x=1+2", ddg)

        val target = "https://example.org/post?x=1"
        assertEquals(target, AiFreeSearchEngine.extractBingUrl(bingCkUrl(target)))
        assertEquals("https://direct.org/a", AiFreeSearchEngine.extractBingUrl("https://direct.org/a"))

        val relevant = listOf(
            AiExternalSearchHit("https://a.com", "https://a.com", "Kotlin coroutines guide", "coroutines tips", "coroutines tips", "a.com", null),
            AiExternalSearchHit("https://b.com", "https://b.com", "Kotlin coroutines tutorial", "coroutines tutorial", "coroutines tutorial", "b.com", null),
        )
        assertTrue(AiFreeSearchEngine.looksRelevant("kotlin coroutines", relevant))

        val unrelated = listOf(
            AiExternalSearchHit("https://f.com", "https://f.com", "瑞士基金收益", "基金涨跌", "基金涨跌", "f.com", null),
            AiExternalSearchHit("https://g.com", "https://g.com", "法语学习文档", "文档下载", "文档下载", "g.com", null),
        )
        assertFalse(AiFreeSearchEngine.looksRelevant("kotlin coroutines", unrelated))
    }

    @Test
    fun ddgKeylessSearchWorksWithBlankKeyThroughClient() = runBlocking {
        val html = """
            <html><body>
            <div class="result results_links">
              <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fguide&amp;rut=1">Kotlin Coroutines Guide</a>
              <a class="result__snippet">Learn kotlin coroutines basics</a>
            </div>
            <div class="result results_links">
              <a class="result__a" href="https://example.com/dup">Duplicate Kotlin coroutines</a>
              <a class="result__snippet">kotlin coroutines duplicate</a>
            </div>
            <div class="result results_links">
              <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fguide&amp;rut=2">Same Kotlin coroutines</a>
              <a class="result__snippet">kotlin coroutines same</a>
            </div>
            </body></html>
        """.trimIndent()
        val seenUrls = mutableListOf<String>()
        val client = AiExternalSearchClient(fakeClient { req ->
            seenUrls += req.url.toString()
            assertNotNull(req.header("User-Agent"))
            assertTrue(req.header("User-Agent")!!.contains("Mozilla"))
            200 to html
        })
        val service = AiExternalSearchService(provider = AiExternalSearchProvider.DDG, apiKey = "", enabled = true)
        assertTrue(service.available)
        val pages = client.execute(service, AiExternalSearchTool.SEARCH, "kotlin coroutines")
        assertEquals(2, pages.size)
        assertEquals("https://example.com/guide", pages[0].source.url)
        assertTrue(pages[0].text.contains("kotlin coroutines"))
        assertTrue(seenUrls.single().startsWith("https://html.duckduckgo.com/html/?"))
        val parsed = seenUrls.single().toHttpUrl()
        assertEquals("kotlin coroutines", parsed.queryParameter("q"))
        assertEquals("-1", parsed.queryParameter("adlt"))
    }

    @Test
    fun freeSearchAggregateFallsBackFromDdgAntiBotToBingWithoutHittingLaterEngines() = runBlocking {
        val hosts = mutableListOf<String>()
        val bingHtml = """
            <html><body>
            <li class="b_algo">
              <h2><a href="${bingCkUrl("https://example.com/coro")}">Kotlin coroutines concurrency</a></h2>
              <div class="b_caption"><p>Kotlin coroutines asynchronous guide</p></div>
            </li>
            </body></html>
        """.trimIndent()
        val client = AiExternalSearchClient(fakeClient { req ->
            hosts += req.url.host
            when (req.url.host) {
                "html.duckduckgo.com" -> 202 to "<html>anomaly captcha unusual traffic</html>"
                "www.bing.com" -> 200 to bingHtml
                else -> 500 to "unexpected host ${req.url.host}"
            }
        })
        val service = AiExternalSearchService(provider = AiExternalSearchProvider.FREE_SEARCH)
        val pages = client.execute(service, AiExternalSearchTool.SEARCH, "kotlin coroutines")
        assertEquals(1, pages.size)
        assertEquals("https://example.com/coro", pages[0].source.url)
        assertEquals(listOf("html.duckduckgo.com", "www.bing.com"), hosts)
    }

    @Test
    fun anysearchFallsBackToAnonymousWhenConfiguredKeyRejected() = runBlocking {
        val authFlags = mutableListOf<Boolean>()
        val client = AiExternalSearchClient(fakeClient { req ->
            authFlags += req.header("Authorization") != null
            if (req.header("Authorization") != null) {
                401 to """{"message":"bad key"}"""
            } else {
                200 to """{"code":0,"data":{"results":[{"url":"https://example.com/x","title":"Kotlin coroutines","snippet":"kotlin coroutines anonymous"}]}}"""
            }
        })
        val service = AiExternalSearchService(
            provider = AiExternalSearchProvider.ANYSEARCH,
            apiKey = "expired-key",
            enabled = true,
        )
        val pages = client.execute(service, AiExternalSearchTool.SEARCH, "kotlin coroutines")
        assertEquals(1, pages.size)
        assertEquals("https://example.com/x", pages[0].source.url)
        assertEquals(listOf(true, false), authFlags)
    }

    @Test
    fun searxngCustomInstancesFailOverToSecondInstance() = runBlocking {
        val hosts = mutableListOf<String>()
        val client = AiExternalSearchClient(fakeClient { req ->
            hosts += req.url.host
            assertEquals("json", req.url.queryParameter("format"))
            if (req.url.host == "one.invalid") {
                500 to "server down"
            } else {
                200 to """{"results":[{"url":"https://example.com/s1","title":"Kotlin coroutines","content":"kotlin coroutines on searxng"}]}"""
            }
        })
        val service = AiExternalSearchService(
            provider = AiExternalSearchProvider.SEARXNG,
            customInstances = "https://one.invalid/sx, https://two.test",
        )
        val pages = client.execute(service, AiExternalSearchTool.SEARCH, "kotlin coroutines")
        assertEquals(1, pages.size)
        assertEquals("https://example.com/s1", pages[0].source.url)
        assertEquals(listOf("one.invalid", "two.test"), hosts)
    }

    @Test
    fun keylessReadLinkFetchesReadableHtmlPageWithoutKey() = runBlocking {
        val html = """
            <html><head><title>故事标题</title><script>evil()</script></head>
            <body><nav>顶部菜单文字</nav><h1>章节标题</h1><p>正文第一段内容</p><p>正文第二段内容</p></body></html>
        """.trimIndent()
        val client = AiExternalSearchClient(fakeClient { req ->
            assertEquals("https://example.com", req.url.scheme + "://" + req.url.host)
            200 to html
        })
        val service = AiExternalSearchService(provider = AiExternalSearchProvider.BING)
        val pages = client.execute(service, AiExternalSearchTool.READ_LINK, "https://example.com/story")
        assertEquals(1, pages.size)
        assertEquals("故事标题", pages[0].source.title)
        assertTrue(pages[0].text.contains("正文第一段内容"))
        assertTrue(pages[0].text.contains("正文第二段内容"))
        assertFalse(pages[0].text.contains("evil()"))
        assertFalse(pages[0].text.contains("顶部菜单文字"))

        val debug = client.fetchForDebug(service, "https://example.com/story")
        assertEquals(null, debug.error)
        assertEquals(200, debug.response?.status)
        assertEquals("故事标题", debug.data?.source?.title)
    }

    @Test
    fun settingsStoreRoundTripsKeylessServicesAndExaMcpParsesBlocks() {
        val settings = AiExternalSearchSettings()
        for (provider in AiExternalSearchProvider.entries) {
            val svc = settings.service(provider)
            if (provider.keyless) assertTrue(svc.available) else assertFalse(svc.available)
        }
        val customSx = settings.service(AiExternalSearchProvider.SEARXNG)
            .copy(customInstances = "https://my-searx.example")
        val updated = settings.withService(customSx).withServiceOrder(AiExternalSearchProvider.entries.reversed())
        val gson = Gson()
        val restored = gson.fromJson(gson.toJson(updated), AiExternalSearchSettings::class.java)
        assertEquals(customSx, restored.service(AiExternalSearchProvider.SEARXNG))
        assertEquals(updated.services, restored.services)
        assertTrue(restored.service(AiExternalSearchProvider.FREE_SEARCH).available)

        val sse = """
            event: message
            data: {"jsonrpc":"2.0","id":1,"result":{"content":[{"type":"text","text":"Title: Kotlin Coroutines\nURL: https://kotlinlang.org/coroutines\nPublished: 2026-01-02\nHighlights:\n...\nkotlin coroutines highlight text here"}]}}
        """.trimIndent()
        val hits = AiFreeSearchEngine.parseExaMcpText(sse, 5)
        assertEquals(1, hits.size)
        assertEquals("https://kotlinlang.org/coroutines", hits[0].url)
        assertEquals("2026-01-02", hits[0].publishedDate?.toString())
        assertTrue(hits[0].snippet.contains("coroutines highlight"))
    }
}
