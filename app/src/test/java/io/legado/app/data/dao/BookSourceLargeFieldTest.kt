package io.legado.app.data.dao

import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.rule.ContentRule
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class BookSourceLargeFieldTest {

    @Test
    fun multiMegabyteScriptsAndLibsAreReadBackByteIdenticallyWithoutChunkCorruption() {
        val dao = appDb.bookSourceDao
        val key = "https://large-script.test/" + UUID.randomUUID().toString()
        // 3 MiB mainJs（中文字符与 4 字节 emoji 跨越 512KB 块边界）+ 约 2.2MB jsLib
        val mainScript = "/*" + "中📖".repeat((3 * 1024 * 1024 - 5) / 7) + "*/\nvar endMarker = '主脚本末尾';"
        val libScript = "var lib = '" + "库内容🚀".repeat(200_000) + "';\n// 库末尾"
        try {
            dao.insert(
                BookSource(
                    bookSourceUrl = key,
                    bookSourceName = "超大脚本源",
                    mainJs = mainScript,
                    jsLib = libScript,
                    customOrder = 42,
                    ruleContent = ContentRule(content = ".content@text"),
                )
            )

            val read = dao.getBookSource(key)
            assertNotNull(read)
            assertEquals(mainScript, read!!.mainJs)
            assertEquals(libScript, read.jsLib)
            assertEquals("超大脚本源", read.bookSourceName)
            assertEquals(42, read.customOrder)
            assertEquals(".content@text", read.ruleContent?.content)
            assertEquals(mainScript, dao.getMainJs(key))
            assertTrue(dao.hasJsSource(key))

            // 直接测试 NULL 投影回退路径（模拟 CursorWindow 丢行后触发的分块读取路径）
            val chunked = readBookSourceChunked(dao, key)
            assertNotNull(chunked)
            assertEquals(mainScript, chunked!!.mainJs)
            assertEquals(libScript, chunked.jsLib)
            assertEquals(read.bookSourceUrl, chunked.bookSourceUrl)
            assertEquals(read.ruleContent?.content, chunked.ruleContent?.content)
        } finally {
            dao.delete(key)
        }
    }

    @Test
    fun nullVsEmptyMainJsPreservedAndMissingSourceReturnsNull() {
        val dao = appDb.bookSourceDao
        val k1 = "https://null-main.test/" + UUID.randomUUID()
        val k2 = "https://empty-main.test/" + UUID.randomUUID()
        try {
            dao.insert(BookSource(bookSourceUrl = k1, bookSourceName = "null主脚本", mainJs = null, jsLib = null))
            dao.insert(BookSource(bookSourceUrl = k2, bookSourceName = "空主脚本", mainJs = "", jsLib = ""))
            assertNull(dao.getMainJs(k1))
            assertEquals("", dao.getMainJs(k2))
            assertFalse(dao.hasJsSource(k1))
            assertFalse(dao.hasJsSource(k2))
            assertNull(dao.getMainJs(k1 + "-missing"))
            assertNull(readBookSourceChunked(dao, k1 + "-missing"))
        } finally {
            dao.delete(k1); dao.delete(k2)
        }
    }

    @Test
    fun batchGetBookSourcesChunksLargeKeySetsAndRecoversOversizedEntries() {
        val dao = appDb.bookSourceDao
        val prefix = "https://batch-chunk.test/"
        val keys = (0 until 260).map { "$prefix$it-${UUID.randomUUID()}" }
        val bigKey = keys[137]
        val bigScript = "📖".repeat(1_000_000) // 4MB UTF-8 字节
        try {
            keys.chunked(50).forEach { sub ->
                sub.forEachIndexed { idx, k ->
                    val isBig = k == bigKey
                    dao.insert(
                        BookSource(
                            bookSourceUrl = k,
                            bookSourceName = if (isBig) "big" else "s${sub.indexOf(k)}",
                            mainJs = if (isBig) bigScript else null,
                            customOrder = idx,
                        )
                    )
                }
            }
            val result = dao.getBookSources(keys + listOf(keys[5], keys[10], "https://missing.test/not-found"))
            val byUrl = result.associateBy { it.bookSourceUrl }
            assertEquals(260, result.size)
            assertEquals(bigScript, byUrl[bigKey]?.mainJs)
            assertNull(byUrl["https://missing.test/not-found"])
        } finally {
            keys.chunked(200).forEach { sub -> sub.forEach { dao.delete(it) } }
        }
    }
}
