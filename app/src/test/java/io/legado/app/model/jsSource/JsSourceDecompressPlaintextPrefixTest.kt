package io.legado.app.model.jsSource

import cn.hutool.core.codec.Base64
import io.legado.app.data.entities.BookSource
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

class JsSourceDecompressPlaintextPrefixTest {

    private val engine = JsSourceEngine(
        BookSource(
            bookSourceUrl = "https://example.com/js-source-zlib",
            bookSourceName = "JS Source Zlib Header Test",
            mainJs = "function search(){return [];} function getChapters(){return [];} function getContent(){return '';}",
        )
    )

    @Test
    fun plainUtf8TextStartingWithLetterXReturnsAsIs() {
        // 0x78 是 ASCII 字母 'x'。注释承诺「未压缩输入按 UTF-8 原样返回」，只凭首字节 0x78 就按 zlib 解压会把这些纯文本抛 ZipException
        val samples = listOf(
            "x1 协议版本说明：未压缩正文内容",
            "x = 10; var y = 20; // uncompressed js payload",
            "x Yz uncompressed body starting with x",
            "xyz coordinates: 10, 20, 30",
        )
        for (s in samples) {
            assertEquals("未压缩输入（开头='x'）必须按 UTF-8 原样返回，实际输入=$s",
                s, engine.decompressBase64ToUtf8(Base64.encode(s.toByteArray(Charsets.UTF_8))))
        }
    }

    @Test
    fun allStandardZlibCompressionLevelsStillDecompress() {
        val value = "标准 zlib 正文内容与英文混合 abcdefghijklmno"
        for (level in listOf(Deflater.BEST_SPEED, Deflater.DEFAULT_COMPRESSION, Deflater.BEST_COMPRESSION)) {
            val bos = ByteArrayOutputStream()
            DeflaterOutputStream(bos, Deflater(level, false)).use {
                it.write(value.toByteArray(Charsets.UTF_8))
            }
            assertEquals("压缩级别 $level 的合法 zlib 流必须正常解压",
                value, engine.decompressBase64ToUtf8(Base64.encode(bos.toByteArray())))
        }
    }
}
