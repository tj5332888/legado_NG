package io.legado.app.help.book

import io.legado.app.constant.BookType
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class BlankDuplicateTitleTest {

    @Test
    fun blankChapterTitleDoesNotEatStartOfFirstBodyParagraph() {
        val book = Book(
            bookUrl = "test:blank-title", origin = "test:source", name = "斗破",
            type = BookType.text,
        ).apply {
            setUseReplaceRule(false)
            setRemoveSameTitle(true)
            setReSegment(false)
        }
        val chapter = BookChapter(bookUrl = book.bookUrl, url = "test:blank-ch", title = "")
        val body = "斗破苍穹从第一行正文开始，讲述少年成长的故事"
        val processor = ContentProcessor.get(book)
        val result = processor.getContent(
            book, chapter, body,
            includeTitle = false,
            useReplace = false,
            chineseConvert = false,
            reSegment = false,
        )
        assertFalse(result.sameTitleRemoved)
        val joined = result.textList.joinToString("\n")
        assert(joined.contains("斗破苍穹从第一行正文开始，讲述少年成长的故事")) {
            "正文首句被空标题正则误删了前缀: $joined"
        }
        assertEquals(body, joined.substringAfter("　　"))
    }
}
