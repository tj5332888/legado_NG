package me.ag2s.umdlib.domain

import me.ag2s.umdlib.tool.WrapOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.ByteArrayOutputStream

class UmdChaptersContentBoundsTest {

    private fun buildSampleChapters(): Triple<UmdChapters, Int, Int> {
        val ch = UmdChapters()
        val c1 = "第一章正文".toByteArray(Charsets.UTF_16LE)
        val c2 = "第二章\u2029分段".toByteArray(Charsets.UTF_16LE)
        val c3 = "第三章尾".toByteArray(Charsets.UTF_16LE)
        ch.addTitle("章一")
        ch.addTitle("章二")
        ch.addTitle("章三")
        ch.contents.write(c1)
        ch.contents.write(c2)
        ch.contents.write(c3)
        ch.addContentLength(0)
        ch.addContentLength(c1.size)
        ch.addContentLength(c1.size + c2.size)
        ch.setTotalContentLen(c1.size + c2.size + c3.size)
        return Triple(ch, c3.size, c1.size + c2.size)
    }

    @Test
    fun lastChapterFallsBackToBufferSizeWhenTotalContentLenMissingOrInvalid() {
        val (ch, c3Size, start3) = buildSampleChapters()
        assertEquals("第一章正文", ch.getContentString(0))
        assertEquals("第二章\n分段", ch.getContentString(1))
        assertEquals("第三章尾", ch.getContentString(2))

        // UMD 缺少第 11 主节（总长度）时 TotalContentLen 为 0：最后一章应读到解压缓冲末尾而不是抛负数组异常
        ch.setTotalContentLen(0)
        assertArrayEquals("第三章尾".toByteArray(Charsets.UTF_16LE), ch.getContent(2))
        assertEquals("第三章尾", ch.getContentString(2))

        // TotalContentLen 声明值小于本章起点（头部字段损坏）同样回退实际缓冲末尾
        ch.setTotalContentLen(start3 - 4)
        assertEquals(c3Size, ch.getContent(2).size)
    }

    @Test
    fun outOfRangeAndInvertedOffsetsReturnEmptyInsteadOfCrashing() {
        val (ch, _, _) = buildSampleChapters()
        assertEquals(0, ch.getContent(99).size)
        assertEquals(0, ch.getContent(-1).size)
        assertEquals(0, ch.getContentLength(99))
        assertEquals(0, ch.getContentLength(-1))

        // 下一章偏移小于本章起点（偏移表损坏乱序）：返回空段而不抛 NegativeArraySizeException
        ch.contentLengths[1] = 0
        assertEquals(0, ch.getContent(0).size)
        // 偏移本身越界（超出实际解压字节长度）也不越界崩溃
        ch.contentLengths[0] = 999999
        assertArrayEquals(ByteArray(0), ch.getContent(0))
    }

    @Test
    fun headerStringFieldsDefaultToEmptyStringsNotNull() {
        val h = UmdHeader()
        assertNotNull(h.title)
        assertEquals("", h.title)
        assertEquals("", h.author)
        assertEquals("", h.bookType)
        assertEquals("", h.shopKeeper)
        // 空字段 buildHeader 正常产出魔数不抛异常
        val bos = ByteArrayOutputStream()
        h.buildHeader(WrapOutputStream(bos))
        val bytes = bos.toByteArray()
        assertArrayEquals(byteArrayOf(0x89.toByte(), 0x9b.toByte(), 0x9a.toByte(), 0xde.toByte()), bytes.copyOf(4))
    }
}
