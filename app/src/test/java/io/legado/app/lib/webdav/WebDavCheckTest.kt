package io.legado.app.lib.webdav

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class WebDavCheckTest {

    private var server: HttpServer? = null

    @After
    fun tearDown() {
        server?.stop(0)
    }

    private fun startServer(status: Int): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/dav/") { ex ->
            val body = "<d:multistatus xmlns:d=\"DAV:\"></d:multistatus>".toByteArray()
            ex.responseHeaders.set("Content-Type", "application/xml")
            ex.sendResponseHeaders(status, if (status == 207) body.size.toLong() else 0L)
            ex.responseBody.use { if (status == 207) it.write(body) }
        }
        s.start()
        server = s
        return "http://127.0.0.1:${s.address.port}/dav/"
    }

    @Test
    fun serverRespondingNon401ReturnsTrue() = runBlocking {
        val url = startServer(207)
        assertTrue(WebDav(url, Authorization("u", "p")).check())
    }

    @Test
    fun unauthorized401ReturnsFalse() = runBlocking {
        val url = startServer(401)
        assertFalse(WebDav(url, Authorization("u", "bad")).check())
    }

    @Test
    fun unreachableServerReturnsFalseInsteadOfDefaultTrue() = runBlocking {
        // 拿一个已关闭的本地端口，模拟服务器断连/连接被拒绝。
        val closedPort = ServerSocket(0).use { it.localPort }
        val url = "http://127.0.0.1:$closedPort/dav/"
        assertFalse("服务器不可达时 check() 必须返回 false，不能默认 true", WebDav(url, Authorization("u", "p")).check())
    }
}
