package io.legado.app.model.epub

import me.ag2s.epublib.domain.Author
import me.ag2s.epublib.domain.EpubBook
import me.ag2s.epublib.domain.Resource
import me.ag2s.epublib.domain.TOCReference
import me.ag2s.epublib.epub.EpubWriter
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class EpubExportImportRoundTripTest {

    private fun exportBook(book: EpubBook): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "epub-rt-test-" + System.nanoTime()).apply { mkdirs() }
        val f = File(dir, "roundtrip.epub")
        f.outputStream().use { EpubWriter().write(book, it) }
        f.deleteOnExit()
        return f
    }

    @Test
    fun epub3ExportHasUniqueManifestIdsAndNavPropertyAndPassesOwnStrictParser() {
        val book = EpubBook()
        book.version = "3.0"
        book.metadata.language = "zh"
        book.metadata.titles.add("测试EPUB3往返")
        book.metadata.addAuthor(Author("作者"))

        val ch1 = Resource("<html><body><p>正文一</p></body></html>".toByteArray(), "Text/1.xhtml")
        val ch2 = Resource("<html><body><p>正文二</p></body></html>".toByteArray(), "Text/2.xhtml")
        val extra = Resource("body{}".toByteArray(), "Text/style.css").apply { setProperties("mathml") }
        book.resources.add(ch1)
        book.resources.add(ch2)
        book.resources.add(extra)
        book.spine.addResource(ch1)
        book.spine.addResource(ch2)

        val vol = TOCReference("第一卷", null)
        vol.children.add(TOCReference("第一章", ch1))
        vol.children.add(TOCReference("第二章", ch2))
        book.tableOfContents.tocReferences.add(vol)

        val file = exportBook(book)
        FileEpubArchive.open(file).use { archive ->
            val pub = EpubPackageParser().parse(archive)
            assertEquals(2, pub.spine.size)
            val navItems = pub.manifest.filter { "nav" in it.properties }
            assertEquals("manifest 必须有且仅有一个 properties=nav 的导航项", 1, navItems.size)
            val ids = pub.manifest.map { it.id }
            assertEquals(ids.size, ids.toSet().size)
            val toc = pub.navigation.first { "toc" in it.types }
            assertEquals(1, toc.items.size)
            assertEquals("第一卷", toc.items[0].title)
            assertEquals(2, toc.items[0].children.size)
            assertEquals("第一章", toc.items[0].children[0].title)
        }

        ZipFile(file).use { z ->
            val entry = z.getEntry("OEBPS/content.opf") ?: error("missing content.opf")
            val xml = z.getInputStream(entry).bufferedReader().readText()
            val doc = Jsoup.parse(xml, "", Parser.xmlParser())
            val items = doc.select("manifest > item")
            assertEquals(items.size, items.map { it.attr("id") }.toSet().size)
            assertTrue(items.any { it.attr("properties").contains("nav") })
            assertTrue("自定义资源 properties 也必须保留", items.any { it.attr("properties").contains("mathml") })
        }
        file.delete()
    }

    @Test
    fun epub2ExportStillPassesStrictParserRoundTripGuard() {
        val book = EpubBook()
        book.version = "2.0"
        book.metadata.language = "zh"
        book.metadata.titles.add("测试EPUB2往返")
        book.addSection("第一章", Resource("<html><body>1</body></html>".toByteArray(), "Text/1.xhtml"))
        book.addSection("第二章", Resource("<html><body>2</body></html>".toByteArray(), "Text/2.xhtml"))
        val file = exportBook(book)
        FileEpubArchive.open(file).use { archive ->
            val pub = EpubPackageParser().parse(archive)
            assertEquals(2, pub.spine.size)
            assertEquals(2, pub.navigation.first { "toc" in it.types }.items.size)
        }
        file.delete()
    }
}
