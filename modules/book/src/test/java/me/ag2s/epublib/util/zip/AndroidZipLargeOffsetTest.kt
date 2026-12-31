package me.ag2s.epublib.util.zip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidZipLargeOffsetTest {

    private fun leBytes(value: Long): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 24) and 0xFF).toByte(),
    )

    @Test
    fun readLeUInt32ReturnsUnsignedLongBeyondSignedIntMax() {
        assertEquals(0L, AndroidZipFile.readLeUInt32(leBytes(0L), 0))
        assertEquals(2147483647L, AndroidZipFile.readLeUInt32(leBytes(0x7FFFFFFFL), 0))
        // 超过 2GB 的有符号分界点 0x80000000，有符号 int 读出来会是 -2147483648
        assertEquals(2147483648L, AndroidZipFile.readLeUInt32(leBytes(0x80000000L), 0))
        assertEquals(2200000000L, AndroidZipFile.readLeUInt32(leBytes(2200000000L), 0))
        assertEquals(4294967295L, AndroidZipFile.readLeUInt32(leBytes(0xFFFFFFFFL), 0))
    }

    @Test
    fun readLeUInt32ReadsFromNonZeroBufferOffset() {
        val buf = byteArrayOf(0x55, 0x66, 0, 0, 0, 0, 0x77)
        val raw = leBytes(3_000_000_000L)
        System.arraycopy(raw, 0, buf, 2, 4)
        assertEquals(3_000_000_000L, AndroidZipFile.readLeUInt32(buf, 2))
    }

    @Test
    fun entryLocalHeaderOffsetIsLongAndCheckLocalHeaderArithmeticStaysPositive() {
        val entry = AndroidZipEntry("chapter_99.xhtml", 16)
        entry.offset = 2_300_000_000L
        assertEquals(2_300_000_000L, entry.offset)
        // checkLocalHeader 中的数据起点公式 entry.offset + LOCHDR + extraLen 在 long 运算下保持正数
        val dataStart = entry.offset + ZipConstants.LOCHDR + entry.nameLen
        assertTrue(dataStart > 2_300_000_000L)
        assertEquals(2_300_000_000L + 30L + 16L, dataStart)
    }
}
