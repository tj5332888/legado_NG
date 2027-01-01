package me.ag2s.epublib.epub

import me.ag2s.epublib.domain.EpubBook
import me.ag2s.epublib.domain.Resource
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [35], manifest = org.robolectric.annotation.Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class EpubWriterRobustnessTest {

    private fun minimalBook(): EpubBook {
        val book = EpubBook()
        book.metadata.language = "zh"
        book.metadata.titles.add("TestBook")
        val res = Resource("<html><body>hi</body></html>".toByteArray(Charsets.UTF_8), "Text/ch1.xhtml")
        book.resources.add(res)
        book.spine.addResource(res)
        return book
    }

    @Test
    fun bookProcessorConstructorInitializesProcessorAndWritesValidEpub() {
        val writer = EpubWriter(BookProcessor.IDENTITY_BOOKPROCESSOR)
        var ended = false
        writer.setCallback(object : EpubWriterProcessor.Callback {
            override fun onEnd(epubBook: EpubBook) {
                ended = true
            }
        })
        val out = ByteArrayOutputStream()
        writer.write(minimalBook(), out)
        assertTrue(ended)

        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                names.add(e.name)
                zin.closeEntry()
                e = zin.nextEntry
            }
        }
        assertTrue(names.contains("mimetype"))
        assertTrue(names.contains("META-INF/container.xml"))
        assertTrue(names.contains("OEBPS/content.opf"))
        assertTrue(names.contains("OEBPS/Text/ch1.xhtml"))
    }

    private class FailingResource : Resource("Text/broken.xhtml") {
        @Volatile
        var closed = false

        override fun getInputStream(): InputStream {
            return object : FilterInputStream(ByteArrayInputStream(ByteArray(4096))) {
                override fun read(): Int = throw IOException("simulated read failure")
                override fun read(b: ByteArray, off: Int, len: Int): Int =
                    throw IOException("simulated read failure")
                override fun close() {
                    closed = true
                    super.close()
                }
            }
        }
    }

    @Test
    fun resourceReadFailureThrowsAndClosesInputStream() {
        val book = minimalBook()
        val failing = FailingResource()
        book.resources.add(failing)
        val out = ByteArrayOutputStream()
        var thrown: Throwable? = null
        try {
            EpubWriter().write(book, out)
        } catch (e: Throwable) {
            thrown = e
        }
        assertTrue("must throw IOException on failing resource instead of writing broken epub: thrown=" + thrown, thrown is IOException)
        assertTrue("must close resource InputStream on exception", failing.closed)
    }

    private class TrackCloseOutputStream : ByteArrayOutputStream() {
        @Volatile
        var closed = false
        override fun close() {
            closed = true
            super.close()
        }
    }

    @Test
    fun successfulWriteStillClosesOutputStreamGuard() {
        val out = TrackCloseOutputStream()
        EpubWriter().write(minimalBook(), out)
        assertTrue(out.closed)
    }
}
