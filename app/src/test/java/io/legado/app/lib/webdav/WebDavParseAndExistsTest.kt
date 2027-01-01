package io.legado.app.lib.webdav

import com.sun.net.httpserver.HttpServer
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class WebDavParseAndExistsTest {

    private var server: HttpServer? = null

    @After
    fun tearDown() {
        server?.stop(0)
        server = null
    }

    private fun parseBody(dav: WebDav, xml: String): List<WebDavFile> {
        val m = WebDav::class.java.getDeclaredMethod("parseBody", String::class.java)
        m.isAccessible = true
        return m.invoke(dav, xml) as List<WebDavFile>
    }

    @Test
    fun mixedPrefixAndDefaultNamespaceResponsesParseWithoutLosingFiles() {
        val dav = WebDav("https://example.com/dav/books/", Authorization("u", "p"))
        // 根 d: 前缀，子节点 r: 前缀混用默认命名空间元素与 folder: 前缀 collection
        val mixed = """<?xml version="1.0" encoding="utf-8"?>
<d:multistatus xmlns:d="DAV:">
  <r:response xmlns:r="DAV:">
    <href xmlns="DAV:">/dav/books/%E4%B9%A6%E5%BA%93/</href>
    <propstat xmlns="DAV:">
      <status>HTTP/1.1 200 OK</status>
      <prop>
        <displayname>书库目录</displayname>
        <resourcetype><folder:collection xmlns:folder="DAV:"/></resourcetype>
        <getcontenttype>httpd/unix-directory</getcontenttype>
      </prop>
    </propstat>
  </r:response>
  <response xmlns="DAV:">
    <href>/dav/books/a.zip</href>
    <propstat>
      <status>HTTP/1.1 200 OK</status>
      <prop>
        <displayname>备份包</displayname>
        <getcontentlength>4096</getcontentlength>
        <resourcetype/>
      </prop>
    </propstat>
  </response>
</d:multistatus>"""
        val files = parseBody(dav, mixed)
        assertEquals("混用前缀和默认命名空间的合法 207 响应必须解析出全部 2 个条目，实际=${files.size}", 2, files.size)
        assertEquals("书库目录", files[0].displayName)
        assertTrue("目录 URL 应以 / 结尾: ${files[0].path}", files[0].path.endsWith("/"))
        assertTrue("URL 中百分号编码必须保留不被解码: ${files[0].path}", files[0].path.contains("%"))
        assertEquals("备份包", files[1].displayName)
        assertEquals(4096L, files[1].size)
        assertFalse(files[1].isDir)
    }

    @Test
    fun responseMissingHrefIsSkippedWithoutCrashingWholeListAndDefaultNsWorks() {
        val dav = WebDav("https://example.com/dav/", Authorization("u", "p"))
        // 第一条 response 缺 href；第二条用纯默认命名空间且子节点局部重绑非 DAV 前缀的伪属性应被忽略
        val xml = """<?xml version="1.0"?>
<multistatus xmlns="DAV:">
  <response><propstat><status>HTTP/1.1 200 OK</status><prop><displayname>无href</displayname></prop></propstat></response>
  <response>
    <href>/dav/real.txt</href>
    <propstat>
      <status>HTTP/1.1 200 OK</status>
      <prop>
        <displayname>真实文件</displayname>
        <getcontentlength>100</getcontentlength>
      </prop>
    </propstat>
  </response>
  <response>
    <href>/dav/failed403.txt</href>
    <propstat>
      <status>HTTP/1.1 403 Forbidden</status>
      <prop><displayname>权限不足</displayname></prop>
    </propstat>
  </response>
</multistatus>"""
        val files = parseBody(dav, xml)
        assertEquals(1, files.size)
        assertEquals("真实文件", files[0].displayName)
        assertEquals(100L, files[0].size)
    }

    @Test
    fun existsReturnsFalseWhenOuterHttp207WrapsInner404AndTrueOnInner200() = runBlocking {
        var responseBody = """<?xml version="1.0"?>
<d:multistatus xmlns:d="DAV:"><d:response><d:href>/dav/missing/</d:href>
<d:propstat><d:status>HTTP/1.1 404 Not Found</d:status><d:prop><d:resourcetype/></d:prop></d:propstat>
</d:response></d:multistatus>"""
        val srv = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server = srv
        srv.createContext("/dav/") { exchange ->
            val bytes = responseBody.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/xml; charset=utf-8")
            exchange.sendResponseHeaders(207, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        srv.start()

        val port = srv.address.port
        val missingDav = WebDav("http://127.0.0.1:$port/dav/missing/", Authorization("u", "p"))
        assertFalse("外层 207 但内部 404 Not Found 时 exists() 必须返回 false，否则 makeAsDir 不会建目录", missingDav.exists())

        responseBody = """<?xml version="1.0"?>
<d:multistatus xmlns:d="DAV:"><d:response><d:href>/dav/missing/</d:href>
<d:propstat><d:status>HTTP/1.1 200 OK</d:status><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
</d:response></d:multistatus>"""
        assertTrue("内部 200 OK 且含属性时 exists() 返回 true", missingDav.exists())
    }
}
