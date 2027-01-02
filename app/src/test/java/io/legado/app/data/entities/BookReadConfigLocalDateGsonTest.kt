package io.legado.app.data.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BookReadConfigLocalDateGsonTest {

    @Test
    fun readConfigConverterSerializesLocalDateAsIsoStringAndRoundTrips() {
        val conv = Book.Converters()
        val date = LocalDate.of(2027, 1, 2)
        val config = Book.ReadConfig(readSimulating = true, startDate = date, startChapter = 5, dailyChapters = 4)

        val json = conv.readConfigToString(config)
        assertTrue("LocalDate 应以 ISO 日期字符串写入 JSON，实际=$json", json.contains("\"$date\""))

        val back = conv.stringToReadConfig(json)
        assertNotNull(back)
        assertEquals(date, back!!.startDate)
        assertEquals(5, back.startChapter)
        assertEquals(4, back.dailyChapters)
    }

    @Test
    fun nullStartDateConverterStillWorksGuard() {
        val conv = Book.Converters()
        val json = conv.readConfigToString(Book.ReadConfig(startDate = null, dailyChapters = 2))
        val back = conv.stringToReadConfig(json)
        assertNotNull(back)
        assertEquals(null, back!!.startDate)
        assertEquals(2, back.dailyChapters)
    }
}
