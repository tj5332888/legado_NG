package me.ag2s.umdlib.tool

import me.ag2s.umdlib.umd.UmdReader
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream

class UmdStreamAndAlignmentTest {

    /** 模拟每次批量 read 最多只返回 maxChunk 字节的短读输入流 */
    private class ShortReadInputStream(private val data: ByteArray, private val maxChunk: Int) : InputStream() {
        private var pos = 0
        override fun read(): Int = if (pos >= data.size) -1 else data[pos++].toInt() and 0xFF
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (pos >= data.size) return -1
            val n = minOf(len, maxChunk, data.size - pos)
            System.arraycopy(data, pos, b, off, n)
            pos += n
            return n
        }
    }

    private class LeWriter {
        val out = ByteArrayOutputStream()
        fun byte(v: Int) { out.write(v and 0xFF) }
        fun shortLe(v: Int) { byte(v); byte(v ushr 8) }
        fun intLe(v: Int) { byte(v); byte(v ushr 8); byte(v ushr 16); byte(v ushr 24) }
        fun bytes(b: ByteArray) { out.write(b) }
        fun toByteArray(): ByteArray = out.toByteArray()
    }

    @Test
    fun shortReadsFillBuffersFullyAndEofThrowsWithoutAdvancingOffset() {
        // 0x88776655 (LE: 55 66 77 88) + 0x1122 (LE: 22 11) + 5 字节数组
        val raw = byteArrayOf(0x55, 0x66, 0x77, 0x88.toByte(), 0x22, 0x11, 1, 2, 3, 4, 5)
        val sr = StreamReader(ShortReadInputStream(raw, 2))
        assertEquals(0x88776655.toInt(), sr.readIntLe())
        assertEquals(0x1122.toShort(), sr.readShortLe())
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5), sr.readBytes(5))
        assertEquals(11L, sr.getOffset())

        // 截断流只剩 2 字节却要读 4 字节 int：必须抛 EOFException，且 offset 只按真实读到的 2 字节前进
        val trunc = StreamReader(ByteArrayInputStream(byteArrayOf(0x34, 0x12)))
        val e = assertThrows(EOFException::class.java) { trunc.readIntLe() }
        assertNotNull(e)
        assertEquals("EOF 时 offset 只能累计实际读到的字节", 2L, trunc.getOffset())

        // EOF 处 readByte / readUint8 必须抛 EOFException 且 offset 不变（旧代码返回 0 且 offset+1）
        val atEof = StreamReader(ByteArrayInputStream(byteArrayOf(0x07)))
        assertEquals(7.toShort(), atEof.readUint8())
        assertThrows(EOFException::class.java) { atEof.readByte() }
        assertThrows(EOFException::class.java) { atEof.readUint8() }
        assertEquals(1L, atEof.getOffset())

        // readBytes(0) 返回非 null 空数组
        val zero = StreamReader(ByteArrayInputStream(ByteArray(0)))
        val empty = zero.readBytes(0)
        assertNotNull(empty)
        assertEquals(0, empty.size)
        assertEquals(0L, zero.getOffset())

        // 单字节非零高位无符号语义
        val unsigned = StreamReader(ByteArrayInputStream(byteArrayOf(0xFF.toByte())))
        assertEquals(255, unsigned.readUint8().toInt())
    }

    @Test
    fun unknownAdditionalSectionPayloadDoesNotDesyncFollowingMainSection() {
        // 构造合法 UMD 主节 3(作者) + 未知类型附加节(0x24 段，对应 segType=3 走 default 分支)
        // 紧跟主节 2(书名) —— 未知附加节的 8 字节负载若不被跳过，后续主节 2 会被漏读
        val w = LeWriter()
        w.intLe(0xde9a9b89.toInt()) // UMD magic
        // 主节 3：'#'=35, segType=3, flag=0, lenByte=2+5=7，2 字节 UTF-16LE 作者 "测"(0x4B4B)
        w.byte(35); w.shortLe(3); w.byte(0); w.byte(7)
        w.bytes("测".toByteArray(Charsets.UTF_16LE))
        // 附加节 1（未知 default 分支）：'#'+1 = 36('$'), checkNum=777, lenField=8+9=17，8 字节负载首字节故意为 0x01
        w.byte(36); w.intLe(777); w.intLe(17)
        w.bytes(byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08))
        // 下一个主节 2（书名）：'#'=35, segType=2, flag=0, lenByte=8+5=13（4 个汉字 8 字节）
        val titleBytes = "后续书名".toByteArray(Charsets.UTF_16LE)
        w.byte(35); w.shortLe(2); w.byte(0); w.byte(titleBytes.size + 5)
        w.bytes(titleBytes)
        // 结束标记字节（非 35 非 36）
        w.byte(0)

        val book = UmdReader().read(ByteArrayInputStream(w.toByteArray()))
        assertEquals("测", book.header.author)
        assertEquals("未知附加节负载必须被完整消费，后续书名节才能正常解析", "后续书名", book.header.title)
    }

    @Test
    fun additionalImageListSectionPayloadAlsoConsumedForAlignment() {
        // 主节 14 后面跟一个同类型附加节（case 14 图片列表，原实现注释掉了读取代码未跳过负载）
        val w = LeWriter()
        w.intLe(0xde9a9b89.toInt())
        // 主节 14：readSection case 14 读 1 字节 -> length 字段需匹配实际读取量
        // 主节长度 len = readUint8() - 5；case 14 固定读 1 字节（num3），length 设为 1 时 lenByte = 6
        w.byte(35); w.shortLe(14); w.byte(0); w.byte(6); w.byte(0x55)
        // 附加节（segType=14 走 case 14）：12 字节图片数据，首字节 0x09（非 $）
        w.byte(36); w.intLe(888); w.intLe(12 + 9)
        w.bytes(ByteArray(12) { (it + 1).toByte() })
        // 后续主节 2（书名）
        val titleBytes = "对齐后书名".toByteArray(Charsets.UTF_16LE)
        w.byte(35); w.shortLe(2); w.byte(0); w.byte(titleBytes.size + 5)
        w.bytes(titleBytes)
        w.byte(0)

        val book = UmdReader().read(ByteArrayInputStream(w.toByteArray()))
        assertEquals("对齐后书名", book.header.title)
    }
}
