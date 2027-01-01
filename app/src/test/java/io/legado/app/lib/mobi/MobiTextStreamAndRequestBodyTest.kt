package io.legado.app.lib.mobi

import android.os.ParcelFileDescriptor
import io.legado.app.lib.mobi.entities.MobiEntryHeaders
import io.legado.app.lib.mobi.entities.MobiHeader
import io.legado.app.lib.mobi.entities.PalmDocHeader
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class MobiTextStreamAndRequestBodyTest {

    private fun buildMobi(textRecords: List<ByteArray>): Pair<PDBFile, ParcelFileDescriptor> {
        val dir = createTempDirectory("mobi-stream-test").toFile()
        val file = File(dir, "test.mobi")
        val recordCount = 1 + textRecords.size // 记录 0 为 PalmDOC 占位，正文记录从 1 开始
        val dataStart = 78 + recordCount * 8
        val totalSize = dataStart + textRecords.sumOf { it.size } + 16
        val bytes = ByteArray(totalSize)
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        "BOOK".toByteArray().copyInto(bytes, 60)
        "MOBI".toByteArray().copyInto(bytes, 64)
        bb.putShort(76, recordCount.toShort())

        var pos = dataStart
        // 记录 0：16 字节占位
        bb.putInt(78, pos)
        bb.putInt(82, 0)
        pos += 16
        textRecords.forEachIndexed { i, rec ->
            val entryPos = 78 + (i + 1) * 8
            bb.putInt(entryPos, pos)
            bb.putInt(entryPos + 4, 0)
            rec.copyInto(bytes, pos)
            pos += rec.size
        }

        file.writeBytes(bytes)
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return PDBFile(pfd) to pfd
    }

    private fun createBook(pdb: PDBFile, numTextRecords: Int): MobiBook {
        val headers = MobiEntryHeaders(
            palmdoc = PalmDocHeader(
                compression = 1, numTextRecords = numTextRecords,
                recordSize = 4096, encryption = 0
            ),
            mobi = MobiHeader(
                identifier = "MOBI", length = 232, type = 2, encoding = 65001, uid = 1,
                version = 6, titleOffset = 0, titleLength = 4, localeRegion = 0,
                localeLanguage = 0, resourceStart = 0, huffcdic = 0, numHuffcdic = 0,
                exthFlag = 0, trailingFlags = 0, indx = 0, title = "测试", languege = "zh"
            ),
            exth = emptyMap(),
            kf8 = null
        )
        return object : MobiBook(pdb, headers, 0, 0) {}
    }

    @Test
    fun getTextRecordRejectsNegativeIndexInsteadOfReadingHeaderRecord() {
        val records = listOf(byteArrayOf(65, 66), byteArrayOf(67, 68))
        val (pdb, pfd) = buildMobi(records)
        try {
            val book = createBook(pdb, records.size)
            assertThrows(IndexOutOfBoundsException::class.java) { book.getTextRecord(-1) }
            assertThrows(IndexOutOfBoundsException::class.java) { book.getTextRecord(records.size) }
            assertArrayEquals(byteArrayOf(65, 66), book.getTextRecord(0))
        } finally {
            pdb.close()
            pfd.close()
        }
    }

    @Test
    fun textStreamReadsAcrossEmptyRecordsAndHandlesSkipBoundsExact() {
        val records = listOf(
            byteArrayOf('A'.code.toByte(), 'B'.code.toByte()),
            ByteArray(0),
            "CDEFG".toByteArray(Charsets.US_ASCII),
            ByteArray(0),
            "HIJ".toByteArray(Charsets.US_ASCII)
        )
        val (pdb, pfd) = buildMobi(records)
        try {
            val book = createBook(pdb, records.size)
            val expectedAll = "ABCDEFGHIJ".toByteArray(Charsets.US_ASCII)

            // 连续读完整流必须跨过中间的 0 字节空记录，不能提前 EOF
            val fullRead = book.getTextRecordInputStream().use { it.readBytes() }
            assertArrayEquals("中间含空文本记录时不能提前 EOF 丢掉后续正文", expectedAll, fullRead)

            // 批量读跨记录一次读满 5 字节
            val bulkStream = book.getTextRecordInputStream()
            val buf = ByteArray(5)
            val n = bulkStream.read(buf, 0, 5)
            assertEquals(5, n)
            assertArrayEquals("ABCDE".toByteArray(Charsets.US_ASCII), buf)
            assertEquals(5, bulkStream.available())
            assertEquals(0, bulkStream.read(ByteArray(4), 0, 0)) // len=0 契约
            bulkStream.close()

            // 边界 skip：跨越空记录精确跳到目标位置
            val skipStream = book.getTextRecordInputStream()
            assertEquals(4L, skipStream.skip(4L))
            assertEquals("跳过前 4 字节 A-D 后下一字节应为 E", 'E'.code, skipStream.read())
            assertEquals(5, skipStream.available()) // 剩 F,G,H,I,J

            // 负数 skip 契约返回 0 且不改变剩余量（旧实现返回负数并虚增 available）
            val negBefore = skipStream.available()
            assertEquals(0L, skipStream.skip(-5L))
            assertEquals(negBefore, skipStream.available())

            // 超大 Long skip（旧 n.toInt() 溢出成 -1 返回负数跳过结果）：应跳到末尾返回真实跳过字节数
            val toEnd = skipStream.skip(Long.MAX_VALUE)
            assertEquals(5L, toEnd) // 跳过剩余 F,G,H,I,J 共 5 字节
            assertEquals(0, skipStream.available())
            assertEquals(-1, skipStream.read())
            skipStream.close()
        } finally {
            pdb.close()
            pfd.close()
        }
    }
}
