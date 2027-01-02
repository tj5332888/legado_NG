package io.legado.app.lib.mobi

import android.os.ParcelFileDescriptor
import io.legado.app.lib.mobi.entities.KF8Header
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
class MobiTocPositionFallbackTest {

    private data class EntrySpec(
        val offsetInFile: Int?,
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

    private val tagDefs = listOf(4 to 1, 1 to 2, 3 to 4, 21 to 8, 22 to 16, 6 to 32)

    private fun writePdb(records: List<ByteArray>): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "mobi-pos-${System.nanoTime()}").apply { mkdirs() }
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

    private fun pdbFileWithRecords(records: List<ByteArray>, isKf8: Boolean): PDBFile {
        val file = writePdb(records)
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return PDBFile(pfd)
    }

    private fun buildRecords(entries: List<EntrySpec>, cncxStrings: List<String>, isKf8: Boolean): List<ByteArray> {
        // TAGX for NCX table (6 tags) — for tag 6 firstChild/pos note: getNCX reads tag 6 into pos; keep tag 6 last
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
            // For KF8 position use tag 6 only via separate entry flag: KF8 tests pass firstChild/pos via tag 22? We pass pos via tag 6 separately below.
            val vals = listOf(e.headingLevel, e.offsetInFile, e.labelOffsetInCncx, e.parent, e.firstChild, null as Int?)
            var ctrl = 0
            vals.forEachIndexed { i, v -> if (v != null) ctrl = ctrl or tagDefs[i].second }
            val bos = ByteArrayOutputStream()
            bos.write(0)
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
        val dummy = ByteArray(32)
        if (!isKf8) return listOf(dummy, mainIndx, childIndx, cncxBos.toByteArray())

        val fdst = ByteArray(12)
        "FDST".toByteArray(StandardCharsets.US_ASCII).copyInto(fdst, 0)
        u32be(fdst, 8, 0)
        // Empty INDX for skel & frag (0 child records, 0 CNCX, 12-byte TAGX)
        val emptyIndx = ByteArray(204)
        "INDX".toByteArray(StandardCharsets.US_ASCII).copyInto(emptyIndx, 0)
        u32be(emptyIndx, 4, 192)
        u32be(emptyIndx, 24, 0)
        u32be(emptyIndx, 52, 0)
        "TAGX".toByteArray(StandardCharsets.US_ASCII).copyInto(emptyIndx, 192)
        u32be(emptyIndx, 196, 12)
        u32be(emptyIndx, 200, 1)
        return listOf(dummy, mainIndx, childIndx, cncxBos.toByteArray(), fdst, emptyIndx)
    }

    @Test
    fun kf6EntryWithoutOffsetTagDoesNotCrashBookOpen() {
        val s1 = "第一章".toByteArray(StandardCharsets.UTF_8)
        val off1 = 0
        val offChild = 1 + s1.size
        val s3 = "缺偏移子节".toByteArray(StandardCharsets.UTF_8)
        val off2 = offChild + 1 + s3.size
        val entries = listOf(
            EntrySpec(offsetInFile = 1000, labelOffsetInCncx = off1, headingLevel = 0, parent = null, firstChild = 1),
            // 子项缺 tag 1 offset -> NCX.offset 为 null，基线 KF6Book.processNCX item.offset!! 直接 NPE
            EntrySpec(offsetInFile = null, labelOffsetInCncx = offChild, headingLevel = 1, parent = 0, firstChild = null),
            EntrySpec(offsetInFile = 2000, labelOffsetInCncx = off2, headingLevel = 0, parent = null, firstChild = null),
        )
        val pdb = pdbFileWithRecords(buildRecords(entries, listOf("第一章", "缺偏移子节", "第二章"), false), false)
        val palmdoc = PalmDocHeader(compression = 1, numTextRecords = 0, recordSize = 4096, encryption = 0)
        val mobi = MobiHeader(
            identifier = "MOBI", length = 232, type = 2, encoding = 65001, uid = 1, version = 6,
            titleOffset = 0, titleLength = 0, localeRegion = 0, localeLanguage = 9,
            resourceStart = 100, huffcdic = 0, numHuffcdic = 0, exthFlag = 0, trailingFlags = 0,
            indx = 1, title = "t", languege = "zh"
        )
        val book = KF6Book(pdb, MobiEntryHeaders(palmdoc, mobi, emptyMap(), null), 0, 100)
        try {
            val toc = book.toc
            assertNotNull(toc)
            val labels = toc!!.map { it.label }
            assertTrue("两个根章节均应保留，实际=$labels", labels.contains("第一章") && labels.contains("第二章"))
            val childTitles = toc.firstOrNull { it.label == "第一章" }?.subitems?.map { it.label }
            assertEquals(listOf("缺偏移子节"), childTitles)
        } finally {
            book.close()
        }
    }

    @Test
    fun kf8EntryWithoutPosTagDoesNotCrashBookOpen() {
        val s1 = "KF8首章".toByteArray(StandardCharsets.UTF_8)
        val entries = listOf(
            EntrySpec(offsetInFile = 1000, labelOffsetInCncx = 0, headingLevel = 0, parent = null, firstChild = null),
        )
        val records = buildRecords(entries, listOf("KF8首章"), true)
        val pdb = pdbFileWithRecords(records, true)
        val palmdoc = PalmDocHeader(compression = 1, numTextRecords = 0, recordSize = 4096, encryption = 0)
        val mobi = MobiHeader(
            identifier = "MOBI", length = 232, type = 2, encoding = 65001, uid = 1, version = 8,
            titleOffset = 0, titleLength = 0, localeRegion = 0, localeLanguage = 9,
            resourceStart = 100, huffcdic = 0, numHuffcdic = 0, exthFlag = 0, trailingFlags = 0,
            indx = 1, title = "t", languege = "zh"
        )
        val kf8 = KF8Header(fdst = 4, numFdst = 0, frag = 5, skel = 5, guide = -1)
        val book = KF8Book(pdb, MobiEntryHeaders(palmdoc, mobi, emptyMap(), kf8), 0, 100)
        try {
            val toc = book.toc
            assertNotNull(toc)
            assertEquals(listOf("KF8首章"), toc!!.map { it.label })
        } finally {
            book.close()
        }
    }
}
