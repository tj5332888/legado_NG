package io.legado.app.help.http

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.nio.charset.Charset
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class OkHttpDecompressTextTest {

    private val sampleText = "订阅正文测试章节：柳暗花明又一村"
    private lateinit var server: HttpServer
    private val client = OkHttpClient.Builder()
        .addInterceptor(DecompressInterceptor)
        .build()

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/gzip") { ex ->
            val gz = gzip(sampleText.toByteArray(Charsets.UTF_8))
            ex.responseHeaders.add("Content-Encoding", "gzip")
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            ex.sendResponseHeaders(200, gz.size.toLong())
            ex.responseBody.use { it.write(gz) }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun serverUrl(path: String) = "http://127.0.0.1:${server.address.port}$path"

    @Test
    fun explicitAcceptEncodingGzipIsDecompressedByHelper() = runBlocking {
        val response = client.newCallResponse {
            url(serverUrl("/gzip"))
            header("Accept-Encoding", "gzip")
        }
        // 显式 Accept-Encoding 关闭透明解压：未经 helper 时拿到的仍是压缩字节。
        val rawBytes = response.body.bytes()
        assertTrue(rawBytes[0].toInt() and 0xff == 0x1f)

        // 重新请求并走 helper 解压，正文完整可读
        val response2 = client.newCallResponse {
            url(serverUrl("/gzip"))
            header("Accept-Encoding", "gzip")
        }
        val text = response2.decompressForText().body.text()
        assertEquals(sampleText, text)
    }

    @Test
    fun transparentDecompressionIsNotDoubleDecompressed() = runBlocking {
        val response = client.newCallResponse {
            url(serverUrl("/gzip"))
        }
        assertEquals(sampleText, response.decompressForText().body.text())
    }

    @Test
    fun gbkBodyWithPlainContentTypeIsDetectedAsGbk() {
        val gbk = Charset.forName("GBK")
        val bytes = "<html><head><meta charset=\"GBK\"></head><body>$sampleText</body></html>".toByteArray(gbk)
        val response = Response.Builder()
            .request(okhttp3.Request.Builder().url("https://example.com/").build())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("Content-Type", "text/plain")
            .body(bytes.toResponseBody("text/plain".toMediaType()))
            .build()
        val decoded = response.body.text()
        assertTrue("GBK 页面不应被当成 UTF-8 乱码: $decoded", decoded.contains(sampleText))
    }

    @Test
    fun partialAndMultiEncodedResponsesAreLeftUntouched() {
        val raw = gzip(sampleText.toByteArray(Charsets.UTF_8))
        val req = okhttp3.Request.Builder().url("https://example.com/").header("Accept-Encoding", "gzip").build()

        val partial = Response.Builder()
            .request(req).protocol(Protocol.HTTP_1_1).code(206).message("Partial Content")
            .header("Content-Encoding", "gzip")
            .body(raw.toResponseBody())
            .build()
        assertArrayEquals(raw, partial.decompressForText().body.bytes())

        val multi = Response.Builder()
            .request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .addHeader("Content-Encoding", "gzip").addHeader("Content-Encoding", "gzip")
            .body(raw.toResponseBody())
            .build()
        assertArrayEquals(raw, multi.decompressForText().body.bytes())
    }

    private fun gzip(data: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(data) }
        return bos.toByteArray()
    }
}
