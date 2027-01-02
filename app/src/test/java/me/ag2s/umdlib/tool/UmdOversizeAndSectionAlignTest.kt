package me.ag2s.umdlib.tool

import me.ag2s.umdlib.umd.UmdReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

class UmdOversizeAndSectionAlignTest {

    private class LeWriter {
        val out = ByteArrayOutputStream()
        fun byte(v: Int) { out.write(v and 0xFF) }
        fun shortLe(v: Int) { byte(v); byte(v ushr 8) }
        fun intLe(v: Int) { byte(v); byte(v ushr 8); byte(v ushr 16); byte(v ushr 24) }
        fun bytes(b: ByteArray) { out.write(b) }
        fun toByteArray(): ByteArray = out.toByteArray()
    }

    private class OversizeGuardInputStream(private val data: ByteArray) : InputStream() {
        private var pos = 0
        var maxBufferLenSeen = 0

        override fun read(): Int = if (pos >= data.size) -1 else data[pos++].toInt() and 0xFF

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            maxBufferLenSeen = maxOf(maxBufferLenSeen, b.size)
            if (b.size > 16 * 1024 * 1024) {
                throw AssertionError("解析器为畸形小文件预分配了超大字节数组: ${b.size}")
            }
            if (len == 0) return 0
            if (pos >= data.size) return -1
            val n = minOf(len, data.size - pos)
            System.arraycopy(data, pos, b, off, n)
            pos += n
            return n
        }
    }

    @Test
    fun gigabyteDeclaredAdditionalSectionFailsWithCheckedIOExceptionWithoutHugeAllocation() {
        val w = LeWriter()
        w.intLe(0xde9a9b89.toInt()) // magic
        // 主节 129：设置 _AdditionalCheckNumber=7（payload 4 字节，lenByte=9）
        w.byte(35); w.shortLe(129); w.byte(0); w.byte(9); w.intLe(7)
        // 附加节：$ (36), additionalCheckNumber=99（与 7 不同）, lengthField = 1GB + 9（length = 1GB）
        w.byte(36); w.intLe(99); w.intLe(0x40000000 + 9)
        w.bytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))

        val input = OversizeGuardInputStream(w.toByteArray())
        val thrown = runCatching { UmdReader().read(input) }.exceptionOrNull()
        assertTrue("应抛出受检 IOException 而非 AssertionError/OutOfMemoryError，实际为 $thrown", thrown is IOException)
        assertTrue("解析失败前不得分配超大字节数组，最大数组长度=${input.maxBufferLenSeen}", input.maxBufferLenSeen <= 1024 * 1024)
    }

    @Test
    fun mainSectionWithExtraTrailingPayloadBytesStaysAlignedForFollowingTitle() {
        val w = LeWriter()
        w.intLe(0xde9a9b89.toInt())
        // 主节 1（版本节，readSection 固定消费 3 字节），声明 length=5（lenByte=10），多出 2 字节填充
        w.byte(35); w.shortLe(1); w.byte(1); w.byte(10)
        w.bytes(byteArrayOf(1, 0x11, 0x22, 0x33, 0x44))
        // 紧跟书名主节 2
        val titleBytes = "错位后书名".toByteArray(Charsets.UTF_16LE)
        w.byte(35); w.shortLe(2); w.byte(0); w.byte(titleBytes.size + 5)
        w.bytes(titleBytes)
        w.byte(0)

        val book = UmdReader().read(ByteArrayInputStream(w.toByteArray()))
        assertEquals("错位后书名", book.header.title)
    }

    @Test
    fun negativeSectionLengthByteThrowsCheckedIOException() {
        val w = LeWriter()
        w.intLe(0xde9a9b89.toInt())
        // lenByte = 3 -> length = 3 - 5 = -2
        w.byte(35); w.shortLe(2); w.byte(0); w.byte(3)
        w.bytes(byteArrayOf(1, 2, 3, 4))
        val thrown = runCatching { UmdReader().read(ByteArrayInputStream(w.toByteArray())) }.exceptionOrNull()
        assertTrue("负节长应抛受检 IOException，实际为 $thrown", thrown is IOException)
    }
}
