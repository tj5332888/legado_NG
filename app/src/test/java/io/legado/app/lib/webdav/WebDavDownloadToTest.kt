package io.legado.app.lib.webdav

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class WebDavDownloadToTest {

    private lateinit var server: HttpServer
    private lateinit var dir: File
    private val hits = AtomicInteger(0)
    private val payload = "完整备份压缩包内容-0123456789".repeat(64).toByteArray(Charsets.UTF_8)

    @Before
    fun setUp() {
        dir = kotlin.io.path.createTempDirectory("webdav-dl-test-").toFile()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/ok.zip") { ex ->
            hits.incrementAndGet()
            ex.responseHeaders.set("Content-Type", "application/zip")
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.createContext("/broken.zip") { ex ->
            hits.incrementAndGet()
            ex.responseHeaders.set("Content-Type", "application/zip")
            // 声明 10000 字节但只写出一小部分就断开连接，模拟传输中断
            ex.sendResponseHeaders(200, 10000)
            ex.responseBody.use { it.write(payload, 0, 256) }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
        dir.deleteRecursively()
    }

    private fun webDav(fileName: String) = WebDav(
        "http://127.0.0.1:${server.address.port}/$fileName",
        Authorization("u", "p"),
    )

    private fun assertNoPartFiles() {
        val parts = dir.listFiles { f -> f.name.endsWith(".part") || f.name.startsWith(".") }
        assertEquals("残留临时文件: ${parts?.map { it.name }}", 0, parts?.size ?: 0)
    }

    @Test
    fun completeDownloadWritesTargetAndRemovesTempFile() = runBlocking {
        val target = File(dir, "backup.zip")
        webDav("ok.zip").downloadTo(target.absolutePath, true)
        assertTrue(payload.contentEquals(target.readBytes()))
        assertNoPartFiles()
    }

    @Test
    fun interruptedDownloadDoesNotClobberExistingTargetOrLeavePartFiles() = runBlocking {
        val target = File(dir, "backup.zip")
        val oldBytes = "上一份完整备份".toByteArray(Charsets.UTF_8)
        target.writeBytes(oldBytes)

        try {
            webDav("broken.zip").downloadTo(target.absolutePath, true)
            fail("传输中断应当抛出异常")
        } catch (_: Exception) {
            // expected
        }
        assertTrue(oldBytes.contentEquals(target.readBytes()))
        assertNoPartFiles()
    }

    @Test
    fun replaceExistingFalseSkipsDownloadWhenTargetExists() = runBlocking {
        val target = File(dir, "backup.zip")
        target.writeText("local")
        webDav("ok.zip").downloadTo(target.absolutePath, false)
        assertEquals(0, hits.get())
        assertEquals("local", target.readText())
        assertFalse(target.isDirectory)
    }
}
