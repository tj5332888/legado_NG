package io.legado.app.lib.mobi

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.io.path.createTempDirectory

/** 纯 JVM 测试：PDB 偏移解码/通道完整读取 与 MOBI EXTH 记录边界解析 */
class MobiBinaryAndExthTest {

    @Test
    fun decodeRecordOffsetsBigEndianUnsignedBytes() {
        val table = ByteArray(24)
        ByteBuffer.wrap(table).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0, 78); putInt(4, 0) // attr field ignored
            putInt(8, 500); putInt(12, 0)
            putInt(16, 2048); putInt(20, 0)
        }
        val offsets = decodeRecordOffsets(3, table)
        assertArrayEquals(intArrayOf(78, 500, 2048), offsets)
    }

    @Test
    fun readChannelBytesReadsFullArrayAcrossPositions() {
        val dir = createTempDirectory("pdb-ch-read-").toFile()
        try {
            val file = java.io.File(dir, "test.bin")
            val raw = ByteArray(100_000) { (it % 251).toByte() }
            file.writeBytes(raw)
            RandomAccessFile(file, "r").use { raf ->
                val ch = raf.channel
                val dest = ByteArray(50_000)
                val n = readChannelBytes(ch, dest, position = 30_000L)
                assertEquals(50_000, n)
                assertArrayEquals(raw.copyOfRange(30_000, 80_000), dest)
                // 请求超出 EOF 只返回真实字节数，不返回假满长度
                val tail = ByteArray(1000)
                assertEquals(500, readChannelBytes(ch, tail, position = raw.size - 500L))
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun readExthHandlesTrailingPaddingAndMalformedLengthsGracefully() {
        val m = MobiReader::class.java.getDeclaredMethod("readExth", ByteBuffer::class.java)
        m.isAccessible = true

        fun buildExth(records: List<ByteArray>, trailing: ByteArray = byteArrayOf(0, 0, 0, 0)): ByteBuffer {
            val body = records.fold(ByteArray(0)) { acc, b -> acc + b }
            val total = 12 + body.size + trailing.size
            val out = ByteArray(total)
            val buf = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)
            buf.put(byteArrayOf('E'.code.toByte(), 'X'.code.toByte(), 'T'.code.toByte(), 'H'.code.toByte()))
            buf.putInt(total)
            buf.putInt(records.size)
            buf.put(body)
            buf.put(trailing)
            // slice() 模拟 MobiReader 传入的 buffer，limit 即 EXTH 块大小
            return ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)
        }

        fun stringRec(type: Int, text: String): ByteArray {
            val data = text.toByteArray(Charsets.UTF_8)
            val b = ByteArray(8 + data.size)
            val bb = ByteBuffer.wrap(b).order(ByteOrder.BIG_ENDIAN)
            bb.putInt(type); bb.putInt(8 + data.size)
            System.arraycopy(data, 0, b, 8, data.size)
            return b
        }

        fun uintRec(type: Int, v: Int): ByteArray {
            val b = ByteArray(12)
            val bb = ByteBuffer.wrap(b).order(ByteOrder.BIG_ENDIAN)
            bb.putInt(type); bb.putInt(12); bb.putInt(v)
            return b
        }

        // 正常 title(503)、两个 creator(100)、boundary uint(121) + 尾部 4 字节 0 填充（4 字节填充不足 8 字节头原会在下一次循环前检查失败但原实现循环到 count 没事；若 count 多写则测试截断保护）
        val valid = buildExth(
            listOf(stringRec(503, "测试标题"), stringRec(100, "作者A"), stringRec(100, "作者B"), uintRec(121, 42)),
            trailing = byteArrayOf(0, 0, 0, 0)
        )
        val map = m.invoke(MobiReader(), valid) as Map<String, Any>
        assertEquals("测试标题", map["title"])
        assertEquals(listOf("作者A", "作者B"), map["creator"])
        assertEquals(42, map["boundary"])

        // 声明 count=5（比实际多 3 条）且尾部是 12 字节非法 0 记录（type=0, length=0）——原实现 length=0 不前进 offset 但至少 type 0 不在 map 中；
        // 真正危险的是 length < 8 的正数（如 length=4）或非零负溢出 length，验证能干净停止不抛异常且保留前面的有效 title
        val badLenBody = ByteArray(8)
        ByteBuffer.wrap(badLenBody).order(ByteOrder.BIG_ENDIAN).putInt(101).putInt(4) // length=4 < 8
        val badArr = ByteArray(12) + stringRec(503, "有效标题") + badLenBody
        val badBuf = ByteBuffer.wrap(badArr).order(ByteOrder.BIG_ENDIAN)
        badBuf.putInt(0, 0x45585448) // "EXTH"
        badBuf.putInt(4, badArr.size)
        badBuf.putInt(8, 2) // 声称 2 条记录，第 2 条 length=4 非法
        val map2 = m.invoke(MobiReader(), badBuf) as Map<String, Any>
        assertEquals("有效标题", map2["title"])
    }
}
