package io.legado.app.model.analyzeRule

import org.junit.Assert.assertEquals
import org.junit.Test

/** 纯 JVM 测试：验证非 [] 与 [] 式索引/区间/步长选择 */
class ElementsSingleIndexTest {

    private fun doc10(): AnalyzeByJSoup {
        val ps = (0 until 10).joinToString("") { "<p>p$it</p>" }
        return AnalyzeByJSoup("<html><body>$ps</body></html>")
    }

    private fun selectTexts(rule: String): List<String> =
        doc10().getStringList("$rule@text")

    @Test
    fun negativeStepInBracketRangeKeepsStrideMagnitude() {
        // [8:2:-2] 应从索引 8 倒序跨步长 2 走到 2 -> p8, p6, p4, p2
        // 原代码把 step = -2 + len(10) = 8，结果 downTo 步长 8 只取出 p8 一个
        assertEquals(listOf("p8", "p6", "p4", "p2"), selectTexts("tag.p[8:2:-2]"))
        // 正步长 [0:8:3] -> p0, p3, p6
        assertEquals(listOf("p0", "p3", "p6"), selectTexts("tag.p[0:8:3]"))
        // 省略区间端点 [:3] -> p0..p3，[-3:] -> 末尾三项
        assertEquals(listOf("p0", "p1", "p2", "p3"), selectTexts("tag.p[:3]"))
        assertEquals(listOf("p7", "p8", "p9"), selectTexts("tag.p[-3:]"))
    }

    @Test
    fun legacyColonIndexListKeepsDiscreteIndicesInOrder() {
        // 非 [] 写法按 ':' 分隔离散索引，原实现语义应保持
        assertEquals(listOf("p0", "p2", "p5"), selectTexts("tag.p.0:2:5"))
        assertEquals(listOf("p5", "p1"), selectTexts("tag.p.5:1"))
    }

    @Test
    fun malformedIndexRulesDoNotThrowNumberFormatException() {
        // 连续双冒号空段/尾随冒号空数字段经 getStringList 完整规则链不应抛 NumberFormatException
        for (rule in listOf("tag.p.0::2@text", "tag.p.0:@text", "tag.p:@text", "tag.p@")) {
            doc10().getStringList(rule)
        }
    }
}
