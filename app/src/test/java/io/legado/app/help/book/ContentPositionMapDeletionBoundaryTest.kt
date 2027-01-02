package io.legado.app.help.book

import org.junit.Assert.assertEquals
import org.junit.Test

class ContentPositionMapDeletionBoundaryTest {
    @Test
    fun sliceRetainedRangeDoesNotSwallowDeletedPrefixOrSuffix() {
        val source = "HEAD\nbody line\nTAIL"
        val map = ContentPositionMap(source)
        val sliced = map.slice(source, 5, 14, display = false)
        assertEquals("body line", sliced)

        assertEquals(5, map.sourcePosition(0, ContentPositionMap.Affinity.BEFORE))
        assertEquals(14, map.sourcePosition(sliced.length, ContentPositionMap.Affinity.AFTER))
        // 正文内部普通偏移仍按原样平移
        assertEquals(5 + 4, map.sourcePosition(4, ContentPositionMap.Affinity.BEFORE))
    }

    @Test
    fun interiorDeletionMapsBeforeAndAfterDeletionBoundarySeparately() {
        val source = "0123456789"
        val map = ContentPositionMap(source)
        // 删除输入区间 [2, 5) 得到 "0156789"
        val replaced = map.literal(source, "234", "")
        assertEquals("0156789", replaced)

        // 输出位置 2 即删除边界：BEFORE 对齐被删段之后、AFTER 对齐被删段之前
        assertEquals(5, map.sourcePosition(2, ContentPositionMap.Affinity.BEFORE))
        assertEquals(2, map.sourcePosition(2, ContentPositionMap.Affinity.AFTER))
        assertEquals(6, map.sourcePosition(3, ContentPositionMap.Affinity.BEFORE))
    }
}
