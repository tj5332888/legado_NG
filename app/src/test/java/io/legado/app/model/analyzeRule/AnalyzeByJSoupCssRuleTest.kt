package io.legado.app.model.analyzeRule

import org.junit.Assert.assertEquals
import org.junit.Test

/** 纯 JVM 测试（AnalyzeByJSoup 使用 jsoup 纯 JVM 解析） */
class AnalyzeByJSoupCssRuleTest {

    private val html = """
        <html><body>
            <div class="title">书名甲</div>
            <div class="title">书名乙</div>
            <a class="link" href="https://example.com/1">第一章</a>
            <span class="other">其它</span>
        </body></html>
    """.trimIndent()

    @Test
    fun cssRuleWithoutAtSuffixReturnsElementTextInsteadOfThrowing() {
        val parser = AnalyzeByJSoup(html)
        // 修复前 lastIndex = -1 直接 ruleStrX.take(-1) 抛 IllegalArgumentException
        assertEquals("书名甲\n书名乙", parser.getString("@CSS:.title"))
        assertEquals(listOf("书名甲", "书名乙"), parser.getStringList("@CSS:.title"))
        // 组合选择器
        assertEquals("其它", parser.getString("@CSS:.other"))
    }

    @Test
    fun cssRuleWithAttributeOrTagSuffixUnchanged() {
        val parser = AnalyzeByJSoup(html)
        assertEquals("书名甲\n书名乙", parser.getString("@CSS:.title@text"))
        assertEquals("https://example.com/1", parser.getString("@CSS:a.link@href"))
        // 多分支回退：第一分支无结果时回退第二分支
        assertEquals("https://example.com/1", parser.getString("@CSS:.missing@text||a.link@href"))
    }
}
