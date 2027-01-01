package me.ag2s.base

import org.junit.Assert.assertEquals
import org.junit.Test

class PfdHelperByteResultTest {
    @Test
    fun osReadEofZeroReturnsMinusOneNotStaleByte() {
        // Os.read 在 EOF 返回 0 而非 -1：count=0 时必须返回 -1，即使缓冲里残留了上一字节 65
        val m = PfdHelper::class.java.getDeclaredMethod("singleByteResult", Int::class.javaPrimitiveType, Byte::class.javaPrimitiveType)
        m.isAccessible = true
        assertEquals(-1, m.invoke(null, 0, 65.toByte()))
        assertEquals(-1, m.invoke(null, -1, 65.toByte()))
        assertEquals(65, m.invoke(null, 1, 65.toByte()))
        assertEquals(255, m.invoke(null, 1, (-1).toByte()))
    }
}
