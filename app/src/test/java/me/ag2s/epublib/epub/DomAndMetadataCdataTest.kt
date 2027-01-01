package me.ag2s.epublib.epub

import me.ag2s.epublib.domain.MediaTypes
import me.ag2s.epublib.domain.Resource
import me.ag2s.epublib.util.ResourceUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.xml.namespace.QName

class DomAndMetadataCdataTest {

    private fun parseDom(xml: String) = ResourceUtil.getAsDocument(
        Resource(xml.toByteArray(Charsets.UTF_8), "test.xml")
    )

    @Test
    fun textChildrenContentIncludesMixedTextAndCdataNodes() {
        val doc = parseDom("<ncx xmlns=\"http://www.daisy.org/z3986/2005/ncx/\"><text>第一<![CDATA[章]]>节<![CDATA[终]]></text></ncx>")
        val textEl = doc.getElementsByTagNameNS("http://www.daisy.org/z3986/2005/ncx/", "text").item(0) as org.w3c.dom.Element
        assertEquals("第一章节终", DOMUtil.getTextChildrenContent(textEl))

        val pureCdata = parseDom("<root><![CDATA[纯CDATA内容]]></root>").documentElement
        assertEquals("纯CDATA内容", DOMUtil.getTextChildrenContent(pureCdata))
    }

    @Test
    fun elementsTextChildFallsBackToTagNameWhenDcNamespaceMissing() {
        val doc = parseDom("<metadata><title>无命名空间标题</title><title>第二标题</title></metadata>")
        val list = DOMUtil.getElementsTextChild(
            doc.documentElement, "http://purl.org/dc/elements/1.1/", "title"
        )
        assertEquals(listOf("无命名空间标题", "第二标题"), list)
    }

    @Test
    fun metadataWithCdataTitleDescriptionAndMixedEpub2Epub3MetaParsesCleanly() {
        val opfXml = """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bid">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:title><![CDATA[CDATA书名甲]]></dc:title>
    <dc:description><![CDATA[第一段简介]]></dc:description>
    <dc:language>zh</dc:language>
    <dc:identifier id="bid">urn:test:cdata</dc:identifier>
    <meta property="rendition:layout">pre-paginated</meta>
    <meta property="rendition:orientation">portrait</meta>
    <meta name="cover" content="cover-img"/>
    <meta name="calibre:series_index" content="2"/>
  </metadata>
  <manifest/>
  <spine/>
</package>""".toByteArray(Charsets.UTF_8)
        val doc = parseDom(String(opfXml, Charsets.UTF_8))
        val meta = PackageDocumentMetadataReader.readMetadata(doc)

        assertEquals("CDATA书名甲", meta.firstTitle)
        assertEquals(listOf("第一段简介"), meta.descriptions)
        assertEquals("cover-img", meta.getMetaAttribute("cover"))
        assertEquals("2", meta.getMetaAttribute("calibre:series_index"))
        org.junit.Assert.assertNull("EPUB3 无 name 的 property meta 不应在 metaAttributes 里产生空键", meta.getMetaAttribute(""))
        assertEquals("pre-paginated", meta.otherProperties[QName("rendition:layout")])
        assertEquals("portrait", meta.otherProperties[QName("rendition:orientation")])
    }
}
