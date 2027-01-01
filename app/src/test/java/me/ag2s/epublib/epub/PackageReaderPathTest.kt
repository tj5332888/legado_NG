package me.ag2s.epublib.epub

import me.ag2s.epublib.domain.EpubBook
import me.ag2s.epublib.domain.MediaTypes
import me.ag2s.epublib.domain.Resource
import me.ag2s.epublib.domain.Resources
import org.junit.Assert.assertEquals
import org.junit.Test

class PackageReaderPathTest {

    private fun chapterRes(id: String, zipPath: String) =
        Resource(id, "<html><body>$id</body></html>".toByteArray(Charsets.UTF_8), zipPath, MediaTypes.XHTML)

    private fun buildOpfXml(itemsXml: String, spineXml: String): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="bid">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>路径测试书</dc:title>
            <dc:identifier id="bid">urn:test:1</dc:identifier>
            <dc:language>zh</dc:language>
          </metadata>
          <manifest>$itemsXml</manifest>
          <spine>$spineXml</spine>
        </package>
    """.trimIndent().trim()

    @Test
    fun manifestHrefsWithPlusPercentFragmentAndLeadingSlashAreAllMatched() {
        val resources = Resources()
        resources.add(chapterRes("r1", "OPS/text/ch+1.xhtml"))
        resources.add(chapterRes("r2", "OPS/text/a b.xhtml"))
        resources.add(chapterRes("r3", "OPS/text/100%.xhtml"))
        resources.add(chapterRes("r4", "OPS/text/ch4.xhtml"))

        val items = """
            <item id="c1" href="text/ch+1.xhtml" media-type="application/xhtml+xml"/>
            <item id="c2" href="text/a%20b.xhtml" media-type="application/xhtml+xml"/>
            <item id="c3" href="text/100%.xhtml" media-type="application/xhtml+xml"/>
            <item id="c4" href="/OPS/text/ch4.xhtml#sec1" media-type="application/xhtml+xml"/>
        """.trimIndent()
        val spine = """
            <itemref idref="c1"/><itemref idref="c2"/>
            <itemref idref="c3"/><itemref idref="c4"/>
        """.trimIndent()
        val opfBytes = buildOpfXml(items, spine).toByteArray(Charsets.UTF_8)
        val opfRes = Resource("opf", opfBytes, "OPS/content.opf", MediaTypes.XHTML)
        val book = EpubBook()

        PackageDocumentReader.read(opfRes, EpubReader(), book, resources)

        val hrefs = book.spine.spineReferences.map { it.resource.href }.toSet()
        assertEquals("4 个章节都应进入书脊，实际: $hrefs", 4, book.spine.size())
        assertEquals(
            setOf("OPS/text/ch+1.xhtml", "OPS/text/a b.xhtml", "OPS/text/100%.xhtml", "OPS/text/ch4.xhtml"),
            hrefs
        )
        assertEquals("路径测试书", book.metadata.firstTitle)
    }

    @Test
    fun utf16LeOpfBomAndChineseTitleAreNotCorruptedByDefaultCharsetReencoding() {
        val xml = buildOpfXml(
            """<item id="c1" href="text/c1.xhtml" media-type="application/xhtml+xml"/>""",
            """<itemref idref="c1"/>"""
        ).replace("路径测试书", "中文书名甲").replace("encoding=\"UTF-8\"", "encoding=\"UTF-16LE\"")
        val body = xml.toByteArray(Charsets.UTF_16LE)
        val withBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + body
        val opfRes = Resource("opf", withBom, "OPS/content.opf", MediaTypes.XHTML, "UTF-16LE")

        val resources = Resources()
        resources.add(chapterRes("r1", "OPS/text/c1.xhtml"))
        val book = EpubBook()

        PackageDocumentReader.read(opfRes, EpubReader(), book, resources)

        assertEquals("中文书名甲", book.metadata.firstTitle)
        assertEquals(1, book.spine.size())
    }

    @Test
    fun containerXmlWithNamespacePrefixFindsRealOpfFullPath() {
        val containerXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <c:container version="1.0" xmlns:c="urn:oasis:names:tc:opendocument:xmlns:container">
              <c:rootfiles>
                <c:rootfile full-path="/OPS/自定义.opf" media-type="application/oebps-package+xml"/>
              </c:rootfiles>
            </c:container>
        """.trimIndent().trim()
        val resources = Resources()
        resources.add(Resource("META-INF/container.xml", containerXml.toByteArray(Charsets.UTF_8),
            "META-INF/container.xml", MediaTypes.XHTML))

        val reader = EpubReader()
        val m = EpubReader::class.java.getDeclaredMethod("getPackageResourceHref", Resources::class.java)
        m.isAccessible = true
        // 注意 getPackageResourceHref 原实现会 remove container.xml，每次独立资源
        val result = m.invoke(reader, resources) as String
        assertEquals("OPS/自定义.opf", result)
    }
}
