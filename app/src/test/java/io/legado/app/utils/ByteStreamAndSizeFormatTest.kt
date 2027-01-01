package io.legado.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

/** 纯 JVM 测试：KMP 字节查找、流式 JSON 判断与文件大小格式化 */
class ByteStreamAndSizeFormatTest {

    private class ShortReadStream(private val data: ByteArray) : InputStream() {
        private var pos = 0
        override fun read(): Int = if (pos < data.size) data[pos++].toInt() and 0xFF else -1
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (pos >= data.size) return -1
            val n = minOf(len, 3, data.size - pos) // 每次最多只给 3 字节且不越过末尾
            System.arraycopy(data, pos, b, off, n)
            pos += n
            return n
        }
        override fun available(): Int = 0 // 模拟 available 不可信返回 0
    }

    @Test
    fun kmpIndexOfHandlesEmptyPatternAndBounds() {
        val data = "abcdefabc".toByteArray()
        assertEquals(2, data.indexOf("cde".toByteArray()))
        assertEquals(0, data.indexOf("ab".toByteArray()))
        assertEquals(3, data.indexOf(ByteArray(0), start = 3)) // 空模式返回起始位置（旧实现 pattern[0] 越界崩溃）
        assertEquals(-1, data.indexOf("zzz".toByteArray()))
        assertEquals(-1, data.indexOf("abc".toByteArray(), start = -1, stop = 5))
        assertEquals(-1, data.indexOf("abc".toByteArray(), start = 4, stop = 2))
        assertEquals(-1, data.indexOf("abc".toByteArray(), start = 0, stop = 999))
    }

    @Test
    fun inputStreamIsJsonAccurateOnTinyLargeBomAndAdversarialStreams() {
        // 短 JSON（远小于原 128 字节缓冲）——旧实现 String(128字节数组) 尾部带 NUL 且重复拼接导致 endsWith("}") 失败
        assertTrue(ByteArrayInputStream("""{"code":0}""".toByteArray()).isJson())
        assertTrue(ByteArrayInputStream("""[1,2,3]""".toByteArray()).isJson())
        // 带 UTF-8 BOM 与首尾换行空白的 JSON
        val bomJson = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "\n  {\"ok\":true}\r\n".toByteArray(Charsets.UTF_8)
        assertTrue(ByteArrayInputStream(bomJson).isJson())

        // available() 返回 0 且每次短读 3 字节的流
        assertTrue(ShortReadStream("""{"k":"中文值"}""".toByteArray(Charsets.UTF_8)).isJson())

        // 非 JSON 文本、花括号不匹配、空白、null
        assertFalse(ByteArrayInputStream("plain text".toByteArray()).isJson())
        assertFalse(ByteArrayInputStream("""{"unclosed": 1""".toByteArray()).isJson())
        assertFalse(ByteArrayInputStream("   \n ".toByteArray()).isJson())
        assertFalse(ByteArrayInputStream("""{"a":1}""".toByteArray()).isJson().not())
        assertFalse((null as InputStream?).isJson())

        // 大于 128KB 的大 JSON 数组也能靠首尾非空白判定准确返回 true（O(1) 内存不截断）
        val big = ("[" + (0 until 20000).joinToString(",") { "\"item$it\"" } + "]").toByteArray()
        assertTrue(big.size > 128_000)
        assertTrue(ByteArrayInputStream(big).isJson())
    }

    @Test
    fun formatFileSizeExactPowersAndUnits() {
        assertEquals("0", ConvertUtils.formatFileSize(0))
        assertEquals("512 b", ConvertUtils.formatFileSize(512))
        assertEquals("1 kb", ConvertUtils.formatFileSize(1024))
        assertEquals("1.5 kb", ConvertUtils.formatFileSize(1536))
        // 1MB 必须正好是 1 M（旧 log10 浮点截断算出 digitGroups=1 显示成 1,024 kb）
        assertEquals("1 M", ConvertUtils.formatFileSize(1048576))
        assertEquals("1 G", ConvertUtils.formatFileSize(1073741824))
        assertEquals("1 T", ConvertUtils.formatFileSize(1099511627776))
        assertEquals("1 P", ConvertUtils.formatFileSize(1125899906842624)) // PB 级也不数组越界
    }
}
