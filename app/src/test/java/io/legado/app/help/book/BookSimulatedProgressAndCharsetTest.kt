package io.legado.app.help.book

import io.legado.app.data.entities.Book
import io.legado.app.receiver.NetworkReceiverTestApp
import io.legado.app.utils.StringUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.charset.Charset
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
class BookSimulatedProgressAndCharsetTest {

    private fun simBook(startDate: LocalDate?, startChapter: Int = 0, daily: Int = 3, total: Int = 10000) = Book(
        bookUrl = "https://sim.test/book",
        name = "仿真进度测试书",
        totalChapterNum = total,
    ).apply {
        config.readSimulating = true
        config.startDate = startDate
        config.startChapter = startChapter
        config.dailyChapters = daily
    }

    @Test
    fun simulatedTotalUsesTotalElapsedDaysNotPeriodMonthRemainder() {
        // 45 天前开始（startChapter=0, daily=3 → 第 1 天解锁 3 章，第 45 天应解锁 135 章）
        val start = LocalDate.now().minusDays(44)
        val unlocked = simBook(startDate = start, startChapter = 0, daily = 3).simulatedTotalChapterNum()
        assertEquals(135, unlocked)
        // 旧算法 Period.between(now-44d, now).days 是月内余数（<=30），算出 <=90 章，必失败

        // 超长周期 400 天前：Period 会拆成 1 年 + 月余数，旧算法 days 更小；ChronoUnit 总天数稳定
        val startLong = LocalDate.now().minusDays(399)
        assertEquals(1200, simBook(startDate = startLong, startChapter = 0, daily = 3).simulatedTotalChapterNum())
    }

    @Test
    fun simulatedTotalNullStartDateDoesNotCrashAndNonSimUsesRawTotal() {
        val b = simBook(startDate = null, startChapter = 5, daily = 2, total = 500)
        // startDate 回退今天 -> daysPassed = 1 -> 5 + 2 = 7
        assertEquals(7, b.simulatedTotalChapterNum())
        assertEquals(6, b.getUnreadChapterNum())

        // 未开启仿真时直接返回 totalChapterNum
        b.config.readSimulating = false
        assertEquals(500, b.simulatedTotalChapterNum())

        // 未来起始日期 + 超大日更参数不溢出也不出现负数
        val future = simBook(startDate = LocalDate.now().plusDays(10), startChapter = 0, daily = Int.MAX_VALUE, total = 800)
        assertEquals(0, future.simulatedTotalChapterNum())
    }

    @Test
    fun fileCharsetFallsBackToUtf8OnInvalidNameAndKeepsValidOnes() {
        val bad = Book(charset = "NOT-A-REAL-CHARSET-123")
        assertEquals(Charsets.UTF_8, bad.fileCharset())
        val blank = Book(charset = "  ")
        assertEquals(Charsets.UTF_8, blank.fileCharset())
        val gbk = Book(charset = "GBK")
        assertEquals(Charset.forName("GBK"), gbk.fileCharset())
        val nullCharset = Book(charset = null)
        assertEquals(Charsets.UTF_8, nullCharset.fileCharset())
    }

    @Test
    fun stringUtilsTrimHandlesAllWhitespaceProperly() {
        assertEquals("", StringUtils.trim(" "))
        assertEquals("", StringUtils.trim("   "))
        assertEquals("", StringUtils.trim("　　"))
        assertEquals("", StringUtils.trim(" \t\r\n　"))
        assertEquals("abc", StringUtils.trim(" \t abc 　 "))
        assertEquals("", StringUtils.trim(""))
        val plain = "abc"
        assertSame("未改动的字符串直接返回原对象", plain, StringUtils.trim(plain))
    }
}
