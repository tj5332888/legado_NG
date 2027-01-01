package me.ag2s.epublib.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class ResourceReaderAndEqualityTest {

    @Test
    fun bareInputEncodingDecodesNonUtf8ReaderCorrectly() {
        val text = "<html><body>中文正文测试ABC</body></html>"
        val gbkBytes = text.toByteArray(Charset.forName("GBK"))
        val r = Resource("gbk1", gbkBytes, "Text/gbk.xhtml", MediaTypes.XHTML, "GBK")
        assertEquals(text, r.reader.use { it.readText() })

        // 带引号/不同大小写编码名同样工作
        val rLower = Resource("gbk2", gbkBytes, "Text/gbk2.xhtml", MediaTypes.XHTML, "gb2312")
        assertEquals(text, rLower.reader.use { it.readText() })
    }

    @Test
    fun fullContentTypeAndDefaultUtf8EncodingStillWorkGuard() {
        val text = "<p>你好 UTF8</p>"
        val utf8Bytes = text.toByteArray(Charsets.UTF_8)
        val rDefault = Resource(utf8Bytes, "Text/u8.xhtml")
        assertEquals(text, rDefault.reader.use { it.readText() })

        val gbkText = "<p>繁體中文</p>"
        val gbkBytes = gbkText.toByteArray(Charset.forName("GBK"))
        val rCt = Resource("ct1", gbkBytes, "Text/ct.xhtml", MediaTypes.XHTML, "text/xml; charset=GBK")
        assertEquals(gbkText, rCt.reader.use { it.readText() })
    }

    @Test
    fun nullDataSizeAndReaderAreSafe() {
        val r = Resource("nullData", null, "Text/null.xhtml", MediaTypes.XHTML)
        assertEquals(0L, r.size)
        assertEquals("", r.reader.use { it.readText() })
    }

    @Test
    fun nullHrefHashCodeAndEqualsAreConsistentAndSafe() {
        val a = Resource(byteArrayOf(1, 2), MediaTypes.JPG)
        val b = Resource(byteArrayOf(3, 4), MediaTypes.JPG)
        val set = HashSet<Resource>()
        set.add(a)
        set.add(a)
        set.add(b)
        assertEquals(2, set.size)
        assertTrue(a.equals(a))
        assertFalse(a.equals(b))
        a.href = "Images/a.jpg"
        assertEquals(a.hashCode(), a.href.hashCode())
    }
}
