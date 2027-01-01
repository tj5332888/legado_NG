package io.legado.app.model.epub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubBodyReaderImageSrcTest {

    @Test
    fun relativeImageUrlsKeepLiteralPlusSignWhenResolved() {
        val html = """<html><body>
            <img src="a+b.png"/>
            <img src="../img/pic+1.png"/>
            <img src="中文.png"/>
        </body></html>"""
        val body = EpubBodyReader.body(
            resourceHref = "OEBPS/text/ch1.xhtml",
            html = { html },
            startFragmentId = null,
            endFragmentId = null,
            removeHeadings = false,
            capture = null,
        )
        val imgs = body.select("img")
        assertEquals(3, imgs.size)
        val s0 = imgs[0].attr("src")
        val s1 = imgs[1].attr("src")
        val s2 = imgs[2].attr("src")
        assertTrue("文件名中的字面 + 不应被 URLDecoder 转成空格，实际=$s0", s0.contains("a+b.png") && !s0.contains("a b.png"))
        assertTrue("父目录相对路径解析后仍应保留 +，实际=$s1", s1.contains("OEBPS/img/pic+1.png"))
        // 非 ASCII 文件名仍与原先一样解码为可读中文字符（不破坏原有解码语义）
        assertEquals("OEBPS/text/中文.png", s2)
    }
}
