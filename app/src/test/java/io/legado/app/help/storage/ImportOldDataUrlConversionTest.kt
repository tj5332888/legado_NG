package io.legado.app.help.storage

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportOldDataUrlConversionTest {

    private fun invokeToNewUrl(oldUrl: String): String {
        val m = ImportOldData::class.java.getDeclaredMethod("toNewUrl", String::class.java)
        m.isAccessible = true
        return m.invoke(ImportOldData, oldUrl) as String
    }

    private fun parseOptionMap(converted: String): Pair<String, Map<String, com.google.gson.JsonElement>?> {
        val brace = converted.indexOf(",{")
        if (brace < 0) return converted to null
        val urlPart = converted.substring(0, brace)
        val obj = JsonParser.parseString(converted.substring(brace + 1)).asJsonObject
        return urlPart to obj.entrySet().associate { it.key to it.value }
    }

    @Test
    fun legacyUrlCharsetOptionWithoutEqualsDoesNotCrashImport() {
        // 裸 charset 简写 |utf-8：原 urlList[1].split("=")[1] 直接 IndexOutOfBoundsException
        val c1 = invokeToNewUrl("https://example.com/search?q=abc|utf-8")
        val (u1, m1) = parseOptionMap(c1)
        assertEquals("https://example.com/search?q=abc", u1)
        assertEquals("utf-8", m1?.get("charset")?.asString)

        // 尾部多余裸 | 空选项：不崩也不产生脏 charset
        val c2 = invokeToNewUrl("https://example.com/list|")
        val (u2, m2) = parseOptionMap(c2)
        assertEquals("https://example.com/list", u2)
        assertTrue(m2 == null || !m2.containsKey("charset"))

        // 标准 |charset=gbk 保持原行为
        val c3 = invokeToNewUrl("https://example.com/list|charset=gbk")
        val (_, m3) = parseOptionMap(c3)
        assertEquals("gbk", m3?.get("charset")?.asString)
    }

    @Test
    fun legacyUrlWithPostBodyAndJsBlocksConvertsCleanly() {
        val c = invokeToNewUrl("https://example.com/api@page={{searchPage}}|charset=utf-8")
        val (u, m) = parseOptionMap(c)
        assertEquals("https://example.com/api", u)
        assertEquals("utf-8", m?.get("charset")?.asString)
        assertEquals("POST", m?.get("method")?.asString)
        assertEquals("page={{page}}", m?.get("body")?.asString)
    }
}
