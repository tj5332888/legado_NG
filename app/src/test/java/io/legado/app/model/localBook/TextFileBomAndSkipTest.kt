package io.legado.app.model.localBook

import io.legado.app.utils.Utf8BomUtils
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.InputStream

class TextFileBomAndSkipTest {

    /** 首读最多给 1 字节、后续最多给 2 字节，且 skip() 每次最多只跳 1 字节的极端短读短跳流 */
    private class SevereShortStream(private val data: ByteArray) : InputStream() {
        private var pos = 0
        private var firstBulk = true
        override fun read(): Int = if (pos >= data.size) -1 else data[pos++].toInt() and 0xFF
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (pos >= data.size) return -1
            val cap = if (firstBulk) 1 else 2
            firstBulk = false
            val n = minOf(len, cap, data.size - pos)
            System.arraycopy(data, pos, b, off, n)
            pos += n
            return n
        }
        override fun skip(n: Long): Long {
            if (n <= 0 || pos >= data.size) return 0L
            pos++ // 每次最多只跳 1 字节
            return 1L
        }
    }

    private fun invokePreparePrefix(input: InputStream, buffer: ByteArray): Pair<Long, Int> {
        val cls = Class.forName("io.legado.app.model.localBook.TextFileKt")
        val m = cls.declaredMethods.firstOrNull { it.name.startsWith("prepareTextFileBomPrefix") }
        if (m != null) {
            m.isAccessible = true
            return m.invoke(null, input, buffer) as Pair<Long, Int>
        }
        // 基线旧代码原始内联实现等价模拟（bis.read(buffer,0,3) 单次读 + 写死 bufferStart=3）
        var curOffset = 0L
        var bufferStart = 3
        input.read(buffer, 0, 3)
        if (Utf8BomUtils.hasBom(buffer)) {
            bufferStart = 0
            curOffset = 3L
        }
        return curOffset to bufferStart
    }

    private fun invokeSkipFully(input: InputStream, bytes: Long): Long {
        val cls = Class.forName("io.legado.app.model.localBook.TextFileKt")
        val m = cls.declaredMethods.firstOrNull { it.name.startsWith("skipInputBytesFully") }
        if (m != null) {
            m.isAccessible = true
            return m.invoke(null, input, bytes) as Long
        }
        return input.skip(bytes) // 旧代码单次 skip 返回实际值
    }

    @Test
    fun bomPrefixUnderSevereShortReadsDoesNotInsertZeroHolesOrMissBom() {
        val body = "第一章正文内容一二三四五".toByteArray(Charsets.UTF_8) + "abcdef".toByteArray(Charsets.US_ASCII)
        // 1) 带 UTF-8 BOM + 短读流
        val bomBytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + body
        val s1 = SevereShortStream(bomBytes)
        val buf1 = ByteArray(512)
        val (off1, bs1) = invokePreparePrefix(s1, buf1)
        // 模拟 TextFile 主循环把后续流字节读到 buffer[bufferStart..]
        var totalValid = bs1
        while (true) {
            val n = s1.read(buf1, totalValid, buf1.size - totalValid)
            if (n <= 0) break
            totalValid += n
        }
        assertEquals("BOM 场景 curOffset 必须为 3，buffer 有效字节数等于实际读到的非 BOM 正文长度",
            body.size, totalValid)
        assertEquals(3L, off1)
        val reconstructed = String(buf1, 0, totalValid, Charsets.UTF_8)
        assertEquals(String(body, Charsets.UTF_8), reconstructed)
        assertEquals(bomBytes.size.toLong(), off1 + totalValid.toLong())

        // 2) 无 BOM + 首读短读流：预置字节 + 后续读取必须无缝还原完整原文件
        val s2 = SevereShortStream(body)
        val buf2 = ByteArray(512)
        val (off2, bs2) = invokePreparePrefix(s2, buf2)
        var readCount: Int
        var total2 = bs2
        while (s2.read(buf2, total2, buf2.size - total2).also { readCount = it } > 0) {
            total2 += readCount
        }
        assertEquals(0L, off2)
        assertEquals("无 BOM 短读首读时不能在 buffer 里留下 0 字节空洞", body.size, total2)
        assertEquals(String(body, Charsets.UTF_8), String(buf2, 0, total2, Charsets.UTF_8))
    }

    @Test
    fun skipFullySkipsExactTargetOnShortSkippingStream() {
        val data = ByteArray(300) { (it % 200 + 1).toByte() }
        val s = SevereShortStream(data)
        val skipped = invokeSkipFully(s, 123L)
        assertEquals(123L, skipped)
        assertEquals("跳过 123 字节后下一字节必须是 data[123]", data[123].toInt() and 0xFF, s.read())
    }
}
