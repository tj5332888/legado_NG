package io.legado.app.ui.book.read.page.entities

import io.legado.app.ui.book.read.page.entities.column.TextColumn
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class TextPagePositionAndProgressTest {

    private fun line(text: String, paragraphEnd: Boolean): TextLine {
        val l = TextLine(text = text, isParagraphEnd = paragraphEnd)
        text.forEachIndexed { i, c ->
            l.addColumn(TextColumn(i * 10f, (i + 1) * 10f, c.toString()))
        }
        return l
    }

    @Test
    fun getPosByLineColumnHandlesNormalAndOutOfRangeIndices() {
        val page = TextPage(index = 0, text = "abcdefgh", title = "标题")
        page.addLine(line("abc", paragraphEnd = true))
        page.addLine(line("defg", paragraphEnd = false))

        assertEquals(0, page.getPosByLineColumn(0, 0))
        assertEquals(2, page.getPosByLineColumn(0, 2))
        assertEquals(4, page.getPosByLineColumn(1, 0)) // 第一行 3 字 + 段末换行 1
        assertEquals(8, page.getPosByLineColumn(1, 4)) // 第一行 4 + 第二行 4 字

        assertEquals(0, page.getPosByLineColumn(-3, 0))
        assertEquals(8, page.getPosByLineColumn(99, 99))
        assertEquals(8, page.getPosByLineColumn(1, 99))

        val emptyPage = TextPage(index = 0, text = "", title = "")
        assertEquals(0, emptyPage.getPosByLineColumn(0, 0))
    }

    @Test
    fun readProgressIsSafeUnderConcurrentReadsFromMultiplePages() {
        // 共享 DecimalFormat("0.0%") 非线程安全：16 线程并发格式化多个不同进度页面的 readProgress
        val pages = (0 until 32).map { i ->
            TextPage(index = i, text = "正文", title = "").apply {
                chapterSize = 500
                chapterIndex = i * 15
            }
        }
        val expected = pages.map { it.readProgress }
        val threads = 16
        val pool = Executors.newFixedThreadPool(threads) { r -> Thread(r).apply { isDaemon = true } }
        val barrier = CyclicBarrier(threads)
        val errors = ConcurrentLinkedQueue<Throwable>()
        try {
            val futures = (0 until threads).map { tIdx ->
                pool.submit {
                    barrier.await(10, TimeUnit.SECONDS)
                    for (k in 0 until 5000) {
                        val idx = (k + tIdx * 13) % pages.size
                        try {
                            val got = pages[idx].readProgress
                            if (got != expected[idx]) {
                                throw AssertionError("并发 readProgress 串值: 期望 ${expected[idx]} 实际 $got")
                            }
                        } catch (t: Throwable) {
                            errors.add(t)
                            throw t
                        }
                    }
                }
            }
            futures.forEach { it.get(60, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
        assertTrue("并发 readProgress 出现竞争错误: ${errors.firstOrNull()}", errors.isEmpty())
    }
}
