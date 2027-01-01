package io.legado.app.model.localBook

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import kotlin.io.path.createTempDirectory

/** 纯 JVM 测试：TXT 正文区间精确读取（对抗短读/短跳流） */
class TextFileExactReadTest {

    /** 模拟最坏情况流：skip 每次只跳约 1/3，read 每次最多返回 7 字节 */
    private class AdversarialInputStream(private val data: ByteArray) : InputStream() {
        private var pos = 0
        override fun read(): Int = if (pos < data.size) data[pos++].toInt() and 0xFF else -1
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (pos >= data.size) return -1
            val n = minOf(len, 7, data.size - pos)
            System.arraycopy(data, pos, b, off, n)
            pos += n
            return n
        }
        override fun skip(n: Long): Long {
            val s = minOf(n / 3 + 1, data.size.toLong() - pos).coerceAtLeast(0L)
            pos += s.toInt()
            return s
        }
    }

    /** skip 永远返回 0 的极端流，验证跳过循环通过 read 兜底不死循环 */
    private class ZeroSkipInputStream(private val delegate: ByteArrayInputStream) : InputStream() {
        override fun read(): Int = delegate.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int = delegate.read(b, off, len)
        override fun skip(n: Long): Long = 0L
    }

    @Test
    fun shortReadsAndShortSkipsNeverProduceZeroFilledHoles() {
        val text = ("章节正文测试ABC中文🎉\n").repeat(10_000)
        val bytes = text.toByteArray(Charsets.UTF_8)

        // 测试多个精确字节区间（含跨 8192/64KB 边界）
        for ((start, end) in listOf(0L to 137L, 1L to 4097L, 8191L to 16403L, 100_000L to 200_003L)) {
            val s = start.toInt()
            val e = minOf(end.toInt(), bytes.size)
            val expected = bytes.copyOfRange(s, e)
            val got = readExactBytesAt(AdversarialInputStream(bytes), start, (end - start).toInt())
            assertArrayEquals("区间 [$start, $end) 必须逐字节一致且无 0x00 空洞", expected, got)
            assertEquals(expected.size, got.size)
        }
    }

    @Test
    fun zeroSkipStreamAdvancesViaReadsAndTerminates() {
        val bytes = ByteArray(200) { (it % 251).toByte() }
        val stream = ZeroSkipInputStream(ByteArrayInputStream(bytes))
        val got = readExactBytesAt(stream, start = 50L, count = 20)
        assertArrayEquals(bytes.copyOfRange(50, 70), got)
    }

    @Test
    fun utf8MultibyteExactSlicesDecodeCleanlyAndTruncatedStreamHasNoTailGarbage() {
        val unit = "汉字测试🎉段落"
        val text = unit.repeat(100)
        val fullBytes = text.toByteArray(Charsets.UTF_8)
        // 找到子串在字节数组中的精确起止位置
        val sub = unit.repeat(20)
        val marker = text.indexOf(sub)
        val charBytesBefore = text.substring(0, marker).toByteArray(Charsets.UTF_8).size
        val subBytes = sub.toByteArray(Charsets.UTF_8)
        val got = readExactBytesAt(AdversarialInputStream(fullBytes), charBytesBefore.toLong(), subBytes.size)
        assertEquals(sub, String(got, Charsets.UTF_8))

        // 请求区间超出 EOF：只返回真实读到的字节，不带尾部 0 填充
        val lastStart = (fullBytes.size - 10).toLong()
        val beyond = readExactBytesAt(AdversarialInputStream(fullBytes), lastStart, 500)
        assertEquals(10, beyond.size)
        assertArrayEquals(fullBytes.copyOfRange(fullBytes.size - 10, fullBytes.size), beyond)

        // start 超出 EOF：返回空数组
        assertEquals(0, readExactBytesAt(ByteArrayInputStream(fullBytes), fullBytes.size + 100L, 20).size)
    }

    @Test
    fun bufferedFileStreamOverOneMbFileReadsExactRanges() {
        val dir = createTempDirectory("txt-exact-read-").toFile()
        try {
            val file = File(dir, "sample.txt")
            val raw = ("第" + "文".repeat(50) + "\n").repeat(20_000).toByteArray(Charsets.UTF_8) // >1MB
            file.writeBytes(raw)
            val starts = listOf(0L, 7L, 8192L, 524_288L, (raw.size - 1024).toLong())
            for (st in starts) {
                BufferedInputStream(FileInputStream(file)).use { bis ->
                    val got = readExactBytesAt(bis, st, 1024)
                    val expected = raw.copyOfRange(st.toInt(), minOf(raw.size, st.toInt() + 1024))
                    assertArrayEquals(expected, got)
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
