package io.legado.app.help.http

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

class OkHttpDeflateForTextTest {

    private val sample = "订阅正文 deflate 解压测试：落霞与孤鹜齐飞，秋水共长天一色。".repeat(10)

    private fun buildCompressedResponse(body: ByteArray): Response {
        return Response.Builder()
            .request(Request.Builder().url("https://example.com/article").header("Accept-Encoding", "deflate").build())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("Content-Encoding", "deflate")
            .body(body.toResponseBody("text/plain".toMediaType()))
            .build()
    }

    @Test
    fun zlibWrappedDeflateDecodesCleanly() {
        // RFC 1950 zlib 封装的 deflate（DeflaterOutputStream 默认格式，HTTP deflate 标准格式）
        val bos = ByteArrayOutputStream()
        DeflaterOutputStream(bos).use { it.write(sample.toByteArray(Charsets.UTF_8)) }
        val response = buildCompressedResponse(bos.toByteArray())
        val out = response.decompressForText()
        assertEquals(sample, out.body.text())
    }

    @Test
    fun rawDeflateDecodesCleanlyGuard() {
        val rawDeflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        val bos = ByteArrayOutputStream()
        val buf = ByteArray(256)
        rawDeflater.setInput(sample.toByteArray(Charsets.UTF_8))
        rawDeflater.finish()
        while (!rawDeflater.finished()) {
            val n = rawDeflater.deflate(buf)
            bos.write(buf, 0, n)
        }
        rawDeflater.end()
        val response = buildCompressedResponse(bos.toByteArray())
        val out = response.decompressForText()
        assertEquals(sample, out.body.text())
    }
}
