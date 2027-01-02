package io.legado.app.lib.mobi

import android.os.ParcelFileDescriptor
import io.legado.app.lib.mobi.entities.MobiEntryHeaders
import io.legado.app.lib.mobi.entities.MobiHeader
import io.legado.app.lib.mobi.entities.PalmDocHeader
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class MobiNcxRobustnessTest {

    private data class EntrySpec(
        val offsetInFile: Int,
        val labelOffsetInCncx: Int?,
        val headingLevel: Int?,
        val parent: Int?,
        val firstChild: Int?,
    )

    private fun varint(v: Int): ByteArray {
        require(v >= 0)
        if (v < 128) return byteArrayOf((v or 0x80).toByte())
        val groups = ArrayList<Int>()
        var x = v
        while (x > 0) { groups.add(0, x and 0x7F); x = x shr 7 }
        val out = ByteArray(groups.size)
        for (i in groups.indices) out[i] = (groups[i] or if (i == groups.lastIndex) 0x80 else 0).toByte()
        return out
    }

    private fun u32be(buf: ByteArray, offset: Int, v: Int) {
        buf[offset] = (v ushr 24 and 0xFF).toByte()
        buf[offset + 1] = (v ushr 16 and 0xFF).toByte()
        buf[offset + 2] = (v ushr 8 and 0xFF).toByte()
        buf[offset + 3] = (v and 0xFF).toByte()
    }

    // TAGX tags in exact table order (varints must follow this same order):
    // tag 4 headingLevel mask 0x01, tag 1 offset mask 0x02, tag 3 label mask 0x04, tag 21 parent mask 0x08, tag 22 firstChild mask 0x10
    private val tagDefs = listOf(4 to 1, 1 to 2, 3 to 4, 21 to 8, 22 to 16)

    private fun writePdb(records: List<ByteArray>): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "mobi-pdb-${System.nanoTime()}").apply { mkdirs() }
        val f = File(dir, "book.mobi")
        val headerSize = 78 + records.size * 8
        val out = ByteArray(headerSize + records.sumOf { it.size })
        "BOOK".toByteArray().copyInto(out, 60)
        "MOBI".toByteArray().copyInto(out, 64)
        out[76] = ((records.size ushr 8) and 0xFF).toByte()
        out[77] = (records.size and 0xFF).toByte()
        var pos = headerSize
        for ((i, rec) in records.withIndex()) {
            u32be(out, 78 + i * 8, pos)
            rec.copyInto(out, pos)
            pos += rec.size
        }
        f.writeBytes(out)
        return f
    }

    private fun buildBook(entries: List<EntrySpec>, cncxStrings: List<String>): KF6Book {
        val tagxBytes = ByteArray(12 + tagDefs.size * 4)
        "TAGX".toByteArray(StandardCharsets.US_ASCII).copyInto(tagxBytes, 0)
        u32be(tagxBytes, 4, tagxBytes.size)
        u32be(tagxBytes, 8, 1)
        for ((i, pair) in tagDefs.withIndex()) {
            val o = 12 + i * 4
            tagxBytes[o] = pair.first.toByte()
            tagxBytes[o + 1] = 1
            tagxBytes[o + 2] = pair.second.toByte()
            tagxBytes[o + 3] = 0
        }

        val mainIndx = ByteArray(192 + tagxBytes.size)
        "INDX".toByteArray(StandardCharsets.US_ASCII).copyInto(mainIndx, 0)
        u32be(mainIndx, 4, 192)
        u32be(mainIndx, 8, 1)
        u32be(mainIndx, 24, 1)
        u32be(mainIndx, 52, 1)
        tagxBytes.copyInto(mainIndx, 192)

        val idxtOff = 256
        val idxtSize = 4 + entries.size * 2
        var entryPos = (idxtOff + idxtSize + 3) / 4 * 4
        val chunks = ArrayList<ByteArray>()
        val offsets = ArrayList<Int>()
        for (e in entries) {
            val vals = listOf(e.headingLevel, e.offsetInFile, e.labelOffsetInCncx, e.parent, e.firstChild)
            var ctrl = 0
            vals.forEachIndexed { i, v -> if (v != null) ctrl = ctrl or tagDefs[i].second }
            val bos = ByteArrayOutputStream()
            bos.write(0) // IDXT label length 0
            bos.write(ctrl)
            for (v in vals) if (v != null) bos.write(varint(v))
            offsets.add(entryPos)
            val cb = bos.toByteArray()
            chunks.add(cb)
            entryPos += cb.size
        }
        val childIndx = ByteArray(entryPos + 32)
        "INDX".toByteArray(StandardCharsets.US_ASCII).copyInto(childIndx, 0)
        u32be(childIndx, 4, 256)
        u32be(childIndx, 20, idxtOff)
        u32be(childIndx, 24, entries.size)
        "IDXT".toByteArray(StandardCharsets.US_ASCII).copyInto(childIndx, idxtOff)
        for (i in offsets.indices) {
            val v = offsets[i]
            childIndx[idxtOff + 4 + i * 2] = (v ushr 8 and 0xFF).toByte()
            childIndx[idxtOff + 4 + i * 2 + 1] = (v and 0xFF).toByte()
        }
        for (i in chunks.indices) chunks[i].copyInto(childIndx, offsets[i])

        val cncxBos = ByteArrayOutputStream()
        for (s in cncxStrings) {
            val bytes = s.toByteArray(StandardCharsets.UTF_8)
            cncxBos.write(varint(bytes.size))
            cncxBos.write(bytes)
        }
        val file = writePdb(listOf(ByteArray(32), mainIndx, childIndx, cncxBos.toByteArray()))
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val pdb = PDBFile(pfd)
        val palmdoc = PalmDocHeader(compression = 1, numTextRecords = 0, recordSize = 4096, encryption = 0)
        val mobi = MobiHeader(
            identifier = "MOBI", length = 232, type = 2, encoding = 65001, uid = 1, version = 6,
            titleOffset = 0, titleLength = 0, localeRegion = 0, localeLanguage = 9,
            resourceStart = 100, huffcdic = 0, numHuffcdic = 0, exthFlag = 0, trailingFlags = 0,
            indx = 1, title = "t", languege = "zh"
        )
        val headers = MobiEntryHeaders(palmdoc = palmdoc, mobi = mobi, exth = emptyMap(), kf8 = null)
        return KF6Book(pdb, headers, 0, 100)
    }

    @Test
    fun normalTwoLevelNcxTreeParsesGuard() {
        val s1 = "根目录".toByteArray(StandardCharsets.UTF_8)
        val off1 = 0
        val off2 = 1 + s1.size
        val entries = listOf(
            EntrySpec(offsetInFile = 1000, labelOffsetInCncx = off1, headingLevel = 0, parent = 99, firstChild = 1),
            EntrySpec(offsetInFile = 2000, labelOffsetInCncx = off2, headingLevel = 1, parent = 0, firstChild = null),
        )
        val book = buildBook(entries, listOf("根目录", "子章节"))
        try {
            val ncx = book.getNCX()
            assertNotNull(ncx)
            assertEquals(1, ncx!!.size)
            assertEquals("根目录", ncx[0].label)
            assertEquals(1, ncx[0].children?.size)
            assertEquals("子章节", ncx[0].children?.get(0)?.label)
        } finally {
            book.close()
        }
    }

    @Test
    fun entryMissingLabelTagDoesNotCrashBookOpenAndToc() {
        val s1 = "第一章".toByteArray(StandardCharsets.UTF_8)
        val off1 = 0
        val off3 = 1 + s1.size
        val entries = listOf(
            EntrySpec(offsetInFile = 1000, labelOffsetInCncx = off1, headingLevel = 0, parent = null, firstChild = null),
            // 第二条记录 tag 3 缺省（valueCount=0 空 tagValues），模拟转换器产出的缺标签条目
            EntrySpec(offsetInFile = 2000, labelOffsetInCncx = null, headingLevel = 1, parent = null, firstChild = null),
            EntrySpec(offsetInFile = 3000, labelOffsetInCncx = off3, headingLevel = 0, parent = null, firstChild = null),
        )
        val book = buildBook(entries, listOf("第一章", "第三章"))
        try {
            val ncx = book.getNCX()
            assertNotNull(ncx)
            assertTrue("有效根章节的标题必须保留，实际=${ncx!!.map { it.label }}",
                ncx.map { it.label }.contains("第一章") && ncx.map { it.label }.contains("第三章"))
        } finally {
            book.close()
        }
    }

    @Test
    fun selfParentCycleInRootDoesNotStackOverflow() {
        val s1 = "自环章".toByteArray(StandardCharsets.UTF_8)
        val off1 = 0
        val off2 = 1 + s1.size
        // index=0、headingLevel=0、parent=0（自指）、firstChild=1；子项 parent 又指回 0
        val entries = listOf(
            EntrySpec(offsetInFile = 1000, labelOffsetInCncx = off1, headingLevel = 0, parent = 0, firstChild = 1),
            EntrySpec(offsetInFile = 2000, labelOffsetInCncx = off2, headingLevel = 1, parent = 0, firstChild = null),
        )
        val book = buildBook(entries, listOf("自环章", "子项"))
        try {
            val ncx = book.getNCX()
            assertNotNull(ncx)
            assertEquals("自环章", ncx!!.first().label)
        } finally {
            book.close()
        }
    }
}
