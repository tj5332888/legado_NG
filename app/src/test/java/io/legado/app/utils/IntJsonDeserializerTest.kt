package io.legado.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/** 纯 JVM 测试（直接验证 INITIAL_GSON 注册的 IntJsonDeserializer 行为） */
class IntJsonDeserializerTest {

    data class IntHolder(
        val count: Int = -99,
        val order: Int = -99,
        val label: String = "",
    )

    @Test
    fun numericStringsAreParsedIntoPrimitiveIntFields() {
        val h = INITIAL_GSON.fromJson(
            """{"count":"42","order":" 7 ","label":"ok"}""",
            IntHolder::class.java,
        )
        assertEquals(42, h.count)
        assertEquals(7, h.order)
        assertEquals("ok", h.label)

        val neg = INITIAL_GSON.fromJson("""{"count":"-15"}""", IntHolder::class.java)
        assertEquals(-15, neg.count)
    }

    @Test
    fun realNumbersAndInvalidStringsKeepOriginalBehavior() {
        val num = INITIAL_GSON.fromJson("""{"count":88,"order":12}""", IntHolder::class.java)
        assertEquals(88, num.count)
        assertEquals(12, num.order)

        // 非数字字符串：反序列化器仍返回 null（Gson 对 primitive int 跳过 null 赋值，保留字段初始值不抛异常）
        val bad = INITIAL_GSON.fromJson("""{"count":"abc"}""", IntHolder::class.java)
        assertEquals(-99, bad.count)

        // 布尔值不是数字字符串，仍返回 null 不抛异常
        val boolVal = INITIAL_GSON.fromJson("""{"count":true}""", IntHolder::class.java)
        assertEquals(-99, boolVal.count)
    }
}
