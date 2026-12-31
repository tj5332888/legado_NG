package io.legado.app.model

import io.legado.app.data.entities.BookSource
import io.legado.app.help.http.getProxyClient
import io.legado.app.help.http.okHttpClient
import io.legado.app.help.http.parseProxyConfig
import io.legado.app.help.source.getBookType
import io.legado.app.model.analyzeRule.extractProxyOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class ProxyAndDirectDebugTest {

    @Test
    fun proxyParserSupportsSchemeCaseAuthLegacyAndRejectsBadInput() {
        val p1 = parseProxyConfig(" 127.0.0.1:7890 ")
        assertNotNull(p1)
        assertEquals(Proxy.Type.HTTP, p1!!.type)
        assertEquals("127.0.0.1", p1.host)
        assertEquals(7890, p1.port)
        assertNull(p1.username)

        val p2 = parseProxyConfig("SOCKS5://127.0.0.1:1080")
        assertNotNull(p2)
        assertEquals(Proxy.Type.SOCKS, p2!!.type)
        assertEquals(1080, p2.port)

        val p3 = parseProxyConfig("http://user:p%40ss@192.168.1.2:8080")
        assertNotNull(p3)
        assertEquals("user", p3!!.username)
        assertEquals("p@ss", p3.password)
        assertEquals("192.168.1.2", p3.host)

        val p4 = parseProxyConfig("http://127.0.0.1:7890@bob@secret")
        assertNotNull(p4)
        assertEquals("bob", p4!!.username)
        assertEquals("secret", p4.password)
        assertEquals("127.0.0.1", p4.host)

        val p5 = parseProxyConfig("http://[::1]:8080")
        assertNotNull(p5)
        assertEquals("::1", p5!!.host)
        assertEquals(8080, p5.port)

        for (bad in listOf("auto", "http://", "127.0.0.1:99999", "127.0.0.1", "http://a@b", "host:abc")) {
            assertNull("应判无效并返回 null: $bad", parseProxyConfig(bad))
        }
        assertNull(parseProxyConfig(null))
        assertNull(parseProxyConfig("   "))
    }

    @Test
    fun getProxyClientNeverCrashesOnBadProxyAndCachesGoodOne() {
        val defaultClient = okHttpClient
        assertSame(defaultClient, getProxyClient("auto"))
        assertSame(defaultClient, getProxyClient("   "))

        val c1 = getProxyClient("  HTTP://127.0.0.1:7891 ")
        val c2 = getProxyClient("http://127.0.0.1:7891")
        assertEquals(7891, (c1.proxy!!.address() as java.net.InetSocketAddress).port)
        assertSame("归一化后同地址代理应复用缓存实例", c1, c2)
    }

    @Test
    fun extractProxyOptionIgnoresCaseAndTrimsAndStripsHeader() {
        val headers = mapOf(
            "User-Agent" to "test-UA",
            "Proxy" to "  socks5://127.0.0.1:1080  ",
            "Cookie" to "a=b",
        )
        val (proxy, clean) = extractProxyOption(headers)
        assertEquals("socks5://127.0.0.1:1080", proxy)
        assertEquals(mapOf("User-Agent" to "test-UA", "Cookie" to "a=b"), clean)

        val blank = extractProxyOption(mapOf(" PROXY " to "   "))
        assertNull(blank.first)
        assertTrue(blank.second.isEmpty())
    }

    @Test
    fun directBookDebugPopulatesBookAndChapterFields() {
        val source = BookSource(
            bookSourceUrl = "https://src.example",
            bookSourceName = "测试书源",
        ).apply {
            customOrder = 7
        }

        val toc = Debug.buildDirectBookDebug(source, "++  https://src.example/catalog  ")
        assertNotNull(toc)
        assertNull(toc!!.chapter)
        assertEquals("https://src.example/catalog", toc.book.bookUrl)
        assertEquals("https://src.example/catalog", toc.book.tocUrl)
        assertEquals("调试", toc.book.name)
        assertEquals("测试书源", toc.book.originName)
        assertEquals(source.getBookType(), toc.book.type)
        assertEquals(7, toc.book.originOrder)

        val url = "https://src.example/chapter/1?a=1"
        val content = Debug.buildDirectBookDebug(source, "--  $url  ")
        assertNotNull(content)
        assertEquals(url, content!!.book.bookUrl)
        val ch = content.chapter!!
        assertEquals(url, ch.url)
        assertEquals(url, ch.bookUrl)
        assertEquals(url, ch.baseUrl)
        assertEquals(url, ch.getAbsoluteURL())

        assertNull(Debug.buildDirectBookDebug(source, "普通关键字"))
    }
}
