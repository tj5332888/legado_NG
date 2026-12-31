package io.legado.app.lib.mobi

import io.legado.app.lib.mobi.entities.Fragment
import io.legado.app.lib.mobi.entities.KF8Pos
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Kf8SectionAssemblyTest {

    // skelLength = 10；F0(len=20, rawOffset=0, insertOffset=10), F1(len=15, rawOffset=20, insertOffset=30),
    // F2(len=12, rawOffset=35, insertOffset=45) 在 raw 流中依次紧邻排列（raw[10..57] 为片段区）。
    private val skelLength = 10
    private val skelOffset = 0
    private val f0 = Fragment(10, "", 1, 0, 20)
    private val f1 = Fragment(30, "", 2, 20, 15)
    private val f2 = Fragment(45, "", 3, 35, 12)
    private val raw: ByteArray = ByteArray(57) { (it * 7 % 251).toByte() }

    private fun expected(skelPartEnd: Int, fragPartStart: Int, fragPartEnd: Int): ByteArray =
        raw.copyOfRange(0, skelPartEnd) + raw.copyOfRange(fragPartStart, fragPartEnd)

    @Test
    fun lastChapterWithNullEndReadsThroughEndOfSection() {
        // 最后一章没有 nextHref：从 F1 的 posOffset=3 一直读到全节末尾（不丢尾部正文）。
        val out = assembleKf8Body(
            raw = raw,
            skelLength = skelLength,
            skelOffset = skelOffset,
            frags = listOf(f1, f2),
            initialDroppedLength = 20,
            posOffset = 3,
            lastFragDroppedLength = 0,
        )
        assertArrayEquals(expected(10, 30 + 3, 57), out)
        assertTrue("最后一章必须包含末段正文尾部字节", out.isNotEmpty() && out.last() == raw.last())
    }

    @Test
    fun chapterEndInsideLastFragmentTruncatesExactly() {
        val out = assembleKf8Body(
            raw = raw,
            skelLength = skelLength,
            skelOffset = skelOffset,
            frags = listOf(f1, f2),
            initialDroppedLength = 20,
            posOffset = 2,
            lastFragDroppedLength = 4,
        )
        assertArrayEquals(expected(10, 30 + 2, 57 - 4), out)
    }

    @Test
    fun singleFragmentSliceRespectsOffsetAndDroppedTail() {
        val out = assembleKf8Body(
            raw = raw,
            skelLength = skelLength,
            skelOffset = skelOffset,
            frags = listOf(f2),
            initialDroppedLength = 35,
            posOffset = 2,
            lastFragDroppedLength = 5,
        )
        assertArrayEquals(expected(10, 45 + 2, 57 - 5), out)
    }

    @Test
    fun parseKindlePosUriHandlesValidBase32AndMalformedOverflow() {
        assertEquals(KF8Pos(42, 75), KF8Book.parseKindlePosUri("kindle:pos:fid:1a:off:2b"))
        assertNotNull(KF8Book.parseKindlePosUri("kindle:pos:fid:10:off:0"))
        assertNull(KF8Book.parseKindlePosUri("kindle:pos:fid:zzzzzzzzzzzz:off:0"))
        assertNull(KF8Book.parseKindlePosUri("kindle:pos:fid:10:off:zzzzzzzzzzzz"))
        assertNull(KF8Book.parseKindlePosUri(""))
    }
}
