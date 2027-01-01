package io.legado.app.help.http

import com.sun.net.httpserver.HttpServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.GZIPOutputStream

class DeflateContentEncodingTest {

    private val sample = "标准 RFC 1950 deflate 压缩正文：柳暗花明又一村（含中文与 English mix）".repeat(20)
    private lateinit var server: HttpServer
    private val client = OkHttpClient.Builder()
        .addInterceptor(DecompressInterceptor)
        .build()

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val rawText = sample.toByteArray(Charsets.UTF_8)
        server.createContext("/zlib") { ex ->
            val out = ByteArrayOutputStream()
            DeflaterOutputStream(out, Deflater()).use { it.write(rawText) }
            val bytes = out.toByteArray()
            ex.responseHeaders.add("Content-Encoding", "deflate")
            ex.responseHeaders.add("Content-Type", "text/plain; charset=utf-8")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.createContext("/raw") { ex ->
            val out = ByteArrayOutputStream()
            DeflaterOutputStream(out, Deflater(Deflater.DEFAULT_COMPRESSION, true)).use { it.write(rawText) }
            val bytes = out.toByteArray()
            ex.responseHeaders.add("Content-Encoding", "deflate")
            ex.responseHeaders.add("Content-Type", "text/plain; charset=utf-8")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.createContext("/gzip") { ex ->
            val out = ByteArrayOutputStream()
            GZIPOutputStream(out).use { it.write(rawText) }
            val bytes = out.toByteArray()
            ex.responseHeaders.add("Content-Encoding", "gzip")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun get(path: String): String {
        val url = "http://127.0.0.1:${server.address.port}$path"
        return client.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertNull("解压后应移除 Content-Encoding", resp.header("Content-Encoding"))
            assertEquals(-1L, resp.body.contentLength())
            resp.body.string()
        }
    }

    @Test
    fun rfc1950ZlibWrappedDeflateIsTransparentlyDecompressed() {
        assertEquals(sample, get("/zlib"))
    }

    @Test
    fun nonStandardRawDeflateStillSupportedGuard() {
        assertEquals(sample, get("/raw"))
    }

    @Test
    fun transparentGzipStillWorksGuard() {
        assertEquals(sample, get("/gzip"))
    }
}
