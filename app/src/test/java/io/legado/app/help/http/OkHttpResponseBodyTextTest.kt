package io.legado.app.help.http

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class OkHttpResponseBodyTextTest {

    private fun zipBytes(text: String): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            z.putNextEntry(ZipEntry("rule.txt"))
            z.write(text.toByteArray(Charsets.UTF_8))
            z.closeEntry()
        }
        return bos.toByteArray()
    }

    @Test
    fun explicitCharsetWithWhitespaceIsTrimmed() {
        val gbkBytes = "标题正文测试".toByteArray(Charset.forName("GBK"))
        val r = gbkBytes.toResponseBody("text/plain".toMediaType()).text(" GBK ")
        assertEquals("标题正文测试", r)
    }

    @Test
    fun unsupportedExplicitCharsetFallsBackToMetaDetection() {
        val gbkBytes = "<meta charset=\"gbk\">标题正文测试".toByteArray(Charset.forName("GBK"))
        // 书源显式 encode 规则写了不存在的编码名，原代码直接 Charset.forName 抛 UnsupportedCharsetException
        val r = gbkBytes.toResponseBody("text/plain".toMediaType()).text("uft-8")
        assertTrue("显式编码不支持时应回退网页 meta/ICU 探测解出正文", r.contains("标题正文测试"))
    }

    @Test
    fun decompressedRecognizesParameterizedAndWindowsZipMimeTypes() {
        val payload = "书源规则内容"
        val zip = zipBytes(payload)

        val r1 = zip.toResponseBody("application/zip;foo=bar".toMediaType())
            .decompressed().byteStream().use { it.readBytes().toString(Charsets.UTF_8) }
        assertEquals("带参数的 application/zip 也应识别为 zip 解压", payload, r1)

        val r2 = zip.toResponseBody("application/x-zip-compressed".toMediaType())
            .decompressed().byteStream().use { it.readBytes().toString(Charsets.UTF_8) }
        assertEquals("application/x-zip-compressed 也应识别为 zip 解压", payload, r2)

        val plain = zip.toResponseBody("text/plain".toMediaType()).decompressed()
        assertEquals(zip.size.toLong(), plain.contentLength())
    }

    @Test
    fun metaTypoRegressionGuardStillDecodesViaIcu() {
        // 回归守卫（NG extractHtmlDeclaredCharset 已有 isSupported 校验，新旧均通过）
        val text = "少年沿着山道缓缓前行，远处的云雾缭绕着青翠的山峰，微风拂过松林带来阵阵松香，他紧了紧背上的包袱，继续向着山顶的道观走去。"
        val gbkBytes = "<html><head><meta charset=\"uft-8\"></head><body>$text</body></html>".toByteArray(Charset.forName("GBK"))
        val r = gbkBytes.toResponseBody("text/html".toMediaType()).text()
        assertTrue(r.contains(text))
    }
}
