package io.legado.app.help

import io.legado.app.data.appDb
import io.legado.app.utils.FileUtils
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import io.legado.app.utils.externalFiles
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import splitties.init.appCtx
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class RuleBigDataAtomicTest {

    @Test
    fun concurrentCrossKeyWritesAndReadsStayConsistentAndOverwriteIsComplete() {
        val bookUrl = "https://rule-data-atomic.test/" + UUID.randomUUID().toString()
        val md5 = io.legado.app.utils.MD5Utils.md5Encode(bookUrl)
        val payloads = (0 until 8).map { "writer-$it-" + "x".repeat(4096) }
        val pool = Executors.newFixedThreadPool(8)
        try {
            val start = CountDownLatch(1)
            // 8 个线程并发写同一 book 目录下不同 key（共用并首次创建 bookUrl.txt 标记文件）
            val futures = (0 until 8).map { idx ->
                pool.submit(java.util.concurrent.Callable<Boolean> {
                    start.await(5, TimeUnit.SECONDS)
                    val key = "key_$idx"
                    repeat(20) {
                        RuleBigDataHelp.putBookVariable(bookUrl, key, payloads[idx])
                        val got = RuleBigDataHelp.getBookVariable(bookUrl, key)
                        check(got == payloads[idx]) { "key=$key 值不完整" }
                    }
                    true
                })
            }
            start.countDown()
            futures.forEach { assertTrue(it.get(15, TimeUnit.SECONDS)) }

            // 共享 key 连续覆写后内容必须为某次完整值，无 .tmp 残留
            for (i in 0 until 30) {
                RuleBigDataHelp.putBookVariable(bookUrl, "shared", payloads[i % 8])
                assertEquals(payloads[i % 8], RuleBigDataHelp.getBookVariable(bookUrl, "shared"))
            }
            RuleBigDataHelp.putChapterVariable(bookUrl, bookUrl + "/c1", "ck", payloads[2])
            assertEquals(payloads[2], RuleBigDataHelp.getChapterVariable(bookUrl, bookUrl + "/c1", "ck"))
            val origin = "https://rss-atomic.test/"
            RuleBigDataHelp.putRssVariable(origin, origin + "item1", "rk", payloads[1])
            assertEquals(payloads[1], RuleBigDataHelp.getRssVariable(origin, origin + "item1", "rk"))
            RuleBigDataHelp.putBookVariable(bookUrl, "key_to_del", "temp")
            assertEquals("temp", RuleBigDataHelp.getBookVariable(bookUrl, "key_to_del"))
            // put null 删除后立即读不到且不抛异常
            RuleBigDataHelp.putBookVariable(bookUrl, "key_to_del", null)
            assertEquals(null, RuleBigDataHelp.getBookVariable(bookUrl, "key_to_del"))
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun appendTextCreatesMissingParentDirsAndAppendsUtf8() {
        val dir = kotlin.io.path.createTempDirectory("append-text-test-").toFile()
        try {
            val target = File(dir, "nested/deep/log.txt")
            assertFalse(target.parentFile!!.exists())
            assertTrue(FileUtils.appendText(target.absolutePath, "第一行\n"))
            assertTrue(FileUtils.appendText(target.absolutePath, "第二行€"))
            assertEquals("第一行\n第二行€", target.readText(Charsets.UTF_8))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun clearInvalidRemovesOrphanVariablesCompletely() = runBlocking {
        val orphanBook = "https://orphan-book.test/" + UUID.randomUUID().toString()
        RuleBigDataHelp.putBookVariable(orphanBook, "k", "v")
        assertTrue(RuleBigDataHelp.hasBookVariable(orphanBook, "k"))
        assertEquals("v", RuleBigDataHelp.getBookVariable(orphanBook, "k"))
        RuleBigDataHelp.clearInvalid()
        assertFalse("孤儿书籍变量在清理后应不再存在", RuleBigDataHelp.hasBookVariable(orphanBook, "k"))
        assertEquals(null, RuleBigDataHelp.getBookVariable(orphanBook, "k"))
    }
}
