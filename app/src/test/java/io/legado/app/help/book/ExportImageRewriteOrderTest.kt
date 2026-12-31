package io.legado.app.help.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ExportImageRewriteOrderTest {

    @Test
    fun onlyImgSrcAttributeSpanIsRewrittenAndPlainTextUrlIsUntouched() {
        val content = """正文中提到 https://cdn.example.com/a.jpg 后看图：<img alt="x" src="a.jpg">"""
        val result = ExportContentImageProcessor.rewriteImageSources(content) { raw ->
            if (raw == "a.jpg") "../Images/hash_a.jpg" else null
        }
        assertEquals(
            """正文中提到 https://cdn.example.com/a.jpg 后看图：<img alt="x" src="../Images/hash_a.jpg">""",
            result,
        )
    }

    @Test
    fun nullResolutionKeepsOriginalSrcInsteadOfDeadLink() {
        val content = """<p><img src="cached.jpg" /><img src="missing.jpg" /></p>"""
        val result = ExportContentImageProcessor.rewriteImageSources(content) { raw ->
            if (raw == "cached.jpg") "../Images/cached.jpg" else null
        }
        assertEquals("""<p><img src="../Images/cached.jpg" /><img src="missing.jpg" /></p>""", result)
    }

    @Test
    fun specialCharsAndMultipleMatchesOnSameLineAreHandledLiterally() {
        val content = """<img src="1.jpg">中间<img src="2.jpg">"""
        val result = ExportContentImageProcessor.rewriteImageSources(content) { raw ->
            when (raw) {
                "1.jpg" -> "../Images/a$1\\b.jpg"
                "2.jpg" -> "../Images/c.jpg"
                else -> null
            }
        }
        assertEquals("""<img src="../Images/a$1\b.jpg">中间<img src="../Images/c.jpg">""", result)
    }

    @Test
    fun purifyRuleConvertingImageToTextSurvivesPlainTextImageRemovalWhenRunFirst() {
        val rawChapter = """标题<p>正文1</p><img src="emoji.png"><img src="ad.jpg">"""
        // 模拟书源净化规则把 emoji.png 图片标签替换为文字
        val afterRule = rawChapter.replace(Regex("<img[^>]*src=\"emoji\\.png\"[^>]*>"), "[表情]")
        val finalPlainText = ExportContentImageProcessor.process(
            content = afterRule,
            plainText = true,
            filterInteractiveImages = false,
        )
        assertEquals("标题<p>正文1</p>[表情]", finalPlainText)
        assertFalse(finalPlainText.contains("<img"))
    }
}
