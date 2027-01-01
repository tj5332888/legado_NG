package io.legado.app.data.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BookSourceCommentTest {

    @Test
    fun removeErrorCommentIsNoOpWhenCommentHasNoErrors() {
        val comment = "用户自定义备注第一段\n\n第二段备注\n第三行缩进"
        val src = BookSource(
            bookSourceName = "test",
            bookSourceUrl = "https://example.com",
            bookSourceComment = comment,
        )
        src.removeErrorComment()
        assertEquals("没有错误备注时调用不应改动原文（包括空行分隔）", comment, src.bookSourceComment)
    }

    @Test
    fun addThenRemoveMultipleErrorsRestoresUserCommentExactly() {
        val comment = "推荐书源\n\n作者备注\n\n注意事项第一行\n第二行"
        val src = BookSource(
            bookSourceName = "test",
            bookSourceUrl = "https://example.com",
            bookSourceComment = comment,
        )
        src.addErrorComment(IllegalStateException("第一次超时"))
        src.addErrorComment(IllegalArgumentException("第二次规则为空"))
        assert(src.bookSourceComment!!.startsWith("// Error:"))

        src.removeErrorComment()
        assertEquals("多次添加错误后再移除应逐字还原原备注", comment, src.bookSourceComment)
        assertFalse(src.bookSourceComment!!.contains("// Error:"))
    }

    @Test
    fun onlyErrorCommentBecomesEmptyAfterRemovalGuard() {
        val src = BookSource(bookSourceName = "test", bookSourceUrl = "https://example.com")
        src.addErrorComment(IllegalStateException("仅错误"))
        src.removeErrorComment()
        assertEquals("", src.bookSourceComment.orEmpty())
    }
}
