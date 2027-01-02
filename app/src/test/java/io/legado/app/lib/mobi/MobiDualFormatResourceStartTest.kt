package io.legado.app.lib.mobi

import android.os.ParcelFileDescriptor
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
class MobiDualFormatResourceStartTest {

    private fun u16be(buf: ByteArray, o: Int, v: Int) {
        buf[o] = (v ushr 8 and 0xFF).toByte()
        buf[o + 1] = (v and 0xFF).toByte()
    }

    private fun u32be(buf: ByteArray, o: Int, v: Int) {
        buf[o] = (v ushr 24 and 0xFF).toByte()
        buf[o + 1] = (v ushr 16 and 0xFF).toByte()
        buf[o + 2] = (v ushr 8 and 0xFF).toByte()
        buf[o + 3] = (v and 0xFF).toByte()
    }

    private fun buildHeaderRecord(version: Int, resourceStart: Int, fdst: Int, frag: Int, skel: Int, boundary: Int?): ByteArray {
        val buf = ByteArray(380)
        // PalmDOC header at bytes 0..15: compression=1 at 0, numTextRecords=0 at 8
        u16be(buf, 0, 1)
        "MOBI".toByteArray(StandardCharsets.US_ASCII).copyInto(buf, 16)
        u32be(buf, 20, 300) // mobi header length -> EXTH placed at 300+16 = 316 (避开 readKF8Header 的 192..263)
        u32be(buf, 28, 65001) // encoding UTF-8
        u32be(buf, 36, version)
        "test".toByteArray(StandardCharsets.US_ASCII).copyInto(buf, 64)
        u32be(buf, 84, 64)
        u32be(buf, 88, 4)
        u32be(buf, 108, resourceStart)
        u32be(buf, 244, -1) // indx = -1 -> getNCX 直接返回 null，构造最简干净
        if (boundary != null) {
            // exthFlag 0x40 开启 EXTH
            u32be(buf, 128, 0x40)
            val exth = 316
            "EXTH".toByteArray(StandardCharsets.US_ASCII).copyInto(buf, exth)
            u32be(buf, exth + 4, 24)
            u32be(buf, exth + 8, 1) // count = 1
            u32be(buf, exth + 12, 121) // tag 121 boundary (uint)
            u32be(buf, exth + 16, 12) // record len = 12
            u32be(buf, exth + 20, boundary) // boundary record index
        }
        if (version >= 8) {
            u32be(buf, 192, fdst)
            u32be(buf, 196, 0)
            u32be(buf, 248, frag)
            u32be(buf, 252, skel)
            u32be(buf, 260, -1)
        }
        return buf
    }

    private fun fdstRecord(): ByteArray = ByteArray(16).also {
        "FDST".toByteArray(StandardCharsets.US_ASCII).copyInto(it, 0)
        u32be(it, 8, 0)
    }

    private fun emptyIndx(): ByteArray = ByteArray(204).also {
        "INDX".toByteArray(StandardCharsets.US_ASCII).copyInto(it, 0)
        u32be(it, 4, 192)
        u32be(it, 24, 0)
        u32be(it, 52, 0)
        "TAGX".toByteArray(StandardCharsets.US_ASCII).copyInto(it, 192)
        u32be(it, 196, 12)
        u32be(it, 200, 1)
    }

    private fun writePdb(records: List<ByteArray>): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "mobi-dual-${System.nanoTime()}").apply { mkdirs() }
        val f = File(dir, "dual.mobi")
        val headerSize = 78 + records.size * 8
        val out = ByteArray(headerSize + records.sumOf { it.size })
        "BOOK".toByteArray().copyInto(out, 60)
        "MOBI".toByteArray().copyInto(out, 64)
        u16be(out, 76, records.size)
        var pos = headerSize
        for ((i, rec) in records.withIndex()) {
            u32be(out, 78 + i * 8, pos)
            rec.copyInto(out, pos)
            pos += rec.size
        }
        f.writeBytes(out)
        return f
    }

    @Test
    fun dualFormatKf8UsesKf8HeaderResourceStartForImagesAndCover() {
        // KF6 头 resourceStart=6（K6 标记），boundary=1 切到 KF8 头后 resourceStart=10（K8 标记）
        val rec0 = buildHeaderRecord(version = 6, resourceStart = 6, fdst = 0, frag = 0, skel = 0, boundary = 1)
        val rec1 = buildHeaderRecord(version = 8, resourceStart = 10, fdst = 2, frag = 4, skel = 3, boundary = null)
        val k6Mark = "K6_RESOURCE_MARK".toByteArray(StandardCharsets.US_ASCII)
        val k8Mark = "K8_RESOURCE_MARK".toByteArray(StandardCharsets.US_ASCII)
        val filler = ByteArray(16)
        val file = writePdb(
            listOf(rec0, rec1, filler, fdstRecord(), emptyIndx(), emptyIndx(), k6Mark, filler, filler, filler, k8Mark)
        )
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val book = MobiReader().readMobi(pfd)
        try {
            assertTrue("双格式 boundary 应切到 KF8Book", book is KF8Book)
            val res0 = String(book.getResource(0).array(), StandardCharsets.US_ASCII)
            assertEquals("切到 KF8 头后 getResource(0) 必须从 KF8 头的 resourceStart(10) 取记录，而非旧 KF6 的(6)", "K8_RESOURCE_MARK", res0)
        } finally {
            book.close()
        }
    }

    @Test
    fun plainKf6WithoutBoundaryKeepsKf6ResourceStartGuard() {
        val rec0 = buildHeaderRecord(version = 6, resourceStart = 1, fdst = 0, frag = 0, skel = 0, boundary = null)
        val k6Mark = "K6_ONLY_MARK".toByteArray(StandardCharsets.US_ASCII)
        val file = writePdb(listOf(rec0, k6Mark))
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val book = MobiReader().readMobi(pfd)
        try {
            assertTrue(book is KF6Book)
            assertEquals("K6_ONLY_MARK", String(book.getResource(0).array(), StandardCharsets.US_ASCII))
        } finally {
            book.close()
        }
    }
}
