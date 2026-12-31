package io.legado.app.model.analyzeRule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 纯 JVM 测试（AnalyzeByRegex 仅依赖 java.util.regex.Pattern） */
class AnalyzeByRegexTest {

    @Test
    fun optionalUnmatchedGroupReturnsEmptyStringInsteadOfNpe() {
        // (a)?(b) 匹配 "b" 时 group(1) 为 null，group(2)="b"，整体 group(0)="b"
        val res = AnalyzeByRegex.getElement("b", arrayOf("(a)?(b)"))
        assertEquals(listOf("b", "", "b"), res)
        // 第二个分支含可选组的输入亦然
        val res2 = AnalyzeByRegex.getElement("ab", arrayOf("(a)?(b)"))
        assertEquals(listOf("ab", "a", "b"), res2)
        // 与 getElements 的结果布局保持一致（索引 0 存 group 0，索引 1 存 group 1）
        val list = AnalyzeByRegex.getElements("b ab", arrayOf("(a)?(b)"))
        assertEquals(2, list.size)
        assertEquals(listOf("b", "", "b"), list[0])
        assertEquals(listOf("ab", "a", "b"), list[1])
    }

    @Test
    fun multiStageRegexWithOptionalGroupWorks() {
        // 第一段先把多个匹配拼起来再交给第二段提取分组
        val regs = arrayOf("<item>(.*?)</item>", "<item>(a)?(b)?</item>")
        val out = AnalyzeByRegex.getElement("<item>b</item><item>a</item>", regs)
        assertEquals(listOf("<item>b</item>", "", "b"), out)
    }

    @Test
    fun emptyOrOutOfRangeRegsReturnEmptyInsteadOfArrayIndexCrash() {
        assertNull(AnalyzeByRegex.getElement("abc", emptyArray()))
        assertTrue(AnalyzeByRegex.getElements("abc", emptyArray()).isEmpty())
        assertNull(AnalyzeByRegex.getElement("abc", arrayOf("a"), index = 5))
        assertNull(AnalyzeByRegex.getElement("abc", arrayOf("a"), index = -1))
        assertTrue(AnalyzeByRegex.getElements("abc", arrayOf("a"), index = 5).isEmpty())
        // 不匹配时 getElement 返回 null、getElements 返回空列表
        assertNull(AnalyzeByRegex.getElement("xyz", arrayOf("abc")))
    }
}
