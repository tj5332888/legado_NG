package io.legado.app.lib.webdav

import com.sun.net.httpserver.HttpServer
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class WebDavTargetIdentityTest {

    private var server: HttpServer? = null

    @After
    fun tearDown() {
        server?.stop(0)
        server = null
    }

    private fun startServer(xml: String): Int {
        val srv = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server = srv
        srv.createContext("/") { exchange ->
            val bytes = xml.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/xml; charset=utf-8")
            exchange.sendResponseHeaders(207, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        srv.start()
        return srv.address.port
    }

    @Test
    fun existsAndGetFileDoNotBorrowChildWhenTargetDenied() = runBlocking {
        // 目标 /dav/missing/ 内部 403（无 200 propstat），但同一 Multi-Status 附带了 200 子项 /dav/books/
        val xml = """<?xml version="1.0" encoding="utf-8"?>
<d:multistatus xmlns:d="DAV:">
  <d:response>
    <d:href>/dav/missing/</d:href>
    <d:status>HTTP/1.1 403 Forbidden</d:status>
  </d:response>
  <d:response>
    <d:href>/dav/books/</d:href>
    <d:propstat>
      <d:status>HTTP/1.1 200 OK</d:status>
      <d:prop><d:displayname>books</d:displayname><d:resourcetype><d:collection/></d:resourcetype></d:prop>
    </d:propstat>
  </d:response>
</d:multistatus>"""
        val port = startServer(xml)
        val dav = WebDav("http://127.0.0.1:$port/dav/missing/", Authorization("u", "p"))

        assertFalse("目标自身 403 时，exists() 不能被附带的 200 子目录顶替而误判存在", dav.exists())
        assertNull("目标自身 403 时，getWebDavFile() 不能被 200 子目录顶替返回子目录对象", dav.getWebDavFile())
    }

    @Test
    fun getFileReturnsTargetEvenWhenListedAfterChild() = runBlocking {
        // RFC 4918 不保证目标 response 排在第一个：子项在前、目标在后时仍须返回目标自身属性
        val xml = """<?xml version="1.0" encoding="utf-8"?>
<d:multistatus xmlns:d="DAV:">
  <d:response>
    <d:href>/dav/other.zip</d:href>
    <d:propstat>
      <d:status>HTTP/1.1 200 OK</d:status>
      <d:prop><d:displayname>other</d:displayname><d:getcontentlength>999</d:getcontentlength><d:resourcetype/></d:prop>
    </d:propstat>
  </d:response>
  <d:response>
    <d:href>/dav/target%20file.zip</d:href>
    <d:propstat>
      <d:status>HTTP/1.1 200 OK</d:status>
      <d:prop><d:displayname>target</d:displayname><d:getcontentlength>42</d:getcontentlength><d:resourcetype/></d:prop>
    </d:propstat>
  </d:response>
</d:multistatus>"""
        val port = startServer(xml)
        val dav = WebDav("http://127.0.0.1:$port/dav/target%20file.zip", Authorization("u", "p"))
        val file = dav.getWebDavFile()
        assertNotNull(file)
        assertEquals("target", file!!.displayName)
        assertEquals(42L, file.size)
        assertFalse(file.path.contains("other"))
    }

    @Test
    fun target200WithChildGuardPassesBoth() = runBlocking {
        val xml = """<?xml version="1.0" encoding="utf-8"?>
<d:multistatus xmlns:d="DAV:">
  <d:response>
    <d:href>/dav/dir/</d:href>
    <d:propstat>
      <d:status>HTTP/1.1 200 OK</d:status>
      <d:prop><d:displayname>dir</d:displayname><d:resourcetype><d:collection/></d:resourcetype></d:prop>
    </d:propstat>
  </d:response>
  <d:response>
    <d:href>/dav/dir/a.txt</d:href>
    <d:propstat>
      <d:status>HTTP/1.1 200 OK</d:status>
      <d:prop><d:displayname>a.txt</d:displayname><d:getcontentlength>5</d:getcontentlength><d:resourcetype/></d:prop>
    </d:propstat>
  </d:response>
</d:multistatus>"""
        val port = startServer(xml)
        val dav = WebDav("http://127.0.0.1:$port/dav/dir", Authorization("u", "p"))
        assertTrue(dav.exists())
        val file = dav.getWebDavFile()
        assertNotNull(file)
        assertEquals("dir", file!!.displayName)
        assertTrue(file.isDir)
        assertEquals(listOf("a.txt"), dav.listFiles().map { it.displayName })
    }
}
