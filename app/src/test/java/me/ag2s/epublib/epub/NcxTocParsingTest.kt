package me.ag2s.epublib.epub

import me.ag2s.epublib.domain.EpubBook
import me.ag2s.epublib.domain.MediaTypes
import me.ag2s.epublib.domain.Resource
import me.ag2s.epublib.domain.Resources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class NcxTocParsingTest {

    private fun chapterRes(zipPath: String) =
        Resource(zipPath, "<html><body>$zipPath</body></html>".toByteArray(Charsets.UTF_8), zipPath, MediaTypes.XHTML)

    @Test
    fun ncxV2HandlesPlusInSrcAndMalformedPercentWithoutLosingWholeToc() {
        val resources = Resources()
        resources.add(chapterRes("OEBPS/text/ch+1.xhtml"))
        resources.add(chapterRes("OEBPS/text/ch2.xhtml"))
        resources.add(chapterRes("OEBPS/text/bad%zz.xhtml"))

        val ncxXml = """<?xml version="1.0" encoding="UTF-8"?>
<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
  <navMap>
    <navPoint id="n1" playOrder="1">
      <navLabel><text>加号章节</text></navLabel>
      <content src="text/ch+1.xhtml#s1"/>
    </navPoint>
    <navPoint id="n2" playOrder="2">
      <navLabel><text>百分号异常字符</text></navLabel>
      <content src="text/bad%zz.xhtml"/>
    </navPoint>
    <navPoint id="n3" playOrder="3">
      <navLabel><text>普通章</text></navLabel>
      <content src="text/ch2.xhtml"/>
    </navPoint>
  </navMap>
</ncx>""".toByteArray(Charsets.UTF_8)
        val ncxRes = Resource("ncx", ncxXml, "OEBPS/toc.ncx", MediaTypes.NCX)
        val book = EpubBook()
        book.resources = resources
        book.spine.tocResource = ncxRes

        val result = NCXDocumentV2.read(book, EpubReader())
        assertNotNull(result)
        val toc = book.tableOfContents.tocReferences
        assertEquals("NCX V2 目录解析不应因百分号或 '+' 整体失败，实际条数=${toc.size}", 3, toc.size)
        assertEquals("加号章节", toc[0].title)
        assertEquals("OEBPS/text/ch+1.xhtml", toc[0].resource?.href)
        assertEquals("s1", toc[0].fragmentId)
        assertEquals("OEBPS/text/bad%zz.xhtml", toc[1].resource?.href)
        assertEquals("OEBPS/text/ch2.xhtml", toc[2].resource?.href)
    }

    @Test
    fun navV3PrefersTocNavOverLandmarksAndSupportsPrefixTagsAndNestedSpanGroups() {
        val resources = Resources()
        resources.add(chapterRes("OEBPS/text/ch+1.xhtml"))
        resources.add(chapterRes("OEBPS/text/bad%zz.xhtml"))
        resources.add(chapterRes("OEBPS/text/landmark.xhtml"))

        val navXml = """<?xml version="1.0" encoding="UTF-8"?>
<h:html xmlns:h="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
  <h:body>
    <h:nav epub:type="landmarks">
      <h:ol><h:li><h:a href="text/landmark.xhtml">封面地标</h:a></h:li></h:ol>
    </h:nav>
    <h:nav epub:type="toc">
      <h:ol>
        <h:li><h:a href="text/ch+1.xhtml">第一章+</h:a></h:li>
        <h:li><h:span>卷一分组</h:span>
          <h:ol>
            <h:li><h:a href="text/bad%zz.xhtml">子章百分号</h:a></h:li>
          </h:ol>
        </h:li>
      </h:ol>
    </h:nav>
  </h:body>
</h:html>""".toByteArray(Charsets.UTF_8)
        val navRes = Resource("htmltoc", navXml, "OEBPS/nav.xhtml", MediaTypes.XHTML)
        val book = EpubBook()
        book.resources = resources
        book.spine.tocResource = navRes

        val result = NCXDocumentV3.read(book, EpubReader())
        assertNotNull(result)
        val toc = book.tableOfContents.tocReferences
        assertEquals("应选 epub:type=toc 的 nav 并支持前缀标签解析，而非 landmarks 或回退失败", 2, toc.size)
        assertEquals("第一章+", toc[0].title)
        assertEquals("OEBPS/text/ch+1.xhtml", toc[0].resource?.href)
        assertEquals("父级 span 标题不应被抓成第一个子链接文字", "卷一分组", toc[1].title)
        assertEquals(1, toc[1].children.size)
        assertEquals("子章百分号", toc[1].children[0].title)
        assertEquals("OEBPS/text/bad%zz.xhtml", toc[1].children[0].resource?.href)
    }
}
