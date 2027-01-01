package me.ag2s.epublib.epub

import me.ag2s.epublib.domain.EpubBook
import me.ag2s.epublib.domain.GuideReference
import me.ag2s.epublib.domain.Resource
import me.ag2s.epublib.domain.TOCReference
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = io.legado.app.receiver.NetworkReceiverTestApp::class)
class EpubNavSpanAndNullResourceTest {

    private fun writeZipEntries(book: EpubBook): Map<String, String> {
        val out = ByteArrayOutputStream()
        EpubWriter().write(book, out)
        val entries = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                if (!e.isDirectory) entries[e.name] = zin.readBytes().toString(Charsets.UTF_8)
                zin.closeEntry()
                e = zin.nextEntry
            }
        }
        return entries
    }

    private fun baseBook(version: String): EpubBook {
        val book = EpubBook()
        book.version = version
        book.metadata.language = "zh"
        book.metadata.titles.add("TestBook")
        return book
    }

    @Test
    fun epub3NavKeepsSpanLabelForNullResourceParentWithoutBareNestedOl() {
        val book = baseBook("3.0")
        val ch1 = Resource("<html><body>ch1</body></html>".toByteArray(), "Text/ch1.xhtml")
        val ch2 = Resource("<html><body>ch2</body></html>".toByteArray(), "Text/ch2.xhtml")
        book.resources.add(ch1)
        book.resources.add(ch2)
        book.spine.addResource(ch1)
        book.spine.addResource(ch2)

        val parent = TOCReference("PureVolumeGroupLabel", null)
        parent.children.add(TOCReference("ChapterOneLink", ch1))
        parent.children.add(TOCReference("ChapterTwoLink", ch2))
        book.tableOfContents.tocReferences.add(parent)

        val entries = writeZipEntries(book)
        val navHtml = entries.values.firstOrNull { it.contains("<nav") }
        assertNotNull("exported epub3 must contain nav document", navHtml)
        val doc = Jsoup.parse(navHtml!!)
        for (ol in doc.select("ol")) {
            assertTrue("every <ol> must be directly inside body or <li>, not another <ol>", ol.parent()?.tagName() != "ol")
        }
        val spanTexts = doc.select("span").map { it.text() }
        assertTrue("null-resource parent label must be preserved as span text: $spanTexts", spanTexts.contains("PureVolumeGroupLabel"))
        val links = doc.select("a")
        assertTrue(links.any { it.text() == "ChapterOneLink" })
        assertTrue(links.all { it.attr("href").isNotBlank() })
    }

    @Test
    fun completeHrefAndGuideHandleNullResourceWithoutNpe() {
        val ref = TOCReference("groupOnly", null)
        val hrefResult = runCatching { ref.completeHref }
        assertNull("getCompleteHref must not NPE on null resource: ${hrefResult.exceptionOrNull()}", hrefResult.exceptionOrNull())
        assertEquals("", hrefResult.getOrThrow())

        val book = baseBook("2.0")
        val ch1 = Resource("<html><body>hi</body></html>".toByteArray(), "Text/ch1.xhtml")
        book.resources.add(ch1)
        book.spine.addResource(ch1)
        book.tableOfContents.tocReferences.add(TOCReference("Chapter", ch1))
        book.guide.references.add(GuideReference(null, "toc", "BrokenNullGuideRef"))
        book.guide.references.add(GuideReference(ch1, "toc", "ValidGuideRef"))

        val err = runCatching { writeZipEntries(book) }.exceptionOrNull()
        assertNull("write with null-resource guide ref must not crash: $err", err)
        val entries = writeZipEntries(book)
        val opf = entries["OEBPS/content.opf"]!!
        assertTrue(opf.contains("ValidGuideRef"))
        assertFalse(opf.contains("BrokenNullGuideRef"))
    }
}
