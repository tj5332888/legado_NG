package io.legado.app.data.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookDelTagTest {

    @Test
    fun addDelTagSetsFlagsFromZeroAndCombinesMultipleFlags() {
        val book = Book(name = "测试书", author = "作者", bookUrl = "https://example.com/book")
        assertEquals(0L, book.config.delTag)
        assertFalse(book.getDelTag(Book.rubyTag))
        assertFalse(book.getDelTag(Book.hTag))

        book.addDelTag(Book.rubyTag)
        assertTrue(book.getDelTag(Book.rubyTag))
        assertFalse(book.getDelTag(Book.hTag))

        book.addDelTag(Book.hTag)
        assertTrue(book.getDelTag(Book.rubyTag))
        assertTrue(book.getDelTag(Book.hTag))

        book.removeDelTag(Book.rubyTag)
        assertFalse(book.getDelTag(Book.rubyTag))
        assertTrue(book.getDelTag(Book.hTag))
    }

    @Test
    fun addDelTagIsIdempotentForSameFlag() {
        val book = Book(name = "测试书", author = "作者", bookUrl = "https://example.com/book")
        book.addDelTag(Book.rubyTag)
        book.addDelTag(Book.rubyTag)
        assertEquals(Book.rubyTag, book.config.delTag)
    }
}
