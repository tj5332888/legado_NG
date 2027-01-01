package io.legado.app.model.webBook

import org.junit.Assert.assertEquals
import org.junit.Test

/** 纯 JVM 测试：正文子页候选链接过滤 */
class SelectContentNextUrlsTest {

    private val cur = "https://novel.test/book/100_1.html"
    private val nextChapter = "https://novel.test/book/101_1.html"
    private val page2 = "https://novel.test/book/100_2.html"
    private val page3 = "https://novel.test/book/100_3.html"

    @Test
    fun paginationBarWithCurrentPageLinkDoesNotRefetchCurrentChapterPart() {
        // 典型分页栏规则匹配出：第1页(当前页自身)、第2页、第3页 —— 原实现不过滤，导致当前第1页正文重复拼两遍
        val raw = listOf(cur, page2, page3)
        val filtered = selectContentNextUrls(raw, cur, nextChapter)
        assertEquals(listOf(page2, page3), filtered)
        assertEquals(2, filtered.size)
    }

    @Test
    fun excludesNextChapterDuplicateRelativeSelfAndJavascriptLinks() {
        val raw = listOf(
            cur,
            "100_1.html", // 相对路径指向当前页
            nextChapter,  // 下一章链接
            "/book/101_1.html", // 相对指向下一章
            page2, page2, // 重复链接
            page3,
            "", "   ",
            "javascript:void(0)",
        )
        val filtered = selectContentNextUrls(raw, cur, nextChapter)
        assertEquals(listOf(page2, page3), filtered)
    }

    @Test
    fun allSelfDuplicatesReduceToEmptySoParallelBranchIsNotTriggered() {
        val filtered = selectContentNextUrls(listOf(cur, cur), cur, nextChapter)
        assertEquals(emptyList<String>(), filtered)
    }
}