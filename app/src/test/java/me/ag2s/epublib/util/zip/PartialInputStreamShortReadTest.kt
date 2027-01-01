package me.ag2s.epublib.util.zip

import me.ag2s.base.PfdHelper
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException

/** 纯 JVM 测试（不依赖 Robolectric / Android Os）：验证 PartialInputStream 短读偏移与 PfdHelper EOF 判定 */
class PartialInputStreamShortReadTest {

    companion object {
        private fun dummyLockPfd(): android.os.ParcelFileDescriptor {
            // 只作为 synchronized(pfd) 锁对象，所有实际读 seek/read 均已被测试子类重写不触碰 fd
            val f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }
            val u = f.get(null)
            return u.javaClass.getMethod("allocateInstance", Class::class.java).invoke(u, android.os.ParcelFileDescriptor::class.java) as android.os.ParcelFileDescriptor
        }
    }

    private class ShortReadPartialStream(
        data: ByteArray,
        private val maxChunk: Int
    ) : AndroidZipFile.PartialInputStream(dummyLockPfd(), 0L, data.size.toLong()) {
        private val content = data
        private var srcPos = 0L

        override fun seekTo(position: Long) {
            srcPos = position
        }

        override fun readFromPfd(b: ByteArray, off: Int, len: Int): Int {
            if (srcPos >= content.size) return 0 // Os.read EOF 返回 0
            val n = minOf(len, maxChunk, (content.size - srcPos).toInt())
            System.arraycopy(content, srcPos.toInt(), b, off, n)
            srcPos += n
            return n
        }

        override fun readByteFromPfd(): Int {
            if (srcPos >= content.size) return -1
            val v = content[srcPos.toInt()].toInt() and 0xFF; srcPos++; return v
        }
    }

    @Test
    fun shortReadsAdvanceByActualCountNotRequestedLen() {
        val data = ByteArray(200) { (it % 101).toByte() }
        // 每次请求 64 字节但底层每次最多返回 5 字节
        val stream = ShortReadPartialStream(data, maxChunk = 5)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64)
        while (true) {
            val n = stream.read(buf, 0, buf.size)
            if (n < 0) break
            out.write(buf, 0, n)
        }
        assertEquals(200, out.size())
        assertArrayEquals(data, out.toByteArray())
        assertEquals(-1, stream.read(buf, 0, 64)) // 读完后再读返回 -1

        // 单字节读全 200 个后再读返回 -1
        val byteStream = ShortReadPartialStream(data, maxChunk = 1)
        val outSingle = ByteArrayOutputStream()
        while (true) {
            val b = byteStream.read()
            if (b == -1) break
            outSingle.write(b)
        }
        assertArrayEquals(data, outSingle.toByteArray())
        assertEquals(-1, byteStream.read())
    }

    @Test
    fun lenZeroAndBoundsRespected() {
        val data = ByteArray(50) { it.toByte() }
        val stream = ShortReadPartialStream(data, maxChunk = 5)
        assertEquals(0, stream.read(ByteArray(4), 0, 0)) // len=0 返回 0 符合 InputStream 契约
        // 末尾只剩 3 字节时请求 20 也只读到 3 且正确结束
        val first47 = ByteArray(47)
        var off47 = 0
        while (off47 < 47) {
            val r = stream.read(first47, off47, 47 - off47)
            check(r > 0)
            off47 += r
        }
        assertEquals(47, off47)
        val tail = ByteArray(20)
        val n = stream.read(tail, 0, 20)
        assertEquals(3, n)
        assertArrayEquals(byteArrayOf(47, 48, 49), tail.copyOf(n))
        assertEquals(-1, stream.read(tail, 0, 20))
    }
}
