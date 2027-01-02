package io.legado.app.help.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookOpenCloseStyleOptionTest {

    @Test
    fun sixStylesHaveStableValuesAndUnknownValuesFallBackToSpine() {
        assertEquals(listOf(0, 1, 2, 3, 4, 5), BookshelfOpenStyle.entries.map { it.value })
        for (style in BookshelfOpenStyle.entries) {
            assertEquals(style, BookshelfOpenStyle.fromValue(style.value))
            assertEquals(style.label != 0, true)
        }
        assertEquals(BookshelfOpenStyle.SPINE, BookshelfOpenStyle.fromValue(-1))
        assertEquals(BookshelfOpenStyle.SPINE, BookshelfOpenStyle.fromValue(99))
    }

    @Test
    fun closeStyleDefaultsToFollowOpenAndCanBeChosenIndependently() {
        val base = BookshelfOpenAnimation(style = BookshelfOpenStyle.CURTAIN, speed = 50)
        assertNull(base.closeStyle)
        assertEquals(BookshelfOpenStyle.CURTAIN, base.resolvedCloseStyle())
        assertEquals(base.durationMs(true), (460 * 2L))
        assertEquals(base.durationMs(false), (340 * 2L))

        val separate = base.copy(closeStyle = BookshelfOpenStyle.SILK)
        assertEquals(BookshelfOpenStyle.CURTAIN, separate.style)
        assertEquals(BookshelfOpenStyle.SILK, separate.resolvedCloseStyle())
        assertEquals(separate.durationMs(true), (460 * 2L))
        assertEquals(separate.durationMs(false), (260 * 2L))
    }
}
