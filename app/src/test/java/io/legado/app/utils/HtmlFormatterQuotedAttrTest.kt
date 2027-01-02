package io.legado.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.URL

class HtmlFormatterQuotedAttrTest {

    @Test
    fun tagsWithGreaterThanInsideQuotedAttributesDoNotLeakFragments() {
        val withQuotedGt = "<p data-x=\"3>2\">第一段</p><span title='a>b'>第二段</span>"
        val cleanEquivalent = "<p>第一段</p>第二段"
        assertEquals(HtmlFormatter.format(cleanEquivalent), HtmlFormatter.format(withQuotedGt))

        val divWithGt = "<div title=\"x > y\"><p>内容</p></div>"
        assertEquals(HtmlFormatter.format("<div><p>内容</p></div>"), HtmlFormatter.format(divWithGt))
    }

    @Test
    fun imageWithGreaterThanInOtherAttributeIsStillNormalized() {
        val url = URL("https://example.com/ch/1")
        assertEquals(
            "前<img src=\"https://example.com/ch/cover.jpg\">后",
            HtmlFormatter.formatKeepImg("前<img data-x=\"a>b\" src=\"cover.jpg\">后", url),
        )
        assertEquals(
            HtmlFormatter.formatKeepImg("前<img src=\"cover.jpg\" data-y=\"x>y\">后", url),
            HtmlFormatter.formatKeepImg("前<img src=\"cover.jpg\">后", url),
        )
    }
}
