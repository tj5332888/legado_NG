package io.legado.app.model.analyzeRule

import io.legado.app.receiver.NetworkReceiverTestApp
import io.legado.app.utils.HtmlFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
class XPathAndHtmlFormatFixTest {

    @Test
    fun tdTrFragmentWithTrailingNewlineOrUppercaseIsWrappedInTable() {
        // 末尾带换行：原实现 endsWith("</td>") 为 false，裸 td/tr 被 jsoup 丢弃标签
        val html = "<td class=\"name\">第一章</td>\n"
        val parser = AnalyzeByXPath(html)
        val list = parser.getStringList("//td[@class='name']/text()")
        assertEquals(listOf("第一章"), list)

        // 大写闭合标签 + 末尾空白
        val html2 = "<TR><TD>甲</TD><TD>乙</TD></TR>  \n"
        val parser2 = AnalyzeByXPath(html2)
        assertEquals(listOf("甲", "乙"), parser2.getStringList("//td/text()"))
    }

    @Test
    fun singleRuleBranchUsesNormalizedRuleInsteadOfRawXPathString() {
        val html = "<div class='a'>你好</div>"
        val xPath = "//div[@class='a']/text()  "
        // RuleAnalyzer.splitRule 会把首尾空格规则规整，getStringList/getString 应与 getElements 一致走 rules[0]
        val parser = AnalyzeByXPath(html)
        assertEquals(listOf("你好"), parser.getStringList(xPath))
        assertEquals("你好", parser.getString(xPath))
    }

    @Test
    fun htmlFormatterStripsCommentsContainingGreaterThanAndMultilineComments() {
        val html = "<p>第一段正文</p><!-- 作者注：x > 0 且 y < 1 --><p>第二段正文</p>" +
            "<!-- 多行注释\n带 <b>标签</b> 和 > 符号 -->"
        val out = HtmlFormatter.format(html)
        assertFalse("注释内容不应泄漏进正文: $out", out.contains("作者注") || out.contains("多行注释") || out.contains("x > 0"))
        assertTrue(out.contains("第一段正文"))
        assertTrue(out.contains("第二段正文"))
    }
}
