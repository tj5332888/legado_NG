package io.legado.app.utils

import io.legado.app.receiver.NetworkReceiverTestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.util.Base64 as JavaBase64
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = NetworkReceiverTestApp::class)
class StringUtilsFixTest {

    @Test
    fun gzipCompressProducesStandardCompleteGzipAndRoundTrips() {
        val text = "中文段落 GZIP 测试 🎉\n第二行内容：\"key\"=value\r\n" + "重复内容 abc123\n".repeat(500)
        val compressed = StringUtils.compress(text).getOrThrow()
        assertTrue(compressed.isNotBlank())

        // 用 JDK 标准 java.util.Base64 + java.util.zip.GZIPInputStream 独立验证它是完整合法 GZIP（含尾部 CRC32/ISIZE）
        val rawGz = JavaBase64.getDecoder().decode(compressed)
        val rawPlain = GZIPInputStream(ByteArrayInputStream(rawGz)).use { it.readBytes() }.toString(Charsets.UTF_8)
        assertEquals(text, rawPlain)

        // 自身 unCompress 往返一致
        assertEquals(text, StringUtils.unCompress(compressed).getOrThrow())
        assertEquals("", StringUtils.compress("").getOrThrow())
        assertEquals("", StringUtils.unCompress("").getOrThrow())
    }

    @Test
    fun wordCountFormatUsesDotDecimalRegardlessOfDefaultLocale() {
        val oldLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY) // 德国 locale 默认小数分隔符是逗号
            assertEquals("12.3万字", StringUtils.wordCountFormat("123456"))
            assertEquals("1.2万字", StringUtils.wordCountFormat(12345))
            assertEquals("500字", StringUtils.wordCountFormat("500"))
            assertEquals("10000字", StringUtils.wordCountFormat(10000)) // >10000 才转万字，边界 10000 保持原逻辑
        } finally {
            Locale.setDefault(oldLocale)
        }
    }

    @Test
    fun wordCountFormatConcurrentCallsDoNotCorruptSharedDecimalFormat() {
        val pool = Executors.newFixedThreadPool(8)
        try {
            val futures = (1..32).map {
                pool.submit(java.util.concurrent.Callable<Boolean> {
                    repeat(200) {
                        check(StringUtils.wordCountFormat("123456") == "12.3万字")
                        check(StringUtils.wordCountFormat("567890") == "56.8万字")
                    }
                    true
                })
            }
            futures.forEach { it.get(30, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun chineseNumeralsAndFullWidthDigitsParseAndEmptyCapitalSafe() {
        assertEquals(1025, StringUtils.stringToInt("一零二五"))
        assertEquals(1025, StringUtils.chineseNumToInt("一千零二十五"))
        assertEquals(1200, StringUtils.chineseNumToInt("一千二"))
        assertEquals(123, StringUtils.stringToInt("１２３"))
        assertEquals(-1, StringUtils.stringToInt("abc"))
        assertEquals("", StringUtils.toFirstCapital(""))
        assertEquals("Abc", StringUtils.toFirstCapital("abc"))
    }
}
