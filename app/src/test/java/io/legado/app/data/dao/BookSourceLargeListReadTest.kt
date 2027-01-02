package io.legado.app.data.dao

import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSource
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class BookSourceLargeListReadTest {

    @Test
    fun allAndAddBookSurviveAnOversizedMainJsRow() {
        val dao = appDb.bookSourceDao
        val bigKey = "https://big-list.test/" + UUID.randomUUID().toString()
        val smallKey = "https://small-list.test/" + UUID.randomUUID().toString()
        val bigScript = "/*" + "大📖".repeat(430_000) + "*/"
        try {
            dao.insert(
                BookSource(bookSourceUrl = bigKey, bookSourceName = "大源", mainJs = bigScript, enabled = true, customOrder = 910001),
                BookSource(bookSourceUrl = smallKey, bookSourceName = "小源", mainJs = "var s=1;", enabled = true, customOrder = 910002),
            )

            val addBook = dao.getBookSourceAddBook(bigKey)
            assertEquals("大源", addBook?.bookSourceName)
            assertEquals(bigScript, addBook?.mainJs)

            val all = dao.all.filter { it.bookSourceUrl == bigKey || it.bookSourceUrl == smallKey }
            assertEquals(listOf(bigKey, smallKey), all.map { it.bookSourceUrl })
            assertEquals(bigScript, all[0].mainJs)
            assertEquals("var s=1;", all[1].mainJs)

            val enabledKeys = dao.allEnabled.filter { it.bookSourceUrl == bigKey || it.bookSourceUrl == smallKey }.map { it.bookSourceUrl }
            assertEquals(listOf(bigKey, smallKey), enabledKeys)
        } finally {
            dao.delete(bigKey)
            dao.delete(smallKey)
        }
    }

    @Test
    fun disabledOversizedSourceIsExcludedFromEnabledListAndAddBook() {
        val dao = appDb.bookSourceDao
        val bigKey = "https://big-disabled.test/" + UUID.randomUUID().toString()
        val bigScript = "/*" + "禁📚".repeat(430_000) + "*/"
        try {
            dao.insert(BookSource(bookSourceUrl = bigKey, bookSourceName = "禁用大源", mainJs = bigScript, enabled = false, customOrder = 910003))

            assertTrue(dao.all.any { it.bookSourceUrl == bigKey })
            assertTrue(dao.allEnabled.none { it.bookSourceUrl == bigKey })
            assertNull(dao.getBookSourceAddBook(bigKey))
        } finally {
            dao.delete(bigKey)
        }
    }
}
