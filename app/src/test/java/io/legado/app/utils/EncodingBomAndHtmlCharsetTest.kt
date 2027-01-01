package io.legado.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 纯 JVM 测试：UTF-8 BOM 判断与 HTML 字符集声明解析 */
class EncodingBomAndHtmlCharsetTest {

    @Test
    fun exactThreeByteBomIsRecognizedAndStripped() {
        val bomOnly = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        assertTrue(Utf8BomUtils.hasBom(bomOnly))
        assertEquals(0, Utf8BomUtils.removeUTF8BOM(bomOnly).size)

        val bomPlusA = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte(), 65)
        assertEquals(1, Utf8BomUtils.removeUTF8BOM(bomPlusA).size)
        assertFalse(Utf8BomUtils.hasBom(byteArrayOf(65, 66)))

        assertEquals("<?xml version=\"1.0\"?>", Utf8BomUtils.removeUTF8BOM("﻿<?xml version=\"1.0\"?>"))
        assertEquals("普通文本", Utf8BomUtils.removeUTF8BOM("普通文本"))
    }

    @Test
    fun htmlMetaCharsetWithHeadAttributesAndTrailingParamsCleaned() {
        val html = "<html><head lang=\"zh-CN\"><meta http-equiv=\"Content-Type\" content=\"text/html; charset=GB2312; x=1\"></head><body>正文</body></html>"
        assertEquals("GB2312", EncodingDetect.extractHtmlDeclaredCharset(html))

        val upper = "<HTML><HEAD><META CHARSET=\"utf-8\"></HEAD><BODY>hi</BODY></HTML>"
        assertEquals("utf-8", EncodingDetect.extractHtmlDeclaredCharset(upper))

        val frag = "<meta charset='gbk'><p>hi</p>"
        assertEquals("gbk", EncodingDetect.extractHtmlDeclaredCharset(frag))
    }

    @Test
    fun invalidOrAbsentMetaCharsetReturnsNullAndFallbackWorks() {
        assertNull(EncodingDetect.extractHtmlDeclaredCharset("<html><head><meta charset=\"totally-fake-encoding\"></head><body>x</body></html>"))
        assertNull(EncodingDetect.extractHtmlDeclaredCharset("<html><body>纯文本</body></html>"))
        // getHtmlEncode 在 meta 声明无效时回退 getEncode 不抛异常且返回非空编码名
        val fallback = EncodingDetect.getHtmlEncode("<html><head><meta charset=\"bad_name_xyz\"></head><body>hello world</body></html>".toByteArray(Charsets.UTF_8))
        assertTrue(fallback.isNotBlank())
    }
}
