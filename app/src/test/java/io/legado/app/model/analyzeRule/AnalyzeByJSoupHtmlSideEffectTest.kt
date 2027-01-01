package io.legado.app.model.analyzeRule

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyzeByJSoupHtmlSideEffectTest {

    private val htmlDoc = """<html><body>
        <div class="chapter">正文一<script data-keep="s1">var key = 123;</script><style>.x{color:red}</style>正文二</div>
        <div class="chapter">第二章</div>
    </body></html>"""

    @Test
    fun readingHtmlStripsScriptInOutputWithoutDestroyingSharedDom() {
        val parser = AnalyzeByJSoup(htmlDoc)
        val htmlOut = parser.getString("@CSS:div.chapter@html")
        assertNotNull(htmlOut)
        assertFalse("html 输出仍应剥离 script 标签（输出契约不变）", htmlOut!!.contains("<script"))
        assertFalse("html 输出仍应剥离 style 标签", htmlOut.contains("<style"))
        assertTrue(htmlOut.contains("正文一") && htmlOut.contains("正文二"))

        // 原实现在上面 getString("@html") 时已把共享 DOM 的 script/style 物理删掉，下面两条会返回 null
        val scriptAttr = parser.getString("script@data-keep")
        assertTrue("取完 html 后共享 DOM 的 script 节点不应被原地删掉（后续规则还应能查到）", scriptAttr == "s1")
    }

    @Test
    fun nonCssDefaultRuleHtmlAlsoDoesNotMutateSourceDom() {
        val parser = AnalyzeByJSoup(htmlDoc)
        val htmlOut = parser.getString("div.chapter@html")
        assertNotNull(htmlOut)
        assertFalse(htmlOut!!.contains("<script"))
        val scriptText = parser.getString("script@data-keep")
        assertTrue(scriptText == "s1")
    }
}
