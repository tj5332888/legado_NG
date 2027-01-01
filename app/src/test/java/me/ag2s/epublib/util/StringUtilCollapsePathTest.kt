package me.ag2s.epublib.util

import org.junit.Assert.assertEquals
import org.junit.Test

/** 纯 JVM 测试：EPUB 相对目录路径点段归一化（NCX V2/V3 目录链接解析直接调用） */
class StringUtilCollapsePathTest {

    @Test
    fun leadingDoubleDotDoesNotCrashAndNormalizesStack() {
        // 原实现 i=0 时 parts.remove(i-1) = parts.remove(-1) 抛 IndexOutOfBoundsException
        assertEquals("../ch1.xhtml", StringUtil.collapsePathDots("../ch1.xhtml"))
        assertEquals("../text/ch1.xhtml", StringUtil.collapsePathDots("../text/./ch1.xhtml"))
        assertEquals("OEBPS/ch1.xhtml", StringUtil.collapsePathDots("OEBPS/toc/../ch1.xhtml"))
        // 连续上溯超过普通目录后保留前导 ..，无负数索引越界
        assertEquals("../..", StringUtil.collapsePathDots("a/../../b/../.."))
    }

    @Test
    fun trailingDotDotDotSegmentsEmptySegmentsAndAbsoluteRootHandled() {
        // 末尾 .. 原先因循环上界 parts.size-1 漏处理
        assertEquals("OEBPS", StringUtil.collapsePathDots("OEBPS/text/.."))
        assertEquals("", StringUtil.collapsePathDots("OEBPS/.."))
        assertEquals("/", StringUtil.collapsePathDots("/../a/../../"))
        assertEquals("/OEBPS/ch1.xhtml", StringUtil.collapsePathDots("//OEBPS//./text/../ch1.xhtml"))
        assertEquals("OEBPS/text/", StringUtil.collapsePathDots("OEBPS/text/sub/../"))
        assertEquals("", StringUtil.collapsePathDots(""))
    }
}
