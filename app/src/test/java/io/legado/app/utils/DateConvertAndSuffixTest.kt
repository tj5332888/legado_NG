package io.legado.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class DateConvertAndSuffixTest {

    @Test
    fun yesterdayDateOnlyStringIsConvertedToYesterdayNotToday() {
        // 取本地日历昨天零点：距当前时间 0~24 小时（若当前时间跨午夜前 1 小时内则用固定 12 小时前午夜构造）
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.DAY_OF_MONTH, -1)
        val yesterdayDate = cal.time
        val pattern = "yyyy-MM-dd"
        val source = SimpleDateFormat(pattern, Locale.getDefault()).format(yesterdayDate)

        assertEquals("昨天零点日期字符串必须显示「昨天」而非「今天」", "昨天", StringUtils.dateConvert(source, pattern))
    }

    @Test
    fun getSuffixIgnoresQueryAndFragmentContainingSlashAndDot() {
        // 路径 /download 无后缀，query 里 next=/file.zip 不应被识别为 zip
        assertEquals("bin", UrlUtil.getSuffix("https://example.com/download?next=/a/b/file.zip", "bin"))
        // fragment 里 /audio.mp3 也不应被识别
        assertEquals("bin", UrlUtil.getSuffix("https://example.com/noext#section/audio.mp3", "bin"))
        // 真实路径后缀正常识别（剥离 query 后）
        assertEquals("epub", UrlUtil.getSuffix("https://example.com/files/book.epub?token=/abc.txt", "bin"))
        // 合法后缀直接透传
        assertEquals("jpg", UrlUtil.getSuffix("https://img.example.com/a/pic.jpg", "jpg"))
    }
}
