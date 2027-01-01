package io.legado.app.model.analyzeRule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 纯 JVM 测试：直接手工合成 TTF 二进制验证 QueryTTF 的 cmap 与轮廓解析 */
class QueryTTFTest {

    private fun u16(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun u32(out: ByteArrayOutputStream, v: Long) {
        out.write(((v ushr 24) and 0xFF).toInt())
        out.write(((v ushr 16) and 0xFF).toInt())
        out.write(((v ushr 8) and 0xFF).toInt())
        out.write((v and 0xFF).toInt())
    }

    private data class Subtable(val platform: Int, val encoding: Int, val data: ByteArray)

    private fun format4(vararg segs: IntArray, glyphIds: IntArray): ByteArray {
        // 每个 seg 为 intArrayOf(startCode, endCode, idDelta, idRangeOffset)
        val segCount = segs.size
        val body = ByteArrayOutputStream()
        u16(body, segCount * 2)
        u16(body, 2)
        u16(body, 0)
        u16(body, segCount * 2 - 2)
        segs.forEach { u16(body, it[1]) } // endCode
        u16(body, 0) // reservedPad
        segs.forEach { u16(body, it[0]) } // startCode
        segs.forEach { u16(body, it[2]) } // idDelta (int16 写低16位)
        segs.forEach { u16(body, it[3]) } // idRangeOffsets
        glyphIds.forEach { u16(body, it) }
        val data = body.toByteArray()
        val out = ByteArrayOutputStream()
        u16(out, 4)
        u16(out, 6 + data.size)
        u16(out, 0)
        out.write(data)
        return out.toByteArray()
    }

    private fun format6(firstCode: Int, glyphIds: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        u16(out, 6)
        u16(out, 10 + glyphIds.size * 2)
        u16(out, 0)
        u16(out, firstCode)
        u16(out, glyphIds.size)
        glyphIds.forEach { u16(out, it) }
        return out.toByteArray()
    }

    private fun format12(vararg groups: LongArray): ByteArray {
        val out = ByteArrayOutputStream()
        u16(out, 12)
        u32(out, (16 + groups.size * 12).toLong())
        u32(out, 0) // language
        u32(out, groups.size.toLong())
        groups.forEach { g ->
            u32(out, g[0])
            u32(out, g[1])
            u32(out, g[2])
        }
        return out.toByteArray()
    }

    private fun format0(glyphAtByte: Map<Int, Int>): ByteArray {
        val arr = IntArray(256)
        glyphAtByte.forEach { (k, v) -> arr[k] = v }
        val out = ByteArrayOutputStream()
        u16(out, 0)
        u16(out, 262)
        u16(out, 0)
        arr.forEach { out.write(it) }
        return out.toByteArray()
    }

    /** 简单单点轮廓：给定坐标 x,y，轮廓点签名即为 "x,y" */
    private fun simpleGlyph(x: Int, y: Int): ByteArray {
        val out = ByteArrayOutputStream()
        u16(out, 1) // numberOfContours = 1
        u16(out, 0); u16(out, 0); u16(out, x); u16(out, y)
        u16(out, 0) // endPtsOfContours[0] = 0 -> 1 个点
        u16(out, 0) // instructionLength = 0
        out.write(0x01) // flag: ON_CURVE，x/y 均为 int16
        u16(out, x)
        u16(out, y)
        val b = out.toByteArray()
        return if (b.size % 2 == 0) b else b + byteArrayOf(0)
    }

    private fun zeroContourGlyph(): ByteArray {
        val out = ByteArrayOutputStream()
        u16(out, 0) // numberOfContours = 0，仅有 10 字节头（loca 区间非空）
        u16(out, 0); u16(out, 0); u16(out, 0); u16(out, 0)
        return out.toByteArray()
    }

    private fun buildTtf(
        glyphs: List<ByteArray>,
        subtables: List<Subtable>,
        includeName: Boolean = true
    ): ByteArray {
        val numGlyphs = glyphs.size
        val head = ByteArray(54).also { ByteBuffer.wrap(it).order(ByteOrder.BIG_ENDIAN).putShort(50, 0) }
        val maxp = ByteArray(32).also {
            ByteBuffer.wrap(it).order(ByteOrder.BIG_ENDIAN).putInt(0x00010000).putShort(4, numGlyphs.toShort()).putShort(6, 64).putShort(8, 16)
        }
        val glyfOut = ByteArrayOutputStream()
        val offsets = ArrayList<Int>()
        var cursor = 0
        for (g in glyphs) {
            offsets.add(cursor)
            glyfOut.write(g)
            cursor += g.size
        }
        offsets.add(cursor)
        val locaOut = ByteArrayOutputStream()
        offsets.forEach { u16(locaOut, it / 2) } // indexToLocFormat = 0 (短偏移*2)

        // 拼 cmap 表
        val cmapHeaderSize = 4 + subtables.size * 8
        val cmapOut = ByteArrayOutputStream()
        u16(cmapOut, 0)
        u16(cmapOut, subtables.size)
        var subOffset = cmapHeaderSize
        subtables.forEach { s ->
            u16(cmapOut, s.platform)
            u16(cmapOut, s.encoding)
            u32(cmapOut, subOffset.toLong())
            subOffset += s.data.size
        }
        subtables.forEach { cmapOut.write(it.data) }

        val tables = linkedMapOf<String, ByteArray>()
        tables["cmap"] = cmapOut.toByteArray()
        tables["glyf"] = glyfOut.toByteArray()
        tables["head"] = head
        tables["loca"] = locaOut.toByteArray()
        tables["maxp"] = maxp
        if (includeName) tables["name"] = ByteArray(6)

        val sortedTags = tables.keys.sorted()
        val numTables = sortedTags.size
        val dirSize = 12 + numTables * 16
        var tableOffset = dirSize
        val tableOffsets = HashMap<String, Int>()
        sortedTags.forEach { tag ->
            tableOffsets[tag] = tableOffset
            tableOffset += (tables[tag]!!.size + 3) / 4 * 4
        }

        val out = ByteArrayOutputStream()
        u32(out, 0x00010000L)
        u16(out, numTables)
        u16(out, 16)
        u16(out, 0)
        u16(out, numTables * 16 - 16)
        sortedTags.forEach { tag ->
            val tagBytes = tag.toByteArray(Charsets.US_ASCII)
            out.write(tagBytes)
            u32(out, 0L) // checkSum 忽略
            u32(out, tableOffsets[tag]!!.toLong())
            u32(out, tables[tag]!!.size.toLong())
        }
        sortedTags.forEach { tag ->
            val bytes = tables[tag]!!
            out.write(bytes)
            val pad = (4 - bytes.size % 4) % 4
            repeat(pad) { out.write(0) }
        }
        return out.toByteArray()
    }

    @Test
    fun format4MissingGlyphWithNegativeDeltaStaysZeroAndNegativeGIndexSafe() {
        // 7 个字形（索引 0..6），glyph 6 是独立轮廓供 (12-6)=6 映射验证
        val glyphs = listOf(
            simpleGlyph(1, 1),
            simpleGlyph(10, 10), simpleGlyph(20, 20), simpleGlyph(30, 30),
            simpleGlyph(40, 40), simpleGlyph(50, 50), simpleGlyph(60, 60)
        )
        // segCount=2 时 glyphIdArray 紧跟在 idRangeOffsets 数组后，距离 idRangeOffsets[0] 的字节偏移为 2*segCount=4
        val fmt4 = format4(
            intArrayOf(0x0100, 0x0102, -6, 4),
            intArrayOf(0x0200, 0x0200, 0, 0),
            glyphIds = intArrayOf(12, 0, 1)
        )
        val ttf = QueryTTF(buildTtf(glyphs, listOf(Subtable(3, 1, fmt4))))
        assertEquals(6, ttf.getGlyfIdByUnicode(0x0100))
        assertEquals(ttf.getGlyfById(6), ttf.getGlyfByUnicode(0x0100))
        // rawId=0 缺字：原实现算 0+(-6)=-6 后在构造里 glyfArray[-6] 直接数组越界崩溃
        assertEquals(0, ttf.getGlyfIdByUnicode(0x0101))
        assertNull(ttf.getGlyfByUnicode(0x0101))

        // 负 gIndex 专项：2 段表的第 0 段 idRangeOffset=2 -> gIndex = 2/2 + 0 + 0 - 2 = -1
        val fmt4neg = format4(
            intArrayOf(0x0200, 0x0200, 0, 2),
            intArrayOf(0x0300, 0x0300, 0, 0),
            glyphIds = intArrayOf(5)
        )
        val ttfNeg = QueryTTF(buildTtf(glyphs, listOf(Subtable(3, 1, fmt4neg))))
        assertEquals(0, ttfNeg.getGlyfIdByUnicode(0x0200))
        assertNull(ttfNeg.getGlyfByUnicode(0x0200))
    }

    @Test
    fun zeroContourGlyphAndMissingNameTableDoNotCrashConstructor() {
        val glyphs = listOf(simpleGlyph(1, 1), zeroContourGlyph(), simpleGlyph(99, 88))
        // 0x20 -> glyph 1 (0轮廓字形), 0x21 -> glyph 2 (普通轮廓)
        val fmt4 = format4(intArrayOf(0x20, 0x21, 0, 2), glyphIds = intArrayOf(1, 2))
        val ttf = QueryTTF(buildTtf(glyphs, listOf(Subtable(3, 1, fmt4)), includeName = false))
        assertEquals(1, ttf.getGlyfIdByUnicode(0x20))
        assertNull(ttf.getGlyfById(1))
        assertNull(ttf.getGlyfByUnicode(0x20))
        assertEquals("99,88", ttf.getGlyfByUnicode(0x21))
        assertEquals(0x21, ttf.getUnicodeByGlyf("99,88"))
    }

    @Test
    fun format12SupportedAndPpsPriorityBeatsSubtableOrderAndMacTable() {
        val glyphs = listOf(simpleGlyph(1, 1), simpleGlyph(10, 10), simpleGlyph(20, 20), simpleGlyph(30, 30))
        // format 12 放在记录最前，但与 format 4 冲突的码点 0x4E00 应由更高优先级的 {3,10} 决定 (glyph 2)
        val fmt12 = format12(
            longArrayOf(0x41L, 0x41L, 1L),
            longArrayOf(0x4E00L, 0x4E00L, 2L),
            longArrayOf(0x20000L, 0x20000L, 3L) // 增补平面汉字
        )
        val fmt4 = format4(
            intArrayOf(0x41, 0x41, 1 - 0x41, 0),
            intArrayOf(0x4E00, 0x4E00, 1 - 0x4E00, 0), // format 4 把 0x4E00 指到 glyph 1
            glyphIds = intArrayOf()
        )
        val macFmt0 = format0(mapOf(0x41 to 3)) // Mac Roman 子表把 ASCII 0x41 指到 glyph 3，放在最后企图覆盖
        val ttf = QueryTTF(
            buildTtf(
                glyphs,
                listOf(
                    Subtable(3, 10, fmt12),
                    Subtable(3, 1, fmt4),
                    Subtable(1, 0, macFmt0),
                )
            )
        )
        assertEquals(1, ttf.getGlyfIdByUnicode(0x41)) // 不被 Mac 子表覆盖
        assertEquals(2, ttf.getGlyfIdByUnicode(0x4E00)) // {3,10} 优先级高于 {3,1}
        assertEquals("20,20", ttf.getGlyfByUnicode(0x4E00))
        // Format 12 增补平面码点完整解析
        assertEquals(3, ttf.getGlyfIdByUnicode(0x20000))
        assertEquals("30,30", ttf.getGlyfByUnicode(0x20000))
        assertEquals(0x20000, ttf.getUnicodeByGlyf("30,30"))
    }

    @Test
    fun format6SkipsZeroGlyphAndDoesNotPolluteNotdefOutlineMap() {
        val glyphs = listOf(simpleGlyph(77, 77), simpleGlyph(11, 11), simpleGlyph(22, 22))
        val fmt6 = format6(0x0300, intArrayOf(1, 0, 2))
        val ttf = QueryTTF(buildTtf(glyphs, listOf(Subtable(3, 1, fmt6))))
        assertEquals(1, ttf.getGlyfIdByUnicode(0x0300))
        assertEquals(0, ttf.getGlyfIdByUnicode(0x0301)) // glyphId=0 不写入 unicodeToGlyphId
        assertNull(ttf.getGlyfByUnicode(0x0301))
        assertEquals(2, ttf.getGlyfIdByUnicode(0x0302))
        // glyph 0 (.notdef) 的轮廓 "77,77" 不应进入反查表，否则任何找不到的缺字轮廓都会误映射成 0x0301
        assertNull(ttf.getGlyfByUnicode(0x0301))
        assertEquals(0, ttf.getUnicodeByGlyf("77,77"))
    }

    @Test
    fun flagRepeatOverflowDoesNotOverflowFlagArray() {
        val out = ByteArrayOutputStream()
        u16(out, 1) // 1 contour
        u16(out, 0); u16(out, 0); u16(out, 30); u16(out, 40)
        u16(out, 0) // endPtsOfContours = [0] -> flagLength = 1
        u16(out, 0) // instructionLength
        out.write(0x09) // ON_CURVE(0x01) | REPEAT(0x08)
        out.write(5)    // 声称重复 5 次，超出 flagLength=1（原实现 flags[++n] 越界崩溃）
        u16(out, 30)
        u16(out, 40)
        var gBytes = out.toByteArray()
        if (gBytes.size % 2 != 0) gBytes += byteArrayOf(0)
        val glyphs = listOf(simpleGlyph(1, 1), gBytes)
        val fmt4 = format4(intArrayOf(0x41, 0x41, 1 - 0x41, 0), glyphIds = intArrayOf())
        val ttf = QueryTTF(buildTtf(glyphs, listOf(Subtable(3, 1, fmt4))))
        assertEquals("30,40", ttf.getGlyfByUnicode(0x41))
        assertNotNull(ttf.getGlyfById(1))
    }
}
