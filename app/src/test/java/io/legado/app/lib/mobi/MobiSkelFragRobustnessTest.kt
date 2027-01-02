package io.legado.app.lib.mobi

import android.os.ParcelFileDescriptor
import io.legado.app.lib.mobi.entities.KF8Header
import io.legado.app.lib.mobi.entities.MobiEntryHeaders
import io.legado.app.lib.mobi.entities.MobiHeader
import io.legado.app.lib.mobi.entities.PalmDocHeader
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class MobiSkelFragRobustnessTest {

    private fun u16be(b: ByteArray, o: Int, v: Int) {
        b[o] = (v ushr 8 and 0xFF).toByte(); b[o + 1] = (v and 0xFF).toByte()
    }

    private fun u32be(b: ByteArray, o: Int, v: Int) {
        b[o] = (v ushr 24 and 0xFF).toByte(); b[o + 1] = (v ushr 16 and 0xFF).toByte()
        b[o + 2] = (v ushr 8 and 0xFF).toByte(); b[o + 3] = (v and 0xFF).toByte()
    }

    private fun mainIndxWithTagx(numChildRecords: Int, tags: List<IntArray>, numCncx: Int = 0): ByteArray {
        val tagx = ByteArray(12 + tags.size * 4)
        "TAGX".toByteArray(StandardCharsets.US_ASCII).copyInto(tagx, 0)
        u32be(tagx, 4, tagx.size)
        u32be(tagx, 8, 1)
        for ((i, t) in tags.withIndex()) {
            val o = 12 + i * 4
            tagx[o] = t[0].toByte(); tagx[o + 1] = t[1].toByte(); tagx[o + 2] = t[2].toByte(); tagx[o + 3] = 0
        }
        val out = ByteArray(192 + tagx.size)
        "INDX".toByteArray(StandardCharsets.US_ASCII).copyInto(out, 0)
        u32be(out, 4, 192)
        u32be(out, 8, 1)
        u32be(out, 24, numChildRecords)
        u32be(out, 52, numCncx)
        tagx.copyInto(out, 192)
        return out
    }

    private fun childIndxOneEntry(entryBytes: ByteArray): ByteArray {
        val idxt = 256
        val entryPos = idxt + 4 + 2
        val out = ByteArray(entryPos + entryBytes.size + 32)
        "INDX".toByteArray(StandardCharsets.US_ASCII).copyInto(out, 0)
        u32be(out, 4, 256)
        u32be(out, 20, idxt)
        u32be(out, 24, 1)
        "IDXT".toByteArray(StandardCharsets.US_ASCII).copyInto(out, idxt)
        u16be(out, idxt + 4, entryPos)
        entryBytes.copyInto(out, entryPos)
        return out
    }

    private fun emptyIndxRecord(): ByteArray = mainIndxWithTagx(0, emptyList())

    private fun writePdb(records: List<ByteArray>): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "skel-pdb-${System.nanoTime()}").apply { mkdirs() }
        val f = File(dir, "book.mobi")
        val hs = 78 + records.size * 8
        val out = ByteArray(hs + records.sumOf { it.size })
        "BOOK".toByteArray().copyInto(out, 60)
        "MOBI".toByteArray().copyInto(out, 64)
        u16be(out, 76, records.size)
        var pos = hs
        for ((i, r) in records.withIndex()) { u32be(out, 78 + i * 8, pos); r.copyInto(out, pos); pos += r.size }
        f.writeBytes(out)
        return f
    }

    private fun newKf8(records: List<ByteArray>, skelIdx: Int, fragIdx: Int): KF8Book {
        val file = writePdb(records)
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val pdb = PDBFile(pfd)
        val palmdoc = PalmDocHeader(compression = 1, numTextRecords = 0, recordSize = 4096, encryption = 0)
        val mobi = MobiHeader(
            identifier = "MOBI", length = 232, type = 2, encoding = 65001, uid = 1, version = 8,
            titleOffset = 0, titleLength = 0, localeRegion = 0, localeLanguage = 9,
            resourceStart = 100, huffcdic = 0, numHuffcdic = 0, exthFlag = 0, trailingFlags = 0,
            indx = -1, title = "t", languege = "zh"
        )
        // kf8.fdst = 0 -> getRecord(0) 读 record 0 的合法空 FDST
        val kf8 = KF8Header(fdst = 0, numFdst = 0, frag = fragIdx, skel = skelIdx, guide = -1)
        return KF8Book(pdb, MobiEntryHeaders(palmdoc, mobi, emptyMap(), kf8), 0, 100)
    }

    private fun fdst0() = ByteArray(16).also { "FDST".toByteArray(StandardCharsets.US_ASCII).copyInto(it, 0) }

    @Test
    fun skelAndFragEntriesMissingOptionalTagsDoNotCrashKf8Open() {
        // skel TAGX: tag 1 numValues=1 mask 0x01; tag 6 numValues=2 mask 0x02
        val skelMain = mainIndxWithTagx(1, listOf(intArrayOf(1, 1, 1), intArrayOf(6, 2, 2)))
        // 控制字节 0x00：tag 1 与 tag 6 全缺 -> tagValues 均为空列表（基线 tagMap[1].tagValues[0] 抛越界）
        val skelChild = childIndxOneEntry(byteArrayOf(0x00, 0x00))

        // frag TAGX: tag 2 selector mask 0x02; tag 4 mask 0x04; tag 6 numValues=2 mask 0x08
        val fragMain = mainIndxWithTagx(1, listOf(intArrayOf(2, 1, 2), intArrayOf(4, 1, 4), intArrayOf(6, 2, 8)))
        // label='x'（非数字 insertOffset）且 tag 2/4/6 全缺（控制字节 0x00）
        val fragChild = childIndxOneEntry(byteArrayOf(0x01, 'x'.code.toByte(), 0x00))

        // PDB records: 0 FDST, 1 skelMain, 2 skelChild, 3 fragMain, 4 fragChild
        val book = newKf8(listOf(fdst0(), skelMain, skelChild, fragMain, fragChild), skelIdx = 1, fragIdx = 3)
        try {
            // 构造函数未抛异常即证明骨架/片段表解析安全；空配对分节也不崩
            assertEquals(1, book.sections.size)
        } finally {
            book.close()
        }
    }

    @Test
    fun emptySkelAndFragTablesStillOpenCleanlyGuard() {
        val book = newKf8(listOf(fdst0(), emptyIndxRecord(), emptyIndxRecord()), skelIdx = 1, fragIdx = 2)
        try {
            assertTrue(book.sections.isEmpty())
        } finally {
            book.close()
        }
    }
}
