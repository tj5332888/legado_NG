package io.legado.app.model.jsSource

import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.rule.ReviewRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JsSourceUpsertRuleReviewTest {

    @Test
    fun onlyRuleReviewChangeCountsAsChangedSoSaveDoesNotDropIt() {
        val old = BookSource(
            bookSourceName = "JS测试源",
            bookSourceUrl = "https://js.example",
            mainJs = "var a = 1;",
            lastUpdateTime = 1000L,
            ruleReview = null,
        )
        val edited = old.copy(ruleReview = ReviewRule(reviewUrl = "https://js.example/review"))
        val changed = JsSourceUpsert.prepareForSave(edited, old, stamp = 8888L)
        assertTrue("只改 ruleReview 也必须判为已变更，否则 JsSourceUpsert.save 会直接返回旧对象丢弃修改", changed)
        assertEquals(8888L, edited.lastUpdateTime)
    }

    @Test
    fun nullAndDefaultReviewRuleAndUnchangedFieldsAreUnchangedGuard() {
        val old = BookSource(
            bookSourceName = "JS测试源",
            bookSourceUrl = "https://js.example",
            mainJs = "var a = 1;",
            lastUpdateTime = 1000L,
            ruleReview = null,
        )
        val same = old.copy(ruleReview = ReviewRule(), lastUpdateTime = 5000L)
        assertTrue(JsSourceUpsert.equalIgnoringManagedUpdateTime(same, old))
        assertFalse(JsSourceUpsert.prepareForSave(same, old, stamp = 8888L))
        assertEquals("未变更时 lastUpdateTime 保持旧值", 1000L, same.lastUpdateTime)
    }
}
