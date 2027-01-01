package io.legado.app.lib.mobi.decompress

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class HuffAndLz77DecompressorTest {

    private fun newBareHuff(): HuffcdicDecompressor {
        val f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }
        val u = f.get(null)
        return u.javaClass.getMethod("allocateInstance", Class::class.java)
            .invoke(u, HuffcdicDecompressor::class.java) as HuffcdicDecompressor
    }

    @Suppress("UNCHECKED_CAST")
    private fun injectHuffFields(
        h: HuffcdicDecompressor,
        table1: IntArray,
        mincode: LongArray,
        dictionary: ArrayList<CDICEntry>
    ) {
        val cls = HuffcdicDecompressor::class.java
        fun setField(name: String, value: Any) {
            val fld = cls.getDeclaredField(name)
            fld.isAccessible = true
            fld.set(h, value)
        }
        setField("table1", table1)
        setField("mincodeTable", mincode)
        setField("maxcodeTable", LongArray(33))
        setField("dictionary", dictionary)
    }

    @Test
    fun lz77DecodesRunLiteralSpacePairAndBackreferenceExact() {
        val input = byteArrayOf(
            0x03, 'x'.code.toByte(), 'y'.code.toByte(), 'z'.code.toByte(),
            0x48, // literal 'H'
            0xE1.toByte(), // space + 'a' (0xE1 xor 0x80 = 0x61)
            0x80.toByte(), 0x20 // 16-bit backreference: location=4, length=3 -> copies 'z', 'H', ' '
        )
        val lz = Lz77Decompressor(4096)
        val out = lz.decompress(input)
        assertEquals("xyzH azH ", String(out, Charsets.US_ASCII))

        // 正常解压后缓冲已归还池（池内恰有 1 个已回收缓冲，acquire 到 p1 后池空 p2 为 null）
        val p1 = lz.pool.acquire()
        val p2 = lz.pool.acquire()
        assertNotNull(p1)
        if (p1 != null) lz.pool.release(p1)
        if (p2 != null) lz.pool.release(p2)
    }

    @Test
    fun lz77TruncatesOversizedExpansionInsteadOfThrowingArrayIndexOutOfBounds() {
        // 小缓冲 4 字节，输入 3 个 0xCx 标记会展开成 6 字节（' ','A',' ','B',' ','C'）
        val lz = Lz77Decompressor(4)
        val input = byteArrayOf(0xC1.toByte(), 0xC2.toByte(), 0xC3.toByte())
        val out = lz.decompress(input)
        assertEquals(4, out.size)
        assertArrayEquals(byteArrayOf(0x20, 'A'.code.toByte(), 0x20, 'B'.code.toByte()), out)
        // 池缓冲仍被回收
        val p = lz.pool.acquire()
        assertNotNull(p)
        if (p != null) lz.pool.release(p)
    }

    @Test
    fun huffMalformedCodeLengthBeyond32StopsInsteadOfMincodeTableOverflow() {
        val h = newBareHuff()
        val table1 = IntArray(256) { 0 } // t1 and 0x80 == 0，初始 codelen = 0
        val mincode = LongArray(33) { Long.MAX_VALUE } // code < Long.MAX_VALUE 恒成立，驱使 codelen 超过 32
        val dict = arrayListOf(CDICEntry(byteArrayOf(1), false))
        injectHuffFields(h, table1, mincode, dict)

        // 8 字节零输入：旧代码 while (code < mincodeTable[codelen]) 无上界 -> mincodeTable[33] 抛 AIOOBE
        val out = h.decompress(ByteArray(8))
        assertEquals(0, out.size)
    }

    @Test
    fun huffOutOfRangeDictionaryIndexStopsInsteadOfCrashing() {
        val h = newBareHuff()
        // codelen = 4, bit7 置位跳过 mincode 循环，t1 shr 8 = 1 -> maxcode = (2 shl 28) - 1 -> index = 1
        val table1 = IntArray(256) { 0x184 }
        injectHuffFields(
            h, table1, LongArray(33),
            arrayListOf(CDICEntry(byteArrayOf(0x55), true)) // 字典只有下标 0，没有下标 1
        )
        val out = h.decompress(ByteArray(8))
        assertEquals(0, out.size)
    }
}
