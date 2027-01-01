package io.legado.app.web.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class McpTextSanitizerQuoteTest {

    @Test
    fun imageTagWithAngleBracketInsideQuotedAltIsReplacedCleanlyWithoutHtmlTail() {
        val doubleQ = "前文 <img src=\"a.png\" alt=\"比例3 > 2\"> 后文"
        assertEquals("前文 比例3 > 2 后文", McpTextSanitizer.forModel(doubleQ))

        val singleQ = "<img alt='x > y' src='a.png'/>"
        assertEquals("x > y", McpTextSanitizer.forModel(singleQ))

        // '>' 出现在排在 alt 前面的属性引号里也不能提前截断标签
        val dataAttrGt = "A<img data-info=\"left > right\" alt=\"说明 > 内容\" src=\"1.png\">B"
        assertEquals("A说明 > 内容B", McpTextSanitizer.forModel(dataAttrGt))
    }

    @Test
    fun dataAltAttributeIsNotMistakenForRealAltAndDataImageAltPreserved() {
        // 无 alt 但有 data-alt：应回退 [图片] 而非把 data-alt 值当正文
        assertEquals("[图片]", McpTextSanitizer.forModel("<img data-alt=\"伪替代文字\" src=\"x.png\">"))
        // 普通无 alt 图片仍回退 [图片]
        assertEquals("[图片]", McpTextSanitizer.forModel("<img src=\"plain.png\">"))
        // data:image 内嵌 base64 图片保留 alt 文本且绝不泄漏 base64 数据
        val embedded = "段落<img src=\"data:image/png;base64,iVBORw0KGgoAAAANSUhEUg==\" alt=\"内嵌插图\">结尾"
        assertEquals("段落内嵌插图结尾", McpTextSanitizer.forModel(embedded))
        assertFalse(McpTextSanitizer.forModel(embedded).contains("base64"))
    }
}
