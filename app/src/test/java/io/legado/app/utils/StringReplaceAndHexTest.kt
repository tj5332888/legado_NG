package io.legado.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.regex.Pattern

class StringReplaceAndHexTest {

    @Test
    fun dollarInReplacementIsLiteralWhenUsedWithAppendReplacement() {
        val pattern = Pattern.compile("(b)")
        val matcher = pattern.matcher("a b c")

        // 模拟 RegexExtensions 中 JS 返回文本经 quoteReplacementJs 后交给 matcher.appendReplacement 的路径
        val literalDollar = "\$5价格-\$1"
        val sb = StringBuffer()
        matcher.find()
        matcher.appendReplacement(sb, literalDollar.quoteReplacementJs())
        matcher.appendTail(sb)
        // 结果应为字面量 $5价格-$1，而不是把 $5 当第 5 组引用报错、把 $1 替换成 group1("b")
        assertEquals("a \$5价格-\$1 c", sb.toString())

        // 含反斜杠 + $ 组合
        val withBackslash = "C:\\Users\\\$100"
        val m2 = Pattern.compile("x").matcher("x")
        val sb2 = StringBuffer()
        m2.find()
        m2.appendReplacement(sb2, withBackslash.quoteReplacementJs())
        m2.appendTail(sb2)
        assertEquals("C:\\Users\\\$100", sb2.toString())

        // 不含特殊字符原样返回
        val plain = "普通文本abc123"
        assertEquals(plain, plain.quoteReplacementJs())
    }

    @Test
    fun isHexRequiresNonEmptyEvenLengthHexDigits() {
        assertTrue("deadBEEF0123".isHex())
        assertTrue("ab".isHex())
        assertFalse("".isHex())       // 原 vacuous truth 返回 true
        assertFalse("a".isHex())      // 奇数长度
        assertFalse("abc".isHex())    // 奇数长度无填充 Base64 若全落在 hex 字符内会被误判
        assertFalse("xyz1".isHex())
        assertFalse("ab cd".isHex())
        assertFalse("ab==".isHex())
    }
}
