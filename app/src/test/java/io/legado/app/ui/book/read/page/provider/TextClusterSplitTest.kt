package io.legado.app.ui.book.read.page.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 纯 JVM 测试：验证正文词簇切分不会拆裂 emoji 等代理对 */
class TextClusterSplitTest {

    private fun assertNoBrokenSurrogate(words: List<String>) {
        for (w in words) {
            var i = 0
            while (i < w.length) {
                val c = w[i]
                if (c.isHighSurrogate()) {
                    assertTrue("词串含孤立高代理项: $w", i + 1 < w.length && w[i + 1].isLowSurrogate())
                    i += 2
                } else {
                    assertTrue("词串含孤立低代理项: $w", !c.isLowSurrogate())
                    i++
                }
            }
        }
    }

    @Test
    fun surrogatePairStaysInOneClusterWithZeroOrNonZeroLowSurrogateWidth() {
        val s1 = "📢"
        assertEquals(2, s1.length)
        val (w1, wd1) = splitTextClusters(s1, floatArrayOf(42f, 0f))
        assertEquals(listOf("📢"), w1)
        assertEquals(listOf(42f), wd1)

        val (w2, wd2) = splitTextClusters(s1, floatArrayOf(30f, 15f))
        assertEquals(listOf("📢"), w2)
        assertEquals(listOf(45f), wd2)
    }

    @Test
    fun mixedCjkAndConsecutiveEmojisKeepEveryClusterIntactInOrder() {
        val text = "中📢文🔥😀"
        val widthsArr = FloatArray(text.length) { idx ->
            when {
                text[idx].isHighSurrogate() -> 40f
                text[idx].isLowSurrogate() -> 0f
                else -> 38f
            }
        }
        val (words, widths) = splitTextClusters(text, widthsArr)
        assertEquals(listOf("中", "📢", "文", "🔥", "😀"), words)
        assertEquals(listOf(38f, 40f, 38f, 40f, 40f), widths)
        assertNoBrokenSurrogate(words)
    }

    @Test
    fun combiningMarksStillMergeAndStartOffsetMapsCorrectly() {
        val lineText = "e\u0301📢"
        val fullWidths = floatArrayOf(99f, 99f, 99f, 100f, 0f, 20f, 0f, 99f)
        val (words, widths) = splitTextClusters(lineText, fullWidths, start = 3)
        assertEquals(listOf("e\u0301", "📢"), words)
        assertEquals(listOf(100f, 20f), widths)
        assertNoBrokenSurrogate(words)
    }
}
