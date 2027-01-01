package me.ag2s.epublib.domain

import me.ag2s.epublib.epub.ResourcesLoader
import me.ag2s.epublib.util.zip.ZipFileWrapper
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class LazyAndZipResourceStreamTest {

    private class TrackingInputStream(
        private val payload: ByteArray,
        private val throwOomOnRead: Boolean = false
    ) : InputStream() {
        var closed = false
        private val inner = ByteArrayInputStream(payload)
        override fun read(): Int = doRead { inner.read() }
        override fun read(b: ByteArray, off: Int, len: Int): Int = doRead { inner.read(b, off, len) }
        private fun doRead(block: () -> Int): Int {
            if (throwOomOnRead) throw OutOfMemoryError("simulated OOM to trigger IOUtil null return")
            return block()
        }
        override fun close() {
            closed = true
            inner.close()
        }
    }

    private class CustomProvider(
        val factory: (String) -> InputStream
    ) : LazyResourceProvider {
        override fun getResourceStream(href: String): InputStream = factory(href)
    }

    @Test
    fun lazyResourceClosesStreamOnSuccessAndOnOomNullReturn() {
        val normalStream = TrackingInputStream("正文内容ABC".toByteArray(Charsets.UTF_8))
        val lazy1 = LazyResource(CustomProvider { normalStream }, 15, "ch1.xhtml")
        val data = lazy1.getData()
        assertArrayEquals("正文内容ABC".toByteArray(Charsets.UTF_8), data)
        assertTrue("读取完成后输入流必须关闭", normalStream.closed)
        assertTrue(lazy1.isInitialized)
        lazy1.close()
        assertFalse(lazy1.isInitialized)

        // IOUtil.toByteArray(in, size) 捕获 OutOfMemoryError 返回 null 的场景
        val oomStream = TrackingInputStream(ByteArray(100), throwOomOnRead = true)
        val lazy2 = LazyResource(CustomProvider { oomStream }, 100, "ch2.xhtml")
        assertThrows(IOException::class.java) { lazy2.getData() }
        assertTrue("OOM 返回 null 导致抛 IOException 时也必须关闭输入流", oomStream.closed)
        assertFalse("失败后 data 不应残留伪数据", lazy2.isInitialized)
    }

    @Test
    fun zipFileWrapperGetEntryReturnsNullForMissingAndEntryStreamsClosedOnLoad() {
        val tmpDir = Files.createTempDirectory("zfw-test").toFile()
        try {
            val zipFileObj = File(tmpDir, "sample.epub")
            ZipOutputStream(zipFileObj.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("OEBPS/a.txt"))
                zos.write("HelloA".toByteArray(Charsets.UTF_8))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("OEBPS/b.txt"))
                zos.write("HelloB".toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }

            val zf = ZipFile(zipFileObj)
            try {
                val wrapper = ZipFileWrapper(zf)
                assertNull("不存在的 zip 条目应返回 null 而不是抛 RuntimeException", wrapper.getEntry("missing.txt"))
                val entryA = wrapper.getEntry("OEBPS/a.txt")
                assertNotNull(entryA)
                wrapper.getInputStream(entryA).use { input ->
                    val buf = ByteArray(64)
                    val n = input.read(buf)
                    assertArrayEquals("HelloA".toByteArray(Charsets.UTF_8), buf.copyOf(n))
                }

                val opened = mutableListOf<TrackingCloseWrapper>()
                val trackingZf = object : ZipFile(zipFileObj) {
                    override fun getInputStream(entry: ZipEntry?): InputStream {
                        val base = super.getInputStream(entry)
                        val w = TrackingCloseWrapper(base)
                        opened.add(w)
                        return w
                    }
                }
                try {
                    val tw = ZipFileWrapper(trackingZf)
                    val loaded = ResourcesLoader.loadResources(tw, "UTF-8", emptyList())
                    assertEquals(2, loaded.size())
                    assertEquals(2, opened.size)
                    assertTrue("ResourcesLoader 非懒加载读取后必须关闭每个打开的独立条目流", opened.all { it.closed })
                } finally {
                    trackingZf.close()
                }
            } finally {
                zf.close()
            }
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    private class TrackingCloseWrapper(inner: InputStream?) : FilterInputStream(inner) {
        var closed = false
        override fun close() {
            closed = true
            super.close()
        }
    }
}
