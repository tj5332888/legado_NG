package me.ag2s.epublib.util.commons.io

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class BomAndXmlEncodingTest {

    @Test
    fun unsortedBomListStillDetectsUtf32LeOverUtf16LeAndDoesNotMutateCallerArray() {
        // 模拟调用方未按长度排序传入：UTF_16LE(FF FE) 在 UTF_32LE(FF FE 00 00) 之前
        val callerBoms = arrayOf(ByteOrderMark.UTF_16LE, ByteOrderMark.UTF_32LE)
        val text = "<?xml version=\"1.0\"?><root>章节</root>"
        val payload = text.toByteArray(java.nio.charset.Charset.forName("UTF-32LE"))
        val bomBytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x00, 0x00)
        val full = bomBytes + payload

        val stream = BOMInputStream(ByteArrayInputStream(full), false, *callerBoms)
        assertEquals("UTF-32LE", stream.getBOMCharsetName())
        val rest = ByteArrayOutputStream()
        val buf = ByteArray(7)
        while (true) {
            val n = stream.read(buf, 0, buf.size)
            if (n < 0) break
            if (n > 0) rest.write(buf, 0, n)
        }
        assertArrayEquals(payload, rest.toByteArray())
        assertEquals(text, String(rest.toByteArray(), java.nio.charset.Charset.forName("UTF-32LE")))
        // 不应原地篡改调用方传入的数组顺序
        assertTrue(callerBoms[0] === ByteOrderMark.UTF_16LE)
        assertTrue(callerBoms[1] === ByteOrderMark.UTF_32LE)

        // XmlStreamReader 端到端识别 UTF-32LE 并正确解码中文
        val reader = XmlStreamReader(ByteArrayInputStream(full), true)
        assertEquals("UTF-32LE", reader.encoding)
        val chars = CharArray(256)
        val sb = StringBuilder()
        while (true) {
            val r = reader.read(chars)
            if (r < 0) break
            sb.append(chars, 0, r)
        }
        assertEquals(text, sb.toString())
    }

    @Test
    fun exactBomOnlyAndShortPrefixStreamsHaveCleanBoundariesAndLenZeroReturnsZero() {
        // 流长度恰好等于 2 字节 UTF-16LE BOM、但最大 BOM 长度为 4 字节（含 UTF_32LE）：
        // 原先 fbLength 会把读到的 EOF(-1) 也计进去变成 3
        val exactBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        val s = BOMInputStream(
            ByteArrayInputStream(exactBom), false,
            ByteOrderMark.UTF_16LE, ByteOrderMark.UTF_32LE
        )
        assertEquals("UTF-16LE", s.bomCharsetName)
        assertEquals(0, s.read(ByteArray(4), 0, 0)) // len==0 在 EOF 也必须返回 0
        assertEquals(-1, s.read())
        assertEquals(0L, s.skip(10))

        // 仅 1 字节前缀 0xFF（不是完整 BOM）：必须原样保留该字节
        val oneByte = BOMInputStream(
            ByteArrayInputStream(byteArrayOf(0xFF.toByte())), false,
            ByteOrderMark.UTF_16LE, ByteOrderMark.UTF_32LE
        )
        assertNull(oneByte.bomCharsetName)
        assertEquals(0xFF, oneByte.read())
        assertEquals(-1, oneByte.read())

        // 空流
        val empty = BOMInputStream(ByteArrayInputStream(ByteArray(0)), false, ByteOrderMark.UTF_8)
        assertFalse(empty.hasBOM())
        assertEquals(-1, empty.read())
        assertEquals(0, empty.read(ByteArray(4), 0, 0))

        // 无 BOM 前缀非零起始字节正常透传
        val normal = BOMInputStream(ByteArrayInputStream(byteArrayOf(0x3C, 0x61, 0x3E)), false, ByteOrderMark.UTF_8)
        assertNull(normal.bomCharsetName)
        assertArrayEquals(byteArrayOf(0x3C, 0x61, 0x3E), normal.readBytes())
    }

    @Test
    fun httpContentTypeCharsetParameterIsCaseInsensitive() {
        assertEquals("UTF-8", XmlStreamReader.getContentTypeEncoding("application/xml; charset=utf-8"))
        assertEquals("UTF-8", XmlStreamReader.getContentTypeEncoding("application/xml; Charset=\"utf-8\""))
        assertEquals("GBK", XmlStreamReader.getContentTypeEncoding("text/xml; CHARSET = GBK".replace(" = ", "=")))
        assertNull(XmlStreamReader.getContentTypeEncoding("application/xml"))
    }
}
