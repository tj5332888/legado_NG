package io.legado.app.help.ai

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 纯 JVM 测试（Gson + BigDecimal 无 Android 依赖） */
class AiModelPositiveIntTest {

    @Test
    fun positiveIntHandlesStandardStringScientificDecimalAndDefaultObject() {
        fun parse(body: String): Int? =
            JsonParser.parseString(body).asJsonObject.positiveInt("context_window")

        assertEquals(128000, parse("""{"context_window": 128000}"""))
        assertEquals(128000, parse("""{"context_window": "128000"}"""))
        // 科学计数法 1.28e5 原 asString 是 "1.28e5"，toIntOrNull 会解析失败
        assertEquals(128000, parse("""{"context_window": 1.28e5}"""))
        assertEquals(128000, parse("""{"context_window": 128000.0}"""))
        // 网关对象结构 {"default": ..., "supported": [...]}（HapeLee PR #2791 场景）
        assertEquals(256000, parse("""{"context_window": {"default": 256000, "supported": [256000, 512000]}}"""))
    }

    @Test
    fun positiveIntRejectsInvalidNonPositiveAndOutOfRangeValues() {
        fun parse(v: String): Int? =
            JsonParser.parseString("""{"context_window": $v}""").asJsonObject.positiveInt("context_window")

        assertNull(parse("0"))
        assertNull(parse("-128"))
        assertNull(parse(""" "0" """))
        assertNull(parse(""" "" """))
        assertNull(parse(""" "abc" """))
        assertNull(parse("null"))
        assertNull(parse("true"))
        assertNull(parse(""" {"supported": [128000]} """))
        assertNull(parse(""" {"default": "bad"} """))
        assertNull(parse("999999999999")) // 超 Int.MAX_VALUE 不溢出成负数
        // max_tokens 字段也能通用
        val maxTokens = JsonParser.parseString("""{"max_tokens": 8.192e3}""").asJsonObject.positiveInt("max_tokens")
        assertEquals(8192, maxTokens)
    }
}
